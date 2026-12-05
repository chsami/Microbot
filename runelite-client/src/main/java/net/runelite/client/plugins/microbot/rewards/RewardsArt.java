package net.runelite.client.plugins.microbot.rewards;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.MultipleGradientPaint;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.QuadCurve2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.Locale;

public final class RewardsArt
{
	public enum Pose
	{
		IDLE, CHEER, WOW, WORRIED, SLEEPY, SAD
	}

	static final String[] FLAME_TIERS = {"out", "ember", "blaze", "inferno", "azure", "prismatic"};
	static final String[] CHEST_TIERS = {"wooden", "iron", "gold", "prismatic"};
	private static final BasicStroke ONE = new BasicStroke(1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
	private static final BasicStroke ONE_HALF = new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
	private static final BasicStroke TWO = new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
	private static final BasicStroke THREE = new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
	private static final BasicStroke GLYPH = new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
	private static final BasicStroke GLYPH_THIN = new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
	private static final BasicStroke FACET_EDGE = new BasicStroke(0.75f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

	final RewardsTokens tokens;
	final Path2D.Float flameOuter;
	final double[] flameAnchor;
	final double[] flickerHz;
	final double flickerScaleY;
	final double flickerSkewDeg;
	final Path2D.Float prismTop;
	final Path2D.Float prismLeft;
	final Path2D.Float prismRight;
	final Path2D.Float prismGlint;
	final Path2D.Float chestLid;
	final Path2D.Float shieldOutline;
	final Path2D.Float bolt;
	final double[] chestHinge;
	final double lidOpenDeg;
	final Path2D.Float openShell;
	final Path2D.Float openLining;
	final Path2D.Float openLip;
	final Path2D.Float openGap;
	final Path2D.Float[] openBands;
	final Path2D.Float[] openFacets;
	final String[] monthGlyphOrder;
	private final Path2D.Float[][] monthGlyphs;
	private final boolean[] monthFillUnder;
	final Color ink;
	final Color panel;
	final Color panelHi;
	final Color outline;
	final Color spark;
	final Color prismA;
	final Color prismB;
	final Color atRisk;
	final Color lost;
	final Color ice;
	final Color iceHi;

	RewardsArt(RewardsTokens tokens)
	{
		this.tokens = tokens;
		flameOuter = SvgPath.parse(tokens.art("flame", "outer"));
		flameAnchor = tokens.artNumbers("flame", "anchor");
		flickerHz = tokens.artNumbers("flame", "flicker", "hz");
		flickerScaleY = tokens.artNumber("flame", "flicker", "scaleY");
		flickerSkewDeg = tokens.artNumber("flame", "flicker", "skewXDeg");
		prismTop = SvgPath.parse(tokens.art("prism", "top"));
		prismLeft = SvgPath.parse(tokens.art("prism", "left"));
		prismRight = SvgPath.parse(tokens.art("prism", "right"));
		prismGlint = SvgPath.parse(tokens.art("prism", "glint"));
		chestLid = SvgPath.parse(tokens.art("chest", "lid"));
		shieldOutline = SvgPath.parse(tokens.art("shield", "outline"));
		bolt = SvgPath.parse("M34 18 L26 32 L32 32 L28 46 L40 28 L33 28 Z");
		chestHinge = tokens.artNumbers("chest", "lidHinge");
		lidOpenDeg = tokens.artNumber("chest", "lidOpenDeg");
		openShell = SvgPath.parse(tokens.art("chest", "lidOpen", "shell"));
		openLining = SvgPath.parse(tokens.art("chest", "lidOpen", "lining"));
		openLip = SvgPath.parse(tokens.art("chest", "lidOpen", "lip"));
		openGap = SvgPath.parse(tokens.art("chest", "lidOpen", "gap"));
		openBands = paths(tokens.artStrings("chest", "lidOpen", "bands"));
		openFacets = paths(tokens.artStrings("chest", "lidOpen", "facets"));
		monthGlyphOrder = tokens.artStrings("monthlyBadge", "glyphOrder");
		monthGlyphs = new Path2D.Float[monthGlyphOrder.length][];
		monthFillUnder = new boolean[monthGlyphOrder.length];
		for (int i = 0; i < monthGlyphOrder.length; i++)
		{
			String outline = tokens.art("monthlyBadge", "glyphs", monthGlyphOrder[i], "d");
			String inside = tokens.art("monthlyBadge", "glyphs", monthGlyphOrder[i], "fill");
			monthFillUnder[i] = outline != null && inside != null && outline.contains(inside);
			monthGlyphs[i] = new Path2D.Float[3];
			String[] parts = {"d", "thin", "fill"};
			for (int j = 0; j < parts.length; j++)
			{
				String d = tokens.art("monthlyBadge", "glyphs", monthGlyphOrder[i], parts[j]);
				monthGlyphs[i][j] = d == null ? null : SvgPath.parse(d);
			}
		}
		ink = tokens.color("ink");
		panel = tokens.color("panel");
		panelHi = tokens.color("panelHi");
		outline = tokens.color("outline");
		spark = tokens.color("spark");
		prismA = tokens.color("prismA");
		prismB = tokens.color("prismB");
		atRisk = tokens.color("atRisk");
		lost = tokens.color("lost");
		ice = tokens.color("ice");
		iceHi = tokens.color("iceHi");
	}

	private static Path2D.Float[] paths(String[] ds)
	{
		Path2D.Float[] made = new Path2D.Float[ds.length];
		for (int i = 0; i < ds.length; i++)
		{
			made[i] = SvgPath.parse(ds[i]);
		}
		return made;
	}

	public static RewardsArt get()
	{
		return Holder.ART;
	}

	private static final class Holder
	{
		static final RewardsArt ART = new RewardsArt(RewardsTokens.get());
	}

	static void smooth(Graphics2D g)
	{
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
	}

	public static String flameTier(int streak)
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
		if (streak < 365)
		{
			return "azure";
		}
		return "prismatic";
	}

	Color[] flameColors(String tier, double seconds)
	{
		Color[] fixed = tokens.flame(tier == null ? "ember" : tier);
		if (fixed != null)
		{
			return fixed;
		}
		double base = (seconds * 1000 % 6000) / 6000.0 * 360;
		return new Color[]{hsl(base, .9, .6), hsl(base + 40, .9, .6), hsl(base + 80, .9, .6)};
	}

	static Color hsl(double hueDeg, double s, double l)
	{
		double h = ((hueDeg % 360) + 360) % 360 / 360.0;
		double q = l < .5 ? l * (1 + s) : l + s - l * s;
		double p = 2 * l - q;
		return new Color((float) hue(p, q, h + 1 / 3.0), (float) hue(p, q, h), (float) hue(p, q, h - 1 / 3.0));
	}

	private static double hue(double p, double q, double t)
	{
		if (t < 0)
		{
			t += 1;
		}
		if (t > 1)
		{
			t -= 1;
		}
		if (t < 1 / 6.0)
		{
			return p + (q - p) * 6 * t;
		}
		if (t < 1 / 2.0)
		{
			return q;
		}
		if (t < 2 / 3.0)
		{
			return p + (q - p) * (2 / 3.0 - t) * 6;
		}
		return p;
	}

	static Color alpha(Color color, double alpha)
	{
		int a = (int) Math.round(Math.max(0, Math.min(1, alpha)) * color.getAlpha());
		return new Color(color.getRed(), color.getGreen(), color.getBlue(), a);
	}

	static Color mix(Color a, Color b, double t)
	{
		double u = Math.max(0, Math.min(1, t));
		return new Color((int) Math.round(a.getRed() + (b.getRed() - a.getRed()) * u), (int) Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * u),
			(int) Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * u), (int) Math.round(a.getAlpha() + (b.getAlpha() - a.getAlpha()) * u));
	}

	static Color lighten(Color color, double amount)
	{
		return mix(color, Color.WHITE, amount);
	}

	static Color grey(Color color)
	{
		int y = (int) Math.round(color.getRed() * .3 + color.getGreen() * .59 + color.getBlue() * .11);
		return new Color(y, y, y, color.getAlpha());
	}

	public void flame(Graphics2D g, String tier, double cx, double baseY, double height, double seconds, double flicker, double greyness)
	{
		Graphics2D f = (Graphics2D) g.create();
		smooth(f);
		double tierScale = "out".equals(tier) || tier == null ? 0.8 : tokens.artNumber("flame", "tierScale", tier);
		double s = height / 40.0 * tierScale;
		f.translate(cx - flameAnchor[0] * s, baseY - flameAnchor[1] * s);
		f.scale(s, s);
		Color[] colors = flameColors(tier, seconds);
		Color[] out = tokens.flame("out");
		Composite saved = Composite.of(f);
		f.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.35f));
		f.setColor(Color.BLACK);
		f.fill(AffineTransform.getTranslateInstance(0, 1.2).createTransformedShape(flameOuter));
		saved.restore(f);
		for (int layer = 0; layer < 3; layer++)
		{
			double layerScale = layer == 0 ? 1 : layer == 1 ? 0.72 : 0.45;
			int colorIndex = 2 - layer;
			double phase = 2 * Math.PI * flickerHz[layer] * seconds;
			double sy = layerScale * (1 + flickerScaleY * Math.sin(phase) * flicker);
			double skew = Math.tan(Math.toRadians(flickerSkewDeg * Math.sin(phase * 0.83 + layer) * flicker));
			AffineTransform t = new AffineTransform();
			t.translate(flameAnchor[0], flameAnchor[1]);
			t.shear(skew, 0);
			t.scale(layerScale, sy);
			t.translate(-flameAnchor[0], -flameAnchor[1]);
			Shape shape = t.createTransformedShape(flameOuter);
			Color color = mix(colors[colorIndex], out[colorIndex], greyness);
			Color top = lighten(color, 0.25);
			f.setPaint(new GradientPaint(6, 4, top, 26, 38, color));
			f.fill(shape);
			if (layer == 0)
			{
				f.setColor(alpha(ink, 0.55));
				f.setStroke(ONE);
				f.draw(shape);
			}
		}
		f.setPaint(new RadialGradientPaint(new Point2D.Double(16, 30), 10f, new float[]{0f, 1f},
			new Color[]{new Color(255, 255, 255, (int) Math.round(255 * 0.35 * (1 - greyness))), new Color(255, 255, 255, 0)}));
		f.fill(new Ellipse2D.Double(6, 20, 20, 20));
		f.dispose();
	}

	public void halo(Graphics2D g, double cx, double cy, double radius, Color color, double strength)
	{
		if (strength <= 0)
		{
			return;
		}
		Graphics2D h = (Graphics2D) g.create();
		h.setPaint(new RadialGradientPaint(new Point2D.Double(cx, cy), (float) radius, new float[]{0f, 0.45f, 1f},
			new Color[]{alpha(color, 0.55 * strength), alpha(color, 0.2 * strength), alpha(color, 0)}));
		h.fill(new Ellipse2D.Double(cx - radius, cy - radius, radius * 2, radius * 2));
		h.dispose();
	}

	public void prism(Graphics2D g, double x, double y, double size)
	{
		Graphics2D p = (Graphics2D) g.create();
		smooth(p);
		p.translate(x, y);
		p.scale(size / 24.0, size / 24.0);
		p.setColor(lighten(prismA, 0.3));
		p.fill(prismTop);
		p.setColor(prismA);
		p.fill(prismLeft);
		p.setColor(prismB);
		p.fill(prismRight);
		p.setColor(ink);
		p.setStroke(ONE);
		p.draw(prismTop);
		p.draw(prismLeft);
		p.draw(prismRight);
		p.setColor(Color.WHITE);
		p.setStroke(ONE_HALF);
		p.draw(prismGlint);
		p.dispose();
	}

	public void spark(Graphics2D g, double x, double y, double size)
	{
		Graphics2D p = (Graphics2D) g.create();
		smooth(p);
		p.translate(x, y);
		p.scale(size / 30.0, size / 30.0);
		p.translate(-33, -32);
		p.setPaint(new RadialGradientPaint(new Point2D.Double(33, 32), 16f, new float[]{0f, 1f}, new Color[]{alpha(spark, 0.45), alpha(spark, 0)}));
		p.fill(new Ellipse2D.Double(17, 16, 32, 32));
		p.setColor(spark);
		p.fill(bolt);
		p.setColor(ink);
		p.setStroke(ONE_HALF);
		p.draw(bolt);
		p.dispose();
	}

	public void freezeCube(Graphics2D g, double x, double y, double size, boolean filled)
	{
		Graphics2D p = (Graphics2D) g.create();
		smooth(p);
		RoundRectangle2D cube = new RoundRectangle2D.Double(x, y, size, size, size * 0.3, size * 0.3);
		if (filled)
		{
			p.setPaint(new GradientPaint((float) x, (float) y, iceHi, (float) (x + size), (float) (y + size), ice));
			p.fill(cube);
			p.setColor(new Color(255, 255, 255, 170));
			p.setStroke(new BasicStroke((float) Math.max(1, size / 10)));
			p.draw(new Line2D.Double(x + size * 0.25, y + size * 0.3, x + size * 0.45, y + size * 0.22));
		}
		else
		{
			p.setColor(alpha(ice, 0.18));
			p.fill(cube);
		}
		p.setColor(alpha(ink, 0.8));
		p.setStroke(ONE);
		p.draw(cube);
		p.dispose();
	}

	public void bit(Graphics2D g, Pose pose, double x, double y, double size, double seconds)
	{
		Graphics2D b = (Graphics2D) g.create();
		smooth(b);
		b.translate(x, y);
		b.scale(size / 48.0, size / 48.0);
		b.setColor(new Color(0, 0, 0, 77));
		b.fill(new Ellipse2D.Double(24 - 12, 45 - 2.5, 24, 5));
		double bounce = pose == Pose.CHEER ? -3 * Math.abs(Math.sin(Math.PI * 3 * seconds)) : 0;
		b.translate(0, bounce);
		b.setColor(new Color(0x7D8497));
		b.fill(new RoundRectangle2D.Double(15, 38, 7, 5, 4, 4));
		b.fill(new RoundRectangle2D.Double(26, 38, 7, 5, 4, 4));
		Color arm = new Color(0xAEB6C8);
		if (pose == Pose.CHEER)
		{
			b.setColor(arm);
			b.setStroke(THREE);
			b.draw(new Line2D.Double(8, 26, 3, 17));
			b.draw(new Line2D.Double(40, 26, 45, 17));
		}
		Graphics2D antenna = (Graphics2D) b.create();
		if (pose == Pose.SAD)
		{
			antenna.rotate(Math.toRadians(20), 24, 10);
		}
		Color tip = pose == Pose.WORRIED ? atRisk : pose == Pose.SLEEPY || pose == Pose.SAD ? lost : spark;
		double tipScale = pose == Pose.WOW ? 1.4 : 1;
		double glowAlpha = pose == Pose.SLEEPY || pose == Pose.SAD ? 0.15 : 0.5;
		antenna.setPaint(new RadialGradientPaint(new Point2D.Double(24, 3), (float) (6 * tipScale), new float[]{0f, 1f},
			new Color[]{alpha(tip, glowAlpha), alpha(tip, 0)}));
		antenna.fill(new Ellipse2D.Double(24 - 6 * tipScale, 3 - 6 * tipScale, 12 * tipScale, 12 * tipScale));
		antenna.setColor(new Color(0x9AA3B5));
		antenna.setStroke(TWO);
		antenna.draw(new Line2D.Double(24, 10, 24, 4));
		antenna.setColor(tip);
		double r = 2.5 * tipScale;
		antenna.fill(new Ellipse2D.Double(24 - r, 3 - r, 2 * r, 2 * r));
		antenna.dispose();
		RoundRectangle2D body = new RoundRectangle2D.Double(8, 10, 32, 30, 28, 28);
		b.setPaint(new GradientPaint(8, 10, new Color(0xE8ECF4), 40, 40, new Color(0xAEB6C8)));
		b.fill(body);
		b.setColor(outline);
		b.setStroke(ONE_HALF);
		b.draw(body);
		b.setColor(ink);
		b.fill(new RoundRectangle2D.Double(12, 16, 24, 14, 14, 14));
		eyes(b, pose, seconds);
		b.setColor(new Color(255, 143, 163, 153));
		b.fill(new Ellipse2D.Double(12, 30, 4, 4));
		b.fill(new Ellipse2D.Double(32, 30, 4, 4));
		if (pose == Pose.WOW)
		{
			b.setColor(ink);
			b.fill(new Ellipse2D.Double(22, 33, 4, 4));
		}
		if (pose == Pose.SAD)
		{
			b.setColor(ink);
			b.setStroke(ONE_HALF);
			b.draw(new QuadCurve2D.Double(21, 36, 24, 33, 27, 36));
		}
		if (pose == Pose.SLEEPY)
		{
			b.setFont(b.getFont().deriveFont(java.awt.Font.BOLD, 6f));
			for (int i = 0; i < 3; i++)
			{
				double rise = ((seconds * 0.6 + i / 3.0) % 1.0);
				b.setColor(alpha(prismA, 1 - rise));
				b.drawString("Z", (float) (36 + i * 2 + rise * 3), (float) (12 - rise * 10));
			}
		}
		b.dispose();
	}

	private void eyes(Graphics2D b, Pose pose, double seconds)
	{
		b.setColor(prismA);
		switch (pose)
		{
			case CHEER:
				b.setStroke(TWO);
				b.draw(new QuadCurve2D.Double(16, 24, 19, 20, 22, 24));
				b.draw(new QuadCurve2D.Double(26, 24, 29, 20, 32, 24));
				return;
			case WOW:
				b.fill(new Ellipse2D.Double(15, 19, 8, 8));
				b.fill(new Ellipse2D.Double(25, 19, 8, 8));
				return;
			case WORRIED:
				b.fill(new Ellipse2D.Double(16, 20.5, 6, 5));
				b.fill(new Ellipse2D.Double(26, 20.5, 6, 5));
				b.setStroke(ONE_HALF);
				b.draw(new Line2D.Double(16, 18, 21, 20));
				b.draw(new Line2D.Double(32, 18, 27, 20));
				return;
			case SLEEPY:
				b.setStroke(TWO);
				b.draw(new Line2D.Double(16, 24, 22, 24));
				b.draw(new Line2D.Double(26, 24, 32, 24));
				return;
			case SAD:
				b.fill(new Ellipse2D.Double(16, 21, 6, 6));
				b.fill(new Ellipse2D.Double(26, 21, 6, 6));
				return;
			default:
				double cycle = (seconds * 1000) % 4000;
				double ry = cycle > 3850 ? 0.6 : 3.5;
				b.fill(new Ellipse2D.Double(16, 23 - ry, 6, 2 * ry));
				b.fill(new Ellipse2D.Double(26, 23 - ry, 6, 2 * ry));
		}
	}

	public void chest(Graphics2D g, String tier, double x, double y, double size, double open, double seconds, Color glow)
	{
		Graphics2D c = (Graphics2D) g.create();
		smooth(c);
		c.translate(x, y);
		c.scale(size / 64.0, size / 64.0);
		String t = tier == null ? "wooden" : tier.toLowerCase(Locale.ROOT);
		Color[] material = chestMaterial(t, seconds);
		Color body = material[0];
		Color bodyLight = material[1];
		Color band = material[2];
		Color lock = material[3];
		c.setColor(new Color(0, 0, 0, 89));
		c.fill(new RoundRectangle2D.Double(7, 28, 52, 24, 6, 6));
		RoundRectangle2D base = new RoundRectangle2D.Double(6, 26, 52, 24, 6, 6);
		paintBody(c, base, t, body, bodyLight, seconds, false);
		Shape clip = c.getClip();
		c.clip(base);
		c.setColor(band);
		c.fill(new Rectangle2D.Double(14, 8, 6, 42));
		c.fill(new Rectangle2D.Double(44, 8, 6, 42));
		rivets(c, t, 26, 50);
		c.setClip(clip);
		c.setColor(alpha(ink, 0.9));
		c.setStroke(ONE);
		c.draw(base);
		double lift = Math.max(0, Math.min(1, open));
		Color light = glow == null ? spark : glow;
		double opening = Math.max(1, -lidOpenDeg);
		double grow = Math.max(0, Math.min(1, (lift * opening - 90) / (opening - 90)));
		if (lift * opening > 90)
		{
			openLid(c, t, material, grow, seconds, light);
			c.setColor(ink);
			c.fill(openGap);
			c.setPaint(new GradientPaint(0, 26, lighten(light, 0.55), 0, 22, alpha(light, 0.2 + 0.25 * grow)));
			c.fill(openGap);
			c.setColor(alpha(lighten(light, 0.7), 0.9));
			c.setStroke(ONE);
			c.draw(new Line2D.Double(9, 25.6, 55, 25.6));
		}
		else
		{
			if (lift > 0.02)
			{
				Rectangle2D mouth = new Rectangle2D.Double(8, 26 - 4 * lift, 48, 4 * lift + 1);
				c.setPaint(new GradientPaint(0, (float) (26 - 4 * lift), lighten(light, 0.6), 0, 27, alpha(light, 0.6)));
				c.fill(mouth);
			}
			closedLid(c, t, material, lift, seconds);
		}
		if (lift < 0.2)
		{
			RoundRectangle2D plate = new RoundRectangle2D.Double(27, 22, 10, 12, 4, 4);
			c.setColor(lock);
			c.fill(plate);
			c.setColor(alpha(ink, 0.9));
			c.draw(plate);
			c.fill(new Ellipse2D.Double(32 - 1.6, 27 - 1.6, 3.2, 3.2));
			c.fill(new Rectangle2D.Double(31.3, 27, 1.4, 4));
		}
		if ("prismatic".equals(t))
		{
			c.setPaint(new RadialGradientPaint(new Point2D.Double(32, 30), 26f, new float[]{0f, 1f}, new Color[]{new Color(255, 255, 255, 102), new Color(255, 255, 255, 0)}));
			c.fill(new Ellipse2D.Double(6, 4, 52, 52));
		}
		c.dispose();
	}

	private void closedLid(Graphics2D c, String t, Color[] material, double lift, double seconds)
	{
		Color body = material[0];
		Color bodyLight = material[1];
		Color band = material[2];
		Graphics2D lid = (Graphics2D) c.create();
		double hingeY = chestHinge[1];
		lid.translate(0, hingeY - 18 * lift);
		lid.scale(1, Math.max(0.05, 1 - lift * 0.9));
		lid.translate(0, -hingeY);
		paintBody(lid, chestLid, t, body, bodyLight, seconds, true);
		Shape lidClip = lid.getClip();
		lid.clip(chestLid);
		lid.setColor(band);
		lid.fill(new Rectangle2D.Double(14, 8, 6, 18));
		lid.fill(new Rectangle2D.Double(44, 8, 6, 18));
		rivets(lid, t, 8, 26);
		lid.setClip(lidClip);
		if ("gold".equals(t))
		{
			Path2D curl = SvgPath.parse("M20 18 C22 12 28 12 28 16");
			lid.setColor(new Color(0xFFF1B8));
			lid.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			lid.draw(curl);
			AffineTransform mirror = new AffineTransform(-1, 0, 0, 1, 64, 0);
			lid.draw(mirror.createTransformedShape(curl));
		}
		lid.setColor(alpha(ink, 0.9));
		lid.setStroke(ONE);
		lid.draw(chestLid);
		lid.dispose();
	}

	private void openLid(Graphics2D c, String t, Color[] material, double grow, double seconds, Color light)
	{
		if (grow <= 0)
		{
			return;
		}
		boolean prismatic = "prismatic".equals(t);
		Graphics2D lid = (Graphics2D) c.create();
		lid.translate(0, 23.5);
		lid.scale(1, grow);
		lid.translate(0, -23.5);
		if (prismatic)
		{
			lid.setColor(new Color(0x3B3350));
		}
		else
		{
			lid.setPaint(new GradientPaint(0, 0.5f, material[1], 0, 23.5f, material[4]));
		}
		lid.fill(openShell);
		lid.setPaint(new GradientPaint(0, 3.8f, ink, 0, 23f, alpha(material[0], 0.9)));
		lid.fill(openLining);
		if (prismatic)
		{
			double hue = (seconds * 1000 % 6000) / 6000.0 * 360;
			lid.setStroke(FACET_EDGE);
			for (int i = 0; i < openFacets.length; i++)
			{
				lid.setColor(alpha(hsl(hue + i * 60, .85, .55), 0.5));
				lid.fill(openFacets[i]);
				lid.setColor(new Color(255, 255, 255, 128));
				lid.draw(openFacets[i]);
			}
		}
		Shape clip = lid.getClip();
		lid.clip(openLining);
		lid.setPaint(new RadialGradientPaint(new Point2D.Double(32, 23), 22f, new float[]{0f, 1f}, new Color[]{alpha(light, 0.6 * grow), alpha(light, 0)}));
		lid.fill(openLining.getBounds2D());
		lid.setClip(clip);
		lid.setColor(material[2]);
		for (Path2D.Float band : openBands)
		{
			lid.fill(band);
		}
		lid.setStroke(ONE);
		lid.setColor(alpha(ink, 0.9));
		for (Path2D.Float band : openBands)
		{
			lid.draw(band);
		}
		lid.draw(openShell);
		lid.draw(openLining);
		lid.setColor(new Color(255, 255, 255, 140));
		lid.draw(openLip);
		lid.dispose();
	}

	private Color[] chestMaterial(String tier, double seconds)
	{
		switch (tier)
		{
			case "iron":
				return new Color[]{new Color(0x7B7F87), new Color(0xB4B8C0), new Color(0x4A4E56), new Color(0xC9CDD4), new Color(0x3A3D44)};
			case "gold":
				return new Color[]{new Color(0xB97F12), new Color(0xFFE08A), new Color(0xB97F12), new Color(0xFFF1B8), new Color(0x6B4A0A)};
			case "prismatic":
			{
				double hue = (seconds * 1000 % 6000) / 6000.0 * 360;
				return new Color[]{hsl(hue + 180, .8, .55), hsl(hue, .9, .75), new Color(255, 255, 255, 89), Color.WHITE, hsl(hue + 220, .6, .25)};
			}
			default:
				return new Color[]{new Color(0x8B5A2B), new Color(0xB07A45), new Color(0x5C5F66), new Color(0xA9ADB5), new Color(0x4A2E14)};
		}
	}

	private void paintBody(Graphics2D c, Shape shape, String tier, Color body, Color bodyLight, double seconds, boolean lid)
	{
		java.awt.geom.Rectangle2D box = shape.getBounds2D();
		c.setPaint(new GradientPaint((float) box.getX(), (float) box.getY(), bodyLight, (float) box.getMaxX(), (float) box.getMaxY(), body));
		c.fill(shape);
		Shape clip = c.getClip();
		c.clip(shape);
		if ("wooden".equals(tier))
		{
			c.setColor(new Color(0x6B4220));
			c.setStroke(ONE);
			for (double y = box.getY() + 6; y < box.getMaxY(); y += 6)
			{
				c.draw(new Line2D.Double(box.getX(), y, box.getMaxX(), y));
			}
		}
		else if ("prismatic".equals(tier))
		{
			int facets = lid ? 6 : 4;
			double hue = (seconds * 1000 % 6000) / 6000.0 * 360;
			double w = box.getWidth() / facets;
			for (int i = 0; i < facets; i++)
			{
				Path2D facet = new Path2D.Double();
				double x0 = box.getX() + i * w;
				facet.moveTo(x0, box.getY());
				facet.lineTo(x0 + w, box.getY());
				facet.lineTo(x0 + w * (i % 2 == 0 ? 0.6 : 1), box.getMaxY());
				facet.lineTo(x0 + w * (i % 2 == 0 ? 0 : 0.4), box.getMaxY());
				facet.closePath();
				c.setColor(alpha(hsl(hue + i * 60, .9, .62), 0.85));
				c.fill(facet);
				c.setColor(new Color(255, 255, 255, 128));
				c.setStroke(new BasicStroke(0.75f));
				c.draw(facet);
			}
		}
		c.setPaint(new GradientPaint(0, (float) box.getY(), new Color(255, 255, 255, 60), 0, (float) (box.getY() + box.getHeight() * 0.5), new Color(255, 255, 255, 0)));
		c.fill(box);
		c.setClip(clip);
	}

	private void rivets(Graphics2D c, String tier, double from, double to)
	{
		if (!"iron".equals(tier))
		{
			return;
		}
		c.setColor(new Color(0xC9CDD4));
		for (double y = from + 3; y < to; y += 6)
		{
			c.fill(new Ellipse2D.Double(17 - 1.2, y - 1.2, 2.4, 2.4));
			c.fill(new Ellipse2D.Double(47 - 1.2, y - 1.2, 2.4, 2.4));
		}
	}

	public void rays(Graphics2D g, double cx, double cy, double radius, Color color, double seconds, double strength)
	{
		if (strength <= 0)
		{
			return;
		}
		Graphics2D r = (Graphics2D) g.create();
		smooth(r);
		r.translate(cx, cy);
		r.rotate(Math.toRadians(20 * seconds));
		r.setPaint(new RadialGradientPaint(new Point2D.Double(0, 0), (float) radius, new float[]{0f, 1f},
			new Color[]{alpha(color, 0.35 * strength), alpha(color, 0)}));
		for (int i = 0; i < 12; i++)
		{
			r.fill(new Arc2D.Double(-radius, -radius, radius * 2, radius * 2, i * 30, 10, Arc2D.PIE));
		}
		r.dispose();
	}

	public void shield(Graphics2D g, String metalName, double x, double y, double size, double seconds)
	{
		Graphics2D s = (Graphics2D) g.create();
		smooth(s);
		s.translate(x, y);
		s.scale(size / 56.0, size / 56.0);
		Color[] metal = tokens.metal(metalName);
		Color light = metal[0];
		Color base = metal[1] != null ? metal[1] : hsl((seconds * 1000 % 6000) / 6000.0 * 360, .7, .6);
		Color dark = metal[2];
		s.setColor(new Color(0, 0, 0, 89));
		s.fill(AffineTransform.getTranslateInstance(0, 2).createTransformedShape(shieldOutline));
		s.setPaint(new LinearGradientPaint(new Point2D.Double(4, 2), new Point2D.Double(44, 54), new float[]{0f, .5f, 1f},
			new Color[]{light, base, dark}, MultipleGradientPaint.CycleMethod.NO_CYCLE));
		s.fill(shieldOutline);
		AffineTransform inset = new AffineTransform();
		inset.translate(24, 28);
		inset.scale(1 - 6.0 / 48, 1 - 6.0 / 56);
		inset.translate(-24, -28);
		s.setColor(dark);
		s.setStroke(ONE_HALF);
		s.draw(inset.createTransformedShape(shieldOutline));
		s.setColor(light);
		s.draw(new Line2D.Double(23.2, 6, 23.2, 50));
		s.setColor(dark);
		s.draw(new Line2D.Double(24.8, 6, 24.8, 50));
		if (metal[3] != null)
		{
			s.setColor(metal[3]);
			s.setStroke(TWO);
			s.draw(shieldOutline);
		}
		s.setColor(new Color(255, 255, 255, 102));
		s.setStroke(ONE);
		s.draw(new Line2D.Double(6, 9, 23, 3.5));
		s.setColor(alpha(ink, 0.9));
		s.draw(shieldOutline);
		s.dispose();
	}

	public void medallion(Graphics2D g, String metalName, String family, double x, double y, double size, double spin, double seconds)
	{
		Color[] metal = tokens.metal(metalName);
		Color ring = metal[1] != null ? metal[1] : hsl((seconds * 1000 % 6000) / 6000.0 * 360, .7, .6);
		Graphics2D m = medallionDisc(g, metal[0], ring, metal[2], x, y, size, spin);
		m.setColor(Color.WHITE);
		m.setStroke(GLYPH);
		glyph(m, family);
		m.dispose();
	}

	public void monthlyMedallion(Graphics2D g, int month, double x, double y, double size, double spin)
	{
		int index = Math.floorMod(month, monthGlyphOrder.length);
		int[] hues = tokens.monthHues();
		double hue = hues[Math.floorMod(month, hues.length)];
		Graphics2D m = medallionDisc(g, hsl(hue, .7, .75), hsl(hue, .7, .55), hsl(hue, .7, .35), x, y, size, spin);
		Path2D.Float[] glyph = monthGlyphs[index];
		Color fill = "frost".equals(monthGlyphOrder[index]) ? iceHi : spark;
		if (glyph[2] != null && monthFillUnder[index])
		{
			m.setColor(fill);
			m.fill(glyph[2]);
		}
		m.setColor(Color.WHITE);
		if (glyph[0] != null)
		{
			m.setStroke(GLYPH);
			m.draw(glyph[0]);
		}
		if (glyph[1] != null)
		{
			m.setStroke(GLYPH_THIN);
			m.draw(glyph[1]);
		}
		if (glyph[2] != null && !monthFillUnder[index])
		{
			m.setColor(fill);
			m.fill(glyph[2]);
		}
		m.dispose();
	}

	String monthGlyph(int month)
	{
		return monthGlyphOrder[Math.floorMod(month, monthGlyphOrder.length)];
	}

	private Graphics2D medallionDisc(Graphics2D g, Color light, Color ring, Color dark, double x, double y, double size, double spin)
	{
		Graphics2D m = (Graphics2D) g.create();
		smooth(m);
		m.translate(x + size / 2, y + size / 2);
		m.scale(Math.max(0.04, Math.abs(spin)) * size / 64.0, size / 64.0);
		m.translate(-32, -32);
		m.setPaint(new RadialGradientPaint(new Point2D.Double(26, 24), 25f, new float[]{0f, 1f}, new Color[]{panelHi, panel}));
		m.fill(new Ellipse2D.Double(7, 7, 50, 50));
		m.setPaint(new GradientPaint(4, 4, light, 60, 60, dark));
		m.setStroke(new BasicStroke(4f));
		m.draw(new Ellipse2D.Double(2, 2, 60, 60));
		m.setColor(ring);
		m.setStroke(ONE);
		m.draw(new Ellipse2D.Double(4, 4, 56, 56));
		return m;
	}

	private void glyph(Graphics2D m, String family)
	{
		String key = family == null ? "" : family;
		switch (key)
		{
			case "wildfire":
			{
				AffineTransform t = new AffineTransform();
				t.translate(32 - 16 * 0.7, 32 - 20 * 0.7);
				t.scale(0.7, 0.7);
				m.draw(t.createTransformedShape(flameOuter));
				return;
			}
			case "sage":
				m.setColor(spark);
				m.fill(bolt);
				return;
			case "goal_getter":
				m.draw(new Ellipse2D.Double(22, 22, 20, 20));
				m.draw(new Ellipse2D.Double(26, 26, 12, 12));
				m.fill(new Ellipse2D.Double(30, 30, 4, 4));
				return;
			case "perfect_week":
				m.setColor(spark);
				for (int i = 0; i < 7; i++)
				{
					double a = -Math.PI / 2 + i * 2 * Math.PI / 7;
					m.fill(new Ellipse2D.Double(32 + 9 * Math.cos(a) - 2, 32 + 9 * Math.sin(a) - 2, 4, 4));
				}
				return;
			case "chest_cracker":
			{
				AffineTransform t = new AffineTransform();
				t.translate(32 - 32 * 0.4, 32 - 29 * 0.4);
				t.scale(0.4, 0.4);
				m.draw(t.createTransformedShape(chestLid));
				m.draw(t.createTransformedShape(new Rectangle2D.Double(6, 26, 52, 24)));
				return;
			}
			default:
			{
				Path2D star = star(32, 32, 11, 5, 5);
				m.draw(star);
			}
		}
	}

	static Path2D star(double cx, double cy, double outer, double inner, int points)
	{
		Path2D.Double star = new Path2D.Double();
		for (int i = 0; i < points * 2; i++)
		{
			double r = i % 2 == 0 ? outer : inner;
			double a = -Math.PI / 2 + i * Math.PI / points;
			double px = cx + r * Math.cos(a);
			double py = cy + r * Math.sin(a);
			if (i == 0)
			{
				star.moveTo(px, py);
			}
			else
			{
				star.lineTo(px, py);
			}
		}
		star.closePath();
		return star;
	}

	public BufferedImage[] flameFrames(String tier, int size, int frames, int fps)
	{
		BufferedImage[] made = new BufferedImage[frames];
		for (int i = 0; i < frames; i++)
		{
			BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = image.createGraphics();
			flame(g, tier, size / 2.0, size - 1, size * 0.95, i / (double) fps, 1, 0);
			g.dispose();
			made[i] = image;
		}
		return made;
	}

	public BufferedImage glow(Color color, int radius)
	{
		BufferedImage image = new BufferedImage(radius * 2, radius * 2, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.setPaint(new RadialGradientPaint(new Point2D.Double(radius, radius), radius, new float[]{0f, 0.35f, 1f},
			new Color[]{new Color(255, 255, 255, 230), alpha(color, 0.6), alpha(color, 0)}));
		g.fillRect(0, 0, radius * 2, radius * 2);
		g.dispose();
		return image;
	}

	private static final class Composite
	{
		private final java.awt.Composite saved;

		private Composite(java.awt.Composite saved)
		{
			this.saved = saved;
		}

		static Composite of(Graphics2D g)
		{
			return new Composite(g.getComposite());
		}

		void restore(Graphics2D g)
		{
			g.setComposite(saved);
		}
	}
}
