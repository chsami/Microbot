package net.runelite.client.plugins.microbot.agentserver.handler;

import com.google.gson.Gson;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.util.security.LoginManager;
import net.runelite.client.plugins.microbot.util.security.LoginOutcome;
import net.runelite.client.plugins.microbot.util.security.LoginStatus;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** /login replies, on the test thread so the static LoginManager stubs apply (LoginHandlerTest runs a real server). */
public class LoginHandlerReplyTest {
	private MockedStatic<LoginManager> loginManager;
	private Client client;
	private final AtomicReference<Integer> status = new AtomicReference<>();
	private Object previousClientThread;

	@Before
	public void setUp() throws Exception {
		// The handler reads game state through the client thread; run those reads inline.
		ClientThread clientThread = mock(ClientThread.class);
		when(clientThread.runOnClientThreadOptional(any())).thenAnswer(call ->
			Optional.ofNullable(((Callable<?>) call.getArgument(0)).call()));
		previousClientThread = swapClientThread(clientThread);
		AgentHandler.setTokenSupplier(null);
		loginManager = mockStatic(LoginManager.class);
		client = mock(Client.class);
		when(client.getGameState()).thenReturn(GameState.LOGIN_SCREEN);
		when(client.getWorld()).thenReturn(301);
	}

	private static Object swapClientThread(Object value) throws Exception {
		Field field = Microbot.class.getDeclaredField("clientThread");
		field.setAccessible(true);
		Object previous = field.get(null);
		field.set(null, value);
		return previous;
	}

	@After
	public void tearDown() throws Exception {
		swapClientThread(previousClientThread);
		loginManager.close();
		AgentHandler.setTokenSupplier(null);
	}

	private void untilReadyReturns(LoginOutcome outcome, String message, int loginIndex, int world) {
		loginManager.when(() -> LoginManager.loginUntilReady(anyInt(), any(Duration.class)))
			.thenReturn(new LoginStatus(outcome, message, loginIndex, world, 1234));
	}

	private String post(String body) throws Exception {
		ByteArrayOutputStream response = new ByteArrayOutputStream();
		HttpExchange exchange = mock(HttpExchange.class);
		Headers requestHeaders = new Headers();
		requestHeaders.add("Host", "127.0.0.1:8081");
		when(exchange.getRequestHeaders()).thenReturn(requestHeaders);
		when(exchange.getResponseHeaders()).thenReturn(new Headers());
		when(exchange.getRequestURI()).thenReturn(URI.create("/login"));
		when(exchange.getRequestMethod()).thenReturn("POST");
		when(exchange.getRequestBody()).thenReturn(new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)));
		when(exchange.getResponseBody()).thenReturn(response);
		doAnswer(call -> {
			status.set(call.getArgument(0));
			return null;
		}).when(exchange).sendResponseHeaders(anyInt(), anyLong());
		new LoginHandler(new Gson(), client).handle(exchange);
		return response.toString(StandardCharsets.UTF_8);
	}

	@Test
	public void readyIs200WithOutcome() throws Exception {
		untilReadyReturns(LoginOutcome.READY, "Logged in", -1, 302);

		String body = post("{\"world\":302,\"timeout\":40}");

		assertEquals(Integer.valueOf(200), status.get());
		assertTrue(body, body.contains("\"success\":true"));
		assertTrue(body, body.contains("\"outcome\":\"READY\""));
		assertTrue(body, body.contains("\"retryable\":false"));
		assertTrue(body, body.contains("\"currentWorld\":302"));
		assertTrue(body, body.contains("\"elapsedMs\":1234"));
		assertFalse(body, body.contains("loginIndex"));
		loginManager.verify(() -> LoginManager.loginUntilReady(302, Duration.ofSeconds(40)));
	}

	@Test
	public void worldNotAllowedIs400() throws Exception {
		untilReadyReturns(LoginOutcome.WORLD_NOT_ALLOWED, "World 302 is a members world", -1, 301);
		String body = post("{\"world\":302}");
		assertEquals(Integer.valueOf(400), status.get());
		assertTrue(body, body.contains("\"retryable\":false"));
	}

	@Test
	public void noProfileIs400() throws Exception {
		untilReadyReturns(LoginOutcome.NO_PROFILE, "No active profile", -1, 301);
		post("{}");
		assertEquals(Integer.valueOf(400), status.get());
	}

	@Test
	public void wrongWorldIs409() throws Exception {
		untilReadyReturns(LoginOutcome.WRONG_WORLD, "Logged in on world 301", -1, 301);
		String body = post("{\"world\":302}");
		assertEquals(Integer.valueOf(409), status.get());
		assertTrue(body, body.contains("\"outcome\":\"WRONG_WORLD\""));
	}

	@Test
	public void busyAndPausedAre409() throws Exception {
		untilReadyReturns(LoginOutcome.BUSY, "Login attempt already in progress", -1, 301);
		post("{}");
		assertEquals(Integer.valueOf(409), status.get());
		untilReadyReturns(LoginOutcome.PAUSED, "paused", -1, 301);
		post("{}");
		assertEquals(Integer.valueOf(409), status.get());
	}

	@Test
	public void timeoutStays401() throws Exception {
		untilReadyReturns(LoginOutcome.TIMED_OUT, "Login timed out after 30s", 2, 301);
		String body = post("{}");
		assertEquals(Integer.valueOf(401), status.get());
		assertTrue(body, body.contains("\"retryable\":true"));
		assertTrue(body, body.contains("\"outcome\":\"TIMED_OUT\""));
	}

	@Test
	public void lockoutStays429WithCooldown() throws Exception {
		untilReadyReturns(LoginOutcome.LOCKED_OUT, "locked out", 33, 301);
		String body = post("{}");
		assertEquals(Integer.valueOf(429), status.get());
		assertTrue(body, body.contains("loginCooldownMs"));
		assertTrue(body, body.contains("\"outcome\":\"LOCKED_OUT\""));
		assertTrue(body, body.contains("\"retryable\":true"));
		assertTrue(body, body.contains("\"elapsedMs\":1234"));
		loginManager.verify(LoginManager::checkLoginLockout);
	}

	@Test
	public void needsPersonOutcomeUsesTheLatchedReply() throws Exception {
		untilReadyReturns(LoginOutcome.BAD_CREDENTIALS, "bad credentials", 3, 301);
		String body = post("{}");
		assertEquals(Integer.valueOf(401), status.get());
		assertTrue(body, body.contains("\"outcome\":\"BAD_CREDENTIALS\""));
		assertTrue(body, body.contains("press Load profile in the Microbot profile panel"));
		assertTrue(body, body.contains("\"retryable\":false"));
		assertTrue(body, body.contains("\"currentWorld\":301"));
		assertTrue(body, body.contains("\"elapsedMs\":1234"));
	}

	@Test
	public void profileChangedWhileWaitingIs409() throws Exception {
		untilReadyReturns(LoginOutcome.ERROR, LoginManager.PROFILE_CHANGED, -1, 301);
		String body = post("{}");
		assertEquals(Integer.valueOf(409), status.get());
		assertTrue(body, body.contains("active profile changed"));
		assertTrue(body, body.contains("\"outcome\":\"ERROR\""));
		assertTrue(body, body.contains("\"retryable\":true"));
		assertTrue(body, body.contains("\"currentWorld\":301"));
		assertTrue(body, body.contains("\"elapsedMs\":1234"));
	}

	@Test
	public void errorIs500() throws Exception {
		untilReadyReturns(LoginOutcome.ERROR, "login not submitted", -1, 301);
		post("{}");
		assertEquals(Integer.valueOf(500), status.get());
	}

	@Test
	public void waitTrueWhileLoggedInStillDelegates() throws Exception {
		untilReadyReturns(LoginOutcome.READY, "Logged in", -1, 301);
		try (MockedStatic<Microbot> microbot = mockStatic(Microbot.class)) {
			microbot.when(Microbot::isLoggedIn).thenReturn(true);
			post("{}");
		}
		assertEquals(Integer.valueOf(200), status.get());
		// logged in is not "Already logged in": the welcome screen still has to clear
		loginManager.verify(() -> LoginManager.loginUntilReady(anyInt(), any(Duration.class)));
	}

	@Test
	public void waitFalseBusyIs409Immediately() throws Exception {
		loginManager.when(LoginManager::isLoginAttemptActive).thenReturn(true);
		String body = post("{\"wait\":false}");
		assertEquals(Integer.valueOf(409), status.get());
		assertTrue(body, body.contains("already in progress"));
		loginManager.verify(() -> LoginManager.loginUntilReady(anyInt(), any(Duration.class)), never());
	}

	@Test
	public void waitFalsePausedIs409Immediately() throws Exception {
		loginManager.when(LoginManager::lastRefusal).thenReturn(LoginManager.Refusal.INPUT_HELD);
		String body = post("{\"wait\":false}");
		assertEquals(Integer.valueOf(409), status.get());
		assertTrue(body, body.contains("paused"));
		loginManager.verify(() -> LoginManager.loginUntilReady(anyInt(), any(Duration.class)), never());
	}

	@Test
	public void exceptionTextNotSent() throws Exception {
		loginManager.when(() -> LoginManager.loginUntilReady(anyInt(), any(Duration.class)))
			.thenThrow(new IllegalStateException("secret detail"));
		String body = post("{}");
		assertEquals(Integer.valueOf(500), status.get());
		assertFalse(body, body.contains("secret detail"));
		assertTrue(body, body.contains("Login failed - see the client log"));
		assertTrue(body, body.contains("\"outcome\":\"ERROR\""));
		assertTrue(body, body.contains("\"retryable\":true"));
		assertTrue(body, body.contains("\"currentWorld\":301"));
		assertTrue(body, body.contains("\"elapsedMs\""));

		loginManager.when(() -> LoginManager.login(any(), anyInt())).thenThrow(new IllegalStateException("secret detail"));
		body = post("{\"wait\":false}");
		assertEquals(Integer.valueOf(500), status.get());
		assertFalse(body, body.contains("secret detail"));
		assertTrue(body, body.contains("Login failed - see the client log"));
		assertFalse("wait:false is unchanged: " + body, body.contains("outcome"));
	}

	@Test
	public void loginIndexAndErrorStillSent() throws Exception {
		untilReadyReturns(LoginOutcome.MEMBERS_WORLD, "members world", 34, 302);
		String body = post("{\"world\":302}");
		assertEquals(Integer.valueOf(401), status.get());
		assertTrue(body, body.contains("\"loginIndex\":34"));
		assertTrue(body, body.contains("\"loginError\""));
		assertTrue(body, body.contains("\"outcome\":\"MEMBERS_WORLD\""));
	}
}
