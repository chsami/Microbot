package net.runelite.client.plugins.microbot.util.walker;

import net.runelite.api.GameObject;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.plugins.microbot.shortestpath.Transport;
import net.runelite.client.plugins.microbot.util.walker.door.Rs2DoorProbe;
import org.junit.After;
import org.junit.BeforeClass;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class PortPhasmatysBarrierScanTest
{
	private static final int BARRIER_ID = 57722;
	private static final WorldPoint BARRIER_TILE = new WorldPoint(3659, 3508, 0);
	private static final WorldPoint INSIDE = new WorldPoint(3660, 3507, 0);
	private static final WorldPoint OUTSIDE = new WorldPoint(3660, 3509, 0);
	private static final WorldPoint GOAL = new WorldPoint(3677, 3508, 0);

	private static final Map<WorldPoint, List<Rs2TransportEdge>> CATALOG_EDGES = new HashMap<>();
	private static Rs2TransportEdge exitEdge;

	private MockedStatic<Rs2PathApi> pathApi;

	@BeforeClass
	public static void loadShippedCatalog()
	{
		Map<WorldPoint, Set<Transport>> catalog = Transport.loadAllFromResources();
		for (int x = BARRIER_TILE.getX() - 2; x <= BARRIER_TILE.getX() + 2; x++)
		{
			for (int y = BARRIER_TILE.getY() - 2; y <= BARRIER_TILE.getY() + 2; y++)
			{
				WorldPoint origin = new WorldPoint(x, y, 0);
				CATALOG_EDGES.put(origin, Rs2PathApi.getCatalogTransportEdges(catalog, origin));
			}
		}
		exitEdge = CATALOG_EDGES.get(INSIDE).stream()
			.filter(edge -> edge.getObjectId() == BARRIER_ID && OUTSIDE.equals(edge.getDestination()))
			.findFirst()
			.orElse(null);
	}

	@After
	public void tearDown()
	{
		if (pathApi != null)
		{
			pathApi.close();
		}
	}

	@Test
	public void barrierShipsAsADoorLikeObjectExecutorToll()
	{
		assertNotNull("transports.tsv must carry the north Energy Barrier exit", exitEdge);
		assertEquals(Rs2TransportExecutor.OBJECT, exitEdge.getExecutor());
		assertTrue(Rs2DoorProbe.isDoorLikeCatalogTransport(exitEdge));
	}

	@Test
	public void walkInsideTownNeverHandsTheTollBarrierToTheDoorScans()
	{
		List<WorldPoint> path = new ArrayList<>();
		for (int x = INSIDE.getX(); x < GOAL.getX(); x++)
		{
			path.add(new WorldPoint(x, INSIDE.getY(), 0));
		}
		path.add(GOAL);
		List<Rs2RouteStep> steps = new ArrayList<>();
		for (int i = 1; i < path.size(); i++)
		{
			steps.add(Rs2RouteStep.walk(path.get(i - 1), path.get(i)));
		}
		activeRoute(path, steps);

		assertTrue("the Pay-toll barrier must not be a door or blocker candidate on a route that never crosses it",
			Rs2DoorProbe.isCatalogTransportObject(barrier()));
	}

	private void activeRoute(List<WorldPoint> path, List<Rs2RouteStep> steps)
	{
		Rs2RouteResult route = new Rs2RouteResult(INSIDE, Set.of(GOAL), path, steps,
			Rs2RouteTermination.TARGET_REACHED, new Rs2RouteMetrics(1L, 2L, 3L, 0L));
		pathApi = Mockito.mockStatic(Rs2PathApi.class);
		pathApi.when(Rs2PathApi::getActiveRoute).thenReturn(Optional.of(route));
		pathApi.when(() -> Rs2PathApi.getCatalogTransportEdges(any(WorldPoint.class)))
			.thenAnswer(inv -> CATALOG_EDGES.getOrDefault(inv.getArgument(0), List.of()));
	}

	private static GameObject barrier()
	{
		GameObject barrier = mock(GameObject.class);
		when(barrier.getId()).thenReturn(BARRIER_ID);
		when(barrier.getWorldLocation()).thenReturn(BARRIER_TILE);
		return barrier;
	}
}
