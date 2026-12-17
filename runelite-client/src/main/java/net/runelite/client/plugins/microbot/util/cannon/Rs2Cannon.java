package net.runelite.client.plugins.microbot.util.cannon;

import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Constants;
import net.runelite.api.ObjectID;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.api.tileobject.models.Rs2TileObjectModel;
import net.runelite.client.plugins.microbot.api.tileobject.models.TileObjectType;
import net.runelite.client.plugins.microbot.util.inventory.Rs2Inventory;
import net.runelite.client.plugins.microbot.util.math.Rs2Random;
import net.runelite.client.plugins.microbot.util.player.Rs2Player;

import static net.runelite.client.plugins.microbot.util.Global.sleepUntil;

@Slf4j
public class Rs2Cannon {

    public static boolean repair() {
        Rs2TileObjectModel brokenCannon = nearestCannon(ObjectID.BROKEN_MULTICANNON_14916, ObjectID.BROKEN_MULTICANNON_43028);

        if (brokenCannon == null) return false;

        if (!isOwnedCannon(brokenCannon)) return false;

        Microbot.status = "Repairing Cannon";

        brokenCannon.click("Repair");
        return true;
    }

    public static boolean refill() {
        return refill(Rs2Random.between(10, 15));
    }

    public static boolean refill(int cannonRefillAmount) {
        if (!Rs2Inventory.hasItemAmount("cannonball", 15, true)) {
            System.out.println("Not enough cannonballs!");
            return false;
        }

        int ammoBefore = getAmmo();
        if (ammoBefore > cannonRefillAmount) return false;

        Microbot.status = "Refilling Cannon";

        Rs2TileObjectModel cannon = nearestCannon(ObjectID.DWARF_MULTICANNON, ObjectID.DWARF_MULTICANNON_43027);
        if (cannon == null) return false;

        if (!isOwnedCannon(cannon)) return false;
        // Release only a pause this call took; a user's or another script's pause must survive.
        boolean acquired = Microbot.pauseAllScripts.compareAndSet(false, true);
        boolean loaded = false;
        boolean clicked;
        try {
            clicked = cannon.click("Fire");
            if (clicked) {
                Rs2Player.waitForWalking();
                // The first Fire loads the balls; the second Fire starts the cannon, so wait until the load shows in the ammo varp.
                loaded = sleepUntil(() -> getAmmo() > ammoBefore, 3000);
                // The varp can land just after the timeout; look once more before giving up.
                loaded = loaded || getAmmo() > ammoBefore;
                if (loaded) cannon.click("Fire");
            }
        } finally {
            if (acquired) Microbot.pauseAllScripts.compareAndSet(true, false);
        }
        // click() already warns why it failed; keep this quiet so a script retrying every loop does not repeat it.
        if (!clicked) log.debug("Cannon not reloaded: could not click Fire on the cannon. The script will try again on its next cannon check.");
        else if (!loaded) log.info("Cannon reload not confirmed: the cannonball count did not go up within 3s of reaching the cannon and clicking Fire (lag or something in the way). If the balls did not load, the script tries again on its next cannon check.");
        return loaded;
    }

    /**
     * Cannonballs loaded in the cannon, from {@code VarPlayerID.ROCKTHROWER}, through the var cache.
     * While logged out or hopping the value may be 0 or stale; check Microbot.isLoggedIn() if that matters.
     */
    public static int getAmmo() {
        return Microbot.getVarbitPlayerValue(VarPlayerID.ROCKTHROWER);
    }

    /**
     * True when the cannon is fully placed ({@code VarPlayerID.DROPCANNON == 4}), through the var cache.
     * While logged out or hopping the value may be 0 or stale; check Microbot.isLoggedIn() if that matters.
     */
    public static boolean isPlaced() {
        return Microbot.getVarbitPlayerValue(VarPlayerID.DROPCANNON) == 4;
    }

    /**
     * True when the cannon has decayed ({@code VarbitID.MCANNON_DECAYED == 1}), through the var cache.
     * While logged out or hopping the value may be 0 or stale; check Microbot.isLoggedIn() if that matters.
     */
    public static boolean isDecayed() {
        return Microbot.getVarbitValue(VarbitID.MCANNON_DECAYED) == 1;
    }

    /**
     * Last cannon set-up spot from {@code VarPlayerID.OWNEDMCANNON} (south-west anchor of the 3x3 base).
     * The game keeps it after the cannon is picked up, so it is only meaningful while
     * {@link #isPlaced()} is true or the cannon is broken. Null when the value is {@code <= 0}.
     * Reads through the var cache. While logged out or hopping the value may be 0 or stale; check Microbot.isLoggedIn() if that matters.
     */
    public static WorldPoint getCannonPosition() {
        int coord = Microbot.getVarbitPlayerValue(VarPlayerID.OWNEDMCANNON);
        return coord <= 0 ? null : WorldPoint.fromCoord(coord);
    }

    private static Rs2TileObjectModel nearestCannon(int... ids) {
        return Microbot.getRs2TileObjectCache().query()
                .fromWorldView()
                .ofType(TileObjectType.GAME)
                .withIds(ids)
                .nearestOnClientThread(Constants.SCENE_SIZE / 2);
    }

    private static boolean isOwnedCannon(Rs2TileObjectModel cannon) {
        WorldPoint owned = getCannonPosition();
        if (owned == null) return false;
        WorldPoint location = cannon.getRuneLiteWorldLocation();
        if (location == null) return false;
        WorldPoint southWest = new WorldPoint(location.getX() - 1, location.getY() - 1, location.getPlane());
        return southWest.equals(owned);
    }

}
