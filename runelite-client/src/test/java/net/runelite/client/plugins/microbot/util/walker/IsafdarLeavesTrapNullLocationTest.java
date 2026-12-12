package net.runelite.client.plugins.microbot.util.walker;

import net.runelite.api.coords.WorldPoint;
import net.runelite.client.plugins.microbot.util.player.Rs2Player;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class IsafdarLeavesTrapNullLocationTest {

    private MockedStatic<Rs2Player> player;

    @Before
    public void setUp() {
        player = Mockito.mockStatic(Rs2Player.class);
    }

    @After
    public void tearDown() {
        player.close();
    }

    @Test
    public void missingPlayerLocationIsNotInThePit() {
        player.when(Rs2Player::getWorldLocation).thenReturn(null);

        assertFalse(Rs2WalkerTransports.isInIsafdarLeavesTrapPit());
    }

    @Test
    public void missingPlayerLocationHasNotYetLeftThePit() {
        player.when(Rs2Player::getWorldLocation).thenReturn(null);

        assertFalse(Rs2WalkerTransports.hasLeftIsafdarLeavesTrapPit());
    }

    @Test
    public void pitLocationIsInThePit() {
        player.when(Rs2Player::getWorldLocation).thenReturn(new WorldPoint(2200, 9600, 0));

        assertTrue(Rs2WalkerTransports.isInIsafdarLeavesTrapPit());
        assertFalse(Rs2WalkerTransports.hasLeftIsafdarLeavesTrapPit());
    }

    @Test
    public void surfaceLocationHasLeftThePit() {
        player.when(Rs2Player::getWorldLocation).thenReturn(new WorldPoint(2200, 3200, 0));

        assertFalse(Rs2WalkerTransports.isInIsafdarLeavesTrapPit());
        assertTrue(Rs2WalkerTransports.hasLeftIsafdarLeavesTrapPit());
    }
}
