package net.runelite.client.plugins.microbot.rewards;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class CelebrationQueue
{
	static final Duration OTHER_ORIGIN_DELAY = Duration.ofSeconds(30);
	static final int IN_A_ROW = 3;
	static final int REMEMBERED = 512;

	enum Show
	{
		FULL, REDUCED, CARD, TOAST, WAIT, DROP
	}

	static final class Entry
	{
		final Celebration celebration;
		final Instant notBefore;
		final long version;

		Entry(Celebration celebration, Instant notBefore, long version)
		{
			this.celebration = celebration;
			this.notBefore = notBefore;
			this.version = version;
		}
	}

	private final List<Entry> queued = new ArrayList<>();
	private final Set<String> done = new LinkedHashSet<>();
	private final Map<String, Long> takenVersions = new HashMap<>();
	private int inARow;

	synchronized void offer(Collection<Celebration> celebrations, long version, Instant now)
	{
		for (Celebration c : celebrations)
		{
			if (c == null || done.contains(c.id) || contains(c.id))
			{
				continue;
			}
			queued.add(new Entry(c, notBefore(c, now), version));
		}
	}

	static Instant notBefore(Celebration c, Instant now)
	{
		if (c.local || RewardsApi.SOURCE.equals(c.origin) || c.createdAt == null)
		{
			return now;
		}
		Instant ready = c.createdAt.plus(OTHER_ORIGIN_DELAY);
		return ready.isAfter(now) ? ready : now;
	}

	synchronized void reconcile(Collection<String> pendingIds, long version)
	{
		Set<String> still = new HashSet<>(pendingIds);
		queued.removeIf(e -> !e.celebration.local && e.version <= version && !still.contains(e.celebration.id));
	}

	synchronized boolean isEmpty()
	{
		return queued.isEmpty();
	}

	synchronized int size()
	{
		return queued.size();
	}

	synchronized Instant nextDue()
	{
		Instant first = null;
		for (Entry e : queued)
		{
			if (first == null || e.notBefore.isBefore(first))
			{
				first = e.notBefore;
			}
		}
		return first;
	}

	synchronized Celebration peek(Instant now)
	{
		Entry best = best(now);
		return best == null ? null : best.celebration;
	}

	private Entry best(Instant now)
	{
		Entry best = null;
		for (Entry e : queued)
		{
			if (e.notBefore.isAfter(now))
			{
				continue;
			}
			if (best == null || better(e, best))
			{
				best = e;
			}
		}
		return best;
	}

	synchronized Celebration take(Instant now)
	{
		Entry best = best(now);
		if (best == null)
		{
			return null;
		}
		queued.remove(best);
		remember(best.celebration.id);
		takenVersions.put(best.celebration.id, best.version);
		inARow++;
		return best.celebration;
	}

	synchronized void putBack(Celebration c, Instant now)
	{
		done.remove(c.id);
		Long version = takenVersions.remove(c.id);
		if (!contains(c.id))
		{
			queued.add(0, new Entry(c, now, version == null ? Long.MIN_VALUE : version));
		}
		inARow = Math.max(0, inARow - 1);
	}

	synchronized List<Celebration> collapseIfTooMany(Instant now)
	{
		if (inARow < IN_A_ROW || queued.isEmpty())
		{
			return java.util.Collections.emptyList();
		}
		List<Celebration> rest = new ArrayList<>();
		for (Entry e : new ArrayList<>(queued))
		{
			if (!e.notBefore.isAfter(now) && !e.celebration.local)
			{
				rest.add(e.celebration);
				queued.remove(e);
				remember(e.celebration.id);
			}
		}
		return rest;
	}

	synchronized void idle()
	{
		inARow = 0;
	}

	synchronized void clear()
	{
		queued.clear();
		takenVersions.clear();
		inARow = 0;
	}

	synchronized void forget(String id)
	{
		queued.removeIf(e -> e.celebration.id.equals(id));
		remember(id);
	}

	private void remember(String id)
	{
		done.add(id);
		if (done.size() > REMEMBERED)
		{
			String oldest = done.iterator().next();
			done.remove(oldest);
			takenVersions.remove(oldest);
		}
	}

	private boolean contains(String id)
	{
		for (Entry e : queued)
		{
			if (e.celebration.id.equals(id))
			{
				return true;
			}
		}
		return false;
	}

	private static boolean better(Entry a, Entry b)
	{
		if (a.celebration.priority != b.celebration.priority)
		{
			return a.celebration.priority < b.celebration.priority;
		}
		Instant ta = a.celebration.createdAt;
		Instant tb = b.celebration.createdAt;
		if (ta == null || tb == null)
		{
			return ta == null && tb != null;
		}
		return ta.isBefore(tb);
	}

	static boolean toastKind(String kind)
	{
		return "boost_started".equals(kind);
	}

	static Show decide(String kind, String mode, boolean focused, boolean canvasShowing, boolean scriptRunning, boolean lowCpu, boolean slowFrames)
	{
		if ("chest_ready".equals(kind))
		{
			return Show.DROP;
		}
		boolean chest = Celebration.CHEST_OPEN.equals(kind);
		if ("off".equals(mode))
		{
			return chest ? Show.CARD : Show.DROP;
		}
		if (!focused || !canvasShowing)
		{
			return Show.WAIT;
		}
		if (scriptRunning)
		{
			return Show.TOAST;
		}
		if (lowCpu || slowFrames)
		{
			return Show.CARD;
		}
		if ("reduced".equals(mode))
		{
			return Show.REDUCED;
		}
		if (toastKind(kind))
		{
			return Show.TOAST;
		}
		return Show.FULL;
	}

	static String strictest(String account, String local)
	{
		int a = rank(account);
		int l = rank(local);
		return a >= l ? name(a) : name(l);
	}

	private static int rank(String mode)
	{
		if ("off".equals(mode))
		{
			return 2;
		}
		if ("reduced".equals(mode))
		{
			return 1;
		}
		return 0;
	}

	private static String name(int rank)
	{
		return rank == 2 ? "off" : rank == 1 ? "reduced" : "full";
	}
}
