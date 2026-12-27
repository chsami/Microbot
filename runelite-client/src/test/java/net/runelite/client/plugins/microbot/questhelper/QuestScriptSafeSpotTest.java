package net.runelite.client.plugins.microbot.questhelper;

import java.util.Arrays;
import java.util.Collections;
import java.util.function.Supplier;
import net.runelite.api.Client;
import net.runelite.api.CollisionData;
import net.runelite.api.CollisionDataFlag;
import net.runelite.api.NPC;
import net.runelite.api.Player;
import net.runelite.api.Point;
import net.runelite.api.Scene;
import net.runelite.api.Tile;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldArea;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.api.npc.models.Rs2NpcModel;
import net.runelite.client.plugins.microbot.questhelper.questhelpers.QuestHelper;
import net.runelite.client.plugins.microbot.questhelper.steps.DetailedQuestStep;
import net.runelite.client.plugins.microbot.questhelper.steps.NpcStep;
import net.runelite.client.plugins.microbot.questhelper.steps.ObjectStep;
import net.runelite.client.plugins.microbot.util.combat.Rs2Combat;
import net.runelite.client.plugins.microbot.util.player.Rs2Player;
import net.runelite.client.plugins.microbot.util.walker.Rs2Walker;
import org.junit.Test;
import org.mockito.MockedStatic;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class QuestScriptSafeSpotTest
{
	private static final int BLACK_DEMON = 4979;
	private static final String BLACK_DEMON_NAME = "Black demon";
	private static final int RANGED_RANGE = 7;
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
		assertFalse(QuestScript.fightsWithSafeSpot(killDemon, BLACK_DEMON_NAME));
		assertNull(QuestScript.safeSpotToFightFrom(killDemon, BLACK_DEMON_NAME, RANGED_RANGE, GLOUGH_TILE));

		killDemon.getNpcs().add(mock(NPC.class));
		assertTrue(QuestScript.fightsWithSafeSpot(killDemon, BLACK_DEMON_NAME));
		assertEquals(SAFE_SPOT, QuestScript.safeSpotToFightFrom(killDemon, BLACK_DEMON_NAME, RANGED_RANGE, GLOUGH_TILE));
	}

	@Test
	public void meleeDoesNotUseTheSafeSpot()
	{
		NpcStep killDemon = killBlackDemonStep();
		killDemon.getNpcs().add(mock(NPC.class));

		assertTrue(QuestScript.fightsWithSafeSpot(killDemon, BLACK_DEMON_NAME));
		assertNull(QuestScript.safeSpotToFightFrom(killDemon, BLACK_DEMON_NAME, 1, GLOUGH_TILE));
		assertEquals("Quest helper: fighting Black demon in melee. It can be safespotted with Ranged or Magic: equip a ranged weapon or set an autocast spell and I will use the safe spot.",
			QuestScript.meleeSafeSpotNotice(BLACK_DEMON_NAME));
	}

	@Test
	public void fightAndDefeatStepsUseTheSafeSpot()
	{
		WorldPoint dadSafeSpot = new WorldPoint(2897, 3619, 0);
		NpcStep fightDad = new NpcStep(mock(QuestHelper.class), 1, new WorldPoint(2913, 3617, 0), "Fight Dad until he gives up. You can safe spot him from the gate you entered through.");
		fightDad.addSafeSpots(dadSafeSpot);
		fightDad.getNpcs().add(mock(NPC.class));

		WorldPoint barrelchestSafeSpot = new WorldPoint(3806, 2844, 0);
		NpcStep defeatBarrelchest = new NpcStep(mock(QuestHelper.class), 2, new WorldPoint(3815, 2844, 0), "Defeat the barrelchest. You can safespot it from the door if you leave and re-enter the instance.");
		defeatBarrelchest.addSafeSpots(barrelchestSafeSpot);
		defeatBarrelchest.getNpcs().add(mock(NPC.class));

		assertEquals(dadSafeSpot, QuestScript.safeSpotToFightFrom(fightDad, "Dad", RANGED_RANGE, new WorldPoint(2910, 3617, 0)));
		assertEquals(barrelchestSafeSpot, QuestScript.safeSpotToFightFrom(defeatBarrelchest, "Barrelchest", RANGED_RANGE, new WorldPoint(3812, 2844, 0)));
	}

	@Test
	public void stepsWithoutSafeSpotsAreNoSafeSpotTarget()
	{
		NpcStep talk = new NpcStep(mock(QuestHelper.class), BLACK_DEMON, GLOUGH_TILE, "Talk to Glough.");
		talk.getNpcs().add(mock(NPC.class));
		NpcStep talkWithSafeSpot = new NpcStep(mock(QuestHelper.class), BLACK_DEMON, GLOUGH_TILE, "Talk to Glough.");
		talkWithSafeSpot.addSafeSpots(SAFE_SPOT);
		talkWithSafeSpot.getNpcs().add(mock(NPC.class));

		assertFalse(QuestScript.fightsWithSafeSpot(talk, "Glough"));
		assertFalse(QuestScript.fightsWithSafeSpot(talkWithSafeSpot, "Glough"));
		assertFalse(QuestScript.fightsWithSafeSpot(null, "Glough"));
		assertNull(QuestScript.safeSpotToFightFrom(talkWithSafeSpot, "Glough", RANGED_RANGE, GLOUGH_TILE));
		assertNull(QuestScript.safeSpotToFightFrom(new DetailedQuestStep(mock(QuestHelper.class), "Read the scroll."), null, RANGED_RANGE, GLOUGH_TILE));
		assertNull(QuestScript.safeSpotToFightFrom(null, null, RANGED_RANGE, GLOUGH_TILE));
	}

	@Test
	public void safeSpotStatusesNameTheTarget()
	{
		assertEquals("Quest helper: moving to safe spot to fight Black demon", QuestScript.safeSpotWalkStatus(BLACK_DEMON_NAME));
		assertEquals("Quest helper: on the safe spot, waiting for Black demon to come in range", QuestScript.safeSpotWaitStatus(BLACK_DEMON_NAME));
		assertEquals("Quest helper: fighting the target from safe spot", QuestScript.safeSpotFightStatus(null));
		assertEquals("Quest helper: waiting at the safe spot, but Dad is not coming. Start the fight yourself (talk to or attack Dad), then I will fight from the safe spot.",
			QuestScript.safeSpotNotComingStatus("Dad"));
		assertEquals("Quest helper: can't reach the safe spot for Barrelchest, fighting it normally. Move to the safe spot shown on the map yourself if you want to safespot it.",
			QuestScript.safeSpotUnreachableNotice("Barrelchest"));
	}

	@Test
	public void walkToSafeSpotGivesUpAfterRepeatedNoProgress()
	{
		QuestScript.SafeSpotProgress progress = new QuestScript.SafeSpotProgress();
		Object step = new Object();

		assertFalse(progress.walkStalled(step, 10));
		assertFalse(progress.walkStalled(step, 10));
		assertFalse(progress.walkStalled(step, 11));
		assertTrue(progress.walkStalled(step, 10));
	}

	@Test
	public void walkProgressResetsTheStallCount()
	{
		QuestScript.SafeSpotProgress progress = new QuestScript.SafeSpotProgress();
		Object step = new Object();

		assertFalse(progress.walkStalled(step, 10));
		assertFalse(progress.walkStalled(step, 10));
		assertFalse(progress.walkStalled(step, 10));
		assertFalse(progress.walkStalled(step, 6));
		assertFalse(progress.walkStalled(step, 0));
		assertFalse(progress.walkStalled(step, 3));
		assertFalse(progress.walkStalled(step, 2));
		assertFalse(progress.walkStalled(new Object(), 10));
		assertFalse(progress.walkStalled(step, 10));
	}

	@Test
	public void waitingOnTheSafeSpotReportsNotComingAfterTenSeconds()
	{
		QuestScript.SafeSpotProgress progress = new QuestScript.SafeSpotProgress();
		Object step = new Object();

		assertFalse(progress.notComing(step, 1_000));
		assertFalse(progress.notComing(step, 10_999));
		assertTrue(progress.notComing(step, 11_000));

		progress.stopWaiting();
		assertFalse(progress.notComing(step, 12_000));

		assertFalse(progress.walkStalled(step, 0));
		assertTrue(progress.notComing(step, 22_000));

		assertFalse(progress.walkStalled(step, 1));
		assertFalse(progress.notComing(step, 23_000));
	}

	@Test
	public void objectStepWithoutWorldPointHasNoStepPoint()
	{
		ObjectStep step = new ObjectStep(mock(QuestHelper.class), 1, "Climb down the trapdoor.");

		assertNull(step.getDefinedPoint());
		assertNull(QuestScript.stepWorldPoint(step));
	}

	@Test
	public void largeNpcIsInSightWhenOnlyItsNearTileIsVisible()
	{
		WorldView worldView = openWorldView(6400, 6400);
		worldView.getCollisionMaps()[0].getFlags()[20][20] = CollisionDataFlag.BLOCK_LINE_OF_SIGHT_FULL;
		WorldPoint player = new WorldPoint(6424, 6420, 0);

		assertTrue(QuestScript.isInAttackRange(new WorldArea(6419, 6420, 3, 3, 0), player, RANGED_RANGE, worldView));
		assertFalse(QuestScript.isInAttackRange(new WorldArea(6419, 6420, 1, 1, 0), player, RANGED_RANGE, worldView));
		assertFalse(QuestScript.isInAttackRange(new WorldArea(6419, 6420, 3, 3, 0), player, 2, worldView));
		assertFalse(QuestScript.isInAttackRange(null, player, RANGED_RANGE, worldView));
	}

	@Test
	public void attacksFromTheSafeSpotInsideAnInstance()
	{
		NpcStep killDemon = killBlackDemonStep();
		WorldView worldView = openWorldView(6400, 6400);
		Player player = mock(Player.class);
		when(player.getWorldView()).thenReturn(worldView);
		when(player.getWorldLocation()).thenReturn(new WorldPoint(6424, 6420, 0));
		Client client = mock(Client.class);
		when(client.getLocalPlayer()).thenReturn(player);
		when(client.getTopLevelWorldView()).thenReturn(worldView);
		ClientThread clientThread = mock(ClientThread.class);
		when(clientThread.invoke(any(Supplier.class))).thenAnswer(x -> ((Supplier<?>) x.getArgument(0)).get());
		Rs2NpcModel demon = mock(Rs2NpcModel.class);
		when(demon.getWorldArea()).thenReturn(new WorldArea(6418, 6420, 3, 3, 0));
		when(demon.click("Attack")).thenReturn(true);

		try (MockedStatic<Microbot> microbot = mockStatic(Microbot.class);
			 MockedStatic<Rs2Player> rs2Player = mockStatic(Rs2Player.class);
			 MockedStatic<Rs2Combat> combat = mockStatic(Rs2Combat.class);
			 MockedStatic<Rs2Walker> walker = mockStatic(Rs2Walker.class))
		{
			microbot.when(Microbot::getClient).thenReturn(client);
			microbot.when(Microbot::getClientThread).thenReturn(clientThread);
			rs2Player.when(Rs2Player::getWorldLocation).thenReturn(SAFE_SPOT);

			assertTrue(new QuestScript().fightFromSafeSpot(killDemon, demon, BLACK_DEMON_NAME, SAFE_SPOT, RANGED_RANGE));
		}

		verify(demon).click("Attack");
	}

	@Test
	public void unreachableSafeSpotIsUsedAgainOnceThePlayerStandsOnIt()
	{
		QuestScript script = new QuestScript();
		NpcStep killDemon = killBlackDemonStep();
		script.safeSpotUnreachableStep = killDemon;

		assertFalse(script.canUseSafeSpot(killDemon, SAFE_SPOT, GLOUGH_TILE));
		assertTrue(script.canUseSafeSpot(killDemon, SAFE_SPOT, SAFE_SPOT));
		assertTrue(script.canUseSafeSpot(killDemon, SAFE_SPOT, GLOUGH_TILE));
	}

	@Test
	public void stoppingTheScriptForgetsTheUnreachableSafeSpot()
	{
		QuestScript script = new QuestScript();
		NpcStep killDemon = killBlackDemonStep();
		script.safeSpotUnreachableStep = killDemon;
		script.safeSpotProgress.walkStalled(killDemon, 10);
		script.safeSpotProgress.walkStalled(killDemon, 10);
		script.safeSpotProgress.walkStalled(killDemon, 10);

		script.stopLoop();

		assertTrue(script.canUseSafeSpot(killDemon, SAFE_SPOT, GLOUGH_TILE));
		assertFalse(script.safeSpotProgress.walkStalled(killDemon, 10));
	}

	@Test
	public void turningTheScriptOffForgetsTheUnreachableSafeSpot()
	{
		QuestScript script = new QuestScript();
		NpcStep killDemon = killBlackDemonStep();
		script.safeSpotUnreachableStep = killDemon;

		script.cancelInFlightIteration();

		assertTrue(script.canUseSafeSpot(killDemon, SAFE_SPOT, GLOUGH_TILE));
	}

	private static WorldView openWorldView(int baseX, int baseY)
	{
		Tile[][][] tiles = new Tile[1][104][104];
		for (int x = 0; x < 104; x++)
		{
			for (int y = 0; y < 104; y++)
			{
				Point location = new Point(x, y);
				tiles[0][x][y] = mock(Tile.class, invocation ->
					invocation.getMethod().getName().equals("getSceneLocation") ? location : 0);
			}
		}
		Scene scene = mock(Scene.class);
		when(scene.getTiles()).thenReturn(tiles);
		CollisionData collision = mock(CollisionData.class);
		when(collision.getFlags()).thenReturn(new int[104][104]);
		WorldView worldView = mock(WorldView.class);
		when(worldView.isTopLevel()).thenReturn(true);
		when(worldView.getBaseX()).thenReturn(baseX);
		when(worldView.getBaseY()).thenReturn(baseY);
		when(worldView.getSizeX()).thenReturn(104);
		when(worldView.getSizeY()).thenReturn(104);
		when(worldView.getScene()).thenReturn(scene);
		when(worldView.getCollisionMaps()).thenReturn(new CollisionData[]{collision});
		return worldView;
	}

	private static NpcStep killBlackDemonStep()
	{
		NpcStep step = new NpcStep(mock(QuestHelper.class), BLACK_DEMON, GLOUGH_TILE, "Kill the black Demon. You can safespot from where Glough stands.");
		step.addSafeSpots(SAFE_SPOT);
		return step;
	}
}
