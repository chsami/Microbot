package net.runelite.client.plugins.microbot.rewards;

import java.awt.image.BufferedImage;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.IndexDataBase;
import net.runelite.api.SpritePixels;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.game.ItemManager;
import net.runelite.client.util.AsyncBufferedImage;

final class ClientAssets implements GameAssets
{
	static final int FONT_INDEX = 13;
	static final int TRIES = 3;

	private final Client client;
	private final ClientThread clientThread;
	private final ItemManager items;
	private final Runnable changed;
	private final Map<Integer, BufferedImage> sprites = new ConcurrentHashMap<>();
	private final Map<Integer, BufferedImage> itemImages = new ConcurrentHashMap<>();
	private final Map<Integer, CacheFont> fonts = new ConcurrentHashMap<>();
	private final Set<String> asked = ConcurrentHashMap.newKeySet();
	private final Map<String, Integer> misses = new ConcurrentHashMap<>();

	ClientAssets(Client client, ClientThread clientThread, ItemManager items, Runnable changed)
	{
		this.client = client;
		this.clientThread = clientThread;
		this.items = items;
		this.changed = changed;
	}

	private boolean ready()
	{
		GameState state = client.getGameState();
		return state != null && state.getState() >= GameState.LOGIN_SCREEN.getState();
	}

	@Override
	public BufferedImage sprite(int id)
	{
		BufferedImage found = sprites.get(id);
		if (found == null && asked.add("s" + id))
		{
			clientThread.invokeLater(() ->
			{
				if (!ready())
				{
					return false;
				}
				BufferedImage made = padded(client.getSprites(client.getIndexSprites(), id, 0), 0);
				if (made != null)
				{
					sprites.put(id, made);
					changed.run();
				}
				else
				{
					missed("s" + id);
				}
				return true;
			});
		}
		return found;
	}

	@Override
	public BufferedImage item(int id)
	{
		BufferedImage found = itemImages.get(id);
		if (found == null && asked.add("i" + id))
		{
			clientThread.invokeLater(() ->
			{
				if (client.getGameState() != GameState.LOGGED_IN && !ready())
				{
					return false;
				}
				AsyncBufferedImage image = items.getImage(id);
				image.onLoaded(() ->
				{
					itemImages.put(id, copy(image));
					changed.run();
				});
				return true;
			});
		}
		return found;
	}

	@Override
	public CacheFont font(int id)
	{
		CacheFont found = fonts.get(id);
		if (found == null && asked.add("f" + id))
		{
			clientThread.invokeLater(() ->
			{
				if (!ready())
				{
					return false;
				}
				CacheFont made = load(id);
				if (made != null)
				{
					fonts.put(id, made);
					changed.run();
				}
				else
				{
					missed("f" + id);
				}
				return true;
			});
		}
		return found;
	}

	private void missed(String key)
	{
		if (misses.merge(key, 1, Integer::sum) < TRIES)
		{
			asked.remove(key);
		}
	}

	private CacheFont load(int id)
	{
		IndexDataBase index = client.getIndex(FONT_INDEX);
		byte[] metrics = index == null ? null : index.loadData(id, 0);
		SpritePixels[] frames = client.getSprites(client.getIndexSprites(), id, 0);
		if (metrics == null || frames == null || frames.length < 256)
		{
			return null;
		}
		CacheFont.Glyph[] glyphs = new CacheFont.Glyph[256];
		for (int i = 0; i < 256; i++)
		{
			SpritePixels p = frames[i];
			if (p == null || p.getWidth() <= 0 || p.getHeight() <= 0)
			{
				continue;
			}
			int[] px = p.getPixels();
			boolean[] on = new boolean[p.getWidth() * p.getHeight()];
			for (int k = 0; k < on.length && k < px.length; k++)
			{
				on[k] = px[k] != 0;
			}
			glyphs[i] = new CacheFont.Glyph(p.getOffsetX(), p.getOffsetY(), p.getWidth(), p.getHeight(), on);
		}
		return CacheFont.fromMetrics(metrics, glyphs);
	}

	static BufferedImage padded(SpritePixels[] frames, int frame)
	{
		if (frames == null || frames.length <= frame || frames[frame] == null)
		{
			return null;
		}
		SpritePixels p = frames[frame];
		int w = Math.max(p.getMaxWidth(), p.getOffsetX() + p.getWidth());
		int h = Math.max(p.getMaxHeight(), p.getOffsetY() + p.getHeight());
		if (w <= 0 || h <= 0)
		{
			return null;
		}
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		int[] px = p.getPixels();
		for (int y = 0; y < p.getHeight(); y++)
		{
			for (int x = 0; x < p.getWidth(); x++)
			{
				int v = px[y * p.getWidth() + x];
				if (v != 0)
				{
					out.setRGB(p.getOffsetX() + x, p.getOffsetY() + y, 0xFF000000 | v);
				}
			}
		}
		return out;
	}

	private static BufferedImage copy(BufferedImage image)
	{
		BufferedImage out = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
		out.getGraphics().drawImage(image, 0, 0, null);
		return out;
	}
}
