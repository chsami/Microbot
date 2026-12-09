package net.runelite.client.plugins.microbot.util.depositbox;

import lombok.extern.slf4j.Slf4j;
import net.runelite.api.MenuAction;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.widgets.Widget;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.api.tileobject.Rs2BankID;
import net.runelite.client.plugins.microbot.api.tileobject.Rs2BankObjects;
import net.runelite.client.plugins.microbot.api.tileobject.models.Rs2TileObjectModel;
import net.runelite.client.plugins.microbot.util.inventory.Rs2Inventory;
import net.runelite.client.plugins.microbot.util.inventory.Rs2ItemModel;
import net.runelite.client.plugins.microbot.util.keyboard.Rs2Keyboard;
import net.runelite.client.plugins.microbot.util.math.Rs2Random;
import net.runelite.client.plugins.microbot.util.menu.NewMenuEntry;
import net.runelite.client.plugins.microbot.util.player.Rs2Player;
import net.runelite.client.plugins.microbot.util.tile.Rs2Tile;
import net.runelite.client.plugins.microbot.util.walker.Rs2PathApi;
import net.runelite.client.plugins.microbot.util.walker.Rs2RouteRequest;
import net.runelite.client.plugins.microbot.util.walker.Rs2RouteResult;
import net.runelite.client.plugins.microbot.util.walker.Rs2Walker;
import net.runelite.client.plugins.microbot.util.widget.Rs2Widget;

import java.awt.*;
import java.util.*;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static net.runelite.client.plugins.microbot.util.Global.*;

@Slf4j
public class Rs2DepositBox {

    private static final int DEPOSITBOX_PARENT_WIDGET_ID = 192;
    private static final int DEPOSITBOX_INVENTORY_ITEM_CONTAINER_COMPONENT_ID = 12582936;

    /**
     * Checks if the deposit box interface is open.
     *
     * @return true if the deposit box interface is open, false otherwise.
     */
    public static boolean isOpen() {
        return Rs2Widget.isDepositBoxWidgetOpen();
    }

    /**
     * Retrieves the widget for the deposit box if it is currently open.
     *
     * @return the deposit box widget, or {@code null} if the deposit box is not open
     */
    public static Widget getDepositBoxWidget() {
        if (!isOpen()) return null;
        return Rs2Widget.getWidget(DEPOSITBOX_PARENT_WIDGET_ID, 0);
    }

	/**
	 * Retrieves the bounding rectangle of the deposit box widget.
	 *
	 * @return the bounding rectangle of the deposit box widget, or {@code null} if the deposit box is not open or has no bounds
	 */
	public static Rectangle getDepositBoxBounds() {
		Widget widget = getDepositBoxWidget();
		if (widget == null || widget.getBounds() == null) return null;
		return widget.getBounds();
	}

    /**
     * Closes the deposit box interface.
     *
     * @return true if the deposit box interface was successfully closed, false otherwise.
     */
    public static boolean closeDepositBox() {
        Widget depositBoxWidget = getDepositBoxWidget();
        if (depositBoxWidget == null) return false;
        Widget closeDepositBox = Rs2Widget.findWidget("Close", List.of(depositBoxWidget), false);
        if (closeDepositBox == null) return false;
        Rs2Widget.clickWidget(closeDepositBox);
        return sleepUntil(() -> !isOpen());
    }

    /**
     * Opens the deposit box interface by interacting with a nearby deposit box.
     *
     * @return true if the deposit box was successfully opened, false otherwise.
     */
    public static boolean openDepositBox() {
        Microbot.status = "Opening deposit box";
        try {
            if (Microbot.getClient().isWidgetSelected())
                Microbot.getMouse().click();
            // Assuming interaction logic with a nearby deposit box
            if (isOpen()) return true;
            Rs2TileObjectModel depositBox = Rs2BankObjects.findDepositBox();
            boolean action = false;
            if (depositBox != null) {
                action = depositBox.click(Rs2BankObjects.actionFor(depositBox, "Deposit"));
            }
            if (action) {
                sleepUntil(Rs2DepositBox::isOpen, 2500);
            }
            return action;
        } catch (Exception e) {
            Microbot.log("Error opening deposit box: " + e.getMessage());
        }
        return false;
    }

    /**
     * Deposits all items from the inventory into the deposit box, if open.
     */
    public static void depositAll() {
        Microbot.status = "Depositing all items";
        if (Rs2Inventory.isEmpty()) return;
        Widget depositBoxWidget = getDepositBoxWidget();
        if (depositBoxWidget == null) return;
        Widget depositAllWidget = Rs2Widget.findWidget("Deposit Inventory", List.of(depositBoxWidget), false);
        if (depositAllWidget == null) return;

        Rs2Widget.clickWidget(depositAllWidget);
        Rs2Inventory.waitForInventoryChanges(5000);
    }

    /**
     * Deposits all inventory items that match the given predicate into the deposit box.
     *
     * @param predicate a condition to filter which items to deposit
     * @return {@code true} if at least one item was deposited, {@code false} otherwise
     */
    public static boolean depositAll(Predicate<Rs2ItemModel> predicate) {
        if (!isOpen()) return false;
        boolean result = false;
        List<Rs2ItemModel> items = Rs2Inventory.items(predicate).distinct().collect(Collectors.toList());
        for (Rs2ItemModel item : items) {
            if (item == null) continue;
            invokeMenu(6, item);
            sleepUntil(() -> !Rs2Inventory.hasItem(item.getId()), 2500);
            result = true;
        }
        return result;
    }

    /**
     * Deposits all inventory items except those with the specified IDs.
     *
     * @param ids the IDs of items to exclude from depositing
     * @return {@code true} if at least one item was deposited, {@code false} otherwise
     */
    public static boolean depositAllExcept(Integer... ids) {
        Set<Integer> idSet = new HashSet<>(Arrays.asList(ids));
        return depositAll(x -> !idSet.contains(x.getId()));
    }


    /**
     * Deposits all inventory items except those with the specified names.
     *
     * @param names the names of items to exclude from depositing
     * @return {@code true} if at least one item was deposited, {@code false} otherwise
     */
    public static boolean depositAllExcept(String... names) {
        Set<String> nameSet = Arrays.stream(names).map(String::toLowerCase).collect(Collectors.toSet());
        return depositAll(x -> !nameSet.contains(x.getName().toLowerCase()));
    }

    /**
     * Deposits all inventory items into the deposit box, excluding items with the specified names.
     *
     * @param names the names of items to exclude from depositing
     * @return {@code true} if any items were deposited, {@code false} otherwise
     */
    public static boolean depositAllExcept(List<String> names) {
        return depositAllExcept(names, false);
    }

    /**
     * Deposits all inventory items into the deposit box, excluding items with the specified names.
     *
     * @param names the names of items to exclude from depositing
     * @param exact {@code true} for exact name matches, {@code false} for partial matches
     * @return {@code true} if any items were deposited, {@code false} otherwise
     */
    public static boolean depositAllExcept(List<String> names, boolean exact) {
        return depositAll(x -> exact ? 
                names.stream().noneMatch(name -> x.getName().equalsIgnoreCase(name)) : 
                names.stream().noneMatch(name -> x.getName().toLowerCase().contains(name.toLowerCase())));
    }

    /**
     * Deposits all inventory items that match the specified names into the deposit box.
     *
     * @param names the names of items to exclude from depositing
     * @return {@code true} if any items were deposited, {@code false} otherwise
     */
    public static boolean depositAll(List<String> names) {
        return depositAll(names, false);
    }

    /**
     * Deposits all inventory items that match the specified names into the deposit box.
     *
     * @param names the names of items to exclude from depositing
     * @param exact {@code true} for exact name matches, {@code false} for partial matches
     * @return {@code true} if any items were deposited, {@code false} otherwise
     */
    public static boolean depositAll(List<String> names, boolean exact) {
        return depositAll(x -> exact ? 
                names.stream().anyMatch(name -> x.getName().equalsIgnoreCase(name)) : 
                names.stream().anyMatch(name -> x.getName().toLowerCase().contains(name.toLowerCase())));
    }

    /**
     * Deposits only the inventory items that match the specified IDs into the deposit box.
     *
     * @param ids the IDs of items to include in the deposit
     * @return {@code true} if any items were deposited, {@code false} otherwise
     */
    public static boolean depositAll(Integer... ids) {
        Set<Integer> idSet = new HashSet<>(Arrays.asList(ids));
        return depositAll(x -> idSet.contains(x.getId()));
    }


    /**
     * Deposits all inventory items into the deposit box, excluding items with the specified names.
     *
     * @param names the names of items to exclude from depositing
     * @return {@code true} if any items were deposited, {@code false} otherwise
     */
    public static boolean depositAll(String... names) {
        Set<String> nameSet = Arrays.stream(names).map(String::toLowerCase).collect(Collectors.toSet());
        return depositAll(x -> nameSet.contains(x.getName().toLowerCase()));
    }

    /**
     * Deposits a specific item by its name.
     *
     * @param itemName the name of the item to deposit
     */
    public static void depositOne(String itemName) {
       depositOne(itemName, false);
    }

    /**
     * Deposits a specific item by its ID.
     *
     * @param itemId the ID of the item to deposit
     */
    public static void depositOne(int itemId) {
        Rs2ItemModel item = Rs2Inventory.get(itemId);
        if (item == null) return;
        depositOne(item);
    }

    /**
     * Deposits a specific item by its name, with an option for partial or exact matching.
     *
     * @param itemName the name of the item to deposit
     * @param exact {@code true} for exact name matching, {@code false} for partial matching
     */
    public static void depositOne(String itemName, boolean exact) {
        Rs2ItemModel item = Rs2Inventory.get(itemName, exact);
        if (item == null) return;
        depositOne(item);
    }


    /**
     * Deposits a specific item by its {@link Rs2ItemModel} reference.
     *
     * @param rs2Item the Rs2Item to deposit
     */
    public static void depositOne(Rs2ItemModel rs2Item) {
        if (rs2Item == null || !isOpen()) return;
        if (!Rs2Inventory.hasItem(rs2Item.getId())) return;
        
        invokeMenu(2, rs2Item);
    }

    /**
     * Deposits a specified quantity of an item by its ID into the deposit box.
     *
     * @param itemId the ID of the item to deposit
     * @param amount the quantity of the item to deposit
     */
    public static void depositX(int itemId, int amount) {
        Rs2ItemModel rs2Item = Rs2Inventory.get(itemId);
        if (rs2Item == null || !isOpen()) return;
        depositX(rs2Item, amount);
    }

    /**
     * Deposits a specified quantity of an item by its name into the deposit box.
     *
     * @param itemName the name of the item to deposit
     * @param amount the quantity of the item to deposit
     */
    public static void depositX(String itemName, int amount) {
        depositX(itemName, amount, false);
    }

    /**
     * Deposits a specified quantity of an item by its name into the deposit box,
     * with an option for partial or exact name matching.
     *
     * @param itemName the name of the item to deposit
     * @param amount the quantity of the item to deposit
     * @param exact {@code true} for exact name matching, {@code false} for partial matching
     */
    public static void depositX(String itemName, int amount, boolean exact) {
        Rs2ItemModel rs2Item = Rs2Inventory.get(itemName, exact);
        if (rs2Item == null || !isOpen()) return;
        depositX(rs2Item, amount);
    }

    /**
     * Deposits a specified quantity of an item by its {@link Rs2ItemModel} reference into the deposit box.
     *
     * @param rs2Item the {@link Rs2ItemModel} to deposit
     * @param amount the quantity of the item to deposit
     */
    public static void depositX(Rs2ItemModel rs2Item, int amount) {
        if (rs2Item == null || !isOpen()) return;
        if (!Rs2Inventory.hasItem(rs2Item.getId())) return;

        invokeMenu(5, rs2Item);

        sleep(Rs2Random.randomGaussian(1100, 200));
        Rs2Keyboard.typeString(String.valueOf(amount));
        Rs2Keyboard.enter();
    }

    /**
     * Deposits all equipment into the deposit box.
     */
    public static void depositEquipment() {
        Widget depositBoxWidget = getDepositBoxWidget();
        if (depositBoxWidget == null) return;
        Widget depositWornItems = Rs2Widget.findWidget("Deposit worn items", List.of(depositBoxWidget), false);
        if (depositWornItems == null) return;

        Rs2Widget.clickWidget(depositWornItems);
    }
    
    private static void invokeMenu(int entryIndex, Rs2ItemModel item) {
        int identifier = entryIndex;
        String option = "";
        MenuAction action = MenuAction.CC_OP;
        
        switch (identifier) {
            case 2:
                option = "Deposit-1";
                break;
            case 3:
                option = "Deposit-5";
                break;
            case 4:
                option = "Deposit-10";
                break;
            case 5:
                option = "Deposit-X";
                break;
            case 6:
                option = "Deposit-All";
                //action = MenuAction.CC_OP_LOW_PRIORITY;
                break;
        }
        
        Rectangle itemBoundingBox = itemBounds(item);
        
        Microbot.doInvoke(new NewMenuEntry()
                .param0(item.getSlot())
                .param1(DEPOSITBOX_INVENTORY_ITEM_CONTAINER_COMPONENT_ID)
                .opcode(action.getId())
                .identifier(identifier)
                .itemId(item.getId())
                .option(option)
                ,
                (itemBoundingBox == null) ? new Rectangle(1, 1) : itemBoundingBox);
    }

    /**
     * Retrieves the list of item widgets in the deposit box container.
     *
     * @return a list of item widgets, or {@code null} if the deposit box is not open or the container is not found
     */
    public static List<Widget> getItems() {
        if (!isOpen()) return null;
        Widget depositBoxInventoryContainer = Rs2Widget.getWidget(DEPOSITBOX_INVENTORY_ITEM_CONTAINER_COMPONENT_ID);
        if (depositBoxInventoryContainer != null) {
            return Arrays.asList(depositBoxInventoryContainer.getDynamicChildren());
        }
        return null;
    }

    /**
     * Retrieves the widget of an item based on the specified slot ID in the deposit box.
     *
     * @param slotId the slot ID of the item
     * @return the widget for the specified slot, or {@code null} if the slot is invalid or the items list is unavailable
     */
    public static Widget getItemWidget(int slotId) {
        List<Widget> items = getItems();
        if (items == null) return null;
        if (slotId < 0 || slotId >= items.size()) return null;
        return items.get(slotId);
    }

    /**
     * Gets the bounding rectangle for the slot of the specified item in the deposit box.
     *
     * @param rs2Item the item to retrieve the bounds for
     * @return the bounding rectangle of the item's slot, or {@code null} if the item is not found
     */
    public static Rectangle itemBounds(Rs2ItemModel rs2Item) {
        Widget itemWidget = getItemWidget(rs2Item.getSlot());
        if (itemWidget == null) return null;
        return itemWidget.getBounds();
    }

    /**
     * Returns the nearest accessible deposit box to the local player’s current location.
     *
     * @return the nearest {@link DepositBoxLocation}, or {@code null} if no accessible deposit box was found
     */
    public static DepositBoxLocation getNearestDepositBox() {
        return getNearestDepositBox(Rs2Player.getWorldLocation());
    }

    /**
     * Returns the nearest accessible deposit box to the specified world point,
     * using a default search radius of 15 tiles.
     *
     * @param worldPoint the origin from which to search for deposit boxes
     * @return the nearest {@link DepositBoxLocation}, or {@code null} if no accessible deposit box was found
     */
    public static DepositBoxLocation getNearestDepositBox(WorldPoint worldPoint) {
        return getNearestDepositBox(worldPoint, 15);
    }

    /**
     * Finds the nearest accessible deposit box from the given world point.
     * <p>
     * First, scans for in-world deposit box objects within
     * {@code maxObjectSearchRadius} tiles of {@code worldPoint} whose
     * {@link DepositBoxLocation#hasRequirements()} passes. If one or more
     * are found, returns the closest. Otherwise, performs a full pathfinding
     * search (including transports) to all accessible deposit box coordinates
     * and returns the box at the end of the shortest path.
     * </p>
     *
     * @param worldPoint            the starting location for the search
     * @param maxObjectSearchRadius the tile radius to scan for deposit box objects
     * @return the nearest {@link DepositBoxLocation}, or {@code null} if no accessible deposit box could be reached
     */
    public static DepositBoxLocation getNearestDepositBox(WorldPoint worldPoint, int maxObjectSearchRadius) {
        return getNearestDepositBox(worldPoint, maxObjectSearchRadius, false);
    }

    private static volatile WorldPoint lastWalkBackFallbackLocation;

    private static DepositBoxLocation getNearestDepositBoxForWalkBack() {
        WorldPoint playerLocation = Rs2Player.getWorldLocation();
        if (playerLocation == null) return null;
        DepositBoxLocation walkable = getNearestDepositBox(playerLocation, 15, true);
        if (walkable != null) {
            lastWalkBackFallbackLocation = null;
            return walkable;
        }
        if (!playerLocation.equals(lastWalkBackFallbackLocation)) {
            lastWalkBackFallbackLocation = playerLocation;
            Microbot.log("No deposit box within walking distance, choosing one you can reach with teleports.");
        }
        return getNearestDepositBox(playerLocation);
    }

    private static void logDepositBoxSearchFailure(String message, boolean ignoreTeleports) {
        if (ignoreTeleports) {
            log.debug(message);
        } else {
            Microbot.log(message);
        }
    }

    private static String foundDepositBoxMessage(DepositBoxLocation depositBox, String method, boolean ignoreTeleports) {
        return ignoreTeleports
                ? "Using deposit box at " + depositBox + " (closest on foot, so the walk back stays short)"
                : "Found nearest deposit box (" + method + "): " + depositBox;
    }

    private static DepositBoxLocation getNearestDepositBox(WorldPoint worldPoint, int maxObjectSearchRadius, boolean ignoreTeleports) {
        if (!ignoreTeleports) {
            Microbot.log("Finding nearest deposit box...");
        }

        Set<DepositBoxLocation> accessibleDepositBoxes = Arrays.stream(DepositBoxLocation.values())
                .filter(DepositBoxLocation::hasRequirements)
                .collect(Collectors.toSet());

        if (accessibleDepositBoxes.isEmpty()) {
            logDepositBoxSearchFailure("No accessible deposit boxes found", ignoreTeleports);
            return null;
        }

        if (Objects.equals(Rs2Player.getWorldLocation(), worldPoint)) {
            Rs2TileObjectModel depositBoxObj = Rs2BankObjects.findDepositBox(maxObjectSearchRadius);
            WorldPoint depositBoxLocation = depositBoxObj != null ? depositBoxObj.getRuneLiteWorldLocation() : null;
            List<WorldPoint> bankObjs = depositBoxLocation != null ? List.of(depositBoxLocation) : List.of();

            Optional<DepositBoxLocation> byObject = bankObjs.stream()
                    .map(obj -> {
                        DepositBoxLocation closest = accessibleDepositBoxes.stream()
                                .min(Comparator.comparingInt(b -> obj.distanceTo(b.getWorldPoint())))
                                .orElse(null);

                        int dist = closest == null
                                ? Integer.MAX_VALUE
                                : obj.distanceTo(closest.getWorldPoint());

                        return new AbstractMap.SimpleEntry<>(closest, dist);
                    })
                    .filter(e -> e.getKey() != null && e.getValue() <= maxObjectSearchRadius)
                    .min(Comparator.comparingInt(Map.Entry::getValue))
                    .map(Map.Entry::getKey);

            if (byObject.isPresent()) {
                Microbot.log(foundDepositBoxMessage(byObject.get(), "object", ignoreTeleports));
                return byObject.get();
            }
        }

        Set<WorldPoint> targets = accessibleDepositBoxes.stream()
                .map(DepositBoxLocation::getWorldPoint)
                .collect(Collectors.toSet());

        Rs2RouteRequest request = Rs2RouteRequest.toAny(worldPoint, targets)
                .withRefreshPolicy(Rs2RouteRequest.RefreshPolicy.ALWAYS);
        if (ignoreTeleports) {
            request = request.withoutTeleports();
        }
        Rs2RouteResult route = Rs2PathApi.plan(request);
        List<WorldPoint> path = route.getPath();
        if (path.isEmpty()) {
            logDepositBoxSearchFailure("Unable to find path to any deposit box", ignoreTeleports);
            return null;
        }

        WorldPoint nearestTile = path.get(path.size() - 1);
        Optional<DepositBoxLocation> byPath = accessibleDepositBoxes.stream()
                .filter(b -> b.getWorldPoint().equals(nearestTile))
                .findFirst();

        if (byPath.isPresent()) {
            Microbot.log(foundDepositBoxMessage(byPath.get(), "shortest path", ignoreTeleports));
            return byPath.get();
        }

        logDepositBoxSearchFailure("Nearest deposit box point " + nearestTile + " did not match any DepositBoxLocation", ignoreTeleports);
        return null;
    }

    /**
     * Walk to deposit box location
     *
     * @param depositBoxLocation
     * @return true if player location is less than 4 tiles away from the deposit box location
     */
    public static boolean walkToDepositBox(DepositBoxLocation depositBoxLocation) {
        if (isOpen()) return true;
        if (Rs2Player.getWorldLocation() == null) return false;
        Rs2Player.toggleRunEnergy(true);
        Microbot.status = "Walking to nearest deposit box " + depositBoxLocation.name();
        Rs2Walker.walkTo(depositBoxLocation.getWorldPoint(), 4);
        WorldPoint playerLocation = Rs2Player.getWorldLocation();
        return playerLocation != null && depositBoxLocation.getWorldPoint().distanceTo2D(playerLocation) <= 4;
    }
    
    /**
     * Walk to the nearest deposit box location
     *
     * @return true if player location is less than 4 tiles away from the deposit box location
     */
    public static boolean walkToDepositBox() {
        return walkToDepositBox(getNearestDepositBox());
    }

    /**
     * Walk to the nearest deposit box location
     *
     * @return true if deposit box interface is open
     */
    public static boolean walkToAndUseDepositBox() {
        return walkToAndUseDepositBox(getNearestDepositBox());
    }

    /**
     * Walk to deposit box location & use deposit box
     *
     * @param depositBoxLocation
     * @return true if deposit box interface is open
     */
    public static boolean walkToAndUseDepositBox(DepositBoxLocation depositBoxLocation) {
        if (isOpen()) return true;
        WorldPoint playerLocation = Rs2Player.getWorldLocation();
        if (playerLocation == null) return false;
        Rs2Player.toggleRunEnergy(true);
        Microbot.status = "Walking to nearest deposit box " + depositBoxLocation.name();
        boolean result = depositBoxLocation.getWorldPoint().distanceTo(playerLocation) <= 8;
        if (result) {
            return openDepositBox();
        } else {
            Rs2Walker.walkTo(depositBoxLocation.getWorldPoint());
        }
        return false;
    }

    /**
     * Banks items if your inventory does not have enough empty slots (0 empty slots being full).
     * Will walk back to the initial player location passed as a parameter.
     *
     * @param itemNames           List of item names to deposit.
     * @param initialPlayerLocation The initial location of the player to return to after banking.
     * @param emptySlotCount      The minimum number of empty slots required in the inventory.
     * @return true if items were successfully banked and the player returned to the initial location, false otherwise.
     */
    public static boolean bankItemsAndWalkBackToOriginalPosition(List<String> itemNames, WorldPoint initialPlayerLocation, int emptySlotCount) {
        return bankItemsAndWalkBackToOriginalPosition(itemNames, false, initialPlayerLocation, emptySlotCount, 4);
    }

    /**
     * Banks items if the inventory is full and returns to the initial player location.
     *
     * @param itemNames           List of item names to deposit.
     * @param initialPlayerLocation The initial location of the player to return to after banking.
     * @return true if items were successfully banked and the player returned to the initial location, false otherwise.
     */
    public static boolean bankItemsAndWalkBackToOriginalPosition(List<String> itemNames, WorldPoint initialPlayerLocation) {
        return bankItemsAndWalkBackToOriginalPosition(itemNames, false, initialPlayerLocation, 0, 4);
    }

    /**
     * Banks items at a deposit box if the inventory does not have enough empty slots (0 empty slots being full).
     * Will walk back to the initial player location passed as a parameter.
     *
     * @param itemNames           List of item names to deposit.
     * @param exactItemNames      Whether to match item names exactly or partially.
     * @param initialPlayerLocation The initial location of the player to return to after banking.
     * @param emptySlotCount      The minimum number of empty slots required in the inventory.
     * @param distance            Maximum distance to allow from the initial location when returning.
     * @return true if items were successfully banked and the player returned to the initial location, false otherwise.
     */
    public static boolean bankItemsAndWalkBackToOriginalPosition(List<String> itemNames, boolean exactItemNames, WorldPoint initialPlayerLocation, int emptySlotCount, int distance) {
        if (Rs2Inventory.getEmptySlots() <= emptySlotCount) {
            boolean isDepositBoxOpen = Rs2DepositBox.walkToAndUseDepositBox(getNearestDepositBoxForWalkBack());
            if (isDepositBoxOpen) {
                depositAll(itemNames, exactItemNames);
            }
            return false;
        }

        if (distance > 10) distance = 10;

        WorldPoint playerLocation = Rs2Player.getWorldLocation();
        if (playerLocation == null) return false;

        if (initialPlayerLocation.distanceTo(playerLocation) > distance || !Rs2Tile.isTileReachable(initialPlayerLocation)) {
            Rs2Walker.walkTo(initialPlayerLocation, distance);
        } else {
            Rs2Walker.walkFastCanvas(initialPlayerLocation);
        }

        WorldPoint locationAfterWalk = Rs2Player.getWorldLocation();
        return locationAfterWalk != null && !(Rs2Inventory.getEmptySlots() <= emptySlotCount) && initialPlayerLocation.distanceTo(locationAfterWalk) <= distance;
    }

    /**
     * Banks items if the inventory does not have enough empty slots (0 empty slots being full).
     * Will walk back to the initial player location passed as a parameter.
     *
     * @param itemNames           List of item names to deposit.
     * @param initialPlayerLocation The initial location of the player to return to after banking.
     * @param emptySlotCount      The minimum number of empty slots required in the inventory.
     * @param distance            Maximum distance to allow from the initial location when returning.
     * @return true if items were successfully banked and the player returned to the initial location, false otherwise.
     */
    public static boolean bankItemsAndWalkBackToOriginalPosition(List<String> itemNames, WorldPoint initialPlayerLocation, int emptySlotCount, int distance) {
        return bankItemsAndWalkBackToOriginalPosition(itemNames, false, initialPlayerLocation, emptySlotCount, distance);
    }
}
