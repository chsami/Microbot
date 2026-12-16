package net.runelite.client.plugins.microbot.util.reachable;

import net.runelite.api.Client;
import net.runelite.api.CollisionData;
import net.runelite.api.CollisionDataFlag;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.microbot.Microbot;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class Rs2ReachableTest {

    private static final int BASE = 3200;
    private static final int WALL_X = 50;
    private static final AtomicInteger TICK = new AtomicInteger(1000);

    private MockedStatic<Microbot> microbot;
    private Client client;

    @Before
    public void setUp() {
        int[][] flags = new int[104][104];
        for (int y = 0; y < 104; y++) {
            flags[WALL_X][y] = CollisionDataFlag.BLOCK_MOVEMENT_FULL;
        }
        CollisionData collisionData = mock(CollisionData.class);
        when(collisionData.getFlags()).thenReturn(flags);

        WorldView worldView = mock(WorldView.class);
        when(worldView.getCollisionMaps()).thenReturn(new CollisionData[]{collisionData});
        when(worldView.getPlane()).thenReturn(0);
        when(worldView.getBaseX()).thenReturn(BASE);
        when(worldView.getBaseY()).thenReturn(BASE);

        Player player = mock(Player.class);
        when(player.getWorldLocation()).thenReturn(new WorldPoint(BASE + 10, BASE + 10, 0));

        client = mock(Client.class);
        when(client.getTickCount()).thenReturn(TICK.incrementAndGet());
        when(client.getTopLevelWorldView()).thenReturn(worldView);
        when(client.getLocalPlayer()).thenReturn(player);

        ClientThread clientThread = mock(ClientThread.class);
        when(clientThread.invoke(any(Supplier.class))).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(0)).get());

        microbot = Mockito.mockStatic(Microbot.class);
        microbot.when(Microbot::getClient).thenReturn(client);
        microbot.when(Microbot::getClientThread).thenReturn(clientThread);
    }

    @After
    public void tearDown() {
        microbot.close();
    }

    @Test
    public void tileOnPlayersSideOfWallIsReachable() {
        assertTrue(Rs2Reachable.isReachable(new WorldPoint(BASE + 30, BASE + 40, 0)));
    }

    @Test
    public void tileBehindWallIsNotReachable() {
        assertFalse(Rs2Reachable.isReachable(new WorldPoint(BASE + 60, BASE + 10, 0)));
    }

    @Test
    public void floodsOncePerTick() {
        Rs2Reachable.isReachable(new WorldPoint(BASE + 30, BASE + 40, 0));
        Rs2Reachable.isReachable(new WorldPoint(BASE + 31, BASE + 40, 0));
        Rs2Reachable.isReachable(new WorldPoint(BASE + 60, BASE + 10, 0));
        verify(client, times(1)).getLocalPlayer();
    }

    @Test
    public void nullTargetIsNotReachable() {
        assertFalse(Rs2Reachable.isReachable(null));
    }
}
