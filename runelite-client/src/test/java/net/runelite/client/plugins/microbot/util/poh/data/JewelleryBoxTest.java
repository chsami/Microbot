package net.runelite.client.plugins.microbot.util.poh.data;

import net.runelite.client.plugins.microbot.util.equipment.JewelleryLocationEnum;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class JewelleryBoxTest {
    @Test
    public void destinationsLabelledDifferentlyInTheBoxUseTheBoxLabel() {
        assertEquals("Burthorpe", JewelleryBox.boxLabelOf(JewelleryLocationEnum.BURTHORPE_GAMES_ROOM));
        assertEquals("Barbarian Outpost", JewelleryBox.boxLabelOf(JewelleryLocationEnum.BARBARIAN_ASSAULT));
        assertEquals("Emir's Arena", JewelleryBox.boxLabelOf(JewelleryLocationEnum.PVP_ARENA));
        assertEquals("Monastery", JewelleryBox.boxLabelOf(JewelleryLocationEnum.EDGEVILLE_MONASTERY));
    }

    @Test
    public void destinationsLabelledTheSameKeepTheirDestinationText() {
        assertEquals("Castle Wars", JewelleryBox.boxLabelOf(JewelleryLocationEnum.CASTLE_WARS));
        assertEquals("Dondakan", JewelleryBox.boxLabelOf(JewelleryLocationEnum.DONDAKAN));
        assertEquals("Farming Guild", JewelleryBox.boxLabelOf(JewelleryLocationEnum.FARMING_GUILD));
    }

    @Test
    public void locationsOutsideTheBoxFallBackToTheirDestinationText() {
        assertEquals("Slayer Tower", JewelleryBox.boxLabelOf(JewelleryLocationEnum.SLAYER_TOWER));
    }
}
