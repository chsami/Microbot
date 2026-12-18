package net.runelite.client.plugins.microbot.util.cannon;

import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.api.tileobject.Rs2TileObjectCache;
import net.runelite.client.plugins.microbot.api.tileobject.Rs2TileObjectQueryable;
import net.runelite.client.plugins.microbot.api.tileobject.models.Rs2TileObjectModel;
import net.runelite.client.plugins.microbot.util.inventory.Rs2Inventory;
import net.runelite.client.plugins.microbot.util.player.Rs2Player;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class Rs2CannonStateTest {

    private static final WorldPoint CANNON_CENTER = new WorldPoint(3200, 3200, 0);

    private MockedStatic<Microbot> microbot;
    private MockedStatic<Rs2Inventory> inventory;
    private Rs2TileObjectModel cannon;

    @Before
    public void setUp() {
        microbot = Mockito.mockStatic(Microbot.class);
        inventory = Mockito.mockStatic(Rs2Inventory.class);
        inventory.when(() -> Rs2Inventory.hasItemAmount(eq("cannonball"), anyInt(), anyBoolean())).thenReturn(true);

        cannon = mock(Rs2TileObjectModel.class);
        when(cannon.getRuneLiteWorldLocation()).thenReturn(CANNON_CENTER);
        Rs2TileObjectQueryable query = mock(Rs2TileObjectQueryable.class, RETURNS_SELF);
        when(query.nearestOnClientThread(anyInt())).thenReturn(cannon);
        Rs2TileObjectCache cache = mock(Rs2TileObjectCache.class);
        when(cache.query()).thenReturn(query);
        microbot.when(Microbot::getRs2TileObjectCache).thenReturn(cache);
    }

    @After
    public void tearDown() {
        inventory.close();
        microbot.close();
        Microbot.pauseAllScripts.set(false);
    }

    private void varp(int id, int value) {
        microbot.when(() -> Microbot.getVarbitPlayerValue(id)).thenReturn(value);
    }

    private static int coordOf(int x, int y, int plane) {
        return (plane << 28) | (x << 14) | y;
    }

    private void ownCannonAtCenter() {
        varp(VarPlayerID.OWNEDMCANNON, coordOf(CANNON_CENTER.getX() - 1, CANNON_CENTER.getY() - 1, 0));
    }

    @Test
    public void gettersReadTheirVars() {
        varp(VarPlayerID.ROCKTHROWER, 17);
        varp(VarPlayerID.DROPCANNON, 4);
        microbot.when(() -> Microbot.getVarbitValue(VarbitID.MCANNON_DECAYED)).thenReturn(1);
        varp(VarPlayerID.OWNEDMCANNON, coordOf(3199, 3199, 1));

        assertEquals(17, Rs2Cannon.getAmmo());
        assertTrue(Rs2Cannon.isPlaced());
        assertTrue(Rs2Cannon.isDecayed());
        assertEquals(new WorldPoint(3199, 3199, 1), Rs2Cannon.getCannonPosition());

        varp(VarPlayerID.DROPCANNON, 3);
        microbot.when(() -> Microbot.getVarbitValue(VarbitID.MCANNON_DECAYED)).thenReturn(0);
        assertFalse(Rs2Cannon.isPlaced());
        assertFalse(Rs2Cannon.isDecayed());
    }

    @Test
    public void noCannonGivesNullPosition() {
        varp(VarPlayerID.OWNEDMCANNON, 0);
        assertNull(Rs2Cannon.getCannonPosition());
        varp(VarPlayerID.OWNEDMCANNON, -1);
        assertNull(Rs2Cannon.getCannonPosition());
    }

    @Test
    public void allDefaultsWhenVarsAreZero() {
        assertEquals(0, Rs2Cannon.getAmmo());
        assertFalse(Rs2Cannon.isPlaced());
        assertFalse(Rs2Cannon.isDecayed());
        assertNull(Rs2Cannon.getCannonPosition());
    }

    @Test
    public void refillSkipsWhenAmmoAboveThreshold() {
        ownCannonAtCenter();
        varp(VarPlayerID.ROCKTHROWER, 20);
        assertFalse(Rs2Cannon.refill(15));
        assertFalse(Microbot.pauseAllScripts.get());
        verify(cannon, never()).click(anyString());
    }

    @Test
    public void refillReleasesOnlyItsOwnPause() {
        ownCannonAtCenter();
        varp(VarPlayerID.ROCKTHROWER, 0);
        doThrow(new IllegalStateException("boom")).when(cannon).click("Fire");

        Microbot.pauseAllScripts.set(false);
        try {
            Rs2Cannon.refill(15);
            fail("expected throw");
        } catch (IllegalStateException expected) {
            // pause taken by refill must be released
        }
        assertFalse(Microbot.pauseAllScripts.get());

        Microbot.pauseAllScripts.set(true);
        try {
            Rs2Cannon.refill(15);
            fail("expected throw");
        } catch (IllegalStateException expected) {
            // someone else's pause must survive
        }
        assertTrue(Microbot.pauseAllScripts.get());
    }

    @Test
    public void refillSuccessClicksFireTwiceAndReleasesPause() {
        ownCannonAtCenter();
        when(cannon.click("Fire")).thenReturn(true);
        microbot.when(() -> Microbot.getVarbitPlayerValue(VarPlayerID.ROCKTHROWER)).thenReturn(0, 20);
        microbot.when(Microbot::getClient).thenReturn(mock(net.runelite.api.Client.class));
        try (MockedStatic<Rs2Player> player = Mockito.mockStatic(Rs2Player.class)) {
            Microbot.pauseAllScripts.set(false);
            assertTrue(Rs2Cannon.refill(15));
        }
        verify(cannon, times(2)).click("Fire");
        assertFalse(Microbot.pauseAllScripts.get());
    }

    @Test
    public void refillReturnsFalseWhenAmmoNeverRises() {
        ownCannonAtCenter();
        when(cannon.click("Fire")).thenReturn(true);
        varp(VarPlayerID.ROCKTHROWER, 0);
        microbot.when(Microbot::getClient).thenReturn(mock(net.runelite.api.Client.class));
        try (MockedStatic<Rs2Player> player = Mockito.mockStatic(Rs2Player.class)) {
            assertFalse(Rs2Cannon.refill(15));
        }
        verify(cannon, times(1)).click("Fire");
        assertFalse(Microbot.pauseAllScripts.get());
    }

    @Test
    public void refillReturnsAtOnceWhenFireClickFails() {
        ownCannonAtCenter();
        varp(VarPlayerID.ROCKTHROWER, 0);
        when(cannon.click("Fire")).thenReturn(false);
        try (MockedStatic<Rs2Player> player = Mockito.mockStatic(Rs2Player.class)) {
            Microbot.pauseAllScripts.set(false);
            assertFalse(Rs2Cannon.refill(15));
            player.verify(Rs2Player::waitForWalking, never());
        }
        verify(cannon, times(1)).click("Fire");
        assertFalse(Microbot.pauseAllScripts.get());
    }

    @Test
    public void refillAcceptsAmmoThatRisesJustAfterTheTimeout() {
        ownCannonAtCenter();
        when(cannon.click("Fire")).thenReturn(true);
        java.util.concurrent.atomic.AtomicInteger ammo = new java.util.concurrent.atomic.AtomicInteger(0);
        microbot.when(() -> Microbot.getVarbitPlayerValue(VarPlayerID.ROCKTHROWER)).thenAnswer(i -> ammo.get());
        microbot.when(Microbot::getClient).thenReturn(mock(net.runelite.api.Client.class));
        try (MockedStatic<Rs2Player> player = Mockito.mockStatic(Rs2Player.class);
             MockedStatic<net.runelite.client.plugins.microbot.util.Global> global =
                     Mockito.mockStatic(net.runelite.client.plugins.microbot.util.Global.class)) {
            // sleepUntil times out; the varp lands right after
            global.when(() -> net.runelite.client.plugins.microbot.util.Global.sleepUntil(any(), anyInt()))
                    .thenAnswer(i -> {
                        ammo.set(20);
                        return false;
                    });
            assertTrue(Rs2Cannon.refill(15));
        }
        verify(cannon, times(2)).click("Fire");
        assertFalse(Microbot.pauseAllScripts.get());
    }

    @Test
    public void positionReturnedEvenWhenNotPlaced() {
        varp(VarPlayerID.DROPCANNON, 0);
        varp(VarPlayerID.OWNEDMCANNON, coordOf(3200, 3200, 0));
        assertEquals(new WorldPoint(3200, 3200, 0), Rs2Cannon.getCannonPosition());
    }
}
