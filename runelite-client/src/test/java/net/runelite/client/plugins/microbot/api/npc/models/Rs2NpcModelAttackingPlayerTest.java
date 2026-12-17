package net.runelite.client.plugins.microbot.api.npc.models;

import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.Player;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.api.npc.Rs2NpcCache;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class Rs2NpcModelAttackingPlayerTest {

    private MockedStatic<Microbot> microbot;
    private Client client;
    private Player me;
    private Rs2NpcCache cache;

    @Before
    public void setUp() {
        ClientThread clientThread = mock(ClientThread.class);
        when(clientThread.runOnClientThreadOptional(any())).thenAnswer(inv -> {
            Callable<?> callable = inv.getArgument(0);
            return Optional.ofNullable(callable.call());
        });
        client = mock(Client.class);
        me = mock(Player.class);
        when(client.getLocalPlayer()).thenReturn(me);
        cache = mock(Rs2NpcCache.class);
        microbot = Mockito.mockStatic(Microbot.class);
        microbot.when(Microbot::getClientThread).thenReturn(clientThread);
        microbot.when(Microbot::getClient).thenReturn(client);
        microbot.when(Microbot::getRs2NpcCache).thenReturn(cache);
    }

    @After
    public void tearDown() {
        microbot.close();
    }

    /** An alive, attackable level-10 NPC that targets the local player. */
    private NPC attacker() {
        NPC npc = mock(NPC.class);
        NPCComposition comp = mock(NPCComposition.class);
        when(comp.getActions()).thenReturn(new String[]{"Talk-to", "Attack", null, null, null});
        when(npc.getTransformedComposition()).thenReturn(comp);
        when(npc.getInteracting()).thenReturn(me);
        when(npc.isDead()).thenReturn(false);
        when(npc.getHealthRatio()).thenReturn(30);
        when(npc.getCombatLevel()).thenReturn(10);
        return npc;
    }

    @Test
    public void aliveAttackableNpcTargetingMeIsAttacking() {
        assertTrue(new Rs2NpcModel(attacker()).isAttackingPlayer());
    }

    @Test
    public void npcTargetingSomeoneElseIsNotAttacking() {
        NPC npc = attacker();
        when(npc.getInteracting()).thenReturn(mock(Player.class));
        assertFalse(new Rs2NpcModel(npc).isAttackingPlayer());
    }

    @Test
    public void deadNpcIsNotAttacking() {
        NPC npc = attacker();
        when(npc.isDead()).thenReturn(true);
        assertFalse(new Rs2NpcModel(npc).isAttackingPlayer());
    }

    @Test
    public void zeroHealthRatioIsNotAttacking() {
        NPC npc = attacker();
        when(npc.getHealthRatio()).thenReturn(0);
        assertFalse(new Rs2NpcModel(npc).isAttackingPlayer());
    }

    @Test
    public void npcWithoutAttackActionIsNotAttacking() {
        NPC npc = attacker();
        when(npc.getTransformedComposition().getActions()).thenReturn(new String[]{"Talk-to", null, null, null, null});
        assertFalse(new Rs2NpcModel(npc).isAttackingPlayer());
    }

    @Test
    public void levelZeroNpcIsNotAttacking() {
        NPC npc = attacker();
        when(npc.getCombatLevel()).thenReturn(0);
        assertFalse(new Rs2NpcModel(npc).isAttackingPlayer());
    }

    @Test
    public void missingCompositionIsNotAttacking() {
        NPC npc = attacker();
        when(npc.getTransformedComposition()).thenReturn(null);
        assertFalse(new Rs2NpcModel(npc).isAttackingPlayer());
    }

    @Test
    public void interactingWithLocalPlayerFilterKeepsOnlyNpcsTargetingMe() {
        NPC mine = attacker();
        NPC other = attacker();
        when(other.getInteracting()).thenReturn(mock(Player.class));
        when(cache.getStream()).thenAnswer(i -> Stream.of(new Rs2NpcModel(mine), new Rs2NpcModel(other)));

        assertEquals(1, new net.runelite.client.plugins.microbot.api.npc.Rs2NpcQueryable()
                .interactingWithLocalPlayer().toList().size());
        assertEquals(mine, new net.runelite.client.plugins.microbot.api.npc.Rs2NpcQueryable()
                .interactingWithLocalPlayer().toList().get(0).getNpc());
    }

    @Test
    public void targetedByLocalPlayerFilterKeepsOnlyMyTarget() {
        NPC target = attacker();
        NPC other = attacker();
        when(me.getInteracting()).thenReturn(target);
        when(cache.getStream()).thenAnswer(i -> Stream.of(new Rs2NpcModel(target), new Rs2NpcModel(other)));

        assertEquals(Stream.of(target).collect(Collectors.toList()),
                new net.runelite.client.plugins.microbot.api.npc.Rs2NpcQueryable()
                        .targetedByLocalPlayer().toList().stream().map(Rs2NpcModel::getNpc).collect(Collectors.toList()));
    }

    @Test
    public void targetedByLocalPlayerIsEmptyWhenIdle() {
        when(me.getInteracting()).thenReturn(null);
        when(cache.getStream()).thenAnswer(i -> Stream.of(new Rs2NpcModel(attacker())));
        assertTrue(new net.runelite.client.plugins.microbot.api.npc.Rs2NpcQueryable()
                .targetedByLocalPlayer().toList().isEmpty());
    }
}
