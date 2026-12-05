package net.runelite.client.plugins.microbot.rewards;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.time.Instant;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

public final class CelebrationOverlay extends Overlay
{
	static final long SLOW_FRAME_NANOS = 20_000_000L;
	static final int SLOW_FRAMES = 2;
	static final long MAX_NANOS = 4_500_000_000L;
	static final double LONGEST_MS = 4000;

	interface Host
	{
		boolean focused();

		boolean canvasShowing();

		boolean scriptRunning();

		boolean lowCpu();

		String mode();

		String theme();

		RewardsState state();

		Instant now();

		void started(Celebration celebration, CelebrationQueue.Show show);

		void finished(Celebration celebration, CelebrationQueue.Show show);

		void collapsed(List<Celebration> celebrations);

		void idle();
	}

	private final CelebrationQueue queue;
	private final Host host;
	private final IntSupplier width;
	private final IntSupplier height;
	private final LongSupplier clock;
	private final Supplier<RewardsArt> art;
	private volatile boolean work;
	private Particles particles;
	private CelebrationScene scene;
	private CelebrationQueue.Show show;
	private long startedAt;
	private long pausedAt;
	private int slow;
	private String toastOverride;

	CelebrationOverlay(CelebrationQueue queue, Host host, IntSupplier width, IntSupplier height, LongSupplier clock, Supplier<RewardsArt> art)
	{
		this.queue = queue;
		this.host = host;
		this.width = width;
		this.height = height;
		this.clock = clock;
		this.art = art;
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
		if (particles != null)
		{
			particles.clear();
		}
	}

	synchronized void toast(String text)
	{
		toastOverride = text;
		work = true;
	}

	synchronized void release()
	{
		if (!work && scene == null)
		{
			particles = null;
		}
	}

	boolean holdsResources()
	{
		return particles != null;
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		if (!work)
		{
			return null;
		}
		frame(graphics);
		return null;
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
			scene = new CelebrationScene(scene.c, host.state(), CelebrationScene.Mode.TOAST, art.get(), null, host.theme(), scene.override);
			show = CelebrationQueue.Show.TOAST;
			startedAt = now;
			if (particles != null)
			{
				particles.clear();
			}
		}
		long begun = System.nanoTime();
		double ms = (now - startedAt) / 1_000_000.0 * Math.max(1, scene.duration() / LONGEST_MS);
		boolean going = now - startedAt < MAX_NANOS && scene.draw(graphics, width.getAsInt(), height.getAsInt(), ms);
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

	synchronized boolean skip()
	{
		if (scene == null || show == CelebrationQueue.Show.TOAST)
		{
			return false;
		}
		if ((clock.getAsLong() - startedAt) / 1_000_000L < art.get().tokens.durationMs("skipAfter"))
		{
			return false;
		}
		end();
		return true;
	}

	private boolean begin(long now)
	{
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
			queue.take(instant);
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

	private void start(Celebration celebration, CelebrationQueue.Show decided, long now, String text)
	{
		if (particles == null && decided == CelebrationQueue.Show.FULL)
		{
			RewardsArt made = art.get();
			particles = new Particles(made.tokens);
			particles.emberGlow(made.glow(made.spark, 12));
		}
		CelebrationScene.Mode mode = decided == CelebrationQueue.Show.FULL ? CelebrationScene.Mode.FULL
			: decided == CelebrationQueue.Show.TOAST ? CelebrationScene.Mode.TOAST : CelebrationScene.Mode.CALM;
		scene = new CelebrationScene(celebration, host.state(), mode, art.get(), mode == CelebrationScene.Mode.FULL ? particles : null, host.theme(), text);
		show = decided;
		startedAt = now;
		pausedAt = 0;
		slow = 0;
		host.started(celebration, decided);
	}

	private void end()
	{
		Celebration done = scene.c;
		CelebrationQueue.Show was = show;
		scene = null;
		show = null;
		if (particles != null)
		{
			particles.clear();
		}
		host.finished(done, was);
	}
}
