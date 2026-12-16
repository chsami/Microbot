package net.runelite.client.plugins.microbot.shortestpath;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.microbot.shortestpath.pathfinder.Pathfinder;
import net.runelite.client.plugins.microbot.shortestpath.pathfinder.PathfinderConfig;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

public class ShortestPathRestartPathfindingTest
{
	private static final WorldPoint START = new WorldPoint(3222, 3218, 0);
	private static final WorldPoint LUMBRIDGE = new WorldPoint(3208, 3220, 0);
	private static final WorldPoint WILDERNESS = new WorldPoint(3100, 3600, 0);

	private ExecutorService previousExecutor;
	private Future<?> previousFuture;
	private Pathfinder previousPathfinder;
	private PathfinderConfig previousPathfinderConfig;
	private ClientThread clientThread;
	private ShortestPathPlugin plugin;

	@Before
	public void setUp() throws Exception
	{
		previousExecutor = ShortestPathPlugin.pathfindingExecutor;
		previousFuture = ShortestPathPlugin.pathfinderFuture;
		previousPathfinder = ShortestPathPlugin.pathfinder;
		previousPathfinderConfig = ShortestPathPlugin.pathfinderConfig;

		ShortestPathPlugin.pathfindingExecutor = mock(ExecutorService.class);
		ShortestPathPlugin.pathfinder = null;
		ShortestPathPlugin.pathfinderFuture = null;

		clientThread = mock(ClientThread.class);
		plugin = new ShortestPathPlugin();
		Field field = ShortestPathPlugin.class.getDeclaredField("clientThread");
		field.setAccessible(true);
		field.set(plugin, clientThread);
	}

	@After
	public void tearDown()
	{
		ShortestPathPlugin.pathfindingExecutor = previousExecutor;
		ShortestPathPlugin.pathfinderFuture = previousFuture;
		ShortestPathPlugin.pathfinder = previousPathfinder;
		ShortestPathPlugin.pathfinderConfig = previousPathfinderConfig;
	}

	@Test
	public void singleTargetOverloadStartsPathfinderWithAvoidWildernessOn() throws Exception
	{
		useConfig(true);

		plugin.restartPathfinding(START, LUMBRIDGE);
		runClientThreadTask();

		assertTargets(Set.of(LUMBRIDGE));
	}

	@Test
	public void singleTargetOverloadStartsPathfinderWithAvoidWildernessOff() throws Exception
	{
		useConfig(false);

		plugin.restartPathfinding(START, LUMBRIDGE);
		runClientThreadTask();

		assertTargets(Set.of(LUMBRIDGE));
	}

	@Test
	public void immutableWildernessOnlyTargetIsRevivedWhenAvoidingWilderness() throws Exception
	{
		useConfig(true);

		plugin.restartPathfinding(START, Set.of(WILDERNESS));
		runClientThreadTask();

		assertTargets(Set.of(WILDERNESS));
	}

	@Test
	public void callerTargetSetIsNotModified() throws Exception
	{
		useConfig(true);
		Set<WorldPoint> ends = new HashSet<>(Set.of(LUMBRIDGE, WILDERNESS));

		plugin.restartPathfinding(START, ends);
		runClientThreadTask();

		assertTargets(Set.of(LUMBRIDGE));
		assertEquals(Set.of(LUMBRIDGE, WILDERNESS), ends);
	}

	private void useConfig(boolean avoidWilderness) throws Exception
	{
		PathfinderConfig config = new PathfinderConfig(null, new HashMap<>(), Collections.emptyList(), null, null);
		Field field = PathfinderConfig.class.getDeclaredField("avoidWilderness");
		field.setAccessible(true);
		field.setBoolean(config, avoidWilderness);
		ShortestPathPlugin.pathfinderConfig = config;
	}

	private void runClientThreadTask()
	{
		ArgumentCaptor<BooleanSupplier> task = ArgumentCaptor.forClass(BooleanSupplier.class);
		verify(clientThread).invokeLater(task.capture());
		assertTrue(task.getValue().getAsBoolean());
	}

	private static void assertTargets(Set<WorldPoint> expected)
	{
		Pathfinder pathfinder = ShortestPathPlugin.pathfinder;
		assertNotNull(pathfinder);
		assertEquals(expected, pathfinder.getTargets());
	}
}
