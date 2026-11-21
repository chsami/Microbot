package net.runelite.client.plugins.microbot.util.walker.lifecycle;

import net.runelite.api.coords.WorldPoint;
import org.junit.Before;
import org.junit.Test;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class Rs2WalkerLifecycleRuntimeRouteRequestTest
{
	private static final WorldPoint TARGET = new WorldPoint(3689, 3897, 0);

	@Before
	public void waitForEarlierRouteRequests() throws InterruptedException
	{
		String idle = "active=0 queued=0 ";
		assertTrue(awaitDescriptionStartingWith(idle).startsWith(idle));
	}

	@Test
	public void failingRouteRequestDoesNotBlockTheNextOne() throws InterruptedException
	{
		CountDownLatch next = new CountDownLatch(1);

		Rs2WalkerLifecycleRuntime.submitRouteRequest(TARGET, () ->
		{
			throw new IllegalStateException("planner failed");
		});
		Rs2WalkerLifecycleRuntime.submitRouteRequest(TARGET, () ->
		{
			next.countDown();
			return Rs2WalkerLifecycleRuntime.RouteRequestOutcome.STARTED;
		});

		assertTrue(next.await(5, TimeUnit.SECONDS));
	}

	@Test
	public void busyRouteRequestKeepsOnlyTheNewestPendingOne() throws InterruptedException
	{
		CountDownLatch started = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		CountDownLatch newestRan = new CountDownLatch(1);
		List<String> ran = new CopyOnWriteArrayList<>();

		Rs2WalkerLifecycleRuntime.submitRouteRequest(TARGET, () ->
		{
			started.countDown();
			awaitQuietly(release);
			return Rs2WalkerLifecycleRuntime.RouteRequestOutcome.STARTED;
		});
		assertTrue(started.await(5, TimeUnit.SECONDS));

		Rs2WalkerLifecycleRuntime.RouteRequestRecord older = Rs2WalkerLifecycleRuntime.submitRouteRequest(TARGET, () ->
		{
			ran.add("older");
			return Rs2WalkerLifecycleRuntime.RouteRequestOutcome.STARTED;
		});
		Rs2WalkerLifecycleRuntime.submitRouteRequest(TARGET, () ->
		{
			ran.add("newest");
			newestRan.countDown();
			return Rs2WalkerLifecycleRuntime.RouteRequestOutcome.STARTED;
		});
		assertEquals(Rs2WalkerLifecycleRuntime.RouteRequestOutcome.DISCARDED, older.outcome());
		release.countDown();

		assertTrue(newestRan.await(5, TimeUnit.SECONDS));
		assertEquals(List.of("newest"), ran);
	}

	@Test
	public void requestIsSkippedWhenARouteToTheSameTargetWasPublishedAfterItWasSubmitted()
	{
		assertTrue(Rs2WalkerLifecycleRuntime.isRoutePublishedSince(TARGET, 4L, 6L, Set.of(TARGET)));
	}

	@Test
	public void requestRunsWhenTheRouteIsUnchangedSinceItWasSubmitted()
	{
		assertFalse(Rs2WalkerLifecycleRuntime.isRoutePublishedSince(TARGET, 6L, 6L, Set.of(TARGET)));
	}

	@Test
	public void requestRunsWhenTheNewerRouteIsClearedOrForAnotherTarget()
	{
		assertFalse(Rs2WalkerLifecycleRuntime.isRoutePublishedSince(TARGET, 4L, 6L, Set.of()));
		assertFalse(Rs2WalkerLifecycleRuntime.isRoutePublishedSince(
			TARGET, 4L, 6L, Set.of(new WorldPoint(3664, 3875, 0))));
	}

	@Test
	public void describeRouteRequestsShowsAStuckRequestAndTheQueuedOneBehindIt() throws InterruptedException
	{
		CountDownLatch started = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		WorldPoint queuedTarget = new WorldPoint(3664, 3875, 0);

		Rs2WalkerLifecycleRuntime.submitRouteRequest(TARGET, () ->
		{
			started.countDown();
			awaitQuietly(release);
			return Rs2WalkerLifecycleRuntime.RouteRequestOutcome.STARTED;
		});
		assertTrue(started.await(5, TimeUnit.SECONDS));
		Rs2WalkerLifecycleRuntime.submitRouteRequest(queuedTarget,
			() -> Rs2WalkerLifecycleRuntime.RouteRequestOutcome.SKIPPED);

		String description = Rs2WalkerLifecycleRuntime.describeRouteRequests();
		release.countDown();

		assertTrue(description, description.startsWith("active=1 queued=1 "));
		assertTrue(description, description.contains("lastSubmitted={target=" + queuedTarget + " outcome=QUEUED"));
		assertTrue(description, description.contains("lastStarted={target=" + TARGET + " outcome=RUNNING"));
	}

	@Test
	public void describeRouteRequestsShowsTheOutcomeOfTheLastRequest() throws InterruptedException
	{
		CountDownLatch finished = new CountDownLatch(1);

		Rs2WalkerLifecycleRuntime.submitRouteRequest(TARGET, () ->
		{
			finished.countDown();
			return Rs2WalkerLifecycleRuntime.RouteRequestOutcome.SKIPPED;
		});
		assertTrue(finished.await(5, TimeUnit.SECONDS));

		String description = awaitDescriptionContaining("outcome=SKIPPED");

		assertTrue(description, description.contains("lastSubmitted={target=" + TARGET + " outcome=SKIPPED"));
	}

	@Test
	public void formatPointReadsAsPlainCoordinates()
	{
		assertEquals("3689, 3897, 0", Rs2WalkerLifecycleRuntime.formatPoint(TARGET));
	}

	private static String awaitDescriptionStartingWith(String text) throws InterruptedException
	{
		long deadline = System.currentTimeMillis() + 5_000L;
		String description = Rs2WalkerLifecycleRuntime.describeRouteRequests();
		while (!description.startsWith(text) && System.currentTimeMillis() < deadline)
		{
			Thread.sleep(10);
			description = Rs2WalkerLifecycleRuntime.describeRouteRequests();
		}
		return description;
	}

	private static String awaitDescriptionContaining(String text) throws InterruptedException
	{
		long deadline = System.currentTimeMillis() + 5_000L;
		String description = Rs2WalkerLifecycleRuntime.describeRouteRequests();
		while (!description.contains(text) && System.currentTimeMillis() < deadline)
		{
			Thread.sleep(10);
			description = Rs2WalkerLifecycleRuntime.describeRouteRequests();
		}
		return description;
	}

	private static void awaitQuietly(CountDownLatch latch)
	{
		try
		{
			latch.await(5, TimeUnit.SECONDS);
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
		}
	}
}
