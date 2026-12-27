# Agent Server

The Agent Server is an embedded HTTP server that exposes Microbot's widget system, game state, and game interactions to external AI agents at runtime. An agent can inspect the UI, query NPCs/objects/items, manage inventory, bank, walk, handle dialogues, and more - all through HTTP calls or the `microbot-cli` wrapper.

## Architecture

```
┌──────────────────────────────────────────────────┐
│  AI Agent (Claude Code, script, etc.)            │
│                                                  │
│  ./microbot-cli npcs --name Banker               │
│         │                                        │
│         ▼                                        │
│  curl http://127.0.0.1:8081/npcs?name=Banker     │
└────────────────────┬─────────────────────────────┘
                     │ HTTP (localhost only)
┌────────────────────▼─────────────────────────────┐
│  AgentServerPlugin                               │
│  ├─ AgentHandler (base class)                    │
│  │   ├─ JSON serialization, CORS, error handling │
│  │   ├─ Pagination, query parsing                │
│  │   └─ Request body reading with size limits    │
│  │                                               │
│  ├─ Widgets and UI interaction                   │
│  ├─ Game state, skills, varbits, varps           │
│  ├─ Inventory, bank, dialogue, walking           │
│  ├─ NPCs, objects, ground items                  │
│  ├─ Login, profiles, scripts, quest helper       │
│  ├─ Keyboard, screenshots, settings/config       │
│  └─ Dynamic script and state-machine tooling     │
└────────────────────┬─────────────────────────────┘
                     │ Client thread dispatch
┌────────────────────▼─────────────────────────────┐
│  RuneLite Client (widgets, caches, game state)   │
└──────────────────────────────────────────────────┘
```

TCP mode binds to `127.0.0.1` only. UDS mode binds to `~/.runelite/agent/agent.sock` and falls back to TCP if UDS startup fails. All game data access is thread-safe via `runOnClientThreadOptional` or the singleton cache queryable API.

## Server Lifecycle

- The server uses **daemon threads** so it never prevents the JVM from exiting when the client closes.
- A **JVM shutdown hook** stops the server cleanly on client exit (window close, kill signal, `System.exit`).
- On TCP startup, if the port is already in use, this client skips Agent Server startup for that instance.
- Toggling the plugin off and back on works cleanly — the old server is stopped before the new one starts.
- Optional stealth-bind mode opens the socket only while a Microbot script is active, then tears it down after an idle grace period.

## Setup

1. Build: `./gradlew :client:compileJava`. The Gradle daemon needs a JDK 17 install (`gradle/gradle-daemon-jvm.properties`); newer JDKs alone fail with "Cannot find a Java installation".
2. Launch the client
3. Enable **"Agent Server"** in the Microbot plugin list
4. Server starts on port `8081` (configurable)
5. The auth token is auto-generated and written to `~/.runelite/.agent-token`; `./microbot-cli` reads it automatically.

## Configuration

| Setting | Default | Description |
|---------|---------|-------------|
| Port | `8081` | HTTP server port |
| Max Results | `200` | Default limit for list/query endpoints |
| Auth token | generated | Required in `X-Agent-Token`; stored in `~/.runelite/.agent-token` for CLI use. Clear it to generate a new one |
| Stealth bind | `false` | Open the socket only while scripts are active |
| Bind mode | `TCP` | `TCP` on localhost or `UDS` at `~/.runelite/agent/agent.sock` |
| Trace requests | `false` | Append every authenticated request (method, path with query, status, duration, and the *names* of JSON body fields) to `~/.runelite/agent-trace.jsonl` (owner-only, rotates to `.1` at 5 MB). Turning it off deletes both files |

CLI environment variables:

| Variable | Default | Description |
|----------|---------|-------------|
| `MICROBOT_HOST` | `127.0.0.1` | Server host |
| `MICROBOT_PORT` | `8081` | Server port |
| `MICROBOT_TIMEOUT` | `30` | Request timeout in seconds |
| `MICROBOT_TOKEN` | unset | Override the `X-Agent-Token` value |
| `MICROBOT_TOKEN_FILE` | `~/.runelite/.agent-token` | Token file path |
| `MICROBOT_SOCKET` | auto | Unix socket path. Used automatically when `~/.runelite/agent/agent.sock` exists and `MICROBOT_HOST`/`MICROBOT_PORT` are unset; a stale socket falls back to TCP |

## API Reference

### GET /

Lists every endpoint path. An authenticated request to an unknown path returns `404` with the same list.

```bash
./microbot-cli endpoints
```

```json
{"count": 30, "endpoints": ["/bank", "/debug/snapshot", "/dialogue", "..."], "docs": "docs/AGENT_SERVER.md"}
```

### Widget Endpoints

#### GET /widgets/list

Returns all visible root-level widget interfaces.

| Parameter | Default | Description |
|-----------|---------|-------------|
| `limit` | config max | Max results |
| `offset` | `0` | Skip first N results |

```bash
./microbot-cli widgets list
./microbot-cli widgets list --limit 50
```

#### GET /widgets/search

Searches visible widgets by keywords, ranked by relevance.

| Parameter | Required | Description |
|-----------|----------|-------------|
| `q` | Yes | Comma or space-separated keywords |
| `limit` | No | Max results |

```bash
./microbot-cli widgets search "notification,level-up"
```

#### GET /widgets/describe

Returns the widget tree under a specific widget.

| Parameter | Required | Default | Description |
|-----------|----------|---------|-------------|
| `groupId` | Yes | - | Widget group ID |
| `childId` | Yes | - | Widget child ID |
| `depth` | No | `5` | Max depth (capped at 15) |

```bash
./microbot-cli widgets describe 134 0 --depth 3
```

#### POST /widgets/click

Clicks a widget. Returns diagnostic info on failure.

**By ID:** `{"groupId": 134, "childId": 42}`
**By text:** `{"text": "Toggle"}`

```bash
./microbot-cli widgets click 134 42
./microbot-cli widgets click --text "Toggle"
```

Response includes `reason` field when `clicked` is `false`.

### Game State

#### GET /state

```bash
./microbot-cli state
```

```json
{
  "loggedIn": true,
  "gameState": "LOGGED_IN",
  "player": {
    "name": "PlayerName",
    "combatLevel": 80,
    "healthRatio": 255,
    "healthScale": 255,
    "animating": false,
    "animationId": -1,
    "moving": false,
    "interacting": false,
    "position": {"x": 3222, "y": 3218, "plane": 0}
  },
  "scriptsPaused": false,
  "instance": {"pid": 48211, "microbotVersion": "2.6.41", "uptimeMs": 812345}
}
```

`instance` identifies which client answered, which matters when more than one is running.

#### GET /var-changes

Recent varbit and varp changes: the last 500 `VarbitChanged` events seen while the plugin is enabled. Useful for "did the quest varbit move after that step?" without knowing the id in advance.

| Parameter | Default | Description |
|-----------|---------|-------------|
| `since` | `0` | Only changes newer than this cursor |
| `varbit` | - | Only this varbit |
| `varp` | - | Only this varp |
| `limit` | `50` | Max changes (newest kept) |

```bash
./microbot-cli var-changes --since 1200
./microbot-cli var-changes --varbit 4070
```

```json
{
  "cursor": 1214,
  "count": 2,
  "changes": [
    {"varbit": 4070, "varp": 439, "value": 3, "seq": 1213, "at": 1761390000000},
    {"varp": 281, "value": 1000, "seq": 1214, "at": 1761390000600}
  ]
}
```

A varbit change carries both `varbit` and the `varp` that holds it. A plain varp change has no `varbit`.

#### GET /skills

| Parameter | Required | Description |
|-----------|----------|-------------|
| `name` | No | Filter by skill name (e.g., "Attack") |

```bash
./microbot-cli skills
./microbot-cli skills --name Attack
```

```json
{
  "count": 23,
  "totalLevel": 1250,
  "skills": [
    {"name": "Attack", "level": 70, "boostedLevel": 75, "xp": 737627}
  ]
}
```

#### GET /observe

One call for the usual "what is going on" check: everything from `/state`, plus inventory, equipment, dialogue, recent game chat, recent menu clicks, recent errors and script heartbeats. Inventory, equipment, dialogue and nearby entities are only included while logged in.

| Parameter | Default | Description |
|-----------|---------|-------------|
| `chatSince` | - | Return chat lines newer than this cursor (up to 100). Without it, the last 10 lines are returned |
| `menuSince` | - | Return menu clicks newer than this cursor (up to 50). Without it, the last 5 are returned |
| `errorSince` | - | Return errors newer than this cursor (up to 50). Without it, the last 3 are returned |
| `waitTicks` | `0` | Wait this many game ticks (max 10) before taking the snapshot. Ignored while logged out |
| `nearby` | `0` | Also return the nearest NPCs and objects within this many tiles (max 30) |
| `nearbyLimit` | `10` | Max NPCs and max objects when `nearby` is set |

Each stream returns a `cursor`; pass it back as the matching `*Since` parameter to get only what happened since the last call.

- **chat**: the last 100 game messages (`GAMEMESSAGE`, `SPAM`, `ENGINE`, `MESBOX`) with colour tags removed. Player chat is never recorded.
- **menu**: the last 50 menu clicks that reached the client, from scripts or from the mouse: `option`, `target`, `action`, `id`, `itemId`, `param0`, `param1`. Compare it with what a script meant to click.
- **errors**: the last 50 `ERROR` log events from any logger: logger, thread, message, root exception and its first 8 non-JDK frames.

All three only cover the time the plugin has been enabled.

A typical act-then-check step: interact, then `observe --wait-ticks 3 --chat-since <cursor> --menu-since <cursor>` to see the click that was sent, what the game said, and the resulting state in one call.

```bash
./microbot-cli observe
./microbot-cli observe --chat-since 41 --nearby 10 --limit 5
./microbot-cli observe --wait-ticks 3 --chat-since 41 --menu-since 12
```

```json
{
  "loggedIn": true,
  "gameState": "LOGGED_IN",
  "player": {"name": "PlayerName", "position": {"x": 3222, "y": 3218, "plane": 0}, "...": "same as /state"},
  "scriptsPaused": false,
  "inventory": {"count": 1, "capacity": 28, "freeSlots": 27, "full": false, "items": [{"id": 1351, "name": "Bronze axe", "quantity": 1, "slot": 0}]},
  "equipment": [{"slot": "WEAPON", "id": 1351, "name": "Bronze axe", "quantity": 1}],
  "dialogue": {"inDialogue": false},
  "chat": {"cursor": 42, "messages": [{"type": "GAMEMESSAGE", "message": "You can't reach that.", "seq": 42, "at": 1761390000000}]},
  "menu": {"cursor": 12, "clicks": [{"option": "Chop down", "target": "Oak tree", "action": "GAME_OBJECT_FIRST_OPTION", "id": 10820, "itemId": -1, "param0": 51, "param1": 52, "seq": 12, "at": 1761389999400}]},
  "errors": {"cursor": 0, "recent": []},
  "scripts": [{"scriptClassName": "com.example.MyScript", "loopCount": 120, "lastHeartbeatAt": "2026-10-25T10:00:00Z", "stalledMs": 412}]
}
```

### Inventory

#### GET /inventory

```bash
./microbot-cli inventory
```

```json
{
  "count": 15,
  "capacity": 28,
  "freeSlots": 13,
  "full": false,
  "items": [
    {"id": 379, "name": "Lobster", "quantity": 5, "slot": 0, "stackable": false, "noted": false, "actions": ["Eat"]}
  ]
}
```

#### POST /inventory/interact

Body: `{"name": "Lobster", "action": "Eat"}` or `{"id": 379, "action": "Eat"}`

```bash
./microbot-cli inventory interact "Lobster" "Eat"
```

#### POST /inventory/use

Uses an inventory item on another inventory item (default), the nearest object, or the nearest NPC, matched by name. Covers steps such as lighting logs or cooking on a fire.

Body: `{"item": "Tinderbox", "target": "Logs"}`, `{"item": "Raw beef", "target": "Fire", "targetType": "object"}` or `{"item": "Bones", "target": "Dog", "targetType": "npc"}`. `targetType` is `item` (default), `object` or `npc`; a missing object or NPC returns 404.

```bash
./microbot-cli inventory use "Tinderbox" "Logs"
./microbot-cli inventory use "Raw beef" "Fire" --object
```

#### POST /inventory/drop

Body: `{"name": "Logs"}` or `{"name": "Logs", "all": true}`

```bash
./microbot-cli inventory drop "Logs"
./microbot-cli inventory drop "Logs" --all
```

### NPCs

#### GET /npcs

| Parameter | Default | Description |
|-----------|---------|-------------|
| `name` | - | Filter by NPC name |
| `maxDistance` | `20` | Max tile distance |
| `limit` | config max | Max results |

```bash
./microbot-cli npcs --name Guard --distance 15
```

```json
{
  "count": 3,
  "total": 3,
  "npcs": [
    {"id": 3010, "index": 42, "name": "Guard", "combatLevel": 21, "healthRatio": 0, "healthScale": 0, "interacting": false, "distance": 5, "position": {"x": 3215, "y": 3219, "plane": 0}}
  ]
}
```

#### POST /npcs/interact

Body: `{"name": "Banker", "action": "Bank"}` or `{"id": 3010, "action": "Attack"}`

```bash
./microbot-cli npcs interact "Banker" "Bank"
./microbot-cli npcs interact --id 3010 "Attack"
```

### Objects

#### GET /objects

| Parameter | Default | Description |
|-----------|---------|-------------|
| `name` | - | Filter by object name |
| `maxDistance` | `20` | Max tile distance |
| `limit` | config max | Max results |

```bash
./microbot-cli objects --name "Oak tree" --distance 10
```

```json
{
  "count": 2,
  "total": 2,
  "objects": [
    {"id": 10820, "name": "Oak tree", "type": "GAME", "reachable": true, "position": {"x": 3205, "y": 3210, "plane": 0}}
  ]
}
```

#### POST /objects/interact

Body: `{"name": "Oak tree", "action": "Chop down"}`

```bash
./microbot-cli objects interact "Oak tree" "Chop down"
```

### Ground Items

#### GET /ground-items

| Parameter | Default | Description |
|-----------|---------|-------------|
| `name` | - | Filter by item name |
| `maxDistance` | `20` | Max tile distance |
| `limit` | config max | Max results |

```bash
./microbot-cli ground-items --name "Dragon bones"
```

```json
{
  "count": 1,
  "total": 1,
  "items": [
    {"id": 536, "name": "Dragon bones", "quantity": 1, "geValue": 2500, "lootable": true, "position": {"x": 3200, "y": 3200, "plane": 0}}
  ]
}
```

#### POST /ground-items/pickup

Body: `{"name": "Dragon bones"}` or `{"id": 536}`

```bash
./microbot-cli ground-items pickup "Dragon bones"
```

### Movement

#### POST /walk

Body: `{"x": 3100, "y": 3500, "plane": 0, "wait": false, "timeout": 30}`

| Field | Default | Description |
|-------|---------|-------------|
| `x`, `y` | required | Destination world coordinates |
| `plane` | `0` | Destination plane |
| `wait` | `false` | If `true`, blocks until the walk arrives or `timeout` elapses. If `false`, returns immediately after kicking the walk off on a background thread. |
| `timeout` | `30` (max `600`) | Seconds to wait when `wait=true` |

Walking is non-blocking by default — long routes used to exceed the CLI's curl timeout and produce broken-pipe errors. Poll `/state` to check the player's position, or pass `--wait` to block.

```bash
./microbot-cli walk 3100 3500
./microbot-cli walk 3100 3500 1
./microbot-cli walk 3100 3500 --wait --timeout 120
```

Non-blocking response:

```json
{
  "destination": {"x": 3100, "y": 3500, "plane": 0},
  "success": true,
  "walking": true,
  "message": "Walk initiated",
  "playerPosition": {"x": 3200, "y": 3400, "plane": 0}
}
```

Blocking response (`wait=true`):

```json
{
  "destination": {"x": 3100, "y": 3500, "plane": 0},
  "success": true,
  "walking": false,
  "state": "ARRIVED",
  "playerPosition": {"x": 3100, "y": 3500, "plane": 0}
}
```

Blocking timeout response:

```json
{
  "destination": {"x": 3100, "y": 3500, "plane": 0},
  "success": false,
  "walking": true,
  "timedOut": true,
  "message": "Walk did not complete within 30s; still in progress",
  "route": {"phase": "READY", "generation": 7, "termination": "TARGET_REACHED", "rawTiles": 412, "walkableTiles": 398, "...": "same as /path/active"},
  "playerPosition": {"x": 3150, "y": 3450, "plane": 0}
}
```

Whenever a blocking walk does not succeed, the response includes `route`: the walker's current route, as returned by `GET /path/active`.

#### GET /path

Plans a route with the walker's pathfinder without moving the player. Use it to see why a walk fails or takes a strange route.

| Parameter | Default | Description |
|-----------|---------|-------------|
| `x`, `y` | required | Destination |
| `plane` | `0` | Destination plane |
| `fromX`, `fromY`, `fromPlane` | player position | Plan from another start tile |
| `bankItems` | walker setting | `true`/`false` to plan with or without items from the bank |
| `full` | `false` | Include every path tile |

```bash
./microbot-cli path 3164 3486
./microbot-cli path 3164 3486 0 --from 3222 3218 0 --full
```

```json
{
  "start": {"x": 3222, "y": 3218, "plane": 0},
  "target": {"x": 3164, "y": 3486, "plane": 0},
  "searchCompleted": true,
  "termination": "TARGET_REACHED",
  "reachesTarget": true,
  "endpoint": {"x": 3164, "y": 3486, "plane": 0},
  "endpointDistanceToTarget": 0,
  "tiles": 289,
  "metrics": {"searchMs": 41, "pathCost": 301, "nodesChecked": 18233, "transportsChecked": 112},
  "transports": [{"from": {"x": 3216, "y": 3219, "plane": 0}, "to": {"x": 3217, "y": 3219, "plane": 0}, "type": "TRANSPORT", "info": "Open Door", "action": "Open", "target": "Door", "objectId": 1543, "teleport": false, "consumable": false}]
}
```

`termination` is one of `TARGET_REACHED`, `SEARCH_EXHAUSTED`, `CUTOFF_REACHED`, `CANCELLED`, `FAILED`. When the target cannot be reached, `endpoint` and `endpointDistanceToTarget` show how close the planner got. The response is `503` while the pathfinder is not initialised and `409` when no start was given and the player position is unknown.

While logged out the planner cannot check transport requirements, so routes that need stairs, doors or teleports can come back `SEARCH_EXHAUSTED` with no tiles. Plan those while logged in.

Planning shares the walker's pathfinder lock, so a `/path` call waits for (and briefly holds up) a walk that is calculating its own route. Avoid polling it while a script is walking.

#### GET /path/active

The route the walker is currently following: `phase` (`ABSENT`, `CALCULATING`, `READY`), start, targets, endpoint, `termination`, tile counts and metrics. `?full=true` adds the walkable path.

```bash
./microbot-cli path active
```

#### GET /tile

What the pathfinder believes about one tile. For each direction, `canMove` shows the static map's answer, the live collision captured from loaded scenes (omitted when that region was never loaded), the `effective` value the pathfinder uses (live wins), and whether the two disagree. `conflicts` lists the directions where they differ: the usual cause of a walker that tries to path through a closed door or gets stuck on a wall that moved. `regionMapped: false` means the static map has no data for the region, which makes every edge read as blocked. While logged in, `objects` lists the objects on that exact tile.

| Parameter | Default | Description |
|-----------|---------|-------------|
| `x`, `y` | required | Tile |
| `plane` | `0` | Plane |

```bash
./microbot-cli tile 3108 3353
```

```json
{
  "tile": {"x": 3108, "y": 3353, "plane": 0},
  "regionMapped": true,
  "blocked": false,
  "conflicts": ["north"],
  "canMove": {
    "north": {"static": true, "live": false, "effective": false, "conflict": true},
    "east": {"static": true, "live": true, "effective": true, "conflict": false},
    "south": {"static": true, "effective": true, "conflict": false},
    "west": {"static": false, "live": false, "effective": false, "conflict": false}
  },
  "liveCollisionEnabled": true,
  "objects": [{"id": 1535, "name": "Door", "type": "WALL", "reachable": true, "position": {"x": 3108, "y": 3353, "plane": 0}}]
}
```

### Banking

#### GET /bank

Returns bank status. If open, includes items.

```bash
./microbot-cli bank
```

#### POST /bank/open

Opens nearest bank and waits up to 5 seconds.

```bash
./microbot-cli bank open
```

#### POST /bank/close

```bash
./microbot-cli bank close
```

#### POST /bank/deposit

Body: `{"all": true}` or `{"name": "Logs"}`

```bash
./microbot-cli bank deposit-all
./microbot-cli bank deposit "Logs"
```

#### POST /bank/withdraw

Body: `{"name": "Pure essence", "quantity": 28}`

Add `"noted": true` to withdraw as notes, or `"noted": false` to switch back to items. Without `noted`, the current bank setting stays. When the bank does not switch mode, the call returns `409` and withdraws nothing.

```bash
./microbot-cli bank withdraw "Pure essence" 28
```

### Dialogue

#### GET /dialogue

```bash
./microbot-cli dialogue
```

```json
{
  "inDialogue": true,
  "hasContinue": false,
  "hasOptions": true,
  "question": "What would you like?",
  "options": ["Buy sword", "Sell items", "Goodbye"]
}
```

#### POST /dialogue/continue

```bash
./microbot-cli dialogue continue
```

#### POST /dialogue/select

Body: `{"option": "Buy sword"}` or `{"index": 1}`

```bash
./microbot-cli dialogue select "Buy sword"
```

### Login

#### GET /login

Returns current login state, active profile, world, and login error detection.

When the client is on the login screen, the response includes `loginIndex` and `loginError` (if an error is detected). This lets callers detect issues like non-member accounts on members worlds, bans, and auth failures without polling the game state manually.

```bash
./microbot-cli login
```

**Normal login screen (no error):**

```json
{
  "loggedIn": false,
  "gameState": "LOGIN_SCREEN",
  "loginAttemptActive": false,
  "loginIndex": 0,
  "activeProfile": {
    "name": "player@email.com",
    "isMember": true,
    "selectedWorld": 360
  },
  "currentWorld": 360
}
```

**Non-member on members world (loginIndex 34):**

```json
{
  "loggedIn": false,
  "gameState": "LOGIN_SCREEN",
  "loginIndex": 34,
  "loginError": "Non-member account cannot login to members world",
  "currentWorld": 360
}
```

**Logged in:**

```json
{
  "loggedIn": true,
  "gameState": "LOGGED_IN",
  "loginAttemptActive": false,
  "hopsAvailable": 372,
  "nextHopInMs": 0,
  "loginDurationMs": 120000,
  "activeProfile": {
    "name": "player@email.com",
    "isMember": true,
    "selectedWorld": 360
  },
  "currentWorld": 360
}
```

**Login error codes:**

| loginIndex | loginError | Description |
|------------|------------|-------------|
| 3 | Wrong username or password | Wrong username/password |
| 4 | Authenticator code needed | The account needs an authenticator code |
| 14 | Account is banned | Account has been banned |
| 24 | Disconnected from server | Connection lost |
| 34 | Non-member account cannot login to members world | F2P account on P2P world |

`loginIndex` and `loginError` are only present when `gameState` is `LOGIN_SCREEN`. When logged in, these fields are omitted.

`hopsAvailable` and `nextHopInMs` come from the world hop limiter (`HopBudget`). They are present whenever "Pace world hops" is enabled in the Microbot settings. `nextHopInMs` is how long `Microbot.hopToWorld` would wait right now, and is 0 while the allowance is above the login reserve.

#### POST /login

Triggers a login using the active profile. **Blocks by default** until the account is ready to play (logged in, past the welcome screen, and steady for 3 s) or the login has a definite answer. With `wait` (the default), an already logged-in client is still checked: while the request waits, it clicks the welcome screen's "Click here to play" itself (not while scripts are paused or the mouse/keyboard is in use), unless a running script has a fresh heartbeat, in which case that script clears it.

**Request body parameters:**

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `world` | number | - | Target world (omit for profile default) |
| `wait` | boolean | `true` | Block until login resolves. Set `false` for fire-and-forget. |
| `timeout` | number | `30` | Max seconds to wait (max 120) |

**Examples:**

```bash
# Block until logged in (default, up to 30s)
curl -X POST -H 'Content-Type: application/json' \
  -d '{"world": 360}' http://127.0.0.1:8081/login

# Block with custom timeout
curl -X POST -H 'Content-Type: application/json' \
  -d '{"world": 360, "timeout": 60}' http://127.0.0.1:8081/login

# Fire and forget (returns immediately)
curl -X POST -H 'Content-Type: application/json' \
  -d '{"wait": false}' http://127.0.0.1:8081/login
```

```bash
./microbot-cli login now --world 360
./microbot-cli login now --world 360 --timeout 120
```

**Success response:**

```json
{
  "success": true,
  "message": "Logged in",
  "outcome": "READY",
  "retryable": false,
  "currentWorld": 360,
  "elapsedMs": 8400
}
```

**Failure response:**

```json
{
  "success": false,
  "message": "members world",
  "outcome": "MEMBERS_WORLD",
  "retryable": true,
  "currentWorld": 360,
  "elapsedMs": 4200,
  "loginIndex": 34,
  "loginError": "Non-member account cannot login to members world"
}
```

Branch on `outcome`, not on `message`. Every waited reply carries `success`, `message`, `outcome`, `retryable`, `currentWorld` and `elapsedMs`, whatever its status code. `retryable` says whether trying again can help. `loginIndex` and `loginError` are present when the login screen index is known.

| Status | Outcomes |
|--------|----------|
| 200 | `READY` |
| 401 | `TIMED_OUT`, `SESSION_EXPIRED`, `BAD_CREDENTIALS`, `AUTHENTICATOR_REQUIRED`, `BANNED`, `MEMBERS_WORLD`, `DISCONNECTED` |
| 409 | `BUSY`, `PAUSED`, `WRONG_WORLD`; also `ERROR` with the message `"The active profile changed while the login was waiting"` when the active profile changed while the request waited (before the login completed): select the intended profile and retry |
| 400 | `WORLD_NOT_ALLOWED`, `NO_PROFILE` |
| 429 | `LOCKED_OUT` (with `loginCooldownMs`) |
| 500 | `ERROR` (message `"Login failed - see the client log"` when an exception was thrown) |

**World refusal:** while the world list has not loaded yet, a request naming a `world` answers 500 `ERROR` (retryable). Once it has loaded, a `world` that is not in the world list, or a members world for an account whose saved reading was itself free-to-play (0 credit days and not a member; a member whose saved days counted down to 0 is not refused), is refused with 400 `WORLD_NOT_ALLOWED` before anything is clicked. An account whose membership was never recorded may try a members world; if the game answers that it is a members world (`MEMBERS_WORLD`), the profile is recorded as free-to-play, so the next members-world request is refused up front.

**`wait: false` is unchanged:** it submits once and answers at once: 200 `"Login initiated (not waiting for result)"` or `"Already logged in"`, 409 for a login already in progress, paused scripts or held input, or a changed profile, 401 for a stopped profile, 429 during the login cooldown, 400 when the login was rejected. It carries no `outcome` except on the 401.

**Paused or stopped:** while the user has paused scripts or is using the mouse or keyboard, a waiting `POST /login` presses nothing and answers 409 `PAUSED` ("Login not started: ...") if they stayed busy until the timeout, and also 409 `PAUSED` ("Login not started") if the timeout ran out on the login screen before anything could be submitted; `wait: false` answers 409 at once. After a login failure only a person can fix (expired session, wrong password, authenticator, ban), automatic logins stop for that profile and `POST /login` answers 401 with `"outcome"` (e.g. `"BAD_CREDENTIALS"`) until the account is fixed and Load profile is pressed in the Microbot profile panel.

**AutoLogin hold:** a waiting `POST /login` that starts logged out asks AutoLogin to stand aside while it works. When the wait ends without `READY` it lifts that hold again.

**No answer:** once the login was submitted, a return to the plain login screen with no answer (the game never replied) answers 401 `TIMED_OUT` ("Login got no answer - back on the login screen") at once instead of running out the timeout.

**Auto-dismiss on retry:** When a login fails (e.g., non-member on members world), the game shows an error dialog that blocks further attempts. On the next `POST /login` call, `LoginManager` automatically dismisses the error dialog before submitting the new credentials — no manual intervention needed. This means you can immediately retry with a different world:

```bash
# First attempt — fails with loginIndex 34
curl -X POST -d '{"world":461,"timeout":30}' http://127.0.0.1:8081/login
# → 401 {"success":false,"outcome":"MEMBERS_WORLD","loginIndex":34,"loginError":"Non-member account..."}

# Retry — error dialog dismissed automatically, logs into F2P world
curl -X POST -d '{"world":383,"timeout":30}' http://127.0.0.1:8081/login
# → {"success":true,"message":"Logged in","outcome":"READY","currentWorld":383,...}
```

### Profiles

#### GET /profiles

Lists all non-internal profiles with their active indicator, membership status, and world selection.

```bash
curl http://127.0.0.1:8081/profiles
```

```json
{
  "count": 2,
  "activeProfile": "player@email.com",
  "profiles": [
    {
      "name": "player@email.com",
      "isMember": true,
      "selectedWorld": "random-members",
      "active": true
    },
    {
      "name": "alt-account@email.com",
      "isMember": false,
      "selectedWorld": 383,
      "active": false
    }
  ]
}
```

The `selectedWorld` field shows: `"auto"` (null — use fallback logic), `"random-members"` (-1), `"random-f2p"` (-2), or a specific world number.

#### POST /profiles

Switch the active profile. The switched profile will be used by the next `POST /login`.

| Field | Type | Required | Description |
|-------|------|----------|-------------|
| `name` | string | Yes | Profile name (case-insensitive exact match) |

```bash
# Switch profile
curl -X POST -H "Content-Type: application/json" \
  -d '{"name":"alt-account@email.com"}' \
  http://127.0.0.1:8081/profiles
```

```json
{
  "success": true,
  "message": "Switched to profile 'alt-account@email.com'",
  "profile": {
    "name": "alt-account@email.com",
    "isMember": false,
    "selectedWorld": 383,
    "active": true
  }
}
```

**Error responses:**
- `400` — Missing or blank `name` field
- `404` — No profile matches the given name (response includes `available` list)
- `503` — Profile system not initialized

### Grand Exchange

No endpoint walks. Writes open the Grand Exchange when a clerk is in reach and return `409` with `"errorCode": "not_at_exchange"` otherwise; walk there first with `POST /walk`. GE and bank writes share one lock: only one runs at a time, and a second one returns `409` (`"errorCode": "busy"`) while the first is running. The lock does not cover the player or running scripts. Every write returns the current `open` and `offers`; a failed write returns `409` with `"success": false`, an `error`, and usually an `errorCode`. Invalid input returns `400` before anything is clicked. Slots are numbered 1-8 as in `GET /ge`; they are addresses, not order IDs, and get reused.

| Endpoint | Body | Effect |
|----------|------|--------|
| `GET /ge` | - | Offers: `slot`, `item`, `itemId`, `state`, `price`, `done`, `total`, `spent`. `offers` is omitted from the JSON when the client has not loaded them |
| `POST /ge/open` | `{}` | Open the Grand Exchange and verify that it opened |
| `POST /ge/buy` | `{"name" or "itemId", "quantity", "price"}` | Place a verified buy offer |
| `POST /ge/sell` | `{"name" or "itemId", "quantity", "price"}` | Place a verified sell offer from the inventory (noted or unnoted) |
| `POST /ge/abort` | `{"slot"}` or `{"name"}`, optional `expectedOffer` | Cancel one offer. **Does not collect** |
| `POST /ge/collect` | `{"toBank"}`, or `{"slot", "toBank", "noted"}`, optional `expectedOffer` | Collect everything, or one slot |
| `POST /ge/close` | `{}` | Close the Grand Exchange interface |

#### Buy and sell

`name` must match exactly (case-insensitive). `itemId` may be used instead, and a noted ID resolves to its unnoted item. If both are given they must name the same item. Untradeable, unknown and ambiguous items return `400`.

Before opening an offer the server reads the inventory and checks it covers the offer. Only the inventory counts: bank holdings and coins or items in GE offers do not, and nothing is withdrawn, collected or resized for you.

- Buy needs `quantity * price` coins. Otherwise: `409`, `"errorCode": "insufficient_funds"`, with `itemId` (995), `required` and `available`.
- Sell needs `quantity` of the item, noted and unnoted counted together. Otherwise: `409`, `"errorCode": "insufficient_items"`, with `itemId`, `required` and `available`.
- Every slot in use: `409`, `"errorCode": "no_free_slot"`. Collect or abort an offer first.

Before Confirm is clicked the setup screen must show the requested item, side, quantity and price. On a mismatch the setup is abandoned. After Confirm the server waits up to 5 s for a matching offer in a slot that was empty or held a different finished offer before. The response's `outcome` is:

| `outcome` | HTTP | Meaning |
|-----------|------|---------|
| `submitted` | 200 | The offer was observed; `offer` is its state, including any immediate fill |
| `not_submitted` | 409 | `setup_failed`: Confirm was never clicked, so no offer was placed |
| `unknown` | 409 | `unverified`: Confirm was clicked but no offer was observed. Check `GET /ge` before retrying |

#### Abort (cancel only)

`{"slot": 3}` targets a slot. `{"name": "Gold bar"}` still works but returns `409` `ambiguous_offer` when several offers share the name. Empty slots return `409` `empty_slot`. An offer that is already finished or cancelled is reported with `"outcome": "already_terminal"` and is not touched. Otherwise one abort click is sent and the offer's state is read back:

| `outcome` | HTTP | Meaning |
|-----------|------|---------|
| `cancelled` | 200 | Offer is `CANCELLED_BUY`/`CANCELLED_SELL`. `after.done`/`after.spent` are what filled before the cancel |
| `completed` | 200 | It filled before the cancel took effect |
| `not_cancelled` | 409 | Nothing was clicked (`ui_unavailable`) |
| `unknown` | 409 | Clicked, still active (`unverified`), or the slot changed (`offer_changed`) |

The response includes `before` and `after` offer objects (`after` is omitted when the slot is empty). The offer stays in its slot until it is collected. Abort needs no free inventory space.

**Migration:** `abort` used to collect every offer to the bank. It now only cancels. To keep the old result, call `POST /ge/abort` and then `POST /ge/collect` (`{"slot": N}` for just that offer, or `{}` for everything). `microbot-cli ge abort` changed the same way.

#### Collect

| Body | Effect |
|------|--------|
| `{}` or `{"toBank": true}` | Collect all to the bank with the "Collect to bank" button |
| `{"toBank": false}` | Collect all to the inventory |
| `{"slot": 3, "toBank": true}` | Collect everything slot 3 holds to the bank |
| `{"slot": 3, "toBank": false, "noted": true}` | Collect slot 3 to the inventory as notes |
| `{"slot": 3, "toBank": false, "noted": false}` | Collect slot 3 to the inventory as items |

Bulk collection keeps its request forms and its `409` (`inventory_full`) when the inventory is full, and is now verified. It does not click when nothing is collectable (`"outcome": "nothing_to_collect"`). After the click, every finished offer (bought, sold or cancelled) must leave its slot within 5 s, or the response is `409` `unknown` (`unverified`) listing the `remaining` slots. Inventory collection also reports `received` (item ID and quantity change), but only as information, since a change can't be attributed to one slot. Partly filled active offers are listed in `partial` and `unverified`. Their collection is not visible in offer state, so whenever any were present the response is `409` `unknown` (`unverified`), even if every finished offer was cleared. The response also includes `before` and `cleared`. **Prefer slot collection**: it verifies each box and attributes proceeds to one offer.

**Migration:** bulk collection now returns `409` `unknown` (CLI exit code 1) while any partly filled offer is active, because those proceeds can't be verified. Collect such offers with `{"slot": N}`.

Slot collection opens the offer and collects each box it shows (items and coins), including from a partly filled offer that is still active. It does not cancel the rest of the offer. Without `noted` the client's usual choice is kept (one item unnoted, more noted). `noted` only applies to noteable items. Stackable or unnoteable items, such as coins and arrows, are always collected as they are. If the requested form is not offered, the server returns `409` `form_unavailable` and clicks nothing. Free inventory space is checked for every box before the first click (`insufficient_inventory_space`). A failed slot collection never falls back to collecting everything. `noted` with a bank destination or without `slot` returns `400`.

The response has `outcome` (`collected`, `not_collected` when nothing was clicked, or `unknown`), `destination`, `before`, `after` and `collected`. `collected` lists each box: `itemId`, `quantity`, `action`, `receivedId` for the inventory, and `verified`. `before.done` and `before.spent` record the offer's cumulative counters before collection could clear them. `spent` is raw coins exchanged, before any GE tax is accounted for. A box collected to the bank counts as verified only on evidence: a finished offer left its slot, or the box emptied while the player is logged in and the same offer's details screen is still shown. A closed screen or a disconnect gives `unknown`. Other `errorCode`s: `nothing_to_collect`, `offer_changed`, `ui_unavailable`, `unverified`.

#### expectedOffer

`abort` and slot `collect` accept `"expectedOffer"`, an object with any of the `GET /ge` fields (`slot`, `item`, `itemId`, `state`, `price`, `done`, `total`, `spent`). Each field given must equal the fresh observation, or the request returns `409` `offer_changed` without acting. Unknown fields return `400`. Passing the object from `GET /ge` back unchanged guards against the slot having been reused or filled further. The guard is checked again against the live offer just before every click (abort, opening the details screen, and each collection box), so a fill that arrives while the screen opens stops the request with `offer_changed`. If no click had been sent, the outcome is `not_cancelled` or `not_collected`, otherwise `unknown`.

### Plugin Hub

Installs and removes plugins from the Microbot Plugin Hub, the same way the Plugin Hub panel does. A plugin that is installed is loaded but not started; start it with `POST /scripts/start`.

#### GET /plugins

Lists Plugin Hub entries.

| Param | Default | Description |
|-------|---------|-------------|
| `q` | - | Case-insensitive match on internal name, display name or description |
| `installed` | `false` | `true` returns only plugins loaded in this client |
| `limit` | config max | Max results |
| `offset` | `0` | Skip first N results |

```json
{
  "count": 1, "total": 1, "offset": 0, "limit": 200,
  "plugins": [
    {"internalName": "AutoMiner", "name": "Auto Miner", "description": "...", "latestVersion": "2.0.0",
     "installedVersion": null, "loaded": false, "health": "Health not reported", "installable": true}
  ]
}
```

#### POST /plugins/install

Downloads and loads a plugin, and waits for the result. When the plugin is loaded at another version, it is reinstalled at the requested version.

Body: `{"name": "AutoMiner", "version": "2.0.0", "timeout": 60}`. `name` accepts the internal name or the display name. `version` defaults to the latest Hub version and must be one of the manifest's available versions (`400` otherwise). `timeout` is in seconds (max 300).

| Status | Meaning |
|--------|---------|
| `200` | Plugin is loaded. The body is the plugin entry from `GET /plugins` |
| `202` | Still running when `timeout` elapsed. Poll `GET /plugins?q=<name>` until `loaded` is `true` and `installedVersion` equals the requested version; the old version can still be loaded while an update runs |
| `400` | No Plugin Hub entry with that name |
| `409` | Health blocks the install (disabled upstream, broken version, or needs a newer client); the plugin is loaded from outside the Plugin Hub (a dev build or sideloaded jar), so nothing was changed; or another install or removal is still running |
| `502` | Download or load failed; the client log has the cause |

#### POST /plugins/remove

Stops, unloads and deletes a plugin. Body: `{"name": "AutoMiner", "timeout": 60}`. Returns `404` when the plugin is not installed, and `409` when it is loaded from outside the Plugin Hub (nothing is deleted), when it is still loaded afterwards, or when another install or removal is still running.

### Script Lifecycle

The examples below use the Microbot-Hub `ExamplePlugin` (`net.runelite.client.plugins.microbot.example`); it is no longer bundled with the client.

#### GET /scripts

Lists all microbot plugins with their active/enabled status.

```bash
curl http://127.0.0.1:8081/scripts
```

```json
{
  "count": 12,
  "scripts": [
    {"name": "Micro Guard Killer", "className": "net.runelite.client.plugins.microbot.guardkiller.GuardKillerPlugin", "active": false, "enabled": false},
    {"name": "Micro Example", "className": "net.runelite.client.plugins.microbot.example.ExamplePlugin", "active": true, "enabled": true}
  ]
}
```

#### POST /scripts/start

Starts a plugin by fully qualified class name or display name.

Body: `{"className": "net.runelite.client.plugins.microbot.example.ExamplePlugin"}` or `{"name": "Example"}`

```bash
curl -X POST -H 'Content-Type: application/json' \
  -d '{"className":"net.runelite.client.plugins.microbot.example.ExamplePlugin"}' \
  http://127.0.0.1:8081/scripts/start
```

```json
{
  "success": true,
  "name": "Micro Example",
  "className": "net.runelite.client.plugins.microbot.example.ExamplePlugin",
  "status": "RUNNING",
  "startedAt": "2026-04-06T12:00:00Z"
}
```

#### POST /scripts/stop

Stops a running plugin.

Body: `{"className": "..."}` or `{"name": "..."}`

```bash
curl -X POST -H 'Content-Type: application/json' \
  -d '{"className":"net.runelite.client.plugins.microbot.example.ExamplePlugin"}' \
  http://127.0.0.1:8081/scripts/stop
```

```json
{"success": true, "className": "net.runelite.client.plugins.microbot.example.ExamplePlugin", "status": "STOPPED"}
```

#### GET /scripts/health

Heartbeats of running `Script` loops. Without parameters it lists every script. With `className` or `name`, a plugin resolves to the `Script` classes in its package. A script class is matched exactly.

Each entry has `loopCount`, `lastHeartbeatAt` and `stalledMs`. When an `ERROR` was logged from the script's package (by its logger, or with one of its classes in the stack), `lastError` holds the most recent one plus `recentCount`. That also shows on `NO_HEARTBEAT`, so a script that crashed before its first loop is visible.

```bash
./microbot-cli scripts health --class "com.example.MyPlugin"
```

#### GET /scripts/status

Gets detailed status of a specific plugin, including runtime.

| Parameter | Description |
|-----------|-------------|
| `className` | Fully qualified class name |
| `name` | Display name (partial, case-insensitive) |

```bash
curl 'http://127.0.0.1:8081/scripts/status?className=net.runelite.client.plugins.microbot.example.ExamplePlugin'
```

```json
{
  "name": "Micro Example",
  "className": "net.runelite.client.plugins.microbot.example.ExamplePlugin",
  "active": true,
  "status": "RUNNING",
  "startedAt": "2026-04-06T12:00:00Z",
  "runtimeMs": 45000
}
```

#### POST /scripts/pause and /scripts/resume

Pause or resume every script loop (`Microbot.pauseAllScripts`) without stopping any plugin, for example to inspect a running script's state with `/observe` while it holds still. `/state` and `/observe` report the flag as `scriptsPaused`.

```bash
./microbot-cli scripts pause
./microbot-cli scripts resume
```

```json
{"success": true, "scriptsPaused": true}
```

#### POST /scripts/results

Submits test results from a script or test harness. Results are stored in-memory and can be retrieved via GET.

Body: `{"className": "...", "passed": true, "details": {...}}`

```bash
curl -X POST -H 'Content-Type: application/json' \
  -d '{"className":"com.hub.MyPlugin","passed":true,"kills":10}' \
  http://127.0.0.1:8081/scripts/results
```

Scripts running inside the JVM can also submit results directly via Java:

```java
import net.runelite.client.plugins.microbot.agentserver.handler.ScriptResultStore;

ScriptResultStore.submit("com.hub.MyPlugin", Map.of("passed", true, "kills", 10));
```

#### GET /scripts/results

Retrieves stored test results for a plugin.

| Parameter | Description |
|-----------|-------------|
| `className` | Fully qualified class name |
| `name` | Display name (partial, case-insensitive) |

```bash
curl 'http://127.0.0.1:8081/scripts/results?className=com.hub.MyPlugin'
```

```json
{
  "className": "com.hub.MyPlugin",
  "count": 1,
  "results": [
    {"passed": true, "kills": 10, "timestamp": "2026-04-06T12:00:45Z"}
  ]
}
```

## Handler Architecture

Adding a new endpoint requires one file:

```java
public class MyHandler extends AgentHandler {
    public MyHandler(Gson gson) { super(gson); }

    @Override
    public String getPath() { return "/my-endpoint"; }

    @Override
    protected void handleRequest(HttpExchange exchange) throws IOException {
        requireGet(exchange);  // or requirePost
        // your logic
        sendJson(exchange, 200, result);
    }
}
```

Then register in `AgentServerPlugin.startUp()`:

```java
handlers.add(new MyHandler(gson));
```

The `AgentHandler` base class provides: `sendJson()`, `parseQuery()`, `readJsonBody()`, `errorResponse()`, `paginate()`, `getIntParam()`, `getSubPath()`, CORS headers, and try/catch wrapping.

## File Reference

| File | Purpose |
|------|---------|
| `agentserver/AgentServerPlugin.java` | Plugin lifecycle, handler registration, token file, stealth bind, chat capture |
| `agentserver/AgentServerConfig.java` | Port, max results, token, stealth bind, bind mode |
| `agentserver/handler/AgentHandler.java` | Base class: auth, JSON, query/body parsing, errors |
| `agentserver/handler/WidgetListHandler.java` | `GET /widgets/list` |
| `agentserver/handler/WidgetSearchHandler.java` | `GET /widgets/search` |
| `agentserver/handler/WidgetDescribeHandler.java` | `GET /widgets/describe` |
| `agentserver/handler/WidgetClickHandler.java` | `POST /widgets/click` |
| `agentserver/handler/WidgetInvokeHandler.java` | `POST /widgets/invoke` |
| `agentserver/handler/StateHandler.java` | `GET /state` |
| `agentserver/handler/ObserveHandler.java` | `GET /observe` |
| `agentserver/handler/CatalogHandler.java` | `GET /` and JSON 404 for unknown paths |
| `agentserver/handler/AgentTrace.java` | Optional request trace to `~/.runelite/agent-trace.jsonl` |
| `agentserver/handler/AgentLogs.java` | Recent chat, menu clicks, var changes and errors |
| `agentserver/handler/RecentLog.java` | Bounded, cursor-addressed buffer used by `AgentLogs` |
| `agentserver/handler/VarChangesHandler.java` | `GET /var-changes` |
| `agentserver/handler/TileHandler.java` | `GET /tile` |
| `agentserver/handler/PluginHubHandler.java` | `/plugins` endpoints |
| `agentserver/handler/GrandExchangeHandler.java` | `/ge` endpoints |
| `agentserver/handler/SkillsHandler.java` | `GET /skills` |
| `agentserver/handler/VarbitHandler.java` | `GET /varbit` |
| `agentserver/handler/VarpHandler.java` | `GET /varp` |
| `agentserver/handler/InventoryHandler.java` | `/inventory` endpoints |
| `agentserver/handler/NpcHandler.java` | `/npcs` endpoints |
| `agentserver/handler/ObjectHandler.java` | `/objects` endpoints |
| `agentserver/handler/GroundItemHandler.java` | `/ground-items` endpoints |
| `agentserver/handler/WalkHandler.java` | `POST /walk` |
| `agentserver/handler/PathHandler.java` | `GET /path`, `GET /path/active` |
| `agentserver/handler/BankHandler.java` | `/bank` endpoints |
| `agentserver/handler/DialogueHandler.java` | `/dialogue` endpoints |
| `agentserver/handler/KeyboardHandler.java` | `POST /keyboard` |
| `agentserver/handler/SettingsHandler.java` | `/settings` endpoints |
| `agentserver/handler/ScreenshotHandler.java` | `GET /screenshot` |
| `agentserver/handler/LoginHandler.java` | `/login` endpoints |
| `agentserver/handler/LogoutHandler.java` | `POST /logout` |
| `agentserver/handler/ProfileHandler.java` | `/profiles` endpoints |
| `agentserver/handler/ScriptHandler.java` | `/scripts` endpoints |
| `agentserver/handler/ScriptSession.java` | Script execution session tracking |
| `agentserver/handler/ScriptResultStore.java` | Static result store (Java API + HTTP) |
| `agentserver/handler/ScriptHeartbeatRegistry.java` | Script loop heartbeats for `/scripts/health` |
| `agentserver/handler/DynamicScriptDeployHandler.java` | `/scripts/deploy` endpoints |
| `agentserver/handler/StateMachineDebugHandler.java` | `GET /debug/snapshot` |
| `agentserver/handler/QuestHelperHandler.java` | `/quest-helper` endpoints |
| `agentserver/scripting/*` | Compile, class-load and start deployed scripts |
| `agentserver/uds/*` | HTTP/1.1 over a Unix domain socket |
| `util/widget/Rs2WidgetInspector.java` | Widget tree inspection logic |
| `microbot-cli` (repo root) | Bash CLI wrapper |

## Error Handling

All errors return JSON:

```json
{"error": "Missing required parameter: q"}
```

| HTTP Status | Meaning |
|-------------|---------|
| 200 | Success |
| 400 | Bad request (missing/invalid parameters) |
| 404 | Unknown endpoint or sub-path (an unknown top-level path lists the valid endpoints) |
| 405 | Wrong HTTP method |
| 500 | Internal server error |

Widget click failures include a `reason` field:
```json
{"clicked": false, "reason": "Widget not found or not visible", "groupId": 134, "childId": 42}
```

NPC/object/item interaction failures include a `reason` field:
```json
{"success": false, "reason": "NPC not found"}
```

## Security

- **Local only.** TCP mode binds to `127.0.0.1`. UDS mode creates `~/.runelite/agent/agent.sock` with `rw-------` and restricts the `~/.runelite/agent` directory to its owner.
- **Trace file.** With *Trace requests* on, each request's method, path and query string, status, duration and body field names go to `~/.runelite/agent-trace.jsonl`, created `rw-------`. Body values (typed text, config values, script source, the token) are never written, but query strings are, so names you search for appear in it. Turning the setting off deletes the file and its `.1` rotation.
- **Token.** Every request needs `X-Agent-Token`. The token is generated on first start, kept in the plugin config and written to `~/.runelite/.agent-token` (`rw-------`) by the client whose server is running; that client deletes it when its server stops. A second client that could not bind leaves the file alone. Clear the token in the plugin settings to rotate it.
- **Browser and DNS-rebinding protection.** Requests with an `Origin` header, or a `Host` other than `127.0.0.1`, `localhost` or `[::1]`, are rejected.
- **Opaque failures.** Every pre-auth rejection returns the same plain `404 Not Found` as a missing endpoint, so the API cannot be discovered without the token.
- **Code execution.** `/scripts/deploy` compiles and runs Java from a local directory. Anyone holding the token can run code in the client.
