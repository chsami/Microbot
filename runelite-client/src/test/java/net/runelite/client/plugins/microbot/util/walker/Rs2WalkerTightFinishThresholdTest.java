package net.runelite.client.plugins.microbot.util.walker;

import net.runelite.api.coords.WorldPoint;
import net.runelite.client.plugins.microbot.util.tile.Rs2Tile;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.function.Predicate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;

public class Rs2WalkerTightFinishThresholdTest
{
	private static final WorldPoint GOAL = new WorldPoint(3208, 3220, 2);
	private static final List<WorldPoint> PATH_ENDING_ON_GOAL = Arrays.asList(
		new WorldPoint(3200, 3220, 2),
		GOAL);
	private static final WorldPoint FOUR_TILES_OUT = new WorldPoint(3204, 3220, 2);

	private MockedStatic<Rs2Tile> tile;

	@Before
	public void setUp()
	{
		tile = Mockito.mockStatic(Rs2Tile.class);
		reachableFromPlayer(false);
	}

	@After
	public void tearDown()
	{
		tile.close();
	}

	private void reachableFromPlayer(boolean goalReachable)
	{
		HashMap<WorldPoint, Integer> reachable = new HashMap<>();
		reachable.put(FOUR_TILES_OUT, 0);
		if (goalReachable)
		{
			reachable.put(GOAL, 4);
		}
		tile.when(() -> Rs2Tile.getReachableTilesFromTile(any(WorldPoint.class), anyInt())).thenReturn(reachable);
	}

	@Test
	public void pathEndingOnGoalHonoursFinishDistanceWhenGoalIsReachable()
	{
		reachableFromPlayer(true);
		assertEquals(5, Rs2Walker.reachableFinishThreshold(FOUR_TILES_OUT, GOAL, GOAL, 5));
		assertTrue(Rs2Walker.routeArrivalSatisfied(FOUR_TILES_OUT, GOAL, PATH_ENDING_ON_GOAL, 5));
	}

	@Test
	public void pathEndingOnGoalKeepsTightCapWhenPlayerIsBehindAWall()
	{
		reachableFromPlayer(false);
		assertEquals(1, Rs2Walker.reachableFinishThreshold(FOUR_TILES_OUT, GOAL, GOAL, 5));
		assertFalse(Rs2Walker.routeArrivalSatisfied(FOUR_TILES_OUT, GOAL, PATH_ENDING_ON_GOAL, 5));
	}

	@Test
	public void pathEndingOnGoalKeepsTightCapBeyondFinishDistance()
	{
		reachableFromPlayer(true);
		WorldPoint sixTilesOut = new WorldPoint(3202, 3220, 2);
		assertEquals(1, Rs2Walker.reachableFinishThreshold(sixTilesOut, GOAL, GOAL, 5));
		assertFalse(Rs2Walker.routeArrivalSatisfied(sixTilesOut, GOAL, PATH_ENDING_ON_GOAL, 5));
	}

	@Test
	public void pathEndingOnGoalArrivesTwoTilesOutWithLargeFinishDistance()
	{
		WorldPoint twoTilesOut = new WorldPoint(3206, 3220, 2);
		HashMap<WorldPoint, Integer> reachable = new HashMap<>();
		reachable.put(GOAL, 2);
		tile.when(() -> Rs2Tile.getReachableTilesFromTile(any(WorldPoint.class), anyInt())).thenReturn(reachable);
		assertTrue(Rs2Walker.routeArrivalSatisfied(twoTilesOut, GOAL, PATH_ENDING_ON_GOAL, 10));

		reachable.remove(GOAL);
		assertFalse(Rs2Walker.routeArrivalSatisfied(twoTilesOut, GOAL, PATH_ENDING_ON_GOAL, 10));
	}

	@Test
	public void finishDistanceReachedFollowsThePlayerAsTheyMove()
	{
		reachableFromPlayer(true);
		WorldPoint sixTilesOut = new WorldPoint(3202, 3220, 2);
		Predicate<WorldPoint> reached = Rs2WalkerMovement.finishDistanceReached(GOAL, GOAL, 5);

		assertFalse(reached.test(sixTilesOut));
		assertTrue(reached.test(FOUR_TILES_OUT));
		assertTrue(reached.test(GOAL));
		assertFalse(reached.test(null));
	}

	@Test
	public void finishDistanceReachedKeepsTightCapBehindAWall()
	{
		reachableFromPlayer(false);
		Predicate<WorldPoint> reached = Rs2WalkerMovement.finishDistanceReached(GOAL, GOAL, 5);

		assertFalse(reached.test(FOUR_TILES_OUT));
		assertTrue(reached.test(new WorldPoint(3207, 3220, 2)));
	}

	@Test
	public void standingOnGoalUsesConfiguredDistance()
	{
		assertEquals(5, Rs2Walker.reachableFinishThreshold(GOAL, GOAL, GOAL, 5));
		assertTrue(Rs2Walker.routeArrivalSatisfied(GOAL, GOAL, PATH_ENDING_ON_GOAL, 5));
	}

	@Test
	public void pathStoppingShortOfGoalKeepsTightCapEvenWhenReachable()
	{
		reachableFromPlayer(true);
		WorldPoint behindDoor = new WorldPoint(3206, 3220, 2);
		assertEquals(1, Rs2Walker.reachableFinishThreshold(FOUR_TILES_OUT, GOAL, behindDoor, 5));
		assertEquals(2, Rs2Walker.reachableFinishThreshold(FOUR_TILES_OUT, GOAL, FOUR_TILES_OUT, 5));
		assertTrue(Rs2Walker.pathStopsShortOfGoal(GOAL, behindDoor));
		assertTrue(Rs2Walker.pathStopsShortOfGoal(GOAL, FOUR_TILES_OUT));
	}

	@Test
	public void pathEndingOnGoalDoesNotPinTheFinalTile()
	{
		assertFalse(Rs2Walker.pathStopsShortOfGoal(GOAL, GOAL));
	}

	@Test
	public void pathStoppingFarFromGoalOrOnAnotherPlaneKeepsConfiguredDistance()
	{
		WorldPoint far = new WorldPoint(3200, 3220, 2);
		WorldPoint otherPlane = new WorldPoint(3207, 3220, 1);
		assertEquals(5, Rs2Walker.reachableFinishThreshold(FOUR_TILES_OUT, GOAL, far, 5));
		assertEquals(5, Rs2Walker.reachableFinishThreshold(FOUR_TILES_OUT, GOAL, otherPlane, 5));
		assertEquals(5, Rs2Walker.reachableFinishThreshold(FOUR_TILES_OUT, GOAL, null, 5));
		assertFalse(Rs2Walker.pathStopsShortOfGoal(GOAL, far));
		assertFalse(Rs2Walker.pathStopsShortOfGoal(GOAL, otherPlane));
		assertFalse(Rs2Walker.pathStopsShortOfGoal(null, GOAL));
	}

	@Test
	public void smallOrNegativeFinishDistanceIsUnchanged()
	{
		reachableFromPlayer(true);
		WorldPoint adjacent = new WorldPoint(3207, 3220, 2);
		assertEquals(1, Rs2Walker.reachableFinishThreshold(adjacent, GOAL, GOAL, 1));
		assertEquals(0, Rs2Walker.reachableFinishThreshold(adjacent, GOAL, GOAL, 0));
		assertEquals(0, Rs2Walker.reachableFinishThreshold(adjacent, GOAL, GOAL, -1));
		assertEquals(1, Rs2Walker.tightFinishThreshold(GOAL, GOAL, 5));
	}
}
