package net.runelite.client.plugins.microbot.rewards;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.Color;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class RewardsTokens
{
	static final String RESOURCE = "rewards-tokens.json";
	private static final Pattern RGBA = Pattern.compile("rgba\\(\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,\\s*(\\d+)\\s*,\\s*([0-9.]+)\\s*\\)");
	private static volatile RewardsTokens shared;

	private final JsonObject root;

	RewardsTokens(JsonObject root)
	{
		this.root = root;
	}

	public static RewardsTokens get()
	{
		RewardsTokens made = shared;
		if (made == null)
		{
			synchronized (RewardsTokens.class)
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

	static RewardsTokens load()
	{
		try (InputStream in = RewardsTokens.class.getResourceAsStream(RESOURCE))
		{
			if (in == null)
			{
				throw new IllegalStateException("missing " + RESOURCE);
			}
			try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8))
			{
				return new RewardsTokens(new JsonParser().parse(reader).getAsJsonObject());
			}
		}
		catch (IOException e)
		{
			throw new IllegalStateException("could not read " + RESOURCE, e);
		}
	}

	public String version()
	{
		return root.get("version").getAsString();
	}

	public Color color(String name)
	{
		return parse(root.getAsJsonObject("color").get(name).getAsString());
	}

	public Color[] flame(String tier)
	{
		JsonElement value = root.getAsJsonObject("flame").get(tier);
		if (value == null || !value.isJsonArray())
		{
			return null;
		}
		return colors(value.getAsJsonArray());
	}

	public Color rarity(String rarity)
	{
		JsonElement value = root.getAsJsonObject("rarity").get(rarity == null ? "common" : rarity);
		return parse(value == null ? root.getAsJsonObject("rarity").get("common").getAsString() : value.getAsString());
	}

	public Color[] metal(String tier)
	{
		JsonObject metals = root.getAsJsonObject("metal");
		JsonObject metal = metals.getAsJsonObject(tier == null ? "bronze" : tier);
		if (metal == null)
		{
			metal = metals.getAsJsonObject("bronze");
		}
		Color base = metal.get("base").getAsString().startsWith("#") ? parse(metal.get("base").getAsString()) : null;
		Color rim = metal.has("rim") ? parse(metal.get("rim").getAsString()) : null;
		return new Color[]{parse(metal.get("light").getAsString()), base, parse(metal.get("dark").getAsString()), rim};
	}

	public int durationMs(String kind)
	{
		JsonElement value = root.getAsJsonObject("durationMs").get(kind);
		return value == null ? 2500 : value.getAsInt();
	}

	public int[] particleCounts(String kind)
	{
		JsonElement value = root.getAsJsonObject("particles").getAsJsonObject("counts").get(kind);
		if (value == null)
		{
			return new int[0];
		}
		if (value.isJsonArray())
		{
			JsonArray array = value.getAsJsonArray();
			int[] counts = new int[array.size()];
			for (int i = 0; i < counts.length; i++)
			{
				counts[i] = array.get(i).getAsInt();
			}
			return counts;
		}
		return new int[]{value.getAsInt()};
	}

	public int pool()
	{
		return particles().get("poolCanvas2d").getAsInt();
	}

	public float gravity()
	{
		return particles().get("gravityPxS2").getAsFloat();
	}

	public float drag()
	{
		return particles().get("drag").getAsFloat();
	}

	public int[] lifeMs()
	{
		JsonArray life = particles().getAsJsonArray("lifeMs");
		return new int[]{life.get(0).getAsInt(), life.get(1).getAsInt()};
	}

	public double[] bezier(String easing)
	{
		JsonArray array = root.getAsJsonObject("easing").getAsJsonArray(easing);
		return new double[]{array.get(0).getAsDouble(), array.get(1).getAsDouble(), array.get(2).getAsDouble(), array.get(3).getAsDouble()};
	}

	public double[] spring()
	{
		JsonObject spring = root.getAsJsonObject("easing").getAsJsonObject("spring");
		return new double[]{spring.get("stiffness").getAsDouble(), spring.get("damping").getAsDouble(), spring.get("mass").getAsDouble()};
	}

	public Theme theme(String name)
	{
		JsonObject themes = root.getAsJsonObject("themes");
		String key = name == null ? "classic" : name.toLowerCase(Locale.ROOT).replace("theme_", "");
		JsonObject theme = themes.getAsJsonObject(key);
		if (theme == null)
		{
			key = "classic";
			theme = themes.getAsJsonObject(key);
		}
		JsonArray shapes = theme.getAsJsonArray("shapes");
		String[] shapeNames = new String[shapes.size()];
		for (int i = 0; i < shapeNames.length; i++)
		{
			shapeNames[i] = shapes.get(i).getAsString();
		}
		JsonElement palette = theme.get("palette");
		Color[] colors = palette.isJsonArray() ? colors(palette.getAsJsonArray()) : null;
		boolean additive = theme.has("additive") && theme.get("additive").getAsBoolean();
		return new Theme(key, shapeNames, colors, additive);
	}

	public float masterGain()
	{
		double dbfs = root.getAsJsonObject("sound").get("masterDbfs").getAsDouble();
		return (float) Math.pow(10, dbfs / 20.0);
	}

	public String art(String... path)
	{
		JsonElement at = root.getAsJsonObject("art");
		for (String step : path)
		{
			at = at.getAsJsonObject().get(step);
			if (at == null)
			{
				return null;
			}
		}
		return at.isJsonPrimitive() ? at.getAsString() : at.toString();
	}

	public double[] artNumbers(String... path)
	{
		JsonElement at = root.getAsJsonObject("art");
		for (String step : path)
		{
			at = at.getAsJsonObject().get(step);
		}
		JsonArray array = at.getAsJsonArray();
		double[] values = new double[array.size()];
		for (int i = 0; i < values.length; i++)
		{
			values[i] = array.get(i).getAsDouble();
		}
		return values;
	}

	public String[] artStrings(String... path)
	{
		JsonElement at = root.getAsJsonObject("art");
		for (String step : path)
		{
			at = at.getAsJsonObject().get(step);
		}
		JsonArray array = at.getAsJsonArray();
		String[] values = new String[array.size()];
		for (int i = 0; i < values.length; i++)
		{
			values[i] = array.get(i).getAsString();
		}
		return values;
	}

	public double artNumber(String... path)
	{
		JsonElement at = root.getAsJsonObject("art");
		for (String step : path)
		{
			at = at.getAsJsonObject().get(step);
		}
		return at.getAsDouble();
	}

	public int[] monthHues()
	{
		JsonArray hues = root.getAsJsonObject("art").getAsJsonObject("monthlyBadge").getAsJsonArray("hues");
		int[] values = new int[hues.size()];
		for (int i = 0; i < values.length; i++)
		{
			values[i] = hues.get(i).getAsInt();
		}
		return values;
	}

	public JsonElement at(String... path)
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
		return at;
	}

	public double num(String... path)
	{
		JsonElement value = at(path);
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber())
		{
			throw new IllegalStateException("no number at " + String.join(".", path));
		}
		return value.getAsDouble();
	}

	public double num(double fallback, String... path)
	{
		JsonElement value = at(path);
		return value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber() ? fallback : value.getAsDouble();
	}

	public double[] nums(String... path)
	{
		JsonElement value = at(path);
		if (value == null || !value.isJsonArray())
		{
			throw new IllegalStateException("no numbers at " + String.join(".", path));
		}
		JsonArray array = value.getAsJsonArray();
		double[] values = new double[array.size()];
		for (int i = 0; i < values.length; i++)
		{
			values[i] = array.get(i).getAsDouble();
		}
		return values;
	}

	public String str(String... path)
	{
		JsonElement value = at(path);
		return value == null || !value.isJsonPrimitive() ? null : value.getAsString();
	}

	public Color paint(JsonElement value)
	{
		if (value == null || value.isJsonNull())
		{
			return Color.WHITE;
		}
		if (value.isJsonArray())
		{
			JsonArray array = value.getAsJsonArray();
			int alpha = array.size() > 3 ? (int) Math.round(array.get(3).getAsDouble() * 255) : 255;
			return new Color(array.get(0).getAsInt(), array.get(1).getAsInt(), array.get(2).getAsInt(), Math.max(0, Math.min(255, alpha)));
		}
		String text = value.getAsString().trim();
		JsonElement named = root.getAsJsonObject("color").get(text);
		return named != null ? parse(named.getAsString()) : parse(text);
	}

	public Color paint(String... path)
	{
		return paint(at(path));
	}

	private JsonObject particles()
	{
		return root.getAsJsonObject("particles");
	}

	private static Color[] colors(JsonArray array)
	{
		Color[] colors = new Color[array.size()];
		for (int i = 0; i < colors.length; i++)
		{
			colors[i] = parse(array.get(i).getAsString());
		}
		return colors;
	}

	static Color parse(String value)
	{
		String text = value.trim();
		if (text.startsWith("#") && text.length() == 7)
		{
			return new Color(Integer.parseInt(text.substring(1), 16));
		}
		Matcher rgba = RGBA.matcher(text);
		if (rgba.matches())
		{
			int alpha = (int) Math.round(Double.parseDouble(rgba.group(4)) * 255);
			return new Color(Integer.parseInt(rgba.group(1)), Integer.parseInt(rgba.group(2)), Integer.parseInt(rgba.group(3)), Math.max(0, Math.min(255, alpha)));
		}
		throw new IllegalArgumentException("not a colour: " + value);
	}

	public static final class Theme
	{
		public final String name;
		public final String[] shapes;
		public final Color[] palette;
		public final boolean additive;

		Theme(String name, String[] shapes, Color[] palette, boolean additive)
		{
			this.name = name;
			this.shapes = shapes;
			this.palette = palette;
			this.additive = additive;
		}
	}
}
