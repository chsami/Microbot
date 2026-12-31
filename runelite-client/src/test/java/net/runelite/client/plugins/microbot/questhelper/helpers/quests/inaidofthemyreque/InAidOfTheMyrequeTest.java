package net.runelite.client.plugins.microbot.questhelper.helpers.quests.inaidofthemyreque;

import net.runelite.api.Client;
import net.runelite.api.Item;
import net.runelite.api.gameval.ItemID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.plugins.microbot.questhelper.managers.ItemAndLastUpdated;
import net.runelite.client.plugins.microbot.questhelper.questinfo.QuestHelperQuest;
import net.runelite.client.plugins.microbot.questhelper.requirements.item.ItemRequirement;
import net.runelite.client.plugins.microbot.questhelper.requirements.item.TrackedContainers;
import net.runelite.client.plugins.microbot.questhelper.steps.QuestStep;
import org.junit.Test;

import java.lang.reflect.Field;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class InAidOfTheMyrequeTest
{
	private static boolean accepts(ItemRequirement requirement, int itemId, int quantity)
	{
		ItemAndLastUpdated container = new ItemAndLastUpdated(TrackedContainers.UNDEFINED);
		container.update(1, new Item[]{new Item(itemId, quantity)});
		return requirement.checkContainers(container);
	}

	private static FillBurghCrate crateStep(int foodType) throws Exception
	{
		Client client = mock(Client.class);
		when(client.getVarbitValue(anyInt())).thenAnswer(inv -> {
			int varbit = inv.getArgument(0);
			if (varbit == VarbitID.BURGH_FOOD_TYPE)
			{
				return foodType;
			}
			return varbit == QuestHelperQuest.IN_AID_OF_THE_MYREQUE.getVarbit().getId() ? 165 : 0;
		});
		FillBurghCrate step = new FillBurghCrate(new InAidOfTheMyreque());
		Field field = QuestStep.class.getDeclaredField("client");
		field.setAccessible(true);
		field.set(step, client);
		step.updateSteps();
		return step;
	}

	private static boolean stepAccepts(FillBurghCrate step, int itemId)
	{
		return accepts((ItemRequirement) step.getRequirements().get(3), itemId, 10);
	}

	@Test
	public void tenOfEitherFoodIsEnough()
	{
		InAidOfTheMyreque quest = new InAidOfTheMyreque();
		quest.setupRequirements();

		assertTrue(accepts(quest.rawMackerelOrSnail10, ItemID.RAW_MACKEREL, 10));
		assertTrue(accepts(quest.rawMackerelOrSnail10, ItemID.SNAIL_CORPSE2, 10));
		assertFalse(accepts(quest.rawMackerelOrSnail10, ItemID.SNAIL_CORPSE1, 1));
	}

	@Test
	public void crateStepOnlyAcceptsTheFoodTheGamePicked() throws Exception
	{
		FillBurghCrate mackerelStep = crateStep(1);
		assertTrue(stepAccepts(mackerelStep, ItemID.RAW_MACKEREL));
		assertFalse(stepAccepts(mackerelStep, ItemID.SNAIL_CORPSE1));

		FillBurghCrate snailStep = crateStep(0);
		assertTrue(stepAccepts(snailStep, ItemID.SNAIL_CORPSE3));
		assertFalse(stepAccepts(snailStep, ItemID.RAW_MACKEREL));
	}

	@Test
	public void crateFoodIsExplainedInTheTooltipNotTheName() throws Exception
	{
		ItemRequirement mackerel = (ItemRequirement) crateStep(1).getRequirements().get(3);
		assertEquals("Raw mackerel", mackerel.getName());
		assertEquals("Your quest needs mackerel, not snails.", mackerel.getTooltip());

		ItemRequirement snails = (ItemRequirement) crateStep(0).getRequirements().get(3);
		assertEquals("Thin, lean or fat snail", snails.getName());
		assertEquals("Your quest needs snails, not mackerel.", snails.getTooltip());
	}
}
