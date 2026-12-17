package net.runelite.client.plugins.microbot;

import net.runelite.api.Client;
import net.runelite.api.HitsplatID;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.Hitsplat;
import net.runelite.api.events.HitsplatApplied;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.microbot.api.npc.Rs2NpcCache;
import net.runelite.client.plugins.microbot.util.player.Rs2Player;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.stream.Stream;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class MicrobotPluginHitsplatTickTest
{
	private MockedStatic<Microbot> microbot;
	private Player me;
	private MicrobotPlugin plugin;

	private static void resetState() throws ReflectiveOperationException
	{
		java.lang.reflect.Field tick = Rs2Player.class.getDeclaredField("lastCombatTick");
		tick.setAccessible(true);
		tick.setInt(null, Integer.MIN_VALUE);
	}

	@Before
	public void setUp() throws Exception
	{
		resetState();
		ClientThread clientThread = mock(ClientThread.class);
		when(clientThread.runOnClientThreadOptional(any())).thenAnswer(inv ->
		{
			Callable<?> callable = inv.getArgument(0);
			return Optional.ofNullable(callable.call());
		});
		Client client = mock(Client.class);
		me = mock(Player.class);
		when(client.getLocalPlayer()).thenReturn(me);
		when(client.getTickCount()).thenReturn(100);
		Rs2NpcCache cache = mock(Rs2NpcCache.class);
		when(cache.getStream()).thenAnswer(i -> Stream.empty());
		microbot = Mockito.mockStatic(Microbot.class);
		microbot.when(Microbot::getClientThread).thenReturn(clientThread);
		microbot.when(Microbot::getClient).thenReturn(client);
		microbot.when(Microbot::getRs2NpcCache).thenReturn(cache);
		plugin = mock(MicrobotPlugin.class, Mockito.CALLS_REAL_METHODS);
	}

	@After
	public void tearDown() throws Exception
	{
		microbot.close();
		resetState();
	}

	private void hit(net.runelite.api.Actor actor, int type)
	{
		Hitsplat splat = mock(Hitsplat.class, Mockito.CALLS_REAL_METHODS);
		Mockito.doReturn(type).when(splat).getHitsplatType();
		HitsplatApplied event = new HitsplatApplied();
		event.setActor(actor);
		event.setHitsplat(splat);
		plugin.onHitsplatApplied(event);
	}

	@Test
	public void poisonVenomDiseaseAndHealOnMeDoNotStamp()
	{
		for (int type : new int[]{HitsplatID.POISON, HitsplatID.VENOM, HitsplatID.DISEASE, HitsplatID.HEAL})
		{
			hit(me, type);
		}
		assertEquals(Integer.MAX_VALUE, Rs2Player.getTicksSinceLastCombatHit());
	}

	@Test
	public void hitDealtToNpcOrPlayerDoesNotStamp()
	{
		hit(mock(NPC.class), HitsplatID.DAMAGE_ME);
		hit(mock(Player.class), HitsplatID.DAMAGE_ME);
		assertEquals(Integer.MAX_VALUE, Rs2Player.getTicksSinceLastCombatHit());
	}

	@Test
	public void hitTakenByMeStamps()
	{
		hit(me, HitsplatID.DAMAGE_ME);
		assertEquals(0, Rs2Player.getTicksSinceLastCombatHit());
	}
}
