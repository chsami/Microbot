package net.runelite.client.plugins.microbot.rewards;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.MultipleGradientPaint;
import java.awt.Paint;
import java.awt.RadialGradientPaint;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ChestStyles
{
	private static final Map<String, Path2D.Float> PATHS = new ConcurrentHashMap<>();
	private static final Pattern HSL = Pattern.compile("hsl\\(h0?(?: \\+ (\\d+))?, (\\d+)%, (\\d+)%\\)");

	private ChestStyles()
	{
	}

	static Path2D.Float path(String d)
	{
		return PATHS.computeIfAbsent(d, SvgPath::parse);
	}

	static Color hsl(String expr, double h0)
	{
		Matcher m = HSL.matcher(expr);
		if (m.matches())
		{
			double offset = m.group(1) == null ? 0 : Double.parseDouble(m.group(1));
			return RewardsArt.hsl(h0 + offset, Double.parseDouble(m.group(2)) / 100, Double.parseDouble(m.group(3)) / 100);
		}
		return RewardsTokens.parse(expr);
	}

	static LinearGradientPaint gradient(RewardsTokens tokens, JsonObject spec, double fromY, double toY, boolean vertical)
	{
		JsonArray from = spec.getAsJsonArray("from");
		JsonArray to = spec.getAsJsonArray("to");
		Point2D a = vertical ? new Point2D.Double(0, fromY) : new Point2D.Double(from.get(0).getAsDouble(), from.get(1).getAsDouble());
		Point2D b = vertical ? new Point2D.Double(0, toY) : new Point2D.Double(to.get(0).getAsDouble(), to.get(1).getAsDouble());
		return stops(tokens, spec.getAsJsonArray("stops"), a, b);
	}

	static LinearGradientPaint stops(RewardsTokens tokens, JsonArray stops, Point2D a, Point2D b)
	{
		float[] at = new float[stops.size()];
		Color[] colours = new Color[stops.size()];
		for (int i = 0; i < at.length; i++)
		{
			JsonArray stop = stops.get(i).getAsJsonArray();
			at[i] = (float) stop.get(0).getAsDouble();
			colours[i] = tokens.paint(stop.get(1));
		}
		if (a.distance(b) < 1e-6)
		{
			b = new Point2D.Double(a.getX(), a.getY() + 1);
		}
		return new LinearGradientPaint(a, b, at, colours, MultipleGradientPaint.CycleMethod.NO_CYCLE);
	}

	static double[] sweepSpec(JsonObject sw)
	{
		return new double[]{sw.get("everyMs").getAsDouble(), sw.get("durMs").getAsDouble(), sw.get("angleDeg").getAsDouble(), sw.get("w").getAsDouble(),
			sw.get("fromX").getAsDouble(), sw.get("toX").getAsDouble(), sw.get("alpha").getAsDouble(), sw.get("soft").getAsDouble()};
	}

	static Path2D.Float polygon(JsonArray points)
	{
		Path2D.Float p = new Path2D.Float();
		for (int i = 0; i < points.size(); i++)
		{
			JsonArray q = points.get(i).getAsJsonArray();
			if (i == 0)
			{
				p.moveTo(q.get(0).getAsFloat(), q.get(1).getAsFloat());
			}
			else
			{
				p.lineTo(q.get(0).getAsFloat(), q.get(1).getAsFloat());
			}
		}
		p.closePath();
		return p;
	}

	static final class Crystal
	{
		private final RewardsTokens tokens;
		private final double hueCentre;
		private final double hueSwing;
		private final double huePeriod;
		private final double[] offsets;
		private final double facetS;
		private final double lMin;
		private final double lMax;
		private final double facetAlpha;
		private final double[] dl;
		private final Path2D.Float[] lidFacets;
		private final double[] lidLight;
		private final int[] lidOffset;
		private final Path2D.Float[] bodyFacets;
		private final double[] bodyLight;
		private final int[] bodyOffset;
		private final JsonObject base;
		private final String edgeColour;
		private final double edgeAlpha;
		private final float edgeW;
		private final double innerW;
		private final double innerAlpha;
		private final JsonObject bands;
		private final Path2D.Float lockPlate;
		private final Path2D.Float lockGem;
		private final JsonObject lock;
		private final JsonObject core;
		private final JsonObject seam;
		private final JsonArray glints;
		private final double glintSize;
		private final double glintShort;
		private final double glintPeriod;
		private final double glintGlow;
		final double[] sweep;
		private final JsonObject aura;

		Crystal(RewardsTokens tokens)
		{
			this.tokens = tokens;
			JsonObject k = tokens.at("art", "chest", "crystal").getAsJsonObject();
			JsonObject hue = k.getAsJsonObject("hue");
			hueCentre = hue.get("centre").getAsDouble();
			hueSwing = hue.get("swing").getAsDouble();
			huePeriod = hue.get("periodMs").getAsDouble();
			offsets = numbers(hue.getAsJsonArray("offsets"));
			JsonObject facet = k.getAsJsonObject("facet");
			facetS = facet.get("s").getAsDouble() / 100;
			lMin = facet.get("lMin").getAsDouble();
			lMax = facet.get("lMax").getAsDouble();
			facetAlpha = facet.get("alpha").getAsDouble();
			dl = numbers(facet.getAsJsonObject("gradient").getAsJsonArray("dl"));
			JsonArray lid = k.getAsJsonArray("lidFacets");
			lidFacets = new Path2D.Float[lid.size()];
			lidLight = new double[lid.size()];
			lidOffset = new int[lid.size()];
			read(lid, lidFacets, lidLight, lidOffset);
			JsonArray body = k.getAsJsonArray("bodyFacets");
			bodyFacets = new Path2D.Float[body.size()];
			bodyLight = new double[body.size()];
			bodyOffset = new int[body.size()];
			read(body, bodyFacets, bodyLight, bodyOffset);
			base = k.getAsJsonObject("base");
			JsonObject edges = k.getAsJsonObject("edges");
			edgeColour = edges.get("colour").getAsString();
			edgeAlpha = edges.get("alpha").getAsDouble();
			edgeW = edges.get("w").getAsFloat();
			JsonArray inner = k.getAsJsonObject("outline").getAsJsonArray("inner");
			innerW = inner.get(1).getAsDouble();
			innerAlpha = inner.get(2).getAsDouble();
			bands = k.getAsJsonObject("bands");
			lock = k.getAsJsonObject("lock");
			lockPlate = SvgPath.parse(lock.get("plate").getAsString());
			lockGem = SvgPath.parse(lock.get("gem").getAsString());
			core = k.getAsJsonObject("core");
			seam = k.getAsJsonObject("seamBloom");
			JsonObject g = k.getAsJsonObject("glints");
			glints = g.getAsJsonArray("at");
			glintSize = g.get("size").getAsDouble();
			glintShort = g.get("short").getAsDouble();
			glintPeriod = g.get("periodMs").getAsDouble();
			glintGlow = g.get("glowR").getAsDouble();
			sweep = sweepSpec(k.getAsJsonObject("sweep"));
			aura = k.getAsJsonObject("aura");
		}

		private static void read(JsonArray list, Path2D.Float[] paths, double[] light, int[] offset)
		{
			for (int i = 0; i < paths.length; i++)
			{
				JsonObject f = list.get(i).getAsJsonObject();
				paths[i] = polygon(f.getAsJsonArray("p"));
				light[i] = f.get("light").getAsDouble();
				offset[i] = f.get("o").getAsInt();
			}
		}

		double hue(double ms)
		{
			return hueCentre + hueSwing * Math.sin(2 * Math.PI * ms / huePeriod);
		}

		Color facet(int o, double light, double h0, double shift)
		{
			double l = lMin + (lMax - lMin) * light + shift;
			return RewardsArt.hsl(h0 + offsets[Math.floorMod(o, offsets.length)], facetS, Math.max(2, Math.min(95, l)) / 100);
		}

		private void facets(Graphics2D c, Path2D.Float[] paths, double[] light, int[] offset, double h0, Shape clip)
		{
			Shape saved = c.getClip();
			c.clip(clip);
			for (int i = 0; i < paths.length; i++)
			{
				Rectangle2D box = paths[i].getBounds2D();
				Color a = RewardsArt.alpha(facet(offset[i], light[i], h0, dl[0]), facetAlpha);
				Color b = RewardsArt.alpha(facet(offset[i], light[i], h0, dl[1]), facetAlpha);
				c.setPaint(new LinearGradientPaint(new Point2D.Double(box.getMinX(), box.getMinY()), new Point2D.Double(box.getMaxX(), box.getMaxY() + 0.01), new float[]{0f, 1f},
					new Color[]{a, b}));
				c.fill(paths[i]);
			}
			c.setColor(RewardsArt.alpha(hsl(edgeColour, h0), edgeAlpha));
			c.setStroke(new BasicStroke(edgeW, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			for (Path2D.Float p : paths)
			{
				c.draw(p);
			}
			c.setClip(saved);
		}

		void body(Graphics2D c, Shape shape, double h0, boolean reduced)
		{
			c.setPaint(gradient(tokens, base.getAsJsonObject("body"), 0, 0, false));
			c.fill(shape);
			facets(c, bodyFacets, bodyLight, bodyOffset, h0, shape);
			if (!reduced)
			{
				JsonArray at = core.getAsJsonArray("at");
				float r = core.get("r").getAsFloat();
				Color colour = hsl(core.get("colour").getAsString(), h0);
				Shape saved = c.getClip();
				c.clip(shape);
				c.setPaint(new RadialGradientPaint(new Point2D.Double(at.get(0).getAsDouble(), at.get(1).getAsDouble()), r, new float[]{0f, 1f},
					new Color[]{RewardsArt.alpha(colour, core.get("alpha").getAsDouble() * 0.8), RewardsArt.alpha(colour, 0)}));
				c.fill(shape.getBounds2D());
				c.setClip(saved);
			}
		}

		void lid(Graphics2D c, Shape shape, double h0)
		{
			c.setPaint(gradient(tokens, base.getAsJsonObject("lid"), 0, 0, false));
			c.fill(shape);
			facets(c, lidFacets, lidLight, lidOffset, h0, shape);
		}

		Paint lidPaint(double top, double bottom)
		{
			return gradient(tokens, base.getAsJsonObject("lid"), top, bottom, true);
		}

		Paint bandPaint(double top, double bottom)
		{
			return gradient(tokens, bands, top, bottom, true);
		}

		void innerLine(Graphics2D c, Shape shape)
		{
			c.setColor(new Color(255, 255, 255, (int) Math.round(255 * innerAlpha)));
			c.setStroke(new BasicStroke((float) innerW, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			c.draw(shape);
		}

		void lock(Graphics2D c, double h0, boolean reduced, Color ink)
		{
			c.setPaint(gradient(tokens, bands, 22, 36, true));
			c.fill(lockPlate);
			c.setColor(ink);
			c.setStroke(new BasicStroke(0.9f));
			c.draw(lockPlate);
			if (!reduced)
			{
				JsonObject glow = lock.getAsJsonObject("gemGlow");
				float r = glow.get("r").getAsFloat();
				Color colour = hsl(glow.get("colour").getAsString(), h0);
				c.setPaint(new RadialGradientPaint(new Point2D.Double(32, 28), r, new float[]{0f, 1f},
					new Color[]{RewardsArt.alpha(colour, glow.get("alpha").getAsDouble() * 0.8), RewardsArt.alpha(colour, 0)}));
				c.fill(new Ellipse2D.Double(32 - r, 28 - r, 2 * r, 2 * r));
			}
			c.setPaint(new LinearGradientPaint(new Point2D.Double(29, 24), new Point2D.Double(35, 32), new float[]{0f, .35f, 1f},
				new Color[]{Color.WHITE, hsl(lock.get("gemFill").getAsString(), h0), RewardsArt.hsl(h0 + 28, .9, .4)}));
			c.fill(lockGem);
			JsonArray edge = lock.getAsJsonArray("gemEdge");
			c.setColor(RewardsArt.alpha(tokens.paint(edge.get(0)), edge.get(2).getAsDouble()));
			c.setStroke(new BasicStroke(edge.get(1).getAsFloat()));
			c.draw(lockGem);
		}

		void liningFacets(Graphics2D c, Path2D.Float[] facets, double h0)
		{
			double[] lights = {0.35, 0.55, 0.55, 0.35};
			c.setStroke(new BasicStroke(edgeW, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			for (int i = 0; i < facets.length; i++)
			{
				c.setColor(RewardsArt.alpha(facet(i % 3, lights[i % lights.length], h0, 0), 0.9));
				c.fill(facets[i]);
				c.setColor(RewardsArt.alpha(hsl(edgeColour, h0), edgeAlpha));
				c.draw(facets[i]);
			}
		}

		void seam(Graphics2D c, double ms, double h0, double boost, Shape lidShape)
		{
			JsonArray range = seam.getAsJsonArray("alpha");
			double lo = range.get(0).getAsDouble();
			double hi = range.get(1).getAsDouble();
			double pulse = lo + (hi - lo) * (0.5 + 0.5 * Math.sin(2 * Math.PI * seam.get("pulseHz").getAsDouble() * ms / 1000));
			double a = Math.min(1, pulse * (1 + 1.5 * boost)) * 0.8;
			Color colour = hsl(seam.get("colour").getAsString(), h0);
			float w = seam.get("w").getAsFloat();
			Path2D line = path(seam.get("d").getAsString());
			for (int i = 3; i >= 1; i--)
			{
				c.setColor(RewardsArt.alpha(colour, a * 0.22));
				c.setStroke(new BasicStroke(w * (1 + i * 1.6f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
				c.draw(line);
			}
			c.setColor(RewardsArt.alpha(colour, a * 0.45 * 0.6));
			c.setStroke(new BasicStroke(w * 1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			c.draw(lidShape);
			c.setColor(RewardsArt.alpha(Color.WHITE, a));
			c.setStroke(new BasicStroke(w * 0.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			c.draw(line);
		}

		void glints(Graphics2D c, double ms)
		{
			for (JsonElement item : glints)
			{
				JsonArray at = item.getAsJsonArray();
				double i = Math.pow(Math.max(0, Math.sin(2 * Math.PI * (ms / glintPeriod + at.get(2).getAsDouble()))), 3);
				if (i > 0.02)
				{
					RewardsArt.star4(c, at.get(0).getAsDouble(), at.get(1).getAsDouble(), glintSize * i, glintSize * glintShort * i, glintSize * glintGlow * i, Color.WHITE, 1);
				}
			}
		}

		void aura(Graphics2D c, double ms, double h0, boolean front)
		{
			double r = aura.get("r").getAsDouble() * 64;
			if (!front)
			{
				Color colour = hsl(aura.get("colour").getAsString(), h0);
				double a = aura.get("alpha").getAsDouble() * 0.8;
				c.setPaint(new RadialGradientPaint(new Point2D.Double(32, 30), (float) r, new float[]{0f, .45f, 1f},
					new Color[]{RewardsArt.alpha(colour, a), RewardsArt.alpha(colour, a * 0.35), RewardsArt.alpha(colour, 0)}));
				c.fill(new Ellipse2D.Double(32 - r, 30 - r, 2 * r, 2 * r));
			}
			JsonObject motes = aura.getAsJsonObject("motes");
			int n = motes.get("n").getAsInt();
			JsonArray orbit = motes.getAsJsonArray("orbitR");
			double period = motes.get("periodMs").getAsDouble();
			double size = motes.get("sizeU").getAsDouble();
			for (int i = 0; i < n; i++)
			{
				double ang = 2 * Math.PI * (ms / period + i / (double) n);
				boolean behind = Math.sin(ang) < 0;
				if (behind == front)
				{
					continue;
				}
				double mx = 32 + Math.cos(ang) * orbit.get(0).getAsDouble() * 64;
				double my = 30 + Math.sin(ang) * orbit.get(1).getAsDouble() * 64;
				Color colour = RewardsArt.hsl(h0 + 40 * i, .95, .75);
				RewardsArt.star4(c, mx, my, size * 2.2, size * 0.6, size * 4, colour, motes.get("alpha").getAsDouble());
			}
		}

		private static double[] numbers(JsonArray array)
		{
			double[] values = new double[array.size()];
			for (int i = 0; i < values.length; i++)
			{
				values[i] = array.get(i).getAsDouble();
			}
			return values;
		}
	}

	static final class Crest
	{
		private final RewardsTokens tokens;
		final Paint body;
		final Paint lid;
		private final JsonObject spec;
		private final Path2D.Float[] brackets;
		private final Color bracketFill;
		private final float bracketW;
		private final Path2D.Float plate;
		private final Path2D.Float gem;
		private final Path2D.Float lockPlate;
		final double[] sweep;

		Crest(RewardsTokens tokens)
		{
			this.tokens = tokens;
			spec = tokens.at("art", "chest", "goldCrest").getAsJsonObject();
			body = gradient(tokens, spec.getAsJsonObject("body"), 0, 0, false);
			lid = gradient(tokens, spec.getAsJsonObject("lid"), 0, 0, false);
			JsonArray b = spec.getAsJsonArray("cornerBrackets");
			brackets = new Path2D.Float[b.size()];
			for (int i = 0; i < brackets.length; i++)
			{
				brackets[i] = SvgPath.parse(b.get(i).getAsString());
			}
			bracketFill = tokens.paint(spec.get("bracketFill"));
			bracketW = spec.getAsJsonArray("bracketStroke").get(1).getAsFloat();
			JsonObject crest = spec.getAsJsonObject("crest");
			plate = SvgPath.parse(crest.get("plate").getAsString());
			gem = SvgPath.parse(crest.get("gem").getAsString());
			lockPlate = SvgPath.parse(spec.getAsJsonObject("lock").get("plate").getAsString());
			sweep = sweepSpec(spec.getAsJsonObject("sweep"));
		}

		Paint bandPaint(double top, double bottom)
		{
			return gradient(tokens, spec.getAsJsonObject("bands"), top, bottom, true);
		}

		Paint lidPaint(double top, double bottom)
		{
			return gradient(tokens, spec.getAsJsonObject("lid"), top, bottom, true);
		}

		private void line(Graphics2D c, JsonObject line)
		{
			c.setColor(RewardsArt.alpha(tokens.paint(line.get("stroke")), line.get("alpha").getAsDouble()));
			c.setStroke(new BasicStroke(line.get("w").getAsFloat(), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			c.draw(path(line.get("d").getAsString()));
		}

		void plinth(Graphics2D c)
		{
			JsonObject plinth = spec.getAsJsonObject("plinth");
			line(c, plinth);
			line(c, plinth.getAsJsonObject("hi"));
		}

		void arch(Graphics2D c)
		{
			line(c, spec.getAsJsonObject("lidArch"));
		}

		void brackets(Graphics2D c, Color ink)
		{
			for (Path2D.Float bracket : brackets)
			{
				c.setColor(bracketFill);
				c.fill(bracket);
				c.setColor(ink);
				c.setStroke(new BasicStroke(bracketW));
				c.draw(bracket);
			}
		}

		void rimAndCrest(Graphics2D c, Color ink)
		{
			JsonObject rim = spec.getAsJsonObject("rim");
			line(c, rim.getAsJsonObject("shadow"));
			line(c, rim);
			JsonObject crest = spec.getAsJsonObject("crest");
			c.setPaint(gradient(tokens, crest.getAsJsonObject("plateFill"), 0, 0, false));
			c.fill(plate);
			c.setColor(ink);
			c.setStroke(new BasicStroke(crest.getAsJsonArray("plateStroke").get(1).getAsFloat()));
			c.draw(plate);
			c.setPaint(gradient(tokens, crest.getAsJsonObject("gemFill"), 0, 0, false));
			c.fill(gem);
			line(c, crest.getAsJsonObject("gemGlint"));
		}

		void lock(Graphics2D c, Color ink)
		{
			JsonObject lock = spec.getAsJsonObject("lock");
			c.setPaint(gradient(tokens, lock.getAsJsonObject("fill"), 0, 0, false));
			c.fill(lockPlate);
			c.setColor(ink);
			c.setStroke(new BasicStroke(lock.getAsJsonArray("stroke").get(1).getAsFloat()));
			c.draw(lockPlate);
		}
	}
}
