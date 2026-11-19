package net.runelite.client.plugins.microbot.questhelper.helpers.quests.misthalinmystery;

import java.util.Collection;
import java.util.Map;
import net.runelite.client.plugins.microbot.questhelper.QuestHelperConfig;
import net.runelite.client.plugins.microbot.questhelper.steps.ConditionalStep;
import net.runelite.client.plugins.microbot.questhelper.steps.QuestStep;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;

public class MisthalinMysteryTest
{
	private MisthalinMystery quest;
	private Map<Integer, QuestStep> steps;

	@Before
	public void setUp()
	{
		quest = new MisthalinMystery();
		quest.setConfig(mock(QuestHelperConfig.class));
		steps = quest.loadSteps();
	}

	@Test
	public void takingTheBucketDoesNotRequireAlreadyHoldingIt()
	{
		assertTrue(branchesOf(10).contains(quest.takeTheBucket));
		assertTrue(branchesOf(20).contains(quest.takeTheBucket));
		assertFalse(quest.takeTheBucket.getRequirements().contains(quest.bucket));
	}

	@Test
	public void takingTheKnifeDoesNotRequireAlreadyHoldingIt()
	{
		assertTrue(branchesOf(30).contains(quest.takeKnife));
		assertTrue(branchesOf(40).contains(quest.takeKnife));
		assertTrue(branchesOf(95).contains(quest.takeKnife));
		assertFalse(quest.takeKnife.getRequirements().contains(quest.knife));
	}

	@Test
	public void stepsThatUseTheIslandItemsStillRequireThem()
	{
		assertTrue(quest.searchTheBarrel.getRequirements().contains(quest.bucket));
		assertTrue(quest.useBucketOnBarrel.getRequirements().contains(quest.bucket));
		assertFalse(quest.useKnifeOnPainting.getRequirements().isEmpty());
		assertFalse(quest.useKnifeOnFireplace.getRequirements().isEmpty());
	}

	private Collection<QuestStep> branchesOf(int state)
	{
		QuestStep step = steps.get(state);
		assertTrue(step instanceof ConditionalStep);
		return ((ConditionalStep) step).getStepsMap().values();
	}
}
