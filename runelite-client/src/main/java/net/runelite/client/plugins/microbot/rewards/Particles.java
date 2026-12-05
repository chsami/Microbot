package net.runelite.client.plugins.microbot.rewards;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.SplittableRandom;

final class Particles
{
	static final int RECT = 0;
	static final int CIRCLE = 1;
	static final int DIAMOND = 2;
	static final int STAR = 3;
	static final int HEX_PRISM = 4;
	static final int SNOWFLAKE = 5;
	static final int EMBER = 6;
	static final int LINE = 7;
	static final int SPARKLE = 8;
	static final int SPARK = 9;

	private final int capacity;
	private final float gravity;
	private final float drag;
	private final int lifeMin;
	private final int lifeMax;
	private final float[] x;
	private final float[] y;
	private final float[] vx;
	private final float[] vy;
	private final float[] age;
	private final float[] life;
	private final float[] spin;
	private final float[] turn;
	private final float[] size;
	private final float[] weight;
	private final int[] shape;
	private final Color[] color;
	private int count;
	private final Path2D.Float star = (Path2D.Float) toFloat(RewardsArt.star(0, 0, 1, 0.45, 5));
	private final Path2D.Float diamond = diamond();
	private final Path2D.Float hex = hex();
	private final Rectangle2D.Float rect = new Rectangle2D.Float();
	private final Ellipse2D.Float oval = new Ellipse2D.Float();
	private final Line2D.Float line = new Line2D.Float();
	private final AffineTransform saved = new AffineTransform();
	private final BasicStroke thin = new BasicStroke(0.18f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
	private BufferedImage emberGlow;
	private float fadeLast = 0.3f;

	Particles(RewardsTokens tokens)
	{
		this(tokens.pool(), tokens.gravity(), tokens.drag(), tokens.lifeMs());
		fadeLast = (float) tokens.num(0.3, "burst", "fadeLast");
	}

	Particles(int capacity, float gravity, float drag, int[] lifeMs)
	{
		this.capacity = capacity;
		this.gravity = gravity;
		this.drag = drag;
		this.lifeMin = lifeMs[0];
		this.lifeMax = lifeMs[1];
		x = new float[capacity];
		y = new float[capacity];
		vx = new float[capacity];
		vy = new float[capacity];
		age = new float[capacity];
		life = new float[capacity];
		spin = new float[capacity];
		turn = new float[capacity];
		size = new float[capacity];
		weight = new float[capacity];
		shape = new int[capacity];
		color = new Color[capacity];
	}

	int count()
	{
		return count;
	}

	int capacity()
	{
		return capacity;
	}

	float x(int i)
	{
		return x[i];
	}

	float y(int i)
	{
		return y[i];
	}

	void clear()
	{
		count = 0;
		java.util.Arrays.fill(color, null);
	}

	void emberGlow(BufferedImage glow)
	{
		emberGlow = glow;
	}

	void burst(SplittableRandom rng, float cx, float cy, int n, float speedMin, float speedMax, float angleDeg, float spreadDeg, Color[] palette, int[] shapes, float sizeMin,
		float sizeMax, float gravityScale)
	{
		for (int i = 0; i < n; i++)
		{
			int slot = count < capacity ? count++ : rng.nextInt(capacity);
			float a = (float) Math.toRadians(angleDeg + (rng.nextDouble() * 2 - 1) * spreadDeg);
			float speed = speedMin + (float) rng.nextDouble() * (speedMax - speedMin);
			x[slot] = cx;
			y[slot] = cy;
			vx[slot] = (float) Math.cos(a) * speed;
			vy[slot] = (float) Math.sin(a) * speed;
			age[slot] = 0;
			life[slot] = (lifeMin + (float) rng.nextDouble() * (lifeMax - lifeMin)) / 1000f;
			spin[slot] = (float) (rng.nextDouble() * Math.PI * 2);
			turn[slot] = (float) ((rng.nextDouble() * 2 - 1) * 8);
			size[slot] = sizeMin + (float) rng.nextDouble() * (sizeMax - sizeMin);
			weight[slot] = gravityScale;
			shape[slot] = shapes[rng.nextInt(shapes.length)];
			color[slot] = palette[rng.nextInt(palette.length)];
		}
	}

	private int slot(SplittableRandom rng)
	{
		return count < capacity ? count++ : rng.nextInt(capacity);
	}

	private void put(int slot, float px, float py, float pvx, float pvy, double lifeMs, float s, int kind, Color c, float w, SplittableRandom rng, double spinDegPerS)
	{
		x[slot] = px;
		y[slot] = py;
		vx[slot] = pvx;
		vy[slot] = pvy;
		age[slot] = 0;
		life[slot] = (float) (lifeMs / 1000.0);
		spin[slot] = (float) (rng.nextDouble() * Math.PI * 2);
		turn[slot] = (float) Math.toRadians(spinDegPerS);
		size[slot] = s;
		weight[slot] = w;
		shape[slot] = kind;
		color[slot] = c;
	}

	private static double between(SplittableRandom rng, double[] range)
	{
		return range[0] + rng.nextDouble() * (range[1] - range[0]);
	}

	void spread(SplittableRandom rng, RewardsTokens tokens, float cx, float cy, int n, double scale, Color[] palette, int[] themeShapes)
	{
		double[] speed = tokens.nums("burst", "speedUps");
		double[] spinRange = tokens.nums("burst", "spinDegPerS");
		double jitter = tokens.num("burst", "startJitterU") * scale;
		float w = (float) (tokens.num("burst", "gravityUps2") * scale / gravity);
		JsonArray mix = tokens.at("burst", "mix").getAsJsonArray();
		for (int i = 0; i < n; i++)
		{
			double a = 2 * Math.PI * (i + rng.nextDouble()) / n;
			double sp = (speed[0] + (speed[1] - speed[0]) * Math.pow(rng.nextDouble(), 0.7)) * scale;
			double pick = rng.nextDouble();
			double acc = 0;
			JsonObject chosen = mix.get(mix.size() - 1).getAsJsonObject();
			for (JsonElement item : mix)
			{
				acc += item.getAsJsonObject().get("share").getAsDouble();
				if (pick <= acc)
				{
					chosen = item.getAsJsonObject();
					break;
				}
			}
			String kind = chosen.get("shape").getAsString();
			int drawn = "spark".equals(kind) ? SPARK : "star".equals(kind) ? STAR : themeShapes[rng.nextInt(themeShapes.length)];
			double s = between(rng, nums(chosen, "sizeU")) * scale;
			double life = between(rng, nums(chosen, "lifeMs"));
			float jx = (float) ((rng.nextDouble() - 0.5) * jitter);
			float jy = (float) ((rng.nextDouble() - 0.5) * jitter);
			put(slot(rng), cx + jx, cy + jy, (float) (Math.cos(a) * sp), (float) (Math.sin(a) * sp), life, (float) s, drawn, palette[rng.nextInt(palette.length)], w, rng,
				between(rng, spinRange));
		}
	}

	void stars(SplittableRandom rng, RewardsTokens tokens, float cx, float cy, double scale, Color[] palette)
	{
		int n = (int) tokens.num("burst", "starBurst", "n");
		double[] speed = tokens.nums("burst", "starBurst", "speedUps");
		double[] sizes = tokens.nums("burst", "starBurst", "sizeU");
		double[] lives = tokens.nums("burst", "starBurst", "lifeMs");
		for (int i = 0; i < n; i++)
		{
			double a = 2 * Math.PI * (i + rng.nextDouble()) / n;
			double sp = between(rng, speed) * scale;
			put(slot(rng), cx, cy, (float) (Math.cos(a) * sp), (float) (Math.sin(a) * sp), between(rng, lives), (float) (between(rng, sizes) * scale), STAR,
				palette[rng.nextInt(palette.length)], 0f, rng, between(rng, tokens.nums("burst", "spinDegPerS")));
		}
	}

	void cannon(SplittableRandom rng, RewardsTokens tokens, float cx, float cy, double angleDeg, double scale, Color[] palette)
	{
		int n = (int) tokens.num("burst", "cannons", "n");
		double spread = tokens.num("burst", "cannons", "spreadDeg");
		double[] speed = tokens.nums("burst", "cannons", "speedUps");
		double[] sizes = tokens.nums("burst", "cannons", "sizeU");
		double[] lives = tokens.nums("burst", "cannons", "lifeMs");
		float w = (float) (tokens.num("burst", "cannons", "gravityUps2") * scale / gravity);
		for (int i = 0; i < n; i++)
		{
			double a = Math.toRadians(angleDeg + (rng.nextDouble() * 2 - 1) * spread);
			double sp = between(rng, speed) * scale;
			put(slot(rng), cx, cy, (float) (Math.cos(a) * sp), (float) (Math.sin(a) * sp), between(rng, lives), (float) (between(rng, sizes) * scale * 1.6),
				i % 2 == 0 ? RECT : CIRCLE, palette[i % palette.length], w, rng, (rng.nextDouble() * 2 - 1) * 400);
		}
	}

	private static double[] nums(JsonObject o, String key)
	{
		JsonArray a = o.getAsJsonArray(key);
		return new double[]{a.get(0).getAsDouble(), a.get(1).getAsDouble()};
	}

	void update(float seconds)
	{
		if (seconds <= 0)
		{
			return;
		}
		float dt = Math.min(seconds, 0.05f);
		float damp = (float) Math.pow(drag, dt * 60);
		int i = 0;
		while (i < count)
		{
			age[i] += dt;
			if (age[i] >= life[i])
			{
				int last = --count;
				move(last, i);
				color[last] = null;
				continue;
			}
			vy[i] += gravity * weight[i] * dt;
			vx[i] *= damp;
			vy[i] *= damp;
			x[i] += vx[i] * dt;
			y[i] += vy[i] * dt;
			spin[i] += turn[i] * dt;
			i++;
		}
	}

	private void move(int from, int to)
	{
		x[to] = x[from];
		y[to] = y[from];
		vx[to] = vx[from];
		vy[to] = vy[from];
		age[to] = age[from];
		life[to] = life[from];
		spin[to] = spin[from];
		turn[to] = turn[from];
		size[to] = size[from];
		weight[to] = weight[from];
		shape[to] = shape[from];
		color[to] = color[from];
	}

	void draw(Graphics2D g, boolean additive)
	{
		if (count == 0)
		{
			return;
		}
		Composite composite = g.getComposite();
		saved.setTransform(g.getTransform());
		for (int i = 0; i < count; i++)
		{
			float remaining = 1 - age[i] / life[i];
			float alpha = remaining < fadeLast ? remaining / fadeLast : 1f;
			if (additive)
			{
				alpha *= 0.85f;
			}
			g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, alpha))));
			g.setColor(color[i]);
			float s = size[i];
			if (shape[i] == SPARK)
			{
				float glow = s * 1.8f;
				g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, alpha * 0.45f))));
				oval.setFrame(x[i] - glow, y[i] - glow, glow * 2, glow * 2);
				g.fill(oval);
				g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, alpha))));
				g.setColor(Color.WHITE);
				float core = Math.max(0.6f, s * 0.55f);
				oval.setFrame(x[i] - core, y[i] - core, core * 2, core * 2);
				g.fill(oval);
				continue;
			}
			if (shape[i] == EMBER && emberGlow != null)
			{
				int r = Math.round(s * 2.2f);
				g.drawImage(emberGlow, Math.round(x[i]) - r, Math.round(y[i]) - r, r * 2, r * 2, null);
				continue;
			}
			g.translate(x[i], y[i]);
			g.rotate(spin[i]);
			g.scale(s, s);
			switch (shape[i])
			{
				case RECT:
					rect.setRect(-0.5f, -0.3f, 1f, 0.6f);
					g.fill(rect);
					break;
				case CIRCLE:
				case EMBER:
					oval.setFrame(-0.5f, -0.5f, 1f, 1f);
					g.fill(oval);
					break;
				case DIAMOND:
					g.fill(diamond);
					break;
				case STAR:
				case SPARKLE:
					g.fill(star);
					break;
				case HEX_PRISM:
					g.fill(hex);
					break;
				case SNOWFLAKE:
					g.setStroke(thin);
					for (int k = 0; k < 3; k++)
					{
						line.setLine(-0.6f, 0f, 0.6f, 0f);
						g.draw(line);
						g.rotate(Math.PI / 3);
					}
					break;
				case LINE:
					g.setStroke(thin);
					line.setLine(-0.7f, 0f, 0.7f, 0f);
					g.draw(line);
					break;
				default:
					break;
			}
			g.setTransform(saved);
		}
		g.setComposite(composite);
	}

	static int shape(String name)
	{
		switch (name)
		{
			case "circle":
				return CIRCLE;
			case "diamond":
				return DIAMOND;
			case "star":
				return STAR;
			case "hexPrism":
				return HEX_PRISM;
			case "snowflake":
				return SNOWFLAKE;
			case "ember":
				return EMBER;
			case "line":
				return LINE;
			default:
				return RECT;
		}
	}

	private static Path2D toFloat(Path2D path)
	{
		return new Path2D.Float(path);
	}

	private static Path2D.Float diamond()
	{
		Path2D.Float d = new Path2D.Float();
		d.moveTo(0, -0.6f);
		d.lineTo(0.4f, 0);
		d.lineTo(0, 0.6f);
		d.lineTo(-0.4f, 0);
		d.closePath();
		return d;
	}

	private static Path2D.Float hex()
	{
		Path2D.Float h = new Path2D.Float();
		for (int i = 0; i < 6; i++)
		{
			double a = Math.PI / 6 + i * Math.PI / 3;
			float px = (float) (0.55 * Math.cos(a));
			float py = (float) (0.55 * Math.sin(a));
			if (i == 0)
			{
				h.moveTo(px, py);
			}
			else
			{
				h.lineTo(px, py);
			}
		}
		h.closePath();
		return h;
	}
}
