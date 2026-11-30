package net.runelite.client.plugins.microbot.questhelper;

import net.runelite.api.NPC;
import net.runelite.api.TileObject;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.NpcID;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.questhelper.questhelpers.QuestHelper;
import net.runelite.client.plugins.microbot.questhelper.steps.DetailedQuestStep;
import net.runelite.client.plugins.microbot.questhelper.steps.NpcStep;
import net.runelite.client.plugins.microbot.questhelper.steps.ObjectStep;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class QuestScriptSafeSpotTest
{
	private static final WorldPoint BLACK_DEMON_SAFE_SPOT = new WorldPoint(2492, 9865, 0);
	private static final WorldPoint GLOUGH_TILE = new WorldPoint(2491, 9864, 0);
	private static final WorldPoint ARENA_GATE = new WorldPoint(2897, 3619, 0);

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
	public void npcWithAnAttackOptionIsAnAttackTarget()
	{
		assertTrue(QuestScript.hasAction(new String[]{null, "Attack", null, null, "Examine"}, "Attack"));
		assertFalse(QuestScript.hasAction(new String[]{"Talk-to", null, "Examine"}, "Attack"));
		assertFalse(QuestScript.hasAction(null, "Attack"));
	}

	@Test
	public void challengeStepWaitsForItsDialogueBeforeTheSafeSpot()
	{
		NpcStep fightDad = new NpcStep(mock(QuestHelper.class), NpcID.TROLL_CHAMPION, new WorldPoint(2913, 3617, 0),
			"Fight Dad until he gives up. You can safe spot him from the gate you entered through.");
		fightDad.addDialogStep("I accept your challenge!");
		fightDad.addSafeSpots(ARENA_GATE);

		assertFalse(QuestScript.challengeDone(fightDad, null));
		assertTrue(QuestScript.challengeDone(fightDad, fightDad));
	}

	@Test
	public void stepWithoutDialogueNeedsNoChallenge()
	{
		NpcStep killArrg = new NpcStep(mock(QuestHelper.class), NpcID.TROLLROMANCE_ARRG_ATTACKABLE, new WorldPoint(2913, 3617, 0), "Kill Arrg.");

		assertTrue(QuestScript.challengeDone(killArrg, null));
	}

	@Test
	public void dialogueCooldownIsSkippedOnlyForAVisibleSafeSpotTarget()
	{
		NpcStep killBlackDemon = mock(NpcStep.class);
		when(killBlackDemon.getSafeSpots()).thenReturn(Collections.singletonList(BLACK_DEMON_SAFE_SPOT));
		when(killBlackDemon.getNpcs()).thenReturn(new ArrayList<>(Collections.singletonList(mock(NPC.class))));
		assertTrue(QuestScript.hasSafeSpotTarget(killBlackDemon));

		NpcStep demonNotSpawned = mock(NpcStep.class);
		when(demonNotSpawned.getSafeSpots()).thenReturn(Collections.singletonList(BLACK_DEMON_SAFE_SPOT));
		when(demonNotSpawned.getNpcs()).thenReturn(new ArrayList<>());
		assertFalse(QuestScript.hasSafeSpotTarget(demonNotSpawned));

		NpcStep talkToGlough = mock(NpcStep.class);
		when(talkToGlough.getSafeSpots()).thenReturn(Collections.emptyList());
		when(talkToGlough.getNpcs()).thenReturn(new ArrayList<>(Collections.singletonList(mock(NPC.class))));
		assertFalse(QuestScript.hasSafeSpotTarget(talkToGlough));

		assertFalse(QuestScript.hasSafeSpotTarget(null));
	}

	@Test
	public void safeSpotWalkReportsStuckAfterRepeatedWalksFromTheSameTile()
	{
		QuestScript script = new QuestScript();

		for (int i = 0; i < QuestScript.SAFE_SPOT_STUCK_WALK_LIMIT; i++)
		{
			assertFalse(script.noteSafeSpotWalk(BLACK_DEMON_SAFE_SPOT, GLOUGH_TILE));
		}
		assertTrue(script.noteSafeSpotWalk(BLACK_DEMON_SAFE_SPOT, GLOUGH_TILE));
	}

	@Test
	public void safeSpotWalkResetsWhenThePlayerMoves()
	{
		QuestScript script = new QuestScript();

		for (int i = 0; i < QuestScript.SAFE_SPOT_STUCK_WALK_LIMIT; i++)
		{
			script.noteSafeSpotWalk(BLACK_DEMON_SAFE_SPOT, GLOUGH_TILE);
		}

		assertFalse(script.noteSafeSpotWalk(BLACK_DEMON_SAFE_SPOT, new WorldPoint(2491, 9863, 0)));
	}

	@Test
	public void safeSpotStatusesNameTheMonster()
	{
		assertEquals("Quest helper: moving to the safe spot to fight Black demon", QuestScript.safeSpotWalkStatus("Black demon"));
		assertEquals("Quest helper: Ogre has a safe spot, but you are using melee, so fighting it in melee. To use the safe spot, equip a bow or crossbow, or set an autocast spell. The bot will switch on its own.",
			QuestScript.safeSpotMeleeStatus("Ogre"));
		assertTrue(QuestScript.safeSpotWaitStatus("Ogre").startsWith("Quest helper: waiting on the safe spot until Ogre is in range."));
		assertEquals("Quest helper: can't reach the safe spot for Black demon. Pause the script, walk to the tile marked with the combat icon, then resume.",
			QuestScript.safeSpotUnreachableStatus("Black demon"));
		assertTrue(QuestScript.safeSpotOtherFloorStatus(null).contains("the monster"));
	}

	@Test
	public void safeSpotStatusStaysWhileItsStepIsActive()
	{
		String previous = Microbot.status;
		try
		{
			QuestScript script = new QuestScript();
			NpcStep killBlackDemon = mock(NpcStep.class);
			String waiting = QuestScript.safeSpotWaitStatus("Black demon");

			script.showSafeSpotStatus(killBlackDemon, waiting);
			script.clearSafeSpotStatus(killBlackDemon);

			assertEquals(waiting, Microbot.status);
		}
		finally
		{
			Microbot.status = previous;
		}
	}

	@Test
	public void safeSpotStatusResetsWhenTheStepChanges()
	{
		String previous = Microbot.status;
		try
		{
			QuestScript script = new QuestScript();
			NpcStep killBlackDemon = mock(NpcStep.class);
			NpcStep talkToNarnode = mock(NpcStep.class);

			script.showSafeSpotStatus(killBlackDemon, QuestScript.safeSpotWaitStatus("Black demon"));
			script.clearSafeSpotStatus(talkToNarnode);

			assertEquals("Quest helper: continuing", Microbot.status);
		}
		finally
		{
			Microbot.status = previous;
		}
	}

	@Test
	public void safeSpotStatusResetsWhenTheStepIsNoLongerASafeSpotAttack()
	{
		String previous = Microbot.status;
		try
		{
			QuestScript script = new QuestScript();
			NpcStep fightDad = mock(NpcStep.class);

			script.showSafeSpotStatus(fightDad, QuestScript.safeSpotMeleeStatus("Dad"));
			script.clearSafeSpotStatus(null);

			assertEquals("Quest helper: continuing", Microbot.status);
		}
		finally
		{
			Microbot.status = previous;
		}
	}

	@Test
	public void safeSpotClearLeavesOtherStatusesAlone()
	{
		String previous = Microbot.status;
		try
		{
			QuestScript script = new QuestScript();
			script.showSafeSpotStatus(mock(NpcStep.class), QuestScript.safeSpotWalkStatus("Black demon"));
			Microbot.status = "Walking to King Narnode";

			script.clearSafeSpotStatus(null);

			assertEquals("Walking to King Narnode", Microbot.status);
		}
		finally
		{
			Microbot.status = previous;
		}
	}

	@Test
	public void stepWorldPointIsNullWithoutDefinedPoint()
	{
		DetailedQuestStep step = new DetailedQuestStep(mock(QuestHelper.class), "Climb down the ladder.");

		assertNull(QuestScript.stepWorldPoint(step));
	}

	@Test
	public void objectStepWithoutDefinedPointDoesNotThrow()
	{
		List<TileObject> noObjects = new ArrayList<>();
		ObjectStep climbDownTrapDoor = mock(ObjectStep.class);
		when(climbDownTrapDoor.getObjects()).thenReturn(noObjects);
		when(climbDownTrapDoor.getIconItemID()).thenReturn(-1);
		when(climbDownTrapDoor.getText()).thenReturn(Collections.singletonList("Go down the trap door."));

		assertTrue(new QuestScript().applyObjectStep(climbDownTrapDoor));
	}
}
