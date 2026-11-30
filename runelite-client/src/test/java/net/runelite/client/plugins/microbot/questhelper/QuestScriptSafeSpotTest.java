package net.runelite.client.plugins.microbot.questhelper;

import net.runelite.api.coords.WorldPoint;
import net.runelite.client.plugins.microbot.questhelper.questhelpers.QuestHelper;
import net.runelite.client.plugins.microbot.questhelper.steps.DetailedQuestStep;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;

public class QuestScriptSafeSpotTest
{
	private static final WorldPoint BLACK_DEMON_SAFE_SPOT = new WorldPoint(2492, 9865, 0);
	private static final WorldPoint GLOUGH_TILE = new WorldPoint(2491, 9864, 0);

	@Test
	public void addSafeSpotsStoresTheSafeSpots()
	{
		DetailedQuestStep step = new DetailedQuestStep(mock(QuestHelper.class), GLOUGH_TILE, "Kill the Black demon.");

		step.addSafeSpots(BLACK_DEMON_SAFE_SPOT);

		assertEquals(Collections.singletonList(BLACK_DEMON_SAFE_SPOT), step.getSafeSpots());
	}

	@Test
	public void stepWithoutSafeSpotsHasNone()
	{
		DetailedQuestStep step = new DetailedQuestStep(mock(QuestHelper.class), GLOUGH_TILE, "Kill the Black demon.");

		assertTrue(step.getSafeSpots().isEmpty());
	}

	@Test
	public void nearestSafeSpotPicksClosestOnPlayerPlane()
	{
		WorldPoint far = new WorldPoint(2500, 9870, 0);
		WorldPoint otherPlane = new WorldPoint(2491, 9864, 1);

		assertEquals(BLACK_DEMON_SAFE_SPOT,
			QuestScript.nearestSafeSpot(Arrays.asList(far, otherPlane, BLACK_DEMON_SAFE_SPOT), GLOUGH_TILE));
	}

	@Test
	public void nearestSafeSpotIsNullWithoutUsableSpot()
	{
		assertNull(QuestScript.nearestSafeSpot(Collections.singletonList(new WorldPoint(2492, 9865, 1)), GLOUGH_TILE));
		assertNull(QuestScript.nearestSafeSpot(Collections.emptyList(), GLOUGH_TILE));
		assertNull(QuestScript.nearestSafeSpot(Collections.singletonList(BLACK_DEMON_SAFE_SPOT), null));
	}

	@Test
	public void stepWorldPointIsNullWithoutDefinedPoint()
	{
		DetailedQuestStep step = new DetailedQuestStep(mock(QuestHelper.class), "Climb down the ladder.");

		assertNull(QuestScript.stepWorldPoint(step));
	}
}
