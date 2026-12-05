# Microbot Rewards in the client

Microbot Rewards is a Duolingo-style daily habit loop shared by the dashboard, the Emulator, the Loader and this client: a daily goal in **Sparks**, a streak with a flame that grows, three daily quests that pay chests, **Prisms** to spend, leagues and celebrations. The Microbot API owns every number; the client only sends what you did and shows what the API answers. The wire contract is the API's `docs/rewards.md` (Microbot-Api).

Say you open the client after work with a 6-day streak. Under **Microbot Cloud** at the bottom of the Microbot panel there is a Rewards card: a small flame, "6-day streak", your Prisms and a goal bar at 0/40. You click it: the **Rewards** panel (a flame button in the sidebar) opens with your flame, today's quests and chests, and that click is your check-in (+5 Sparks). You switch Woodcutting on in the Installed list: that is a manual start (+5 Sparks, quest progress). Later the goal fills; while you watch the game, a card springs up over it, "Daily goal met", with confetti and Bit cheering.

## What you see

- **Rewards card** in Microbot Cloud (`RewardsSection`): flame, streak, Prisms, the daily goal bar, a dot while a chest waits and an amber border when the streak is at risk after 20:00. A click opens the Rewards panel.
- **Rewards panel** (sidebar, `RewardsPanel`): the animated streak flame with your streak, longest streak and freezes, Prisms, Bit, the daily goal bar with a "2x Sparks" chip while a boost runs, the three quests, **Open chest**, a repair card while a broken streak can be repaired with Prisms (and the free earn-back while it is available), your league line (pace-setters are labelled as not real users), the monthly challenge and **Open Rewards hub** (the dashboard's `/rewards`). Settings: celebrations, sounds and the in-game chip.
- **Celebrations over the game** (`CelebrationOverlay`): one at a time, highest priority first, drawn from `rewards-tokens.json` (colours, easings, durations, particle counts, the flame, prism, Bit, chest and shield geometry).
- **Chip** (off by default): a small pill top-right of the game with the flame, streak, Prisms, a goal arc and a chest dot.

The card, panel and chip appear only while the API has rewards on for your account (`enabled: true`); otherwise the client hides them and asks again after an hour.

## When celebrations play

| situation | what you get |
|---|---|
| Celebrations **Full**, client focused, no script running | the full animation |
| a script is running | a small note at the top instead |
| two frames of ours over 20 ms | a still card |
| Celebrations **Reduced** | a calm card, no particles or shake |
| Celebrations **Off** | nothing; counters still update and an opened chest still shows its result |
| client not focused or the canvas hidden | nothing yet; it waits, and another surface acknowledging it clears it |
| more than 3 in a row | the rest become one "+N more rewards" note |
| you click the game 1.2 s or more into one | it ends there (the click still reaches the game) |

A celebration lasts at most 4 s. With nothing queued the overlay's `render` returns at once without allocating. Sounds are synthesized and off by default.

## What the client sends

Events go to `POST /api/rewards/events` with `source: "client"` and the client link token (`X-Microbot-Client-Token`). Nothing is sent while the client is not linked to a dashboard account, with telemetry disabled, in test mode (`-Dmicrobot.test.mode=true`) or with `-Dmicrobot.rewards=off`.

| event | when | key |
|---|---|---|
| `checkin` | the first click in the Rewards panel or on the Rewards card on a local day | `checkin` |
| `script.manual_start` | you switched a plugin on with your own mouse or key in the Installed list or its settings, and one of its scripts started within 60 s; never a dashboard, agent server, CLI, scheduler or startup start | `run:<uuid>:manual` |
| `osrs.quest_complete` | the game message "Congratulations, you've completed a quest: ..." | `osrs:quest:<acct12>:<quest slug>` (same key as the Loader) |

Events wait in an outbox (`~/.runelite/microbot/rewards-outbox.json`, at most 200) until the API answers each one; a retry reuses the key, time and payload. The client polls `GET /state` right after you link it in Microbot Cloud, every 2 minutes while the panel shows or a celebration waits, every 10 minutes otherwise, and honours `Retry-After`.

## Settings and flags

The panel's Settings has **Turn Microbot Rewards off**: the card shrinks to "Rewards are off · click to turn on", the panel and chip go away and nothing more is sent until you click the card. Config group `microbotrewards`: `rewardsEnabled`, `rewardsCelebrations` (`FULL`, `REDUCED`, `OFF`), `rewardsOverlay` (the chip, off), `rewardsSound` (off). `-Dmicrobot.rewards=off` turns it off for that run; `-Dmicrobot.rewards.hub=<url>` changes the hub link.

## Code

`runelite-client/src/main/java/net/runelite/client/plugins/microbot/rewards/`, ported from the Loader's `platform/.../rewards/`: `RewardsPlugin` (hidden, always on), `RewardsApi` (OkHttp, link token), `RewardsOutbox`, `RewardsKeys`, `RewardsState`, `Celebration`, `CelebrationQueue`, `CelebrationOverlay`, `CelebrationScene`, `CelebrationText`, `Particles`, `RewardsArt`, `SvgPath`, `Ease`, `RewardsTokens` (+ `rewards-tokens.json`), `RewardsSounds`, `RewardsPanel`, `RewardsSection`, `RewardsChipOverlay`, `RewardsConfig`, `ManualStarts` (hooked into the plugin toggles). Tests: `./gradlew :client:runUnitTests --tests '*rewards*'`.
