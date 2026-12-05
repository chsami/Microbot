package net.runelite.client.plugins.microbot.rewards;

import java.awt.image.BufferedImage;

final class CacheFont
{
	static final class Glyph
	{
		final int x;
		final int y;
		final int w;
		final int h;
		final boolean[] on;

		Glyph(int x, int y, int w, int h, boolean[] on)
		{
			this.x = x;
			this.y = y;
			this.w = w;
			this.h = h;
			this.on = on;
		}
	}

	final int ascent;
	private final int[] advances;
	private final Glyph[] glyphs;

	CacheFont(int ascent, int[] advances, Glyph[] glyphs)
	{
		this.ascent = ascent;
		this.advances = advances;
		this.glyphs = glyphs;
	}

	static CacheFont fromMetrics(byte[] metrics, Glyph[] glyphs)
	{
		if (metrics == null || metrics.length < 257 || glyphs == null || glyphs.length < 256)
		{
			return null;
		}
		int[] advances = new int[256];
		for (int i = 0; i < 256; i++)
		{
			advances[i] = metrics[i] & 255;
		}
		int ascent = metrics.length == 257 ? metrics[256] & 255 : (metrics[256 + 32] & 255) + (metrics[512 + 32] & 255);
		if (ascent <= 0 || ascent > 80 || advances['A'] <= 0)
		{
			return null;
		}
		return new CacheFont(ascent, advances, glyphs);
	}

	static int code(char ch)
	{
		if (ch < 256)
		{
			return ch;
		}
		switch (ch)
		{
			case '’':
			case '‘':
				return '\'';
			case '–':
			case '—':
				return '-';
			case '…':
				return '.';
			default:
				return '?';
		}
	}

	int advance(char ch)
	{
		return advances[code(ch)];
	}

	int width(String text)
	{
		int w = 0;
		for (int i = 0; i < text.length(); i++)
		{
			w += advance(text.charAt(i));
		}
		return w;
	}

	int draw(BufferedImage target, String text, int x, int baseline, int argb)
	{
		int pen = x;
		for (int i = 0; i < text.length(); i++)
		{
			int k = code(text.charAt(i));
			Glyph g = glyphs[k];
			if (g != null)
			{
				int top = baseline - ascent + g.y;
				for (int j = 0; j < g.h; j++)
				{
					for (int c = 0; c < g.w; c++)
					{
						if (g.on[j * g.w + c])
						{
							int px = pen + g.x + c;
							int py = top + j;
							if (px >= 0 && py >= 0 && px < target.getWidth() && py < target.getHeight())
							{
								target.setRGB(px, py, argb);
							}
						}
					}
				}
			}
			pen += advances[k];
		}
		return pen - x;
	}
}
