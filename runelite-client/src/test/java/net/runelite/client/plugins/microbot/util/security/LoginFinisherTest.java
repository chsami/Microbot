package net.runelite.client.plugins.microbot.util.security;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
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
        verify(mouse, never()).click(365, 250);
        paused.set(false);
        clientTicks(5);
        verify(mouse, times(1)).click(365, 250);
    }

    @Test public void pauseAfterSubmitBlocksInlinePlayNow() {
        loginIndex.set(10);
        onEnter = () -> {
            if (enterPresses.get() == 3) {
                paused.set(true); // the pause starts after the submitting Enter, before handleBlockingDialogs
            }
        };
        submit();
        verify(mouse, never()).click(365, 250);
        clientTicks(2);
        verify(mouse, never()).click(365, 250);
        paused.set(false);
        clientTicks(3);
        verify(mouse, times(1)).click(365, 250);
    }

    @Test public void playNowClickedEvenWithAFreshHeartbeat() {
        heartbeat(500);
        submit();
        loginIndex.set(10);
        clientTicks(3);
        verify(mouse, times(1)).click(365, 250);
    }

    @Test public void playNowNeverReentersCredentials() {
        loginIndex.set(10);
        submit();
        clientTicks(5);
        verify(mouse, times(1)).click(365, 250);
        verify(client, times(1)).setUsername("user");
        verify(client, never()).setPassword(anyString());
    }

    @Test public void playNowNotClickedForAnEndedTurn() {
        submit();
        now.addAndGet(LoginManager.STALE_TURN_MS + 1_000);
        assertFalse(LoginManager.isLoginAttemptActive());
        loginIndex.set(10);
        clientTicks(3);
        verify(mouse, never()).click(365, 250);
    }
}
