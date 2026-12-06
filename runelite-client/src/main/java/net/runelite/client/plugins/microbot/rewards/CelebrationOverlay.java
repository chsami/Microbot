package net.runelite.client.plugins.microbot.rewards;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.time.Instant;
import java.util.List;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class CelebrationOverlay extends Overlay
{
	private static final Logger log = LoggerFactory.getLogger(CelebrationOverlay.class);
	static final long SLOW_FRAME_NANOS = 20_000_000L;
	static final int SLOW_FRAMES = 2;
	static final long MAX_NANOS = 8_200_000_000L;
	static final double LONGEST_MS = 7700;

	interface Host
	{
		boolean focused();

		boolean canvasShowing();

		boolean scriptRunning();

		boolean lowCpu();

		String mode();

		RewardsState state();

		Instant now();

		void started(Celebration celebration, CelebrationQueue.Show show);

		void finished(Celebration celebration, CelebrationQueue.Show show);

		void collapsed(List<Celebration> celebrations);

		void idle();
	}

	private final CelebrationQueue queue;
	private final Host host;
	private final Supplier<Rectangle> view;
	private final LongSupplier clock;
	private final Supplier<CasinoAtlas> atlas;
	private volatile boolean work;
	private boolean listening;
	private boolean used;
	private CasinoScene scene;
	private Celebration starting;
	private CelebrationQueue.Show startingShow;
	private CelebrationQueue.Show show;
	private long startedAt;
	private long pausedAt;
	private int slow;
	private String toastOverride;

	CelebrationOverlay(CelebrationQueue queue, Host host, Supplier<Rectangle> view, LongSupplier clock, Supplier<CasinoAtlas> atlas)
	{
		this.queue = queue;
		this.host = host;
		this.view = view;
		this.clock = clock;
		this.atlas = atlas;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
		setPriority(PRIORITY_HIGHEST);
		setMovable(false);
		setSnappable(false);
		setResettable(false);
		setDragTargetable(false);
	}

	void wake()
	{
		work = true;
	}

	boolean working()
	{
		return work;
	}

	boolean playing()
	{
		return scene != null;
	}

	synchronized void stop()
	{
		work = false;
		toastOverride = null;
		if (scene != null)
		{
			scene = null;
			show = null;
		}
	}

	synchronized void toast(String text)
	{
		toastOverride = text;
		work = true;
	}

	synchronized void release()
	{
		release(false);
	}

	synchronized void release(boolean pages)
	{
		if (!work && scene == null && used)
		{
			used = false;
			if (pages)
			{
				atlas.get().releaseAll();
			}
			else
			{
				atlas.get().release();
			}
		}
	}

	boolean holdsResources()
	{
		return used;
	}

	CasinoScene scene()
	{
		return scene;
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!work)
		{
			return null;
		}
		try
		{
			frame(graphics);
		}
		catch (RuntimeException e)
		{
			log.warn("A rewards celebration failed to draw; skipping it", e);
			recover();
		}
		return null;
	}

	private synchronized void recover()
	{
		if (scene != null)
		{
			end();
		}
		else if (starting != null)
		{
			Celebration failed = starting;
			CelebrationQueue.Show was = startingShow;
			starting = null;
			startingShow = null;
			host.finished(failed, was);
		}
	}

	private synchronized void frame(Graphics2D graphics)
	{
		long now = clock.getAsLong();
		if (scene == null && !begin(now))
		{
			return;
		}
		if (!host.focused() || !host.canvasShowing())
		{
			if (pausedAt == 0)
			{
				pausedAt = now;
			}
			work = false;
			return;
		}
		if (pausedAt != 0)
		{
			startedAt += now - pausedAt;
			pausedAt = 0;
		}
		if (show != CelebrationQueue.Show.TOAST && host.scriptRunning())
		{
			boolean open = scene.size == CasinoScene.Size.MINOR;
			scene = new CasinoScene(scene.c, host.state(), CasinoScene.Mode.TOAST, scene.override);
			show = CelebrationQueue.Show.TOAST;
			if (!open)
			{
				startedAt = now;
			}
		}
		long begun = System.nanoTime();
		double ms = elapsedMs(now);
		used = true;
		boolean going = now - startedAt < MAX_NANOS && scene.draw(graphics, view.get(), ms);
		long spent = System.nanoTime() - begun;
		if (spent > SLOW_FRAME_NANOS && !scene.calmed())
		{
			if (++slow >= SLOW_FRAMES)
			{
				scene.calm();
			}
		}
		else
		{
			slow = 0;
		}
		if (!going)
		{
			end();
		}
	}

	synchronized boolean press(int x, int y)
	{
		if (scene == null || show == CelebrationQueue.Show.TOAST || scene.size == CasinoScene.Size.MINOR || !scene.card.contains(x, y))
		{
			return false;
		}
		double ms = elapsedMs(pausedAt != 0 ? pausedAt : clock.getAsLong());
		if (scene.showingResult(ms))
		{
			end();
		}
		else
		{
			scene.jumpToEnd(ms);
		}
		return true;
	}

	private double elapsedMs(long now)
	{
		return (now - startedAt) / 1_000_000.0 * Math.max(1, scene.duration() / LONGEST_MS);
	}

	private boolean begin(long now)
	{
		if (toastOverride != null || !queue.isEmpty())
		{
			work = false;
			if (!ready())
			{
				return false;
			}
			work = true;
		}
		if (toastOverride != null && host.focused() && host.canvasShowing())
		{
			String text = toastOverride;
			toastOverride = null;
			Celebration note = new Celebration("note:" + now, "note", RewardsApi.SOURCE, 5, null, null, true);
			start(note, CelebrationQueue.Show.TOAST, now, text);
			return true;
		}
		Instant instant = host.now();
		List<Celebration> extra = queue.collapseIfTooMany(instant);
		if (!extra.isEmpty())
		{
			host.collapsed(extra);
			start(new Celebration("more:" + now, "note", RewardsApi.SOURCE, 5, null, null, true), CelebrationQueue.Show.TOAST, now, CelebrationText.more(extra.size()));
			return true;
		}
		while (true)
		{
			if (queue.isEmpty())
			{
				queue.idle();
				work = false;
				host.idle();
				return false;
			}
			Celebration next = peekDue(instant);
			if (next == null)
			{
				work = false;
				host.idle();
				return false;
			}
			CelebrationQueue.Show decided = CelebrationQueue.decide(next.kind, host.mode(), host.focused(), host.canvasShowing(), host.scriptRunning(), host.lowCpu(), false);
			if (decided == CelebrationQueue.Show.WAIT)
			{
				work = false;
				return false;
			}
			Celebration taken = queue.take(instant);
			if (taken == null)
			{
				continue;
			}
			next = taken;
			decided = CelebrationQueue.decide(next.kind, host.mode(), host.focused(), host.canvasShowing(), host.scriptRunning(), host.lowCpu(), false);
			if (decided == CelebrationQueue.Show.WAIT)
			{
				queue.putBack(next, instant);
				work = false;
				return false;
			}
			if (decided == CelebrationQueue.Show.DROP)
			{
				host.finished(next, decided);
				continue;
			}
			start(next, decided, now, null);
			return true;
		}
	}

	private Celebration peekDue(Instant instant)
	{
		return queue.peek(instant);
	}

	private boolean ready()
	{
		CasinoAtlas a = atlas.get();
		if (a.usable("core") && a.usable("bits"))
		{
			return true;
		}
		if (!listening)
		{
			listening = true;
			a.onLoaded(() ->
			{
				work = true;
			});
		}
		a.loadAsync("core");
		a.loadAsync("bits");
		return false;
	}

	private void start(Celebration celebration, CelebrationQueue.Show decided, long now, String text)
	{
		starting = celebration;
		startingShow = decided;
		CasinoScene.Mode mode = decided == CelebrationQueue.Show.FULL ? CasinoScene.Mode.FULL
			: decided == CelebrationQueue.Show.TOAST || "off".equals(host.mode()) ? CasinoScene.Mode.TOAST : CasinoScene.Mode.CALM;
		scene = new CasinoScene(celebration, host.state(), mode, text);
		show = decided;
		startedAt = now;
		pausedAt = 0;
		slow = 0;
		starting = null;
		startingShow = null;
		host.started(celebration, decided);
	}

	private void end()
	{
		Celebration done = scene.c;
		CelebrationQueue.Show was = show;
		scene = null;
		show = null;
		host.finished(done, was);
	}
}
