package net.runelite.client.plugins.microbot.util.npc;

import net.runelite.api.Actor;
import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.util.combat.Rs2Combat;
import net.runelite.client.plugins.microbot.util.player.Rs2Player;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

@SuppressWarnings({"deprecation", "removal"})
public class Rs2NpcAttackClientThreadTest {

    private final AtomicBoolean onClientThread = new AtomicBoolean();
    private final WorldPoint location = new WorldPoint(3200, 3200, 0);
    private MockedStatic<Microbot> microbot;
    private MockedStatic<Rs2Player> player;
    private MockedStatic<Rs2Combat> combat;
    private MockedStatic<Rs2Npc> rs2Npc;
    private Player localPlayer;
    private NPC npc;
    private Actor npcTarget;

    @Before
    @SuppressWarnings("unchecked")
    public void setUp() {
        ClientThread clientThread = mock(ClientThread.class);
        when(clientThread.runOnClientThreadOptional(any(Callable.class))).thenAnswer(inv -> {
            onClientThread.set(true);
            try {
                return Optional.ofNullable(((Callable<?>) inv.getArgument(0)).call());
            } finally {
                onClientThread.set(false);
            }
        });
        when(clientThread.invoke(any(Supplier.class))).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(0)).get());

        localPlayer = mock(Player.class);
        Client client = mock(Client.class);
        when(client.getLocalPlayer()).thenReturn(localPlayer);

        npc = mock(NPC.class);
        when(npc.getWorldLocation()).thenReturn(location);
        when(npc.isInteracting()).thenReturn(true);
        when(npc.getInteracting()).thenAnswer(inv -> {
            if (!onClientThread.get()) {
                throw new IllegalStateException("must be called on client thread");
            }
            return npcTarget;
        });

        microbot = Mockito.mockStatic(Microbot.class);
        microbot.when(Microbot::getClientThread).thenReturn(clientThread);
        microbot.when(Microbot::getClient).thenReturn(client);
        player = Mockito.mockStatic(Rs2Player.class);
        player.when(Rs2Player::getWorldLocation).thenReturn(location);
        combat = Mockito.mockStatic(Rs2Combat.class);
        rs2Npc = Mockito.mockStatic(Rs2Npc.class, Mockito.CALLS_REAL_METHODS);
        rs2Npc.when(() -> Rs2Npc.interact(any(Rs2NpcModel.class), eq("attack"))).thenReturn(true);
    }

    @After
    public void tearDown() {
        rs2Npc.close();
        combat.close();
        player.close();
        microbot.close();
    }

    @Test
    public void attacksNpcTargetingLocalPlayer() {
        npcTarget = localPlayer;

        assertTrue(Rs2Npc.attack(npc));
    }

    @Test
    public void skipsNpcTargetingAnotherPlayerOutsideMulti() {
        npcTarget = mock(Player.class);

        assertFalse(Rs2Npc.attack(npc));
        rs2Npc.verify(() -> Rs2Npc.interact(any(Rs2NpcModel.class), eq("attack")), never());
    }
}
