package net.runelite.client.plugins.microbot.util.security;

import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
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
    // The welcome screen counts as gone once hidden this many ticks after it was seen; one hidden tick is not enough.
    private static final int GONE_TICKS = 3;
    // About a minute: a login whose welcome screen never shows stops being watched.
    private static final int NEVER_SHOWN_TICKS = 100;

    // Token of the last login Microbot submitted, until it logs in or its turn ends; 0 when none.
    private static final AtomicLong ARMED_TOKEN = new AtomicLong();
    // The welcome click is due for this login. These and the counters are written on the client thread.
    private static volatile boolean welcomeArmed;
    private static boolean welcomeSeen;
    private static int hiddenTicks;
    private static int armedTicks;
    private static long lastPlayNowTry = Long.MIN_VALUE / 2;

    private LoginFinisher() {
    }

    /** Called when Microbot presses Enter for {@code token}'s login. Runs under LoginManager's lock: must not block. */
    static void arm(long token) {
        ARMED_TOKEN.set(token);
    }

    public static boolean isArmed() {
        return ARMED_TOKEN.get() != 0 || welcomeArmed;
    }

    /** Call from GameStateChanged after LoginManager.markLoggedIn and before LoginManager.setLastKnownGameState. */
    public static void onGameState(GameState state, GameState previous, boolean manualSettingOn) {
        if (state == GameState.HOPPING || state == GameState.CONNECTION_LOST
                || (state == GameState.LOGIN_SCREEN && previous == GameState.LOGGED_IN)) {
            ARMED_TOKEN.set(0);
            welcomeArmed = false;
        } else if (state == GameState.LOGGED_IN && LoginManager.loggingInFromLoginScreen()) {
            // Microbot's login only if its own turn ended in this login; a failed turn followed by a hand login is not.
            long token = ARMED_TOKEN.getAndSet(0);
            welcomeSeen = false;
            hiddenTicks = 0;
            armedTicks = 0;
            welcomeArmed = manualSettingOn || (token != 0 && token == LoginManager.lastLoggedInToken());
        }
    }

    /**
     * The welcome click. Stays armed until the screen is gone, so a click that never landed is tried again after
     * WelcomeScreenDismiss's cooldown; one hidden tick does not count as gone.
     */
    public static void onGameTick(Client client) {
        if (!welcomeArmed) {
            return;
        }
        armedTicks++;
        if (WelcomeScreenDismiss.isVisible(client)) {
            welcomeSeen = true;
            hiddenTicks = 0;
            if (!scriptLoopRunning()) {
                WelcomeScreenDismiss.dismiss(client);
            }
        } else if (welcomeSeen ? ++hiddenTicks >= GONE_TICKS : armedTicks >= NEVER_SHOWN_TICKS) {
            welcomeArmed = false;
        }
    }

    /** The Play Now click. No heartbeat rule: a running script that called login() relies on this click. */
    public static void onClientTick(Client client) {
        long token = ARMED_TOKEN.get();
        if (token == 0 || client.getGameState() != GameState.LOGIN_SCREEN) {
            return;
        }
        long now = LoginManager.nowMillis.getAsLong();
        if (now - lastPlayNowTry < PLAY_NOW_EVERY_MS) {
            return;
        }
        lastPlayNowTry = now;
        if (LoginManager.currentTurnToken() != token) {
            ARMED_TOKEN.compareAndSet(token, 0); // that login ended without logging in
            return;
        }
        LoginManager.clickPlayNow(client, token);
    }

    // Also asked by LoginManager.loginUntilReady before its own welcome click.
    static boolean scriptLoopRunning() {
        for (Map<String, Object> script : ScriptHeartbeatRegistry.getAllHealth().values()) {
            Object stalledMs = script.get("stalledMs");
            if (stalledMs instanceof Number && ((Number) stalledMs).longValue() < LOOP_FRESH_MS) {
                return true;
            }
        }
        return false;
    }

    static void resetForTest() {
        ARMED_TOKEN.set(0);
        welcomeArmed = false;
        welcomeSeen = false;
        hiddenTicks = 0;
        armedTicks = 0;
        lastPlayNowTry = Long.MIN_VALUE / 2;
    }
}
