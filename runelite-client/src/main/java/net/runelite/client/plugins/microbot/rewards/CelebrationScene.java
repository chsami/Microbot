package net.runelite.client.plugins.microbot.rewards;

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
	static final Font TITLE = new Font(Font.SANS_SERIF, Font.BOLD, 17);
	static final Font BODY = new Font(Font.SANS_SERIF, Font.PLAIN, 12);
	static final Font BIG = new Font(Font.SANS_SERIF, Font.BOLD, 44);
	static final Font LABEL = new Font(Font.SANS_SERIF, Font.BOLD, 12);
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
	private final Ease inOutSine;
	private final Ease lidPop;
	private final double[] spring;
	private final long duration;
	private final boolean[] fired = new boolean[12];
	private double last;
	private boolean calmed;
	private float[] shardX;
	private float[] shardY;
	private float[] shardVy;
	private float[] shardSpin;
	private float[] shardDelay;
	private int arrived;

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
		inOutSine = new Ease(tokens.bezier("inOutSine"));
		lidPop = new Ease(tokens.bezier("lidPop"));
		spring = tokens.spring();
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
		if (mode == Mode.CALM)
		{
			return Celebration.CHEST_OPEN.equals(c.kind) ? 3200 : CALM_MS;
		}
		switch (c.kind)
		{
			case "league_result":
				return tokens.durationMs(CelebrationText.bigLeague(c) ? "league_promoted" : "league_calm");
			case Celebration.CHEST_OPEN:
				return tokens.durationMs("legendary".equals(rarity()) ? "chest_open_legendary" : "chest_open");
			case "streak_lost":
				return 3500;
			default:
				return tokens.durationMs(c.kind);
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
		if (mode == Mode.CALM)
		{
			calmCard(g, w, h, ms);
			return true;
		}
		if (particles != null && !calmed)
		{
			particles.update(dt);
		}
		switch (c.kind)
		{
			case "daily_goal":
				dailyGoal(g, w, h, ms);
				break;
			case "streak_extended":
				streakExtended(g, w, h, ms);
				break;
			case "streak_milestone":
				milestone(g, w, h, ms);
				break;
			case "quest_complete":
				quest(g, w, h, ms);
				break;
			case Celebration.CHEST_OPEN:
				chestOpen(g, w, h, ms);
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
			case "monthly_badge":
				monthly(g, w, h, ms);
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
		String shown = text;
		if (fm.stringWidth(shown) > maxWidth)
		{
			while (shown.length() > 1 && fm.stringWidth(shown + "…") > maxWidth)
			{
				shown = shown.substring(0, shown.length() - 1);
			}
			shown = shown + "…";
		}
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
		String shown = text;
		if (fm.stringWidth(shown) > maxWidth)
		{
			while (shown.length() > 1 && fm.stringWidth(shown + "…") > maxWidth)
			{
				shown = shown.substring(0, shown.length() - 1);
			}
			shown = shown + "…";
		}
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
		double cy = h * 0.4;
		double cw = Math.min(370, w - 24);
		double ch = 104;
		double fill = outExpo.at(Ease.window(ms, 0, 600));
		double flash = ms > 600 ? Math.max(0, 1 - (ms - 600) / 300) : 0;
		Graphics2D k = cardSpace(g, cx, cy, enterScale(ms), exitAlpha(ms));
		cardBack(k, cw, ch, RewardsArt.mix(art.spark, Color.WHITE, flash * 0.5), 0.5 + flash);
		double rx = -cw / 2 + 52;
		ring(k, rx, 0, 34, fill, flash);
		art.spark(k, rx, 0, 30);
		long sparks = c.number("sparks", 0);
		long goal = c.number("goal", 0);
		long shown = Math.round(sparks * fill);
		textLeft(k, CelebrationText.title(c, state), TITLE, TEXT, rx + 48, -8, cw - 150);
		textLeft(k, shown + "/" + goal + " Sparks today", BODY, MUTED, rx + 48, 14, cw - 150);
		art.bit(k, RewardsArt.Pose.CHEER, cw / 2 - 62, -ch / 2 - 30, 56, ms / 1000.0);
		k.dispose();
		if (once(0, 600, ms))
		{
			float px = (float) (cx + (rx) * enterScale(ms));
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
		double cy = h * 0.4;
		double cw = Math.min(370, w - 24);
		double ch = 112;
		long from = c.number("from", 0);
		long to = c.number("to", from + 1);
		String tier = c.text("flameTier") == null ? RewardsArt.flameTier((int) to) : c.text("flameTier");
		boolean tierChanged = c.flag("tierChanged");
		Graphics2D k = cardSpace(g, cx, cy, enterScale(ms), exitAlpha(ms));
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
			particles.burst(rng, (float) (cx + fx), (float) (cy + 20), count("streak_extended", 0), 60, 180, -90, 35, art.flameColors(tier, 0), new int[]{Particles.EMBER}, 3,
				5, -0.12f);
		}
	}

	private Color flameAccent(String tier)
	{
		Color[] colors = art.flameColors(tier, last / 1000.0);
		return colors[1];
	}

	private void milestone(Graphics2D g, int w, int h, double ms)
	{
		backdrop(g, w, h, ms, 1);
		long days = c.number("days", 0);
		String tier = c.text("flameTier") == null ? RewardsArt.flameTier((int) days) : c.text("flameTier");
		double cx = w / 2.0;
		double alpha = exitAlpha(ms);
		double rise = outBack.at(Ease.window(ms, 0, 700));
		double baseY = h * 0.36 + (1 - rise) * h * 0.5;
		double fh = Math.min(170, h * 0.34);
		Graphics2D f = cardSpace(g, 0, 0, 1, alpha);
		double wave = Ease.window(ms, 700, 600);
		if (wave > 0 && wave < 1)
		{
			double r = 30 + wave * Math.min(w, h) * 0.45;
			f.setColor(RewardsArt.alpha(flameAccent(tier), 1 - wave));
			f.setStroke(new BasicStroke((float) (6 * (1 - wave) + 1)));
			f.draw(new Ellipse2D.Double(cx - r, baseY - fh * 0.4 - r, 2 * r, 2 * r));
		}
		art.rays(f, cx, baseY - fh * 0.45, fh * 1.1, flameAccent(tier), ms / 1000.0, Ease.window(ms, 600, 400));
		art.halo(f, cx, baseY - fh * 0.4, fh * 0.75, flameAccent(tier), rise);
		art.flame(f, tier, cx, baseY, fh, ms / 1000.0, 1, 0);
		long shown = Math.round(days * outExpo.at(Ease.window(ms, 700, 900)));
		text(f, String.valueOf(shown), BIG, TEXT, cx, baseY + 52);
		text(f, "day streak!", TITLE, TEXT, cx, baseY + 76);
		text(f, CelebrationText.subtitle(c, state), BODY, MUTED, cx, baseY + 96);
		art.bit(f, RewardsArt.Pose.WOW, cx + fh * 0.55, baseY - 64, 64, ms / 1000.0);
		if (c.text("chestId") != null && ms > 1600)
		{
			double t = (ms - 1600) / 1000.0;
			double y = bounce(t);
			art.chest(f, "gold", cx - fh * 0.55 - 70, baseY - 70 - y * 120, 72, 0, ms / 1000.0, null);
		}
		f.dispose();
		for (int i = 0; i < 3; i++)
		{
			if (once(i, 900 + 250 * i, ms))
			{
				double[] spots = {0.18, 0.82, 0.32};
				float bx = (float) (w * spots[i] + (rng.nextDouble() - 0.5) * 50);
				float by = (float) (h * (0.14 + rng.nextDouble() * 0.12) + (i == 2 ? h * 0.3 : 0));
				particles.burst(rng, bx, by, count("streak_milestone", i), 160, 460, 0, 180, palette(), shapes(), 4, 8, 0.45f);
			}
		}
	}

	private static double bounce(double t)
	{
		if (t < 0.35)
		{
			double p = t / 0.35;
			return 1 - p * p;
		}
		if (t < 0.6)
		{
			double p = (t - 0.35) / 0.25;
			return 0.25 * Math.sin(Math.PI * p);
		}
		if (t < 0.75)
		{
			double p = (t - 0.6) / 0.15;
			return 0.08 * Math.sin(Math.PI * p);
		}
		return 0;
	}

	private void quest(Graphics2D g, int w, int h, double ms)
	{
		double cx = w / 2.0;
		double cy = h * 0.4;
		double cw = Math.min(430, w - 24);
		double ch = 96;
		String chestTier = c.text("chestTier");
		Color glow = tokens.rarity(CelebrationText.rarityOfChestTier(chestTier));
		Graphics2D k = cardSpace(g, cx, cy, enterScale(ms), exitAlpha(ms));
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
		textLeft(k, CelebrationText.title(c, state), TITLE, TEXT, rx + 34, -6, cw - 140);
		textLeft(k, CelebrationText.subtitle(c, state), BODY, MUTED, rx + 34, 14, cw - 140);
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
			particles.burst(rng, (float) (cx + rx), (float) cy, count("quest_complete", 0), 80, 300, -90, 180, new Color[]{Color.WHITE, glow, art.spark},
				new int[]{Particles.SPARKLE}, 4, 8, 0.25f);
		}
	}

	private String rarity()
	{
		JsonObject reward = RewardsState.object(c.data, "reward");
		return reward == null ? "common" : RewardsState.text(reward, "rarity") == null ? "common" : RewardsState.text(reward, "rarity");
	}

	private void chestOpen(Graphics2D g, int w, int h, double ms)
	{
		backdrop(g, w, h, ms, 0.85);
		String tier = RewardsState.text(c.data, "tier");
		String finalTier = RewardsState.text(c.data, "finalTier");
		boolean upgraded = RewardsState.bool(c.data, "upgraded", false) && finalTier != null;
		String rarity = rarity();
		Color light = tokens.rarity(rarity);
		boolean legendary = "legendary".equals(rarity);
		double cx = w / 2.0;
		double cy = h * 0.36;
		double size = Math.min(150, h * 0.3);
		double alpha = exitAlpha(ms);
		double in = outBack.at(Ease.window(ms, 0, 450));
		double wobble = 0;
		if (ms < 900)
		{
			double p = ms / 900.0;
			wobble = 4 * Math.sin(p * p * Math.PI * 6) * Math.min(1, p * 3);
		}
		String shownTier = tier;
		double shake = 0;
		if (upgraded && ms >= 900 && ms < 1400)
		{
			double p = (ms - 900) / 500.0;
			shake = 7 * Math.sin(p * Math.PI * 14);
			shownTier = p < 0.5 ? tier : finalTier;
		}
		else if (upgraded && ms >= 1400)
		{
			shownTier = finalTier;
		}
		double open = lidPop.at(Ease.window(ms, 1400, 350));
		double seam = ms < 1400 ? 0.04 + 0.03 * Math.sin(ms / 60.0) : 0;
		Graphics2D k = cardSpace(g, 0, 0, 1, alpha);
		art.rays(k, cx, cy + size * 0.05, size * 1.6, light, ms / 1000.0, Ease.window(ms, 1400, 300));
		Graphics2D chest = (Graphics2D) k.create();
		chest.translate(cx + shake, cy);
		chest.rotate(Math.toRadians(wobble));
		chest.scale(Math.max(0.01, in), Math.max(0.01, in));
		art.chest(chest, shownTier, -size / 2, -size * 0.55, size, Math.max(open, seam), ms / 1000.0, light);
		chest.dispose();
		if (upgraded && ms >= 1100 && ms < 1400)
		{
			double pulse = 1 - (ms - 1100) / 300.0;
			art.halo(k, cx, cy - size * 0.05, size * 0.9, tokens.rarity(CelebrationText.rarityOfChestTier(finalTier)), pulse);
		}
		if (legendary && ms >= 1400 && ms < 1480)
		{
			k.setColor(new Color(255, 255, 255, 220));
			k.fill(new Rectangle2D.Double(0, 0, w, h));
		}
		if (ms >= 1800)
		{
			double rise = 0.6 + 0.4 * Ease.spring((ms - 1800) / 1000.0, spring);
			double cardY = cy + size * 0.62;
			double cw = Math.min(380, w - 24);
			double ch = 78;
			Graphics2D card = cardSpace(k, cx, cardY + (1 - rise) * 40, rise, Ease.window(ms, 1800, 150));
			cardBack(card, cw, ch, light, 0.9);
			String letters = rarity.toUpperCase(java.util.Locale.ROOT);
			card.setFont(LABEL);
			FontMetrics fm = card.getFontMetrics();
			double total = 0;
			for (int i = 0; i < letters.length(); i++)
			{
				total += fm.charWidth(letters.charAt(i)) + 3;
			}
			double lx = -total / 2;
			for (int i = 0; i < letters.length(); i++)
			{
				double p = Ease.window(ms, 1850 + 30 * i, 120);
				card.setColor(RewardsArt.alpha(light, p));
				card.drawString(String.valueOf(letters.charAt(i)), (float) lx, (float) (-14 - 6 * (1 - p)));
				lx += fm.charWidth(letters.charAt(i)) + 3;
			}
			JsonObject reward = RewardsState.object(c.data, "reward");
			String kind = reward == null ? null : RewardsState.text(reward, "kind");
			long amount = reward == null ? 0 : RewardsState.number(reward, "amount", 0);
			String line;
			if ("prisms".equals(kind))
			{
				long counted = Math.round(amount * outExpo.at(Ease.window(ms, 1900, 600)));
				line = "+" + counted + " Prisms";
				art.prism(card, -cw / 2 + 18, -2, 26);
			}
			else
			{
				line = CelebrationText.reward(c.data);
			}
			text(card, line, TITLE, TEXT, 0, 12, cw - 64);
			text(card, CelebrationText.subtitle(c, state), BODY, MUTED, 0, 30, cw - 24);
			if (legendary)
			{
				double sweep = Ease.window(ms, 2000, 700);
				if (sweep > 0 && sweep < 1)
				{
					Graphics2D s = (Graphics2D) card.create();
					s.clip(new RoundRectangle2D.Double(-cw / 2, -ch / 2, cw, ch, 18, 18));
					double sx = -cw / 2 - 60 + (cw + 120) * sweep;
					s.setPaint(new GradientPaint((float) (sx - 30), 0, new Color(255, 224, 138, 0), (float) sx, 0, new Color(255, 236, 180, 150), true));
					s.fill(new Rectangle2D.Double(sx - 30, -ch / 2, 60, ch));
					s.dispose();
				}
			}
			card.dispose();
		}
		k.dispose();
		if (once(0, 1400, ms))
		{
			Color[] colors = {light, Color.WHITE, light, RewardsArt.lighten(light, 0.4)};
			particles.burst(rng, (float) cx, (float) (cy - size * 0.1), count("chest_open", 0), 200, 650, -90, 70, colors, new int[]{Particles.STAR, Particles.DIAMOND,
				Particles.CIRCLE}, 4, 9, 0.8f);
			JsonObject reward = RewardsState.object(c.data, "reward");
			if (reward != null && "prisms".equals(RewardsState.text(reward, "kind")))
			{
				particles.burst(rng, (float) cx, (float) (cy - size * 0.1), 24, 150, 450, -90, 50, new Color[]{art.prismA, art.prismB}, new int[]{Particles.HEX_PRISM}, 7, 11,
					0.8f);
			}
		}
		if (legendary)
		{
			for (int i = 1; i <= 2; i++)
			{
				if (once(i, 1500 + 220 * i, ms))
				{
					particles.burst(rng, (float) (cx + (i == 1 ? -1 : 1) * size), (float) (cy - size * 0.4), 60, 150, 420, 0, 180,
						new Color[]{light, Color.WHITE, new Color(0xFFE08A)}, new int[]{Particles.STAR}, 4, 8, 0.4f);
				}
			}
		}
	}

	private void achievement(Graphics2D g, int w, int h, double ms)
	{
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
			k.dispose();
			return;
		}
		backdrop(g, w, h, ms, 1);
		double baseY = h * 0.66;
		double colW = Math.min(92, w / 6.0);
		double[] heights = {h * 0.17, h * 0.24, h * 0.13};
		double[] xs = {cx - colW * 1.1, cx, cx + colW * 1.1};
		Graphics2D k = cardSpace(g, 0, 0, 1, exitAlpha(ms));
		String[] labels = {"2", "1", "3"};
		for (int i = 0; i < 3; i++)
		{
			double rise = outBack.at(Ease.window(ms, 120 * i, 500));
			double hh = heights[i] * rise;
			RoundRectangle2D col = new RoundRectangle2D.Double(xs[i] - colW / 2, baseY - hh, colW, hh, 8, 8);
			Color[] metal = tokens.metal(next);
			k.setPaint(new GradientPaint((float) (xs[i] - colW / 2), (float) (baseY - hh), metal[0], (float) (xs[i] + colW / 2), (float) baseY,
				metal[2]));
			k.fill(col);
			k.setColor(RewardsArt.alpha(art.ink, 0.9));
			k.setStroke(new BasicStroke(1.5f));
			k.draw(col);
			text(k, labels[i], TITLE, TEXT, xs[i], baseY - hh + 22);
		}
		long rank = c.number("rank", 1);
		int column = rank == 2 ? 0 : rank == 3 ? 2 : 1;
		double drop = Ease.window(ms, 700, 400);
		double landY = baseY - heights[column] - 16;
		double chipY = -40 + (landY + 40) * drop * drop;
		double squash = drop >= 1 ? 1 + 0.1 * Math.sin(Math.min(1, (ms - 1100) / 250.0) * Math.PI) : 1;
		Graphics2D chip = (Graphics2D) k.create();
		chip.translate(xs[column], chipY);
		chip.scale(1 / squash, squash);
		RoundRectangle2D pill = new RoundRectangle2D.Double(-30, -14, 60, 28, 28, 28);
		chip.setColor(art.panelHi);
		chip.fill(pill);
		chip.setColor(art.spark);
		chip.setStroke(new BasicStroke(2f));
		chip.draw(pill);
		text(chip, "You", LABEL, TEXT, 0, 5);
		chip.dispose();
		double flip = Ease.window(ms, 1200, 700);
		String shownTier = flip < 0.5 ? tier : next;
		Graphics2D sh = (Graphics2D) k.create();
		double sx = cx;
		double sy = h * 0.2;
		art.halo(k, sx, sy, 90, tokens.metal(next)[0], Ease.window(ms, 1200, 400));
		sh.translate(sx, sy);
		sh.scale(Math.max(0.04, Math.abs(Math.cos(flip * Math.PI))), 1);
		art.shield(sh, shownTier, -48, -56, 112, ms / 1000.0);
		sh.dispose();
		text(k, CelebrationText.title(c, state), TITLE, TEXT, cx, baseY + 30);
		text(k, CelebrationText.subtitle(c, state), BODY, MUTED, cx, baseY + 50);
		k.dispose();
		if (once(0, 800, ms))
		{
			int[] counts = tokens.particleCounts("league_promoted");
			particles.burst(rng, 0, h, counts.length > 0 ? counts[0] : 100, 500, 900, -60, 12, palette(), shapes(), 5, 9, 1f);
			particles.burst(rng, w, h, counts.length > 1 ? counts[1] : 100, 500, 900, -120, 12, palette(), shapes(), 5, 9, 1f);
		}
	}

	private void prismRain(Graphics2D g, int w, int h, double ms)
	{
		int[] range = tokens.particleCounts("prism_rain");
		long amount = c.number("amount", 0);
		int n = (int) Math.max(range.length > 0 ? range[0] : 30, Math.min(range.length > 1 ? range[1] : 60, amount));
		if (shardX == null)
		{
			shardX = new float[n];
			shardY = new float[n];
			shardVy = new float[n];
			shardSpin = new float[n];
			shardDelay = new float[n];
			for (int i = 0; i < n; i++)
			{
				shardX[i] = (float) (w * (0.15 + 0.7 * rng.nextDouble()));
				shardY[i] = (float) (-20 - rng.nextDouble() * 80);
				shardVy[i] = (float) (60 + rng.nextDouble() * 120);
				shardSpin[i] = (float) (rng.nextDouble() * Math.PI * 2);
				shardDelay[i] = (float) (rng.nextDouble() * 300);
			}
		}
		double tx = w - 70;
		double ty = 34;
		int landed = 0;
		Graphics2D k = cardSpace(g, 0, 0, 1, exitAlpha(ms));
		for (int i = 0; i < shardX.length; i++)
		{
			double t = Math.max(0, ms - shardDelay[i]);
			double fallT = Math.min(t, 900) / 1000.0;
			double fx = shardX[i];
			double fy = shardY[i] + shardVy[i] * fallT + 0.5 * 500 * fallT * fallT;
			double px;
			double py;
			double fly = Ease.clamp((t - 900) / 700.0);
			double e = fly * fly;
			if (fly <= 0)
			{
				px = fx;
				py = fy;
			}
			else
			{
				double ctrlX = (fx + tx) / 2;
				double ctrlY = Math.min(fy, ty) - 120;
				px = (1 - e) * (1 - e) * fx + 2 * (1 - e) * e * ctrlX + e * e * tx;
				py = (1 - e) * (1 - e) * fy + 2 * (1 - e) * e * ctrlY + e * e * ty;
			}
			if (fly >= 1)
			{
				landed++;
				continue;
			}
			Graphics2D s = (Graphics2D) k.create();
			s.translate(px, py);
			s.rotate(shardSpin[i] + t / 300.0);
			double size = 22 * (1 - 0.45 * e);
			art.prism(s, -size / 2, -size / 2, size);
			s.dispose();
		}
		double pop = landed > arrived ? 1 : 0;
		arrived = landed;
		Graphics2D chip = (Graphics2D) k.create();
		chip.translate(tx, ty);
		double scale = 1 + 0.15 * pop;
		chip.scale(scale, scale);
		RoundRectangle2D pill = new RoundRectangle2D.Double(-46, -16, 92, 32, 32, 32);
		chip.setColor(RewardsArt.alpha(art.panel, 0.95));
		chip.fill(pill);
		chip.setColor(art.prismA);
		chip.setStroke(new BasicStroke(1.5f));
		chip.draw(pill);
		art.prism(chip, -40, -11, 22);
		long shown = Math.round(amount * (landed / (double) Math.max(1, shardX.length)));
		textLeft(chip, "+" + shown, TITLE, TEXT, -12, 6, 60);
		chip.dispose();
		text(k, CelebrationText.subtitle(c, state), BODY, MUTED, tx, ty + 32);
		k.dispose();
	}

	private void freeze(Graphics2D g, int w, int h, double ms)
	{
		double cx = w / 2.0;
		double cy = h * 0.4;
		double cw = Math.min(400, w - 24);
		double ch = 104;
		long streak = c.number("streak", 0);
		String tier = RewardsArt.flameTier((int) streak);
		Graphics2D k = cardSpace(g, cx, cy, enterScale(ms), exitAlpha(ms));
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
		textLeft(k, CelebrationText.title(c, state), TITLE, TEXT, fx + 44, -6, cw - 150);
		textLeft(k, CelebrationText.subtitle(c, state), BODY, art.iceHi, fx + 44, 14, cw - 150);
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
			particles.burst(rng, (float) cx, (float) (cy - 80), count("freeze_used", 0), 20, 120, 90, 80, new Color[]{art.iceHi, art.ice, Color.WHITE},
				new int[]{Particles.SNOWFLAKE}, 8, 12, 0.08f);
		}
	}

	private void lost(Graphics2D g, int w, int h, double ms)
	{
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
		art.bit(k, RewardsArt.Pose.SAD, cw / 2 - 60, -ch / 2 - 30, 52, ms / 1000.0);
		k.dispose();
	}

	private void repaired(Graphics2D g, int w, int h, double ms)
	{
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
		k.dispose();
		if (once(0, 300, ms))
		{
			particles.burst(rng, (float) (cx + fx), (float) (cy + 20), count("streak_repaired", 0), 60, 200, -90, 40, art.flameColors(tier, 0), new int[]{Particles.EMBER}, 3,
				5, -0.12f);
		}
	}

	private void monthly(Graphics2D g, int w, int h, double ms)
	{
		double cx = w / 2.0;
		double cy = h * 0.4;
		double cw = Math.min(370, w - 24);
		double ch = 100;
		int[] hues = tokens.monthHues();
		Color hue = RewardsArt.hsl(hues[CelebrationText.monthIndex(c.text("month")) % hues.length], .75, .6);
		Graphics2D k = cardSpace(g, cx, cy, enterScale(ms), exitAlpha(ms));
		cardBack(k, cw, ch, hue, 0.6);
		textLeft(k, CelebrationText.title(c, state), TITLE, TEXT, -cw / 2 + 100, -6, cw - 120);
		textLeft(k, CelebrationText.subtitle(c, state), BODY, MUTED, -cw / 2 + 100, 14, cw - 120);
		double stamp = outBack.at(Ease.window(ms, 0, 400));
		double size = 72 * (1.4 - 0.4 * stamp);
		double mx = -cw / 2 + 50;
		double ripple = Ease.window(ms, 300, 500);
		if (ripple > 0 && ripple < 1)
		{
			k.setColor(RewardsArt.alpha(hue, 1 - ripple));
			k.setStroke(new BasicStroke(3f));
			double r = 36 + 30 * ripple;
			k.draw(new Ellipse2D.Double(mx - r, -r, 2 * r, 2 * r));
		}
		art.medallion(k, "steel", "perfect_week", mx - size / 2, -size / 2, size, 1, ms / 1000.0);
		k.dispose();
		if (once(0, 400, ms))
		{
			particles.burst(rng, (float) (cx + mx), (float) cy, count("monthly_badge", 0), 120, 380, -90, 180, new Color[]{hue, RewardsArt.lighten(hue, 0.4), Color.WHITE},
				shapes(), 4, 8, 0.6f);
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
