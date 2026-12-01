package net.runelite.client.plugins.microbot.util.security;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.google.gson.Gson;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import net.runelite.api.GameState;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.ConfigProfile;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.agentserver.handler.LoginHandler;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.slf4j.LoggerFactory;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class LoginLatchTest extends LoginManagerTestBase {
    // What Hooks.error receives when the Jagex session has expired, as built by the client and as seen in a live log.
    private static final String EXPIRED_401 = "Login authentication error. Response code: 401 Error servicing REST query: auth.runescape.com Response body: ";
    private static final String LIVE_LOG_401 = "Login authentication error. Response code: 401 Unauthorized Response body: ";

    private void submit(String account) {
        assertTrue(LoginManager.login(account, "", 301));
        assertTrue(LoginManager.isSubmitted());
    }

    /** Submits a login for "user", lets the game answer with the raw login screen index, and returns the latch. */
    private Optional<LoginOutcome> latchAfterAnswer(int loginIndex) {
        LoginLatch.clearAll();
        passThrottle();
        submit("user");
        LoginManager.onAnswer(LoginManager.currentTurnToken(), LoginIndex.of(loginIndex));
        return LoginLatch.get("user");
    }

    private void activeProfile(String name) {
        ConfigManager configManager = mock(ConfigManager.class);
        ConfigProfile profile = mock(ConfigProfile.class);
        when(profile.getName()).thenReturn(name);
        when(configManager.getProfile()).thenReturn(profile);
        when(Microbot.getConfigManager()).thenReturn(configManager);
    }

    @Test public void answersOnlyAPersonCanFixLatchTheAccount() {
        assertEquals(Optional.of(LoginOutcome.BAD_CREDENTIALS), latchAfterAnswer(3));
        assertEquals(Optional.of(LoginOutcome.AUTHENTICATOR_REQUIRED), latchAfterAnswer(4));
        assertEquals(Optional.of(LoginOutcome.BANNED), latchAfterAnswer(14));
    }

    @Test public void answersARetryCanFixDoNotLatch() {
        assertEquals(Optional.empty(), latchAfterAnswer(24)); // disconnected
        assertEquals(Optional.empty(), latchAfterAnswer(33)); // too many attempts, handled by LoginLockout
        assertEquals(Optional.empty(), latchAfterAnswer(34)); // members world
    }

    @Test public void authenticatorScreenLatchesTheAccount() {
        submit("user");

        LoginManager.markLoggedOut(GameState.LOGIN_SCREEN_AUTHENTICATOR, null);

        assertEquals(Optional.of(LoginOutcome.AUTHENTICATOR_REQUIRED), LoginLatch.get("user"));
    }

    @Test public void auth401DuringALoginLatchesSessionExpiredAndEndsTheTurn() {
        for (String error : new String[] {EXPIRED_401, LIVE_LOG_401}) {
            LoginLatch.clearAll();
            passThrottle();
            submit("user");

            LoginManager.onClientError(error);

            assertEquals(error, Optional.of(LoginOutcome.SESSION_EXPIRED), LoginLatch.get("user"));
            assertEquals(0, LoginManager.currentTurnToken());
        }
    }

    @Test public void auth401AfterTheFirstEnterLatchesBeforeTheSubmit() {
        // a Jagex "Play Now" login starts on the Enter that opens the form
        doAnswer(call -> {
            LoginManager.onClientError(EXPIRED_401);
            return null;
        }).when(client).setUsername("user");

        assertFalse(LoginManager.login("user", "", 301));

        assertEquals(Optional.of(LoginOutcome.SESSION_EXPIRED), LoginLatch.get("user"));
        assertEquals(0, LoginManager.currentTurnToken());
    }

    @Test public void onlyAnAuth401Latches() {
        submit("user");

        LoginManager.onClientError("Something else broke. Response code: 401");
        LoginManager.onClientError(EXPIRED_401.replace("401", "403"));
        LoginManager.onClientError(EXPIRED_401.replace("401", "400"));

        assertFalse(LoginLatch.get("user").isPresent());
        assertTrue(LoginManager.isSubmitted());
    }

    @Test public void auth401WithNoLoginOrAfterASuccessfulOneIsIgnored() {
        LoginManager.onClientError(EXPIRED_401);
        submit("user");
        gameState.set(GameState.LOGGED_IN);
        LoginManager.markLoggedIn();

        LoginManager.onClientError(EXPIRED_401);

        assertFalse(LoginLatch.get("user").isPresent());
    }

    @Test public void late401JustAfterTheAnswerLatches() {
        submit("user");
        LoginManager.onAnswer(LoginManager.currentTurnToken(), LoginIndex.DISCONNECTED);
        now.addAndGet(4_000L);

        LoginManager.onClientError(EXPIRED_401);

        assertEquals(Optional.of(LoginOutcome.SESSION_EXPIRED), LoginLatch.get("user"));
    }

    @Test public void late401ThatCouldBelongToAnotherAccountLatchesNothing() {
        submit("other");
        LoginManager.onAnswer(LoginManager.currentTurnToken(), LoginIndex.DISCONNECTED);
        passThrottle();
        submit("user");

        LoginManager.onClientError(EXPIRED_401);

        assertFalse(LoginLatch.get("other").isPresent());
        assertFalse(LoginLatch.get("user").isPresent());
        assertTrue(LoginManager.isSubmitted());

        now.addAndGet(6_000L);
        LoginManager.onClientError(EXPIRED_401);

        assertEquals(Optional.of(LoginOutcome.SESSION_EXPIRED), LoginLatch.get("user"));
        assertFalse(LoginLatch.get("other").isPresent());
    }

    @Test public void late401DuringARetryOfTheSameAccountLatches() {
        submit("user");
        LoginManager.onAnswer(LoginManager.currentTurnToken(), LoginIndex.DISCONNECTED);
        passThrottle();
        submit("user");

        LoginManager.onClientError(EXPIRED_401);

        assertEquals(Optional.of(LoginOutcome.SESSION_EXPIRED), LoginLatch.get("user"));
        assertEquals(0, LoginManager.currentTurnToken());
    }

    @Test public void latchedAccountLoginIsRefusedWithoutClicks() {
        LoginLatch.set("user", LoginOutcome.BANNED);

        assertFalse(LoginManager.login("user", "", 301));

        assertEquals(LoginManager.Refusal.LATCHED, LoginManager.lastRefusal());
        assertEquals(0, enterPresses.get());
        verify(mouse, never()).click(anyInt(), anyInt());
        verify(client, never()).setUsername(anyString());
    }

    @Test public void latchSetJustBeforeTheTurnIsClaimedRefusesWithoutInput() {
        // the latch lands after login()'s first check, while the turn is being claimed
        LoginManager.nowMillis = () -> {
            LoginLatch.set("user", LoginOutcome.SESSION_EXPIRED);
            return now.get();
        };

        assertFalse(LoginManager.login("user", "", 301));

        assertEquals(LoginManager.Refusal.LATCHED, LoginManager.lastRefusal());
        assertEquals(0, LoginManager.currentTurnToken());
        assertEquals(0, enterPresses.get());
        verify(client, never()).setUsername(anyString());
    }

    @Test public void late401AfterAPersonClearsTheLatchDoesNotLatchAgain() {
        submit("user");
        LoginManager.onAnswer(LoginManager.currentTurnToken(), LoginIndex.BAD_CREDENTIALS);

        LoginManager.clearLatch("user"); // Load profile pressed in the profile panel
        now.addAndGet(1_000L);
        LoginManager.onClientError(EXPIRED_401);

        assertFalse(LoginLatch.get("user").isPresent());
    }

    @Test public void successfulLoginClearsOnlyThatAccount() {
        LoginLatch.set("user", LoginOutcome.SESSION_EXPIRED);
        submit("other");
        LoginLatch.set("other", LoginOutcome.BAD_CREDENTIALS);
        gameState.set(GameState.LOGGED_IN);

        LoginManager.markLoggedIn();

        assertFalse(LoginLatch.get("other").isPresent());
        assertEquals(Optional.of(LoginOutcome.SESSION_EXPIRED), LoginLatch.get("user"));
    }

    /** Feeds game states to LoginManager in the order MicrobotPlugin does. */
    private void pass(GameState... states) {
        for (GameState state : states) {
            gameState.set(state);
            if (state == GameState.LOGGED_IN && LoginManager.getLastKnownGameState() != GameState.LOGGED_IN) {
                LoginManager.markLoggedIn();
            }
            LoginManager.setLastKnownGameState(state);
        }
    }

    @Test public void onlyALoginByHandClearsTheActiveProfilesLatch() {
        pass(GameState.LOGGED_IN);
        activeProfile("user"); // switched to a stopped profile while logged in
        LoginLatch.set("user", LoginOutcome.BAD_CREDENTIALS);

        pass(GameState.HOPPING, GameState.LOGGING_IN, GameState.LOADING, GameState.LOGGED_IN);
        pass(GameState.CONNECTION_LOST, GameState.LOGGING_IN, GameState.LOGGED_IN);
        assertEquals(Optional.of(LoginOutcome.BAD_CREDENTIALS), LoginLatch.get("user"));

        pass(GameState.LOGIN_SCREEN, GameState.LOGGING_IN, GameState.LOGGED_IN);
        assertFalse(LoginLatch.get("user").isPresent());
    }

    /** Posts {@code body} to /login and returns the status code and response body. */
    private String postLogin(String body, AtomicReference<Integer> status) throws Exception {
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

    @Test public void loginEndpointAnswers401ForALatchedProfile() throws Exception {
        activeProfile("User"); // the latch ignores case
        LoginLatch.set("user", LoginOutcome.BAD_CREDENTIALS);
        loginIndex.set(3);
        AtomicReference<Integer> status = new AtomicReference<>();

        String body = postLogin("{}", status);

        assertEquals(Integer.valueOf(401), status.get());
        assertTrue(body, body.contains("\"outcome\":\"BAD_CREDENTIALS\""));
        assertTrue(body, body.contains("\"loginIndex\":3"));
        assertTrue(body, body.contains("\"loginError\""));
        assertTrue(body, body.contains("fix the account, then press Load profile in the Microbot profile panel"));
        verify(client, never()).setUsername(anyString());
    }

    @Test public void loginEndpointAnswers401WhenTheLatchAppearsAfterItsCheckOrWhileWaiting() throws Exception {
        Optional<LoginOutcome> latched = Optional.of(LoginOutcome.SESSION_EXPIRED);
        try (MockedStatic<LoginManager> loginManager = mockStatic(LoginManager.class)) {
            // refused: the latch was set between the handler's check and LoginManager's
            loginManager.when(LoginManager::latchedForActiveProfile).thenReturn(Optional.empty(), latched);
            loginManager.when(LoginManager::lastRefusal).thenReturn(LoginManager.Refusal.LATCHED);
            AtomicReference<Integer> status = new AtomicReference<>();
            String body = postLogin("{}", status);
            assertEquals(Integer.valueOf(401), status.get());
            assertTrue(body, body.contains("\"outcome\":\"SESSION_EXPIRED\""));

            // submitted: the game's answer latches the profile while the handler waits for the result
            loginManager.when(LoginManager::latchedForActiveProfile).thenReturn(Optional.empty(), latched);
            loginManager.when(LoginManager::login).thenReturn(true);
            status.set(null);
            body = postLogin("{\"timeout\":5}", status);
            assertEquals(Integer.valueOf(401), status.get());
            assertTrue(body, body.contains("\"outcome\":\"SESSION_EXPIRED\""));
        }
    }

    @Test public void latchLogHasNoAccountName() {
        Logger logger = (Logger) LoggerFactory.getLogger(LoginLatch.class);
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        try {
            submit("user");
            LoginManager.onClientError(EXPIRED_401);
        } finally {
            logger.detachAppender(logs);
        }

        assertEquals(1, logs.list.size());
        String line = logs.list.get(0).getFormattedMessage();
        assertTrue(line, line.startsWith("Automatic logins stopped for this profile: "));
        assertFalse(line, line.toLowerCase().contains("user"));
    }
}
