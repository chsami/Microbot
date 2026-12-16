package net.runelite.client.plugins.microbot.util.player;

import net.runelite.api.events.VarbitChanged;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.util.equipment.Rs2Equipment;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.function.Supplier;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class Rs2PlayerStatusTest {
    private MockedStatic<Microbot> microbot;
    private MockedStatic<Rs2Equipment> equipment;

    @Before
    public void setUp() {
        resetStatics();
        microbot = Mockito.mockStatic(Microbot.class);
        equipment = Mockito.mockStatic(Rs2Equipment.class);
        microbot.when(() -> Microbot.getVarbitValue(anyInt())).thenReturn(0);
        microbot.when(() -> Microbot.getVarbitPlayerValue(anyInt())).thenReturn(0);
        equipment.when(() -> Rs2Equipment.isWearing("serpentine helm")).thenReturn(false);
    }

    @After
    public void tearDown() {
        microbot.close();
        equipment.close();
        resetStatics();
    }

    private static void resetStatics() {
        Rs2Player.antiPoisonTime = -1;
        Rs2Player.antiVenomTime = -1;
        Rs2Player.staminaBuffTime = -1;
    }

    private void poison(int value) {
        microbot.when(() -> Microbot.getVarbitPlayerValue(VarPlayerID.POISON)).thenReturn(value);
    }

    private void varbit(int id, int value) {
        microbot.when(() -> Microbot.getVarbitValue(id)).thenReturn(value);
    }

    @Test
    public void poisonTable() {
        // value, poisoned, venomed, immune, antiVenom
        int[][] rows = {
            {-39, 0, 0, 1, 1},
            {-38, 0, 0, 1, 0},
            {-1, 0, 0, 1, 0},
            {0, 0, 0, 0, 0},
            {1, 1, 0, 0, 0},
            {999_999, 1, 0, 0, 0},
            {1_000_000, 0, 1, 0, 0},
        };
        for (int[] r : rows) {
            poison(r[0]);
            assertEquals("poisoned " + r[0], r[1] == 1, Rs2Player.isPoisoned());
            assertEquals("venomed " + r[0], r[2] == 1, Rs2Player.isVenomed());
            assertEquals("immunity " + r[0], r[3] == 1, Rs2Player.hasPoisonImmunity());
            assertEquals("antivenom " + r[0], r[4] == 1, Rs2Player.hasAntiVenomActive());
        }
    }

    @Test
    public void serpentineHelmCountsAsAntiVenom() {
        equipment.when(() -> Rs2Equipment.isWearing("serpentine helm")).thenReturn(true);
        poison(0);
        assertTrue(Rs2Player.hasAntiVenomActive());
    }

    @Test
    public void drinkAntiPoisonPotionReturnsTrueWhenNotPoisoned() {
        poison(0);
        assertTrue(Rs2Player.drinkAntiPoisonPotion());
    }

    @Test
    public void hasAntiPoisonActiveUnchanged() {
        assertFalse(Rs2Player.hasAntiPoisonActive());
        VarbitChanged event = mock(VarbitChanged.class);
        when(event.getVarpId()).thenReturn(VarPlayerID.POISON);
        when(event.getValue()).thenReturn(10);
        Rs2Player.handlePotionTimers(event);
        assertTrue(Rs2Player.hasAntiPoisonActive());
    }

    @Test
    public void timerGettersReadTheCache() {
        Object[][] getters = {
            {VarbitID.ANTIFIRE_POTION, (Supplier<Boolean>) Rs2Player::hasAntiFireActive},
            {VarbitID.SUPER_ANTIFIRE_POTION, (Supplier<Boolean>) Rs2Player::hasSuperAntiFireActive},
            {VarbitID.SUPER_ANTIFIRE_POTION, (Supplier<Boolean>) Rs2Player::hasAntiFireActive},
            {VarbitID.DIVINERANGE_POTION_TIME, (Supplier<Boolean>) Rs2Player::hasDivineRangedActive},
            {VarbitID.DIVINEBASTION_POTION_TIME, (Supplier<Boolean>) Rs2Player::hasDivineBastionActive},
            {VarbitID.DIVINEBASTION_POTION_TIME, (Supplier<Boolean>) Rs2Player::hasDivineRangedActive},
            {VarbitID.DIVINECOMBAT_POTION_TIME, (Supplier<Boolean>) Rs2Player::hasDivineCombatActive},
            {VarbitID.DIVINEMAGIC_POTION_TIME, (Supplier<Boolean>) Rs2Player::hasDivineMagicActive},
            {VarbitID.GOADING_POTION_TIMER, (Supplier<Boolean>) Rs2Player::hasGoadingActive},
            {VarbitID.MOONLIGHT_POTION_TIME, (Supplier<Boolean>) Rs2Player::hasMoonlightActive},
            {VarbitID.STAMINA_DURATION, (Supplier<Boolean>) Rs2Player::hasStaminaBuffActive},
        };
        for (Object[] g : getters) {
            int id = (Integer) g[0];
            @SuppressWarnings("unchecked")
            Supplier<Boolean> getter = (Supplier<Boolean>) g[1];
            varbit(id, 7);
            assertTrue("active " + id, getter.get());
            varbit(id, 0);
            assertFalse("inactive " + id, getter.get());
        }
    }

    @Test
    public void staminaBuffKeepsDurationMeaning() {
        varbit(VarbitID.STAMINA_DURATION, 5);
        varbit(VarbitID.STAMINA_ACTIVE, 0);
        assertTrue(Rs2Player.hasStaminaBuffActive());
    }

    @Test
    public void allFalseWhenVarsAreZero() {
        assertFalse(Rs2Player.isPoisoned());
        assertFalse(Rs2Player.isVenomed());
        assertFalse(Rs2Player.hasPoisonImmunity());
        assertFalse(Rs2Player.hasAntiVenomActive());
        assertFalse(Rs2Player.hasAntiFireActive());
        assertFalse(Rs2Player.hasSuperAntiFireActive());
        assertFalse(Rs2Player.hasStaminaBuffActive());
        assertFalse(Rs2Player.hasDivineRangedActive());
        assertFalse(Rs2Player.hasDivineBastionActive());
        assertFalse(Rs2Player.hasDivineCombatActive());
        assertFalse(Rs2Player.hasDivineMagicActive());
        assertFalse(Rs2Player.hasGoadingActive());
        assertFalse(Rs2Player.hasMoonlightActive());
    }
}
