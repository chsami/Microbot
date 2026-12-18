package net.runelite.client.plugins.microbot.util.player;

import java.awt.Rectangle;
import net.runelite.api.Client;
import net.runelite.api.MenuAction;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.VarClientID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.util.Global;
import net.runelite.client.plugins.microbot.util.dialogues.Rs2Dialogue;
import net.runelite.client.plugins.microbot.util.menu.NewMenuEntry;

/**
 * Data behind the Character Summary tab (quests, combat achievements, collection log, total level and
 * experience). The getters never open an interface. The collection log counts and time played read 0 until the
 * Character Summary has been opened this session; see {@link #loadCharacterSummary()}.
 * Achievement diary rows live in {@code util/diary/Rs2Diary}.
 */
public final class Rs2CharacterSummary {
    private static final int[] QUEST_STONES = {
            InterfaceID.ToplevelOsrsStretch.STONE2, // 161:61
            InterfaceID.ToplevelPreEoc.STONE2, // 164:54
            InterfaceID.Toplevel.STONE2,
            InterfaceID.ToplevelOsm.STONE2};

    private Rs2CharacterSummary() {
    }

    /**
     * Quest points. Reads {@code VarPlayerID.QP} through the var cache. While logged out or hopping the value
     * may be 0 or stale; check Microbot.isLoggedIn() if that matters.
     */
    public static int getQuestPoints() {
        return Microbot.getVarbitPlayerValue(VarPlayerID.QP);
    }

    /**
     * Maximum quest points. Reads {@code VarbitID.QP_MAX} through the var cache. While logged out or hopping the
     * value may be 0 or stale; check Microbot.isLoggedIn() if that matters.
     */
    public static int getMaxQuestPoints() {
        return Microbot.getVarbitValue(VarbitID.QP_MAX);
    }

    /**
     * Total quests. Reads {@code VarbitID.QUESTS_TOTAL_COUNT} through the var cache. While logged out or hopping the
     * value may be 0 or stale; check Microbot.isLoggedIn() if that matters.
     */
    public static int getQuestTotal() {
        return Microbot.getVarbitValue(VarbitID.QUESTS_TOTAL_COUNT);
    }

    /**
     * Quests completed. Reads {@code VarbitID.QUESTS_COMPLETED_COUNT} through the var cache. While logged out or
     * hopping the value may be 0 or stale; check Microbot.isLoggedIn() if that matters.
     */
    public static int getQuestsCompleted() {
        return Microbot.getVarbitValue(VarbitID.QUESTS_COMPLETED_COUNT);
    }

    /**
     * Combat tasks completed in one tier. Reads {@code CombatAchievementTier.completedVarbit()} through the var
     * cache. While logged out or hopping the value may be 0 or stale; check Microbot.isLoggedIn() if that matters.
     * The raw value is returned, even if it exceeds {@link CombatAchievementTier#taskTotal()}.
     */
    public static int getCombatTasksCompleted(CombatAchievementTier tier) {
        return Microbot.getVarbitValue(tier.completedVarbit());
    }

    /**
     * Combat tasks completed across all tiers. Reads the six {@code CA_TOTAL_TASKS_COMPLETED_*} tier varbits
     * through the var cache. While logged out or hopping the value may be 0 or stale; check Microbot.isLoggedIn()
     * if that matters.
     */
    public static int getCombatTasksCompleted() {
        int sum = 0;
        for (CombatAchievementTier tier : CombatAchievementTier.values()) {
            sum += getCombatTasksCompleted(tier);
        }
        return sum;
    }

    /** Total combat tasks: the sum of the hardcoded per-tier totals as of 2026-12 (see CombatAchievementTier); too low after Jagex adds tasks. */
    public static int getCombatTaskTotal() {
        int sum = 0;
        for (CombatAchievementTier tier : CombatAchievementTier.values()) {
            sum += tier.taskTotal();
        }
        return sum;
    }

    /**
     * Combat achievement points. Reads {@code VarbitID.CA_POINTS} through the var cache. While logged out or
     * hopping the value may be 0 or stale; check Microbot.isLoggedIn() if that matters.
     */
    public static int getCombatAchievementPoints() {
        return Microbot.getVarbitValue(VarbitID.CA_POINTS);
    }

    /**
     * True when CA_TIER_STATUS_&lt;TIER&gt; is 2: the tier is unlocked by combat-achievement points (not every task in
     * it done). Reads {@code CombatAchievementTier.statusVarbit()} through the var cache. While logged out or hopping the value may be 0 or stale; check Microbot.isLoggedIn()
     * if that matters.
     */
    public static boolean isCombatTierUnlocked(CombatAchievementTier tier) {
        return Microbot.getVarbitValue(tier.statusVarbit()) == 2;
    }

    /**
     * True when the tier's completed count has reached its task total. Unlike {@link #isCombatTierUnlocked}, which
     * only says the reward is unlocked by points, this means every task in the tier is done. Reads the tier's
     * completed varbit through the var cache. While logged out or hopping the value may be 0 or stale; check
     * Microbot.isLoggedIn() if that matters.
     */
    public static boolean isCombatTierFinished(CombatAchievementTier tier) {
        return getCombatTasksCompleted(tier) >= tier.taskTotal();
    }

    /**
     * True when the tier's reward lamp has been claimed (live-verified 2026-12-15: 1 only for the one unlocked
     * tier). Reads {@code CombatAchievementTier.lampClaimedVarbit()} (the {@code CA_LAMP_CLAIMED_<TIER>} varbits)
     * through the var cache. While logged out or hopping the value may be 0 or stale; check Microbot.isLoggedIn()
     * if that matters.
     */
    public static boolean isCombatLampClaimed(CombatAchievementTier tier) {
        return Microbot.getVarbitValue(tier.lampClaimedVarbit()) == 1;
    }

    /**
     * Combat-achievement points needed to unlock the tier (live-verified 2026-12-15: 41, 169, 436, 1100, 1965, 2697).
     * Reads {@code CombatAchievementTier.thresholdVarbit()} (the {@code CA_THRESHOLD_<TIER>} varbits) through the
     * var cache. While logged out or hopping the value may
     * be 0 or stale; check Microbot.isLoggedIn() if that matters.
     */
    public static int getCombatTierPointsThreshold(CombatAchievementTier tier) {
        return Microbot.getVarbitValue(tier.thresholdVarbit());
    }

    /**
     * Collection log entries obtained. Reads {@code VarPlayerID.COLLECTION_COUNT} through the var cache. While
     * logged out or hopping the value may be 0 or stale; check Microbot.isLoggedIn() if that matters.
     * The game sends these only after the Character Summary or Collection Log has been opened this session; until
     * then they read 0 (observed 2026-12-15).
     */
    public static int getCollectionLogCount() {
        return Microbot.getVarbitPlayerValue(VarPlayerID.COLLECTION_COUNT);
    }

    /**
     * Collection log entries available. Reads {@code VarPlayerID.COLLECTION_COUNT_MAX} through the var cache.
     * While logged out or hopping the value may be 0 or stale; check Microbot.isLoggedIn() if that matters.
     * The game sends these only after the Character Summary or Collection Log has been opened this session; until
     * then they read 0 (observed 2026-12-15).
     */
    public static int getCollectionLogTotal() {
        return Microbot.getVarbitPlayerValue(VarPlayerID.COLLECTION_COUNT_MAX);
    }

    /**
     * True once the game has sent the collection log counts. {@code COLLECTION_COUNT_MAX} is never 0 after that,
     * while both collection log varps read 0 until the Character Summary or Collection Log has been opened this
     * session. {@link #loadCharacterSummary()} loads them. Reads {@code VarPlayerID.COLLECTION_COUNT_MAX} through the
     * var cache.
     */
    public static boolean isCollectionLogLoaded() {
        return Microbot.getVarbitPlayerValue(VarPlayerID.COLLECTION_COUNT_MAX) > 0;
    }

    /**
     * Total time played in minutes. Reads {@code VarClientID.ACCOUNT_SUMMARY_PLAYTIME} on the client thread; returns
     * 0 if the read fails. Filled once the Character Summary has been opened this session, whether or not the player
     * chose to display time played (verified on a fresh account 2026-12-15). Getters and loadCharacterSummary() never
     * reveal it or answer that prompt; only revealTimePlayed() does.
     */
    public static int getTimePlayedMinutes() {
        return Microbot.getClientThread()
                .runOnClientThreadOptional(() -> Microbot.getClient()
                        .getVarcIntValue(VarClientID.ACCOUNT_SUMMARY_PLAYTIME))
                .orElse(0);
    }

    /**
     * True when {@link #getTimePlayedMinutes()} is above 0; a brand-new account can genuinely read 0, so use
     * {@link #isCollectionLogLoaded()} to know the summary has been sent. Filled once the Character Summary has been
     * opened this session, whether or not the player chose to display time played (verified on a fresh account
     * 2026-12-15). Getters and loadCharacterSummary() never reveal it or answer that prompt; only revealTimePlayed()
     * does.
     */
    public static boolean isTimePlayedLoaded() {
        return getTimePlayedMinutes() > 0;
    }

    /**
     * Makes the game send the Character Summary data (collection log counts, time played) by choosing "Character
     * Summary" on the quest tab stone (one click), then waits up to 3 seconds until the summary view (its Time Played
     * row) is shown and {@link #isCollectionLogLoaded()} is true, and returns whether that happened. Waiting for the
     * row, which only the click causes, also covers a collection log opened earlier and a 0-minute account. Returns true at once only if the collection log is loaded and time played
     * is above 0; opening the Collection Log first loads the counts but not time played, and a brand-new 0-minute
     * account just gets one extra harmless click. This never reveals time played or answers its prompt (see
     * revealTimePlayed()). Clicks the quest tab; call from a script thread, never the client thread. No getter calls
     * this for you.
     */
    public static boolean loadCharacterSummary() {
        if (isCollectionLogLoaded() && getTimePlayedMinutes() > 0) {
            return true;
        }
        if (!openSummaryView()) {
            return false;
        }
        return Global.sleepUntil(() -> isCollectionLogLoaded() && readTimePlayedRow() != null, 3000);
    }

    private static boolean openSummaryView() {
        // Everything touching Client/Widget runs inside one client-thread read.
        Object[] click = Microbot.getClientThread().runOnClientThreadOptional(() -> {
            Client client = Microbot.getClient();
            // The quest stone sits in a different top-level group per layout, with its actions in a different
            // order, so try each layout's stone and pick "Character Summary" by name.
            for (int stoneId : QUEST_STONES) {
                Widget stone = client.getWidget(stoneId);
                if (stone == null || stone.getActions() == null) {
                    continue;
                }
                String[] actions = stone.getActions();
                for (int i = 0; i < actions.length; i++) {
                    if ("Character Summary".equals(actions[i])) {
                        return new Object[]{stone.getId(), i + 1, stone.getBounds()};
                    }
                }
            }
            return null;
        }).orElse(null);
        if (click == null) {
            return false;
        }
        Microbot.doInvoke(new NewMenuEntry()
                .param0(-1)
                .param1((int) click[0])
                .opcode(MenuAction.CC_OP.getId())
                .identifier((int) click[1])
                .option("Character Summary")
                .itemId(-1)
                .target(""), (Rectangle) click[2]);
        return true;
    }

    private static final String REVEAL_PROMPT = "display your time played";
    private static final String REVEAL_OPTION_DONT_ASK = "Yes and don't ask me again";
    private static final String REVEAL_OPTION_YES = "Yes";

    /** Row state read from interface 712: the Time Played text and its clickable "Reveal" op, if shown. */
    private static final class TimePlayedRow {
        String text;
        int widgetId;
        int childIndex;
        int op;
        Rectangle bounds;
    }

    private static TimePlayedRow readTimePlayedRow() {
        return Microbot.getClientThread().runOnClientThreadOptional(() -> {
            Client client = Microbot.getClient();
            Widget contents = client.getWidget(InterfaceID.AccountSummarySidepanel.SUMMARY_CONTENTS);
            if (contents == null || contents.getDynamicChildren() == null) {
                return null;
            }
            TimePlayedRow row = null;
            for (Widget child : contents.getDynamicChildren()) {
                String text = child == null ? null : child.getText();
                if (text != null && text.contains("Time Played")) {
                    row = new TimePlayedRow();
                    row.text = text;
                    break;
                }
            }
            if (row == null) {
                return null;
            }
            Widget layer = client.getWidget(InterfaceID.AccountSummarySidepanel.SUMMARY_CLICK_LAYER);
            if (layer != null && layer.getDynamicChildren() != null) {
                for (Widget child : layer.getDynamicChildren()) {
                    String[] actions = child == null ? null : child.getActions();
                    if (actions == null) {
                        continue;
                    }
                    for (int i = 0; i < actions.length; i++) {
                        if ("Reveal".equals(actions[i])) {
                            row.widgetId = child.getId();
                            row.childIndex = child.getIndex();
                            row.op = i + 1;
                            row.bounds = child.getBounds();
                            return row;
                        }
                    }
                }
            }
            return row;
        }).orElse(null);
    }

    /**
     * True when the Character Summary is set to display time played. Reads
     * {@code VarbitID.ACCOUNT_SUMMARY_DISPLAY_PLAYTIME} through the var cache. While logged out or hopping the value
     * may be 0 or stale; check Microbot.isLoggedIn() if that matters.
     */
    public static boolean isTimePlayedRevealed() {
        return Microbot.getVarbitValue(VarbitID.ACCOUNT_SUMMARY_DISPLAY_PLAYTIME) == 1;
    }

    /**
     * Makes the Character Summary display time played. Not called by any getter or by
     * {@link #loadCharacterSummary()}. Returns true without clicking if {@link #isTimePlayedRevealed()}. Otherwise
     * always switches to the Character Summary view first, then invokes the row's "Reveal" op and, only if the
     * game asks "Are you sure you want to display your time played?", chooses "Yes and don't ask me again" by text.
     * This no-argument form permanently sets {@code VarbitID.ACCOUNT_SUMMARY_DISPLAY_PLAYTIME_REMIND_DISABLE} (the
     * "don't ask again" account preference); use {@link #revealTimePlayed(boolean)} with false to keep the prompt.
     * Waits up to 3 seconds for
     * {@code ACCOUNT_SUMMARY_DISPLAY_PLAYTIME} to become 1 and returns whether it did. Clicks the quest tab and the
     * row; call from a script thread, never the client thread.
     */
    public static boolean revealTimePlayed() {
        return revealTimePlayed(true);
    }

    /**
     * Same as {@link #revealTimePlayed()}, but when the game asks to confirm, chooses "Yes and don't ask me again"
     * if {@code dontAskAgain} is true (which permanently changes that account preference) and plain "Yes" if false.
     */
    public static boolean revealTimePlayed(boolean dontAskAgain) {
        if (isTimePlayedRevealed()) {
            return true;
        }
        // Always switch to the summary view first, so a row is never invoked while another view is shown.
        if (!openSummaryView() || !Global.sleepUntil(() -> readTimePlayedRow() != null, 3000)) {
            return false;
        }
        TimePlayedRow row = readTimePlayedRow();
        if (row == null) {
            return false;
        }
        if (row.op == 0) {
            return false;
        }
        Microbot.doInvoke(new NewMenuEntry()
                .param0(row.childIndex)
                .param1(row.widgetId)
                .opcode(MenuAction.CC_OP.getId())
                .identifier(row.op)
                .option("Reveal")
                .itemId(-1)
                .target(""), row.bounds);
        Global.sleepUntil(() -> isTimePlayedRevealed() || Rs2Dialogue.hasQuestion(REVEAL_PROMPT), 2000);
        if (!isTimePlayedRevealed() && Rs2Dialogue.hasQuestion(REVEAL_PROMPT)) {
            Rs2Dialogue.clickOption(dontAskAgain ? REVEAL_OPTION_DONT_ASK : REVEAL_OPTION_YES, !dontAskAgain);
        }
        return Global.sleepUntil(Rs2CharacterSummary::isTimePlayedRevealed, 3000);
    }

    /** Total level. Reads Client.getTotalLevel on the client thread; returns 0 if the read fails, e.g. while logged out. */
    public static int getTotalLevel() {
        return Microbot.getClientThread().runOnClientThreadOptional(() -> Microbot.getClient().getTotalLevel())
                .orElse(0);
    }

    /**
     * Total experience. Reads Client.getOverallExperience on the client thread; returns 0 if the read fails, e.g.
     * while logged out.
     */
    public static long getTotalExperience() {
        return Microbot.getClientThread().runOnClientThreadOptional(() -> Microbot.getClient().getOverallExperience())
                .orElse(0L);
    }
}
