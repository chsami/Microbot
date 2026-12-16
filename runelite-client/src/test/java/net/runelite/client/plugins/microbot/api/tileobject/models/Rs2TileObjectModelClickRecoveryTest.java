package net.runelite.client.plugins.microbot.api.tileobject.models;

import java.awt.Rectangle;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.function.Supplier;
import net.runelite.api.Client;
import net.runelite.api.MenuAction;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Player;
import net.runelite.api.Scene;
import net.runelite.api.TileObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.util.camera.Rs2Camera;
import net.runelite.client.plugins.microbot.util.menu.NewMenuEntry;
import net.runelite.client.plugins.microbot.util.player.Rs2Player;
import net.runelite.client.plugins.microbot.util.walker.Rs2Walker;
import net.runelite.client.plugins.microbot.util.walker.recovery.CantReachTargetRecovery;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;

public class Rs2TileObjectModelClickRecoveryTest {

    private static final int OBJECT_ID = 1530;
    private static final WorldPoint DOOR = new WorldPoint(3200, 3200, 0);
    private static final CantReachTargetRecovery.Target DOOR_TARGET = CantReachTargetRecovery.objectTarget(OBJECT_ID, DOOR);

    private MockedStatic<Microbot> microbot;
    private MockedStatic<Rs2Walker> walker;
    private MockedStatic<Rs2Camera> camera;
    private Client client;
    private TileObject object;
    private Player player;
    private boolean savedDetection;
    private boolean savedCantReach;
    private int savedRetries;
    private boolean savedPauseAll;

    private static LocalPoint scene(int x, int y) {
        return new LocalPoint(x * 128 + 64, y * 128 + 64, -1);
    }

    @Before
    public void setUp() {
        savedDetection = Microbot.isCantReachTargetDetectionEnabled;
        savedCantReach = Microbot.cantReachTarget;
        savedRetries = Microbot.cantReachTargetRetries;
        Microbot.isCantReachTargetDetectionEnabled = true;
        Microbot.cantReachTarget = false;
        Microbot.cantReachTargetRetries = 0;
        CantReachTargetRecovery.reset();

        client = mock(Client.class);
        ObjectComposition composition = mock(ObjectComposition.class);
        when(composition.getActions()).thenReturn(new String[]{"Open", null, null, null, null});
        when(composition.getName()).thenReturn("Door");
        when(client.getObjectDefinition(OBJECT_ID)).thenReturn(composition);
        player = mock(Player.class);
        when(player.getLocalLocation()).thenReturn(scene(50, 50));
        when(client.getLocalPlayer()).thenReturn(player);

        ClientThread clientThread = mock(ClientThread.class);
        when(clientThread.invoke(any(Supplier.class))).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(0)).get());
        when(clientThread.runOnClientThreadOptional(any())).thenAnswer(inv -> Optional.ofNullable(((Callable<?>) inv.getArgument(0)).call()));

        microbot = Mockito.mockStatic(Microbot.class);
        microbot.when(Microbot::getClient).thenReturn(client);
        microbot.when(Microbot::getClientThread).thenReturn(clientThread);
        microbot.when(Microbot::isLoggedIn).thenReturn(true);
        savedPauseAll = Microbot.pauseAllScripts.getAndSet(false);
        walker = Mockito.mockStatic(Rs2Walker.class);
        camera = Mockito.mockStatic(Rs2Camera.class);
        camera.when(() -> Rs2Camera.isTileOnScreen(any(LocalPoint.class))).thenReturn(true);

        object = mock(TileObject.class);
        when(object.getId()).thenReturn(OBJECT_ID);
        when(object.getWorldLocation()).thenReturn(DOOR);
        when(object.getLocalLocation()).thenReturn(scene(52, 50));
        when(object.getWorldView()).thenReturn(mock(WorldView.class));
    }

    @After
    public void tearDown() {
        camera.close();
        walker.close();
        microbot.close();
        CantReachTargetRecovery.reset();
        Microbot.isCantReachTargetDetectionEnabled = savedDetection;
        Microbot.cantReachTarget = savedCantReach;
        Microbot.cantReachTargetRetries = savedRetries;
        Microbot.pauseAllScripts.set(savedPauseAll);
        Thread.interrupted();
    }

    @Test
    public void clicksWithoutWalkingWhenNothingFailed() {
        assertTrue(new Rs2TileObjectModel(object).click("Open"));

        walker.verify(() -> Rs2Walker.walkTo(any(WorldPoint.class), anyInt()), never());
        microbot.verify(() -> Microbot.doInvoke(any(NewMenuEntry.class), any(Rectangle.class)), times(1));
    }

    @Test
    public void walksBesideTheObjectThenClicksAfterCantReach() {
        gameRefusesClickOn(DOOR_TARGET);
        walker.when(() -> Rs2Walker.walkTo(eq(DOOR), eq(2))).thenReturn(true);

        assertTrue(new Rs2TileObjectModel(object).click("Open"));

        walker.verify(() -> Rs2Walker.walkTo(eq(DOOR), eq(2)), times(1));
        microbot.verify(() -> Microbot.doInvoke(any(NewMenuEntry.class), any(Rectangle.class)), times(1));
        assertFalse(Microbot.cantReachTarget);
        assertEquals(0, Microbot.cantReachTargetRetries);
    }

    @Test
    public void clicksFromWhereThePlayerStandsWhenTheRecoveryWalkStopsFarFromTheObject() {
        gameRefusesClickOn(DOOR_TARGET);
        when(player.getLocalLocation()).thenReturn(scene(48, 50));
        walker.when(() -> Rs2Walker.walkTo(eq(DOOR), eq(2))).thenReturn(false);
        boolean savedPause = Microbot.pauseAllScripts.get();
        try {
            assertTrue(new Rs2TileObjectModel(object).click("Open"));

            walker.verify(() -> Rs2Walker.walkTo(eq(DOOR), eq(2)), times(1));
            microbot.verify(() -> Microbot.doInvoke(any(NewMenuEntry.class), any(Rectangle.class)), times(1));
            microbot.verify(() -> Microbot.showMessage(any(String.class)), never());
            assertFalse(Microbot.cantReachTarget);
            assertEquals(1, Microbot.cantReachTargetRetries);
            assertEquals(savedPause, Microbot.pauseAllScripts.get());
            microbot.verify(() -> Microbot.log(
                    "[Interact] Could not walk next to Door (1530), trying the click from 4 tile(s) away (attempt 1 of up to 5)"),
                    times(1));
        } finally {
            Microbot.pauseAllScripts.set(savedPause);
        }
    }

    @Test
    public void aCancelledRecoveryWalkSendsNoClick() {
        gameRefusesClickOn(DOOR_TARGET);
        walker.when(() -> Rs2Walker.walkTo(eq(DOOR), eq(2))).thenAnswer(inv -> {
            Thread.currentThread().interrupt();
            return false;
        });

        assertFalse(new Rs2TileObjectModel(object).click("Open"));
        Thread.interrupted();

        microbot.verify(() -> Microbot.doInvoke(any(NewMenuEntry.class), any(Rectangle.class)), never());
        microbot.verify(() -> Microbot.log(contains("Could not walk")), never());
        assertTrue(Microbot.cantReachTarget);
    }

    @Test
    public void aRecoveryWalkEndedByALogoutSendsNoClick() {
        gameRefusesClickOn(DOOR_TARGET);
        walker.when(() -> Rs2Walker.walkTo(eq(DOOR), eq(2))).thenReturn(false);
        microbot.when(Microbot::isLoggedIn).thenReturn(false);

        assertFalse(new Rs2TileObjectModel(object).click("Open"));

        microbot.verify(() -> Microbot.doInvoke(any(NewMenuEntry.class), any(Rectangle.class)), never());
        microbot.verify(() -> Microbot.log(contains("Could not walk")), never());
    }

    @Test
    public void anUnknownDistanceKeepsTheFlagForTheNextClick() {
        gameRefusesClickOn(DOOR_TARGET);
        walker.when(() -> Rs2Walker.walkTo(eq(DOOR), eq(2))).thenReturn(false);
        when(client.getLocalPlayer()).thenReturn(null);
        try (MockedStatic<Rs2Player> rs2Player = Mockito.mockStatic(Rs2Player.class)) {
            assertFalse(new Rs2TileObjectModel(object).click("Open"));

            microbot.verify(() -> Microbot.doInvoke(any(NewMenuEntry.class), any(Rectangle.class)), never());
            microbot.verify(() -> Microbot.log(
                    "[Interact] Could not walk next to Door (1530) and cannot see it from here, will try again"),
                    times(1));
            assertTrue(Microbot.cantReachTarget);
            assertEquals(1, Microbot.cantReachTargetRetries);
        }
    }

    @Test
    public void aCantReachForAnotherObjectDoesNotHijackTheClick() {
        gameRefusesClickOn(CantReachTargetRecovery.objectTarget(41305, new WorldPoint(3135, 2840, 0)));

        assertTrue(new Rs2TileObjectModel(object).click("Open"));

        walker.verify(() -> Rs2Walker.walkTo(any(WorldPoint.class), anyInt()), never());
        microbot.verify(() -> Microbot.doInvoke(any(NewMenuEntry.class), any(Rectangle.class)), times(1));
        assertFalse(Microbot.cantReachTarget);
        assertEquals(0, Microbot.cantReachTargetRetries);
    }

    @Test
    public void aCantReachForTheSameObjectIdOnAnotherTileDoesNotHijackTheClick() {
        gameRefusesClickOn(CantReachTargetRecovery.objectTarget(OBJECT_ID, new WorldPoint(3210, 3200, 0)));

        assertTrue(new Rs2TileObjectModel(object).click("Open"));

        walker.verify(() -> Rs2Walker.walkTo(any(WorldPoint.class), anyInt()), never());
        assertFalse(Microbot.cantReachTarget);
    }

    @Test
    public void aCantReachAfterAClickThatDidNotGoThroughTheModelDoesNotHijackTheClick() {
        CantReachTargetRecovery.clicking(DOOR_TARGET);
        CantReachTargetRecovery.menuClicked(MenuAction.GAME_OBJECT_FIRST_OPTION, OBJECT_ID);
        CantReachTargetRecovery.menuClicked(MenuAction.GAME_OBJECT_SECOND_OPTION, OBJECT_ID);
        CantReachTargetRecovery.cantReach();

        assertTrue(new Rs2TileObjectModel(object).click("Open"));

        walker.verify(() -> Rs2Walker.walkTo(any(WorldPoint.class), anyInt()), never());
        assertFalse(Microbot.cantReachTarget);
    }

    @Test
    public void theClickRecordsItsObjectForTheNextCantReach() {
        assertTrue(new Rs2TileObjectModel(object).click("Open"));
        CantReachTargetRecovery.menuClicked(MenuAction.GAME_OBJECT_FIRST_OPTION, OBJECT_ID);
        CantReachTargetRecovery.cantReach();
        walker.when(() -> Rs2Walker.walkTo(eq(DOOR), eq(2))).thenReturn(true);

        assertTrue(new Rs2TileObjectModel(object).click("Open"));

        walker.verify(() -> Rs2Walker.walkTo(eq(DOOR), eq(2)), times(1));
    }

    @Test
    public void clicksWhenTheRecoveryWalkEndsWithinRangeOfTheObject() {
        gameRefusesClickOn(DOOR_TARGET);
        walker.when(() -> Rs2Walker.walkTo(eq(DOOR), eq(2))).thenReturn(false);
        boolean savedPause = Microbot.pauseAllScripts.get();
        try {
            assertTrue(new Rs2TileObjectModel(object).click("Open"));

            walker.verify(() -> Rs2Walker.walkTo(eq(DOOR), eq(2)), times(1));
            microbot.verify(() -> Microbot.doInvoke(any(NewMenuEntry.class), any(Rectangle.class)), times(1));
            microbot.verify(() -> Microbot.showMessage(any(String.class)), never());
            assertFalse(Microbot.cantReachTarget);
            assertEquals(1, Microbot.cantReachTargetRetries);
            assertEquals(savedPause, Microbot.pauseAllScripts.get());
        } finally {
            Microbot.pauseAllScripts.set(savedPause);
        }
    }

    @Test
    public void pausesOnlyAfterTheGameKeepsRefusingClicksBesideTheObject() {
        assertPausesOnlyAfterTheGameKeepsRefusingClicks();
    }

    @Test
    public void pausesOnlyAfterTheGameKeepsRefusingClicksFromFarAway() {
        when(player.getLocalLocation()).thenReturn(scene(48, 50));
        assertPausesOnlyAfterTheGameKeepsRefusingClicks();
    }

    private void assertPausesOnlyAfterTheGameKeepsRefusingClicks() {
        walker.when(() -> Rs2Walker.walkTo(eq(DOOR), eq(2))).thenReturn(false);
        boolean savedPause = Microbot.pauseAllScripts.get();
        try {
            Microbot.pauseAllScripts.set(false);
            gameRefusesClickOn(DOOR_TARGET);
            int sent = 0;
            boolean clicked = true;
            while (clicked && sent < 10) {
                clicked = new Rs2TileObjectModel(object).click("Open");
                if (clicked) {
                    sent++;
                    CantReachTargetRecovery.menuClicked(MenuAction.GAME_OBJECT_FIRST_OPTION, OBJECT_ID);
                    CantReachTargetRecovery.cantReach();
                }
            }

            assertFalse(clicked);
            assertTrue(sent >= 3 && sent <= 5);
            assertTrue(Microbot.pauseAllScripts.get());
            microbot.verify(() -> Microbot.showMessage(any(String.class)), times(1));
        } finally {
            Microbot.pauseAllScripts.set(savedPause);
        }
    }

    private static void gameRefusesClickOn(CantReachTargetRecovery.Target target) {
        CantReachTargetRecovery.clicking(target);
        CantReachTargetRecovery.menuClicked(MenuAction.GAME_OBJECT_FIRST_OPTION, target.getIdentifier());
        CantReachTargetRecovery.cantReach();
    }

    @Test
    public void pausesScriptsOnceRetriesAreExhausted() {
        gameRefusesClickOn(DOOR_TARGET);
        for (int i = 0; i < 5; i++) {
            CantReachTargetRecovery.countAttempt();
        }
        boolean savedPause = Microbot.pauseAllScripts.get();
        try {
            assertFalse(new Rs2TileObjectModel(object).click("Open"));

            assertTrue(Microbot.pauseAllScripts.get());
            walker.verify(() -> Rs2Walker.walkTo(any(WorldPoint.class), anyInt()), never());
            microbot.verify(() -> Microbot.doInvoke(any(NewMenuEntry.class), any(Rectangle.class)), never());
            microbot.verify(() -> Microbot.showMessage(contains("for 5 times")), times(1));
        } finally {
            Microbot.pauseAllScripts.set(savedPause);
        }
    }

    @Test
    public void exhaustedFailsafeDoesNotLatchForLaterClicks() {
        gameRefusesClickOn(DOOR_TARGET);
        for (int i = 0; i < 5; i++) {
            CantReachTargetRecovery.countAttempt();
        }
        boolean savedPause = Microbot.pauseAllScripts.get();
        try {
            assertFalse(new Rs2TileObjectModel(object).click("Open"));

            assertFalse(Microbot.cantReachTarget);
            assertEquals(0, Microbot.cantReachTargetRetries);

            Microbot.pauseAllScripts.set(false);
            assertTrue(new Rs2TileObjectModel(object).click("Open"));

            microbot.verify(() -> Microbot.showMessage(any(String.class)), times(1));
            microbot.verify(() -> Microbot.doInvoke(any(NewMenuEntry.class), any(Rectangle.class)), times(1));
            assertFalse(Microbot.pauseAllScripts.get());
        } finally {
            Microbot.pauseAllScripts.set(savedPause);
        }
    }

    @Test
    public void walksToTheTemplateTileInAnInstance() {
        WorldPoint instanceTile = new WorldPoint(12630, 12568, 0);
        WorldPoint templateTile = new WorldPoint(1878, 7096, 0);
        int[][][] chunks = new int[4][13][13];
        chunks[0][5][6] = (234 << 14) | (887 << 3);
        Scene scene = mock(Scene.class);
        when(scene.isInstance()).thenReturn(true);
        when(scene.getInstanceTemplateChunks()).thenReturn(chunks);
        WorldView topLevel = mock(WorldView.class);
        when(topLevel.getScene()).thenReturn(scene);
        when(topLevel.getId()).thenReturn(-1);
        when(topLevel.getBaseX()).thenReturn(12584);
        when(topLevel.getBaseY()).thenReturn(12520);
        when(topLevel.getSizeX()).thenReturn(104);
        when(topLevel.getSizeY()).thenReturn(104);
        when(client.getTopLevelWorldView()).thenReturn(topLevel);
        when(object.getWorldLocation()).thenReturn(instanceTile);
        gameRefusesClickOn(CantReachTargetRecovery.objectTarget(OBJECT_ID, instanceTile));
        walker.when(() -> Rs2Walker.walkTo(eq(templateTile), eq(2))).thenReturn(true);

        assertTrue(new Rs2TileObjectModel(object).click("Open"));

        walker.verify(() -> Rs2Walker.walkTo(eq(templateTile), eq(2)), times(1));
        walker.verify(() -> Rs2Walker.walkTo(eq(instanceTile), anyInt()), never());
        assertFalse(Microbot.cantReachTarget);
    }

    @Test
    public void clicksWithoutWalkingOrCountingOnTheClientThread() {
        gameRefusesClickOn(DOOR_TARGET);
        when(client.isClientThread()).thenReturn(true);

        assertTrue(new Rs2TileObjectModel(object).click("Open"));

        walker.verify(() -> Rs2Walker.walkTo(any(WorldPoint.class), anyInt()), never());
        microbot.verify(() -> Microbot.showMessage(any(String.class)), never());
        microbot.verify(() -> Microbot.doInvoke(any(NewMenuEntry.class), any(Rectangle.class)), times(1));
        assertEquals(0, Microbot.cantReachTargetRetries);
    }

    @Test
    public void walksTowardObjectsOutOfInteractRange() {
        when(player.getLocalLocation()).thenReturn(scene(0, 0));
        when(object.getLocalLocation()).thenReturn(scene(60, 0));

        assertFalse(new Rs2TileObjectModel(object).click("Open"));

        walker.verify(() -> Rs2Walker.walkTo(DOOR), times(1));
        microbot.verify(() -> Microbot.doInvoke(any(NewMenuEntry.class), any(Rectangle.class)), never());
    }
}
