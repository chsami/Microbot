# Rs2Cannon Class Documentation

## [Back](development.md)

## Overview
The `Rs2Cannon` class provides utility methods for interacting with the Dwarf Multicannon, including refilling and repairing it.

## Methods

### `refill`
- **Signature**: `public static boolean refill()`
- **Description**: Refills the cannon with a random amount of cannonballs (between 10 and 15) if the current ammo count is low.

### `refill`
- **Signature**: `public static boolean refill(int cannonRefillAmount)`
- **Description**: Reloads your own cannon when the loaded ammo is at or below `cannonRefillAmount`. Needs at least 15 cannonballs in the inventory. Clicks Fire, waits for any walk to the cannon to end, then returns true only if the ammo count rises within 3 seconds (or on one re-check right after), and clicks Fire again to start the cannon. Scripts stay paused while it waits. Returns false if there are too few cannonballs, the ammo is above the threshold, no owned cannon is nearby, the Fire click did not go through (it returns at once, without the 3-second wait), or the load was not seen (the reload is not confirmed and a line is logged).

### `repair`
- **Signature**: `public static boolean repair()`
- **Description**: Repairs a broken multicannon. Finds the broken cannon object and interacts with it using the "Repair" option.

### `getAmmo`
- **Signature**: `public static int getAmmo()`
- **Description**: Cannonballs loaded (`VarPlayerID.ROCKTHROWER`). Reads through the var cache. While logged out or hopping the value may be 0 or stale; check `Microbot.isLoggedIn()` if that matters.

### `isPlaced`
- **Signature**: `public static boolean isPlaced()`
- **Description**: True when the cannon is fully placed (`VarPlayerID.DROPCANNON == 4`).

### `isDecayed`
- **Signature**: `public static boolean isDecayed()`
- **Description**: True when the cannon has decayed (`VarbitID.MCANNON_DECAYED == 1`).

### `getCannonPosition`
- **Signature**: `public static WorldPoint getCannonPosition()`
- **Description**: Last cannon set-up spot (south-west anchor of the 3x3 base). The game keeps it after the cannon is picked up, so it is only meaningful while `isPlaced()` is true or the cannon is broken. Null when the value is `<= 0`.

`refill` pauses all scripts while it reloads the cannon and resumes them afterwards, even if the refill fails. If another utility or a break had already paused scripts, refill leaves that pause in place.
