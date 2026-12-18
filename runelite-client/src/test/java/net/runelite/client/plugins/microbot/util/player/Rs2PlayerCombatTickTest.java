package net.runelite.client.plugins.microbot.util.player;

import net.runelite.api.Client;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.Player;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.api.npc.Rs2NpcCache;
import net.runelite.client.plugins.microbot.api.npc.models.Rs2NpcModel;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.stream.Stream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class Rs2PlayerCombatTickTest {

    private MockedStatic<Microbot> microbot;
    private Client client;
    private Rs2NpcCache cache;
    private Player me;

    private static void resetState() {
        try {
            for (String name : new String[]{"lastCombatTick", "lastCombatTime"}) {
                java.lang.reflect.Field f = Rs2Player.class.getDeclaredField(name);
                f.setAccessible(true);
                if (f.getType() == int.class) f.setInt(null, Integer.MIN_VALUE); else f.setLong(null, 0L);
            }
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    @Before
    public void setUp() {
        resetState();
        ClientThread clientThread = mock(ClientThread.class);
        when(clientThread.runOnClientThreadOptional(any())).thenAnswer(inv -> {
            Callable<?> callable = inv.getArgument(0);
            return Optional.ofNullable(callable.call());
        });
        client = mock(Client.class);
        me = mock(Player.class);
        when(client.getLocalPlayer()).thenReturn(me);
        cache = mock(Rs2NpcCache.class);
        when(cache.getStream()).thenAnswer(i -> Stream.<Rs2NpcModel>empty());
        microbot = Mockito.mockStatic(Microbot.class);
        microbot.when(Microbot::getClientThread).thenReturn(clientThread);
        microbot.when(Microbot::getClient).thenReturn(client);
        microbot.when(Microbot::getRs2NpcCache).thenReturn(cache);
    }

    @After
    public void tearDown() {
        microbot.close();
        resetState();
    }

    @Test
    public void neverHitIsMaxValueAndNotUnderAttack() {
        when(client.getTickCount()).thenReturn(1000);
        assertEquals(Integer.MAX_VALUE, Rs2Player.getTicksSinceLastCombatHit());
        assertFalse(Rs2Player.isUnderAttack());
    }

    @Test
    public void windowIncludesEightTicksAndExcludesNine() {
        Rs2Player.recordCombatTick(100);
        when(client.getTickCount()).thenReturn(108);
        assertEquals(8, Rs2Player.getTicksSinceLastCombatHit());
        assertTrue(Rs2Player.isUnderAttack());
        when(client.getTickCount()).thenReturn(109);
        assertEquals(9, Rs2Player.getTicksSinceLastCombatHit());
        assertFalse(Rs2Player.isUnderAttack());
    }

    @Test
    public void negativeDeltaAfterTickResetIsStale() {
        Rs2Player.recordCombatTick(500);
        when(client.getTickCount()).thenReturn(10);
        assertEquals(Integer.MAX_VALUE, Rs2Player.getTicksSinceLastCombatHit());
        assertFalse(Rs2Player.isUnderAttack());
    }

    @Test
    public void attackingNpcMakesUnderAttackWithoutAHit() {
        when(client.getTickCount()).thenReturn(1000);
        NPC npc = mock(NPC.class);
        NPCComposition comp = mock(NPCComposition.class);
        when(comp.getActions()).thenReturn(new String[]{"Attack"});
        when(npc.getTransformedComposition()).thenReturn(comp);
        when(npc.getInteracting()).thenReturn(me);
        when(npc.getHealthRatio()).thenReturn(30);
        when(npc.getCombatLevel()).thenReturn(5);
        when(cache.getStream()).thenAnswer(i -> Stream.of(new Rs2NpcModel(npc)));
        assertTrue(Rs2Player.isUnderAttack());
    }

    @Test
    public void tickStampDoesNotTouchWallClockIsInCombat() {
        assertFalse(Rs2Player.isInCombat());
        Rs2Player.recordCombatTick(100);
        assertFalse(Rs2Player.isInCombat());
        Rs2Player.updateCombatTime();
        assertTrue(Rs2Player.isInCombat());
    }
}
