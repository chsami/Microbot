package net.runelite.client.plugins.microbot.questhelper.helpers.quests.eaglespeak;

import net.runelite.client.plugins.microbot.questhelper.QuestHelperConfig;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;

public class EaglesPeakTest
{
	private EaglesPeak quest;

	@Before
	public void setUp()
	{
		quest = new EaglesPeak();
		quest.setConfig(mock(QuestHelperConfig.class));
		quest.loadSteps();
	}

	@Test
	public void pickingUpTheFeathersDoesNotRequireAlreadyHoldingThem()
	{
		assertFalse(quest.pickupFeathers.getRequirements().contains(quest.tenEagleFeathers));
	}

	@Test
	public void collectingTheBirdseedDoesNotRequireAlreadyHoldingIt()
	{
		assertFalse(quest.collectFeed.getRequirements().contains(quest.birdFeed6));
	}

	@Test
	public void theFeedersStillRequireBirdseed()
	{
		assertTrue(quest.fillFeeder1.getRequirements().contains(quest.birdFeed));
	}

	@Test
	public void theDisguiseStepsStillRequireTheFeathers()
	{
		assertTrue(quest.goToFancyStore.getRequirements().contains(quest.tenEagleFeathers));
		assertTrue(quest.speakAsyffAgain.getRequirements().contains(quest.tenEagleFeathers));
	}
}
