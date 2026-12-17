package net.runelite.client.plugins.microbot.questhelper;

import java.util.Arrays;
import java.util.Collections;
import net.runelite.api.NPC;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.plugins.microbot.questhelper.questhelpers.QuestHelper;
import net.runelite.client.plugins.microbot.questhelper.steps.DetailedQuestStep;
import net.runelite.client.plugins.microbot.questhelper.steps.NpcStep;
import net.runelite.client.plugins.microbot.questhelper.steps.ObjectStep;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;

public class QuestScriptSafeSpotTest
{
	private static final int BLACK_DEMON = 4979;
	private static final WorldPoint GLOUGH_TILE = new WorldPoint(2491, 9864, 0);
	private static final WorldPoint SAFE_SPOT = new WorldPoint(2492, 9865, 0);

	@Test
	public void addSafeSpotsRecordsTheSpots()
	{
		NpcStep killDemon = killBlackDemonStep();

		assertEquals(Collections.singletonList(SAFE_SPOT), killDemon.getSafeSpots());
	}

	@Test
	public void stepWithoutSafeSpotsHasNone()
	{
		NpcStep step = new NpcStep(mock(QuestHelper.class), BLACK_DEMON, GLOUGH_TILE, "Kill the black Demon.");

		assertTrue(step.getSafeSpots().isEmpty());
		assertNull(QuestScript.nearestSafeSpot(step.getSafeSpots(), GLOUGH_TILE));
	}

	@Test
	public void nearestSafeSpotOnThePlayersFloorIsChosen()
	{
		WorldPoint far = new WorldPoint(2510, 9880, 0);
		WorldPoint upstairs = new WorldPoint(2491, 9864, 1);

		assertEquals(SAFE_SPOT, QuestScript.nearestSafeSpot(Arrays.asList(far, upstairs, null, SAFE_SPOT), GLOUGH_TILE));
	}

	@Test
	public void safeSpotOnAnotherFloorIsIgnored()
	{
		assertNull(QuestScript.nearestSafeSpot(Collections.singletonList(new WorldPoint(2492, 9865, 1)), GLOUGH_TILE));
		assertNull(QuestScript.nearestSafeSpot(Collections.singletonList(SAFE_SPOT), null));
	}

	@Test
	public void safeSpotTargetNeedsTheSpawnedNpc()
	{
		NpcStep killDemon = killBlackDemonStep();
		assertFalse(QuestScript.hasSafeSpotTarget(killDemon));

		killDemon.getNpcs().add(mock(NPC.class));
		assertTrue(QuestScript.hasSafeSpotTarget(killDemon));
	}

	@Test
	public void stepsWithoutSafeSpotsAreNoSafeSpotTarget()
	{
		NpcStep talk = new NpcStep(mock(QuestHelper.class), BLACK_DEMON, GLOUGH_TILE, "Talk to Glough.");
		talk.getNpcs().add(mock(NPC.class));

		assertFalse(QuestScript.hasSafeSpotTarget(talk));
		assertFalse(QuestScript.hasSafeSpotTarget(new DetailedQuestStep(mock(QuestHelper.class), "Read the scroll.")));
		assertFalse(QuestScript.hasSafeSpotTarget(null));
	}

	@Test
	public void objectStepWithoutWorldPointHasNoStepPoint()
	{
		ObjectStep step = new ObjectStep(mock(QuestHelper.class), 1, "Climb down the trapdoor.");

		assertNull(step.getDefinedPoint());
		assertNull(QuestScript.stepWorldPoint(step));
	}

	private static NpcStep killBlackDemonStep()
	{
		NpcStep step = new NpcStep(mock(QuestHelper.class), BLACK_DEMON, GLOUGH_TILE, "Kill the black Demon. You can safespot from where Glough stands.");
		step.addSafeSpots(SAFE_SPOT);
		return step;
	}
}
