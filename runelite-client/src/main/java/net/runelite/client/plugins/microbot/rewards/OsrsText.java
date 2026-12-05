package net.runelite.client.plugins.microbot.rewards;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.runelite.client.ui.FontManager;

final class OsrsText
{
	enum Face
	{
		P11(494), P12(495), B12(496), QUILL8(497), QUILL_MED(645), QUILL_CAPS(646);

		final int id;

		Face(int id)
		{
			this.id = id;
		}
	}

	enum Align
	{
		LEFT, CENTER, RIGHT
	}

	static final class Run
	{
		final String text;
		final Color colour;
		final Color underline;

		Run(String text, Color colour, Color underline)
		{
			this.text = text;
			this.colour = colour;
			this.underline = underline;
		}
	}

	private static final class Rendered
	{
		final BufferedImage image;
		final int baseline;
		final int width;
		final int pad;

		Rendered(BufferedImage image, int baseline, int width, int pad)
		{
			this.image = image;
			this.baseline = baseline;
			this.width = width;
			this.pad = pad;
		}
	}

	private final GameAssets assets;
	private final Map<String, Rendered> cache = new LinkedHashMap<String, Rendered>(64, 0.75f, true)
	{
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, Rendered> eldest)
		{
			return size() > 256;
		}
	};
	private final BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);

	OsrsText(GameAssets assets)
	{
		this.assets = assets == null ? GameAssets.NONE : assets;
	}

	static List<Run> runs(String text, Color colour)
	{
		List<Run> out = new ArrayList<>();
		Color current = colour;
		Color under = null;
		StringBuilder buf = new StringBuilder();
		int i = 0;
		while (i < text.length())
		{
			char ch = text.charAt(i);
			int close = ch == '<' ? text.indexOf('>', i) : -1;
			if (close > i)
			{
				String tag = text.substring(i + 1, close);
				Color next = current;
				Color nextUnder = under;
				boolean known = true;
				if (tag.startsWith("col="))
				{
					next = hex(tag.substring(4), current);
				}
				else if (tag.equals("/col"))
				{
					next = colour;
				}
				else if (tag.startsWith("u="))
				{
					nextUnder = hex(tag.substring(2), current);
				}
				else if (tag.equals("/u"))
				{
					nextUnder = null;
				}
				else
				{
					known = false;
				}
				if (known)
				{
					if (buf.length() > 0)
					{
						out.add(new Run(buf.toString(), current, under));
						buf.setLength(0);
					}
					current = next;
					under = nextUnder;
					i = close + 1;
					continue;
				}
			}
			buf.append(ch);
			i++;
		}
		if (buf.length() > 0)
		{
			out.add(new Run(buf.toString(), current, under));
		}
		return out;
	}

	static String plain(String text)
	{
		StringBuilder b = new StringBuilder();
		for (Run r : runs(text, Color.WHITE))
		{
			b.append(r.text);
		}
		return b.toString();
	}

	private static Color hex(String value, Color fallback)
	{
		try
		{
			return new Color(Integer.parseInt(value.trim(), 16));
		}
		catch (NumberFormatException e)
		{
			return fallback;
		}
	}

	static Font ttf(Face face)
	{
		switch (face)
		{
			case P11:
				return FontManager.getRunescapeSmallFont();
			case P12:
				return FontManager.getRunescapeFont();
			default:
				return FontManager.getRunescapeBoldFont();
		}
	}

	static int ttfScale(Face face)
	{
		return face == Face.QUILL_CAPS ? 3 : 1;
	}

	CacheFont cacheFont(Face face)
	{
		return face == Face.QUILL8 || face == Face.QUILL_MED || face == Face.QUILL_CAPS ? assets.font(face.id) : null;
	}

	synchronized int width(String text, Face face)
	{
		CacheFont font = cacheFont(face);
		String shown = plain(text);
		if (font != null)
		{
			return font.width(shown);
		}
		Graphics2D g = probe.createGraphics();
		FontMetrics fm = g.getFontMetrics(ttf(face));
		int w = fm.stringWidth(shown) * ttfScale(face);
		g.dispose();
		return w;
	}

	int draw(Graphics2D g, String text, int x, int baseline, Face face, Color colour, Color shadow, Align align)
	{
		Rendered r = render(text, face, colour, shadow);
		int left = align == Align.CENTER ? x - r.width / 2 : align == Align.RIGHT ? x - r.width : x;
		g.drawImage(r.image, left - r.pad, baseline - r.baseline, null);
		return r.width;
	}

	String fit(String text, Face face, int max)
	{
		if (width(text, face) <= max)
		{
			return text;
		}
		String shown = plain(text);
		while (shown.length() > 1 && width(shown + "...", face) > max)
		{
			shown = shown.substring(0, shown.length() - 1);
		}
		return shown.trim() + "...";
	}

	List<String> wrap(String text, Face face, int max, int lines)
	{
		List<String> out = new ArrayList<>();
		if (width(text, face) <= max)
		{
			out.add(text);
			return out;
		}
		String[] words = plain(text).split(" ");
		StringBuilder line = new StringBuilder();
		int i = 0;
		while (i < words.length && out.size() < lines - 1)
		{
			String next = line.length() == 0 ? words[i] : line + " " + words[i];
			if (width(next, face) > max && line.length() > 0)
			{
				out.add(line.toString());
				line.setLength(0);
				continue;
			}
			line.setLength(0);
			line.append(next);
			i++;
		}
		StringBuilder rest = new StringBuilder(line);
		for (; i < words.length; i++)
		{
			rest.append(rest.length() == 0 ? "" : " ").append(words[i]);
		}
		if (rest.length() > 0)
		{
			out.add(fit(rest.toString(), face, max));
		}
		return out;
	}

	private synchronized Rendered render(String text, Face face, Color colour, Color shadow)
	{
		CacheFont font = cacheFont(face);
		String key = face + "|" + (font != null) + "|" + colour.getRGB() + "|" + (shadow == null ? "-" : shadow.getRGB()) + "|" + text;
		Rendered found = cache.get(key);
		if (found != null)
		{
			return found;
		}
		List<Run> runs = runs(text, colour);
		Rendered made = font != null ? cached(font, runs, shadow) : truetype(face, runs, shadow);
		cache.put(key, made);
		return made;
	}

	private static Rendered cached(CacheFont font, List<Run> runs, Color shadow)
	{
		int width = 0;
		for (Run r : runs)
		{
			width += font.width(r.text);
		}
		int baseline = font.ascent + 1;
		BufferedImage image = new BufferedImage(Math.max(1, width + 3), font.ascent * 2 + 4, BufferedImage.TYPE_INT_ARGB);
		for (int pass = shadow == null ? 1 : 0; pass < 2; pass++)
		{
			int off = pass == 0 ? 1 : 0;
			int pen = 1;
			for (Run r : runs)
			{
				int argb = (pass == 0 ? shadow : r.colour).getRGB() | 0xFF000000;
				int w = font.draw(image, r.text, pen + off, baseline + off, argb);
				if (r.underline != null)
				{
					int u = (pass == 0 ? shadow : r.underline).getRGB() | 0xFF000000;
					for (int i = 0; i < w; i++)
					{
						image.setRGB(pen + off + i, baseline + 1 + off, u);
					}
				}
				pen += w;
			}
		}
		return new Rendered(image, baseline, width, 1);
	}

	private Rendered truetype(Face face, List<Run> runs, Color shadow)
	{
		Font f = ttf(face);
		Graphics2D p = probe.createGraphics();
		FontMetrics fm = p.getFontMetrics(f);
		p.dispose();
		int width = 0;
		for (Run r : runs)
		{
			width += fm.stringWidth(r.text);
		}
		int ascent = fm.getAscent();
		int height = ascent + fm.getDescent() + 4;
		int baseline = ascent + 1;
		BufferedImage image = new BufferedImage(Math.max(1, width + 3), height, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
		g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_OFF);
		g.setFont(f);
		for (int pass = shadow == null ? 1 : 0; pass < 2; pass++)
		{
			int off = pass == 0 ? 1 : 0;
			int pen = 1;
			for (Run r : runs)
			{
				g.setColor(pass == 0 ? shadow : r.colour);
				g.drawString(r.text, pen + off, baseline + off);
				int w = fm.stringWidth(r.text);
				if (r.underline != null)
				{
					g.setColor(pass == 0 ? shadow : r.underline);
					g.fillRect(pen + off, baseline + 1 + off, w, 1);
				}
				pen += w;
			}
		}
		g.dispose();
		int k = ttfScale(face);
		return new Rendered(PixelArt.scale(image, k), baseline * k, width * k, k);
	}
}
