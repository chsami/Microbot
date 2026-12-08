package net.runelite.client.ui;

import java.awt.Point;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.Random;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SnowWorldTest
{
	private static final float DT = 0.033f;

	private static SnowWorld world(int flakes, int width)
	{
		SnowWorld w = new SnowWorld(new Random(1), flakes);
		w.giftRate = 0;
		float[] base = new float[width / 2];
		Arrays.fill(base, 100f);
		w.setSurfaces(width, 200, base);
		return w;
	}

	private static float max(float[] a)
	{
		float m = 0;
		for (float v : a)
		{
			m = Math.max(m, v);
		}
		return m;
	}

	@Test
	public void silhouetteUsesFirstOpaquePixelAndSkipsTransparentColumns()
	{
		BufferedImage img = new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB);
		for (int x = 2; x < 8; x++)
		{
			for (int y = 4; y < 10; y++)
			{
				img.setRGB(x, y, 0xffffffff);
			}
		}
		float[] base = SnowWorld.buildBase(10, img, new Point(0, 30), null);
		assertEquals(5, base.length);
		assertEquals(SnowWorld.NONE, base[0], 0);
		assertEquals(34f, base[1], 0);
		assertEquals(34f, base[2], 0);
		assertEquals(34f, base[3], 0);
		assertEquals(SnowWorld.NONE, base[4], 0);
	}

	@Test
	public void landingFlakesBuildPileCappedAtMax()
	{
		SnowWorld w = world(30, 20);
		for (int i = 0; i < 600; i++)
		{
			w.step(DT);
		}
		assertTrue(max(w.pile) > 0);
		w.addSnow(5, 100);
		assertEquals(SnowWorld.PILE_MAX, w.pile[5], 0);
		for (int i = 0; i < 600; i++)
		{
			w.step(DT);
			assertTrue(max(w.pile) <= SnowWorld.PILE_MAX);
		}
	}

	@Test
	public void pileMeltsBackToZero()
	{
		SnowWorld w = world(0, 40);
		w.addSnow(10, 5);
		for (int i = 0; i < 2000; i++)
		{
			w.step(DT);
		}
		assertEquals(0f, max(w.pile), 0);
	}

	@Test
	public void clickingRestingCrackerSpawnsHatThatLands()
	{
		SnowWorld w = world(0, 100);
		SnowWorld.Gift cracker = w.addGift(50, 0, true, 0);
		for (int i = 0; i < 600 && !cracker.resting; i++)
		{
			w.step(DT);
		}
		assertTrue(cracker.resting);
		assertTrue(w.click(cracker.x, cracker.y));
		assertFalse(w.gifts.contains(cracker));
		assertEquals(1, w.gifts.size());
		SnowWorld.Gift hat = w.gifts.get(0);
		assertFalse(hat.cracker);
		assertFalse(hat.resting);
		assertTrue(hat.vy < 0);
		assertFalse(w.toasts.isEmpty());
		for (int i = 0; i < 600 && !hat.resting; i++)
		{
			w.step(DT);
		}
		assertTrue(hat.resting);
		assertEquals(92f, hat.y, 0.5f);
	}

	@Test
	public void clickAwayFromGiftsIsNotConsumed()
	{
		SnowWorld w = world(0, 100);
		SnowWorld.Gift g = w.addGift(50, 50, true, 0);
		assertFalse(w.click(5, 5));
		assertFalse(w.hit(5, 5));
		assertTrue(w.hit(55, 55));
		assertTrue(w.gifts.contains(g));
	}
}
