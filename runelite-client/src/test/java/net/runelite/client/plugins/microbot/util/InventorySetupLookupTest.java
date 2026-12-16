package net.runelite.client.plugins.microbot.util;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ScheduledFuture;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.inventorysetups.InventorySetup;
import net.runelite.client.plugins.microbot.inventorysetups.MInventorySetupsPlugin;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class InventorySetupLookupTest {
    private List<InventorySetup> previous;
    private boolean pausedBefore;
    private MockedStatic<Microbot> microbot;

    @Before public void saveSetups() {
        previous = MInventorySetupsPlugin.inventorySetups;
        pausedBefore = Microbot.pauseAllScripts.getAndSet(false);
        microbot = mockStatic(Microbot.class);
    }

    @After public void restoreSetups() {
        microbot.close();
        MInventorySetupsPlugin.inventorySetups = previous;
        Microbot.pauseAllScripts.set(pausedBefore);
    }

    private static InventorySetup named(String name) {
        InventorySetup setup = mock(InventorySetup.class);
        when(setup.getName()).thenReturn(name);
        return setup;
    }

    @Test public void lookupIsFalseWhenSetupsNotLoaded() {
        MInventorySetupsPlugin.inventorySetups = null;
        assertFalse(Rs2InventorySetup.isInventorySetup("Birdhouse"));
    }

    @Test public void nameConstructorLeavesSetupNullWhenSetupsNotLoaded() {
        MInventorySetupsPlugin.inventorySetups = null;
        Rs2InventorySetup loader = new Rs2InventorySetup("Birdhouse", mock(ScheduledFuture.class));
        assertNull(loader.inventorySetup);
    }

    @Test public void nameConstructorFallsBackToDefaultSetup() {
        InventorySetup fallback = named("default");
        MInventorySetupsPlugin.inventorySetups = new ArrayList<>(List.of(named("Other"), fallback));
        Rs2InventorySetup loader = new Rs2InventorySetup("Birdhouse", mock(ScheduledFuture.class));
        assertSame(fallback, loader.inventorySetup);
        assertFalse(Microbot.pauseAllScripts.get());
        microbot.verify(() -> Microbot.showMessage(anyString(), anyInt()), never());
    }

    @Test public void nameConstructorReportsLoadErrorWhenSetupMissing() {
        MInventorySetupsPlugin.inventorySetups = new ArrayList<>(List.of(named("Other")));
        Rs2InventorySetup loader = new Rs2InventorySetup("Zulrah mage", mock(ScheduledFuture.class));
        assertNull(loader.inventorySetup);
        assertTrue(Microbot.pauseAllScripts.get());
        microbot.verify(() -> Microbot.showMessage("Inventory load error!", 10));
    }

    @Test public void accessorsAreSafeWhenSetupMissing() {
        MInventorySetupsPlugin.inventorySetups = new ArrayList<>(List.of(named("Other")));
        Rs2InventorySetup loader = new Rs2InventorySetup("Zulrah mage", mock(ScheduledFuture.class));
        assertFalse(loader.wearEquipment());
        assertFalse(loader.doesEquipmentMatch());
        assertFalse(loader.hasSpellBook());
        assertTrue(loader.getInventoryItems().isEmpty());
        assertTrue(loader.getEquipmentItems().isEmpty());
        assertTrue(loader.getAdditionalItems().isEmpty());
    }

    @Test public void wearEquipmentIsFalseWhenSetupHasNoEquipmentList() {
        InventorySetup setup = named("Zulrah mage");
        when(setup.getEquipment()).thenReturn(null);
        when(setup.getInventory()).thenReturn(null);
        MInventorySetupsPlugin.inventorySetups = new ArrayList<>(List.of(setup));
        Rs2InventorySetup loader = new Rs2InventorySetup("Zulrah mage", mock(ScheduledFuture.class));
        assertSame(setup, loader.inventorySetup);
        assertFalse(loader.wearEquipment());
        assertTrue(loader.getEquipmentItems().isEmpty());
        assertTrue(loader.getInventoryItems().isEmpty());
    }

    @Test public void lookupMatchesNameIgnoringCase() {
        MInventorySetupsPlugin.inventorySetups = new ArrayList<>(Arrays.asList(null, named("Birdhouse")));
        assertTrue(Rs2InventorySetup.isInventorySetup("birdhouse"));
        assertFalse(Rs2InventorySetup.isInventorySetup("Herb run"));
    }
}
