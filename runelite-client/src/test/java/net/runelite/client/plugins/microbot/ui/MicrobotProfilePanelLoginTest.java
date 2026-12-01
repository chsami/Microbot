package net.runelite.client.plugins.microbot.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import net.runelite.client.plugins.microbot.Microbot;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class MicrobotProfilePanelLoginTest {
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

        MicrobotProfilePanel.loginWhenInputFree(scheduler, () -> checks.incrementAndGet() < 3, this::loginNotRefusedForInput,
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
            MicrobotProfilePanel.loginWhenInputFree(scheduler, () -> true, this::loginNotRefusedForInput, System.currentTimeMillis() - 1);

            assertEquals(0, logins.get());
            assertTrue(scheduled.isEmpty());
            assertTrue(Microbot.status.startsWith("Login waits while scripts are paused"));
        } finally {
            Microbot.status = previousStatus;
        }
    }

    @Test public void loginRefusedForInputAfterTheCheckTriesAgain() {
        // the mouse comes back between the panel's check and LoginManager's
        MicrobotProfilePanel.loginWhenInputFree(scheduler, () -> false, () -> logins.incrementAndGet() < 2,
            System.currentTimeMillis() + 10_000);
        while (!scheduled.isEmpty()) {
            scheduled.remove(0).run();
        }

        assertEquals(2, logins.get());
        verify(scheduler, times(1)).schedule(any(Runnable.class), eq(200L), eq(TimeUnit.MILLISECONDS));
    }

    private boolean loginNotRefusedForInput() {
        logins.incrementAndGet();
        return false;
    }
}
