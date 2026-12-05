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

	public int durationMs(String kind)
	{
		JsonElement value = root.getAsJsonObject("durationMs").get(kind);
		return value == null ? 2500 : value.getAsInt();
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

	public String str(String... path)
	{
		JsonElement value = at(path);
		return value == null || !value.isJsonPrimitive() ? null : value.getAsString();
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
}
