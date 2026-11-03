package net.runelite.client.plugins.microbot.questhelper;

import net.runelite.api.ItemID;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.plugins.microbot.questhelper.questinfo.QuestHelperQuest;
import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class QuestScriptItemStepTargetTest
{
	private static final int STRANGE_POTION = 4836;
	private static final int KNIFE = 946;
	private static final WorldPoint DRAWERS = new WorldPoint(2593, 3103, 1);
	private static final WorldPoint LADDER_TOP = new WorldPoint(2597, 3106, 1);

	@Test
	public void alreadySelectedItemIsNotUsedOnItself()
	{
		assertEquals(QuestScript.StepItemClick.ALREADY_SELECTED, QuestScript.stepItemClick("use", STRANGE_POTION, STRANGE_POTION));
		assertEquals(QuestScript.StepItemClick.ALREADY_SELECTED, QuestScript.stepItemClick("Use", STRANGE_POTION, STRANGE_POTION));
	}

	@Test
	public void unselectedItemIsSelected()
	{
		assertEquals(QuestScript.StepItemClick.CLICK, QuestScript.stepItemClick("use", STRANGE_POTION, -1));
	}

	@Test
	public void secondItemOfItemOnItemStepIsUsedOnTheSelectedOne()
	{
		assertEquals(QuestScript.StepItemClick.CLICK, QuestScript.stepItemClick("use", STRANGE_POTION, KNIFE));
	}

	@Test
	public void nonUseActionWithNothingSelectedIsClicked()
	{
		assertEquals(QuestScript.StepItemClick.CLICK, QuestScript.stepItemClick("Drink", STRANGE_POTION, -1));
	}

	@Test
	public void nonUseActionWhileAnItemIsSelectedDeselectsFirst()
	{
		assertEquals(QuestScript.StepItemClick.DESELECT_THEN_CLICK, QuestScript.stepItemClick("Drink", STRANGE_POTION, STRANGE_POTION));
		assertEquals(QuestScript.StepItemClick.DESELECT_THEN_CLICK, QuestScript.stepItemClick("Drink", STRANGE_POTION, KNIFE));
	}

	@Test
	public void strangePotionStepTargetsTheCupOfTea()
	{
		assertEquals(ItemID.CUP_OF_TEA_4838, QuestScript.stepTargetGroundItemId(QuestHelperQuest.ZOGRE_FLESH_EATERS, STRANGE_POTION));
	}

	@Test
	public void otherStepsHaveNoGroundItemTarget()
	{
		assertEquals(-1, QuestScript.stepTargetGroundItemId(QuestHelperQuest.ZOGRE_FLESH_EATERS, KNIFE));
		assertEquals(-1, QuestScript.stepTargetGroundItemId(QuestHelperQuest.COOKS_ASSISTANT, STRANGE_POTION));
		assertEquals(-1, QuestScript.stepTargetGroundItemId(null, STRANGE_POTION));
	}

	@Test
	public void noticeNamesTheMissingTarget()
	{
		assertEquals("Quest helper: Strange potion is selected but no Cup of tea was found nearby - use it on the Cup of tea by hand",
			QuestScript.selectedStepItemNotice("Strange potion", "Cup of tea", false));
	}

	@Test
	public void noticeNamesTheTargetThatCouldNotBeClicked()
	{
		assertEquals("Quest helper: Strange potion is selected - use it on the Cup of tea by hand",
			QuestScript.selectedStepItemNotice("Strange potion", "Cup of tea", true));
	}

	@Test
	public void noticeFallsBackToTheHighlightedTarget()
	{
		assertEquals("Quest helper: Knife is selected - use it on the highlighted target by hand",
			QuestScript.selectedStepItemNotice("Knife", null, false));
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
