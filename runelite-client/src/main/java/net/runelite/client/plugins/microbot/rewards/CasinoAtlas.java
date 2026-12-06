package net.runelite.client.plugins.microbot.rewards;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.AlphaComposite;
import java.awt.Composite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;

final class CasinoAtlas
{
	static final String DIR = "casino/";
	private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(CasinoAtlas.class);
	static final double USE_2X = 1.05;
	static final double MAX_UPSCALE = 1.25;
	static final String LOADER = "microbot-rewards-art";
	private static volatile CasinoAtlas shared;

	static final class Sprite
	{
		final String key;
		final String page;
		final int[] one;
		final int[] two;
		final double boxW;
		final double boxH;
		final int[] slice;
		final double[] window;
		final double adv;

		Sprite(String key, String page, int[] one, int[] two, double boxW, double boxH, int[] slice, double[] window, double adv)
		{
			this.key = key;
			this.page = page;
			this.one = one;
			this.two = two;
			this.boxW = boxW;
			this.boxH = boxH;
			this.slice = slice;
			this.window = window;
			this.adv = adv;
		}

		double w()
		{
			return one[2];
		}

		double h()
		{
			return one[3];
		}
	}

	private final Map<String, Sprite> sprites;
	private final Map<String, String> files = new HashMap<>();
	private final Map<String, BufferedImage> pages = new ConcurrentHashMap<>();
	private final Map<String, BufferedImage> cut = new ConcurrentHashMap<>();
	private final Map<String, BufferedImage> brand = new ConcurrentHashMap<>();
	private volatile double worstUpscale;
	private volatile String worstKey;
	private volatile boolean failed;
	private volatile boolean blocking = true;
	private final java.util.Set<String> loading = ConcurrentHashMap.newKeySet();
	private final java.util.List<Runnable> listeners = new java.util.concurrent.CopyOnWriteArrayList<>();

	CasinoAtlas(JsonObject index)
	{
		Map<String, Sprite> made = new HashMap<>();
		JsonObject list = index.getAsJsonObject("sprites");
		for (Map.Entry<String, JsonElement> e : list.entrySet())
		{
			JsonObject m = e.getValue().getAsJsonObject();
			JsonArray box = m.getAsJsonArray("box");
			made.put(e.getKey(), new Sprite(e.getKey(), m.get("page").getAsString(), ints(m.getAsJsonArray("1x")), ints(m.getAsJsonArray("2x")),
				box.get(0).getAsDouble(), box.get(1).getAsDouble(), m.has("slice") ? ints(m.getAsJsonArray("slice")) : null,
				m.has("window") ? doubles(m.getAsJsonArray("window")) : null, m.has("adv") ? m.get("adv").getAsDouble() : 0));
		}
		sprites = made;
		JsonObject f = index.getAsJsonObject("files");
		for (Map.Entry<String, JsonElement> e : f.entrySet())
		{
			files.put(e.getKey(), e.getValue().getAsString());
		}
	}

	static CasinoAtlas get()
	{
		CasinoAtlas made = shared;
		if (made == null)
		{
			synchronized (CasinoAtlas.class)
			{
				made = shared;
				if (made == null)
				{
					made = load();
					shared = made;
				}
			}
		}
		return made;
	}

	private static CasinoAtlas load()
	{
		try (InputStream in = CasinoAtlas.class.getResourceAsStream(DIR + "casino-atlas.json"))
		{
			if (in == null)
			{
				throw new IllegalStateException("missing rewards art index");
			}
			try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8))
			{
				return new CasinoAtlas(new JsonParser().parse(reader).getAsJsonObject());
			}
		}
		catch (IOException e)
		{
			throw new IllegalStateException("could not read the rewards art index", e);
		}
	}

	private static int[] ints(JsonArray a)
	{
		int[] out = new int[a.size()];
		for (int i = 0; i < out.length; i++)
		{
			out[i] = (int) Math.round(a.get(i).getAsDouble());
		}
		return out;
	}

	private static double[] doubles(JsonArray a)
	{
		double[] out = new double[a.size()];
		for (int i = 0; i < out.length; i++)
		{
			out[i] = a.get(i).getAsDouble();
		}
		return out;
	}

	Sprite meta(String key)
	{
		return sprites.get(key);
	}

	boolean has(String key)
	{
		return sprites.containsKey(key);
	}

	int size()
	{
		return sprites.size();
	}

	Iterable<String> keys()
	{
		return sprites.keySet();
	}

	boolean pagesLoaded(String page)
	{
		return pages.containsKey(page + "1") && pages.containsKey(page + "2");
	}

	boolean failed()
	{
		return failed;
	}

	boolean usable(String page)
	{
		return failed || pagesLoaded(page);
	}

	void loadAsync(String page)
	{
		if (usable(page) || !loading.add(page))
		{
			return;
		}
		Thread loader = new Thread(() ->
		{
			try
			{
				preload(page);
			}
			finally
			{
				loading.remove(page);
				Runnable[] waiting = listeners.toArray(new Runnable[0]);
				for (Runnable r : waiting)
				{
					r.run();
				}
			}
		}, LOADER);
		loader.setDaemon(true);
		loader.start();
	}

	void blocking(boolean on)
	{
		blocking = on;
	}

	boolean blocking()
	{
		return blocking;
	}

	void onLoaded(Runnable r)
	{
		listeners.add(r);
	}

	void forget(Runnable r)
	{
		listeners.remove(r);
	}

	void preload(String page)
	{
		page(page, 1);
		page(page, 2);
	}

	private BufferedImage page(String page, int k)
	{
		String id = page + k;
		BufferedImage found = pages.get(id);
		if (found != null)
		{
			return found;
		}
		synchronized (pages)
		{
			found = pages.get(id);
			if (found == null)
			{
				String file = files.get(page + "@" + k + "x");
				found = file == null ? null : read(DIR + file);
				if (found == null)
				{
					if (!failed)
					{
						failed = true;
						log.warn("Rewards art page {} could not be read; drawing without it", id);
					}
					return null;
				}
				pages.put(id, found);
			}
			return found;
		}
	}

	static BufferedImage read(String resource)
	{
		try (InputStream in = CasinoAtlas.class.getResourceAsStream(resource))
		{
			return in == null ? null : ImageIO.read(in);
		}
		catch (IOException e)
		{
			return null;
		}
	}

	BufferedImage brand(String name)
	{
		return brand.computeIfAbsent(name, n ->
		{
			BufferedImage raw = read(DIR + "brand/" + n);
			return raw == null ? new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB) : argb(raw);
		});
	}

	private static BufferedImage argb(BufferedImage raw)
	{
		BufferedImage out = new BufferedImage(raw.getWidth(), raw.getHeight(), BufferedImage.TYPE_INT_ARGB_PRE);
		Graphics2D g = out.createGraphics();
		g.drawImage(raw, 0, 0, null);
		g.dispose();
		return out;
	}

	BufferedImage image(Sprite s, int k)
	{
		String id = s.key + "@" + k;
		BufferedImage found = cut.get(id);
		if (found != null)
		{
			return found;
		}
		BufferedImage page = pages.get(s.page + k);
		if (page == null && !blocking && !LOADER.equals(Thread.currentThread().getName()))
		{
			loadAsync(s.page);
			return null;
		}
		if (page == null)
		{
			page = page(s.page, k);
		}
		if (page == null)
		{
			return null;
		}
		int[] r = k == 2 ? s.two : s.one;
		BufferedImage made = argb(page.getSubimage(r[0], r[1], r[2], r[3]));
		cut.put(id, made);
		return made;
	}

	void release()
	{
		cut.clear();
	}

	void releaseAll()
	{
		cut.clear();
		pages.clear();
		brand.clear();
	}

	int cached()
	{
		return cut.size();
	}

	double worstUpscale()
	{
		return worstUpscale;
	}

	String worstKey()
	{
		return worstKey;
	}

	static boolean soft(String key)
	{
		return key.startsWith("glow.") || "reel.shade".equals(key) || "ember".equals(key);
	}

	static double deviceScale(Graphics2D g)
	{
		AffineTransform t = g.getTransform();
		return Math.hypot(t.getScaleX(), t.getShearY());
	}

	static int pick(double device)
	{
		return device > USE_2X ? 2 : 1;
	}

	boolean draw(Graphics2D g, String key, double x, double y, double s)
	{
		return draw(g, key, x, y, s, 1, 0, 1, 1, false);
	}

	boolean draw(Graphics2D g, String key, double x, double y, double s, double alpha)
	{
		return draw(g, key, x, y, s, alpha, 0, 1, 1, false);
	}

	boolean draw(Graphics2D g, String key, double x, double y, double s, double alpha, double rot, double sx, double sy, boolean add)
	{
		Sprite m = sprites.get(key);
		if (m == null || alpha <= 0.003 || s <= 0)
		{
			return m != null;
		}
		double device = s * deviceScale(g) * Math.max(Math.abs(sx), Math.abs(sy));
		int k = pick(device);
		BufferedImage img = image(m, k);
		if (img == null)
		{
			return false;
		}
		int[] r = k == 2 ? m.two : m.one;
		double up = device / k;
		if (up > worstUpscale && !soft(key))
		{
			worstUpscale = up;
			worstKey = key;
		}
		double dw = r[2] / (double) k * s;
		double dh = r[3] / (double) k * s;
		double ox = r[4] / (double) k * s;
		double oy = r[5] / (double) k * s;
		Composite was = g.getComposite();
		AffineTransform at = g.getTransform();
		double a = Math.min(1, alpha);
		if (a < 1)
		{
			g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (a * alphaOf(was))));
		}
		g.translate(x, y);
		if (rot != 0)
		{
			g.rotate(rot);
		}
		if (sx != 1 || sy != 1)
		{
			g.scale(sx, sy);
		}
		Object hint = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.translate(-ox, -oy);
		g.scale(dw / r[2], dh / r[3]);
		g.drawImage(img, 0, 0, null);
		g.setTransform(at);
		if (hint != null)
		{
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, hint);
		}
		g.setComposite(was);
		return true;
	}

	boolean drawGrey(Graphics2D g, String key, double x, double y, double s, double alpha)
	{
		Sprite m = sprites.get(key);
		if (m == null || alpha <= 0.003 || s <= 0)
		{
			return m != null;
		}
		int k = pick(s * deviceScale(g));
		String id = key + "@grey" + k;
		BufferedImage grey = cut.get(id);
		if (grey == null)
		{
			BufferedImage img = image(m, k);
			if (img == null)
			{
				return false;
			}
			grey = greyscale(img);
			cut.put(id, grey);
		}
		int[] r = k == 2 ? m.two : m.one;
		AffineTransform at = g.getTransform();
		Composite was = g.getComposite();
		g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (Math.min(1, alpha) * alphaOf(was))));
		Object hint = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		g.translate(x - r[4] / (double) k * s, y - r[5] / (double) k * s);
		g.scale(s / k, s / k);
		g.drawImage(grey, 0, 0, null);
		g.setTransform(at);
		if (hint != null)
		{
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, hint);
		}
		g.setComposite(was);
		return true;
	}

	static BufferedImage greyscale(BufferedImage src)
	{
		BufferedImage out = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
		for (int yy = 0; yy < src.getHeight(); yy++)
		{
			for (int xx = 0; xx < src.getWidth(); xx++)
			{
				int argb = src.getRGB(xx, yy);
				int l = (int) Math.round(.299 * (argb >> 16 & 255) + .587 * (argb >> 8 & 255) + .114 * (argb & 255));
				out.setRGB(xx, yy, argb & 0xFF000000 | l << 16 | l << 8 | l);
			}
		}
		return out;
	}

	static float alphaOf(Composite c)
	{
		return c instanceof AlphaComposite ? ((AlphaComposite) c).getAlpha() : 1f;
	}

	boolean nine(Graphics2D g, String key, double x, double y, double w, double h, double alpha)
	{
		Sprite m = sprites.get(key);
		if (m == null || m.slice == null)
		{
			return false;
		}
		int k = pick(deviceScale(g));
		BufferedImage img = image(m, k);
		if (img == null)
		{
			return false;
		}
		int[] r = k == 2 ? m.two : m.one;
		int t = m.slice[0];
		int ri = m.slice[1];
		int b = m.slice[2];
		int l = m.slice[3];
		int sw = r[2];
		int sh = r[3];
		int[][] cols = {{0, l * k, 0}, {l * k, sw - l * k - ri * k, 1}, {sw - ri * k, ri * k, 2}};
		int[][] rows = {{0, t * k, 0}, {t * k, sh - t * k - b * k, 1}, {sh - b * k, b * k, 2}};
		double[] dx = {x, x + l, x + w - ri};
		double[] dwv = {l, w - l - ri, ri};
		double[] dy = {y, y + t, y + h - b};
		double[] dhv = {t, h - t - b, b};
		Composite was = g.getComposite();
		if (alpha < 1)
		{
			g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) (alpha * alphaOf(was))));
		}
		Object hint = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		for (int[] c : cols)
		{
			for (int[] rw : rows)
			{
				double ddw = dwv[c[2]];
				double ddh = dhv[rw[2]];
				if (c[1] <= 0 || rw[1] <= 0 || ddw <= 0 || ddh <= 0)
				{
					continue;
				}
				AffineTransform at = g.getTransform();
				g.translate(dx[c[2]], dy[rw[2]]);
				g.scale(ddw / c[1], ddh / rw[1]);
				g.drawImage(img, 0, 0, c[1], rw[1], c[0], rw[0], c[0] + c[1], rw[0] + rw[1], null);
				g.setTransform(at);
			}
		}
		if (hint != null)
		{
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, hint);
		}
		g.setComposite(was);
		return true;
	}
}
