package net.runelite.client.plugins.microbot.util.walker.lifecycle;

import net.runelite.api.coords.WorldPoint;
import org.junit.Test;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class Rs2WalkerLifecycleRuntimeRouteRequestTest
{
	private static final WorldPoint TARGET = new WorldPoint(3689, 3897, 0);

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
			return true;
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
			try
			{
				return release.await(5, TimeUnit.SECONDS);
			}
			catch (InterruptedException e)
			{
				Thread.currentThread().interrupt();
				return false;
			}
		});
		assertTrue(started.await(5, TimeUnit.SECONDS));

		Rs2WalkerLifecycleRuntime.submitRouteRequest(TARGET, () -> ran.add("older"));
		Rs2WalkerLifecycleRuntime.submitRouteRequest(TARGET, () ->
		{
			ran.add("newest");
			newestRan.countDown();
			return true;
		});
		release.countDown();

		assertTrue(newestRan.await(5, TimeUnit.SECONDS));
		assertEquals(List.of("newest"), ran);
	}
}
