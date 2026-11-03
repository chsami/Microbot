package net.runelite.client.plugins.microbot.util.walker;

import net.runelite.api.Client;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.util.player.Rs2Player;
import net.runelite.client.plugins.microbot.util.tile.Rs2Tile;
import net.runelite.client.plugins.microbot.util.walker.state.WalkerRouteState;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class Rs2WalkerFinishZoneWaitTest
{
	private static final WorldPoint GOAL = new WorldPoint(3208, 3220, 0);
	private static final WorldPoint START = new WorldPoint(3198, 3220, 0);
	private static final WorldPoint FOUR_TILES_OUT = new WorldPoint(3204, 3220, 0);
	private static final List<WorldPoint> PATH_ENDING_ON_GOAL = Arrays.asList(START, FOUR_TILES_OUT, GOAL);

	private MockedStatic<Microbot> microbot;
	private MockedStatic<Rs2Player> player;
	private MockedStatic<Rs2Tile> tile;
	private MockedStatic<Rs2PathApi> pathApi;
	private MockedStatic<Rs2WalkerMovement> movement;
	private WorldPoint originalTarget;
	private final AtomicInteger locationReads = new AtomicInteger();

	@Before
	public void setUp()
	{
		originalTarget = Rs2Walker.currentTarget;
		Rs2Walker.clearWalkerDedupeForTesting();
		WalkerRouteState routeState = Rs2Walker.routeStateForTesting();
		routeState.lastRouteClearReason = "";
		routeState.walkSessionStartedAtMs = 0L;
		routeState.suppressTryDirectShortWalkUntilMs = 0L;

		microbot = Mockito.mockStatic(Microbot.class);
		microbot.when(Microbot::getClient).thenReturn(mock(Client.class));
		ClientThread clientThread = mock(ClientThread.class);
		when(clientThread.runOnClientThreadOptional(any())).thenAnswer(invocation -> {
			Callable<?> callable = invocation.getArgument(0);
			return Optional.ofNullable(callable.call());
		});
		microbot.when(Microbot::getClientThread).thenReturn(clientThread);

		player = Mockito.mockStatic(Rs2Player.class);
		player.when(Rs2Player::getWorldLocation)
			.thenAnswer(invocation -> locationReads.getAndIncrement() == 0 ? START : FOUR_TILES_OUT);
		player.when(Rs2Player::isMoving).thenReturn(true);

		tile = Mockito.mockStatic(Rs2Tile.class);
		pathApi = Mockito.mockStatic(Rs2PathApi.class);

		movement = Mockito.mockStatic(Rs2WalkerMovement.class, Mockito.CALLS_REAL_METHODS);
		movement.when(() -> Rs2WalkerMovement.walkFastCanvasOnScreenOnly(any(WorldPoint.class), anyBoolean()))
			.thenReturn(true);
		movement.when(() -> Rs2WalkerMovement.hasPendingExplicitTransportStepBeforeArrival(anyList(),
			any(WorldPoint.class), anyInt())).thenReturn(false);

		Rs2Walker.currentTarget = GOAL;
	}

	@After
	public void tearDown()
	{
		movement.close();
		pathApi.close();
		tile.close();
		player.close();
		microbot.close();
		Rs2Walker.currentTarget = originalTarget;
		Rs2Walker.clearWalkerDedupeForTesting();
	}

	private void goalReachableFromPlayer(boolean reachable)
	{
		HashMap<WorldPoint, Integer> tiles = new HashMap<>();
		tiles.put(FOUR_TILES_OUT, 0);
		if (reachable)
		{
			tiles.put(GOAL, 4);
		}
		tile.when(() -> Rs2Tile.getReachableTilesFromTile(any(WorldPoint.class), anyInt())).thenReturn(tiles);
	}

	@Test
	public void directShortWalkArrivesOnceThePlayerEntersFinishDistance()
	{
		goalReachableFromPlayer(true);

		WalkerState state = Rs2WalkerMovement.tryDirectShortWalk(GOAL, 5, null, PATH_ENDING_ON_GOAL, true);

		assertEquals(WalkerState.ARRIVED, state);
		assertEquals("rs2walker:tryDirectShortWalk:arrived-after-click", Rs2Walker.getLastRouteClearReason());
	}

	@Test
	public void directShortWalkKeepsWalkingWhenTheGoalIsBehindAWall()
	{
		goalReachableFromPlayer(false);
		player.when(Rs2Player::isMoving).thenReturn(false);

		WalkerState state = Rs2WalkerMovement.tryDirectShortWalk(GOAL, 5, null, PATH_ENDING_ON_GOAL, true);

		assertEquals(WalkerState.MOVING, state);
		assertEquals(GOAL, Rs2Walker.currentTarget);
	}

	@Test
	public void finalClickWaitEndsWhenThePlayerEntersFinishDistance()
	{
		goalReachableFromPlayer(true);
		int timeoutMs = 10_000;

		long startedAt = System.currentTimeMillis();
		Rs2WalkerMovement.waitUntilIdleAfterSceneWalk(GOAL, timeoutMs,
			Rs2WalkerMovement.finishDistanceReached(GOAL, GOAL, 5));
		long elapsed = System.currentTimeMillis() - startedAt;

		assertTrue("wait ran " + elapsed + "ms", elapsed < timeoutMs - 2_000);
	}
}
