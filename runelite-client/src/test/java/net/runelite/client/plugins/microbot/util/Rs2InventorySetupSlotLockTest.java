package net.runelite.client.plugins.microbot.util;

import net.runelite.client.plugins.microbot.util.bank.Rs2Bank;
import net.runelite.client.plugins.microbot.util.settings.Rs2Settings;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class Rs2InventorySetupSlotLockTest {

    private static final Optional<List<Integer>> UNKNOWN = Optional.empty();
    private static final Optional<List<Integer>> NONE = Optional.of(Collections.<Integer>emptyList());
    private static final Optional<List<Integer>> TWO = Optional.of(Collections.singletonList(2));

    @Test
    public void unknownLockStateDoesNothing() {
        try (MockedStatic<Rs2Bank> bank = Mockito.mockStatic(Rs2Bank.class);
             MockedStatic<Rs2Settings> settings = Mockito.mockStatic(Rs2Settings.class)) {
            settings.when(Rs2Settings::isBankSlotLockingEnabled).thenReturn(true);
            bank.when(Rs2Bank::getLockedSlots).thenReturn(UNKNOWN);

            assertTrue(Rs2InventorySetup.releaseBankSlotLocks(false));

            bank.verify(Rs2Bank::toggleAllLocks, Mockito.never());
            settings.verify(Rs2Settings::enableBankSlotLocking, Mockito.never());
        }
    }

    @Test
    public void knownEmptyDoesNotToggle() {
        try (MockedStatic<Rs2Bank> bank = Mockito.mockStatic(Rs2Bank.class);
             MockedStatic<Rs2Settings> settings = Mockito.mockStatic(Rs2Settings.class)) {
            settings.when(Rs2Settings::isBankSlotLockingEnabled).thenReturn(true);
            bank.when(Rs2Bank::getLockedSlots).thenReturn(NONE);

            assertTrue(Rs2InventorySetup.releaseBankSlotLocks(false));

            bank.verify(Rs2Bank::toggleAllLocks, Mockito.never());
        }
    }

    @Test
    public void knownNonEmptyTogglesOnce() {
        try (MockedStatic<Rs2Bank> bank = Mockito.mockStatic(Rs2Bank.class);
             MockedStatic<Rs2Settings> settings = Mockito.mockStatic(Rs2Settings.class)) {
            settings.when(Rs2Settings::isBankSlotLockingEnabled).thenReturn(true);
            bank.when(Rs2Bank::getLockedSlots).thenReturn(TWO);
            bank.when(Rs2Bank::toggleAllLocks).thenReturn(true);

            assertTrue(Rs2InventorySetup.releaseBankSlotLocks(false));

            bank.verify(Rs2Bank::toggleAllLocks, Mockito.times(1));
        }
    }

    @Test
    public void toggleReturningFalseReturnsFalse() {
        try (MockedStatic<Rs2Bank> bank = Mockito.mockStatic(Rs2Bank.class);
             MockedStatic<Rs2Settings> settings = Mockito.mockStatic(Rs2Settings.class)) {
            settings.when(Rs2Settings::isBankSlotLockingEnabled).thenReturn(true);
            bank.when(Rs2Bank::getLockedSlots).thenReturn(TWO);
            bank.when(Rs2Bank::toggleAllLocks).thenReturn(false);

            assertFalse(Rs2InventorySetup.releaseBankSlotLocks(false));

            bank.verify(Rs2Bank::toggleAllLocks, Mockito.times(1));
        }
    }

    @Test
    public void lockingNotEnabledDoesNothing() {
        try (MockedStatic<Rs2Bank> bank = Mockito.mockStatic(Rs2Bank.class);
             MockedStatic<Rs2Settings> settings = Mockito.mockStatic(Rs2Settings.class)) {
            settings.when(Rs2Settings::isBankSlotLockingEnabled).thenReturn(false);
            bank.when(Rs2Bank::getLockedSlots).thenReturn(TWO);

            assertTrue(Rs2InventorySetup.releaseBankSlotLocks(false));

            bank.verify(Rs2Bank::toggleAllLocks, Mockito.never());
            settings.verify(Rs2Settings::enableBankSlotLocking, Mockito.never());
        }
    }

    @Test
    public void lockingOffOldLocksAndSetupWithLocksUnlocksBeforeDeposit() {
        try (MockedStatic<Rs2Bank> bank = Mockito.mockStatic(Rs2Bank.class);
             MockedStatic<Rs2Settings> settings = Mockito.mockStatic(Rs2Settings.class)) {
            settings.when(Rs2Settings::isBankSlotLockingEnabled).thenReturn(false);
            bank.when(Rs2Bank::getLockedSlots).thenReturn(TWO);
            bank.when(Rs2Bank::toggleAllLocks).thenReturn(true);

            assertTrue(Rs2InventorySetup.releaseBankSlotLocks(true));

            bank.verify(Rs2Bank::toggleAllLocks, Mockito.times(1));
        }
    }

    @Test
    public void lockingOffSetupWithoutLocksChangesNothing() {
        try (MockedStatic<Rs2Bank> bank = Mockito.mockStatic(Rs2Bank.class);
             MockedStatic<Rs2Settings> settings = Mockito.mockStatic(Rs2Settings.class)) {
            settings.when(Rs2Settings::isBankSlotLockingEnabled).thenReturn(false);
            bank.when(Rs2Bank::getLockedSlots).thenReturn(TWO);

            assertTrue(Rs2InventorySetup.releaseBankSlotLocks(false));

            bank.verify(Rs2Bank::toggleAllLocks, Mockito.never());
            settings.verify(Rs2Settings::enableBankSlotLocking, Mockito.never());
        }
    }

    @Test
    public void honouredButHiddenLocksStayThroughDepositOnlyWhenNothingUnlocksThem() {
        try (MockedStatic<Rs2Bank> bank = Mockito.mockStatic(Rs2Bank.class);
             MockedStatic<Rs2Settings> settings = Mockito.mockStatic(Rs2Settings.class)) {
            settings.when(Rs2Settings::isBankSlotLockingEnabled).thenReturn(false);
            settings.when(Rs2Settings::areBankSlotLocksHonoured).thenReturn(true);
            bank.when(Rs2Bank::getLockedSlots).thenReturn(TWO);

            assertTrue(Rs2InventorySetup.lockedSlotsStayThroughDeposit(false));
            assertFalse(Rs2InventorySetup.lockedSlotsStayThroughDeposit(true));

            settings.when(Rs2Settings::areBankSlotLocksHonoured).thenReturn(false);
            assertFalse(Rs2InventorySetup.lockedSlotsStayThroughDeposit(false));
        }
    }

    @Test
    public void lockedSlotsNoticeIsLoggedOnlyWhenTheSetChanges() {
        assertTrue(Rs2InventorySetup.lockedSlotsNoticeIsNew(java.util.Arrays.asList(98, 99)));
        assertFalse(Rs2InventorySetup.lockedSlotsNoticeIsNew(java.util.Arrays.asList(98, 99)));
        assertTrue(Rs2InventorySetup.lockedSlotsNoticeIsNew(java.util.Collections.singletonList(98)));
    }

    @Test
    public void lockedSlotsNoticeComesBackAfterLocksWereClearedAndSetAgain() {
        java.util.List<Integer> locked = java.util.Arrays.asList(0, 1, 2);
        assertTrue(Rs2InventorySetup.lockedSlotsNoticeIsNew(locked));
        Rs2InventorySetup.resetLockedSlotsNotices();
        assertTrue(Rs2InventorySetup.lockedSlotsNoticeIsNew(locked));
    }

    @Test
    public void unlockFailureWarningIsLoggedOnlyWhenTheSetChanges() {
        Rs2InventorySetup.resetLockedSlotsNotices();
        assertTrue(Rs2InventorySetup.unlockFailureWarningIsNew(java.util.Arrays.asList(0, 1)));
        assertFalse(Rs2InventorySetup.unlockFailureWarningIsNew(java.util.Arrays.asList(0, 1)));
        assertTrue(Rs2InventorySetup.unlockFailureWarningIsNew(java.util.Arrays.asList(0, 1, 2)));
        // the INFO notice remembers its own set
        assertTrue(Rs2InventorySetup.lockedSlotsNoticeIsNew(java.util.Arrays.asList(0, 1, 2)));
    }
}
