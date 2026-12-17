package net.runelite.client.plugins.microbot.util.security;

import java.util.Optional;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.api.widgets.Widget;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.ConfigProfile;
import net.runelite.client.plugins.microbot.Microbot;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

public class LoginStatusTest extends LoginManagerTestBase {
    private void loggedIn(boolean player, boolean welcome) {
        gameState.set(GameState.LOGGED_IN);
        when(client.getLocalPlayer()).thenReturn(player ? mock(Player.class) : null);
        Widget play = mock(Widget.class);
        when(play.isHidden()).thenReturn(false);
        when(client.getWidget(anyInt())).thenReturn(welcome ? play : null);
    }

    private void holdTurn() {
        assertTrue(LoginManager.login("user", "", 301));
    }

    @Test public void welcomeScreenShowing() {
        loggedIn(true, true);
        assertEquals(LoginOutcome.WELCOME_SCREEN, LoginManager.status().getOutcome());
    }

    @Test public void playerLoadedWithNoWelcomeIsReady() {
        loggedIn(true, false);
        LoginStatus s = LoginManager.status();
        assertEquals(LoginOutcome.READY, s.getOutcome());
        assertTrue(s.isReady());
        assertEquals(301, s.getWorld());
    }

    @Test public void loggingInAndLoadingAreLoggingIn() {
        gameState.set(GameState.LOGGING_IN);
        assertEquals(LoginOutcome.LOGGING_IN, LoginManager.status().getOutcome());
        gameState.set(GameState.LOADING);
        assertEquals(LoginOutcome.LOGGING_IN, LoginManager.status().getOutcome());
    }

    @Test public void loggedInWithoutPlayerYetIsLoggingIn() {
        loggedIn(false, false);
        assertEquals(LoginOutcome.LOGGING_IN, LoginManager.status().getOutcome());
    }

    @Test public void latchWinsOnTheLoginScreen() {
        ConfigManager configManager = mock(ConfigManager.class);
        ConfigProfile profile = mock(ConfigProfile.class);
        when(profile.getName()).thenReturn("user");
        when(configManager.getProfile()).thenReturn(profile);
        when(Microbot.getConfigManager()).thenReturn(configManager);
        LoginLatch.clearAll();
        LoginLatch.set("user", LoginOutcome.BANNED);
        loginIndex.set(3);
        assertEquals(LoginOutcome.BANNED, LoginManager.status().getOutcome());
        LoginLatch.clearAll();
    }

    @Test public void loginScreenAnswerIsItsOutcome() {
        loginIndex.set(3);
        LoginStatus s = LoginManager.status();
        assertEquals(LoginOutcome.BAD_CREDENTIALS, s.getOutcome());
        assertEquals(3, s.getLoginIndex());
        assertTrue(s.hasLoginIndex());
    }

    @Test public void authenticatorScreenState() {
        gameState.set(GameState.LOGIN_SCREEN_AUTHENTICATOR);
        assertEquals(LoginOutcome.AUTHENTICATOR_REQUIRED, LoginManager.status().getOutcome());
    }

    @Test public void playNowScreenWhileTurnHeldIsLoggingIn() {
        holdTurn();
        loginIndex.set(10);
        assertEquals(LoginOutcome.LOGGING_IN, LoginManager.status().getOutcome());
    }

    @Test public void otherScreenWhileTurnHeldIsLoggingIn() {
        holdTurn();
        loginIndex.set(2);
        assertEquals(LoginOutcome.LOGGING_IN, LoginManager.status().getOutcome());
    }

    @Test public void otherScreenWithNoTurnIsLoggedOut() {
        loginIndex.set(2);
        LoginStatus s = LoginManager.status();
        assertEquals(LoginOutcome.TIMED_OUT, s.getOutcome());
        assertEquals("Logged out", s.getMessage());
    }

    @Test public void emptyCallbackIsErrorNotReady() {
        doReturn(Optional.empty()).when(clientThread).runOnClientThreadOptional(any());
        LoginStatus s = LoginManager.status();
        assertEquals(LoginOutcome.ERROR, s.getOutcome());
        assertEquals("client not ready", s.getMessage());
        assertFalse(s.isReady());
        assertEquals(-1, s.getLoginIndex());
        assertFalse(s.hasLoginIndex());
    }

    @Test public void withElapsedCopies() {
        LoginStatus s = LoginManager.status().withElapsed(5);
        assertEquals(5, s.getElapsedMs());
        assertEquals(301, s.getWorld());
    }

    @Test public void latchWinsOnTheAuthenticatorScreen() {
        ConfigManager configManager = mock(ConfigManager.class);
        ConfigProfile profile = mock(ConfigProfile.class);
        when(profile.getName()).thenReturn("user");
        when(configManager.getProfile()).thenReturn(profile);
        when(Microbot.getConfigManager()).thenReturn(configManager);
        LoginLatch.set("user", LoginOutcome.SESSION_EXPIRED);
        gameState.set(GameState.LOGIN_SCREEN_AUTHENTICATOR);
        assertEquals(LoginOutcome.SESSION_EXPIRED, LoginManager.status().getOutcome());
    }

    @Test public void latchAndIndexOnlyMapTheLoginScreens() {
        ConfigManager configManager = mock(ConfigManager.class);
        ConfigProfile profile = mock(ConfigProfile.class);
        when(profile.getName()).thenReturn("user");
        when(configManager.getProfile()).thenReturn(profile);
        when(Microbot.getConfigManager()).thenReturn(configManager);
        LoginLatch.set("user", LoginOutcome.BANNED);
        loginIndex.set(24);
        for (GameState state : new GameState[] {GameState.HOPPING, GameState.CONNECTION_LOST, GameState.STARTING}) {
            gameState.set(state);
            LoginStatus s = LoginManager.status();
            assertEquals(state.name(), LoginOutcome.LOGGING_IN, s.getOutcome());
            assertFalse(state.name(), s.hasLoginIndex());
        }
    }

    @Test public void retryableMatchesTheOutcomeTable() {
        for (LoginOutcome o : LoginOutcome.values()) {
            boolean expected = !o.needsPerson() && o != LoginOutcome.WORLD_NOT_ALLOWED
                    && o != LoginOutcome.NO_PROFILE && o != LoginOutcome.READY;
            assertEquals(o.name(), expected, o.retryable());
        }
        assertFalse(LoginOutcome.BANNED.retryable());
        assertTrue(LoginOutcome.TIMED_OUT.retryable());
        assertEquals(17, LoginOutcome.values().length);
    }
}
