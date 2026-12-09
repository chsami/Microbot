package net.runelite.client.plugins.microbot.questhelper;

import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.questhelper.requirements.item.ItemRequirement;
import net.runelite.client.plugins.microbot.util.walker.WalkerState;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class QuestScriptDefinedPointItemUseTest
{
	private static final WorldPoint TAI_BWO_WANNAI = new WorldPoint(2795, 3089, 0);

	private final ItemRequirement zadimusCorpse = new ItemRequirement("Zadimus corpse", ItemID.ZQZADIMUSBONES);

	@Test
	public void walkStatusNamesTheItem()
	{
		assertEquals("Quest helper: walking to the step location to use Zadimus corpse",
				QuestScript.definedPointWalkStatus(zadimusCorpse));
	}

	@Test
	public void unreachableStatusTellsPlayerToWalkThere()
	{
		assertEquals("Quest helper: can't find a route to where Zadimus corpse must be used. "
						+ "Walk there yourself (see the step text in the Quest Helper panel or follow its arrow on the minimap) and I will continue.",
				QuestScript.definedPointUnreachableStatus(zadimusCorpse));
	}

	@Test
	public void onlyUnreachableWalkAsksPlayerToTakeOver()
	{
		assertEquals(QuestScript.definedPointUnreachableStatus(zadimusCorpse),
				QuestScript.definedPointStatusAfterWalk(WalkerState.UNREACHABLE, zadimusCorpse));
		for (WalkerState state : new WalkerState[]{WalkerState.MOVING, WalkerState.ARRIVED, WalkerState.EXIT})
		{
			assertEquals(QuestScript.definedPointWalkStatus(zadimusCorpse),
					QuestScript.definedPointStatusAfterWalk(state, zadimusCorpse));
		}
	}

	@Test
	public void stepChangeClearsWalkStatus()
	{
		String previous = Microbot.status;
		try
		{
			QuestScript script = new QuestScript();
			Microbot.status = QuestScript.definedPointUnreachableStatus(zadimusCorpse);
			script.clearDefinedPointWalkStatus(null);
			assertEquals("Quest helper: continuing", Microbot.status);

			Microbot.status = "Withdrawing Zadimus corpse x1";
			script.clearDefinedPointWalkStatus(null);
			assertEquals("Withdrawing Zadimus corpse x1", Microbot.status);
		}
		finally
		{
			Microbot.status = previous;
		}
	}

	@Test
	public void recognisesOnlyItsOwnStatuses()
	{
		assertTrue(QuestScript.isDefinedPointWalkStatus(QuestScript.definedPointWalkStatus(zadimusCorpse)));
		assertTrue(QuestScript.isDefinedPointWalkStatus(QuestScript.definedPointUnreachableStatus(zadimusCorpse)));
		assertFalse(QuestScript.isDefinedPointWalkStatus(QuestScript.MANUAL_STEP_STATUS));
		assertFalse(QuestScript.isDefinedPointWalkStatus("Withdrawing Zadimus corpse x1"));
		assertFalse(QuestScript.isDefinedPointWalkStatus(null));
	}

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
