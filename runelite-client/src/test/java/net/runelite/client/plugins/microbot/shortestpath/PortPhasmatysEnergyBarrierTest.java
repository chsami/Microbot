package net.runelite.client.plugins.microbot.shortestpath;

import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.ObjectID;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PortPhasmatysEnergyBarrierTest {
	private static final int LEGACY_BARRIER_ID = ObjectID.AHOY_TOWN_BARRIER;
	private static final int LIVE_BARRIER_ID = ObjectID.AHOY_TOWN_BARRIER_MULTI;

	private static List<Transport> barriers;

	@BeforeClass
	public static void load() {
		Map<WorldPoint, Set<Transport>> transports = Transport.loadAllFromResources();
		barriers = transports.values().stream()
				.flatMap(Set::stream)
				.filter(t -> "Energy Barrier".equals(t.getName()) && t.getAction() != null && t.getAction().startsWith("Pay-toll"))
				.collect(Collectors.toList());
	}

	@Test
	public void barrierRowsUseLiveMultilocId() {
		assertFalse(barriers.isEmpty());
		for (Transport barrier : barriers) {
			assertEquals(barrier.getOrigin() + " -> " + barrier.getDestination(), LIVE_BARRIER_ID, barrier.getObjectId());
		}
	}

	@Test
	public void noBarrierRowUsesLegacyId() {
		assertTrue(barriers.stream().noneMatch(t -> t.getObjectId() == LEGACY_BARRIER_ID));
	}

	@Test
	public void northBarrierEntryAndExitAreCatalogued() {
		assertTrue(hasBarrier(new WorldPoint(3660, 3509, 0), new WorldPoint(3660, 3507, 0)));
		assertTrue(hasBarrier(new WorldPoint(3660, 3507, 0), new WorldPoint(3660, 3509, 0)));
	}

	@Test
	public void westBarrierCrossingIsCatalogued() {
		assertTrue(hasBarrier(new WorldPoint(3653, 3486, 0), new WorldPoint(3651, 3486, 0)));
	}

	@Test
	public void tollIsChargedOnlyBeforeGhostsAhoy() {
		for (Transport barrier : barriers) {
			String edge = barrier.getOrigin() + " -> " + barrier.getDestination();
			if (barrier.getQuests().isEmpty()) {
				assertEquals(edge, 2, barrier.getCurrencyAmount());
				assertEquals(edge, "Ecto-token", barrier.getCurrencyName());
			} else {
				assertEquals(edge, 0, barrier.getCurrencyAmount());
			}
		}
	}

	private static boolean hasBarrier(WorldPoint origin, WorldPoint destination) {
		return barriers.stream().anyMatch(t -> origin.equals(t.getOrigin())
				&& destination.equals(t.getDestination())
				&& t.getObjectId() == LIVE_BARRIER_ID);
	}
}
