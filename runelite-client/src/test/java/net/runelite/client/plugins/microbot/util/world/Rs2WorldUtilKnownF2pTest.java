package net.runelite.client.plugins.microbot.util.world;

import java.util.concurrent.TimeUnit;
import net.runelite.client.config.ConfigProfile;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class Rs2WorldUtilKnownF2pTest {
    private static final long NOW = 100L * TimeUnit.DAYS.toMillis(1);
    private static final long DAY = TimeUnit.DAYS.toMillis(1);

    private ConfigProfile profile(long savedAt, int days, boolean member) {
        ConfigProfile p = mock(ConfigProfile.class);
        when(p.getMemberExpireDaysTimeStemp()).thenReturn(savedAt);
        when(p.getMemberExpireDays()).thenReturn((long) days);
        when(p.isMember()).thenReturn(member);
        return p;
    }

    @Test public void neverRecordedIsNotKnownF2p() {
        assertFalse(Rs2WorldUtil.isKnownFreeToPlay(profile(0, 0, false), NOW));
        assertFalse(Rs2WorldUtil.isKnownFreeToPlay(null, NOW));
    }

    @Test public void recordedMemberIsNotKnownF2p() {
        assertFalse(Rs2WorldUtil.isKnownFreeToPlay(profile(NOW - DAY, 30, true), NOW));
    }

    @Test public void recordedF2pIsKnownF2p() {
        assertTrue(Rs2WorldUtil.isKnownFreeToPlay(profile(NOW - DAY, 0, false), NOW));
    }

    @Test public void memberWithZeroCreditDaysIsNotKnownF2p() {
        assertFalse(Rs2WorldUtil.isKnownFreeToPlay(profile(NOW - DAY, 0, true), NOW));
    }

    @Test public void memberWhoseSavedDaysCountedDownIsNotKnownF2p() {
        assertFalse(Rs2WorldUtil.isKnownFreeToPlay(profile(NOW - 10 * DAY, 5, true), NOW));
    }
}
