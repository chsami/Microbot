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

public class TaiBwoWannaiTimfrakuLadderTest {
	private static final WorldPoint[] LADDER_SIDES = {
			new WorldPoint(2782, 3088, 0),
			new WorldPoint(2783, 3087, 0),
			new WorldPoint(2782, 3086, 0),
			new WorldPoint(2781, 3087, 0)
	};
	private static final WorldPoint TIMFRAKU_UPSTAIRS = new WorldPoint(2779, 3088, 1);
	private static final WorldPoint KARAMBWANJI_SHORE = new WorldPoint(2791, 3020, 0);
	private static final WorldPoint VILLAGE = new WorldPoint(2782, 3095, 0);

	private static SplitFlagMap collisionMap;
	private static HashMap<WorldPoint, Set<Transport>> transports;

	@BeforeClass
	public static void load() {
		collisionMap = SplitFlagMap.fromResources();
		transports = Transport.loadAllFromResources();
	}

	@Test
	public void hutLadderConnectsBothFloorsFromEverySide() {
		for (WorldPoint ground : LADDER_SIDES) {
			WorldPoint upstairs = new WorldPoint(ground.getX(), ground.getY(), 1);
			Transport up = find(ground, upstairs, ObjectID.LADDER);
			assertEquals("Climb-up", up.getAction());
			assertEquals("Ladder", up.getName());
			Transport down = find(upstairs, ground, ObjectID.LADDERTOP);
			assertEquals("Climb-down", down.getAction());
			assertEquals("Ladder", down.getName());
		}
	}

	@Test
	public void routeFromTimfrakuUpstairsReachesTheKarambwanjiShore() {
		assertRouteReaches(TIMFRAKU_UPSTAIRS, KARAMBWANJI_SHORE);
	}

	@Test
	public void routeFromTheVillageReachesTimfrakuUpstairs() {
		assertRouteReaches(VILLAGE, TIMFRAKU_UPSTAIRS);
	}

	private static void assertRouteReaches(WorldPoint start, WorldPoint target) {
		Pathfinder pathfinder = new Pathfinder(newConfig(), start, target);
		pathfinder.run();

		assertTrue(pathfinder.isDone());
		List<WorldPoint> path = pathfinder.getPath();
		assertFalse(path.isEmpty());
		assertEquals(target, path.get(path.size() - 1));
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
