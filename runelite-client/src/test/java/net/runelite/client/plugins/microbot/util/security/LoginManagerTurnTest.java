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
        gameState.set(GameState.LOGGING_IN);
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
        gameState.set(GameState.LOGGED_IN);
        LoginManager.markLoggedIn();
        assertEquals(0, LoginManager.currentTurnToken());
        gameState.set(GameState.LOGIN_SCREEN);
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
            gameState.set(GameState.LOGIN_SCREEN);
            submit();
            now.addAndGet(21_000L);
            gameState.set(screen);

            assertFalse(screen.name(), LoginManager.isLoginAttemptActive());
        }
    }

    @Test public void staleReleaseKeepsTheTurnIfTheGameStartsConnecting() {
        submit();
        now.addAndGet(21_000L);
        // the first read sees the login screen, then the game starts connecting before the lock is taken
        when(client.getGameState()).thenReturn(GameState.LOGIN_SCREEN, GameState.LOGGING_IN);

        LoginManager.releaseStaleTurn();

        assertTrue(LoginManager.isSubmitted());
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

        assertFalse(LoginManager.login("user", "", 301));

        assertEquals(0, LoginManager.currentTurnToken());
        assertEquals(1, enterPresses.get()); // nothing typed into the authenticator screen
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
