package net.runelite.client.plugins.microbot.util.player;

import net.runelite.api.gameval.VarbitID;

/**
 * Combat achievement tiers with the varbits that track them.
 * The per-tier task totals are hardcoded as of 2026-12: the game's var and cache ids expose completed counts per
 * tier but no tier totals. After Jagex adds tasks, {@link #taskTotal()} is too low until updated, so
 * {@code Rs2CharacterSummary.isCombatTierFinished} can be early (true while tasks are open).
 */
public enum CombatAchievementTier {
    EASY(VarbitID.CA_TOTAL_TASKS_COMPLETED_EASY, VarbitID.CA_TIER_STATUS_EASY, VarbitID.CA_THRESHOLD_EASY, VarbitID.CA_LAMP_CLAIMED_EASY, 41),
    MEDIUM(VarbitID.CA_TOTAL_TASKS_COMPLETED_MEDIUM, VarbitID.CA_TIER_STATUS_MEDIUM, VarbitID.CA_THRESHOLD_MEDIUM, VarbitID.CA_LAMP_CLAIMED_MEDIUM, 64),
    HARD(VarbitID.CA_TOTAL_TASKS_COMPLETED_HARD, VarbitID.CA_TIER_STATUS_HARD, VarbitID.CA_THRESHOLD_HARD, VarbitID.CA_LAMP_CLAIMED_HARD, 89),
    ELITE(VarbitID.CA_TOTAL_TASKS_COMPLETED_ELITE, VarbitID.CA_TIER_STATUS_ELITE, VarbitID.CA_THRESHOLD_ELITE, VarbitID.CA_LAMP_CLAIMED_ELITE, 166),
    MASTER(VarbitID.CA_TOTAL_TASKS_COMPLETED_MASTER, VarbitID.CA_TIER_STATUS_MASTER, VarbitID.CA_THRESHOLD_MASTER, VarbitID.CA_LAMP_CLAIMED_MASTER, 173),
    GRANDMASTER(VarbitID.CA_TOTAL_TASKS_COMPLETED_GRANDMASTER, VarbitID.CA_TIER_STATUS_GRANDMASTER, VarbitID.CA_THRESHOLD_GRANDMASTER, VarbitID.CA_LAMP_CLAIMED_GRANDMASTER, 122);

    private final int completedVarbit;
    private final int statusVarbit;
    private final int thresholdVarbit;
    private final int lampClaimedVarbit;
    private final int taskTotal;

    CombatAchievementTier(int completedVarbit, int statusVarbit, int thresholdVarbit, int lampClaimedVarbit, int taskTotal) {
        this.completedVarbit = completedVarbit;
        this.statusVarbit = statusVarbit;
        this.thresholdVarbit = thresholdVarbit;
        this.lampClaimedVarbit = lampClaimedVarbit;
        this.taskTotal = taskTotal;
    }

    /** Varbit that is 1 once this tier's reward lamp has been claimed. */
    public int lampClaimedVarbit() {
        return lampClaimedVarbit;
    }

    /** Varbit holding the combat-achievement points needed to unlock this tier's rewards. */
    public int thresholdVarbit() {
        return thresholdVarbit;
    }

    /** Varbit holding the number of completed tasks in this tier. */
    public int completedVarbit() {
        return completedVarbit;
    }

    /** Varbit holding the tier reward status; 2 means the tier's reward is unlocked by points (not every task done). */
    public int statusVarbit() {
        return statusVarbit;
    }

    /** Hardcoded task total as of 2026-12; too low after Jagex adds tasks. See the enum javadoc. */
    public int taskTotal() {
        return taskTotal;
    }
}
