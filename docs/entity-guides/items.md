# Items — Entity Guide

Gotchas when interacting with items in inventory, bank, ground, equipment, shops, or deposit box.

Covers utilities under:
- `runelite-client/src/main/java/net/runelite/client/plugins/microbot/util/inventory/`
- `runelite-client/src/main/java/net/runelite/client/plugins/microbot/util/bank/`
- `runelite-client/src/main/java/net/runelite/client/plugins/microbot/util/equipment/`
- `runelite-client/src/main/java/net/runelite/client/plugins/microbot/util/grounditem/`
- `runelite-client/src/main/java/net/runelite/client/plugins/microbot/util/shop/`
- `runelite-client/src/main/java/net/runelite/client/plugins/microbot/util/depositbox/`

---

## 1. Always verify the menu action exists on the actual item before interacting

When implementing any code that interacts with an item via a hardcoded action string (`"Eat"`, `"Drink"`, `"Release"`, `"Use"`, `"Wield"`, `"Wear"`, `"Equip"`, etc.), **do not assume the action is universally present** across every item in a category. Read the item's actual menu options from `Rs2ItemModel.getInventoryActions()` and pick the first matching one.

**Why this matters:** Items that produce the same effect can use different menu verbs, and grouping them under one helper that hardcodes a single action will silently fail for the odd one out.

Real bug (fixed in `Rs2Player.java:1384`): `Rs2Potion.getPrayerPotionsVariants()` listed three items that all restore prayer:

| Item | Menu action |
|---|---|
| `Moonlight potion` | `Drink` |
| `Moonlight moth mix` | `Drink` |
| `Moonlight moth` (the bug itself) | `Release` |

`Rs2Player.usePotion(String...)` looked up the item by name and then unconditionally called `Rs2Inventory.interact(potion, "drink")`. When the player held a Moonlight moth, the helper found it, hovered it, and then dispatched a menu action that didn't exist on that item — so nothing happened. The script just stood there. The bug was invisible at the call site because `usePotion` *looks* like it can only receive potions; the type system doesn't enforce it.

**Pattern to follow:**

```java
// ❌ BAD - hardcoded action; silently fails for any item that doesn't expose it
return Rs2Inventory.interact(item, "drink");

// ✅ GOOD - derive the action from the item itself, with a prioritised fallback list
String action = Arrays.stream(item.getInventoryActions())
        .filter(Objects::nonNull)
        .filter(a -> a.equalsIgnoreCase("drink") || a.equalsIgnoreCase("release"))
        .findFirst()
        .orElse(null);
if (action == null) return false;
return Rs2Inventory.interact(item, action);
```

When you know the *intent* (consume, equip, drop) but not the verb the game uses, encode that intent as a small ordered list of acceptable verbs and pick the first one the item exposes. Never hardcode a single verb against a name list you didn't fully audit.

**Where this applies:**
- `Rs2Inventory.interact(item, action)` and all overloads
- `Rs2Bank.depositOne` / `withdrawX` action arguments
- `Rs2Equipment.interact()` / `Rs2Equipment.equip()`
- `Rs2GroundItem.interact()` / `Rs2GroundItem.loot()`
- `Rs2Shop.buyItem` action dispatch
- Any helper that accepts a list of item names (`Rs2Potion.getXxxVariants()`, `Rs2Food`, food/potion arrays) and applies a single action to whichever one is found

**Defensive check:** Before merging code that uses a hardcoded action against a curated list of item names, add a unit test that walks every name in the list and asserts the corresponding `ItemComposition` exposes the expected action. The test fails the moment a non-conforming item is added to the list — at PR time, not in production. The same pattern applies to any future `Rs2*.getXxxVariants()` list, food enum, or equipment set.

---

## 2. After opening the bank, wait for a live `ItemContainerChanged(BANK)` before trusting `bankItems()` / `hasBankItem`

`Rs2Bank` mirrors the bank into `Rs2BankData` from `ItemContainerChanged` on the client thread. The interface can report open before the first container event is processed, so a script that calls `hasBankItem` / `withdraw*` in the same tick can see an empty or stale cache and conclude the item is missing.

**Why this matters:** Intermittent false "not in bank" after `openBank()` and rare races when the cache is one tick behind the widget.

**Pattern to follow:**

- Use `Rs2Bank.openBank()` (it waits for a new bank epoch after the UI opens). If you open the bank through a custom path, wait until `ItemContainerChanged` has run or delay one game tick before bulk lookups.
- `hasBankItem` retries 1-2 ticks when the bank is open and the first lookup saw quantity zero (insufficient quantity still fails immediately).

**Where this applies:** `Rs2Bank.openBank`, `updateLocalBank`, `hasBankItem`, `count`, `findBankItem` call sites.

**Defensive check:** Enable DEBUG and watch for `[Rs2Bank] hasBankItem miss after cache retry` or `no BANK ItemContainerChanged within` after opening.

---

## 3. Bank cache skips placeholder rows; automation only sees real stacks

`Rs2Bank.updateLocalBank` drops items whose `ItemComposition.getPlaceholderTemplateId() > 0`. The client may show a placeholder in the slot; the cached list has no entry for it.

**Why this matters:** Scripts that expect "any bank stack" for an item id may see false negatives when the account only has a placeholder until a real item is deposited.

**Pattern to follow:** Treat placeholder-only slots as "not withdrawable" unless you add a dedicated placeholder-aware path. Document user-facing behavior in script configs.

**Where this applies:** `Rs2Bank.updateLocalBank`, any helper using `bankItems()` / `findBankItem`.

---

## 4. Saved item id vs bank row (noted/unnoted and cache drift)

`hasBankItem(id)`, `count(id)`, `hasItem(id)`, and id-based `withdraw*` resolve the bank row in order: **exact id** → **linked noted/unnoted id** from `ItemComposition` → **fuzzy name** from composition (`getMembersName` / `getName`) against cached bank stacks.

**Why this matters:** Inventory setups and scripts often store `ItemID` constants; Jagex renumbers or the bank holds the noted variant while the preset uses the unnoted id (or vice versa). Without fallback you get false “not in bank”.

**Pattern to follow:** Prefer fuzzy or name-based setup rows when ids are unstable; enable DEBUG to see `[Rs2Bank] bank id drift` when a fallback row differs from the requested id. For a noted, non-fuzzy setup row, check and withdraw by the noted id (with withdraw-as-note on), not by name: the bank only holds the unnoted stack, which the id lookup finds through the linked id, while a name lookup with `exact=false` takes the shortest-named bank item whose name contains the text and has enough (40 Bones next to 300 Big bones gives you Big bones).

**Where this applies:** `Rs2Bank.findBankStackRowForSavedId`, `resolveBankStackForSavedId`, id overloads of `hasBankItem` / `count` / `withdraw*`.

---

## 5. Optional inventory-setup validation (Tier A.3)

Set JVM flag `-Dmicrobot.bank.validateInventorySetup=true` so `Rs2InventorySetup.loadInventory` warns once per issue: invalid id, missing `ItemComposition`, id/name mismatch vs cache, and a **single inventory row** with quantity greater than 1 for a **non-stackable** item (same rule as withdraw grouping: use one row per unstacked item or fuzzy mode).

**Where this applies:** `Rs2InventorySetup.validateInventorySetupAgainstDefsIfEnabled`.

---

## 6. Inventory-setup load: keep-list uses ids + names, deposit only when needed

`Rs2InventorySetup.loadInventory()` (default) skips the bank when the inventory already matches the setup **and** there are no “foreign” stacks (items not in the setup’s keep list) **and** quantities do not exceed the setup’s grouped targets. Otherwise it opens the bank and calls `Rs2Bank.depositAllExcept(Set<Integer>, Map<String, Boolean>)`: non-fuzzy rows contribute exact ids (plus linked noted/unnoted ids); fuzzy rows contribute name keys (`true` = substring keep). The keep list includes inventory, equipment, additional filtered items, and rune pouch entries.

**Why this matters:** Name-only `depositAllExcept(Map)` missed noted/unnoted pairs and extra sections; unconditional deposit caused unnecessary UI churn.

**Pattern to follow:** Use `loadInventory(false)` when you must always open the bank (legacy behavior). For custom scripts, reuse `Rs2Bank.isInventoryItemRetainedForSetupDeposit` semantics when building keep predicates.

**Where this applies:** `Rs2InventorySetup.loadInventory`, `loadEquipment`, `Rs2Bank.depositAllExcept(Set, Map)`.

---

## 7. Release / regression — bank mirror (Tier C)

**Automated (CI):** `Rs2BankSetupDepositRetainTest` covers `isInventoryItemRetainedForSetupDeposit` (id + fuzzy + exact name).

**Manual smoke after a banking-affecting change:**

1. Open bank on a live profile; confirm inventory-setup load (or a script using `Rs2Bank.hasBankItem`) sees **coins** (`995`) and at least **one rune** you know is in the bank.
2. If setup load aborts with `Bank item mirror not ready after open`, capture DEBUG `Rs2Bank` logs and check `getBankLiveEpoch()` / `ItemContainerChanged(BANK)` delivery.

**Where this applies:** `Rs2Bank.getBankLiveEpoch`, `verifyBankMirrorAfterOpen`, `Rs2InventorySetup.loadInventory` / `loadEquipment`.

---

<!-- Add new gotchas here as numbered entries (## 8, ## 9, ...). -->

## 8. Ground-item action reflection must fail closed to `Take`, not `CANCEL`

For non-pickup actions, `Rs2TileItemModel` recovers ground-item actions from the injected client's `ItemComposition`. Ordinary `Take` uses `GROUND_ITEM_THIRD_OPTION` directly and does not depend on reflection. That backing layout is obfuscated and can shift on RuneLite bumps. If reflection cannot find a real action list, treat the ground item as exposing `Take` in the injected client's third ground-item slot instead of returning an empty action array.

**Why this matters:** After the RuneLite 1.12.30 bump, the reflection path returned `[]` for ordinary loot such as Cowhide. Loot helpers then failed to map `"Take"` to `GROUND_ITEM_THIRD_OPTION`, silently dispatched a no-op/cancel action, and ExampleScript's drop-and-loot smoke test failed even though the dropped item was visible and lootable.

**Pattern to follow:**

```java
String[] actions = Rs2Reflection.getGroundItemActions(itemComposition);
// If reflection cannot recover actions, this must still contain "Take" at index 2.
```

Do not make call sites compensate by assuming `index == 0` when the action array is empty; keep the fallback centralized in `Rs2Reflection.getGroundItemActions`.

**Where this applies:** `Rs2Reflection.getGroundItemActions`, `Rs2GroundItem.interact`, `Rs2TileItemModel.click`, and any future ground-item interaction helper that derives a `MenuAction` from item actions.

**Defensive check:** Live smoke with ExampleScript's "Drop and loot item" check after any RuneLite or injected-client version bump.

---

## 9. Dispatch ground-item actions through the synthetic target menu

Resolve the ground item's action and `MenuAction` first, then dispatch it with `Microbot.doInvoke(NewMenuEntry, bounds)`. Do not call `Rs2Reflection.invokeMenu` directly for ground-item interactions.

**Why this matters:** A raw canvas click can select a door or NPC that visually overlaps the ground item's tile. The reflected client-menu call can loot successfully but still emit `Unable to find clicked menu op` engine messages because it bypasses the normal clicked-menu correlation. `Microbot.doInvoke` sets `Microbot.targetMenu` before clicking, allowing `MicrobotPlugin` to replace the generated scene menu with the intended ground-item entry regardless of what is under the cursor.

**Pattern to follow:**

```java
Microbot.doInvoke(new NewMenuEntry()
        .option(action)
        .target(target)
        .identifier(itemId)
        .opcode(menuAction.getId())
        .param0(sceneX)
        .param1(sceneY)
        .itemId(-1)
        .worldViewId(worldViewId), bounds);
```

Keep action discovery and dispatch separate: `Rs2TileItemModel.click` owns the shared dispatcher, and legacy `Rs2GroundItem` resolves the current item through the tile-item cache before delegating. `Take` uses the third option directly; reflection is only needed for other actions. `Microbot.doInvoke` owns the interaction.

**Where this applies:** `Rs2GroundItem.interact`, `Rs2TileItemModel.click`, and future ground-item interaction helpers.

**Defensive check:** Drop loot on a tile visually overlapped by an NPC and beside an openable door. Verify the intended item is taken from multiple camera angles and no `Unable to find clicked menu op` engine message appears.

## 10. Distinguish a restored bank snapshot from a live bank update

Bank snapshots are saved per RuneScape profile and restored after a restart. The legacy walker's route planning can use `Rs2Bank.hasBankMirrorSnapshot()` to avoid an unnecessary cache-bootstrap bank trip, but restored data must not advance `getBankLiveEpoch()`. Opening the bank and changing its contents refresh the snapshot through `ItemContainerChanged(BANK)`; publish the complete item list before advancing the epoch.

**Why this matters:** Requiring a live epoch for route planning ignores persisted data, while treating restored data as live can allow bank actions to trust an outdated snapshot.

**Where this applies:** `Rs2Bank`, `Rs2BankData`, and the legacy `Rs2Walker` bank-cache bootstrap check.

**Defensive check:** Restart with a saved snapshot and verify it is available with epoch zero, then open the bank and verify the epoch advances and the saved contents match the live container.

## 11. Propagate ground-item dispatch failures

Legacy wrappers must return the result of the shared tile-item dispatcher. A rejected action must return false. A true result from click, pickup, or a legacy interaction only means a click was dispatched; callers needing pickup confirmation must observe the inventory or relevant ground-stack change with a bounded condition wait. Never block the client thread to wait for pickup.

**Why this matters:** A live drop-and-pickup probe showed that an unsupported action returned true through the legacy RS2Item wrapper even though the dispatcher rejected it.

**Where this applies:** Rs2GroundItem interaction wrappers, Rs2TileItemModel, and ground-item API callers.

## 12. Preserve an explicit ground-item Take when a widget is selected

An explicit `Take` must remain `GROUND_ITEM_THIRD_OPTION`, even when an inventory item or spell is selected. Only generic/custom interactions may resolve to `WIDGET_TARGET_ON_GROUND_ITEM`.

**Why this matters:** A live probe selected an inventory item before calling `pickup()`. The old dispatcher returned true but used the selected item on the ground stack instead of collecting it; inventory never recovered the dropped item.

**Defensive check:** Drop one item, select another inventory item with `Use`, call `pickup()`, and verify the inventory count is restored.

## 13. Verify stackable withdrawals by quantity, not inventory slot count

`Rs2Inventory.count(id)` counts matching inventory slots. A stack of three air runes counts as one slot; use `Rs2Inventory.itemQuantity(id)` when comparing the amount before and after `Rs2Bank.withdrawX(id, amount)`.

**Why this matters:** The walker waited for three new matching slots after withdrawing three air runes for Falador Teleport. The runes occupy one stack, so the wait timed out and the walker incorrectly abandoned the banking route even if the withdrawal succeeded.

Two more traps sit on the same check. An id-based `withdrawX` can resolve a saved id to a different bank row (linked or same-name id, see section 4), so the inventory gains the row id, not the requested one. With the bank in noted mode a non-stackable item such as jewellery or a staff arrives noted and is unusable for the transport. The bank now has a single Note toggle (`InterfaceID.Bankmain.NOTE`, actions "Enable Notes"/"Disable Notes"); `setWithdrawAs` clicks it in both directions, since the old Item button is gone and `QUANTITY1_TEXT` only selects quantity 1. Live, the game reset the toggle to Item every time the bank was opened, so noted mode only matters within one bank session; the walker switches only for non-stackable withdrawals and restores the previous mode before closing. A fixed short wait also turns a slow tick into a reported failure.

**Pattern to follow:** switch to item mode only for a non-stackable item while noted mode is on, restore it in `finally`, then confirm on inventory quantity of the requested id plus the bank row id, waiting until confirmed or the bank closes, and decide from the final state.

```java
Rs2ItemModel row = Rs2Bank.getBankItemForSavedId(itemId);
boolean restoreNoted = WithdrawNoteModePolicy.shouldSwitchToItemMode(
        row == null || !row.isStackable(), Rs2Bank.hasWithdrawAsNote());
try {
    if (restoreNoted && !Rs2Bank.setWithdrawAsItem()) {
        return false;
    }
    TransportWithdrawalConfirmation confirmation = TransportWithdrawalConfirmation.start(
            itemId, row == null ? -1 : row.getId(), amount, Rs2Inventory::itemQuantity);
    if (Rs2Bank.withdrawX(itemId, amount)) {
        sleepUntil(() -> confirmation.evaluate(Rs2Inventory::itemQuantity, Rs2Bank.isOpen())
                != TransportWithdrawalConfirmation.State.PENDING, TransportWithdrawalConfirmation.TIMEOUT_MS);
    }
    return confirmation.evaluate(Rs2Inventory::itemQuantity, true) == TransportWithdrawalConfirmation.State.CONFIRMED;
} finally {
    if (restoreNoted) {
        Rs2Bank.setWithdrawAsNote();
    }
}
```

**Where this applies:** `Rs2Walker.walkWithBankingState` and any bank or inventory workflow that verifies a quantity of stackable items.

## 14. Address chatbox and Grand Exchange widgets through gameval, and read the offer price from varp 5753 whichever type it is stored as

Chatbox (group 162) child indices shift when Jagex adds a component; RuneLite regenerates `net.runelite.api.gameval.InterfaceID` each update, but raw `(162, n)` pairs stay stale. The Grand Exchange offer price is no longer a varbit: varbit 4398 was removed on 30 Sep 2026 and the in-progress price now lives in varp 5753. Some sessions store it as a long and others as an int, and each getter throws `IllegalArgumentException` ("varp 5753 is an int" / "is a long") for the other type, so read it with `getVarpLongValue` and fall back to `getVarpValue` on that exception.

**Why this matters:** After the 30 Sep 2026 update, `MES_LAYER_SCROLLCONTENTS` moved from 162:52 to 162:53. The buy flow waited 5 s on 162:52 for the search prompt every time, `getVarbitValue(4398)` threw `IndexOutOfBoundsException` on every price check and printed the stack trace in chat, and buy/sell returned success before the offer was placed because they waited on the details panel (465:15) instead of the setup panel (465:26).

**Pattern to follow:**

```java
// Wrong
Rs2Widget.sleepUntilHasWidgetText("Start typing", 162, 52, false, 5000);
Microbot.getVarbitValue(4398);

// Right
Rs2Widget.sleepUntilHasWidgetText("Start typing", InterfaceID.CHATBOX,
        InterfaceID.Chatbox.MES_LAYER_SCROLLCONTENTS & 0xFFFF, false, 5000);
Microbot.getClientThread().runOnClientThreadOptional(() -> {
    try {
        return Microbot.getClient().getVarpLongValue(5753);
    } catch (IllegalArgumentException e) {
        return (long) Microbot.getClient().getVarpValue(5753);
    }
});
```

**Where this applies:** `Rs2GrandExchange`, `GrandExchangeWidget`, `Rs2Dialogue`, `Rs2Bank` X-amount prompts, and any helper reading chatbox prompts or GE offer state.


## 15. Suppress AutoLogin only for confirmed terminal supply stops

An ordinary logout can be a break or world hop, so it must keep normal AutoLogin behavior. After confirming a required supply is unavailable in a live bank mirror, call `Rs2Player.logoutWithoutAutoLogin()` off the client thread and cancel the owning run's scheduler. Existing Inventory Setup callers retain their global-pause behavior. Scripts that prefer terminal logout must opt in per loader with `withMissingSupplyPolicy(Rs2InventorySetup.MissingSupplyPolicy.LOGOUT_AND_STOP)`; do not globally change every plugin's supply policy. Partial-stack acceptance and optional supply fallbacks remain separate.

**Why this matters:** AutoLogin otherwise logs back in after supply exhaustion and the stopped bank loop retries indefinitely. Suppression clears on a new gameplay script run, a manual login after the logout, or an AutoLogin restart. Background AutoLogin and BreakHandler starts do not clear it.

**Pattern to follow:** The helper arms suppression before closing the bank and reports whether logout was observed or only requested. Uncompleted requests expire after 15 seconds using a monotonic clock, including when no game-state event occurs; observed terminal logouts do not expire. Ordinary `logout()` is unchanged; scripts that use it for terminal failure must explicitly adopt the new API.

**Defensive check:** Run `AutoLoginSuppressionTest`, `AutoLoginPluginSupplyStopTest`, `ScriptStartedTest`, `TerminalSupplyLogoutTest`, and `InventorySetupSupplyLogoutTest`. Verify live that a shortage stays logged out and restarting a gameplay script permits login.


## 16. Bank widgets can be missing or blank right after the bank opens

`BANK_ITEM_CONTAINER` can be null and the `BANK_ITEM_COUNT_TOP` text can be `""` while the bank interface is opening, closing or rebuilding. Never `assert` a widget non-null (asserts are disabled at runtime) and never `Integer.parseInt` widget text without handling blank or non-numeric input. `Rs2Bank.getBankItemCount()` returns 0 for unpopulated text, and `scrollBankToSlot` returns false before computing a scroll when the container is missing. `VarbitID.BANK_CURRENTTAB` is only an item tab for 0-9; other views use higher values (the potion store is 15), so `scrollBankToSlot` also returns false then instead of indexing the nine tab counts. The looting bag view (`15:11`) can be unloaded or have null/empty children once the bag closes, so `depositLootingBag` waits on `Rs2Bank.isLootingBagViewEmpty()`, which reads the widget on the client thread and treats a missing widget or children as emptied.

**Defensive check:** Run `Rs2BankUnloadedWidgetsTest` and `Rs2BankLootingBagViewTest`.


## 17. An inventory container may have no child for the item's slot

While a shop, bank, deposit box or Grand Exchange inventory is open or rebuilding, the active container's children may not include a widget whose index matches `Rs2ItemModel.getSlot()`. Look the child up with `findFirst().orElse(null)` and fall back to `rs2Item.getInventoryActions()`; never pass `null` to `Optional.orElseGet`, which throws an NPE instead of returning null.

**Defensive check:** Run `Rs2InventoryInvokeMenuTest`.


## 18. An Inventory Setup slot is empty when its id is -1

`InventorySetupsItem.itemIsDummy` only recognises a slot that was never touched. Removing an item in the panel, toggling fuzzy, lock or a stack indicator on an empty slot, or updating a setup from the current inventory and equipment (which copies fuzzy, stack and lock settings onto empty slots) leaves an item with id `-1` that keeps those settings, and it is saved that way. Code that reads a setup, in the client or in Hub scripts, must treat any id `-1` row as empty with `InventorySetupsItem.isEmptySlot`; keep `itemIsDummy` for serialization only.

**Why this matters:** An emptied equipment slot made `doesEquipmentMatch` fail forever and sent `loadEquipment` to the bank on every call, and an emptied fuzzy inventory slot (name `""`) matched every item, so loading dragged items into it and `getItemsNotInInventorySetup` reported nothing.

**Defensive check:** Run `InventorySetupMatchingTest`.

## 19. An Rs2ItemModel can have no ItemComposition yet

Models built from cached ids (`createFromCache`, the `(id, quantity, slot)` and `(id, quantity, slot, null)` constructors) start with a null composition and load it lazily. Every composition-backed getter must call `ensureCompositionLoaded()` first and fall back to a neutral value when it is still missing; `getHaPrice()` returns 0 and `isHaProfitable()` returns false in that case.

**Why this matters:** `getHaPrice()` read the composition field directly and threw an NPE for bank and cached items, which also broke `isHaProfitable()` and Hub high-alch scripts.

**Defensive check:** Run `Rs2ItemModelHaPriceTest`.

## 20. The Destroy confirm dialog may never open

After sending Destroy, `Rs2Inventory` waits for the confirm dialog (`584:0`) and clicks `584:1`. The wait returns false without the dialog when it runs on the client thread (where `sleepUntil` is a no-op), times out, the player takes over input, or the item has no destroy prompt, and `Rs2Widget.getWidget(584, 1)` is then null. Return when the wait fails or the widget is missing instead of dereferencing it, log a warning naming the item, and let `Rs2Inventory.interact(item, "Destroy")` return false so the caller can retry or stop instead of assuming the item is gone.

**Why this matters:** `invokeMenu` ignored the wait result and called `getId()` on the missing widget, so the NPE escaped `Rs2Inventory.interact` and crashed the caller's client-thread invoke.

**Defensive check:** Run `Rs2InventoryInvokeMenuTest`.

## 21. An inventory lookup returns null when the item is not there

`Rs2Inventory.get(id)` and `get(name, exact)` return null for an item that is not in the inventory. A helper that takes `Rs2ItemModel` arguments, or delegates to one with the result of `get`, must return false for a null item before it sends any click. `Rs2Inventory.combine` returns false when either item is null, before selecting the primary item.

**Why this matters:** `combine(int, int)` and `combine(String, String)` passed the lookups straight through, so a script that ran out of one material got an NPE on its script thread, and when only the secondary item was missing the primary item stayed selected with the Use cursor active.

**Defensive check:** Run `Rs2InventoryCombineTest`.

## 22. A worn teleport item may only expose a generic Teleport op

Walker teleport rows name the destination after the colon (`Hunter cape: Feldip Hills`), but not every worn item has that destination as an equipment op or sub-op. The Hunter cape only has `Teleport`, which opens a destination choice. `Rs2Equipment.invokeMenu` logs an error and returns false for an op the item does not have.

**Why this matters:** the walker asked the worn Hunter cape for `feldip hills` on every attempt, the teleport never fired, and the failed handler was never struck out, so the same route was retried in a loop.

A teleport item works from any tile, so a strike-out keyed on the route-step tile alone lets the same teleport be picked again after the replan moves the player. A struck-out teleport without a catalog origin is also blocked by name for the rest of the walk (`Rs2PathApi.blockTeleportForWalk`), and the player is told once through `Microbot.status`.

**Defensive check:** Run `Rs2WalkerUnitTest` and `TransportRefusalExecutorTest`. A new multi-destination item belongs in `isDialogueBasedTeleportItem`.

## 23. A worn teleport op can be named differently from the inventory op

Walker teleport rows use the inventory op text (`Morytania legs: Burgh Teleport`), but the worn Morytania legs show `Ectofuntus Pit` and `Burgh de Rott` instead of `Ecto Teleport` and `Burgh Teleport`. `Rs2WalkerTransports.wornTeleportAction` maps the inventory text to the worn op when the item has no equipment op containing it.

**Why this matters:** `Rs2Equipment.invokeMenu` logged `does not have a subaction=burgh teleport` and returned false, so worn Morytania legs never teleported and the walker kept picking the same route.

**Defensive check:** Run `Rs2WalkerUnitTest`. Add a new pair to `WORN_TELEPORT_ACTION_ALIASES` when another item's worn op text differs.

## 24. A worn teleport row with a category needs the category op first

Some walker rows have a middle category (`Max cape: Other Teleports: Hunter Guild`). The worn Max cape has `Other Teleports`, `Fishing Teleports` and `POH Portals` as ops, but has no op or sub-op for the destination. `Rs2WalkerTransports.wornTeleportCategoryAction` returns the category op when the destination is not an op or sub-op, and the walker then picks the destination in the select-an-option dialogue.

**Why this matters:** the walker asked the worn Max cape for `hunter guild`, `Rs2Equipment.invokeMenu` logged `does not have a subaction=hunter guild` and returned false, and the walker used up its strikes on a teleport the player owns.

**Defensive check:** Run `Rs2WalkerUnitTest`.

## 25. Equip an item with the verb it actually exposes

`Rs2Inventory.wear` and `wield` used to send a fixed `"wear"` / `"wield"` op. Some equippable items expose neither: the cattleprod (Sheep Herder) only has `Equip`. `Rs2Inventory.equipAction` picks the first of `Wear`, `Wield`, `Equip` that the item's inventory actions contain, and falls back to `"wield"` only when the composition has not loaded yet.

**Why this matters:** `wear(cattleprod)` returned true while the menu op did not exist, so the cattleprod was never equipped and the quest script kept retrying the step.

**Where this applies:** `Rs2Inventory.wear` / `wield` and any new helper that equips by a fixed verb.

## 26. Read the bank PIN pad before every digit, and limit how often a PIN is sent

The pad collects three digits on the client and sends only the fourth. It reshuffles its buttons after every digit, writes their text about 100 ms late, leaves the button under the cursor with no text component (live 11-26: its label is absent, not hidden), and stays up showing "Submitting..." until the server answers. `Rs2Bank.handleBankPin` types the digit the pad asks for, presses again when a press missed, finds the button by component rather than by visible text (the unlabelled button when the other nine show every other digit), and reports success once the pad is gone and the game confirmed the PIN. A send counts until the game confirms it (the "correctly entered" message or the bank opening); an account gets at most 3 unconfirmed sends, whichever PIN was saved, 20 s apart, and a relog does not reset the count (`BankPinEntry`).

**Why this matters:** looking a digit up by visible text missed it, and a wrong saved PIN was sent on every bank open, which locks the account's bank.

**Defensive check:** Call `Rs2Bank.handleBankPin()`, never type into the pad directly. Run `Rs2BankPinTest`.

## 27. Some gear has a different item id while worn

Weight-reducing gear uses one id in the bank and inventory and another while worn: Graceful hood is 11850 / 11851 and Boots of lightness 88 / 89. A setup saved from worn gear stores the worn id. The id lookups in the bank find the bank row by name (section 4), so `withdrawOne(11851)` withdraws 11850, but `Rs2Inventory.hasItem(id)` and `get(id)` match the exact id and never see it. `Rs2Bank.withdrawAndEquip(int)`, `withdrawXAndEquip(int, int)` and `withdrawAllAndEquip(int)` now wait for and wear the id of the bank row they withdrew, and `Rs2InventorySetup.loadEquipment` and `wearEquipment` wear the held inventory copy that fills a non-fuzzy row (same id, or same name and not noted).

**Why this matters:** the loader withdrew the hood and the boots, waited for the worn id, gave up, and left them in the inventory. On the next pass it found none in the bank and paused with "missing gear".

**Defensive check:** Run `Rs2BankWithdrawAndEquipTest` and `InventorySetupMatchingTest`.

## Terminal supply stops need observed logout

An owning script can set `withMissingSupplyHandler` on its Inventory Setup loader to keep its scheduled loop alive while `TerminalLogoutPrompt` closes the bank and requests logout. Do not show a blocking shortage notification or cancel that loop until `LOGGED_OUT` is observed. The default loader policy stays unchanged when no handler is supplied; ordinary breaks and world hops do not arm terminal Auto Login suppression.

The observed terminal state is `LOGIN_SCREEN`; loading, hopping, connection loss and login transitions are not successful logout. A terminal prompt requests Auto Login suppression once across its retries so an explicit script/Auto Login restart is not repeatedly re-blocked by the old prompt.

## 28. A freshly dropped ensouled head has a different id and the cache calls it untradeable

Every ensouled head has two item ids. The drop version (cache name `arceuus_corpse_<x>_initial`, e.g. 13447) is `Tradeable: No` and has no GE price, but the game turns it into the tradeable version (13448) when it is traded or sold. `Rs2EnsouledHead` holds both ids; use `Rs2EnsouledHead.isDropId(id)` and `tradeableIdOf(id)` wherever tradeability or price is decided. `Rs2ItemModel`, `Rs2TileItemModel`, the ground-item price/loot filters and `Rs2LootEngine.addUntradables` already do.

**Why this matters:** Loot-untradeables (including AIO Fighter's option) picked up heads, value-based looting priced them at 0 and `sellInventory` skipped them.

**Defensive check:** Run `Rs2EnsouledHeadDropVersionTest`.

## 29. Bank slot lock state lives in varbit 5422, not in widget actions

The locked inventory slots are a bitmask in varbit `BANK_SIDE_SLOT_OVERVIEW` (5422): bit N is inventory slot N (0-27). It reads the same with the bank closed. Do not read "Unlock-slot" off the bank side panel widgets: the game hides those actions when `BANK_SIDE_SLOT_SHOWOP` is off, so locked and unlocked look alike. Use `Rs2Bank.getSlotLockState` / `getLockedSlots`.

**Defensive check:** Run `Rs2BankSlotLockTest`.

## 30. Read Grand Exchange offers once, on the client thread, and treat an unreadable array as busy

`Client.getGrandExchangeOffers()` must be read on the client thread (`Rs2GrandExchange` takes one snapshot per call) and returns `null` right after login or a world hop, and an individual entry can be `null`. A null array or a timed-out read means "unknown", so a slot is not free; only a non-null `EMPTY` (or null) entry in a readable array is free. `CANCELLED_SELL` is a sell state like `SELLING` and `SOLD`, and an offer price can exceed `int`, so use the `long` getters and `getVarpLongValue`. An abort that races a fill leaves the slot `BOUGHT`/`SOLD`, not `CANCELLED_*`; collect it instead of treating it as cancelled.

**Why this matters:** Reading offers off the client thread, or treating a missing array as an empty slot, made scripts place offers into busy slots, and a filled-before-abort offer kept its slot full until collected.

**Where this applies:** `Rs2GrandExchange.isSlotAvailable`, `getAvailableSlot`, `getActiveOfferSlots`, `cancelSpecificOffers`, and any code reading `getGrandExchangeOffers()`.

**Defensive check:** Run `Rs2GrandExchangeOfferStateTest`.

## 31. Null-check each Grand Exchange child widget before reading it

`Widget.getChildren()` can return a non-null array with `null` entries. Skip a null child before calling `getActions()` or any other getter on it. When clicking a remaining child, take `param0` from `getIndex()`, not from its position in a filtered list.

**Why this matters:** One null entry in the offer details children made `GrandExchangeWidget.getCollectButtons` throw a `NullPointerException`, which aborted the whole collect.

**Where this applies:** `GrandExchangeWidget.getCollectButtons` and any code looping over `getChildren()`.

**Defensive check:** Run `GrandExchangeWidgetNullSlotTest` and `Rs2GrandExchangeCollectOfferTest`.

## 32. Compare ground item locations with the raw player location

`GroundItem.getLocation()` and `Tile.getWorldLocation()` are raw scene coordinates. In an instance `Rs2Player.getWorldLocation()` returns the template tile, so a distance or line of sight between the two is meaningless. Use `Rs2Player.getRawWorldLocation()` for these comparisons. Do not convert the item location: the pickup click and the `collectedGroundItems` keys need the raw one.

**Why this matters:** The loot range filter rejected every drop inside instances, so Vorkath stood next to its loot without picking it up.

**Where this applies:** `Rs2GroundItem.baseRangeAndOwnershipFilter`, `Rs2GroundItem.hasLineOfSight`, `Rs2LootEngine` and `Rs2Player.isStandingOnGroundItem`.

**Defensive check:** Run `Rs2GroundItemInstanceRangeTest`.
