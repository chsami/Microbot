package net.runelite.client.plugins.microbot.questhelper.helpers.quests.royaltrouble;

import net.runelite.api.Client;
import net.runelite.client.plugins.microbot.questhelper.QuestHelperConfig;
import net.runelite.client.plugins.microbot.questhelper.steps.DetailedQuestStep;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;

public class RoyalTroubleTest
{
	private RoyalTrouble quest;

	@Before
	public void setUp()
	{
		quest = new RoyalTrouble()
		{
			{
				client = mock(Client.class);
			}
		};
		quest.setConfig(mock(QuestHelperConfig.class));
		quest.loadSteps();
	}

	@Test
	public void takingTheRopeDoesNotRequireAlreadyHoldingIt()
	{
		assertFalse(((DetailedQuestStep) quest.takeRope2).getRequirements().contains(quest.rope));
		assertFalse(((DetailedQuestStep) quest.takeRope).getRequirements().contains(quest.rope));
	}

	@Test
	public void stepsThatUseTheRopeStillRequireIt()
	{
		assertTrue(((DetailedQuestStep) quest.useRopeOnScaffold).getRequirements().contains(quest.rope));
		assertTrue(((DetailedQuestStep) quest.attachRope).getRequirements().contains(quest.rope));
	}
}
