package net.runelite.client.plugins.microbot.rewards;

import static net.runelite.client.plugins.microbot.rewards.RewardsFixtures.parsed;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.lang.management.ManagementFactory;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import javax.swing.JPanel;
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
	private final CelebrationOverlay overlay = new CelebrationOverlay(queue, host, () -> new Rectangle(0, 0, W, H), clock::get, CasinoAtlas::get);

	static
	{
		CasinoAtlas.get().preload("core");
		CasinoAtlas.get().preload("bits");
	}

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
		System.gc();
		for (int i = 0; i < 300_000; i++)
		{
			overlay.render(g);
		}
		com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
		long id = Thread.currentThread().getId();
		long allocated = Long.MAX_VALUE;
		for (int round = 0; round < 3; round++)
		{
			long before = threads.getThreadAllocatedBytes(id);
			for (int i = 0; i < 100_000; i++)
			{
				overlay.render(g);
			}
			allocated = Math.min(allocated, threads.getThreadAllocatedBytes(id) - before);
		}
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
		assertEquals("the card fades in from nothing", 0, painted(first));
		assertEquals(List.of("daily_goal:FULL"), host.started);
		clock.addAndGet(1_500_000_000L);
		BufferedImage image = frame();
		int top = (int) (H * CasinoScene.MINOR_TOP);
		assertTrue("the card sits at the top of the game view", (image.getRGB(W / 2, top + 6) >>> 24) == 255);
		assertEquals("nothing above the card", 0, image.getRGB(W / 2, top - 4) >>> 24);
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
		assertFalse("a note never takes a click", overlay.press(W / 2, 60));
		assertFalse("a note never takes a click", overlay.press(W / 2, H / 2));
	}

	@Test
	public void aMinorCardNeverTakesAClick()
	{
		offer(parsed("c1", "daily_goal", "client", 3, "2026-12-04T20:59:59Z", "{'sparks': 45, 'goal': 40}"));
		frame();
		clock.addAndGet(1_300_000_000L);
		frame();
		Rectangle card = overlay.scene().card;
		assertFalse(overlay.press((int) card.getCenterX(), (int) card.getCenterY()));
		assertTrue(overlay.playing());
		assertEquals(List.of(), host.finished);
	}

	@Test
	public void theFirstPressInsideTheCardShowsTheResultAndTheNextOneCloses()
	{
		offer(Celebration.chestOpen(RewardsFixtures.chest("wooden", "iron", true, "prisms", 25, "rare")));
		frame();
		clock.addAndGet(500_000_000L);
		frame();
		CasinoScene scene = overlay.scene();
		assertEquals(CasinoScene.Size.MID, scene.size);
		assertEquals(CelebrationText.casino("tapToFinish"), scene.hintShown);
		Rectangle card = scene.card;
		assertTrue("a press inside the card is taken", overlay.press((int) card.getCenterX(), (int) card.getCenterY()));
		assertTrue(scene.jumped());
		frame();
		assertEquals(CelebrationText.casino("tapToClose"), scene.hintShown);
		assertEquals("the result frame shows the stopped reel", CasinoScene.symbolOf("iron"), scene.reels[0]);
		clock.addAndGet(1_100_000_000L);
		frame();
		assertTrue("the result holds for at least 1200 ms", overlay.playing());
		assertEquals(List.of(), host.finished);
		assertTrue("the second press inside the card closes", overlay.press((int) card.getCenterX(), (int) card.getCenterY()));
		assertFalse(overlay.playing());
		assertEquals(1, host.finished.size());
	}

	@Test
	public void theResultFrameEndsByItselfAfterItsHold()
	{
		offer(Celebration.chestOpen(RewardsFixtures.chest("wooden", "wooden", false, "prisms", 10, "common")));
		frame();
		clock.addAndGet(200_000_000L);
		frame();
		Rectangle card = overlay.scene().card;
		assertTrue(overlay.press((int) card.getCenterX(), (int) card.getCenterY()));
		clock.addAndGet(1_150_000_000L);
		frame();
		assertTrue("still held at 1150 ms", overlay.playing());
		clock.addAndGet(2_500_000_000L);
		frame();
		assertFalse("ends after the hold", overlay.playing());
		assertEquals(1, host.finished.size());
	}

	@Test
	public void aPressOutsideTheCardNeitherSkipsNorIsTaken()
	{
		offer(Celebration.chestOpen(RewardsFixtures.chest("wooden", "iron", true, "prisms", 25, "rare")));
		frame();
		clock.addAndGet(1_500_000_000L);
		frame();
		Rectangle card = overlay.scene().card;
		assertTrue("the mid card leaves room around it: " + card, card.width < W && card.height < H);
		assertFalse(overlay.press(3, 3));
		assertFalse(overlay.press(W - 3, H - 3));
		assertFalse(overlay.scene().jumped());
		assertTrue(overlay.playing());
		assertEquals(List.of(), host.finished);
	}

	@Test
	public void theMouseListenerConsumesOnlyPressesInsideTheCard()
	{
		offer(Celebration.chestOpen(RewardsFixtures.chest("wooden", "iron", true, "prisms", 25, "rare")));
		frame();
		clock.addAndGet(300_000_000L);
		frame();
		RewardsPlugin.OverlayClicks clicks = new RewardsPlugin.OverlayClicks(() -> overlay);
		JPanel source = new JPanel();
		MouseEvent outside = clicks.mousePressed(mouse(source, MouseEvent.MOUSE_PRESSED, 3, 3));
		assertFalse("a press outside the card reaches the game", outside.isConsumed());
		assertFalse(clicks.mouseReleased(mouse(source, MouseEvent.MOUSE_RELEASED, 3, 3)).isConsumed());
		Rectangle card = overlay.scene().card;
		int x = (int) card.getCenterX();
		int y = (int) card.getCenterY();
		assertTrue("a press inside the card is consumed", clicks.mousePressed(mouse(source, MouseEvent.MOUSE_PRESSED, x, y)).isConsumed());
		assertTrue("its release is consumed too", clicks.mouseReleased(mouse(source, MouseEvent.MOUSE_RELEASED, x, y)).isConsumed());
		assertTrue(clicks.mouseClicked(mouse(source, MouseEvent.MOUSE_CLICKED, x, y)).isConsumed());
		assertTrue("the first press shows the result", overlay.playing());
		assertFalse("later presses outside the card are the game's again", clicks.mousePressed(mouse(source, MouseEvent.MOUSE_PRESSED, 3, 3)).isConsumed());
	}

	private static MouseEvent mouse(java.awt.Component source, int id, int x, int y)
	{
		return new MouseEvent(source, id, 0L, 0, x, y, 1, false, MouseEvent.BUTTON1);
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
		CasinoScene scene = new CasinoScene(parsed("c1", "daily_goal", "client", 3, "2026-12-04T20:59:59Z", "{'sparks': 45, 'goal': 40}"), host.state,
			CasinoScene.Mode.FULL, null);
		scene.calm();
		assertTrue(scene.calmed());
	}

	@Test
	public void aBigMomentCoversTheGameViewAndHasNoButton()
	{
		offer(Celebration.chestOpen(RewardsFixtures.chest("gold", "prismatic", true, "prisms", 400, "legendary")));
		frame();
		assertEquals(CasinoScene.Size.BIG, overlay.scene().size);
		clock.addAndGet(5_200_000_000L);
		BufferedImage image = frame();
		assertTrue("the backdrop dims the whole game view", (image.getRGB(4, 4) >>> 24) > 150);
		CasinoScene scene = overlay.scene();
		assertTrue("a hint line, not a button: " + scene.hintShown, scene.hintShown != null && scene.hintShown.startsWith("Click to"));
		Rectangle card = scene.card;
		assertTrue("the card sits inside the game view: " + card, new Rectangle(0, 0, W, H).contains(card));
		assertTrue("the stage leaves a strip above it: " + card, card.y > 4);
		assertFalse("outside the stage nothing is taken", overlay.press(W / 2, 2));
		assertTrue(overlay.press((int) card.getCenterX(), (int) card.getCenterY()));
	}

	@Test
	public void theReducedBigMomentIsOneStillFrame()
	{
		host.lowCpu = true;
		offer(Celebration.chestOpen(RewardsFixtures.chest("gold", "prismatic", true, "prisms", 400, "legendary")));
		frame();
		clock.addAndGet(400_000_000L);
		BufferedImage early = frame();
		clock.addAndGet(1_600_000_000L);
		BufferedImage late = frame();
		assertEquals(List.of("chest_open:CARD"), host.started);
		for (int y = 0; y < H; y++)
		{
			for (int x = 0; x < W; x++)
			{
				if (early.getRGB(x, y) != late.getRGB(x, y))
				{
					throw new AssertionError("reduced frames differ at " + x + "," + y);
				}
			}
		}
		assertTrue(painted(early) > 500);
	}
}
