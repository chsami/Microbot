package net.runelite.client.plugins.microbot.rewards;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.SplittableRandom;

final class CelebrationScene
{
	enum Mode
	{
		FULL, CALM, TOAST
	}

	static final int TOAST_MS = 3000;
	static final int CALM_MS = 2600;
	static final int PRISM_RAIN_MS = 2500;
	static final double MINOR_MIN = 0.85;
	static final double MINOR_MAX = 1.4;
	static final double MINOR_W = 260;
	static final double MINOR_TOP = 0.07;
	static final Font TITLE = new Font(Font.SANS_SERIF, Font.BOLD, 17);
	static final Font BODY = new Font(Font.SANS_SERIF, Font.PLAIN, 12);
	static final Font BIG = new Font(Font.SANS_SERIF, Font.BOLD, 44);
	static final Font LABEL = new Font(Font.SANS_SERIF, Font.BOLD, 12);
	static final Font MINOR_TITLE = new Font(Font.SANS_SERIF, Font.BOLD, 15);
	static final Font MINOR_BODY = new Font(Font.SANS_SERIF, Font.PLAIN, 11);
	static final Font TOAST_FONT = new Font(Font.SANS_SERIF, Font.BOLD, 13);
	static final Color TEXT = new Color(0xF4F1FA);
	static final Color MUTED = new Color(0xB9B2C9);

	final Celebration c;
	final Mode mode;
	private final RewardsState state;
	private final RewardsArt art;
	private final RewardsTokens tokens;
	private final Particles particles;
	private final RewardsTokens.Theme theme;
	private final SplittableRandom rng;
	final String override;
	private final Ease outBack;
	private final Ease outExpo;
	private final double[] spring;
	private final BitActing acting;
	private final StageScene stage;
	private StageScene.PrismRain rain;
	private final long duration;
	private final boolean[] fired = new boolean[12];
	private double last;
	private boolean calmed;

	CelebrationScene(Celebration c, RewardsState state, Mode mode, RewardsArt art, Particles particles, String theme, String override)
	{
		this.c = c;
		this.state = state;
		this.mode = mode;
		this.art = art;
		this.tokens = art.tokens;
		this.particles = particles;
		this.theme = tokens.theme(theme);
		this.rng = new SplittableRandom(c.seed());
		this.override = override;
		outBack = new Ease(tokens.bezier("outBack"));
		outExpo = new Ease(tokens.bezier("outExpo"));
		spring = tokens.spring();
		acting = new BitActing(tokens);
		stage = mode != Mode.TOAST && override == null && StageScene.handles(tokens, c)
			? new StageScene(c, state, art, mode == Mode.FULL ? particles : null, rng, shapes(), mode == Mode.CALM) : null;
		duration = duration();
		if (particles != null)
		{
			particles.clear();
		}
	}

	long duration()
	{
		if (mode == Mode.TOAST)
		{
			return TOAST_MS;
		}
		if (stage != null)
		{
			return stage.duration;
		}
		if (mode == Mode.CALM)
		{
			return CALM_MS;
		}
		switch (c.kind)
		{
			case "league_result":
				return (long) tokens.num(2500, "midMoment", "durationMs", "league_result");
			case "achievement_tier":
			case "streak_lost":
			case "streak_repaired":
				return (long) tokens.num(3000, "midMoment", "durationMs", c.kind);
			case "prism_rain":
				return PRISM_RAIN_MS;
			default:
				return (long) tokens.num(tokens.durationMs(c.kind), "minorSlot", "durationMs", c.kind);
		}
	}

	void calm()
	{
		calmed = true;
		if (particles != null)
		{
			particles.clear();
		}
	}

	boolean calmed()
	{
		return calmed;
	}

	boolean draw(Graphics2D g, int w, int h, double ms)
	{
		if (ms >= duration)
		{
			return false;
		}
		RewardsArt.smooth(g);
		float dt = (float) Math.max(0, (ms - last) / 1000.0);
		last = ms;
		if (mode == Mode.TOAST)
		{
			toast(g, w, ms);
			return true;
		}
		if (particles != null && !calmed && mode == Mode.FULL)
		{
			particles.update(dt);
		}
		if (stage != null)
		{
			return stage.draw(g, w, h, ms, calmed);
		}
		if (mode == Mode.CALM)
		{
			calmCard(g, w, h, ms);
			return true;
		}
		switch (c.kind)
		{
			case "daily_goal":
				dailyGoal(g, w, h, ms);
				break;
			case "streak_extended":
				streakExtended(g, w, h, ms);
				break;
			case "quest_complete":
				quest(g, w, h, ms);
				break;
			case "achievement_tier":
				achievement(g, w, h, ms);
				break;
			case "league_result":
				league(g, w, h, ms);
				break;
			case "prism_rain":
				prismRain(g, w, h, ms);
				break;
			case "freeze_used":
				freeze(g, w, h, ms);
				break;
			case "streak_lost":
				lost(g, w, h, ms);
				break;
			case "streak_repaired":
				repaired(g, w, h, ms);
				break;
			default:
				calmCard(g, w, h, ms);
				return true;
		}
		if (particles != null && !calmed)
		{
			particles.draw(g, theme.additive);
		}
		return true;
	}

	private void prismRain(Graphics2D g, int w, int h, double ms)
	{
		long amount = c.number("amount", 0);
		if (rain == null)
		{
			rain = new StageScene.PrismRain(tokens, art, c.seed(), amount, state == null ? 0 : state.prisms - amount, CelebrationText.reason(c.text("reason")));
		}
		double scale = Math.max(0.5, Math.min(2.4, Math.min(w / 600.0, h / 360.0)));
		rain.draw(g, w, h, ms, w / 2.0, h * 0.42, scale, exitAlpha(ms));
	}

	private double minorScale(int w, int h)
	{
		return Math.max(MINOR_MIN, Math.min(MINOR_MAX, Math.min(w / 600.0, h / 360.0)));
	}

	private double minorTop(int h)
	{
		return Math.max(MINOR_TOP * h, 8);
	}

	private void midBackdrop(Graphics2D g, int w, int h, double ms)
	{
		JsonArray fill = tokens.at("midMoment", "backdrop", "fill").getAsJsonArray();
		double a = Math.min(Ease.window(ms, 0, tokens.num(200, "midMoment", "backdrop", "inMs")), 1 - Ease.window(ms, duration - 250, 250));
		g.setColor(new Color(fill.get(0).getAsInt(), fill.get(1).getAsInt(), fill.get(2).getAsInt(), (int) Math.round(255 * fill.get(3).getAsDouble() * Ease.clamp(a))));
		g.fill(new Rectangle2D.Double(0, 0, w, h));
	}

	private void cardBit(Graphics2D k, String role, double ms, double cw, double ch, double height)
	{
		BitActing.Frame frame = acting.state(role, ms, calmed);
		if (frame != null)
		{
			art.bit(k, frame, cw / 2 - 30, -ch / 2, height, ms / 1000.0, -cw / 2, 0);
		}
	}

	private boolean once(int index, double at, double ms)
	{
		if (fired[index] || ms < at)
		{
			return false;
		}
		fired[index] = true;
		return !calmed && particles != null;
	}

	private Color[] palette()
	{
		if (theme.palette != null)
		{
			return theme.palette;
		}
		Color[] hues = new Color[6];
		double base = last / 6000.0 * 360;
		for (int i = 0; i < hues.length; i++)
		{
			hues[i] = RewardsArt.hsl(base + i * 60, .9, .62);
		}
		return hues;
	}

	private int[] shapes()
	{
		int[] shapes = new int[theme.shapes.length];
		for (int i = 0; i < shapes.length; i++)
		{
			shapes[i] = Particles.shape(theme.shapes[i]);
		}
		return shapes;
	}

	private int count(String kind, int index)
	{
		int[] counts = tokens.particleCounts(kind);
		return counts.length == 0 ? 0 : counts[Math.min(index, counts.length - 1)];
	}

	private double enterScale(double ms)
	{
		return 0.6 + 0.4 * Ease.spring(ms / 1000.0, spring);
	}

	private double exitAlpha(double ms)
	{
		double out = Ease.window(ms, duration - 250, 250);
		double in = Ease.window(ms, 0, 150);
		return Math.min(in, 1 - out);
	}

	private Graphics2D cardSpace(Graphics2D g, double cx, double cy, double scale, double alpha)
	{
		Graphics2D k = (Graphics2D) g.create();
		k.translate(cx, cy);
		k.scale(scale, scale);
		k.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) Ease.clamp(alpha)));
		return k;
	}

	private void cardBack(Graphics2D k, double cw, double ch, Color accent, double glow)
	{
		RoundRectangle2D shape = new RoundRectangle2D.Double(-cw / 2, -ch / 2, cw, ch, 18, 18);
		for (int i = 3; i >= 1; i--)
		{
			k.setColor(new Color(0, 0, 0, 30));
			k.fill(new RoundRectangle2D.Double(-cw / 2 - i, -ch / 2 + 2 - i + 2, cw + 2 * i, ch + 2 * i, 18 + 2 * i, 18 + 2 * i));
		}
		if (glow > 0)
		{
			for (int i = 4; i >= 1; i--)
			{
				k.setColor(RewardsArt.alpha(accent, 0.1 * glow));
				k.setStroke(new BasicStroke(i * 3f));
				k.draw(shape);
			}
		}
		k.setPaint(new GradientPaint(0, (float) (-ch / 2), RewardsArt.alpha(art.panelHi, 0.97), 0, (float) (ch / 2), RewardsArt.alpha(art.panel, 0.97)));
		k.fill(shape);
		k.setPaint(new GradientPaint(0, (float) (-ch / 2), new Color(255, 255, 255, 28), 0, (float) (-ch / 2 + 18), new Color(255, 255, 255, 0)));
		k.fill(shape);
		k.setColor(accent);
		k.setStroke(new BasicStroke(1.5f));
		k.draw(shape);
	}

	static String fit(FontMetrics fm, String text, double maxWidth)
	{
		if (fm.stringWidth(text) <= maxWidth)
		{
			return text;
		}
		String shown = text;
		while (shown.length() > 1 && fm.stringWidth(shown + "…") > maxWidth)
		{
			shown = shown.substring(0, shown.length() - 1);
		}
		return shown + "…";
	}

	static void text(Graphics2D g, String text, Font font, Color color, double cx, double baseline)
	{
		text(g, text, font, color, cx, baseline, Double.MAX_VALUE);
	}

	static void text(Graphics2D g, String text, Font font, Color color, double cx, double baseline, double maxWidth)
	{
		if (text == null || text.isEmpty())
		{
			return;
		}
		g.setFont(font);
		FontMetrics fm = g.getFontMetrics();
		String shown = fit(fm, text, maxWidth);
		float x = (float) (cx - fm.stringWidth(shown) / 2.0);
		g.setColor(new Color(0, 0, 0, 120));
		g.drawString(shown, x, (float) baseline + 1);
		g.setColor(color);
		g.drawString(shown, x, (float) baseline);
	}

	static void textLeft(Graphics2D g, String text, Font font, Color color, double x, double baseline, double maxWidth)
	{
		if (text == null || text.isEmpty())
		{
			return;
		}
		g.setFont(font);
		FontMetrics fm = g.getFontMetrics();
		String shown = fit(fm, text, maxWidth);
		g.setColor(new Color(0, 0, 0, 120));
		g.drawString(shown, (float) x, (float) baseline + 1);
		g.setColor(color);
		g.drawString(shown, (float) x, (float) baseline);
	}

	private void backdrop(Graphics2D g, int w, int h, double ms, double strength)
	{
		double a = Math.min(Ease.window(ms, 0, 250), 1 - Ease.window(ms, duration - 300, 300)) * strength;
		g.setColor(new Color(8, 6, 12, (int) Math.round(255 * 0.72 * a)));
		g.fill(new Rectangle2D.Double(0, 0, w, h));
	}

	private void dailyGoal(Graphics2D g, int w, int h, double ms)
	{
		double cx = w / 2.0;
		double ch = 104;
		double cw = 340;
		double unit = minorScale(w, h) * MINOR_W / cw;
		double cy = minorTop(h) + ch / 2 * unit;
		double fill = outExpo.at(Ease.window(ms, 0, 600));
		double flash = ms > 600 ? Math.max(0, 1 - (ms - 600) / 300) : 0;
		Graphics2D k = cardSpace(g, cx, cy, unit * enterScale(ms), exitAlpha(ms));
		cardBack(k, cw, ch, RewardsArt.mix(art.spark, Color.WHITE, flash * 0.5), 0.5 + flash);
		double rx = -cw / 2 + 52;
		ring(k, rx, 0, 34, fill, flash);
		art.spark(k, rx, 0, 30);
		long sparks = c.number("sparks", 0);
		long goal = c.number("goal", 0);
		long shown = Math.round(sparks * fill);
		textLeft(k, CelebrationText.title(c, state), MINOR_TITLE, TEXT, rx + 48, -8, cw - 150);
		textLeft(k, shown + "/" + goal + " Sparks today", MINOR_BODY, MUTED, rx + 48, 14, cw - 150);
		art.bit(k, RewardsArt.Pose.CHEER, cw / 2 - 62, -ch / 2 - 30, 56, ms / 1000.0);
		k.dispose();
		if (once(0, 600, ms))
		{
			float px = (float) (cx + rx * unit * enterScale(ms));
			particles.burst(rng, px, (float) cy, count("daily_goal", 0), 220, 620, -90, 180, palette(), shapes(), 5, 9, 1f);
		}
	}

	private void ring(Graphics2D k, double cx, double cy, double r, double fill, double flash)
	{
		k.setStroke(new BasicStroke(7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		k.setColor(tokens.color("goalTrack").darker());
		k.draw(new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r));
		k.setPaint(new GradientPaint((float) (cx - r), (float) (cy - r), tokens.color("goalA"), (float) (cx + r), (float) (cy + r), tokens.color("goalB")));
		k.draw(new Arc2D.Double(cx - r, cy - r, 2 * r, 2 * r, 90, -360 * fill, Arc2D.OPEN));
		if (flash > 0)
		{
			k.setColor(RewardsArt.alpha(art.spark, flash * 0.6));
			k.setStroke(new BasicStroke((float) (7 + 10 * flash)));
			k.draw(new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r));
		}
	}

	private void streakExtended(Graphics2D g, int w, int h, double ms)
	{
		double cx = w / 2.0;
		double ch = 112;
		double cw = 370;
		double unit = minorScale(w, h) * MINOR_W / cw;
		double cy = minorTop(h) + ch / 2 * unit;
		long from = c.number("from", 0);
		long to = c.number("to", from + 1);
		String tier = c.text("flameTier") == null ? RewardsArt.flameTier((int) to) : c.text("flameTier");
		boolean tierChanged = c.flag("tierChanged");
		Graphics2D k = cardSpace(g, cx, cy, unit * enterScale(ms), exitAlpha(ms));
		double flash = tierChanged ? Math.max(0, 1 - Math.abs(ms - 760) / 120.0) : 0;
		cardBack(k, cw, ch, flameAccent(tier), 0.6 + flash);
		double fx = -cw / 2 + 50;
		double flameScale = 0.6 + 0.5 * Ease.spring(ms / 1000.0, spring);
		art.halo(k, fx, 4, 52, flameAccent(tier), Ease.window(ms, 0, 300));
		if (tierChanged && ms < 1200)
		{
			String old = RewardsArt.flameTier((int) from);
			double cross = Ease.window(ms, 700, 500);
			Graphics2D o = (Graphics2D) k.create();
			o.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) ((1 - cross) * exitAlpha(ms))));
			art.flame(o, old, fx, 36, 78 * flameScale, ms / 1000.0, 1, 0);
			o.dispose();
			Graphics2D n = (Graphics2D) k.create();
			n.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (cross * exitAlpha(ms))));
			art.flame(n, tier, fx, 36, 78 * flameScale, ms / 1000.0, 1, 0);
			n.dispose();
		}
		else
		{
			art.flame(k, tier, fx, 36, 78 * flameScale, ms / 1000.0, 1, 0);
		}
		double flip = Ease.window(ms, 300, 400);
		long number = flip < 0.5 ? from : to;
		double squash = Math.abs(Math.cos(flip * Math.PI));
		Graphics2D num = (Graphics2D) k.create();
		num.translate(fx + 62, -4);
		num.scale(1, Math.max(0.05, squash));
		num.setFont(BIG);
		num.setColor(TEXT);
		num.drawString(String.valueOf(number), 0, 14);
		num.dispose();
		textLeft(k, "day streak", LABEL, MUTED, fx + 62, 30, 100);
		textLeft(k, CelebrationText.subtitle(c, state), BODY, MUTED, fx + 62, 48, cw / 2 - fx - 80);
		double dx = cw / 2 - 18 - 7 * 16;
		long filled = Math.min(7, to);
		for (int i = 0; i < 7; i++)
		{
			double p = Ease.window(ms, 700 + 80 * i, 160);
			boolean on = i < filled && p > 0;
			double r = 5 + (on ? 2 * Math.sin(Math.PI * Math.min(1, p)) : 0);
			Ellipse2D dot = new Ellipse2D.Double(dx + i * 16 - r + 6, -26 - r, 2 * r, 2 * r);
			k.setColor(on ? RewardsArt.mix(art.panelHi, flameAccent(tier), p) : art.panelHi.darker());
			k.fill(dot);
			k.setColor(RewardsArt.alpha(art.ink, 0.8));
			k.setStroke(new BasicStroke(1f));
			k.draw(dot);
		}
		if (flash > 0)
		{
			k.setColor(new Color(255, 255, 255, (int) (200 * flash)));
			k.fill(new RoundRectangle2D.Double(-cw / 2, -ch / 2, cw, ch, 18, 18));
		}
		k.dispose();
		if (once(0, 200, ms))
		{
			particles.burst(rng, (float) (cx + fx * unit), (float) (cy + 20 * unit), count("streak_extended", 0), 60, 180, -90, 35, art.flameColors(tier, 0), new int[]{Particles.EMBER}, 3,
				5, -0.12f);
		}
	}

	private Color flameAccent(String tier)
	{
		Color[] colors = art.flameColors(tier, last / 1000.0);
		return colors[1];
	}

	private void quest(Graphics2D g, int w, int h, double ms)
	{
		double cx = w / 2.0;
		double ch = 96;
		double cw = 340;
		double unit = minorScale(w, h) * MINOR_W / cw;
		double cy = minorTop(h) + ch / 2 * unit;
		String chestTier = c.text("chestTier");
		Color glow = tokens.rarity(CelebrationText.rarityOfChestTier(chestTier));
		Graphics2D k = cardSpace(g, cx, cy, unit * enterScale(ms), exitAlpha(ms));
		cardBack(k, cw, ch, glow, 0.4 + 0.6 * Ease.window(ms, 500, 250));
		double rx = -cw / 2 + 40;
		double fill = outExpo.at(Ease.window(ms, 0, 500));
		k.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		k.setColor(art.panelHi.darker());
		k.draw(new Ellipse2D.Double(rx - 22, -22, 44, 44));
		k.setColor(tokens.color("success"));
		k.draw(new Arc2D.Double(rx - 22, -22, 44, 44, 90, -360 * fill, Arc2D.OPEN));
		double check = Ease.window(ms, 500, 250);
		if (check > 0)
		{
			Path2D tick = new Path2D.Double();
			tick.moveTo(rx - 9, 0);
			tick.lineTo(rx - 3, 7);
			tick.lineTo(rx + 10, -8);
			Graphics2D t = (Graphics2D) k.create();
			float length = 34f;
			t.setStroke(new BasicStroke(4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[]{length, length}, (float) (length * (1 - check))));
			t.setColor(TEXT);
			t.draw(tick);
			t.dispose();
		}
		textLeft(k, CelebrationText.title(c, state), MINOR_TITLE, TEXT, rx + 34, -6, cw - 140);
		textLeft(k, CelebrationText.subtitle(c, state), MINOR_BODY, MUTED, rx + 34, 14, cw - 140);
		double hop = 0;
		if (ms > 750)
		{
			double t = (ms - 750) / 1000.0;
			hop = t < 0.5 ? Math.abs(Math.sin(t * Math.PI * 4)) * 12 * (1 - t * 2) : 0;
		}
		art.chest(k, chestTier, cw / 2 - 66, -26 - hop, 48, 0, ms / 1000.0, glow);
		textLeft(k, "Ready", LABEL, glow, cw / 2 - 58, 34, 60);
		if (c.flag("allDone") && ms > 900)
		{
			double stamp = outBack.at(Ease.window(ms, 900, 300));
			Graphics2D s = (Graphics2D) k.create();
			s.translate(cw / 2 - 40, -ch / 2 - 6);
			s.rotate(Math.toRadians(-12));
			s.scale(1.6 - 0.6 * stamp, 1.6 - 0.6 * stamp);
			text(s, "Triple!", TITLE, art.spark, 0, 6);
			s.dispose();
		}
		k.dispose();
		if (once(0, 750, ms))
		{
			particles.burst(rng, (float) (cx + rx * unit), (float) cy, count("quest_complete", 0), 80, 300, -90, 180, new Color[]{Color.WHITE, glow, art.spark},
				new int[]{Particles.SPARKLE}, 4, 8, 0.25f);
		}
	}

	private String rarity()
	{
		JsonObject reward = RewardsState.object(c.data, "reward");
		return reward == null ? "common" : RewardsState.text(reward, "rarity") == null ? "common" : RewardsState.text(reward, "rarity");
	}

	private void achievement(Graphics2D g, int w, int h, double ms)
	{
		midBackdrop(g, w, h, ms);
		double cx = w / 2.0;
		double cy = h * 0.4;
		double cw = Math.min(370, w - 24);
		double ch = 100;
		int tier = (int) c.number("tier", 1);
		String[] metals = {"bronze", "iron", "steel", "mithril", "adamant", "rune", "dragon", "prismatic"};
		String metal = metals[Math.max(0, Math.min(metals.length - 1, tier - 1))];
		Graphics2D k = cardSpace(g, cx, cy, enterScale(ms), exitAlpha(ms));
		Color[] colors = tokens.metal(metal);
		Color accent = colors[1] == null ? art.prismA : colors[1];
		cardBack(k, cw, ch, accent, 0.6);
		textLeft(k, CelebrationText.title(c, state), TITLE, TEXT, -cw / 2 + 100, -6, cw - 120);
		textLeft(k, CelebrationText.subtitle(c, state), BODY, art.prismA, -cw / 2 + 100, 14, cw - 120);
		cardBit(k, "achievement_tier", ms, cw, ch, 48);
		k.dispose();
		double fly = outExpo.at(Ease.window(ms, 0, 900));
		double startX = w - 60;
		double startY = 40;
		double endX = cx - cw / 2 + 50;
		double endY = cy;
		double mx = startX + (endX - startX) * fly;
		double my = startY + (endY - startY) * fly;
		double spin = Math.cos(fly * Math.PI * 4);
		double size = 30 + 46 * fly;
		Graphics2D m = cardSpace(g, 0, 0, 1, exitAlpha(ms));
		art.medallion(m, metal, c.text("family"), mx - size / 2, my - size / 2, size, spin, ms / 1000.0);
		double shine = Ease.window(ms, 900, 400);
		if (shine > 0 && shine < 1)
		{
			Graphics2D s = (Graphics2D) m.create();
			s.clip(new Ellipse2D.Double(mx - size / 2, my - size / 2, size, size));
			double sx = mx - size + size * 2 * shine;
			s.setPaint(new GradientPaint((float) (sx - 12), 0, new Color(255, 255, 255, 0), (float) sx, 0, new Color(255, 255, 255, 170), true));
			s.fill(new Rectangle2D.Double(sx - 12, my - size / 2, 24, size));
			s.dispose();
		}
		m.dispose();
		if (once(0, 900, ms))
		{
			particles.burst(rng, (float) mx, (float) my, count("achievement_tier", 0), 120, 380, 0, 180, new Color[]{Color.WHITE, accent, art.spark}, new int[]{Particles.STAR}, 4,
				8, 0.3f);
		}
	}

	private void league(Graphics2D g, int w, int h, double ms)
	{
		String result = c.text("result");
		String tier = c.text("tier");
		String next = c.text("newTier") == null ? tier : c.text("newTier");
		boolean big = CelebrationText.bigLeague(c);
		double cx = w / 2.0;
		if (!big)
		{
			double cy = h * 0.4;
			double cw = Math.min(370, w - 24);
			double ch = 100;
			midBackdrop(g, w, h, ms);
			Graphics2D k = cardSpace(g, cx, cy, enterScale(ms), exitAlpha(ms));
			cardBack(k, cw, ch, art.panelHi, 0.2);
			boolean demoted = "demoted".equals(result);
			double slide = demoted ? 10 * Ease.window(ms, 200, 300) : 0;
			Graphics2D s = (Graphics2D) k.create();
			if (demoted)
			{
				s.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (0.75 * exitAlpha(ms))));
			}
			art.shield(s, demoted ? next : tier, -cw / 2 + 22, -30 + slide, 56, ms / 1000.0);
			s.dispose();
			textLeft(k, CelebrationText.title(c, state), TITLE, TEXT, -cw / 2 + 90, -6, cw - 110);
			textLeft(k, CelebrationText.subtitle(c, state), BODY, MUTED, -cw / 2 + 90, 14, cw - 110);
			cardBit(k, "league_result:" + result, ms, cw, ch, 48);
			k.dispose();
			return;
		}
	}

	private void freeze(Graphics2D g, int w, int h, double ms)
	{
		double cx = w / 2.0;
		double ch = 104;
		double cw = 360;
		double unit = minorScale(w, h) * MINOR_W / cw;
		double cy = minorTop(h) + ch / 2 * unit;
		long streak = c.number("streak", 0);
		String tier = RewardsArt.flameTier((int) streak);
		Graphics2D k = cardSpace(g, cx, cy, unit * enterScale(ms), exitAlpha(ms));
		cardBack(k, cw, ch, art.ice, 0.7);
		double fx = -cw / 2 + 46;
		art.flame(k, tier, fx, 34, 70, ms / 1000.0, 0.5, 0);
		double grow = outExpo.at(Ease.window(ms, 0, 600));
		Graphics2D ice = (Graphics2D) k.create();
		ice.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (0.55 * grow * exitAlpha(ms))));
		ice.setColor(art.iceHi);
		double s = 70 / 40.0 * 0.95;
		ice.translate(fx - 16 * s, 34 - 39 * s);
		ice.scale(s, s);
		ice.fill(art.flameOuter);
		ice.dispose();
		for (int i = 0; i < 6; i++)
		{
			double a = -Math.PI * 0.9 + i * Math.PI * 0.36;
			double r = 26 * grow;
			double px = fx + Math.cos(a) * r;
			double py = 4 + Math.sin(a) * r;
			Graphics2D d = (Graphics2D) k.create();
			d.translate(px, py);
			d.rotate(a);
			d.scale(5 * grow, 5 * grow);
			d.setColor(art.iceHi);
			Path2D diamond = new Path2D.Double();
			diamond.moveTo(0, -1);
			diamond.lineTo(0.5, 0);
			diamond.lineTo(0, 1);
			diamond.lineTo(-0.5, 0);
			diamond.closePath();
			d.fill(diamond);
			d.dispose();
		}
		textLeft(k, CelebrationText.title(c, state), MINOR_TITLE, TEXT, fx + 44, -6, cw - 150);
		textLeft(k, CelebrationText.subtitle(c, state), MINOR_BODY, art.iceHi, fx + 44, 14, cw - 150);
		double tile = Ease.window(ms, 400, 400);
		RoundRectangle2D day = new RoundRectangle2D.Double(cw / 2 - 52, -18, 34, 34, 8, 8);
		k.setColor(RewardsArt.mix(art.panelHi.darker(), art.ice, tile));
		k.fill(day);
		k.setColor(RewardsArt.alpha(Color.WHITE, tile));
		k.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		for (int i = 0; i < 3; i++)
		{
			double a = i * Math.PI / 3;
			k.draw(new java.awt.geom.Line2D.Double(cw / 2 - 35 - 9 * Math.cos(a), -1 - 9 * Math.sin(a), cw / 2 - 35 + 9 * Math.cos(a), -1 + 9 * Math.sin(a)));
		}
		art.bit(k, RewardsArt.Pose.SLEEPY, cw / 2 - 64, -ch / 2 - 36, 52, ms / 1000.0);
		k.dispose();
		if (once(0, 100, ms))
		{
			particles.burst(rng, (float) cx, (float) (cy - ch / 2 * unit), count("freeze_used", 0), 20, 120, 90, 80, new Color[]{art.iceHi, art.ice, Color.WHITE},
				new int[]{Particles.SNOWFLAKE}, 8, 12, 0.08f);
		}
	}

	private void lost(Graphics2D g, int w, int h, double ms)
	{
		midBackdrop(g, w, h, ms);
		double cx = w / 2.0;
		double cy = h * 0.4;
		double cw = Math.min(390, w - 24);
		double ch = 100;
		long lost = c.number("lost", 0);
		Graphics2D k = cardSpace(g, cx, cy, 0.9 + 0.1 * Ease.window(ms, 0, 250), exitAlpha(ms));
		cardBack(k, cw, ch, art.lost, 0);
		art.flame(k, RewardsArt.flameTier((int) lost), -cw / 2 + 42, 34, 64, ms / 1000.0, 1 - Ease.window(ms, 0, 600), Ease.window(ms, 0, 600));
		textLeft(k, CelebrationText.title(c, state), TITLE, TEXT, -cw / 2 + 80, -6, cw - 96);
		textLeft(k, CelebrationText.subtitle(c, state), BODY, MUTED, -cw / 2 + 80, 14, cw - 96);
		cardBit(k, "streak_lost", ms, cw, ch, 48);
		k.dispose();
	}

	private void repaired(Graphics2D g, int w, int h, double ms)
	{
		midBackdrop(g, w, h, ms);
		double cx = w / 2.0;
		double cy = h * 0.4;
		double cw = Math.min(370, w - 24);
		double ch = 100;
		long streak = c.number("streak", 0);
		String tier = RewardsArt.flameTier((int) streak);
		Graphics2D k = cardSpace(g, cx, cy, enterScale(ms), exitAlpha(ms));
		cardBack(k, cw, ch, flameAccent(tier), 0.6);
		double fx = -cw / 2 + 46;
		double ignite = Ease.spring(Math.max(0, ms - 250) / 1000.0, spring);
		if (ms < 400)
		{
			double r = 3 + 5 * Ease.window(ms, 0, 400);
			k.setColor(art.spark);
			k.fill(new Ellipse2D.Double(fx - r, 30 - r, 2 * r, 2 * r));
		}
		art.flame(k, tier, fx, 34, Math.max(1, 72 * ignite), ms / 1000.0, 1, 1 - Ease.window(ms, 250, 500));
		textLeft(k, CelebrationText.title(c, state), TITLE, TEXT, fx + 44, -6, cw - 120);
		textLeft(k, CelebrationText.subtitle(c, state), BODY, MUTED, fx + 44, 14, cw - 120);
		cardBit(k, "streak_repaired", ms, cw, ch, 48);
		k.dispose();
		if (once(0, 300, ms))
		{
			particles.burst(rng, (float) (cx + fx), (float) (cy + 20), count("streak_repaired", 0), 60, 200, -90, 40, art.flameColors(tier, 0), new int[]{Particles.EMBER}, 3,
				5, -0.12f);
		}
	}

	private void calmCard(Graphics2D g, int w, int h, double ms)
	{
		double fade = Math.min(Ease.window(ms, 0, 200), 1 - Ease.window(ms, duration - 200, 200));
		double cx = w / 2.0;
		double cy = h * 0.4;
		double cw = Math.min(370, w - 24);
		double ch = 92;
		Graphics2D k = cardSpace(g, cx, cy, 1, fade);
		Color accent = accent();
		cardBack(k, cw, ch, accent, 0.3);
		heroIcon(k, -cw / 2 + 40, 0, 52);
		textLeft(k, CelebrationText.title(c, state), TITLE, TEXT, -cw / 2 + 78, -6, cw - 96);
		textLeft(k, CelebrationText.subtitle(c, state), BODY, MUTED, -cw / 2 + 78, 14, cw - 96);
		k.dispose();
	}

	private Color accent()
	{
		switch (c.kind)
		{
			case "daily_goal":
			case "boost_started":
				return art.spark;
			case "freeze_used":
				return art.ice;
			case "streak_lost":
				return art.lost;
			case "prism_rain":
				return art.prismA;
			case Celebration.CHEST_OPEN:
				return tokens.rarity(rarity());
			case "quest_complete":
				return tokens.color("success");
			default:
				return flameAccent(RewardsArt.flameTier(state == null ? 1 : state.streak));
		}
	}

	private void heroIcon(Graphics2D k, double cx, double cy, double size)
	{
		switch (c.kind)
		{
			case "daily_goal":
			case "boost_started":
				art.spark(k, cx, cy, size * 0.8);
				return;
			case "prism_rain":
			case "achievement_tier":
				art.prism(k, cx - size * 0.4, cy - size * 0.4, size * 0.8);
				return;
			case Celebration.CHEST_OPEN:
			{
				String tier = RewardsState.text(c.data, "finalTier");
				art.chest(k, tier == null ? RewardsState.text(c.data, "tier") : tier, cx - size / 2, cy - size * 0.45, size, 1, last / 1000.0, tokens.rarity(rarity()));
				return;
			}
			case "quest_complete":
				art.chest(k, c.text("chestTier"), cx - size / 2, cy - size * 0.45, size, 0, last / 1000.0, null);
				return;
			case "league_result":
				art.shield(k, c.text("newTier") == null ? c.text("tier") : c.text("newTier"), cx - size * 0.43, cy - size / 2, size, last / 1000.0);
				return;
			case "streak_lost":
				art.flame(k, "out", cx, cy + size / 2, size, 0, 0, 0);
				return;
			default:
			{
				int streak = (int) Math.max(c.number("to", 0), Math.max(c.number("days", 0), Math.max(c.number("streak", 0), state == null ? 1 : state.streak)));
				art.flame(k, RewardsArt.flameTier(Math.max(1, streak)), cx, cy + size / 2, size, 0, 0, 0);
			}
		}
	}

	private void toast(Graphics2D g, int w, double ms)
	{
		String line = override != null ? override : CelebrationText.toast(c, state);
		double in = outBack.at(Ease.window(ms, 0, 250));
		double out = Ease.window(ms, TOAST_MS - 300, 300);
		Graphics2D k = (Graphics2D) g.create();
		k.setFont(TOAST_FONT);
		FontMetrics fm = k.getFontMetrics();
		double tw = Math.min(w - 40, fm.stringWidth(line) + 56);
		double th = 34;
		double x = w / 2.0 - tw / 2;
		double y = -th + (th + 14) * in;
		k.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) Ease.clamp((1 - out) * Ease.window(ms, 0, 120))));
		RoundRectangle2D pill = new RoundRectangle2D.Double(x, y, tw, th, th, th);
		k.setColor(new Color(0, 0, 0, 70));
		k.fill(new RoundRectangle2D.Double(x, y + 2, tw, th, th, th));
		k.setPaint(new GradientPaint(0, (float) y, art.panelHi, 0, (float) (y + th), art.panel));
		k.fill(pill);
		k.setColor(accent());
		k.setStroke(new BasicStroke(1.5f));
		k.draw(pill);
		if (override == null)
		{
			heroIcon(k, x + 20, y + th / 2, 22);
		}
		else
		{
			art.prism(k, x + 9, y + 6, 22);
		}
		textLeft(k, line, TOAST_FONT, TEXT, x + 38, y + th / 2 + 5, tw - 50);
		k.dispose();
	}
}
