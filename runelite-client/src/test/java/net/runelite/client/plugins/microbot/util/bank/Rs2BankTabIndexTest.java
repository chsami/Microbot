package net.runelite.client.plugins.microbot.util.bank;

import net.runelite.api.Client;
import net.runelite.api.widgets.ComponentID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.microbot.Microbot;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.Optional;
import java.util.concurrent.Callable;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class Rs2BankTabIndexTest {

    private MockedStatic<Microbot> microbot;
    private Client client;

    @Before
    public void setUp() {
        client = mock(Client.class);
        ClientThread clientThread = mock(ClientThread.class);
        when(clientThread.runOnClientThreadOptional(any())).thenAnswer(inv -> {
            Callable<?> callable = inv.getArgument(0);
            return Optional.ofNullable(callable.call());
        });
        microbot = Mockito.mockStatic(Microbot.class);
        microbot.when(Microbot::getClient).thenReturn(client);
        microbot.when(Microbot::getClientThread).thenReturn(clientThread);
    }

    @After
    public void tearDown() {
        microbot.close();
    }

    private Widget[] tabChildren(int count) {
        Widget[] children = new Widget[count];
        for (int i = 0; i < count; i++) {
            children[i] = mock(Widget.class);
        }
        Widget container = mock(Widget.class);
        when(container.getDynamicChildren()).thenReturn(children);
        when(client.getWidget(ComponentID.BANK_TAB_CONTAINER)).thenReturn(container);
        return children;
    }

    @Test
    public void openTabIsFalseWithoutTabContainer() {
        when(client.getWidget(ComponentID.BANK_TAB_CONTAINER)).thenReturn(null);
        assertFalse(Rs2Bank.openTab(0));
        assertFalse(Rs2Bank.openMainTab());
    }

    @Test
    public void openTabIsFalseWhenTabIndexIsPastTheChildren() {
        tabChildren(10);
        assertFalse(Rs2Bank.openTab(0));
        tabChildren(12);
        assertFalse(Rs2Bank.openTab(2));
        assertFalse(Rs2Bank.openTab(-1));
    }

    @Test
    public void tabWidgetIsNullWithoutTabContainer() {
        when(client.getWidget(ComponentID.BANK_TAB_CONTAINER)).thenReturn(null);
        assertNull(Rs2Bank.getTabWidget(0));
    }

    @Test
    public void tabWidgetIsNullWhenTabIndexIsPastTheChildren() {
        tabChildren(10);
        assertNull(Rs2Bank.getTabWidget(0));
        tabChildren(12);
        assertNull(Rs2Bank.getTabWidget(2));
        assertNull(Rs2Bank.getTabWidget(-1));
    }

    @Test
    public void tabWidgetIsOffsetByTenChildren() {
        Widget[] children = tabChildren(20);
        assertSame(children[10], Rs2Bank.getTabWidget(0));
        assertSame(children[19], Rs2Bank.getTabWidget(9));
    }
}
