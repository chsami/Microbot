package net.runelite.client.plugins.microbot.rewards;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.time.Month;
import java.time.format.TextStyle;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.SplittableRandom;
import net.runelite.client.ui.FontManager;

final class StageScene
{
	static final String WELCOME = "prism_rain:welcome";
	static final String HINT = "Open the Rewards panel";
	static final Color SUBTITLE = new Color(0xCFC8DC);
	static final String[] CHEST_TIERS = {"wooden", "iron", "gold", "prismatic"};

	private final Celebration c;
	private final RewardsState state;
	private final RewardsArt art;
	private final RewardsTokens tokens;
	private final Particles particles;
	private final SplittableRandom rng;
	private final int[] themeShapes;
	private final BitActing acting;
	private final Timeline tl;
	private final boolean[] fired = new boolean[16];
	private final Map<String, Font> fonts = new HashMap<>();
	final String key;
	final boolean mid;
	final boolean reduced;
	final double settleStart;
	final long duration;
	private PrismRain rain;
	private boolean calmed;
	private double s;
	private double ox;
	private double oy;
	private int vw;
	private int vh;

	StageScene(Celebration c, RewardsState state, RewardsArt art, Particles particles, SplittableRandom rng, int[] themeShapes, boolean reduced)
	{
		this.c = c;
		this.state = state;
		this.art = art;
		this.tokens = art.tokens;
		this.particles = particles;
		this.rng = rng;
		this.themeShapes = themeShapes;
		this.reduced = reduced;
		this.acting = new BitActing(tokens);
		this.key = kindKey(c);
		this.mid = !big(tokens, key);
		this.tl = timeline();
		this.settleStart = tl.start("settle", 2400);
		if (reduced)
		{
			duration = mid ? 3200 : (long) tokens.num("bigMoment", "reducedMs");
		}
		else if (mid)
		{
			duration = (long) tokens.num(3600, "midMoment", "durationMs", "chest_open");
		}
		else if (WELCOME.equals(key))
		{
			duration = (long) Math.max(tl.last(), tl.start("prismRain", 5200) + PrismRain.length(tokens, welcomeAmount()));
		}
		else
		{
			duration = (long) tokens.num(5000, "bigMoment", "durationMs", key);
		}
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

	static boolean big(RewardsTokens tokens, String key)
	{
		JsonElement kinds = tokens.at("bigMoment", "kinds");
		if (kinds == null || !kinds.isJsonArray())
		{
			return false;
		}
		for (JsonElement kind : kinds.getAsJsonArray())
		{
			if (kind.getAsString().equals(key))
			{
				return true;
			}
		}
		return false;
	}

	static boolean handles(RewardsTokens tokens, Celebration c)
	{
		return big(tokens, kindKey(c)) || Celebration.CHEST_OPEN.equals(c.kind);
	}

	private Timeline timeline()
	{
		Map<String, Double> vars = new HashMap<>();
		vars.put("N", (double) c.number("days", 0));
		vars.put("amount", (double) amount());
		vars.put("finalTier", 1.0);
		if (key.startsWith(Celebration.CHEST_OPEN))
		{
			Timeline chest = Timeline.of(tokens, "chest_open:legendary", vars);
			if (mid)
			{
				chest.retime("settle", 2400, 3300).retime("exit.alpha", 3300, 3600).retime("title.letters", 1800, 2200).without("cta.alpha", Double.NaN);
				chest.without("burst", 1).without("burst", 2);
				if (!"chest_open:rare".equals(key))
				{
					chest.without("burst", 0);
				}
			}
			else if ("chest_open:epic".equals(key))
			{
				chest.retime("settle", 2400, 4500).retime("exit.alpha", 4500, 4800).without("burst", 2);
			}
			return chest;
		}
		if ("league_result:champion".equals(key))
		{
			return Timeline.of(tokens, "league_result:promoted", vars);
		}
		return Timeline.of(tokens, key, vars);
	}

	private long amount()
	{
		JsonObject reward = RewardsState.object(c.data, "reward");
		if (reward != null)
		{
			return RewardsState.number(reward, "amount", 0);
		}
		return c.number("amount", 0);
	}

	private long welcomeAmount()
	{
		return Math.max(1, c.number("amount", (long) tokens.num(100, "welcomeCard", "number", "value")));
	}

	private void layout(int w, int h)
	{
		vw = w;
		vh = h;
		double sw = tokens.num("bigMoment", "stage", "landscape", "w");
		double sh = tokens.num("bigMoment", "stage", "landscape", "h");
		s = Math.max(tokens.num("bigMoment", "stage", "scaleMin"), Math.min(tokens.num("bigMoment", "stage", "scaleMax"), Math.min(w / sw, h / sh)));
		ox = (w - sw * s) / 2;
		oy = (h - sh * s) / 2;
	}

	double scale(int w, int h)
	{
		layout(w, h);
		return s;
	}

	private double x(double u)
	{
		return ox + u * s;
	}

	private double y(double u)
	{
		return oy + u * s;
	}

	private double slot(String slot, String field)
	{
		return tokens.num("bigMoment", "slots", "landscape", slot, field);
	}

	private boolean once(int index, double at, double ms)
	{
		if (fired[index] || ms < at)
		{
			return false;
		}
		fired[index] = true;
		return !reduced && !calmed && particles != null;
	}

	private Font font(boolean display, int style, double px)
	{
		int size = (int) Math.max(6, Math.round(px));
		String name = (display ? "d" : "s") + style + ":" + size;
		return fonts.computeIfAbsent(name, n -> display ? FontManager.getRunescapeBoldFont().deriveFont((float) size) : new Font(Font.SANS_SERIF, style, size));
	}

	static void fade(Graphics2D g, double alpha)
	{
		double base = 1;
		Composite now = g.getComposite();
		if (now instanceof AlphaComposite)
		{
			base = ((AlphaComposite) now).getAlpha();
		}
		g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) Math.max(0, Math.min(1, base * alpha))));
	}

	boolean draw(Graphics2D g, int w, int h, double ms, boolean calmed)
	{
		if (ms >= duration)
		{
			return false;
		}
		layout(w, h);
		this.calmed = calmed;
		double t = reduced ? settleStart + 700 : ms;
		double exit;
		double grow = 1;
		if (reduced)
		{
			double fadeMs = tokens.num("reduced", "fadeMs");
			double in = Ease.window(ms, 0, fadeMs);
			exit = Math.min(in, 1 - Ease.window(ms, duration - fadeMs, fadeMs));
			double from = tokens.num("reduced", "scaleFrom");
			grow = from + (1 - from) * in;
		}
		else
		{
			exit = tl.value("exit.alpha", ms, 1);
		}
		boolean live = !reduced && !calmed;
		Graphics2D k = (Graphics2D) g.create();
		RewardsArt.smooth(k);
		if (WELCOME.equals(key))
		{
			welcome(k, t, exit, grow, live, ms);
		}
		else if (key.startsWith(Celebration.CHEST_OPEN))
		{
			chest(k, t, exit, grow, live, ms);
		}
		else if (key.startsWith("league_result"))
		{
			podium(k, t, exit, grow, live, ms);
		}
		else if ("monthly_badge".equals(key))
		{
			monthly(k, t, exit, grow, live, ms);
		}
		else
		{
			milestone(k, t, exit, grow, live, ms);
		}
		k.dispose();
		return true;
	}

	private Graphics2D content(Graphics2D g, double exit, double grow)
	{
		Graphics2D k = (Graphics2D) g.create();
		fade(k, exit);
		if (grow != 1)
		{
			k.translate(vw / 2.0, vh / 2.0);
			k.scale(grow, grow);
			k.translate(-vw / 2.0, -vh / 2.0);
		}
		return k;
	}

	private void backdrop(Graphics2D g, double t, double exit, Color tint, double cx, double cy)
	{
		JsonArray fill = tokens.at(mid ? "midMoment" : "bigMoment", "backdrop", "fill").getAsJsonArray();
		double a = (reduced ? 1 : tl.value("backdrop.alpha", t, 1)) * exit;
		if (mid && !reduced)
		{
			a = Math.min(Ease.window(t, 0, tokens.num("midMoment", "backdrop", "inMs")), exit);
		}
		g.setColor(new Color(fill.get(0).getAsInt(), fill.get(1).getAsInt(), fill.get(2).getAsInt(), (int) Math.round(255 * fill.get(3).getAsDouble() * Ease.clamp(a))));
		g.fill(new Rectangle2D.Double(0, 0, vw, vh));
		if (mid)
		{
			return;
		}
		JsonArray stops = tokens.at("bigMoment", "backdrop", "vignette", "stops").getAsJsonArray();
		float r = (float) (0.65 * Math.max(vw, vh));
		float[] at = new float[stops.size()];
		Color[] colors = new Color[stops.size()];
		for (int i = 0; i < at.length; i++)
		{
			at[i] = (float) stops.get(i).getAsJsonArray().get(0).getAsDouble();
			colors[i] = RewardsArt.alpha(tint, stops.get(i).getAsJsonArray().get(1).getAsDouble() * 0.8 * Ease.clamp(a));
		}
		Graphics2D v = (Graphics2D) g.create();
		v.setPaint(new RadialGradientPaint(new Point2D.Double(cx, cy), r, at, colors));
		v.fill(new Rectangle2D.Double(0, 0, vw, vh));
		v.dispose();
	}

	private double rotation(double t)
	{
		if (reduced)
		{
			return 0;
		}
		return 20 * Math.min(t, settleStart) / 1000 + Math.max(0, t - settleStart) / 1000 * tokens.num("settle", "raysDegPerS");
	}

	private void rays(Graphics2D g, double cx, double cy, double r, Color[] colors, double t, double strength, double wedge)
	{
		if (reduced)
		{
			art.rays(g, cx, cy, r, colors, 0, 0.35 / 0.72, wedge);
			return;
		}
		art.rays(g, cx, cy, r, colors, rotation(t), strength, wedge);
	}

	private double breath(double t)
	{
		if (reduced || t < settleStart)
		{
			return 1;
		}
		return 1 + tokens.num("settle", "heroBreath", "scale") * Math.sin(2 * Math.PI * (t - settleStart) / tokens.num("settle", "heroBreath", "periodMs"));
	}

	private double pulse(double t)
	{
		if (reduced || t < settleStart)
		{
			return 1;
		}
		double ph = (t - settleStart) % tokens.num("settle", "numberPulse", "everyMs");
		double dur = tokens.num("settle", "numberPulse", "durMs");
		return ph < dur ? 1 + (tokens.num("settle", "numberPulse", "scale") - 1) * Math.sin(Math.PI * ph / dur) : 1;
	}

	private void embers(Graphics2D g, double t, double hx, double hy, double heroH, Color tint, boolean live)
	{
		if (!live || t < settleStart)
		{
			return;
		}
		double every = tokens.num("settle", "embers", "everyMs");
		double life = tokens.num("settle", "embers", "lifeMs");
		int max = (int) tokens.num("settle", "embers", "max");
		double[] rise = tokens.nums("settle", "embers", "riseUps");
		double[] size = tokens.nums("settle", "embers", "sizeU");
		double sway = tokens.num("settle", "embers", "swayU");
		double hz = tokens.num("settle", "embers", "swayHz");
		int n = (int) ((t - settleStart) / every);
		int drawn = 0;
		for (int i = n; i >= Math.max(0, n - 40) && drawn < max; i--)
		{
			double age = t - (settleStart + i * every);
			if (age < 0 || age > life)
			{
				continue;
			}
			drawn++;
			SplittableRandom r = new SplittableRandom(c.seed() * 1000 + i);
			double x0 = hx + (r.nextDouble() * 0.8 - 0.4) * heroH;
			double y0 = hy + 0.3 * heroH;
			double up = (rise[0] + r.nextDouble() * (rise[1] - rise[0])) * s * age / 1000;
			double side = sway * s * Math.sin(2 * Math.PI * hz * age / 1000 + i);
			double sz = (size[0] + r.nextDouble() * (size[1] - size[0])) * s * 2;
			double a = Math.sin(Math.PI * age / life) * 0.8;
			double ex = x0 + side;
			double ey = y0 - up;
			g.setPaint(new RadialGradientPaint(new Point2D.Double(ex, ey), (float) Math.max(1, sz), new float[]{0f, .4f, 1f},
				new Color[]{RewardsArt.alpha(tint, a), RewardsArt.alpha(tint, a * 0.6), RewardsArt.alpha(tint, 0)}));
			g.fill(new Ellipse2D.Double(ex - sz, ey - sz, sz * 2, sz * 2));
		}
	}

	private void bursts(double ms, double hx, double hy, int count, Color[] palette)
	{
		JsonArray positions = tokens.at("burst", "positions", "bigMoment").getAsJsonArray();
		for (Timeline.Row row : tl.events("burst"))
		{
			int index = (int) row.from;
			if (once(index, row.start, ms))
			{
				JsonArray at = positions.get(Math.min(index, positions.size() - 1)).getAsJsonArray();
				particles.spread(rng, tokens, (float) (hx + at.get(0).getAsDouble() * s), (float) (hy + at.get(1).getAsDouble() * s), count, s, palette, themeShapes);
			}
		}
	}

	private void drawParticles(Graphics2D g, boolean live)
	{
		if (live && particles != null)
		{
			particles.draw(g, false);
		}
	}

	private void bit(Graphics2D g, String role, double t, double cx, double feet, double height, double lookX, double lookY)
	{
		BitActing.Frame frame = acting.state(role, t, reduced);
		if (frame == null)
		{
			return;
		}
		art.bit(g, frame, cx, feet, height, t / 1000.0, lookX - cx, lookY - (feet - height / 2));
	}

	private void number(Graphics2D g, String text, double cx, double baseline, double px, Color tint)
	{
		Font f = font(true, Font.BOLD, px);
		RewardsArt.outlinedText(g, text, f, cx, baseline, Color.WHITE, RewardsArt.lighten(tint, 0.35), new Color(0x0B0910), tokens.num("bigMoment", "number", "outline", "wFrac"));
	}

	private Font fitted(Graphics2D g, String text, boolean display, int style, double px, double width)
	{
		Font f = font(display, style, px);
		if (g.getFontMetrics(f).stringWidth(text) <= width)
		{
			return f;
		}
		return font(display, style, px * 0.85);
	}

	private void card(Graphics2D g, double t, Color tint, String title, Color titleColour, double spacing, String subtitle, boolean hint)
	{
		double alpha = reduced ? 1 : tl.value("card.alpha", t, 0);
		if (alpha <= 0)
		{
			return;
		}
		double scale = reduced ? 1 : tl.value("card.scale", t, 1);
		double cx0 = x(slot("card", "x"));
		double cy0 = y(slot("card", "y"));
		double cw = slot("card", "w") * s;
		double ch = (hint ? slot("card", "h") : slot("subtitle", "baseline") - slot("card", "y") + 20) * s;
		double r = slot("card", "r") * s * 2;
		Graphics2D k = (Graphics2D) g.create();
		fade(k, alpha);
		k.translate(cx0 + cw / 2, cy0 + ch / 2);
		k.scale(scale, scale);
		k.translate(-cw / 2, -ch / 2);
		for (int i = 4; i >= 1; i--)
		{
			k.setColor(new Color(0, 0, 0, 22));
			k.fill(new RoundRectangle2D.Double(-i * s, 6 * s - i * s + i, cw + 2 * i * s, ch + 2 * i * s, r + i * s, r + i * s));
		}
		RoundRectangle2D box = new RoundRectangle2D.Double(0, 0, cw, ch, r, r);
		k.setPaint(new GradientPaint(0, 0, new Color(0x3B3350), 0, (float) ch, new Color(0x221C2C)));
		k.fill(box);
		k.setColor(new Color(255, 255, 255, 31));
		k.setStroke(new BasicStroke((float) (0.8 * s)));
		k.draw(new RoundRectangle2D.Double(1.2 * s, 1.2 * s, cw - 2.4 * s, ch - 2.4 * s, r - 2, r - 2));
		k.setColor(tint);
		k.setStroke(new BasicStroke((float) (1.5 * s)));
		k.draw(box);
		double inner = cw - 24 * s;
		double titleBase = (slot("title", "baseline") - slot("card", "y")) * s;
		double subBase = (slot("subtitle", "baseline") - slot("card", "y")) * s;
		if (spacing > 0)
		{
			double letters = reduced ? 1 : tl.value("title.letters", t, 1);
			spaced(k, title, font(false, Font.BOLD, slot("title", "font") * s), cw / 2, titleBase, titleColour, spacing, letters, inner);
		}
		else
		{
			Font f = fitted(k, title, false, Font.BOLD, slot("title", "font") * s, inner);
			CelebrationScene.text(k, title, f, titleColour, cw / 2, titleBase, inner);
		}
		Font sub = fitted(k, subtitle, false, Font.PLAIN, slot("subtitle", "font") * s, inner);
		CelebrationScene.text(k, subtitle, sub, SUBTITLE, cw / 2, subBase, inner);
		double ctaAlpha = reduced ? 1 : tl.value("cta.alpha", t, 0);
		if (hint && ctaAlpha > 0)
		{
			Graphics2D hl = (Graphics2D) k.create();
			fade(hl, ctaAlpha);
			double base = (slot("cta", "y") - slot("card", "y") + slot("cta", "h") * 0.6) * s;
			CelebrationScene.text(hl, HINT, font(false, Font.PLAIN, slot("cta", "font") * 0.9 * s), SUBTITLE, cw / 2, base, inner);
			hl.dispose();
		}
		k.dispose();
	}

	private void spaced(Graphics2D g, String text, Font font, double cx, double baseline, Color colour, double spacingEm, double progress, double maxWidth)
	{
		g.setFont(font);
		FontMetrics fm = g.getFontMetrics();
		double gap = font.getSize2D() * spacingEm;
		double total = 0;
		for (int i = 0; i < text.length(); i++)
		{
			total += fm.charWidth(text.charAt(i)) + (i < text.length() - 1 ? gap : 0);
		}
		if (total > maxWidth)
		{
			gap = Math.max(0, gap - (total - maxWidth) / Math.max(1, text.length() - 1));
			total = Math.min(total, maxWidth);
		}
		double lx = cx - total / 2;
		int n = text.length();
		for (int i = 0; i < n; i++)
		{
			double p = Ease.clamp(progress * (n + 3) - i);
			String ch = String.valueOf(text.charAt(i));
			g.setColor(new Color(0, 0, 0, (int) (120 * p)));
			g.drawString(ch, (float) lx, (float) (baseline + 1 - 6 * (1 - p)));
			g.setColor(RewardsArt.alpha(colour, p));
			g.drawString(ch, (float) lx, (float) (baseline - 6 * (1 - p)));
			lx += fm.charWidth(text.charAt(i)) + gap;
		}
	}

	private void hintLine(Graphics2D g, double t, double cx, double ctaY, double ctaH)
	{
		double a = reduced ? 1 : tl.value("cta.alpha", t, 0);
		if (a <= 0)
		{
			return;
		}
		Graphics2D hl = (Graphics2D) g.create();
		fade(hl, a);
		CelebrationScene.text(hl, HINT, font(false, Font.PLAIN, slot("cta", "font") * 0.9 * s), SUBTITLE, cx, ctaY + ctaH * 0.6, 300 * s);
		hl.dispose();
	}

	private void bloom(Graphics2D g, double t, double at, double cx, double cy, Color tint, double scale, boolean ring)
	{
		if (reduced || scale <= 0)
		{
			return;
		}
		double rel = t - at;
		if (rel < 0)
		{
			return;
		}
		double rise = tokens.num("bloom", "envelope", "riseMs");
		double hold = tokens.num("bloom", "envelope", "holdMs");
		double decay = tokens.num("bloom", "envelope", "decayMs");
		double e;
		if (rel < rise)
		{
			e = rel / rise;
		}
		else if (rel < rise + hold)
		{
			e = 1;
		}
		else
		{
			e = 1 - tl.ease(tokens.str("bloom", "envelope", "decayEase"), (rel - rise - hold) / decay);
		}
		art.bloom(g, cx, cy, 0.5 * Math.hypot(vw, vh), tint, e, scale);
		if (!ring)
		{
			return;
		}
		double tr = rel - tokens.num("bloom", "ring", "delayMs");
		double dur = tokens.num("bloom", "ring", "durMs");
		if (tr < 0 || tr > dur)
		{
			return;
		}
		double p = tl.ease(tokens.str("bloom", "ring", "ease"), tr / dur);
		double[] rr = tokens.nums("bloom", "ring", "rU");
		double[] ww = tokens.nums("bloom", "ring", "wU");
		double[] aa = tokens.nums("bloom", "ring", "alpha");
		double radius = (rr[0] + (rr[1] - rr[0]) * p) * s;
		g.setColor(RewardsArt.alpha(tokens.paint("bloom", "ring", "colour"), (aa[0] + (aa[1] - aa[0]) * p) * 0.8));
		g.setStroke(new BasicStroke((float) ((ww[0] + (ww[1] - ww[0]) * p) * s)));
		g.draw(new Ellipse2D.Double(cx - radius, cy - radius, radius * 2, radius * 2));
	}

	private void milestone(Graphics2D g, double t, double exit, double grow, boolean live, double ms)
	{
		long days = c.number("days", 0);
		String tier = c.text("flameTier") == null ? RewardsArt.flameTier((int) days) : c.text("flameTier");
		Color tint = art.flameColors(tier, t / 1000.0)[1];
		double hx = x(slot("hero", "cx"));
		double hy = y(slot("hero", "cy"));
		double heroH = slot("hero", "h") * s;
		backdrop(g, t, exit, tint, hx, hy);
		Graphics2D k = content(g, exit, grow);
		double ra = reduced ? 1 : tl.value("rays.alpha", t, 0);
		if (ra > 0)
		{
			rays(k, hx, hy, slot("rays", "r") * s, new Color[]{tint, RewardsArt.lighten(tint, 0.4)}, t, ra * 0.9, 10);
			art.halo(k, hx, hy, heroH * 0.9, tint, 0.45 * ra);
		}
		double wave = reduced ? 0 : tl.value("shockwave.alpha", t, 0);
		if (wave > 0)
		{
			double r = tl.value("shockwave.r", t, 20) * s;
			k.setColor(RewardsArt.alpha(RewardsArt.lighten(tint, 0.5), wave * 0.8));
			k.setStroke(new BasicStroke((float) (6 * s * wave)));
			k.draw(new Ellipse2D.Double(hx - r, hy - r, r * 2, r * 2));
		}
		double ha = reduced ? 1 : tl.value("hero.alpha", t, 0);
		if (ha > 0)
		{
			double hs = reduced ? 1 : tl.value("hero.scale", t, 0.2);
			double hdy = reduced ? 0 : tl.value("hero.dy", t, 60) * s;
			double flicker = t > settleStart ? tokens.num("settle", "flameFlickerScaleY") / Math.max(0.01, art.flickerScaleY) : 1;
			Graphics2D f = (Graphics2D) k.create();
			fade(f, ha);
			art.flame(f, tier, hx, hy + heroH / 2 + hdy, heroH * hs * breath(t) / tokens.num(1, "art", "flame", "tierScale", tier), t / 1000.0, reduced ? 0 : flicker, 0);
			f.dispose();
		}
		embers(k, t, hx, hy, heroH, tint, live);
		double na = reduced ? 1 : tl.value("number.alpha", t, 0);
		if (na > 0)
		{
			long shown = reduced ? days : Math.round(tl.value("number.count", t, 0));
			double ns = (reduced ? 1 : tl.value("number.scale", t, 1)) * pulse(t);
			Graphics2D n = (Graphics2D) k.create();
			fade(n, na);
			number(n, String.valueOf(shown), x(slot("number", "cx")), y(slot("number", "baseline")), slot("number", "font") * s * ns, tint);
			n.dispose();
		}
		String chestId = c.text("chestId");
		double sideX = x(slot("side", "cx"));
		double sideFeet = y(slot("side", "feetY"));
		if (chestId != null && (reduced || t >= tl.start("side.dropY", 2050)))
		{
			double drop = reduced ? 0 : tl.value("side.dropY", t, -220) * s;
			double cw = slot("side", "w") * s;
			art.chest(k, milestoneChestTier(chestId), sideX - cw / 2, sideFeet - cw * 50 / 64 + drop, cw, 0, t / 1000.0, null, 0, true, reduced);
		}
		bursts(ms, hx, hy, (int) tokens.num(80, "burst", "counts", key), new Color[]{tint, new Color(0xFFE27A), Color.WHITE, art.spark});
		drawParticles(k, live);
		boolean landed = chestId != null && t >= tl.end("side.dropY", 2650);
		bit(k, key, t, x(slot("bit", "cx")), y(slot("bit", "feetY")), slot("bit", "h") * s, landed ? sideX : hx, landed ? sideFeet - 20 * s : hy);
		long freezes = c.number("freezes", 0);
		String subtitle = chestId == null ? "Milestone reached" : "Milestone chest" + (freezes > 0 ? " + " + freezes + (freezes == 1 ? " Streak Freeze" : " Streak Freezes") : "");
		card(k, t, tint, days + "-day streak!", Color.WHITE, 0, subtitle, chestId != null);
		k.dispose();
	}

	private String milestoneChestTier(String id)
	{
		if (state != null)
		{
			for (RewardsState.Chest chest : state.chests)
			{
				if (id.equals(chest.id) && chest.tier != null)
				{
					return chest.tier;
				}
			}
		}
		return "gold";
	}

	private void chest(Graphics2D g, double t, double exit, double grow, boolean live, double ms)
	{
		String tier = RewardsState.text(c.data, "tier");
		String finalTier = RewardsState.text(c.data, "finalTier");
		boolean upgraded = RewardsState.bool(c.data, "upgraded", false) && finalTier != null && !finalTier.equals(tier);
		String end = finalTier == null ? tier : finalTier;
		String rarity = key.substring(key.indexOf(':') + 1);
		Color tint = tokens.rarity(rarity);
		double heroH = slot("hero", "h") * s * (mid ? 0.7 : 1);
		double hx = x(slot("hero", "cx"));
		double hy = y(mid ? slot("hero", "cy") + 10 : tokens.num(slot("hero", "cy"), "bigMoment", "kindSpec", "chest_open:epic", "heroOverride", "cy"));
		backdrop(g, t, exit, tint, hx, hy);
		Graphics2D k = content(g, exit, grow);
		String shown = shownTier(tier, end, upgraded, t);
		boolean prismatic = "prismatic".equals(shown);
		double ra = reduced ? 1 : tl.value("rays.alpha", t, 0);
		double rr = slot("rays", "r") * s * (mid ? 0.7 : 1);
		if (ra > 0)
		{
			if (prismatic)
			{
				rays(k, hx, hy, rr * 1.15, art.rainbowRays(rotation(t)), t, ra, tokens.num("art", "chest", "crystal", "rays", "wedgeDeg"));
			}
			else
			{
				rays(k, hx, hy, rr, new Color[]{tint}, t, ra, 10);
			}
			art.halo(k, hx, hy, heroH, tint, 0.4 * ra);
		}
		double hs = reduced ? 1 : tl.value("hero.scale", t, 0.3);
		double wobble = 0;
		if (!reduced && t >= 300 && t < 900)
		{
			wobble = 4 * Math.sin((t - 300) / 600 * 3 * 2 * Math.PI * (1 + (t - 300) / 900));
		}
		double shake = 0;
		if (!reduced && t >= 900 && t < 1400 && (upgraded || !mid))
		{
			shake = tl.value("hero.shakePx", t, 0) * s / 1.27 * Math.sin((t - 900) / 500 * Math.PI * 14);
		}
		double lid = reduced ? art.lidOpenDeg : tl.value("lid.deg", t, 0);
		double open = Ease.clamp(lid / art.lidOpenDeg);
		double seam = reduced ? 0 : tl.value("seam", t, 0);
		double cw = heroH * 64 / 56 * 0.95 * hs * tokens.num(1, "art", "chest", "tierScale", shown == null ? "wooden" : shown);
		Graphics2D box = (Graphics2D) k.create();
		box.translate(hx + shake, hy);
		box.rotate(Math.toRadians(wobble));
		art.chest(box, shown, -cw / 2, -cw * 28 / 64, cw, open, t / 1000.0, tint, seam, open * -art.lidOpenDeg <= 90, reduced);
		box.dispose();
		embers(k, t, hx, hy, heroH, tint, live);
		Color[] palette = prismatic ? new Color[]{tint, Color.WHITE, art.spark, RewardsArt.hsl(0, .92, .64), RewardsArt.hsl(47, .92, .64), RewardsArt.hsl(94, .92, .64),
			RewardsArt.hsl(141, .92, .64), RewardsArt.hsl(188, .92, .64), RewardsArt.hsl(235, .92, .64)} : new Color[]{tint, Color.WHITE, art.spark};
		bursts(ms, hx, hy, (int) tokens.num(50, "burst", "counts", key), palette);
		boolean prisms = "prisms".equals(rewardKind());
		if (prisms && once(10, tl.start("lid.deg", 1400), ms))
		{
			particles.burst(rng, (float) hx, (float) (hy - heroH * 0.1), 24, (float) (150 * s / 1.27), (float) (450 * s / 1.27), -90, 50, new Color[]{art.prismA, art.prismB},
				new int[]{Particles.HEX_PRISM}, 7, 11, 0.8f);
		}
		drawParticles(k, live);
		if (mid)
		{
			double cardX = x(slot("card", "x"));
			double cardW = slot("card", "w") * s;
			bit(k, Celebration.CHEST_OPEN, t, cardX + cardW - 30 * s, y(slot("card", "y")), 48 * s, hx, hy);
		}
		else
		{
			bit(k, key, t, x(slot("bit", "cx")), y(slot("bit", "feetY")), slot("bit", "h") * s, hx, hy);
		}
		double numberAt = tl.start("number.scale", 1750);
		if (reduced || t >= numberAt)
		{
			double ns = (reduced ? 1 : tl.value("number.scale", t, 1)) * pulse(t);
			double px = 44 * s * ns * (mid ? 0.75 : 1);
			double base = y(218);
			if (prisms)
			{
				long count = reduced ? amount() : Math.round(tl.value("number.count", t, amount()));
				String text = "+" + count;
				Font f = font(true, Font.BOLD, px);
				double tw = k.getFontMetrics(f).stringWidth(text);
				double icon = px * 0.8;
				art.prism(k, hx - tw / 2 - icon * 0.65 - icon / 2 + icon * 0.45, base - px * 0.33 - icon / 2, icon);
				number(k, text, hx + icon * 0.45, base, px, tint);
			}
			else
			{
				String text = CelebrationText.reward(c.data);
				Font f = font(true, Font.BOLD, px);
				double max = 460 * s;
				double fitPx = px * Math.min(1, max / Math.max(1, k.getFontMetrics(f).stringWidth(text)));
				number(k, text, hx, base, Math.max(12, fitPx), tint);
			}
		}
		JsonElement use = tokens.at("bloom", "uses", key);
		if (use != null && use.isJsonObject())
		{
			bloom(k, t, tl.start("lid.deg", 1400), hx, hy, tint, use.getAsJsonObject().get("stopsScale").getAsDouble(), use.getAsJsonObject().get("ring").getAsBoolean());
		}
		String sub = CelebrationText.subtitle(c, state);
		String prefix = CelebrationText.pretty(rarity) + " · ";
		if (sub.startsWith(prefix))
		{
			sub = sub.substring(prefix.length());
		}
		card(k, t, tint, rarity.toUpperCase(Locale.ROOT), tint, 0.14, sub, !mid && !c.local);
		k.dispose();
	}

	private String rewardKind()
	{
		JsonObject reward = RewardsState.object(c.data, "reward");
		return reward == null ? null : RewardsState.text(reward, "kind");
	}

	private String shownTier(String tier, String end, boolean upgraded, double t)
	{
		if (!upgraded || reduced)
		{
			return end;
		}
		double from = tl.start("crit.steps", 900);
		double to = tl.end("crit.steps", 1400);
		if (t < from)
		{
			return tier;
		}
		if (t >= to)
		{
			return end;
		}
		int a = index(tier);
		int b = index(end);
		int step = a + (int) Math.floor((b - a + 1) * (t - from) / (to - from));
		return CHEST_TIERS[Math.max(0, Math.min(b, step))];
	}

	static int index(String tier)
	{
		for (int i = 0; i < CHEST_TIERS.length; i++)
		{
			if (CHEST_TIERS[i].equals(tier))
			{
				return i;
			}
		}
		return 0;
	}

	private void podium(Graphics2D g, double t, double exit, double grow, boolean live, double ms)
	{
		boolean champion = "league_result:champion".equals(key);
		String tier = c.text("tier");
		String next = c.text("newTier") == null ? tier : c.text("newTier");
		Color[] metal = tokens.metal(next);
		Color tint = champion ? tokens.metal("dragon")[3] : metal[0];
		double shx = x(tokens.num("podium", "shield", "cx"));
		double shy = y(tokens.num("podium", "shield", "cy"));
		double shH = tokens.num("podium", "shield", "h") * s;
		backdrop(g, t, exit, tint, shx, shy);
		Graphics2D k = content(g, exit, grow);
		rays(k, shx, shy, 160 * s, new Color[]{tint}, t, 1, 10);
		art.halo(k, shx, shy, 90 * s, tint, 0.45);
		double flip = reduced ? 180 : tl.value("shield.flipDeg", t, 0);
		double fx = Math.max(0.05, Math.abs(Math.cos(Math.toRadians(flip))));
		Graphics2D sh = (Graphics2D) k.create();
		sh.translate(shx, shy);
		sh.scale(fx, 1);
		art.shield(sh, flip < 90 ? tier : next, -24 * shH / 56, -28 * shH / 56, shH, t / 1000.0);
		sh.dispose();
		plaque(k, t, champion ? "DRAGON CHAMPION" : CelebrationText.pretty(next).toUpperCase(Locale.ROOT) + " LEAGUE", next);
		double baseY = y(tokens.num("podium", "baseY"));
		double blockW = tokens.num("podium", "blockW") * s;
		long rank = Math.max(1, Math.min(3, c.number("rank", 1)));
		for (String r : new String[]{"2", "1", "3"})
		{
			double rise = reduced ? 1 : tl.value("podium.rise[" + r + "]", t, 0);
			if (rise <= 0)
			{
				continue;
			}
			art.podiumBlock(k, x(tokens.num("podium", "cx", r)), baseY, blockW, tokens.num("podium", "h", r) * s * rise, s, next, Integer.parseInt(r));
		}
		if (reduced || t >= tl.start("chips.drop", 600))
		{
			double drop = reduced ? 0 : tl.value("chips.drop", t, -40) * s;
			for (String r : new String[]{"1", "2", "3"})
			{
				boolean user = Integer.parseInt(r) == rank;
				double bx = x(tokens.num("podium", "cx", r));
				double top = baseY - tokens.num("podium", "h", r) * s;
				art.avatarChip(k, bx - (user ? 20 * s : 0), top - tokens.num("podium", "chip", "cyAboveTop") * s + drop, s, user, art.spark);
			}
		}
		bloom(k, t, tl.start("bloom", 1250), shx, shy, tint, tokens.num(0.8, "bloom", "uses", "league_result:promoted", "stopsScale"), true);
		JsonArray from = tokens.at("burst", "cannons", "from").getAsJsonArray();
		double[] angles = tokens.nums("burst", "cannons", "angleDeg");
		Color[] palette = tokens.theme("classic").palette;
		for (Timeline.Row row : tl.events("cannon"))
		{
			int i = (int) row.from;
			if (once(4 + i, row.start, ms))
			{
				JsonArray at = from.get(i).getAsJsonArray();
				particles.cannon(rng, tokens, (float) (at.get(0).getAsDouble() * vw), (float) (at.get(1).getAsDouble() * vh), angles[i], s, palette);
			}
		}
		drawParticles(k, live);
		String user = String.valueOf(rank);
		double userTop = baseY - tokens.num("podium", "h", user) * s;
		bit(k, key, t, x(tokens.num("podium", "cx", user)) + 26 * s, userTop, 56 * s, shx, shy);
		if (reduced || t >= tl.start("plaque.text", 1700))
		{
			long prisms = c.number("prisms", 0);
			long sparks = c.number("sparks", 0);
			String line = (champion ? "Champion" : "Promoted") + " · #" + c.number("rank", 1) + (sparks > 0 ? String.format(Locale.ROOT, " · %,d Sparks", sparks) : "")
				+ (prisms > 0 ? " · +" + prisms + " Prisms" : "");
			CelebrationScene.text(k, line, font(false, Font.PLAIN, tokens.num("podium", "rankLine", "font") * s), SUBTITLE, x(tokens.num("podium", "rankLine", "cx")),
				y(tokens.num("podium", "rankLine", "baseline")), 420 * s);
		}
		hintLine(k, t, x(tokens.num("podium", "cta", "cx")), y(tokens.num("podium", "cta", "y")), tokens.num("podium", "cta", "h") * s);
		k.dispose();
	}

	private void plaque(Graphics2D g, double t, String text, String metalName)
	{
		double sx = reduced ? 1 : tl.value("plaque.scaleX", t, 0);
		if (sx <= 0)
		{
			return;
		}
		Color[] metal = tokens.metal(metalName);
		Color base = metal[1] == null ? art.prismB : metal[1];
		Color dark = metal[2];
		double cx = x(tokens.num("podium", "plaque", "cx"));
		double py = y(tokens.num("podium", "plaque", "y"));
		double w = tokens.num("podium", "plaque", "w") * s * sx;
		double h = tokens.num("podium", "plaque", "h") * s;
		double tailW = tokens.num("podium", "plaque", "tailW") * s;
		double drop = tokens.num("podium", "plaque", "tailDrop") * s;
		Graphics2D p = (Graphics2D) g.create();
		for (int sign = -1; sign <= 1; sign += 2)
		{
			double x0 = cx + sign * (w / 2 - 4 * s);
			double x1 = cx + sign * (w / 2 + tailW);
			Path2D tail = new Path2D.Double();
			tail.moveTo(x0, py + drop);
			tail.lineTo(x1, py + drop);
			tail.lineTo(x1 - sign * 7 * s, py + drop + h / 2);
			tail.lineTo(x1, py + drop + h);
			tail.lineTo(x0, py + drop + h);
			tail.closePath();
			p.setColor(RewardsArt.mix(dark, Color.BLACK, 0.2));
			p.fill(tail);
			p.setColor(art.ink);
			p.setStroke(new BasicStroke((float) (1.2 * s)));
			p.draw(tail);
		}
		RoundRectangle2D band = new RoundRectangle2D.Double(cx - w / 2, py, w, h, 8 * s, 8 * s);
		p.setPaint(new GradientPaint(0, (float) py, base, 0, (float) (py + h), dark));
		p.fill(band);
		p.setColor(art.ink);
		p.setStroke(new BasicStroke((float) (1.2 * s)));
		p.draw(band);
		p.setColor(new Color(255, 255, 255, 102));
		p.setStroke(new BasicStroke((float) s));
		p.draw(new Line2D.Double(cx - w / 2 + 4 * s, py + 2 * s, cx + w / 2 - 4 * s, py + 2 * s));
		if ((reduced || tl.value("plaque.text", t, 0) > 0.5) && sx > 0.9)
		{
			Font f = font(false, Font.BOLD, tokens.num("podium", "plaque", "text", "font") * s);
			p.setFont(f);
			spacedOutlined(p, text, f, cx, py + h * 0.68, tokens.num("podium", "plaque", "text", "spacingEm"), w - 24 * s);
		}
		p.dispose();
	}

	private void spacedOutlined(Graphics2D g, String text, Font font, double cx, double baseline, double spacingEm, double maxWidth)
	{
		FontMetrics fm = g.getFontMetrics(font);
		double gap = font.getSize2D() * spacingEm;
		double total = 0;
		for (int i = 0; i < text.length(); i++)
		{
			total += fm.charWidth(text.charAt(i)) + (i < text.length() - 1 ? gap : 0);
		}
		if (total > maxWidth)
		{
			gap = Math.max(0, gap - (total - maxWidth) / Math.max(1, text.length() - 1));
			total = Math.min(total, maxWidth);
		}
		double lx = cx - total / 2;
		for (int i = 0; i < text.length(); i++)
		{
			double w = fm.charWidth(text.charAt(i));
			RewardsArt.outlinedText(g, String.valueOf(text.charAt(i)), font, lx + w / 2, baseline, Color.WHITE, Color.WHITE, new Color(0x0B0910), 0.06);
			lx += w + gap;
		}
	}

	private void monthly(Graphics2D g, double t, double exit, double grow, boolean live, double ms)
	{
		int month = CelebrationText.monthIndex(c.text("month"));
		int[] hues = tokens.monthHues();
		double hue = hues[Math.floorMod(month, hues.length)];
		Color tint = RewardsArt.hsl(hue, .85, .62);
		double hx = x(slot("hero", "cx"));
		double hy = y(slot("hero", "cy"));
		double heroH = slot("hero", "h") * s;
		backdrop(g, t, exit, tint, hx, hy);
		Graphics2D k = content(g, exit, grow);
		rays(k, hx, hy, slot("rays", "r") * s, new Color[]{tint}, t, 0.8, 10);
		art.halo(k, hx, hy, heroH * 0.9, tint, 0.4);
		double ripple = reduced ? 0 : tl.value("ripple.alpha", t, 0);
		if (ripple > 0)
		{
			double r = heroH / 2 * tl.value("ripple.r", t, 0.5);
			k.setColor(RewardsArt.alpha(tint, ripple * 0.8));
			k.setStroke(new BasicStroke((float) (5 * s)));
			k.draw(new Ellipse2D.Double(hx - r, hy - r, r * 2, r * 2));
		}
		double ha = reduced ? 1 : tl.value("hero.alpha", t, 0);
		double size = heroH * (reduced ? 1 : tl.value("hero.scale", t, 1.4));
		if (ha > 0)
		{
			Graphics2D m = (Graphics2D) k.create();
			fade(m, ha);
			art.monthlyMedallion(m, month, hx - size / 2, hy - size / 2, size, 1);
			double shine = reduced ? -1 : tl.value("shine.x", t, -1);
			if (shine > -1 && shine < 1)
			{
				Graphics2D sw = (Graphics2D) m.create();
				sw.clip(new Ellipse2D.Double(hx - size / 2, hy - size / 2, size, size));
				double sx = hx + shine * size * 0.53;
				sw.setPaint(new GradientPaint((float) (sx - size * 0.1), 0, new Color(255, 255, 255, 0), (float) sx, 0, new Color(255, 255, 255, 110), true));
				sw.fill(new Rectangle2D.Double(sx - size * 0.1, hy - size / 2, size * 0.2, size));
				sw.dispose();
			}
			double rib = reduced ? 1 : tl.value("ribbon.scaleX", t, 0);
			if (rib > 0)
			{
				Graphics2D r = (Graphics2D) m.create();
				r.translate(hx, 0);
				r.scale(rib, 1);
				r.translate(-hx, 0);
				String name = Month.of(Math.floorMod(month, 12) + 1).getDisplayName(TextStyle.FULL, Locale.ENGLISH).toUpperCase(Locale.ROOT);
				art.ribbon(r, hx, hy + size * 0.12, size, RewardsArt.hsl(hue, .7, .45), RewardsArt.hsl(hue, .7, .28), name);
				r.dispose();
			}
			m.dispose();
		}
		embers(k, t, hx, hy, heroH, tint, live);
		bursts(ms, hx, hy, (int) tokens.num(48, "burst", "counts", key), new Color[]{tint, Color.WHITE, art.iceHi});
		drawParticles(k, live);
		bit(k, key, t, x(slot("bit", "cx")), y(slot("bit", "feetY")), slot("bit", "h") * s, hx, hy);
		card(k, t, tint, CelebrationText.title(c, state), Color.WHITE, 0, CelebrationText.subtitle(c, state), true);
		k.dispose();
	}

	private void welcome(Graphics2D g, double t, double exit, double grow, boolean live, double ms)
	{
		Color tint = art.prismA;
		double hx = x(slot("hero", "cx"));
		double hy = y(slot("hero", "cy") - 10);
		long amount = welcomeAmount();
		double rainAt = tl.start("prismRain", 5200);
		if (!reduced && t >= rainAt)
		{
			if (rain == null)
			{
				rain = new PrismRain(tokens, art, c.seed(), amount, state == null ? 0 : state.prisms - amount, CelebrationText.reason("welcome"));
			}
		}
		if (exit > 0)
		{
			backdrop(g, t, exit, tint, hx, hy);
			Graphics2D k = content(g, exit, grow);
			rays(k, hx, hy, slot("rays", "r") * s, rainbow(), t, 0.75, 12);
			art.halo(k, hx, hy, tokens.num("welcomeCard", "hero", "glow", "r") * s, tint, 0.5);
			int n = (int) tokens.num("welcomeCard", "hero", "orbit", "n");
			double orbitR = tokens.num("welcomeCard", "hero", "orbit", "rU") * s;
			double tilt = tokens.num("welcomeCard", "hero", "orbit", "tiltY");
			double period = tokens.num("welcomeCard", "hero", "orbit", "periodMs");
			double shard = tokens.num("welcomeCard", "hero", "orbit", "shardU") * s;
			double oa = reduced ? 1 : tl.value("orbit.alpha", t, 0);
			Graphics2D o = (Graphics2D) k.create();
			fade(o, oa);
			orbit(o, t, n, period, hx, hy, orbitR, tilt, shard * 0.85, false);
			double hs = reduced ? 1 : tl.value("hero.scale", t, 0.2);
			double big = tokens.num("welcomeCard", "hero", "prism", "h") * s * hs;
			art.prism(k, hx - big / 2, hy - big / 2, big);
			orbit(o, t, n, period, hx, hy, orbitR, tilt, shard * 1.1, true);
			o.dispose();
			bursts(ms, hx, hy, (int) tokens.num(60, "burst", "counts", key), new Color[]{RewardsArt.hsl(0, .92, .64), RewardsArt.hsl(47, .92, .64), RewardsArt.hsl(94, .92, .64),
				RewardsArt.hsl(141, .92, .64), RewardsArt.hsl(188, .92, .64), RewardsArt.hsl(235, .92, .64), Color.WHITE});
			drawParticles(k, live);
			double numberStart = tl.start("number.count", 600);
			if (reduced || t >= numberStart)
			{
				long shown = reduced ? amount : Math.round(amount * Ease.clamp(tl.value("number.count", t, 0) / Math.max(1, tokens.num(100, "welcomeCard", "number", "value"))));
				double ns = (reduced ? 1 : tl.value("number.scale", t, 1)) * pulse(t);
				double px = tokens.num("welcomeCard", "number", "font") * s * ns;
				double nx = x(slot("number", "cx")) + 14 * s;
				double ny = y(slot("number", "baseline") + 12);
				String text = String.valueOf(shown);
				double tw = k.getFontMetrics(font(true, Font.BOLD, px)).stringWidth(text);
				double icon = tokens.num("welcomeCard", "number", "prismIconU") * s;
				art.prism(k, nx - tw / 2 - icon - tokens.num("welcomeCard", "number", "gapU") * s, ny - px * 0.36 - icon / 2, icon);
				number(k, text, nx, ny, px, tint);
			}
			bit(k, key, t, x(slot("bit", "cx")), y(slot("bit", "feetY")), slot("bit", "h") * s, hx, hy);
			card(k, t, tint, tokens.str("welcomeCard", "title"), Color.WHITE, 0, tokens.str("welcomeCard", "subtitle"), true);
			k.dispose();
		}
		if (rain != null)
		{
			rain.draw(g, vw, vh, t - rainAt, hx, hy, s, 1 - Ease.window(t, duration - 250, 250));
		}
	}

	private Color[] rainbow()
	{
		Color[] colors = new Color[12];
		for (int i = 0; i < colors.length; i++)
		{
			colors[i] = RewardsArt.hsl(i * 30, .95, .62);
		}
		return colors;
	}

	private void orbit(Graphics2D g, double t, int n, double period, double cx, double cy, double r, double tilt, double size, boolean front)
	{
		for (int i = 0; i < n; i++)
		{
			double a = 2 * Math.PI * ((reduced ? 0 : t) / period + i / (double) n);
			if ((Math.sin(a) >= 0) != front)
			{
				continue;
			}
			double px = cx + Math.cos(a) * r;
			double py = cy + Math.sin(a) * r * tilt;
			art.prism(g, px - size / 2, py - size / 2, size, RewardsArt.hsl(i * 60, .9, .62), RewardsArt.hsl(i * 60 + 50, .85, .55));
		}
	}

	static final class PrismRain
	{
		private final RewardsTokens tokens;
		private final RewardsArt art;
		private final long amount;
		private final long before;
		private final String subtitle;
		private final int n;
		private final double[] angle;
		private final double[] speed;
		private final double[] spin;
		private final double[] sizeJitter;
		private final double[] flightStart;
		private final Map<String, Ease> curves = new HashMap<>();
		private double lastLanding = -1;

		PrismRain(RewardsTokens tokens, RewardsArt art, long seed, long amount, long before, String subtitle)
		{
			this.tokens = tokens;
			this.art = art;
			this.amount = amount;
			this.before = Math.max(0, before);
			this.subtitle = subtitle;
			n = shards(amount);
			SplittableRandom r = new SplittableRandom(seed);
			double[] burstSpeed = tokens.nums("prismRain", "phases", "burstSpeedUps");
			double[] spinRange = tokens.nums("prismRain", "phases", "spinDegPerS");
			double[] burstMs = tokens.nums("prismRain", "phases", "burstMs");
			angle = new double[n];
			speed = new double[n];
			spin = new double[n];
			sizeJitter = new double[n];
			flightStart = new double[n];
			for (int i = 0; i < n; i++)
			{
				angle[i] = 2 * Math.PI * (i + r.nextDouble()) / n;
				speed[i] = burstSpeed[0] + r.nextDouble() * (burstSpeed[1] - burstSpeed[0]);
				spin[i] = spinRange[0] + r.nextDouble() * (spinRange[1] - spinRange[0]);
				sizeJitter[i] = r.nextDouble() * 4 - 2;
				flightStart[i] = burstMs[1] + i * (700.0 / n);
			}
		}

		static int shards(long amount)
		{
			return (int) Math.max(30, Math.min(60, Math.round(amount / 2.0)));
		}

		static double length(RewardsTokens tokens, long amount)
		{
			int n = shards(amount);
			return tokens.nums("prismRain", "phases", "burstMs")[1] + (n - 1) * (700.0 / n) + tokens.num("prismRain", "phases", "flightMs") + tokens.num("prismRain", "delta", "durMs");
		}

		static long landed(long amount, int n, int i)
		{
			return (long) Math.floor((i + 1) * amount / (double) n) - (long) Math.floor(i * amount / (double) n);
		}

		long counter(double t)
		{
			double flight = tokens.num("prismRain", "phases", "flightMs");
			long total = before;
			for (int i = 0; i < n; i++)
			{
				if (t >= flightStart[i] + flight)
				{
					total += landed(amount, n, i);
				}
			}
			return total;
		}

		double[] pill(int w, int h, double s, Graphics2D g, String text)
		{
			double ps = Math.max(0.85, Math.min(1.4, s));
			double ph = tokens.num("prismRain", "pill", "h") * ps;
			double icon = tokens.num("prismRain", "pill", "icon") * ps;
			double pad = tokens.num("prismRain", "pill", "padX") * ps;
			Font f = new Font(Font.SANS_SERIF, Font.BOLD, (int) Math.round(tokens.num("prismRain", "pill", "font") * ps));
			double tw = g.getFontMetrics(f).stringWidth(text);
			double pw = pad * 2 + icon + 6 * ps + tw;
			double top = Math.max(10, 0.04 * h);
			return new double[]{w / 2.0 - pw / 2, top, pw, ph, icon, pad, ps};
		}

		private double[] at(double t, int i, double sx, double sy, double s, double tx, double ty)
		{
			double k = 3.0;
			double burstT = Math.min(t, flightStart[i]) / 1000.0;
			double travel = speed[i] * s * (1 - Math.exp(-k * burstT)) / k;
			double bx = sx + Math.cos(angle[i]) * travel;
			double by = sy + Math.sin(angle[i]) * travel;
			if (t < flightStart[i])
			{
				return new double[]{bx, by, 0};
			}
			double flight = tokens.num("prismRain", "phases", "flightMs");
			double p = Timeline.ease(tokens, curves, tokens.str("prismRain", "phases", "flightEase"), (t - flightStart[i]) / flight);
			double dx = tx - bx;
			double dy = ty - by;
			double dist = Math.hypot(dx, dy);
			double side = i % 2 == 1 ? 1 : -1;
			double cx = (bx + tx) / 2 + (-dy / Math.max(1, dist)) * 0.28 * dist * side;
			double cy = (by + ty) / 2 + (dx / Math.max(1, dist)) * 0.28 * dist * side;
			double q = 1 - p;
			return new double[]{q * q * bx + 2 * q * p * cx + p * p * tx, q * q * by + 2 * q * p * cy + p * p * ty, p};
		}

		void draw(Graphics2D g, int w, int h, double t, double sx, double sy, double s, double alpha)
		{
			if (t < 0 || alpha <= 0)
			{
				return;
			}
			Graphics2D k = (Graphics2D) g.create();
			RewardsArt.smooth(k);
			fade(k, alpha);
			long shown = counter(t);
			String text = String.valueOf(shown);
			double[] pill = pill(w, h, s, k, text);
			double tx = pill[0] + pill[5] + pill[4] / 2;
			double ty = pill[1] + pill[3] / 2;
			double flight = tokens.num("prismRain", "phases", "flightMs");
			double px = Math.max(9, Math.min(14, 6 * s));
			int landed = 0;
			double[] trail = tokens.nums("prismRain", "phases", "trail", "alpha");
			for (int i = 0; i < n; i++)
			{
				if (t >= flightStart[i] + flight)
				{
					landed++;
					lastLanding = Math.max(lastLanding, flightStart[i] + flight);
					continue;
				}
				double size = Math.max(7, px + sizeJitter[i]);
				Color a = RewardsArt.hsl((i * 47) % 360, .92, .64);
				Color b = RewardsArt.hsl((i * 47 + 50) % 360, .85, .55);
				if (t >= flightStart[i])
				{
					double[] ahead = at(t, i, sx, sy, s, tx, ty);
					for (int j = 1; j <= trail.length; j++)
					{
						double[] back = at(Math.max(flightStart[i], t - j * 45), i, sx, sy, s, tx, ty);
						k.setColor(RewardsArt.alpha(a, trail[j - 1]));
						k.setStroke(new BasicStroke((float) Math.max(1, size * (0.42 - 0.07 * j)), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
						k.draw(new Line2D.Double(ahead[0], ahead[1], back[0], back[1]));
						ahead = back;
					}
				}
				double[] pos = at(t, i, sx, sy, s, tx, ty);
				double shrink = 1 - 0.35 * pos[2];
				Graphics2D p = (Graphics2D) k.create();
				p.translate(pos[0], pos[1]);
				p.rotate(Math.toRadians(spin[i] * Math.min(t, flightStart[i]) / 1000));
				art.prism(p, -size * shrink / 2, -size * shrink / 2, size * shrink, a, b);
				p.dispose();
			}
			double pop = 1;
			double flash = 0;
			if (lastLanding >= 0)
			{
				double since = t - lastLanding;
				double popMs = tokens.num("prismRain", "landing", "popMs");
				if (since < popMs)
				{
					pop = 1 + (tokens.num("prismRain", "landing", "popScale") - 1) * Math.sin(Math.PI * since / popMs);
				}
				flash = since < 80 ? 0.8 : 0;
			}
			Graphics2D c = (Graphics2D) k.create();
			c.translate(pill[0] + pill[2] / 2, pill[1] + pill[3] / 2);
			c.scale(pop, pop);
			c.translate(-pill[2] / 2, -pill[3] / 2);
			RoundRectangle2D shape = new RoundRectangle2D.Double(0, 0, pill[2], pill[3], pill[3], pill[3]);
			c.setColor(tokens.paint(tokens.at("prismRain", "pill", "fill")));
			c.fill(shape);
			c.setColor(flash > 0 ? RewardsArt.mix(art.prismA, Color.WHITE, flash) : art.prismA);
			c.setStroke(new BasicStroke((float) (1.5 * pill[6])));
			c.draw(shape);
			art.prism(c, pill[5], pill[3] / 2 - pill[4] / 2, pill[4]);
			Font f = new Font(Font.SANS_SERIF, Font.BOLD, (int) Math.round(tokens.num("prismRain", "pill", "font") * pill[6]));
			CelebrationScene.textLeft(c, text, f, Color.WHITE, pill[5] + pill[4] + 6 * pill[6], pill[3] / 2 + f.getSize2D() * 0.36, 400);
			c.dispose();
			Font sf = new Font(Font.SANS_SERIF, Font.PLAIN, (int) Math.round(tokens.num("prismRain", "subtitle", "font") * pill[6]));
			CelebrationScene.text(k, subtitle, sf, SUBTITLE, w / 2.0, pill[1] + pill[3] + 10 + sf.getSize2D(), w * 0.6);
			if (landed == n && lastLanding >= 0)
			{
				double dur = tokens.num("prismRain", "delta", "durMs");
				double since = t - lastLanding;
				if (since < dur)
				{
					double[] rise = tokens.nums("prismRain", "delta", "rise");
					double p = since / dur;
					Font df = new Font(Font.SANS_SERIF, Font.BOLD, (int) Math.round(tokens.num("prismRain", "delta", "font") * pill[6]));
					Graphics2D d = (Graphics2D) k.create();
					fade(d, 1 - p);
					CelebrationScene.textLeft(d, "+" + amount, df, art.prismA, pill[0] + pill[2] + 6, pill[1] + pill[3] / 2 + df.getSize2D() * 0.36 + (rise[0] + (rise[1] - rise[0]) * p) * pill[6], 200);
					d.dispose();
				}
			}
			k.dispose();
		}
	}
}
