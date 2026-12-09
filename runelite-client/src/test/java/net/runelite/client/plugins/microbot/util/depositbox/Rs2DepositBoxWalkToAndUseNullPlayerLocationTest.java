package net.runelite.client.plugins.microbot.util.depositbox;

import net.runelite.api.coords.WorldPoint;
import net.runelite.client.plugins.microbot.util.player.Rs2Player;
import net.runelite.client.plugins.microbot.util.walker.Rs2Walker;
import net.runelite.client.plugins.microbot.util.widget.Rs2Widget;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import static org.junit.Assert.assertFalse;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.never;

public class Rs2DepositBoxWalkToAndUseNullPlayerLocationTest {

    private MockedStatic<Rs2Widget> widgets;
    private MockedStatic<Rs2Player> player;
    private MockedStatic<Rs2Walker> walker;

    @Before
    public void setUp() {
        widgets = Mockito.mockStatic(Rs2Widget.class);
        widgets.when(Rs2Widget::isDepositBoxWidgetOpen).thenReturn(false);
        player = Mockito.mockStatic(Rs2Player.class);
        walker = Mockito.mockStatic(Rs2Walker.class);
    }

    @After
    public void tearDown() {
        walker.close();
        player.close();
        widgets.close();
    }

    @Test
    public void returnsFalseWithoutWalkingWhenPlayerLocationIsNull() {
        player.when(Rs2Player::getWorldLocation).thenReturn(null);

        assertFalse(Rs2DepositBox.walkToAndUseDepositBox(DepositBoxLocation.EDGEVILLE));

        walker.verifyNoInteractions();
        player.verify(() -> Rs2Player.toggleRunEnergy(anyBoolean()), never());
    }

    @Test
    public void walksToDepositBoxWhenPlayerIsFarAway() {
        WorldPoint lumbridge = new WorldPoint(3222, 3218, 0);
        player.when(Rs2Player::getWorldLocation).thenReturn(lumbridge);

        assertFalse(Rs2DepositBox.walkToAndUseDepositBox(DepositBoxLocation.EDGEVILLE));

        walker.verify(() -> Rs2Walker.walkTo(DepositBoxLocation.EDGEVILLE.getWorldPoint()));
    }
}
