package net.runelite.client.plugins.microbot.util.combat;

import net.runelite.api.EnumComposition;
import net.runelite.api.StructComposition;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.plugins.microbot.Microbot;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class Rs2CombatStateTest {

    private MockedStatic<Microbot> microbot;

    @Before
    public void setUp() {
        microbot = Mockito.mockStatic(Microbot.class);
        // every var reads 0
        microbot.when(() -> Microbot.getVarbitPlayerValue(anyInt())).thenReturn(0);
        microbot.when(() -> Microbot.getVarbitValue(anyInt())).thenReturn(0);
    }

    @After
    public void tearDown() {
        microbot.close();
    }

    private void varp(int id, int value) {
        microbot.when(() -> Microbot.getVarbitPlayerValue(id)).thenReturn(value);
    }

    private void varbit(int id, int value) {
        microbot.when(() -> Microbot.getVarbitValue(id)).thenReturn(value);
    }

    @Test
    public void styleIndexReadsComMode() {
        varp(VarPlayerID.COM_MODE, 2);
        assertEquals(2, Rs2Combat.getAttackStyleIndex());
    }

    @Test
    public void staffDefensiveCastingIsFive() {
        varp(VarPlayerID.COM_MODE, 4);
        varbit(VarbitID.AUTOCAST_DEFMODE, 1);
        assertEquals(5, Rs2Combat.getAttackStyleIndex());
        varbit(VarbitID.AUTOCAST_DEFMODE, 0);
        assertEquals(4, Rs2Combat.getAttackStyleIndex());
    }

    @Test
    public void defmodeIgnoredOutsideCastingIndex() {
        varp(VarPlayerID.COM_MODE, 1);
        varbit(VarbitID.AUTOCAST_DEFMODE, 1);
        assertEquals(1, Rs2Combat.getAttackStyleIndex());
    }

    @Test
    public void weaponCategoryReadsVarbit() {
        varbit(VarbitID.COMBAT_WEAPON_CATEGORY, 18);
        assertEquals(18, Rs2Combat.getWeaponCategory());
    }

    @Test
    public void specEnabledReadsVarp301() {
        varp(VarPlayerID.SA_ATTACK, 1);
        assertTrue(Rs2Combat.isSpecEnabled());
        varp(VarPlayerID.SA_ATTACK, 0);
        assertFalse(Rs2Combat.isSpecEnabled());
    }

    @Test
    public void autoRetaliateOnWhenNodefIsZero() {
        varp(VarPlayerID.OPTION_NODEF, 0);
        assertTrue(Rs2Combat.isAutoRetaliateOn());
        varp(VarPlayerID.OPTION_NODEF, 1);
        assertFalse(Rs2Combat.isAutoRetaliateOn());
    }

    @Test
    public void getWeaponAttackStyleStillCastingForDefensiveCast() {
        varp(VarPlayerID.COM_MODE, 4);
        varbit(VarbitID.AUTOCAST_DEFMODE, 1);
        varbit(VarbitID.COMBAT_WEAPON_CATEGORY, 18);
        EnumComposition weaponStyles = mock(EnumComposition.class);
        EnumComposition styles = mock(EnumComposition.class);
        StructComposition casting = mock(StructComposition.class);
        when(weaponStyles.getIntValue(18)).thenReturn(900);
        when(styles.getIntVals()).thenReturn(new int[]{10, 11, 12, 13, 14, 15});
        when(casting.getStringValue(net.runelite.api.ParamID.ATTACK_STYLE_NAME)).thenReturn("Casting");
        microbot.when(() -> Microbot.getEnum(net.runelite.api.EnumID.WEAPON_STYLES)).thenReturn(weaponStyles);
        microbot.when(() -> Microbot.getEnum(900)).thenReturn(styles);
        microbot.when(() -> Microbot.getStructComposition(14)).thenReturn(casting);

        assertEquals("Casting", Rs2Combat.getWeaponAttackStyle());
    }

    @Test
    public void zeroVarDefaults() {
        assertEquals(0, Rs2Combat.getAttackStyleIndex());
        assertEquals(0, Rs2Combat.getWeaponCategory());
        assertFalse(Rs2Combat.isSpecEnabled());
        // raw read: a 0 read means "on"
        assertTrue(Rs2Combat.isAutoRetaliateOn());
    }
}
