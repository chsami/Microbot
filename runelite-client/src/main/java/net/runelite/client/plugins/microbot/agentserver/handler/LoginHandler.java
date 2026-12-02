package net.runelite.client.plugins.microbot.agentserver.handler;

import com.google.gson.Gson;
import com.sun.net.httpserver.HttpExchange;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.client.config.ConfigProfile;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.util.security.HopBudget;
import net.runelite.client.plugins.microbot.util.security.LoginLatch;
import net.runelite.client.plugins.microbot.util.security.LoginLockout;
import net.runelite.client.plugins.microbot.util.security.LoginManager;
import net.runelite.client.plugins.microbot.util.security.LoginOutcome;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Slf4j
public class LoginHandler extends AgentHandler {

	private static final int LOGIN_INDEX_AUTH_FAILURE = 3;
	private static final int LOGIN_INDEX_INVALID_CREDENTIALS = 4;
	private static final int LOGIN_INDEX_BANNED = 14;
	private static final int LOGIN_INDEX_DISCONNECTED = 24;
	private static final int LOGIN_INDEX_NON_MEMBER = 34;
	private static final int LOGIN_INDEX_TOO_MANY_ATTEMPTS = LoginLockout.LOGIN_INDEX_TOO_MANY_ATTEMPTS;

	private static final Set<Integer> FATAL_LOGIN_INDICES = Set.of(
			LOGIN_INDEX_AUTH_FAILURE,
			LOGIN_INDEX_INVALID_CREDENTIALS,
			LOGIN_INDEX_BANNED,
			LOGIN_INDEX_NON_MEMBER,
			LOGIN_INDEX_TOO_MANY_ATTEMPTS
	);

	private static final int DEFAULT_TIMEOUT_SECONDS = 30;
	private static final int MAX_TIMEOUT_SECONDS = 120;
	private static final int POLL_INTERVAL_MS = 600;
	private static final int LOGIN_STABILIZATION_MS = 3000;
	private static final int STABILIZATION_POLL_MS = 300;

	private final Client client;

	public LoginHandler(Gson gson, Client client) {
		super(gson);
		this.client = client;
	}

	@Override
	public String getPath() {
		return "/login";
	}

	@Override
	protected void handleRequest(HttpExchange exchange) throws IOException {
		String method = exchange.getRequestMethod().toUpperCase();

		if ("GET".equals(method)) {
			handleStatus(exchange);
		} else if ("POST".equals(method)) {
			handleLogin(exchange);
		} else {
			sendJson(exchange, 405, errorResponse("Use GET or POST"));
		}
	}

	private void handleStatus(HttpExchange exchange) throws IOException {
		sendJson(exchange, 200, buildStatusMap());
	}

	private Map<String, Object> buildStatusMap() {
		Map<String, Object> result = new LinkedHashMap<>();

		GameState gameState = client.getGameState();
		result.put("loggedIn", Microbot.isLoggedIn());
		result.put("gameState", gameState.name());
		result.put("loginAttemptActive", LoginManager.isLoginAttemptActive());
		long loginCooldownMs = LoginLockout.getInstance().remainingMillis();
		if (loginCooldownMs > 0) {
			result.put("loginCooldownMs", loginCooldownMs);
		}
		HopBudget hopBudget = HopBudget.getInstance();
		if (hopBudget.isEnabled()) {
			result.put("hopsAvailable", hopBudget.available());
			result.put("nextHopInMs", hopBudget.millisUntilHopAllowed());
		}

		if (Microbot.isLoggedIn()) {
			long durationMs = LoginManager.getLoginDuration().toMillis();
			result.put("loginDurationMs", durationMs);
		}

		if (gameState == GameState.LOGIN_SCREEN) {
			int loginIndex = client.getLoginIndex();
			result.put("loginIndex", loginIndex);
			String loginError = describeLoginIndex(loginIndex);
			if (loginError != null) {
				result.put("loginError", loginError);
			}
		}

		try {
			ConfigProfile profile = LoginManager.getActiveProfile();
			if (profile != null) {
				Map<String, Object> profileInfo = new LinkedHashMap<>();
				profileInfo.put("name", profile.getName());
				profileInfo.put("isMember", profile.isMember());
				profileInfo.put("selectedWorld", profile.getSelectedWorld());
				result.put("activeProfile", profileInfo);
			}
		} catch (Exception e) {
			log.debug("Failed to read active profile", e);
		}

		result.put("currentWorld", client.getWorld());

		return result;
	}

	private void handleLogin(HttpExchange exchange) throws IOException {
		if (Microbot.isLoggedIn()) {
			Map<String, Object> result = new LinkedHashMap<>();
			result.put("success", true);
			result.put("message", "Already logged in");
			result.put("currentWorld", client.getWorld());
			sendJson(exchange, 200, result);
			return;
		}

		if (LoginManager.isLoginAttemptActive()) {
			sendJson(exchange, 409, errorResponse("Login attempt already in progress"));
			return;
		}

		Map<String, Object> body = readJsonBody(exchange);

		int targetWorld = -1;
		boolean wait = true;
		int timeoutSeconds = DEFAULT_TIMEOUT_SECONDS;

		if (body != null) {
			Integer world = getIntField(body, "world");
			if (world != null) {
				targetWorld = world;
			}
			if (body.containsKey("wait")) {
				wait = Boolean.TRUE.equals(getBooleanField(body, "wait"));
			}
			Integer timeout = getIntField(body, "timeout");
			if (timeout != null) {
				timeoutSeconds = Math.min(timeout, MAX_TIMEOUT_SECONDS);
				if (timeoutSeconds <= 0) timeoutSeconds = DEFAULT_TIMEOUT_SECONDS;
			}
		}

		// The account this request logs in, and its profile by id (two profiles can share a name): the active profile can change while it waits.
		ConfigProfile profile = activeProfile();
		String account = profile == null ? null : profile.getName();
		long profileId = profile == null ? -1 : profile.getId();
		Optional<LoginOutcome> latched = LoginLatch.get(account);
		if (latched.isPresent()) {
			sendLatched(exchange, latched.get());
			return;
		}

		boolean loginInitiated;
		try {
			// Logs in only the profile read above, even if /profile switches it before the login starts.
			loginInitiated = LoginManager.login(profile, targetWorld);
		} catch (Exception e) {
			log.error("Login attempt failed", e);
			sendJson(exchange, 500, errorResponse("Login failed: " + e.getMessage()));
			return;
		}

		LoginManager.Refusal refusal = loginInitiated ? null : LoginManager.lastRefusal();
		if (refusal == LoginManager.Refusal.BUSY) {
			sendJson(exchange, 409, errorResponse("Login attempt already in progress"));
			return;
		}
		if (refusal == LoginManager.Refusal.INPUT_HELD) {
			sendJson(exchange, 409, errorResponse("Scripts are paused or the mouse/keyboard is in use - login waits until they are free"));
			return;
		}
		if (refusal == LoginManager.Refusal.PROFILE_CHANGED) {
			sendProfileChanged(exchange);
			return;
		}
		latched = LoginLatch.get(account);
		if (refusal == LoginManager.Refusal.LATCHED && latched.isPresent()) {
			sendLatched(exchange, latched.get());
			return;
		}

		if (!loginInitiated && LoginLockout.getInstance().isActive()) {
			sendLoginCooldown(exchange);
			return;
		}

		if (!loginInitiated) {
			Map<String, Object> result = new LinkedHashMap<>();
			result.put("success", false);
			result.put("message", "Login rejected - check that an active profile is configured and client is on the login screen");
			sendJson(exchange, 400, result);
			return;
		}

		if (!wait) {
			Map<String, Object> result = new LinkedHashMap<>();
			result.put("success", true);
			result.put("message", "Login initiated (not waiting for result)");
			if (targetWorld > 0) {
				result.put("world", targetWorld);
			}
			sendJson(exchange, 200, result);
			return;
		}

		LoginResult loginResult = waitForLoginResult(timeoutSeconds, account, profileId);
		if (loginResult == PROFILE_CHANGED) {
			sendProfileChanged(exchange);
			return;
		}
		latched = LoginLatch.get(account);
		if (!loginResult.success && latched.isPresent()) {
			sendLatched(exchange, latched.get());
			return;
		}

		if (!loginResult.success && LoginLockout.isLockoutLoginIndex(loginResult.loginIndex)) {
			LoginManager.checkLoginLockout();
			sendLoginCooldown(exchange);
			return;
		}

		Map<String, Object> result = new LinkedHashMap<>();
		result.put("success", loginResult.success);
		result.put("message", loginResult.message);
		result.put("currentWorld", client.getWorld());

		if (loginResult.loginIndex > 0) {
			result.put("loginIndex", loginResult.loginIndex);
			String errorDesc = describeLoginIndex(loginResult.loginIndex);
			if (errorDesc != null) {
				result.put("loginError", errorDesc);
			}
		}

		sendJson(exchange, loginResult.success ? 200 : 401, result);
	}

	private void sendLatched(HttpExchange exchange, LoginOutcome outcome) throws IOException {
		Map<String, Object> result = new LinkedHashMap<>();
		result.put("success", false);
		result.put("outcome", outcome.name());
		result.put("message", "Automatic logins stopped for this profile: "
			+ outcome.name().toLowerCase(Locale.ROOT).replace('_', ' ')
			+ " - fix the account, then press Load profile in the Microbot profile panel");
		if (client.getGameState() == GameState.LOGIN_SCREEN) {
			int loginIndex = client.getLoginIndex();
			result.put("loginIndex", loginIndex);
			String loginError = describeLoginIndex(loginIndex);
			if (loginError != null) {
				result.put("loginError", loginError);
			}
		}
		sendJson(exchange, 401, result);
	}

	private void sendProfileChanged(HttpExchange exchange) throws IOException {
		sendJson(exchange, 409, errorResponse("The active profile changed while the login was waiting"));
	}

	private void sendLoginCooldown(HttpExchange exchange) throws IOException {
		Map<String, Object> result = new LinkedHashMap<>();
		result.put("success", false);
		result.put("message", "Too many login attempts - login paused until the cooldown ends");
		result.put("loginIndex", LOGIN_INDEX_TOO_MANY_ATTEMPTS);
		result.put("loginCooldownMs", LoginLockout.getInstance().remainingMillis());
		sendJson(exchange, 429, result);
	}

	private static ConfigProfile activeProfile() {
		return Microbot.getConfigManager() != null ? LoginManager.getActiveProfile() : null;
	}

	private static long activeProfileId() {
		ConfigProfile active = activeProfile();
		return active == null ? -1 : active.getId();
	}

	LoginResult waitForLoginResult(int timeoutSeconds, String account, long profileId) {
		long deadline = System.currentTimeMillis() + (timeoutSeconds * 1000L);

		// The handler waits only after it saw the client logged out, so each logged-in read here is a login.
		while (System.currentTimeMillis() < deadline) {
			if (LoginLatch.get(account).isPresent()) {
				return LoginResult.fail("Automatic logins stopped for this profile", 0);
			}
			if (Microbot.isLoggedIn()) {
				// Logging in can switch to the account's default profile: accept it once, at this login.
				profileId = activeProfileId();
				LoginResult stable = waitForStableLogin(profileId);
				if (stable != null) {
					return stable;
				}
				continue; // dropped: watch from the profile this login left active
			}
			if (profileId != activeProfileId()) {
				return PROFILE_CHANGED;
			}

			GameState gs = client.getGameState();
			if (gs == GameState.LOGIN_SCREEN) {
				int idx = client.getLoginIndex();
				if (FATAL_LOGIN_INDICES.contains(idx)) {
					String desc = describeLoginIndex(idx);
					return LoginResult.fail("Login failed: " + desc, idx);
				}
			}

			try {
				Thread.sleep(POLL_INTERVAL_MS);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return LoginResult.fail("Login interrupted", 0);
			}
		}

		return LoginResult.fail("Login timed out after " + timeoutSeconds + "s", 0);
	}

	private LoginResult waitForStableLogin(long profileId) {
		long stabilizeDeadline = System.currentTimeMillis() + LOGIN_STABILIZATION_MS;

		while (System.currentTimeMillis() < stabilizeDeadline) {
			if (!Microbot.isLoggedIn()) {
				GameState gs = client.getGameState();
				if (gs == GameState.LOGIN_SCREEN) {
					int idx = client.getLoginIndex();
					if (FATAL_LOGIN_INDICES.contains(idx)) {
						String desc = describeLoginIndex(idx);
						return LoginResult.fail("Login failed: " + desc, idx);
					}
				}
				return null;
			}
			// A switch while staying logged in is the user's, not the login's.
			if (profileId != activeProfileId()) {
				return PROFILE_CHANGED;
			}

			try {
				Thread.sleep(STABILIZATION_POLL_MS);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return LoginResult.fail("Login interrupted", 0);
			}
		}

		return LoginResult.ok("Login successful");
	}

	private static String describeLoginIndex(int loginIndex) {
		switch (loginIndex) {
			case LOGIN_INDEX_AUTH_FAILURE:
				return "Wrong username or password";
			case LOGIN_INDEX_INVALID_CREDENTIALS:
				return "Authenticator code needed";
			case LOGIN_INDEX_BANNED:
				return "Account is banned";
			case LOGIN_INDEX_DISCONNECTED:
				return "Disconnected from server";
			case LOGIN_INDEX_NON_MEMBER:
				return "Non-member account cannot login to members world";
			case LOGIN_INDEX_TOO_MANY_ATTEMPTS:
				return "Too many login attempts - wait before retrying";
			default:
				return null;
		}
	}

	static final LoginResult PROFILE_CHANGED = LoginResult.fail("The active profile changed", 0);

	static class LoginResult {
		final boolean success;
		final String message;
		final int loginIndex;

		LoginResult(boolean success, String message, int loginIndex) {
			this.success = success;
			this.message = message;
			this.loginIndex = loginIndex;
		}

		static LoginResult ok(String message) {
			return new LoginResult(true, message, 0);
		}

		static LoginResult fail(String message, int loginIndex) {
			return new LoginResult(false, message, loginIndex);
		}
	}
}
