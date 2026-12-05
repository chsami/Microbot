package net.runelite.client.plugins.microbot.rewards;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class Timeline
{
	static final class Row
	{
		double start;
		double end;
		final String track;
		final double from;
		final double to;
		final String ease;

		Row(double start, double end, String track, double from, double to, String ease)
		{
			this.start = start;
			this.end = end;
			this.track = track;
			this.from = from;
			this.to = to;
			this.ease = ease;
		}
	}

	private final RewardsTokens tokens;
	final List<Row> rows;

	Timeline(RewardsTokens tokens, List<Row> rows)
	{
		this.tokens = tokens;
		this.rows = rows;
	}

	static Timeline of(RewardsTokens tokens, String name, Map<String, Double> vars)
	{
		JsonElement found = tokens.at("bigMoment", "timelines", name);
		if (found == null || !found.isJsonArray())
		{
			return new Timeline(tokens, new ArrayList<>());
		}
		List<Row> rows = new ArrayList<>();
		for (JsonElement item : found.getAsJsonArray())
		{
			JsonArray row = item.getAsJsonArray();
			rows.add(new Row(row.get(0).getAsDouble(), row.get(1).getAsDouble(), row.get(2).getAsString(), value(row.get(3), vars), value(row.get(4), vars),
				row.get(5).getAsString()));
		}
		return new Timeline(tokens, rows);
	}

	private static double value(JsonElement e, Map<String, Double> vars)
	{
		if (e.getAsJsonPrimitive().isNumber())
		{
			return e.getAsDouble();
		}
		Double v = vars.get(e.getAsString());
		return v == null ? 0 : v;
	}

	Timeline without(String track, double index)
	{
		rows.removeIf(r -> r.track.equals(track) && (Double.isNaN(index) || r.from == index));
		return this;
	}

	Timeline retime(String track, double start, double end)
	{
		for (Row r : rows)
		{
			if (r.track.equals(track))
			{
				r.start = start;
				r.end = end;
			}
		}
		return this;
	}

	double value(String track, double ms, double fallback)
	{
		double value = fallback;
		boolean first = true;
		for (Row r : rows)
		{
			if (!r.track.equals(track))
			{
				continue;
			}
			if (first && ms < r.start)
			{
				return r.from;
			}
			first = false;
			if (ms >= r.start)
			{
				value = ms >= r.end || r.end <= r.start ? r.to : r.from + (r.to - r.from) * ease(r.ease, (ms - r.start) / (r.end - r.start));
			}
		}
		return value;
	}

	double start(String track, double fallback)
	{
		for (Row r : rows)
		{
			if (r.track.equals(track))
			{
				return r.start;
			}
		}
		return fallback;
	}

	double end(String track, double fallback)
	{
		double end = Double.NaN;
		for (Row r : rows)
		{
			if (r.track.equals(track))
			{
				end = r.end;
			}
		}
		return Double.isNaN(end) ? fallback : end;
	}

	List<Row> events(String track)
	{
		List<Row> found = new ArrayList<>();
		for (Row r : rows)
		{
			if (r.track.equals(track))
			{
				found.add(r);
			}
		}
		return found;
	}

	double last()
	{
		double last = 0;
		for (Row r : rows)
		{
			last = Math.max(last, r.end);
		}
		return last;
	}

	private final Map<String, Ease> curves = new HashMap<>();

	double ease(String name, double p)
	{
		return ease(tokens, curves, name, p);
	}

	static double ease(RewardsTokens tokens, Map<String, Ease> curves, String name, double p)
	{
		double q = Ease.clamp(p);
		if ("linear".equals(name))
		{
			return q;
		}
		if ("spring".equals(name))
		{
			return Ease.spring(q * 0.9, tokens.spring());
		}
		if ("bounce2".equals(name))
		{
			JsonArray segments = tokens.at("easing", "bounce2", "segments").getAsJsonArray();
			for (JsonElement item : segments)
			{
				JsonArray s = item.getAsJsonArray();
				double a = s.get(0).getAsDouble();
				double b = s.get(1).getAsDouble();
				if (q <= b)
				{
					double inner = ease(tokens, curves, s.get(2).getAsString(), (q - a) / (b - a));
					return s.get(3).getAsDouble() + (s.get(4).getAsDouble() - s.get(3).getAsDouble()) * inner;
				}
			}
			return 1;
		}
		Ease curve = curves.computeIfAbsent(name, n -> new Ease(tokens.bezier(n)));
		return curve.at(q);
	}
}
