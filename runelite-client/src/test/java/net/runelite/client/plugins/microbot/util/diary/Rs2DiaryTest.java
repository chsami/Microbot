package net.runelite.client.plugins.microbot.util.diary;

import net.runelite.client.plugins.microbot.Microbot;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class Rs2DiaryTest {
    private MockedStatic<Microbot> microbot;

    @Before
    public void setUp() {
        microbot = Mockito.mockStatic(Microbot.class);
    }

    @After
    public void tearDown() {
        microbot.close();
    }

    private void varbit(int id, int value) {
        microbot.when(() -> Microbot.getVarbitValue(id)).thenReturn(value);
    }

    @Test
    public void everyRegionTierUsesTheCacheVarbitId() {
        // literal ids, independent of gameval; Karamja easy/medium/hard are the ATJUN_*_DONE varbits
        int[][] expected = new int[DiaryRegion.values().length][];
        expected[DiaryRegion.ARDOUGNE.ordinal()] = new int[]{4458, 4459, 4460, 4461};
        expected[DiaryRegion.FALADOR.ordinal()] = new int[]{4462, 4463, 4464, 4465};
        expected[DiaryRegion.WILDERNESS.ordinal()] = new int[]{4466, 4467, 4468, 4469};
        expected[DiaryRegion.WESTERN.ordinal()] = new int[]{4471, 4472, 4473, 4474};
        expected[DiaryRegion.KANDARIN.ordinal()] = new int[]{4475, 4476, 4477, 4478};
        expected[DiaryRegion.VARROCK.ordinal()] = new int[]{4479, 4480, 4481, 4482};
        expected[DiaryRegion.DESERT.ordinal()] = new int[]{4483, 4484, 4485, 4486};
        expected[DiaryRegion.MORYTANIA.ordinal()] = new int[]{4487, 4488, 4489, 4490};
        expected[DiaryRegion.FREMENNIK.ordinal()] = new int[]{4491, 4492, 4493, 4494};
        expected[DiaryRegion.LUMBRIDGE.ordinal()] = new int[]{4495, 4496, 4497, 4498};
        expected[DiaryRegion.KOUREND.ordinal()] = new int[]{7925, 7926, 7927, 7928};
        expected[DiaryRegion.KARAMJA.ordinal()] = new int[]{3578, 3599, 3611, 4566};
        int checked = 0;
        for (DiaryRegion region : DiaryRegion.values()) {
            for (DiaryTier tier : DiaryTier.values()) {
                assertEquals(region + " " + tier, expected[region.ordinal()][tier.ordinal()], region.completeVarbit(tier));
                checked++;
            }
        }
        assertEquals(48, checked);
    }

    @Test
    public void everyRegionTierUsesTheCountVarbitId() {
        int[][] expected = new int[DiaryRegion.values().length][];
        expected[DiaryRegion.KARAMJA.ordinal()] = new int[]{2423, 6288, 6289, 6290};
        expected[DiaryRegion.ARDOUGNE.ordinal()] = new int[]{6291, 6292, 6293, 6294};
        expected[DiaryRegion.DESERT.ordinal()] = new int[]{6295, 6296, 6297, 6298};
        expected[DiaryRegion.FALADOR.ordinal()] = new int[]{6299, 6300, 6301, 6302};
        expected[DiaryRegion.FREMENNIK.ordinal()] = new int[]{6303, 6304, 6305, 6306};
        expected[DiaryRegion.KANDARIN.ordinal()] = new int[]{6307, 6308, 6309, 6310};
        expected[DiaryRegion.LUMBRIDGE.ordinal()] = new int[]{6311, 6312, 6313, 6314};
        expected[DiaryRegion.MORYTANIA.ordinal()] = new int[]{6315, 6316, 6317, 6318};
        expected[DiaryRegion.VARROCK.ordinal()] = new int[]{6319, 6320, 6321, 6322};
        expected[DiaryRegion.WILDERNESS.ordinal()] = new int[]{6323, 6324, 6325, 6326};
        expected[DiaryRegion.WESTERN.ordinal()] = new int[]{6327, 6328, 6329, 6330};
        expected[DiaryRegion.KOUREND.ordinal()] = new int[]{7933, 7934, 7935, 7936};
        int checked = 0;
        for (DiaryRegion region : DiaryRegion.values()) {
            for (DiaryTier tier : DiaryTier.values()) {
                assertEquals(region + " " + tier, expected[region.ordinal()][tier.ordinal()], region.taskCountVarbit(tier));
                checked++;
            }
        }
        assertEquals(48, checked);
    }

    @Test
    public void taskTotalsMatchTheJournal() {
        // E/M/H/Elite per region as of 2026-12
        int[][] expected = new int[DiaryRegion.values().length][];
        expected[DiaryRegion.ARDOUGNE.ordinal()] = new int[]{10, 12, 12, 8};
        expected[DiaryRegion.DESERT.ordinal()] = new int[]{11, 12, 10, 6};
        expected[DiaryRegion.FALADOR.ordinal()] = new int[]{11, 14, 11, 6};
        expected[DiaryRegion.FREMENNIK.ordinal()] = new int[]{10, 9, 9, 6};
        expected[DiaryRegion.KANDARIN.ordinal()] = new int[]{11, 14, 11, 7};
        expected[DiaryRegion.KARAMJA.ordinal()] = new int[]{10, 19, 10, 5};
        expected[DiaryRegion.KOUREND.ordinal()] = new int[]{12, 13, 10, 8};
        expected[DiaryRegion.LUMBRIDGE.ordinal()] = new int[]{12, 12, 11, 6};
        expected[DiaryRegion.MORYTANIA.ordinal()] = new int[]{11, 11, 10, 6};
        expected[DiaryRegion.VARROCK.ordinal()] = new int[]{14, 13, 10, 5};
        expected[DiaryRegion.WESTERN.ordinal()] = new int[]{11, 13, 13, 7};
        expected[DiaryRegion.WILDERNESS.ordinal()] = new int[]{12, 11, 10, 7};
        for (DiaryRegion region : DiaryRegion.values()) {
            for (DiaryTier tier : DiaryTier.values()) {
                assertEquals(region + " " + tier, expected[region.ordinal()][tier.ordinal()], Rs2Diary.getTaskTotal(region, tier));
            }
        }
    }

    @Test
    public void regionTotalsAndGrandTotal() {
        assertEquals(42, Rs2Diary.getTaskTotal(DiaryRegion.ARDOUGNE));
        assertEquals(39, Rs2Diary.getTaskTotal(DiaryRegion.DESERT));
        assertEquals(42, Rs2Diary.getTaskTotal(DiaryRegion.FALADOR));
        assertEquals(34, Rs2Diary.getTaskTotal(DiaryRegion.FREMENNIK));
        assertEquals(43, Rs2Diary.getTaskTotal(DiaryRegion.KANDARIN));
        assertEquals(44, Rs2Diary.getTaskTotal(DiaryRegion.KARAMJA));
        assertEquals(43, Rs2Diary.getTaskTotal(DiaryRegion.KOUREND));
        assertEquals(41, Rs2Diary.getTaskTotal(DiaryRegion.LUMBRIDGE));
        assertEquals(38, Rs2Diary.getTaskTotal(DiaryRegion.MORYTANIA));
        assertEquals(42, Rs2Diary.getTaskTotal(DiaryRegion.VARROCK));
        assertEquals(44, Rs2Diary.getTaskTotal(DiaryRegion.WESTERN));
        assertEquals(40, Rs2Diary.getTaskTotal(DiaryRegion.WILDERNESS));
        assertEquals(492, Rs2Diary.getTotalTasks());
    }

    @Test
    public void completedCountsReadVarbitsAndSum() {
        // made-up values; raw counts pass through even above the total
        microbot.when(() -> Microbot.getVarbitValue(Mockito.anyInt())).thenReturn(0);
        varbit(DiaryRegion.FALADOR.taskCountVarbit(DiaryTier.EASY), 11);
        varbit(DiaryRegion.FALADOR.taskCountVarbit(DiaryTier.MEDIUM), 5);
        varbit(DiaryRegion.FALADOR.taskCountVarbit(DiaryTier.HARD), 0);
        varbit(DiaryRegion.FALADOR.taskCountVarbit(DiaryTier.ELITE), 99);
        varbit(DiaryRegion.KARAMJA.taskCountVarbit(DiaryTier.EASY), 3);
        varbit(DiaryRegion.KARAMJA.taskCountVarbit(DiaryTier.MEDIUM), 0);
        varbit(DiaryRegion.KARAMJA.taskCountVarbit(DiaryTier.HARD), 0);
        varbit(DiaryRegion.KARAMJA.taskCountVarbit(DiaryTier.ELITE), 0);
        assertEquals(5, Rs2Diary.getTasksCompleted(DiaryRegion.FALADOR, DiaryTier.MEDIUM));
        assertEquals(99, Rs2Diary.getTasksCompleted(DiaryRegion.FALADOR, DiaryTier.ELITE));
        assertEquals(115, Rs2Diary.getTasksCompleted(DiaryRegion.FALADOR));
        assertEquals(3, Rs2Diary.getTasksCompleted(DiaryRegion.KARAMJA));
        assertEquals(118, Rs2Diary.getTotalTasksCompleted());
    }

    @Test
    public void everyRegionTierUsesTheRewardVarbitId() {
        int[][] reward = new int[DiaryRegion.values().length][];
        reward[DiaryRegion.ARDOUGNE.ordinal()] = new int[]{4499, 4500, 4501, 4502};
        reward[DiaryRegion.FALADOR.ordinal()] = new int[]{4503, 4504, 4505, 4506};
        reward[DiaryRegion.WILDERNESS.ordinal()] = new int[]{4507, 4508, 4509, 4510};
        reward[DiaryRegion.WESTERN.ordinal()] = new int[]{4511, 4512, 4513, 4514};
        reward[DiaryRegion.KANDARIN.ordinal()] = new int[]{4515, 4516, 4517, 4518};
        reward[DiaryRegion.VARROCK.ordinal()] = new int[]{4519, 4520, 4521, 4522};
        reward[DiaryRegion.DESERT.ordinal()] = new int[]{4523, 4524, 4525, 4526};
        reward[DiaryRegion.MORYTANIA.ordinal()] = new int[]{4527, 4528, 4529, 4530};
        reward[DiaryRegion.FREMENNIK.ordinal()] = new int[]{4531, 4532, 4533, 4534};
        reward[DiaryRegion.LUMBRIDGE.ordinal()] = new int[]{4535, 4536, 4537, 4538};
        reward[DiaryRegion.KOUREND.ordinal()] = new int[]{7929, 7930, 7931, 7932};
        reward[DiaryRegion.KARAMJA.ordinal()] = new int[]{3577, 3598, 3610, 4567};
        int checked = 0;
        for (DiaryRegion region : DiaryRegion.values()) {
            for (DiaryTier tier : DiaryTier.values()) {
                assertEquals(region + " " + tier, reward[region.ordinal()][tier.ordinal()], region.rewardVarbit(tier));
                checked++;
            }
        }
        assertEquals(48, checked);
    }

    @Test
    public void everyRegionUsesTheStartedVarbitId() {
        int[] started = new int[DiaryRegion.values().length];
        started[DiaryRegion.ARDOUGNE.ordinal()] = 4448;
        started[DiaryRegion.FALADOR.ordinal()] = 4449;
        started[DiaryRegion.FREMENNIK.ordinal()] = 4450;
        started[DiaryRegion.KANDARIN.ordinal()] = 4451;
        started[DiaryRegion.DESERT.ordinal()] = 4452;
        started[DiaryRegion.LUMBRIDGE.ordinal()] = 4453;
        started[DiaryRegion.MORYTANIA.ordinal()] = 4454;
        started[DiaryRegion.VARROCK.ordinal()] = 4455;
        started[DiaryRegion.WESTERN.ordinal()] = 4456;
        started[DiaryRegion.WILDERNESS.ordinal()] = 4457;
        started[DiaryRegion.KOUREND.ordinal()] = 7924;
        started[DiaryRegion.KARAMJA.ordinal()] = 3576;
        for (DiaryRegion region : DiaryRegion.values()) {
            assertEquals(region.toString(), started[region.ordinal()], region.startedVarbit());
        }
        assertEquals(12, DiaryRegion.values().length);
    }

    @Test
    public void rewardClaimedAndStartedAreValueOne() {
        int r = DiaryRegion.KARAMJA.rewardVarbit(DiaryTier.EASY);
        varbit(r, 1);
        assertTrue(Rs2Diary.isRewardClaimed(DiaryRegion.KARAMJA, DiaryTier.EASY));
        varbit(r, 2);
        assertFalse(Rs2Diary.isRewardClaimed(DiaryRegion.KARAMJA, DiaryTier.EASY));
        varbit(r, 0);
        assertFalse(Rs2Diary.isRewardClaimed(DiaryRegion.KARAMJA, DiaryTier.EASY));
        int st = DiaryRegion.KOUREND.startedVarbit();
        varbit(st, 1);
        assertTrue(Rs2Diary.isStarted(DiaryRegion.KOUREND));
        varbit(st, 0);
        assertFalse(Rs2Diary.isStarted(DiaryRegion.KOUREND));
    }

    @Test
    public void completeIsValueOne() {
        int id = DiaryRegion.VARROCK.completeVarbit(DiaryTier.HARD);
        varbit(id, 1);
        assertTrue(Rs2Diary.isComplete(DiaryRegion.VARROCK, DiaryTier.HARD));
        varbit(id, 2);
        assertFalse(Rs2Diary.isComplete(DiaryRegion.VARROCK, DiaryTier.HARD));
        varbit(id, 0);
        assertFalse(Rs2Diary.isComplete(DiaryRegion.VARROCK, DiaryTier.HARD));
    }

    @Test
    public void notCompleteWhenVarbitsAreZero() {
        microbot.when(() -> Microbot.getVarbitValue(Mockito.anyInt())).thenReturn(0);
        assertFalse(Rs2Diary.isComplete(DiaryRegion.KARAMJA, DiaryTier.EASY));
    }

    @Test
    public void highestCompleteSkipsGaps() {
        varbit(DiaryRegion.FALADOR.completeVarbit(DiaryTier.EASY), 1);
        varbit(DiaryRegion.FALADOR.completeVarbit(DiaryTier.HARD), 1);
        assertEquals(DiaryTier.HARD, Rs2Diary.highestComplete(DiaryRegion.FALADOR));
    }

    @Test
    public void highestCompleteNullWhenNone() {
        microbot.when(() -> Microbot.getVarbitValue(Mockito.anyInt())).thenReturn(0);
        assertNull(Rs2Diary.highestComplete(DiaryRegion.LUMBRIDGE));
    }

    @Test
    public void karamjaEasyMediumHardNeedValueTwo() {
        int easy = DiaryRegion.KARAMJA.completeVarbit(DiaryTier.EASY);
        varbit(easy, 2);
        assertTrue(Rs2Diary.isComplete(DiaryRegion.KARAMJA, DiaryTier.EASY));
        varbit(easy, 1);
        assertFalse(Rs2Diary.isComplete(DiaryRegion.KARAMJA, DiaryTier.EASY));
    }

    @Test
    public void karamjaEliteIsValueOne() {
        varbit(DiaryRegion.KARAMJA.completeVarbit(DiaryTier.ELITE), 1);
        assertTrue(Rs2Diary.isComplete(DiaryRegion.KARAMJA, DiaryTier.ELITE));
    }

    @Test
    public void highestCompleteKaramjaMixedEncoding() {
        varbit(DiaryRegion.KARAMJA.completeVarbit(DiaryTier.EASY), 2);
        varbit(DiaryRegion.KARAMJA.completeVarbit(DiaryTier.MEDIUM), 2);
        varbit(DiaryRegion.KARAMJA.completeVarbit(DiaryTier.HARD), 1);
        assertEquals(DiaryTier.MEDIUM, Rs2Diary.highestComplete(DiaryRegion.KARAMJA));
    }
}
