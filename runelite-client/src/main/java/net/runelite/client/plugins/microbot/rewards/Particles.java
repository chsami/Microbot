package net.runelite.client.plugins.microbot.rewards;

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

	Particles(RewardsTokens tokens)
	{
		this(tokens.pool(), tokens.gravity(), tokens.drag(), tokens.lifeMs());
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
			float alpha = remaining < 0.3f ? remaining / 0.3f : 1f;
			if (additive)
			{
				alpha *= 0.85f;
			}
			g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, Math.min(1f, alpha))));
			g.setColor(color[i]);
			float s = size[i];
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
