package net.runelite.client.plugins.microbot.questhelper;

import net.runelite.api.coords.WorldPoint;
import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class QuestScriptItemStepTargetTest
{
	private static final int STRANGE_POTION = 4836;
	private static final int KNIFE = 946;
	private static final WorldPoint DRAWERS = new WorldPoint(2593, 3103, 1);
	private static final WorldPoint LADDER_TOP = new WorldPoint(2597, 3106, 1);

	@Test
	public void alreadySelectedItemIsNotUsedOnItself()
	{
		assertFalse(QuestScript.shouldClickStepItem("use", STRANGE_POTION, STRANGE_POTION));
		assertFalse(QuestScript.shouldClickStepItem("Use", STRANGE_POTION, STRANGE_POTION));
	}

	@Test
	public void unselectedItemIsSelected()
	{
		assertTrue(QuestScript.shouldClickStepItem("use", STRANGE_POTION, -1));
	}

	@Test
	public void secondItemOfItemOnItemStepIsStillClicked()
	{
		assertTrue(QuestScript.shouldClickStepItem("use", STRANGE_POTION, KNIFE));
	}

	@Test
	public void nonUseActionIsAlwaysClicked()
	{
		assertTrue(QuestScript.shouldClickStepItem("Drink", STRANGE_POTION, STRANGE_POTION));
	}

	@Test
	public void picksTileInsideRoomWhenWallBlocksNearerTile()
	{
		Set<WorldPoint> walkable = new HashSet<>(Arrays.asList(
			new WorldPoint(2594, 3103, 1),
			new WorldPoint(2594, 3104, 1),
			new WorldPoint(2593, 3104, 1),
			new WorldPoint(2592, 3104, 1),
			new WorldPoint(2592, 3103, 1)));
		Set<WorldPoint> behindWall = new HashSet<>(Arrays.asList(
			new WorldPoint(2594, 3103, 1),
			new WorldPoint(2594, 3104, 1)));

		WorldPoint tile = QuestScript.nearestTileWithLineOfSight(DRAWERS, LADDER_TOP, walkable::contains, p -> !behindWall.contains(p));

		assertEquals(new WorldPoint(2593, 3104, 1), tile);
	}

	@Test
	public void targetTileItselfIsUsedWhenWalkable()
	{
		WorldPoint tile = QuestScript.nearestTileWithLineOfSight(DRAWERS, DRAWERS, p -> true, p -> true);

		assertEquals(DRAWERS, tile);
	}

	@Test
	public void noTileWhenNothingAroundTargetHasLineOfSight()
	{
		assertNull(QuestScript.nearestTileWithLineOfSight(DRAWERS, LADDER_TOP, p -> true, p -> false));
	}

	@Test
	public void noTileWithoutPlayerLocation()
	{
		assertNull(QuestScript.nearestTileWithLineOfSight(DRAWERS, null, p -> true, p -> true));
	}
}
