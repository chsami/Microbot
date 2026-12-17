package net.runelite.client.plugins.microbot.util.skills.slayer;

import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.DBTableID;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.shortestpath.Transport;
import net.runelite.client.plugins.microbot.shortestpath.TransportType;
import net.runelite.client.plugins.microbot.util.bank.Rs2Bank;
import net.runelite.client.plugins.microbot.util.equipment.Rs2Equipment;
import net.runelite.client.plugins.microbot.util.inventory.Rs2Inventory;
import net.runelite.client.plugins.microbot.util.npc.MonsterLocation;
import net.runelite.client.plugins.microbot.util.npc.Rs2NpcManager;
import net.runelite.client.plugins.microbot.util.skills.slayer.enums.ProtectiveEquipment;
import net.runelite.client.plugins.microbot.util.skills.slayer.enums.SlayerMaster;
import net.runelite.client.plugins.microbot.util.walker.Rs2TransportEdge;
import net.runelite.client.plugins.microbot.util.walker.Rs2TransportType;
import net.runelite.client.plugins.microbot.util.walker.Rs2Walker;
import net.runelite.client.plugins.slayer.Task;
import org.jetbrains.annotations.NotNull;
import org.slf4j.event.Level;

import java.util.*;
import java.util.stream.Collectors;


public class Rs2Slayer {

    /**
     * The constant slayerTaskMonsterTarget.
     */
    public static String slayerTaskMonsterTarget;
    /**
     * The constant blacklistedSlayerMonsters.
     */
    public static List<String> blacklistedSlayerMonsters = new ArrayList<>();

    /**
     * Checks if the player has an active Slayer task.
     * Returns true if the player has a Slayer task, false otherwise.
     *
     * @return true if the player has a Slayer task, false otherwise
     */
    public static boolean hasSlayerTask() {
        int taskSize = getSlayerTaskSize();
        return taskSize > 0;
    }

    /**
     * Retrieves the size of the player's current Slayer task.
     *
     * @return the size of the player's current Slayer task as an integer
     */
    public static int getSlayerTaskSize() {
        return Microbot.getVarbitPlayerValue(VarPlayerID.SLAYER_COUNT);
    }

    private static final int BOSS_TASK_TARGET = 98;
    private static final int MASTER_KRYSTILIA = 7;
    private static final int MASTER_MORTIMER = 10;

    /**
     * Slayer reward points, from varbit SLAYER_POINTS, through the var cache.
     * While logged out or hopping the value may be 0 or stale; check Microbot.isLoggedIn() if that matters.
     */
    public static int getPoints() {
        return Microbot.getVarbitValue(VarbitID.SLAYER_POINTS);
    }

    /**
     * Raw current Slayer master value, from varbit SLAYER_MASTER, through the var cache.
     * While logged out or hopping the value may be 0 or stale; check Microbot.isLoggedIn() if that matters.
     */
    public static int getMasterId() {
        return Microbot.getVarbitValue(VarbitID.SLAYER_MASTER);
    }

    /**
     * Tasks completed in a row for the current master (RuneLite SlayerPlugin rule):
     * Krystilia (7) uses varbit SLAYER_WILDERNESS_TASKS_COMPLETED, Mortimer (10) uses varp
     * SLAYER_MORTIMER_TASKS_COMPLETED, otherwise varbit SLAYER_TASKS_COMPLETED.
     * Reads through the var cache. While logged out or hopping the value may be 0 or stale; check Microbot.isLoggedIn() if that matters.
     */
    public static int getTaskStreak() {
        switch (getMasterId()) {
            case MASTER_KRYSTILIA:
                return Microbot.getVarbitValue(VarbitID.SLAYER_WILDERNESS_TASKS_COMPLETED);
            case MASTER_MORTIMER:
                return Microbot.getVarbitPlayerValue(VarPlayerID.SLAYER_MORTIMER_TASKS_COMPLETED);
            default:
                return Microbot.getVarbitValue(VarbitID.SLAYER_TASKS_COMPLETED);
        }
    }

    /**
     * Kill count the current task started with, from varp SLAYER_COUNT_ORIGINAL, through the var cache.
     * While logged out or hopping the value may be 0 or stale; check Microbot.isLoggedIn() if that matters.
     */
    public static int getOriginalTaskSize() {
        return Microbot.getVarbitPlayerValue(VarPlayerID.SLAYER_COUNT_ORIGINAL);
    }

    /**
     * True when varp SLAYER_TARGET is 98 (boss task), read through the var cache.
     * While logged out or hopping the value may be 0 or stale; check Microbot.isLoggedIn() if that matters.
     */
    public static boolean isBossTask() {
        return Microbot.getVarbitPlayerValue(VarPlayerID.SLAYER_TARGET) == BOSS_TASK_TARGET;
    }

    /**
     * Boss sublist id from varbit SLAYER_TARGET_BOSSID while on a boss task, else 0.
     * Reads through the var cache. While logged out or hopping the value may be 0 or stale; check Microbot.isLoggedIn() if that matters.
     */
    public static int getBossTaskId() {
        return isBossTask() ? Microbot.getVarbitValue(VarbitID.SLAYER_TARGET_BOSSID) : 0;
    }

    /**
     * Retrieves the name of the player's current Slayer task creature.
     *
     * @return the name of the Slayer task creature as a String, or null if the player does not have an active task
     */
    public static String getSlayerTask() {
        int taskId = Microbot.getVarbitPlayerValue(VarPlayerID.SLAYER_TARGET);
        if (taskId == 0) {
            return null;
        }

        int taskDBRow;
        if (taskId == 98 /* Bosses, from [proc,helper_slayer_current_assignment] */)
        {
            var bossRows = Microbot.getDBRowsByValue(
                    DBTableID.SlayerTaskSublist.ID,
                    DBTableID.SlayerTaskSublist.COL_TASK_SUBTABLE_ID,
                    0,
                    getBossTaskId());

            if (bossRows.isEmpty())
            {
                return null;
            }
            Object[] bossTask = Microbot.getDBTableField(
                    bossRows.get(0),
                    DBTableID.SlayerTaskSublist.COL_TASK, 0);
            if (bossTask == null || bossTask.length == 0)
            {
                return null;
            }
            taskDBRow = (Integer) bossTask[0];
        }
        else
        {
            var taskRows = Microbot.getDBRowsByValue(
                    DBTableID.SlayerTask.ID,
                    DBTableID.SlayerTask.COL_ID,
                    0,
                    taskId);
            if (taskRows.isEmpty())
            {
                return null;
            }
            taskDBRow = taskRows.get(0);
        }

        Object[] taskName = Microbot.getDBTableField(
                taskDBRow,
                DBTableID.SlayerTask.COL_NAME_UPPERCASE,
                0);
        if (taskName == null || taskName.length == 0)
        {
            return null;
        }
        return (String) taskName[0];
    }

    /**
     * Retrieves the list of Slayer monster names based on the player's current Slayer task.
     * Returns null if the player does not have an active Slayer task.
     *
     * @return a List of String containing the names of Slayer monsters for the current task, or null if there is no active task
     */
    // get slayer monster names
    public static List<String> getSlayerMonsters() {
        String taskName = getSlayerTask();
        if (taskName == null) {
            return null;
        }
        // Check if the monster is blacklisted and remove it from the list
        return Rs2NpcManager.getSlayerMonstersByCategory(taskName).stream()
                .filter(monster -> !blacklistedSlayerMonsters.contains(monster))
                .collect(Collectors.toList());
    }

    /**
     * Retrieves the location of the Slayer task creature based on certain parameters.
     *
     * @param minClustering the minimum clustering monsters for the location
     * @param avoidWilderness true if the location should avoid the wilderness, false otherwise
     * @return the WorldPoint representing the location of the Slayer task creature
     */
    public static MonsterLocation getSlayerTaskLocation(int minClustering, boolean avoidWilderness) {
        List<String> names = getSlayerMonsters();
        if (names == null || names.isEmpty()) {
            Microbot.log(Level.DEBUG,"No Slayer task found or no monsters available for the task.");
            return null;
        }

        MonsterLocation monsterLocation = Rs2NpcManager.getClosestLocation(names.get(0),minClustering,avoidWilderness);
        slayerTaskMonsterTarget = names.get(0);
        // if location is null, check next name
        if (monsterLocation == null) {
            for (int i = 1; i < names.size(); i++) {
                monsterLocation = Rs2NpcManager.getClosestLocation(names.get(i),minClustering,avoidWilderness);
                if (monsterLocation != null) {
                    slayerTaskMonsterTarget = names.get(i);
                    break;
                }
            }
        }
        assert monsterLocation != null;
        return monsterLocation;
    }

    /**
     * Gets slayer task location.
     *
     * @param minClustering the min clustering
     *
     * @return the slayer task location
     */
    public static MonsterLocation getSlayerTaskLocation(int minClustering) {
        return getSlayerTaskLocation(minClustering, true);
    }

    /**
     * Gets slayer task location.
     *
     * @return the slayer task location
     */
    public static MonsterLocation getSlayerTaskLocation() {
        return getSlayerTaskLocation(3, true);
    }

    /**
     * Checks if the player's current Slayer task has a weakness.
     * Returns true if the player's Slayer task creature has a weakness, false otherwise.
     *
     * @return true if the player's Slayer task creature has a weakness, false otherwise
     */
    // has slayer task weakness
    public static boolean hasSlayerTaskWeakness() {
        String taskName = getSlayerTask();
        if (taskName == null) {
            return false;
        }
        return Objects.requireNonNull(Task.getTask(getSlayerTask())).getWeaknessItem() != -1;
    }

    /**
     * Retrieves the weakness item for the player's current Slayer task creature.
     *
     * This method first checks if the player has an active Slayer task. If there is no active task,
     * it returns null. Otherwise, it retrieves the weakness item ID for the Slayer task creature
     * and then the name of the item using the Microbot getItemManager to fetch the item composition.
     *
     * @return the name of the weakness item for the Slayer task creature as a String,
     *         or null if the player does not have an active task
     */
    // get weakness item for slayer task
    public static String getSlayerTaskWeaknessName() {
        String taskName = getSlayerTask();
        if (taskName == null) {
            return null;
        }
        int itemId = Objects.requireNonNull(Task.getTask(getSlayerTask())).getWeaknessItem();
        return Microbot.getClientThread().runOnClientThreadOptional(() -> Microbot.getClient().getItemDefinition(itemId).getName()).orElse("");
    }

    /**
     * Gets slayer task weakness.
     *
     * @return the slayer task weakness
     */
    public static int getSlayerTaskWeakness() {
        String taskName = getSlayerTask();
        if (taskName == null) {
            return -1;
        }
        return Objects.requireNonNull(Task.getTask(getSlayerTask())).getWeaknessItem();
    }

    /**
     * Retrieves the weakness threshold for the player's current Slayer task.
     *
     * @return the weakness threshold as an integer value, or -1 if the player does not have an active Slayer task
     */
    // get weakness threshold for slayer task
    public static int getSlayerTaskWeaknessThreshold() {
        String taskName = getSlayerTask();
        if (taskName == null) {
            return -1;
        }
        return Objects.requireNonNull(Task.getTask(getSlayerTask())).getWeaknessThreshold();
    }

    /**
     * Retrieves the protective equipment recommended for the player's current Slayer task creature.
     * If the player does not have an active Slayer task, null is returned.
     *
     * @return the required protective equipment as a String. Returns "None" if no equipment is available.
     */
    // get protective equipment for slayer task
    public static String getSlayerTaskProtectiveEquipment() {
        String taskName = getSlayerTask();
        if (taskName == null) {
            return null;
        }
        String itemName = ProtectiveEquipment.getItemNameByCreature(getSlayerTask());
        return itemName == null ? "None" : itemName;
    }

    /**
     * Walk to slayer master boolean.
     *
     * @param master the master
     *
     * @return the boolean
     */
    public static boolean walkToSlayerMaster(SlayerMaster master) {
        return Rs2Walker.walkTo(master.getWorldPoint());
    }

    /**
     * Prepare item transports list.
     *
     * @param cachedMonsterLocation the cached monster location
     *
     * @return the list
     */
    public static List<Transport> prepareItemTransports(WorldPoint cachedMonsterLocation) {
		List<Transport> transports = Rs2Walker.getTransportsForDestination(cachedMonsterLocation, true)
                .stream()
                .filter(t -> t.getType() == TransportType.TELEPORTATION_ITEM || t.getType() == TransportType.FAIRY_RING)
                .peek(t -> {
                    if (t.getType() == TransportType.FAIRY_RING) {
                        t.setItemIdRequirements(Set.of(Set.of(ItemID.DRAMEN_STAFF, ItemID.LUNAR_MOONCLAN_LIMINAL_STAFF)));
                    }
                })
                .collect(Collectors.toList());

        transports
                .forEach(t -> Microbot.log(Level.DEBUG,"Item required: " + t));

        return getMissingItemTransports(transports);
    }

	/**
	 * Planner-independent replacement for {@link #prepareItemTransports(WorldPoint)}.
	 *
	 * <p>The bank-item policy belongs to this one route request and the returned edges are the exact
	 * selections made by the planner. No shared planner configuration or mutable catalog rematch is
	 * exposed to the caller.</p>
	 */
	public static List<Rs2TransportEdge> prepareItemTransportEdges(WorldPoint cachedMonsterLocation) {
		List<Rs2TransportEdge> selected = Rs2Walker
				.getTransportEdgesForDestination(cachedMonsterLocation, true)
				.stream()
				.filter(edge -> edge.getType() == Rs2TransportType.TELEPORTATION_ITEM
						|| edge.getType() == Rs2TransportType.FAIRY_RING)
				.collect(Collectors.toUnmodifiableList());
		return Rs2Walker.getMissingTransportEdges(selected);
	}

    private static boolean hasRequiredTeleportItem(Transport transport) {
        if (transport.getType() == TransportType.FAIRY_RING) {
            return Rs2Inventory.hasItem(ItemID.DRAMEN_STAFF) ||
                    Rs2Equipment.isWearing(ItemID.DRAMEN_STAFF) ||
                    Rs2Inventory.hasItem(ItemID.LUNAR_MOONCLAN_LIMINAL_STAFF) ||
                    Rs2Equipment.isWearing(ItemID.LUNAR_MOONCLAN_LIMINAL_STAFF) ||
                    Microbot.getVarbitValue(VarbitID.LUMBRIDGE_DIARY_ELITE_COMPLETE) == 1;
        } else if (transport.getType() == TransportType.TELEPORTATION_ITEM) {
            return transport.getItemRequirements().stream()
                    .allMatch(requirement -> requirement.isSatisfiedBy(Rs2Slayer::carriedItemQuantity));
        }
        return false;
    }

    private static List<Transport> getMissingItemTransports(@NotNull List<Transport> transports) {
        return transports.stream()
                .filter(t -> !hasRequiredTeleportItem(t))
                .collect(Collectors.toList());
    }

    /**
     * Gets missing item ids.
     *
     * @param transports the transports
     *
     * @return the missing item ids
     */
    public static List<Integer> getMissingItemIds(@NotNull List<Transport> transports) {
        return transports.stream()
                .flatMap(transport -> transport.getItemRequirements().stream())
                .flatMap(requirement -> requirement.getItemIds().stream()
                        .filter(itemId -> Rs2Bank.count(itemId)
                                >= requirement.getRequiredQuantity(itemId))
                        .findFirst().stream())
                .collect(Collectors.toList());
    }

    private static int carriedItemQuantity(int itemId) {
        int quantity = Rs2Inventory.itemQuantity(itemId);
        net.runelite.client.plugins.microbot.util.inventory.Rs2ItemModel equipped = Rs2Equipment.get(itemId);
        if (equipped != null) {
            quantity += Math.max(1, equipped.getQuantity());
        }
        return quantity;
    }

}
