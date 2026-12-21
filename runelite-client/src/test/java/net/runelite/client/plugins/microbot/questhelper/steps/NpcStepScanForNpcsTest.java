package net.runelite.client.plugins.microbot.questhelper.steps;

import java.util.Collections;
import java.util.List;
import net.runelite.api.Client;
import net.runelite.api.IndexedObjectSet;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.client.plugins.microbot.questhelper.questhelpers.QuestHelper;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class NpcStepScanForNpcsTest
{
	private static final int NPC_ID = 1234;

	private Client client;
	private NpcStep step;

	@Before
	public void setUp()
	{
		client = mock(Client.class);
		step = new NpcStep(mock(QuestHelper.class), NPC_ID, "Talk to the npc.");
		step.client = client;
	}

	@Test
	public void scanWithNullLocalPlayerKeepsTopLevelNpcs()
	{
		NPC npc = matchingNpc();
		WorldView topLevel = worldViewWith(Collections.singletonList(npc));
		when(client.getTopLevelWorldView()).thenReturn(topLevel);
		when(client.getLocalPlayer()).thenReturn(null);

		step.scanForNpcs();

		assertEquals(Collections.singletonList(npc), step.getNpcs());
	}

	@Test
	public void scanWithLocalPlayerAddsNpcsFromPlayerWorldView()
	{
		NPC npc = matchingNpc();
		WorldView topLevel = worldViewWith(Collections.emptyList());
		when(client.getTopLevelWorldView()).thenReturn(topLevel);
		WorldView playerView = worldViewWith(Collections.singletonList(npc));
		Player player = mock(Player.class);
		when(player.getWorldView()).thenReturn(playerView);
		when(client.getLocalPlayer()).thenReturn(player);

		step.scanForNpcs();

		assertEquals(Collections.singletonList(npc), step.getNpcs());
	}

	private NPC matchingNpc()
	{
		NPC npc = mock(NPC.class);
		when(npc.getId()).thenReturn(NPC_ID);
		when(npc.getLocalLocation()).thenReturn(new LocalPoint(0, 0, -1));
		return npc;
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static WorldView worldViewWith(List<NPC> npcs)
	{
		WorldView worldView = mock(WorldView.class);
		IndexedObjectSet set = mock(IndexedObjectSet.class);
		when(set.iterator()).thenAnswer(invocation -> npcs.iterator());
		when(worldView.npcs()).thenReturn(set);
		return worldView;
	}
}
