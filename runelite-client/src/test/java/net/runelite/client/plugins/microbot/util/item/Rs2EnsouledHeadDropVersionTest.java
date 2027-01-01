package net.runelite.client.plugins.microbot.util.item;

import com.google.common.collect.HashBasedTable;
import com.google.common.collect.Table;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import net.runelite.api.Client;
import net.runelite.api.ItemComposition;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.grounditems.GroundItem;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.util.grounditem.LootingParameters;
import net.runelite.client.plugins.microbot.util.grounditem.Rs2GroundItem;
import net.runelite.client.plugins.microbot.util.grounditem.Rs2LootEngine;
import net.runelite.client.plugins.microbot.util.inventory.Rs2Inventory;
import net.runelite.client.plugins.microbot.util.inventory.Rs2ItemModel;
import net.runelite.client.plugins.microbot.util.player.Rs2Player;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class Rs2EnsouledHeadDropVersionTest {

    private static final int DROP_GOBLIN = 13447;
    private static final int TRADEABLE_GOBLIN = 13448;
    private static final int UNTRADEABLE_OTHER = 995_000;

    @Test
    public void everyHeadHasDistinctDropAndTradeableId() {
        Set<Integer> seen = new HashSet<>();
        for (Rs2EnsouledHead head : Rs2EnsouledHead.values()) {
            if (head == Rs2EnsouledHead.ALL_IN_BANK) {
                continue;
            }
            assertTrue(head.name(), head.getDropItemId() > 0);
            assertEquals(head.name(), head.getItemId() - 1, head.getDropItemId());
            assertTrue(head.name(), seen.add(head.getItemId()));
            assertTrue(head.name(), seen.add(head.getDropItemId()));
            assertEquals(head, Rs2EnsouledHead.forItemId(head.getDropItemId()));
            assertEquals(head.getItemId(), Rs2EnsouledHead.tradeableIdOf(head.getDropItemId()));
        }
        assertEquals(DROP_GOBLIN, Rs2EnsouledHead.GOBLIN.getDropItemId());
        assertEquals(26996, Rs2EnsouledHead.HELLHOUND.getDropItemId());
    }

    @Test
    public void everyPairMatchesGamevalItemIds() throws Exception {
        for (Rs2EnsouledHead head : Rs2EnsouledHead.values()) {
            if (head == Rs2EnsouledHead.ALL_IN_BANK) {
                continue;
            }
            String base = "ARCEUUS_CORPSE_" + head.name().replace("_", "");
            assertEquals(head.name(), gameval(base + "_INITIAL"), head.getDropItemId());
            assertEquals(head.name(), gameval(base), head.getItemId());
        }
    }

    private static int gameval(String field) throws Exception {
        return net.runelite.api.gameval.ItemID.class.getField(field).getInt(null);
    }

    @Test
    public void otherIdsAreUnchanged() {
        assertEquals(526, Rs2EnsouledHead.tradeableIdOf(526));
        assertEquals(0, Rs2EnsouledHead.tradeableIdOf(0));
        assertFalse(Rs2EnsouledHead.isDropId(0));
        assertFalse(Rs2EnsouledHead.isDropId(TRADEABLE_GOBLIN));
        assertNull(Rs2EnsouledHead.forItemId(526));
    }

    @Test
    public void dropItemIsTradeableAndPricedAsItsTwin() {
        ClientThread clientThread = mock(ClientThread.class);
        when(clientThread.runOnClientThreadOptional(any())).thenAnswer(inv ->
                Optional.ofNullable(((Callable<?>) inv.getArgument(0)).call()));
        ItemComposition drop = mock(ItemComposition.class);
        when(drop.isTradeable()).thenReturn(false);
        when(drop.getInventoryActions()).thenReturn(new String[0]);
        Client client = mock(Client.class);
        when(client.getItemDefinition(anyInt())).thenReturn(drop);
        ItemManager itemManager = mock(ItemManager.class);
        when(itemManager.getItemPrice(TRADEABLE_GOBLIN)).thenReturn(500L);

        try (MockedStatic<Microbot> microbot = Mockito.mockStatic(Microbot.class)) {
            microbot.when(Microbot::getClientThread).thenReturn(clientThread);
            microbot.when(Microbot::getClient).thenReturn(client);
            microbot.when(Microbot::getItemManager).thenReturn(itemManager);

            Rs2ItemModel head = Rs2ItemModel.createFromCache(DROP_GOBLIN, 2, 0);
            assertTrue(head.isTradeable());
            assertEquals(1000L, head.getPrice());

            Rs2ItemModel other = Rs2ItemModel.createFromCache(UNTRADEABLE_OTHER, 1, 0);
            assertFalse(other.isTradeable());
        }
    }

    @Test
    public void lootUntradablesSkipsHeadsButKeepsOtherUntradables() {
        WorldPoint loc = new WorldPoint(3201, 3200, 0);
        Table<WorldPoint, Integer, GroundItem> table = HashBasedTable.create();
        table.put(loc, DROP_GOBLIN, ground(DROP_GOBLIN, "Ensouled goblin head", loc));
        table.put(loc, UNTRADEABLE_OTHER, ground(UNTRADEABLE_OTHER, "Cursed thing", loc));
        List<GroundItem> looted = new ArrayList<>();

        try (MockedStatic<Rs2Player> player = Mockito.mockStatic(Rs2Player.class);
             MockedStatic<Rs2GroundItem> ground = Mockito.mockStatic(Rs2GroundItem.class);
             MockedStatic<Rs2Inventory> inv = Mockito.mockStatic(Rs2Inventory.class)) {
            player.when(Rs2Player::getRawWorldLocation).thenReturn(new WorldPoint(3200, 3200, 0));
            ground.when(Rs2GroundItem::getGroundItems).thenReturn(table);
            ground.when(() -> Rs2GroundItem.runWhilePaused(any()))
                    .thenAnswer(i -> i.<BooleanSupplier>getArgument(0).getAsBoolean());
            inv.when(Rs2Inventory::emptySlotCount).thenReturn(28);

            Rs2LootEngine.with(new LootingParameters(10, 1_000_000, 10, 1, 0, false, false))
                    .withLootAction(looted::add)
                    .addUntradables()
                    .loot();
        }

        assertEquals(1, looted.size());
        assertEquals(UNTRADEABLE_OTHER, looted.get(0).getId());
        assertNotNull(looted.get(0));
    }

    @Test
    public void addByValuePricesDroppedHeadByItsTwin() {
        WorldPoint loc = new WorldPoint(3201, 3200, 0);
        Table<WorldPoint, Integer, GroundItem> table = HashBasedTable.create();
        table.put(loc, DROP_GOBLIN, ground(DROP_GOBLIN, "Ensouled goblin head", loc));
        List<GroundItem> looted = new ArrayList<>();
        ClientThread clientThread = mock(ClientThread.class);
        when(clientThread.runOnClientThreadOptional(any())).thenAnswer(inv ->
                Optional.ofNullable(((Callable<?>) inv.getArgument(0)).call()));
        ItemManager itemManager = mock(ItemManager.class);
        when(itemManager.getItemPrice(TRADEABLE_GOBLIN)).thenReturn(500L);

        try (MockedStatic<Microbot> microbot = Mockito.mockStatic(Microbot.class);
             MockedStatic<Rs2Player> player = Mockito.mockStatic(Rs2Player.class);
             MockedStatic<Rs2GroundItem> ground = Mockito.mockStatic(Rs2GroundItem.class);
             MockedStatic<Rs2Inventory> inv = Mockito.mockStatic(Rs2Inventory.class)) {
            microbot.when(Microbot::getClientThread).thenReturn(clientThread);
            microbot.when(Microbot::getItemManager).thenReturn(itemManager);
            player.when(Rs2Player::getRawWorldLocation).thenReturn(new WorldPoint(3200, 3200, 0));
            ground.when(Rs2GroundItem::getGroundItems).thenReturn(table);
            ground.when(() -> Rs2GroundItem.runWhilePaused(any()))
                    .thenAnswer(i -> i.<BooleanSupplier>getArgument(0).getAsBoolean());
            inv.when(Rs2Inventory::emptySlotCount).thenReturn(28);

            Rs2LootEngine.with(new LootingParameters(100, 1_000_000, 10, 1, 0, false, false))
                    .withLootAction(looted::add)
                    .addByValue()
                    .loot();
        }

        assertEquals(1, looted.size());
    }

    private static GroundItem ground(int id, String name, WorldPoint loc) {
        return GroundItem.builder().id(id).itemId(id).name(name).quantity(1).tradeable(false).location(loc).build();
    }
}
