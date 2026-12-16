package net.runelite.client.plugins.microbot.shortestpath;

import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.ObjectID;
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

public class StrongholdOfSecurityClimbUpTest {
	private static final WorldPoint SURFACE_ENTRANCE = new WorldPoint(3081, 3421, 0);
	private static final WorldPoint WAR_START = new WorldPoint(1859, 5243, 0);
	private static final WorldPoint FAMINE_START = new WorldPoint(2042, 5245, 0);
	private static final WorldPoint FAMINE_SOUTH_ROOM = new WorldPoint(2031, 5193, 0);
	private static final WorldPoint WAR_CHAIN_ROOM = new WorldPoint(1885, 5230, 0);

	private static SplitFlagMap collisionMap;
	private static HashMap<WorldPoint, Set<Transport>> transports;

	@BeforeClass
	public static void load() {
		collisionMap = SplitFlagMap.fromResources();
		transports = Transport.loadAllFromResources();
	}

	@Test
	public void famineRopesClimbToTheFloorStartLadder() {
		WorldPoint[] origins = {
				new WorldPoint(2011, 5191, 0),
				new WorldPoint(2016, 5210, 0),
				new WorldPoint(2018, 5210, 0),
				new WorldPoint(2017, 5209, 0),
				new WorldPoint(2017, 5211, 0),
				new WorldPoint(2031, 5190, 0),
				new WorldPoint(2041, 5208, 0)
		};
		for (WorldPoint origin : origins) {
			Transport rope = find(origin, FAMINE_START, ObjectID.SOS_FAM_ROPE_UP);
			assertEquals("Climb-up", rope.getAction());
			assertEquals("Rope", rope.getName());
		}
	}

	@Test
	public void warSpikeyChainClimbsToTheFloorStartLadder() {
		WorldPoint[] origins = {
				new WorldPoint(1880, 5232, 0),
				new WorldPoint(1882, 5232, 0),
				new WorldPoint(1881, 5233, 0)
		};
		for (WorldPoint origin : origins) {
			Transport chain = find(origin, WAR_START, ObjectID.SOS_WAR_CHAINBOTTOM);
			assertEquals("Climb-up", chain.getAction());
			assertEquals("Spikey chain", chain.getName());
		}
	}

	@Test
	public void deathWestBoneChainClimbsToTheSurface() {
		Transport chain = find(new WorldPoint(2309, 5239, 0), SURFACE_ENTRANCE, ObjectID.SOS_DEATH_ROPE_UP);
		assertEquals("Climb-up", chain.getAction());
		assertEquals("Bone Chain", chain.getName());
	}

	@Test
	public void famineRouteBesideARopeClimbsIt() {
		assertRouteClimbs(FAMINE_SOUTH_ROOM, FAMINE_START, ObjectID.SOS_FAM_ROPE_UP);
	}

	@Test
	public void warRouteBesideTheSpikeyChainClimbsIt() {
		assertRouteClimbs(WAR_CHAIN_ROOM, WAR_START, ObjectID.SOS_WAR_CHAINBOTTOM);
	}

	private static void assertRouteClimbs(WorldPoint start, WorldPoint target, int objectId) {
		Pathfinder pathfinder = new Pathfinder(newConfig(), start, target);
		pathfinder.run();

		assertTrue(pathfinder.isDone());
		List<WorldPoint> path = pathfinder.getPath();
		assertFalse(path.isEmpty());
		assertEquals(target, path.get(path.size() - 1));
		assertTrue("route skips object " + objectId + ": " + path, climbs(path, target, objectId));
	}

	private static boolean climbs(List<WorldPoint> path, WorldPoint target, int objectId) {
		for (int i = 0; i + 1 < path.size(); i++) {
			if (!target.equals(path.get(i + 1))) {
				continue;
			}
			Set<Transport> atOrigin = transports.get(path.get(i));
			if (atOrigin != null && atOrigin.stream().anyMatch(t -> t.getObjectId() == objectId && target.equals(t.getDestination()))) {
				return true;
			}
		}
		return false;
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
