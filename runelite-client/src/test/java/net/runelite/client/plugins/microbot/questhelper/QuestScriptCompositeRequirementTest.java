package net.runelite.client.plugins.microbot.questhelper;

import net.runelite.api.Client;
import net.runelite.api.GrandExchangeOffer;
import net.runelite.api.GrandExchangeOfferState;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.api.playerstate.Rs2PlayerStateCache;
import net.runelite.client.plugins.microbot.questhelper.managers.QuestContainerManager;
import net.runelite.client.plugins.microbot.questhelper.questhelpers.QuestHelper;
import net.runelite.client.plugins.microbot.questhelper.questinfo.QuestHelperQuest;
import net.runelite.client.plugins.microbot.questhelper.requirements.item.ItemRequirement;
import net.runelite.client.plugins.microbot.questhelper.requirements.item.ItemRequirements;
import net.runelite.client.plugins.microbot.questhelper.requirements.util.LogicType;
import net.runelite.client.plugins.microbot.questhelper.steps.DetailedQuestStep;
import net.runelite.client.plugins.microbot.util.bank.Rs2Bank;
import net.runelite.client.plugins.microbot.util.bank.enums.BankLocation;
import net.runelite.client.plugins.microbot.util.grandexchange.Rs2GrandExchange;
import net.runelite.client.plugins.microbot.util.inventory.Rs2Inventory;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.slf4j.event.Level;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.function.Predicate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

public class QuestScriptCompositeRequirementTest
{
	private static final int NOTED_MACKEREL = 354;

	private final ItemRequirement mackerel = new ItemRequirement("Raw mackerel", ItemID.RAW_MACKEREL, 10);
	private final ItemRequirement snails = new ItemRequirement("Raw snail", ItemID.SNAIL_CORPSE1, 10);
	private final ItemRequirement axes = new ItemRequirement("Bronze axe", ItemID.BRONZE_AXE, 10);
	private final ItemRequirement food = new ItemRequirements(LogicType.OR, "Mackerel or snail", mackerel, snails);

	private final QuestScript script = new QuestScript();
	private Client client;
	private MockedStatic<Microbot> microbot;
	private MockedStatic<Rs2Bank> bank;
	private MockedStatic<Rs2Inventory> inventory;
	private MockedStatic<Rs2GrandExchange> grandExchange;

	@Before
	public void setUp() throws Exception
	{
		Field notices = QuestScript.class.getDeclaredField("lastMissingRequirementNotice");
		notices.setAccessible(true);
		((Map<?, ?>) notices.get(null)).clear();

		client = mock(Client.class);
		ItemComposition tradable = mock(ItemComposition.class);
		when(tradable.isTradeable()).thenReturn(true);
		when(tradable.getLinkedNoteId()).thenReturn(-1);
		when(client.getItemDefinition(anyInt())).thenReturn(tradable);
		ItemComposition mackerelDefinition = mock(ItemComposition.class);
		when(mackerelDefinition.isTradeable()).thenReturn(true);
		when(mackerelDefinition.getLinkedNoteId()).thenReturn(NOTED_MACKEREL);
		when(client.getItemDefinition(ItemID.RAW_MACKEREL)).thenReturn(mackerelDefinition);

		ClientThread clientThread = mock(ClientThread.class);
		when(clientThread.runOnClientThreadOptional(any())).thenAnswer(inv -> {
			Callable<?> callable = inv.getArgument(0);
			return Optional.ofNullable(callable.call());
		});

		microbot = Mockito.mockStatic(Microbot.class);
		microbot.when(Microbot::getClient).thenReturn(client);
		microbot.when(Microbot::getClientThread).thenReturn(clientThread);
		bank = Mockito.mockStatic(Rs2Bank.class);
		bank.when(Rs2Bank::isOpen).thenReturn(true);
		bank.when(Rs2Bank::setWithdrawAsItem).thenReturn(true);
		bank.when(Rs2Bank::closeBank).thenAnswer(inv -> {
			bank.when(Rs2Bank::isOpen).thenReturn(false);
			return true;
		});
		inventory = Mockito.mockStatic(Rs2Inventory.class);
		grandExchange = Mockito.mockStatic(Rs2GrandExchange.class);
		Microbot.status = "";
	}

	@After
	public void tearDown()
	{
		carry(-1);
		grandExchange.close();
		inventory.close();
		bank.close();
		microbot.close();
	}

	private void acquire(ItemRequirement... missing) throws Exception
	{
		Method method = QuestScript.class.getDeclaredMethod("acquireMissingTradableItems", List.class, ItemRequirement.class);
		method.setAccessible(true);
		assertTrue((boolean) method.invoke(script, Arrays.asList(missing), null));
	}

	private static QuestScript scriptFor(QuestHelperPlugin plugin)
	{
		return new QuestScript()
		{
			@Override
			protected QuestHelperPlugin getQuestHelperPlugin()
			{
				return plugin;
			}
		};
	}

	private static boolean handleMissing(QuestScript questScript, DetailedQuestStep step) throws Exception
	{
		Method method = QuestScript.class.getDeclaredMethod("handleMissingItemRequirements", DetailedQuestStep.class);
		method.setAccessible(true);
		return (boolean) method.invoke(questScript, step);
	}

	private static void carry(int tick, Item... items)
	{
		QuestContainerManager.getInventoryData().update(tick, items);
	}

	@SuppressWarnings("unchecked")
	private List<ItemRequirement> resolve(ItemRequirement requirement) throws Exception
	{
		Method method = QuestScript.class.getDeclaredMethod("resolveMissing", ItemRequirement.class);
		method.setAccessible(true);
		return (List<ItemRequirement>) method.invoke(script, requirement);
	}

	private static List<ItemRequirement> resolve(ItemRequirement requirement, ItemRequirement held)
	{
		Predicate<ItemRequirement> none = ir -> false;
		return QuestScript.resolveMissing(requirement, ir -> ir == held, Collections.singletonList(none));
	}

	@Test
	public void bankedAlternativeIsWithdrawn() throws Exception
	{
		bank.when(() -> Rs2Bank.count(ItemID.SNAIL_CORPSE1)).thenReturn(10);

		acquire(food);

		bank.verify(() -> Rs2Bank.withdrawX(ItemID.SNAIL_CORPSE1, 10));
		bank.verify(() -> Rs2Bank.withdrawX(ItemID.RAW_MACKEREL, 10), never());
	}

	@Test
	public void alternativeIsChosenAgainOnceTheBankIsOpen() throws Exception
	{
		bank.when(Rs2Bank::isOpen).thenReturn(false);
		bank.when(Rs2Bank::getNearestBank).thenReturn(BankLocation.GRAND_EXCHANGE);
		bank.when(() -> Rs2Bank.walkToBankAndUseBank(any(BankLocation.class)))
			.thenAnswer(inv -> {
				bank.when(Rs2Bank::isOpen).thenReturn(true);
				bank.when(() -> Rs2Bank.count(ItemID.SNAIL_CORPSE1)).thenReturn(10);
				return true;
			});

		acquire(food);

		bank.verify(() -> Rs2Bank.withdrawX(ItemID.SNAIL_CORPSE1, 10));
	}

	@Test
	public void missingAlternativeIsPricedInsteadOfSkipped() throws Exception
	{
		acquire(food);

		grandExchange.verify(() -> Rs2GrandExchange.getPrice(ItemID.RAW_MACKEREL), Mockito.atLeastOnce());
		grandExchange.verify(() -> Rs2GrandExchange.getPrice(ItemID.SNAIL_CORPSE1), never());
		assertTrue(Microbot.status, Microbot.status.startsWith("No Grand Exchange price for Raw mackerel"));
	}

	@Test
	public void everyBankedPartOfAnAndCompositeIsWithdrawn() throws Exception
	{
		bank.when(() -> Rs2Bank.count(ItemID.SNAIL_CORPSE1)).thenReturn(10);
		bank.when(() -> Rs2Bank.count(ItemID.BRONZE_AXE)).thenReturn(12);

		acquire(new ItemRequirements("Food and axes", food, axes));

		bank.verify(() -> Rs2Bank.withdrawX(ItemID.SNAIL_CORPSE1, 10));
		bank.verify(() -> Rs2Bank.withdrawX(ItemID.BRONZE_AXE, 10));
	}

	@Test
	public void notedAlternativeWinsOverBankedOne() throws Exception
	{
		bank.when(() -> Rs2Bank.count(ItemID.SNAIL_CORPSE1)).thenReturn(10);
		inventory.when(() -> Rs2Inventory.itemQuantity(NOTED_MACKEREL)).thenReturn(10);

		assertEquals(Collections.singletonList(mackerel), resolve(food));
	}

	@Test
	public void notedAlternativeIsUnnotedByTheMissingItemsPass() throws Exception
	{
		inventory.when(() -> Rs2Inventory.itemQuantity(NOTED_MACKEREL)).thenReturn(10);
		bank.when(() -> Rs2Bank.depositAll(NOTED_MACKEREL)).thenAnswer(inv -> {
			inventory.when(() -> Rs2Inventory.itemQuantity(NOTED_MACKEREL)).thenReturn(0);
			return true;
		});
		QuestHelperPlugin plugin = mock(QuestHelperPlugin.class);
		DetailedQuestStep step = mock(DetailedQuestStep.class);
		when(step.getRequirements()).thenReturn(Collections.singletonList(food));

		assertTrue(handleMissing(scriptFor(plugin), step));

		bank.verify(() -> Rs2Bank.depositAll(NOTED_MACKEREL));
		bank.verify(() -> Rs2Bank.withdrawX(ItemID.RAW_MACKEREL, 10));
	}

	@Test
	public void itemsWithdrawnBeforeAFullInventoryStopCanBeBanked() throws Exception
	{
		ItemRequirement planks = new ItemRequirement("Plank", ItemID.WOODPLANK, 11);
		QuestHelper quest = mock(QuestHelper.class);
		when(quest.getQuest()).thenReturn(QuestHelperQuest.IN_AID_OF_THE_MYREQUE);
		when(quest.getItemRequirements()).thenReturn(Arrays.asList(planks, food));
		when(client.getIntStack()).thenReturn(new int[]{1});
		Rs2PlayerStateCache playerState = mock(Rs2PlayerStateCache.class);
		microbot.when(Microbot::getRs2PlayerStateCache).thenReturn(playerState);
		QuestHelperPlugin plugin = mock(QuestHelperPlugin.class);
		when(plugin.getSelectedQuest()).thenReturn(quest);
		QuestScript questScript = scriptFor(plugin);
		DetailedQuestStep step = mock(DetailedQuestStep.class);
		when(step.getRequirements()).thenReturn(Collections.emptyList());

		bank.when(() -> Rs2Bank.count(ItemID.WOODPLANK)).thenReturn(11);
		bank.when(() -> Rs2Bank.count(ItemID.RAW_MACKEREL)).thenReturn(10);
		bank.when(() -> Rs2Bank.withdrawX(ItemID.WOODPLANK, 11)).thenAnswer(inv -> {
			carry(1, new Item(ItemID.WOODPLANK, 11));
			return true;
		});
		bank.when(() -> Rs2Bank.withdrawX(ItemID.RAW_MACKEREL, 10)).thenAnswer(inv -> {
			carry(3, new Item(ItemID.WOODPLANK, 11), new Item(ItemID.RAW_MACKEREL, 4));
			inventory.when(Rs2Inventory::isFull).thenReturn(true);
			return true;
		});

		assertTrue(handleMissing(questScript, step));
		assertTrue(Microbot.status, Microbot.status.startsWith("Inventory is full"));

		carry(5, new Item(ItemID.RAW_MACKEREL, 4));
		inventory.when(Rs2Inventory::isFull).thenReturn(false);
		bank.when(Rs2Bank::isOpen).thenReturn(true);
		bank.when(() -> Rs2Bank.withdrawX(ItemID.RAW_MACKEREL, 6)).thenAnswer(inv -> {
			carry(7, new Item(ItemID.RAW_MACKEREL, 10));
			return true;
		});

		assertTrue(handleMissing(questScript, step));
		assertFalse(handleMissing(questScript, step));

		bank.verify(() -> Rs2Bank.withdrawX(ItemID.WOODPLANK, 11), Mockito.times(1));
		bank.verify(() -> Rs2Bank.withdrawX(ItemID.RAW_MACKEREL, 6), Mockito.times(1));
	}

	@Test
	public void missingNoticeOnlyShowsARealQuantity() throws Exception
	{
		acquire(food);
		acquire(axes);

		microbot.verify(() -> Microbot.log("Quest helper missing required item: Mackerel or snail", Level.WARN));
		microbot.verify(() -> Microbot.log("Quest helper missing required item: Bronze axe x10", Level.WARN));
	}

	@Test
	public void openOfferKeepsTheChoiceStable() throws Exception
	{
		GrandExchangeOffer offer = mock(GrandExchangeOffer.class);
		when(offer.getItemId()).thenReturn(ItemID.SNAIL_CORPSE1);
		when(offer.getState()).thenReturn(GrandExchangeOfferState.BUYING);
		when(client.getGrandExchangeOffers()).thenReturn(new GrandExchangeOffer[]{offer});

		assertEquals(Collections.singletonList(snails), resolve(food));
	}

	@Test
	public void heldPartsOfAnAndCompositeAreLeftOut()
	{
		assertEquals(Collections.singletonList(axes), resolve(new ItemRequirements("Both", mackerel, axes), mackerel));
	}

	@Test
	public void plainAndNegatedRequirementsStayAsTheyAre()
	{
		ItemRequirement negated = new ItemRequirements(LogicType.NOR, "No axes", axes);

		assertEquals(Collections.singletonList(axes), resolve(axes, null));
		assertEquals(Collections.singletonList(negated), resolve(negated, null));
	}
}
