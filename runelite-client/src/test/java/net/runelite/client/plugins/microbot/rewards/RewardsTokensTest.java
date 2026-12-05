package net.runelite.client.plugins.microbot.rewards;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.awt.Color;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import org.junit.Test;

public class RewardsTokensTest
{
	private final RewardsTokens tokens = RewardsTokens.get();

	@Test
	public void theCopyIsVersionOneOfTheSharedTokens()
	{
		assertEquals("1", tokens.version());
	}

	@Test
	public void coloursFlamesAndRaritiesComeFromTheTokens()
	{
		assertEquals(new Color(0xFFC83D), tokens.color("spark"));
		assertEquals(new Color(76, 217, 100, 36), tokens.color("promoteZone"));
		assertArrayEquals(new Color[]{new Color(0xFFD54A), new Color(0xFF8A1F), new Color(0xFF5A1F)}, tokens.flame("blaze"));
		assertNull(tokens.flame("prismatic"));
		assertEquals(new Color(0xFFB020), tokens.rarity("legendary"));
		assertEquals(new Color(0xE8B13A), tokens.metal("dragon")[3]);
		assertNull(tokens.metal("prismatic")[1]);
	}

	@Test
	public void motionAndParticleNumbersComeFromTheTokens()
	{
		assertEquals(3200, tokens.durationMs("chest_open"));
		assertEquals(150, tokens.pool());
		assertEquals(900f, tokens.gravity(), 0f);
		assertArrayEquals(new int[]{80, 80, 80}, tokens.particleCounts("streak_milestone"));
		assertArrayEquals(new int[]{60}, tokens.particleCounts("daily_goal"));
		assertArrayEquals(new double[]{0.34, 1.56, 0.64, 1}, tokens.bezier("outBack"), 0);
		assertTrue(tokens.theme("theme_neon").additive);
		assertEquals("classic", tokens.theme("nope").name);
		assertNull(tokens.theme("prismatic").palette);
	}

	@Test
	public void everyArtPathParsesInsideItsViewBox()
	{
		RewardsArt art = new RewardsArt(tokens);
		check(art.flameOuter, 32, 40);
		check(art.prismTop, 24, 24);
		check(art.prismLeft, 24, 24);
		check(art.prismRight, 24, 24);
		check(art.chestLid, 64, 56);
		check(art.shieldOutline, 48, 56);
	}

	private static void check(Path2D path, double w, double h)
	{
		Rectangle2D box = path.getBounds2D();
		assertNotNull(box);
		assertTrue("path has a size: " + box, box.getWidth() > 1 && box.getHeight() > 1);
		assertTrue("path inside its view box: " + box, box.getMinX() >= 0 && box.getMinY() >= 0 && box.getMaxX() <= w && box.getMaxY() <= h);
	}

	@Test
	public void easingsHitTheirEnds()
	{
		Ease outExpo = new Ease(tokens.bezier("outExpo"));
		assertEquals(0, outExpo.at(0), 1e-9);
		assertEquals(1, outExpo.at(1), 1e-9);
		assertTrue("outExpo is fast early", outExpo.at(0.2) > 0.6);
		Ease outBack = new Ease(tokens.bezier("outBack"));
		double peak = 0;
		for (int i = 0; i <= 100; i++)
		{
			peak = Math.max(peak, outBack.at(i / 100.0));
		}
		assertTrue("outBack overshoots", peak > 1.05);
		double spring = Ease.spring(0.25, tokens.spring());
		assertTrue("spring overshoots like the dashboard's: " + spring, spring > 1.0 && spring < 1.4);
		assertEquals(1, Ease.spring(3, tokens.spring()), 1e-3);
	}

	@Test
	public void flameTiersFollowTheStreak()
	{
		assertEquals("out", RewardsArt.flameTier(0));
		assertEquals("ember", RewardsArt.flameTier(6));
		assertEquals("blaze", RewardsArt.flameTier(7));
		assertEquals("inferno", RewardsArt.flameTier(30));
		assertEquals("azure", RewardsArt.flameTier(364));
		assertEquals("prismatic", RewardsArt.flameTier(365));
	}
}
