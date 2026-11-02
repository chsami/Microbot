package net.runelite.client.plugins.microbot.util.walker;

import net.runelite.api.coords.WorldPoint;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class Rs2WalkerTightFinishThresholdTest
{
	private static final WorldPoint GOAL = new WorldPoint(3208, 3220, 2);

	@Test
	public void pathEndingOnGoalKeepsConfiguredFinishDistance()
	{
		assertEquals(5, Rs2Walker.tightFinishThreshold(GOAL, GOAL, 5));
		assertEquals(10, Rs2Walker.tightFinishThreshold(GOAL, GOAL, 10));
		assertEquals(0, Rs2Walker.tightFinishThreshold(GOAL, GOAL, 0));
		assertFalse(Rs2Walker.pathStopsShortOfGoal(GOAL, GOAL));
	}

	@Test
	public void pathStoppingJustShortOfGoalCapsFinishDistance()
	{
		WorldPoint behindDoor = new WorldPoint(3206, 3220, 2);
		assertEquals(1, Rs2Walker.tightFinishThreshold(GOAL, behindDoor, 5));
		assertEquals(0, Rs2Walker.tightFinishThreshold(GOAL, behindDoor, 0));
		assertTrue(Rs2Walker.pathStopsShortOfGoal(GOAL, behindDoor));
	}

	@Test
	public void pathStoppingAtTheGapRadiusAllowsTwoTiles()
	{
		WorldPoint atGap = new WorldPoint(3204, 3220, 2);
		assertEquals(2, Rs2Walker.tightFinishThreshold(GOAL, atGap, 5));
		assertTrue(Rs2Walker.pathStopsShortOfGoal(GOAL, atGap));
	}

	@Test
	public void pathStoppingFarFromGoalOrOnAnotherPlaneKeepsConfiguredDistance()
	{
		WorldPoint far = new WorldPoint(3200, 3220, 2);
		WorldPoint otherPlane = new WorldPoint(3207, 3220, 1);
		assertEquals(5, Rs2Walker.tightFinishThreshold(GOAL, far, 5));
		assertEquals(5, Rs2Walker.tightFinishThreshold(GOAL, otherPlane, 5));
		assertEquals(5, Rs2Walker.tightFinishThreshold(GOAL, null, 5));
		assertFalse(Rs2Walker.pathStopsShortOfGoal(GOAL, far));
		assertFalse(Rs2Walker.pathStopsShortOfGoal(GOAL, otherPlane));
		assertFalse(Rs2Walker.pathStopsShortOfGoal(null, GOAL));
	}

	@Test
	public void negativeConfiguredDistanceIsClampedToZero()
	{
		assertEquals(0, Rs2Walker.tightFinishThreshold(GOAL, GOAL, -1));
	}
}
