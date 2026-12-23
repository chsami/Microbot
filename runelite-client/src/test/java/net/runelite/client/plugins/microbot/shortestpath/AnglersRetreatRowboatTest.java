package net.runelite.client.plugins.microbot.shortestpath;

import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.ObjectID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.plugins.microbot.shortestpath.pathfinder.Pathfinder;
import net.runelite.client.plugins.microbot.shortestpath.pathfinder.PathfinderConfig;
import net.runelite.client.plugins.microbot.shortestpath.pathfinder.SplitFlagMap;
import org.junit.BeforeClass;
import org.junit.Test;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class AnglersRetreatRowboatTest {
	private static final WorldPoint CORSAIR_COVE_BOAT = new WorldPoint(2543, 2844, 0);
	private static final WorldPoint ANGLERS_RETREAT_BOAT = new WorldPoint(2471, 2724, 0);
	private static final WorldPoint CORSAIR_COVE_CHARTER_DECK = new WorldPoint(2592, 2851, 1);
	private static final WorldPoint HARDWOOD_PATCH = new WorldPoint(2472, 2705, 0);
	private static final int FARM_RUN_PATCH_RANGE = 16;

	private static SplitFlagMap collisionMap;
	private static HashMap<WorldPoint, Set<Transport>> transports;

	@BeforeClass
	public static void load() {
		collisionMap = SplitFlagMap.fromResources();
		transports = Transport.loadAllFromResources();
	}

	@Test
	public void rowboatConnectsBothShoresOnlyOnceBuilt() {
		assertRowboat(find(CORSAIR_COVE_BOAT, ANGLERS_RETREAT_BOAT, ObjectID.AMENITY_ROWBOAT_ANGLERS_IN));
		assertRowboat(find(ANGLERS_RETREAT_BOAT, CORSAIR_COVE_BOAT, ObjectID.AMENITY_ROWBOAT_ANGLERS_OUT));
	}

	@Test
	public void routeFromTheCharterDeckReachesTheHardwoodPatch() {
		List<WorldPoint> path = route(CORSAIR_COVE_CHARTER_DECK, HARDWOOD_PATCH);
		WorldPoint end = path.get(path.size() - 1);

		assertTrue("route ends at " + end, end.distanceTo(HARDWOOD_PATCH) < FARM_RUN_PATCH_RANGE);
		assertTrue(path.contains(ANGLERS_RETREAT_BOAT));
	}

	@Test
	public void routeFromTheIslandReachesTheCharterDeck() {
		List<WorldPoint> path = route(ANGLERS_RETREAT_BOAT, CORSAIR_COVE_CHARTER_DECK);

		assertEquals(CORSAIR_COVE_CHARTER_DECK, path.get(path.size() - 1));
	}

	private static void assertRowboat(Transport rowboat) {
		assertEquals("Travel", rowboat.getAction());
		assertEquals("Rowboat", rowboat.getName());
		assertTrue(rowboat.isMembers());
		assertEquals(1, rowboat.getVarbits().size());
		TransportVarbit built = rowboat.getVarbits().iterator().next();
		assertEquals(VarbitID.AMENITY_ROWBOAT_ANGLERS, built.getVarbitId());
		assertTrue(built.matches(1));
		assertFalse(built.matches(0));
	}

	private static List<WorldPoint> route(WorldPoint start, WorldPoint target) {
		Pathfinder pathfinder = new Pathfinder(newConfig(), start, target);
		pathfinder.run();

		assertTrue(pathfinder.isDone());
		List<WorldPoint> path = pathfinder.getPath();
		assertFalse(path.isEmpty());
		return path;
	}

	private static Transport find(WorldPoint origin, WorldPoint destination, int objectId) {
		Set<Transport> atOrigin = transports.get(origin);
		assertNotNull("no transports at " + origin, atOrigin);
		return atOrigin.stream()
				.filter(t -> t.getObjectId() == objectId && destination.equals(t.getDestination()))
				.findFirst()
				.orElseThrow(() -> new AssertionError("no transport " + objectId + " " + origin + " -> " + destination));
	}

	private static PathfinderConfig newConfig() {
		PathfinderConfig config = new PathfinderConfig(collisionMap, transports, Collections.emptyList(), null, null);
		try {
			Field cutoff = PathfinderConfig.class.getDeclaredField("calculationCutoffMillis");
			cutoff.setAccessible(true);
			cutoff.setLong(config, 10000);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
		for (Map.Entry<WorldPoint, Set<Transport>> entry : transports.entrySet()) {
			if (entry.getKey() == null) {
				continue;
			}
			config.getTransports().put(entry.getKey(), entry.getValue());
			config.getTransportsPacked().put(WorldPointUtil.packWorldPoint(entry.getKey()), entry.getValue());
		}
		return config;
	}
}
