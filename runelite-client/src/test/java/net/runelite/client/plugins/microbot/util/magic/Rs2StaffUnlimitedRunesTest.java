package net.runelite.client.plugins.microbot.util.magic;

import net.runelite.api.EquipmentInventorySlot;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.plugins.microbot.util.equipment.Rs2Equipment;
import net.runelite.client.plugins.microbot.util.inventory.Rs2ItemModel;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class Rs2StaffUnlimitedRunesTest {

    @Test
    public void kodaiWandsProvideWaterRunes() {
        assertEquals(Rs2Staff.KODAI_WAND, Rs2Staff.byItemId(ItemID.KODAI_WAND));
        assertEquals(Rs2Staff.BR_KODAI_WAND, Rs2Staff.byItemId(ItemID.BR_KODAI_WAND));
        assertTrue(Rs2Staff.byItemId(ItemID.KODAI_WAND).provides(Runes.WATER));
        assertTrue(Rs2Staff.byItemId(ItemID.BR_KODAI_WAND).provides(Runes.WATER));
        assertTrue(Rs2Staff.itemIdsProviding(Runes.WATER).contains(ItemID.KODAI_WAND));
    }

    @Test
    public void ornamentedStavesProvideSameRunesAsBaseStaves() {
        assertEquals(Rs2Staff.STEAM_BATTLESTAFF.getRunes(), Rs2Staff.byItemId(ItemID.STEAM_BATTLESTAFF_PRETTY).getRunes());
        assertEquals(Rs2Staff.MYSTIC_STEAM_STAFF.getRunes(), Rs2Staff.byItemId(ItemID.MYSTIC_STEAM_BATTLESTAFF_PRETTY).getRunes());
        assertEquals(Rs2Staff.LAVA_BATTLESTAFF.getRunes(), Rs2Staff.byItemId(ItemID.LAVA_BATTLESTAFF_PRETTY).getRunes());
        assertEquals(Rs2Staff.MYSTIC_LAVA_STAFF.getRunes(), Rs2Staff.byItemId(ItemID.MYSTIC_LAVA_STAFF_PRETTY).getRunes());
    }

    @Test
    public void equippedKodaiWandCountsAsUnlimitedWaterRunes() {
        Rs2ItemModel kodai = Mockito.mock(Rs2ItemModel.class);
        Mockito.when(kodai.getId()).thenReturn(ItemID.KODAI_WAND);
        try (MockedStatic<Rs2Equipment> equipment = Mockito.mockStatic(Rs2Equipment.class)) {
            equipment.when(() -> Rs2Equipment.get(EquipmentInventorySlot.WEAPON)).thenReturn(kodai);
            equipment.when(() -> Rs2Equipment.get(EquipmentInventorySlot.SHIELD)).thenReturn(null);

            RuneFilter equipmentOnly = RuneFilter.builder()
                    .includeInventory(false)
                    .includeRunePouch(false)
                    .includeBank(false)
                    .build();
            Map<Runes, Integer> runes = Rs2Magic.getRunes(equipmentOnly);
            assertEquals(Integer.valueOf(Integer.MAX_VALUE), runes.get(Runes.WATER));
        }
    }
}
