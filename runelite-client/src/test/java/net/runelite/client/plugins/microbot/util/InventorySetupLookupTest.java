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
import org.slf4j.event.Level;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class InventorySetupLookupTest {
    private List<InventorySetup> previous;
    private boolean pausedBefore;
    private String statusBefore;
    private MockedStatic<Microbot> microbot;

    @Before public void saveSetups() {
        previous = MInventorySetupsPlugin.inventorySetups;
        pausedBefore = Microbot.pauseAllScripts.getAndSet(false);
        statusBefore = Microbot.status;
        microbot = mockStatic(Microbot.class);
    }

    @After public void restoreSetups() {
        microbot.close();
        MInventorySetupsPlugin.inventorySetups = previous;
        Microbot.pauseAllScripts.set(pausedBefore);
        Microbot.status = statusBefore;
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

    @Test public void nameConstructorStopsOnlyOwningScriptWhenSetupMissing() {
        MInventorySetupsPlugin.inventorySetups = new ArrayList<>(List.of(named("Other")));
        ScheduledFuture<?> scheduler = mock(ScheduledFuture.class);
        when(scheduler.cancel(false)).thenReturn(true);
        Rs2InventorySetup loader = new Rs2InventorySetup("Zulrah mage", scheduler);
        String headline = "Stopping: inventory setup 'Zulrah mage' was not found.";
        String fix = "Create it in the Inventory Setups panel or pick another setup in the script's settings,"
                + " then start the script again.";
        assertNull(loader.inventorySetup);
        verify(scheduler).cancel(false);
        assertFalse(Microbot.pauseAllScripts.get());
        assertEquals(headline + " " + fix, Microbot.status);
        microbot.verify(() -> Microbot.showMessage(headline + "\n" + fix));
        microbot.verify(() -> Microbot.showMessage(anyString(), anyInt()), never());
        microbot.verify(() -> Microbot.log(headline + " " + fix, Level.WARN));
    }

    @Test public void missingSetupDialogShownOncePerScriptRun() {
        MInventorySetupsPlugin.inventorySetups = new ArrayList<>(List.of(named("Other")));
        ScheduledFuture<?> scheduler = mock(ScheduledFuture.class);
        when(scheduler.cancel(false)).thenReturn(true, false);
        when(scheduler.isCancelled()).thenReturn(true);
        new Rs2InventorySetup("Zulrah mage", scheduler);
        new Rs2InventorySetup("zulrah MAGE", scheduler);
        microbot.verify(() -> Microbot.showMessage(anyString()), times(1));
        assertTrue(Microbot.status.startsWith("Stopping: inventory setup 'zulrah MAGE'"));
        new Rs2InventorySetup("Zulrah mage", mock(ScheduledFuture.class));
        microbot.verify(() -> Microbot.showMessage(anyString(), anyInt()), times(1));
    }

    @Test public void missingSetupWithoutSchedulerSaysScriptKeepsRunning() {
        MInventorySetupsPlugin.inventorySetups = new ArrayList<>(List.of(named("Other")));
        new Rs2InventorySetup("Zulrah range", null);
        String headline = "Inventory setup 'Zulrah range' was not found, so this script is running without it.";
        String fix = "Stop the script, create the setup in the Inventory Setups panel or pick another one"
                + " in the script's settings, then start it again.";
        assertFalse(Microbot.pauseAllScripts.get());
        assertEquals(headline + " " + fix, Microbot.status);
        microbot.verify(() -> Microbot.showMessage(headline + "\n" + fix, Rs2InventorySetup.MISSING_SETUP_MESSAGE_MS));
        microbot.verify(() -> Microbot.showMessage(anyString()), never());
    }

    @Test public void accessorsAreSafeWhenSetupMissing() {
        MInventorySetupsPlugin.inventorySetups = new ArrayList<>(List.of(named("Other")));
        Rs2InventorySetup loader = new Rs2InventorySetup("Zulrah mage", mock(ScheduledFuture.class));
        assertFalse(loader.wearEquipment());
        assertFalse(loader.doesEquipmentMatch());
        assertTrue(loader.hasSpellBook());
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
        assertFalse(loader.loadInventory());
    }

    @Test public void lookupMatchesNameIgnoringCase() {
        MInventorySetupsPlugin.inventorySetups = new ArrayList<>(Arrays.asList(null, named("Birdhouse")));
        assertTrue(Rs2InventorySetup.isInventorySetup("birdhouse"));
        assertFalse(Rs2InventorySetup.isInventorySetup("Herb run"));
    }
}
