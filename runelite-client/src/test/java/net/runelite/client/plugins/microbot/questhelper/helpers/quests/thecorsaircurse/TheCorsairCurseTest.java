package net.runelite.client.plugins.microbot.questhelper.helpers.quests.thecorsaircurse;

import net.runelite.client.plugins.microbot.questhelper.QuestHelperConfig;
import net.runelite.client.plugins.microbot.questhelper.steps.DetailedQuestStep;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;

public class TheCorsairCurseTest
{
	private TheCorsairCurse quest;

	@Before
	public void setUp()
	{
		quest = new TheCorsairCurse();
		quest.setConfig(mock(QuestHelperConfig.class));
		quest.loadSteps();
	}

	@Test
	public void grabbingTheTinderboxDoesNotRequireAlreadyHoldingIt()
	{
		assertFalse(((DetailedQuestStep) quest.grabTinderbox).getRequirements().contains(quest.tinderbox));
	}

	@Test
	public void burningTheDriftwoodStillRequiresTheTinderbox()
	{
		assertTrue(((DetailedQuestStep) quest.useTinderboxOnWood).getRequirements().contains(quest.tinderbox));
	}
}
