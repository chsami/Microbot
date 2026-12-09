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

    @Test public void auth401BeforeTheFirstEnterIsNotThisLoginsAnswer() {
        // only a login that pressed Enter can be answered
        when(client.getLauncherDisplayName()).thenAnswer(call -> {
            LoginManager.onClientError(EXPIRED_401);
            return null;
        });

        assertTrue(LoginManager.login("user", "", 301));

        assertFalse(LoginLatch.get("user").isPresent());
        assertEquals(3, enterPresses.get());
    }

    @Test public void auth401AfterTheFirstEnterLatchesBeforeTheSubmit() {
        // a Jagex "Play Now" login starts on the Enter that opens the form
        doAnswer(call -> {
            LoginManager.onClientError(EXPIRED_401);
            return null;
        }).when(client).setUsername("user");

        assertTrue(LoginManager.login("user", "", 301)); // the first Enter submitted it

        assertEquals(Optional.of(LoginOutcome.SESSION_EXPIRED), LoginLatch.get("user"));
        assertEquals(0, LoginManager.currentTurnToken());
        assertEquals(1, enterPresses.get());
    }

    @Test public void auth401BetweenTheTwoEntersStopsTheSecond() {
        onEnter = () -> {
            if (enterPresses.get() == 2) {
                LoginManager.onClientError(EXPIRED_401);
            }
        };

        assertTrue(LoginManager.login("user", "", 301));

        assertEquals(Optional.of(LoginOutcome.SESSION_EXPIRED), LoginLatch.get("user"));
        assertEquals(2, enterPresses.get());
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
        activeProfile("user");
        ConfigProfile profile = Microbot.getConfigManager().getProfile();
        try (MockedStatic<LoginManager> loginManager = mockStatic(LoginManager.class)) {
            loginManager.when(LoginManager::getActiveProfile).thenReturn(profile);
            // refused: the latch was set between the handler's check and LoginManager's
            loginManager.when(() -> LoginManager.login(any(), anyInt())).thenAnswer(call -> {
                LoginLatch.set("user", LoginOutcome.SESSION_EXPIRED);
                return false;
            });
            loginManager.when(LoginManager::lastRefusal).thenReturn(LoginManager.Refusal.LATCHED);
            AtomicReference<Integer> status = new AtomicReference<>();
            String body = postLogin("{\"wait\":false}", status);
            assertEquals(Integer.valueOf(401), status.get());
            assertTrue(body, body.contains("\"outcome\":\"SESSION_EXPIRED\""));
        }

        // submitted: Jagex's 401 latches the requested account while loginUntilReady waits for the result
        LoginLatch.clearAll();
        onEnter = () -> LoginManager.onClientError(EXPIRED_401);
        AtomicReference<Integer> status = new AtomicReference<>();
        String body = postLogin("{\"timeout\":5}", status);
        assertEquals(Integer.valueOf(401), status.get());
        assertTrue(body, body.contains("\"outcome\":\"SESSION_EXPIRED\""));
        assertTrue(enterPresses.get() > 0);
    }

    private static ConfigProfile profile(long id, String name) {
        ConfigProfile profile = mock(ConfigProfile.class);
        when(profile.getId()).thenReturn(id);
        when(profile.getName()).thenReturn(name);
        return profile;
    }

    /** Posts /login while the active profile is {@code requested} at the start and {@code later} after. */
    private int postLoginWhileTheProfileChanges(ConfigProfile requested, ConfigProfile later, AtomicReference<String> body) throws Exception {
        ConfigManager configManager = mock(ConfigManager.class);
        when(configManager.getProfile()).thenReturn(requested, later);
        when(Microbot.getConfigManager()).thenReturn(configManager);
        AtomicReference<Integer> status = new AtomicReference<>();
        body.set(postLogin("{\"timeout\":5}", status));
        return status.get();
    }

    @Test public void loginEndpointWaitStopsWhenTheActiveProfileChanges() throws Exception {
        LoginLatch.set("other", LoginOutcome.BAD_CREDENTIALS);
        AtomicReference<String> body = new AtomicReference<>();

        // the other profile's stop is not this request's answer
        assertEquals(409, postLoginWhileTheProfileChanges(profile(1, "user"), profile(2, "other"), body));
        assertTrue(body.get(), body.get().contains("active profile changed"));
        // two profiles can share a name
        assertEquals(409, postLoginWhileTheProfileChanges(profile(1, "user"), profile(2, "user"), body));
        assertEquals(0, enterPresses.get());
    }

    @Test public void loginEndpointAnswers200WhenTheLoginSwitchesTheProfile() throws Exception {
        // logging in can switch to the account's default profile
        ConfigManager configManager = mock(ConfigManager.class);
        AtomicReference<ConfigProfile> active = new AtomicReference<>(profile(1, "user"));
        when(configManager.getProfile()).thenAnswer(call -> active.get());
        when(Microbot.getConfigManager()).thenReturn(configManager);
        onEnter = () -> {
            if (enterPresses.get() == 3) {
                changeGameState(GameState.LOGGED_IN);
                when(client.getLocalPlayer()).thenReturn(mock(net.runelite.api.Player.class));
                active.set(profile(2, "other"));
            }
        };
        AtomicReference<Integer> status = new AtomicReference<>();

        String body = postLogin("{\"timeout\":5}", status);

        assertEquals(body, Integer.valueOf(200), status.get());
    }

    @Test public void loginEndpointSendsNothingWhenTheProfileChangesBeforeTheLoginStarts() throws Exception {
        ConfigManager configManager = mock(ConfigManager.class);
        ConfigProfile requested = profile(1, "user");
        ConfigProfile switchedTo = profile(2, "other");
        when(Microbot.getConfigManager()).thenReturn(configManager);
        net.runelite.http.api.worlds.WorldResult worlds = mock(net.runelite.http.api.worlds.WorldResult.class);
        net.runelite.http.api.worlds.World world301 = net.runelite.http.api.worlds.World.builder().id(301)
            .types(java.util.EnumSet.noneOf(net.runelite.http.api.worlds.WorldType.class)).build();
        when(worlds.findWorld(301)).thenReturn(world301);
        when(worlds.getWorlds()).thenReturn(java.util.List.of(world301));
        net.runelite.client.game.WorldService worldService = mock(net.runelite.client.game.WorldService.class);
        when(worldService.getWorlds()).thenReturn(worlds);
        when(Microbot.getWorldService()).thenReturn(worldService);

        for (String body : new String[] {"{\"world\":301}", "{\"world\":301,\"wait\":false}"}) {
            // the handler reads "user", then /profile switches to "other" before LoginManager claims the turn
            when(configManager.getProfile()).thenReturn(requested, switchedTo);
            AtomicReference<Integer> status = new AtomicReference<>();
            String response = postLogin(body, status);

            assertEquals(body, Integer.valueOf(409), status.get());
            assertTrue(response, response.contains("active profile changed"));
        }
        assertEquals(0, enterPresses.get());
        verify(client, never()).setUsername(anyString());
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
