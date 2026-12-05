package net.runelite.client.plugins.microbot.rewards;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;

interface GameAssets
{
	GameAssets NONE = new GameAssets()
	{
		@Override
		public BufferedImage sprite(int id)
		{
			return null;
		}

		@Override
		public BufferedImage item(int id)
		{
			return null;
		}

		@Override
		public CacheFont font(int id)
		{
			return null;
		}
	};

	BufferedImage sprite(int id);

	BufferedImage item(int id);

	CacheFont font(int id);

	default boolean sprites(int... ids)
	{
		for (int id : ids)
		{
			if (sprite(id) == null)
			{
				return false;
			}
		}
		return true;
	}

	final class Shipped
	{
		private static final Map<String, BufferedImage> CACHE = new ConcurrentHashMap<>();
		private static final BufferedImage MISSING = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);

		private Shipped()
		{
		}

		static BufferedImage get(String name)
		{
			BufferedImage found = CACHE.computeIfAbsent(name, Shipped::read);
			return found == MISSING ? null : found;
		}

		private static BufferedImage read(String name)
		{
			try (InputStream in = GameAssets.class.getResourceAsStream("osrs/" + name + ".png"))
			{
				if (in == null)
				{
					return MISSING;
				}
				BufferedImage raw = ImageIO.read(in);
				if (raw == null)
				{
					return MISSING;
				}
				BufferedImage argb = new BufferedImage(raw.getWidth(), raw.getHeight(), BufferedImage.TYPE_INT_ARGB);
				argb.getGraphics().drawImage(raw, 0, 0, null);
				return argb;
			}
			catch (IOException e)
			{
				return MISSING;
			}
		}
	}
}
