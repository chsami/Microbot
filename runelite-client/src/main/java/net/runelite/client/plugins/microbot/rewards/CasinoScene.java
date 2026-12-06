package net.runelite.client.plugins.microbot.rewards;

import static net.runelite.client.plugins.microbot.rewards.CasinoDraw.FADED;
import static net.runelite.client.plugins.microbot.rewards.CasinoDraw.GOLD;
import static net.runelite.client.plugins.microbot.rewards.CasinoDraw.MUTED;
import static net.runelite.client.plugins.microbot.rewards.CasinoDraw.RED;
import static net.runelite.client.plugins.microbot.rewards.CasinoDraw.RED_TEXT;
import static net.runelite.client.plugins.microbot.rewards.CasinoDraw.TAU;
import static net.runelite.client.plugins.microbot.rewards.CasinoDraw.WHITE;
import static net.runelite.client.plugins.microbot.rewards.CasinoDraw.clamp;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class CasinoScene
{
	enum Mode
	{
		FULL, CALM, TOAST
	}

	enum Size
	{
		BIG, MID, MINOR
	}

	static final int TOAST_MS = 3000;
	static final int CALM_MS = 2600;
	static final int MINOR_FALLBACK_MS = 3000;
	static final double STAGE_W = 600;
	static final double STAGE_H = 360;
	static final double MINOR_TOP = .07;
	static final double MINOR_MAX = 1.4;
	static final int PARTICLE_BUDGET = 150;
	static final String WELCOME = "prism_rain:welcome";
	static final String MONTH_RECAP = "month_recap";
	static final String CHALLENGE = "prism_rain:challenge";
	static final String FRIEND_QUEST = "friend_quest";
	static final String[] TIERS = {"wooden", "iron", "gold", "prismatic"};
	static final String BLANK = "blank";
	static final int STRIP_PERIOD = 3;
	static final double HOLD_MS = 1200;
	static final double TEXT_MIN = 10;
	static final double MID_H = 266;
	static final double CHEST_MINOR_H = 112;
	static final int STAMP_AFTER_MS = 300;
	static final String[] COLOURWAYS = {"bit_mint", "bit_ember", "bit_midnight", "bit_gilded"};
	static final String[] LEAGUES = {"bronze", "iron", "steel", "mithril", "adamant", "rune", "dragon"};
	static final String[] METALS = {"bronze", "iron", "steel", "mithril", "adamant", "rune", "dragon", "prismatic"};
	private static final double[] PROFILE = profile();

	final Celebration c;
	final Mode mode;
	final String override;
	final Size size;
	final String kindKey;
	private final RewardsState state;
	private final RewardsTokens tokens;
	private final Map<String, Ease> curves = new HashMap<>();
	private final List<double[]> rows = new ArrayList<>();
	private final List<String> rowTracks = new ArrayList<>();
	private final List<String> rowEases = new ArrayList<>();
	private final long duration;
	private boolean calmed;
	private int budget;
	private double jumpedAt = -1;
	private double heldUntil;
	final Rectangle card = new Rectangle();
	final String[] reels = new String[3];
	String hintShown;
	String challengeLine;
	int titleLines;
	int pipsLit = -1;
	String oddsShown;
	boolean stampShown;
	final Rectangle bitBox = new Rectangle();
	double lastScale;

	CasinoScene(Celebration c, RewardsState state, Mode mode, String override)
	{
		this.c = c;
		this.state = state;
		this.mode = mode;
		this.override = override;
		this.tokens = RewardsTokens.get();
		this.kindKey = kindKey(c);
		this.size = override != null || mode == Mode.TOAST ? Size.MINOR : size(c);
		loadTimeline();
		this.duration = computeDuration();
	}

	static String kindKey(Celebration c)
	{
		switch (c.kind)
		{
			case Celebration.CHEST_OPEN:
				return c.kind + ":" + rarityOf(c);
			case "league_result":
				return c.kind + ":" + c.text("result");
			case "prism_rain":
				return c.text("reason") == null ? c.kind : c.kind + ":" + c.text("reason");
			default:
				return c.kind;
		}
	}

	static String rarityOf(Celebration c)
	{
		JsonObject reward = RewardsState.object(c.data, "reward");
		String rarity = reward == null ? null : RewardsState.text(reward, "rarity");
		return rarity == null ? "common" : rarity;
	}

	static Size size(Celebration c)
	{
		String key = kindKey(c);
		if (MONTH_RECAP.equals(c.kind) || WELCOME.equals(key) || "streak_milestone".equals(c.kind) || "monthly_badge".equals(c.kind)
			|| "chest_open:epic".equals(key) || "chest_open:legendary".equals(key) || "league_result:promoted".equals(key) || "league_result:champion".equals(key))
		{
			return Size.BIG;
		}
		if ("prism_rain".equals(c.kind) && !CHALLENGE.equals(key))
		{
			return Size.MINOR;
		}
		switch (c.kind)
		{
			case Celebration.CHEST_OPEN:
			case "league_result":
			case "streak_lost":
			case "prism_rain":
			case "streak_repaired":
			case "achievement_tier":
				return Size.MID;
			default:
				return Size.MINOR;
		}
	}

	private String momentKey()
	{
		if (override != null)
		{
			return "unknown";
		}
		if (size == Size.MINOR)
		{
			JsonElement own = tokens.at("casino", "moments", c.kind);
			return own != null ? c.kind : "unknown";
		}
		if (Celebration.CHEST_OPEN.equals(c.kind) && size == Size.MID)
		{
			return "chest_open:mid";
		}
		if ("chest_open:epic".equals(kindKey) || "league_result:champion".equals(kindKey))
		{
			return "chest_open:epic".equals(kindKey) ? "chest_open:legendary" : "league_result:promoted";
		}
		return tokens.at("casino", "moments", kindKey) != null ? kindKey : c.kind;
	}

	private void loadTimeline()
	{
		JsonElement line = tokens.at("casino", "moments", momentKey(), "timeline");
		if (line == null || !line.isJsonArray())
		{
			return;
		}
		boolean epic = "chest_open:epic".equals(kindKey);
		int[] stops = stops();
		for (JsonElement e : line.getAsJsonArray())
		{
			JsonArray r = e.getAsJsonArray();
			String track = r.get(2).getAsString();
			double start = r.get(0).getAsDouble();
			double end = r.get(1).getAsDouble();
			if (epic && track.startsWith("reel") && !track.contains("."))
			{
				end = stops[Math.min(stops.length - 1, track.charAt(4) - '0')];
			}
			else if (epic && track.startsWith("stone"))
			{
				int i = Math.min(stops.length - 1, track.charAt(5) - '0');
				start = stops[i] + 50;
				end = start + 200;
			}
			else if (epic && start >= 6000)
			{
				start -= 800;
				end -= 800;
			}
			else if (epic && start >= 2750)
			{
				start -= 400;
				end = "settle".equals(track) ? end - 800 : "toCounter".equals(track) ? end - 500 : end - 400;
			}
			rows.add(new double[]{start, end, number(r.get(3)), number(r.get(4))});
			rowTracks.add(track);
			rowEases.add(r.get(5).getAsString());
		}
	}

	private static double number(JsonElement e)
	{
		return e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber() ? e.getAsDouble() : Double.NaN;
	}

	int[] stops()
	{
		JsonElement s = tokens.at("casino", "reel", "stops", size == Size.MID ? "mid" : kindKey);
		if (s == null || !s.isJsonArray())
		{
			return size == Size.MID ? new int[]{1100} : new int[]{1900, 2300, 2700};
		}
		JsonArray a = s.getAsJsonArray();
		int[] out = new int[a.size()];
		for (int i = 0; i < out.length; i++)
		{
			out[i] = a.get(i).getAsInt();
		}
		return out;
	}

	long duration()
	{
		return duration;
	}

	private long computeDuration()
	{
		if (override != null || mode == Mode.TOAST)
		{
			return TOAST_MS;
		}
		if (mode == Mode.CALM)
		{
			return size == Size.BIG ? (long) tokens.num(CALM_MS, "bigMoment", "reducedMs") : CALM_MS;
		}
		double own = tokens.num(Double.NaN, "casino", "moments", kindKey, "durationMs");
		if (Double.isNaN(own))
		{
			own = tokens.num(Double.NaN, "casino", "moments", momentKey(), "durationMs");
		}
		return Double.isNaN(own) ? MINOR_FALLBACK_MS : (long) own;
	}

	void calm()
	{
		calmed = true;
	}

	boolean calmed()
	{
		return calmed;
	}

	boolean still()
	{
		return mode != Mode.FULL || jumpedAt >= 0;
	}

	boolean showingResult(double ms)
	{
		if (size == Size.MID && !Celebration.CHEST_OPEN.equals(c.kind) && !"achievement_tier".equals(c.kind))
		{
			return still() || ms >= Math.min(resultTime(), 600);
		}
		return still() || ms >= resultTime();
	}

	double resultTime()
	{
		return end("pill.scale", end("amount.count", settleAt()));
	}

	void jumpToEnd(double ms)
	{
		if (jumpedAt >= 0 || size == Size.MINOR)
		{
			return;
		}
		jumpedAt = ms;
		heldUntil = ms + Math.max(HOLD_MS, duration - Math.max(ms, settleAt()));
	}

	boolean jumped()
	{
		return jumpedAt >= 0;
	}

	private double limit()
	{
		return jumpedAt >= 0 ? heldUntil : duration;
	}

	private double px(double size)
	{
		double k = lastScale > 0 ? lastScale : 1;
		return Math.max(size, TEXT_MIN / k);
	}

	private double ease(String name, double u)
	{
		u = clamp(u, 0, 1);
		switch (name)
		{
			case "pop":
				return eback(u, 2.2);
			case "outBack":
				return eback(u, 1.70158);
			case "reel":
				return reelProfile(u);
			case "spring":
				return 1 - Math.exp(-6 * u) * Math.cos(TAU * 2.2 * u * .45);
			default:
				try
				{
					return Ease.ease(tokens, curves, name, u);
				}
				catch (RuntimeException e)
				{
					return u;
				}
		}
	}

	static double eback(double x, double k)
	{
		double c3 = k + 1;
		return 1 + c3 * Math.pow(x - 1, 3) + k * Math.pow(x - 1, 2);
	}

	double val(String track, double ms, double fallback)
	{
		int found = -1;
		int first = -1;
		for (int i = 0; i < rows.size(); i++)
		{
			if (!rowTracks.get(i).equals(track))
			{
				continue;
			}
			if (first < 0)
			{
				first = i;
			}
			if (ms >= rows.get(i)[0])
			{
				found = i;
			}
		}
		if (first < 0)
		{
			return fallback;
		}
		if (found < 0)
		{
			double from = rows.get(first)[2];
			return Double.isNaN(from) ? fallback : from;
		}
		double[] r = rows.get(found);
		if (Double.isNaN(r[2]) || Double.isNaN(r[3]))
		{
			return ms >= r[1] ? 1 : 0;
		}
		double u = r[1] <= r[0] ? 1 : (ms - r[0]) / (r[1] - r[0]);
		return r[2] + (r[3] - r[2]) * ease(rowEases.get(found), u);
	}

	double at(String track, double fallback)
	{
		for (int i = 0; i < rows.size(); i++)
		{
			if (rowTracks.get(i).equals(track))
			{
				return rows.get(i)[0];
			}
		}
		return fallback;
	}

	double end(String track, double fallback)
	{
		double out = fallback;
		for (int i = 0; i < rows.size(); i++)
		{
			if (rowTracks.get(i).equals(track))
			{
				out = rows.get(i)[1];
			}
		}
		return out;
	}

	double settleAt()
	{
		return at("settle", duration * .6);
	}

	private double frameMs(double ms)
	{
		return still() ? Math.max(settleAt(), end("cta.alpha", 0)) + 1 : ms;
	}

	boolean draw(Graphics2D graphics, Rectangle view, double ms)
	{
		if (ms >= limit())
		{
			return false;
		}
		Graphics2D g = (Graphics2D) graphics.create();
		CasinoDraw.quality(g);
		card.setBounds(0, 0, 0, 0);
		hintShown = null;
		oddsShown = null;
		stampShown = false;
		reels[0] = null;
		reels[1] = null;
		reels[2] = null;
		bitBox.setBounds(0, 0, 0, 0);
		budget = PARTICLE_BUDGET;
		try
		{
			double t = frameMs(ms);
			double exit = exitAlpha(ms);
			Composite was = CasinoDraw.fade(g, exit);
			if (size == Size.MINOR)
			{
				minor(g, view, t, ms);
			}
			else
			{
				stage(g, view, t);
			}
			g.setComposite(was);
		}
		finally
		{
			g.dispose();
		}
		return true;
	}

	private double exitAlpha(double ms)
	{
		if (still())
		{
			double in = jumpedAt >= 0 ? 1 : clamp(ms / 200, 0, 1);
			double out = clamp((limit() - ms) / 250, 0, 1);
			return Math.min(in, out);
		}
		if (size == Size.MINOR)
		{
			return Math.min(clamp(ms / 150, 0, 1), clamp((duration - ms) / 250, 0, 1));
		}
		double exit = val("exit.alpha", ms, 1);
		return Math.min(exit, clamp((duration - ms) / 300, 0, 1));
	}

	private void stage(Graphics2D g, Rectangle view, double t)
	{
		boolean mid = size == Size.MID;
		double back = still() ? (mid ? .5 : 1) : val("backdrop.alpha", t, mid ? .5 : 1);
		CasinoDraw.backdrop(g, view.x, view.y, view.width, view.height, (mid ? .5 : .82) * Math.min(1, back / (mid ? .5 : 1)));
		if (!still() && !calmed && !mid)
		{
			CasinoDraw.embers(g, t / 1000, Math.min(30, take(30)), 5, view.x, view.y + view.height * .2, view.width, view.height * .8, 1);
		}
		double s = clamp(Math.min(view.width / STAGE_W, view.height / STAGE_H), .5, 2.4);
		lastScale = s;
		double ox = view.x + (view.width - STAGE_W * s) / 2;
		double oy = view.y + (view.height - STAGE_H * s) / 2;
		AffineTransform at = g.getTransform();
		g.translate(ox, oy);
		g.scale(s, s);
		if (mid)
		{
			midMoment(g, t);
		}
		else
		{
			card.setBounds(0, 0, (int) STAGE_W, (int) STAGE_H);
			bigMoment(g, t);
			hint(g, t, slot("cta", "y", 318) + slot("cta", "h", 28) / 2);
		}
		g.setTransform(at);
		if (!mid)
		{
			prismPill(g, view, t);
		}
		map(card, ox, oy, s);
		map(bitBox, ox, oy, s);
	}

	long rewardPrisms()
	{
		if (Celebration.CHEST_OPEN.equals(c.kind))
		{
			JsonObject reward = RewardsState.object(c.data, "reward");
			if (reward == null)
			{
				return 0;
			}
			long bonus = RewardsState.number(reward, "bonusPrisms", 0);
			return ("prisms".equals(RewardsState.text(reward, "kind")) ? RewardsState.number(reward, "amount", 0) : 0) + bonus;
		}
		if ("prism_rain".equals(c.kind) || "league_result".equals(c.kind) || "achievement_tier".equals(c.kind))
		{
			return c.number("prism_rain".equals(c.kind) ? "amount" : "prisms", 0);
		}
		return 0;
	}

	private void prismPill(Graphics2D g, Rectangle view, double t)
	{
		if (state == null)
		{
			return;
		}
		long gain = rewardPrisms();
		double from = at("toCounter", at("number.count", settleAt()));
		double to = end("toCounter", end("number.count", from + 600));
		double u = still() ? 1 : clamp((t - from) / Math.max(1, to - from), 0, 1);
		long shown = Math.max(0, state.prisms - Math.round(gain * (1 - u)));
		double w = 150;
		double h = 30;
		double x = view.x + (view.width - w) / 2.0;
		double y = view.y + 10;
		g.setColor(new Color(14, 12, 11, 225));
		g.fill(CasinoDraw.rr(x, y, w, h, h / 2));
		g.setStroke(new java.awt.BasicStroke(1.5f));
		g.setColor(CasinoDraw.alpha(GOLD, .8));
		g.draw(CasinoDraw.rr(x + .75, y + .75, w - 1.5, h - 1.5, h / 2));
		double bump = u > 0 && u < 1 ? 1 + .06 * Math.sin(t / 40) : 1;
		CasinoDraw.atlas().draw(g, "prism.s", x + 24, y + h / 2, 1.1 * bump);
		CasinoDraw.text(g, RewardsChipOverlay.prisms(shown), x + 36 + (w - 36 - 12) / 2, y + h / 2 + .5, CasinoDraw.Text.of(13, 800, WHITE));
	}

	private static void map(Rectangle r, double ox, double oy, double s)
	{
		if (r.width > 0)
		{
			r.setBounds((int) Math.floor(ox + r.x * s), (int) Math.floor(oy + r.y * s), (int) Math.ceil(r.width * s), (int) Math.ceil(r.height * s));
		}
	}

	private int take(int n)
	{
		int got = Math.max(0, Math.min(n, budget));
		budget -= got;
		return got;
	}

	private boolean lively()
	{
		return !still() && !calmed;
	}

	private void burst(Graphics2D g, double t, double t0, double cx, double cy, int n, long seed, CasinoDraw.Burst o)
	{
		if (!lively() || t < t0)
		{
			return;
		}
		int got = take(n);
		if (got > 0)
		{
			CasinoDraw.particles(g, t / 1000, t0 / 1000, cx, cy, got, seed, o);
		}
	}

	private CasinoDraw.Burst shower()
	{
		CasinoDraw.Burst b = new CasinoDraw.Burst();
		String theme = state == null ? null : state.theme;
		if (theme != null && theme.contains("frost"))
		{
			b.coin = 0;
			b.shard = .5;
		}
		else if (theme != null && theme.contains("gilded"))
		{
			b.coin = .7;
			b.shard = .2;
		}
		else if (theme != null && theme.contains("neon"))
		{
			b.coin = 0;
			b.shard = .7;
		}
		return b;
	}

	private Color burstColour(Color fallback)
	{
		String theme = state == null ? null : state.theme;
		if (theme == null)
		{
			return fallback;
		}
		String key = theme.replace("theme_", "");
		String hex = tokens.str("casino", "themes", key, "sunburst");
		try
		{
			return hex == null ? fallback : RewardsTokens.parse(hex);
		}
		catch (IllegalArgumentException e)
		{
			return fallback;
		}
	}

	private double slot(String name, String field, double fallback)
	{
		return tokens.num(fallback, "casino", "slots", "landscape", name, field);
	}

	private void ribbonIn(Graphics2D g, String key, double t, double w)
	{
		double k = still() ? 1 : val("ribbon.scale", t, 1);
		if (k > 0.01)
		{
			CasinoDraw.ribbon(g, key, slot("ribbon", "cx", 300), slot("ribbon", "cy", 46), w, k, Math.min(1, k * 2));
		}
	}

	private void titles(Graphics2D g, double t, String title, String sub)
	{
		double a = still() ? 1 : val("title.alpha", t, 1);
		double cx = slot("title", "cx", 300);
		if (title != null)
		{
			CasinoDraw.Text tt = CasinoDraw.Text.serif(slot("title", "font", 18), WHITE).shadow().ls(.5).alpha(a);
			CasinoDraw.text(g, CasinoDraw.fit(title, 400, tt), cx, slot("title", "baseline", 288) - 6, tt);
		}
		if (sub != null && !sub.isEmpty())
		{
			CasinoDraw.Text st = CasinoDraw.Text.of(px(slot("subtitle", "font", 12)), 600, FADED).alpha(a);
			CasinoDraw.text(g, CasinoDraw.fit(sub, 400, st), slot("subtitle", "cx", 300), slot("subtitle", "baseline", 307) - 4, st);
		}
	}

	String hintText(double t)
	{
		return showingResult(t) ? CelebrationText.casino("tapToClose") : CelebrationText.casino("tapToFinish");
	}

	private void hint(Graphics2D g, double t, double y)
	{
		double a = still() ? 1 : clamp((t - 300) / 300, 0, 1);
		if (a <= 0.01)
		{
			return;
		}
		String text = hintText(t);
		hintShown = text;
		CasinoDraw.Text ht = CasinoDraw.Text.of(px(11), 700, new Color(0xFFE9A3)).alpha(a);
		double w = CasinoDraw.measure(text, ht);
		CasinoDraw.atlas().draw(g, "arrow.right", 300 - w / 2 - 10, y, .5, a);
		CasinoDraw.text(g, text, 300 + 6, y, ht);
	}

	private void freeLine(Graphics2D g, double y, double maxW, double a)
	{
		if (a <= 0.01)
		{
			return;
		}
		oddsLines(g, 300, y, maxW, a);
	}

	private void oddsLines(Graphics2D g, double cx, double y, double maxW, double a)
	{
		String text = CelebrationText.oddsHint();
		oddsShown = text;
		CasinoDraw.Text ft = CasinoDraw.Text.of(px(11), 600, FADED).alpha(a);
		if (CasinoDraw.measure(text, ft) > maxW)
		{
			ft = CasinoDraw.Text.of(px(TEXT_MIN), 600, FADED).alpha(a);
		}
		if (CasinoDraw.measure(text, ft) <= maxW)
		{
			CasinoDraw.text(g, text, cx, y, ft);
			return;
		}
		String first = CelebrationText.casino("oddsLink") + " in the Rewards panel";
		CasinoDraw.text(g, CasinoDraw.fit(first, maxW, ft), cx, y - 6, ft);
		CasinoDraw.text(g, CasinoDraw.fit(CelebrationText.freeLine(), maxW, ft), cx, y + 6, ft);
	}

	String bitKey(String pose)
	{
		String way = state == null ? null : state.bitColorKey;
		String colour = "classic";
		if (way != null)
		{
			for (String known : COLOURWAYS)
			{
				if (known.equals(way))
				{
					colour = known;
				}
			}
		}
		return "bit." + colour + "." + pose;
	}

	private void bit(Graphics2D g, double t, String pose, String later, double laterAt, double cx, double feetY, double h)
	{
		double appear = at("bit.scale", 0);
		double k = still() ? 1 : val("bit.scale", t, 1);
		if (k <= 0.01)
		{
			return;
		}
		String shown = later != null && (still() || t >= laterAt) ? later : pose;
		double dy = 0;
		double sx = 1;
		double sy = 1;
		if (!still())
		{
			double hopAt = appear + 500;
			double since = t - hopAt;
			if (since >= 0 && since < 420)
			{
				double u = since / 420;
				dy = -16 * Math.sin(Math.PI * u);
				if (u > .85)
				{
					sx = 1.08;
					sy = .86;
				}
			}
			else if (since >= 420)
			{
				dy = -2.5 * Math.abs(Math.sin(Math.PI * (since - 420) / 900));
			}
		}
		CasinoDraw.bit(g, bitKey(shown), cx, feetY, h, Math.min(1, k * 1.5), dy, sx * k, sy * k, 0);
		bitBox.setBounds((int) (cx - h * .4), (int) (feetY - h), (int) (h * .8), (int) h);
	}

	private void bigBit(Graphics2D g, double t, String pose, String later, double laterAt)
	{
		bit(g, t, pose, later, laterAt, slot("bit", "cx", 524), slot("bit", "feetY", 318), slot("bit", "h", 84));
	}

	private void bigMoment(Graphics2D g, double t)
	{
		if (Celebration.CHEST_OPEN.equals(c.kind))
		{
			bigChest(g, t);
		}
		else if ("streak_milestone".equals(c.kind))
		{
			milestone(g, t);
		}
		else if ("league_result".equals(c.kind))
		{
			promoted(g, t);
		}
		else if ("monthly_badge".equals(c.kind))
		{
			monthly(g, t);
		}
		else if (MONTH_RECAP.equals(c.kind))
		{
			recap(g, t);
		}
		else
		{
			welcome(g, t);
		}
	}

	String flameTier()
	{
		String tier = c.text("flameTier");
		if (tier == null && state != null)
		{
			tier = state.flameTier;
		}
		return tier == null || !CasinoDraw.atlas().has("flame." + tier) ? "blaze" : tier;
	}

	static String flameTierOf(int streak)
	{
		if (streak <= 0)
		{
			return "out";
		}
		if (streak < 7)
		{
			return "ember";
		}
		if (streak < 30)
		{
			return "blaze";
		}
		if (streak < 100)
		{
			return "inferno";
		}
		return streak < 365 ? "azure" : "prismatic";
	}

	private void milestone(Graphics2D g, double t)
	{
		long days = c.number("days", 0);
		double burstA = still() ? .35 : val("sunburst.alpha", t, 1);
		if (still() || !calmed)
		{
			CasinoDraw.sunburst(g, 300, 130, 230, still() ? 0 : t / 1000 * .1, burstA, 16, burstColour(new Color(0xFF9A3A)));
		}
		double hs = still() ? 1 : val("hero.scale", t, 1);
		double hdy = still() ? 0 : val("hero.dy", t, 0);
		double pulse = still() ? 1 : val("hero.pulse", t, 1);
		if (hs > .01)
		{
			CasinoDraw.atlas().draw(g, "glow.ember", 300, 140 + hdy, 3.6 * hs, .4, 0, 1, 1, true);
			CasinoDraw.atlas().draw(g, "flame." + flameTier(), 300, 124 + hdy, 104 / 96.0 * hs * pulse);
		}
		double fa = still() ? 1 : val("flaps.alpha", t, 1);
		long shown = still() ? days : t < at("flaps.count", 850) ? 0 : Math.round(days * ease("outExpo", (t - at("flaps.count", 850)) / Math.max(1, end("flaps.count", 1750) - at("flaps.count", 850))));
		if (fa > .01)
		{
			CasinoDraw.flaps(g, 300, 212, String.valueOf(shown), shown >= 100 ? 26 : 30, fa);
		}
		CasinoDraw.ribbon(g, "word.DAY_STREAK", 300, 254, 150, 1, still() ? 1 : val("word.alpha", t, 1));
		String chestTier = milestoneChestTier();
		double drop = still() ? 0 : val("side.dropY", t, 0);
		if (chestTier != null && (still() || t >= at("side.dropY", 2050)))
		{
			CasinoDraw.atlas().draw(g, "glow.gold", 112, 214 + drop, 1.6, .35, 0, 1, 1, true);
			CasinoDraw.atlas().draw(g, "chest." + chestTier + ".closed", 112, 214 + drop, 1.0);
			CasinoDraw.goldText(g, CelebrationText.casino("chestTitle", "Tier", CelebrationText.pretty(chestTier)), 112, 268 + drop, 12, true, 0);
		}
		ribbonIn(g, "ribbon.MILESTONE", t, slot("ribbon", "w", 280));
		titles(g, t, CelebrationText.casino("milestoneTitle", "n", String.valueOf(days)), milestoneReward(chestTier));
		burst(g, t, at("emberBurst", 1750), 300, 140, 60, 9, shower());
		bigBit(g, t, "wow", "cheer", end("hero.pulse", 2050));
	}

	String milestoneChestTier()
	{
		String id = c.text("chestId");
		if (id == null)
		{
			return null;
		}
		if (state != null)
		{
			for (RewardsState.Chest chest : state.chests)
			{
				if (id.equals(chest.id))
				{
					return validTier(chest.tier);
				}
			}
		}
		String tier = CelebrationText.milestoneChest((int) c.number("days", 0));
		return tier == null ? null : validTier(tier);
	}

	private String milestoneReward(String chestTier)
	{
		String line = CelebrationText.milestoneShort((int) c.number("days", 0));
		if (line != null)
		{
			return line;
		}
		long freezes = c.number("freezes", 0);
		String chest = chestTier == null ? null : CelebrationText.casino("chestTitle", "Tier", CelebrationText.pretty(chestTier));
		String freeze = freezes <= 0 ? null : CelebrationText.plural("freezeCount", freezes);
		if (chest != null && freeze != null)
		{
			return chest + " + " + freeze;
		}
		return chest != null ? chest : freeze;
	}

	static String validTier(String tier)
	{
		for (String known : TIERS)
		{
			if (known.equals(tier))
			{
				return known;
			}
		}
		return "wooden";
	}

	String finalTier()
	{
		String tier = c.text("finalTier");
		return validTier(tier == null ? c.text("tier") : tier);
	}

	String fromTier()
	{
		return validTier(c.text("tier") == null ? finalTier() : c.text("tier"));
	}

	static String symbolOf(String tier)
	{
		switch (validTier(tier))
		{
			case "iron":
				return "spark";
			case "gold":
				return "crown";
			case "prismatic":
				return "prism";
			default:
				return "coin";
		}
	}

	private static double[] profile()
	{
		int n = 400;
		double[] out = new double[n + 1];
		double sum = 0;
		for (int i = 1; i <= n; i++)
		{
			double u = (i - .5) / n;
			double v = u < .12 ? u / .12 : u < .45 ? 1 : Math.pow((1 - u) / .55, 1.6);
			sum += v;
			out[i] = sum;
		}
		for (int i = 1; i <= n; i++)
		{
			out[i] /= sum;
		}
		return out;
	}

	static double reelProfile(double u)
	{
		u = clamp(u, 0, 1);
		double f = u * (PROFILE.length - 1);
		int i = (int) Math.floor(f);
		if (i >= PROFILE.length - 1)
		{
			return 1;
		}
		return PROFILE[i] + (PROFILE[i + 1] - PROFILE[i]) * (f - i);
	}

	static String stripSymbol(int index, String target)
	{
		return Math.floorMod(index, STRIP_PERIOD) == 0 ? target : BLANK;
	}

	double[] reel(int i, double t)
	{
		String key = "reel" + i;
		double t0 = at(key, 600 + i * 60);
		double t1 = end(key, stops()[Math.min(i, stops().length - 1)]);
		int start = (i + 1) % STRIP_PERIOD;
		int laps = reelCount() == 1 ? 8 : 8 + 4 * i;
		double travel = laps * STRIP_PERIOD + Math.floorMod(STRIP_PERIOD - start, STRIP_PERIOD);
		if (still() || t >= t1)
		{
			double d = (t - t1) / 1000;
			double wob = still() || d < 0 ? 0 : .12 * Math.sin(20 * d) * Math.exp(-8 * d);
			return new double[]{start + travel + wob, 0};
		}
		if (t < t0)
		{
			return new double[]{start, 0};
		}
		double u = (t - t0) / (t1 - t0);
		double pos = start + travel * reelProfile(u);
		double v = u < .12 ? u / .12 : u < .45 ? 1 : Math.pow((1 - u) / .55, 1.6);
		double area = .12 / 2 + .33 + .55 / 2.6;
		double speed = travel * v / area / ((t1 - t0) / 1000);
		return new double[]{pos, speed};
	}

	boolean upgradedChest()
	{
		return CelebrationText.upgraded(c.data);
	}

	boolean welcomeChest()
	{
		return CelebrationText.welcome(c.data);
	}

	private void upgradeStamp(Graphics2D g, double cx, double cy, double t, double at, double size)
	{
		if (!upgradedChest())
		{
			return;
		}
		double k = still() ? 1 : t < at ? 0 : eback(clamp((t - at) / 200, 0, 1), 1.70158);
		if (k <= .01)
		{
			return;
		}
		stampShown = true;
		String text = CelebrationText.casino("upgrade", "from", CelebrationText.pretty(fromTier()).toUpperCase(Locale.ROOT), "to", CelebrationText.pretty(finalTier()).toUpperCase(Locale.ROOT));
		if (!CasinoFonts.base(CasinoFonts.BLACK).canDisplay('\u2192'))
		{
			text = text.replace(" \u2192 ", " TO ");
		}
		CasinoDraw.Text st = CasinoDraw.Text.of(px(size), 900, GOLD).alpha(Math.min(1, k));
		st.gold = true;
		double w = CasinoDraw.measure(text, st) + 22;
		double h = st.size + 12;
		AffineTransform base = g.getTransform();
		g.translate(cx, cy);
		double sc = 1.4 - .4 * Math.min(1, k);
		g.scale(sc, sc);
		g.rotate(Math.toRadians(-4));
		Composite was = CasinoDraw.fade(g, Math.min(1, k));
		g.setColor(new Color(20, 16, 14, 235));
		g.fill(CasinoDraw.rr(-w / 2, -h / 2, w, h, 4));
		g.setPaint(CasinoDraw.goldV(-h / 2, h / 2));
		g.setStroke(new java.awt.BasicStroke(1.6f));
		g.draw(CasinoDraw.rr(-w / 2, -h / 2, w, h, 4));
		g.setComposite(was);
		CasinoDraw.text(g, text, 0, 1, st);
		g.setTransform(base);
	}

	private int reelCount()
	{
		return size == Size.MID ? 1 : 3;
	}

	private void reelMachine(Graphics2D g, double cx, double cy, double t, boolean title, String bulbMode)
	{
		int n = reelCount();
		double w = n == 1 ? 120 : 330;
		double h = 124;
		double x = cx - w / 2;
		double y = cy - h / 2;
		CasinoDraw.machine(g, x, y, w, h, still() ? 0 : 16, false);
		CasinoDraw.bulbsAround(g, x + 7, y + 7, w - 14, h - 14, 26, t / 1000, still() ? "all" : bulbMode, .85, .6);
		double sw = 82;
		double gap = 12;
		double tw = n * sw + (n - 1) * gap;
		for (int i = 0; i < n; i++)
		{
			double scx = cx - tw / 2 + sw / 2 + i * (sw + gap);
			String key = "stone." + ((i + (n == 1 ? 1 : 0)) % 3);
			CasinoAtlas.Sprite m = CasinoDraw.atlas().meta(key);
			double s = sw / m.boxW * 1.27;
			double lit = still() ? 1 : val("stone" + i + ".lit", t, 0);
			if (lit > 0)
			{
				CasinoDraw.atlas().draw(g, "glow.ember", scx, cy, s * 1.6, .9 * lit, 0, 1, 1, true);
			}
			CasinoDraw.atlas().draw(g, key, scx, cy + 4, s);
			double wx = m.window[0] * s;
			double wy = m.window[1] * s;
			double ww = m.window[2] * s;
			double wh = m.window[3] * s;
			Shape clip = g.getClip();
			g.clip(CasinoDraw.rr(scx + wx, cy + 4 + wy, ww, wh, 6));
			double[] r = reel(i, t);
			double pos = r[0];
			int base = (int) Math.floor(pos);
			double frac = pos - base;
			boolean blur = r[1] > 4 && !still();
			String target = symbolOf(finalTier());
			int centre = (int) Math.floor(pos + .5);
			reels[Math.min(2, i)] = Math.abs(pos - centre) < .25 ? stripSymbol(centre, target) : BLANK;
			for (int k = -1; k <= 2; k++)
			{
				String name = stripSymbol(base + k, target);
				if (BLANK.equals(name))
				{
					continue;
				}
				double yy = cy + 4 + wy + wh / 2 + (k - frac) * wh * .62;
				CasinoDraw.atlas().draw(g, "sym." + name + (blur ? ".blur" : ""), scx, yy, ww / 64 * .92);
			}
			CasinoDraw.atlas().draw(g, "reel.shade", scx + wx + ww / 2, cy + 4 + wy + wh / 2, 1, 1, 0, ww / 32, wh / 64, false);
			g.setClip(clip);
			if (lit > 0)
			{
				CasinoDraw.atlas().draw(g, "glow.gold", scx, cy + 4, ww / 64 * 1.2, .35 * lit, 0, 1, 1, true);
			}
		}
		g.setColor(CasinoDraw.alpha(RED, .8));
		g.fill(new Rectangle2D.Double(x + 22, cy + 3, w - 44, 2));
		CasinoDraw.atlas().draw(g, "arrow.right", x + 13, cy + 4, .62);
		CasinoDraw.atlas().draw(g, "arrow.right", x + w - 13, cy + 4, .62, 1, 0, -1, 1, false);
		if (title)
		{
			CasinoDraw.atlas().draw(g, "ribbon.CHEST_REVEAL", cx, y - 1, .95);
		}
	}

	String rewardPill()
	{
		return CelebrationText.rewardPill(c.data);
	}

	String rewardLine()
	{
		if (welcomeChest())
		{
			return CelebrationText.casino("welcomeChestSub");
		}
		long bonus = CelebrationText.bonusPrisms(c.data);
		String result = CelebrationText.chestResult(c.data);
		return bonus > 0 ? result + " \u00B7 " + CelebrationText.casino("chestBonus", "n", String.valueOf(bonus)) : result;
	}

	private String pillIcon()
	{
		JsonObject reward = RewardsState.object(c.data, "reward");
		String kind = reward == null ? null : RewardsState.text(reward, "kind");
		return kind == null || "prisms".equals(kind) ? "prism" : "freeze".equals(kind) ? "icon.snowflake" : "boost".equals(kind) ? "spark" : "star.gold";
	}

	private void bigChest(Graphics2D g, double t)
	{
		boolean leg = "chest_open:legendary".equals(kindKey);
		String tier = finalTier();
		double ms = still() ? 1 : clamp(val("machine.scale", t, 1), 0, 2);
		double ma = still() ? 1 : val("machine.alpha", t, 1);
		Composite was = CasinoDraw.fade(g, ma);
		AffineTransform at = g.getTransform();
		g.translate(300, 100);
		g.scale(ms, ms);
		g.translate(-300, -100);
		reelMachine(g, 300, 100, t, true, t >= at("bulbs.flash", 2750) ? "flash" : "chase");
		int[] st = stops();
		double rk = still() ? 1 : val("ribbon.scale", t, 0);
		if (rk <= .01)
		{
			upgradeStamp(g, 300, 104, t, st[st.length - 1] + STAMP_AFTER_MS, 15);
		}
		g.setTransform(at);
		g.setComposite(was);
		double dim = still() ? .55 : val("machine.dim", t, 0);
		if (dim > 0)
		{
			g.setColor(new Color(12, 10, 9, (int) Math.round(255 * dim)));
			g.fill(CasinoDraw.rr(135, 38, 330, 124, 16));
		}
		double chestAt = at("chest.y", 3000);
		if (still() || t >= chestAt)
		{
			double burstA = still() ? .35 : val("sunburst.alpha", t, 0);
			if (still() || !calmed)
			{
				CasinoDraw.sunburst(g, 300, 205, 230, still() ? 0 : t / 1000 * .1, burstA, 16, burstColour(leg ? new Color(0xFFB04A) : new Color(0xFF9A3A)));
				double beams = still() ? 0 : val("beams.alpha", t, 0);
				CasinoDraw.beams(g, 300, 205, 80, beams * .9, t / 1000, leg ? new Color(0xFFE0A0) : new Color(0xFFD98A));
			}
			double lidAt = at("chest.lid", 3700);
			boolean open = still() || t >= lidAt + 80;
			boolean ajar = !open && t >= lidAt;
			if (open && leg)
			{
				CasinoDraw.atlas().draw(g, "glow.gold", 300, 210, 2.6, .55, 0, 1, 1, true);
			}
			else if (open)
			{
				CasinoDraw.atlas().draw(g, "glow.ember", 300, 210, 2.6, .35, 0, 1, 1, true);
			}
			double cy = still() ? 0 : val("chest.y", t, 0);
			double charge = still() ? 0 : val("chest.charge", t, 0);
			double shake = charge > 0 && !open && lively() ? Math.sin(t / 18) * (2 + 3 * charge) : 0;
			if (charge > 0 && !open)
			{
				CasinoDraw.atlas().draw(g, "glow.gold", 300, 210, 1.4 + charge, .5 * charge, 0, 1, 1, true);
			}
			burst(g, t, at("shower", 3750), 300, 205, leg ? 90 : 50, 11, shower());
			CasinoDraw.atlas().draw(g, "chest." + tier + "." + (open ? "open" : ajar ? "ajar" : "closed"), 300 + shake, 210 + cy, .95);
			double flash = still() ? 0 : lidFlash(t, lidAt);
			if (open)
			{
				CasinoDraw.atlas().draw(g, "glow.white", 300, 208, 1.2, .5, 0, 1, 1, true);
			}
			if (flash > 0)
			{
				CasinoDraw.atlas().draw(g, "glow.white", 300, 205, 150 / 32.0, .8 * flash, 0, 1, 1, true);
			}
		}
		if (rk > .01)
		{
			CasinoDraw.ribbon(g, leg ? "ribbon.LEGENDARY" : "ribbon.EPIC", 300, 96, leg ? 300 : 240, rk, Math.min(1, rk * 2));
		}
		double pk = still() ? 1 : val("pill.scale", t, 0);
		if (pk > .01)
		{
			CasinoDraw.amountPill(g, 300, 150, rewardPill(), pk, pillIcon());
		}
		if (rk > .01)
		{
			upgradeStamp(g, 300, 186, t, 0, 12);
		}
		double ta = still() ? 1 : clamp((t - at("pill.scale", 4000)) / 300, 0, 1);
		if (ta > 0)
		{
			CasinoDraw.Text tt = CasinoDraw.Text.serif(slot("title", "font", 18), WHITE).shadow().ls(.5).alpha(ta);
			CasinoDraw.text(g, CelebrationText.chestTitle(c.data), 300, slot("title", "baseline", 288) - 6, tt);
			String line = rewardLine();
			if (line != null)
			{
				CasinoDraw.Text sl = CasinoDraw.Text.of(px(12), 600, FADED).alpha(ta);
				CasinoDraw.text(g, CasinoDraw.fit(line, 400, sl), 300, slot("subtitle", "baseline", 307) - 4, sl);
			}
		}
		freeLine(g, 316, 440, still() ? 1 : clamp(t / 250, 0, 1));
		bigBit(g, t, "wow", leg ? "cheer" : null, end("bit.scale", 4850) + 750);
	}

	private double lidFlash(double t, double lidAt)
	{
		double since = t - lidAt;
		if (since < 0)
		{
			return 0;
		}
		if (since < 60)
		{
			return since / 60;
		}
		return clamp(1 - (since - 60) / 160, 0, 1);
	}

	String leagueTier()
	{
		String next = c.text("newTier");
		String tier = next == null ? c.text("tier") : next;
		for (String known : LEAGUES)
		{
			if (known.equals(tier))
			{
				return known;
			}
		}
		return "bronze";
	}

	String oldLeague()
	{
		String tier = c.text("tier");
		for (String known : LEAGUES)
		{
			if (known.equals(tier))
			{
				return known;
			}
		}
		return "bronze";
	}

	private void promoted(Graphics2D g, double t)
	{
		boolean champ = "league_result:champion".equals(kindKey);
		if (still() || !calmed)
		{
			CasinoDraw.sunburst(g, 300, 124, 230, still() ? 0 : t / 1000 * .1, still() ? .35 : 1, 16, burstColour(champ ? new Color(0xFFC23A) : new Color(0xFF9A3A)));
		}
		String next = champ ? oldLeague() : leagueTier();
		if (!champ)
		{
			double oa = still() ? .7 : val("old.alpha", t, .7);
			CasinoDraw.atlas().draw(g, "badge." + oldLeague(), 172, 128, .57, oa);
			CasinoDraw.atlas().draw(g, "arrow.right", 236, 128, 1.3, Math.min(1, oa / .7));
		}
		double flip = still() || champ ? 1 : val("hero.flip", t, 0);
		double sx = Math.abs(Math.cos(Math.PI * flip));
		String shown = flip < .5 && !champ ? oldLeague() : next;
		double hx = champ ? 300 : 316;
		CasinoDraw.atlas().draw(g, "glow.gold", hx, 124, 2.2, .4, 0, 1, 1, true);
		CasinoDraw.atlas().draw(g, "badge." + ("dragon".equals(next) || champ && "dragon".equals(shown) ? "dragon" : shown), hx, champ ? 132 : 124, champ ? 1.03 : .97, 1, 0, Math.max(.05, sx), 1, false);
		ribbonIn(g, champ ? "ribbon.CHAMPION" : "ribbon.PROMOTED", t, slot("ribbon", "w", 280));
		List<String[]> week = CelebrationText.weekRows(c);
		double shownRows = still() ? 3 : val("plaque.rows", t, 3);
		if (shownRows > 0.05)
		{
			CasinoDraw.card(g, 150, 186, 300, 62, 4, CasinoDraw.alpha(GOLD, .55), 10, null);
			for (int i = 0; i < week.size() && i < 3; i++)
			{
				double a = clamp(shownRows - i, 0, 1);
				double y = 186 + 11 + i * 20;
				CasinoDraw.text(g, week.get(i)[0], 164, y, CasinoDraw.Text.of(px(11), 600, FADED).left().alpha(a));
				CasinoDraw.Text v = CasinoDraw.Text.of(px(12), 900, GOLD).right().alpha(a);
				v.gold = true;
				CasinoDraw.text(g, week.get(i)[1], 436, y, v);
			}
		}
		String title = champ ? CelebrationText.casino("champion", "Tier", CelebrationText.pretty(next)) : CelebrationText.casino("promoted", "Tier", CelebrationText.pretty(next));
		long prisms = c.number("prisms", 0);
		String sub = CelebrationText.seasonLine(c, state);
		if (prisms > 0)
		{
			String pill = CelebrationText.casino("amountPill", "n", String.valueOf(prisms));
			sub = sub == null ? pill : pill + " \u00B7 " + sub;
		}
		titles(g, t, title, sub);
		double cannons = at("cannons", 1500);
		CasinoDraw.Burst left = shower();
		left.vx = 1300;
		left.vy = 700;
		burst(g, t, cannons, -40, 360, champ ? 70 : 50, 21, left);
		CasinoDraw.Burst right = shower();
		right.vx = -1300;
		right.vy = 700;
		burst(g, t, cannons, 640, 360, champ ? 70 : 50, 22, right);
		bigBit(g, t, "cheer", null, 0);
	}

	String monthKey()
	{
		JsonObject badge = RewardsState.object(c.data, "badge");
		String key = badge == null ? c.text("key") : RewardsState.text(badge, "key");
		if (key != null && CasinoDraw.atlas().has("month." + key))
		{
			return key;
		}
		String[] months = CelebrationText.BADGES;
		return months[Math.max(0, Math.min(11, CelebrationText.monthIndex(c.text("month"))))];
	}

	private void monthly(Graphics2D g, double t)
	{
		if (still() || !calmed)
		{
			CasinoDraw.sunburst(g, 300, 140, 230, still() ? 0 : t / 1000 * .1, still() ? .35 : 1, 16, burstColour(new Color(0x8FD3FF)));
		}
		double hs = still() ? 1 : val("hero.scale", t, 1);
		double ha = still() ? 1 : val("hero.alpha", t, 1);
		CasinoDraw.atlas().draw(g, "glow.cyan", 300, 140, 2.4, .35 * ha, 0, 1, 1, true);
		CasinoDraw.atlas().draw(g, "month." + monthKey(), 300, 140, 1.2 * hs, ha);
		double na = still() ? 1 : val("name.alpha", t, 1);
		if (na > .01)
		{
			CasinoDraw.Text nt = CasinoDraw.Text.serif(24, GOLD).ls(3).alpha(na);
			nt.gold = true;
			CasinoDraw.text(g, CelebrationText.pretty(c.text("key")).toUpperCase(Locale.ROOT), 300, 232, nt);
		}
		ribbonIn(g, "ribbon.NEW_BADGE", t, slot("ribbon", "w", 280));
		String month = CelebrationText.monthName(c.text("month"));
		titles(g, t, CelebrationText.casino("monthBadge", "Month", month, "Badge", CelebrationText.pretty(c.text("key"))), "Monthly challenge complete");
		CasinoDraw.Burst b = shower();
		b.coin = 0;
		b.shard = .8;
		b.size = .9;
		burst(g, t, at("shower", 500), 300, 140, 48, 31, b);
		bigBit(g, t, "wow", "cheer", at("bit.scale", 300) + 600);
	}

	private void welcome(Graphics2D g, double t)
	{
		long amount = c.number("amount", 100);
		if (still() || !calmed)
		{
			CasinoDraw.sunburst(g, 300, 128, 230, still() ? 0 : t / 1000 * .1, still() ? .35 : 1, 16, burstColour(new Color(0xB455FF)));
		}
		double hs = still() ? 1 : val("hero.scale", t, 1);
		CasinoDraw.atlas().draw(g, "glow.cyan", 300, 128, 2.8 * hs, .45, 0, 1, 1, true);
		for (int i = 0; i < 6 && hs > .01; i++)
		{
			double a = (still() ? 0 : t / 1000 * TAU / 4.2) + i * TAU / 6;
			CasinoDraw.atlas().draw(g, "shard." + i, 300 + Math.cos(a) * 62 * hs, 128 + Math.sin(a) * 62 * .38 * hs, 1.1 * hs, 1, a, 1, 1, false);
		}
		CasinoDraw.atlas().draw(g, "prism.l", 300, 128, 1.07 * hs);
		double count = still() ? amount : val("number.count", t, 100) / 100.0 * amount;
		CasinoDraw.num(g, "+" + Math.round(count), 300, 226, 44, false, 0, 1);
		ribbonIn(g, "ribbon.WELCOME", t, slot("ribbon", "w", 280));
		titles(g, t, CelebrationText.casino("welcomeTitle"), CelebrationText.casino("welcomeSub"));
		burst(g, t, at("shower", 1500), 300, 128, 40, 41, shower());
		bigBit(g, t, "wave", null, 0);
	}

	private void recap(Graphics2D g, double t)
	{
		double hs = still() ? 1 : val("hero.scale", t, 1);
		CasinoDraw.atlas().draw(g, "glow.cyan", 150, 160, 2, .3, 0, 1, 1, true);
		CasinoDraw.atlas().draw(g, "month." + monthKey(), 150, 160, 1.02 * hs);
		String month = CelebrationText.monthName(c.text("month"));
		CasinoDraw.text(g, month.toUpperCase(Locale.ROOT), 150, 232, CasinoDraw.Text.serif(14, GOLD).ls(2));
		CasinoDraw.card(g, 240, 84, 250, 168, 4, CasinoDraw.alpha(GOLD, .35), 14, null);
		List<String[]> rowsShown = CelebrationText.recapRows(c);
		double landed = still() ? 5 : val("plaque.rows", t, 5);
		for (int i = 0; i < rowsShown.size() && i < 5; i++)
		{
			double a = clamp(landed - i, 0, 1);
			double y = 84 + 22 + i * 30;
			CasinoDraw.text(g, rowsShown.get(i)[0], 254, y, CasinoDraw.Text.of(px(12), 600, FADED).left().alpha(a));
			CasinoDraw.Text v = CasinoDraw.Text.of(15, 900, GOLD).right().alpha(a);
			v.gold = true;
			CasinoDraw.text(g, CasinoDraw.fit(rowsShown.get(i)[1], 120, v), 476, y, v);
			if (i < 4)
			{
				g.setColor(new Color(255, 244, 228, 18));
				g.fill(new Rectangle2D.Double(250, y + 15, 230, 1));
			}
		}
		ribbonIn(g, "ribbon.MONTH_RECAP", t, slot("ribbon", "w", 280));
		titles(g, t, CelebrationText.casino("recapLine", "Next", CelebrationText.nextMonthName(c.text("month"))), CelebrationText.casino("recapTitle", "Month", month));
		bigBit(g, t, "wave", null, 0);
	}

	private double midSlot(String name, String field, double fallback)
	{
		return tokens.num(fallback, "casino", "slots", "mid", name, field);
	}

	private void midMoment(Graphics2D g, double t)
	{
		double k = still() ? 1 : val("card.scale", t, 1);
		if (Double.isNaN(k) || k <= 0)
		{
			k = 1;
		}
		double cx = midSlot("card", "x", 130);
		double cy = midSlot("card", "y", 70);
		double cw = midSlot("card", "w", 340);
		double ch = MID_H;
		AffineTransform at = g.getTransform();
		g.translate(cx + cw / 2, cy + ch / 2);
		g.scale(k, k);
		g.translate(-(cx + cw / 2), -(cy + ch / 2));
		CasinoDraw.card(g, cx, cy, cw, ch, 6, CasinoDraw.alpha(GOLD, .4), 24, null);
		CasinoDraw.atlas().nine(g, "frame.iron.s", cx, cy, cw, ch, 1);
		card.setBounds((int) cx, (int) cy, (int) cw, (int) ch);
		double hx = midSlot("heroL", "cx", 214);
		double hy = midSlot("heroL", "cy", 192);
		double headY = midSlot("head", "cy", 98);
		double textX = 300;
		double bx = midSlot("bit", "cx", 440);
		double bfeet = midSlot("bit", "feetY", 296);
		double bh = midSlot("bit", "h", 56);
		if (Celebration.CHEST_OPEN.equals(c.kind))
		{
			midChest(g, t, hx, hy, headY);
		}
		else if ("achievement_tier".equals(c.kind))
		{
			head(g, "ACHIEVEMENT", headY, WHITE);
			double fly = still() ? 1 : val("hero.fly", t, 1);
			double spin = still() ? 0 : val("hero.spinY", t, 0);
			double sx = Math.abs(Math.cos(Math.PI * spin));
			String metal = METALS[(int) clamp(c.number("tier", 1) - 1, 0, METALS.length - 1)];
			String family = c.text("family");
			double ha = clamp(fly * 2, 0, 1);
			CasinoDraw.atlas().draw(g, "glow.gold", hx, hy, 1.8, .3 * ha, 0, 1, 1, true);
			CasinoDraw.atlas().draw(g, "med.ring." + metal, hx, hy - (1 - fly) * 60, 1.02, ha, 0, Math.max(.05, sx), 1, false);
			String glyph = family != null && CasinoDraw.atlas().has("med.glyph." + family) ? "med.glyph." + family : "med.glyph.adventurer";
			CasinoDraw.atlas().draw(g, glyph, hx, hy - (1 - fly) * 60, 1.02, ha, 0, Math.max(.05, sx), 1, false);
			String numeral = CelebrationText.roman((int) c.number("tier", 1));
			double tk = still() ? 1 : val("tier.scale", t, 1);
			if (CasinoDraw.atlas().has("med.tier." + numeral))
			{
				CasinoDraw.atlas().draw(g, "med.tier." + numeral, hx, hy + 52, 1.3 * tk);
			}
			double ta = still() ? 1 : val("text.alpha", t, 1);
			String title = c.text("title");
			String name = (title == null ? CelebrationText.pretty(family) : title) + " " + numeral;
			CasinoDraw.Text tt = CasinoDraw.Text.serif(20, GOLD).left().alpha(ta);
			tt.gold = true;
			CasinoDraw.shrunk(g, name, textX, 168, 158, tt, 13);
			String metric = c.text("requirement");
			if (metric != null)
			{
				CasinoDraw.shrunk(g, metric, textX, 192, 158, CasinoDraw.Text.of(px(12), 600, FADED).left().alpha(ta), px(10));
			}
			CasinoDraw.atlas().draw(g, "prism.s", textX + 8, 224, 1.1, ta);
			CasinoDraw.Text pt = CasinoDraw.Text.of(18, 900, GOLD).left().alpha(ta);
			pt.gold = true;
			CasinoDraw.text(g, CelebrationText.casino("amountPill", "n", String.valueOf(c.number("prisms", 0))), textX + 22, 225, pt);
			burst(g, t, at("shower", 900), hx, hy, 32, 33, shower());
			bit(g, t, "cheer", null, 0, bx, bfeet, bh);
		}
		else if ("league_result".equals(c.kind))
		{
			midLeague(g, t, hx, hy, headY, textX, bx, bfeet, bh);
		}
		else if ("streak_lost".equals(c.kind))
		{
			head(g, "STREAK ENDED", headY, RED_TEXT);
			CasinoDraw.atlas().draw(g, "flame.out", hx, hy - 16, 80 / 96.0);
			long lost = c.number("lost", 0);
			CasinoDraw.flaps(g, hx, hy + 44, String.valueOf(lost), 18, .65);
			CasinoDraw.shrunk(g, CelebrationText.casino("streakLost", "n", String.valueOf(lost)), textX - 20, 162, 178, CasinoDraw.Text.serif(15, WHITE).left().shadow(), 12);
			double y = 184;
			String ended = CelebrationText.challengeLostLine(c);
			challengeLine = ended;
			if (ended != null)
			{
				CasinoDraw.Text et = CasinoDraw.Text.of(px(11), 600, RED_TEXT).left();
				for (String part : CasinoDraw.wrap(ended, 178, et, 2))
				{
					CasinoDraw.text(g, part, textX - 20, y - 2, et);
					y += 14;
				}
				y += 4;
			}
			java.time.Instant until = RewardsState.instant(c.text("repairUntil"));
			String line = until == null ? "Start a new one today" : CelebrationText.repairDeadline(until);
			CasinoDraw.shrunk(g, line, textX - 20, y, 178, CasinoDraw.Text.of(px(12), 600, FADED).left(), px(10));
			if (until != null)
			{
				CasinoDraw.Text gt = CasinoDraw.Text.of(px(12), 700, GOLD).left();
				List<String> how = CasinoDraw.wrap("Repair it or earn it back free in the " + CelebrationText.casino("rewardsPanel"), 178, gt, 2);
				for (int i = 0; i < how.size(); i++)
				{
					CasinoDraw.text(g, how.get(i), textX - 20, y + 30 + i * 16, gt);
				}
			}
			bit(g, t, "sad", null, 0, 444, 132, 38);
		}
		else if (CHALLENGE.equals(kindKey))
		{
			midChallenge(g, t, hx, hy, headY, bx, bfeet, bh);
		}
		else
		{
			CasinoDraw.ribbon(g, "ribbon.STREAK_SAVED", 300, headY - 4, 250, still() ? 1 : clamp(val("card.scale", t, 1), 0, 1), 1);
			CasinoDraw.atlas().draw(g, "glow.ember", hx, hy, 2, .4, 0, 1, 1, true);
			double relight = still() ? 1 : ease("spring", clamp(t / 700, 0, 1));
			CasinoDraw.atlas().draw(g, "flame." + flameTier(), hx, hy - 6, 82 / 96.0 * relight);
			long streak = c.number("streak", 0);
			CasinoDraw.flaps(g, hx, hy + 52, String.valueOf(streak), 16, 1);
			CasinoDraw.shrunk(g, CelebrationText.casino("repairedTitle", "n", String.valueOf(streak)), textX - 10, 172, 168, CasinoDraw.Text.serif(17, WHITE).left().shadow(), 12);
			CasinoDraw.shrunk(g, CelebrationText.casinoIn("repairedHow", c.flag("earnedBack") ? "earnBack" : "prisms"), textX - 10, 196, 168, CasinoDraw.Text.of(px(12), 600, FADED).left(), px(10));
			CasinoDraw.text(g, "Keep it going today", textX - 10, 220, CasinoDraw.Text.of(px(12), 700, GOLD).left());
			CasinoDraw.Burst b = new CasinoDraw.Burst();
			b.coin = 0;
			b.shard = 0;
			burst(g, t, 600, hx, hy, 30, 51, b);
			bit(g, t, "cheer", null, 0, bx, bfeet, bh);
		}
		hint(g, t, cy + ch - 13);
		g.setTransform(at);
	}

	int challengeDays()
	{
		JsonObject ch = RewardsState.object(c.data, "challenge");
		return (int) clamp(RewardsState.number(ch, "days", 7), 1, 14);
	}

	private void midChallenge(Graphics2D g, double t, double hx, double hy, double headY, double bx, double bfeet, double bh)
	{
		head(g, CelebrationText.casino("challengeHead"), headY, WHITE);
		double hs = still() ? 1 : val("hero.scale", t, 1);
		String tier = state == null || state.streak <= 0 || state.flameTier == null || !CasinoDraw.atlas().has("flame." + state.flameTier) ? "blaze" : state.flameTier;
		CasinoDraw.atlas().draw(g, "glow.ember", hx, hy, 2, .4 * clamp(hs, 0, 1), 0, 1, 1, true);
		if (hs > .01)
		{
			CasinoDraw.atlas().draw(g, "flame." + tier, hx, hy, .9 * hs);
			CasinoDraw.atlas().draw(g, "prism.l", hx + 34, hy + 30, .55 * hs);
		}
		double ta = still() ? 1 : val("text.alpha", t, 1);
		double tx = 356;
		double maxW = 196;
		String title = CelebrationText.casino("challengeDoneTitle");
		CasinoDraw.Text tt = CasinoDraw.Text.serif(20, GOLD).alpha(ta);
		tt.gold = true;
		while (tt.size > 16 && CasinoDraw.measure(title, tt) > maxW)
		{
			tt = tt.sized(tt.size - .5);
		}
		double top = 0;
		String[] parts = CasinoDraw.measure(title, tt) > maxW ? splitSerif(title, maxW, tt) : null;
		if (parts == null)
		{
			CasinoDraw.shrunk(g, title, tx, 160, maxW, tt, 13);
		}
		else
		{
			tt = tt.sized(18);
			while (tt.size > 13 && Math.max(CasinoDraw.measure(parts[0], tt), CasinoDraw.measure(parts[1], tt)) > maxW)
			{
				tt = tt.sized(tt.size - .5);
			}
			CasinoDraw.text(g, parts[0], tx, 146, tt);
			CasinoDraw.text(g, parts[1], tx, 168, tt);
			top = 8;
		}
		titleLines = parts == null ? 1 : 2;
		int days = challengeDays();
		double pitch = days > 10 ? 10 : 12;
		double from = at("pips.light", 500);
		double to = end("pips.light", 1100);
		double lit = still() ? days : clamp((t - from) / Math.max(1, to - from), 0, 1) * days;
		pipsLit = (int) Math.floor(lit + 1e-9);
		double x0 = tx - (days - 1) * pitch / 2;
		for (int i = 0; i < days; i++)
		{
			double px = x0 + i * pitch;
			if (i < pipsLit)
			{
				CasinoDraw.atlas().draw(g, "flame.ember.s", px, 184 + top, .5);
			}
			else
			{
				g.setStroke(new java.awt.BasicStroke(1f));
				g.setColor(new Color(0x3A3633));
				g.draw(new Ellipse2D.Double(px - 3.5, 184 + top - 3.5, 7, 7));
			}
		}
		CasinoDraw.shrunk(g, CelebrationText.challengeDoneSub(c), tx, 204 + top, maxW, CasinoDraw.Text.of(px(12), 600, FADED).alpha(ta), px(10));
		long amount = c.number("amount", 0);
		double cf = at("amount.count", 1400);
		double ce = end("amount.count", 2000);
		if (still() || t >= cf)
		{
			double u = still() ? 1 : clamp((t - cf) / Math.max(1, ce - cf), 0, 1);
			String shown = CelebrationText.casino("amountPill", "n", String.valueOf(Math.round(amount * (still() ? 1 : ease("outExpo", u)))));
			CasinoDraw.Text at = CasinoDraw.Text.of(18, 900, GOLD);
			at.gold = true;
			double w = CasinoDraw.measure(CelebrationText.casino("amountPill", "n", String.valueOf(amount)), at);
			double left = tx - (w + 20) / 2;
			CasinoDraw.atlas().draw(g, "prism.s", left + 9, 231 + top, 1);
			CasinoDraw.Text lt = CasinoDraw.Text.of(18, 900, GOLD).left();
			lt.gold = true;
			CasinoDraw.text(g, shown, left + 20, 232 + top, lt);
		}
		CasinoDraw.Burst b = shower();
		burst(g, t, at("shower", 1200), hx, hy, 32, 61, b);
		CasinoDraw.Burst shards = new CasinoDraw.Burst();
		shards.coin = 0;
		shards.shard = 1;
		burst(g, t, at("shards", 1400), tx, 232 + top, 14, 67, shards);
		bit(g, t, "cheer", null, 0, bx + 6, bfeet, bh * .85);
	}

	static String[] splitSerif(String title, double maxW, CasinoDraw.Text t)
	{
		String[] best = null;
		double bestW = Double.MAX_VALUE;
		for (int i = title.indexOf(' '); i > 0; i = title.indexOf(' ', i + 1))
		{
			String a = title.substring(0, i).trim();
			String b = title.substring(i + 1).trim();
			double wide = Math.max(CasinoDraw.measure(a, t), CasinoDraw.measure(b, t));
			if (wide < bestW)
			{
				best = new String[]{a, b};
				bestW = wide;
			}
		}
		return best;
	}

	private void head(Graphics2D g, String s, double y, Color col)
	{
		CasinoDraw.Text t = CasinoDraw.Text.serif(14, col).ls(2).shadow();
		double tw = CasinoDraw.measure(s, t);
		CasinoDraw.atlas().draw(g, "brush", 300, y + tw * 1.4 * 63 / 247 * .35, tw * 1.4 / 248, .9, 0, 1, .7, false);
		CasinoDraw.text(g, s, 300, y, t);
	}

	private void midChest(Graphics2D g, double t, double hx, double hy, double headY)
	{
		String rarity = rarityOf(c);
		double hk = still() ? 1 : t < at("head.scale", 1600) ? 0 : val("head.scale", t, 1);
		String word = "word." + rarity.toUpperCase(Locale.ROOT);
		if (hk > .01 && CasinoDraw.atlas().has(word))
		{
			CasinoDraw.ribbon(g, word, 300, headY + 4, 84, hk, 1);
		}
		reelMachine(g, hx, hy, t, false, "chase");
		upgradeStamp(g, hx, hy + 4, t, stops()[0] + STAMP_AFTER_MS, 10);
		String tier = finalTier();
		double ck = still() ? 1 : val("chest.scale", t, 0);
		double lidAt = at("chest.lid", 1500);
		boolean open = still() || t >= lidAt + 80;
		boolean ajar = !open && t >= lidAt;
		if (open)
		{
			CasinoDraw.atlas().draw(g, "glow.white", 360, 196, 1.4, "rare".equals(rarity) ? .45 : .3, 0, 1, 1, true);
		}
		if (ck > .01)
		{
			CasinoDraw.atlas().draw(g, "chest." + tier + "." + (open ? "open" : ajar ? "ajar" : "closed"), 360, 200, .9 * ck);
		}
		CasinoDraw.Burst b = shower();
		b.size = .7;
		burst(g, t, at("shower", 1550), 360, 196, "rare".equals(rarity) ? 24 : 12, 41, b);
		String pill = rewardPill();
		JsonObject reward = RewardsState.object(c.data, "reward");
		boolean prisms = reward != null && "prisms".equals(RewardsState.text(reward, "kind"));
		if (still() || t >= at("amount.count", 1600))
		{
			String shown = pill;
			if (prisms && !still())
			{
				long amount = RewardsState.number(reward, "amount", 0);
				double u = clamp((t - at("amount.count", 1600)) / Math.max(1, end("amount.count", 2200) - at("amount.count", 1600)), 0, 1);
				shown = CelebrationText.casino("amountPill", "n", String.valueOf(Math.round(amount * ease("outExpo", u))));
			}
			CasinoDraw.Text at = CasinoDraw.Text.of(prisms ? 20 : 16, 900, GOLD);
			at.gold = true;
			while (at.size > px(10) && CasinoDraw.measure(shown, at) > 190)
			{
				at = at.sized(Math.max(px(10), at.size - .5));
				at.gold = true;
			}
			shown = CasinoDraw.fit(shown, 190, at);
			double w = CasinoDraw.measure(shown, at);
			if (prisms)
			{
				CasinoDraw.atlas().draw(g, "prism.s", 360 - w / 2 - 10, 262, 1);
			}
			CasinoDraw.text(g, shown, 360 + (prisms ? 6 : 0), 263, at);
		}
		String line = welcomeChest() ? CelebrationText.casino("welcomeChest") + " \u00B7 " + CelebrationText.casino("welcomeChestSub") : rewardLine();
		CasinoDraw.shrunk(g, line, 300, 288, 310, CasinoDraw.Text.of(px(12), 600, FADED), px(10));
		freeLine(g, 306, 320, 1);
		bit(g, t, "wow", null, 0, 444, 132, 38);
	}

	private void midLeague(Graphics2D g, double t, double hx, double hy, double headY, double tx, double bx, double bfeet, double bh)
	{
		String result = c.text("result");
		String tier = leagueTier();
		head(g, CelebrationText.pretty(tier).toUpperCase(Locale.ROOT) + " LEAGUE", headY, WHITE);
		boolean demoted = "demoted".equals(result);
		boolean unranked = "unranked".equals(result);
		CasinoDraw.atlas().draw(g, "badge." + tier, hx, hy - 4, .8, unranked ? .5 : 1);
		if (demoted)
		{
			CasinoDraw.atlas().draw(g, "arrow.down", hx + 34, hy + 24, 1.2);
		}
		String title = demoted ? CelebrationText.casino("demoted", "Tier", CelebrationText.pretty(tier)) : unranked ? CelebrationText.casino("unranked") : CelebrationText.casino("stayed", "Tier", CelebrationText.pretty(tier));
		CasinoDraw.Text tt = CasinoDraw.Text.serif(18, WHITE).left().shadow();
		CasinoDraw.shrunk(g, title, tx, 170, 160, tt, 12);
		CasinoDraw.Text lt = CasinoDraw.Text.of(px(12), 600, FADED).left();
		if (unranked)
		{
			List<String> lines = CasinoDraw.wrap(CelebrationText.casino("unrankedHint"), 150, lt, 3);
			for (int i = 0; i < lines.size(); i++)
			{
				CasinoDraw.text(g, lines.get(i), tx, 194 + i * 16, lt);
			}
		}
		else
		{
			CasinoDraw.text(g, CasinoDraw.fit("Rank " + c.number("rank", 0) + " · " + c.number("sparks", 0) + " Sparks", 150, lt), tx, 194, lt);
		}
		if (demoted)
		{
			CasinoDraw.text(g, CelebrationText.casino("climbBack"), tx, 226, CasinoDraw.Text.of(px(12), 900, RED_TEXT).left());
		}
		long prisms = c.number("prisms", 0);
		if (!unranked && prisms > 0)
		{
			CasinoDraw.atlas().draw(g, "prism.s", tx + 6, 252, .9);
			CasinoDraw.Text pt = CasinoDraw.Text.of(15, 900, GOLD).left();
			pt.gold = true;
			CasinoDraw.text(g, CelebrationText.casino("amountPill", "n", String.valueOf(prisms)), tx + 18, 253, pt);
		}
		String recap = CelebrationText.weekRecap(c);
		if (recap != null)
		{
			CasinoDraw.Text rt = CasinoDraw.Text.of(px(10), 600, MUTED).left();
			CasinoDraw.text(g, CasinoDraw.fit(recap, 160, rt), tx, 276, rt);
		}
		bit(g, t, unranked ? "sad" : demoted ? "worried" : "idle", null, 0, bx, bfeet, bh);
	}

	private void minor(Graphics2D g, Rectangle view, double t, double raw)
	{
		boolean daily = "daily".equals(c.kind) && override == null && mode != Mode.TOAST;
		double w = daily ? tokens.num(300, "casino", "minor", "daily", "w") : chestCard() ? 300 : tokens.num(260, "casino", "minor", "card", "w");
		double h = daily ? tokens.num(112, "casino", "minor", "daily", "h") : chestCard() ? CHEST_MINOR_H : tokens.num(84, "casino", "minor", "card", "h");
		double k = clamp(Math.min(view.width / STAGE_W, view.height / STAGE_H), .85, MINOR_MAX);
		lastScale = k;
		double pop = still() ? 1 : clamp(eback(clamp(raw / 250, 0, 1), 1.70158) * .2 + .8, 0, 1.2);
		AffineTransform at = g.getTransform();
		double cx = view.x + view.width / 2.0;
		double top = view.y + view.height * MINOR_TOP;
		g.translate(cx, top);
		g.scale(k * pop, k * pop);
		double x = -w / 2;
		if (daily)
		{
			dailyCard(g, x, 0, w, h, t);
		}
		else
		{
			minorCard(g, x, 0, w, h, t);
		}
		g.setTransform(at);
		card.setBounds((int) Math.floor(cx - w / 2 * k), (int) Math.floor(top), (int) Math.ceil(w * k), (int) Math.ceil(h * k));
	}

	private boolean chestCard()
	{
		return Celebration.CHEST_OPEN.equals(c.kind) && override == null;
	}

	private void minorCard(Graphics2D g, double x, double y, double w, double h, double t)
	{
		CasinoDraw.card(g, x, y, w, h, 6, CasinoDraw.alpha(RED, .6), 16, null);
		CasinoDraw.atlas().draw(g, "glow.ember", x + 42, y + 42, 1.4, .25, 0, 1, 1, true);
		String title;
		String sub = null;
		String extra = null;
		boolean bit = true;
		String bitPose = "cheer";
		double tx = x + tokens.num(84, "casino", "minor", "card", "title", "x");
		double tw = w - (tx - x) - 44;
		String kind = override != null ? "note" : c.kind;
		switch (kind)
		{
			case "daily":
			case "daily_goal":
			{
				CasinoDraw.atlas().draw(g, "ring.bezel", x + 42, y + 42, .4);
				CasinoDraw.goalArc(g, x + 42, y + 42, 22.4, 3.4, 1);
				long sparks = c.number("sparks", state == null ? 0 : state.todaySparks);
				long goal = c.number("goal", state == null ? 0 : state.goal);
				CasinoDraw.goldText(g, String.valueOf(sparks), x + 42, y + 43, sparks >= 100 ? 11 : 14, false, 0);
				title = CelebrationText.casino("goalMet", "sparks", String.valueOf(sparks), "goal", String.valueOf(goal));
				long streak = "daily".equals(kind) ? c.number("to", state == null ? 0 : state.streak) : state == null ? 0 : state.streak;
				sub = streak > 0 ? CelebrationText.casino("streakDays", "n", String.valueOf(streak)) : "Keep it going tomorrow";
				break;
			}
			case "streak_extended":
			{
				long to = c.number("to", state == null ? 0 : state.streak);
				String tier = c.text("flameTier") == null ? flameTierOf((int) to) : flameTier();
				CasinoDraw.atlas().draw(g, "flame." + tier, x + 40, y + 40, 48 / 96.0);
				CasinoDraw.num(g, String.valueOf(to), x + 40, y + 48, to >= 100 ? 13 : 16, true, 0, 1);
				title = CelebrationText.casino("streakDays", "n", String.valueOf(to));
				Integer next = state == null ? null : state.nextMilestone;
				String pill = next == null ? null : CelebrationText.milestonePill(next);
				sub = c.flag("tierChanged") ? "Your flame grew to " + CelebrationText.pretty(c.text("flameTier"))
					: pill != null ? CelebrationText.casino("milestoneNextShort", "reward", pill, "next", String.valueOf(next)) : "Back tomorrow to keep it lit";
				if (CasinoDraw.measure(sub, CasinoDraw.Text.of(px(11), 600, FADED)) > tw && next != null && CelebrationText.milestoneTiny(next) != null)
				{
					sub = "Next: " + CelebrationText.milestoneTiny(next);
				}
				extra = "";
				int met = state == null ? 0 : state.weekMet();
				for (int i = 0; i < 7; i++)
				{
					Shape pip = new Ellipse2D.Double(x + 90 + i * 14 - 4.5, y + 66 - 4.5, 9, 9);
					g.setPaint(i < met ? CasinoDraw.goldFlat(y + 62, y + 70) : new Color(0x3A3633));
					g.fill(pip);
					g.setColor(CasinoDraw.INK);
					g.draw(pip);
				}
				break;
			}
			case "quest_complete":
			{
				String diff = questDiff();
				CasinoDraw.atlas().draw(g, "chip." + diff, x + 42, y + 42, 1.5);
				CasinoDraw.atlas().draw(g, "icon.check.ink", x + 42, y + 42, 1.4);
				String q = CelebrationText.questTitle(c, state);
				title = CelebrationText.casino("questDone");
				sub = q == null ? CelebrationText.pretty(c.text("key")) : q;
				String tier = c.text("chestTier");
				String ready = tier == null ? null : CelebrationText.casino("chestTitle", "Tier", CelebrationText.pretty(tier)) + " ready";
				extra = c.flag("allDone") ? (ready == null ? "" : ready + " \u00B7 ") + "all 3 done" : ready;
				if (tier != null)
				{
					double hop = lively() ? -3 * Math.abs(Math.sin(t / 260)) : 0;
					CasinoDraw.atlas().draw(g, "glow.gold", x + w - 28, y + 46, .8, .4, 0, 1, 1, true);
					CasinoDraw.atlas().draw(g, "chest." + validTier(tier) + ".s", x + w - 28, y + 48 + hop, 1.3);
					bit = false;
				}
				break;
			}
			case "freeze_used":
			{
				CasinoDraw.atlas().draw(g, "flame." + flameTier(), x + 40, y + 40, 48 / 96.0);
				CasinoDraw.atlas().draw(g, "glow.cyan", x + 40, y + 42, 1, .5);
				CasinoDraw.atlas().draw(g, "icon.snowflake", x + 40, y + 66, .9);
				title = CelebrationText.casino("freezeUsedTitle");
				sub = CelebrationText.casino("freezeUsedSub", "n", String.valueOf(c.number("streak", 0)), "k", String.valueOf(c.number("freezesLeft", 0)));
				bitPose = "sleepy";
				break;
			}
			case "boost_started":
			{
				CasinoDraw.atlas().draw(g, "glow.gold", x + 42, y + 42, 1, .4, 0, 1, 1, true);
				CasinoDraw.atlas().draw(g, "spark", x + 40, y + 40, 1.5);
				CasinoDraw.atlas().draw(g, "word.2X", x + 58, y + 62, .8);
				long minutes = CelebrationText.boostMinutes(c);
				title = CelebrationText.casino("boostTitle");
				sub = CelebrationText.casino("boostSub", "mm:ss", minutes + ":00");
				extra = CelebrationText.reason(c.text("reason"));
				bit = false;
				g.setStroke(new java.awt.BasicStroke(4f));
				g.setColor(new Color(0x0E0C0B));
				g.draw(new Ellipse2D.Double(x + w - 28 - 13, y + 42 - 13, 26, 26));
				g.setStroke(new java.awt.BasicStroke(3f));
				g.setColor(new Color(0xFFC23A));
				g.draw(new java.awt.geom.Arc2D.Double(x + w - 28 - 13, y + 42 - 13, 26, 26, 90, -360 * (1 - clamp(t / Math.max(1, duration), 0, 1) * .1), java.awt.geom.Arc2D.OPEN));
				CasinoDraw.text(g, String.valueOf(minutes), x + w - 28, y + 42.5, CasinoDraw.Text.of(px(10), 900, WHITE));
				break;
			}
			case "prism_rain":
			{
				CasinoDraw.atlas().draw(g, "glow.cyan", x + 42, y + 42, 1, .4, 0, 1, 1, true);
				CasinoDraw.atlas().draw(g, "prism", x + 42, y + 42, 1.5);
				boolean welcome = "welcome".equals(c.text("reason"));
				boolean challenge = "challenge".equals(c.text("reason"));
				String amount = CelebrationText.casino("amountPill", "n", String.valueOf(c.number("amount", 0)));
				title = welcome ? CelebrationText.casino("welcomeTitle") : challenge ? CelebrationText.casino("challengeDoneTitle") : CelebrationText.casino("prismRain", "n", String.valueOf(c.number("amount", 0)));
				sub = welcome ? amount : challenge ? CelebrationText.challengeDoneSub(c) : CelebrationText.reason(c.text("reason"));
				extra = welcome ? CelebrationText.casino("welcomeSub") : null;
				double[][] shards = {{226, 22}, {242, 40}, {222, 58}, {244, 66}};
				for (int i = 0; i < shards.length; i++)
				{
					double bob = lively() ? Math.sin(t / 300 + i) * 2 : 0;
					CasinoDraw.atlas().draw(g, "shard." + i, x + shards[i][0] * w / 260, y + shards[i][1] + bob, 1, 1, i, 1, 1, false);
				}
				bit = false;
				break;
			}
			case Celebration.CHEST_OPEN:
			{
				CasinoDraw.atlas().draw(g, "glow.gold", x + 42, y + 46, 1.1, .4, 0, 1, 1, true);
				CasinoDraw.atlas().draw(g, "chest." + finalTier() + ".open", x + 42, y + 46, .55);
				title = CelebrationText.chestTitle(c.data);
				sub = rewardPill();
				extra = rewardLine();
				if (extra.startsWith(title + " \u00B7 "))
				{
					extra = extra.substring(title.length() + 3);
					extra = Character.toUpperCase(extra.charAt(0)) + extra.substring(1);
				}
				tw = w - (tx - x) - 10;
				bit = false;
				oddsLines(g, x + w / 2, y + h - 17, w - 24, 1);
				break;
			}
			case "streak_milestone":
			{
				long days = c.number("days", 0);
				CasinoDraw.atlas().draw(g, "flame." + flameTier(), x + 40, y + 40, 48 / 96.0);
				CasinoDraw.num(g, String.valueOf(days), x + 40, y + 48, days >= 100 ? 13 : 16, true, 0, 1);
				title = CelebrationText.casino("milestoneTitle", "n", String.valueOf(days));
				sub = milestoneReward(milestoneChestTier());
				extra = c.text("chestId") != null ? "Chest in the " + CelebrationText.casino("rewardsPanel") : null;
				break;
			}
			case "league_result":
			{
				String result = c.text("result");
				String tier = leagueTier();
				CasinoDraw.atlas().draw(g, "badge." + tier + ".s", x + 42, y + 42, 1.4, "unranked".equals(result) ? .5 : 1);
				String pt = CelebrationText.pretty(tier);
				title = "promoted".equals(result) ? CelebrationText.casino("promoted", "Tier", pt) : "champion".equals(result) ? CelebrationText.casino("champion", "Tier", CelebrationText.pretty(oldLeague()))
					: "demoted".equals(result) ? CelebrationText.casino("demoted", "Tier", pt) : "unranked".equals(result) ? CelebrationText.casino("unranked") : CelebrationText.casino("stayed", "Tier", pt);
				sub = "unranked".equals(result) ? CelebrationText.casino("unrankedHint") : "Rank " + c.number("rank", 0) + " \u00B7 " + c.number("sparks", 0) + " Sparks";
				long prisms = c.number("prisms", 0);
				extra = prisms > 0 ? CelebrationText.casino("amountPill", "n", String.valueOf(prisms)) : "demoted".equals(result) ? CelebrationText.casino("climbBack") : null;
				bitPose = "demoted".equals(result) ? "worried" : "unranked".equals(result) ? "sad" : "cheer";
				break;
			}
			case "monthly_badge":
			{
				CasinoDraw.atlas().draw(g, "month." + monthKey(), x + 42, y + 42, .5);
				title = CelebrationText.casino("monthBadge", "Month", CelebrationText.monthName(c.text("month")), "Badge", CelebrationText.pretty(c.text("key")));
				sub = "Monthly challenge complete";
				break;
			}
			case MONTH_RECAP:
			{
				CasinoDraw.atlas().draw(g, "month." + monthKey(), x + 42, y + 42, .5);
				title = CelebrationText.casino("recapTitle", "Month", CelebrationText.monthName(c.text("month")));
				sub = CelebrationText.casino("recapLine", "Next", CelebrationText.nextMonthName(c.text("month")));
				bitPose = "wave";
				break;
			}
			case "achievement_tier":
			{
				int tierN = (int) Math.max(1, c.number("tier", 1));
				String metal = METALS[(int) clamp(tierN - 1, 0, METALS.length - 1)];
				String family = c.text("family");
				CasinoDraw.atlas().draw(g, "med.ring." + metal, x + 42, y + 42, .62);
				CasinoDraw.atlas().draw(g, family != null && CasinoDraw.atlas().has("med.glyph." + family) ? "med.glyph." + family : "med.glyph.adventurer", x + 42, y + 42, .62);
				String name = c.text("title") == null ? CelebrationText.pretty(family) : c.text("title");
				title = name + " " + CelebrationText.roman(tierN);
				sub = CelebrationText.casino("amountPill", "n", String.valueOf(c.number("prisms", 0)));
				extra = "Achievement";
				break;
			}
			case "streak_lost":
			{
				CasinoDraw.atlas().draw(g, "flame.out", x + 40, y + 40, 48 / 96.0);
				java.time.Instant until = RewardsState.instant(c.text("repairUntil"));
				title = CelebrationText.casino("streakLost", "n", String.valueOf(c.number("lost", 0)));
				sub = until == null ? "Start a new one today" : CelebrationText.repairDeadline(until);
				String ended = CelebrationText.challengeLostLine(c);
				challengeLine = ended;
				extra = ended != null ? ended : until == null ? null : "In the " + CelebrationText.casino("rewardsPanel");
				bitPose = "sad";
				if (ended != null)
				{
					bit = false;
					tw = w - (tx - x) - 12;
				}
				break;
			}
			case "streak_repaired":
			{
				CasinoDraw.atlas().draw(g, "flame." + flameTier(), x + 40, y + 40, 48 / 96.0);
				long streak = c.number("streak", 0);
				title = CelebrationText.casino("repairedTitle", "n", String.valueOf(streak));
				sub = "Keep it going today";
				break;
			}
			case FRIEND_QUEST:
			{
				JsonObject friend = RewardsState.object(c.data, "friend");
				String theirs = RewardsState.text(friend, "bitColor");
				String colour = "classic";
				for (String known : COLOURWAYS)
				{
					if (known.equals(theirs))
					{
						colour = known;
					}
				}
				double hop = lively() ? -2 * Math.abs(Math.sin(t / 300)) : 0;
				CasinoDraw.atlas().draw(g, "glow.gold", x + 42, y + 44, 1, .3, 0, 1, 1, true);
				CasinoDraw.atlas().draw(g, bitKey("idle") + ".s", x + 30, y + 46, 1.2);
				CasinoDraw.atlas().draw(g, "bit." + colour + ".cheer.s", x + 54, y + 46 + hop, 1.2);
				String name = RewardsState.text(friend, "name");
				title = CelebrationText.casino("friendQuestDoneTitle");
				sub = CelebrationText.casino("friendQuestDoneSub", "name", name == null ? "your friend" : name);
				double chestHop = lively() ? -3 * Math.abs(Math.sin(t / 260)) : 0;
				CasinoDraw.atlas().draw(g, "glow.gold", x + w - 28, y + 46, .8, .4, 0, 1, 1, true);
				CasinoDraw.atlas().draw(g, "chest.gold.s", x + w - 28, y + 48 + chestHop, 1.3);
				bit = false;
				break;
			}
			case "note":
			{
				CasinoDraw.atlas().draw(g, bitKey("idle"), x + 42, y + 38, .55);
				String[] parts = override.split(" \u00B7 ", 2);
				if (parts.length == 2 && !parts[1].isEmpty())
				{
					title = parts[0];
					sub = Character.toUpperCase(parts[1].charAt(0)) + parts[1].substring(1);
				}
				else
				{
					title = CelebrationText.casino("productName");
					sub = override;
				}
				bit = false;
				tw = w - (tx - x) - 12;
				break;
			}
			default:
			{
				CasinoDraw.atlas().draw(g, bitKey("idle"), x + 42, y + 38, .55);
				title = CelebrationText.casino("unknown");
				sub = CelebrationText.pretty(c.kind);
				bit = false;
			}
		}
		double fs = 15;
		while (fs > 12 && CasinoDraw.goldTextWidth(title, fs, false) > tw)
		{
			fs -= .5;
		}
		int cut = title.indexOf(" \u00B7 ");
		if (cut > 0 && CasinoDraw.goldTextWidth(title, fs, false) > tw)
		{
			String rest = title.substring(cut + 3);
			title = title.substring(0, cut);
			if (extra == null)
			{
				sub = sub == null || sub.isEmpty() ? rest : rest + " \u00B7 " + sub;
			}
			else
			{
				sub = sub == null || sub.isEmpty() ? rest : sub;
			}
			fs = 15;
			while (fs > 12 && CasinoDraw.goldTextWidth(title, fs, false) > tw)
			{
				fs -= .5;
			}
		}
		String[] split = extra == null ? splitTitle(title, tw) : null;
		if (split != null)
		{
			double ss = 15;
			while (ss > 12 && Math.max(CasinoDraw.goldTextWidth(split[0], ss, false), CasinoDraw.goldTextWidth(split[1], ss, false)) > tw)
			{
				ss -= .5;
			}
			CasinoDraw.Text st = CasinoDraw.Text.of(Math.min(ss, 13.5), 900, GOLD).left();
			st.gold = true;
			CasinoDraw.text(g, split[0], tx, y + 20, st);
			CasinoDraw.text(g, split[1], tx, y + 35, st);
			titleLines = 2;
			if (sub != null)
			{
				CasinoDraw.Text lt = CasinoDraw.Text.of(px(11), 600, FADED).left();
				List<String> lines = CasinoDraw.wrap(sub, tw, lt, 2);
				for (int i = 0; i < lines.size(); i++)
				{
					CasinoDraw.text(g, CasinoDraw.fit(lines.get(i), tw, lt), tx, y + 53 + i * 14, lt);
				}
			}
			drawBit(g, bit, bitPose, x, y, w, t);
			return;
		}
		titleLines = 1;
		CasinoDraw.Text tt = CasinoDraw.Text.of(fs, 900, GOLD).left();
		tt.gold = true;
		CasinoDraw.text(g, CasinoDraw.fit(title, tw, tt), tx, y + tokens.num(34, "casino", "minor", "card", "title", "baseline") - 5, tt);
		double subY = y + tokens.num(53, "casino", "minor", "card", "subtitle", "baseline") - 4;
		double extraY = y + tokens.num(70, "casino", "minor", "card", "extra", "baseline") - 4;
		if (extra == null && sub != null)
		{
			CasinoDraw.Text lt = CasinoDraw.Text.of(px(11), 600, FADED).left();
			List<String> lines = CasinoDraw.wrap(sub, tw, lt, 2);
			for (int i = 0; i < lines.size(); i++)
			{
				CasinoDraw.text(g, CasinoDraw.fit(lines.get(i), tw, lt), tx, i == 0 ? subY : extraY, lt);
			}
		}
		else
		{
			CasinoDraw.Text et = CasinoDraw.Text.of(px(TEXT_MIN), 700, CasinoDraw.TEXT).left();
			List<String> extraLines = extra == null ? null : CasinoDraw.wrap(extra, tw, et, 2);
			if (extraLines != null && extraLines.size() == 2 && CasinoDraw.measure(extra, et) > tw)
			{
				line(g, sub, tx, subY - 3, tw, FADED, 600);
				CasinoDraw.text(g, CasinoDraw.fit(extraLines.get(0), tw, et), tx, y + 61, et);
				CasinoDraw.text(g, CasinoDraw.fit(extraLines.get(1), tw, et), tx, y + 74, et);
			}
			else
			{
				line(g, sub, tx, subY, tw, FADED, 600);
				line(g, extra, tx, extraY, tw, CasinoDraw.TEXT, 700);
			}
		}
		drawBit(g, bit, bitPose, x, y, w, t);
	}

	private void drawBit(Graphics2D g, boolean bit, String bitPose, double x, double y, double w, double t)
	{
		if (bit)
		{
			double feet = y + tokens.num(74, "casino", "minor", "card", "bit", "feetY");
			double bob = lively() ? -1.5 * Math.abs(Math.sin(t / 450)) : 0;
			CasinoDraw.atlas().draw(g, bitKey(bitPose) + ".s", x + w - 24, feet - 15 + bob, 1);
		}
	}

	static String[] splitTitle(String title, double tw)
	{
		if (title == null || CasinoDraw.goldTextWidth(title, 12, false) <= tw)
		{
			return null;
		}
		String[] best = null;
		double bestW = Double.MAX_VALUE;
		for (int i = title.indexOf(' '); i > 0; i = title.indexOf(' ', i + 1))
		{
			String a = title.substring(0, i).trim();
			String b = title.substring(i + 1).trim();
			double wide = Math.max(CasinoDraw.goldTextWidth(a, 12, false), CasinoDraw.goldTextWidth(b, 12, false));
			if (wide <= tw && wide < bestW)
			{
				best = new String[]{a, b};
				bestW = wide;
			}
		}
		return best;
	}

	private String questDiff()
	{
		long slot = c.number("slot", -1);
		return slot == 1 ? "easy" : slot == 3 ? "hard" : "medium";
	}

	private void line(Graphics2D g, String s, double x, double y, double maxW, Color col, int weight)
	{
		if (s == null || s.isEmpty())
		{
			return;
		}
		CasinoDraw.Text t = CasinoDraw.Text.of(px(11), weight, col).left();
		double m = CasinoDraw.measure(s, t);
		if (m > maxW)
		{
			t = CasinoDraw.Text.of(Math.max(px(TEXT_MIN), t.size * maxW / m), weight, col).left();
		}
		CasinoDraw.text(g, CasinoDraw.fit(s, maxW, t), x, y, t);
	}

	private void dailyCard(Graphics2D g, double x, double y, double w, double h, double t)
	{
		CasinoDraw.card(g, x, y, w, h, 6, CasinoDraw.alpha(RED, .6), 16, null);
		double rx = x + 52;
		double ry = y + 56;
		double r = 30;
		CasinoDraw.atlas().draw(g, "glow.ember", rx, ry, 1.6, .3, 0, 1, 1, true);
		CasinoDraw.atlas().draw(g, "ring.bezel", rx, ry, (r + 6) / 56 * .82);
		double turn = still() ? 0 : val("wheel.turn", t, 0);
		CasinoDraw.atlas().draw(g, "wheel.face", rx, ry, r / 62 * .78, 1, turn * TAU, 1, 1, false);
		CasinoDraw.bulbsRing(g, rx, ry, r + 2.5, 16, t / 1000, 1, still() ? "all" : "chase", .38);
		CasinoDraw.atlas().draw(g, "wheel.pointer", rx, ry - r - 3, .42);
		long sparks = c.number("sparks", state == null ? 0 : state.todaySparks);
		long goal = c.number("goal", state == null ? 0 : state.goal);
		CasinoDraw.goldText(g, CasinoDraw.fit(CelebrationText.casino("goalMet", "sparks", String.valueOf(sparks), "goal", String.valueOf(goal)), w - 110, CasinoDraw.Text.of(14, 900, GOLD)), x + 100, y + 26, 14, false, -1);
		long streak = state == null ? c.number("to", 0) : state.streak;
		CasinoDraw.flaps(g, x + 118, y + 62, String.valueOf(streak), 18, 1);
		CasinoDraw.ribbon(g, "word.DAY_STREAK", x + 196, y + 63, 84, 1, 1);
		int met = state == null ? 0 : state.weekMet();
		double pipsShown = still() ? 7 : val("pips.fill", t, 7);
		for (int i = 0; i < 7; i++)
		{
			double px = x + 104 + i * 15;
			double py = y + 92;
			Shape pip = new Ellipse2D.Double(px - 5, py - 5, 10, 10);
			g.setPaint(i < met && i < pipsShown ? CasinoDraw.goldFlat(py - 5, py + 5) : new Color(0x3A3633));
			g.fill(pip);
			g.setColor(CasinoDraw.INK);
			g.draw(pip);
		}
		CasinoDraw.text(g, "week", x + 100 + 7 * 15 + 4, y + 92.5, CasinoDraw.Text.of(px(TEXT_MIN), 600, MUTED).left());
		CasinoDraw.atlas().draw(g, bitKey("cheer") + ".s", x + w - 24, y + 104 - 15, 1);
	}
}
