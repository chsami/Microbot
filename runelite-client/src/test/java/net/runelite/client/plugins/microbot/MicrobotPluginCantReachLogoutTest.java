package net.runelite.client.plugins.microbot;

import java.lang.reflect.Field;
import java.util.concurrent.ScheduledExecutorService;
import net.runelite.api.GameState;
import net.runelite.api.events.GameStateChanged;
import net.runelite.client.plugins.microbot.util.security.LoginManager;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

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
