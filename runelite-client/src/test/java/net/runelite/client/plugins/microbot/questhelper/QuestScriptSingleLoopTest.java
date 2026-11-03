package net.runelite.client.plugins.microbot.questhelper;

import java.util.concurrent.ScheduledFuture;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.plugins.microbot.questhelper.managers.QuestBankManager;
import net.runelite.client.plugins.microbot.questhelper.managers.QuestManager;
import net.runelite.client.plugins.microbot.questhelper.managers.QuestOverlayManager;
import net.runelite.client.plugins.microbot.questhelper.runeliteobjects.extendedruneliteobjects.RuneliteObjectManager;
import net.runelite.client.plugins.microbot.questhelper.statemanagement.PlayerStateManager;
import net.runelite.client.plugins.microbot.questhelper.util.worldmap.WorldMapAreaManager;
import net.runelite.client.ui.ClientToolbar;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.verify;

public class QuestScriptSingleLoopTest
{
	@Mock private QuestHelperConfig config;
	@Mock private QuestScript questScript;
	@Mock private RuneliteObjectManager runeliteObjectManager;
	@Mock private EventBus eventBus;
	@Mock private PlayerStateManager playerStateManager;
	@Mock private WorldMapAreaManager worldMapAreaManager;
	@Mock private QuestOverlayManager questOverlayManager;
	@Mock private ClientToolbar clientToolbar;
	@Mock private QuestManager questManager;
	@Mock private QuestBankManager questBankManager;
	@InjectMocks private QuestHelperPlugin plugin;

	private LoopProbeScript script;

	private static class LoopProbeScript extends QuestScript
	{
		ScheduledFuture<?> loop()
		{
			return mainScheduledFuture;
		}
	}

	@Before
	public void setUp()
	{
		MockitoAnnotations.initMocks(this);
		script = new LoopProbeScript();
	}

	@After
	public void tearDown()
	{
		if (script.loop() != null)
		{
			script.loop().cancel(true);
		}
	}

	@Test
	public void restartingKeepsOnlyOneLoopScheduled()
	{
		script.run(config, plugin);
		ScheduledFuture<?> first = script.loop();

		script.run(config, plugin);
		ScheduledFuture<?> second = script.loop();

		assertNotSame(first, second);
		assertTrue(first.isCancelled());
		assertFalse(second.isDone());
	}

	@Test
	public void disablingThePluginStopsTheQuestScript()
	{
		plugin.shutDown();

		verify(questScript).shutdown();
	}
}
