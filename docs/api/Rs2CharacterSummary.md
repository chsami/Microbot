# Rs2CharacterSummary Class Documentation
## [Back](development.md)
## Overview
`Rs2CharacterSummary` exposes what the Character Summary tab shows (quests, combat achievements, collection log, total level and experience) as data. The getters never open an interface. Achievement diary rows are in `util/diary/Rs2Diary`. The collection log counts and time played read 0 until the Character Summary has been opened this session; see `loadCharacterSummary()`.

Var-backed getters read the var cache. While logged out or hopping the value may be 0 or stale; check `Microbot.isLoggedIn()` if that matters. Values are reported raw (a count is never clamped to its total).

## Methods

### Quests
- `int getQuestPoints()` - varp `QP`.
- `int getMaxQuestPoints()` - varbit `QP_MAX`.
- `int getQuestTotal()` - varbit `QUESTS_TOTAL_COUNT`.
- `int getQuestsCompleted()` - varbit `QUESTS_COMPLETED_COUNT`.

### Combat achievements
`CombatAchievementTier` is `EASY, MEDIUM, HARD, ELITE, MASTER, GRANDMASTER`, each with `completedVarbit()`, `statusVarbit()`, `thresholdVarbit()`, `lampClaimedVarbit()` and `taskTotal()`.
- `int getCombatTasksCompleted(CombatAchievementTier tier)` - tasks done in one tier (`CA_TOTAL_TASKS_COMPLETED_*`).
- `int getCombatTasksCompleted()` - sum over all tiers.
- `int getCombatTaskTotal()` - 655. Per-tier totals are hardcoded as of 2026-12 (the game exposes completed counts per tier, not totals), so after Jagex adds tasks `isCombatTierFinished` can be early.
- `int getCombatAchievementPoints()` - varbit `CA_POINTS`.
- `boolean isCombatTierFinished(CombatAchievementTier tier)` - completed count has reached `taskTotal()`; every task in the tier is done (unlike unlocked).
- `int getCombatTierPointsThreshold(CombatAchievementTier tier)` - points needed to unlock the tier, varbit `CA_THRESHOLD_<TIER>` (live-verified 2026-12-15: 41/169/436/1100/1965/2697).
- `boolean isCombatLampClaimed(CombatAchievementTier tier)` - varbit `CA_LAMP_CLAIMED_<TIER>` is 1 (live-verified 2026-12-15: 1 only for the one unlocked tier).
- `boolean isCombatTierUnlocked(CombatAchievementTier tier)` - `CA_TIER_STATUS_<TIER>` is 2: the tier is unlocked by combat-achievement points (not every task in it done).

### Collection log
- `int getCollectionLogCount()` - varp `COLLECTION_COUNT`.
- `int getCollectionLogTotal()` - varp `COLLECTION_COUNT_MAX`.

The game sends these only after the Character Summary or Collection Log has been opened this session; until then they read 0 (observed 2026-12-15).
- `boolean isCollectionLogLoaded()` - `COLLECTION_COUNT_MAX > 0`; the max is never 0 once the game has sent it.
- `int getTimePlayedMinutes()` - reads `VarClientID.ACCOUNT_SUMMARY_PLAYTIME` (minutes) on the client thread; 0 if the read fails. Filled once the Character Summary has been opened this session, whether or not the player chose to display time played (verified on a fresh account 2026-12-15). This API never reveals it or answers that prompt.
- `boolean isTimePlayedLoaded()` - `getTimePlayedMinutes() > 0`; a brand-new account can genuinely read 0, so use `isCollectionLogLoaded()` to know the summary has been sent.
- `boolean loadCharacterSummary()` - returns true if `isCollectionLogLoaded()` and time played is above 0 (opening the Collection Log first loads the counts but not time played); otherwise chooses "Character Summary" on the quest tab stone (one click; the stone is found in every top-level layout and the op is picked by name) and waits up to 3 s until the summary view (the Time Played row) is shown and `isCollectionLogLoaded()` is true. Waiting for the row, which only the click causes, also covers a collection log opened earlier and a brand-new 0-minute account (one extra harmless click). Clicks the quest tab; call from a script thread, never the client thread. No getter calls it for you.
- `boolean isTimePlayedRevealed()` - varbit `ACCOUNT_SUMMARY_DISPLAY_PLAYTIME` is 1.
- `boolean revealTimePlayed(boolean dontAskAgain)` - same as below, but picks "Yes and don't ask me again" when true (permanently sets the account's "don't ask again" preference) and plain "Yes" when false.
- `boolean revealTimePlayed()` - same as `revealTimePlayed(true)`: explicit, never called by a getter or `loadCharacterSummary()`. Returns true without clicking if already revealed; otherwise always switches to the Character Summary view first, then invokes the Time Played row's "Reveal" op and, only if asked "Are you sure you want to display your time played?", chooses "Yes and don't ask me again" by text (sets varbit `ACCOUNT_SUMMARY_DISPLAY_PLAYTIME_REMIND_DISABLE`, the "don't ask again" flag, so later reveals show without the prompt). Waits up to 3 s for `ACCOUNT_SUMMARY_DISPLAY_PLAYTIME` to become 1. Script thread only.

### Totals
- `int getTotalLevel()` - reads `Client.getTotalLevel()` on the client thread; returns 0 if the read fails.
- `long getTotalExperience()` - reads `Client.getOverallExperience()` on the client thread; returns 0 if the read fails.

## Usage Example
```java
int done = Rs2CharacterSummary.getCombatTasksCompleted();
boolean masterDone = Rs2CharacterSummary.isCombatTierFinished(CombatAchievementTier.MASTER);
```
