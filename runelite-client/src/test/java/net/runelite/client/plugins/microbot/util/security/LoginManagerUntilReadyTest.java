package net.runelite.client.plugins.microbot.util.security;

import java.time.Duration;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.ConfigProfile;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.game.WorldService;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.accountselector.AutoLoginSuppressionRequest;
import net.runelite.http.api.worlds.World;
import net.runelite.http.api.worlds.WorldResult;
import net.runelite.http.api.worlds.WorldType;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class LoginManagerUntilReadyTest extends LoginManagerTestBase {
    private static final String EXPIRED_401 = "Login authentication error. Response code: 401 Error servicing REST query: auth.runescape.com Response body: ";
    private static final Duration SHORT = Duration.ofSeconds(3);

    private final AtomicReference<ConfigProfile> active = new AtomicReference<>();
    private final AtomicInteger world = new AtomicInteger(301);
    private final AtomicInteger reads = new AtomicInteger();
    /** Runs before each client-thread read, with the read's number (1-based). */
    private java.util.function.IntConsumer beforeRead = n -> {};
    private ConfigManager configManager;
    private ConfigProfile user;
    private ConfigProfile other;
    private EventBus eventBus;

    @Before public void setUp() {
        user = profile(1, "user");
        other = profile(2, "other");
        active.set(user);
        configManager = mock(ConfigManager.class);
        when(configManager.getProfile()).thenAnswer(call -> active.get());
        when(Microbot.getConfigManager()).thenReturn(configManager);
        eventBus = mock(EventBus.class);
        when(Microbot.getEventBus()).thenReturn(eventBus);

        WorldResult worlds = mock(WorldResult.class);
        World f2p = World.builder().id(301).types(EnumSet.noneOf(WorldType.class)).players(500).address("x").build();
        World members = World.builder().id(302).types(EnumSet.of(WorldType.MEMBERS)).players(500).address("x").build();
        when(worlds.findWorld(301)).thenReturn(f2p);
        when(worlds.findWorld(302)).thenReturn(members);
        when(worlds.getWorlds()).thenReturn(List.of(f2p, members));
        WorldService worldService = mock(WorldService.class);
        when(worldService.getWorlds()).thenReturn(worlds);
        when(Microbot.getWorldService()).thenReturn(worldService);

        when(client.getWorld()).thenAnswer(call -> world.get());
        when(client.createWorld()).thenReturn(mock(net.runelite.api.World.class));
        doAnswer(call -> {
            world.set(302);
            return null;
        }).when(client).changeWorld(any());
        doAnswer(call -> {
            beforeRead.accept(reads.incrementAndGet());
            return Optional.ofNullable(((Callable<?>) call.getArgument(0)).call());
        }).when(clientThread).runOnClientThreadOptional(any());
    }

    private static ConfigProfile profile(long id, String name) {
        ConfigProfile p = mock(ConfigProfile.class);
        when(p.getId()).thenReturn(id);
        when(p.getName()).thenReturn(name);
        when(p.getPassword()).thenReturn("");
        return p;
    }

    private void loggedIn() {
        changeGameState(GameState.LOGGED_IN);
        when(client.getLocalPlayer()).thenReturn(mock(Player.class));
    }

    private void loggedOut() {
        changeGameState(GameState.LOGIN_SCREEN);
        when(client.getLocalPlayer()).thenReturn(null);
    }

    private List<AutoLoginSuppressionRequest> suppressionPosts() {
        ArgumentCaptor<Object> posted = ArgumentCaptor.forClass(Object.class);
        verify(eventBus, atLeast(0)).post(posted.capture());
        return posted.getAllValues().stream()
            .filter(AutoLoginSuppressionRequest.class::isInstance)
            .map(AutoLoginSuppressionRequest.class::cast)
            .collect(java.util.stream.Collectors.toList());
    }

    @Test public void readyOnlyAfterThreeSteadySeconds() {
        loggedIn();
        Player player = mock(Player.class);
        // ready, ready, ready, loading, then ready for good: the steady timer restarts at read 5 (1200 ms)
        when(client.getLocalPlayer()).thenReturn(player, player, player, null, player);

        LoginStatus s = LoginManager.loginUntilReady(0, Duration.ofSeconds(30));

        assertEquals(LoginOutcome.READY, s.getOutcome());
        assertTrue("elapsed " + s.getElapsedMs(), s.getElapsedMs() >= 1200 + LoginManager.READY_STABLE_MS);
        assertTrue("elapsed " + s.getElapsedMs(), s.getElapsedMs() < 1200 + LoginManager.READY_STABLE_MS + 600);
        assertEquals(0, enterPresses.get());
        assertTrue("logged in at the start: no suppression", suppressionPosts().isEmpty());
    }

    /** Logged in with the welcome screen up; a dismiss clears it. Returns the number of dismisses. */
    private int welcomeScreenRun(java.util.concurrent.atomic.AtomicBoolean welcome) {
        AtomicInteger dismisses = new AtomicInteger();
        try (org.mockito.MockedStatic<net.runelite.client.plugins.microbot.util.events.WelcomeScreenDismiss> screen =
                 mockStatic(net.runelite.client.plugins.microbot.util.events.WelcomeScreenDismiss.class)) {
            screen.when(() -> net.runelite.client.plugins.microbot.util.events.WelcomeScreenDismiss.isVisible(any()))
                .thenAnswer(call -> welcome.get());
            screen.when(() -> net.runelite.client.plugins.microbot.util.events.WelcomeScreenDismiss.dismiss(any()))
                .thenAnswer(call -> {
                    dismisses.incrementAndGet();
                    welcome.set(false);
                    return true;
                });
            lastStatus = LoginManager.loginUntilReady(0, Duration.ofSeconds(8));
        }
        return dismisses.get();
    }

    private LoginStatus lastStatus;

    @Test public void welcomeScreenIsDismissedThenReady() {
        loggedIn();
        java.util.concurrent.atomic.AtomicBoolean welcome = new java.util.concurrent.atomic.AtomicBoolean(true);

        assertEquals(1, welcomeScreenRun(welcome));
        assertEquals(LoginOutcome.READY, lastStatus.getOutcome());
        assertEquals(0, enterPresses.get());
    }

    @Test public void welcomeScreenIsLeftToARunningScript() {
        loggedIn();
        java.util.concurrent.atomic.AtomicBoolean welcome = new java.util.concurrent.atomic.AtomicBoolean(true);
        // a script loop with a fresh heartbeat owns the welcome screen through its own blocking event
        net.runelite.client.plugins.microbot.agentserver.handler.ScriptHeartbeatRegistry.recordHeartbeat("TestScript");
        try {
            assertEquals(0, welcomeScreenRun(welcome));
        } finally {
            net.runelite.client.plugins.microbot.agentserver.handler.ScriptHeartbeatRegistry.remove("TestScript");
        }
        assertNotEquals(LoginOutcome.READY, lastStatus.getOutcome());
    }

    @Test public void missingWorldListIsRetryableError() {
        loggedOut();
        when(Microbot.getWorldService()).thenReturn(null);

        LoginStatus s = LoginManager.loginUntilReady(301, SHORT);

        assertEquals(LoginOutcome.ERROR, s.getOutcome());
        assertTrue(s.getOutcome().retryable());
        assertEquals(0, enterPresses.get());
    }

    @Test public void oneSubmitPerCall() {
        loggedOut();

        // long enough for the unanswered turn to go stale and free up
        LoginStatus s = LoginManager.loginUntilReady(0, Duration.ofSeconds(30));

        assertEquals(LoginOutcome.TIMED_OUT, s.getOutcome());
        assertEquals(3, enterPresses.get()); // one login: the first Enter plus two submit presses
        verify(client, times(1)).setUsername("user");
    }

    @Test public void knownF2pMembersWorldRefusedWithoutClicks() {
        loggedOut();
        when(user.getMemberExpireDaysTimeStemp()).thenReturn(now.get() - 1000);

        LoginStatus s = LoginManager.loginUntilReady(302, SHORT);

        assertEquals(LoginOutcome.WORLD_NOT_ALLOWED, s.getOutcome());
        assertEquals(0, enterPresses.get());
        assertTrue(suppressionPosts().isEmpty());
    }

    @Test public void unknownMembershipMembersWorldAllowed() {
        loggedOut();

        LoginStatus s = LoginManager.loginUntilReady(302, SHORT);

        assertNotEquals(LoginOutcome.WORLD_NOT_ALLOWED, s.getOutcome());
        assertEquals(302, world.get());
        verify(client).setUsername("user");
    }

    @Test public void worldNotInListRefused() {
        loggedOut();

        LoginStatus s = LoginManager.loginUntilReady(999, SHORT);

        assertEquals(LoginOutcome.WORLD_NOT_ALLOWED, s.getOutcome());
        assertEquals(0, enterPresses.get());
    }

    @Test public void alreadyOnAnotherWorldIsWrongWorld() {
        loggedIn();

        LoginStatus s = LoginManager.loginUntilReady(302, SHORT);

        assertEquals(LoginOutcome.WRONG_WORLD, s.getOutcome());
        assertEquals(301, s.getWorld());
        assertEquals(0, enterPresses.get());
    }

    /** Switches to {@code target} while LOGGING_IN (after the third Enter), then logs in two reads later. */
    private LoginStatus switchDuringLoggingIn(ConfigProfile target) {
        loggedOut();
        when(configManager.getRSProfileKey()).thenReturn("rs1");
        onEnter = () -> {
            if (enterPresses.get() == 3) {
                changeGameState(GameState.LOGGING_IN);
                active.set(target);
            }
        };
        AtomicInteger readsLoggingIn = new AtomicInteger();
        beforeRead = n -> {
            if (gameState.get() == GameState.LOGGING_IN && readsLoggingIn.incrementAndGet() == 3) {
                loggedIn();
            }
        };
        return LoginManager.loginUntilReady(0, Duration.ofSeconds(10));
    }

    @Test public void profileSwitchIsErrorNotReady() {
        when(other.getDefaultForRsProfiles()).thenReturn(List.of("rs2"));

        LoginStatus s = switchDuringLoggingIn(other);

        assertEquals(LoginOutcome.ERROR, s.getOutcome());
        assertEquals(LoginManager.PROFILE_CHANGED, s.getMessage());
    }

    @Test public void aSwitchDuringLoggingInToTheDefaultProfileIsAccepted() {
        when(other.getDefaultForRsProfiles()).thenReturn(List.of("rs1"));

        assertEquals(LoginOutcome.READY, switchDuringLoggingIn(other).getOutcome());
    }

    @Test public void profileSwitchAfterADropIsNotReportedAsThisLogin() {
        // moved from LoginHandlerProfileWaitTest: logged in, dropped while settling, then another profile is chosen
        loggedIn();
        beforeRead = n -> {
            if (n == 2) {
                human.set(true); // nothing is submitted after the drop
                loggedOut();
            } else if (n == 3) {
                active.set(other);
            } else if (n == 4) {
                loggedIn();
            }
        };

        LoginStatus s = LoginManager.loginUntilReady(0, Duration.ofSeconds(10));

        assertEquals(LoginOutcome.ERROR, s.getOutcome());
        assertEquals(LoginManager.PROFILE_CHANGED, s.getMessage());
    }

    @Test public void loggingInCanSwitchToTheAccountsDefaultProfile() {
        loggedOut();
        onEnter = () -> {
            if (enterPresses.get() == 3) {
                loggedIn();
                active.set(other); // RuneLite switches to the profile linked to this account
            }
        };

        LoginStatus s = LoginManager.loginUntilReady(0, Duration.ofSeconds(10));

        assertEquals(LoginOutcome.READY, s.getOutcome());
    }

    @Test public void aSwitchMadeWhileStayingLoggedInIsProfileChanged() {
        loggedOut();
        onEnter = () -> {
            if (enterPresses.get() == 3) {
                loggedIn();
                active.set(other); // the login's own switch to the account's default profile
            }
        };
        AtomicInteger readsAsOther = new AtomicInteger();
        beforeRead = n -> {
            if (active.get() == other && readsAsOther.incrementAndGet() == 2) {
                active.set(user); // later, still logged in, the user switches back by hand
            }
        };

        LoginStatus s = LoginManager.loginUntilReady(0, Duration.ofSeconds(10));

        assertEquals(LoginOutcome.ERROR, s.getOutcome());
        assertEquals(LoginManager.PROFILE_CHANGED, s.getMessage());
    }

    @Test public void aSecondLoginsSwitchAfterADropIsProfileChanged() {
        loggedOut();
        onEnter = () -> {
            if (enterPresses.get() == 3) {
                loggedIn();
                active.set(other); // this call's login: switch to the account's default profile
            }
        };
        AtomicInteger readsAsOther = new AtomicInteger();
        beforeRead = n -> {
            int seen = active.get() == other ? readsAsOther.incrementAndGet() : 0;
            if (seen == 2) {
                loggedOut(); // dropped before READY settles
            } else if (seen == 3) {
                loggedIn(); // someone logs in another account by hand
                active.set(user);
            }
        };

        LoginStatus s = LoginManager.loginUntilReady(0, Duration.ofSeconds(10));

        assertEquals(LoginOutcome.ERROR, s.getOutcome());
        assertEquals(LoginManager.PROFILE_CHANGED, s.getMessage());
    }

    @Test public void clientNeverReadyReportsWhyAtTheDeadline() {
        microbot.when(Microbot::getClient).thenReturn(null);

        LoginStatus s = LoginManager.loginUntilReady(0, SHORT);

        assertEquals(LoginOutcome.ERROR, s.getOutcome());
        assertEquals("client not ready", s.getMessage());
    }

    @Test public void startedLoggedInThenSwitchedIsProfileChanged() {
        // nothing submitted by this call, so a switch while logged in is not the login's default-profile switch
        loggedIn();
        beforeRead = n -> {
            if (n == 2) {
                active.set(other);
            }
        };

        LoginStatus s = LoginManager.loginUntilReady(0, Duration.ofSeconds(10));

        assertEquals(LoginOutcome.ERROR, s.getOutcome());
        assertEquals(LoginManager.PROFILE_CHANGED, s.getMessage());
    }

    @Test public void latchOfTheDefaultProfileAfterLoginIsReturned() {
        loggedOut();
        onEnter = () -> {
            if (enterPresses.get() == 3) {
                loggedIn();
                active.set(other); // RuneLite switches to the profile linked to this account
            }
        };
        beforeRead = n -> {
            if (active.get() == other) {
                LoginLatch.set("other", LoginOutcome.BANNED);
            }
        };

        LoginStatus s = LoginManager.loginUntilReady(0, Duration.ofSeconds(10));

        assertEquals(LoginOutcome.BANNED, s.getOutcome());
    }

    @Test public void pausedWholeTimeIsPaused() {
        loggedOut();
        paused.set(true);

        LoginStatus s = LoginManager.loginUntilReady(0, SHORT);

        assertEquals(LoginOutcome.PAUSED, s.getOutcome());
        assertEquals(0, enterPresses.get());
    }

    @Test public void otherCallerHoldsTurnIsBusyAtDeadline() {
        loggedOut();
        assertTrue(LoginManager.login("someone", "", 301));
        enterPresses.set(0);

        LoginStatus s = LoginManager.loginUntilReady(0, SHORT);

        assertEquals(LoginOutcome.BUSY, s.getOutcome());
        assertEquals(0, enterPresses.get());
    }

    @Test public void latchedReturnsLatchedOutcome() {
        loggedOut();
        LoginLatch.set("user", LoginOutcome.BAD_CREDENTIALS);

        LoginStatus s = LoginManager.loginUntilReady(0, SHORT);

        assertEquals(LoginOutcome.BAD_CREDENTIALS, s.getOutcome());
        assertEquals(0, enterPresses.get());
        assertEquals(0, reads.get());
    }

    @Test public void postsSuppressionThenRenewalsPast15Seconds() {
        loggedOut();
        paused.set(true);

        LoginManager.loginUntilReady(0, Duration.ofSeconds(16));

        List<AutoLoginSuppressionRequest> posts = suppressionPosts();
        assertEquals(5, posts.size());
        assertFalse(posts.get(0).isRenewal());
        for (int i = 1; i < 4; i++) {
            assertTrue(posts.get(i).isRenewal());
        }
        assertTrue("the failed wait lifts the hold", posts.get(4).isRelease());
    }

    @Test public void profileSwitchBetweenCheckAndSubmitDoesNotSubmitOtherProfile() {
        loggedOut();
        // the switch lands while LoginManager claims the turn, after the loop's own check
        when(configManager.getProfile()).thenAnswer(call -> StackWalker.getInstance()
            .walk(frames -> frames.anyMatch(f -> f.getMethodName().equals("isActiveProfile"))) ? other : user);

        LoginStatus s = LoginManager.loginUntilReady(0, SHORT);

        assertEquals(LoginOutcome.ERROR, s.getOutcome());
        assertEquals(LoginManager.PROFILE_CHANGED, s.getMessage());
        verify(client, never()).setUsername(anyString());
        verify(client, never()).setUsername("other");
        assertEquals(0, enterPresses.get());
    }

    @Test public void sustainedHumanInputPollsAtMostOncePer300ms() {
        LoginManager.nowMillis = System::currentTimeMillis;
        LoginManager.pollSleep = Thread::sleep;
        loggedOut();
        human.set(true);

        LoginStatus s = LoginManager.loginUntilReady(0, SHORT);

        assertEquals(LoginOutcome.PAUSED, s.getOutcome());
        assertTrue("reads " + reads.get(), reads.get() <= 11);
    }

    @Test public void deadlinePassesWhilePaused() {
        // the loop's clock is wall time (nowMillis), not activeTimeMillis, which stops while paused
        loggedOut();
        paused.set(true);
        long start = now.get();

        LoginStatus s = LoginManager.loginUntilReady(0, SHORT);

        long took = now.get() - start;
        assertEquals(LoginOutcome.PAUSED, s.getOutcome());
        assertTrue("took " + took, took >= SHORT.toMillis() && took < SHORT.toMillis() + LoginManager.POLL_MS);
        assertEquals(took, s.getElapsedMs());
    }

    @Test public void readySteadyTimeStartsAfterTheReadThatSawIt() {
        loggedIn();
        // the first read takes a second (the client thread was busy): READY was seen at its end, not its start
        beforeRead = n -> {
            if (n == 1) {
                now.addAndGet(1_000);
            }
        };
        long start = now.get();

        LoginStatus s = LoginManager.loginUntilReady(0, Duration.ofSeconds(10));

        assertEquals(LoginOutcome.READY, s.getOutcome());
        assertTrue("elapsed " + s.getElapsedMs(), now.get() - start >= 1_000 + LoginManager.READY_STABLE_MS);
    }

    @Test public void refusedOnClientThread() {
        loggedOut();
        when(client.isClientThread()).thenReturn(true);

        LoginStatus s = LoginManager.loginUntilReady(0, SHORT);

        assertEquals(LoginOutcome.ERROR, s.getOutcome());
        assertEquals(0, reads.get());
        assertEquals(0, enterPresses.get());
    }

    @Test public void noProfileIsNoProfile() {
        active.set(null);

        assertEquals(LoginOutcome.NO_PROFILE, LoginManager.loginUntilReady(0, SHORT).getOutcome());
        assertEquals(0, reads.get());
    }

    @Test public void screen34RecordsF2pForTheSubmittingProfile() {
        loggedOut();
        onEnter = () -> loginIndex.set(34);

        LoginStatus s = LoginManager.loginUntilReady(0, SHORT);

        assertEquals(LoginOutcome.MEMBERS_WORLD, s.getOutcome());
        verify(configManager).setMember(user, false);
        verify(configManager).setMemberExpireDays(user, 0);
        verify(configManager).setMemberExpireDaysTimeStemp(eq(user), anyLong());
        ArgumentCaptor<Object> posted = ArgumentCaptor.forClass(Object.class);
        verify(eventBus, atLeast(0)).post(posted.capture());
        assertTrue(posted.getAllValues().stream().anyMatch(MembershipRecorder.MembershipSaved.class::isInstance));
    }

    @Test public void screen34AfterAProfileSwitchChangesNothing() {
        // the login switches to the account's default profile, then the client drops to screen 34:
        // the answer is returned, but the start profile is not recorded as free-to-play for another profile's answer
        loggedOut();
        onEnter = () -> {
            if (enterPresses.get() == 3) {
                loggedIn();
                active.set(other);
                LoginManager.markLoggedIn(); // the turn ends with the login
            }
        };
        AtomicInteger readsAsOther = new AtomicInteger();
        beforeRead = n -> {
            if (active.get() == other && readsAsOther.incrementAndGet() == 2) {
                loggedOut();
                loginIndex.set(34);
            }
        };

        LoginStatus s = LoginManager.loginUntilReady(0, SHORT);

        assertEquals(LoginOutcome.MEMBERS_WORLD, s.getOutcome());
        verify(configManager, never()).setMember(any(), anyBoolean());
        verify(configManager, never()).setMemberExpireDays(any(), anyLong());
        verify(configManager, never()).setMemberExpireDaysTimeStemp(any(), anyLong());
    }

    @Test public void screen34AnsweringAnotherTurnRecordsNothing() {
        loggedOut();
        java.util.concurrent.atomic.AtomicBoolean otherLoggedIn = new java.util.concurrent.atomic.AtomicBoolean();
        beforeRead = n -> {
            // this call's turn went stale unanswered; another caller logs another account in and the game answers it with 34
            if (enterPresses.get() == 3 && LoginManager.currentTurnToken() == 0 && !otherLoggedIn.getAndSet(true)) {
                onEnter = () -> loginIndex.set(34);
                assertTrue(LoginManager.login("someone", "", 301));
            }
        };

        LoginStatus s = LoginManager.loginUntilReady(0, Duration.ofSeconds(30));

        assertTrue(otherLoggedIn.get());
        assertEquals(LoginOutcome.MEMBERS_WORLD, s.getOutcome());
        verify(configManager, never()).setMember(any(), anyBoolean());
        verify(configManager, never()).setMemberExpireDays(any(), anyLong());
        verify(configManager, never()).setMemberExpireDaysTimeStemp(any(), anyLong());
    }

    @Test public void oldAnswerOnScreenBeforeSubmitIsIgnored() {
        loggedOut();
        loginIndex.set(24);
        doAnswer(call -> {
            loginIndex.set(2); // the login's own dismissal of the old dialog
            return null;
        }).when(mouse).click(anyInt(), anyInt());

        LoginStatus s = LoginManager.loginUntilReady(0, SHORT);

        assertNotEquals(LoginOutcome.DISCONNECTED, s.getOutcome());
        assertEquals(3, enterPresses.get());
    }

    @Test public void throttledSubmitIsRetriedNotCounted() {
        loggedOut();
        // a login just answered: the throttle refuses the next one for 1.5 s
        onEnter = () -> loginIndex.set(24);
        assertTrue(LoginManager.login("user", "", 301));
        assertFalse(LoginManager.isLoginAttemptActive());
        onEnter = () -> {};
        loginIndex.set(2);
        enterPresses.set(0);

        LoginStatus s = LoginManager.loginUntilReady(0, SHORT);

        assertEquals(LoginOutcome.TIMED_OUT, s.getOutcome());
        assertEquals(3, enterPresses.get());
    }

    @Test public void latchAppearingWhileWaitingReturnsIt() {
        loggedOut();
        onEnter = () -> LoginManager.onClientError(EXPIRED_401);

        LoginStatus s = LoginManager.loginUntilReady(0, SHORT);

        assertEquals(LoginOutcome.SESSION_EXPIRED, s.getOutcome());
    }

    @Test public void lockedOutRefusalReturnsLockedOut() {
        loggedOut();
        loginIndex.set(LoginLockout.LOGIN_INDEX_TOO_MANY_ATTEMPTS);

        LoginStatus s = LoginManager.loginUntilReady(0, SHORT);

        assertEquals(LoginOutcome.LOCKED_OUT, s.getOutcome());
        assertEquals(0, enterPresses.get());
    }

    @Test public void aSwitchLandingAfterTheFirstLoggedInReadIsAccepted() {
        loggedOut();
        when(configManager.getRSProfileKey()).thenReturn("rs1");
        when(other.getDefaultForRsProfiles()).thenReturn(List.of("rs1"));
        onEnter = () -> {
            if (enterPresses.get() == 3) {
                loggedIn(); // the profile has not switched yet
            }
        };
        AtomicInteger readsLoggedIn = new AtomicInteger();
        beforeRead = n -> {
            if (gameState.get() == GameState.LOGGED_IN && readsLoggedIn.incrementAndGet() == 3) {
                active.set(other); // the executor's switchProfile lands later
            }
        };

        LoginStatus s = LoginManager.loginUntilReady(0, Duration.ofSeconds(10));

        assertEquals(LoginOutcome.READY, s.getOutcome());
    }

    @Test public void aLateSwitchToAProfileNotDefaultForTheAccountIsProfileChanged() {
        loggedOut();
        when(configManager.getRSProfileKey()).thenReturn("rs1");
        when(other.getDefaultForRsProfiles()).thenReturn(List.of("rs2"));
        onEnter = () -> {
            if (enterPresses.get() == 3) {
                loggedIn();
            }
        };
        AtomicInteger readsLoggedIn = new AtomicInteger();
        beforeRead = n -> {
            if (gameState.get() == GameState.LOGGED_IN && readsLoggedIn.incrementAndGet() == 3) {
                active.set(other);
            }
        };

        LoginStatus s = LoginManager.loginUntilReady(0, Duration.ofSeconds(10));

        assertEquals(LoginManager.PROFILE_CHANGED, s.getMessage());
    }

    @Test public void failedWaitReleasesTheAutoLoginHold() {
        loggedOut();
        paused.set(true);

        LoginStatus s = LoginManager.loginUntilReady(0, SHORT);

        assertEquals(LoginOutcome.PAUSED, s.getOutcome());
        assertTrue(s.getMessage().startsWith("Login not started:"));
        List<AutoLoginSuppressionRequest> posts = suppressionPosts();
        assertTrue(posts.get(posts.size() - 1).isRelease());
    }

    @Test public void readyKeepsTheHold() {
        loggedOut();
        onEnter = () -> {
            if (enterPresses.get() == 3) {
                loggedIn();
            }
        };

        assertEquals(LoginOutcome.READY, LoginManager.loginUntilReady(0, Duration.ofSeconds(10)).getOutcome());
        assertTrue(suppressionPosts().stream().noneMatch(AutoLoginSuppressionRequest::isRelease));
    }

    @Test public void backOnThePlainLoginScreenWithoutAnAnswerReturnsEarly() {
        loggedOut(); // Enter is pressed, the game never answers; the turn goes stale after 20 s on the login screen

        LoginStatus s = LoginManager.loginUntilReady(0, Duration.ofSeconds(120));

        assertEquals(LoginOutcome.TIMED_OUT, s.getOutcome());
        assertTrue("elapsed " + s.getElapsedMs(), s.getElapsedMs() < 60_000);
        assertTrue(s.getMessage().contains("no answer"));
    }

    @Test public void nothingSubmittedByTheDeadlineIsPausedNotTimedOut() {
        loggedOut();
        onEnter = () -> loginIndex.set(24); // a login just answered: the throttle refuses the next one for 1.5 s
        assertTrue(LoginManager.login("user", "", 301));
        onEnter = () -> {};
        loginIndex.set(2);
        enterPresses.set(0);

        LoginStatus s = LoginManager.loginUntilReady(0, Duration.ofSeconds(1));

        assertEquals(LoginOutcome.PAUSED, s.getOutcome());
        assertEquals("Login not started", s.getMessage());
        assertEquals(0, enterPresses.get());
    }
}
