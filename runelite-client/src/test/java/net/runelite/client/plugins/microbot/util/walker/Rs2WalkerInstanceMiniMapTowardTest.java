package net.runelite.client.plugins.microbot.util.walker;

import net.runelite.api.Client;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.microbot.Microbot;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.Arrays;
import java.util.Optional;
import java.util.concurrent.Callable;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class Rs2WalkerInstanceMiniMapTowardTest {

    private static final int BASE_X = 12240;
    private static final int BASE_Y = 14664;
    private static final int TEMPLATE_CHUNK_X = 1976 / 8;
    private static final int TEMPLATE_CHUNK_Y = 5688 / 8;
    private static final WorldPoint REAL_TARGET = new WorldPoint(12282, 14709, 1);
    private static final WorldPoint TEMPLATE_TARGET = new WorldPoint(1978, 5693, 1);
    private static final WorldPoint TEMPLATE_PLAYER = new WorldPoint(1976, 5692, 1);

    private MockedStatic<Microbot> microbot;
    private WorldView worldView;

    @Before
    @SuppressWarnings("unchecked")
    public void setUp() throws Exception {
        worldView = mock(WorldView.class);
        when(worldView.isInstance()).thenReturn(true);
        when(worldView.getId()).thenReturn(-1);
        when(worldView.getPlane()).thenReturn(1);
        when(worldView.getBaseX()).thenReturn(BASE_X);
        when(worldView.getBaseY()).thenReturn(BASE_Y);
        when(worldView.getSizeX()).thenReturn(104);
        when(worldView.getSizeY()).thenReturn(104);
        int[][][] chunks = new int[4][13][13];
        int templateChunk = (1 << 24) | (TEMPLATE_CHUNK_X << 14) | (TEMPLATE_CHUNK_Y << 3);
        for (int[] column : chunks[1]) {
            Arrays.fill(column, templateChunk);
        }
        when(worldView.getInstanceTemplateChunks()).thenReturn(chunks);

        Client client = mock(Client.class);
        when(client.getTopLevelWorldView()).thenReturn(worldView);
        when(client.getWorldView(anyInt())).thenReturn(worldView);

        ClientThread clientThread = mock(ClientThread.class);
        when(clientThread.runOnClientThreadOptional(any(Callable.class)))
                .thenAnswer(inv -> Optional.ofNullable(((Callable<Object>) inv.getArgument(0)).call()));

        microbot = Mockito.mockStatic(Microbot.class);
        microbot.when(Microbot::getClient).thenReturn(client);
        microbot.when(Microbot::getClientThread).thenReturn(clientThread);
    }

    @After
    public void tearDown() {
        microbot.close();
    }

    @Test
    public void realInstanceTargetIsConvertedToTemplateSpaceOfPlayer() {
        WorldPoint aligned = Rs2WalkerMovement.alignTargetToPlayerSpace(REAL_TARGET, TEMPLATE_PLAYER);

        assertEquals(TEMPLATE_TARGET, aligned);
        assertEquals(2, aligned.getX() - TEMPLATE_PLAYER.getX());
        assertEquals(1, aligned.getY() - TEMPLATE_PLAYER.getY());
    }

    @Test
    public void templateTargetIsLeftUnchanged() {
        assertSame(TEMPLATE_TARGET, Rs2WalkerMovement.alignTargetToPlayerSpace(TEMPLATE_TARGET, TEMPLATE_PLAYER));
    }

    @Test
    public void playerAlreadyInRealSpaceKeepsRealTarget() {
        WorldPoint realPlayer = new WorldPoint(12280, 14708, 1);

        assertSame(REAL_TARGET, Rs2WalkerMovement.alignTargetToPlayerSpace(REAL_TARGET, realPlayer));
    }

    @Test
    public void outsideInstanceTargetIsLeftUnchanged() {
        when(worldView.isInstance()).thenReturn(false);
        WorldPoint target = new WorldPoint(12282, 14709, 1);

        assertSame(target, Rs2WalkerMovement.alignTargetToPlayerSpace(target, TEMPLATE_PLAYER));
    }

    @Test
    public void unavailableClientThreadKeepsOriginalTarget() {
        ClientThread clientThread = mock(ClientThread.class);
        when(clientThread.runOnClientThreadOptional(any(Callable.class))).thenReturn(Optional.empty());
        microbot.when(Microbot::getClientThread).thenReturn(clientThread);

        assertSame(REAL_TARGET, Rs2WalkerMovement.alignTargetToPlayerSpace(REAL_TARGET, TEMPLATE_PLAYER));
    }
}
