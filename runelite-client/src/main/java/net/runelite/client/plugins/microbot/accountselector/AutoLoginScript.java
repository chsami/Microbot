package net.runelite.client.plugins.microbot.accountselector;

import lombok.extern.slf4j.Slf4j;
import net.runelite.api.GameState;
import net.runelite.client.config.ConfigProfile;
import net.runelite.client.game.WorldService;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.Script;
import net.runelite.client.plugins.microbot.breakhandler.BreakHandlerScript;
import net.runelite.client.plugins.microbot.breakhandler.breakhandlerv2.BreakHandlerV2State;
import net.runelite.client.plugins.microbot.util.discord.Rs2Discord;
import net.runelite.client.plugins.microbot.util.discord.models.DiscordEmbed;
import net.runelite.client.plugins.microbot.util.player.Rs2Player;
import net.runelite.client.plugins.microbot.util.player.Rs2PlayerModel;
import net.runelite.client.plugins.microbot.util.security.LoginLockout;
import net.runelite.client.plugins.microbot.util.security.LoginManager;
import net.runelite.client.plugins.microbot.util.security.MembershipRecorder;
import net.runelite.client.plugins.microbot.util.world.Rs2WorldUtil;
import net.runelite.client.plugins.microbot.util.world.WorldSelectionMode;
import net.runelite.http.api.worlds.World;
import net.runelite.http.api.worlds.WorldResult;
import net.runelite.http.api.worlds.WorldType;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

/**
 * Enhanced AutoLoginScript with intelligent world selection and login watchdog.
 * Provides robust login handling with retry logic and extended sleep states.
 */
@Slf4j
public class AutoLoginScript extends Script {

    // ban detection constants
    private static final int BANNED_LOGIN_INDEX = 14;

    static final int[] BACKOFF_SEQUENCE_SECONDS = {5, 15, 60, 300};

    static int computeRetryBackoffSeconds(int attemptsSoFar, int configuredBaseSeconds) {
        int idx = Math.min(Math.max(attemptsSoFar - 1, 0), BACKOFF_SEQUENCE_SECONDS.length - 1);
        int scheduleStep = BACKOFF_SEQUENCE_SECONDS[idx];
        int floor = Math.max(1, configuredBaseSeconds);
        int step = Math.max(scheduleStep, floor);
        double jitter = 0.7 + ThreadLocalRandom.current().nextDouble() * 0.6;
        long jittered = Math.round(step * jitter);
        return (int) Math.max(floor, jittered);
    }

    static boolean isBreakHandlerOwningLogin() {
        return BreakHandlerScript.isBreakActive()
                || BreakHandlerScript.isMicroBreakActive()
                || BreakHandlerV2State.isBreakActive();
    }

    static boolean canStartLogin(GameState gameState) {
        return gameState == GameState.LOGIN_SCREEN;
    }

    // ban detection state
    public static boolean isBanned = false;
    private static String lastKnownPlayerName = "";
    private boolean wasLoggedIn = false;

    // Login state management
    private enum LoginState {
        WAITING_FOR_LOGIN_SCREEN,
        ATTEMPTING_LOGIN,
        LOGIN_EXTENDED_SLEEP,
        ERROR
    }

    private LoginState loginState = LoginState.WAITING_FOR_LOGIN_SCREEN;
    private int retryCount = 0;
    private Instant loginWatchdogStartTime = null;
    private Instant extendedSleepStartTime = null;
    private Instant lastLoginAttemptTime = null;
    private long lastExtendedSleepLoggedMinute = -1;
    private boolean lockoutLogged = false;
    private final AutoLoginSuppression suppression = new AutoLoginSuppression();
    private final Set<String> worldNotices = ConcurrentHashMap.newKeySet();
    private Clock clock = Clock.systemUTC();

    void setClock(Clock clock) {
        this.clock = clock;
    }

    String getLoginStateName() {
        return loginState.name();
    }

    int getRetryCount() {
        return retryCount;
    }

    void suppressAutoLogin() {
        suppression.request();
    }

    void renewAutoLoginSuppression() {
        suppression.renew();
    }

    void holdAutoLoginLoggedOut() {
        suppression.holdLoggedOut(LoginManager.getGameState());
    }

    void resumeAutoLogin() {
        suppression.clear();
    }

    void observeSuppressionGameState(GameState gameState) {
        suppression.observe(gameState);
    }



    public boolean run(AutoLoginConfig autoLoginConfig) {
        log.info("Starting AutoLogin script with world selection");
        worldNotices.clear();

        mainScheduledFuture = scheduledExecutorService.scheduleWithFixedDelay(() -> {
            try {
                if (!super.run()) return;
                if (isBreakHandlerOwningLogin()) return;

                // check for ban detection first
                checkForBan();
                updatePlayerNameCache();

                // only continue with login if not banned
                if (!isBanned) {
                    processAutoLoginStateMachine(autoLoginConfig);
                }

            } catch (Exception ex) {
                log.error("Error in auto login script", ex);
                Microbot.logStackTrace(this.getClass().getSimpleName(), ex);
            }
        }, 0, 600, TimeUnit.MILLISECONDS);
        return true;
    }

    /**
     * Main state machine for auto login processing.
     */
    void processAutoLoginStateMachine(AutoLoginConfig config) {
        if (suppression.isSuppressed()) {
            resetLoginState();
            return;
        }
        switch (loginState) {
            case WAITING_FOR_LOGIN_SCREEN:
                handleWaitingForLoginScreenState(config);
                break;
            case ATTEMPTING_LOGIN:
                handleAttemptingLoginState(config);
                break;
            case LOGIN_EXTENDED_SLEEP:
                handleLoginExtendedSleepState(config);
                break;
            case ERROR:
                log.error("Auto login script in error state, shutting down plugin");
                shutdownPlugin();
                return;
        }
    }

    /**
     * State: WAITING_FOR_LOGIN_SCREEN
     * Monitoring for login screen to appear.
     */
    private void handleWaitingForLoginScreenState(AutoLoginConfig config) {
        if (Microbot.isLoggedIn()) {
            // reset state if already logged in
            resetLoginState();
            return;
        }

        if (!canStartLogin(LoginManager.getGameState())) {
            return;
        }

        if (waitForLoginLockout()) {
            return;
        }

        log.info("Login screen detected, initiating login");
        initiateLogin(config);
        transitionToState(LoginState.ATTEMPTING_LOGIN);
    }

    /**
     * State: ATTEMPTING_LOGIN
     * Currently attempting to log in with watchdog monitoring.
     */
    private void handleAttemptingLoginState(AutoLoginConfig config) {
        if (Microbot.isLoggedIn()) {
            log.info("Login successful");
            resetLoginState();
            transitionToState(LoginState.WAITING_FOR_LOGIN_SCREEN);
            return;
        }

        if (waitForLoginLockout()) {
            lastLoginAttemptTime = Instant.now(clock);
            loginWatchdogStartTime = null;
            return;
        }

        // check login watchdog timeout if enabled
        if (config.enableLoginWatchdog() && loginWatchdogStartTime != null) {
            long watchdogTime = Duration.between(loginWatchdogStartTime, Instant.now(clock)).toMinutes();
            if (watchdogTime >= config.loginWatchdogTimeout()) {
                log.warn("Login watchdog timeout reached after {} minutes, entering extended sleep", watchdogTime);
                extendedSleepStartTime = Instant.now(clock);
                transitionToState(LoginState.LOGIN_EXTENDED_SLEEP);
                return;
            }
        }

        if (LoginManager.getGameState() != GameState.LOGIN_SCREEN) {
            return;
        }

        // check if enough time has passed for retry — uses exponential backoff
        if (lastLoginAttemptTime != null) {
            long timeSinceLastAttempt = Duration.between(lastLoginAttemptTime, Instant.now(clock)).toSeconds();
            int backoff = computeRetryBackoffSeconds(retryCount, config.loginRetryDelay());
            if (timeSinceLastAttempt < backoff) {
                return;
            }
        }

        // check retry limit
        if (retryCount >= config.maxLoginRetries()) {
            if (config.enableLoginWatchdog()) {
                log.warn("Max login retries reached, entering extended sleep");
                extendedSleepStartTime = Instant.now(clock);
                transitionToState(LoginState.LOGIN_EXTENDED_SLEEP);
            } else {
                log.warn("Max login retries reached, resetting retry count");
                retryCount = 0;
            }
            return;
        }

        if (Microbot.getClient() != null) {
            log.info("Retrying login attempt {} of {}", retryCount + 1, config.maxLoginRetries());
            int currentLoginIndex = Microbot.getClient().getLoginIndex();
            if (Microbot.getClient().getLoginIndex() == 3 || Microbot.getClient().getLoginIndex() == 24) { // you were disconnected from the server.
                log.info("Detected disconnection screen");
                //should be handled in Login class, on next login call
            }
            if (currentLoginIndex == 4 || currentLoginIndex == 3) { // we are in the auth screen and cannot login
                // 3 mean wrong authentication
                log.error("Authentication failed, please check credentials");
                handleGeneralFailure("Authentication failed - invalid credentials");
                transitionToState(LoginState.ERROR);
                return;
            }
            if (currentLoginIndex == 34) { // we are not a member and cannot login
                log.error("Account is not a member, cannot login to members world");
                handleGeneralFailure("Account is not a member - cannot login to members world");
                transitionToState(LoginState.ERROR);
                return;
            }
            // check for ban screen before proceeding with login
            if (currentLoginIndex == BANNED_LOGIN_INDEX) {
                log.error("Ban screen detected during login attempt");
                handleBanDetection();
                transitionToState(LoginState.ERROR);
                return;
            }

            // we have to find out  other indexes that mean we cannot login
            initiateLogin(config);
        }
    }

    private boolean waitForLoginLockout() {
        if (!LoginManager.checkLoginLockout()) {
            lockoutLogged = false;
            return false;
        }
        if (!lockoutLogged) {
            log.warn("Too many login attempts - AutoLogin waiting {}s before the next attempt",
                    TimeUnit.MILLISECONDS.toSeconds(LoginLockout.getInstance().remainingMillis()));
            lockoutLogged = true;
        }
        return true;
    }

    /**
     * State: LOGIN_EXTENDED_SLEEP
     * Extended sleep state after login failures.
     */
    private void handleLoginExtendedSleepState(AutoLoginConfig config) {
        if (Microbot.isLoggedIn()) {
            log.info("Login successful during extended sleep");
            resetLoginState();
            transitionToState(LoginState.WAITING_FOR_LOGIN_SCREEN);
            return;
        }

        if (extendedSleepStartTime == null) {
            extendedSleepStartTime = Instant.now(clock);
            log.info("Extended sleep started for {} minutes", config.extendedSleepDuration());
            return;
        }

        // check if extended sleep period is complete
        long sleepTime = Duration.between(extendedSleepStartTime, Instant.now(clock)).toMinutes();
        if (sleepTime >= config.extendedSleepDuration()) {
            log.info("Extended sleep period completed after {} minutes, resuming login attempts", sleepTime);
            resetLoginState();
            transitionToState(LoginState.WAITING_FOR_LOGIN_SCREEN);
        } else {
            // show progress occasionally
            if (sleepTime > 0 && sleepTime % 5 == 0 && sleepTime != lastExtendedSleepLoggedMinute) {
                long remaining = config.extendedSleepDuration() - sleepTime;
                log.debug("Extended sleep in progress - {} minutes remaining", remaining);
                lastExtendedSleepLoggedMinute = sleepTime;
            }
        }
    }

    /**
     * Initiates intelligent login based on configuration.
     */
    private void initiateLogin(AutoLoginConfig config) {
        try {
            if (suppression.isSuppressed()) return;
            // start login watchdog if enabled and not already started
            if (config.enableLoginWatchdog() && loginWatchdogStartTime == null) {
                loginWatchdogStartTime = Instant.now(clock);
                log.info("Login watchdog started for {} minutes", config.loginWatchdogTimeout());
            }

            int targetWorld = -1;

            boolean membersOnly = config.membersOnly();
            WorldSelectionMode selectionMode = config.worldSelectionMode();
            boolean preferredRejected = false;

            if (config.usePreferredWorld() || selectionMode == WorldSelectionMode.CURRENT_PREFERRED_WORLD) {
                targetWorld = usablePreferredWorld(config.world());
                preferredRejected = targetWorld == -1 && config.world() > 0;
            }

            // use world selection mode if no preferred world or preferred world not accessible
            if (targetWorld == -1) {
                switch (selectionMode) {
                    case CURRENT_PREFERRED_WORLD:
                        ConfigProfile cpProfile = LoginManager.getActiveProfile();
                        Integer profileWorld = cpProfile == null ? null : cpProfile.getSelectedWorld();
                        if (profileWorld != null && profileWorld > 0) {
                            targetWorld = profileWorld;
                            log.info("Using preferred world from profile: {}", targetWorld);
                        } else if (preferredRejected) {
                            if (firstWorldNotice("profile-fallback:" + profileWorld)) {
                                log.info("Preferred world could not be used for this login; logging in with the profile's world setting ({})", describeProfileWorld(profileWorld));
                            }
                        } else if (profileWorld == null || profileWorld == 0) {
                            if (firstWorldNotice("no-preferred-world")) {
                                log.warn("No preferred world set in AutoLogin or on the profile; logging in to the last used world.");
                            }
                        } else if (firstWorldNotice("profile-world:" + profileWorld)) {
                            log.info("Logging in with the profile's world setting ({})", describeProfileWorld(profileWorld));
                        }
                        break;

                    case RANDOM_WORLD:
                        targetWorld = Rs2WorldUtil.getRandomAccessibleWorldFromRegion(
                                config.regionPreference().getWorldRegion(),
                                config.avoidEmptyWorlds(),
                                config.avoidOvercrowdedWorlds(), membersOnly);
                        break;

                    case BEST_POPULATION:
                        targetWorld = Rs2WorldUtil.getBestAccessibleWorldForLogin(
                                false,
                                config.regionPreference().getWorldRegion(),
                                config.avoidEmptyWorlds(),
                                config.avoidOvercrowdedWorlds(),
                                membersOnly);
                        break;

                    case BEST_PING:
                        targetWorld = Rs2WorldUtil.getBestAccessibleWorldForLogin(
                                true,
                                config.regionPreference().getWorldRegion(),
                                config.avoidEmptyWorlds(),
                                config.avoidOvercrowdedWorlds(),
                                membersOnly
                        );
                        break;

                    case REGIONAL_RANDOM:
                        targetWorld = Rs2WorldUtil.getRandomAccessibleWorldFromRegion(
                                config.regionPreference().getWorldRegion(),
                                config.avoidEmptyWorlds(),
                                config.avoidOvercrowdedWorlds(),
                                membersOnly
                        );
                        break;

                    default:
                        // fallback to legacy behavior                        
                        targetWorld = LoginManager.getRandomWorld(Rs2Player.isMember());
                        if (!Rs2WorldUtil.canAccessWorld(targetWorld)) {
                            log.warn("Randomly selected world {} is not accessible, using default world {}", targetWorld, config.world());
                            targetWorld = config.world();
                        }
                        break;
                }
            }

            // A terminal stop can arrive during world selection.
            if (suppression.isSuppressed()) return;

            // perform login attempt and track retry state
            retryCount++;
            lastLoginAttemptTime = Instant.now(clock);

            boolean loginInitiated;
            if (targetWorld != -1) {
                log.info("Attempting login to selected world: {} (attempt {})", targetWorld, retryCount);
                loginInitiated = !suppression.isSuppressed() && LoginManager.login(targetWorld);
            } else {
                log.info("Using default login (current world or last used) (attempt {})", retryCount);
                loginInitiated = !suppression.isSuppressed() && LoginManager.login();
            }

            if (!loginInitiated) {
                log.debug("AutoLogin detected rejected attempt (gameState: {}, attemptActive: {})",
                        LoginManager.getGameState(), LoginManager.isLoginAttemptActive());
            }


        } catch (Exception ex) {
            log.error("Error during intelligent login", ex);
            retryCount++;
            lastLoginAttemptTime = Instant.now(clock);
        }
    }

    private int usablePreferredWorld(int world) {
        if (world <= 0) {
            return -1;
        }
        if (!Rs2WorldUtil.isMemberAccount()) {
            WorldService worldService = Microbot.getWorldService();
            WorldResult worlds = worldService == null ? null : worldService.getWorlds();
            if (worlds == null) {
                if (firstWorldNotice("no-world-list:" + world)) {
                    log.info("Could not check whether world {} is available (world list not loaded yet). Trying another world for this login.", world);
                }
                return -1;
            }
            World info = worlds.findWorld(world);
            if (info == null) {
                if (firstWorldNotice("unknown-world:" + world)) {
                    log.warn("Preferred world {} is not in the world list. Using the world selection mode instead.", world);
                }
                return -1;
            }
            if (info.getTypes() != null && info.getTypes().contains(WorldType.MEMBERS)) {
                if (isMembershipUnknown(LoginManager.getActiveProfile())) {
                    if (firstWorldNotice("membership-unknown:" + world)) {
                        log.info("Membership for this profile is not known yet (it is recorded on first login), so AutoLogin is not using members world {} this time. "
                                + "Logging in to another world; after this login, world {} will be used if the account has membership.", world, world);
                    }
                } else if (firstWorldNotice("members-world:" + world)) {
                    log.warn("Preferred world {} is a members world, but this profile's account is recorded as free-to-play, so AutoLogin is logging in to another world instead. "
                            + "If the account has membership, it will be recorded the next time you log in with this profile. "
                            + "Otherwise set World (Preferred) to a free-to-play world or turn off Use Preferred world.", world);
                }
                return -1;
            }
        }
        log.info("Using preferred world from config: {}", world);
        return world;
    }

    private boolean isMembershipUnknown(ConfigProfile profile) {
        return profile != null && !profile.isMember() && MembershipRecorder.remainingDays(profile, clock.millis()) < 0;
    }

    private boolean firstWorldNotice(String key) {
        return worldNotices.add(key);
    }

    private static String describeProfileWorld(Integer profileWorld) {
        if (profileWorld != null && profileWorld == -1) {
            return "Random members world";
        }
        if (profileWorld != null && profileWorld == -2) {
            return "Random F2P world";
        }
        return "last used world";
    }

    /**
     * Transitions to a new login state.
     */
    private void transitionToState(LoginState newState) {
        if (loginState != newState) {
            log.debug("Auto login state transition: {} -> {}", loginState, newState);
            loginState = newState;
        }
    }

    /**
     * Resets login state variables.
     */
    private void resetLoginState() {
        retryCount = 0;
        loginWatchdogStartTime = null;
        extendedSleepStartTime = null;
        lastLoginAttemptTime = null;
        lastExtendedSleepLoggedMinute = -1;
        loginState = LoginState.WAITING_FOR_LOGIN_SCREEN;
    }

    /**
     * checks for ban screen during login attempt or when logged out
     */
    private void checkForBan() {
        GameState gameState = Microbot.getClient().getGameState();

        // detect ban screen on login screen
        boolean banDetected = gameState == GameState.LOGIN_SCREEN
                && Microbot.getClient().getLoginIndex() == BANNED_LOGIN_INDEX;

        if (banDetected && !isBanned) {
            isBanned = true;
            handleBanDetection();
        }
    }

    /**
     * updates cached player name when logged in
     */
    private void updatePlayerNameCache() {
        boolean currentlyLoggedIn = Microbot.isLoggedIn();

        // detect fresh login - update player name cache
        if (currentlyLoggedIn && !wasLoggedIn) {
            Rs2PlayerModel localPlayer = Rs2Player.getLocalPlayer();
            String playerName = localPlayer != null ? localPlayer.getName() : null;
            if (playerName != null) {
                lastKnownPlayerName = playerName;
                log.info("Updated cached player name: {}", lastKnownPlayerName);
            }
        }

        wasLoggedIn = currentlyLoggedIn;
    }

    /**
     * handles ban detection - sends notification and shuts down plugins
     */
    private void handleBanDetection() {
        log.info("Ban screen detected for player: {}", lastKnownPlayerName);

        // send discord notification if webhook is configured
        sendBanDiscordNotification();

        // shutdown auto login plugin
        shutdownPlugin();
    }

    /**
     * handles general login failures - sends notification and shuts down plugins
     */
    private void handleGeneralFailure(String failureReason) {
        log.info("Login failure detected for player: {} - {}", lastKnownPlayerName, failureReason);

        // send discord notification if webhook is configured
        sendFailureDiscordNotification(failureReason);

        // shutdown auto login plugin after failure
        shutdownPlugin();
    }

    /**
     * sends discord webhook notification about ban detection
     */
    private void sendBanDiscordNotification() {
        try {
            // create custom fields for detailed ban information
            java.util.List<DiscordEmbed.Field> fields = new java.util.ArrayList<>();
            fields.add(Rs2Discord.createPlayerField(lastKnownPlayerName));
            fields.add(Rs2Discord.createTimestampField());
            fields.add(Rs2Discord.createField("Login Index", String.valueOf(BANNED_LOGIN_INDEX), true));
            fields.add(Rs2Discord.createField("Source", "AutoLogin", true));

            boolean success = Rs2Discord.sendNotificationWithFields(
                    "🚫 Account Ban Detected",
                    "Ban screen detected during login attempt.",
                    0xDC143C, // crimson red
                    fields,
                    "AutoLogin Ban Detection"
            );

            if (success) {
                log.info("Ban notification sent to discord webhook");
            } else {
                log.info("Failed to send discord notification - webhook may not be configured");
            }
        } catch (Exception ex) {
            log.error("Error sending discord notification", ex);
        }
    }

    /**
     * sends discord webhook notification about general login failures
     */
    private void sendFailureDiscordNotification(String failureReason) {
        try {
            // send error notification using the flexible discord system
            boolean success = Rs2Discord.sendAlert("ERROR", failureReason, 0xE74C3C, lastKnownPlayerName, "AutoLogin");

            if (success) {
                log.info("Login failure notification sent to discord webhook");
            } else {
                log.info("Failed to send discord notification - webhook may not be configured");
            }
        } catch (Exception ex) {
            log.error("Error sending discord notification", ex);
        }
    }

    /**
     * shuts down auto login plugin when failure is detected
     */
    private void shutdownPlugin() {
        try {
            log.info("Shutting down {} plugin due to failure detection", AutoLoginPlugin.class.getSimpleName());
            Microbot.stopPlugin(AutoLoginPlugin.class);

        } catch (Exception ex) {
            log.error("Error shutting down {} plugin", AutoLoginPlugin.class.getSimpleName(), ex);
        }
    }

    @Override
    public void shutdown() {
        log.info("Auto login script shutting down");

        resetLoginState();
        suppression.clear();
        super.shutdown();

    }
}
