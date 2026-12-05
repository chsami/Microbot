package net.runelite.client.plugins.microbot.rewards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.awt.image.BufferedImage;
import org.junit.Test;

public class RewardsTokensTest
{
	private final RewardsTokens tokens = RewardsTokens.get();
	private final PixelArt art = PixelArt.get();

	@Test
	public void theCopiesAreVersionThreeOfTheSharedTokensAndSprites()
	{
		assertEquals("3", tokens.version());
		assertEquals("3", art.version());
		assertEquals(7.0, tokens.num(7, "no", "such", "path"), 0);
		assertEquals("#B455FF", tokens.str("osrs", "rarity", "epic"));
		assertEquals(2396, (int) tokens.num("osrs", "sound", "effects", "firework"));
		assertEquals(1189, (int) tokens.num("osrs", "assets", "kiteshield", "bronze"));
	}

	@Test
	public void durationsComeFromTheTokens()
	{
		assertEquals(1200, tokens.durationMs("skipAfter"));
		assertEquals(6500, (int) tokens.num("bigMoment", "durationMs", "streak_milestone"));
		assertEquals(3600, (int) tokens.num("midMoment", "durationMs", "chest_open"));
	}

	@Test
	public void easingsHitTheirEnds()
	{
		Ease outExpo = new Ease(tokens.bezier("outExpo"));
		assertEquals(0, outExpo.at(0), 1e-9);
		assertEquals(1, outExpo.at(1), 1e-9);
		assertTrue("outExpo is fast early", outExpo.at(0.2) > 0.6);
		double spring = Ease.spring(0.25, tokens.spring());
		assertTrue("spring overshoots like the dashboard's: " + spring, spring > 1.0 && spring < 1.4);
		assertEquals(1, Ease.spring(3, tokens.spring()), 1e-3);
	}

	@Test
	public void flameTiersFollowTheStreak()
	{
		assertEquals("out", PixelArt.flameTier(0));
		assertEquals("ember", PixelArt.flameTier(6));
		assertEquals("blaze", PixelArt.flameTier(7));
		assertEquals("inferno", PixelArt.flameTier(30));
		assertEquals("azure", PixelArt.flameTier(364));
		assertEquals("prismatic", PixelArt.flameTier(365));
	}

	@Test
	public void everySpriteDecodesWithAnOutline()
	{
		for (String tier : new String[]{"out", "ember", "blaze", "inferno", "azure", "prismatic"})
		{
			BufferedImage flame = art.flame(tier, 30, 0);
			assertTrue(tier + " flame has pixels", opaque(flame) > 40);
		}
		for (String tier : OsrsScene.TIERS)
		{
			for (int k = 1; k <= 3; k++)
			{
				BufferedImage casket = art.casket(tier, k);
				assertEquals(tier + " casket is an inventory-size sprite at " + k + "x", 36 * k, casket.getWidth());
				assertTrue(tier + " casket has pixels", opaque(casket) > 100 * k * k);
			}
		}
		for (String metal : new String[]{"bronze", "iron", "steel", "mithril", "adamant", "rune", "dragon"})
		{
			assertTrue(metal + " kite has pixels", opaque(art.kite(metal, 1)) > 100);
		}
		for (long amount : new long[]{1, 3, 10, 30})
		{
			assertTrue(opaque(art.prism(amount)) > 30);
		}
		for (PixelArt.Pose pose : PixelArt.Pose.values())
		{
			assertTrue(pose + " Bit has pixels", opaque(art.bit(pose, 32, null, null)) > 200);
		}
		assertNotNull(art.monthMedallion("frost", 64));
		assertTrue(opaque(art.twinkle(2, null)) > 3);
	}

	@Test
	public void colourwaysAndFramesSnapToTheGamePalette()
	{
		assertEquals("snapping is stable", PixelArt.snapHex("#FF981F"), PixelArt.snapHex(PixelArt.snapHex("#FF981F")));
		BufferedImage classic = art.bit(PixelArt.Pose.IDLE, 32, null, null);
		BufferedImage mint = art.bit(PixelArt.Pose.IDLE, 32, "bit_mint", null);
		assertTrue("a colourway recolours Bit", differs(classic, mint));
		BufferedImage plain = art.profileFrame(null, PixelArt.Pose.IDLE, null, null, null);
		BufferedImage frost = art.profileFrame("frame_frost", PixelArt.Pose.IDLE, null, null, null);
		assertEquals(plain.getWidth(), frost.getWidth());
		assertTrue(plain.getWidth() + "x" + plain.getHeight(), plain.getWidth() >= 48 && plain.getHeight() >= 44);
		assertTrue("an equipped frame changes the header frame", differs(plain, frost));
	}

	@Test
	public void scaleIsWholePixelsOnly()
	{
		BufferedImage one = art.casket("gold", 1);
		BufferedImage three = PixelArt.scale(one, 3);
		for (int y = 0; y < one.getHeight(); y++)
		{
			for (int x = 0; x < one.getWidth(); x++)
			{
				int v = one.getRGB(x, y);
				assertEquals(v, three.getRGB(3 * x, 3 * y));
				assertEquals(v, three.getRGB(3 * x + 2, 3 * y + 2));
			}
		}
	}

	static int opaque(BufferedImage image)
	{
		int n = 0;
		for (int y = 0; y < image.getHeight(); y++)
		{
			for (int x = 0; x < image.getWidth(); x++)
			{
				if ((image.getRGB(x, y) >>> 24) == 255)
				{
					n++;
				}
			}
		}
		return n;
	}

	static boolean differs(BufferedImage a, BufferedImage b)
	{
		if (a.getWidth() != b.getWidth() || a.getHeight() != b.getHeight())
		{
			return true;
		}
		for (int y = 0; y < a.getHeight(); y++)
		{
			for (int x = 0; x < a.getWidth(); x++)
			{
				if (a.getRGB(x, y) != b.getRGB(x, y))
				{
					return true;
				}
			}
		}
		return false;
	}
}
