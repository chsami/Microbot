package net.runelite.client.plugins.microbot.rewards;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

final class PixelArt
{
	static final String RESOURCE = "rewards-osrs-sprites.json";
	static final int OUTLINE = 0xFF000001;
	static final int SHADOW = 0xFF302020;
	private static volatile PixelArt shared;

	enum Pose
	{
		IDLE, CHEER, WOW, WORRIED, SLEEPY, SAD, WAVE;

		static Pose of(String name)
		{
			if (name == null)
			{
				return IDLE;
			}
			try
			{
				return valueOf(name.toUpperCase(Locale.ROOT));
			}
			catch (IllegalArgumentException e)
			{
				return IDLE;
			}
		}
	}

	final RewardsTokens tokens;
	private final JsonObject sprites;
	private final Map<String, BufferedImage> cache = new ConcurrentHashMap<>();
	private final Map<String, Map<Character, Integer>> colorways = new ConcurrentHashMap<>();

	PixelArt(RewardsTokens tokens, JsonObject sprites)
	{
		this.tokens = tokens;
		this.sprites = sprites;
	}

	static PixelArt get()
	{
		PixelArt made = shared;
		if (made == null)
		{
			synchronized (PixelArt.class)
			{
				made = shared;
				if (made == null)
				{
					made = new PixelArt(RewardsTokens.get(), load());
					shared = made;
				}
			}
		}
		return made;
	}

	static JsonObject load()
	{
		try (InputStream in = PixelArt.class.getResourceAsStream(RESOURCE))
		{
			if (in == null)
			{
				throw new IllegalStateException("missing " + RESOURCE);
			}
			try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8))
			{
				return new JsonParser().parse(reader).getAsJsonObject();
			}
		}
		catch (IOException e)
		{
			throw new IllegalStateException("could not read " + RESOURCE, e);
		}
	}

	String version()
	{
		return sprites.get("version").getAsString();
	}

	static String flameTier(int streak)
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
		return streak < 365 ? "azure" : "prismatic";
	}

	BufferedImage flame(String tier, int size, double ms)
	{
		String shape = flameShape(size);
		JsonObject palettes = obj(sprites, "flame", "palettes");
		String key = tier == null || !palettes.has(tier) ? "blaze" : tier;
		JsonElement found = palettes.get(key);
		int step = 0;
		JsonObject palette;
		if (found.isJsonArray())
		{
			JsonArray cycle = found.getAsJsonArray();
			double stepMs = num(sprites, 500, "flame", "prismaticStepMs");
			step = (int) Math.floorMod((long) Math.floor(ms / stepMs), cycle.size());
			palette = cycle.get(step).getAsJsonObject();
		}
		else
		{
			palette = found.getAsJsonObject();
		}
		JsonObject sprite = obj(sprites, "flame", "shapes", shape);
		return image("flame:" + shape + ":" + key + ":" + step, sprite, palette(palette));
	}

	private String flameShape(int size)
	{
		JsonObject shapes = obj(sprites, "flame", "shapes");
		String best = null;
		for (String k : shapes.keySet())
		{
			if (Integer.parseInt(k) <= size && (best == null || Integer.parseInt(k) > Integer.parseInt(best)))
			{
				best = k;
			}
		}
		return best == null ? "12" : best;
	}

	BufferedImage prism(long amount)
	{
		String stage = amount >= 25 ? "25+" : amount >= 5 ? "5-24" : amount >= 2 ? "2-4" : "1";
		return image("prism:" + stage, obj(sprites, "prism", "stages", stage), palette(obj(sprites, "prism", "palette")));
	}

	BufferedImage spark()
	{
		return image("spark", obj(sprites, "spark", "sprite"), palette(obj(sprites, "spark", "palette")));
	}

	BufferedImage freeze()
	{
		return image("freeze", obj(sprites, "freeze", "sprite"), palette(obj(sprites, "freeze", "palette")));
	}

	BufferedImage casket(String tier, int k)
	{
		JsonObject palettes = obj(sprites, "casket", "palettes");
		String key = tier == null || !palettes.has(tier) ? "wooden" : tier;
		String size = String.valueOf(Math.max(1, Math.min(3, k)));
		return image("casket:" + key + ":" + size, obj(sprites, "casket", "sizes", size), palette(palettes.getAsJsonObject(key)));
	}

	BufferedImage kite(String metal, int k)
	{
		JsonObject palettes = obj(sprites, "kite", "palettes");
		String key = metal == null || !palettes.has(metal) ? "bronze" : metal;
		String size = String.valueOf(Math.max(1, Math.min(3, k)));
		return image("kite:" + key + ":" + size, obj(sprites, "kite", "sizes", size), palette(palettes.getAsJsonObject(key)));
	}

	BufferedImage medallion(String family, String metal, int size, boolean locked)
	{
		JsonObject maps = obj(sprites, "medallion", "family", String.valueOf(size >= 64 ? 64 : 32));
		String key = family != null && maps.has(family) ? family : maps.keySet().iterator().next();
		JsonObject palette = locked ? obj(sprites, "medallion", "lockedPalette") : obj(sprites, "medallion", "metalPalettes", metalKey(metal));
		return image("medal:" + key + ":" + metalKey(metal) + ":" + locked + ":" + size, maps.getAsJsonObject(key), palette(palette));
	}

	BufferedImage monthMedallion(String badge, int size)
	{
		String px = size >= 64 ? "64" : size >= 32 ? "32" : "16";
		JsonObject maps = obj(sprites, "medallion", "month", px);
		String key = badge != null && maps.has(badge) ? badge : "frost";
		Map<Character, Integer> palette = palette(obj(sprites, "medallion", "metalPalettes", "steel"));
		JsonObject ring = obj(sprites, "medallion", "monthRing", key);
		if (ring != null)
		{
			palette.put('L', argb(ring.get("light").getAsString()));
			palette.put('M', argb(ring.get("base").getAsString()));
			palette.put('D', argb(ring.get("dark").getAsString()));
		}
		return image("month:" + key + ":" + px, maps.getAsJsonObject(key), palette);
	}

	Color monthLight(String badge)
	{
		JsonObject ring = badge == null ? null : obj(sprites, "medallion", "monthRing", badge);
		return ring == null ? null : new Color(argb(ring.get("light").getAsString()), true);
	}

	String metalKey(String metal)
	{
		JsonObject palettes = obj(sprites, "medallion", "metalPalettes");
		return metal != null && palettes.has(metal) ? metal : "bronze";
	}

	String tierMetal(int tier)
	{
		JsonElement metals = tokens.at("achievementTierMetal");
		if (metals == null || !metals.isJsonArray() || metals.getAsJsonArray().size() == 0)
		{
			return "bronze";
		}
		JsonArray list = metals.getAsJsonArray();
		return list.get(Math.max(0, Math.min(list.size() - 1, tier - 1))).getAsString();
	}

	int twinkleFrames()
	{
		return arr(sprites, "twinkle", "frames").size();
	}

	BufferedImage twinkle(int frame, String theme)
	{
		JsonArray frames = arr(sprites, "twinkle", "frames");
		int index = Math.max(0, Math.min(frames.size() - 1, frame));
		Map<Character, Integer> palette = palette(obj(sprites, "twinkle", "palette"));
		String themeKey = theme == null ? "classic" : theme.replaceFirst("^theme_", "");
		JsonElement tint = tokens.at("osrs", "cosmetics", "themes", themeKey);
		if (tint != null && tint.isJsonObject())
		{
			for (String k : tint.getAsJsonObject().keySet())
			{
				String value = tint.getAsJsonObject().get(k).getAsString();
				if (k.length() == 1 && value.startsWith("#"))
				{
					palette.put(k.charAt(0), argb(value));
				}
			}
		}
		return image("twinkle:" + index + ":" + themeKey, frames.get(index).getAsJsonObject(), palette);
	}

	int twinkleMs()
	{
		return (int) num(sprites, 120, "twinkle", "frameMs");
	}

	BufferedImage bit(Pose pose, int size, String colorway, JsonObject bitColor)
	{
		String px = size >= 64 ? "64" : "32";
		JsonObject maps = (JsonObject) tokens.at("osrs", "bit", "maps", px);
		String poseKey = pose.name().toLowerCase(Locale.ROOT);
		if (!maps.has(poseKey))
		{
			poseKey = "idle";
		}
		String way = colorwayKey(colorway, bitColor);
		Map<Character, Integer> palette = colorways.computeIfAbsent(way, k -> bitPalette(colorway(k, bitColor)));
		JsonObject sprite = new JsonObject();
		sprite.add("rows", maps.get(poseKey));
		return image("bit:" + px + ":" + poseKey + ":" + way, sprite, palette);
	}

	String colorwayKey(String key, JsonObject bitColor)
	{
		JsonObject known = (JsonObject) tokens.at("osrs", "bit", "colorways");
		if (key != null && known.has(key))
		{
			return key;
		}
		if (bitColor != null && key != null)
		{
			return "custom:" + key;
		}
		return "classic";
	}

	private JsonObject colorway(String key, JsonObject bitColor)
	{
		JsonObject known = (JsonObject) tokens.at("osrs", "bit", "colorways");
		if (known.has(key))
		{
			return known.getAsJsonObject(key);
		}
		JsonObject snapped = new JsonObject();
		JsonArray body = new JsonArray();
		JsonArray given = bitColor.has("body") && bitColor.get("body").isJsonArray() ? bitColor.getAsJsonArray("body") : known.getAsJsonObject("classic").getAsJsonArray("body");
		for (JsonElement c : given)
		{
			body.add(snapHex(c.getAsString()));
		}
		snapped.add("body", body);
		JsonObject classic = known.getAsJsonObject("classic");
		for (String part : new String[]{"feet", "visor", "eyes", "cheeks", "antenna", "tip"})
		{
			String value = bitColor.has(part) && bitColor.get(part).isJsonPrimitive() ? bitColor.get(part).getAsString() : classic.get(part).getAsString();
			snapped.addProperty(part, snapHex(value));
		}
		return snapped;
	}

	static String snapHex(String value)
	{
		Color c = RewardsTokens.parse(value);
		int rgb = snap(c.getRGB() & 0xFFFFFF);
		String hex = String.format(Locale.ROOT, "#%06X", rgb);
		if (c.getAlpha() < 255)
		{
			return String.format(Locale.ROOT, "rgba(%d,%d,%d,%s)", (rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255, c.getAlpha() / 255.0);
		}
		return hex;
	}

	static int snap(int rgb)
	{
		int r = (rgb >> 16) & 255;
		int g = (rgb >> 8) & 255;
		int b = rgb & 255;
		long best = Long.MAX_VALUE;
		int found = rgb;
		for (int h = 0; h < 64; h++)
		{
			for (int s = 0; s < 8; s++)
			{
				for (int l = 0; l < 128; l++)
				{
					int c = jagexRgb((h << 10) | (s << 7) | l);
					int dr = ((c >> 16) & 255) - r;
					int dg = ((c >> 8) & 255) - g;
					int db = (c & 255) - b;
					long d = (long) dr * dr + (long) dg * dg + (long) db * db;
					if (d < best)
					{
						best = d;
						found = c;
					}
				}
			}
		}
		return found;
	}

	static int jagexRgb(int hsl)
	{
		double hue = ((hsl >> 10) & 63) / 64.0 + 0.5 / 64;
		double sat = ((hsl >> 7) & 7) / 8.0 + 0.5 / 8;
		double lum = (hsl & 127) / 128.0;
		double chroma = (1 - Math.abs(2 * lum - 1)) * sat;
		double x = chroma * (1 - Math.abs((hue * 6) % 2 - 1));
		double light = lum - chroma / 2;
		double r = light;
		double g = light;
		double b = light;
		int k = (int) (hue * 6);
		switch (k)
		{
			case 0:
				r += chroma;
				g += x;
				break;
			case 1:
				g += chroma;
				r += x;
				break;
			case 2:
				g += chroma;
				b += x;
				break;
			case 3:
				b += chroma;
				g += x;
				break;
			case 4:
				b += chroma;
				r += x;
				break;
			default:
				r += chroma;
				b += x;
		}
		return (channel(r) << 16) | (channel(g) << 8) | channel(b);
	}

	private static int channel(double c)
	{
		int v = (int) (c * 256);
		v = (int) (Math.pow(v / 256.0, 0.6) * 256);
		return Math.max(0, Math.min(255, v));
	}

	private Map<Character, Integer> bitPalette(JsonObject way)
	{
		JsonArray body = way.getAsJsonArray("body");
		int l = argb(body.get(0).getAsString());
		int d = argb(body.get(1).getAsString());
		int m = mix(l, d, 0.5);
		Color cheeks = RewardsTokens.parse(way.get("cheeks").getAsString());
		int c = mix(m, cheeks.getRGB() | 0xFF000000, cheeks.getAlpha() / 255.0);
		int v = argb(way.get("visor").getAsString());
		int e = argb(way.get("eyes").getAsString());
		int t = argb(way.get("tip").getAsString());
		int f = argb(way.get("feet").getAsString());
		Map<Character, Integer> p = new HashMap<>();
		p.put('L', l);
		p.put('M', m);
		p.put('D', d);
		p.put('F', f);
		p.put('f', mix(f, 0xFF000000, 0.35));
		p.put('V', v);
		p.put('v', mix(v, e, 0.28));
		p.put('E', e);
		p.put('e', mix(e, 0xFFFFFFFF, 0.65));
		p.put('C', c);
		p.put('A', argb(way.get("antenna").getAsString()));
		p.put('T', t);
		p.put('t', mix(t, 0xFFFFFFFF, 0.6));
		p.put('Z', 0xFFFFFFFF);
		p.put('a', 0xFFFFB020);
		p.put('g', 0xFF5B6270);
		p.put('G', 0xFF8C92A0);
		p.put('o', OUTLINE);
		p.put('s', SHADOW);
		return p;
	}

	BufferedImage profileFrame(String frameKey, Pose pose, String colorway, JsonObject bitColor, BufferedImage slot)
	{
		String key = frameKey == null ? "none" : frameKey;
		String way = colorwayKey(colorway, bitColor);
		String cacheKey = "profile:" + key + ":" + pose + ":" + way + ":" + (slot != null);
		BufferedImage found = cache.get(cacheKey);
		if (found != null)
		{
			return found;
		}
		JsonObject sprite = obj(sprites, "profileFrame", "sprite");
		Map<Character, Integer> palette = frameRamp(key);
		BufferedImage frame = decode(sprite.getAsJsonArray("rows"), palette);
		int[] slotRect = ints(arr(sprites, "profileFrame", "avatarSlot"));
		Graphics2D g = frame.createGraphics();
		if (slot != null)
		{
			g.setClip(slotRect[0], slotRect[1], slotRect[2], slotRect[3]);
			for (int y = slotRect[1]; y < slotRect[1] + slotRect[3]; y += slot.getHeight())
			{
				for (int x = slotRect[0]; x < slotRect[0] + slotRect[2]; x += slot.getWidth())
				{
					g.drawImage(slot, x, y, null);
				}
			}
			g.setClip(null);
		}
		else
		{
			g.setColor(new Color(0x3E3529));
			g.fillRect(slotRect[0], slotRect[1], slotRect[2], slotRect[3]);
		}
		g.drawImage(bit(pose, 32, colorway, bitColor), slotRect[0] + 2, slotRect[1], null);
		if (key.startsWith("frame_season_"))
		{
			BufferedImage kite = kite("dragon", 1);
			g.drawImage(kite, 32, 27, 32 + 16, 27 + 16, 4, 0, 32, 28, null);
		}
		else if (key.startsWith("frame_month_"))
		{
			String badge = key.substring("frame_month_".length()).replace("_holder", "");
			g.drawImage(monthMedallion(badge, 16), 31, 27, null);
		}
		else if (key.equals("frame_ember") || key.equals("frame_century") || key.equals("frame_prismatic"))
		{
			BufferedImage flame = flame(key.equals("frame_century") ? "azure" : key.equals("frame_prismatic") ? "prismatic" : "blaze", 12, 0);
			g.drawImage(flame, 19, -1, null);
		}
		g.dispose();
		BufferedImage done = withOutline(frame);
		cache.put(cacheKey, done);
		return done;
	}

	Map<Character, Integer> frameRamp(String key)
	{
		String light = "#5A5245";
		String base = "#3E3529";
		String dark = "#2A241C";
		JsonObject metal = (JsonObject) tokens.at("osrs", "metal");
		JsonObject flames = obj(sprites, "flame", "palettes");
		JsonObject rings = obj(sprites, "medallion", "monthRing");
		String name = key.replaceFirst("^frame_", "").replace("_holder", "");
		if (key.startsWith("frame_season_") || name.equals("dragon"))
		{
			JsonObject m = metal.getAsJsonObject("dragon");
			light = m.get("light").getAsString();
			base = m.get("base").getAsString();
			dark = m.get("dark").getAsString();
		}
		else if (key.startsWith("frame_month_") || rings.has(name))
		{
			JsonObject r = rings.getAsJsonObject(key.startsWith("frame_month_") ? name.substring("month_".length()) : name);
			if (r != null)
			{
				light = r.get("light").getAsString();
				base = r.get("base").getAsString();
				dark = r.get("dark").getAsString();
			}
		}
		else if (name.equals("gilded"))
		{
			JsonObject m = metal.getAsJsonObject("prismatic");
			light = m.get("light").getAsString();
			base = m.get("base").getAsString();
			dark = m.get("dark").getAsString();
		}
		else if (name.equals("century") || name.equals("prismatic") || flames.has(name) && flames.get(name).isJsonObject())
		{
			JsonElement f = flames.get(name.equals("century") ? "azure" : name);
			JsonObject p = f.isJsonArray() ? f.getAsJsonArray().get(0).getAsJsonObject() : f.getAsJsonObject();
			light = p.get("L").getAsString();
			base = p.get("M").getAsString();
			dark = p.get("D").getAsString();
		}
		else if (metal.has(name))
		{
			JsonObject m = metal.getAsJsonObject(name);
			light = m.get("light").getAsString();
			base = m.get("base").getAsString();
			dark = m.get("dark").getAsString();
		}
		Map<Character, Integer> p = new HashMap<>();
		p.put('L', argb(light));
		p.put('M', argb(base));
		p.put('D', argb(dark));
		p.put('R', argb(light));
		p.put('W', 0xFFFFFFFF);
		p.put('o', OUTLINE);
		p.put('s', SHADOW);
		return p;
	}

	static BufferedImage withOutline(BufferedImage image)
	{
		int w = image.getWidth() + 2;
		int h = image.getHeight() + 2;
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = out.createGraphics();
		g.drawImage(image, 1, 1, null);
		g.dispose();
		boolean[] on = new boolean[w * h];
		for (int y = 0; y < h; y++)
		{
			for (int x = 0; x < w; x++)
			{
				on[y * w + x] = (out.getRGB(x, y) >>> 24) != 0;
			}
		}
		for (int y = 0; y < h; y++)
		{
			for (int x = 0; x < w; x++)
			{
				if (!on[y * w + x] && (x > 0 && on[y * w + x - 1] || x < w - 1 && on[y * w + x + 1] || y > 0 && on[(y - 1) * w + x] || y < h - 1 && on[(y + 1) * w + x]))
				{
					out.setRGB(x, y, OUTLINE);
				}
			}
		}
		return out;
	}

	static BufferedImage outlined(BufferedImage image, int argb)
	{
		int w = image.getWidth() + 2;
		int h = image.getHeight() + 2;
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < h; y++)
		{
			for (int x = 0; x < w; x++)
			{
				int sx = x - 1;
				int sy = y - 1;
				if (opaque(image, sx, sy))
				{
					out.setRGB(x, y, image.getRGB(sx, sy));
				}
				else if (opaque(image, sx - 1, sy) || opaque(image, sx + 1, sy) || opaque(image, sx, sy - 1) || opaque(image, sx, sy + 1))
				{
					out.setRGB(x, y, argb);
				}
			}
		}
		return out;
	}

	private static boolean opaque(BufferedImage image, int x, int y)
	{
		return x >= 0 && y >= 0 && x < image.getWidth() && y < image.getHeight() && (image.getRGB(x, y) >>> 24) != 0;
	}

	static BufferedImage scale(BufferedImage image, int k)
	{
		if (k <= 1)
		{
			return image;
		}
		BufferedImage out = new BufferedImage(image.getWidth() * k, image.getHeight() * k, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < out.getHeight(); y++)
		{
			for (int x = 0; x < out.getWidth(); x++)
			{
				out.setRGB(x, y, image.getRGB(x / k, y / k));
			}
		}
		return out;
	}

	private BufferedImage image(String key, JsonObject sprite, Map<Character, Integer> palette)
	{
		return cache.computeIfAbsent(key, k -> decode(sprite.getAsJsonArray("rows"), palette));
	}

	static BufferedImage decode(JsonArray rows, Map<Character, Integer> palette)
	{
		int h = rows.size();
		int w = 0;
		for (JsonElement row : rows)
		{
			w = Math.max(w, row.getAsString().length());
		}
		BufferedImage out = new BufferedImage(Math.max(1, w), Math.max(1, h), BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < h; y++)
		{
			String row = rows.get(y).getAsString();
			for (int x = 0; x < row.length(); x++)
			{
				char ch = row.charAt(x);
				if (ch == '.')
				{
					continue;
				}
				Integer c = ch == 'o' ? Integer.valueOf(OUTLINE) : ch == 's' ? Integer.valueOf(SHADOW) : palette.get(ch);
				if (c != null)
				{
					out.setRGB(x, y, c);
				}
			}
		}
		return out;
	}

	private static Map<Character, Integer> palette(JsonObject colours)
	{
		Map<Character, Integer> p = new HashMap<>();
		if (colours == null)
		{
			return p;
		}
		for (String k : colours.keySet())
		{
			JsonElement v = colours.get(k);
			if (k.length() == 1 && v.isJsonPrimitive() && v.getAsString().startsWith("#"))
			{
				p.put(k.charAt(0), argb(v.getAsString()));
			}
		}
		p.put('o', OUTLINE);
		p.put('s', SHADOW);
		return p;
	}

	static int argb(String hex)
	{
		return RewardsTokens.parse(hex).getRGB() | 0xFF000000;
	}

	static int mix(int a, int b, double t)
	{
		int r = (int) Math.round(((a >> 16) & 255) + (((b >> 16) & 255) - ((a >> 16) & 255)) * t);
		int g = (int) Math.round(((a >> 8) & 255) + (((b >> 8) & 255) - ((a >> 8) & 255)) * t);
		int bl = (int) Math.round((a & 255) + ((b & 255) - (a & 255)) * t);
		return 0xFF000000 | (r << 16) | (g << 8) | bl;
	}

	private static JsonObject obj(JsonObject root, String... path)
	{
		JsonElement at = root;
		for (String step : path)
		{
			if (at == null || !at.isJsonObject())
			{
				return null;
			}
			at = at.getAsJsonObject().get(step);
		}
		return at != null && at.isJsonObject() ? at.getAsJsonObject() : null;
	}

	private static JsonArray arr(JsonObject root, String... path)
	{
		JsonElement at = root;
		for (String step : path)
		{
			at = at.getAsJsonObject().get(step);
		}
		return at.getAsJsonArray();
	}

	private static double num(JsonObject root, double fallback, String... path)
	{
		JsonElement at = root;
		for (String step : path)
		{
			if (at == null || !at.isJsonObject())
			{
				return fallback;
			}
			at = at.getAsJsonObject().get(step);
		}
		return at != null && at.isJsonPrimitive() ? at.getAsDouble() : fallback;
	}

	private static int[] ints(JsonArray array)
	{
		int[] out = new int[array.size()];
		for (int i = 0; i < out.length; i++)
		{
			out[i] = array.get(i).getAsInt();
		}
		return out;
	}
}
