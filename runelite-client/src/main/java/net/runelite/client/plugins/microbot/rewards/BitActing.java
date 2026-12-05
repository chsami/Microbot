package net.runelite.client.plugins.microbot.rewards;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

final class BitActing
{
	static final class Frame
	{
		double dx;
		double dy;
		double sx = 1;
		double sy = 1;
		double rot;
		double look;
		double alpha = 1;
		double arms;
		RewardsArt.Pose pose = RewardsArt.Pose.IDLE;

		Frame copy()
		{
			Frame f = new Frame();
			f.dx = dx;
			f.dy = dy;
			f.sx = sx;
			f.sy = sy;
			f.rot = rot;
			f.look = look;
			f.alpha = alpha;
			f.arms = arms;
			f.pose = pose;
			return f;
		}
	}

	private static final String[] FIELDS = {"dx", "dy", "sx", "sy", "rot", "look", "alpha"};

	private final RewardsTokens tokens;
	private final Map<String, Ease> curves = new HashMap<>();

	BitActing(RewardsTokens tokens)
	{
		this.tokens = tokens;
	}

	static RewardsArt.Pose pose(String name)
	{
		if (name == null)
		{
			return RewardsArt.Pose.IDLE;
		}
		try
		{
			return RewardsArt.Pose.valueOf(name.toUpperCase(Locale.ROOT));
		}
		catch (IllegalArgumentException e)
		{
			return RewardsArt.Pose.IDLE;
		}
	}

	JsonObject role(String kindKey)
	{
		JsonElement found = tokens.at("bitPose", kindKey);
		if (found == null && kindKey.indexOf(':') > 0)
		{
			found = tokens.at("bitPose", kindKey.substring(0, kindKey.indexOf(':')));
		}
		return found != null && found.isJsonObject() ? found.getAsJsonObject() : null;
	}

	double sequenceEnd(String name)
	{
		JsonArray seq = sequence(name);
		return seq == null || seq.size() == 0 ? 0 : seq.get(seq.size() - 1).getAsJsonObject().get("t").getAsDouble();
	}

	private JsonArray sequence(String name)
	{
		JsonElement found = tokens.at("bitActing", "sequences", name);
		return found != null && found.isJsonArray() ? found.getAsJsonArray() : null;
	}

	Frame sequence(String name, double t)
	{
		Frame state = new Frame();
		JsonArray seq = sequence(name);
		if (seq == null)
		{
			return state;
		}
		double prevT = 0;
		for (JsonElement item : seq)
		{
			JsonObject key = item.getAsJsonObject();
			double at = key.get("t").getAsDouble();
			if (t >= at)
			{
				for (String field : FIELDS)
				{
					if (key.has(field))
					{
						set(state, field, key.get(field).getAsDouble());
					}
				}
				if (key.has("pose"))
				{
					state.pose = pose(key.get("pose").getAsString());
				}
				prevT = at;
				continue;
			}
			String ease = key.has("ease") ? key.get("ease").getAsString() : "linear";
			double p = Timeline.ease(tokens, curves, ease, (t - prevT) / Math.max(1, at - prevT));
			Frame out = state.copy();
			for (String field : FIELDS)
			{
				if (key.has(field))
				{
					double from = get(state, field);
					set(out, field, from + (key.get(field).getAsDouble() - from) * p);
				}
			}
			return out;
		}
		return state;
	}

	Frame state(String kindKey, double t, boolean still)
	{
		JsonObject role = role(kindKey);
		if (role == null || "none".equals(text(role, "role")))
		{
			return null;
		}
		double enter = num(role, "enterMs", 0);
		if (t < enter)
		{
			return null;
		}
		RewardsArt.Pose base = pose(text(role, "pose"));
		String loopName = text(role, "settle");
		JsonObject loop = loopName == null ? null : obj(tokens.at("bitActing", "loops", loopName));
		if (still)
		{
			Frame f = new Frame();
			f.pose = loop != null && loop.has("pose") ? pose(loop.get("pose").getAsString()) : base;
			f.look = lookAt(role) ? 1 : 0;
			return f;
		}
		double te = t - enter;
		String enterName = text(role, "enter");
		double enterEnd = enterName == null ? 0 : sequenceEnd(enterName);
		if (enterName != null && te < enterEnd)
		{
			Frame f = sequence(enterName, te);
			f.pose = base;
			return f;
		}
		String act = text(role, "act");
		double actAt = num(role, "actAtMs", 0);
		if (act != null && t >= actAt)
		{
			double ta = t - actAt;
			double end = sequenceEnd(act);
			if (ta < end)
			{
				return sequence(act, ta);
			}
			Frame f = sequence(act, end);
			loop(f, loop, ta - end);
			return f;
		}
		Frame f = new Frame();
		f.pose = base;
		if (act == null)
		{
			loop(f, loop, te - enterEnd);
			f.look = lookAt(role) ? 1 : 0;
		}
		return f;
	}

	private void loop(Frame f, JsonObject loop, double t)
	{
		if (loop == null)
		{
			return;
		}
		if (loop.has("pose"))
		{
			f.pose = pose(loop.get("pose").getAsString());
		}
		if (loop.has("periodMs"))
		{
			double period = loop.get("periodMs").getAsDouble();
			f.dy = num(loop, "dy", 0) * Math.abs(Math.sin(Math.PI * t / period));
			if (loop.has("contactMs") && loop.has("contactScale") && t % period < loop.get("contactMs").getAsDouble())
			{
				JsonArray squash = loop.getAsJsonArray("contactScale");
				f.sx = squash.get(0).getAsDouble();
				f.sy = squash.get(1).getAsDouble();
			}
		}
		if (loop.has("armsDeg"))
		{
			f.arms = loop.get("armsDeg").getAsDouble() * Math.sin(2 * Math.PI * num(loop, "armsHz", 1) * t / 1000);
		}
		if (loop.has("rotDeg"))
		{
			f.rot = loop.get("rotDeg").getAsDouble() * Math.sin(2 * Math.PI * num(loop, "hz", 0.5) * t / 1000);
		}
		if (loop.has("look"))
		{
			f.look = loop.get("look").getAsDouble();
		}
	}

	private static boolean lookAt(JsonObject role)
	{
		String target = text(role, "lookAt");
		return target != null && !"viewer".equals(target);
	}

	private static JsonObject obj(JsonElement e)
	{
		return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
	}

	private static String text(JsonObject o, String key)
	{
		JsonElement e = o.get(key);
		return e == null || !e.isJsonPrimitive() ? null : e.getAsString();
	}

	private static double num(JsonObject o, String key, double fallback)
	{
		JsonElement e = o.get(key);
		return e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber() ? fallback : e.getAsDouble();
	}

	private static double get(Frame f, String field)
	{
		switch (field)
		{
			case "dx":
				return f.dx;
			case "dy":
				return f.dy;
			case "sx":
				return f.sx;
			case "sy":
				return f.sy;
			case "rot":
				return f.rot;
			case "look":
				return f.look;
			default:
				return f.alpha;
		}
	}

	private static void set(Frame f, String field, double v)
	{
		switch (field)
		{
			case "dx":
				f.dx = v;
				break;
			case "dy":
				f.dy = v;
				break;
			case "sx":
				f.sx = v;
				break;
			case "sy":
				f.sy = v;
				break;
			case "rot":
				f.rot = v;
				break;
			case "look":
				f.look = v;
				break;
			default:
				f.alpha = v;
		}
	}
}
