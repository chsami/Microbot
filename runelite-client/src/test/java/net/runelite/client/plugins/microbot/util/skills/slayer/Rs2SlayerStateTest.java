package net.runelite.client.plugins.microbot.util.skills.slayer;

import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.plugins.microbot.Microbot;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class Rs2SlayerStateTest {
    private MockedStatic<Microbot> microbot;

    @Before
    public void setUp() {
        // unstubbed reads return 0
        microbot = Mockito.mockStatic(Microbot.class);
    }

    @After
    public void tearDown() {
        microbot.close();
    }

    private void varbit(int id, int value) {
        microbot.when(() -> Microbot.getVarbitValue(id)).thenReturn(value);
    }

    private void varp(int id, int value) {
        microbot.when(() -> Microbot.getVarbitPlayerValue(id)).thenReturn(value);
    }

    @Test
    public void pointsAndMasterReadTheirVarbits() {
        varbit(VarbitID.SLAYER_POINTS, 1234);
        varbit(VarbitID.SLAYER_MASTER, 8);
        varp(VarPlayerID.SLAYER_COUNT_ORIGINAL, 120);

        assertEquals(1234, Rs2Slayer.getPoints());
        assertEquals(8, Rs2Slayer.getMasterId());
        assertEquals(120, Rs2Slayer.getOriginalTaskSize());
    }

    @Test
    public void streakKrystiliaUsesWildernessCounter() {
        varbit(VarbitID.SLAYER_MASTER, 7);
        varbit(VarbitID.SLAYER_WILDERNESS_TASKS_COMPLETED, 17);
        varbit(VarbitID.SLAYER_TASKS_COMPLETED, 99);

        assertEquals(17, Rs2Slayer.getTaskStreak());
    }

    @Test
    public void streakMortimerUsesVarp() {
        varbit(VarbitID.SLAYER_MASTER, 10);
        varp(VarPlayerID.SLAYER_MORTIMER_TASKS_COMPLETED, 23);
        varbit(VarbitID.SLAYER_TASKS_COMPLETED, 99);

        assertEquals(23, Rs2Slayer.getTaskStreak());
    }

    @Test
    public void streakDefaultsToTasksCompleted() {
        varbit(VarbitID.SLAYER_MASTER, 5);
        varbit(VarbitID.SLAYER_TASKS_COMPLETED, 41);

        assertEquals(41, Rs2Slayer.getTaskStreak());
    }

    @Test
    public void bossTaskFlags() {
        varp(VarPlayerID.SLAYER_TARGET, 98);
        varbit(VarbitID.SLAYER_TARGET_BOSSID, 5);
        assertTrue(Rs2Slayer.isBossTask());
        assertEquals(5, Rs2Slayer.getBossTaskId());

        varp(VarPlayerID.SLAYER_TARGET, 42);
        assertFalse(Rs2Slayer.isBossTask());
        assertEquals(0, Rs2Slayer.getBossTaskId());
    }

    @Test
    public void allZeroWhenVarsAreZero() {
        assertEquals(0, Rs2Slayer.getPoints());
        assertEquals(0, Rs2Slayer.getMasterId());
        assertEquals(0, Rs2Slayer.getTaskStreak());
        assertEquals(0, Rs2Slayer.getOriginalTaskSize());
        assertFalse(Rs2Slayer.isBossTask());
        assertEquals(0, Rs2Slayer.getBossTaskId());
    }
}
