package net.runelite.client.plugins.microbot.rewards;

import static net.runelite.client.plugins.microbot.rewards.RewardsFixtures.parsed;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.time.Instant;
import java.util.List;
import org.junit.Test;

public class CelebrationQueueTest
{
	private static final Instant NOW = Instant.parse("2026-12-04T21:00:00Z");

	@Test
	public void theHighestPriorityPlaysFirstThenTheOldest()
	{
		CelebrationQueue queue = new CelebrationQueue();
		queue.offer(List.of(
			parsed("c1", "daily_goal", "client", 3, "2026-12-04T20:59:50Z", "{}"),
			parsed("c2", "streak_milestone", "client", 1, "2026-12-04T20:59:59Z", "{'days': 30}"),
			parsed("c3", "quest_complete", "client", 3, "2026-12-04T20:59:40Z", "{}")), 10, NOW);
		assertEquals("c2", queue.take(NOW).id);
		assertEquals("c3", queue.take(NOW).id);
		assertEquals("c1", queue.take(NOW).id);
		assertNull(queue.take(NOW));
	}

	@Test
	public void anotherSurfacesCelebrationWaitsThirtySecondsForItsOwnSurface()
	{
		CelebrationQueue queue = new CelebrationQueue();
		queue.offer(List.of(parsed("d1", "daily_goal", "dashboard", 3, "2026-12-04T20:59:50Z", "{}")), 10, NOW);
		assertNull(queue.take(NOW));
		assertEquals(Instant.parse("2026-12-04T21:00:20Z"), queue.nextDue());
		assertEquals("d1", queue.take(NOW.plusSeconds(20)).id);
		queue.offer(List.of(parsed("s1", "freeze_used", "server", 2, "2026-12-04T20:00:00Z", "{}")), 11, NOW);
		assertEquals("s1", queue.take(NOW).id);
	}

	@Test
	public void aCelebrationAckedElsewhereIsDroppedAndNeverQueuedTwice()
	{
		CelebrationQueue queue = new CelebrationQueue();
		queue.offer(List.of(parsed("d1", "daily_goal", "dashboard", 3, "2026-12-04T20:59:50Z", "{}")), 10, NOW);
		queue.reconcile(List.of("d1"), 9);
		assertEquals(1, queue.size());
		queue.reconcile(List.of(), 11);
		assertTrue(queue.isEmpty());
		queue.offer(List.of(parsed("c1", "daily_goal", "client", 3, "2026-12-04T20:59:50Z", "{}")), 12, NOW);
		queue.take(NOW);
		queue.offer(List.of(parsed("c1", "daily_goal", "client", 3, "2026-12-04T20:59:50Z", "{}")), 13, NOW);
		assertTrue(queue.isEmpty());
	}

	@Test
	public void afterThreeInARowTheRestCollapseIntoOneNote()
	{
		CelebrationQueue queue = new CelebrationQueue();
		for (int i = 0; i < 6; i++)
		{
			queue.offer(List.of(parsed("c" + i, "quest_complete", "client", 3, "2026-12-04T20:59:5" + i + "Z", "{}")), 10, NOW);
		}
		assertEquals(List.of(), queue.collapseIfTooMany(NOW));
		queue.take(NOW);
		queue.take(NOW);
		queue.take(NOW);
		List<Celebration> rest = queue.collapseIfTooMany(NOW);
		assertEquals(3, rest.size());
		assertTrue(queue.isEmpty());
		queue.idle();
		assertEquals(List.of(), queue.collapseIfTooMany(NOW));
	}

	@Test
	public void theOverlayOnlyPlaysInTheFocusedClientAndNeverOverARunningScript()
	{
		assertEquals(CelebrationQueue.Show.FULL, CelebrationQueue.decide("daily_goal", "full", true, true, false, false, false));
		assertEquals(CelebrationQueue.Show.WAIT, CelebrationQueue.decide("daily_goal", "full", false, true, false, false, false));
		assertEquals(CelebrationQueue.Show.WAIT, CelebrationQueue.decide("daily_goal", "full", true, false, false, false, false));
		assertEquals(CelebrationQueue.Show.TOAST, CelebrationQueue.decide("streak_milestone", "full", true, true, true, false, false));
		assertEquals(CelebrationQueue.Show.CARD, CelebrationQueue.decide("streak_milestone", "full", true, true, false, true, false));
		assertEquals(CelebrationQueue.Show.CARD, CelebrationQueue.decide("streak_milestone", "full", true, true, false, false, true));
		assertEquals(CelebrationQueue.Show.REDUCED, CelebrationQueue.decide("streak_milestone", "reduced", true, true, false, false, false));
		assertEquals(CelebrationQueue.Show.DROP, CelebrationQueue.decide("streak_milestone", "off", true, true, false, false, false));
		assertEquals(CelebrationQueue.Show.CARD, CelebrationQueue.decide(Celebration.CHEST_OPEN, "off", true, true, false, false, false));
		assertEquals(CelebrationQueue.Show.TOAST, CelebrationQueue.decide(Celebration.CHEST_OPEN, "full", true, true, true, false, false));
		assertEquals(CelebrationQueue.Show.TOAST, CelebrationQueue.decide("boost_started", "full", true, true, false, false, false));
		assertEquals(CelebrationQueue.Show.DROP, CelebrationQueue.decide("chest_ready", "full", true, true, false, false, false));
	}

	@Test
	public void theStricterOfTheAccountAndThisClientWins()
	{
		assertEquals("off", CelebrationQueue.strictest("off", "full"));
		assertEquals("reduced", CelebrationQueue.strictest("full", "reduced"));
		assertEquals("full", CelebrationQueue.strictest("full", "full"));
		assertEquals("off", CelebrationQueue.strictest("reduced", "off"));
	}
}
