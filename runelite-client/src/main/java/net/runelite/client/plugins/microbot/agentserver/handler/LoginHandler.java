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
import net.runelite.client.plugins.microbot.util.security.LoginStatus;

import java.io.IOException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Slf4j
public class LoginHandler extends AgentHandler {

	private static final int LOGIN_INDEX_AUTH_FAILURE = 3;
	private static final int LOGIN_INDEX_INVALID_CREDENTIALS = 4;
	private static final int LOGIN_INDEX_BANNED = 14;
	private static final int LOGIN_INDEX_DISCONNECTED = 24;
	private static final int LOGIN_INDEX_NON_MEMBER = 34;
	private static final int LOGIN_INDEX_TOO_MANY_ATTEMPTS = LoginLockout.LOGIN_INDEX_TOO_MANY_ATTEMPTS;

	private static final int DEFAULT_TIMEOUT_SECONDS = 30;
	private static final int MAX_TIMEOUT_SECONDS = 120;
	private static final String LOGIN_FAILED = "Login failed - see the client log";
	private static final String PROFILE_CHANGED_MESSAGE = "The active profile changed while the login was waiting";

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

		// One client-thread read, so the reply describes a single moment of game state.
		ClientSnapshot snapshot = Microbot.getClientThread()
			.runOnClientThreadOptional(() -> new ClientSnapshot(client.getGameState(), client.getLoginIndex(), client.getWorld()))
			.orElse(ClientSnapshot.UNAVAILABLE);
		GameState gameState = snapshot.gameState;
		result.put("loggedIn", gameState == GameState.LOGGED_IN);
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

		if (gameState == GameState.LOGGED_IN) {
			long durationMs = LoginManager.getLoginDuration().toMillis();
			result.put("loginDurationMs", durationMs);
		}

		if (gameState == GameState.LOGIN_SCREEN) {
			int loginIndex = snapshot.loginIndex;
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

		result.put("currentWorld", snapshot.world);

		return result;
	}

	private static final class ClientSnapshot {
		static final ClientSnapshot UNAVAILABLE = new ClientSnapshot(GameState.UNKNOWN, -1, -1);

		final GameState gameState;
		final int loginIndex;
		final int world;

		ClientSnapshot(GameState gameState, int loginIndex, int world) {
			this.gameState = gameState;
			this.loginIndex = loginIndex;
			this.world = world;
		}
	}

	private void handleLogin(HttpExchange exchange) throws IOException {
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

		if (wait) {
			// Also when already logged in: the welcome screen still has to clear before the account is ready.
			LoginStatus status;
			long startedAt = System.currentTimeMillis();
			try {
				status = LoginManager.loginUntilReady(targetWorld, Duration.ofSeconds(timeoutSeconds));
			} catch (Exception e) {
				log.error("Login attempt failed", e);
				status = new LoginStatus(LoginOutcome.ERROR, LOGIN_FAILED, -1, -1, System.currentTimeMillis() - startedAt);
			}
			sendStatus(exchange, status);
			return;
		}

		if (Microbot.isLoggedIn()) {
			Map<String, Object> result = new LinkedHashMap<>();
			result.put("success", true);
			result.put("message", "Already logged in");
			result.put("currentWorld", Microbot.getClientThread().runOnClientThreadOptional(client::getWorld).orElse(-1));
			sendJson(exchange, 200, result);
			return;
		}

		if (LoginManager.isLoginAttemptActive()) {
			sendJson(exchange, 409, errorResponse("Login attempt already in progress"));
			return;
		}

		// The account this request logs in, by profile (two profiles can share a name): the active profile can change before the login starts.
		ConfigProfile profile = activeProfile();
		String account = profile == null ? null : profile.getName();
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
			sendJson(exchange, 500, errorResponse(LOGIN_FAILED));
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
			sendLoginCooldown(exchange, null);
			return;
		}

		if (!loginInitiated) {
			Map<String, Object> result = new LinkedHashMap<>();
			result.put("success", false);
			result.put("message", "Login rejected - check that an active profile is configured and client is on the login screen");
			sendJson(exchange, 400, result);
			return;
		}

		Map<String, Object> result = new LinkedHashMap<>();
		result.put("success", true);
		result.put("message", "Login initiated (not waiting for result)");
		if (targetWorld > 0) {
			result.put("world", targetWorld);
		}
		sendJson(exchange, 200, result);
	}

	/** The reply for a waited login: callers branch on {@code outcome}. */
	private void sendStatus(HttpExchange exchange, LoginStatus status) throws IOException {
		LoginOutcome outcome = status.getOutcome();
		if (outcome.needsPerson()) {
			sendLatched(exchange, outcome, status);
			return;
		}
		if (outcome == LoginOutcome.LOCKED_OUT) {
			LoginManager.checkLoginLockout();
			sendLoginCooldown(exchange, status);
			return;
		}
		if (outcome == LoginOutcome.ERROR && LoginManager.PROFILE_CHANGED.equals(status.getMessage())) {
			sendProfileChanged(exchange, status);
			return;
		}
		Map<String, Object> result = new LinkedHashMap<>();
		result.put("success", status.isReady());
		result.put("message", status.getMessage());
		putTyped(result, status);
		if (status.hasLoginIndex()) {
			result.put("loginIndex", status.getLoginIndex());
			String loginError = describeLoginIndex(status.getLoginIndex());
			if (loginError != null) {
				result.put("loginError", loginError);
			}
		}
		sendJson(exchange, httpStatus(outcome), result);
	}

	private static int httpStatus(LoginOutcome outcome) {
		switch (outcome) {
			case READY:
				return 200;
			case BUSY:
			case PAUSED:
			case WRONG_WORLD:
				return 409;
			case WORLD_NOT_ALLOWED:
			case NO_PROFILE:
				return 400;
			case LOCKED_OUT:
				return 429;
			case ERROR:
				return 500;
			default:
				return 401; // TIMED_OUT, MEMBERS_WORLD, DISCONNECTED and the answers only a person can fix
		}
	}

	// The typed fields every waited reply carries.
	private void putTyped(Map<String, Object> result, LoginStatus status) {
		result.put("outcome", status.getOutcome().name());
		result.put("retryable", status.getOutcome().retryable());
		result.put("currentWorld", status.getWorld() > 0 ? status.getWorld()
			: Microbot.getClientThread().runOnClientThreadOptional(client::getWorld).orElse(-1));
		result.put("elapsedMs", status.getElapsedMs());
	}

	private void sendLatched(HttpExchange exchange, LoginOutcome outcome) throws IOException {
		sendLatched(exchange, outcome, null);
	}

	// status: the waited login's result, for its typed fields; null for wait:false.
	private void sendLatched(HttpExchange exchange, LoginOutcome outcome, LoginStatus status) throws IOException {
		Map<String, Object> result = new LinkedHashMap<>();
		result.put("success", false);
		result.put("outcome", outcome.name());
		result.put("message", "Automatic logins stopped for this profile: "
			+ outcome.name().toLowerCase(Locale.ROOT).replace('_', ' ')
			+ " - fix the account, then press Load profile in the Microbot profile panel");
		if (status != null) {
			putTyped(result, status);
		}
		int loginIndex = Microbot.getClientThread().runOnClientThreadOptional(
			() -> client.getGameState() == GameState.LOGIN_SCREEN ? client.getLoginIndex() : -1).orElse(-1);
		if (loginIndex >= 0) {
			result.put("loginIndex", loginIndex);
			String loginError = describeLoginIndex(loginIndex);
			if (loginError != null) {
				result.put("loginError", loginError);
			}
		}
		sendJson(exchange, 401, result);
	}

	private void sendProfileChanged(HttpExchange exchange) throws IOException {
		sendJson(exchange, 409, errorResponse(PROFILE_CHANGED_MESSAGE));
	}

	private void sendProfileChanged(HttpExchange exchange, LoginStatus status) throws IOException {
		Map<String, Object> result = new LinkedHashMap<>();
		result.put("success", false);
		result.put("message", PROFILE_CHANGED_MESSAGE);
		putTyped(result, status);
		sendJson(exchange, 409, result);
	}

	// status: the waited login's result, for its typed fields; null for wait:false.
	private void sendLoginCooldown(HttpExchange exchange, LoginStatus status) throws IOException {
		Map<String, Object> result = new LinkedHashMap<>();
		result.put("success", false);
		result.put("message", "Too many login attempts - login paused until the cooldown ends");
		if (status != null) {
			putTyped(result, status);
		}
		result.put("loginIndex", LOGIN_INDEX_TOO_MANY_ATTEMPTS);
		result.put("loginCooldownMs", LoginLockout.getInstance().remainingMillis());
		sendJson(exchange, 429, result);
	}

	private static ConfigProfile activeProfile() {
		return Microbot.getConfigManager() != null ? LoginManager.getActiveProfile() : null;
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
}
