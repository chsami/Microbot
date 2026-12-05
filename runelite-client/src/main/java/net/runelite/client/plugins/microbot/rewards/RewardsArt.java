package net.runelite.client.plugins.microbot.rewards;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import com.google.gson.JsonArray;
import java.awt.Color;
import java.awt.Font;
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
		IDLE, CHEER, WOW, WORRIED, SLEEPY, SAD, WAVE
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
	final double[] bitAnchor;
	final double[] bitEye;
	final double bitVisorShift;
	final ChestStyles.Crystal crystal;
	final ChestStyles.Crest crest;
	private final Path2D.Float[] ribbonTails;
	private final Path2D.Float ribbonBand;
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
		bitAnchor = tokens.artNumbers("bit", "anchor");
		bitEye = new double[]{tokens.artNumber("bit", "look", "eyeDx"), tokens.artNumber("bit", "look", "eyeDy")};
		bitVisorShift = tokens.artNumber("bit", "look", "visorShift");
		crystal = new ChestStyles.Crystal(tokens);
		crest = new ChestStyles.Crest(tokens);
		JsonArray tails = tokens.at("medallionRibbon", "tails").getAsJsonArray();
		ribbonTails = new Path2D.Float[tails.size()];
		for (int i = 0; i < ribbonTails.length; i++)
		{
			ribbonTails[i] = SvgPath.parse(tails.get(i).getAsString());
		}
		ribbonBand = SvgPath.parse(tokens.str("medallionRibbon", "band"));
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
		BitActing.Frame frame = new BitActing.Frame();
		frame.pose = pose;
		if (pose == Pose.CHEER)
		{
			frame.dy = -3 * Math.abs(Math.sin(Math.PI * 3 * seconds));
		}
		bit(g, frame, x + size / 2, y + bitAnchor[1] * size / 48.0, size, seconds, 0, 0);
	}

	public void bit(Graphics2D g, BitActing.Frame fr, double cx, double feetY, double size, double seconds, double lookX, double lookY)
	{
		if (fr == null || fr.alpha <= 0)
		{
			return;
		}
		Pose pose = fr.pose == null ? Pose.IDLE : fr.pose;
		Graphics2D root = (Graphics2D) g.create();
		smooth(root);
		if (fr.alpha < 1)
		{
			root.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) Math.max(0, Math.min(1, fr.alpha))));
		}
		double k = size / 48.0;
		double ax = bitAnchor[0];
		double ay = bitAnchor[1];
		double lift = Math.max(0, -fr.dy);
		double shrink = Math.max(0.45, 1 - lift / 30);
		root.setColor(new Color(0, 0, 0, (int) Math.round(97 * shrink)));
		root.fill(new Ellipse2D.Double(cx - 12 * k * shrink, feetY + (45 - ay) * k - 2.6 * k * shrink, 24 * k * shrink, 5.2 * k * shrink));
		Graphics2D b = (Graphics2D) root.create();
		b.translate(cx - ax * k, feetY - ay * k);
		b.scale(k, k);
		b.translate(ax + fr.dx, ay + fr.dy);
		b.rotate(Math.toRadians(fr.rot));
		b.scale(fr.sx, fr.sy);
		b.translate(-ax, -ay);
		double ex = 0;
		double ey = 0;
		double norm = Math.hypot(lookX, lookY);
		if (fr.look > 0 && norm > 0)
		{
			ex = bitEye[0] * fr.look * lookX / norm;
			ey = bitEye[1] * fr.look * lookY / norm;
		}
		for (double fx : new double[]{15, 26})
		{
			RoundRectangle2D foot = new RoundRectangle2D.Double(fx, 38, 7, 5, 4, 4);
			b.setColor(new Color(0x7D8497));
			b.fill(foot);
			b.setColor(ink);
			b.setStroke(new BasicStroke(1.2f));
			b.draw(foot);
		}
		if (pose == Pose.CHEER)
		{
			double a = Math.toRadians(fr.arms);
			arm(b, 9, 26, 9 - 7 * Math.cos(a), 17 + 3 * Math.sin(a));
			arm(b, 39, 26, 39 + 7 * Math.cos(a), 17 + 3 * Math.sin(a));
		}
		else if (pose == Pose.WAVE)
		{
			arm(b, 9, 27, 4, 31);
			double a = Math.toRadians(-70 + 25 * Math.sin(2 * Math.PI * seconds * 2));
			arm(b, 39, 24, 39 + 12 * Math.cos(a), 24 + 12 * Math.sin(a));
		}
		RoundRectangle2D body = new RoundRectangle2D.Double(8, 10, 32, 30, 28, 28);
		b.setColor(new Color(0x0B0910));
		b.setStroke(new BasicStroke(2.6f));
		b.draw(body);
		b.setPaint(new LinearGradientPaint(new Point2D.Double(8, 10), new Point2D.Double(40, 40), new float[]{0f, .55f, 1f},
			new Color[]{new Color(0xF4F6FB), new Color(0xD3D9E6), new Color(0x9AA3B8)}));
		b.fill(body);
		b.setColor(new Color(255, 255, 255, 204));
		b.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		b.draw(new QuadCurve2D.Double(13, 16, 14, 12, 20, 11.4));
		b.setColor(outline);
		b.setStroke(ONE_HALF);
		b.draw(body);
		double vx = ex * bitVisorShift;
		double vy = ey * bitVisorShift;
		b.setPaint(new GradientPaint(0, 16, new Color(0x2A2440), 0, 30, ink));
		b.fill(new RoundRectangle2D.Double(12 + vx, 16 + vy, 24, 14, 14, 14));
		eyes(b, pose, seconds, ex, ey);
		b.setColor(new Color(255, 143, 163, 153));
		b.fill(new Ellipse2D.Double(12, 30, 4, 4));
		b.fill(new Ellipse2D.Double(32, 30, 4, 4));
		b.setColor(ink);
		if (pose == Pose.WOW)
		{
			b.fill(new Ellipse2D.Double(22, 33, 4, 4));
		}
		else if (pose == Pose.CHEER || pose == Pose.WAVE)
		{
			b.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			b.draw(new QuadCurve2D.Double(21.5, 34, 24, 36.6, 26.5, 34));
		}
		else if (pose == Pose.SAD)
		{
			b.setStroke(ONE_HALF);
			b.draw(new QuadCurve2D.Double(21, 36, 24, 33, 27, 36));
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
		antenna.setColor(new Color(0x0B0910));
		antenna.setStroke(new BasicStroke(3.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		antenna.draw(new Line2D.Double(24, 10, 24, 4));
		antenna.setColor(new Color(0x9AA3B5));
		antenna.setStroke(TWO);
		antenna.draw(new Line2D.Double(24, 10, 24, 4));
		double r = 2.5 * tipScale;
		antenna.setColor(tip);
		antenna.fill(new Ellipse2D.Double(24 - r, 3 - r, 2 * r, 2 * r));
		antenna.setColor(ink);
		antenna.setStroke(new BasicStroke(0.8f));
		antenna.draw(new Ellipse2D.Double(24 - r, 3 - r, 2 * r, 2 * r));
		antenna.dispose();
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
		root.dispose();
	}

	private void arm(Graphics2D b, double x0, double y0, double x1, double y1)
	{
		Line2D line = new Line2D.Double(x0, y0, x1, y1);
		b.setColor(new Color(0x0B0910));
		b.setStroke(new BasicStroke(4.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		b.draw(line);
		b.setColor(new Color(0xAEB6C8));
		b.setStroke(THREE);
		b.draw(line);
		Ellipse2D hand = new Ellipse2D.Double(x1 - 2.1, y1 - 2.1, 4.2, 4.2);
		b.setColor(new Color(0xE8ECF4));
		b.fill(hand);
		b.setColor(ink);
		b.setStroke(new BasicStroke(0.8f));
		b.draw(hand);
	}

	private void eyes(Graphics2D b, Pose pose, double seconds, double ex, double ey)
	{
		double x1 = 19 + ex;
		double x2 = 29 + ex;
		double y = 23 + ey;
		b.setColor(prismA);
		boolean blink = pose == Pose.IDLE && (seconds * 1000) % 4000 > 3880;
		if (pose == Pose.CHEER || pose == Pose.WAVE)
		{
			b.setStroke(TWO);
			b.draw(new QuadCurve2D.Double(x1 - 3, y + 1, x1, y - 3, x1 + 3, y + 1));
			b.draw(new QuadCurve2D.Double(x2 - 3, y + 1, x2, y - 3, x2 + 3, y + 1));
			return;
		}
		if (pose == Pose.SLEEPY || blink)
		{
			b.setStroke(TWO);
			b.draw(new Line2D.Double(x1 - 3, y + 1, x1 + 3, y + 1));
			b.draw(new Line2D.Double(x2 - 3, y + 1, x2 + 3, y + 1));
			return;
		}
		double rx = 3;
		double ry = 3.5;
		double dy = 0;
		if (pose == Pose.WOW)
		{
			rx = 4;
			ry = 4;
		}
		else if (pose == Pose.WORRIED)
		{
			ry = 2.5;
		}
		else if (pose == Pose.SAD)
		{
			ry = 3;
			dy = 1;
		}
		for (double ecx : new double[]{x1, x2})
		{
			b.setPaint(new GradientPaint(0, (float) (y + dy - ry), new Color(0xB8FFFB), 0, (float) (y + dy + ry), prismA));
			b.fill(new Ellipse2D.Double(ecx - rx, y + dy - ry, 2 * rx, 2 * ry));
			b.setColor(new Color(255, 255, 255, 230));
			b.fill(new Ellipse2D.Double(ecx - rx * 0.35 - 0.9, y + dy - ry * 0.4 - 0.9, 1.8, 1.8));
		}
		if (pose == Pose.WORRIED)
		{
			b.setColor(prismA);
			b.setStroke(ONE_HALF);
			b.draw(new Line2D.Double(16, 20, 21, 17.5));
			b.draw(new Line2D.Double(32, 20, 27, 17.5));
		}
	}

	public void chest(Graphics2D g, String tier, double x, double y, double size, double open, double seconds, Color glow)
	{
		chest(g, tier, x, y, size, open, seconds, glow, 0, true, false);
	}

	public void chest(Graphics2D g, String tier, double x, double y, double size, double open, double seconds, Color glow, double seam, boolean aura, boolean reduced)
	{
		Graphics2D c = (Graphics2D) g.create();
		smooth(c);
		c.translate(x, y);
		c.scale(size / 64.0, size / 64.0);
		String t = tier == null ? "wooden" : tier.toLowerCase(Locale.ROOT);
		boolean prismatic = "prismatic".equals(t);
		boolean gold = "gold".equals(t);
		double ms = seconds * 1000;
		double h0 = crystal.hue(ms);
		double lift = Math.max(0, Math.min(1, open));
		double opening = Math.max(1, -lidOpenDeg);
		boolean opened = lift * opening > 90;
		Color[] material = chestMaterial(t);
		c.setPaint(new RadialGradientPaint(new Point2D.Double(32, 51.5), 28f, new float[]{0f, 1f}, new Color[]{new Color(0, 0, 0, 140), new Color(0, 0, 0, 0)}));
		c.fill(new Ellipse2D.Double(4, 45, 56, 13));
		boolean glowing = prismatic && !opened && aura && !reduced;
		if (glowing)
		{
			crystal.aura(c, ms, h0, false);
		}
		RoundRectangle2D base = new RoundRectangle2D.Double(6, 26, 52, 24, 6, 6);
		c.setColor(new Color(0x0B0910));
		c.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		c.draw(base);
		if (!opened)
		{
			c.draw(closedLidShape(lift));
		}
		Shape clip = c.getClip();
		if (prismatic)
		{
			crystal.body(c, base, h0, reduced);
		}
		else if (gold)
		{
			c.setPaint(crest.body);
			c.fill(base);
			crest.plinth(c);
		}
		else
		{
			paintBody(c, base, t, material[0], material[1]);
		}
		c.clip(base);
		bands(c, t, material, 26, 50, 26, 50);
		rivets(c, t, 26, 50);
		c.setClip(clip);
		if (gold)
		{
			crest.brackets(c, ink);
		}
		c.setColor(alpha(ink, 0.95));
		c.setStroke(new BasicStroke(1.2f));
		c.draw(base);
		if (prismatic)
		{
			crystal.innerLine(c, new RoundRectangle2D.Double(6.6, 26.6, 50.8, 22.8, 5, 5));
		}
		Color light = glow == null ? spark : glow;
		if (opened)
		{
			double grow = Math.max(0, Math.min(1, (lift * opening - 90) / (opening - 90)));
			openLid(c, t, material, 0.3 + 0.7 * grow, -(23.5 - (chestHinge[1] - 18 * 90 / opening)) * (1 - grow), ms, h0, light);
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
			closedLid(c, t, material, lift, h0, reduced);
		}
		if (prismatic && !reduced)
		{
			if (!opened && lift < 0.05)
			{
				crystal.seam(c, ms, h0, seam, chestLid);
			}
			Path2D shine = new Path2D.Double(base);
			if (!opened)
			{
				shine.append(closedLidShape(lift), false);
			}
			sweep(c, crystal.sweep, ms, shine);
			crystal.glints(c, ms);
		}
		if (glowing)
		{
			crystal.aura(c, ms, h0, true);
		}
		if (gold && !reduced)
		{
			Path2D shine = new Path2D.Double(base);
			if (!opened)
			{
				shine.append(closedLidShape(lift), false);
			}
			sweep(c, crest.sweep, ms, shine);
		}
		if (seam > 0 && !opened && !prismatic)
		{
			c.setColor(new Color(255, 240, 190, (int) Math.round(200 * Math.min(1, seam))));
			c.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			c.draw(new Line2D.Double(7, 26, 57, 26));
		}
		c.dispose();
	}

	private Shape closedLidShape(double lift)
	{
		AffineTransform t = closedLidTransform(lift);
		return t.createTransformedShape(chestLid);
	}

	private AffineTransform closedLidTransform(double lift)
	{
		double hingeY = chestHinge[1];
		AffineTransform t = new AffineTransform();
		t.translate(0, hingeY - 18 * lift);
		t.scale(1, Math.max(0.05, 1 - lift * 0.9));
		t.translate(0, -hingeY);
		return t;
	}

	private void bands(Graphics2D c, String t, Color[] material, double top, double bottom, double gradTop, double gradBottom)
	{
		for (double bx : new double[]{14, 44})
		{
			Rectangle2D band = new Rectangle2D.Double(bx, top, 6, bottom - top);
			if ("prismatic".equals(t))
			{
				c.setPaint(crystal.bandPaint(gradTop, gradBottom));
				c.fill(band);
				c.setColor(ink);
				c.setStroke(new BasicStroke(0.8f));
				c.draw(band);
				c.setColor(new Color(255, 255, 255, 204));
				c.setStroke(new BasicStroke(0.5f));
				c.draw(new Line2D.Double(bx + 0.8, top + 0.6, bx + 0.8, bottom - 0.6));
			}
			else if ("gold".equals(t))
			{
				c.setPaint(crest.bandPaint(gradTop, gradBottom));
				c.fill(band);
				c.setColor(new Color(255, 241, 184, 153));
				c.setStroke(new BasicStroke(0.6f));
				c.draw(new Line2D.Double(bx + 0.6, top + 0.6, bx + 0.6, bottom - 0.6));
			}
			else
			{
				c.setColor(material[2]);
				c.fill(band);
			}
		}
	}

	private void closedLid(Graphics2D c, String t, Color[] material, double lift, double h0, boolean reduced)
	{
		Graphics2D lid = (Graphics2D) c.create();
		lid.transform(closedLidTransform(lift));
		boolean prismatic = "prismatic".equals(t);
		boolean gold = "gold".equals(t);
		if (prismatic)
		{
			crystal.lid(lid, chestLid, h0);
		}
		else if (gold)
		{
			lid.setPaint(crest.lid);
			lid.fill(chestLid);
			crest.arch(lid);
		}
		else
		{
			paintBody(lid, chestLid, t, material[0], material[1]);
		}
		Shape lidClip = lid.getClip();
		lid.clip(chestLid);
		bands(lid, t, material, 8, 26, 8, 26);
		rivets(lid, t, 8, 26);
		lid.setClip(lidClip);
		if (gold)
		{
			crest.rimAndCrest(lid, ink);
		}
		lid.setColor(alpha(ink, 0.95));
		lid.setStroke(new BasicStroke(1.2f));
		lid.draw(chestLid);
		if (prismatic)
		{
			crystal.innerLine(lid, ChestStyles.path("M7 25.4 V18.2 Q7 9 32 9 Q57 9 57 18.2 V25.4"));
		}
		lid.dispose();
		if (lift < 0.2)
		{
			if (prismatic)
			{
				crystal.lock(c, h0, reduced, ink);
			}
			else if (gold)
			{
				crest.lock(c, ink);
				keyhole(c);
			}
			else
			{
				RoundRectangle2D plate = new RoundRectangle2D.Double(27, 22, 10, 12, 4, 4);
				c.setColor(material[3]);
				c.fill(plate);
				c.setColor(alpha(ink, 0.9));
				c.setStroke(new BasicStroke(0.9f));
				c.draw(plate);
				keyhole(c);
			}
		}
	}

	private void keyhole(Graphics2D c)
	{
		c.setColor(ink);
		c.fill(new Ellipse2D.Double(32 - 1.6, 27 - 1.6, 3.2, 3.2));
		c.fill(new Rectangle2D.Double(31.3, 27, 1.4, 4));
	}

	private void openLid(Graphics2D c, String t, Color[] material, double scale, double shift, double ms, double h0, Color light)
	{
		boolean prismatic = "prismatic".equals(t);
		boolean gold = "gold".equals(t);
		Graphics2D lid = (Graphics2D) c.create();
		lid.translate(0, 23.5 + shift);
		lid.scale(1, scale);
		lid.translate(0, -23.5);
		lid.setColor(new Color(0x0B0910));
		lid.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		lid.draw(openShell);
		if (prismatic)
		{
			lid.setPaint(crystal.lidPaint(1, 23.5));
		}
		else if (gold)
		{
			lid.setPaint(crest.lidPaint(1, 23.5));
		}
		else
		{
			lid.setPaint(new GradientPaint(0, 1f, material[1], 0, 23.5f, material[4]));
		}
		lid.fill(openShell);
		if (prismatic)
		{
			lid.setPaint(crystal.bandPaint(2, 8));
		}
		else if (gold)
		{
			lid.setPaint(crest.bandPaint(2, 8));
		}
		else
		{
			lid.setColor(material[2]);
		}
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
		if (prismatic)
		{
			lid.setColor(new Color(0x120E24));
			lid.fill(openLining);
			crystal.liningFacets(lid, openFacets, h0);
		}
		else
		{
			lid.setPaint(new GradientPaint(0, 5f, ink, 0, 23f, alpha(gold ? new Color(0xB97F12) : material[0], 0.9)));
			lid.fill(openLining);
		}
		Shape clip = lid.getClip();
		lid.clip(openLining);
		lid.setPaint(new RadialGradientPaint(new Point2D.Double(32, 23), 22f, new float[]{0f, 1f}, new Color[]{alpha(light, 0.55), alpha(light, 0)}));
		lid.fill(openLining.getBounds2D());
		lid.setClip(clip);
		lid.setColor(alpha(ink, 0.9));
		lid.setStroke(ONE);
		lid.draw(openLining);
		lid.setColor(new Color(255, 255, 255, 140));
		lid.draw(openLip);
		lid.dispose();
	}

	private static Color[] chestMaterial(String tier)
	{
		switch (tier)
		{
			case "iron":
				return new Color[]{new Color(0x7B7F87), new Color(0xB4B8C0), new Color(0x4A4E56), new Color(0xC9CDD4), new Color(0x3A3D44)};
			case "gold":
				return new Color[]{new Color(0xB97F12), new Color(0xFFE08A), new Color(0xB97F12), new Color(0xFFF1B8), new Color(0x6B4A0A)};
			case "prismatic":
				return new Color[]{new Color(0x24195E), new Color(0x2C1F66), new Color(0xB9C3E3), Color.WHITE, new Color(0x0F4A5E)};
			default:
				return new Color[]{new Color(0x8B5A2B), new Color(0xB07A45), new Color(0x5C5F66), new Color(0xA9ADB5), new Color(0x4A2E14)};
		}
	}

	private void paintBody(Graphics2D c, Shape shape, String tier, Color body, Color bodyLight)
	{
		Rectangle2D box = shape.getBounds2D();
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
		c.setPaint(new GradientPaint(0, (float) box.getY(), new Color(255, 255, 255, 60), 0, (float) (box.getY() + box.getHeight() * 0.5), new Color(255, 255, 255, 0)));
		c.fill(box);
		c.setClip(clip);
	}

	private static void sweep(Graphics2D c, double[] sw, double ms, Shape clip)
	{
		double period = sw[0];
		double ph = (ms % period) / sw[1];
		if (ph > 1)
		{
			return;
		}
		double p = 1 - Math.pow(1 - ph, 3);
		double cx = sw[4] + (sw[5] - sw[4]) * p;
		double a = Math.toRadians(sw[2]);
		double w = sw[3];
		double dx = Math.cos(a);
		double dy = Math.sin(a);
		double nx = dy;
		double ny = -dx;
		double cy = 29;
		Path2D band = new Path2D.Double();
		band.moveTo(cx - dx * 60 - nx * w / 2, cy - dy * 60 - ny * w / 2);
		band.lineTo(cx + dx * 60 - nx * w / 2, cy + dy * 60 - ny * w / 2);
		band.lineTo(cx + dx * 60 + nx * w / 2, cy + dy * 60 + ny * w / 2);
		band.lineTo(cx - dx * 60 + nx * w / 2, cy - dy * 60 + ny * w / 2);
		band.closePath();
		Graphics2D s = (Graphics2D) c.create();
		s.clip(clip);
		float soft = (float) (sw[7] / 2);
		int top = (int) Math.round(255 * sw[6] * 0.8);
		s.setPaint(new LinearGradientPaint(new Point2D.Double(cx - nx * w / 2, cy - ny * w / 2), new Point2D.Double(cx + nx * w / 2, cy + ny * w / 2),
			new float[]{0f, soft, 1 - soft, 1f}, new Color[]{new Color(255, 255, 255, 0), new Color(255, 255, 255, top), new Color(255, 255, 255, top), new Color(255, 255, 255, 0)}));
		s.fill(band);
		s.dispose();
	}

	static void star4(Graphics2D g, double cx, double cy, double length, double width, double glow, Color colour, double alpha)
	{
		if (length <= 0.05)
		{
			return;
		}
		if (glow > 0)
		{
			g.setPaint(new RadialGradientPaint(new Point2D.Double(cx, cy), (float) glow, new float[]{0f, 1f}, new Color[]{alpha(colour, 0.65 * 0.8 * alpha), alpha(colour, 0)}));
			g.fill(new Ellipse2D.Double(cx - glow, cy - glow, glow * 2, glow * 2));
		}
		double waist = Math.max(width, length * 0.12);
		Path2D s = new Path2D.Double();
		s.moveTo(cx, cy - length);
		s.lineTo(cx + waist, cy - waist);
		s.lineTo(cx + length, cy);
		s.lineTo(cx + waist, cy + waist);
		s.lineTo(cx, cy + length);
		s.lineTo(cx - waist, cy + waist);
		s.lineTo(cx - length, cy);
		s.lineTo(cx - waist, cy - waist);
		s.closePath();
		g.setColor(alpha(Color.WHITE, alpha));
		g.fill(s);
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

	public void rays(Graphics2D g, double cx, double cy, double radius, Color[] colors, double rotationDeg, double strength, double wedgeDeg)
	{
		if (strength <= 0)
		{
			return;
		}
		Graphics2D r = (Graphics2D) g.create();
		smooth(r);
		r.translate(cx, cy);
		r.rotate(Math.toRadians(rotationDeg));
		double a = Math.min(1, strength) * 0.8;
		for (int i = 0; i < 12; i++)
		{
			Color color = colors[i % colors.length];
			r.setPaint(new RadialGradientPaint(new Point2D.Double(0, 0), (float) radius, new float[]{0f, .25f, 1f},
				new Color[]{alpha(color, 0.9 * a), alpha(color, 0.55 * a), alpha(color, 0)}));
			r.fill(new Arc2D.Double(-radius, -radius, radius * 2, radius * 2, -(i * 30 + wedgeDeg / 2), wedgeDeg, Arc2D.PIE));
		}
		r.dispose();
	}

	Color[] rainbowRays(double rotationDeg)
	{
		double step = tokens.num("art", "chest", "crystal", "rays", "hueStep");
		double s = tokens.num("art", "chest", "crystal", "rays", "s") / 100;
		double l = tokens.num("art", "chest", "crystal", "rays", "l") / 100;
		Color[] colors = new Color[12];
		for (int i = 0; i < colors.length; i++)
		{
			colors[i] = hsl(i * step + rotationDeg * 1.5, s, l);
		}
		return colors;
	}

	public void prism(Graphics2D g, double x, double y, double size, Color a, Color b)
	{
		Graphics2D p = (Graphics2D) g.create();
		smooth(p);
		p.translate(x, y);
		p.scale(size / 24.0, size / 24.0);
		p.setColor(new Color(0x0B0910));
		p.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		p.draw(prismTop);
		p.draw(prismLeft);
		p.draw(prismRight);
		p.setColor(lighten(a, 0.3));
		p.fill(prismTop);
		p.setColor(a);
		p.fill(prismLeft);
		p.setColor(b);
		p.fill(prismRight);
		p.setColor(ink);
		p.setStroke(new BasicStroke(0.9f));
		p.draw(prismTop);
		p.draw(prismLeft);
		p.draw(prismRight);
		p.setColor(Color.WHITE);
		p.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		p.draw(prismGlint);
		p.dispose();
	}

	void bloom(Graphics2D g, double cx, double cy, double radius, Color tint, double envelope, double stopsScale)
	{
		if (envelope <= 0)
		{
			return;
		}
		JsonArray stops = tokens.at("bloom", "stops").getAsJsonArray();
		float[] at = new float[stops.size()];
		Color[] colors = new Color[stops.size()];
		for (int i = 0; i < at.length; i++)
		{
			JsonArray stop = stops.get(i).getAsJsonArray();
			at[i] = (float) stop.get(0).getAsDouble();
			String name = stop.get(1).getAsString();
			Color base = "tint".equals(name) ? tint : tokens.paint(stop.get(1));
			colors[i] = alpha(base, stop.get(2).getAsDouble() * stopsScale * envelope * 0.8);
		}
		Graphics2D b = (Graphics2D) g.create();
		b.setPaint(new RadialGradientPaint(new Point2D.Double(cx, cy), (float) radius, at, colors));
		b.fill(new Ellipse2D.Double(cx - radius, cy - radius, radius * 2, radius * 2));
		b.dispose();
	}

	static void outlinedText(Graphics2D g, String text, Font font, double cx, double baseline, Color top, Color bottom, Color edge, double edgeFrac)
	{
		if (text == null || text.isEmpty())
		{
			return;
		}
		Graphics2D t = (Graphics2D) g.create();
		smooth(t);
		java.awt.font.GlyphVector glyphs = font.createGlyphVector(t.getFontRenderContext(), text);
		Rectangle2D bounds = glyphs.getLogicalBounds();
		Shape outline = glyphs.getOutline((float) (cx - bounds.getWidth() / 2), (float) baseline);
		float size = font.getSize2D();
		Shape shadow = AffineTransform.getTranslateInstance(0, size * 0.05).createTransformedShape(outline);
		t.setColor(new Color(0, 0, 0, 90));
		t.setStroke(new BasicStroke(size * (float) edgeFrac * 2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		t.draw(shadow);
		t.setColor(edge);
		t.setStroke(new BasicStroke(size * (float) edgeFrac * 2, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		t.draw(outline);
		t.setPaint(new LinearGradientPaint(new Point2D.Double(0, baseline - size * 0.74), new Point2D.Double(0, baseline + 0.01), new float[]{0f, .55f, 1f},
			new Color[]{top, top, bottom}));
		t.fill(outline);
		t.dispose();
	}

	void podiumBlock(Graphics2D g, double cx, double base, double w, double h, double s, String metalName, int rank)
	{
		if (h <= 0.5)
		{
			return;
		}
		Color[] metal = tokens.metal(metalName);
		Color light = metal[0];
		Color mid = metal[1] != null ? metal[1] : prismB;
		Color dark = metal[2];
		double bevel = tokens.num("podium", "bevelU") * s;
		double side = tokens.num("podium", "sideU") * s;
		double x0 = cx - w / 2;
		double x1 = cx + w / 2;
		double top = base - h;
		Graphics2D p = (Graphics2D) g.create();
		smooth(p);
		p.setColor(new Color(0, 0, 0, 90));
		p.fill(new Rectangle2D.Double(x0 + 2 * s, top + 6 * s, w + side, h + 2 * s));
		Path2D right = quad(x1, top, x1 + side, top - bevel * 0.6, x1 + side, base - bevel * 0.6, x1, base);
		Path2D lid = quad(x0, top, x1, top, x1 + side, top - bevel * 0.6, x0 + side, top - bevel * 0.6);
		Rectangle2D front = new Rectangle2D.Double(x0, top, w, h);
		p.setColor(mix(dark, Color.BLACK, 0.2));
		p.fill(right);
		p.setColor(light);
		p.fill(lid);
		p.setPaint(new GradientPaint(0, (float) top, mid, 0, (float) base, dark));
		p.fill(front);
		p.setColor(new Color(255, 255, 255, 128));
		p.setStroke(new BasicStroke((float) s));
		p.draw(new Line2D.Double(x0 + 1, top + 0.8 * s, x1 - 1, top + 0.8 * s));
		p.setColor(ink);
		p.setStroke(new BasicStroke((float) (1.2 * s), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		p.draw(front);
		p.draw(lid);
		p.draw(right);
		double r = tokens.num("podium", "medal", "r") * s;
		double my = top + tokens.num("podium", "medal", "cyFromTop") * s;
		if (my + r < base)
		{
			medal(p, cx, my, r, s, rank);
		}
		p.dispose();
	}

	private void medal(Graphics2D p, double cx, double my, double r, double s, int rank)
	{
		String key = String.valueOf(Math.max(1, Math.min(3, rank)));
		JsonArray colors = tokens.at("podium", "medal", "colours", key).getAsJsonArray();
		Color ribbon = tokens.paint("podium", "medal", "ribbons", key);
		for (int sign = -1; sign <= 1; sign += 2)
		{
			Path2D tail = new Path2D.Double();
			tail.moveTo(cx + sign * 3 * s, my - r * 0.2);
			tail.lineTo(cx + sign * 9 * s, my - r * 0.2);
			tail.lineTo(cx + sign * 12 * s, my + r * 1.5);
			tail.lineTo(cx + sign * 8 * s, my + r * 1.2);
			tail.lineTo(cx + sign * 5 * s, my + r * 1.6);
			tail.closePath();
			p.setColor(ribbon);
			p.fill(tail);
			p.setColor(ink);
			p.setStroke(new BasicStroke((float) (0.8 * s)));
			p.draw(tail);
		}
		double rim = 1.5 * s;
		p.setColor(new Color(0x0B0910));
		p.fill(new Ellipse2D.Double(cx - r - rim, my - r - rim, 2 * (r + rim), 2 * (r + rim)));
		p.setPaint(new LinearGradientPaint(new Point2D.Double(cx - r, my - r), new Point2D.Double(cx + r, my + r), new float[]{0f, .5f, 1f},
			new Color[]{tokens.paint(colors.get(0)), tokens.paint(colors.get(1)), tokens.paint(colors.get(2))}));
		p.fill(new Ellipse2D.Double(cx - r, my - r, 2 * r, 2 * r));
		p.setColor(tokens.paint(colors.get(2)));
		p.setStroke(new BasicStroke((float) (1.2 * s)));
		p.draw(new Ellipse2D.Double(cx - r * 0.78, my - r * 0.78, r * 1.56, r * 1.56));
		Font digit = new Font(Font.SANS_SERIF, Font.BOLD, (int) Math.max(6, Math.round(tokens.num("podium", "medal", "digit", "font") * s)));
		p.setFont(digit);
		java.awt.FontMetrics fm = p.getFontMetrics();
		p.setColor(ink);
		p.drawString(key, (float) (cx - fm.stringWidth(key) / 2.0), (float) (my + digit.getSize2D() * 0.36));
	}

	void avatarChip(Graphics2D g, double cx, double cy, double s, boolean user, Color userRing)
	{
		double r = tokens.num("podium", "chip", "r") * s;
		double ring = (user ? 3 : 2) * s;
		Graphics2D p = (Graphics2D) g.create();
		smooth(p);
		p.setColor(user ? userRing : Color.WHITE);
		p.fill(new Ellipse2D.Double(cx - r - ring, cy - r - ring, 2 * (r + ring), 2 * (r + ring)));
		p.setPaint(new RadialGradientPaint(new Point2D.Double(cx - r * 0.3, cy - r * 0.3), (float) (r * 1.4), new float[]{0f, 1f},
			new Color[]{new Color(0x4A4060), new Color(0x221C2C)}));
		p.fill(new Ellipse2D.Double(cx - r, cy - r, 2 * r, 2 * r));
		if (user)
		{
			Font font = new Font(Font.SANS_SERIF, Font.BOLD, (int) Math.max(6, Math.round(tokens.num("podium", "chip", "label", "font") * 1.3 * s)));
			p.setFont(font);
			java.awt.FontMetrics fm = p.getFontMetrics();
			p.setColor(Color.WHITE);
			p.drawString("You", (float) (cx - fm.stringWidth("You") / 2.0), (float) (cy + font.getSize2D() * 0.36));
		}
		else
		{
			p.setColor(new Color(0x9AA3B5));
			p.fill(new Ellipse2D.Double(cx - r * 0.3, cy - r * 0.62, r * 0.6, r * 0.6));
			p.fill(new Arc2D.Double(cx - r * 0.58, cy - r * 0.05, r * 1.16, r * 1.1, 0, 180, Arc2D.CHORD));
		}
		p.dispose();
	}

	void ribbon(Graphics2D g, double cx, double cy, double size, Color top, Color bottom, String label)
	{
		Graphics2D m = (Graphics2D) g.create();
		smooth(m);
		m.translate(cx - size / 2, cy - size / 2);
		m.scale(size / 64.0, size / 64.0);
		m.setColor(mix(bottom, Color.BLACK, 0.2));
		for (Path2D.Float tail : ribbonTails)
		{
			m.fill(tail);
		}
		m.setColor(ink);
		m.setStroke(new BasicStroke(0.9f));
		for (Path2D.Float tail : ribbonTails)
		{
			m.draw(tail);
		}
		m.setPaint(new GradientPaint(0, 49, top, 0, 60, bottom));
		m.fill(ribbonBand);
		m.setColor(ink);
		m.draw(ribbonBand);
		Font font = new Font(Font.SANS_SERIF, Font.BOLD, 12).deriveFont((float) (6.4 * (label.length() > 6 ? 0.8 : 1)));
		outlinedText(m, label, font, 32, 57.2, Color.WHITE, Color.WHITE, ink, 0.12);
		m.dispose();
	}

	private static Path2D quad(double x0, double y0, double x1, double y1, double x2, double y2, double x3, double y3)
	{
		Path2D p = new Path2D.Double();
		p.moveTo(x0, y0);
		p.lineTo(x1, y1);
		p.lineTo(x2, y2);
		p.lineTo(x3, y3);
		p.closePath();
		return p;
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
