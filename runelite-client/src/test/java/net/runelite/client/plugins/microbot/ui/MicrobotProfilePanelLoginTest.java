package net.runelite.client.plugins.microbot.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import net.runelite.client.account.SessionManager;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.ConfigProfile;
import net.runelite.client.config.ProfileManager;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.util.security.LoginManager;
import net.runelite.client.plugins.microbot.util.security.LoginManagerTestBase;
import org.junit.After;
import org.junit.Test;
import org.mockito.MockedStatic;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class MicrobotProfilePanelLoginTest extends LoginManagerTestBase {
    private final List<Runnable> scheduled = new ArrayList<>();
    private final AtomicInteger logins = new AtomicInteger();
    private final ScheduledExecutorService scheduler = mock(ScheduledExecutorService.class);

    {
        when(scheduler.schedule(any(Runnable.class), anyLong(), any(TimeUnit.class))).thenAnswer(call -> {
            scheduled.add(call.getArgument(0));
            return mock(ScheduledFuture.class);
        });
    }

    @Test public void loginWaitsWithoutBlockingUntilInputIsFree() {
        AtomicInteger checks = new AtomicInteger();

        MicrobotProfilePanel.loginWhenInputFree(scheduler, () -> false, () -> checks.incrementAndGet() < 3, this::loginNotRefusedForInput,
            System.currentTimeMillis() + 10_000);
        while (!scheduled.isEmpty()) {
            scheduled.remove(0).run();
        }

        assertEquals(1, logins.get());
        verify(scheduler, times(2)).schedule(any(Runnable.class), eq(200L), eq(TimeUnit.MILLISECONDS));
    }

    @Test public void inputStillHeldAtTheDeadlineGivesUpWithAStatus() {
        String previousStatus = Microbot.status;
        try {
            MicrobotProfilePanel.loginWhenInputFree(scheduler, () -> false, () -> true, this::loginNotRefusedForInput, System.currentTimeMillis() - 1);

            assertEquals(0, logins.get());
            assertTrue(scheduled.isEmpty());
            assertTrue(Microbot.status.startsWith("Login waits while scripts are paused"));
        } finally {
            Microbot.status = previousStatus;
        }
    }

    @Test public void loginRefusedForInputAfterTheCheckTriesAgain() {
        // the mouse comes back between the panel's check and LoginManager's
        MicrobotProfilePanel.loginWhenInputFree(scheduler, () -> false, () -> false, () -> logins.incrementAndGet() < 2,
            System.currentTimeMillis() + 10_000);
        while (!scheduled.isEmpty()) {
            scheduled.remove(0).run();
        }

        assertEquals(2, logins.get());
        verify(scheduler, times(1)).schedule(any(Runnable.class), eq(200L), eq(TimeUnit.MILLISECONDS));
    }

    @Test public void profileChangedDuringTheWaitStopsIt() {
        AtomicBoolean profileChanged = new AtomicBoolean();
        MicrobotProfilePanel.loginWhenInputFree(scheduler, profileChanged::get, () -> true, this::loginNotRefusedForInput,
            System.currentTimeMillis() + 10_000);
        profileChanged.set(true);
        while (!scheduled.isEmpty()) {
            scheduled.remove(0).run();
        }

        assertEquals(0, logins.get());
        verify(scheduler, times(1)).schedule(any(Runnable.class), eq(200L), eq(TimeUnit.MILLISECONDS));
    }

    @Test public void retryAfterTheDeadlineDoesNotLogIn() {
        String previousStatus = Microbot.status;
        try {
            MicrobotProfilePanel.loginWhenInputFree(scheduler, () -> false, () -> false, this::loginNotRefusedForInput,
                System.currentTimeMillis() - 1);

            assertEquals(0, logins.get());
            assertTrue(scheduled.isEmpty());
            assertTrue(Microbot.status.startsWith("Login not started: the mouse/keyboard or a recent login attempt held it for 10 s"));
        } finally {
            Microbot.status = previousStatus;
        }
    }

    @Test public void retryAfterAnInputRefusalLogsIn() {
        when(client.isClientThread()).thenReturn(true); // Global.sleep returns at once on the client thread
        AtomicBoolean firstLook = new AtomicBoolean(true);
        when(client.getLauncherDisplayName()).thenAnswer(call -> {
            if (firstLook.getAndSet(false)) {
                human.set(true); // the user takes the mouse once the turn is claimed
            }
            return null;
        });

        MicrobotProfilePanel.loginWhenInputFree(scheduler, () -> false, LoginManager::inputHeld,
            () -> !LoginManager.login("user", "", 301) && LoginManager.lastRefusal() == LoginManager.Refusal.INPUT_HELD,
            System.currentTimeMillis() + 10_000);
        assertEquals(LoginManager.Refusal.INPUT_HELD, LoginManager.lastRefusal());
        human.set(false);
        while (!scheduled.isEmpty()) {
            scheduled.remove(0).run(); // the next try, well inside the login throttle
        }

        assertNull(LoginManager.lastRefusal());
        assertEquals(3, enterPresses.get());
    }

    @After public void restoreClock() {
        MicrobotProfilePanel.clock = System::currentTimeMillis;
    }

    @Test public void loadKeepsTheProfileAndDeadlineOfTheClickWhileQueued() {
        AtomicLong now = new AtomicLong();
        MicrobotProfilePanel.clock = now::get;
        ConfigProfile clicked = profile(1);
        ConfigProfile other = profile(2);
        ConfigManager configManager = mock(ConfigManager.class);
        ProfileManager profileManager = mock(ProfileManager.class);
        ProfileManager.Lock lock = mock(ProfileManager.Lock.class);
        when(profileManager.lock()).thenReturn(lock);
        when(lock.findProfile(1L)).thenReturn(clicked);
        when(lock.getProfiles()).thenReturn(List.of(clicked));
        when(scheduler.submit(any(Runnable.class))).thenAnswer(call -> {
            scheduled.add(call.getArgument(0));
            return null;
        });
        MicrobotProfilePanel panel = new MicrobotProfilePanel(configManager, profileManager, mock(SessionManager.class), scheduler);
        String previousStatus = Microbot.status;
        try (MockedStatic<LoginManager> loginManager = mockStatic(LoginManager.class)) {
            loginManager.when(LoginManager::inputHeld).thenReturn(true);

            // another Load switches to a second profile before the shared executor runs this one
            panel.loadProfile(1, false);
            when(configManager.getProfile()).thenReturn(other);
            runScheduled();
            // this one runs only after its wait would have ended
            when(configManager.getProfile()).thenReturn(clicked);
            panel.loadProfile(1, true);
            now.addAndGet(11_000);
            runScheduled();

            loginManager.verify(LoginManager::login, never());
            loginManager.verify(() -> LoginManager.login(any(ConfigProfile.class), anyInt()), never());
            verify(scheduler, never()).schedule(any(Runnable.class), anyLong(), any(TimeUnit.class));
        } finally {
            Microbot.status = previousStatus;
        }
    }

    @Test public void loadLogsInOnlyTheProfileItWasPressedFor() {
        ConfigProfile clicked = profile(1);
        ConfigManager configManager = mock(ConfigManager.class);
        when(configManager.getProfile()).thenReturn(clicked);
        when(scheduler.submit(any(Runnable.class))).thenAnswer(call -> {
            scheduled.add(call.getArgument(0));
            return null;
        });
        MicrobotProfilePanel panel = new MicrobotProfilePanel(configManager, mock(ProfileManager.class), mock(SessionManager.class), scheduler);
        try (MockedStatic<LoginManager> loginManager = mockStatic(LoginManager.class)) {
            panel.loadProfile(1, true);
            runScheduled();

            // LoginManager refuses it if another profile became active after the panel's check
            loginManager.verify(() -> LoginManager.login(clicked, 0));
            loginManager.verify(LoginManager::login, never());
        }
    }

    @Test public void loadRetriesALoginRefusedAsThrottled() {
        ConfigProfile clicked = profile(1);
        ConfigManager configManager = mock(ConfigManager.class);
        when(configManager.getProfile()).thenReturn(clicked);
        when(scheduler.submit(any(Runnable.class))).thenAnswer(call -> {
            scheduled.add(call.getArgument(0));
            return null;
        });
        MicrobotProfilePanel panel = new MicrobotProfilePanel(configManager, mock(ProfileManager.class), mock(SessionManager.class), scheduler);
        try (MockedStatic<LoginManager> loginManager = mockStatic(LoginManager.class)) {
            loginManager.when(() -> LoginManager.login(clicked, 0)).thenReturn(false, true);
            loginManager.when(LoginManager::lastRefusal).thenReturn(LoginManager.Refusal.THROTTLED);

            panel.loadProfile(1, true);
            runScheduled();

            loginManager.verify(() -> LoginManager.login(clicked, 0), times(2));
        }
    }

    private void runScheduled() {
        while (!scheduled.isEmpty()) {
            scheduled.remove(0).run();
        }
    }

    private static ConfigProfile profile(long id) {
        ConfigProfile profile = mock(ConfigProfile.class);
        when(profile.getId()).thenReturn(id);
        return profile;
    }

    private boolean loginNotRefusedForInput() {
        logins.incrementAndGet();
        return false;
    }
}
