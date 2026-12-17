package net.runelite.client.plugins.microbot.util.diary;

import net.runelite.client.plugins.microbot.Microbot;

public final class Rs2Diary {
    private Rs2Diary() {
    }

    /**
     * True when the tier's complete varbit (see {@link DiaryRegion#completeVarbit}) equals {@link DiaryRegion#completeValue}:
     * 1, except Karamja easy/medium/hard which use 0/1/2 (not started/in progress/complete), confirmed on a live account 2026-12-15.
     * Reads the varbit through the var cache. While logged out or hopping the value may be 0 or stale; check Microbot.isLoggedIn() if that matters.
     */
    public static boolean isComplete(DiaryRegion region, DiaryTier tier) {
        return Microbot.getVarbitValue(region.completeVarbit(tier)) == region.completeValue(tier);
    }

    /**
     * Highest completed tier of the region, or null if none. Gaps are skipped (easy and hard done gives HARD).
     * Reads the varbits through the var cache. While logged out or hopping the value may be 0 or stale; check Microbot.isLoggedIn() if that matters.
     */
    public static DiaryTier highestComplete(DiaryRegion region) {
        DiaryTier[] tiers = DiaryTier.values();
        for (int i = tiers.length - 1; i >= 0; i--) {
            if (isComplete(region, tiers[i])) {
                return tiers[i];
            }
        }
        return null;
    }

    /**
     * Tasks done in one tier, raw from the count varbit (may exceed the total; not clamped).
     * Confirmed against the in-game diary journal (2026-12-15).
     * Reads the count varbit through the var cache. While logged out or hopping the value may be 0 or stale; check Microbot.isLoggedIn() if that matters.
     */
    public static int getTasksCompleted(DiaryRegion region, DiaryTier tier) {
        return Microbot.getVarbitValue(region.taskCountVarbit(tier));
    }

    /** Task total of one tier. Task totals as of 2026-12; the game does not expose them. Update when Jagex adds tasks. */
    public static int getTaskTotal(DiaryRegion region, DiaryTier tier) {
        return region.taskTotal(tier);
    }

    /**
     * Tasks done across the region's four tiers.
     * Reads the count varbits through the var cache. While logged out or hopping the value may be 0 or stale; check Microbot.isLoggedIn() if that matters.
     */
    public static int getTasksCompleted(DiaryRegion region) {
        int sum = 0;
        for (DiaryTier tier : DiaryTier.values()) {
            sum += getTasksCompleted(region, tier);
        }
        return sum;
    }

    /** Task total of the region. Task totals as of 2026-12; the game does not expose them. Update when Jagex adds tasks. */
    public static int getTaskTotal(DiaryRegion region) {
        int sum = 0;
        for (DiaryTier tier : DiaryTier.values()) {
            sum += getTaskTotal(region, tier);
        }
        return sum;
    }

    /**
     * Tasks done across all regions.
     * Reads the count varbits through the var cache. While logged out or hopping the value may be 0 or stale; check Microbot.isLoggedIn() if that matters.
     */
    public static int getTotalTasksCompleted() {
        int sum = 0;
        for (DiaryRegion region : DiaryRegion.values()) {
            sum += getTasksCompleted(region);
        }
        return sum;
    }

    /** Task total of all regions (492). Task totals as of 2026-12; the game does not expose them. Update when Jagex adds tasks. */
    public static int getTotalTasks() {
        int sum = 0;
        for (DiaryRegion region : DiaryRegion.values()) {
            sum += getTaskTotal(region);
        }
        return sum;
    }

    /**
     * Reward flag the game keeps per tier (name: the region's *_REWARD varbit, see {@link DiaryRegion#rewardVarbit}). Separate from completion: on Karamja completion reads 2 while this reads 1.
     * On a live account (2026-12-15) it was 1 exactly for the tiers whose reward had been claimed.
     * Reads the varbit through the var cache. While logged out or hopping the value may be 0 or stale; check Microbot.isLoggedIn() if that matters.
     */
    public static boolean isRewardClaimed(DiaryRegion region, DiaryTier tier) {
        return Microbot.getVarbitValue(region.rewardVarbit(tier)) == 1;
    }

    /**
     * True when the region's started varbit (name: STARTED_<REGION>_DIARY, Karamja ATJUN_STARTED) is 1. On a live account (2026-12-15) all read 1 for an account that had started every diary.
     * Reads the varbit through the var cache. While logged out or hopping the value may be 0 or stale; check Microbot.isLoggedIn() if that matters.
     */
    public static boolean isStarted(DiaryRegion region) {
        return Microbot.getVarbitValue(region.startedVarbit()) == 1;
    }
}
