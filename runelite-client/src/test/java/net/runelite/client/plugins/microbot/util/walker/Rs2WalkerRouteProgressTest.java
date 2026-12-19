package net.runelite.client.plugins.microbot.util.walker;

import net.runelite.api.coords.WorldPoint;
import net.runelite.client.plugins.microbot.util.walker.state.WalkerRouteState;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class Rs2WalkerRouteProgressTest {

	private final WalkerRouteState routeState = Rs2Walker.routeStateForTesting();

	private static final WorldPoint GOAL = new WorldPoint(3020, 3341, 0);
	private static final WorldPoint OTHER_GOAL = new WorldPoint(3100, 3400, 0);

	private static List<WorldPoint> line() {
		List<WorldPoint> path = new ArrayList<>();
		for (int i = 0; i <= 20; i++) {
			path.add(new WorldPoint(3000 + i, 3341, 0));
		}
		return path;
	}

	@Before
	public void reset() {
		Rs2Walker.resetWalkSessionState();
	}

	@Test
	public void nullProgressTargetStartsTrackingTheNewRoute() {
		List<WorldPoint> path = line();
		assertNull(routeState.routeProgressTarget);

		int idx = Rs2Walker.stabilizeRouteProgressIndex(path, 5, GOAL, path.get(5));

		assertEquals(5, idx);
		assertEquals(GOAL, routeState.routeProgressTarget);
		assertEquals(5, routeState.routeProgressIdx);
		assertEquals(path.size(), routeState.routeProgressPathSize);
	}

	@Test
	public void sameProgressTargetKeepsTheHighWaterIndex() {
		List<WorldPoint> path = line();
		Rs2Walker.stabilizeRouteProgressIndex(path, 8, GOAL, path.get(8));
		assertEquals(GOAL, routeState.routeProgressTarget);

		int idx = Rs2Walker.stabilizeRouteProgressIndex(path, 3, GOAL, path.get(8));

		assertEquals(8, idx);
		assertEquals(8, routeState.routeProgressIdx);
	}

	@Test
	public void differentProgressTargetResetsTracking() {
		List<WorldPoint> path = line();
		Rs2Walker.stabilizeRouteProgressIndex(path, 8, GOAL, path.get(8));

		int idx = Rs2Walker.stabilizeRouteProgressIndex(path, 3, OTHER_GOAL, path.get(3));

		assertEquals(3, idx);
		assertEquals(OTHER_GOAL, routeState.routeProgressTarget);
		assertEquals(3, routeState.routeProgressIdx);
	}

	@Test
	public void nullTargetArgumentWithSetProgressTargetResetsTracking() {
		List<WorldPoint> path = line();
		Rs2Walker.stabilizeRouteProgressIndex(path, 8, GOAL, path.get(8));

		int idx = Rs2Walker.stabilizeRouteProgressIndex(path, 2, null, path.get(2));

		assertEquals(2, idx);
		assertNull(routeState.routeProgressTarget);
	}

	@Test
	public void hintWithNullProgressTargetStartsTrackingTheNewRoute() {
		List<WorldPoint> path = line();
		assertNull(routeState.routeProgressTarget);

		Rs2Walker.hintRouteProgressIndex(path, 4, GOAL);

		assertEquals(GOAL, routeState.routeProgressTarget);
		assertEquals(4, routeState.routeProgressIdx);
	}

	@Test
	public void hintWithSetProgressTargetOnlyMovesForward() {
		List<WorldPoint> path = line();
		Rs2Walker.hintRouteProgressIndex(path, 6, GOAL);

		Rs2Walker.hintRouteProgressIndex(path, 2, GOAL);
		assertEquals(6, routeState.routeProgressIdx);

		Rs2Walker.hintRouteProgressIndex(path, 9, GOAL);
		assertEquals(9, routeState.routeProgressIdx);
	}
}
