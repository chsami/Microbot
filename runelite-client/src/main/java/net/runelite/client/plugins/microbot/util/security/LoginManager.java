package net.runelite.client.plugins.microbot.util.security;

import com.google.inject.Key;
import com.google.inject.name.Names;
import lombok.Getter;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.ConfigProfile;
import net.runelite.client.config.ProfileManager;
import net.runelite.client.config.RuneScapeProfileType;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.accountselector.AutoLoginSuppressionRequest;
import net.runelite.client.plugins.microbot.ScriptPauseController;
import net.runelite.client.plugins.microbot.util.events.WelcomeScreenDismiss;
import net.runelite.client.plugins.microbot.util.input.InputArbiter;
import net.runelite.client.plugins.microbot.util.keyboard.Rs2Keyboard;
import net.runelite.client.plugins.microbot.util.world.Rs2WorldUtil;
import net.runelite.client.rs.auth.Account;
import net.runelite.client.rs.auth.JagexAuthService;
import net.runelite.client.rs.auth.Session;
import net.runelite.client.util.WorldUtil;
import net.runelite.http.api.worlds.World;
import net.runelite.http.api.worlds.WorldRegion;
import net.runelite.http.api.worlds.WorldResult;
import net.runelite.http.api.worlds.WorldType;

import javax.swing.SwingUtilities;
import java.awt.event.KeyEvent;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.LongSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static net.runelite.client.plugins.microbot.util.Global.sleep;
import static net.runelite.client.plugins.microbot.util.Global.sleepUntil;

/**
 * Centralised login manager used by automation scripts, break handler and utility classes.
 * Responsible for tracking login state, coordinating login attempts and exposing helper methods
 * for world selection.
 */
@Slf4j
public final class LoginManager {

	private static final int MAX_PLAYER_COUNT = 1950;
	private static final int WORLD_CHANGE_TIMEOUT_MS = 3000;
	private static final Object LOGIN_LOCK = new Object();
	static final long STALE_TURN_MS = 20_000;
	static final long ANSWER_WAIT_MS = 5_000;
	private static final long ANSWER_POLL_MS = 300;
	private static final AtomicLong TURN_TOKENS = new AtomicLong();
	private static final Set<Integer> LOGGED_UNKNOWN_INDEXES = ConcurrentHashMap.newKeySet();
	// The one login in progress, from its claim until the game answers. Guarded by LOGIN_LOCK.
	private static Turn turn;
	// Token of the last turn that ended in a login. Guarded by LOGIN_LOCK.
	private static long lastLoggedInToken;
	// Token and answer of the last turn the game's answer ended. Guarded by LOGIN_LOCK.
	private static long lastAnsweredToken;
	private static LoginIndex lastAnswer;
	// The turn the last login() call on this thread submitted, 0 if it submitted none.
	private static final ThreadLocal<Long> SUBMITTED_TOKEN = ThreadLocal.withInitial(() -> 0L);
	// Token of the last turn whose Play Now screen was pressed, and of the last one a click was queued for. Guarded by LOGIN_LOCK.
	private static long playNowClickedFor;
	private static long playNowRequestedFor;
	private static long playNowRequestedAt;
	static final long PLAY_NOW_RETRY_MS = 3_000;
	// The last started turn to end, and when: Jagex's 401 can arrive just after the login screen answered. Guarded by LOGIN_LOCK.
	private static Turn lastEnded;
	private static long lastEndedAt;
	static final long LATE_AUTH_ERROR_MS = 5_000;
	private static final Pattern AUTH_ERROR = Pattern.compile("Login authentication error\\. Response code: (\\d+)");
	private static final AtomicBoolean SAVED_PASSWORD_WARNED = new AtomicBoolean(false);
	private static final AtomicBoolean LAUNCH_CREDENTIALS_WARNED = new AtomicBoolean(false);
	private static final AtomicReference<Instant> LAST_LOGIN_ATTEMPT = new AtomicReference<>(null);
	private static final AtomicBoolean INPUT_HELD_LOGGED = new AtomicBoolean(false);
	// The clock the login throttle reads; tests replace it to skip the wait.
	@com.google.common.annotations.VisibleForTesting
	static LongSupplier nowMillis = System::currentTimeMillis;
	private static final AtomicReference<GameState> LAST_KNOWN_GAME_STATE = new AtomicReference<>(GameState.UNKNOWN);
	// Set first thing in the GameStateChanged handler; LAST_KNOWN_GAME_STATE is only updated at its end.
	private static volatile GameState eventGameState = GameState.UNKNOWN;
	// Set when the game connects from the login screen, cleared on LOGGED_IN or back on the login screen: hops and reconnects never set it.
	private static volatile boolean loggingInFromLoginScreen;

	private static final AtomicReference<Instant> lastLoginTimestamp = new AtomicReference<>(null);

    @Setter
    public static ConfigProfile activeProfile = null;

    public static ConfigProfile getActiveProfile() {
        return Microbot.getConfigManager().getProfile();
	}

	private static boolean isActiveProfile(long profileId) {
		ConfigProfile active = Microbot.getConfigManager() != null ? getActiveProfile() : null;
		return active != null && active.getId() == profileId;
	}

	public static Instant getLastLoginTimestamp() {
		return lastLoginTimestamp.get();
	}

	public static GameState getLastKnownGameState() {
		return LAST_KNOWN_GAME_STATE.get();
	}

	public static void setLastKnownGameState(GameState gameState) {
		GameState previous = LAST_KNOWN_GAME_STATE.getAndSet(gameState);
		if (gameState == GameState.LOGGING_IN) {
			loggingInFromLoginScreen = previous == GameState.LOGIN_SCREEN || previous == GameState.LOGIN_SCREEN_AUTHENTICATOR;
		} else if (gameState == GameState.LOGGED_IN || gameState == GameState.LOGIN_SCREEN) {
			loggingInFromLoginScreen = false;
		}
	}

	/** Records the state a GameStateChanged event reports; call it before the handler does anything else. */
	public static void onGameStateEvent(GameState gameState) {
		eventGameState = gameState;
	}

	private LoginManager() {
		throw new IllegalStateException("Unable to instantiate utility class");
	}

	/** Why {@link #login(String, String, int)} returned false. */
	public enum Refusal { BUSY, INPUT_HELD, THROTTLED, LOCKED_OUT, NOT_SUBMITTED, PROFILE_CHANGED, LATCHED }

	private static final ThreadLocal<Refusal> LAST_REFUSAL = new ThreadLocal<>();

	/** One login attempt. Only the holder of its token can end it before Enter; after Enter the game's answer does. */
	private static final class Turn {
		final long token;
		final String account;
		long startedAt; // the first Enter, which can already start a Jagex "Play Now" login
		long submittedAt;
		long onLoginScreenSince; // after Enter: when the client last came to rest on the login screen, 0 while it is elsewhere
		ScheduledFuture<?> watch;

		Turn(long token, String account) {
			this.token = token;
			this.account = account;
		}
	}

    /**
     * Returns the current RuneLite client GameState or UNKNOWN if client not available.
     */
    public static GameState getGameState() {
        Client client = Microbot.getClient();
        return client != null ? client.getGameState() : GameState.UNKNOWN;
    }

    /**
     * Returns true if the client is currently considered logged in.
     */
    public static boolean isLoggedIn() {
        Client client = Microbot.getClient();
        return client != null && client.getGameState() == GameState.LOGGED_IN;
    }

    /**
     * Returns true if a login attempt is currently being processed.
     */
    public static boolean isLoginAttemptActive() {
        // Every reader frees a turn the game never answered, so callers that only check (e.g. /login) cannot wait forever.
        releaseStaleTurn();
        return currentTurnToken() != 0;
    }

    /** The token of the login in progress, or 0 when no login holds the turn. */
    static long currentTurnToken() {
        synchronized (LOGIN_LOCK) {
            return turn == null ? 0 : turn.token;
        }
    }

    /** True once the login holding the turn has pressed Enter. */
    static boolean isSubmitted() {
        synchronized (LOGIN_LOCK) {
            return turn != null && turn.submittedAt != 0;
        }
    }

    // Caller holds LOGIN_LOCK.
    private static boolean owns(long token) {
        return turn != null && turn.token == token;
    }

    // Caller holds LOGIN_LOCK. The one place a turn becomes submitted.
    private static void markSubmitted(Turn t) {
        t.submittedAt = nowMillis.getAsLong();
        SUBMITTED_TOKEN.set(t.token); // login() runs on its caller's thread
        LoginFinisher.arm(t.token);
    }

    /** True when the game's {@code index} answer ended the turn {@code token}. */
    static boolean answered(long token, LoginIndex index) {
        synchronized (LOGIN_LOCK) {
            return token != 0 && lastAnsweredToken == token && lastAnswer == index;
        }
    }

    /** Token of the last turn that ended in a login, 0 if none has. */
    static long lastLoggedInToken() {
        synchronized (LOGIN_LOCK) {
            return lastLoggedInToken;
        }
    }

    /** True from LOGGING_IN off the login screen until LOGGED_IN is recorded: a login, not a hop or reconnect. */
    static boolean loggingInFromLoginScreen() {
        return loggingInFromLoginScreen;
    }

    // Caller holds LOGIN_LOCK.
    private static void endTurn() {
        if (turn != null && turn.watch != null) {
            turn.watch.cancel(false);
        }
        if (turn != null && turn.startedAt != 0) {
            lastEnded = turn;
            lastEndedAt = nowMillis.getAsLong();
        }
        turn = null;
    }

	/**
	 * Marks the client as logged in by updating timestamps. This should be called when GameState transitions.
	 */
	public static void markLoggedIn() {
		// Only set timestamp if client reports logged in.
		if (isLoggedIn()) {
			ConfigProfile profile = Microbot.getConfigManager() != null ? getActiveProfile() : null;
			synchronized (LOGIN_LOCK) {
				if (turn != null) {
					lastLoggedInToken = turn.token;
					LoginLatch.clear(turn.account);
				} else if (profile != null && loggingInFromLoginScreen) {
					// A login by hand (no turn held) shows the profile's account works again; a hop or reconnect does not.
					clearLatch(profile.getName());
				}
				endTurn();
			}
			lastLoginTimestamp.set(Instant.now());
			LoginLockout.getInstance().recordSuccessfulLogin();
		}
	}

    /**
     * Marks the client as logged out. Should be triggered whenever the game enters the login screen.
     */
    public static void markLoggedOut() {
        markLoggedOut(getGameState(), null);
    }

    /**
     * Marks the client as logged out on entering {@code state}. A login that has not pressed Enter yet keeps its
     * turn, since its own world change and account switch pass through the login screen. After Enter, the login
     * screen means the game may be answering, so {@code watcher} polls for the answer; the authenticator screen
     * is an answer; hopping or a lost connection ends the turn.
     */
    public static void markLoggedOut(GameState state, ScheduledExecutorService watcher) {
        synchronized (LOGIN_LOCK) {
            if (turn == null || turn.startedAt == 0) {
                return;
            }
            // The first Enter can already start a Jagex "Play Now" login, so the authenticator answers from then on.
            if (state == GameState.LOGIN_SCREEN_AUTHENTICATOR) {
                onAnswer(turn.token, LoginIndex.AUTHENTICATOR);
                return;
            }
            if (turn.submittedAt == 0) {
                return;
            }
            if (state != GameState.LOGIN_SCREEN) {
                endTurn();
                return;
            }
            turn.onLoginScreenSince = nowMillis.getAsLong();
            if (watcher != null) {
                if (turn.watch != null) {
                    turn.watch.cancel(false);
                }
                watchForAnswer(watcher, turn, (int) (ANSWER_WAIT_MS / ANSWER_POLL_MS));
            }
        }
    }

    // Caller holds LOGIN_LOCK and owner is the current turn.
    private static void watchForAnswer(ScheduledExecutorService watcher, Turn owner, int pollsLeft) {
        long token = owner.token;
        try {
            owner.watch = watcher.schedule(() -> pollForAnswer(watcher, token, pollsLeft), ANSWER_POLL_MS, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException ex) {
            endTurn(); // the client is shutting down
        }
    }

    private static void pollForAnswer(ScheduledExecutorService watcher, long token, int pollsLeft) {
        if (currentTurnToken() != token) {
            return;
        }
        // invoke, not runOnClientThread: the watcher is RuneLite's shared executor and must not wait.
        Microbot.getClientThread().invoke(() -> checkAnswer(watcher, token, pollsLeft));
    }

    // Runs on the client thread.
    private static void checkAnswer(ScheduledExecutorService watcher, long token, int pollsLeft) {
        int rawIndex = Microbot.getClient().getLoginIndex();
        LoginIndex index = LoginIndex.of(rawIndex);
        if (index.isAnswer()) {
            onAnswer(token, index);
            return;
        }
        if (index == LoginIndex.UNKNOWN && LOGGED_UNKNOWN_INDEXES.add(rawIndex)) {
            log.info("Login screen {} is not a known answer (world {})", rawIndex, Microbot.getClient().getWorld());
        }
        if (pollsLeft <= 1) {
            return; // no answer: the turn ends as stale on a later read
        }
        synchronized (LOGIN_LOCK) {
            if (owns(token)) {
                watchForAnswer(watcher, turn, pollsLeft - 1);
            }
        }
    }

    /**
     * The single place a game answer ends a turn. An answer for a turn that has already ended is ignored.
     * An answer only a person can fix (wrong password, authenticator, ban) latches the turn's account.
     * The answer poll calls this on the client thread, so nothing added here may block.
     */
    static void onAnswer(long token, LoginIndex index) {
        synchronized (LOGIN_LOCK) {
            if (!owns(token)) {
                return;
            }
            log.debug("Login answered: {}", index);
            if (index.isAnswer() && index.outcome().needsPerson()) {
                LoginLatch.set(turn.account, index.outcome());
            }
            lastAnsweredToken = token;
            lastAnswer = index;
            endTurn();
        }
    }

    /**
     * Reads the client's error reports for Jagex auth failures. A 401 means the Jagex session is gone, so the
     * login holding the turn ends and its account is latched. Only errors after the first Enter, or just after a turn ended, count.
     */
    public static void onClientError(String message) {
        if (message == null) {
            return;
        }
        Matcher matcher = AUTH_ERROR.matcher(message);
        if (!matcher.find()) {
            return;
        }
        String code = matcher.group(1);
        if (!code.equals("401")) {
            // Only 401 means the session expired; a 403 is a refusal a retry can get past.
            log.info("Jagex login error {} - not stopping automatic logins", code);
            return;
        }
        synchronized (LOGIN_LOCK) {
            boolean previousMayOwnIt = lastEnded != null && lastEnded.token != lastLoggedInToken
                    && nowMillis.getAsLong() - lastEndedAt <= LATE_AUTH_ERROR_MS;
            if (turn != null && turn.startedAt != 0) {
                // The error carries no turn id, so with two candidate accounts latch neither.
                if (previousMayOwnIt && !lastEnded.account.equalsIgnoreCase(turn.account)) {
                    log.info("Jagex login error could belong to the previous attempt - not stopping automatic logins");
                    return;
                }
                LoginLatch.set(turn.account, LoginOutcome.SESSION_EXPIRED);
                endTurn();
            } else if (previousMayOwnIt) {
                LoginLatch.set(lastEnded.account, LoginOutcome.SESSION_EXPIRED);
            }
        }
    }

    /**
     * A person asked to log {@code account} in again: clear its latch, and forget its last attempt so a late 401
     * from that attempt cannot latch it again.
     */
    public static void clearLatch(String account) {
        synchronized (LOGIN_LOCK) {
            LoginLatch.clear(account);
            if (lastEnded != null && lastEnded.account.equalsIgnoreCase(account)) {
                lastEnded = null;
            }
        }
    }

    /** Why automatic logins are stopped for the active profile's account, if they are. */
    public static Optional<LoginOutcome> latchedForActiveProfile() {
        ConfigProfile profile = Microbot.getConfigManager() != null ? getActiveProfile() : null;
        return profile == null ? Optional.empty() : LoginLatch.get(profile.getName());
    }

    /** Where the login stands right now. One client-thread read; call it off the client thread. */
    public static LoginStatus status() {
        boolean held = isLoginAttemptActive(); // outside the callback: it frees a stale turn and takes LOGIN_LOCK
        Optional<LoginOutcome> latched = latchedForActiveProfile();
        Client client = Microbot.getClient();
        if (client == null || Microbot.getClientThread() == null) {
            return new LoginStatus(LoginOutcome.ERROR, "client not ready", -1, -1, 0);
        }
        return Microbot.getClientThread().runOnClientThreadOptional(() -> {
            GameState state = client.getGameState();
            int world = client.getWorld();
            if (state == GameState.LOGGED_IN) {
                if (WelcomeScreenDismiss.isVisible(client)) {
                    return new LoginStatus(LoginOutcome.WELCOME_SCREEN, "Welcome screen showing", -1, world, 0);
                }
                return client.getLocalPlayer() != null
                    ? new LoginStatus(LoginOutcome.READY, "Logged in", -1, world, 0)
                    : new LoginStatus(LoginOutcome.LOGGING_IN, "Loading the game", -1, world, 0);
            }
            if (state == GameState.LOGGING_IN || state == GameState.LOADING) {
                return new LoginStatus(LoginOutcome.LOGGING_IN, "Logging in", -1, world, 0);
            }
            if (state != GameState.LOGIN_SCREEN && state != GameState.LOGIN_SCREEN_AUTHENTICATOR) {
                // hopping, a lost connection or starting up: the login screen index and the latch say nothing here
                return new LoginStatus(LoginOutcome.LOGGING_IN, describe(state), -1, world, 0);
            }
            int index = client.getLoginIndex();
            LoginOutcome answer = latched.orElse(state == GameState.LOGIN_SCREEN_AUTHENTICATOR
                ? LoginOutcome.AUTHENTICATOR_REQUIRED : LoginIndex.of(index).outcome());
            if (answer != null) {
                String text = latched.isPresent() || LoginIndex.of(index).outcome() != answer ? null : LoginIndex.describe(index);
                return new LoginStatus(answer, text != null ? text : answer.name().toLowerCase(Locale.ROOT).replace('_', ' '), index, world, 0);
            }
            return held
                ? new LoginStatus(LoginOutcome.LOGGING_IN, "Logging in", index, world, 0)
                : new LoginStatus(LoginOutcome.TIMED_OUT, "Logged out", index, world, 0);
        }).orElseGet(() -> new LoginStatus(LoginOutcome.ERROR, "client not ready", -1, -1, 0));
    }

    public static final long READY_STABLE_MS = 3_000;
    static final long POLL_MS = 300;
    /** The message of the ERROR loginUntilReady returns when the active profile changed while it waited. */
    public static final String PROFILE_CHANGED = "The active profile changed";

    /** How loginUntilReady waits between reads; tests replace it to move a fake clock. */
    interface Pause {
        void sleep(long ms) throws InterruptedException;
    }

    @com.google.common.annotations.VisibleForTesting
    static Pause pollSleep = Thread::sleep;

    /**
     * Logs the active profile in and waits until the account is playable: logged in, past the welcome screen, and
     * steady for {@link #READY_STABLE_MS}. {@code world <= 0} means the profile's own world choice. Presses Enter at
     * most once per call and never while input is held. Call it off the client thread and the EDT: it waits.
     */
    public static LoginStatus loginUntilReady(int world, Duration timeout) {
        AtomicBoolean holdPosted = new AtomicBoolean();
        LoginStatus result = untilReady(world, timeout, holdPosted);
        if (holdPosted.get() && result.getOutcome() != LoginOutcome.READY) {
            // A failed login must not leave AutoLogin held until the next script starts.
            Microbot.getEventBus().post(AutoLoginSuppressionRequest.release());
            log.info("Login ended without READY ({}) - AutoLogin hold released", result.getOutcome());
        }
        return result;
    }

    private static LoginStatus untilReady(int world, Duration timeout, AtomicBoolean holdPosted) {
        long start = nowMillis.getAsLong();
        Client client = Microbot.getClient();
        if ((client != null && client.isClientThread()) || SwingUtilities.isEventDispatchThread()) {
            log.warn("loginUntilReady waits, so it must not run on the client thread or the EDT");
            return result(LoginOutcome.ERROR, "Called on the client thread or the EDT", null, start);
        }
        ConfigProfile profile = Microbot.getConfigManager() != null ? getActiveProfile() : null;
        if (profile == null) {
            return result(LoginOutcome.NO_PROFILE, "No active profile", null, start);
        }
        Optional<LoginOutcome> latched = LoginLatch.get(profile.getName());
        if (latched.isPresent()) {
            return latchedResult(latched.get(), null, start);
        }
        if (world > 0) {
            WorldResult worlds = Microbot.getWorldService() == null ? null : Microbot.getWorldService().getWorlds();
            if (worlds == null || worlds.getWorlds() == null || worlds.getWorlds().isEmpty()) {
                log.info("Login to world {} not started: the world list is not loaded yet", world);
                return result(LoginOutcome.ERROR, "The world list is not loaded yet - try again shortly", null, start);
            }
            String refusal = worldRefusal(profile, world, worlds);
            if (refusal != null) {
                log.info("Login to world {} refused: {}", world, refusal);
                return result(LoginOutcome.WORLD_NOT_ALLOWED, "World " + world + " " + refusal, null, start);
            }
        }
        // Keeps AutoLogin from racing this login. Upstream holds it after a failed login until the next script starts.
        EventBus eventBus = isLoggedIn() ? null : Microbot.getEventBus();
        if (eventBus != null) {
            eventBus.post(new AutoLoginSuppressionRequest());
            holdPosted.set(true);
        }
        long lastRenewal = start;
        long deadline = start + timeout.toMillis();
        ConfigProfile expected = profile;
        long readySince = -1;
        boolean submitted = false;
        long submittedToken = 0;
        boolean wasLoggedIn = false;
        boolean ownSwitchAccepted = false;
        boolean switchBeforeLogin = false;
        boolean heldEveryRead = true;
        boolean othersHoldTurn = false;
        LoginStatus last = null;
        while (nowMillis.getAsLong() < deadline) {
            long now = nowMillis.getAsLong();
            if (eventBus != null && now - lastRenewal >= SUPPRESSION_RENEW_MS) {
                eventBus.post(AutoLoginSuppressionRequest.renewal());
                lastRenewal = now;
            }
            LoginStatus s = status();
            last = s;
            ConfigProfile active = Microbot.getConfigManager() != null ? getActiveProfile() : null;
            long activeId = active == null ? -1 : active.getId();
            boolean loggedIn = isLoggedIn();
            boolean loginTransition = loggedIn && !wasLoggedIn;
            wasLoggedIn = loggedIn;
            boolean switched = submitted && !ownSwitchAccepted && active != null && activeId != expected.getId();
            if (switched && !loggedIn && s.getOutcome() == LoginOutcome.LOGGING_IN) {
                // the switch can land before LOGGED_IN: judge it once logged in, by the account's default profile
                switchBeforeLogin = true;
            } else if (switched && loggedIn && (isDefaultForLoggedInAccount(active) || (loginTransition && !switchBeforeLogin))) {
                // this call's login can switch to the account's default profile, on the first LOGGED_IN read or
                // later (RuneLite switches on an executor): accepted once, a later login's switch is the user's
                expected = active;
                ownSwitchAccepted = true;
            } else if (activeId != expected.getId()) {
                log.info("Login stopped waiting - the active profile changed");
                return result(LoginOutcome.ERROR, PROFILE_CHANGED, s, start);
            }
            latched = LoginLatch.get(expected.getName());
            if (latched.isPresent()) {
                return latchedResult(latched.get(), s, start);
            }
            heldEveryRead &= inputHeld();
            LoginOutcome outcome = s.getOutcome();
            if ((outcome == LoginOutcome.READY || outcome == LoginOutcome.WELCOME_SCREEN) && world > 0 && s.getWorld() != world) {
                return result(LoginOutcome.WRONG_WORLD, "Logged in on world " + s.getWorld() + ", not " + world + " - hop or log out first", s, start);
            }
            // An explicit request to get ready clears the welcome screen, unless a running script's own event owns it.
            if (outcome == LoginOutcome.WELCOME_SCREEN && client != null && !LoginFinisher.scriptLoopRunning()) {
                Runnable click = () -> WelcomeScreenDismiss.dismiss(client); // a Runnable: invoke(BooleanSupplier) would retry until it clicks
                Microbot.getClientThread().invoke(click); // queued: the loop does not wait on it
            }
            if (outcome != LoginOutcome.READY) {
                readySince = -1;
            } else if (readySince < 0) {
                readySince = nowMillis.getAsLong(); // READY was seen when the read finished, not when it started
            } else if (nowMillis.getAsLong() - readySince >= READY_STABLE_MS) {
                return s.withElapsed(nowMillis.getAsLong() - start);
            }
            boolean turnHeld = isLoginAttemptActive();
            // An answer counts only for this call's own login: one still showing from an earlier attempt is dismissed by it.
            if (submitted && !turnHeld && isAnswer(outcome)) {
                // only when screen 34 answered this call's own turn, not a later login of another account
                if (outcome == LoginOutcome.MEMBERS_WORLD && activeId == profile.getId()
                    && answered(submittedToken, LoginIndex.MEMBERS_WORLD)) {
                    recordFreeToPlay(profile, s.getWorld());
                }
                return s.withElapsed(nowMillis.getAsLong() - start);
            }
            if (submitted && !turnHeld && outcome == LoginOutcome.TIMED_OUT && s.hasLoginIndex()) {
                // back on a plain login screen with no answer: waiting out the timeout cannot change that
                return result(LoginOutcome.TIMED_OUT, "Login got no answer - back on the login screen", s, start);
            }
            othersHoldTurn = !submitted && turnHeld;
            if (!submitted && !turnHeld && s.hasLoginIndex()) {
                if (login(profile, world)) {
                    submitted = true;
                    submittedToken = SUBMITTED_TOKEN.get();
                } else {
                    Refusal why = lastRefusal();
                    if (why == Refusal.LOCKED_OUT) {
                        return result(LoginOutcome.LOCKED_OUT, "Too many login attempts - login paused until the cooldown ends", s, start);
                    }
                    if (why == Refusal.PROFILE_CHANGED) {
                        return result(LoginOutcome.ERROR, PROFILE_CHANGED, s, start);
                    }
                    if (why == Refusal.NOT_SUBMITTED || why == null) {
                        return result(LoginOutcome.ERROR, "Login not submitted - see the client log", s, start);
                    }
                    // INPUT_HELD, BUSY, THROTTLED: try again on the next read; LATCHED is returned by the next read's latch check
                }
            }
            if (!pollPause()) {
                return result(LoginOutcome.ERROR, "Login wait interrupted", s, start);
            }
        }
        if (last != null && heldEveryRead) {
            return result(LoginOutcome.PAUSED, "Login not started: scripts are paused or the mouse/keyboard is in use - unpause or let go of the input, then try again", last, start);
        }
        if (othersHoldTurn) {
            return result(LoginOutcome.BUSY, "Login attempt already in progress", last, start);
        }
        // Still waited out, since a client-thread stall passes; at the deadline its reason beats a bare timeout.
        if (last != null && last.getOutcome() == LoginOutcome.ERROR) {
            return last.withElapsed(nowMillis.getAsLong() - start);
        }
        if (!submitted && last != null && last.hasLoginIndex()) {
            return result(LoginOutcome.PAUSED, "Login not started", last, start);
        }
        return result(LoginOutcome.TIMED_OUT, "Login timed out after " + timeout.getSeconds() + "s", last, start);
    }

    private static final long SUPPRESSION_RENEW_MS = 5_000; // a suppression lapses after 15 s

    // Not Global.sleepUntil: it returns at once while input is held (this loop would spin), and its clock stops while paused (the deadline would never pass).
    private static boolean pollPause() {
        try {
            pollSleep.sleep(POLL_MS);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /** True when {@code profile} is the default for the RuneScape profile the client is logged in as. */
    private static boolean isDefaultForLoggedInAccount(ConfigProfile profile) {
        String key = Microbot.getConfigManager().getRSProfileKey();
        List<String> linked = profile.getDefaultForRsProfiles();
        return key != null && linked != null && linked.contains(key);
    }

    private static boolean isAnswer(LoginOutcome outcome) {
        return outcome.needsPerson() || outcome == LoginOutcome.MEMBERS_WORLD
            || outcome == LoginOutcome.DISCONNECTED || outcome == LoginOutcome.LOCKED_OUT;
    }

    private static String worldRefusal(ConfigProfile profile, int world, WorldResult worlds) {
        if (worlds.findWorld(world) == null) {
            return "is not in the world list";
        }
        if (Rs2WorldUtil.isKnownFreeToPlay(profile, nowMillis.getAsLong()) && isMemberWorld(world)) {
            return "is a members world and this account was last seen as free-to-play - pick a free-to-play world, or log in once on any world to update its membership";
        }
        return null;
    }

    // Screen 34 after this call's own login: on the caller's thread, since saving the profile does file I/O.
    private static void recordFreeToPlay(ConfigProfile profile, int world) {
        ConfigManager configManager = Microbot.getConfigManager();
        configManager.setMember(profile, false);
        configManager.setMemberExpireDays(profile, 0);
        configManager.setMemberExpireDaysTimeStemp(profile, nowMillis.getAsLong());
        log.info("Profile {} recorded as free-to-play: the game refused members world {}", profile.getName(), world);
        if (Microbot.getEventBus() != null) {
            Microbot.getEventBus().post(new MembershipRecorder.MembershipSaved());
        }
    }

    private static LoginStatus latchedResult(LoginOutcome outcome, LoginStatus last, long start) {
        return result(outcome, "Automatic logins stopped for this profile: " + outcome.name().toLowerCase(Locale.ROOT).replace('_', ' '), last, start);
    }

    private static LoginStatus result(LoginOutcome outcome, String message, LoginStatus last, long start) {
        return new LoginStatus(outcome, message, last == null ? -1 : last.getLoginIndex(),
            last == null ? -1 : last.getWorld(), nowMillis.getAsLong() - start);
    }

    /** Ends a submitted turn the game has not answered in {@link #STALE_TURN_MS}, once the client rests on the login screen. */
    static void releaseStaleTurn() {
        synchronized (LOGIN_LOCK) {
            if (turn == null || turn.submittedAt == 0) {
                return;
            }
            long now = nowMillis.getAsLong();
            // The wait counts only time resting on the login screen, not time spent connecting.
            if (!onLoginScreen()) {
                turn.onLoginScreenSince = 0;
                return;
            }
            if (turn.onLoginScreenSince == 0) {
                turn.onLoginScreenSince = now;
                return;
            }
            if (now - turn.onLoginScreenSince > STALE_TURN_MS) {
                log.info("Login got no answer in {}s - letting the next attempt try", STALE_TURN_MS / 1000);
                endTurn();
            }
        }
    }

    // The state from the last GameStateChanged event: readers here are off the client thread.
    private static boolean onLoginScreen() {
        GameState state = eventGameState;
        return state == GameState.LOGIN_SCREEN || state == GameState.LOGIN_SCREEN_AUTHENTICATOR;
    }

	/**
	 * Returns the duration the account has been logged in for. Equivalent to Microbot.getLoginTime().
	 */
	public static Duration getLoginDuration() {
		if (getLastLoginTimestamp() == null || !isLoggedIn()) {
			return Duration.of(0, ChronoUnit.MILLIS);
		}
		return Duration.between(getLastLoginTimestamp(), Instant.now());
	}

    /**
     * Attempts a login using the active profile and an intelligent world selection.
     */
    public static boolean login() {
        if (getActiveProfile() == null) {
            log.warn("No active profile available for login");
            return refuse(Refusal.NOT_SUBMITTED);
        }
        if (Microbot.getClient() == null) {
            log.warn("Cannot login - client is not initialised");
            return refuse(Refusal.NOT_SUBMITTED);
        }
        return login(getActiveProfile().getName(), getActiveProfile().getPassword(), profileWorld(getActiveProfile()));
    }

    /**
     * Logs in {@code expected} into {@code worldId}, or the profile's own world choice when {@code worldId <= 0},
     * only if it is still the active profile when the login claims its turn; otherwise refuses with
     * {@link Refusal#PROFILE_CHANGED} and sends nothing.
     */
    public static boolean login(ConfigProfile expected, int worldId) {
        if (expected == null) {
            log.warn("No active profile available for login");
            return refuse(Refusal.NOT_SUBMITTED);
        }
        if (Microbot.getClient() == null) {
            log.warn("Cannot login - client is not initialised");
            return refuse(Refusal.NOT_SUBMITTED);
        }
        int world = worldId > 0 ? worldId : profileWorld(expected);
        return login(expected.getName(), expected.getPassword(), world, expected.getId());
    }

    private static int profileWorld(ConfigProfile profile) {
        // Get the selected world from profile
        Integer selectedWorld = profile.getSelectedWorld();
        int targetWorld;

        if (selectedWorld != null) {
            if (selectedWorld == -1) {
                // Random Members World
                targetWorld = getRandomWorld(true);
                log.info("Using random members world for login: {}", targetWorld);
            } else if (selectedWorld == -2) {
                // Random F2P World
                targetWorld = getRandomWorld(false);
                log.info("Using random F2P world for login: {}", targetWorld);
            } else {
                // Specific world selected
                targetWorld = selectedWorld;
                log.info("Using profile-selected world for login: {}", targetWorld);
            }
        } else {
            // Fallback to old behavior if no world is selected
            if (profile.isMember() && !isCurrentWorldMembers() ||
                    !profile.isMember() && isCurrentWorldMembers()) {
                targetWorld = getRandomWorld(profile.isMember());
            } else {
                targetWorld = Microbot.getClient().getWorld();
            }
            log.info("Using fallback world selection for login: {}", targetWorld);
        }
        return targetWorld;
    }

    /**
     * Attempts a login using the active profile into a specific world.
     */
    public static boolean login(int worldId) {
        if (getActiveProfile() == null) {
            log.warn("No active profile available for world specific login");
            return refuse(Refusal.NOT_SUBMITTED);
        }
        return login(getActiveProfile().getName(), getActiveProfile().getPassword(), worldId);
    }

    /** Why the last login call on this thread returned false, or null if it did not. */
    public static Refusal lastRefusal() {
        return LAST_REFUSAL.get();
    }

    private static boolean refuse(Refusal why) {
        LAST_REFUSAL.set(why);
        return false;
    }

    /**
     * True while the user has paused scripts or is using the mouse or keyboard: no login clicks or keys then.
     * Not {@code Microbot.pauseAllScripts}: Break Handler sets that during a break and logs in while it is set.
     */
    public static boolean inputHeld() {
        return ScriptPauseController.isPaused() || InputArbiter.isHuman();
    }

    /**
     * Attempts a login with explicit credentials and world target.
     */
    public static boolean login(String username, String encryptedPassword, int worldId) {
        return login(username, encryptedPassword, worldId, null);
    }

    // expectedProfileId: the profile that must still be active when the turn is claimed, or null for no check.
    private static boolean login(String username, String encryptedPassword, int worldId, Long expectedProfileId) {
        LAST_REFUSAL.remove();
        SUBMITTED_TOKEN.remove();
        if (username == null || username.isBlank()) {
            log.warn("Cannot login without username");
            return refuse(Refusal.NOT_SUBMITTED);
        }
        releaseStaleTurn();
        if (isLoggedIn()) {
            return true;
        }
        if (LoginLatch.get(username).isPresent()) {
            log.debug("Login skipped - automatic logins are stopped for this profile");
            return refuse(Refusal.LATCHED);
        }
        if (inputHeld()) {
            if (!INPUT_HELD_LOGGED.getAndSet(true)) {
                log.info("Login waits: scripts paused or mouse/keyboard in use");
            }
            return refuse(Refusal.INPUT_HELD);
        }
        INPUT_HELD_LOGGED.set(false);
        if (isLoginAttemptActive()) {
            log.debug("Login attempt already active - skipping duplicate request");
            return refuse(Refusal.BUSY);
        }
        final Client client = Microbot.getClient();
        if (client == null) {
            log.warn("Cannot login - client is not initialised");
            return refuse(Refusal.NOT_SUBMITTED);
        }
        if (checkLoginLockout()) {
            log.debug("Login skipped - login lockout cooldown active ({}s remaining)",
                    TimeUnit.MILLISECONDS.toSeconds(LoginLockout.getInstance().remainingMillis()));
            return refuse(Refusal.LOCKED_OUT);
        }
        final long token;
        final Instant claimedAt;
        final Instant previousAttempt;
        synchronized (LOGIN_LOCK) {
            // Checked again under the lock: two callers can both pass the check above.
            if (turn != null) {
                log.debug("Login attempt already active - skipping duplicate request");
                return refuse(Refusal.BUSY);
            }
            // The caller picked this account earlier; if the user has switched profiles since, do not log it in.
            if (expectedProfileId != null && !isActiveProfile(expectedProfileId)) {
                log.info("Login skipped - the active profile changed");
                return refuse(Refusal.PROFILE_CHANGED);
            }
            Instant lastAttempt = LAST_LOGIN_ATTEMPT.get();
            Instant now = Instant.ofEpochMilli(nowMillis.getAsLong());
            if (lastAttempt != null && Duration.between(lastAttempt, now).toMillis() < 1500) {
                log.debug("Login throttled - last attempt {}ms ago", Duration.between(lastAttempt, now).toMillis());
                return refuse(Refusal.THROTTLED);
            }
            // Checked again under the lock: an answer or a 401 may have latched the account since the check above.
            if (LoginLatch.get(username).isPresent()) {
                return refuse(Refusal.LATCHED);
            }
            LAST_LOGIN_ATTEMPT.set(now);
            claimedAt = now;
            previousAttempt = lastAttempt;
            token = TURN_TOKENS.incrementAndGet();
            turn = new Turn(token, username);
        }

        boolean submitted = false;
        boolean enterPressed = false;
        try {
            // Input is checked again before every click and key: the user can take the mouse at any point.
            if (inputHeld()) {
                return refuse(Refusal.INPUT_HELD);
            }
            handleDisconnectDialogs(client);
            if (!trySetWorld(client, worldId)) {
                log.warn("Login aborted - could not select world {}", worldId);
                return refuse(Refusal.NOT_SUBMITTED);
            }
            boolean jagexAccount = selectAccount(client, username, encryptedPassword);
            synchronized (LOGIN_LOCK) {
                if (inputHeld()) {
                    return refuse(Refusal.INPUT_HELD);
                }
                // The turn ended before its first Enter: press nothing.
                if (!owns(token)) {
                    return refuse(Refusal.NOT_SUBMITTED);
                }
                turn.startedAt = nowMillis.getAsLong();
            }
            enterPressed = true; // set first: the press below may throw after the key went out
            triggerLoginScreen();
            // Checked again before the fields are written: the user can take the mouse during the first Enter.
            boolean heldBeforeCredentials = inputHeld();
            if (!jagexAccount && !heldBeforeCredentials) {
                setCredentials(client, username, encryptedPassword);
            }
            synchronized (LOGIN_LOCK) {
                // Only the game's answer (a login or the authenticator) ends the turn after the first Enter: that Enter submitted the login.
                if (!owns(token)) {
                    return true;
                }
                // Rs2Keyboard drops keys while input is held, so Enter would never reach the game.
                if (heldBeforeCredentials || inputHeld()) {
                    // A Jagex "Play Now" screen may have started the login on the first Enter: the game owns the turn now.
                    if (getGameState() != GameState.LOGIN_SCREEN) {
                        markSubmitted(turn);
                        return true;
                    }
                    log.debug("Login stopped before Enter - scripts paused or mouse/keyboard in use");
                    return refuse(Refusal.INPUT_HELD);
                }
                markSubmitted(turn);
                turn.onLoginScreenSince = turn.submittedAt; // Enter is pressed on the login screen
            }
            // A key dropped between here and the game (input taken mid-press) is recovered by the stale-turn release.
            submitted = true;
            submitLogin(client, token);
            // The first Enter may already have been answered, and no game state change will report that.
            // Checked only now, so the answer cannot end the turn while this call is still pressing Enter.
            GameState state = getGameState();
            if (state == GameState.LOGIN_SCREEN_AUTHENTICATOR) {
                onAnswer(token, LoginIndex.AUTHENTICATOR);
            } else if (state == GameState.LOGIN_SCREEN) {
                Microbot.getClientThread().invoke(() -> checkAnswer(null, token, 1));
            }
            return true;
        } catch (Exception ex) {
            log.error("Error during login attempt", ex);
            // Enter was already pressed: the game's answer (which may already have ended the turn) decides, so don't report it as unsent.
            if (submitted) {
                return true;
            }
            return refuse(Refusal.NOT_SUBMITTED);
        } finally {
            synchronized (LOGIN_LOCK) {
                // Before Enter only this call gives the turn back; after Enter the game's answer does.
                if (owns(token) && turn.submittedAt == 0) {
                    endTurn();
                    // Before the first Enter nothing reached the game, so the next attempt need not wait out the throttle.
                    // After it the game may still answer that Enter untracked, so the throttle stays.
                    if (!enterPressed) {
                        LAST_LOGIN_ATTEMPT.compareAndSet(claimedAt, previousAttempt);
                    }
                }
            }
        }
    }

    public static boolean isLoginLockoutScreen() {
        Client client = Microbot.getClient();
        return client != null
                && client.getGameState() == GameState.LOGIN_SCREEN
                && LoginLockout.isLockoutLoginIndex(client.getLoginIndex());
    }

    public static boolean checkLoginLockout() {
        LoginLockout lockout = LoginLockout.getInstance();
        if (!isLoginLockoutScreen()) {
            lockout.recordScreenCleared();
            return lockout.isActive();
        }
        if (lockout.recordLockout()) {
            HopBudget.getInstance().recordLockout();
            log.warn("Too many login attempts - pausing all logins for {}s (lockout #{})",
                    TimeUnit.MILLISECONDS.toSeconds(lockout.remainingMillis()), lockout.getConsecutiveLockouts());
        }
        if (lockout.tryClaimDismiss()) {
            dismissLoginLockoutScreen(Microbot.getClient());
        }
        return true;
    }

    private static void dismissLoginLockoutScreen(Client client) {
        if (client == null || Microbot.getMouse() == null) {
            return;
        }
        int loginScreenWidth = 804;
        int startingWidth = (client.getCanvasWidth() / 2) - (loginScreenWidth / 2);
        Microbot.getMouse().click(365 + startingWidth, 326);
    }

    private static void handleDisconnectDialogs(Client client) {
        if (client == null) {
            return;
        }
        int loginIndex = client.getLoginIndex();
        if (loginIndex == 3 || loginIndex == 24 || loginIndex == 34 || loginIndex == 4 || loginIndex == 14) {
            int loginScreenWidth = 804;
            int startingWidth = (client.getCanvasWidth() / 2) - (loginScreenWidth / 2);
            Microbot.getMouse().click(365 + startingWidth, 308);
            sleep(600);
        }
    }

    private static void triggerLoginScreen() {
        Rs2Keyboard.keyPress(KeyEvent.VK_ENTER);
        sleep(600);
    }

    private static boolean trySetWorld(Client client, int worldId) {
        if (worldId <= 0 || isOnWorld(client, worldId)) {
            return true;
        }
        if (!setWorld(worldId)) {
            return false;
        }
        return isOnWorld(client, worldId) || sleepUntil(() -> isOnWorld(client, worldId), WORLD_CHANGE_TIMEOUT_MS);
    }

    private static boolean isOnWorld(Client client, int worldId) {
        return Microbot.getClientThread()
                .runOnClientThreadOptional(() -> client.getWorld() == worldId)
                .orElse(false);
    }

    /**
     * Puts the login screen in the mode the profile needs. If the active profile holds an imported
     * Jagex Account session, or {@code username} matches a saved Jagex Account character, that
     * character is selected. A client launched with a Jagex Account keeps its launch character for the
     * profile it started on, for a profile linked to that character, and for a profile without a password.
     * Otherwise the active Jagex Account is cleared so the username and password fields can be filled in.
     *
     * @return true if a Jagex Account character was selected
     */
    private static boolean selectAccount(Client client, String username, String encryptedPassword) throws Exception {
        ConfigProfile profile = Microbot.getConfigManager() != null ? getActiveProfile() : null;
        if (profile != null && profile.getJagexSessionId() != null && username.equalsIgnoreCase(profile.getName())) {
            log.debug("Switching to the profile's imported Jagex Account character");
            switchJagexAccount(client, Encryption.decrypt(profile.getJagexSessionId()), profile.getJagexCharacterId(), profile.getName());
            return true;
        }
        // getLauncherDisplayName() keeps the launch-time name after the account changes, so it does not show
        // which account is selected now: select the launch character again
        if (username.equalsIgnoreCase(client.getLauncherDisplayName()) || isLaunchProfile(client, profile, username)) {
            selectLaunchCharacter(client);
            return true;
        }
        JagexAuthService jagexAuthService = Microbot.getInjector().getInstance(JagexAuthService.class);
        if (jagexAuthService.getSessions().isEmpty()) {
            // Profile logins run on the shared single-thread executor, so loadFromStore().join() would deadlock
            jagexAuthService.loadFromStoreNow();
        }
        for (Session session : jagexAuthService.getSessions()) {
            Account[] accounts = jagexAuthService.getAccounts(session.getSessionId());
            if (accounts == null) {
                continue;
            }
            for (Account account : accounts) {
                if (username.equalsIgnoreCase(account.getDisplayName())) {
                    log.debug("Switching to the profile's Jagex Account character");
                    switchJagexAccount(client, session.getSessionId(), Long.toString(account.getAccountId()), account.getDisplayName());
                    return true;
                }
            }
        }
        if (client.getLauncherDisplayName() != null) {
            if (isLaunchCharacterProfile(client, profile, username)) {
                if (encryptedPassword != null && !encryptedPassword.isBlank() && !SAVED_PASSWORD_WARNED.getAndSet(true)) {
                    log.warn("This profile has a saved password, but the client was started with the Jagex Account character {}, so logins use that character. "
                            + "To log in with the profile's username and password, use \"Play without Jagex Account\" in the Microbot launcher, "
                            + "remove credentials.properties from the .runelite folder if you start from the RuneLite launcher, or switch to another profile.",
                            client.getLauncherDisplayName());
                }
                selectLaunchCharacter(client);
                return true;
            }
            if (encryptedPassword == null || encryptedPassword.isBlank()) {
                JagexCredentials launch = JagexCredentials.fromLaunch();
                if (launch != null && launch.getDisplayName().equalsIgnoreCase(client.getLauncherDisplayName())) {
                    log.info("Profile {} has no password: logging in with the launch Jagex Account character {}", username, launch.getDisplayName());
                    switchJagexAccount(client, launch.getSessionId(), launch.getCharacterId(), launch.getDisplayName());
                    return true;
                }
            }
            log.info("Clearing the active Jagex Account to log in with a username and password");
            switchJagexAccount(client, null, null, null);
        }
        return false;
    }

    private static void selectLaunchCharacter(Client client) {
        JagexCredentials launch = JagexCredentials.fromLaunch();
        if (launch == null) {
            if (!LAUNCH_CREDENTIALS_WARNED.getAndSet(true)) {
                log.warn("No Jagex Account credentials from the launch were found: logging in with the Jagex Account already on the login screen");
            }
        } else if (!launch.getDisplayName().equalsIgnoreCase(client.getLauncherDisplayName())) {
            if (!LAUNCH_CREDENTIALS_WARNED.getAndSet(true)) {
                log.warn("The Jagex Account credentials name a different character than this client was started with: logging in with the Jagex Account already on the login screen");
            }
        } else {
            log.info("Selecting the Jagex Account character this client was started with");
            switchJagexAccount(client, launch.getSessionId(), launch.getCharacterId(), launch.getDisplayName());
        }
    }

    private static boolean isLaunchCharacterProfile(Client client, ConfigProfile profile, String username) {
        if (profile == null || !username.equalsIgnoreCase(profile.getName())) {
            return false;
        }
        ConfigManager configManager = Microbot.getConfigManager();
        if (Long.valueOf(profile.getId()).equals(configManager.getStartupProfileId())) {
            return true;
        }
        List<String> linkedRsProfiles = profile.getDefaultForRsProfiles();
        return linkedRsProfiles != null && configManager.getRSProfiles().stream()
                .anyMatch(rsProfile -> rsProfile.getType() == RuneScapeProfileType.STANDARD
                        && linkedRsProfiles.contains(rsProfile.getKey())
                        && client.getLauncherDisplayName().equals(rsProfile.getDisplayName()));
    }

    /**
     * The launcher's "Play With Jagex Account" starts the client on a profile chosen for that character
     * ({@code -profile=}), and the profile's name need not match the character's. Logging that profile in
     * means the launch character, not a legacy login under the profile's name.
     */
    private static boolean isLaunchProfile(Client client, ConfigProfile profile, String username) {
        if (profile == null || client.getLauncherDisplayName() == null || !username.equalsIgnoreCase(profile.getName())) {
            return false;
        }
        String launchProfile = Microbot.getInjector().getInstance(Key.get(String.class, Names.named("profile")));
        return profile.getName().equals(launchProfile);
    }

    private static void switchJagexAccount(Client client, String sessionId, String characterId, String displayName) {
        // Waits for the switch to finish. getLauncherDisplayName() keeps the launch-time name, so it cannot confirm it.
        boolean switched = Microbot.getClientThread().runOnClientThreadOptional(() -> {
            client.switchJagexAccount(sessionId, characterId, displayName);
            return true;
        }).orElse(false);
        if (!switched) {
            throw new IllegalStateException("The client thread did not switch the Jagex Account");
        }
        JagexAuthService.noteAccountSwitch(characterId);
    }

    private static void setCredentials(Client client, String username, String encryptedPassword) {
        client.setUsername(username);
        if (encryptedPassword == null || encryptedPassword.isBlank()) {
            return;
        }
        try {
            client.setPassword(Encryption.decrypt(encryptedPassword));
        } catch (Exception e) {
            log.warn("Unable to decrypt stored password", e);
        }
        sleep(300);
    }

    // Stops once the game has answered: the turn may already belong to the next login.
    private static void submitLogin(Client client, long token) {
        Rs2Keyboard.keyPress(KeyEvent.VK_ENTER);
        sleep(300);
        // Not atomic with the press: holding LOGIN_LOCK across a key press could deadlock with the client thread; the throttle covers the gap.
        if (currentTurnToken() != token) {
            return;
        }
        Rs2Keyboard.keyPress(KeyEvent.VK_ENTER);
        if (currentTurnToken() == token) {
            handleBlockingDialogs(client, token);
        }
    }

    /**
     * Queues a click on Jagex "Play Now" (login screen 10) for the login holding {@code token}. The click presses only
     * if, at the moment it is dispatched, the turn is still held, screen 10 still shows and input is free, so one
     * login gets at most one press. A queued click that never pressed (dropped by a pause) may be queued again after
     * {@link #PLAY_NOW_RETRY_MS}. Shared by the click right after Enter and LoginFinisher.
     */
    static boolean clickPlayNow(Client client, long token) {
        int loginIndex = loginIndexOnClientThread(client);
        synchronized (LOGIN_LOCK) {
            long now = nowMillis.getAsLong();
            if (!playNowWanted(loginIndex, token)
                    || (playNowRequestedFor == token && now - playNowRequestedAt < PLAY_NOW_RETRY_MS)) {
                return false;
            }
            playNowRequestedFor = token;
            playNowRequestedAt = now;
        }
        int loginScreenWidth = 804;
        int startingWidth = (client.getCanvasWidth() / 2) - (loginScreenWidth / 2);
        Microbot.getMouse().click(new net.runelite.api.Point(365 + startingWidth, 250), () -> claimPlayNow(client, token));
        return true;
    }

    // Caller holds LOGIN_LOCK. Only field reads: the gesture thread asks it too.
    private static boolean playNowWanted(int loginIndex, long token) {
        return owns(token) && playNowClickedFor != token && !inputHeld() && loginIndex == 10;
    }

    // Read before LOGIN_LOCK is taken, so the lock is never held across the client-thread handoff.
    private static int loginIndexOnClientThread(Client client) {
        return Microbot.getClientThread().runOnClientThreadOptional(client::getLoginIndex).orElse(-1);
    }

    // Asked on the gesture thread right before the press: the one place a Play Now press is spent.
    private static boolean claimPlayNow(Client client, long token) {
        int loginIndex = loginIndexOnClientThread(client);
        synchronized (LOGIN_LOCK) {
            if (!playNowWanted(loginIndex, token)) {
                return false;
            }
            playNowClickedFor = token;
            return true;
        }
    }

    @com.google.common.annotations.VisibleForTesting
    static void resetForTest() {
        synchronized (LOGIN_LOCK) {
            endTurn();
            lastLoggedInToken = 0;
            lastAnsweredToken = 0;
            lastAnswer = null;
            lastEnded = null;
            lastEndedAt = 0;
            playNowClickedFor = 0;
            playNowRequestedFor = 0;
            playNowRequestedAt = 0;
        }
        LoginFinisher.resetForTest();
        LAST_KNOWN_GAME_STATE.set(GameState.UNKNOWN);
        loggingInFromLoginScreen = false;
        LoginLatch.clearAll();
        LOGGED_UNKNOWN_INDEXES.clear();
        LAST_LOGIN_ATTEMPT.set(null);
        INPUT_HELD_LOGGED.set(false);
        eventGameState = GameState.UNKNOWN;
        nowMillis = System::currentTimeMillis;
        pollSleep = Thread::sleep;
    }

    @com.google.common.annotations.VisibleForTesting
    public static void submitLoginForTest() {
        triggerLoginScreen();
        Rs2Keyboard.keyPress(KeyEvent.VK_ENTER);
        sleep(300);
        Rs2Keyboard.keyPress(KeyEvent.VK_ENTER);
    }

    private static void handleBlockingDialogs(Client client, long token) {
        if (client == null) {
            return;
        }
        int loginIndex = client.getLoginIndex();
        int loginScreenWidth = 804;
        int startingWidth = (client.getCanvasWidth() / 2) - (loginScreenWidth / 2);

        if (loginIndex == 10) {
            clickPlayNow(client, token);
        } else if (loginIndex == 9) {
            Microbot.getMouse().click(365 + startingWidth, 300);
        }
    }

    public static int getRandomWorld(boolean isMembers, WorldRegion region) {
        WorldResult worldResult = Microbot.getWorldService().getWorlds();
        if (worldResult == null) {
            return isMembers ? 360 : 383;
        }
        List<World> worlds = worldResult.getWorlds();
        boolean isInSeasonalWorld;
        if (Microbot.getClient() != null && Microbot.getClient().getWorldType() != null) {
            isInSeasonalWorld = Microbot.getClient().getWorldType().contains(net.runelite.api.WorldType.SEASONAL);
        } else {
            isInSeasonalWorld = false;
        }
        boolean isInHardcoreMainWorld = Rs2WorldUtil.isClientOnHardcoreMainWorld();

        List<World> filteredWorlds = worlds.stream()
            .filter(x -> !x.getTypes().contains(WorldType.PVP) &&
                !x.getTypes().contains(WorldType.HIGH_RISK) &&
                !x.getTypes().contains(WorldType.BOUNTY) &&
                !x.getTypes().contains(WorldType.SKILL_TOTAL) &&
                !x.getTypes().contains(WorldType.LAST_MAN_STANDING) &&
                !x.getTypes().contains(WorldType.QUEST_SPEEDRUNNING) &&
                !x.getTypes().contains(WorldType.BETA_WORLD) &&
                !x.getTypes().contains(WorldType.DEADMAN) &&
                !x.getTypes().contains(WorldType.PVP_ARENA) &&
                !x.getTypes().contains(WorldType.TOURNAMENT) &&
                !x.getTypes().contains(WorldType.NOSAVE_MODE) &&
                !x.getTypes().contains(WorldType.LEGACY_ONLY) &&
                !x.getTypes().contains(WorldType.EOC_ONLY) &&
                !x.getTypes().contains(WorldType.FRESH_START_WORLD) &&
                x.getPlayers() < MAX_PLAYER_COUNT &&
                x.getPlayers() >= 0)
            .filter(x -> isInSeasonalWorld == x.getTypes().contains(WorldType.SEASONAL))
            .filter(x -> isInHardcoreMainWorld == x.getTypes().contains(WorldType.HARDCORE_MAIN))
            .collect(Collectors.toList());

        filteredWorlds = isMembers
            ? filteredWorlds.stream().filter(x -> x.getTypes().contains(WorldType.MEMBERS)).collect(Collectors.toList())
            : filteredWorlds.stream().filter(x -> !x.getTypes().contains(WorldType.MEMBERS)).collect(Collectors.toList());

        if (region != null) {
            filteredWorlds = filteredWorlds.stream()
                .filter(x -> x.getRegion() == region)
                .collect(Collectors.toList());
        }

        if (filteredWorlds.isEmpty()) {
            return isMembers ? 360 : 383;
        }

        Random random = new Random();
        World world = filteredWorlds.get(random.nextInt(filteredWorlds.size()));

        return (world != null) ? world.getId() : (isMembers ? 360 : 383);
    }

    public static int getRandomWorld(boolean isMembers) {
        return getRandomWorld(isMembers, null);
    }

    public static int getNextWorld(boolean isMembers) {
        return getNextWorld(isMembers, null);
    }

    public static int getNextWorld(boolean isMembers, WorldRegion region) {
        WorldResult worldResult = Microbot.getWorldService().getWorlds();
        if (worldResult == null) {
            return isMembers ? 360 : 383;
        }

        List<World> worlds = worldResult.getWorlds();
        boolean isInSeasonalWorld;
        if (Microbot.getClient() != null && Microbot.getClient().getWorldType() != null) {
            isInSeasonalWorld = Microbot.getClient().getWorldType().contains(net.runelite.api.WorldType.SEASONAL);
        } else {
            isInSeasonalWorld = false;
        }
        boolean isInHardcoreMainWorld = Rs2WorldUtil.isClientOnHardcoreMainWorld();

        List<World> filteredWorlds = worlds.stream()
            .filter(x -> !x.getTypes().contains(WorldType.PVP) &&
                !x.getTypes().contains(WorldType.HIGH_RISK) &&
                !x.getTypes().contains(WorldType.BOUNTY) &&
                !x.getTypes().contains(WorldType.SKILL_TOTAL) &&
                !x.getTypes().contains(WorldType.LAST_MAN_STANDING) &&
                !x.getTypes().contains(WorldType.QUEST_SPEEDRUNNING) &&
                !x.getTypes().contains(WorldType.BETA_WORLD) &&
                !x.getTypes().contains(WorldType.DEADMAN) &&
                !x.getTypes().contains(WorldType.PVP_ARENA) &&
                !x.getTypes().contains(WorldType.TOURNAMENT) &&
                !x.getTypes().contains(WorldType.NOSAVE_MODE) &&
                !x.getTypes().contains(WorldType.LEGACY_ONLY) &&
                !x.getTypes().contains(WorldType.EOC_ONLY) &&
                !x.getTypes().contains(WorldType.FRESH_START_WORLD) &&
                x.getPlayers() < MAX_PLAYER_COUNT &&
                x.getPlayers() >= 0)
            .filter(x -> isInSeasonalWorld == x.getTypes().contains(WorldType.SEASONAL))
            .filter(x -> isInHardcoreMainWorld == x.getTypes().contains(WorldType.HARDCORE_MAIN))
            .collect(Collectors.toList());

        filteredWorlds = isMembers
            ? filteredWorlds.stream().filter(x -> x.getTypes().contains(WorldType.MEMBERS)).collect(Collectors.toList())
            : filteredWorlds.stream().filter(x -> !x.getTypes().contains(WorldType.MEMBERS)).collect(Collectors.toList());

        if (region != null) {
            filteredWorlds = filteredWorlds.stream()
                .filter(x -> x.getRegion() == region)
                .collect(Collectors.toList());
        }

        int currentWorldId = Microbot.getClient() != null ? Microbot.getClient().getWorld() : -1;
        int currentIndex = -1;

        for (int i = 0; i < filteredWorlds.size(); i++) {
            if (filteredWorlds.get(i).getId() == currentWorldId) {
                currentIndex = i;
                break;
            }
        }

        if (currentIndex != -1) {
            int nextIndex = (currentIndex + 1) % filteredWorlds.size();
            return filteredWorlds.get(nextIndex).getId();
        } else if (!filteredWorlds.isEmpty()) {
            return filteredWorlds.get(0).getId();
        }

        return isMembers ? 360 : 383;
    }

    /**
     * Determine if the provided world id corresponds to a members world.
     *
     * @param worldId target world id (e.g. 301, 302, etc.)
     * @return true if world exists and has the MEMBERS type; false otherwise or if data unavailable
     */
    public static boolean isMemberWorld(int worldId) {
        if (worldId <= 0) {
            return false;
        }
        if (Microbot.getWorldService() == null) {
            return false;
        }
        try {
            WorldResult result = Microbot.getWorldService().getWorlds();
            if (result == null) {
                return false;
            }
            World world = result.findWorld(worldId);
            if (world == null || world.getTypes() == null) {
                return false;
            }
            return world.getTypes().contains(WorldType.MEMBERS);
        } catch (Exception e) {
            log.debug("Failed to determine membership for world {}", worldId, e);
            return false;
        }
    }

    /**
     * Convenience method to check if the current client world is a members world.
     * @return true if client available and current world is members, false otherwise.
     */
    public static boolean isCurrentWorldMembers() {
        Client client = Microbot.getClient();
        if (client == null) {
            return false;
        }
        return isMemberWorld(client.getWorld());
    }

    public static boolean setWorld(int worldNumber) {
        try {
            if (Microbot.getWorldService() == null || Microbot.getClient() == null) {
                log.warn("Cannot change world - client or world service unavailable");
                return false;
            }
            WorldResult worldResult = Microbot.getWorldService().getWorlds();
            if (worldResult == null) {
                log.warn("Cannot change world - world service returned no data");
                return false;
            }
            net.runelite.http.api.worlds.World world = worldResult.findWorld(worldNumber);
            if (world == null) {
                log.warn("Failed to find world {}", worldNumber);
                return false;
            }
            GameState gameState = Microbot.getClient().getGameState();
            if (gameState != GameState.LOGIN_SCREEN) {
                log.warn("Not switching to world {} - world switching is only possible from the login screen (client is currently: {})",
                        worldNumber, describe(gameState));
                return false;
            }
            boolean changed = Microbot.getClientThread()
                    .runOnClientThreadOptional(() -> changeWorld(Microbot.getClient(), world))
                    .orElse(false);
            if (!changed) {
                log.warn("Failed to change to world {}", worldNumber);
            }
            return changed;
        } catch (Exception ex) {
            log.warn("Failed to set target world {}", worldNumber, ex);
            return false;
        }
    }

    private static String describe(GameState gameState) {
        return gameState == null ? "unknown" : gameState.name().toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    private static boolean changeWorld(Client client, net.runelite.http.api.worlds.World world) {
        if (client.getGameState() != GameState.LOGIN_SCREEN) {
            return false;
        }
        final net.runelite.api.World rsWorld = client.createWorld();
        if (rsWorld == null) {
            return false;
        }
        rsWorld.setActivity(world.getActivity());
        rsWorld.setAddress(world.getAddress());
        rsWorld.setId(world.getId());
        rsWorld.setPlayerCount(world.getPlayers());
        if (world.getRegion() != null) {
            rsWorld.setLocation(world.getRegion().getId());
        }
        rsWorld.setTypes(WorldUtil.toWorldTypes(world.getTypes()));
        client.changeWorld(rsWorld);
        return true;
    }
}
