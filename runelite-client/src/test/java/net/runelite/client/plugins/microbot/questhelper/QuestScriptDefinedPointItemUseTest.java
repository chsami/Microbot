package net.runelite.client.plugins.microbot.questhelper;

import net.runelite.api.coords.WorldPoint;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class QuestScriptDefinedPointItemUseTest
{
	private static final WorldPoint TAI_BWO_WANNAI = new WorldPoint(2795, 3089, 0);

	@Test
	public void farAwayOnSurfaceWalksFirst()
	{
		assertTrue(QuestScript.isAwayFromDefinedPoint(new WorldPoint(3213, 3425, 0), TAI_BWO_WANNAI));
	}

	@Test
	public void undergroundCaveWalksFirst()
	{
		assertTrue(QuestScript.isAwayFromDefinedPoint(new WorldPoint(2934, 9327, 0), TAI_BWO_WANNAI));
	}

	@Test
	public void otherPlaneWalksFirst()
	{
		assertTrue(QuestScript.isAwayFromDefinedPoint(new WorldPoint(2795, 3089, 1), TAI_BWO_WANNAI));
	}

	@Test
	public void justOutsideRangeWalksFirst()
	{
		assertTrue(QuestScript.isAwayFromDefinedPoint(new WorldPoint(2799, 3089, 0), TAI_BWO_WANNAI));
	}

	@Test
	public void nearPointUsesItemInPlace()
	{
		assertFalse(QuestScript.isAwayFromDefinedPoint(new WorldPoint(2798, 3087, 0), TAI_BWO_WANNAI));
		assertFalse(QuestScript.isAwayFromDefinedPoint(TAI_BWO_WANNAI, TAI_BWO_WANNAI));
	}

	@Test
	public void missingPointOrLocationNeverWalks()
	{
		assertFalse(QuestScript.isAwayFromDefinedPoint(new WorldPoint(3213, 3425, 0), null));
		assertFalse(QuestScript.isAwayFromDefinedPoint(null, TAI_BWO_WANNAI));
	}
}
