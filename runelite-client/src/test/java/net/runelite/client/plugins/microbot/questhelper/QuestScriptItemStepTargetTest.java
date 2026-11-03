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
	private static final WorldPoint HALLWAY = new WorldPoint(2594, 3103, 1);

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
		assertEquals("Quest helper: couldn't find the Cup of tea nearby - find it and use the Strange potion on it yourself",
			QuestScript.selectedStepItemNotice("Strange potion", "Cup of tea", false));
	}

	@Test
	public void noticeNamesTheTargetThatCouldNotBeClicked()
	{
		assertEquals("Quest helper: Strange potion is selected - use it on the Cup of tea yourself; the script continues once you do",
			QuestScript.selectedStepItemNotice("Strange potion", "Cup of tea", true));
	}

	@Test
	public void noticeFallsBackToTheHighlightedTarget()
	{
		assertEquals("Quest helper: Knife is selected - use it on the highlighted target yourself; the script continues once you do",
			QuestScript.selectedStepItemNotice("Knife", null, false));
	}

	@Test
	public void walkingStatusNamesTheTarget()
	{
		assertEquals("Quest helper: walking to the Cup of tea", QuestScript.walkingToTargetStatus("Cup of tea"));
		assertEquals("Quest helper: walking next to the quest target", QuestScript.walkingToTargetStatus(null));
	}

	@Test
	public void cantReachNoticeNamesTargetAndItem()
	{
		assertEquals("Quest helper: can't get to the Cup of tea - open the door to its room or walk next to it, then use the Strange potion on it",
			QuestScript.cantReachTargetNotice("Cup of tea", "Strange potion"));
		assertEquals("Quest helper: can't get to the Cup of tea - open the door to its room or walk next to it",
			QuestScript.cantReachTargetNotice("Cup of tea", null));
		assertEquals("Quest helper: can't get next to the quest target shown on the map - open the door or walk there yourself",
			QuestScript.cantReachTargetNotice(null, "Knife"));
	}

	@Test
	public void teaBehindWallIsApproachedOnTheStandingTileNotTheItemTile()
	{
		WorldPoint tea = DRAWERS;
		WorldPoint insideRoom = new WorldPoint(2593, 3104, 1);

		QuestScript.TargetWalk walk = QuestScript.targetWalk(tea, insideRoom, HALLWAY, true);

		assertEquals(insideRoom, walk.destination);
		assertEquals(0, walk.distance);
	}

	@Test
	public void noWalkOnceStandingBesideTheTea()
	{
		WorldPoint insideRoom = new WorldPoint(2593, 3104, 1);

		assertNull(QuestScript.targetWalk(DRAWERS, insideRoom, insideRoom, true));
	}

	@Test
	public void walksToStepTileWhenNoTeaIsFound()
	{
		WorldPoint insideRoom = new WorldPoint(2593, 3104, 1);

		QuestScript.TargetWalk walk = QuestScript.targetWalk(DRAWERS, insideRoom, HALLWAY, false);

		assertEquals(insideRoom, walk.destination);
		assertEquals(0, walk.distance);
	}

	@Test
	public void fallsBackToTargetWithinOneTileWhenNoStandingTileIsKnown()
	{
		QuestScript.TargetWalk walk = QuestScript.targetWalk(DRAWERS, null, LADDER_TOP, true);

		assertEquals(DRAWERS, walk.destination);
		assertEquals(1, walk.distance);
		assertNull(QuestScript.targetWalk(DRAWERS, null, HALLWAY, false));
	}

	@Test
	public void noWalkWithoutTargetOrPlayer()
	{
		assertNull(QuestScript.targetWalk(null, null, HALLWAY, true));
		assertNull(QuestScript.targetWalk(DRAWERS, DRAWERS, null, true));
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
