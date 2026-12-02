package net.runelite.client.plugins.microbot.util.security;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import net.runelite.api.Point;
import net.runelite.api.GameState;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.agentserver.handler.ScriptHeartbeatRegistry;
import net.runelite.client.plugins.microbot.util.events.WelcomeScreenDismiss;
import net.runelite.client.plugins.microbot.util.widget.Rs2Widget;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class LoginFinisherTest extends LoginManagerTestBase {
    private static final String EXPIRED_401 = "Login authentication error. Response code: 401 Error servicing REST query: auth.runescape.com Response body: ";

    private final List<Runnable> watchTasks = new ArrayList<>();
    private final Map<String, Map<String, Object>> health = new HashMap<>();
    private ScheduledExecutorService watcher;
    private Widget play;
    private boolean playHidden;
    private MockedStatic<Rs2Widget> rs2Widget;
    private MockedStatic<ScriptHeartbeatRegistry> heartbeats;
    /** Guarded clicks queued on the mouse and not yet dispatched. */
    private final List<BooleanSupplier> queuedClicks = new ArrayList<>();
    private int presses;

    @Before public void setUpFinisher() {
        // Global.sleep returns at once on the client thread, so logins run without real waits
        when(client.isClientThread()).thenReturn(true);
        watcher = mock(ScheduledExecutorService.class);
        when(watcher.schedule(any(Runnable.class), anyLong(), any(TimeUnit.class))).thenAnswer(call -> {
            watchTasks.add(call.getArgument(0));
            return mock(ScheduledFuture.class);
        });
        play = mock(Widget.class);
        playHidden = true;
        when(play.isHidden()).thenAnswer(call -> playHidden);
        when(client.getWidget(InterfaceID.WelcomeScreen.PLAY)).thenReturn(play);
        WelcomeScreenDismiss.resetForTest();
        rs2Widget = mockStatic(Rs2Widget.class);
        heartbeats = mockStatic(ScriptHeartbeatRegistry.class);
        heartbeats.when(ScriptHeartbeatRegistry::getAllHealth).thenAnswer(call -> health);
        when(mouse.click(eq(new Point(365, 250)), any(BooleanSupplier.class))).thenAnswer(call -> {
            queuedClicks.add(call.getArgument(1));
            return mouse;
        });
    }

    /** The gesture thread runs the queued clicks: each presses only if its guard still holds. */
    private int dispatch() {
        while (!queuedClicks.isEmpty()) {
            if (queuedClicks.remove(0).getAsBoolean()) {
                presses++;
            }
        }
        return presses;
    }

    /** InputLoop dropped the queued clicks before their turn (pause generation changed). */
    private void dropQueued() {
        queuedClicks.clear();
    }

    @After public void tearDownFinisher() {
        heartbeats.close();
        rs2Widget.close();
        WelcomeScreenDismiss.resetForTest();
    }

    /** Feeds game states in the order MicrobotPlugin.onGameStateChanged does. */
    private void pass(boolean manualSettingOn, GameState... states) {
        for (GameState state : states) {
            GameState previous = LoginManager.getLastKnownGameState();
            gameState.set(state);
            LoginManager.onGameStateEvent(state);
            if (state == GameState.LOGGED_IN && previous != GameState.LOGGED_IN) {
                LoginManager.markLoggedIn();
            }
            if (state == GameState.HOPPING || state == GameState.LOGIN_SCREEN || state == GameState.CONNECTION_LOST) {
                LoginManager.markLoggedOut(state, watcher);
            }
            LoginFinisher.onGameState(state, previous, manualSettingOn);
            LoginManager.setLastKnownGameState(state);
        }
    }

    private void runWatch() {
        while (!watchTasks.isEmpty()) {
            watchTasks.remove(0).run();
        }
    }

    private void submit() {
        assertTrue(LoginManager.login("user", "", 301));
        assertTrue(LoginManager.isSubmitted());
    }

    private void microbotLogin() {
        submit();
        pass(false, GameState.LOGGING_IN, GameState.LOGGED_IN);
    }

    private void manualLogin(boolean settingOn) {
        pass(settingOn, GameState.LOGIN_SCREEN, GameState.LOGGING_IN, GameState.LOGGED_IN);
    }

    private void welcomeTick() {
        playHidden = false;
        LoginFinisher.onGameTick(client);
    }

    private void verifyWelcomeClicks(int times) {
        rs2Widget.verify(() -> Rs2Widget.clickWidget(play), times(times));
    }

    private void heartbeat(long stalledMs) {
        Map<String, Object> entry = new HashMap<>();
        entry.put("stalledMs", stalledMs);
        health.put("SomeScript", entry);
    }

    /** One client tick per 600 ms, so the Play Now throttle never hides a click. */
    private void clientTicks(int count) {
        for (int i = 0; i < count; i++) {
            now.addAndGet(600);
            LoginFinisher.onClientTick(client);
        }
    }

    @Test public void microbotLoginNoLoopClicksWelcome() {
        microbotLogin();
        welcomeTick();
        verifyWelcomeClicks(1);
        playHidden = true; // the click landed: the screen is gone
        for (int i = 0; i < 3; i++) {
            LoginFinisher.onGameTick(client);
        }
        assertFalse(LoginFinisher.isArmed());
    }

    @Test public void manualLoginSettingOffDoesNotClick() {
        manualLogin(false);
        welcomeTick();
        verifyWelcomeClicks(0);
    }

    @Test public void manualLoginSettingOnClicks() {
        manualLogin(true);
        welcomeTick();
        verifyWelcomeClicks(1);
    }

    @Test public void freshHeartbeatDoesNotClick() {
        heartbeat(500);
        microbotLogin();
        welcomeTick();
        verifyWelcomeClicks(0);
        assertTrue(LoginFinisher.isArmed());
    }

    @Test public void staleHeartbeatClicks() {
        heartbeat(5_000);
        microbotLogin();
        welcomeTick();
        verifyWelcomeClicks(1);
    }

    @Test public void pausedDoesNotClickThenClicksAfterResume() {
        microbotLogin();
        paused.set(true);
        welcomeTick();
        verifyWelcomeClicks(0);
        paused.set(false);
        welcomeTick();
        verifyWelcomeClicks(1);
    }

    @Test public void pauseAllScriptsAloneDoesNotBlockTheFinisher() {
        microbotLogin();
        Microbot.pauseAllScripts.set(true); // Break Handler sets it during a break; not a user pause
        welcomeTick();
        verifyWelcomeClicks(1);
    }

    @Test public void hiddenOneTickStaysArmed() {
        microbotLogin();
        LoginFinisher.onGameTick(client); // button still hidden
        verifyWelcomeClicks(0);
        assertTrue(LoginFinisher.isArmed());
        welcomeTick();
        verifyWelcomeClicks(1);
    }

    @Test public void hopDisarms() {
        microbotLogin();
        pass(false, GameState.HOPPING);
        assertFalse(LoginFinisher.isArmed());
        welcomeTick();
        verifyWelcomeClicks(0);
    }

    @Test public void logoutDisarms() {
        microbotLogin();
        pass(false, GameState.LOGIN_SCREEN);
        assertFalse(LoginFinisher.isArmed());
        welcomeTick();
        verifyWelcomeClicks(0);
    }

    @Test public void hopAfterMicrobotLoginDoesNotRearm() {
        microbotLogin();
        welcomeTick();
        verifyWelcomeClicks(1);
        // A hop passes LOGGING_IN too; even with the manual setting on it is not a login.
        pass(true, GameState.HOPPING, GameState.LOGGING_IN, GameState.LOADING, GameState.LOGGED_IN);
        assertFalse(LoginFinisher.isArmed());
    }

    @Test public void failedMicrobotLoginThenManualLoginIsNotClicked() {
        submit();
        loginIndex.set(3);
        pass(false, GameState.LOGGING_IN, GameState.LOGIN_SCREEN);
        runWatch();
        assertEquals(0, LoginManager.currentTurnToken());
        loginIndex.set(2);
        manualLogin(false);
        welcomeTick();
        verifyWelcomeClicks(0);
    }

    @Test public void session401ThenManualLoginIsNotClicked() {
        submit();
        LoginManager.onClientError(EXPIRED_401);
        assertEquals(0, LoginManager.currentTurnToken());
        manualLogin(false);
        welcomeTick();
        verifyWelcomeClicks(0);
    }

    @Test public void playNowClickedOnceWhenFree() {
        submit();
        loginIndex.set(10);
        paused.set(true);
        clientTicks(3);
        assertEquals(0, dispatch());
        paused.set(false);
        clientTicks(5);
        assertEquals(1, dispatch());
    }

    @Test public void pauseAfterSubmitBlocksInlinePlayNow() {
        loginIndex.set(10);
        onEnter = () -> {
            if (enterPresses.get() == 3) {
                paused.set(true); // the pause starts after the submitting Enter, before handleBlockingDialogs
            }
        };
        submit();
        assertEquals(0, dispatch());
        clientTicks(2);
        assertEquals(0, dispatch());
        paused.set(false);
        clientTicks(3);
        assertEquals(1, dispatch());
    }

    @Test public void playNowClickedEvenWithAFreshHeartbeat() {
        heartbeat(500);
        submit();
        loginIndex.set(10);
        clientTicks(3);
        assertEquals(1, dispatch());
    }

    @Test public void playNowNeverReentersCredentials() {
        loginIndex.set(10);
        submit();
        clientTicks(5);
        assertEquals(1, dispatch());
        verify(client, times(1)).setUsername("user");
        verify(client, never()).setPassword(anyString());
    }

    @Test public void playNowNotClickedForAnEndedTurn() {
        submit();
        now.addAndGet(LoginManager.STALE_TURN_MS + 1_000);
        assertFalse(LoginManager.isLoginAttemptActive());
        loginIndex.set(10);
        clientTicks(3);
        assertEquals(0, dispatch());
    }

    @Test public void playNowNotPressedWhenTheTurnEndsBeforeTheClickLands() {
        submit();
        loginIndex.set(10);
        clientTicks(1);
        LoginManager.onAnswer(LoginManager.currentTurnToken(), LoginIndex.of(3)); // turn ends while the click is queued
        assertEquals(0, dispatch());
        verify(mouse, never()).click(365, 250);
    }

    @Test public void playNowNotPressedWhenTheScreenChangesOrInputIsTakenBeforeTheClickLands() {
        submit();
        loginIndex.set(10);
        clientTicks(1);
        loginIndex.set(2);
        assertEquals(0, dispatch());
        loginIndex.set(10);
        now.addAndGet(3_000);
        clientTicks(1);
        human.set(true);
        assertEquals(0, dispatch());
        verify(mouse, never()).click(365, 250);
    }

    @Test public void droppedPlayNowClickIsRetriedOnce() {
        submit();
        loginIndex.set(10);
        clientTicks(1);
        dropQueued();
        clientTicks(3); // inside the retry wait: no second request yet
        assertTrue(queuedClicks.isEmpty());
        now.addAndGet(3_000);
        clientTicks(1);
        assertEquals(1, dispatch());
        now.addAndGet(3_000);
        clientTicks(3);
        assertEquals("one click per login", 1, dispatch());
    }

    @Test public void twoQueuedPlayNowClicksPressOnce() {
        submit();
        loginIndex.set(10);
        clientTicks(1);
        now.addAndGet(3_000);
        clientTicks(1);
        assertEquals(2, queuedClicks.size());
        assertEquals(1, dispatch());
    }

    @Test public void droppedWelcomeClickStaysArmed() {
        microbotLogin();
        welcomeTick(); // the click is queued, but the button is still there on the next tick
        verifyWelcomeClicks(1);
        LoginFinisher.onGameTick(client);
        assertTrue(LoginFinisher.isArmed());
    }

    @Test public void welcomeGoneForThreeTicksDisarms() {
        heartbeat(500); // a script loop runs, so WelcomeScreenEvent clicks, not the finisher
        microbotLogin();
        welcomeTick();
        verifyWelcomeClicks(0);
        playHidden = true;
        LoginFinisher.onGameTick(client);
        LoginFinisher.onGameTick(client);
        assertTrue(LoginFinisher.isArmed());
        LoginFinisher.onGameTick(client);
        assertFalse(LoginFinisher.isArmed());
    }

    @Test public void welcomeNeverShownDisarmsAfterAMinute() {
        microbotLogin();
        for (int i = 0; i < 99; i++) {
            LoginFinisher.onGameTick(client);
        }
        assertTrue(LoginFinisher.isArmed());
        LoginFinisher.onGameTick(client);
        assertFalse(LoginFinisher.isArmed());
    }

    @Test public void heartbeatAtTheFreshLimitIsNotALoop() {
        heartbeat(LoginFinisher.LOOP_FRESH_MS);
        microbotLogin();
        welcomeTick();
        verifyWelcomeClicks(1);
    }

    @Test public void rejectedLoginDisarmsPlayNow() {
        submit();
        loginIndex.set(3);
        LoginManager.onAnswer(LoginManager.currentTurnToken(), LoginIndex.of(3));
        clientTicks(1);
        assertFalse(LoginFinisher.isArmed());
    }
}
