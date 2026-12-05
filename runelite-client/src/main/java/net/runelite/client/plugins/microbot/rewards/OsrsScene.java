package net.runelite.client.plugins.microbot.rewards;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

final class OsrsScene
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
	static final int SCROLL_W = 512;
	static final int SCROLL_H = 334;
	static final int POPUP_TOP = 10;
	static final String HINT = "Open the Rewards panel";
	static final String WELCOME = "prism_rain:welcome";
	static final String MONTH_RECAP = "month_recap";
	static final String[] TIERS = {"wooden", "iron", "gold", "prismatic"};
	static final int CRIT_START = 900;
	static final int CRIT_END = 1400;
	static final int CRIT_FLASH = 100;
	static final int SHAKE_STEP = 60;
	static final int BIT_X = 66;
	static final int BIT_Y = 212;
	static final int BIT_PX = 64;
	static final int TEXT_LEFT = BIT_X + BIT_PX + 6;
	static final int TROPHY_X = 352;
	static final int POPUP_STEP_MS = 20;
	static final int POPUP_GROW_MS = 900;
	static final int POPUP_OPEN_MS = 500;
	static final int POPUP_IN_MS = POPUP_GROW_MS + POPUP_OPEN_MS;
	static final int POPUP_EDGE = 7;

	final Celebration c;
	final Mode mode;
	final String override;
	final Size size;
	final String kindKey;
	private final RewardsState state;
	private final PixelArt art;
	private final OsrsUi ui;
	private final OsrsText text;
	private final RewardsTokens tokens;
	private final BitActing acting;
	private final String theme;
	private final long[] twinkleWait = new long[8];
	private final Ease outExpo;
	private final long duration;
	private boolean calmed;
	final List<Rectangle> inked = new ArrayList<>();
	final Rectangle bitBox = new Rectangle();
	final Rectangle popupBox = new Rectangle();
	final List<Placed> placed = new ArrayList<>();
	BufferedImage bitImage;

	static final class Placed
	{
		final BufferedImage image;
		final int x;
		final int y;

		Placed(BufferedImage image, int x, int y)
		{
			this.image = image;
			this.x = x;
			this.y = y;
		}
	}

	OsrsScene(Celebration c, RewardsState state, Mode mode, PixelArt art, OsrsUi ui, String override)
	{
		this.c = c;
		this.state = state;
		this.mode = mode;
		this.art = art;
		this.ui = ui;
		this.text = ui.text;
		this.tokens = art.tokens;
		this.override = override;
		this.theme = state == null ? null : state.theme;
		this.kindKey = kindKey(c);
		this.size = override != null || mode == Mode.TOAST ? Size.MINOR : size(tokens, c);
		this.acting = new BitActing(tokens);
		this.outExpo = new Ease(tokens.bezier("outExpo"));
		SplittableRandom rng = new SplittableRandom(c.seed());
		for (int i = 0; i < twinkleWait.length; i++)
		{
			twinkleWait[i] = 400 + rng.nextInt(501);
		}
		this.duration = computeDuration();
	}

	static String kindKey(Celebration c)
	{
		switch (c.kind)
		{
			case Celebration.CHEST_OPEN:
			{
				JsonObject reward = RewardsState.object(c.data, "reward");
				String rarity = reward == null ? null : RewardsState.text(reward, "rarity");
				return c.kind + ":" + (rarity == null ? "common" : rarity);
			}
			case "league_result":
				return c.kind + ":" + c.text("result");
			case "prism_rain":
				return c.text("reason") == null ? c.kind : c.kind + ":" + c.text("reason");
			default:
				return c.kind;
		}
	}

	static Size size(RewardsTokens tokens, Celebration c)
	{
		String key = kindKey(c);
		if (MONTH_RECAP.equals(c.kind) || listed(tokens.at("bigMoment", "kinds"), key))
		{
			return Size.BIG;
		}
		switch (c.kind)
		{
			case Celebration.CHEST_OPEN:
			case "league_result":
			case "streak_lost":
			case "streak_repaired":
				return Size.MID;
			default:
				return Size.MINOR;
		}
	}

	private static boolean listed(JsonElement kinds, String key)
	{
		if (kinds == null || !kinds.isJsonArray())
		{
			return false;
		}
		for (JsonElement k : kinds.getAsJsonArray())
		{
			if (k.getAsString().equals(key))
			{
				return true;
			}
		}
		return false;
	}

	long duration()
	{
		return duration;
	}

	private long computeDuration()
	{
		long open = size == Size.MINOR && mode != Mode.CALM ? 2L * POPUP_IN_MS : 0;
		if (mode == Mode.TOAST || override != null)
		{
			return TOAST_MS + open;
		}
		if (mode == Mode.CALM)
		{
			return size == Size.BIG ? (long) tokens.num(CALM_MS, "bigMoment", "reducedMs") : CALM_MS;
		}
		switch (size)
		{
			case BIG:
				return (long) tokens.num(5000, "bigMoment", "durationMs", kindKey);
			case MID:
				return (long) tokens.num(3200, "midMoment", "durationMs", c.kind);
			default:
				return (long) tokens.num(tokens.num(3000, "durationMs", c.kind), "minorSlot", "durationMs", c.kind) + open;
		}
	}

	void calm()
	{
		calmed = true;
	}

	boolean calmed()
	{
		return calmed;
	}

	private boolean still()
	{
		return mode != Mode.FULL || calmed;
	}

	private double settled(double ms)
	{
		return mode == Mode.FULL ? ms : 1e9;
	}

	boolean draw(Graphics2D graphics, Rectangle view, double ms)
	{
		if (ms >= duration)
		{
			return false;
		}
		Graphics2D g = (Graphics2D) graphics.create();
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
		inked.clear();
		placed.clear();
		bitBox.setBounds(0, 0, 0, 0);
		bitImage = null;
		try
		{
			switch (size)
			{
				case BIG:
					scroll(g, view, settled(ms));
					break;
				case MID:
					window(g, view, settled(ms));
					break;
				default:
					popup(g, view, settled(ms), ms);
			}
		}
		finally
		{
			g.dispose();
		}
		return true;
	}

	static final class Popup
	{
		String title;
		final List<String> lines = new ArrayList<>();
		BufferedImage icon;
		BufferedImage right;
		int pips = -1;
	}

	Popup popupContent(double ms)
	{
		Popup p = new Popup();
		String tier = state == null ? PixelArt.flameTier(0) : state.flameTier;
		if (override != null)
		{
			p.title = "Microbot Rewards";
			p.lines.addAll(text.wrap(override, OsrsText.Face.P11, 300, 2));
			p.icon = art.flame(tier, 30, ms);
			return p;
		}
		switch (c.kind)
		{
			case "daily_goal":
			case "daily":
				p.title = "Daily goal met!";
				p.lines.add(c.number("sparks", 0) + "/" + c.number("goal", 0) + " Sparks" + (state == null ? "" : " · " + state.streak + "-day streak"));
				p.icon = art.flame(tier, 30, ms);
				p.right = bit(PixelArt.Pose.CHEER, 32, ms);
				p.pips = state == null ? -1 : state.weekMet();
				return p;
			case "streak_extended":
				p.title = "Streak extended";
				p.lines.add("Your streak is now " + c.number("to", 0) + " days");
				if (c.number("freezes", 0) > 0)
				{
					p.lines.add("+" + c.number("freezes", 0) + " Streak Freeze");
				}
				p.icon = art.flame(c.text("flameTier") == null ? tier : c.text("flameTier"), 30, ms);
				return p;
			case "quest_complete":
			{
				p.title = "Daily quest complete!";
				String quest = CelebrationText.questTitle(c, state);
				p.lines.add(quest == null ? CelebrationText.pretty(c.text("key")) : quest);
				p.lines.add(CelebrationText.pretty(c.text("chestTier")) + " chest ready");
				p.icon = casket(c.text("chestTier"), 1);
				return p;
			}
			case "freeze_used":
			{
				long left = c.number("freezesLeft", 0);
				p.title = "Streak Freeze used";
				p.lines.add("Your " + c.number("streak", 0) + "-day streak is safe.");
				p.lines.add(left == 1 ? "1 freeze left" : left + " freezes left");
				p.icon = PixelArt.scale(art.freeze(), 2);
				p.right = bit(PixelArt.Pose.SLEEPY, 32, ms);
				return p;
			}
			case "boost_started":
				p.title = "Spark Boost active";
				p.lines.add("Your own actions earn 2x Sparks for " + CelebrationText.boostMinutes(c) + " min");
				p.icon = art.spark();
				return p;
			case "prism_rain":
				p.title = "Prisms received";
				p.lines.add("+" + c.number("amount", 0) + " Prisms");
				p.icon = art.prism(c.number("amount", 1));
				return p;
			case "achievement_tier":
			{
				p.title = "Achievement unlocked!";
				p.lines.add(CelebrationText.title(c, state) + " · +" + c.number("prisms", 0) + " Prisms");
				p.icon = art.medallion(c.text("family"), art.tierMetal((int) c.number("tier", 1)), 32, false);
				return p;
			}
			case "chest_ready":
				p.title = "Chest ready";
				p.lines.add(CelebrationText.pretty(c.text("tier")) + " chest");
				p.lines.add(HINT);
				p.icon = casket(c.text("tier"), 1);
				return p;
			default:
				break;
		}
		p.title = CelebrationText.popupTitle(c, state);
		String sub = CelebrationText.subtitle(c, state);
		if (sub != null && !sub.isEmpty())
		{
			p.lines.addAll(text.wrap(sub, OsrsText.Face.P11, 300, 2));
		}
		p.icon = popupIcon(ms);
		if (p.icon == null)
		{
			p.right = bit(PixelArt.Pose.IDLE, 32, ms);
		}
		return p;
	}

	private BufferedImage popupIcon(double ms)
	{
		String tier = state == null ? "blaze" : state.flameTier;
		switch (c.kind)
		{
			case "streak_milestone":
				return art.flame(c.text("flameTier") == null ? tier : c.text("flameTier"), 30, ms);
			case "streak_lost":
				return art.flame("out", 30, ms);
			case "streak_repaired":
				return art.flame(tier, 30, ms);
			case Celebration.CHEST_OPEN:
				return casket(finalTier(), 1);
			case "league_result":
				return kite(leagueTier(), 1);
			case "monthly_badge":
			case MONTH_RECAP:
				return art.monthMedallion(c.text("key"), 32);
			default:
				return null;
		}
	}

	Rectangle popupOpening(int w, int h, double ms)
	{
		double edge = Math.min(ms, duration - ms);
		if (mode == Mode.CALM || calmed || edge >= POPUP_IN_MS)
		{
			return new Rectangle(0, 0, w, h);
		}
		int cycle = (int) Math.max(0, Math.floor(edge / POPUP_STEP_MS));
		int growCycles = POPUP_GROW_MS / POPUP_STEP_MS;
		int openCycles = POPUP_OPEN_MS / POPUP_STEP_MS;
		int bw = w;
		int bh = 2;
		if (cycle < growCycles)
		{
			bw = Math.min(w, (int) Math.ceil(w * (cycle + 1) / (double) growCycles / 2) * 2);
		}
		else
		{
			bh = Math.min(h, 2 + (int) Math.ceil((h - 2) * (cycle - growCycles + 1) / (double) openCycles / 2) * 2);
		}
		return new Rectangle((w - bw) / 2, (h - bh) / 2, bw, bh);
	}

	private void popup(Graphics2D frame, Rectangle view, double ms, double raw)
	{
		Popup p = popupContent(ms);
		int titleW = text.width("<u=ff981f>" + p.title, OsrsText.Face.B12);
		for (String line : p.lines)
		{
			titleW = Math.max(titleW, text.width(line, OsrsText.Face.P11));
		}
		int left = p.icon != null ? 52 : 12;
		int right = p.right != null ? 46 : 12;
		int w = Math.max(178, titleW + left + right + 4);
		int h = Math.max(60, 8 + 20 + 6 + 12 * p.lines.size() + (p.pips >= 0 ? 10 : 0) + 8);
		int x = view.x + (view.width - w) / 2;
		int y = view.y + POPUP_TOP;
		Rectangle open = popupOpening(w, h, raw);
		open.translate(x, y);
		popupBox.setBounds(open);
		Graphics2D g = (Graphics2D) frame.create();
		try
		{
			g.clipRect(open.x, open.y, open.width, open.height);
			popupBody(g, p, x, y, w, h, left, right, open);
		}
		finally
		{
			g.dispose();
		}
	}

	private void popupBody(Graphics2D g, Popup p, int x, int y, int w, int h, int left, int right, Rectangle open)
	{
		ui.notification(g, open.x, open.y, open.width, open.height);
		if (open.width < w || open.height < h)
		{
			g.clipRect(open.x + POPUP_EDGE, open.y + POPUP_EDGE, open.width - 2 * POPUP_EDGE, open.height - 2 * POPUP_EDGE);
		}
		int bx0 = p.icon == null ? 8 : left - 4;
		int bx1 = p.right == null ? w - 8 : w - right + 4;
		OsrsUi.widgetBox(g, x + bx0, y + 8, bx1 - bx0, 20);
		OsrsUi.widgetBox(g, x + bx0, y + 28, bx1 - bx0, h - 36);
		int cx = x + left + (w - left - right) / 2;
		text.draw(g, "<u=ff981f>" + p.title, cx, y + 22, OsrsText.Face.B12, OsrsUi.ORANGE, OsrsUi.SHADOW, OsrsText.Align.CENTER);
		int ly = y + 42;
		for (String line : p.lines)
		{
			text.draw(g, line, cx, ly, OsrsText.Face.P11, OsrsUi.WHITE, OsrsUi.SHADOW, OsrsText.Align.CENTER);
			ly += 12;
		}
		if (p.pips >= 0)
		{
			OsrsUi.pips(g, cx - 31, ly - 7, p.pips, 7);
		}
		if (p.icon != null)
		{
			g.drawImage(p.icon, x + 8 + (40 - p.icon.getWidth()) / 2, y + (h - p.icon.getHeight()) / 2, null);
		}
		if (p.right != null)
		{
			g.drawImage(p.right, x + w - 8 - (36 + p.right.getWidth()) / 2, y + (h - p.right.getHeight()) / 2, null);
		}
	}

	private void window(Graphics2D g, Rectangle view, double ms)
	{
		boolean chest = Celebration.CHEST_OPEN.equals(c.kind);
		int w = chest ? 300 : 260;
		int h = chest ? 196 : 150;
		int x = view.x + (view.width - w) / 2;
		int y = view.y + (view.height - h) / 2;
		ui.steel(g, x, y, w, h, 29);
		String title;
		if (chest)
		{
			title = CelebrationText.pretty(finalTier()) + " chest";
		}
		else if ("league_result".equals(c.kind))
		{
			title = CelebrationText.pretty(leagueTier()) + " League";
		}
		else if ("streak_lost".equals(c.kind))
		{
			title = "Streak ended";
		}
		else
		{
			title = "Streak repaired";
		}
		text.draw(g, title, x + w / 2, y + 21, OsrsText.Face.B12, OsrsUi.ORANGE, OsrsUi.SHADOW, OsrsText.Align.CENTER);
		ui.close(g, OsrsUi.WINDOW_CLOSE, x + w - 29, y + 3);
		if (chest)
		{
			chestWindow(g, x, y, w, h, ms);
			return;
		}
		if ("league_result".equals(c.kind))
		{
			leagueWindow(g, x, y, ms);
			return;
		}
		boolean lost = "streak_lost".equals(c.kind);
		BufferedImage flame = art.flame(lost ? "out" : state == null ? "blaze" : state.flameTier, 30, ms);
		g.drawImage(flame, x + 26, y + 50, null);
		String head = lost ? "Your " + c.number("lost", 0) + "-day streak ended" : c.number("streak", 0) + " days and still burning";
		text.draw(g, text.fit(head, OsrsText.Face.B12, 190), x + 158, y + 62, OsrsText.Face.B12, lost ? OsrsUi.WHITE : OsrsUi.YELLOW, OsrsUi.SHADOW, OsrsText.Align.CENTER);
		List<String> lines = text.wrap(lost ? CelebrationText.subtitle(c, state) : "Your flame is back.", OsrsText.Face.P11, 180, 2);
		int ly = y + 80;
		for (String line : lines)
		{
			text.draw(g, line, x + 158, ly, OsrsText.Face.P11, OsrsUi.GREY, OsrsUi.SHADOW, OsrsText.Align.CENTER);
			ly += 13;
		}
		drawBit(g, lost ? PixelArt.Pose.SAD : PixelArt.Pose.CHEER, 32, x + 200, y + 100, ms);
	}

	private void chestWindow(Graphics2D g, int x, int y, int w, int h, double ms)
	{
		boolean open = ms >= CRIT_END;
		g.drawImage(heroCasket(2, ms), x + 16 + shake(ms), y + 48, null);
		if (open)
		{
			String rarity = rarity();
			text.draw(g, CelebrationText.pretty(rarity) + "!", x + 190, y + 62, OsrsText.Face.B12, rarityColour(rarity), OsrsUi.SHADOW, OsrsText.Align.CENTER);
			text.draw(g, "Your chest contained:", x + 190, y + 80, OsrsText.Face.P11, OsrsUi.ORANGE, OsrsUi.SHADOW, OsrsText.Align.CENTER);
			List<Item> items = items();
			int sx = x + 190 - (items.size() * 52 - 8) / 2;
			for (int i = 0; i < items.size(); i++)
			{
				OsrsUi.widgetBox(g, sx + i * 52, y + 88, 44, 38);
				ui.slotItem(g, items.get(i).icon, sx + i * 52 + 4, y + 91, items.get(i).quantity);
			}
			text.draw(g, text.fit(CelebrationText.reward(c.data), OsrsText.Face.P12, 170), x + 190, y + 146, OsrsText.Face.P12, OsrsUi.WHITE, OsrsUi.SHADOW, OsrsText.Align.CENTER);
			String up = upgradeLine();
			if (up != null)
			{
				text.draw(g, up, x + 190, y + 162, OsrsText.Face.P11, OsrsUi.YELLOW, OsrsUi.SHADOW, OsrsText.Align.CENTER);
			}
		}
		drawBit(g, PixelArt.Pose.CHEER, 32, x + 20, y + 130, ms);
	}

	private void leagueWindow(Graphics2D g, int x, int y, double ms)
	{
		String result = c.text("result");
		g.drawImage(kite(leagueTier(), 2), x + 14, y + 44, null);
		String head;
		PixelArt.Pose pose = PixelArt.Pose.IDLE;
		if ("demoted".equals(result))
		{
			head = "You moved down to " + CelebrationText.pretty(leagueTier()) + ".";
			pose = PixelArt.Pose.WORRIED;
		}
		else if ("unranked".equals(result))
		{
			head = "You were not ranked this week.";
			pose = PixelArt.Pose.SAD;
		}
		else
		{
			head = "You stayed in " + CelebrationText.pretty(leagueTier()) + ".";
		}
		int ty = y + 58;
		for (String part : text.wrap(head, OsrsText.Face.P12, 156, 2))
		{
			text.draw(g, part, x + 172, ty, OsrsText.Face.P12, OsrsUi.WHITE, OsrsUi.SHADOW, OsrsText.Align.CENTER);
			ty += 14;
		}
		String rank = "unranked".equals(result) ? "Earn Sparks yourself to join next week's table." : "Rank " + c.number("rank", 0) + " · " + c.number("sparks", 0) + " Sparks";
		for (String part : text.wrap(rank, OsrsText.Face.P11, 156, 2))
		{
			text.draw(g, part, x + 172, ty, OsrsText.Face.P11, OsrsUi.GREY, OsrsUi.SHADOW, OsrsText.Align.CENTER);
			ty += 12;
		}
		String line = promotionLine();
		if (line != null)
		{
			text.draw(g, text.fit(line, OsrsText.Face.P11, 156), x + 172, ty, OsrsText.Face.P11, OsrsUi.YELLOW, OsrsUi.SHADOW, OsrsText.Align.CENTER);
			ty += 12;
		}
		String recap = CelebrationText.weekRecap(c);
		if (recap != null)
		{
			for (String part : text.wrap(recap, OsrsText.Face.P11, 156, 2))
			{
				text.draw(g, part, x + 172, ty + 4, OsrsText.Face.P11, OsrsUi.GREY, OsrsUi.SHADOW, OsrsText.Align.CENTER);
				ty += 12;
			}
		}
		drawBit(g, pose, 32, x + 34, y + 110, ms);
	}

	private String promotionLine()
	{
		RewardsState.League league = state == null ? null : state.league;
		if (league != null && league.promotionLine != null && "combined".equals(league.board))
		{
			return "Promotion line: " + league.promotionLine;
		}
		long prisms = c.number("prisms", 0);
		return prisms > 0 ? "+" + prisms + " Prisms" : null;
	}

	private void scroll(Graphics2D g, Rectangle view, double ms)
	{
		int x = view.x + (view.width - SCROLL_W) / 2;
		int y = view.y + (view.height - SCROLL_H) / 2;
		BufferedImage scroll = GameAssets.Shipped.get("scroll");
		if (scroll != null)
		{
			g.drawImage(scroll, x, y, null);
		}
		List<int[]> sparkles = new ArrayList<>();
		String hint = null;
		PixelArt.Pose fallbackPose = PixelArt.Pose.CHEER;
		switch (kindKey.startsWith("chest_open") ? "chest" : kindKey.startsWith("league_result") ? "league" : c.kind)
		{
			case "streak_milestone":
				milestone(g, x, y, ms, sparkles);
				hint = c.text("chestId") != null ? HINT : null;
				break;
			case "chest":
				bigChest(g, x, y, ms, sparkles);
				fallbackPose = PixelArt.Pose.WOW;
				break;
			case "league":
				promotion(g, x, y, ms);
				hint = HINT;
				break;
			case "monthly_badge":
				badge(g, x, y, ms, sparkles);
				break;
			case MONTH_RECAP:
				recap(g, x, y);
				hint = "See your badges on the Rewards hub";
				fallbackPose = PixelArt.Pose.WAVE;
				break;
			default:
				welcome(g, x, y, ms, sparkles);
				fallbackPose = PixelArt.Pose.WAVE;
		}
		drawBit(g, fallbackPose, BIT_PX, x + BIT_X, y + BIT_Y, ms);
		ui.close(g, OsrsUi.SCROLL_CLOSE, x + 419, y + 59);
		if (hint != null)
		{
			ink(g, text.fit(hint, OsrsText.Face.P11, band(256)), x + 256, y + 281, OsrsText.Face.P11, OsrsUi.INK, null, OsrsText.Align.CENTER);
		}
		if (!still())
		{
			twinkles(g, x, y, sparkles, ms);
		}
	}

	private void head(Graphics2D g, int x, int y, String head, String title)
	{
		ink(g, head, x + 256, y + 86, OsrsText.Face.QUILL8, OsrsUi.INK, null, OsrsText.Align.CENTER);
		ink(g, text.fit(title, OsrsText.Face.P12, 340), x + 256, y + 106, OsrsText.Face.P12, OsrsUi.INK2, null, OsrsText.Align.CENTER);
	}

	private void milestone(Graphics2D g, int x, int y, double ms, List<int[]> sparkles)
	{
		long days = c.number("days", 0);
		head(g, x, y, "Congratulations!", "You have reached a " + days + "-day streak!");
		String tier = c.text("flameTier") == null ? PixelArt.flameTier((int) days) : c.text("flameTier");
		if (ms >= 150)
		{
			place(g, art.flame(tier, 60, ms), x + 112, y + 128);
		}
		long shown = ms >= 1750 ? days : ms < 850 ? 0 : Math.round(days * outExpo.at((ms - 850) / 900.0));
		bigNumber(g, String.valueOf(shown), x + 256, y + 196);
		ink(g, "day streak", x + 256, y + 214, OsrsText.Face.QUILL_MED, OsrsUi.INK, null, OsrsText.Align.CENTER);
		String chestTier = milestoneChestTier();
		if (chestTier != null && ms >= 2050)
		{
			place(g, casket(chestTier, 3), x + 318, y + 112);
		}
		String reward = milestoneReward(chestTier);
		if (reward != null)
		{
			ink(g, text.fit(reward, OsrsText.Face.P12, band(256)), x + 256, y + 244, OsrsText.Face.P12, OsrsUi.INK2, null, OsrsText.Align.CENTER);
		}
		if (state != null)
		{
			ink(g, text.fit("Longest streak: " + Math.max(state.longest, days) + " days", OsrsText.Face.P12, band(256)), x + 256, y + 262, OsrsText.Face.P12, OsrsUi.INK, null, OsrsText.Align.CENTER);
		}
		if (ms >= 1750)
		{
			sparkles.add(new int[]{x + 104, y + 132});
			sparkles.add(new int[]{x + 170, y + 150});
			sparkles.add(new int[]{x + 330, y + 120});
			sparkles.add(new int[]{x + 412, y + 196});
		}
	}

	private String milestoneChestTier()
	{
		String id = c.text("chestId");
		if (id == null || state == null)
		{
			return id == null ? null : "gold";
		}
		for (RewardsState.Chest chest : state.chests)
		{
			if (id.equals(chest.id))
			{
				return chest.tier;
			}
		}
		return "gold";
	}

	private String milestoneReward(String chestTier)
	{
		long freezes = c.number("freezes", 0);
		String chest = chestTier == null ? null : CelebrationText.pretty(chestTier) + " chest";
		String freeze = freezes <= 0 ? null : freezes == 1 ? "1 Streak Freeze" : freezes + " Streak Freezes";
		if (chest != null && freeze != null)
		{
			return chest + " + " + freeze;
		}
		return chest != null ? chest : freeze;
	}

	private void bigNumber(Graphics2D g, String value, int cx, int baseline)
	{
		ink(g, value, cx, baseline, OsrsText.Face.QUILL_CAPS, OsrsUi.BIG_NUMBER, OsrsUi.BIG_NUMBER_SHADOW, OsrsText.Align.CENTER);
	}

	private void bigChest(Graphics2D g, int x, int y, double ms, List<int[]> sparkles)
	{
		head(g, x, y, "Congratulations!", "You open the " + CelebrationText.pretty(finalTier()) + " chest!");
		place(g, heroCasket(3, ms), x + 92 + shake(ms), y + 126);
		if (ms < CRIT_END)
		{
			return;
		}
		String rarity = rarity();
		ink(g, CelebrationText.pretty(rarity) + "!", x + 256, y + 148, OsrsText.Face.QUILL_MED, rarityColour(rarity), new Color(0x3A2410), OsrsText.Align.CENTER);
		ink(g, "You are awarded:", x + 300, y + 172, OsrsText.Face.P12, OsrsUi.INK, null, OsrsText.Align.CENTER);
		List<Item> items = items();
		int sx = x + 300 - (items.size() * 44 - 8) / 2;
		for (int i = 0; i < items.size(); i++)
		{
			ui.slotItem(g, items.get(i).icon, sx + i * 44, y + 180, items.get(i).quantity);
		}
		int ly = y + 228;
		for (String line : text.wrap(CelebrationText.reward(c.data), OsrsText.Face.P12, 140, 2))
		{
			ink(g, line, x + 290, ly, OsrsText.Face.P12, OsrsUi.INK2, null, OsrsText.Align.CENTER);
			ly += 14;
		}
		String up = upgradeLine();
		if (up != null)
		{
			ink(g, text.fit(up, OsrsText.Face.P12, 140), x + 290, ly, OsrsText.Face.P12, OsrsUi.INK_ACCENT, null, OsrsText.Align.CENTER);
			ly += 14;
		}
		if (state != null)
		{
			ink(g, "Prisms: " + state.prisms, x + 290, Math.max(y + 262, ly + 4), OsrsText.Face.P12, OsrsUi.INK, null, OsrsText.Align.CENTER);
		}
		BufferedImage rosette = GameAssets.Shipped.get("rosette");
		if (rosette != null)
		{
			g.drawImage(rosette, x, y, null);
		}
		sparkles.add(new int[]{x + 96, y + 124});
		sparkles.add(new int[]{x + 196, y + 134});
		sparkles.add(new int[]{x + 178, y + 214});
	}

	private void promotion(Graphics2D g, int x, int y, double ms)
	{
		String result = c.text("result");
		boolean champion = "champion".equals(result);
		String next = leagueTier();
		String from = c.text("tier");
		head(g, x, y, champion ? "Champion!" : "Promoted!",
			champion ? "You are the champion of the " + CelebrationText.pretty(from) + " League!" : "You have been promoted to the " + CelebrationText.pretty(next) + " League!");
		boolean flipped = ms >= 1250 || champion;
		BufferedImage shield = kite(flipped ? next : from, 3);
		if (!still() && ms >= 1250 && ms < 1250 + CRIT_FLASH && !champion)
		{
			shield = PixelArt.outlined(shield, 0xFFFFFFFF);
		}
		place(g, shield, x + 84, y + 110);
		Color metal = metalLight(flipped ? next : from);
		ink(g, CelebrationText.pretty(flipped ? next : from) + " League", x + 256, y + 140, OsrsText.Face.QUILL_MED, metal, new Color(0x2A1A10), OsrsText.Align.CENTER);
		int ry = y + 160;
		for (String[] row : CelebrationText.weekRows(c))
		{
			ink(g, row[0], x + 200, ry, OsrsText.Face.P12, OsrsUi.INK, null, OsrsText.Align.LEFT);
			ink(g, row[1], x + 330, ry, OsrsText.Face.P12, OsrsUi.INK_ACCENT, null, OsrsText.Align.RIGHT);
			ry += 15;
		}
		long prisms = c.number("prisms", 0);
		if (prisms > 0)
		{
			ink(g, "+" + prisms + " Prisms", x + promotionX(), y + 244, OsrsText.Face.P12, OsrsUi.INK2, null, OsrsText.Align.CENTER);
		}
		String season = CelebrationText.seasonLine(c, state);
		if (season != null)
		{
			ink(g, text.fit(season, OsrsText.Face.P12, TROPHY_X - TEXT_LEFT - 4), x + promotionX(), y + 262, OsrsText.Face.P12, OsrsUi.INK, null, OsrsText.Align.CENTER);
		}
		BufferedImage trophy = trophy(champion ? "dragon" : next);
		place(g, trophy, x + TROPHY_X, y + 160 - Math.max(0, trophy.getHeight() - 96));
	}

	private void badge(Graphics2D g, int x, int y, double ms, List<int[]> sparkles)
	{
		String key = c.text("key");
		String month = CelebrationText.monthName(c.text("month"));
		head(g, x, y, "Congratulations!", "You have earned the " + CelebrationText.pretty(key) + " badge!");
		place(g, art.monthMedallion(key, 64), x + 224, y + 120);
		if (ms >= 600 || still())
		{
			ink(g, CelebrationText.pretty(key) + " badge", x + 256, y + 214, OsrsText.Face.QUILL_MED, OsrsUi.INK, null, OsrsText.Align.CENTER);
			ink(g, text.fit(month + " challenge complete", OsrsText.Face.P12, band(256)), x + 256, y + 244, OsrsText.Face.P12, OsrsUi.INK2, null, OsrsText.Align.CENTER);
		}
		sparkles.add(new int[]{x + 214, y + 124});
		sparkles.add(new int[]{x + 296, y + 150});
		sparkles.add(new int[]{x + 250, y + 186});
	}

	private void recap(Graphics2D g, int x, int y)
	{
		String month = CelebrationText.monthName(c.text("month"));
		head(g, x, y, month + " recap", "Here is how your month went.");
		place(g, art.monthMedallion(c.text("key"), 64), x + 100, y + 128);
		int ry = y + 140;
		for (String[] row : CelebrationText.recapRows(c))
		{
			ink(g, row[0], x + 212, ry, OsrsText.Face.P12, OsrsUi.INK, null, OsrsText.Align.LEFT);
			ink(g, row[1], x + 400, ry, OsrsText.Face.P12, OsrsUi.INK2, null, OsrsText.Align.RIGHT);
			ry += 16;
		}
		ink(g, text.fit("See you in " + CelebrationText.nextMonthName(c.text("month")) + "!", OsrsText.Face.P12, band(256)), x + 256, y + 262, OsrsText.Face.P12, OsrsUi.INK, null, OsrsText.Align.CENTER);
	}

	private void welcome(Graphics2D g, int x, int y, double ms, List<int[]> sparkles)
	{
		long amount = c.number("amount", 100);
		head(g, x, y, "Welcome to Rewards!", "Here is a gift to get you started.");
		if (ms >= 100)
		{
			place(g, PixelArt.scale(art.prism(25), 3), x + 92, y + 120);
		}
		long shown = ms >= 1500 ? amount : ms < 600 ? 0 : Math.round(amount * outExpo.at((ms - 600) / 900.0));
		bigNumber(g, String.valueOf(shown), x + 280, y + 196);
		ink(g, "Prisms", x + 280, y + 214, OsrsText.Face.QUILL_MED, OsrsUi.INK, null, OsrsText.Align.CENTER);
		int ly = y + 244;
		for (String line : text.wrap("Your first item in the Rewards shop costs just 50 Prisms", OsrsText.Face.P12, band(256), 2))
		{
			ink(g, line, x + 256, ly, OsrsText.Face.P12, OsrsUi.INK2, null, OsrsText.Align.CENTER);
			ly += 18;
		}
		if (ms >= 1500)
		{
			sparkles.add(new int[]{x + 100, y + 126});
			sparkles.add(new int[]{x + 190, y + 140});
			sparkles.add(new int[]{x + 160, y + 210});
		}
	}

	private void place(Graphics2D g, BufferedImage image, int x, int y)
	{
		g.drawImage(image, x, y, null);
		placed.add(new Placed(image, x, y));
	}

	private void ink(Graphics2D g, String value, int x, int baseline, OsrsText.Face face, Color colour, Color shadow, OsrsText.Align align)
	{
		int w = text.draw(g, value, x, baseline, face, colour, shadow, align);
		int left = align == OsrsText.Align.CENTER ? x - w / 2 : align == OsrsText.Align.RIGHT ? x - w : x;
		int tall = face == OsrsText.Face.QUILL_CAPS ? 30 : face == OsrsText.Face.QUILL_MED ? 16 : 12;
		inked.add(new Rectangle(left, baseline - tall, w, tall + 3));
	}

	private void twinkles(Graphics2D g, int x, int y, List<int[]> at, double ms)
	{
		int frameMs = art.twinkleMs();
		int[] steps = {0, 1, 2, 1, 0};
		for (int i = 0; i < at.size(); i++)
		{
			long cycle = steps.length * frameMs + twinkleWait[i % twinkleWait.length];
			long t = ((long) ms + i * 170L) % cycle;
			if (t >= steps.length * frameMs)
			{
				continue;
			}
			BufferedImage sparkle = art.twinkle(steps[(int) (t / frameMs)], theme);
			g.drawImage(sparkle, at.get(i)[0] - sparkle.getWidth() / 2, at.get(i)[1] - sparkle.getHeight() / 2, null);
		}
	}

	private int shake(double ms)
	{
		if (still() || ms < 300 || ms >= CRIT_END)
		{
			return 0;
		}
		int amplitude = ms < CRIT_START ? 1 : 2;
		return ((long) (ms / SHAKE_STEP)) % 2 == 0 ? amplitude : -amplitude;
	}

	private BufferedImage heroCasket(int k, double ms)
	{
		String from = c.text("tier") == null ? finalTier() : c.text("tier");
		String to = finalTier();
		int a = tierIndex(from);
		int b = tierIndex(to);
		if (still() || b <= a || ms >= CRIT_END)
		{
			return casket(ms >= CRIT_END || still() ? to : from, k);
		}
		if (ms < CRIT_START)
		{
			return casket(from, k);
		}
		double stepMs = (CRIT_END - CRIT_START) / (double) (b - a);
		int step = (int) Math.min(b - a, Math.floor((ms - CRIT_START) / stepMs) + 1);
		BufferedImage image = casket(TIERS[a + step], k);
		double since = ms - CRIT_START - (step - 1) * stepMs;
		return since < CRIT_FLASH ? PixelArt.outlined(image, 0xFFFFFFFF) : image;
	}

	static int tierIndex(String tier)
	{
		for (int i = 0; i < TIERS.length; i++)
		{
			if (TIERS[i].equals(tier))
			{
				return i;
			}
		}
		return 0;
	}

	private String finalTier()
	{
		String tier = c.text("finalTier");
		return tier == null ? c.text("tier") == null ? "wooden" : c.text("tier") : tier;
	}

	private String rarity()
	{
		JsonObject reward = RewardsState.object(c.data, "reward");
		String rarity = reward == null ? null : RewardsState.text(reward, "rarity");
		return rarity == null ? "common" : rarity;
	}

	private String upgradeLine()
	{
		if (!c.flag("upgraded"))
		{
			return null;
		}
		String from = c.text("tier");
		return from == null || from.equals(finalTier()) ? "Upgraded!" : "Upgraded from " + CelebrationText.pretty(from) + "!";
	}

	private String leagueTier()
	{
		String next = c.text("newTier");
		return next == null ? c.text("tier") == null ? "bronze" : c.text("tier") : next;
	}

	Color rarityColour(String rarity)
	{
		String hex = tokens.str("osrs", "rarity", rarity == null ? "common" : rarity);
		return hex == null ? Color.WHITE : RewardsTokens.parse(hex);
	}

	Color metalLight(String metal)
	{
		String hex = tokens.str("osrs", "metal", metal == null ? "bronze" : metal, "light");
		return hex == null ? OsrsUi.WHITE : RewardsTokens.parse(hex);
	}

	static final class Item
	{
		final BufferedImage icon;
		final long quantity;

		Item(BufferedImage icon, long quantity)
		{
			this.icon = icon;
			this.quantity = quantity;
		}
	}

	List<Item> items()
	{
		List<Item> out = new ArrayList<>();
		JsonObject reward = RewardsState.object(c.data, "reward");
		if (reward == null)
		{
			return out;
		}
		String kind = RewardsState.text(reward, "kind");
		long amount = RewardsState.number(reward, "amount", 0);
		if ("prisms".equals(kind))
		{
			out.add(new Item(art.prism(amount), amount));
		}
		else if ("boost".equals(kind))
		{
			out.add(new Item(art.spark(), 1));
		}
		else if ("freeze".equals(kind))
		{
			BufferedImage cube = PixelArt.scale(art.freeze(), 2);
			BufferedImage slot = new BufferedImage(36, 32, BufferedImage.TYPE_INT_ARGB);
			Graphics2D s = slot.createGraphics();
			s.drawImage(cube, 6, 4, null);
			s.dispose();
			out.add(new Item(slot, Math.max(1, amount)));
		}
		else
		{
			out.add(new Item(casket(finalTier(), 1), 1));
		}
		long bonus = RewardsState.number(reward, "bonusPrisms", 0);
		if (bonus > 0)
		{
			out.add(new Item(art.prism(bonus), bonus));
		}
		return out;
	}

	BufferedImage casket(String tier, int k)
	{
		String key = tier == null ? "wooden" : tier;
		BufferedImage shipped = GameAssets.Shipped.get("casket-" + key + "-" + k);
		if (shipped != null)
		{
			return shipped;
		}
		JsonElement stock = tokens.at("osrs", "assets", "casket", "tiers", key, "stockItem");
		BufferedImage item = stock == null ? null : ui.assets.item(stock.getAsInt());
		return item != null ? PixelArt.scale(item, k) : art.casket(key, k);
	}

	BufferedImage kite(String metal, int k)
	{
		BufferedImage shipped = GameAssets.Shipped.get("kite-" + (metal == null ? "bronze" : metal) + "-" + k);
		if (shipped != null)
		{
			return shipped;
		}
		JsonElement id = tokens.at("osrs", "assets", "kiteshield", metal == null ? "bronze" : metal);
		BufferedImage item = id == null || !id.isJsonPrimitive() ? null : ui.assets.item(id.getAsInt());
		return item != null ? PixelArt.scale(item, k) : art.kite(metal, k);
	}

	BufferedImage trophy(String metal)
	{
		BufferedImage shipped = GameAssets.Shipped.get("trophy-" + (metal == null ? "bronze" : metal) + "-3");
		if (shipped != null)
		{
			return shipped;
		}
		JsonElement id = tokens.at("osrs", "assets", "trophy", metal == null ? "bronze" : metal);
		BufferedImage item = id == null || !id.isJsonPrimitive() ? null : ui.assets.item(id.getAsInt());
		return item != null ? PixelArt.scale(item, 3) : art.medallion("podium", metal, 64, false);
	}

	private BufferedImage bit(PixelArt.Pose pose, int px, double ms)
	{
		return art.bit(pose, px, state == null ? null : state.bitColorKey, state == null ? null : state.bitColor);
	}

	private void drawBit(Graphics2D g, PixelArt.Pose fallback, int px, int x, int y, double ms)
	{
		BitActing.Frame frame = acting.state(kindKey, ms, still());
		PixelArt.Pose pose = fallback;
		int dy = 0;
		if (frame != null)
		{
			pose = frame.pose;
			dy = (int) Math.round(frame.dy * px / (px >= 64 ? 72.0 : 48.0));
		}
		else if (acting.role(kindKey) != null && !still())
		{
			return;
		}
		if (dy == 0 && pose == PixelArt.Pose.IDLE && !still())
		{
			dy = ((long) (ms / 600)) % 2 == 0 ? 0 : -1;
		}
		BufferedImage image = bit(pose, px, ms);
		g.drawImage(image, x, y + dy, null);
		bitBox.setBounds(x, y + dy, image.getWidth(), image.getHeight());
		bitImage = image;
	}

	private static int band(int cx)
	{
		return 2 * (cx - TEXT_LEFT);
	}

	private static int promotionX()
	{
		return (TEXT_LEFT + TROPHY_X) / 2;
	}
}
