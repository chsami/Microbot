package net.runelite.client.plugins.microbot.rewards;

import static net.runelite.client.plugins.microbot.rewards.RewardsFixtures.parsed;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.lang.management.ManagementFactory;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.Test;

public class CelebrationOverlayTest
{
	static final int W = 765;
	static final int H = 503;

	static final class FakeHost implements CelebrationOverlay.Host
	{
		boolean focused = true;
		boolean showing = true;
		boolean script;
		boolean lowCpu;
		String mode = "full";
		RewardsState state = RewardsState.parse(RewardsFixtures.state(10, ""));
		final List<String> started = new ArrayList<>();
		final List<String> finished = new ArrayList<>();
		final List<String> collapsed = new ArrayList<>();
		int idle;

		@Override
		public boolean focused()
		{
			return focused;
		}

		@Override
		public boolean canvasShowing()
		{
			return showing;
		}

		@Override
		public boolean scriptRunning()
		{
			return script;
		}

		@Override
		public boolean lowCpu()
		{
			return lowCpu;
		}

		@Override
		public String mode()
		{
			return mode;
		}

		@Override
		public RewardsState state()
		{
			return state;
		}

		@Override
		public Instant now()
		{
			return Instant.parse("2026-12-04T21:00:00Z");
		}

		@Override
		public void started(Celebration celebration, CelebrationQueue.Show show)
		{
			started.add(celebration.kind + ":" + show);
		}

		@Override
		public void finished(Celebration celebration, CelebrationQueue.Show show)
		{
			finished.add(celebration.id + ":" + show);
		}

		@Override
		public void collapsed(List<Celebration> celebrations)
		{
			celebrations.forEach(c -> collapsed.add(c.id));
		}

		@Override
		public void idle()
		{
			idle++;
		}
	}

	private final CelebrationQueue queue = new CelebrationQueue();
	private final FakeHost host = new FakeHost();
	private final AtomicLong clock = new AtomicLong(1_000_000_000L);
	private final CelebrationOverlay overlay = new CelebrationOverlay(queue, host, () -> new Rectangle(0, 0, W, H), clock::get, () -> GameAssets.NONE);

	private static int paintedRows(BufferedImage image)
	{
		int rows = 0;
		for (int y = 0; y < image.getHeight(); y++)
		{
			for (int x = 0; x < image.getWidth(); x++)
			{
				if ((image.getRGB(x, y) >>> 24) > 0)
				{
					rows++;
					break;
				}
			}
		}
		return rows;
	}

	private static int painted(BufferedImage image)
	{
		int count = 0;
		for (int y = 0; y < image.getHeight(); y += 3)
		{
			for (int x = 0; x < image.getWidth(); x += 3)
			{
				if ((image.getRGB(x, y) >>> 24) > 0)
				{
					count++;
				}
			}
		}
		return count;
	}

	private BufferedImage frame()
	{
		BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		assertNull(overlay.render(g));
		g.dispose();
		return image;
	}

	private void offer(Celebration c)
	{
		queue.offer(List.of(c), 10, host.now());
		overlay.wake();
	}

	@Test
	public void withNothingQueuedRenderReturnsAtOnceAndAllocatesNothing()
	{
		BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		for (int i = 0; i < 20_000; i++)
		{
			overlay.render(g);
		}
		com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
		long id = Thread.currentThread().getId();
		long before = threads.getThreadAllocatedBytes(id);
		for (int i = 0; i < 100_000; i++)
		{
			overlay.render(g);
		}
		long allocated = threads.getThreadAllocatedBytes(id) - before;
		g.dispose();
		assertTrue("idle render allocated " + allocated + " bytes", allocated < 2_048);
		assertEquals(0, painted(image));
		assertFalse(overlay.holdsResources());
	}

	@Test
	public void aDailyGoalShowsAPopupAtTheTopThenAcksAndGoesIdle()
	{
		offer(parsed("c1", "daily_goal", "client", 3, "2026-12-04T20:59:59Z", "{'sparks': 45, 'goal': 40}"));
		BufferedImage first = frame();
		assertEquals("the popup opens from a thin line like the game popup", 2, paintedRows(first));
		assertEquals(List.of("daily_goal:FULL"), host.started);
		clock.addAndGet(1_500_000_000L);
		BufferedImage image = frame();
		assertTrue("the popup sits at the top of the game view", (image.getRGB(W / 2, OsrsScene.POPUP_TOP + 4) >>> 24) == 255);
		assertEquals("a minor moment leaves the middle of the game alone", 0, image.getRGB(W / 2, H / 2) >>> 24);
		assertTrue("the popup is fully open after its opening steps", painted(image) > 300);
		clock.addAndGet(4_400_000_000L);
		frame();
		assertEquals(List.of("c1:FULL"), host.finished);
		assertTrue(overlay.holdsResources());
		frame();
		assertFalse(overlay.working());
		assertEquals(1, host.idle);
		overlay.release();
		assertFalse(overlay.holdsResources());
	}

	@Test
	public void anUnfocusedClientShowsNothingAndKeepsItQueued()
	{
		host.focused = false;
		offer(parsed("c1", "streak_milestone", "client", 1, "2026-12-04T20:59:59Z", "{'days': 30}"));
		clock.addAndGet(500_000_000L);
		assertEquals(0, painted(frame()));
		assertEquals(List.of(), host.started);
		assertEquals(1, queue.size());
		assertFalse("an unfocused client does no work until focus comes back", overlay.working());
		host.focused = true;
		overlay.wake();
		frame();
		assertEquals(List.of("streak_milestone:FULL"), host.started);
		clock.addAndGet(500_000_000L);
		host.focused = false;
		frame();
		assertFalse(overlay.working());
		clock.addAndGet(60_000_000_000L);
		host.focused = true;
		overlay.wake();
		assertTrue("a celebration left mid-way carries on after focus returns", painted(frame()) > 0);
	}

	@Test
	public void startingAScriptTurnsAPlayingCelebrationIntoANote()
	{
		offer(parsed("c1", "streak_milestone", "client", 1, "2026-12-04T20:59:59Z", "{'days': 30}"));
		frame();
		assertEquals(List.of("streak_milestone:FULL"), host.started);
		host.script = true;
		clock.addAndGet(100_000_000L);
		frame();
		assertTrue(overlay.playing());
		assertFalse("a note is never skipped", overlay.skip());
	}

	@Test
	public void aClickSkipsACelebrationOnlyAfterTheFirstMoment()
	{
		offer(parsed("c1", "daily_goal", "client", 3, "2026-12-04T20:59:59Z", "{'sparks': 45, 'goal': 40}"));
		frame();
		assertFalse(overlay.skip());
		clock.addAndGet(1_300_000_000L);
		frame();
		assertTrue(overlay.skip());
		assertFalse(overlay.playing());
		assertEquals(List.of("c1:FULL"), host.finished);
	}

	@Test
	public void aRunningScriptGetsANoteInsteadOfTheFullCelebration()
	{
		host.script = true;
		offer(parsed("c1", "streak_milestone", "client", 1, "2026-12-04T20:59:59Z", "{'days': 30}"));
		frame();
		clock.addAndGet(1_500_000_000L);
		BufferedImage image = frame();
		assertEquals(List.of("streak_milestone:TOAST"), host.started);
		assertEquals("nothing covers the middle of the game", 0, image.getRGB(W / 2, H / 2) >>> 24);
		assertTrue(painted(image) > 50);
	}

	@Test
	public void aScriptStartingKeepsAnOpenPopupOpen()
	{
		offer(parsed("c1", "daily_goal", "client", 3, "2026-12-04T20:59:59Z", "{'sparks': 45, 'goal': 40}"));
		frame();
		clock.addAndGet(2_000_000_000L);
		int open = paintedRows(frame());
		assertTrue("fully open before the script starts: " + open, open > 40);
		host.script = true;
		assertEquals("the popup does not close and reopen when a script starts", open, paintedRows(frame()));
	}

	@Test
	public void lowCpuModeShowsOnlyAStillCard()
	{
		host.lowCpu = true;
		offer(parsed("c1", "streak_milestone", "client", 1, "2026-12-04T20:59:59Z", "{'days': 30}"));
		frame();
		clock.addAndGet(600_000_000L);
		assertTrue(painted(frame()) > 500);
		assertEquals(List.of("streak_milestone:CARD"), host.started);
	}

	@Test
	public void celebrationsOffAcksWithoutDrawingButStillShowsAChestResult()
	{
		host.mode = "off";
		offer(parsed("c1", "daily_goal", "client", 3, "2026-12-04T20:59:59Z", "{'sparks': 45, 'goal': 40}"));
		frame();
		assertEquals(List.of("c1:DROP"), host.finished);
		queue.offer(List.of(Celebration.chestOpen(RewardsFixtures.chest("gold", "gold", false, "prisms", 25, "rare"))), 10, host.now());
		overlay.wake();
		frame();
		clock.addAndGet(500_000_000L);
		assertTrue(painted(frame()) > 500);
		assertEquals(List.of("chest_open:CARD"), host.started);
	}

	@Test
	public void afterThreeInARowTheRestBecomeOneNote()
	{
		for (int i = 0; i < 5; i++)
		{
			queue.offer(List.of(parsed("q" + i, "quest_complete", "client", 3, "2026-12-04T20:59:5" + i + "Z", "{'slot': 1, 'chestTier': 'wooden'}")), 10, host.now());
		}
		overlay.wake();
		for (int i = 0; i < 3; i++)
		{
			frame();
			clock.addAndGet(5_100_000_000L);
			frame();
		}
		frame();
		assertEquals(List.of("q3", "q4"), host.collapsed);
		assertEquals("note:TOAST", host.started.get(3));
	}

	@Test
	public void slowFramesCalmTheScene()
	{
		OsrsScene scene = new OsrsScene(parsed("c1", "daily_goal", "client", 3, "2026-12-04T20:59:59Z", "{'sparks': 45, 'goal': 40}"), host.state,
			OsrsScene.Mode.FULL, PixelArt.get(), new OsrsUi(GameAssets.NONE), null);
		scene.calm();
		assertTrue(scene.calmed());
	}

	@Test
	public void aBigMomentDrawsTheScrollCentredOnTheGameView()
	{
		offer(parsed("c1", "streak_milestone", "client", 1, "2026-12-04T20:59:59Z", "{'days': 30, 'flameTier': 'inferno'}"));
		frame();
		clock.addAndGet(2_000_000_000L);
		BufferedImage image = frame();
		int x = (W - OsrsScene.SCROLL_W) / 2;
		int y = (H - OsrsScene.SCROLL_H) / 2;
		assertTrue(overlay.scene().size == OsrsScene.Size.BIG);
		assertEquals("nothing is drawn left of the scroll", 0, image.getRGB(x - 2, H / 2) >>> 24);
		assertEquals("nothing is drawn above the scroll", 0, image.getRGB(W / 2, y - 2) >>> 24);
		assertEquals("the scroll paper is opaque", 255, image.getRGB(W / 2, H / 2) >>> 24);
	}
}
