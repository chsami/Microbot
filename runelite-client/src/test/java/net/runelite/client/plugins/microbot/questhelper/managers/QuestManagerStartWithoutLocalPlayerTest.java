package net.runelite.client.plugins.microbot.questhelper.managers;

import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Player;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.plugins.microbot.questhelper.QuestHelperConfig;
import net.runelite.client.plugins.microbot.questhelper.questhelpers.QuestHelper;
import net.runelite.client.plugins.microbot.questhelper.steps.QuestStep;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class QuestManagerStartWithoutLocalPlayerTest
{
	private QuestManager manager;
	private QuestHelper helper;

	@Before
	public void setUp()
	{
		manager = new QuestManager();
		manager.client = mock(Client.class);
		manager.clientThread = mock(ClientThread.class);
		manager.eventBus = mock(EventBus.class);
		manager.questBankManager = mock(QuestBankManager.class);
		manager.config = mock(QuestHelperConfig.class);
		when(manager.client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(manager.client.isClientThread()).thenReturn(true);

		helper = mock(QuestHelper.class);
		when(helper.getCurrentStep()).thenReturn(mock(QuestStep.class));
	}

	@Test
	public void startIsSkippedWhileLocalPlayerIsNull()
	{
		when(manager.client.getLocalPlayer()).thenReturn(null);

		manager.startUpQuest(helper, false);

		verify(helper, never()).startUp(any());
		verify(manager.eventBus, never()).register(any());
		assertNull(manager.getSelectedQuest());
	}

	@Test
	public void startRunsOnceLocalPlayerExists() throws Exception
	{
		when(manager.client.getLocalPlayer()).thenReturn(mock(Player.class));

		manager.startUpQuest(helper, false);
		SwingUtilities.invokeAndWait(() -> { });

		verify(helper).startUp(manager.config);
		assertSame(helper, manager.getSelectedQuest());
	}
}
