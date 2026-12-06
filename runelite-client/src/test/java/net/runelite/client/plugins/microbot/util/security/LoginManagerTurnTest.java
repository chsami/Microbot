package net.runelite.client.plugins.microbot.util.security;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import net.runelite.api.GameState;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.ConfigProfile;
import net.runelite.client.plugins.microbot.Microbot;
import org.junit.Before;
import org.junit.Test;
import org.slf4j.LoggerFactory;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class LoginManagerTurnTest extends LoginManagerTestBase {
    private final List<Runnable> watchTasks = new ArrayList<>();
    private ScheduledExecutorService watcher;

    @Before public void setUpWatcher() {
        // Global.sleep returns at once on the client thread, so logins run without real waits
        when(client.isClientThread()).thenReturn(true);
        watcher = mock(ScheduledExecutorService.class);
        when(watcher.schedule(any(Runnable.class), anyLong(), any(TimeUnit.class))).thenAnswer(call -> {
            watchTasks.add(call.getArgument(0));
            return mock(ScheduledFuture.class);
        });
    }

    /** Runs the scheduled polls, and any each one schedules, until none are left. */
    private void runWatch() {
        while (!watchTasks.isEmpty()) {
            watchTasks.remove(0).run();
        }
    }

    private void submit() {
        assertTrue(LoginManager.login("user", "", 301));
        assertTrue(LoginManager.isSubmitted());
    }

    @Test public void loginScreenEventBeforeEnterDoesNotLetAnotherIn() {
        AtomicBoolean secondLogin = new AtomicBoolean(true);
        doAnswer(call -> {
            // a world change or account switch passes through the login screen before Enter is pressed
            LoginManager.markLoggedOut(GameState.LOGIN_SCREEN, watcher);
            passThrottle();
            secondLogin.set(LoginManager.login("other", "", 301));
            return null;
        }).when(client).setUsername("user");

        assertTrue(LoginManager.login("user", "", 301));

        assertFalse(secondLogin.get());
        verify(client, never()).setUsername("other");
        assertTrue(LoginManager.isSubmitted());
    }

    @Test public void turnHeldWhileTheGameIsConnecting() {
        submit();
        int presses = enterPresses.get();
        changeGameState(GameState.LOGGING_IN);
        now.addAndGet(21_000L);

        assertFalse(LoginManager.login("user", "", 301));

        assertEquals(LoginManager.Refusal.BUSY, LoginManager.lastRefusal());
        assertEquals(presses, enterPresses.get());
        verify(mouse, never()).click(anyInt(), anyInt());
    }

    @Test public void answerOnTheLoginScreenEndsTheTurnWithoutWaitingOnTheClientThread() {
        submit();
        loginIndex.set(3);
        clearInvocations(clientThread);

        LoginManager.markLoggedOut(gameState.get(), watcher);
        runWatch();

        assertFalse(LoginManager.isLoginAttemptActive());
        verify(clientThread, never()).runOnClientThreadOptional(any());
    }

    @Test public void loginScreenWithoutAnAnswerKeepsTheTurn() {
        submit();
        loginIndex.set(2);

        LoginManager.markLoggedOut(gameState.get(), watcher);
        runWatch();

        assertTrue(LoginManager.isLoginAttemptActive());
    }

    @Test public void loginEndsTheTurnAndItsOldPollDoesNotTouchTheNextOne() {
        submit();
        LoginManager.markLoggedOut(gameState.get(), watcher);
        Runnable firstTurnPoll = watchTasks.remove(0);
        changeGameState(GameState.LOGGED_IN);
        LoginManager.markLoggedIn();
        assertEquals(0, LoginManager.currentTurnToken());
        changeGameState(GameState.LOGIN_SCREEN);
        passThrottle();
        submit();
        long secondTurn = LoginManager.currentTurnToken();

        loginIndex.set(3);
        firstTurnPoll.run();

        assertEquals(secondTurn, LoginManager.currentTurnToken());
        assertTrue(watchTasks.isEmpty());
    }

    @Test public void connectionLostEndsTheTurn() {
        submit();

        LoginManager.markLoggedOut(GameState.CONNECTION_LOST, watcher);

        assertFalse(LoginManager.isLoginAttemptActive());
    }

    @Test public void authenticatorScreenAnswersASubmittedLogin() {
        submit();

        LoginManager.markLoggedOut(GameState.LOGIN_SCREEN_AUTHENTICATOR, null);

        assertEquals(0, LoginManager.currentTurnToken());
    }

    @Test public void readingTheTurnReleasesAStaleOne() {
        for (GameState screen : new GameState[] {GameState.LOGIN_SCREEN, GameState.LOGIN_SCREEN_AUTHENTICATOR}) {
            changeGameState(GameState.LOGIN_SCREEN);
            submit();
            now.addAndGet(21_000L);
            changeGameState(screen);

            assertFalse(screen.name(), LoginManager.isLoginAttemptActive());
        }
    }

    @Test public void staleReleaseReadsTheGameStateEventAsSoonAsItArrives() {
        submit();
        now.addAndGet(21_000L);
        // the game started connecting: the handler has published the event but not yet reached its end,
        // and the client field is read only on the client thread
        LoginManager.onGameStateEvent(GameState.LOGGING_IN);
        clearInvocations(client);

        assertEquals(GameState.LOGIN_SCREEN, LoginManager.getLastKnownGameState());
        assertTrue(LoginManager.isLoginAttemptActive());
        verify(client, never()).getGameState();
    }

    private static ConfigProfile profile(long id) {
        ConfigProfile profile = mock(ConfigProfile.class);
        when(profile.getId()).thenReturn(id);
        when(profile.getName()).thenReturn("user");
        when(profile.getPassword()).thenReturn("");
        return profile;
    }

    @Test public void loginForAProfileThatIsNoLongerActiveSendsNothing() {
        ConfigManager configManager = mock(ConfigManager.class);
        when(Microbot.getConfigManager()).thenReturn(configManager);
        ConfigProfile requested = profile(1);
        ConfigProfile switchedTo = profile(2);
        // the user switched profiles after the caller picked one
        when(configManager.getProfile()).thenReturn(switchedTo);

        assertFalse(LoginManager.login(requested, 301));

        assertEquals(LoginManager.Refusal.PROFILE_CHANGED, LoginManager.lastRefusal());
        assertEquals(0, LoginManager.currentTurnToken());
        assertEquals(0, enterPresses.get());
        verify(client, never()).setUsername(anyString());

        when(configManager.getProfile()).thenReturn(requested);
        assertTrue(LoginManager.login(requested, 301));
    }

    @Test public void turnEndedBeforeTheFirstEnterPressesNothing() {
        // something ends the claimed turn while the login is still selecting the account
        when(client.getLauncherDisplayName()).thenAnswer(call -> {
            LoginManager.onAnswer(LoginManager.currentTurnToken(), LoginIndex.DISCONNECTED);
            return null;
        });

        assertFalse(LoginManager.login("user", "", 301));

        assertEquals(LoginManager.Refusal.NOT_SUBMITTED, LoginManager.lastRefusal());
        assertEquals(0, enterPresses.get());
        verify(client, never()).setUsername(anyString());
    }

    @Test public void heldInputRefusesWithoutTypingAndLogsOnce() {
        Logger logger = (Logger) LoggerFactory.getLogger(LoginManager.class);
        ListAppender<ILoggingEvent> logs = new ListAppender<>();
        logs.start();
        logger.addAppender(logs);
        try {
            paused.set(true);
            assertFalse(LoginManager.login("user", "", 301));
            paused.set(false);
            human.set(true);
            assertFalse(LoginManager.login("user", "", 301));
        } finally {
            logger.detachAppender(logs);
        }

        assertEquals(LoginManager.Refusal.INPUT_HELD, LoginManager.lastRefusal());
        verify(client, never()).setUsername(anyString());
        assertEquals(0, enterPresses.get());
        assertEquals(1, logs.list.stream().filter(e -> e.getLevel() == Level.INFO).count());
        assertTrue(logs.list.stream().noneMatch(e -> e.getFormattedMessage().contains("user")));
    }

    @Test public void inputTakenBeforeEnterStopsTheSubmit() {
        // the human takes the mouse after the credentials are typed, before Enter
        doAnswer(call -> {
            human.set(true);
            return null;
        }).when(client).setUsername("user");

        assertFalse(LoginManager.login("user", "", 301));

        assertEquals(LoginManager.Refusal.INPUT_HELD, LoginManager.lastRefusal());
        assertEquals(1, enterPresses.get()); // only the press that opens the login form
        assertEquals(0, LoginManager.currentTurnToken());
    }

    @Test public void inputTakenAfterTheFirstEnterKeepsTheThrottle() {
        // the first Enter reached the game, which may still answer it: the next login waits out the throttle
        doAnswer(call -> {
            human.set(true);
            return null;
        }).when(client).setUsername("user");
        assertFalse(LoginManager.login("user", "", 301));
        human.set(false);

        assertFalse(LoginManager.login("user", "", 301));

        assertEquals(LoginManager.Refusal.THROTTLED, LoginManager.lastRefusal());
    }

    @Test public void gameAlreadyConnectingWhenInputIsTakenKeepsTheTurn() {
        // a Jagex "Play Now" screen can start the login on the Enter that opens the form
        doAnswer(call -> {
            gameState.set(GameState.LOGGING_IN);
            human.set(true);
            return null;
        }).when(client).setUsername("user");

        assertTrue(LoginManager.login("user", "", 301));

        assertEquals(1, enterPresses.get());
        assertTrue(LoginManager.isSubmitted());
    }

    @Test public void inputTakenBeforeTheDialogClickRefusesWithoutClicking() {
        loginIndex.set(24); // a disconnect dialog the login would click away
        LoginManager.nowMillis = () -> {
            human.set(true); // the user takes the mouse once the turn is claimed
            return now.get();
        };

        assertFalse(LoginManager.login("user", "", 301));

        assertEquals(LoginManager.Refusal.INPUT_HELD, LoginManager.lastRefusal());
        verify(mouse, never()).click(anyInt(), anyInt());
        assertEquals(0, enterPresses.get());
        assertEquals(0, LoginManager.currentTurnToken());
    }

    @Test public void inputTakenBeforeTheFirstEnterRefusesWithoutIt() {
        when(client.getLauncherDisplayName()).thenAnswer(call -> {
            human.set(true);
            return null;
        });

        assertFalse(LoginManager.login("user", "", 301));

        assertEquals(LoginManager.Refusal.INPUT_HELD, LoginManager.lastRefusal());
        assertEquals(0, enterPresses.get());
        assertEquals(0, LoginManager.currentTurnToken());
    }

    @Test public void refusalSaysWhyAndASubmitClearsIt() {
        submit();
        assertNull(LoginManager.lastRefusal());

        assertFalse(LoginManager.login("other", "", 301));
        assertEquals(LoginManager.Refusal.BUSY, LoginManager.lastRefusal());

        LoginManager.onAnswer(LoginManager.currentTurnToken(), LoginIndex.DISCONNECTED);
        assertFalse(LoginManager.login("other", "", 301));
        assertEquals(LoginManager.Refusal.THROTTLED, LoginManager.lastRefusal());
    }

    @Test public void answerAlreadyOnScreenWhenTheTurnIsMarkedEndsIt() {
        // a Jagex "Play Now" login can start on the Enter that opens the form and be answered before the turn is marked
        doAnswer(call -> {
            loginIndex.set(3);
            return null;
        }).when(client).setUsername("user");

        assertTrue(LoginManager.login("user", "", 301));

        assertEquals(0, LoginManager.currentTurnToken());
        // the answer ends the turn only after this call's Enter presses, so none is typed without the turn
        assertEquals(3, turnAtEnter.size());
        assertFalse(turnAtEnter.contains(0L));
    }

    @Test public void authenticatorAfterTheFirstEnterAnswersTheLogin() {
        doAnswer(call -> {
            LoginManager.markLoggedOut(GameState.LOGIN_SCREEN_AUTHENTICATOR, watcher);
            return null;
        }).when(client).setUsername("user");

        assertTrue(LoginManager.login("user", "", 301));

        assertNull(LoginManager.lastRefusal());
        assertEquals(0, LoginManager.currentTurnToken());
        assertEquals(1, enterPresses.get()); // nothing typed into the authenticator screen
    }

    @Test public void answerBetweenTheTwoEntersStopsTheSecondAndTheDialogClick() {
        onEnter = () -> {
            if (enterPresses.get() == 2) {
                loginIndex.set(10); // a dialog the login would click after its last Enter
                LoginManager.onAnswer(LoginManager.currentTurnToken(), LoginIndex.DISCONNECTED);
            }
        };

        assertTrue(LoginManager.login("user", "", 301));

        assertEquals(2, enterPresses.get());
        verify(mouse, never()).click(anyInt(), anyInt());
    }

    @Test public void errorAfterTheLoginWasSubmittedKeepsTheTurnAndReportsTheSubmit() {
        onEnter = () -> {
            if (enterPresses.get() == 2) {
                throw new IllegalStateException("key dispatch failed");
            }
        };

        assertTrue(LoginManager.login("user", "", 301));

        assertTrue(LoginManager.isSubmitted());
        assertNotEquals(0, LoginManager.currentTurnToken());
    }

    @Test public void errorAfterTheGameAnsweredStillReportsTheSubmit() {
        onEnter = () -> {
            if (enterPresses.get() == 2) {
                LoginManager.onAnswer(LoginManager.currentTurnToken(), LoginIndex.DISCONNECTED);
                throw new IllegalStateException("key listener failed");
            }
        };

        assertTrue(LoginManager.login("user", "", 301));
    }

    @Test public void inputTakenDuringTheFirstEnterLeavesTheFieldsUntouched() {
        onEnter = () -> human.set(true);

        assertFalse(LoginManager.login("user", "", 301));

        assertEquals(LoginManager.Refusal.INPUT_HELD, LoginManager.lastRefusal());
        verify(client, never()).setUsername(anyString());
        verify(client, never()).setPassword(anyString());
        assertEquals(1, enterPresses.get());
        assertEquals(0, LoginManager.currentTurnToken());
    }

    @Test public void heldInputAfterTheClaimDoesNotThrottleTheNextLogin() {
        LoginManager.nowMillis = () -> {
            human.set(true); // the user takes the mouse once the turn is claimed
            return now.get();
        };
        assertFalse(LoginManager.login("user", "", 301));
        assertEquals(LoginManager.Refusal.INPUT_HELD, LoginManager.lastRefusal());

        LoginManager.nowMillis = now::get;
        human.set(false);

        submit(); // at once, with no throttle wait
    }

    @Test public void timeSpentConnectingDoesNotCountTowardsAStaleTurn() {
        submit();
        changeGameState(GameState.LOGGING_IN);
        now.addAndGet(21_000L);
        assertTrue(LoginManager.isLoginAttemptActive());
        changeGameState(GameState.LOGIN_SCREEN);

        assertTrue(LoginManager.isLoginAttemptActive());
        now.addAndGet(21_000L);
        assertFalse(LoginManager.isLoginAttemptActive());
    }

    @Test public void returningToTheLoginScreenRestartsTheStaleWait() {
        // no reader sees the connecting state: the login screen event alone restarts the wait
        submit();
        changeGameState(GameState.LOGGING_IN);
        now.addAndGet(21_000L);
        changeGameState(GameState.LOGIN_SCREEN);
        LoginManager.markLoggedOut(GameState.LOGIN_SCREEN, watcher);

        assertTrue(LoginManager.isLoginAttemptActive());
        now.addAndGet(21_000L);
        assertFalse(LoginManager.isLoginAttemptActive());
    }

    @Test public void authenticatorAlreadyOnScreenWhenTheTurnIsMarkedEndsIt() {
        doAnswer(call -> {
            gameState.set(GameState.LOGIN_SCREEN_AUTHENTICATOR);
            return null;
        }).when(client).setUsername("user");

        assertTrue(LoginManager.login("user", "", 301));

        assertEquals(0, LoginManager.currentTurnToken());
    }

    @Test public void rejectedAnswerPollEndsTheTurn() {
        submit();
        // the executor refuses new work while the client shuts down
        when(watcher.schedule(any(Runnable.class), anyLong(), any(TimeUnit.class))).thenThrow(new RejectedExecutionException());

        LoginManager.markLoggedOut(GameState.LOGIN_SCREEN, watcher);

        assertEquals(0, LoginManager.currentTurnToken());
    }

    @Test public void breakHandlerPauseDoesNotHoldLogins() {
        // Break Handler sets pauseAllScripts during a break and logs in while it is set; it is not the user's pause
        Microbot.pauseAllScripts.set(true);

        submit();
    }
}
