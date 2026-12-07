package net.runelite.client.plugins.microbot.rewards;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.Paint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.TexturePaint;
import java.awt.font.FontRenderContext;
import java.awt.font.TextLayout;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import net.runelite.client.ui.ClientTheme;
import net.runelite.client.ui.ColorScheme;

final class CasinoDraw
{
	static final Color RED = new Color(0xFF2424);
	static final Color DEEP = new Color(0x8B1010);
	static final Color GOLD = new Color(0xE8B71A);
	static final Color RED_TEXT = new Color(0xFF6B61);
	static final Color TEXT = new Color(0xE2DBCF);
	static final Color FADED = new Color(0xCDC3AF);
	static final Color MUTED = new Color(0x8F877A);
	static final Color BG = new Color(0x141312);
	static final Color BG_DARK = new Color(0x262422);
	static final Color BG_DARKEST = new Color(0x191817);
	static final Color INK = new Color(0x1A0905);
	static final Color SPARK_GOLD = new Color(0xFFD36A);
	static final Color AT_RISK = new Color(0xFFB020);
	static final Color SUCCESS = new Color(0x4CD964);
	static final Color ICE = new Color(0x8FD3FF);
	// The side-panel surfaces (Rewards tab, Microbot Cloud section) follow the client theme; stock keeps its exact old colours.
	// The casino colours above and the celebration scenes stay fixed: they are the rewards look, not panel chrome.
	static final Color PANEL_BG = ClientTheme.classicOr(new Color(0x282828), ColorScheme.DARK_GRAY_COLOR);
	static final Color CARD = ClientTheme.classicOr(new Color(0x1E1E1E), ColorScheme.DARKER_GRAY_COLOR);
	static final Color CARD_EDGE = ClientTheme.classicOr(new Color(0x363636), ColorScheme.MEDIUM_GRAY_COLOR);
	static final Color J_TEXT = ClientTheme.classicOr(new Color(0xE6E6E6), ColorScheme.TEXT_COLOR);
	static final Color J_MUTED = ClientTheme.classicOr(new Color(0xADADAD), ColorScheme.LIGHT_GRAY_COLOR);
	static final Color WHITE = Color.WHITE;
	static final double TAU = Math.PI * 2;
	static final float[] GOLD_STOPS = {0f, .2f, .46f, .56f, .8f, 1f};
	static final Color[] GOLD_V = {new Color(0xFFF2B8), new Color(0xFFD658), new Color(0xF2A524), new Color(0xC46A0E), new Color(0xEEA232), new Color(0xFFD77A)};
	static final Color GOLD_TEXT_DROP = new Color(0x3A1604);
	private static final FontRenderContext FRC = new FontRenderContext(null, true, true);

	private CasinoDraw()
	{
	}

	static CasinoAtlas atlas()
	{
		return CasinoAtlas.get();
	}

	static Color alpha(Color c, double a)
	{
		return new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) Math.round(Math.max(0, Math.min(1, a)) * c.getAlpha()));
	}

	static Color mix(Color a, Color b, double t)
	{
		t = clamp(t, 0, 1);
		return new Color((int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * t), (int) Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
			(int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t));
	}

	static double clamp(double v, double a, double b)
	{
		return v < a ? a : v > b ? b : v;
	}

	static void quality(Graphics2D g)
	{
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
	}

	static Composite fade(Graphics2D g, double a)
	{
		Composite was = g.getComposite();
		if (a < 1)
		{
			g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) clamp(a * CasinoAtlas.alphaOf(was), 0, 1)));
		}
		return was;
	}

	static long[] rngState(long seed)
	{
		return new long[]{seed};
	}

	static double rnd(long[] st)
	{
		int seed = (int) st[0];
		seed = seed + 0x6D2B79F5;
		st[0] = seed;
		int t = (seed ^ (seed >>> 15)) * (1 | seed);
		t = (t + ((t ^ (t >>> 7)) * (61 | t))) ^ t;
		return ((t ^ (t >>> 14)) & 0xFFFFFFFFL) / 4294967296.0;
	}

	static final class Text
	{
		double size = 12;
		int weight = 600;
		boolean serif;
		Paint fill = TEXT;
		int align;
		double ls;
		double alpha = 1;
		boolean shadow;
		boolean gold;

		static Text of(double size, int weight, Paint fill)
		{
			Text t = new Text();
			t.size = size;
			t.weight = weight;
			t.fill = fill;
			return t;
		}

		static Text serif(double size, Paint fill)
		{
			Text t = of(size, 700, fill);
			t.serif = true;
			return t;
		}

		Text left()
		{
			align = -1;
			return this;
		}

		Text right()
		{
			align = 1;
			return this;
		}

		Text ls(double v)
		{
			ls = v;
			return this;
		}

		Text shadow()
		{
			shadow = true;
			return this;
		}

		Text alpha(double a)
		{
			alpha = a;
			return this;
		}

		Font font()
		{
			return CasinoFonts.font(serif, weight, size, ls);
		}

		Text sized(double v)
		{
			Text t = new Text();
			t.size = v;
			t.weight = weight;
			t.serif = serif;
			t.fill = fill;
			t.align = align;
			t.ls = ls * v / Math.max(.01, size);
			t.alpha = alpha;
			t.shadow = shadow;
			t.gold = gold;
			return t;
		}
	}

	static double shrunk(Graphics2D g, String s, double x, double y, double maxW, Text t, double minSize)
	{
		if (s == null || s.isEmpty())
		{
			return 0;
		}
		Text use = t;
		while (use.size > minSize && measure(s, use) > maxW)
		{
			use = use.sized(Math.max(minSize, use.size - .5));
		}
		return text(g, fit(s, maxW, use), x, y, use);
	}

	static double measure(String s, Text t)
	{
		if (s == null || s.isEmpty())
		{
			return 0;
		}
		return t.font().getStringBounds(s, FRC).getWidth();
	}

	static String fit(String s, double maxW, Text t)
	{
		if (s == null)
		{
			return "";
		}
		if (measure(s, t) <= maxW)
		{
			return s;
		}
		String cut = s;
		while (cut.length() > 1 && measure(cut + "…", t) > maxW)
		{
			cut = cut.substring(0, cut.length() - 1).trim();
		}
		return cut + "…";
	}

	static List<String> wrap(String s, double maxW, Text t, int maxLines)
	{
		List<String> out = new ArrayList<>();
		if (s == null || s.isEmpty())
		{
			return out;
		}
		String[] words = s.split(" ");
		StringBuilder line = new StringBuilder();
		int i = 0;
		for (; i < words.length; i++)
		{
			String next = line.length() == 0 ? words[i] : line + " " + words[i];
			if (measure(next, t) > maxW && line.length() > 0)
			{
				if (out.size() == maxLines - 1)
				{
					break;
				}
				out.add(line.toString());
				line = new StringBuilder(words[i]);
			}
			else
			{
				line = new StringBuilder(next);
			}
		}
		StringBuilder last = new StringBuilder(line);
		for (; i < words.length; i++)
		{
			last.append(' ').append(words[i]);
		}
		out.add(fit(last.toString(), maxW, t));
		return out;
	}

	static double baseline(Font font, double middle)
	{
		java.awt.font.LineMetrics m = font.getLineMetrics("Hg", FRC);
		return middle + (m.getAscent() - m.getDescent()) / 2.0;
	}

	static volatile double smallestText = Double.MAX_VALUE;
	static volatile String smallestRun;

	static void resetSmallestText()
	{
		smallestText = Double.MAX_VALUE;
		smallestRun = null;
	}

	static double text(Graphics2D g, String s, double x, double y, Text t)
	{
		if (s == null || s.isEmpty() || t.alpha <= 0)
		{
			return 0;
		}
		if (t.alpha > .05 && !s.trim().isEmpty())
		{
			AffineTransform m = g.getTransform();
			double shown = t.size * Math.hypot(m.getScaleX(), m.getShearY());
			if (shown < smallestText)
			{
				smallestText = shown;
				smallestRun = s;
			}
		}
		Font font = t.font();
		double w = font.getStringBounds(s, FRC).getWidth();
		double left = t.align < 0 ? x : t.align > 0 ? x - w : x - w / 2;
		double base = baseline(font, y);
		Composite was = fade(g, t.alpha);
		Font old = g.getFont();
		g.setFont(font);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
		if (t.gold)
		{
			goldOutline(g, s, font, left, base, y, t.size);
		}
		else
		{
			if (t.shadow)
			{
				g.setColor(new Color(0, 0, 0, 150));
				g.drawString(s, (float) left, (float) (base + 2));
				g.setColor(new Color(0, 0, 0, 90));
				g.drawString(s, (float) (left + 1), (float) (base + 1));
			}
			g.setPaint(t.fill);
			g.drawString(s, (float) left, (float) base);
		}
		g.setFont(old);
		g.setComposite(was);
		return w;
	}

	static Paint goldV(double y0, double y1)
	{
		if (y1 <= y0)
		{
			y1 = y0 + 1;
		}
		return new LinearGradientPaint(0f, (float) y0, 0f, (float) y1, GOLD_STOPS, GOLD_V);
	}

	static Paint goldFlat(double y0, double y1)
	{
		if (y1 <= y0)
		{
			y1 = y0 + 1;
		}
		return new LinearGradientPaint(0f, (float) y0, 0f, (float) y1, new float[]{0f, .5f, 1f}, new Color[]{new Color(0xFFE58A), GOLD, new Color(0xB07A0C)});
	}

	private static void goldOutline(Graphics2D g, String s, Font font, double left, double base, double middle, double size)
	{
		TextLayout layout = new TextLayout(s, font, g.getFontRenderContext());
		Shape glyphs = layout.getOutline(AffineTransform.getTranslateInstance(left, base));
		AffineTransform at = g.getTransform();
		g.translate(0, size * .06);
		g.setColor(GOLD_TEXT_DROP);
		g.fill(glyphs);
		g.setTransform(at);
		g.setStroke(new BasicStroke((float) (size * .16), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(INK);
		g.draw(glyphs);
		g.setPaint(goldV(middle - size * .62, middle + size * .42));
		g.fill(glyphs);
	}

	static double goldText(Graphics2D g, String s, double x, double y, double size, boolean serif, int align)
	{
		Text t = serif ? Text.serif(size, GOLD) : Text.of(size, 900, GOLD);
		t.gold = true;
		t.align = align;
		return text(g, s, x, y, t);
	}

	static double goldTextWidth(String s, double size, boolean serif)
	{
		return measure(s, serif ? Text.serif(size, GOLD) : Text.of(size, 900, GOLD));
	}

	static RoundRectangle2D rr(double x, double y, double w, double h, double r)
	{
		return new RoundRectangle2D.Double(x, y, w, h, r * 2, r * 2);
	}

	static void shadow(Graphics2D g, double x, double y, double w, double h, double r, double blur, double dy, double a)
	{
		int layers = 4;
		for (int i = layers; i >= 1; i--)
		{
			double grow = blur * i / layers * .5;
			g.setColor(new Color(0, 0, 0, (int) Math.round(255 * a / (layers + 1))));
			g.fill(rr(x - grow, y - grow + dy, w + 2 * grow, h + 2 * grow, r + grow));
		}
	}

	static Paint cardPattern()
	{
		BufferedImage img = atlas().brand("card-background.jpg");
		return new TexturePaint(img, new Rectangle2D.Double(0, 0, img.getWidth(), img.getHeight()));
	}

	static void tile(Graphics2D g, double x, double y, double w, double h, double r, Color lift, Color tint)
	{
		Shape clip = g.getClip();
		Shape shape = rr(x, y, w, h, r);
		g.clip(shape);
		g.setColor(BG_DARK);
		g.fill(shape);
		g.setPaint(cardPattern());
		g.fill(shape);
		g.setColor(lift == null ? new Color(255, 244, 228, 15) : lift);
		g.fill(shape);
		if (tint != null)
		{
			g.setColor(tint);
			g.fill(shape);
		}
		g.setClip(clip);
	}

	static void card(Graphics2D g, double x, double y, double w, double h, double r, Color edge, double blur, Color tint)
	{
		if (blur > 0)
		{
			shadow(g, x, y, w, h, r, blur, 6, .55);
		}
		g.setColor(BG_DARKEST);
		g.fill(rr(x, y, w, h, r));
		tile(g, x + 3, y + 3, w - 6, h - 6, Math.max(0, r - 3), null, tint);
		if (edge != null)
		{
			g.setStroke(new BasicStroke(1f));
			g.setColor(edge);
			g.draw(rr(x + .5, y + .5, w - 1, h - 1, r));
		}
	}

	static void panelBox(Graphics2D g, double x, double y, double w, double h)
	{
		g.setColor(CARD);
		g.fill(rr(x, y, w, h, 4));
		g.setStroke(new BasicStroke(1f));
		g.setColor(CARD_EDGE);
		g.draw(rr(x + .5, y + .5, w - 1, h - 1, 4));
	}

	static void machine(Graphics2D g, double x, double y, double w, double h, double blur, boolean small)
	{
		if (blur > 0)
		{
			shadow(g, x + 4, y + 4, w - 8, h - 8, 12, blur, 8, .6);
		}
		g.setColor(new Color(0x0C0A09));
		g.fill(rr(x + 4, y + 4, w - 8, h - 8, 12));
		tile(g, x + 6, y + 6, w - 12, h - 12, 8, new Color(0, 0, 0, 64), null);
		atlas().nine(g, small ? "frame.iron.s" : "frame.iron", x, y, w, h, 1);
	}

	static void crimsonBtn(Graphics2D g, double x, double y, double w, double h, String label, double size, String icon, double iconS, String count, double alpha)
	{
		Composite was = fade(g, alpha);
		g.setColor(alpha(RED, .18));
		g.fill(rr(x - 2, y - 1, w + 4, h + 3, 6));
		g.setColor(new Color(0x2A0606));
		g.fill(rr(x, y, w, h, 4));
		Shape clip = g.getClip();
		g.clip(rr(x, y, w, h, 4));
		BufferedImage im = atlas().brand("button-background.jpg");
		double k = Math.max(w / im.getWidth(), h / im.getHeight());
		AffineTransform at = g.getTransform();
		g.translate(x + (w - im.getWidth() * k) / 2, y + h - im.getHeight() * k);
		g.scale(k, k);
		g.drawImage(im, 0, 0, null);
		g.setTransform(at);
		g.setPaint(new LinearGradientPaint(0f, (float) y, 0f, (float) (y + h), new float[]{0f, .5f, 1f},
			new Color[]{new Color(255, 36, 36, 46), new Color(255, 36, 36, 0), new Color(255, 36, 36, 56)}));
		g.fill(new Rectangle2D.Double(x, y, w, h));
		g.setClip(clip);
		g.setStroke(new BasicStroke(1f));
		g.setColor(RED);
		g.draw(rr(x + .5, y + .5, w - 1, h - 1, 4));
		double fs = size > 0 ? size : h * .36;
		Text t = Text.of(fs, 700, WHITE).ls(fs * .08);
		double tw = measure(label, t);
		double tx = x + w / 2;
		if (icon != null)
		{
			tx += h * .3;
			atlas().draw(g, icon, tx - tw / 2 - h * .42, y + h / 2, iconS > 0 ? iconS : h / 40);
		}
		text(g, label, tx, y + h / 2 + .5, t);
		if (count != null)
		{
			double bx = x + w - h / 2 - 2;
			double cr = h * .26;
			Shape dot = new Ellipse2D.Double(bx - cr, y + h / 2 - cr, cr * 2, cr * 2);
			g.setPaint(goldFlat(y + h * .25, y + h * .75));
			g.fill(dot);
			g.setColor(INK);
			g.draw(dot);
			text(g, count, bx, y + h / 2 + .5, Text.of(h * .3, 900, new Color(0x2A0606)));
		}
		g.setComposite(was);
	}

	static void ghostBtn(Graphics2D g, double x, double y, double w, double h, String label, double size, String icon, Color col, Color edge, Color fill)
	{
		g.setColor(fill == null ? new Color(255, 255, 255, 10) : fill);
		g.fill(rr(x + .5, y + .5, w - 1, h - 1, 4));
		g.setStroke(new BasicStroke(1f));
		g.setColor(edge == null ? new Color(232, 183, 26, 140) : edge);
		g.draw(rr(x + .5, y + .5, w - 1, h - 1, 4));
		double fs = size > 0 ? size : h * .38;
		Text t = Text.of(fs, 700, col == null ? new Color(0xFFE9A3) : col);
		if (icon != null)
		{
			double tw = measure(label, t);
			atlas().draw(g, icon, x + w / 2 - tw / 2 - fs * .9 + fs * .5, y + h / 2, fs / 20 * 1.6);
			text(g, label, x + w / 2 + fs * .5, y + h / 2 + .5, t);
		}
		else
		{
			text(g, label, x + w / 2, y + h / 2 + .5, t);
		}
	}

	static void flatBtn(Graphics2D g, double x, double y, double w, double h, String label, double size, boolean hover, boolean enabled)
	{
		g.setPaint(new LinearGradientPaint(0f, (float) y, 0f, (float) (y + h), new float[]{0f, 1f},
			hover ? new Color[]{new Color(0x484848), new Color(0x383838)} : new Color[]{new Color(0x3C3C3C), new Color(0x2E2E2E)}));
		g.fill(rr(x, y, w, h, 3));
		g.setStroke(new BasicStroke(1f));
		g.setColor(new Color(0x4C4C4C));
		g.draw(rr(x + .5, y + .5, w - 1, h - 1, 3));
		Text t = Text.of(size, 600, enabled ? J_TEXT : new Color(0x9F9F9F));
		text(g, fit(label, w - 12, t), x + w / 2, y + h / 2 + .5, t);
	}

	static double numWidth(String str, double size)
	{
		double w = 0;
		for (int i = 0; i < str.length(); i++)
		{
			char ch = str.charAt(i);
			if (ch == ' ')
			{
				w += size * .3;
				continue;
			}
			CasinoAtlas.Sprite m = atlas().meta("digit.gold." + ch);
			w += m == null ? size * .5 : m.adv * size / 40 - size * .02;
		}
		return w;
	}

	static double num(Graphics2D g, String str, double x, double y, double size, boolean white, int align, double alpha)
	{
		double tw = numWidth(str, size);
		double px = align < 0 ? x : align > 0 ? x - tw : x - tw / 2;
		String set = white ? "digit.white." : "digit.gold.";
		for (int i = 0; i < str.length(); i++)
		{
			char ch = str.charAt(i);
			if (ch == ' ')
			{
				px += size * .3;
				continue;
			}
			CasinoAtlas.Sprite m = atlas().meta(set + ch);
			if (m == null)
			{
				continue;
			}
			double a = m.adv * size / 40 - size * .02;
			atlas().draw(g, set + ch, px + a / 2, y, size / 40, alpha);
			px += a;
		}
		return tw;
	}

	static void flaps(Graphics2D g, double x, double y, String str, double w, double alpha)
	{
		double h = w * 1.4;
		double gap = w * .2;
		int n = str.length();
		double tw = n * w + (n - 1) * gap;
		for (int i = 0; i < n; i++)
		{
			double cx = x - tw / 2 + w / 2 + i * (w + gap);
			atlas().draw(g, "flap.tile", cx, y, w / 34, alpha);
			num(g, String.valueOf(str.charAt(i)), cx, y + h * .02, h * .7, false, 0, alpha);
			g.setColor(new Color(0, 0, 0, (int) Math.round(140 * alpha)));
			g.fill(new Rectangle2D.Double(cx - w / 2, y - .75, w, 1.5));
		}
	}

	static double odoWidth(int digits, double cw)
	{
		return digits * cw + Math.floor((digits - 1) / 3.0) * cw * .35;
	}

	static void odo(Graphics2D g, double x, double y, long v, double cw, int digits)
	{
		String s = String.valueOf(Math.max(0, v));
		while (s.length() < digits)
		{
			s = "0" + s;
		}
		digits = s.length();
		double ch = cw * 1.42;
		double px = x - odoWidth(digits, cw) / 2;
		for (int i = 0; i < digits; i++)
		{
			atlas().draw(g, "odo.cell", px + cw / 2, y, cw / 24);
			num(g, String.valueOf(s.charAt(i)), px + cw / 2, y + ch * .02, ch * .62, false, 0, 1);
			px += cw;
			int k = digits - 1 - i;
			if (k > 0 && k % 3 == 0)
			{
				num(g, ",", px + cw * .17, y + ch * .2, ch * .5, false, 0, 1);
				px += cw * .35;
			}
		}
	}

	static void goalArc(Graphics2D g, double cx, double cy, double r, double w, double frac)
	{
		g.setStroke(new BasicStroke((float) w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(0x0E0C0B));
		g.draw(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
		int n = 48;
		double end = clamp(frac, 0, 1);
		Color[] stops = end >= 1 ? new Color[]{new Color(0xFFC23A), new Color(0xFF4A1A), new Color(0xFFC23A)}
			: new Color[]{new Color(0xA3121A), new Color(0xFF4A1A), new Color(0xFFC23A)};
		g.setStroke(new BasicStroke((float) (w * .8), BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
		for (int i = 0; i < n * end; i++)
		{
			double u0 = i / (double) n;
			double u1 = Math.min(end, (i + 1) / (double) n);
			double u = (u0 + u1) / 2 / (end == 0 ? 1 : end);
			g.setColor(u < .5 ? mix(stops[0], stops[1], u * 2) : mix(stops[1], stops[2], (u - .5) * 2));
			double a0 = 90 - 360 * u0;
			double ext = -(360 * (u1 - u0) + .6);
			g.draw(new Arc2D.Double(cx - r, cy - r, r * 2, r * 2, a0, ext, Arc2D.OPEN));
		}
	}

	static double bulbLevel(int i, double t, String mode, double speed)
	{
		if ("flash".equals(mode))
		{
			double p = .5 + .5 * Math.cos(TAU * (t * 1.3 + (i % 2) * .5));
			return .35 + .65 * p * p;
		}
		if ("all".equals(mode))
		{
			return 1;
		}
		if ("dim".equals(mode))
		{
			return .12;
		}
		double p = .5 + .5 * Math.cos(TAU * (i / 6.0 - t * speed));
		return .2 + .7 * Math.pow(p, 5);
	}

	static void bulbsRing(Graphics2D g, double cx, double cy, double r, int n, double t, double lit, String mode, double s)
	{
		for (int i = 0; i < n; i++)
		{
			double a = -Math.PI / 2 + TAU * i / n;
			double x = cx + Math.cos(a) * r;
			double y = cy + Math.sin(a) * r;
			atlas().draw(g, "bulb.off", x, y, s);
			if (i / (double) n < lit - 1e-6)
			{
				atlas().draw(g, "bulb.on", x, y, s, bulbLevel(i, t, mode, .6));
			}
		}
	}

	static void bulbsAround(Graphics2D g, double x, double y, double w, double h, double gap, double t, String mode, double s, double speed)
	{
		double per = 2 * (w + h);
		int n = Math.max(4, (int) Math.round(per / gap));
		double st = per / n;
		for (int i = 0; i < n; i++)
		{
			double d = i * st;
			double px;
			double py;
			if (d < w)
			{
				px = x + d;
				py = y;
			}
			else if (d < w + h)
			{
				px = x + w;
				py = y + d - w;
			}
			else if (d < 2 * w + h)
			{
				px = x + w - (d - w - h);
				py = y + h;
			}
			else
			{
				px = x;
				py = y + h - (d - 2 * w - h);
			}
			atlas().draw(g, "bulb.off", px, py, s);
			atlas().draw(g, "bulb.on", px, py, s, bulbLevel(i, t, mode, speed));
		}
	}

	static void goalRing(Graphics2D g, double cx, double cy, double r, double frac, double t, int bulbs, boolean litAll, String mode)
	{
		atlas().draw(g, "ring.bezel", cx, cy, r / 56);
		goalArc(g, cx, cy, r, r * .15, frac);
		bulbsRing(g, cx, cy, r * 1.165, bulbs, t, litAll ? 1 : frac, mode == null ? "chase" : mode, Math.max(.35, r / 110));
	}

	static void progressBar(Graphics2D g, double x, double y, double w, double h, double f, boolean tip)
	{
		g.setColor(new Color(0x0E0C0B));
		g.fill(rr(x, y, w, h, h / 2));
		g.setStroke(new BasicStroke(1f));
		g.setColor(new Color(255, 240, 220, 26));
		g.draw(rr(x, y, w, h, h / 2));
		if (f > 0)
		{
			double fw = Math.max(h, w * clamp(f, 0, 1));
			Shape fill = rr(x, y, fw, h, h / 2);
			g.setPaint(new LinearGradientPaint((float) x, 0f, (float) (x + w), 0f, new float[]{0f, .55f, 1f},
				new Color[]{new Color(0xA3121A), new Color(0xFF4A1A), new Color(0xFFC23A)}));
			g.fill(fill);
			Shape clip = g.getClip();
			g.clip(fill);
			g.setColor(new Color(255, 255, 255, 71));
			g.fill(new Rectangle2D.Double(x, y, fw, h * .4));
			g.setClip(clip);
			if (tip && f < 1)
			{
				glow(g, x + fw - h / 2, y + h / 2, h * 2.2, new Color(0xFFB32A), .5);
			}
		}
	}

	static void glow(Graphics2D g, double x, double y, double r, Color col, double a)
	{
		if (a <= 0 || r <= 0)
		{
			return;
		}
		g.setPaint(new RadialGradientPaint((float) x, (float) y, (float) r, new float[]{0f, 1f}, new Color[]{alpha(col, a), alpha(col, 0)}));
		g.fill(new Rectangle2D.Double(x - r, y - r, r * 2, r * 2));
	}

	static void backdrop(Graphics2D g, double x, double y, double w, double h, double a)
	{
		g.setColor(new Color(10, 8, 7, (int) Math.round(255 * clamp(a, 0, 1))));
		g.fill(new Rectangle2D.Double(x, y, w, h));
		double big = Math.max(w, h);
		g.setPaint(new RadialGradientPaint((float) (x + w * .5), (float) (y + h + 60), (float) (big * .55), new float[]{0f, 1f},
			new Color[]{new Color(255, 90, 26, (int) Math.round(255 * .16 * a)), new Color(255, 90, 26, 0)}));
		g.fill(new Rectangle2D.Double(x, y, w, h));
		float inner = (float) (Math.min(w, h) * .3 / (big * .7));
		g.setPaint(new RadialGradientPaint((float) (x + w / 2), (float) (y + h / 2), (float) (big * .7), new float[]{Math.min(.99f, inner), 1f},
			new Color[]{new Color(0, 0, 0, 0), new Color(0, 0, 0, (int) Math.round(255 * .5 * a))}));
		g.fill(new Rectangle2D.Double(x, y, w, h));
	}

	static void sunburst(Graphics2D g, double x, double y, double r, double rot, double a, int n, Color col)
	{
		if (a <= 0)
		{
			return;
		}
		double peak = RewardsTokens.get().num(.16, "casino", "fx", "sunburst", "peakAlpha");
		double k = a * peak / .42;
		Path2D rays = new Path2D.Double();
		for (int i = 0; i < n; i++)
		{
			double a0 = TAU * i / n + rot;
			double a1 = a0 + TAU / n * .45;
			rays.moveTo(x, y);
			rays.lineTo(x + Math.cos(a0) * r, y + Math.sin(a0) * r);
			int steps = 6;
			for (int s = 1; s <= steps; s++)
			{
				double an = a0 + (a1 - a0) * s / steps;
				rays.lineTo(x + Math.cos(an) * r, y + Math.sin(an) * r);
			}
			rays.closePath();
		}
		g.setPaint(new RadialGradientPaint((float) x, (float) y, (float) r, new float[]{0f, .55f, 1f},
			new Color[]{alpha(col, clamp(.42 * k, 0, 1)), alpha(col, clamp(.12 * k, 0, 1)), alpha(col, 0)}));
		g.fill(rays);
	}

	static void beams(Graphics2D g, double x, double y, double s, double a, double t, Color col)
	{
		if (a <= 0)
		{
			return;
		}
		for (int i = 0; i < 9; i++)
		{
			double ang = -Math.PI / 2 + (i - 4) * .2 + Math.sin(t * 1.3 + i) * .04;
			double len = s * (1.4 + .5 * Math.sin(t * 2 + i * 1.7));
			double wd = .07 + .03 * Math.sin(t * 3 + i);
			Path2D p = new Path2D.Double();
			p.moveTo(x, y);
			p.lineTo(x + Math.cos(ang - wd) * len, y + Math.sin(ang - wd) * len);
			p.lineTo(x + Math.cos(ang + wd) * len, y + Math.sin(ang + wd) * len);
			p.closePath();
			g.setPaint(new LinearGradientPaint((float) x, (float) y, (float) (x + Math.cos(ang) * len + .01), (float) (y + Math.sin(ang) * len), new float[]{0f, 1f},
				new Color[]{alpha(col, .5 * a), alpha(col, 0)}));
			g.fill(p);
		}
		glow(g, x, y, s * .7, col, .55 * a);
	}

	static final class Burst
	{
		double spread = .5;
		double life = 2.4;
		double vx = 900;
		double vy = 600;
		double grav = 1300;
		double size = 1;
		double coin = .45;
		double shard = .4;
	}

	static void particles(Graphics2D g, double t, double t0, double cx, double cy, int n, long seed, Burst o)
	{
		long[] r = rngState(seed);
		double cap = CasinoAtlas.MAX_UPSCALE * 2 / Math.max(1e-6, CasinoAtlas.deviceScale(g)) / 1.1;
		for (int i = 0; i < n; i++)
		{
			double a = rnd(r);
			double b = rnd(r);
			double d = rnd(r);
			double e = rnd(r);
			double f = rnd(r);
			double kind = rnd(r);
			double age = t - (t0 + a * o.spread);
			if (age < 0 || age > o.life)
			{
				continue;
			}
			double vx = (b - .5) * o.vx;
			double vy = -(320 + d * o.vy);
			double x = cx + vx * age;
			double y = cy + vy * age + .5 * o.grav * age * age;
			double al = clamp(o.life - age, 0, .3) / .3;
			double s = Math.min(cap, o.size * (.7 + e * .6));
			if (kind < o.coin)
			{
				atlas().draw(g, "coin." + (((int) Math.floor(f * 8 + age * 14)) % 8), x, y, s, al);
			}
			else if (kind < o.coin + o.shard)
			{
				atlas().draw(g, "shard." + (i % 6), x, y, s * 1.1, al, f * TAU + age * 3, 1, 1, false);
			}
			else
			{
				atlas().draw(g, "ember", x, y, s * 1.2, al, 0, 1, 1, true);
			}
		}
	}

	static void embers(Graphics2D g, double t, int n, long seed, double x, double y, double w, double h, double s)
	{
		long[] r = rngState(seed);
		for (int i = 0; i < n; i++)
		{
			double px = rnd(r);
			double sp = .25 + rnd(r) * .6;
			double off = rnd(r);
			double sz = .5 + rnd(r) * .8;
			double sw = rnd(r) * TAU;
			double u = (off + t * sp * .12) % 1;
			double life = Math.sin(u * Math.PI);
			atlas().draw(g, "ember", x + px * w + Math.sin(t * 1.3 + sw) * 14, y + h - u * h, sz * s, .8 * life, 0, 1, 1, true);
		}
	}

	static void ribbon(Graphics2D g, String key, double cx, double cy, double w, double k, double alpha)
	{
		CasinoAtlas.Sprite m = atlas().meta(key);
		if (m == null)
		{
			return;
		}
		atlas().draw(g, key, cx, cy, w / m.w() * k, alpha);
	}

	static void bit(Graphics2D g, String key, double cx, double feetY, double h, double alpha, double dy, double sx, double sy, double rot)
	{
		double s = h / 84;
		double feet = key.endsWith(".s") ? 15 : 43;
		AffineTransform at = g.getTransform();
		g.translate(cx, feetY + dy);
		g.rotate(rot);
		g.scale(sx, sy);
		atlas().draw(g, key, 0, -feet * s, s, alpha);
		g.setTransform(at);
	}

	static void amountPill(Graphics2D g, double cx, double cy, String s, double scale, String icon)
	{
		AffineTransform at = g.getTransform();
		g.translate(cx, cy);
		g.scale(scale, scale);
		double w = 210;
		double h = 40;
		Shape pill = rr(-w / 2, -h / 2, w, h, h / 2);
		g.setColor(new Color(20, 16, 14, 240));
		g.fill(pill);
		g.setStroke(new BasicStroke(3f));
		g.setColor(INK);
		g.draw(pill);
		g.setStroke(new BasicStroke(2f));
		g.setPaint(goldV(-h / 2, h / 2));
		g.draw(rr(-w / 2 + 2, -h / 2 + 2, w - 4, h - 4, h / 2 - 2));
		double fs = 22;
		double room = icon == null ? w - 28 : w - 70;
		while (fs > 12 && goldTextWidth(s, fs, false) > room)
		{
			fs -= 1;
		}
		String shown = fit(s, room, Text.of(fs, 900, GOLD));
		double tw = goldTextWidth(shown, fs, false);
		double left = icon == null ? -tw / 2 : -tw / 2 + 16;
		if (icon != null)
		{
			double ix = Math.max(-w / 2 + 26, left - 30);
			atlas().draw(g, "prism".equals(icon) ? "glow.cyan" : "glow.gold", ix, 0, .8, .4, 0, 1, 1, true);
			atlas().draw(g, icon, ix, 0, "prism".equals(icon) ? .9 : 1.1);
		}
		goldText(g, shown, left + tw / 2, 1, fs, false, 0);
		g.setTransform(at);
	}

	static void rankChip(Graphics2D g, double x, double y, double r, Color col)
	{
		g.setColor(new Color(0, 0, 0, 115));
		g.fill(new Ellipse2D.Double(x + .5 - r, y + 2 - r, r * 2, r * 2));
		g.setColor(col);
		g.fill(new Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
		g.setColor(new Color(0xF3E6CC));
		for (int i = 0; i < 6; i++)
		{
			AffineTransform at = g.getTransform();
			g.translate(x, y);
			g.rotate(i * TAU / 6);
			g.fill(new Rectangle2D.Double(-r * .13, -r, r * .26, r * .24));
			g.setTransform(at);
		}
		g.setColor(mix(col, Color.BLACK, .3));
		g.fill(new Ellipse2D.Double(x - r * .7, y - r * .7, r * 1.4, r * 1.4));
		g.setColor(new Color(0xF3E6CC));
		g.fill(new Ellipse2D.Double(x - r * .62, y - r * .62, r * 1.24, r * 1.24));
		g.setStroke(new BasicStroke((float) Math.max(1, r * .08)));
		g.setColor(INK);
		g.draw(new Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
	}

	static final Color[] RANK = {GOLD, new Color(0xC9D2DA), new Color(0xC0702C)};

	static void rankRow(Graphics2D g, double x, double y, double w, int rank, String name, long v, boolean you, double fs)
	{
		rankRow(g, x, y, w, rank, name, v, you, false, fs);
	}

	static void rankRow(Graphics2D g, double x, double y, double w, int rank, String name, long v, boolean you, boolean pacer, double fs)
	{
		double rh = fs * 1.9;
		if (you)
		{
			g.setColor(new Color(232, 183, 26, 31));
			g.fill(rr(x, y - rh / 2, w, rh, 3));
			g.setStroke(new BasicStroke(1f));
			g.setColor(alpha(GOLD, .85));
			g.draw(rr(x, y - rh / 2, w, rh, 3));
		}
		double cr = fs * .74;
		if (rank >= 1 && rank <= 3)
		{
			rankChip(g, x + cr + 5, y, cr, RANK[rank - 1]);
			text(g, String.valueOf(rank), x + cr + 5, y + .5, Text.of(Math.max(10, fs * .8), 900, INK));
		}
		else
		{
			text(g, String.valueOf(rank), x + cr + 5, y + .5, Text.of(Math.max(10, fs * .95), 700, FADED));
		}
		double nameX = x + cr * 2 + 12;
		double valueW = measure(String.valueOf(v), Text.of(fs, 700, TEXT));
		double right = x + w - valueW - 26;
		if (pacer)
		{
			atlas().drawGrey(g, "bit.classic.idle.s", nameX + 6, y + 1, .42, .6);
			nameX += 15;
			String chip = pacerChip();
			Text ct = Text.of(10, 800, MUTED);
			double cw = measure(chip, ct) + 8;
			right -= cw + 4;
			g.setColor(new Color(0x2E2B28));
			g.fill(rr(right + 2, y - 7, cw, 14, 3));
			g.setStroke(new BasicStroke(1f));
			g.setColor(new Color(0x55504A));
			g.draw(rr(right + 2, y - 7, cw, 14, 3));
			text(g, chip, right + 2 + cw / 2, y + .5, ct);
		}
		Text nt = Text.of(fs, you ? 900 : 600, you ? GOLD : pacer ? MUTED : TEXT).left();
		text(g, fit(name, right - nameX, nt), nameX, y + .5, nt);
		atlas().draw(g, "spark.s", x + w - valueW - 16, y, fs / 17);
		text(g, String.valueOf(v), x + w - 6, y + .5, Text.of(fs, 700, you ? SPARK_GOLD : TEXT).right());
	}

	static void friendRow(Graphics2D g, double x, double y, double w, Integer rank, String name, Integer sparks, String hidden, boolean you, double fs)
	{
		double rh = fs * 1.9;
		if (you)
		{
			g.setColor(new Color(232, 183, 26, 31));
			g.fill(rr(x, y - rh / 2, w, rh, 3));
			g.setStroke(new BasicStroke(1f));
			g.setColor(alpha(GOLD, .85));
			g.draw(rr(x, y - rh / 2, w, rh, 3));
		}
		double cr = fs * .74;
		if (rank != null && rank >= 1 && rank <= 3)
		{
			rankChip(g, x + cr + 5, y, cr, RANK[rank - 1]);
			text(g, String.valueOf(rank), x + cr + 5, y + .5, Text.of(Math.max(10, fs * .8), 900, INK));
		}
		else
		{
			text(g, rank == null ? "–" : String.valueOf(rank), x + cr + 5, y + .5, Text.of(Math.max(10, fs * .95), 700, FADED));
		}
		double nameX = x + cr * 2 + 12;
		String value = sparks == null ? hidden : String.valueOf(sparks);
		Text vt = sparks == null ? Text.of(Math.max(10, fs), 500, MUTED).right() : Text.of(fs, 700, you ? SPARK_GOLD : TEXT).right();
		double valueW = measure(value, vt);
		double right = x + w - valueW - (sparks == null ? 12 : 26);
		Text nt = Text.of(fs, you ? 900 : 600, you ? GOLD : TEXT).left();
		text(g, fit(name, right - nameX, nt), nameX, y + .5, nt);
		if (sparks != null)
		{
			atlas().draw(g, "spark.s", x + w - valueW - 16, y, fs / 17);
		}
		text(g, value, x + w - 6, y + .5, vt);
	}

	static String pacerChip()
	{
		String chip = RewardsTokens.get().str("casino", "copy", "strings", "pacerChip");
		return chip == null ? "PACER" : chip;
	}

	static void brushHeading(Graphics2D g, String s, double x, double y, double size, double ls, double brushW)
	{
		double bh = brushW * 63 / 247;
		atlas().draw(g, "brush", x - 4 + brushW / 2, y + size * .3 + bh / 2, brushW / 248, .9);
		text(g, s, x, y, Text.serif(size, WHITE).left().ls(ls).shadow());
	}
}
