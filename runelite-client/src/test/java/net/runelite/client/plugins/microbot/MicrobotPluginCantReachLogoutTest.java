package net.runelite.client.plugins.microbot;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.ScheduledExecutorService;
import net.runelite.api.ChatMessageType;
import net.runelite.api.GameState;
import net.runelite.api.MenuAction;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.client.plugins.microbot.pouch.PouchScript;
import net.runelite.client.plugins.microbot.util.security.LoginManager;
import net.runelite.client.plugins.microbot.util.walker.recovery.CantReachTargetRecovery;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;

public class MicrobotPluginCantReachLogoutTest
{
	private MicrobotPlugin plugin;
	private boolean savedCantReach;
	private int savedRetries;
	private GameState savedGameState;

	@Before
	public void setUp() throws Exception
	{
		savedCantReach = Microbot.cantReachTarget;
		savedRetries = Microbot.cantReachTargetRetries;
		savedGameState = LoginManager.getLastKnownGameState();
		plugin = new MicrobotPlugin();
		inject("microbotConfig", mock(MicrobotConfig.class));
		inject("executor", mock(ScheduledExecutorService.class));
	}

	@After
	public void tearDown()
	{
		CantReachTargetRecovery.reset();
		Microbot.cantReachTarget = savedCantReach;
		Microbot.cantReachTargetRetries = savedRetries;
		LoginManager.setLastKnownGameState(savedGameState);
	}

	@Test
	public void logoutClearsACantReachLeftFromBeforeABreak()
	{
		assertClearedOn(GameState.LOGIN_SCREEN);
	}

	@Test
	public void worldHopClearsACantReachFromTheOldWorld()
	{
		assertClearedOn(GameState.HOPPING);
	}

	@Test
	public void lostConnectionClearsACantReach()
	{
		assertClearedOn(GameState.CONNECTION_LOST);
	}

	@Test
	public void sceneLoadKeepsALiveCantReach()
	{
		LoginManager.setLastKnownGameState(GameState.LOGGED_IN);
		Microbot.cantReachTarget = true;
		Microbot.cantReachTargetRetries = 2;

		plugin.onGameStateChanged(stateChange(GameState.LOADING));

		assertTrue(Microbot.cantReachTarget);
		assertEquals(2, Microbot.cantReachTargetRetries);
	}

	@Test
	public void cantReachMessageBelongsToTheLastClickedTarget() throws Exception
	{
		CantReachTargetRecovery.Target gameObject = CantReachTargetRecovery.objectTarget(40996, new WorldPoint(3047, 2978, 0));
		CantReachTargetRecovery.Target ladder = CantReachTargetRecovery.objectTarget(41305, new WorldPoint(3135, 2840, 0));
		CantReachTargetRecovery.reset();
		CantReachTargetRecovery.clicking(gameObject);
		CantReachTargetRecovery.menuClicked(MenuAction.GAME_OBJECT_FIRST_OPTION, 40996);

		Method onChatMessage = MicrobotPlugin.class.getDeclaredMethod("onChatMessage", ChatMessage.class);
		onChatMessage.setAccessible(true);
		try (MockedStatic<Microbot> microbot = Mockito.mockStatic(Microbot.class, Mockito.CALLS_REAL_METHODS))
		{
			microbot.when(Microbot::getPouchScript).thenReturn(mock(PouchScript.class));
			onChatMessage.invoke(plugin, new ChatMessage(null, ChatMessageType.ENGINE, "", "I can't reach that!", null, 0));
		}
		LoginManager.setLastKnownGameState(GameState.LOGGED_IN);
		plugin.onGameStateChanged(stateChange(GameState.LOADING));

		assertTrue(Microbot.cantReachTarget);
		assertFalse(CantReachTargetRecovery.appliesTo(ladder));
		assertFalse(Microbot.cantReachTarget);
	}

	private void assertClearedOn(GameState state)
	{
		LoginManager.setLastKnownGameState(GameState.LOGGED_IN);
		Microbot.cantReachTarget = true;
		Microbot.cantReachTargetRetries = 2;

		plugin.onGameStateChanged(stateChange(state));

		assertFalse(Microbot.cantReachTarget);
		assertEquals(0, Microbot.cantReachTargetRetries);
	}

	private static GameStateChanged stateChange(GameState state)
	{
		GameStateChanged event = new GameStateChanged();
		event.setGameState(state);
		return event;
	}

	private void inject(String name, Object value) throws Exception
	{
		Field field = MicrobotPlugin.class.getDeclaredField(name);
		field.setAccessible(true);
		field.set(plugin, value);
	}
}
