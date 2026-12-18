package net.runelite.client.plugins.microbot.util.bank;

import net.runelite.api.Client;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.ComponentID;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.util.inventory.Rs2Inventory;
import net.runelite.client.plugins.microbot.util.inventory.Rs2ItemModel;
import net.runelite.client.plugins.microbot.util.settings.Rs2Settings;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.Arrays;
import java.util.Collections;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

public class Rs2BankSlotLockTest {

    private MockedStatic<Microbot> microbot;

    @Before
    public void setUp() {
        microbot = Mockito.mockStatic(Microbot.class);
        microbot.when(Microbot::getClient).thenReturn(mock(Client.class)); // sleepUntilTrue asks it for the thread
        loggedIn(true);
        mask(0);
    }

    @After
    public void tearDown() {
        microbot.close();
    }

    private void loggedIn(boolean value) {
        microbot.when(Microbot::isLoggedIn).thenReturn(value);
    }

    private void mask(int value) {
        microbot.when(() -> Microbot.getVarbitValue(VarbitID.BANK_SIDE_SLOT_OVERVIEW)).thenReturn(value);
    }

    @Test
    public void maskBitsMapToSlots() {
        assertEquals(Optional.of(Collections.emptyList()), Rs2Bank.getLockedSlots());
        assertEquals(Optional.of(false), Rs2Bank.getSlotLockState(0));

        mask(1);
        assertEquals(Optional.of(true), Rs2Bank.getSlotLockState(0));
        assertEquals(Optional.of(false), Rs2Bank.getSlotLockState(3));
        assertEquals(Optional.of(Collections.singletonList(0)), Rs2Bank.getLockedSlots());

        mask(9);
        assertEquals(Optional.of(true), Rs2Bank.getSlotLockState(3));
        assertEquals(Optional.of(Arrays.asList(0, 3)), Rs2Bank.getLockedSlots());
        assertEquals(Arrays.asList(0, 3), Rs2Bank.findLockedSlots());
        assertTrue(Rs2Bank.isLockedSlot(3));
        assertFalse(Rs2Bank.isLockedSlot(1));
    }

    @Test
    public void bitsBeyondSlot27AreIgnored() {
        mask((1 << 31) | (1 << 28) | (1 << 27));
        assertEquals(Optional.of(Collections.singletonList(27)), Rs2Bank.getLockedSlots());
        assertEquals(Optional.empty(), Rs2Bank.getSlotLockState(28));
        assertEquals(Optional.empty(), Rs2Bank.getSlotLockState(31));
    }

    @Test
    public void notLoggedInOrOutOfRangeIsUnknown() {
        mask(1);
        assertEquals(Optional.empty(), Rs2Bank.getSlotLockState(-1));
        assertEquals(Optional.empty(), Rs2Bank.getSlotLockState(28));

        loggedIn(false);
        assertEquals(Optional.empty(), Rs2Bank.getSlotLockState(0));
        assertEquals(Optional.empty(), Rs2Bank.getLockedSlots());
        assertFalse(Rs2Bank.isLockedSlot(0));
        assertEquals(Collections.emptyList(), Rs2Bank.findLockedSlots());
    }

    @Test
    public void lockAllBySlotNeverTogglesLockedSlotOrWhenLoggedOut() {
        for (boolean in : new boolean[]{true, false}) {
            loggedIn(in);
            mask(1 << 3); // slot 3 already locked
            try (MockedStatic<Rs2Inventory> inventory = Mockito.mockStatic(Rs2Inventory.class);
                 MockedStatic<Rs2Settings> settings = Mockito.mockStatic(Rs2Settings.class);
                 MockedStatic<Rs2Bank> bank = Mockito.mockStatic(Rs2Bank.class, Mockito.CALLS_REAL_METHODS)) {
                inventory.when(() -> Rs2Inventory.getItemInSlot(3)).thenReturn(mock(Rs2ItemModel.class));
                inventory.when(() -> Rs2Inventory.hasItem(anyInt())).thenReturn(true); // so only the guard under test stops the toggle
                bank.when(Rs2Bank::isOpen).thenReturn(true);

                assertFalse(Rs2Bank.lockAllBySlot(3));

                bank.verify(() -> Rs2Bank.invokeMenu(anyInt(), any(Rs2ItemModel.class), anyInt()), never());
                settings.verify(Rs2Settings::enableBankSlotLocking, never());
            }
        }
    }

    @Test
    public void toggleItemLockConfirmsOnTheItemsSlotBitOnly() {
        Rs2ItemModel item = mock(Rs2ItemModel.class);
        when(item.getId()).thenReturn(995);
        when(item.getSlot()).thenReturn(3);
        AtomicInteger reads = new AtomicInteger();
        // Another slot (bit 0) flips on the first reads; only a flip of bit 3 may confirm.
        microbot.when(() -> Microbot.getVarbitValue(VarbitID.BANK_SIDE_SLOT_OVERVIEW))
                .thenAnswer(inv -> reads.incrementAndGet() <= 2 ? 0 : (reads.get() <= 4 ? 1 : 9));
        try (MockedStatic<Rs2Inventory> inventory = Mockito.mockStatic(Rs2Inventory.class);
             MockedStatic<Rs2Settings> settings = Mockito.mockStatic(Rs2Settings.class);
             MockedStatic<Rs2Bank> bank = Mockito.mockStatic(Rs2Bank.class, Mockito.CALLS_REAL_METHODS)) {
            inventory.when(() -> Rs2Inventory.get("Coins", true)).thenReturn(item);
            inventory.when(() -> Rs2Inventory.hasItem(995)).thenReturn(true);
            settings.when(Rs2Settings::enableBankSlotLocking).thenReturn(true);
            bank.when(Rs2Bank::isOpen).thenReturn(true);
            bank.when(() -> Rs2Bank.invokeMenu(anyInt(), any(Rs2ItemModel.class), anyInt())).thenAnswer(inv -> null);

            assertTrue(Rs2Bank.toggleItemLock("Coins", true));

            bank.verify(() -> Rs2Bank.invokeMenu(10, item, ComponentID.BANK_INVENTORY_ITEM_CONTAINER));
            assertTrue("a bit-0 flip alone must not confirm", reads.get() > 4);
        }
    }

    @Test
    public void toggleItemLockWithUnknownStateNeverInvokesMenu() {
        loggedIn(false);
        Rs2ItemModel item = mock(Rs2ItemModel.class);
        when(item.getId()).thenReturn(995);
        when(item.getSlot()).thenReturn(3);
        try (MockedStatic<Rs2Inventory> inventory = Mockito.mockStatic(Rs2Inventory.class);
             MockedStatic<Rs2Settings> settings = Mockito.mockStatic(Rs2Settings.class);
             MockedStatic<Rs2Bank> bank = Mockito.mockStatic(Rs2Bank.class, Mockito.CALLS_REAL_METHODS)) {
            inventory.when(() -> Rs2Inventory.get("Coins", true)).thenReturn(item);
            inventory.when(() -> Rs2Inventory.hasItem(995)).thenReturn(true);
            settings.when(Rs2Settings::enableBankSlotLocking).thenReturn(true);
            bank.when(Rs2Bank::isOpen).thenReturn(true);

            assertFalse(Rs2Bank.toggleItemLock("Coins", true));

            bank.verify(() -> Rs2Bank.invokeMenu(anyInt(), any(Rs2ItemModel.class), anyInt()), never());
        }
    }

    @Test
    public void toggleAllLocksIsFalseWhenAnySlotIsStillLocked() {
        Rs2ItemModel item = mock(Rs2ItemModel.class);
        try (MockedStatic<Rs2Inventory> inventory = Mockito.mockStatic(Rs2Inventory.class);
             MockedStatic<Rs2Bank> bank = Mockito.mockStatic(Rs2Bank.class, Mockito.CALLS_REAL_METHODS)) {
            inventory.when(() -> Rs2Inventory.getItemInSlot(anyInt())).thenReturn(item);
            bank.when(() -> Rs2Bank.toggleItemLock(any(Rs2ItemModel.class))).thenReturn(true);
            bank.when(Rs2Bank::getLockedSlots).thenReturn(
                    Optional.of(java.util.Arrays.asList(3, 5)), Optional.of(Collections.singletonList(5)));
            assertFalse(Rs2Bank.toggleAllLocks());

            bank.when(Rs2Bank::getLockedSlots).thenReturn(
                    Optional.of(java.util.Arrays.asList(3, 5)), Optional.of(Collections.<Integer>emptyList()));
            assertTrue(Rs2Bank.toggleAllLocks());
        }
    }

    @Test
    public void toggleAllLocksIgnoresLockedEmptySlot() {
        Rs2ItemModel item = mock(Rs2ItemModel.class);
        try (MockedStatic<Rs2Inventory> inventory = Mockito.mockStatic(Rs2Inventory.class);
             MockedStatic<Rs2Bank> bank = Mockito.mockStatic(Rs2Bank.class, Mockito.CALLS_REAL_METHODS)) {
            inventory.when(() -> Rs2Inventory.getItemInSlot(3)).thenReturn(item);
            inventory.when(() -> Rs2Inventory.getItemInSlot(5)).thenReturn(null);
            bank.when(() -> Rs2Bank.toggleItemLock(any(Rs2ItemModel.class))).thenReturn(true);
            bank.when(Rs2Bank::getLockedSlots).thenReturn(
                    Optional.of(java.util.Arrays.asList(3, 5)), Optional.of(Collections.singletonList(5)));
            assertTrue(Rs2Bank.toggleAllLocks());
        }
    }
}
