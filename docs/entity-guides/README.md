# Entity Guides

Per-entity gotchas, footguns, and patterns for LLMs (and humans) writing or modifying Microbot code.

Each guide lists known pitfalls when working with one specific game entity type. **Read the relevant guide before implementing or modifying any code that interacts with that entity** — these documents capture lessons learned from real bugs that escaped review because the assumption was invisible at the call site.

## Guides

| Entity | File | When to read |
|--------|------|--------------|
| Items (inventory, bank, ground, equipment, shops) | [items.md](items.md) | Any code calling `Rs2Inventory`, `Rs2Bank`, `Rs2Equipment`, `Rs2GroundItem`, `Rs2Shop`, or `Rs2DepositBox` interaction helpers, or any helper that takes a list of item names and applies a single action to all of them |
| Movement (walker, minimap, pathing) | [movement.md](movement.md) | Any code calling or modifying `Rs2Walker`, `Rs2MiniMap`, shortest-path marker handling, or minimap/canvas walk-click logic |
| Objects (game, wall, ground and decorative objects) | [objects.md](objects.md) | Any code calling `Rs2TileObjectModel.click`, `Microbot.getRs2TileObjectCache().query().interact(...)`, or migrating calls off `Rs2GameObject` |
| NPCs, players and ground items on screen | [npcs.md](npcs.md) | Any code sending a click to an NPC, player or ground item through `Microbot.doInvoke`, or modifying `Rs2NpcModel.click`, `Rs2Npc.interact`, `Rs2Player` player actions or `Rs2TileItemModel.click`, or reading poison, venom and potion status through the `Rs2Player` status getters |
| Death (graves, Death's Office, recovery) | [death.md](death.md) | Any code calling or modifying `Rs2Death`, `DeathRecoveryEvent`, `DeathEvent`, or handling graves, retrieval fees, and post-death item recovery |
| Worlds (selection, ping, hopping) | [worlds.md](worlds.md) | Any code measuring world latency, testing world reachability, selecting worlds based on network availability, or reading the local player while logging in or hopping |

Grand Exchange offers are read once on the client thread; a null array means busy: [items gotcha 30](items.md#30-read-grand-exchange-offers-once-on-the-client-thread-and-treat-an-unreadable-array-as-busy).

Equip with the verb the item exposes (`Equip` on the cattleprod): [items gotcha 25](items.md#25-equip-an-item-with-the-verb-it-actually-exposes).

Ground-item pickup: [propagate dispatch failures](items.md#11-propagate-ground-item-dispatch-failures) and [preserve explicit Take](items.md#12-preserve-an-explicit-ground-item-take-when-a-widget-is-selected).

Ground item range checks use the raw player location in instances: [items gotcha 32](items.md#32-compare-ground-item-locations-with-the-raw-player-location).

Membership reads as 0 until the server sends it: [world gotcha 3](worlds.md#3-membership-reads-as-0-until-the-server-sends-it).

Run-orb energy, geometry, and pending-click semantics: [movement gotcha 21](movement.md#21-apply-the-shared-energy-policy-before-clicking-the-run-orb).

Scene walk-click render validity and destination confirmation: [movement gotcha 22](movement.md#22-a-scene-walk-click-is-only-valid-on-a-tile-rendered-at-click-time).

Route camera turns only for unreachable targets: [movement gotcha 23](movement.md#23-route-camera-turns-are-for-targets-the-scene-cannot-reach).

Camera turns wait for the yaw to settle before returning: [movement gotcha 24](movement.md#24-a-camera-turn-is-finished-only-when-the-yaw-stops-changing).

Scene tile loops on a boat worldview must use the tile array bounds: [movement gotcha 25](movement.md#25-bound-scene-tile-loops-by-the-tile-array-not-constantsscene_size).

Instance location conversions must null-check `LocalPoint.fromWorld`: [movement gotcha 26](movement.md#26-null-check-localpointfromworld-before-converting-instance-coordinates).

Bounds-check a `LocalPoint` against its worldview before projecting it to the canvas: [movement gotcha 27](movement.md#27-bounds-check-a-localpoint-against-its-own-worldview-before-projecting-it).

A door attempt that ends on the near side is a refusal, not a traversal: [movement gotcha 28](movement.md#28-a-door-attempt-that-ends-on-the-near-side-is-a-refusal-not-a-traversal).

A missing scene tile means no path: [movement gotcha 29](movement.md#29-null-check-a-scene-tile-before-pathing-from-or-to-it).

Scene walk clicks must not land under the side panel, chatbox or minimap: [movement gotcha 30](movement.md#30-in-resizable-mode-the-viewport-runs-under-the-side-panel-chatbox-and-minimap).

Can't-reach recovery walks to the template tile, off the client thread: [movement gotcha 34](movement.md#34-walk-cant-reach-recovery-to-the-template-tile-off-the-client-thread).

A door beside a refused edge owns it for one claim window, then the edge is learned for this walk: [movement gotcha 35](movement.md#35-a-door-next-to-a-walled-edge-does-not-always-own-that-edge).

A clicked home teleport needs its cast animation before the landing wait: [movement gotcha 36](movement.md#36-a-clicked-home-teleport-is-not-a-cast-that-started).

A can't-reach recovery walk that cannot arrive beside the object still sends the click: [movement gotcha 37](movement.md#37-a-cant-reach-recovery-walk-that-cannot-arrive-still-clicks-the-object).

A path tile read off the client thread can lose its WorldView: [movement gotcha 38](movement.md#38-a-tile-held-off-the-client-thread-can-lose-its-worldview).

Minimap fallbacks compare target and player in the same coordinate space in instances: [movement gotcha 39](movement.md#39-put-the-minimap-fallback-target-in-the-same-space-as-the-player-before-comparing-them).

Poison and potion status comes from the var cache, not the event-fed Rs2Player statics: [npcs gotcha 2](npcs.md#2-read-poison-and-potion-status-from-the-var-cache-not-the-event-fed-statics).

A can't-reach flag from before a logout, world hop or lost connection is cleared: [movement gotcha 40](movement.md#40-clear-the-cant-reach-flag-when-the-session-ends).

A can't-reach starts a recovery only for the target that was clicked when the game refused it: [movement gotcha 41](movement.md#41-a-cant-reach-belongs-to-the-target-the-game-refused).

Rowboat destinations match by text, then by menu number, never through a generic opener: [movement gotcha 42](movement.md#42-choose-a-rowboat-destination-by-text-then-by-menu-number-never-through-a-generic-opener).

## Format

Each entity guide is a numbered list of gotchas. Each entry follows this structure:

```
## N. <Short rule, imperative voice>

<One-paragraph explanation of the rule.>

**Why this matters:** <The concrete failure mode — ideally a real bug or near-miss — that motivated the rule.>

**Pattern to follow:**

<Code snippet showing the wrong way and the right way.>

**Where this applies:** <List of utility classes / call sites this rule covers.>

**Defensive check:** <Optional — assertion / unit-test pattern that catches violations at PR time, not in production.>
```

## Adding a new guide

1. Create `<entity>.md` in this directory using the format above.
2. Add the guide to the table at the top of this file.
3. Cross-reference it from `AGENTS.md` (top-level) and `runelite-client/src/main/java/net/runelite/client/plugins/microbot/CLAUDE.md` so future agent invocations discover it via the entry-point docs.

## Adding a new gotcha to an existing guide

Append a new numbered entry. Do **not** delete or rewrite existing entries unless they are factually wrong — each entry corresponds to a real failure mode and removing it loses the institutional memory of why the rule exists.

Required-supply stops must suppress AutoLogin without blocking the next run: [items gotcha 15](items.md#15-suppress-autologin-only-for-confirmed-terminal-supply-stops).

Minigame teleport dropdown clicks and teleport pricing: [movement gotcha 32](movement.md#32-click-a-dropdown-row-on-the-row-not-with-a-placeholder-rectangle) and [gotcha 33](movement.md#33-price-teleport-hops-the-same-way-in-bank-vs-direct-as-in-the-pathfinder).
