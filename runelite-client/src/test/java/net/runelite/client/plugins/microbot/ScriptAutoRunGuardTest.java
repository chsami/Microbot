package net.runelite.client.plugins.microbot;

import java.util.Optional;
import java.util.concurrent.Callable;
import net.runelite.api.Client;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.plugins.microbot.agentserver.handler.ScriptHeartbeatRegistry;
import net.runelite.client.plugins.microbot.util.antiban.SessionFatigue;
import net.runelite.client.plugins.microbot.util.input.InputArbiter;
import net.runelite.client.plugins.microbot.util.player.Rs2Player;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Tests for the auto-run guard in {@link Script#isBlockingInterfaceOpen()}. */
public class ScriptAutoRunGuardTest {
    private Client client;
    private ClientThread clientThread;

    /** Mocks the client and a client thread that runs each callable inline. */
    @Before public void setUp() {
        client = mock(Client.class);
        clientThread = mock(ClientThread.class);
        when(clientThread.runOnClientThreadOptional(any())).thenAnswer(inv ->
                Optional.ofNullable(((Callable<?>) inv.getArgument(0)).call()));
    }

    /** With no interface widgets present, auto-run may click. */
    @Test public void noInterfaceOpenAllowsAutoRun() {
        assertFalse(check());
    }

    /** A visible root of each bank, shop, GE, skilling and chat interface blocks auto-run. */
    @Test public void eachBlockingInterfaceStopsAutoRun() {
        int[] groups = {
                InterfaceID.BANKMAIN, InterfaceID.BANK_DEPOSITBOX, InterfaceID.BANKPIN_KEYPAD,
                InterfaceID.SHOPMAIN, InterfaceID.GE_OFFERS, InterfaceID.SKILLMULTI, InterfaceID.SMITHING,
                InterfaceID.CHAT_LEFT, InterfaceID.CHAT_RIGHT, InterfaceID.CHATMENU, InterfaceID.OBJECTBOX
        };
        for (int group : groups) {
            reset(client);
            showRoot(group, false);
            assertTrue("group " + group, check());
        }
    }

    /** A loaded but hidden interface root doesn't block auto-run. */
    @Test public void hiddenInterfaceRootDoesNotStopAutoRun() {
        showRoot(InterfaceID.BANKMAIN, true);
        assertFalse(check());
    }

    /** If the client thread returns nothing, the guard treats an interface as open and skips the click. */
    @Test public void unanswerableClientThreadSkipsAutoRun() {
        doReturn(Optional.empty()).when(clientThread).runOnClientThreadOptional(any());
        assertTrue(check());
    }

    @Test public void scriptLoopKeepsThePlayersSavedMovementSettings() {
        Script script = new Script() { };
        ConfigManager configManager = mock(ConfigManager.class);
        boolean previousAutoRun = Microbot.enableAutoRunOn;
        boolean previousStamina = Microbot.useStaminaPotsIfNeeded;
        try (MockedStatic<Microbot> microbot = mockStatic(Microbot.class);
             MockedStatic<Rs2Player> player = mockStatic(Rs2Player.class);
             MockedStatic<SessionFatigue> fatigue = mockStatic(SessionFatigue.class);
             MockedStatic<InputArbiter> arbiter = mockStatic(InputArbiter.class)) {
            microbot.when(Microbot::getClient).thenReturn(client);
            microbot.when(Microbot::getClientThread).thenReturn(clientThread);
            microbot.when(Microbot::getConfigManager).thenReturn(configManager);
            microbot.when(Microbot::getBlockingEventManager).thenReturn(mock(BlockingEventManager.class));
            microbot.when(Microbot::isLoggedIn).thenReturn(true);
            player.when(Rs2Player::hasCompletedTutorialIsland).thenReturn(true);
            player.when(Rs2Player::getWorldLocation).thenReturn(new WorldPoint(3200, 3200, 0));
            when(client.getEnergy()).thenReturn(10000);
            Microbot.enableAutoRunOn = true;
            Microbot.useStaminaPotsIfNeeded = false;

            assertTrue(script.run());

            player.verify(() -> Rs2Player.toggleRunEnergy(true));
            verifyNoInteractions(configManager);
        } finally {
            Microbot.enableAutoRunOn = previousAutoRun;
            Microbot.useStaminaPotsIfNeeded = previousStamina;
            ScriptHeartbeatRegistry.remove(script.getClass().getName());
        }
    }

    /** Makes the client return a root widget for {@code group}, hidden or visible. */
    private void showRoot(int group, boolean hidden) {
        Widget root = mock(Widget.class);
        when(root.isHidden()).thenReturn(hidden);
        when(client.getWidget(eq(group), anyInt())).thenReturn(root);
    }

    /** Runs the guard with {@link Microbot}'s static client and client thread pointed at the mocks. */
    private boolean check() {
        try (MockedStatic<Microbot> microbot = mockStatic(Microbot.class)) {
            microbot.when(Microbot::getClient).thenReturn(client);
            microbot.when(Microbot::getClientThread).thenReturn(clientThread);
            return Script.isBlockingInterfaceOpen();
        }
    }
}
