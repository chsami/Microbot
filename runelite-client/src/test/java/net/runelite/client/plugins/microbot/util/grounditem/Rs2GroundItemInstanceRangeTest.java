package net.runelite.client.plugins.microbot.util.grounditem;

import com.google.common.collect.HashBasedTable;
import com.google.common.collect.Table;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;
import net.runelite.api.Client;
import net.runelite.api.CollisionData;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.Scene;
import net.runelite.api.Tile;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.grounditems.GroundItem;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.util.inventory.Rs2Inventory;
import net.runelite.client.plugins.microbot.util.player.Rs2Player;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class Rs2GroundItemInstanceRangeTest {

    private static final int BASE_X = 12000;
    private static final int BASE_Y = 4000;
    private static final int SCENE_SIZE = 104;
    private static final WorldPoint RAW_PLAYER = new WorldPoint(BASE_X + 50, BASE_Y + 50, 0);
    private static final WorldPoint TEMPLATE_PLAYER = new WorldPoint(2273, 4055, 0);

    private MockedStatic<Microbot> microbot;
    private MockedStatic<Rs2Player> rs2Player;
    private MockedStatic<Rs2GroundItem> rs2GroundItem;
    private MockedStatic<Rs2Inventory> rs2Inventory;
    private Client client;
    private final Table<WorldPoint, Integer, GroundItem> table = HashBasedTable.create();
    private final List<Integer> looted = new ArrayList<>();

    @Before
    public void setUp() {
        ClientThread clientThread = mock(ClientThread.class);
        when(clientThread.runOnClientThreadOptional(any())).thenAnswer(inv ->
                Optional.ofNullable(((Callable<?>) inv.getArgument(0)).call()));
        Player player = mock(Player.class);
        when(player.getWorldLocation()).thenReturn(RAW_PLAYER);
        client = mock(Client.class);
        when(client.getLocalPlayer()).thenReturn(player);
        microbot = Mockito.mockStatic(Microbot.class);
        microbot.when(Microbot::getClientThread).thenReturn(clientThread);
        microbot.when(Microbot::getClient).thenReturn(client);
        rs2Player = Mockito.mockStatic(Rs2Player.class, Mockito.CALLS_REAL_METHODS);
        rs2Player.when(Rs2Player::getWorldLocation).thenReturn(TEMPLATE_PLAYER);
        rs2GroundItem = Mockito.mockStatic(Rs2GroundItem.class, Mockito.CALLS_REAL_METHODS);
        rs2GroundItem.when(Rs2GroundItem::getGroundItems).thenReturn(table);
        rs2GroundItem.when(() -> Rs2GroundItem.runWhilePaused(any())).thenAnswer(inv ->
                inv.<BooleanSupplier>getArgument(0).getAsBoolean());
        rs2GroundItem.when(() -> Rs2GroundItem.coreLoot(any())).thenAnswer(inv ->
                looted.add(inv.<GroundItem>getArgument(0).getId()));
        rs2Inventory = Mockito.mockStatic(Rs2Inventory.class);
        rs2Inventory.when(Rs2Inventory::emptySlotCount).thenReturn(28);
    }

    @After
    public void tearDown() {
        rs2Inventory.close();
        rs2GroundItem.close();
        rs2Player.close();
        microbot.close();
    }

    private void givenItem(int id, int dx) {
        WorldPoint location = RAW_PLAYER.dx(dx);
        table.put(location, id, GroundItem.builder()
                .id(id)
                .itemId(id)
                .name("Item " + id)
                .quantity(1)
                .gePrice(5_000)
                .location(location)
                .build());
    }

    private static LootingParameters params() {
        return new LootingParameters(10, 1_000_000, 10, 1, 0, false, false);
    }

    private Tile givenSceneWithTileAt(int dx) {
        Tile[][][] tiles = new Tile[1][SCENE_SIZE][SCENE_SIZE];
        for (int x = 0; x < SCENE_SIZE; x++) {
            for (int y = 0; y < SCENE_SIZE; y++) {
                tiles[0][x][y] = mock(Tile.class);
                when(tiles[0][x][y].getSceneLocation()).thenReturn(new Point(x, y));
            }
        }
        Scene scene = mock(Scene.class);
        when(scene.getTiles()).thenReturn(tiles);
        CollisionData collision = mock(CollisionData.class);
        when(collision.getFlags()).thenReturn(new int[SCENE_SIZE][SCENE_SIZE]);
        WorldView worldView = mock(WorldView.class);
        when(worldView.getBaseX()).thenReturn(BASE_X);
        when(worldView.getBaseY()).thenReturn(BASE_Y);
        when(worldView.getSizeX()).thenReturn(SCENE_SIZE);
        when(worldView.getSizeY()).thenReturn(SCENE_SIZE);
        when(worldView.getScene()).thenReturn(scene);
        when(worldView.getCollisionMaps()).thenReturn(new CollisionData[]{collision});
        when(worldView.contains(any(WorldPoint.class))).thenReturn(true);
        when(client.getTopLevelWorldView()).thenReturn(worldView);

        WorldPoint location = RAW_PLAYER.dx(dx);
        Tile tile = tiles[0][location.getX() - BASE_X][location.getY() - BASE_Y];
        when(tile.getWorldLocation()).thenReturn(location);
        return tile;
    }

    @Test
    public void lootsOnlyItemsInRangeOfRawPlayerLocation() {
        givenItem(560, 3);
        givenItem(561, 30);

        Rs2GroundItem.lootItemBasedOnValue(params());

        assertEquals(Collections.singletonList(560), looted);
    }

    @Test
    public void nullLocalPlayerLootsNothing() {
        givenItem(560, 3);
        when(client.getLocalPlayer()).thenReturn(null);

        Rs2GroundItem.lootItemBasedOnValue(params());

        assertTrue(looted.isEmpty());
    }

    @Test
    public void lootEngineLootsNearestToRawPlayerLocationFirst() {
        givenItem(560, -6);
        givenItem(561, 2);
        givenItem(562, 30);

        Rs2LootEngine.with(params())
                .withLootAction(gi -> looted.add(gi.getId()))
                .addByValue()
                .loot();

        assertEquals(Arrays.asList(561, 560), looted);
    }

    @Test
    public void standingOnGroundItemUsesRawPlayerLocation() {
        givenItem(560, 1);
        assertFalse(Rs2Player.isStandingOnGroundItem());

        givenItem(561, 0);
        assertTrue(Rs2Player.isStandingOnGroundItem());
    }

    @Test
    public void lineOfSightUsesRawPlayerLocation() {
        assertTrue(Rs2GroundItem.hasLineOfSight(givenSceneWithTileAt(3)));
    }

    @Test
    public void lineOfSightIsFalseWithoutLocalPlayer() {
        Tile tile = givenSceneWithTileAt(3);
        when(client.getLocalPlayer()).thenReturn(null);

        assertFalse(Rs2GroundItem.hasLineOfSight(tile));
    }
}
