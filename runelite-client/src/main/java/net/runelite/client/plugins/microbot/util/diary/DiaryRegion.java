package net.runelite.client.plugins.microbot.util.diary;

import net.runelite.api.gameval.VarbitID;

/** Achievement diary regions with the varbit that holds each tier's completion flag (completion value is 1, except Karamja easy/medium/hard which use 2, see completeValue). */
public enum DiaryRegion {
    ARDOUGNE(VarbitID.ARDOUGNE_DIARY_EASY_COMPLETE, VarbitID.ARDOUGNE_DIARY_MEDIUM_COMPLETE, VarbitID.ARDOUGNE_DIARY_HARD_COMPLETE, VarbitID.ARDOUGNE_DIARY_ELITE_COMPLETE, new int[]{VarbitID.ARDOUGNE_EASY_COUNT, VarbitID.ARDOUGNE_MED_COUNT, VarbitID.ARDOUGNE_HARD_COUNT, VarbitID.ARDOUGNE_ELITE_COUNT}, new int[]{10, 12, 12, 8}, new int[]{VarbitID.ARDOUGNE_EASY_REWARD, VarbitID.ARDOUGNE_MEDIUM_REWARD, VarbitID.ARDOUGNE_HARD_REWARD, VarbitID.ARDOUGNE_ELITE_REWARD}, VarbitID.STARTED_ARDOUGNE_DIARY),
    DESERT(VarbitID.DESERT_DIARY_EASY_COMPLETE, VarbitID.DESERT_DIARY_MEDIUM_COMPLETE, VarbitID.DESERT_DIARY_HARD_COMPLETE, VarbitID.DESERT_DIARY_ELITE_COMPLETE, new int[]{VarbitID.DESERT_EASY_COUNT, VarbitID.DESERT_MED_COUNT, VarbitID.DESERT_HARD_COUNT, VarbitID.DESERT_ELITE_COUNT}, new int[]{11, 12, 10, 6}, new int[]{VarbitID.DESERT_EASY_REWARD, VarbitID.DESERT_MEDIUM_REWARD, VarbitID.DESERT_HARD_REWARD, VarbitID.DESERT_ELITE_REWARD}, VarbitID.STARTED_DESERT_DIARY),
    FALADOR(VarbitID.FALADOR_DIARY_EASY_COMPLETE, VarbitID.FALADOR_DIARY_MEDIUM_COMPLETE, VarbitID.FALADOR_DIARY_HARD_COMPLETE, VarbitID.FALADOR_DIARY_ELITE_COMPLETE, new int[]{VarbitID.FALADOR_EASY_COUNT, VarbitID.FALADOR_MED_COUNT, VarbitID.FALADOR_HARD_COUNT, VarbitID.FALADOR_ELITE_COUNT}, new int[]{11, 14, 11, 6}, new int[]{VarbitID.FALADOR_EASY_REWARD, VarbitID.FALADOR_MEDIUM_REWARD, VarbitID.FALADOR_HARD_REWARD, VarbitID.FALADOR_ELITE_REWARD}, VarbitID.STARTED_FALADOR_DIARY),
    FREMENNIK(VarbitID.FREMENNIK_DIARY_EASY_COMPLETE, VarbitID.FREMENNIK_DIARY_MEDIUM_COMPLETE, VarbitID.FREMENNIK_DIARY_HARD_COMPLETE, VarbitID.FREMENNIK_DIARY_ELITE_COMPLETE, new int[]{VarbitID.FREMENNIK_EASY_COUNT, VarbitID.FREMENNIK_MED_COUNT, VarbitID.FREMENNIK_HARD_COUNT, VarbitID.FREMENNIK_ELITE_COUNT}, new int[]{10, 9, 9, 6}, new int[]{VarbitID.FREMENNIK_EASY_REWARD, VarbitID.FREMENNIK_MEDIUM_REWARD, VarbitID.FREMENNIK_HARD_REWARD, VarbitID.FREMENNIK_ELITE_REWARD}, VarbitID.STARTED_FREMENNIK_DIARY),
    KANDARIN(VarbitID.KANDARIN_DIARY_EASY_COMPLETE, VarbitID.KANDARIN_DIARY_MEDIUM_COMPLETE, VarbitID.KANDARIN_DIARY_HARD_COMPLETE, VarbitID.KANDARIN_DIARY_ELITE_COMPLETE, new int[]{VarbitID.KANDARIN_EASY_COUNT, VarbitID.KANDARIN_MED_COUNT, VarbitID.KANDARIN_HARD_COUNT, VarbitID.KANDARIN_ELITE_COUNT}, new int[]{11, 14, 11, 7}, new int[]{VarbitID.KANDARIN_EASY_REWARD, VarbitID.KANDARIN_MEDIUM_REWARD, VarbitID.KANDARIN_HARD_REWARD, VarbitID.KANDARIN_ELITE_REWARD}, VarbitID.STARTED_KANDARIN_DIARY),
    // Karamja easy/medium/hard are the ATJUN_*_DONE varbits, not *_DIARY_*_COMPLETE.
    KARAMJA(VarbitID.ATJUN_EASY_DONE, VarbitID.ATJUN_MED_DONE, VarbitID.ATJUN_HARD_DONE, VarbitID.KARAMJA_DIARY_ELITE_COMPLETE, new int[]{VarbitID.KARAMJA_EASY_COUNT, VarbitID.KARAMJA_MED_COUNT, VarbitID.KARAMJA_HARD_COUNT, VarbitID.KARAMJA_ELITE_COUNT}, new int[]{10, 19, 10, 5}, new int[]{VarbitID.ATJUN_EASY_REWARD, VarbitID.ATJUN_MED_REWARD, VarbitID.ATJUN_HARD_REWARD, VarbitID.KARAMJA_ELITE_REWARD}, VarbitID.ATJUN_STARTED),
    KOUREND(VarbitID.KOUREND_DIARY_EASY_COMPLETE, VarbitID.KOUREND_DIARY_MEDIUM_COMPLETE, VarbitID.KOUREND_DIARY_HARD_COMPLETE, VarbitID.KOUREND_DIARY_ELITE_COMPLETE, new int[]{VarbitID.KOUREND_EASY_COUNT, VarbitID.KOUREND_MED_COUNT, VarbitID.KOUREND_HARD_COUNT, VarbitID.KOUREND_ELITE_COUNT}, new int[]{12, 13, 10, 8}, new int[]{VarbitID.KOUREND_EASY_REWARD, VarbitID.KOUREND_MEDIUM_REWARD, VarbitID.KOUREND_HARD_REWARD, VarbitID.KOUREND_ELITE_REWARD}, VarbitID.STARTED_KOUREND_DIARY),
    LUMBRIDGE(VarbitID.LUMBRIDGE_DIARY_EASY_COMPLETE, VarbitID.LUMBRIDGE_DIARY_MEDIUM_COMPLETE, VarbitID.LUMBRIDGE_DIARY_HARD_COMPLETE, VarbitID.LUMBRIDGE_DIARY_ELITE_COMPLETE, new int[]{VarbitID.LUMBRIDGE_EASY_COUNT, VarbitID.LUMBRIDGE_MED_COUNT, VarbitID.LUMBRIDGE_HARD_COUNT, VarbitID.LUMBRIDGE_ELITE_COUNT}, new int[]{12, 12, 11, 6}, new int[]{VarbitID.LUMBRIDGE_EASY_REWARD, VarbitID.LUMBRIDGE_MEDIUM_REWARD, VarbitID.LUMBRIDGE_HARD_REWARD, VarbitID.LUMBRIDGE_ELITE_REWARD}, VarbitID.STARTED_LUMBRIDGE_DIARY),
    MORYTANIA(VarbitID.MORYTANIA_DIARY_EASY_COMPLETE, VarbitID.MORYTANIA_DIARY_MEDIUM_COMPLETE, VarbitID.MORYTANIA_DIARY_HARD_COMPLETE, VarbitID.MORYTANIA_DIARY_ELITE_COMPLETE, new int[]{VarbitID.MORYTANIA_EASY_COUNT, VarbitID.MORYTANIA_MED_COUNT, VarbitID.MORYTANIA_HARD_COUNT, VarbitID.MORYTANIA_ELITE_COUNT}, new int[]{11, 11, 10, 6}, new int[]{VarbitID.MORYTANIA_EASY_REWARD, VarbitID.MORYTANIA_MEDIUM_REWARD, VarbitID.MORYTANIA_HARD_REWARD, VarbitID.MORYTANIA_ELITE_REWARD}, VarbitID.STARTED_MORYTANIA_DIARY),
    VARROCK(VarbitID.VARROCK_DIARY_EASY_COMPLETE, VarbitID.VARROCK_DIARY_MEDIUM_COMPLETE, VarbitID.VARROCK_DIARY_HARD_COMPLETE, VarbitID.VARROCK_DIARY_ELITE_COMPLETE, new int[]{VarbitID.VARROCK_EASY_COUNT, VarbitID.VARROCK_MED_COUNT, VarbitID.VARROCK_HARD_COUNT, VarbitID.VARROCK_ELITE_COUNT}, new int[]{14, 13, 10, 5}, new int[]{VarbitID.VARROCK_EASY_REWARD, VarbitID.VARROCK_MEDIUM_REWARD, VarbitID.VARROCK_HARD_REWARD, VarbitID.VARROCK_ELITE_REWARD}, VarbitID.STARTED_VARROCK_DIARY),
    WESTERN(VarbitID.WESTERN_DIARY_EASY_COMPLETE, VarbitID.WESTERN_DIARY_MEDIUM_COMPLETE, VarbitID.WESTERN_DIARY_HARD_COMPLETE, VarbitID.WESTERN_DIARY_ELITE_COMPLETE, new int[]{VarbitID.WESTERN_EASY_COUNT, VarbitID.WESTERN_MED_COUNT, VarbitID.WESTERN_HARD_COUNT, VarbitID.WESTERN_ELITE_COUNT}, new int[]{11, 13, 13, 7}, new int[]{VarbitID.WESTERN_EASY_REWARD, VarbitID.WESTERN_MEDIUM_REWARD, VarbitID.WESTERN_HARD_REWARD, VarbitID.WESTERN_ELITE_REWARD}, VarbitID.STARTED_WESTERN_DIARY),
    WILDERNESS(VarbitID.WILDERNESS_DIARY_EASY_COMPLETE, VarbitID.WILDERNESS_DIARY_MEDIUM_COMPLETE, VarbitID.WILDERNESS_DIARY_HARD_COMPLETE, VarbitID.WILDERNESS_DIARY_ELITE_COMPLETE, new int[]{VarbitID.WILDERNESS_EASY_COUNT, VarbitID.WILDERNESS_MED_COUNT, VarbitID.WILDERNESS_HARD_COUNT, VarbitID.WILDERNESS_ELITE_COUNT}, new int[]{12, 11, 10, 7}, new int[]{VarbitID.WILDERNESS_EASY_REWARD, VarbitID.WILDERNESS_MEDIUM_REWARD, VarbitID.WILDERNESS_HARD_REWARD, VarbitID.WILDERNESS_ELITE_REWARD}, VarbitID.STARTED_WILDERNESS_DIARY);

    private final int[] varbits;
    private final int[] countVarbits;
    private final int[] totals;
    private final int[] rewardVarbits;
    private final int startedVarbit;

    DiaryRegion(int easy, int medium, int hard, int elite, int[] countVarbits, int[] totals, int[] rewardVarbits, int startedVarbit) {
        this.varbits = new int[]{easy, medium, hard, elite};
        this.countVarbits = countVarbits;
        this.totals = totals;
        this.rewardVarbits = rewardVarbits;
        this.startedVarbit = startedVarbit;
    }

    /** Varbit holding how many of the tier's tasks are done (Karamja easy is {@code KARAMJA_EASY_COUNT}, not the 6288+ block). */
    public int taskCountVarbit(DiaryTier tier) {
        return countVarbits[tier.ordinal()];
    }

    /** Varbit holding the tier's reward-claimed flag (1 = claimed). */
    public int rewardVarbit(DiaryTier tier) {
        return rewardVarbits[tier.ordinal()];
    }

    /** Varbit that is 1 once the player has started the region's diary. */
    public int startedVarbit() {
        return startedVarbit;
    }

    /** Task totals as of 2026-12; the game does not expose them. Update when Jagex adds tasks. */
    public int taskTotal(DiaryTier tier) {
        return totals[tier.ordinal()];
    }

    public int completeVarbit(DiaryTier tier) {
        return varbits[tier.ordinal()];
    }

    /**
     * Varbit value that means the tier is complete. Karamja easy, medium and hard (ATJUN_*_DONE) are
     * 0 not started, 1 in progress, 2 complete (confirmed on a live account 2026-12-15); every other
     * tier, including Karamja elite, is 1 = complete.
     * Observed on a live account (2026-12-15): a finished, claimed tier read 2 and a tier with 4 of 10 tasks read 1; the state "all tasks done, reward not yet claimed" was not observed.
     */
    public int completeValue(DiaryTier tier) {
        return this == KARAMJA && tier != DiaryTier.ELITE ? 2 : 1;
    }
}
