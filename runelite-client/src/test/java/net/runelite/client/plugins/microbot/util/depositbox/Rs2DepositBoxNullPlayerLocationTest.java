package net.runelite.client.plugins.microbot.util.depositbox;

import net.runelite.api.coords.WorldPoint;
import net.runelite.client.plugins.microbot.util.inventory.Rs2Inventory;
import net.runelite.client.plugins.microbot.util.player.Rs2Player;
import net.runelite.client.plugins.microbot.util.tile.Rs2Tile;
import net.runelite.client.plugins.microbot.util.walker.Rs2Walker;
import net.runelite.client.plugins.microbot.util.widget.Rs2Widget;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.Collections;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.never;

public class Rs2DepositBoxNullPlayerLocationTest {

    private static final WorldPoint LUMBRIDGE = new WorldPoint(3222, 3218, 0);

    private MockedStatic<Rs2Widget> widgets;
    private MockedStatic<Rs2Player> player;
    private MockedStatic<Rs2Walker> walker;
    private MockedStatic<Rs2Inventory> inventory;
    private MockedStatic<Rs2Tile> tile;

    @Before
    public void setUp() {
        widgets = Mockito.mockStatic(Rs2Widget.class);
        widgets.when(Rs2Widget::isDepositBoxWidgetOpen).thenReturn(false);
        player = Mockito.mockStatic(Rs2Player.class);
        walker = Mockito.mockStatic(Rs2Walker.class);
        inventory = Mockito.mockStatic(Rs2Inventory.class);
        tile = Mockito.mockStatic(Rs2Tile.class);
    }

    @After
    public void tearDown() {
        tile.close();
        inventory.close();
        walker.close();
        player.close();
        widgets.close();
    }

    @Test
    public void walkToAndUseReturnsFalseWithoutWalkingWhenPlayerLocationIsNull() {
        player.when(Rs2Player::getWorldLocation).thenReturn(null);

        assertFalse(Rs2DepositBox.walkToAndUseDepositBox(DepositBoxLocation.EDGEVILLE));

        walker.verifyNoInteractions();
        player.verify(() -> Rs2Player.toggleRunEnergy(anyBoolean()), never());
    }

    @Test
    public void walkToAndUseWalksToDepositBoxWhenPlayerIsFarAway() {
        player.when(Rs2Player::getWorldLocation).thenReturn(LUMBRIDGE);

        assertFalse(Rs2DepositBox.walkToAndUseDepositBox(DepositBoxLocation.EDGEVILLE));

        walker.verify(() -> Rs2Walker.walkTo(DepositBoxLocation.EDGEVILLE.getWorldPoint()));
    }

    @Test
    public void walkToReturnsFalseWithoutWalkingWhenPlayerLocationIsNull() {
        player.when(Rs2Player::getWorldLocation).thenReturn(null);

        assertFalse(Rs2DepositBox.walkToDepositBox(DepositBoxLocation.EDGEVILLE));

        walker.verifyNoInteractions();
        player.verify(() -> Rs2Player.toggleRunEnergy(anyBoolean()), never());
    }

    @Test
    public void walkToReturnsFalseWhenPlayerLocationIsLostDuringWalk() {
        player.when(Rs2Player::getWorldLocation).thenReturn(LUMBRIDGE, (WorldPoint) null);

        assertFalse(Rs2DepositBox.walkToDepositBox(DepositBoxLocation.EDGEVILLE));

        walker.verify(() -> Rs2Walker.walkTo(DepositBoxLocation.EDGEVILLE.getWorldPoint(), 4));
    }

    @Test
    public void walkToReturnsTrueWhenPlayerArrives() {
        player.when(Rs2Player::getWorldLocation).thenReturn(DepositBoxLocation.EDGEVILLE.getWorldPoint());

        assertTrue(Rs2DepositBox.walkToDepositBox(DepositBoxLocation.EDGEVILLE));
    }

    @Test
    public void walkBackReturnsFalseWithoutWalkingWhenPlayerLocationIsNull() {
        inventory.when(Rs2Inventory::getEmptySlots).thenReturn(10);
        player.when(Rs2Player::getWorldLocation).thenReturn(null);

        assertFalse(Rs2DepositBox.bankItemsAndWalkBackToOriginalPosition(Collections.singletonList("Raw shrimps"), LUMBRIDGE));

        walker.verifyNoInteractions();
        tile.verifyNoInteractions();
    }

    @Test
    public void walkBackReturnsFalseWhenPlayerLocationIsLostAfterWalking() {
        inventory.when(Rs2Inventory::getEmptySlots).thenReturn(10);
        tile.when(() -> Rs2Tile.isTileReachable(LUMBRIDGE)).thenReturn(true);
        player.when(Rs2Player::getWorldLocation).thenReturn(LUMBRIDGE, (WorldPoint) null);

        assertFalse(Rs2DepositBox.bankItemsAndWalkBackToOriginalPosition(Collections.singletonList("Raw shrimps"), LUMBRIDGE));

        walker.verify(() -> Rs2Walker.walkFastCanvas(LUMBRIDGE));
    }

    @Test
    public void walkBackReturnsTrueWhenPlayerIsAtInitialLocation() {
        inventory.when(Rs2Inventory::getEmptySlots).thenReturn(10);
        tile.when(() -> Rs2Tile.isTileReachable(LUMBRIDGE)).thenReturn(true);
        player.when(Rs2Player::getWorldLocation).thenReturn(LUMBRIDGE);

        assertTrue(Rs2DepositBox.bankItemsAndWalkBackToOriginalPosition(Collections.singletonList("Raw shrimps"), LUMBRIDGE));
    }
}
