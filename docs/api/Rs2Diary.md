# Rs2Diary Class Documentation
## [Back](development.md)
## Overview
`Rs2Diary` reads achievement diary tier completion from the player-state var cache (`Microbot.getVarbitValue`), so it is safe to call from script threads. Package: `net.runelite.client.plugins.microbot.util.diary`, with the enums `DiaryRegion` and `DiaryTier`.

Reads the completion varbits through the var cache. While logged out or hopping the value may be 0 or stale; check `Microbot.isLoggedIn()` if that matters.

Completion uses the `*_COMPLETE` varbits, not the `*_REWARD` ("reward claimed") varbits. Karamja easy, medium and hard use `ATJUN_EASY_DONE`, `ATJUN_MED_DONE` and `ATJUN_HARD_DONE`; Karamja elite uses `KARAMJA_DIARY_ELITE_COMPLETE`.

## Methods

### `isComplete(DiaryRegion region, DiaryTier tier)`
- **Returns**: `boolean` - True when the tier's complete varbit equals `DiaryRegion.completeValue(tier)`: 1, except Karamja easy/medium/hard, which are 0 not started, 1 in progress, 2 complete (confirmed on a live account 2026-12-15).

### `highestComplete(DiaryRegion region)`
- **Returns**: `DiaryTier` - The highest completed tier of the region (gaps are skipped, so easy and hard done gives `HARD`), or `null` if none is complete.

### `getTasksCompleted(DiaryRegion region, DiaryTier tier)` / `getTasksCompleted(DiaryRegion region)` / `getTotalTasksCompleted()`
- **Returns**: `int` - Tasks done in one tier, in a region (four tiers summed), or everywhere. Raw from the count varbits (`DiaryRegion.taskCountVarbit`; Karamja easy is `KARAMJA_EASY_COUNT`, not the 6288+ block), not clamped to the total. Confirmed against the in-game diary journal (2026-12-15). Reads through the var cache; while logged out or hopping the value may be 0 or stale, so check `Microbot.isLoggedIn()` if that matters.

### `getTaskTotal(DiaryRegion region, DiaryTier tier)` / `getTaskTotal(DiaryRegion region)` / `getTotalTasks()`
- **Returns**: `int` - Task totals for a tier, a region or all regions (492). Task totals as of 2026-12; the game does not expose them. Update when Jagex adds tasks.

### `DiaryRegion.taskCountVarbit(DiaryTier tier)` / `DiaryRegion.taskTotal(DiaryTier tier)`
- **Returns**: `int` - The count varbit id, and the hard-coded task total, for that tier.

### `isRewardClaimed(DiaryRegion region, DiaryTier tier)`
- **Returns**: `boolean` - True when the tier's reward varbit (`DiaryRegion.rewardVarbit`, the `*_REWARD` ids; Karamja uses `ATJUN_EASY/MED/HARD_REWARD` and `KARAMJA_ELITE_REWARD`) is 1. Separate from completion: on Karamja completion reads 2 while this reads 1. On a live account (2026-12-15) it was 1 exactly for the tiers whose reward had been claimed. Var cache caveat: may be 0 or stale while logged out or hopping.

### `isStarted(DiaryRegion region)`
- **Returns**: `boolean` - True when `DiaryRegion.startedVarbit()` (`STARTED_<REGION>_DIARY`, Karamja `ATJUN_STARTED`) is 1. All read 1 on a live account that had started every diary (2026-12-15). Same var cache caveat.

### `DiaryRegion.completeValue(DiaryTier tier)`
- **Returns**: `int` - The varbit value that means complete: 2 for Karamja easy/medium/hard, 1 for everything else.

### `DiaryRegion.completeVarbit(DiaryTier tier)`
- **Returns**: `int` - The varbit id holding that tier's completion flag.

## Usage Example
```java
if (Rs2Diary.isComplete(DiaryRegion.FALADOR, DiaryTier.HARD)) {
    // Crafting Guild bank access
}
DiaryTier best = Rs2Diary.highestComplete(DiaryRegion.ARDOUGNE); // null if none
```
