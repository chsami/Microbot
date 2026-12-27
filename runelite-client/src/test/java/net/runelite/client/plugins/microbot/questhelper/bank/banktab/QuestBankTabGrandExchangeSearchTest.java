package net.runelite.client.plugins.microbot.questhelper.bank.banktab;

import net.runelite.api.Client;
import net.runelite.api.ItemComposition;
import net.runelite.api.Player;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.GrandExchangeSearched;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.VarClientID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.microbot.questhelper.QuestHelperPlugin;
import net.runelite.client.plugins.microbot.questhelper.questhelpers.QuestHelper;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Collections;
import java.util.Queue;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class QuestBankTabGrandExchangeSearchTest
{
	private static final WorldPoint GRAND_EXCHANGE = new WorldPoint(3164, 3489, 0);
	private static final WorldPoint LUMBRIDGE = new WorldPoint(3222, 3218, 0);

	@Mock private Client client;
	@Mock private ClientThread clientThread;
	@Mock private ItemManager itemManager;
	@Mock private QuestHelperPlugin questHelper;
	@Mock private Player player;
	@Mock private Widget searchLayer;
	@Mock private Widget searchBox;
	@Mock(answer = Answers.RETURNS_DEEP_STUBS) private QuestHelper quest;
	@Mock(answer = Answers.RETURNS_DEEP_STUBS) private QuestHelper otherQuest;

	private final Queue<Runnable> laterTasks = new ArrayDeque<>();
	private QuestBankTab questBankTab;
	private boolean scriptRunning;
	private short[] searchResults;

	@Before
	public void setUp() throws Exception
	{
		MockitoAnnotations.initMocks(this);

		QuestGrandExchangeInterface geInterface = new QuestGrandExchangeInterface(client, questHelper, clientThread);
		questBankTab = new QuestBankTab();
		inject("client", client);
		inject("itemManager", itemManager);
		inject("questHelper", questHelper);
		inject("geButtonWidget", geInterface);

		when(client.getVarcStrValue(VarClientID.MESLAYERINPUT)).thenReturn("quest-helper");
		when(client.getTickCount()).thenReturn(10);
		when(client.getLocalPlayer()).thenReturn(player);
		when(player.getWorldLocation()).thenReturn(GRAND_EXCHANGE);
		when(client.getWidget(InterfaceID.Chatbox.MES_LAYER)).thenReturn(searchLayer);
		when(client.getWidget(InterfaceID.Chatbox.MES_TEXT2)).thenReturn(searchBox);
		when(searchBox.getOnKeyListener()).thenReturn(new Object[]{1});
		when(questHelper.getSelectedQuest()).thenReturn(quest);

		ItemComposition tradeable = mock(ItemComposition.class);
		when(tradeable.isTradeable()).thenReturn(true);
		when(itemManager.getItemComposition(anyInt())).thenReturn(tradeable);

		when(questHelper.itemsToTag()).thenAnswer(invocation ->
		{
			assertFalse(scriptRunning);
			return Arrays.asList(590, 314);
		});
		doAnswer(invocation ->
		{
			laterTasks.add(invocation.getArgument(0));
			return null;
		}).when(clientThread).invokeLater(any(Runnable.class));
		doAnswer(invocation ->
		{
			runSearchScript();
			return null;
		}).when(client).runScript(any(Object[].class));
		doAnswer(invocation ->
		{
			searchResults = invocation.getArgument(0);
			return null;
		}).when(client).setGeSearchResultIds(any(short[].class));
	}

	private void inject(String name, Object value) throws Exception
	{
		Field field = QuestBankTab.class.getDeclaredField(name);
		field.setAccessible(true);
		field.set(questBankTab, value);
	}

	private void runSearchScript()
	{
		assertFalse(scriptRunning);
		scriptRunning = true;
		try
		{
			GrandExchangeSearched event = new GrandExchangeSearched();
			questBankTab.onGrandExchangeSearched(event);
			assertTrue(event.isConsumed());
		}
		finally
		{
			scriptRunning = false;
		}
	}

	private void runLaterTasks(int expected)
	{
		int ran = 0;
		while (!laterTasks.isEmpty() && ran <= expected)
		{
			laterTasks.remove().run();
			ran++;
		}
		assertEquals(expected, ran);
	}

	@Test
	public void typedSearchDefersEvaluationAndRefreshesOnce()
	{
		runSearchScript();

		verify(questHelper, never()).itemsToTag();
		verify(client, never()).runScript(any(Object[].class));
		assertEquals(0, searchResults.length);

		runLaterTasks(1);

		verify(questHelper).itemsToTag();
		verify(client).runScript(any(Object[].class));
		verify(searchBox).setHidden(false);
		assertArrayEquals(new short[]{314, 590}, searchResults);
	}

	@Test
	public void laterTickReturnsLastResultsAndRefreshes()
	{
		runSearchScript();
		runLaterTasks(1);
		when(client.getTickCount()).thenReturn(11);

		runSearchScript();

		verify(questHelper).itemsToTag();
		assertArrayEquals(new short[]{314, 590}, searchResults);

		runLaterTasks(1);
		verify(questHelper, times(2)).itemsToTag();
	}

	@Test
	public void changedQuestDoesNotShowPreviousQuestItems()
	{
		runSearchScript();
		runLaterTasks(1);
		when(questHelper.getSelectedQuest()).thenReturn(otherQuest);

		runSearchScript();

		assertEquals(0, searchResults.length);
		runLaterTasks(1);
		assertArrayEquals(new short[]{314, 590}, searchResults);
	}

	@Test
	public void refreshIsSkippedWhenSearchTextChanged()
	{
		runSearchScript();
		when(client.getVarcStrValue(VarClientID.MESLAYERINPUT)).thenReturn("lobster");

		runLaterTasks(1);

		verify(questHelper, never()).itemsToTag();
		verify(client, never()).runScript(any(Object[].class));
	}

	@Test
	public void searchAwayFromGrandExchangeUsesStepItems()
	{
		when(player.getWorldLocation()).thenReturn(LUMBRIDGE);
		when(quest.getCurrentStep().getActiveStep().getGeInterfaceIcon()).thenReturn(Collections.singletonList(1265));

		runSearchScript();

		runLaterTasks(0);
		verify(questHelper, never()).itemsToTag();
		assertArrayEquals(new short[]{1265}, searchResults);
	}
}
