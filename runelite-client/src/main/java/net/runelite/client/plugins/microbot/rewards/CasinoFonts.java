package net.runelite.client.plugins.microbot.rewards;

import java.awt.Font;
import java.awt.FontFormatException;
import java.awt.font.TextAttribute;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

final class CasinoFonts
{
	static final String CINZEL = "fonts/Cinzel-Bold.ttf";
	static final String MEDIUM = "fonts/Montserrat-Medium.ttf";
	static final String BOLD = "fonts/Montserrat-Bold.ttf";
	static final String BLACK = "fonts/Montserrat-Black.ttf";
	private static final Map<String, Font> BASE = new ConcurrentHashMap<>();
	private static final Map<String, Font> SIZED = new ConcurrentHashMap<>();

	private CasinoFonts()
	{
	}

	static String file(boolean serif, int weight)
	{
		if (serif)
		{
			return CINZEL;
		}
		if (weight >= 900)
		{
			return BLACK;
		}
		return weight >= 700 ? BOLD : MEDIUM;
	}

	static Font font(boolean serif, int weight, double size, double letterSpacing)
	{
		String file = file(serif, weight);
		String key = file + "|" + Math.round(size * 100) + "|" + Math.round(letterSpacing * 100);
		Font found = SIZED.get(key);
		if (found != null)
		{
			return found;
		}
		Font made = base(file).deriveFont((float) size);
		if (letterSpacing != 0)
		{
			made = made.deriveFont(Collections.singletonMap(TextAttribute.TRACKING, (float) (letterSpacing / size)));
		}
		SIZED.put(key, made);
		return made;
	}

	static Font base(String file)
	{
		return BASE.computeIfAbsent(file, CasinoFonts::read);
	}

	private static Font read(String file)
	{
		try (InputStream in = CasinoFonts.class.getResourceAsStream(CasinoAtlas.DIR + file))
		{
			if (in == null)
			{
				return new Font(Font.SANS_SERIF, Font.BOLD, 12);
			}
			return Font.createFont(Font.TRUETYPE_FONT, in);
		}
		catch (IOException | FontFormatException e)
		{
			return new Font(Font.SANS_SERIF, Font.BOLD, 12);
		}
	}
}
