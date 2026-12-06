package net.runelite.client.plugins.microbot.rewards;

import static net.runelite.client.plugins.microbot.rewards.RewardsFixtures.parsed;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;

public class RewardsLocksTest
{
	private static final Instant NOW = Instant.parse("2026-12-04T21:00:00Z");

	private static void set(Object target, String name, Object value) throws Exception
	{
		Field f = RewardsPlugin.class.getDeclaredField(name);
		f.setAccessible(true);
		f.set(target, value);
	}

	private static CelebrationOverlay overlay(RewardsPlugin plugin)
	{
		return new CelebrationOverlay(new CelebrationQueue(), plugin.overlayHost(), () -> new Rectangle(0, 0, 765, 503), System::nanoTime, CasinoAtlas::get);
	}

	@Test
	public void theOverlayGoingIdleNeverWaitsForThePluginLock() throws Exception
	{
		RewardsPlugin plugin = new RewardsPlugin();
		ScheduledExecutorService ex = Executors.newSingleThreadScheduledExecutor();
		set(plugin, "executor", ex);
		set(plugin, "overlay", overlay(plugin));
		CountDownLatch held = new CountDownLatch(1);
		CountDownLatch letGo = new CountDownLatch(1);
		Thread holder = new Thread(() ->
		{
			synchronized (plugin)
			{
				held.countDown();
				try
				{
					letGo.await(10, TimeUnit.SECONDS);
				}
				catch (InterruptedException e)
				{
					Thread.currentThread().interrupt();
				}
			}
		});
		holder.start();
		assertTrue(held.await(5, TimeUnit.SECONDS));
		CountDownLatch idled = new CountDownLatch(1);
		Thread frame = new Thread(() ->
		{
			plugin.overlayHost().idle();
			idled.countDown();
		});
		frame.start();
		boolean done = idled.await(2, TimeUnit.SECONDS);
		letGo.countDown();
		holder.join(5000);
		frame.join(5000);
		ex.shutdownNow();
		assertTrue("idle() on the frame thread finished while another thread held the plugin lock", done);
	}

	@Test
	public void turningOffReleasesThePluginLockBeforeItWaitsForTheOverlay() throws Exception
	{
		RewardsPlugin plugin = new RewardsPlugin();
		CelebrationOverlay overlay = overlay(plugin);
		set(plugin, "overlay", overlay);
		CountDownLatch drawing = new CountDownLatch(1);
		CountDownLatch finishFrame = new CountDownLatch(1);
		Thread frame = new Thread(() ->
		{
			synchronized (overlay)
			{
				drawing.countDown();
				try
				{
					finishFrame.await(10, TimeUnit.SECONDS);
				}
				catch (InterruptedException e)
				{
					Thread.currentThread().interrupt();
				}
			}
		});
		frame.start();
		assertTrue(drawing.await(5, TimeUnit.SECONDS));
		Thread stopping = new Thread(plugin::end);
		stopping.start();
		long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
		while (stopping.getState() != Thread.State.BLOCKED && System.nanoTime() < until)
		{
			Thread.sleep(5);
		}
		assertEquals("end() waits for the frame to finish", Thread.State.BLOCKED, stopping.getState());
		CountDownLatch entered = new CountDownLatch(1);
		Thread other = new Thread(() ->
		{
			synchronized (plugin)
			{
				entered.countDown();
			}
		});
		other.start();
		boolean free = entered.await(1, TimeUnit.SECONDS);
		finishFrame.countDown();
		frame.join(5000);
		stopping.join(5000);
		other.join(5000);
		assertTrue("the plugin lock is free while end() waits for the overlay, so a frame calling into the plugin cannot deadlock", free);
		assertFalse(stopping.isAlive());
		assertFalse(overlay.working());
	}

	@Test
	public void theAtRiskToastNeedsTheReminderOn()
	{
		JsonObject json = RewardsFixtures.state(3, "");
		RewardsState off = RewardsState.parse(json);
		json.getAsJsonObject("settings").addProperty("streakReminder", true);
		RewardsState on = RewardsState.parse(json);
		LocalDate today = LocalDate.of(2026, 12, 4);
		assertFalse("no reminder, no toast", RewardsPlugin.riskToastDue(off, LocalTime.of(21, 0), today, null));
		assertTrue(RewardsPlugin.riskToastDue(on, LocalTime.of(21, 0), today, null));
		assertFalse("not before the reminder time", RewardsPlugin.riskToastDue(on, LocalTime.of(19, 59), today, null));
		assertFalse("once a day", RewardsPlugin.riskToastDue(on, LocalTime.of(21, 0), today, today));
	}

	@Test
	public void aCelebrationPutBackKeepsItsVersionSoAnAckedOneIsDropped()
	{
		CelebrationQueue queue = new CelebrationQueue();
		queue.offer(List.of(parsed("d1", "daily_goal", "client", 3, "2026-12-04T20:59:50Z", "{}")), 10, NOW);
		Celebration taken = queue.take(NOW);
		assertEquals("d1", taken.id);
		queue.putBack(taken, NOW);
		assertEquals(1, queue.size());
		queue.reconcile(List.of(), 11);
		assertTrue("the server acked it at version 11, so the put-back copy goes", queue.isEmpty());
		queue.putBack(parsed("d2", "daily_goal", "client", 3, "2026-12-04T20:59:55Z", "{}"), NOW);
		queue.reconcile(List.of(), 12);
		assertTrue("a put-back with no known version can never outlive a reconcile", queue.isEmpty());
	}

	@Test
	public void theOverlayPlaysWhatItTookNotWhatItPeeked()
	{
		CelebrationQueue queue = new CelebrationQueue();
		CelebrationOverlayTest.FakeHost fake = new CelebrationOverlayTest.FakeHost();
		boolean[] slipped = new boolean[1];
		CelebrationOverlay.Host host = new CelebrationOverlay.Host()
		{
			@Override
			public boolean focused()
			{
				return fake.focused();
			}

			@Override
			public boolean canvasShowing()
			{
				return fake.canvasShowing();
			}

			@Override
			public boolean scriptRunning()
			{
				return fake.scriptRunning();
			}

			@Override
			public boolean lowCpu()
			{
				return fake.lowCpu();
			}

			@Override
			public String mode()
			{
				if (!slipped[0])
				{
					slipped[0] = true;
					queue.offer(List.of(parsed("a2", "streak_milestone", "client", 1, "2026-12-04T20:59:40Z", "{'days': 30}")), 11, NOW);
				}
				return fake.mode();
			}

			@Override
			public RewardsState state()
			{
				return fake.state();
			}

			@Override
			public Instant now()
			{
				return NOW;
			}

			@Override
			public void started(Celebration celebration, CelebrationQueue.Show show)
			{
				fake.started(celebration, show);
			}

			@Override
			public void finished(Celebration celebration, CelebrationQueue.Show show)
			{
				fake.finished(celebration, show);
			}

			@Override
			public void collapsed(List<Celebration> celebrations)
			{
				fake.collapsed(celebrations);
			}

			@Override
			public void idle()
			{
				fake.idle();
			}
		};
		CasinoAtlas.get().preload("core");
		CasinoAtlas.get().preload("bits");
		CelebrationOverlay overlay = new CelebrationOverlay(queue, host, () -> new Rectangle(0, 0, 765, 503), System::nanoTime, CasinoAtlas::get);
		queue.offer(List.of(parsed("a1", "daily_goal", "client", 3, "2026-12-04T20:59:50Z", "{'sparks': 45, 'goal': 40}")), 10, NOW);
		overlay.wake();
		overlay.render(new BufferedImage(765, 503, BufferedImage.TYPE_INT_ARGB).createGraphics());
		assertTrue("a higher one arrived between the peek and the take", slipped[0]);
		assertEquals(1, fake.started.size());
		String playing = overlay.scene().c.id;
		Celebration left = queue.peek(NOW);
		assertTrue("the played celebration is the one taken off the queue", left != null && !left.id.equals(playing));
		assertEquals(1, queue.size());
	}

	@Test
	public void atlasPagesDecodeOffTheFrameThreadWhenNotBlocking() throws Exception
	{
		CasinoAtlas atlas = CasinoAtlas.get();
		atlas.releaseAll();
		atlas.blocking(false);
		try
		{
			BufferedImage image = new BufferedImage(40, 40, BufferedImage.TYPE_INT_ARGB);
			AtomicReference<Boolean> drew = new AtomicReference<>();
			Thread frame = new Thread(() -> drew.set(atlas.draw(image.createGraphics(), "prism.s", 20, 20, 1)));
			frame.start();
			frame.join(5000);
			assertFalse("a frame never decodes a page itself", drew.get());
			long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
			while (!atlas.usable("core") && System.nanoTime() < until)
			{
				Thread.sleep(20);
			}
			assertTrue("the art thread decodes it", atlas.usable("core"));
		}
		finally
		{
			atlas.blocking(true);
			atlas.preload("core");
			atlas.preload("bits");
		}
	}
}
