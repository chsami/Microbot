package net.runelite.client.ui;

import java.awt.Point;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Swing-free simulation behind the Christmas splash overlay: snow, piles, gifts, confetti and toasts.
 * Positions are in overlay pixels; the ground is described per 2 px column.
 */
final class SnowWorld
{
	static final float NONE = Float.MAX_VALUE;
	static final int COL = 2;
	static final float PILE_MAX = 9f;
	static final float REACH = 20f;
	static final float REST_SECONDS = 26f;
	static final int MAX_GIFTS = 3;
	static final int CRYSTAL_VARIANTS = 6;
	static final int[] COLORS = {0xd1222c, 0xe9c46a, 0x2f6fd6, 0x2f9a52, 0x8a3fc4, 0xf2f2f2};
	static final String[] NAMES = {"Red", "Yellow", "Blue", "Green", "Purple", "White"};

	static final class Flake
	{
		float x, y, z, r, vy, alpha, sway, swaySpeed, rot, rotSpeed;
		boolean crystal;
		int variant;
	}

	static final class Gift
	{
		float x, y, vy, acc, phase, age;
		boolean cracker, resting;
		int color;

		float alpha()
		{
			float fade = REST_SECONDS * 0.2f;
			return resting && age > REST_SECONDS - fade ? Math.max(0f, (REST_SECONDS - age) / fade) : 1f;
		}
	}

	static final class Bit
	{
		float x, y, vx, vy, life, max;
		int rgb;
	}

	static final class Toast
	{
		String text;
		float x, y, age;
	}

	static final float TOAST_SECONDS = 1.5f;

	final Random rnd;
	final int flakeCount;
	final List<Flake> flakes = new ArrayList<>();
	final List<Gift> gifts = new ArrayList<>();
	final List<Bit> bits = new ArrayList<>();
	final List<Toast> toasts = new ArrayList<>();
	float giftRate = 0.14f;
	int width, height;
	float[] base = new float[0];
	float[] pile = new float[0];
	private float t;

	SnowWorld(Random rnd, int flakeCount)
	{
		this.rnd = rnd;
		this.flakeCount = flakeCount;
	}

	/**
	 * Ground height (y of the surface) per 2 px column, or NONE. Combines the logo silhouette and the top of the bar.
	 */
	static float[] buildBase(int width, BufferedImage logo, Point logoPos, Rectangle bar)
	{
		int cols = (width + COL - 1) / COL;
		float[] base = new float[cols];
		java.util.Arrays.fill(base, NONE);
		float[] s = new float[cols];
		java.util.Arrays.fill(s, NONE);
		if (logo != null)
		{
			for (int i = 0; i < cols; i++)
			{
				int px = i * COL + 1 - logoPos.x;
				if (px < 0 || px >= logo.getWidth())
				{
					continue;
				}
				for (int py = 0; py < logo.getHeight(); py++)
				{
					if ((logo.getRGB(px, py) >>> 24) > 140)
					{
						s[i] = logoPos.y + py;
						break;
					}
				}
			}
			float[] raw = s.clone();
			for (int i = 1; i < cols - 1; i++)
			{
				if (raw[i] != NONE && raw[i - 1] != NONE && raw[i + 1] != NONE
					&& Math.abs(raw[i] - raw[i - 1]) > 6 && Math.abs(raw[i] - raw[i + 1]) > 6)
				{
					s[i] = (raw[i - 1] + raw[i + 1]) / 2f;
				}
			}
			base = s;
		}
		if (bar != null)
		{
			for (int i = 0; i < cols; i++)
			{
				int x = i * COL + 1;
				if (x >= bar.x && x < bar.x + bar.width)
				{
					base[i] = Math.min(base[i], bar.y);
				}
			}
		}
		return base;
	}

	void setSurfaces(int width, int height, float[] base)
	{
		this.width = width;
		this.height = height;
		this.base = base;
		if (pile.length != base.length)
		{
			pile = new float[base.length];
		}
		while (flakes.size() < flakeCount)
		{
			Flake f = new Flake();
			respawn(f, true);
			flakes.add(f);
		}
	}

	private void respawn(Flake f, boolean anywhere)
	{
		f.z = (float) Math.pow(rnd.nextFloat(), 1.3);
		f.crystal = f.z > 0.78f;
		f.r = f.crystal ? 5 + f.z * 8 : 0.8f + f.z * 2.6f;
		f.vy = f.crystal ? 14 + f.z * 24 : 18 + f.z * 40;
		f.alpha = f.crystal ? 0.9f : 0.35f + f.z * 0.55f;
		f.variant = rnd.nextInt(CRYSTAL_VARIANTS);
		f.sway = rnd.nextFloat() * 6.28f;
		f.swaySpeed = 0.8f + rnd.nextFloat() * 1.2f;
		f.rot = rnd.nextFloat() * 6.28f;
		f.rotSpeed = (rnd.nextBoolean() ? 1 : -1) * (0.3f + rnd.nextFloat() * 0.6f);
		f.x = rnd.nextFloat() * width;
		f.y = anywhere ? rnd.nextFloat() * height : -f.r - rnd.nextFloat() * 20;
	}

	private int col(float x)
	{
		return (int) Math.floor(x / COL);
	}

	boolean hasGround(int c)
	{
		return c >= 0 && c < base.length && base[c] != NONE;
	}

	void addSnow(int c, float amount)
	{
		for (int k = -3; k <= 3; k++)
		{
			int i = c + k;
			if (i >= 0 && i < pile.length && base[i] != NONE)
			{
				pile[i] = Math.min(PILE_MAX, pile[i] + amount * (1 - Math.abs(k) / 4f));
			}
		}
	}

	Gift addGift(float x, float y, boolean cracker, int color)
	{
		Gift g = new Gift();
		g.x = x;
		g.y = y;
		g.cracker = cracker;
		g.color = color;
		g.vy = 22 + rnd.nextFloat() * 12;
		g.acc = 30;
		g.phase = rnd.nextFloat() * 6.28f;
		gifts.add(g);
		return g;
	}

	void step(float dt)
	{
		t += dt;
		stepFlakes(dt);
		stepPile(dt);
		stepGifts(dt);
		for (Iterator<Bit> it = bits.iterator(); it.hasNext(); )
		{
			Bit b = it.next();
			b.vy += 260 * dt;
			b.x += b.vx * dt;
			b.y += b.vy * dt;
			if ((b.life += dt) >= b.max)
			{
				it.remove();
			}
		}
		for (Iterator<Toast> it = toasts.iterator(); it.hasNext(); )
		{
			if ((it.next().age += dt) >= TOAST_SECONDS)
			{
				it.remove();
			}
		}
	}

	private void stepFlakes(float dt)
	{
		float wind = (float) (Math.sin(t * 0.23) * 12 + Math.sin(t * 0.71 + 1) * 5);
		for (Flake f : flakes)
		{
			f.sway += f.swaySpeed * dt;
			f.rot += f.rotSpeed * dt;
			f.x += (wind * (0.4f + f.z) + (float) Math.sin(f.sway) * (5 + f.z * 9)) * dt;
			f.y += f.vy * dt;
			int c = col(f.x);
			if (f.z > 0.3f && hasGround(c) && f.y >= base[c] - pile[c] && f.y < base[c] + 6)
			{
				addSnow(c, f.crystal ? f.r * 0.16f : f.r * 0.5f);
				respawn(f, false);
			}
			else if (f.y > height + f.r || f.x < -30 || f.x > width + 30)
			{
				respawn(f, false);
			}
		}
	}

	private void stepPile(float dt)
	{
		int n = pile.length;
		float[] next = new float[n];
		for (int i = 0; i < n; i++)
		{
			float l = i > 0 && Math.abs(base[i - 1] - base[i]) <= 4 ? pile[i - 1] : pile[i];
			float r = i < n - 1 && Math.abs(base[i + 1] - base[i]) <= 4 ? pile[i + 1] : pile[i];
			next[i] = Math.max(0f, pile[i] * 0.9f + (l + r) * 0.05f - 0.25f * dt);
		}
		pile = next;
	}

	private void stepGifts(float dt)
	{
		if (giftRate > 0 && gifts.size() < MAX_GIFTS && rnd.nextFloat() < giftRate * dt && base.length > 0)
		{
			for (int tries = 0; tries < 10; tries++)
			{
				int c = rnd.nextInt(base.length);
				if (hasGround(c))
				{
					addGift(c * COL + 1, -20, rnd.nextFloat() < 0.8f, rnd.nextInt(COLORS.length));
					break;
				}
			}
		}
		for (Iterator<Gift> it = gifts.iterator(); it.hasNext(); )
		{
			Gift g = it.next();
			int c = col(g.x);
			if (g.resting)
			{
				if (!hasGround(c))
				{
					g.resting = false;
					g.vy = 0;
				}
				else
				{
					g.y += (base[c] - pile[c] - 8 - g.y) * Math.min(1f, dt * 8);
					if ((g.age += dt) >= REST_SECONDS)
					{
						it.remove();
					}
					continue;
				}
			}
			g.vy = Math.min(60f, g.vy + g.acc * dt);
			g.y += g.vy * dt;
			g.phase += dt * 1.6f;
			g.x += (float) Math.sin(g.phase) * 10 * dt;
			c = col(g.x);
			if (g.vy > 0 && hasGround(c) && g.y >= base[c] - pile[c] - 8 && g.y < base[c] + 10)
			{
				g.resting = true;
				g.y = base[c] - pile[c] - 8;
			}
			else if (g.y > height + 40)
			{
				it.remove();
			}
		}
	}

	boolean hit(float x, float y)
	{
		return findGift(x, y) != null;
	}

	private Gift findGift(float x, float y)
	{
		Gift best = null;
		float bd = REACH * REACH;
		for (Gift g : gifts)
		{
			float d = (g.x - x) * (g.x - x) + (g.y - y) * (g.y - y);
			if (d <= bd)
			{
				bd = d;
				best = g;
			}
		}
		return best;
	}

	/** @return true when the click landed on a gift (and was consumed). */
	boolean click(float x, float y)
	{
		Gift g = findGift(x, y);
		if (g == null)
		{
			return false;
		}
		gifts.remove(g);
		if (g.cracker)
		{
			burst(g.x, g.y, 34, -1, 60, 220);
			int c = rnd.nextInt(COLORS.length);
			Gift hat = addGift(g.x, g.y, false, c);
			hat.vy = -150;
			hat.acc = 300;
			toast("Bang! " + NAMES[c] + " party hat", g.x, g.y);
		}
		else
		{
			burst(g.x, g.y, 10, 0xffffff, 20, 70);
			toast("+1 " + NAMES[g.color] + " party hat", g.x, g.y);
		}
		return true;
	}

	private void burst(float x, float y, int n, int rgb, float minSpeed, float maxSpeed)
	{
		for (int i = 0; i < n; i++)
		{
			Bit b = new Bit();
			double a = rnd.nextDouble() * Math.PI * 2;
			float sp = minSpeed + rnd.nextFloat() * (maxSpeed - minSpeed);
			b.x = x;
			b.y = y;
			b.vx = (float) Math.cos(a) * sp;
			b.vy = (float) Math.sin(a) * sp - 60;
			b.max = 0.8f + rnd.nextFloat() * 0.8f;
			b.rgb = rgb >= 0 ? rgb : COLORS[rnd.nextInt(COLORS.length)];
			bits.add(b);
		}
	}

	private void toast(String text, float x, float y)
	{
		Toast ts = new Toast();
		ts.text = text;
		ts.x = x;
		ts.y = y;
		toasts.add(ts);
	}
}
