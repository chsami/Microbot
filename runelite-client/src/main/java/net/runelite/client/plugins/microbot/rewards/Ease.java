package net.runelite.client.plugins.microbot.rewards;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import java.util.Map;

final class Ease
{
	private final double x1;
	private final double y1;
	private final double x2;
	private final double y2;

	Ease(double[] points)
	{
		this.x1 = points[0];
		this.y1 = points[1];
		this.x2 = points[2];
		this.y2 = points[3];
	}

	double at(double t)
	{
		if (t <= 0)
		{
			return 0;
		}
		if (t >= 1)
		{
			return 1;
		}
		double u = t;
		for (int i = 0; i < 8; i++)
		{
			double x = curve(u, x1, x2) - t;
			double slope = slope(u, x1, x2);
			if (Math.abs(x) < 1e-5)
			{
				break;
			}
			if (Math.abs(slope) < 1e-6)
			{
				break;
			}
			u -= x / slope;
			u = Math.max(0, Math.min(1, u));
		}
		return curve(u, y1, y2);
	}

	private static double curve(double u, double p1, double p2)
	{
		double v = 1 - u;
		return 3 * v * v * u * p1 + 3 * v * u * u * p2 + u * u * u;
	}

	private static double slope(double u, double p1, double p2)
	{
		double v = 1 - u;
		return 3 * v * v * p1 + 6 * v * u * (p2 - p1) + 3 * u * u * (1 - p2);
	}

	static double spring(double seconds, double[] spring)
	{
		if (seconds <= 0)
		{
			return 0;
		}
		double stiffness = spring[0];
		double damping = spring[1];
		double mass = spring[2];
		double w0 = Math.sqrt(stiffness / mass);
		double zeta = damping / (2 * Math.sqrt(stiffness * mass));
		if (zeta >= 1)
		{
			return 1 - Math.exp(-w0 * seconds) * (1 + w0 * seconds);
		}
		double wd = w0 * Math.sqrt(1 - zeta * zeta);
		return 1 - Math.exp(-zeta * w0 * seconds) * (Math.cos(wd * seconds) + zeta * w0 / wd * Math.sin(wd * seconds));
	}

	static double clamp(double value)
	{
		return value < 0 ? 0 : value > 1 ? 1 : value;
	}

	static double window(double ms, double start, double length)
	{
		return clamp((ms - start) / length);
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
