package net.runelite.client.plugins.microbot.breakhandler.breakhandlerv2;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.GameState;
import net.runelite.client.config.ConfigProfile;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.accountselector.TerminalLogoutHold;
import net.runelite.client.plugins.microbot.Script;
import net.runelite.client.plugins.microbot.breakhandler.BreakHandlerScript;
import net.runelite.client.plugins.microbot.breakhandler.BreakHandlerTickGuard;
import net.runelite.client.plugins.microbot.breakhandler.BreakPreparation;
import net.runelite.client.plugins.microbot.util.discord.Rs2Discord;
import net.runelite.client.plugins.microbot.util.math.Rs2Random;
import net.runelite.client.plugins.microbot.util.player.Rs2Player;
import net.runelite.client.plugins.microbot.util.security.LoginLockout;
import net.runelite.client.plugins.microbot.util.security.LoginLatch;
import net.runelite.client.plugins.microbot.util.security.LoginManager;
import net.runelite.client.plugins.microbot.util.world.Rs2WorldUtil;
import net.runelite.client.ui.ClientUI;
import net.runelite.http.api.worlds.WorldRegion;
import net.runelite.client.plugins.Plugin;

import javax.inject.Inject;
import javax.inject.Singleton;
import java.awt.Color;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.TimeUnit;

/**
 * Break Handler V2 Script
 * Enhanced break handler with profile-based login and intelligent world selection
 * Version: 2.0.0
 */
@Singleton
@Slf4j
public class BreakHandlerV2Script extends Script {
    @Inject
    TerminalLogoutHold terminalLogoutHold = new TerminalLogoutHold();
    private boolean holdingForManualLogin = false;
    private static final long LOCK_DEFERRAL_LOG_INTERVAL_MS = 30_000L;
    private static final long TICK_STOP_TIMEOUT_MS = 2000L;

    // Instance tracking for debugging
    private static int instanceCounter = 0;
    private final int instanceId;

    public BreakHandlerV2Script() {
        instanceId = ++instanceCounter;
        log.debug("[BreakHandlerV2] Script instance #{} created (hash={})", instanceId, System.identityHashCode(this));
    }

    @Getter
    private BreakHandlerV2Config config;

    // Timing variables (volatile for thread visibility from overlay/UI threads)
    private volatile Instant nextBreakTime;
    private volatile Instant nextLongBreakTime;
    private volatile Instant nextMegaBreakTime;
    private volatile Instant breakEndTime;
    private volatile Instant loginAttemptTime;
    private volatile Instant nextLoginAttemptAt;
    private volatile Instant extendedSleepEndsAt;

    // State tracking
    private int loginRetryCount = 0;
    private boolean loginLatchLogged = false;
    private int safetyCheckAttempts = 0;
    private int preBreakWorld = -1;
    private ConfigProfile activeProfile;
    private boolean unexpectedLogoutDetected = false;
    private boolean resumingAfterDisconnect = false;
    private boolean loginLockoutLogged = false;
    private String originalWindowTitle = "";
    private boolean pluginStopTriggered = false;
    private boolean pluginRestartPending = false;
    private String stoppedPluginClassName = PluginStopOption.NONE_VALUE;
    private Instant pluginStopEarliestTime = Instant.MIN;
    private Instant pluginRestartAllowedAt = Instant.MIN;
    private volatile Instant scriptStartedAt;
    private volatile int breaksActivatedCount = 0;

    // Persisted break keys
    private static final String PERSISTED_BREAK_END_KEY = "persistedBreakEnd";
    private static final String PERSISTED_BREAK_LOGOUT_KEY = "persistedBreakLogout";

    // Break duration in milliseconds
    private long currentBreakDuration = 0;
    private boolean logoutBreakActive = false;
    private long lastLockDeferralLogAt = 0L;
    private boolean longBreakDue = false;
    private boolean megaBreakDue = false;
    private volatile boolean currentBreakIsLong = false;
    private volatile boolean currentBreakIsMega = false;

    // Login retry backoff constants
    private static final int MAX_LOGIN_ATTEMPTS = 10;
    private static final int INITIAL_FAST_RETRIES = 3;
    private static final int BACKOFF_BASE_DELAY_MS = 30000; // 30 seconds
    private static final Duration LOGIN_EXTENDED_SLEEP = Duration.ofMinutes(5);
    private static final Duration SCHEDULE_EXTENSION_TOLERANCE = Duration.ofMinutes(1);

    // Safety check backoff constants
    private static final int MAX_SAFETY_CHECK_ATTEMPTS = 60;
    private static final int SAFETY_CHECK_DELAY_MS = 5000; // 5 seconds between checks

    public static String version = "2.0.15";
    private boolean restoredPauseNeedsPreparation;
    private final BreakHandlerTickGuard tickGuard = new BreakHandlerTickGuard();

    @Override
    protected boolean runsWhileLoggedOut() {
        return true;
    }

    /**
     * Run the break handler script
     */
    public boolean run(BreakHandlerV2Config config) {
        tickGuard.start();
        BreakPreparation.finishBreak();
        restoredPauseNeedsPreparation = false;
        this.config = config;
        scriptStartedAt = Instant.now();
        breaksActivatedCount = 0;
        BreakHandlerV2State.setState(BreakHandlerV2State.WAITING_FOR_BREAK);

        // Initialize next break time immediately to prevent null values in overlay
        scheduleNextBreak(true, true);
        log.info("[BreakHandlerV2] Initial break scheduled for {}", nextBreakTime);
        // Load active profile
        loadActiveProfile();
        restorePersistedBreakState();
        initializeBreakIfOutsideSchedule();
        originalWindowTitle = ClientUI.getFrame().getTitle();
        mainScheduledFuture = scheduledExecutorService.scheduleWithFixedDelay(() -> tickGuard.runTick(() -> {
            try {
                BreakHandlerV2State stateBeforeRun = BreakHandlerV2State.getCurrentState();
                boolean continueWhilePaused = shouldContinueWhenScriptGuardBlocks(
                        Microbot.pauseAllScripts.get(),
                        stateBeforeRun,
                        pluginStopTriggered);
                boolean continueForLogin = config.autoLogin() || stateBeforeRun == BreakHandlerV2State.LOGIN_REQUESTED;
                if (!super.run() && !continueWhilePaused && !continueForLogin) return;

                // Ensure previously stopped plugin is restarted once we're logged back in, even if the state machine
                // hasn't reached BREAK_ENDING yet (e.g., manual login after extended sleep).
                attemptPluginRestartIfLoggedIn();


                // Detect unexpected logout while waiting for break
                detectUnexpectedLogout();
                enforceLogoutDuringActiveBreak();
                mergeSecondaryBreaksIntoActiveBreakIfDue();
                updateWindowTitle();

                // Main state machine
                switch (BreakHandlerV2State.getCurrentState()) {
                    case WAITING_FOR_BREAK:
                        handleWaitingForBreak();
                        break;
                    case BREAK_REQUESTED:
                        handleBreakRequested();
                        break;
                    case INITIATING_BREAK:
                        handleInitiatingBreak();
                        break;
                    case LOGOUT_REQUESTED:
                        handleLogoutRequested();
                        break;
                    case LOGGED_OUT:
                        handleLoggedOut();
                        break;
                    case LOGIN_REQUESTED:
                        handleLoginRequested();
                        break;
                    case LOGGING_IN:
                        handleLoggingIn();
                        break;
                    case LOGIN_EXTENDED_SLEEP:
                        handleLoginExtendedSleep();
                        break;
                    case BREAK_ENDING:
                        handleBreakEnding();
                        break;
                    case PROFILE_SWITCHING:
                        handleProfileSwitching();
                        break;
                }

            } catch (Exception ex) {
                log.error("[BreakHandlerV2] Error in main loop", ex);
            }
        }), 0, 1000, TimeUnit.MILLISECONDS);

        return true;
    }

    /**
     * Load the active profile from config manager
     */
    private void loadActiveProfile() {
        if (config.useActiveProfile()) {
            try {
                activeProfile = Microbot.getConfigManager().getProfile();
                if (activeProfile != null) {
                    LoginManager.setActiveProfile(activeProfile);
                }
            } catch (Exception ex) {
                log.error("[BreakHandlerV2] Failed to load active profile", ex);
            }
        }
    }

    /**
     * Handle WAITING_FOR_BREAK state
     * Schedules next break and monitors for break time
     */
    private void handleWaitingForBreak() {
        // Handle play schedule logic - trigger break if outside scheduled hours
        if (isOutsidePlaySchedule()) {
            log.info("[BreakHandlerV2] Outside play schedule, requesting break");
            transitionToState(BreakHandlerV2State.BREAK_REQUESTED);
            return;
        }

        applyPreBreakPluginStopLead();

        // When play schedule is enabled, take a break as soon as the schedule window ends
        if (config.usePlaySchedule()) {
            if (nextBreakTime != null && Instant.now().isAfter(nextBreakTime)) {
                log.info("[BreakHandlerV2] Play schedule window ended, requesting break");
                transitionToState(BreakHandlerV2State.BREAK_REQUESTED);
            }
            return;
        }

        // Check if it's time for a break (only when play schedule is disabled)
        if (config.enableMegaBreaks() && nextMegaBreakTime != null && !Instant.now().isBefore(nextMegaBreakTime)) {
            megaBreakDue = true;
            nextMegaBreakTime = null;
            longBreakDue = config.enableLongBreaks() && nextLongBreakTime != null && !Instant.now().isBefore(nextLongBreakTime);
            if (longBreakDue) {
                nextLongBreakTime = null;
            }
            log.info("[BreakHandlerV2] Mega break time reached, requesting mega break");
            transitionToState(BreakHandlerV2State.BREAK_REQUESTED);
            return;
        }

        if (config.enableLongBreaks() && nextLongBreakTime != null && !Instant.now().isBefore(nextLongBreakTime)) {
            longBreakDue = true;
            nextLongBreakTime = null;
            megaBreakDue = false;
            log.info("[BreakHandlerV2] Long break time reached, requesting long break");
            transitionToState(BreakHandlerV2State.BREAK_REQUESTED);
            return;
        }

        if (nextBreakTime != null && Instant.now().isAfter(nextBreakTime)) {
            longBreakDue = false;
            megaBreakDue = false;
            log.info("[BreakHandlerV2] Break time reached, requesting break");
            transitionToState(BreakHandlerV2State.BREAK_REQUESTED);
        }
    }

    /**
     * Handle BREAK_REQUESTED state
     * Initiates break based on configuration
     */
    private void handleBreakRequested() {
        if ((breakEndTime == null || restoredPauseNeedsPreparation) && cancelFailedPreparation()) {
            return;
        }
        if (shouldDeferRequestedBreak(restoredPauseNeedsPreparation ? null : breakEndTime)) {
            long now = System.currentTimeMillis();
            if (now - lastLockDeferralLogAt >= LOCK_DEFERRAL_LOG_INTERVAL_MS) {
                log.info("[BreakHandlerV2] Break deferred while a plugin lock is active");
                lastLockDeferralLogAt = now;
            }
            return;
        }

        lastLockDeferralLogAt = 0L;
        if (restoredPauseNeedsPreparation) {
            restoredPauseNeedsPreparation = false;
            Microbot.pauseAllScripts.set(true);
        }
        stopConfiguredPluginIfNeeded();

        // If breakEndTime is already set, we're in a no-logout break waiting for it to end
        if (breakEndTime != null) {
            // Check if break is over
            if (Instant.now().isAfter(breakEndTime)) {
                log.info("[BreakHandlerV2] No-logout break ended");
                Microbot.pauseAllScripts.set(false);
                transitionToState(BreakHandlerV2State.BREAK_ENDING);
            }
            return;
        }

        // Store current world before break
        if (Microbot.isLoggedIn()) {
            preBreakWorld = getCurrentWorld();
        }

        // Force logout if outside play schedule OR if logoutOnBreak is enabled
        boolean shouldLogout = isOutsidePlaySchedule() || config.logoutOnBreak();

        if (shouldLogout) {
            String logoutReason = isOutsidePlaySchedule() ? "play schedule" : "configuration";
            log.info("[BreakHandlerV2] Starting break (with logout - {})", logoutReason);
            transitionToState(BreakHandlerV2State.INITIATING_BREAK);
        } else {
            log.info("[BreakHandlerV2] Starting break (no logout - scripts paused)");
            beginPauseBreak();
        }
    }

    /**
     * Defers only a new break request. A non-null end time represents an active
     * no-logout break whose completion must continue to be processed.
     */
    static boolean shouldDeferRequestedBreak(Instant activeBreakEndTime) {
        if (activeBreakEndTime != null) {
            return false;
        }
        boolean preparing = BreakPreparation.shouldDeferBreak();
        return preparing || BreakHandlerScript.isLockState();
    }

    static boolean shouldContinueWhenScriptGuardBlocks(boolean scriptsPaused, BreakHandlerV2State state, boolean pluginStopTriggered) {
        if (!scriptsPaused) {
            return false;
        }

        return state == BreakHandlerV2State.BREAK_REQUESTED ||
               state == BreakHandlerV2State.INITIATING_BREAK ||
               state == BreakHandlerV2State.LOGOUT_REQUESTED ||
               state == BreakHandlerV2State.LOGGED_OUT ||
               state == BreakHandlerV2State.LOGIN_REQUESTED ||
               state == BreakHandlerV2State.LOGGING_IN ||
               state == BreakHandlerV2State.LOGIN_EXTENDED_SLEEP ||
               state == BreakHandlerV2State.BREAK_ENDING ||
               state == BreakHandlerV2State.PROFILE_SWITCHING ||
               (state == BreakHandlerV2State.WAITING_FOR_BREAK && pluginStopTriggered);
    }

    /**
     * Handle INITIATING_BREAK state
     * Performs safety checks before logout with backoff retry
     */
    private void handleInitiatingBreak() {
        if (cancelFailedPreparation() || BreakPreparation.shouldDeferBreak()) {
            return;
        }
        stopConfiguredPluginIfNeeded();

        if (!Microbot.isLoggedIn()) {
            log.info("[BreakHandlerV2] Already logged out, transitioning to LOGGED_OUT");
            startLogoutBreakTimerIfNeeded();
            safetyCheckAttempts = 0; // Reset counter
            transitionToState(BreakHandlerV2State.LOGGED_OUT);
            return;
        }

        // Safety check if enabled
        if (config.safetyCheck()) {
            boolean isInCombat = Rs2Player.isInCombat();
            boolean isInteracting = Rs2Player.isInteracting();

            if (isInCombat || isInteracting) {
                safetyCheckAttempts++;

                if (safetyCheckAttempts >= MAX_SAFETY_CHECK_ATTEMPTS) {
                    log.warn("[BreakHandlerV2] Safety check max attempts ({}) reached, forcing break",
                             MAX_SAFETY_CHECK_ATTEMPTS);

                    String unsafeReason = isInCombat && isInteracting ? "in combat and interacting"
                                        : isInCombat ? "in combat"
                                        : "interacting";

                    sendDiscordNotification("Safety Check Failed",
                        "Failed to achieve safe conditions after " + MAX_SAFETY_CHECK_ATTEMPTS + " attempts.\n" +
                        "Player still " + unsafeReason + ".\n" +
                        "Forcing break anyway.");

                    safetyCheckAttempts = 0; // Reset counter
                } else {
                    log.debug("[BreakHandlerV2] Waiting for safe conditions... (attempt {}/{})",
                             safetyCheckAttempts, MAX_SAFETY_CHECK_ATTEMPTS);
                    return; // Stay in this state and check again
                }
            } else {
                // Safe conditions met
                if (safetyCheckAttempts > 0) {
                    log.info("[BreakHandlerV2] Safe conditions achieved after {} attempts", safetyCheckAttempts);
                }
                safetyCheckAttempts = 0; // Reset counter
            }
        }

        // Proceed to logout
        beginLogoutBreak();
    }

    /**
     * Handle LOGOUT_REQUESTED state
     * Performs logout
     */
    private void handleLogoutRequested() {
        if (!Microbot.isLoggedIn()) {
            log.info("[BreakHandlerV2] Logout successful");
            persistBreakState(true);
            transitionToState(BreakHandlerV2State.LOGGED_OUT);
            return;
        }

        try {
            log.info("[BreakHandlerV2] Attempting logout...");
            Rs2Player.logout();
        } catch (Exception ex) {
            log.error("[BreakHandlerV2] Error during logout", ex);
        }
    }

    /**
     * Handle LOGGED_OUT state
     * Waits for break duration to complete
     */
    private void handleLoggedOut() {
        if (breakEndTime == null) {
            log.error("[BreakHandlerV2] Break end time not set, resetting");
            transitionToState(BreakHandlerV2State.WAITING_FOR_BREAK);
            return;
        }

        if (isOutsidePlaySchedule()) {
            if (breakEndsBeforeSchedule(breakEndTime, config.playSchedule().timeUntilNextSchedule(), Instant.now())) {
                extendBreakUntilSchedule();
            }
            return;
        }

        // Check if break is over
        if (Instant.now().isAfter(breakEndTime)) {
            if (canSelfLogin()) {
                log.info("[BreakHandlerV2] Break ended, requesting login");
                requestLogin();
            } else {
                log.info("[BreakHandlerV2] Break ended, auto-login disabled");
                if (config.notifyOnBreakEnd()) {
                    sendDiscordNotification("Break Ended", "Auto-login is disabled");
                }
                transitionToState(BreakHandlerV2State.BREAK_ENDING);
            }
        }
    }

    static boolean breakEndsBeforeSchedule(Instant breakEnd, Duration untilSchedule, Instant now) {
        return now.plus(untilSchedule).isAfter(breakEnd.plus(SCHEDULE_EXTENSION_TOLERANCE));
    }

    private boolean canSelfLogin() {
        return config.autoLogin() && config.useActiveProfile();
    }

    private void endBreakWithoutLogin() {
        log.info("[BreakHandlerV2] Auto-login or active profile login is disabled; ending break without logging in");
        nextLoginAttemptAt = null;
        extendedSleepEndsAt = null;
        transitionToState(BreakHandlerV2State.BREAK_ENDING);
    }

    private void requestLogin() {
        loginRetryCount = 0;
        nextLoginAttemptAt = null;
        transitionToState(BreakHandlerV2State.LOGIN_REQUESTED);
    }

    private void scheduleLoginRetry() {
        nextLoginAttemptAt = Instant.now().plusMillis(calculateLoginBackoffDelay(loginRetryCount));
    }

    private void recordFailedLoginAttempt() {
        loginRetryCount++;
        scheduleLoginRetry();
    }

    /**
     * Handle LOGIN_REQUESTED state
     * Initiates login with profile data and world selection
     * Uses exponential backoff: first 3 attempts are fast, then 30s incremental delays
     */
    private void handleLoginRequested() {
        // Check if already logged in
        if (Microbot.isLoggedIn()) {
            log.info("[BreakHandlerV2] Already logged in");
            holdingForManualLogin = false;
            transitionToState(BreakHandlerV2State.BREAK_ENDING);
            return;
        }

        if (!canSelfLogin()) {
            endBreakWithoutLogin();
            return;
        }

        if (terminalLogoutHold.isActive()) {
            if (!holdingForManualLogin) {
                log.info("[BreakHandlerV2] Not logging back in: the account was logged out on purpose. Log in by hand to continue.");
                holdingForManualLogin = true;
            }
            return;
        }
        holdingForManualLogin = false;

        if (waitForLoginLockout()) {
            return;
        }

        // Check retry limit (max 10 attempts)
        if (loginRetryCount >= MAX_LOGIN_ATTEMPTS) {
            log.error("[BreakHandlerV2] Max login attempts ({}) reached, retrying in {} minutes",
                MAX_LOGIN_ATTEMPTS, LOGIN_EXTENDED_SLEEP.toMinutes());
            if (config.notifyOnLoginFail()) {
                sendDiscordNotification("Login Failed",
                    "Max login attempts (" + MAX_LOGIN_ATTEMPTS + ") reached. Retrying in "
                        + LOGIN_EXTENDED_SLEEP.toMinutes() + " minutes.");
            }
            extendedSleepEndsAt = Instant.now().plus(LOGIN_EXTENDED_SLEEP);
            transitionToState(BreakHandlerV2State.LOGIN_EXTENDED_SLEEP);
            return;
        }

        if (nextLoginAttemptAt != null && Instant.now().isBefore(nextLoginAttemptAt)) {
            return;
        }

        if (activeProfile == null) {
            loadActiveProfile();
        }
        if (activeProfile == null) {
            log.error("[BreakHandlerV2] No active profile available for login (attempt {}/{})",
                loginRetryCount + 1, MAX_LOGIN_ATTEMPTS);
            recordFailedLoginAttempt();
            return;
        }

        // Skips the world selection while LoginManager would refuse anyway.
        if (LoginLatch.get(activeProfile.getName()).isPresent()) {
            if (!loginLatchLogged) {
                log.info("[BreakHandlerV2] Automatic logins are stopped for this profile - fix the account, then press Load profile in the Microbot profile panel");
                if (config.notifyOnLoginFail()) {
                    sendDiscordNotification("Login Stopped",
                        "Automatic logins are stopped for this profile. Fix the account, then press Load profile in the Microbot profile panel.");
                }
                loginLatchLogged = true;
            }
            return;
        }
        loginLatchLogged = false;
        if (LoginManager.inputHeld() || LoginManager.isLoginAttemptActive()) {
            return;
        }

        // Select world based on configuration
        int targetWorld = selectWorld();

        if (targetWorld == -1) {
            log.error("[BreakHandlerV2] Failed to select valid world");
            recordFailedLoginAttempt();
            return;
        }

        log.info("[BreakHandlerV2] Attempting login to world {} (attempt {}/{})",
                 targetWorld, loginRetryCount + 1, MAX_LOGIN_ATTEMPTS);

        // Perform login
        boolean loginInitiated = LoginManager.login(
            activeProfile.getName(),
            activeProfile.getPassword(),
            targetWorld
        );

        LoginManager.Refusal refusal = loginInitiated ? null : LoginManager.lastRefusal();
        if (loginInitiated) {
            loginRetryCount++;
            loginAttemptTime = Instant.now();
            transitionToState(BreakHandlerV2State.LOGGING_IN);
        } else if (refusal != LoginManager.Refusal.BUSY && refusal != LoginManager.Refusal.INPUT_HELD
                && refusal != LoginManager.Refusal.THROTTLED && refusal != LoginManager.Refusal.LATCHED) {
            // waiting for another login, the user or the throttle is not a failed attempt; a stop is logged on the next tick
            log.error("[BreakHandlerV2] Failed to initiate login");
            recordFailedLoginAttempt();
        }
    }

    private boolean waitForLoginLockout() {
        if (!LoginManager.checkLoginLockout()) {
            loginLockoutLogged = false;
            return false;
        }
        if (!loginLockoutLogged) {
            long remainingSeconds = TimeUnit.MILLISECONDS.toSeconds(LoginLockout.getInstance().remainingMillis());
            log.warn("[BreakHandlerV2] Too many login attempts - waiting {}s before logging in again", remainingSeconds);
            if (config.notifyOnLoginFail()) {
                sendDiscordNotification("Login Paused",
                    "Too many login attempts. Waiting " + (remainingSeconds / 60 + 1) + " minutes before retrying.");
            }
            loginLockoutLogged = true;
        }
        loginRetryCount = Math.min(Math.max(loginRetryCount, INITIAL_FAST_RETRIES), MAX_LOGIN_ATTEMPTS - 1);
        return true;
    }

    /**
     * Calculate exponential backoff delay for login retries
     * First 3 attempts: 5s delay
     * After that: 30s, 60s, 90s, 120s, etc.
     */
    private int calculateLoginBackoffDelay(int attemptCount) {
        if (attemptCount < INITIAL_FAST_RETRIES) {
            return 5000; // 5 seconds for initial retries
        }
        // Exponential backoff: 30s * (attempt - 3)
        int backoffMultiplier = attemptCount - INITIAL_FAST_RETRIES + 1;
        return BACKOFF_BASE_DELAY_MS * backoffMultiplier;
    }

    /**
     * Handle LOGGING_IN state
     * Monitors login progress
     */
    private void handleLoggingIn() {
        // Check if logged in
        if (Microbot.isLoggedIn()) {
            log.info("[BreakHandlerV2] Login successful");
            sendDiscordNotification("Login Successful",
                "Logged into world " + getCurrentWorld());
            clearPersistedBreakState();
            transitionToState(BreakHandlerV2State.BREAK_ENDING);
            return;
        }

        if (LoginManager.checkLoginLockout()) {
            transitionToState(BreakHandlerV2State.LOGIN_REQUESTED);
            return;
        }

        // Check for timeout (10 seconds)
        if (loginAttemptTime != null &&
            Instant.now().isAfter(loginAttemptTime.plusSeconds(10))) {
            log.warn("[BreakHandlerV2] Login timeout, retrying");
            scheduleLoginRetry();
            transitionToState(BreakHandlerV2State.LOGIN_REQUESTED);
        }
    }

    /**
     * Handle LOGIN_EXTENDED_SLEEP state
     * Extended wait after multiple failed login attempts, then a fresh round of login attempts
     */
    private void handleLoginExtendedSleep() {
        if (Microbot.isLoggedIn()) {
            log.info("[BreakHandlerV2] Logged in during extended sleep");
            extendedSleepEndsAt = null;
            transitionToState(BreakHandlerV2State.BREAK_ENDING);
            return;
        }

        if (extendedSleepEndsAt == null) {
            extendedSleepEndsAt = Instant.now().plus(LOGIN_EXTENDED_SLEEP);
        }
        if (Instant.now().isBefore(extendedSleepEndsAt)) {
            return;
        }

        if (!canSelfLogin()) {
            endBreakWithoutLogin();
            return;
        }

        log.info("[BreakHandlerV2] Extended sleep over, retrying login");
        extendedSleepEndsAt = null;
        requestLogin();
    }

    /**
     * Handle BREAK_ENDING state
     * Finalizes break and schedules next break
     */
    private void handleBreakEnding() {
        log.info("[BreakHandlerV2] Break cycle complete");

        // set restart delay window
        pluginRestartAllowedAt = Instant.now().plusSeconds(Math.max(0, config.startPluginDelaySeconds()));

        startConfiguredPluginIfNeeded();

        boolean completedLongBreak = currentBreakIsLong || longBreakDue;
        boolean completedMegaBreak = currentBreakIsMega || megaBreakDue;
        boolean keepPendingBreak = resumingAfterDisconnect
                && nextBreakTime != null
                && Instant.now().isBefore(nextBreakTime);

        // Reset variables
        breakEndTime = null;
        loginAttemptTime = null;
        nextLoginAttemptAt = null;
        extendedSleepEndsAt = null;
        resumingAfterDisconnect = false;
        loginRetryCount = 0;
        safetyCheckAttempts = 0;
        preBreakWorld = -1;
        unexpectedLogoutDetected = false;
        pluginStopTriggered = false;
        pluginRestartAllowedAt = Instant.MIN;
        pluginStopEarliestTime = Instant.MIN;

        // Unpause scripts
        Microbot.pauseAllScripts.set(false);

        if (keepPendingBreak) {
            log.info("[BreakHandlerV2] Logged back in after a disconnect; next break still at {}", nextBreakTime);
            updatePluginStopLeadTime();
        } else {
            // Schedule next break. A normal break must not reset the pending long-break timer.
            scheduleNextBreak(completedLongBreak, completedMegaBreak);

            String breakMessage = nextBreakTime != null
                    ? "Next break scheduled for " + nextBreakTime
                    : "Using play schedule: " + config.playSchedule().displayString();
            if (config.notifyOnBreakEnd()) {
                sendDiscordNotification("Break Ended", breakMessage);
            }
        }
        clearPersistedBreakState();

        transitionToState(BreakHandlerV2State.WAITING_FOR_BREAK);
    }

    /**
     * Handle PROFILE_SWITCHING state
     * Future implementation for multi-account support
     */
    private void handleProfileSwitching() {
        // Placeholder for future profile switching functionality
        log.info("[BreakHandlerV2] Profile switching not yet implemented");
        transitionToState(BreakHandlerV2State.WAITING_FOR_BREAK);
    }

    /**
     * Detect unexpected logout (kicked, disconnected, etc.)
     * Handles case where player is logged out while waiting for a scheduled break
     */
    private void detectUnexpectedLogout() {
        // Only check if we're in WAITING_FOR_BREAK state and have a scheduled break
        if (BreakHandlerV2State.getCurrentState() != BreakHandlerV2State.WAITING_FOR_BREAK) {
            unexpectedLogoutDetected = false; // Reset flag when not in WAITING_FOR_BREAK
            return;
        }

        if (nextBreakTime == null) {
            return;
        }

        // Reset flag when player is logged in
        if (Microbot.isLoggedIn()) {
            unexpectedLogoutDetected = false;
            return;
        }

        // Transient game states during region/plane transitions (e.g. climbing the Mining Guild
        // ladder to bank) briefly report !isLoggedIn() with GameState LOADING/HOPPING/LOGGING_IN.
        // Those are NOT logouts; treating them as one fires a false break cycle that reschedules
        // the next break and can starve real breaks entirely. Only act on a genuine logged-out
        // GameState (LOGIN_SCREEN / CONNECTION_LOST), not the transition states.
        GameState gameState = Microbot.getClient() != null ? Microbot.getClient().getGameState() : null;
        boolean genuinelyLoggedOut = gameState == GameState.LOGIN_SCREEN || gameState == GameState.CONNECTION_LOST;

        // Check if player is logged out unexpectedly
        if (genuinelyLoggedOut && !unexpectedLogoutDetected && !terminalLogoutHold.isActive()) {
            long secondsUntilBreak = Instant.now().until(nextBreakTime, ChronoUnit.SECONDS);

            if (secondsUntilBreak > 0) {
                log.warn("[BreakHandlerV2] Unexpected logout detected with {}s until scheduled break", secondsUntilBreak);
                unexpectedLogoutDetected = true; // Prevent repeated detections

                // Handle based on configuration
                if (canSelfLogin()) {
                    log.info("[BreakHandlerV2] Auto-login enabled, attempting to log back in");
                    resumingAfterDisconnect = true;
                    requestLogin();
                } else {
                    log.info("[BreakHandlerV2] Auto-login disabled, pausing break timer");
                    // Keep the state as WAITING_FOR_BREAK but don't count time while logged out
                    // The timer will resume when player logs back in manually
                    sendDiscordNotification("Unexpected Logout",
                        "Player logged out with " + (secondsUntilBreak / 60) + " minutes until break.\nAuto-login is disabled.");
                }
            }
        }
    }

    /**
     * Ensures we are logged out while a break timer is active.
     */
    private void enforceLogoutDuringActiveBreak() {
        long breakRemainingSeconds = getBreakTimeRemaining();

        if (breakRemainingSeconds <= 0 || !Microbot.isLoggedIn() || !logoutBreakActive) {
            return;
        }

        BreakHandlerV2State state = BreakHandlerV2State.getCurrentState();

        if (state != BreakHandlerV2State.LOGOUT_REQUESTED &&
            state != BreakHandlerV2State.INITIATING_BREAK) {
            log.warn("[BreakHandlerV2] Break active ({}s remaining) but player is logged in; forcing logout",
                breakRemainingSeconds);
            transitionToState(BreakHandlerV2State.LOGOUT_REQUESTED);
        }
    }

    /**
     * If a secondary break timer expires while another break is active, fold it into the
     * current break instead of dropping it or starting a competing break cycle.
     */
    private void mergeSecondaryBreaksIntoActiveBreakIfDue() {
        if (config == null || breakEndTime == null || !BreakHandlerV2State.isBreakActive()) {
            return;
        }

        Instant now = Instant.now();
        boolean merged = false;
        StringBuilder mergedTypes = new StringBuilder();

        if (config.enableLongBreaks() && nextLongBreakTime != null && !now.isBefore(nextLongBreakTime)) {
            longBreakDue = true;
            nextLongBreakTime = null;
            mergedTypes.append("long");

            if (!currentBreakIsLong && !currentBreakIsMega) {
                currentBreakIsLong = true;
                long longBreakDuration = calculateLongBreakDuration();
                Instant mergedBreakEndTime = now.plus(longBreakDuration, ChronoUnit.MILLIS);
                if (mergedBreakEndTime.isAfter(breakEndTime)) {
                    breakEndTime = mergedBreakEndTime;
                    currentBreakDuration = Math.max(0, now.until(breakEndTime, ChronoUnit.MILLIS));
                    merged = true;
                }
            }
        }

        if (config.enableMegaBreaks() && nextMegaBreakTime != null && !now.isBefore(nextMegaBreakTime)) {
            megaBreakDue = true;
            nextMegaBreakTime = null;
            if (mergedTypes.length() > 0) {
                mergedTypes.append(" + ");
            }
            mergedTypes.append("mega");

            if (!currentBreakIsMega) {
                currentBreakIsMega = true;
                currentBreakIsLong = false;
                long megaBreakDuration = calculateMegaBreakDuration();
                Instant mergedBreakEndTime = now.plus(megaBreakDuration, ChronoUnit.MILLIS);
                if (mergedBreakEndTime.isAfter(breakEndTime)) {
                    breakEndTime = mergedBreakEndTime;
                    currentBreakDuration = Math.max(0, now.until(breakEndTime, ChronoUnit.MILLIS));
                    merged = true;
                }
            }
        }

        if (mergedTypes.length() == 0) {
            return;
        }

        if (merged) {
            persistBreakState(logoutBreakActive);
        }

        log.info("[BreakHandlerV2] {} break timer(s) merged into active break; break now ends at {}", mergedTypes, breakEndTime);
        sendDiscordNotification("Break Timer Merged",
            "A " + mergedTypes + " break became due during an active break.\nNew remaining duration: " +
                Math.max(0, Instant.now().until(breakEndTime, ChronoUnit.MINUTES)) + " minutes");
    }

    /**
     * Select world based on configuration and profile
     */
	private int selectWorld() {
		// When world switching is disabled, reuse whatever world is already selected
		if (config.ignoreWorldSwitching()) {
			int currentWorld = getCurrentWorld();
			log.info("[BreakHandlerV2] World switching ignored; reusing current selected world {}", currentWorld);
			return currentWorld > 0 ? currentWorld : -1; // -1 skips setWorld(), leaving client selection unchanged
		}

		boolean membersOnly = config.respectMemberStatus() &&
		                      activeProfile != null &&
		                      activeProfile.isMember();

		WorldRegion region = config.regionPreference().getWorldRegion();
		Integer preferredWorld = resolveProfilePreferredWorld(region);

		int targetWorld = -1;

		switch (config.worldSelectionMode()) {
			case CURRENT_PREFERRED_WORLD:
				if (preferredWorld != null) {
					targetWorld = preferredWorld;
					break;
				}

				if (preBreakWorld != -1 && Rs2WorldUtil.canAccessWorld(preBreakWorld)) {
					targetWorld = preBreakWorld;
					break;
				}

				targetWorld = Rs2WorldUtil.getRandomAccessibleWorldFromRegion(
					region,
					config.avoidEmptyWorlds(),
					config.avoidOvercrowdedWorlds(),
					membersOnly
				);
				break;

			case RANDOM_WORLD:
				targetWorld = Rs2WorldUtil.getRandomAccessibleWorld(
					config.avoidEmptyWorlds(),
					config.avoidOvercrowdedWorlds(),
					membersOnly
				);
				break;

			case REGIONAL_RANDOM:
				targetWorld = Rs2WorldUtil.getRandomAccessibleWorldFromRegion(
					region,
					config.avoidEmptyWorlds(),
					config.avoidOvercrowdedWorlds(),
					membersOnly
				);
				break;

			case BEST_POPULATION:
				targetWorld = Rs2WorldUtil.getBestAccessibleWorldForLogin(
					false, // by population, not ping
					region,
					config.avoidEmptyWorlds(),
					config.avoidOvercrowdedWorlds(),
					membersOnly
				);
				break;

			case BEST_PING:
				targetWorld = Rs2WorldUtil.getBestAccessibleWorldForLogin(
					true, // by ping
					region,
					config.avoidEmptyWorlds(),
					config.avoidOvercrowdedWorlds(),
					membersOnly
				);
				break;
		}

		if (targetWorld == -1) {
			int currentWorld = getCurrentWorld();
			if (currentWorld > 0 && (!isWorldListAvailable() || Rs2WorldUtil.canAccessWorld(currentWorld))) {
				log.warn("[BreakHandlerV2] No world found for mode {}; logging in to the current world {}",
				         config.worldSelectionMode(), currentWorld);
				return currentWorld;
			}
		}

		log.info("[BreakHandlerV2] Selected world: {} (mode: {}, members: {})",
		         targetWorld, config.worldSelectionMode(), membersOnly);

		return targetWorld;
	}

	private static boolean isWorldListAvailable() {
		return Microbot.getWorldService() != null && Microbot.getWorldService().getWorlds() != null;
	}

	private static int getCurrentWorld() {
		if (Microbot.getClient() == null || Microbot.getClientThread() == null) {
			return -1;
		}
		return Microbot.getClientThread()
			.runOnClientThreadOptional(() -> Microbot.getClient().getWorld())
			.orElse(-1);
	}

	private Integer resolveProfilePreferredWorld(WorldRegion region) {
		if (activeProfile == null || activeProfile.getSelectedWorld() == null) {
			return null;
		}

		int selectedWorld = activeProfile.getSelectedWorld();

		// -1 = random members world, -2 = random F2P world
		if (selectedWorld == -1) {
			if (!config.respectMemberStatus() || activeProfile.isMember()) {
				return Rs2WorldUtil.getRandomAccessibleWorldFromRegion(
					region,
					config.avoidEmptyWorlds(),
					config.avoidOvercrowdedWorlds(),
					true
				);
			}
			log.warn("[BreakHandlerV2] Profile requests random members world but account is F2P");
			return null;
		}

		if (selectedWorld == -2) {
			return Rs2WorldUtil.getRandomAccessibleWorldFromRegion(
				region,
				config.avoidEmptyWorlds(),
				config.avoidOvercrowdedWorlds(),
				false
			);
		}

		if (!Rs2WorldUtil.canAccessWorld(selectedWorld)) {
			log.warn("[BreakHandlerV2] Profile preferred world {} is not accessible, falling back", selectedWorld);
			return null;
		}

		return selectedWorld;
	}

	/**
	 * Schedule the next break
	 */
	private void scheduleNextBreak(boolean rescheduleLongBreak, boolean rescheduleMegaBreak) {
        longBreakDue = false;
        megaBreakDue = false;
        currentBreakIsLong = false;
        currentBreakIsMega = false;
		if (config.usePlaySchedule()) {
			if (!config.playSchedule().isOutsideSchedule()) {
				Duration timeUntilEnd = config.playSchedule().timeUntilScheduleEnds();
				nextBreakTime = Instant.now().plus(timeUntilEnd);
                nextLongBreakTime = null;
                nextMegaBreakTime = null;
                log.info("[BreakHandlerV2] Play schedule active ({}), break when schedule ends in {} minutes",
                        config.playSchedule().name(), timeUntilEnd.toMinutes());
            } else {
                nextBreakTime = null;
                nextLongBreakTime = null;
                nextMegaBreakTime = null;
                log.info("[BreakHandlerV2] Outside play schedule ({}), currently on break",
                        config.playSchedule().name());
            }
            updatePluginStopLeadTime();
            return;
        }

		int minMinutes = config.minPlaytime();
		int maxMinutes = config.maxPlaytime();

		int playtimeMinutes = Rs2Random.between(minMinutes, maxMinutes);
		nextBreakTime = Instant.now().plus(playtimeMinutes, ChronoUnit.MINUTES);

		log.info("[BreakHandlerV2] Next break in {} minutes", playtimeMinutes);

        if (config.enableLongBreaks()) {
            if (!rescheduleLongBreak && nextLongBreakTime != null) {
                log.info("[BreakHandlerV2] Keeping pending long break for {}", nextLongBreakTime);
            } else {
                int minLongMinutes = Math.min(config.minLongBreakInterval(), config.maxLongBreakInterval());
                int maxLongMinutes = Math.max(config.minLongBreakInterval(), config.maxLongBreakInterval());
                int longBreakMinutes = Rs2Random.between(minLongMinutes, maxLongMinutes);
                nextLongBreakTime = Instant.now().plus(longBreakMinutes, ChronoUnit.MINUTES);
                log.info("[BreakHandlerV2] Next long break in {} minutes", longBreakMinutes);
            }
        } else {
            nextLongBreakTime = null;
        }

        if (config.enableMegaBreaks()) {
            if (!rescheduleMegaBreak && nextMegaBreakTime != null) {
                log.info("[BreakHandlerV2] Keeping pending mega break for {}", nextMegaBreakTime);
            } else {
                int minMegaMinutes = Math.min(config.minMegaBreakInterval(), config.maxMegaBreakInterval());
                int maxMegaMinutes = Math.max(config.minMegaBreakInterval(), config.maxMegaBreakInterval());
                int megaBreakMinutes = Rs2Random.between(minMegaMinutes, maxMegaMinutes);
                nextMegaBreakTime = Instant.now().plus(megaBreakMinutes, ChronoUnit.MINUTES);
                log.info("[BreakHandlerV2] Next mega break in {} minutes", megaBreakMinutes);
            }
        } else {
            nextMegaBreakTime = null;
        }

        updatePluginStopLeadTime();
	}

    /**
     * Calculates when we should pre-stop the selected plugin before the break.
     */
    private void updatePluginStopLeadTime() {
        if (config == null) {
            pluginStopEarliestTime = Instant.MIN;
            return;
        }

        int leadSeconds = Math.max(0, config.stopPluginLeadSeconds());
        Instant nextStopRelevantBreakTime = getNextScheduledBreakTime();
        if (nextStopRelevantBreakTime != null && leadSeconds > 0) {
            pluginStopEarliestTime = nextStopRelevantBreakTime.minusSeconds(leadSeconds);
        } else {
            pluginStopEarliestTime = Instant.MIN;
        }
    }

    /**
     * If within the lead window, stop the configured plugin ahead of the break.
     */
    private void applyPreBreakPluginStopLead() {
        updatePluginStopLeadTime();

        if (pluginStopTriggered || config == null) {
            return;
        }

        if (pluginStopEarliestTime == null || pluginStopEarliestTime == Instant.MIN) {
            return;
        }

        if (Instant.now().isAfter(pluginStopEarliestTime) || Instant.now().equals(pluginStopEarliestTime)) {
            stopConfiguredPluginIfNeeded();
        }
    }

	/**
	 * Calculate break duration
	 */
    private long calculateBreakDuration() {
        // If outside play schedule, break until next play time
        if (isOutsidePlaySchedule()) {
            currentBreakIsLong = false;
            currentBreakIsMega = false;
            Duration timeUntilPlaySchedule = config.playSchedule().timeUntilNextSchedule();
            long durationMs = timeUntilPlaySchedule.toMillis();
			log.info("[BreakHandlerV2] Play schedule break duration: {} minutes (until next scheduled play time)",
					durationMs / 60000);
			return durationMs;
		}

        int minMinutes;
        int maxMinutes;
        if (megaBreakDue && config.enableMegaBreaks()) {
            currentBreakIsMega = true;
            currentBreakIsLong = false;
            minMinutes = Math.min(config.minMegaBreakDuration(), config.maxMegaBreakDuration());
            maxMinutes = Math.max(config.minMegaBreakDuration(), config.maxMegaBreakDuration());
        } else if (longBreakDue && config.enableLongBreaks()) {
            currentBreakIsLong = true;
            currentBreakIsMega = false;
            minMinutes = Math.min(config.minLongBreakDuration(), config.maxLongBreakDuration());
            maxMinutes = Math.max(config.minLongBreakDuration(), config.maxLongBreakDuration());
        } else {
            currentBreakIsLong = false;
            currentBreakIsMega = false;
            minMinutes = Math.min(config.minBreakDuration(), config.maxBreakDuration());
            maxMinutes = Math.max(config.minBreakDuration(), config.maxBreakDuration());
        }

		int breakMinutes = Rs2Random.between(minMinutes, maxMinutes);
		log.info("[BreakHandlerV2] {} duration: {} minutes", getCurrentBreakTypeName(), breakMinutes);

		return breakMinutes * 60000L; // Convert to milliseconds
	}

    private long calculateLongBreakDuration() {
        int minMinutes = Math.min(config.minLongBreakDuration(), config.maxLongBreakDuration());
        int maxMinutes = Math.max(config.minLongBreakDuration(), config.maxLongBreakDuration());
        int breakMinutes = Rs2Random.between(minMinutes, maxMinutes);
        log.info("[BreakHandlerV2] Merged long break duration: {} minutes", breakMinutes);
        return breakMinutes * 60000L;
    }

    private long calculateMegaBreakDuration() {
        int minMinutes = Math.min(config.minMegaBreakDuration(), config.maxMegaBreakDuration());
        int maxMinutes = Math.max(config.minMegaBreakDuration(), config.maxMegaBreakDuration());
        int breakMinutes = Rs2Random.between(minMinutes, maxMinutes);
        log.info("[BreakHandlerV2] Merged mega break duration: {} minutes", breakMinutes);
        return breakMinutes * 60000L;
    }

    /**
     * Stops a configured Microbot plugin once per break cycle.
     */
    private void stopConfiguredPluginIfNeeded() {
        if (BreakPreparation.hasParticipants()
                && (BreakHandlerV2State.getCurrentState() == BreakHandlerV2State.WAITING_FOR_BREAK
                || BreakPreparation.shouldDeferBreak())) {
            return;
        }
        if (pluginStopTriggered || config == null) {
            return;
        }

        // Respect pre-break lead time while waiting
        if (BreakHandlerV2State.getCurrentState() == BreakHandlerV2State.WAITING_FOR_BREAK
                && pluginStopEarliestTime != null
                && pluginStopEarliestTime != Instant.MIN
                && Instant.now().isBefore(pluginStopEarliestTime)) {
            return;
        }

        String normalizedSelection = PluginStopHelper.normalizeStoredValue(config.pluginToStop(), Microbot.getPluginManager());
        if (PluginStopHelper.isNone(normalizedSelection)) {
            return;
        }

        Plugin pluginInstance = PluginStopHelper.findPluginInstance(
                normalizedSelection,
                config.pluginToStop(),
                Microbot.getPluginManager());

        if (pluginInstance == null) {
            log.warn("[BreakHandlerV2] Could not resolve plugin to stop for value '{}' (normalized '{}')",
                    config.pluginToStop(), normalizedSelection);
            return;
        }

        if (Microbot.getPluginManager().isPluginAlwaysOn(pluginInstance)) {
            log.warn("[BreakHandlerV2] {} is always on and can't be stopped during breaks, so it will keep running. "
                            + "To pause your script on breaks, choose the script itself under Stop Plugin On Break.",
                    PluginStopHelper.resolveDisplayName(normalizedSelection, Microbot.getPluginManager()));
            pluginStopTriggered = true;
            pluginRestartPending = false;
            return;
        }

        boolean wasEnabled = Microbot.isPluginEnabled(pluginInstance);
        boolean stopResult = Microbot.stopPlugin(pluginInstance);
        boolean nowEnabled = Microbot.isPluginEnabled(pluginInstance);

        log.info("[BreakHandlerV2] Stop request for {} -> {} (wasEnabled={}, nowEnabled={}, stopResult={})",
                PluginStopHelper.resolveDisplayName(normalizedSelection, Microbot.getPluginManager()),
                (!nowEnabled) ? "stopped/closed" : "still active",
                wasEnabled, nowEnabled, stopResult);

        sleep(5000);

        if (!nowEnabled) {
            pluginStopTriggered = true;
            pluginRestartPending = true;
            stoppedPluginClassName = normalizedSelection;
            // Ensure any running scripts pause while stopped
            Microbot.pauseAllScripts.set(true);
        } else {
            // Leave pluginStopTriggered false so we can retry on the next tick
            pluginRestartPending = false;
        }
    }

    /**
     * Starts previously stopped plugin after break ends.
     */
    private void startConfiguredPluginIfNeeded() {
        if (!pluginRestartPending || PluginStopHelper.isNone(stoppedPluginClassName)) {
            return;
        }

        if (pluginRestartAllowedAt != null
                && pluginRestartAllowedAt != Instant.MIN
                && Instant.now().isBefore(pluginRestartAllowedAt)) {
            return;
        }

        Plugin pluginInstance = PluginStopHelper.findPluginInstance(
                stoppedPluginClassName,
                stoppedPluginClassName,
                Microbot.getPluginManager());

        if (pluginInstance == null) {
            log.warn("[BreakHandlerV2] Could not resolve plugin to restart for stored class '{}'", stoppedPluginClassName);
        }

        boolean started = pluginInstance != null
                ? Microbot.startPlugin(pluginInstance)
                : Microbot.startPlugin(stoppedPluginClassName);
        boolean nowEnabled = Microbot.isPluginEnabled(pluginInstance != null ? pluginInstance : Microbot.getPlugin(stoppedPluginClassName));

        log.info("[BreakHandlerV2] Restart request for {} -> {} (startedCall={}, nowEnabled={})",
                PluginStopHelper.resolveDisplayName(stoppedPluginClassName, Microbot.getPluginManager()),
                nowEnabled ? "running" : "not running",
                started, nowEnabled);

        if (nowEnabled) {
            Microbot.pauseAllScripts.set(false);
            pluginRestartPending = false;
            stoppedPluginClassName = PluginStopOption.NONE_VALUE;
            pluginRestartAllowedAt = Instant.MIN;
        }
    }

    /**
     * Safely attempts to restart the configured plugin when the client is logged in.
     */
    private void attemptPluginRestartIfLoggedIn() {
        if (!pluginRestartPending || !Microbot.isLoggedIn()) {
            return;
        }
        // Don't restart while a break (or its login flow) is still active
        if (BreakHandlerV2State.isBreakActive()) {
            return;
        }
        startConfiguredPluginIfNeeded();
    }

    /**
     * Transition to a new state
     */
    private void transitionToState(BreakHandlerV2State newState) {
        if (newState == BreakHandlerV2State.WAITING_FOR_BREAK) {
            BreakPreparation.finishBreak();
        }
        BreakHandlerV2State oldState = BreakHandlerV2State.getCurrentState();
        log.info("[BreakHandlerV2] State transition: {} -> {}", oldState, newState);
        BreakHandlerV2State.setState(newState);
        if (newState == BreakHandlerV2State.LOGGED_OUT) {
            net.runelite.client.plugins.microbot.util.antiban.SessionFatigue.endSession();
        }
    }

    /**
     * Send Discord notification if enabled
     */
    private void sendDiscordNotification(String title, String message) {
        if (!config.enableDiscordWebhook()) {
            return;
        }

        if (activeProfile == null || activeProfile.getDiscordWebhookUrl() == null) {
            return;
        }

        try {
            String playerName = activeProfile.getName();
            Rs2Discord.sendCustomNotification(
                title,
                message,
                Rs2Discord.convertColorToInt(Color.CYAN),
                playerName != null ? playerName : "Unknown",
                "BreakHandler V2"
            );
        } catch (Exception ex) {
            log.error("[BreakHandlerV2] Failed to send Discord notification", ex);
        }
    }

    /**
     * Get time until next break in seconds
     */
    public long getTimeUntilBreak() {
        if (nextBreakTime == null) {
            return -1;
        }
        return Instant.now().until(nextBreakTime, ChronoUnit.SECONDS);
    }

    public long getTimeUntilLongBreak() {
        if (nextLongBreakTime == null) {
            return -1;
        }
        return Instant.now().until(nextLongBreakTime, ChronoUnit.SECONDS);
    }

    public long getTimeUntilMegaBreak() {
        if (nextMegaBreakTime == null) {
            return -1;
        }
        return Instant.now().until(nextMegaBreakTime, ChronoUnit.SECONDS);
    }

    public long getTimeUntilNextScheduledBreak() {
        Instant nextScheduledBreak = getNextScheduledBreakTime();
        if (nextScheduledBreak == null) {
            return -1;
        }
        return Instant.now().until(nextScheduledBreak, ChronoUnit.SECONDS);
    }

    public boolean isCurrentBreakLong() {
        return currentBreakIsLong;
    }

    public boolean isCurrentBreakMega() {
        return currentBreakIsMega;
    }

    public String getCurrentBreakTypeName() {
        if (currentBreakIsMega) {
            return "Mega break";
        }
        if (currentBreakIsLong) {
            return "Long break";
        }
        return "Break";
    }

    private Instant getNextScheduledBreakTime() {
        Instant nextScheduledBreak = nextBreakTime;
        if (nextLongBreakTime != null && (nextScheduledBreak == null || nextLongBreakTime.isBefore(nextScheduledBreak))) {
            nextScheduledBreak = nextLongBreakTime;
        }
        if (nextMegaBreakTime != null && (nextScheduledBreak == null || nextMegaBreakTime.isBefore(nextScheduledBreak))) {
            nextScheduledBreak = nextMegaBreakTime;
        }
        return nextScheduledBreak;
    }

    /**
     * Get time remaining in break in seconds
     */
    public long getBreakTimeRemaining() {
        if (breakEndTime == null) {
            return -1;
        }
        return Instant.now().until(breakEndTime, ChronoUnit.SECONDS);
    }

    /**
     * Checks if currently outside play schedule hours.
     */
    private boolean isOutsidePlaySchedule() {
        return config.usePlaySchedule() && config.playSchedule().isOutsideSchedule();
    }

    @Override
    public void shutdown() {
        tickGuard.stop();
        super.shutdown();
        log.info("[BreakHandlerV2] Shutting down");
        if (!tickGuard.awaitIdle(TICK_STOP_TIMEOUT_MS)) {
            log.warn("[BreakHandlerV2] Main loop still running after {}ms; resetting break state anyway", TICK_STOP_TIMEOUT_MS);
        }
        BreakPreparation.finishBreak();
        clearPersistedBreakState();

        // Reset state
        BreakHandlerV2State.setState(BreakHandlerV2State.WAITING_FOR_BREAK);
        Microbot.pauseAllScripts.set(false);
        loginLatchLogged = false; // singleton: the next run reports a latch again

        // Clear timers
        nextBreakTime = null;
        nextLongBreakTime = null;
        nextMegaBreakTime = null;
        breakEndTime = null;
        loginAttemptTime = null;
        nextLoginAttemptAt = null;
        extendedSleepEndsAt = null;

        // Reset counters and flags
        unexpectedLogoutDetected = false;
        resumingAfterDisconnect = false;
        loginRetryCount = 0;
        safetyCheckAttempts = 0;
        logoutBreakActive = false;
        longBreakDue = false;
        megaBreakDue = false;
        currentBreakIsLong = false;
        currentBreakIsMega = false;
        pluginStopTriggered = false;
        pluginRestartPending = false;
        stoppedPluginClassName = PluginStopOption.NONE_VALUE;
        pluginRestartAllowedAt = Instant.MIN;
        pluginStopEarliestTime = Instant.MIN;
    }

    private void updateWindowTitle() {
        BreakHandlerV2State state = BreakHandlerV2State.getCurrentState();

        if (getBreakTimeRemaining() > 0) {
            ClientUI.getFrame().setTitle(originalWindowTitle + " - " + state.toString() + ": " +
                    formatDuration(Duration.ofSeconds(Math.max(0, getBreakTimeRemaining()))));
        }
    }

    /**
     * Rehydrates a persisted break if one is saved and still active.
     */
    private void restorePersistedBreakState() {
        if (Microbot.getConfigManager() == null) {
            return;
        }

        Long savedEnd = Microbot.getConfigManager().getConfiguration(BreakHandlerV2Config.configGroup, PERSISTED_BREAK_END_KEY, Long.class);
        Boolean savedLogout = Microbot.getConfigManager().getConfiguration(BreakHandlerV2Config.configGroup, PERSISTED_BREAK_LOGOUT_KEY, Boolean.class);

        if (savedEnd == null) {
            return;
        }

        Instant persistedEnd = Instant.ofEpochMilli(savedEnd);
        if (persistedEnd.isAfter(Instant.now())) {
            breakEndTime = persistedEnd;
            logoutBreakActive = Boolean.TRUE.equals(savedLogout);
            log.info("[BreakHandlerV2] Restored active break until {}", breakEndTime);
            stopConfiguredPluginIfNeeded();

            if (Boolean.TRUE.equals(savedLogout)) {
                if (Microbot.isLoggedIn()) {
                    transitionToState(BreakHandlerV2State.INITIATING_BREAK);
                } else {
                    transitionToState(BreakHandlerV2State.LOGGED_OUT);
                }
            } else {
                restoredPauseNeedsPreparation = Microbot.isLoggedIn() && BreakPreparation.hasParticipants();
                if (!restoredPauseNeedsPreparation) {
                    Microbot.pauseAllScripts.set(true);
                }
                transitionToState(BreakHandlerV2State.BREAK_REQUESTED);
            }
        } else {
            clearPersistedBreakState();
        }
    }

    /**
     * Starts a break immediately if the current time is outside the configured play schedule.
     */
    private void initializeBreakIfOutsideSchedule() {
        if (!isOutsidePlaySchedule()) {
            return;
        }

        if (Microbot.isLoggedIn() && BreakPreparation.hasParticipants()) {
            transitionToState(BreakHandlerV2State.BREAK_REQUESTED);
            return;
        }

        setBreakTimer(true);
        recordBreakActivated();
        stopConfiguredPluginIfNeeded();
        sendBreakStartedNotification(true);
        log.info("[BreakHandlerV2] Outside play schedule on startup, enforcing break until {}", breakEndTime);

        if (Microbot.isLoggedIn()) {
            transitionToState(BreakHandlerV2State.INITIATING_BREAK);
        } else {
            transitionToState(BreakHandlerV2State.LOGGED_OUT);
        }
    }

    private void persistBreakState(boolean logoutBreak) {
        if (Microbot.getConfigManager() == null || breakEndTime == null) {
            return;
        }
        logoutBreakActive = logoutBreak;
        Microbot.getConfigManager().setConfiguration(BreakHandlerV2Config.configGroup, PERSISTED_BREAK_END_KEY, breakEndTime.toEpochMilli());
        Microbot.getConfigManager().setConfiguration(BreakHandlerV2Config.configGroup, PERSISTED_BREAK_LOGOUT_KEY, logoutBreak);
    }

    private void clearPersistedBreakState() {
        if (Microbot.getConfigManager() == null) {
            return;
        }
        logoutBreakActive = false;
        Microbot.getConfigManager().unsetConfiguration(BreakHandlerV2Config.configGroup, PERSISTED_BREAK_END_KEY);
        Microbot.getConfigManager().unsetConfiguration(BreakHandlerV2Config.configGroup, PERSISTED_BREAK_LOGOUT_KEY);
    }

    private void extendBreakUntilSchedule() {
        setBreakTimer(true);
        log.info("[BreakHandlerV2] Still outside play schedule; staying logged out until {}", breakEndTime);
    }

    private void beginPauseBreak() {
        setBreakTimer(false);
        recordBreakActivated();
        sendBreakStartedNotification(false);
        Microbot.pauseAllScripts.set(true);
    }

    /** Cancels failed preparation and releases the pause so normal script processing can resume. */
    private boolean cancelFailedPreparation() {
        if (!BreakPreparation.isAborted()) {
            return false;
        }
        log.warn("[BreakHandlerV2] Break preparation failed or timed out; cancelling this request");
        restoredPauseNeedsPreparation = false;
        breakEndTime = null;
        Microbot.pauseAllScripts.set(false);
        clearPersistedBreakState();
        scheduleNextBreak(true, true);
        transitionToState(BreakHandlerV2State.WAITING_FOR_BREAK);
        return true;
    }

    private void beginLogoutBreak() {
        startLogoutBreakTimerIfNeeded();
        transitionToState(BreakHandlerV2State.LOGOUT_REQUESTED);
    }

    private void startLogoutBreakTimerIfNeeded() {
        if (breakEndTime != null) {
            log.info("[BreakHandlerV2] Resuming active break until {}", breakEndTime);
            return;
        }
        setBreakTimer(true);
        recordBreakActivated();
        sendBreakStartedNotification(true);
    }

    private void setBreakTimer(boolean logoutBreak) {
        currentBreakDuration = calculateBreakDuration();
        breakEndTime = Instant.now().plus(currentBreakDuration, ChronoUnit.MILLIS);
        persistBreakState(logoutBreak);
    }

    private void recordBreakActivated() {
        breaksActivatedCount++;
        log.info("[BreakHandlerV2] Breaks activated this run: {}", breaksActivatedCount);
    }

    public long getScriptActiveSeconds() {
        if (scriptStartedAt == null) {
            return 0;
        }
        return Math.max(0, scriptStartedAt.until(Instant.now(), ChronoUnit.SECONDS));
    }

    public int getBreaksActivatedCount() {
        return breaksActivatedCount;
    }

    private void sendBreakStartedNotification(boolean logoutBreak) {
        String breakType = getCurrentBreakTypeName();
        String message = logoutBreak
            ? "Type: " + breakType + " (logout)\nDuration: " + (currentBreakDuration / 60000) + " minutes"
            : "Type: " + breakType + "\nDuration: " + (currentBreakDuration / 60000) + " minutes (no logout)";
        if (config.notifyOnBreakStart()) {
            sendDiscordNotification("Break Started", message);
        }
    }

    /**
     * Formats a duration with header text.
     */
    public static String formatDuration(Duration duration, String header) {
        return String.format(header + " %s", formatDuration(duration));
    }

    /**
     * Formats a duration into HH:MM:SS format.
     */
    public static String formatDuration(Duration duration) {
        if (duration == null || duration.isNegative() || duration.isZero()) {
            return "00:00:00";
        }
        long hours = duration.toHours();
        long minutes = duration.toMinutes() % 60;
        long seconds = duration.getSeconds() % 60;
        return String.format("%02d:%02d:%02d", hours, minutes, seconds);
    }
}
