package net.runelite.client.plugins.microbot.util.walker;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import net.runelite.api.Client;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.shortestpath.ShortestPathConfig;
import net.runelite.client.plugins.microbot.util.player.Rs2Player;
import net.runelite.client.plugins.microbot.util.walker.awaits.Rs2WalkerRuntimeAwaits;
import net.runelite.client.plugins.microbot.util.walker.lifecycle.Rs2WalkerLifecycleRuntime;
import net.runelite.client.plugins.microbot.util.walker.state.WalkerRouteState;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.slf4j.LoggerFactory;

import java.util.function.BooleanSupplier;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;

public class Rs2WalkerPathfinderNullLimitTest
{
	private static final WorldPoint TARGET = new WorldPoint(3689, 3897, 0);
	private static final WorldPoint PLAYER = new WorldPoint(3657, 3875, 0);

	private MockedStatic<Microbot> microbot;
	private MockedStatic<Rs2Player> player;
	private MockedStatic<Rs2PathApi> pathApi;
	private MockedStatic<Rs2WalkerRuntimeAwaits> awaits;
	private MockedStatic<Rs2WalkerLifecycleRuntime> lifecycle;
	private ShortestPathConfig originalConfig;
	private WorldPoint originalTarget;

	@Before
	public void setUp()
	{
		originalConfig = Rs2Walker.config;
		originalTarget = Rs2Walker.currentTarget;
		Rs2Walker.config = mock(ShortestPathConfig.class);
		Rs2Walker.clearWalkerDedupeForTesting();
		WalkerRouteState routeState = Rs2Walker.routeStateForTesting();
		routeState.lastRouteClearReason = "";
		routeState.interimTargetWp = null;
		routeState.interimTargetIdx = -1;
		routeState.stuckCount = 0;
		routeState.lastMovedTimeMs = System.currentTimeMillis();

		microbot = Mockito.mockStatic(Microbot.class);
		microbot.when(Microbot::getClient).thenReturn(mock(Client.class));
		microbot.when(Microbot::isLoggedIn).thenReturn(true);
		microbot.when(Microbot::getClientThread).thenReturn(mock(ClientThread.class));

		player = Mockito.mockStatic(Rs2Player.class);
		player.when(Rs2Player::getWorldLocation).thenReturn(PLAYER);

		Rs2ActiveRouteStatus absent = mock(Rs2ActiveRouteStatus.class);
		when(absent.isPresent()).thenReturn(false);
		pathApi = Mockito.mockStatic(Rs2PathApi.class);
		pathApi.when(Rs2PathApi::getActiveRouteStatus).thenReturn(absent);
		pathApi.when(() -> Rs2PathApi.hasWalkableTileWithin(any(WorldPoint.class), anyInt())).thenReturn(true);

		awaits = Mockito.mockStatic(Rs2WalkerRuntimeAwaits.class);
		awaits.when(() -> Rs2WalkerRuntimeAwaits.awaitCondition(any(BooleanSupplier.class), anyInt(), anyInt()))
			.thenReturn(false);

		lifecycle = Mockito.mockStatic(Rs2WalkerLifecycleRuntime.class);

		Rs2Walker.currentTarget = TARGET;
	}

	@After
	public void tearDown()
	{
		lifecycle.close();
		awaits.close();
		pathApi.close();
		player.close();
		microbot.close();
		Rs2Walker.currentTarget = originalTarget;
		Rs2Walker.config = originalConfig;
		Rs2Walker.clearWalkerDedupeForTesting();
	}

	@Test
	public void routeThatNeverAppearsExitsAfterThreePassesInsteadOfLoopingTheTail()
	{
		WalkerState state = Rs2Walker.processWalkForTesting(TARGET, 0);

		assertEquals(WalkerState.EXIT, state);
		assertEquals("rs2walker:processWalk:pathfinder-null-limit", Rs2Walker.getLastRouteClearReason());
		assertNull(Rs2Walker.currentTarget);
		lifecycle.verify(() -> Rs2WalkerLifecycleRuntime.applyWalkerDestination(
			eq(TARGET), eq(Rs2PlannerShadowContext.Invocation.ACTIVE_REPLAN)), times(2));
		awaits.verify(() -> Rs2WalkerRuntimeAwaits.awaitCondition(any(BooleanSupplier.class), anyInt(), anyInt()),
			times(3));
		lifecycle.verify(Rs2WalkerLifecycleRuntime::describeRouteRequests);
	}

	@Test
	public void repeatedNullRouteExitForTheSameTargetWarnsOnlyOnce()
	{
		Logger logger = (Logger) LoggerFactory.getLogger(Rs2Walker.class);
		ListAppender<ILoggingEvent> appender = new ListAppender<>();
		appender.start();
		logger.addAppender(appender);
		try
		{
			Rs2Walker.processWalkForTesting(TARGET, 0);
			Rs2Walker.currentTarget = TARGET;
			Rs2Walker.processWalkForTesting(TARGET, 0);
		}
		finally
		{
			logger.detachAppender(appender);
		}

		long warnings = appender.list.stream()
			.filter(event -> event.getLevel() == Level.WARN)
			.filter(event -> event.getMessage().startsWith("[Walker] Could not plan a route"))
			.count();
		assertEquals(1L, warnings);
		assertEquals("rs2walker:processWalk:pathfinder-null-limit", Rs2Walker.getLastRouteClearReason());
	}
}
