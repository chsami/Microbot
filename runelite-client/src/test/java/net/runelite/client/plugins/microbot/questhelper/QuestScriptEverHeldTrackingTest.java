package net.runelite.client.plugins.microbot.questhelper;

import net.runelite.api.Client;
import net.runelite.api.ItemID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.questhelper.questhelpers.QuestHelper;
import net.runelite.client.plugins.microbot.questhelper.questinfo.QuestHelperQuest;
import net.runelite.client.plugins.microbot.questhelper.requirements.item.ItemRequirement;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class QuestScriptEverHeldTrackingTest
{
	private MockedStatic<Microbot> microbot;
	private final AtomicBoolean onClientThread = new AtomicBoolean(false);
	private final AtomicBoolean clientThreadAvailable = new AtomicBoolean(true);
	private QuestHelper demonSlayer;

	@Before
	public void setUp()
	{
		Client client = mock(Client.class);
		doAnswer(inv -> {
			if (!onClientThread.get())
			{
				throw new IllegalStateException("must be called on client thread");
			}
			return null;
		}).when(client).runScript(any(Object[].class));
		when(client.getIntStack()).thenReturn(new int[]{0});

		ClientThread clientThread = mock(ClientThread.class);
		when(clientThread.runOnClientThreadOptional(any())).thenAnswer(inv -> {
			if (!clientThreadAvailable.get())
			{
				return Optional.empty();
			}
			Callable<?> callable = inv.getArgument(0);
			onClientThread.set(true);
			try
			{
				return Optional.ofNullable(callable.call());
			}
			finally
			{
				onClientThread.set(false);
			}
		});

		microbot = Mockito.mockStatic(Microbot.class);
		microbot.when(Microbot::getClient).thenReturn(client);
		microbot.when(Microbot::getClientThread).thenReturn(clientThread);

		ItemRequirement coin = mock(ItemRequirement.class);
		when(coin.getId()).thenReturn(ItemID.COINS_995);
		ItemRequirement bones = mock(ItemRequirement.class);
		when(bones.getId()).thenReturn(ItemID.BONES);

		demonSlayer = mock(QuestHelper.class);
		when(demonSlayer.getQuest()).thenReturn(QuestHelperQuest.DEMON_SLAYER);
		when(demonSlayer.getItemRequirements()).thenReturn(Arrays.asList(coin, bones));
	}

	@After
	public void tearDown()
	{
		microbot.close();
	}

	@SuppressWarnings("unchecked")
	private static Set<Integer> everHeld(QuestScript script) throws Exception
	{
		Field field = QuestScript.class.getDeclaredField("everHeldItemRequirementIds");
		field.setAccessible(true);
		return (Set<Integer>) field.get(script);
	}

	@Test
	public void resumedQuestInProgressDoesNotRefetchQuestLevelItems() throws Exception
	{
		QuestScript script = new QuestScript();

		script.updateEverHeldItemTracking(demonSlayer);

		Set<Integer> held = everHeld(script);
		assertTrue(held.contains(ItemID.COINS_995));
		assertTrue(held.contains(ItemID.BONES));
	}

	@Test
	public void unknownQuestStateIsRetriedOnTheNextPass() throws Exception
	{
		QuestScript script = new QuestScript();

		clientThreadAvailable.set(false);
		script.updateEverHeldItemTracking(demonSlayer);
		assertFalse(everHeld(script).contains(ItemID.BONES));

		clientThreadAvailable.set(true);
		script.updateEverHeldItemTracking(demonSlayer);

		Set<Integer> held = everHeld(script);
		assertTrue(held.contains(ItemID.COINS_995));
		assertTrue(held.contains(ItemID.BONES));
	}
}
