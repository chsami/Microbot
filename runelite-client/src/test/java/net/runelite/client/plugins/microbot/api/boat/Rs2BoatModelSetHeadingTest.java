package net.runelite.client.plugins.microbot.api.boat;

import java.awt.Rectangle;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.function.Supplier;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.WorldEntity;
import net.runelite.api.WorldView;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.api.boat.data.Heading;
import net.runelite.client.plugins.microbot.api.boat.models.Rs2BoatModel;
import net.runelite.client.plugins.microbot.util.menu.NewMenuEntry;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

public class Rs2BoatModelSetHeadingTest {
    private static final int TOP_LEVEL_WORLD_VIEW_ID = -1;
    private static final int BOAT_WORLD_VIEW_ID = 7;

    private MockedStatic<Microbot> microbot;
    private Client client;
    private Player player;
    private WorldView boatWorldView;
    private Rs2BoatModel boat;

    @Before
    @SuppressWarnings("unchecked")
    public void setUp() {
        client = mock(Client.class);
        player = mock(Player.class);
        boatWorldView = mock(WorldView.class);
        WorldView topLevel = mock(WorldView.class);
        ClientThread clientThread = mock(ClientThread.class);
        when(clientThread.invoke(any(Supplier.class)))
                .thenAnswer(invocation -> ((Supplier<Object>) invocation.getArgument(0)).get());
        when(clientThread.runOnClientThreadOptional(any(Callable.class)))
                .thenAnswer(invocation -> Optional.ofNullable(((Callable<Object>) invocation.getArgument(0)).call()));

        when(client.getLocalPlayer()).thenReturn(player);
        when(player.getWorldView()).thenReturn(boatWorldView);
        when(boatWorldView.getId()).thenReturn(BOAT_WORLD_VIEW_ID);
        when(topLevel.getId()).thenReturn(TOP_LEVEL_WORLD_VIEW_ID);
        when(client.getTopLevelWorldView()).thenReturn(topLevel);
        when(client.getCanvasWidth()).thenReturn(765);
        when(client.getCanvasHeight()).thenReturn(503);

        microbot = mockStatic(Microbot.class);
        microbot.when(Microbot::getClient).thenReturn(client);
        microbot.when(Microbot::getClientThread).thenReturn(clientThread);

        boat = new Rs2BoatModel(mock(WorldEntity.class));
    }

    @After
    public void tearDown() {
        microbot.close();
    }

    private NewMenuEntry invokedEntry() {
        ArgumentCaptor<NewMenuEntry> entry = ArgumentCaptor.forClass(NewMenuEntry.class);
        microbot.verify(() -> Microbot.doInvoke(entry.capture(), any(Rectangle.class)));
        return entry.getValue();
    }

    @Test
    public void doesNotInvokeWhenLocalPlayerIsMissing() {
        when(client.getLocalPlayer()).thenReturn(null);

        boat.setHeading(Heading.NORTH);

        microbot.verify(() -> Microbot.doInvoke(any(NewMenuEntry.class), any(Rectangle.class)), never());
    }

    @Test
    public void usesTopLevelWorldViewWhenPlayerWorldViewIsMissing() {
        when(player.getWorldView()).thenReturn(null);

        boat.setHeading(Heading.NORTH);

        assertEquals(TOP_LEVEL_WORLD_VIEW_ID, invokedEntry().getWorldViewId());
    }

    @Test
    public void usesPlayerWorldViewWhenOnBoat() {
        boat.setHeading(Heading.NORTH);

        NewMenuEntry entry = invokedEntry();
        assertEquals(BOAT_WORLD_VIEW_ID, entry.getWorldViewId());
        assertEquals(Heading.NORTH.getValue(), entry.getIdentifier());
    }
}
