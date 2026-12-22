package net.runelite.client.plugins.microbot.api.tileitem;

import java.awt.Rectangle;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.function.Supplier;
import net.runelite.api.Client;
import net.runelite.api.ItemComposition;
import net.runelite.api.MenuAction;
import net.runelite.api.Tile;
import net.runelite.api.TileItem;
import net.runelite.api.coords.LocalPoint;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.api.tileitem.models.Rs2TileItemModel;
import net.runelite.client.plugins.microbot.util.camera.Rs2Camera;
import net.runelite.client.plugins.microbot.util.menu.NewMenuEntry;
import net.runelite.client.plugins.microbot.util.misc.Rs2UiHelper;
import net.runelite.client.plugins.microbot.util.reflection.Rs2Reflection;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

public class Rs2TileItemModelSpellTargetTest {

    private static final int ONYX_BOLT_TIPS = 9194;

    private MockedStatic<Microbot> microbot;
    private MockedStatic<Rs2Reflection> reflection;
    private MockedStatic<Rs2Camera> camera;
    private MockedStatic<Rs2UiHelper> uiHelper;
    private Client client;
    private Rs2TileItemModel model;

    @Before
    @SuppressWarnings("unchecked")
    public void setUp() throws Exception {
        client = mock(Client.class);
        ItemComposition composition = mock(ItemComposition.class);
        when(composition.getName()).thenReturn("Onyx bolt tips");
        when(client.getItemDefinition(anyInt())).thenReturn(composition);

        ClientThread clientThread = mock(ClientThread.class);
        when(clientThread.runOnClientThreadOptional(any(Callable.class)))
                .thenAnswer(inv -> Optional.ofNullable(((Callable<?>) inv.getArgument(0)).call()));
        when(clientThread.invoke(any(Supplier.class)))
                .thenAnswer(inv -> ((Supplier<?>) inv.getArgument(0)).get());

        microbot = Mockito.mockStatic(Microbot.class);
        microbot.when(Microbot::getClient).thenReturn(client);
        microbot.when(Microbot::getClientThread).thenReturn(clientThread);

        reflection = Mockito.mockStatic(Rs2Reflection.class);
        reflection.when(() -> Rs2Reflection.getGroundItemActions(any()))
                .thenReturn(new String[]{null, null, "Take", null, null});

        camera = Mockito.mockStatic(Rs2Camera.class);
        camera.when(() -> Rs2Camera.isTileOnScreen(any(LocalPoint.class))).thenReturn(true);

        uiHelper = Mockito.mockStatic(Rs2UiHelper.class);
        uiHelper.when(() -> Rs2UiHelper.clearClickArea(any(Supplier.class), any(Runnable.class), anyString()))
                .thenReturn(new Rectangle(10, 10, 20, 20));

        Tile tile = mock(Tile.class);
        when(tile.getLocalLocation()).thenReturn(new LocalPoint(6400, 6528, -1));
        TileItem tileItem = mock(TileItem.class);
        when(tileItem.getId()).thenReturn(ONYX_BOLT_TIPS);
        model = new Rs2TileItemModel(tile, tileItem);
    }

    @After
    public void tearDown() {
        uiHelper.close();
        camera.close();
        reflection.close();
        microbot.close();
    }

    @Test
    public void castWithSelectedSpellTargetsGroundItem() {
        when(client.isWidgetSelected()).thenReturn(true);

        assertTrue(model.click("Cast"));

        NewMenuEntry entry = captureInvokedEntry();
        assertEquals("Cast", entry.getOption());
        assertEquals(MenuAction.WIDGET_TARGET_ON_GROUND_ITEM, entry.getType());
        assertEquals(ONYX_BOLT_TIPS, entry.getIdentifier());
        assertEquals(50, entry.getParam0());
        assertEquals(51, entry.getParam1());
    }

    @Test
    public void castWithoutSelectedSpellIsNotDispatched() {
        when(client.isWidgetSelected()).thenReturn(false);

        assertFalse(model.click("Cast"));

        microbot.verify(() -> Microbot.doInvoke(any(NewMenuEntry.class), any(Rectangle.class)), never());
    }

    @Test
    public void takeWithSelectedSpellStillPicksUp() {
        when(client.isWidgetSelected()).thenReturn(true);

        assertTrue(model.click("Take"));

        NewMenuEntry entry = captureInvokedEntry();
        assertEquals("Take", entry.getOption());
        assertEquals(MenuAction.GROUND_ITEM_THIRD_OPTION, entry.getType());
    }

    private NewMenuEntry captureInvokedEntry() {
        ArgumentCaptor<NewMenuEntry> captor = ArgumentCaptor.forClass(NewMenuEntry.class);
        microbot.verify(() -> Microbot.doInvoke(captor.capture(), any(Rectangle.class)));
        return captor.getValue();
    }
}
