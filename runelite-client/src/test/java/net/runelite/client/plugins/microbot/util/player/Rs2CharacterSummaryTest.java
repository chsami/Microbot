package net.runelite.client.plugins.microbot.util.player;

import java.awt.Rectangle;
import java.util.Optional;
import java.util.concurrent.Callable;
import net.runelite.api.Client;
import net.runelite.api.widgets.Widget;
import net.runelite.client.plugins.microbot.util.Global;
import net.runelite.client.plugins.microbot.util.dialogues.Rs2Dialogue;
import net.runelite.client.plugins.microbot.util.menu.NewMenuEntry;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.microbot.Microbot;
import org.junit.Test;
import org.mockito.MockedStatic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

public class Rs2CharacterSummaryTest {

    @Test
    public void tierVarbitsAndTotalsArePinned() {
        int[][] expected = {
                // completed varbit, status varbit, task total
                {12885, 12863, 41}, {12886, 12864, 64}, {12887, 12865, 89},
                {12888, 12866, 166}, {12889, 12867, 173}, {12890, 12868, 122}};
        CombatAchievementTier[] tiers = CombatAchievementTier.values();
        assertEquals(6, tiers.length);
        int sum = 0;
        for (int i = 0; i < tiers.length; i++) {
            assertEquals(expected[i][0], tiers[i].completedVarbit());
            assertEquals(expected[i][1], tiers[i].statusVarbit());
            assertEquals(expected[i][2], tiers[i].taskTotal());
            sum += tiers[i].taskTotal();
        }
        assertEquals(655, sum);
    }

    @Test
    public void gettersReadTheirVars() {
        try (MockedStatic<Microbot> microbot = mockStatic(Microbot.class)) {
            microbot.when(() -> Microbot.getVarbitPlayerValue(VarPlayerID.QP)).thenReturn(123);
            microbot.when(() -> Microbot.getVarbitValue(VarbitID.QP_MAX)).thenReturn(300);
            microbot.when(() -> Microbot.getVarbitValue(VarbitID.QUESTS_COMPLETED_COUNT)).thenReturn(45);
            microbot.when(() -> Microbot.getVarbitValue(VarbitID.QUESTS_TOTAL_COUNT)).thenReturn(200);
            microbot.when(() -> Microbot.getVarbitValue(VarbitID.CA_POINTS)).thenReturn(777);
            microbot.when(() -> Microbot.getVarbitPlayerValue(VarPlayerID.COLLECTION_COUNT)).thenReturn(210);
            microbot.when(() -> Microbot.getVarbitPlayerValue(VarPlayerID.COLLECTION_COUNT_MAX)).thenReturn(1500);

            assertEquals(123, Rs2CharacterSummary.getQuestPoints());
            assertEquals(300, Rs2CharacterSummary.getMaxQuestPoints());
            assertEquals(45, Rs2CharacterSummary.getQuestsCompleted());
            assertEquals(200, Rs2CharacterSummary.getQuestTotal());
            assertEquals(777, Rs2CharacterSummary.getCombatAchievementPoints());
            assertEquals(210, Rs2CharacterSummary.getCollectionLogCount());
            assertEquals(1500, Rs2CharacterSummary.getCollectionLogTotal());
            assertEquals(655, Rs2CharacterSummary.getCombatTaskTotal());
        }
    }

    @Test
    public void combatTasksPerTierAndSum() {
        try (MockedStatic<Microbot> microbot = mockStatic(Microbot.class)) {
            int expectedSum = 0;
            int value = 3;
            for (CombatAchievementTier tier : CombatAchievementTier.values()) {
                int v = value;
                microbot.when(() -> Microbot.getVarbitValue(tier.completedVarbit())).thenReturn(v);
                assertEquals(v, Rs2CharacterSummary.getCombatTasksCompleted(tier));
                expectedSum += v;
                value += 7;
            }
            assertEquals(expectedSum, Rs2CharacterSummary.getCombatTasksCompleted());
        }
    }

    @Test
    public void rawCountAboveTotalPassesThrough() {
        try (MockedStatic<Microbot> microbot = mockStatic(Microbot.class)) {
            microbot.when(() -> Microbot.getVarbitValue(CombatAchievementTier.EASY.completedVarbit())).thenReturn(999);
            assertEquals(999, Rs2CharacterSummary.getCombatTasksCompleted(CombatAchievementTier.EASY));
        }
    }

    @Test
    public void tierUnlockedOnlyWhenStatusIsTwo() {
        try (MockedStatic<Microbot> microbot = mockStatic(Microbot.class)) {
            int status = CombatAchievementTier.HARD.statusVarbit();
            for (int value = 0; value <= 3; value++) {
                int v = value;
                microbot.when(() -> Microbot.getVarbitValue(status)).thenReturn(v);
                assertEquals(v == 2, Rs2CharacterSummary.isCombatTierUnlocked(CombatAchievementTier.HARD));
            }
            microbot.when(() -> Microbot.getVarbitValue(status)).thenReturn(2);
            assertFalse(Rs2CharacterSummary.isCombatTierUnlocked(CombatAchievementTier.EASY));
        }
    }

    @Test
    public void clientReadsGoThroughClientThread() throws Exception {
        Client client = mock(Client.class);
        ClientThread clientThread = mock(ClientThread.class);
        when(client.getTotalLevel()).thenReturn(1234);
        when(client.getOverallExperience()).thenReturn(5_000_000_000L);
        when(clientThread.runOnClientThreadOptional(any())).thenAnswer(
                i -> Optional.ofNullable(((Callable<?>) i.getArgument(0)).call()));
        try (MockedStatic<Microbot> microbot = mockStatic(Microbot.class)) {
            microbot.when(Microbot::getClient).thenReturn(client);
            microbot.when(Microbot::getClientThread).thenReturn(clientThread);
            assertEquals(1234, Rs2CharacterSummary.getTotalLevel());
            assertEquals(5_000_000_000L, Rs2CharacterSummary.getTotalExperience());
        }
    }

    @Test
    public void clientReadsReturnZeroWhenOptionalIsEmpty() {
        ClientThread clientThread = mock(ClientThread.class);
        when(clientThread.runOnClientThreadOptional(any())).thenReturn(Optional.empty());
        try (MockedStatic<Microbot> microbot = mockStatic(Microbot.class)) {
            microbot.when(Microbot::getClientThread).thenReturn(clientThread);
            assertEquals(0, Rs2CharacterSummary.getTotalLevel());
            assertEquals(0L, Rs2CharacterSummary.getTotalExperience());
        }
    }

    @Test
    public void thresholdVarbitsArePinned() {
        int[] expected = {4132, 10660, 10661, 14812, 14813, 14814};
        CombatAchievementTier[] tiers = CombatAchievementTier.values();
        for (int i = 0; i < tiers.length; i++) {
            assertEquals(expected[i], tiers[i].thresholdVarbit());
        }
        int[] lamps = {12869, 12870, 12871, 12872, 12873, 12874};
        for (int i = 0; i < tiers.length; i++) {
            assertEquals(lamps[i], tiers[i].lampClaimedVarbit());
        }
        try (MockedStatic<Microbot> microbot = mockStatic(Microbot.class)) {
            microbot.when(() -> Microbot.getVarbitValue(12869)).thenReturn(1);
            microbot.when(() -> Microbot.getVarbitValue(12870)).thenReturn(0);
            assertTrue(Rs2CharacterSummary.isCombatLampClaimed(CombatAchievementTier.EASY));
            assertFalse(Rs2CharacterSummary.isCombatLampClaimed(CombatAchievementTier.MEDIUM));
            microbot.when(() -> Microbot.getVarbitValue(14813)).thenReturn(1965);
            assertEquals(1965, Rs2CharacterSummary.getCombatTierPointsThreshold(CombatAchievementTier.MASTER));
        }
    }

    @Test
    public void finishedVersusUnlocked() {
        try (MockedStatic<Microbot> microbot = mockStatic(Microbot.class)) {
            CombatAchievementTier easy = CombatAchievementTier.EASY;
            microbot.when(() -> Microbot.getVarbitValue(easy.statusVarbit())).thenReturn(2);
            microbot.when(() -> Microbot.getVarbitValue(easy.completedVarbit())).thenReturn(32);
            assertTrue(Rs2CharacterSummary.isCombatTierUnlocked(easy));
            assertFalse(Rs2CharacterSummary.isCombatTierFinished(easy));
            microbot.when(() -> Microbot.getVarbitValue(easy.completedVarbit())).thenReturn(41);
            assertTrue(Rs2CharacterSummary.isCombatTierFinished(easy));
            microbot.when(() -> Microbot.getVarbitValue(easy.statusVarbit())).thenReturn(0);
            assertFalse(Rs2CharacterSummary.isCombatTierUnlocked(easy));
            assertTrue(Rs2CharacterSummary.isCombatTierFinished(easy));
        }
    }

    @Test
    public void collectionLogLoadedFollowsMax() {
        try (MockedStatic<Microbot> microbot = mockStatic(Microbot.class)) {
            microbot.when(() -> Microbot.getVarbitPlayerValue(VarPlayerID.COLLECTION_COUNT_MAX)).thenReturn(0);
            assertFalse(Rs2CharacterSummary.isCollectionLogLoaded());
            microbot.when(() -> Microbot.getVarbitPlayerValue(VarPlayerID.COLLECTION_COUNT_MAX)).thenReturn(1500);
            assertTrue(Rs2CharacterSummary.isCollectionLogLoaded());
        }
    }

    private static ClientThread passThrough() {
        ClientThread clientThread = mock(ClientThread.class);
        when(clientThread.runOnClientThreadOptional(any())).thenAnswer(
                i -> Optional.ofNullable(((Callable<?>) i.getArgument(0)).call()));
        return clientThread;
    }

    @Test
    public void timePlayedReadsVarcOnClientThreadAndZeroOnFailure() {
        Client client = mock(Client.class);
        when(client.getVarcIntValue(net.runelite.api.gameval.VarClientID.ACCOUNT_SUMMARY_PLAYTIME)).thenReturn(4321);
        ClientThread thread = passThrough();
        try (MockedStatic<Microbot> microbot = mockStatic(Microbot.class)) {
            microbot.when(Microbot::getClient).thenReturn(client);
            microbot.when(Microbot::getClientThread).thenReturn(thread);
            assertEquals(4321, Rs2CharacterSummary.getTimePlayedMinutes());
            assertTrue(Rs2CharacterSummary.isTimePlayedLoaded());
            when(client.getVarcIntValue(net.runelite.api.gameval.VarClientID.ACCOUNT_SUMMARY_PLAYTIME)).thenReturn(0);
            assertFalse(Rs2CharacterSummary.isTimePlayedLoaded());
            ClientThread failing = mock(ClientThread.class);
            when(failing.runOnClientThreadOptional(any())).thenReturn(Optional.empty());
            microbot.when(Microbot::getClientThread).thenReturn(failing);
            assertEquals(0, Rs2CharacterSummary.getTimePlayedMinutes());
        }
    }

    private static Widget summaryStone(Client client) {
        Widget stone = mock(Widget.class);
        when(client.getWidget(net.runelite.api.gameval.InterfaceID.Toplevel.STONE2)).thenReturn(stone);
        when(stone.getActions()).thenReturn(new String[]{"Character Summary"});
        when(stone.getId()).thenReturn(1);
        when(stone.getBounds()).thenReturn(new Rectangle(1, 1, 5, 5));
        return stone;
    }

    private void loadWith(int collectionMax, int minutes, boolean rowShown, int expectedClicks) {
        Client client = mock(Client.class);
        summaryStone(client);
        if (rowShown) {
            Widget row = mock(Widget.class);
            when(row.getText()).thenReturn("Time Played: Click to reveal.");
            Widget contents = mock(Widget.class);
            when(contents.getDynamicChildren()).thenReturn(new Widget[]{row});
            when(client.getWidget(net.runelite.api.gameval.InterfaceID.AccountSummarySidepanel.SUMMARY_CONTENTS))
                    .thenReturn(contents);
        }
        when(client.getVarcIntValue(net.runelite.api.gameval.VarClientID.ACCOUNT_SUMMARY_PLAYTIME)).thenReturn(minutes);
        ClientThread thread = passThrough();
        try (MockedStatic<Microbot> microbot = mockStatic(Microbot.class);
             MockedStatic<Global> global = mockStatic(Global.class)) {
            microbot.when(Microbot::getClient).thenReturn(client);
            microbot.when(Microbot::getClientThread).thenReturn(thread);
            microbot.when(() -> Microbot.getVarbitPlayerValue(VarPlayerID.COLLECTION_COUNT_MAX)).thenReturn(collectionMax);
            global.when(() -> Global.sleepUntil(any(java.util.function.BooleanSupplier.class), anyInt()))
                    .thenAnswer(i -> ((java.util.function.BooleanSupplier) i.getArgument(0)).getAsBoolean());
            boolean alreadyLoaded = collectionMax > 0 && minutes > 0;
            assertEquals(alreadyLoaded || (collectionMax > 0 && rowShown), Rs2CharacterSummary.loadCharacterSummary());
            microbot.verify(() -> Microbot.doInvoke(any(NewMenuEntry.class), any(Rectangle.class)),
                    times(expectedClicks));
        }
    }

    @Test
    public void loadCharacterSummaryDoesNotClickWhenBothLoaded() {
        loadWith(1500, 5, false, 0);
    }

    @Test
    public void loadCharacterSummaryClicksWhenCollectionLogLoadedButTimeIsZero() {
        loadWith(1500, 0, true, 1);
    }

    @Test
    public void loadCharacterSummaryDoesNotReportSuccessBeforeTheSummaryRowAppears() {
        // Collection log loaded earlier, time played still 0, and the click has not produced the row yet.
        loadWith(1500, 0, false, 1);
    }

    @Test
    public void loadCharacterSummaryPicksTheOpByNameInEveryLayout() {
        Object[][] layouts = {
                {net.runelite.api.gameval.InterfaceID.ToplevelOsrsStretch.STONE2, 61,
                        new String[]{"Achievement Diaries", "Character Summary", "Quest List"}, 2},
                {net.runelite.api.gameval.InterfaceID.ToplevelPreEoc.STONE2, 54,
                        new String[]{"Quest List", "Character Summary", "Achievement Diaries", "Adventure Paths"}, 2},
                {net.runelite.api.gameval.InterfaceID.ToplevelPreEoc.STONE2, 54,
                        new String[]{"Adventure Paths", "Quest List", "Achievement Diaries", "Character Summary"}, 4},
                // Fixed layout (548:66): the only stone present.
                {net.runelite.api.gameval.InterfaceID.Toplevel.STONE2, 66,
                        new String[]{"Character Summary", "Quest List", "Achievement Diaries"}, 1}};
        for (Object[] layout : layouts) {
            Client client = mock(Client.class);
            Widget stone = mock(Widget.class);
            when(client.getVarcIntValue(net.runelite.api.gameval.VarClientID.ACCOUNT_SUMMARY_PLAYTIME)).thenReturn(0);
            when(client.getWidget((int) layout[0])).thenReturn(stone);
            when(stone.getActions()).thenReturn((String[]) layout[2]);
            when(stone.getId()).thenReturn((int) layout[0]);
            when(stone.getBounds()).thenReturn(new Rectangle(1, 1, 5, 5));
            ClientThread thread = passThrough();
            try (MockedStatic<Microbot> microbot = mockStatic(Microbot.class);
                 MockedStatic<Global> global = mockStatic(Global.class)) {
                microbot.when(Microbot::getClient).thenReturn(client);
                microbot.when(Microbot::getClientThread).thenReturn(thread);
                microbot.when(() -> Microbot.getVarbitPlayerValue(VarPlayerID.COLLECTION_COUNT_MAX)).thenReturn(0);
                global.when(() -> Global.sleepUntil(any(java.util.function.BooleanSupplier.class), anyInt()))
                        .thenAnswer(i -> ((java.util.function.BooleanSupplier) i.getArgument(0)).getAsBoolean());
                // Not loaded: clicks once and reports not loaded.
                assertFalse(Rs2CharacterSummary.loadCharacterSummary());
                org.mockito.ArgumentCaptor<NewMenuEntry> entry = org.mockito.ArgumentCaptor.forClass(NewMenuEntry.class);
                microbot.verify(() -> Microbot.doInvoke(entry.capture(), any(Rectangle.class)), times(1));
                assertEquals((int) layout[3], entry.getValue().getIdentifier());
                assertEquals("Character Summary", entry.getValue().getOption());
                assertEquals((int) layout[0], entry.getValue().getParam1());
                microbot.when(() -> Microbot.getVarbitPlayerValue(VarPlayerID.COLLECTION_COUNT_MAX)).thenReturn(1500);
                when(client.getVarcIntValue(net.runelite.api.gameval.VarClientID.ACCOUNT_SUMMARY_PLAYTIME)).thenReturn(7);
                assertTrue(Rs2CharacterSummary.loadCharacterSummary());
                microbot.verify(() -> Microbot.doInvoke(any(NewMenuEntry.class), any(Rectangle.class)), times(1));
            }
        }
    }

    @Test
    public void loadCharacterSummaryClicksOnceAndReturnsTheWait() {
        Client client = mock(Client.class);
        ClientThread clientThread = mock(ClientThread.class);
        Widget stone = mock(Widget.class);
        when(client.isResized()).thenReturn(true);
        when(client.getWidget(net.runelite.api.gameval.InterfaceID.ToplevelOsrsStretch.STONE2)).thenReturn(stone);
        when(stone.getActions()).thenReturn(new String[]{null, "Quest List", "Character Summary"});
        when(stone.getId()).thenReturn(1);
        when(stone.getBounds()).thenReturn(new Rectangle(10, 10, 30, 30));
        when(clientThread.runOnClientThreadOptional(any())).thenAnswer(
                i -> Optional.ofNullable(((Callable<?>) i.getArgument(0)).call()));
        for (boolean waitResult : new boolean[]{true, false}) {
            try (MockedStatic<Microbot> microbot = mockStatic(Microbot.class);
                 MockedStatic<Global> global = mockStatic(Global.class)) {
                microbot.when(Microbot::getClient).thenReturn(client);
                microbot.when(Microbot::getClientThread).thenReturn(clientThread);
                microbot.when(() -> Microbot.getVarbitPlayerValue(VarPlayerID.COLLECTION_COUNT_MAX)).thenReturn(0);
                global.when(() -> Global.sleepUntil(any(java.util.function.BooleanSupplier.class), anyInt()))
                        .thenReturn(waitResult);
                assertEquals(waitResult, Rs2CharacterSummary.loadCharacterSummary());
                microbot.verify(() -> Microbot.doInvoke(any(NewMenuEntry.class), any(Rectangle.class)), times(1));
            }
        }
    }

    @Test
    public void loadCharacterSummaryFailsWithoutTheMenuAction() {
        Client client = mock(Client.class);
        ClientThread clientThread = mock(ClientThread.class);
        Widget stone = mock(Widget.class);
        when(client.isResized()).thenReturn(true);
        when(client.getWidget(net.runelite.api.gameval.InterfaceID.ToplevelOsrsStretch.STONE2)).thenReturn(stone);
        when(stone.getActions()).thenReturn(new String[]{"Quest List"});
        when(clientThread.runOnClientThreadOptional(any())).thenAnswer(
                i -> Optional.ofNullable(((Callable<?>) i.getArgument(0)).call()));
        try (MockedStatic<Microbot> microbot = mockStatic(Microbot.class)) {
            microbot.when(Microbot::getClient).thenReturn(client);
            microbot.when(Microbot::getClientThread).thenReturn(clientThread);
            assertFalse(Rs2CharacterSummary.loadCharacterSummary());
            microbot.verify(() -> Microbot.doInvoke(any(NewMenuEntry.class), any(Rectangle.class)), never());
        }
    }

    /** Fake Character Summary: row text flips to revealed when the Reveal op is invoked (or the dialogue answered). */
    private static final class RevealFixture {
        final java.util.concurrent.atomic.AtomicBoolean revealed = new java.util.concurrent.atomic.AtomicBoolean();
        final java.util.concurrent.atomic.AtomicBoolean prompt = new java.util.concurrent.atomic.AtomicBoolean();
        final Client client = mock(Client.class);

        RevealFixture(boolean startRevealed, boolean promptEnabled) {
            revealed.set(startRevealed);
            Widget row = mock(Widget.class);
            when(row.getText()).thenAnswer(i -> revealed.get() ? "Time Played: 3 days, 4 hours" : "Time Played: Click to reveal.");
            Widget contents = mock(Widget.class);
            when(contents.getDynamicChildren()).thenReturn(new Widget[]{row});
            Widget clickable = mock(Widget.class);
            when(clickable.getActions()).thenReturn(new String[]{null, null, "Reveal"});
            when(clickable.getId()).thenReturn(net.runelite.api.gameval.InterfaceID.AccountSummarySidepanel.SUMMARY_CLICK_LAYER);
            when(clickable.getIndex()).thenReturn(7);
            when(clickable.getBounds()).thenReturn(new Rectangle(2, 2, 9, 9));
            Widget layer = mock(Widget.class);
            when(layer.getDynamicChildren()).thenReturn(new Widget[]{clickable});
            when(client.getWidget(net.runelite.api.gameval.InterfaceID.AccountSummarySidepanel.SUMMARY_CONTENTS)).thenReturn(contents);
            when(client.getWidget(net.runelite.api.gameval.InterfaceID.AccountSummarySidepanel.SUMMARY_CLICK_LAYER)).thenReturn(layer);
            summaryStone(client);
            this.promptEnabled = promptEnabled;
        }

        final boolean promptEnabled;
    }

    private void runReveal(boolean startRevealed, boolean promptEnabled, boolean expectClick, boolean expectOption) {
        runReveal(startRevealed, promptEnabled, expectClick, expectOption, true);
    }

    private void runReveal(boolean startRevealed, boolean promptEnabled, boolean expectClick, boolean expectOption,
                           boolean dontAskAgain) {
        RevealFixture fx = new RevealFixture(startRevealed, promptEnabled);
        ClientThread thread = passThrough();
        try (MockedStatic<Microbot> microbot = mockStatic(Microbot.class);
             MockedStatic<Global> global = mockStatic(Global.class);
             MockedStatic<Rs2Dialogue> dialogue = mockStatic(Rs2Dialogue.class)) {
            microbot.when(Microbot::getClient).thenReturn(fx.client);
            microbot.when(Microbot::getClientThread).thenReturn(thread);
            microbot.when(() -> Microbot.getVarbitValue(net.runelite.api.gameval.VarbitID.ACCOUNT_SUMMARY_DISPLAY_PLAYTIME))
                    .thenAnswer(i -> fx.revealed.get() ? 1 : 0);
            microbot.when(() -> Microbot.doInvoke(any(NewMenuEntry.class), any(Rectangle.class))).thenAnswer(i -> {
                if (fx.promptEnabled) {
                    fx.prompt.set(true);
                } else {
                    fx.revealed.set(true);
                }
                return null;
            });
            dialogue.when(() -> Rs2Dialogue.hasQuestion(anyString())).thenAnswer(i -> fx.prompt.get());
            dialogue.when(() -> Rs2Dialogue.clickOption(anyString(), org.mockito.ArgumentMatchers.anyBoolean()))
                    .thenAnswer(i -> {
                        assertEquals(dontAskAgain ? "Yes and don't ask me again" : "Yes", i.getArgument(0));
                        // Plain "Yes" must be an exact match, or the longer "don't ask again" option could be clicked.
                        assertEquals(!dontAskAgain, i.getArgument(1));
                        fx.prompt.set(false);
                        fx.revealed.set(true);
                        return true;
                    });
            global.when(() -> Global.sleepUntil(any(java.util.function.BooleanSupplier.class), anyInt()))
                    .thenAnswer(i -> ((java.util.function.BooleanSupplier) i.getArgument(0)).getAsBoolean());

            assertTrue(dontAskAgain ? Rs2CharacterSummary.revealTimePlayed() : Rs2CharacterSummary.revealTimePlayed(false));

            org.mockito.ArgumentCaptor<NewMenuEntry> entry = org.mockito.ArgumentCaptor.forClass(NewMenuEntry.class);
            microbot.verify(() -> Microbot.doInvoke(entry.capture(), any(Rectangle.class)),
                    expectClick ? times(2) : never());
            if (expectClick) {
                // The summary view is switched to first, then the row's Reveal op is invoked.
                assertEquals("Character Summary", entry.getAllValues().get(0).getOption());
                assertEquals("Reveal", entry.getAllValues().get(1).getOption());
                assertEquals(3, entry.getAllValues().get(1).getIdentifier());
                assertEquals(7, entry.getAllValues().get(1).getParam0());
            }
            dialogue.verify(() -> Rs2Dialogue.clickOption(anyString(), org.mockito.ArgumentMatchers.anyBoolean()),
                    expectOption ? times(1) : never());
        }
    }

    @Test
    public void timePlayedRevealedFollowsVarbit() {
        try (MockedStatic<Microbot> microbot = mockStatic(Microbot.class)) {
            microbot.when(() -> Microbot.getVarbitValue(12933)).thenReturn(0);
            assertFalse(Rs2CharacterSummary.isTimePlayedRevealed());
            microbot.when(() -> Microbot.getVarbitValue(12933)).thenReturn(1);
            assertTrue(Rs2CharacterSummary.isTimePlayedRevealed());
        }
    }

    @Test
    public void revealTimePlayedDoesNothingWhenAlreadyShown() {
        runReveal(true, true, false, false);
    }

    @Test
    public void revealTimePlayedClicksRevealAndAnswersThePromptByText() {
        runReveal(false, true, true, true);
    }

    @Test
    public void revealTimePlayedFalseAnswersPlainYes() {
        runReveal(false, true, true, true, false);
    }

    @Test
    public void revealTimePlayedWithoutPromptReturnsOnceRowUpdates() {
        runReveal(false, false, true, false);
    }
}
