package net.runelite.client.plugins.microbot.util.security;

import java.util.Map;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.client.plugins.microbot.agentserver.handler.ScriptHeartbeatRegistry;
import net.runelite.client.plugins.microbot.util.events.WelcomeScreenDismiss;

/**
 * Finishes logins Microbot submitted: clicks Jagex "Play Now" (login screen 10) for the login holding the turn, and
 * "Click here to play" on the welcome screen once no script loop is running to do it. With the manual-login setting on,
 * a login by hand gets the welcome click too.
 */
public final class LoginFinisher {
    static final long LOOP_FRESH_MS = 2_000;
    private static final long PLAY_NOW_EVERY_MS = 600;

    // Token of the last login Microbot submitted, until the client logs in or the turn is lost; 0 when none.
    private static volatile long armedToken;
    // The welcome click is due for this login.
    private static volatile boolean welcomeArmed;
    // Client thread only.
    private static long lastPlayNowTry = Long.MIN_VALUE / 2;

    private LoginFinisher() {
    }

    /** Called when Microbot presses Enter for {@code token}'s login. Runs under LoginManager's lock: must not block. */
    static void arm(long token) {
        armedToken = token;
    }

    public static boolean isArmed() {
        return armedToken != 0 || welcomeArmed;
    }

    /** Call from GameStateChanged after LoginManager.markLoggedIn and before LoginManager.setLastKnownGameState. */
    public static void onGameState(GameState state, GameState previous, boolean manualSettingOn) {
        if (state == GameState.HOPPING || state == GameState.CONNECTION_LOST
                || (state == GameState.LOGIN_SCREEN && previous == GameState.LOGGED_IN)) {
            armedToken = 0;
            welcomeArmed = false;
        } else if (state == GameState.LOGGED_IN && LoginManager.loggingInFromLoginScreen()) {
            // Microbot's login only if its own turn ended in this login; a failed turn followed by a hand login is not.
            long token = armedToken;
            welcomeArmed = manualSettingOn || (token != 0 && token == LoginManager.lastLoggedInToken());
            armedToken = 0;
        }
    }

    /** The welcome click; a tick where the button is hidden keeps it due. */
    public static void onGameTick(Client client) {
        if (welcomeArmed && !scriptLoopRunning() && WelcomeScreenDismiss.dismiss(client)) {
            welcomeArmed = false;
        }
    }

    /** The Play Now click. No heartbeat rule: a running script that called login() relies on this click. */
    public static void onClientTick(Client client) {
        long token = armedToken;
        if (token == 0 || client.getGameState() != GameState.LOGIN_SCREEN) {
            return;
        }
        long now = LoginManager.nowMillis.getAsLong();
        if (now - lastPlayNowTry < PLAY_NOW_EVERY_MS) {
            return;
        }
        lastPlayNowTry = now;
        LoginManager.clickPlayNow(client, token);
    }

    private static boolean scriptLoopRunning() {
        for (Map<String, Object> script : ScriptHeartbeatRegistry.getAllHealth().values()) {
            Object stalledMs = script.get("stalledMs");
            if (stalledMs instanceof Number && ((Number) stalledMs).longValue() < LOOP_FRESH_MS) {
                return true;
            }
        }
        return false;
    }

    static void resetForTest() {
        armedToken = 0;
        welcomeArmed = false;
        lastPlayNowTry = Long.MIN_VALUE / 2;
    }
}
