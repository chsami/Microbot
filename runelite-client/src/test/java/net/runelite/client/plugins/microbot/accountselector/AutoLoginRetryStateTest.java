package net.runelite.client.plugins.microbot.accountselector;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.lang.reflect.Field;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.util.discord.Rs2Discord;
import net.runelite.client.plugins.microbot.util.security.LoginLockout;
import net.runelite.client.plugins.microbot.util.security.LoginManager;
import net.runelite.client.plugins.microbot.util.security.LoginOutcome;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.slf4j.LoggerFactory;
import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

public class AutoLoginRetryStateTest {
    private static final int WORLD = 383;

    private final AtomicReference<GameState> gameState = new AtomicReference<>(GameState.LOGIN_SCREEN);
    private final AtomicInteger loginIndex = new AtomicInteger(2);
    private final AtomicInteger loginCalls = new AtomicInteger();
    private final AtomicBoolean turnHeld = new AtomicBoolean();
    private final AtomicBoolean loginRefused = new AtomicBoolean();
    private final MutableClock clock = new MutableClock();
    private Client client;
    private AutoLoginConfig config;
    private AutoLoginScript script;
    private MockedStatic<Microbot> microbot;
    private MockedStatic<LoginManager> loginManager;

    @Before public void setUp() {
        LoginLockout.getInstance().recordSuccessfulLogin();
        client = mock(Client.class);
        when(client.getGameState()).thenAnswer(call -> gameState.get());
        when(client.getLoginIndex()).thenAnswer(call -> loginIndex.get());

        config = mock(AutoLoginConfig.class);
        when(config.usePreferredWorld()).thenReturn(true);
        when(config.world()).thenReturn(WORLD);
        when(config.loginRetryDelay()).thenReturn(5);
        when(config.maxLoginRetries()).thenReturn(5);
        when(config.enableLoginWatchdog()).thenReturn(false);

        microbot = mockStatic(Microbot.class);
        microbot.when(Microbot::getClient).thenReturn(client);
        microbot.when(Microbot::isLoggedIn).thenAnswer(call -> gameState.get() == GameState.LOGGED_IN);

        loginManager = mockStatic(LoginManager.class, CALLS_REAL_METHODS);
        loginManager.when(() -> LoginManager.login(anyInt())).thenAnswer(call -> {
            loginCalls.incrementAndGet();
            if (loginRefused.get()) {
                return false;
            }
            gameState.set(GameState.LOGGING_IN);
            return true;
        });
        loginManager.when(LoginManager::isLoginAttemptActive).thenAnswer(call -> turnHeld.get());

        script = new AutoLoginScript();
        script.setClock(clock);
    }

    @After public void tearDown() {
        loginManager.close();
        microbot.close();
        LoginLockout.getInstance().recordSuccessfulLogin();
    }

    @Test public void failedLoginWaitsForBackoffBeforeRetrying() {
        tick();
        assertEquals(1, loginCalls());
        assertEquals("ATTEMPTING_LOGIN", script.getLoginStateName());

        for (int i = 0; i < 5; i++) {
            advance(Duration.ofMillis(600));
            tick();
        }
        assertEquals("ATTEMPTING_LOGIN", script.getLoginStateName());
        assertEquals(1, script.getRetryCount());

        gameState.set(GameState.LOGIN_SCREEN);
        tick();
        advance(Duration.ofSeconds(1));
        tick();
        assertEquals(1, loginCalls());
        assertEquals(1, script.getRetryCount());

        advance(Duration.ofSeconds(15));
        tick();
        assertEquals(2, loginCalls());
        assertEquals(2, script.getRetryCount());

        gameState.set(GameState.LOGIN_SCREEN);
        advance(Duration.ofSeconds(9));
        tick();
        assertEquals(2, loginCalls());

        advance(Duration.ofSeconds(20));
        tick();
        assertEquals(3, loginCalls());
    }

    @Test public void maxRetriesStillEntersExtendedSleepWithWatchdog() {
        when(config.enableLoginWatchdog()).thenReturn(true);
        when(config.loginWatchdogTimeout()).thenReturn(60);
        when(config.maxLoginRetries()).thenReturn(2);

        tick();
        gameState.set(GameState.LOGIN_SCREEN);
        advance(Duration.ofSeconds(30));
        tick();
        assertEquals(2, loginCalls());

        gameState.set(GameState.LOGIN_SCREEN);
        advance(Duration.ofMinutes(5));
        tick();
        assertEquals(2, loginCalls());
        assertEquals("LOGIN_EXTENDED_SLEEP", script.getLoginStateName());
    }

    @Test public void loggingInThenLoggedInResetsRetryState() {
        tick();
        assertEquals(1, script.getRetryCount());

        gameState.set(GameState.LOADING);
        advance(Duration.ofMillis(600));
        tick();
        assertEquals("ATTEMPTING_LOGIN", script.getLoginStateName());
        assertEquals(1, script.getRetryCount());

        gameState.set(GameState.LOGGED_IN);
        advance(Duration.ofMillis(600));
        tick();
        assertEquals("WAITING_FOR_LOGIN_SCREEN", script.getLoginStateName());
        assertEquals(0, script.getRetryCount());

        gameState.set(GameState.LOGIN_SCREEN);
        advance(Duration.ofMillis(600));
        tick();
        assertEquals(2, loginCalls());
        assertEquals(1, script.getRetryCount());
    }

    @Test public void heldLoginTurnIsNotCountedAsARetry() {
        turnHeld.set(true);
        tick();
        assertEquals(0, loginCalls());

        turnHeld.set(false);
        tick();
        gameState.set(GameState.LOGIN_SCREEN);
        turnHeld.set(true);
        for (int i = 0; i < 10; i++) {
            advance(Duration.ofSeconds(30));
            tick();
        }

        assertEquals(1, loginCalls());
        assertEquals(1, script.getRetryCount());
    }

    @Test public void loginRefusedForABusyTurnHeldInputOrTheThrottleIsNotCountedAsARetry() {
        // the turn or the input changes between AutoLogin's check and LoginManager's
        loginRefused.set(true);
        for (LoginManager.Refusal refusal : new LoginManager.Refusal[] {LoginManager.Refusal.BUSY, LoginManager.Refusal.INPUT_HELD,
                LoginManager.Refusal.THROTTLED, LoginManager.Refusal.LATCHED}) {
            loginManager.when(LoginManager::lastRefusal).thenReturn(refusal);
            tick();
            advance(Duration.ofSeconds(30));
        }
        assertEquals(4, loginCalls());
        assertEquals(0, script.getRetryCount());

        loginManager.when(LoginManager::lastRefusal).thenReturn(LoginManager.Refusal.NOT_SUBMITTED);
        tick();

        assertEquals(1, script.getRetryCount());
    }

    @Test public void lockoutScreenUsesCooldownInsteadOfBackoff() {
        tick();
        gameState.set(GameState.LOGIN_SCREEN);
        loginIndex.set(LoginLockout.LOGIN_INDEX_TOO_MANY_ATTEMPTS);
        tick();
        assertTrue(LoginLockout.getInstance().isActive());

        loginIndex.set(2);
        for (int i = 0; i < 5; i++) {
            advance(Duration.ofMinutes(1));
            tick();
        }

        assertEquals(1, loginCalls());
        assertTrue(LoginLockout.getInstance().isActive());
        assertEquals("ATTEMPTING_LOGIN", script.getLoginStateName());
    }

    @Test public void latchedAccountIsReportedOnceWithoutThePlayerName() throws Exception {
        loginManager.when(LoginManager::latchedForActiveProfile).thenReturn(Optional.of(LoginOutcome.SESSION_EXPIRED));
        Field name = AutoLoginScript.class.getDeclaredField("lastKnownPlayerName");
        name.setAccessible(true);
        name.set(null, "zz_player_name");
        Logger logger = (Logger) LoggerFactory.getLogger(AutoLoginScript.class);
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        try (MockedStatic<Rs2Discord> discord = mockStatic(Rs2Discord.class)) {
            for (int i = 0; i < 3; i++) {
                tick();
            }

            discord.verify(() -> Rs2Discord.sendAlert(any(), any(), anyInt(), any(), any()), times(1));
        } finally {
            logger.detachAppender(logs);
            name.set(null, "");
        }

        microbot.verify(() -> Microbot.stopPlugin(AutoLoginPlugin.class), times(1));
        assertEquals(0, loginCalls());
        assertTrue(logs.list.stream().anyMatch(e -> e.getFormattedMessage()
                .endsWith("- fix the account, then press Load profile in the Microbot profile panel")));
        assertTrue(logs.list.stream().noneMatch(e -> e.getFormattedMessage().contains("zz_player_name")));
    }

    @Test public void latchIsReportedAgainAfterItClearsAndReturns() {
        Optional<LoginOutcome> latched = Optional.of(LoginOutcome.SESSION_EXPIRED);
        try (MockedStatic<Rs2Discord> discord = mockStatic(Rs2Discord.class)) {
            loginManager.when(LoginManager::latchedForActiveProfile).thenReturn(latched);
            tick();
            loginManager.when(LoginManager::latchedForActiveProfile).thenReturn(Optional.empty());
            tick();
            loginManager.when(LoginManager::latchedForActiveProfile).thenReturn(latched);
            tick();

            discord.verify(() -> Rs2Discord.sendAlert(any(), any(), anyInt(), any(), any()), times(2));
        }
    }

    private void tick() {
        script.processAutoLoginStateMachine(config);
    }

    private void advance(Duration duration) {
        clock.now = clock.now.plus(duration);
    }

    private int loginCalls() {
        return loginCalls.get();
    }

    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-01-01T00:00:00Z");

        @Override public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override public Instant instant() {
            return now;
        }
    }
}
