package net.runelite.client.plugins.microbot.alerts;

import java.util.HashSet;
import java.util.Set;
import net.runelite.api.Client;
import net.runelite.api.Quest;
import net.runelite.api.Skill;
import net.runelite.api.gameval.VarPlayerID;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import org.junit.Before;
import org.junit.Test;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class QuestCounterTest
{
	private final Set<Integer> finished = new HashSet<>();
	private final int[] stack = new int[1];
	private Client client;
	private QuestCounter counter;

	@Before
	public void setUp()
	{
		client = mock(Client.class);
		when(client.getSkillExperience(Skill.HITPOINTS)).thenReturn(1154);
		when(client.getAccountHash()).thenReturn(42L);
		when(client.getIntStack()).thenReturn(stack);
		doAnswer(invocation ->
		{
			Object[] args = invocation.getArguments();
			int id = (Integer) args[args.length - 1];
			stack[0] = finished.contains(id) ? 2 : 1;
			return null;
		}).when(client).runScript(any(Object[].class));
		counter = new QuestCounter();
	}

	@Test
	public void countsFinishedQuests()
	{
		finish(Quest.COOKS_ASSISTANT, Quest.BIOHAZARD);

		assertEquals(Integer.valueOf(2), counter.completed(client, 0));
	}

	@Test
	public void keepsTheCountUntilQuestPointsChange()
	{
		finish(Quest.COOKS_ASSISTANT);
		assertEquals(Integer.valueOf(1), counter.completed(client, 0));

		finish(Quest.BIOHAZARD);
		assertEquals(Integer.valueOf(1), counter.completed(client, 1000));

		when(client.getVarpValue(VarPlayerID.QP)).thenReturn(3);
		assertEquals(Integer.valueOf(2), counter.completed(client, 2000));
	}

	@Test
	public void recountsAfterTenMinutesForQuestsWithoutPoints()
	{
		finish(Quest.COOKS_ASSISTANT);
		counter.completed(client, 0);
		finish(Quest.ALFRED_GRIMHANDS_BARCRAWL);

		assertEquals(Integer.valueOf(2), counter.completed(client, QuestCounter.RECOUNT_MS));
	}

	@Test
	public void sendsNothingUntilStatsLoadOrAQuestIsDone()
	{
		when(client.getSkillExperience(Skill.HITPOINTS)).thenReturn(0);
		assertNull(counter.completed(client, 0));

		when(client.getSkillExperience(Skill.HITPOINTS)).thenReturn(1154);
		assertNull(counter.completed(client, 0));
	}

	private void finish(Quest... quests)
	{
		for (Quest quest : quests)
		{
			finished.add(quest.getId());
		}
	}
}
