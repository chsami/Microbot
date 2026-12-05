package net.runelite.client.plugins.microbot.rewards;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonPrimitive;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.HashSet;
import java.util.Set;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import org.junit.Test;

public class RewardsTokensTest
{
	private final RewardsTokens tokens = RewardsTokens.get();

	@Test
	public void theCopyIsVersionTwoOfTheSharedTokens()
	{
		assertEquals("2", tokens.version());
		assertEquals(600, tokens.num("bigMoment", "stage", "landscape", "w"), 1e-9);
		assertEquals(7, tokens.num(7, "no", "such", "path"), 1e-9);
		assertEquals(new Color(27, 23, 38, 235), tokens.paint("prismRain", "pill", "fill"));
		assertEquals(tokens.color("ink"), tokens.paint(new JsonPrimitive("ink")));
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

	@Test
	public void theOpenLidAndMonthGlyphsParseInsideTheirViewBoxes()
	{
		RewardsArt art = new RewardsArt(tokens);
		assertEquals(-115, art.lidOpenDeg, 0);
		check(art.openShell, 64, 56);
		check(art.openLining, 64, 56);
		check(art.openGap, 64, 56);
		assertEquals(2, art.openBands.length);
		assertEquals(4, art.openFacets.length);
		for (Path2D facet : art.openFacets)
		{
			check(facet, 64, 56);
		}
		assertEquals(12, art.monthGlyphOrder.length);
		for (String key : art.monthGlyphOrder)
		{
			String d = tokens.art("monthlyBadge", "glyphs", key, "d");
			assertNotNull(key, d);
			Path2D glyph = SvgPath.parse(d);
			for (String part : new String[]{"thin", "fill"})
			{
				String more = tokens.art("monthlyBadge", "glyphs", key, part);
				if (more != null)
				{
					glyph.append(SvgPath.parse(more), false);
				}
			}
			check(glyph, 64, 64);
		}
	}

	@Test
	public void anOpenedPrismaticChestShowsItsLidTiltedBack()
	{
		BufferedImage image = new BufferedImage(64, 56, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		new RewardsArt(tokens).chest(g, "prismatic", 0, 0, 64, 1, 0, null);
		g.dispose();
		Set<Integer> hues = new HashSet<>();
		int painted = 0;
		int dark = 0;
		for (int y = 2; y < 10; y++)
		{
			for (int x = 16; x < 48; x++)
			{
				int argb = image.getRGB(x, y);
				if ((argb >>> 24) > 200)
				{
					painted++;
					float[] hsb = Color.RGBtoHSB((argb >> 16) & 255, (argb >> 8) & 255, argb & 255, null);
					if (hsb[1] > 0.3f)
					{
						hues.add((int) (hsb[0] * 6));
					}
					if (hsb[2] < 0.55f)
					{
						dark++;
					}
				}
			}
		}
		assertTrue("the lid fills the area above y 10: " + painted, painted > 8 * 32 * 0.8);
		for (int y = 12; y < 20; y++)
		{
			assertTrue("the lining reaches down to the mouth at y " + y, (image.getRGB(32, y) >>> 24) > 200);
		}
		for (String tier : new String[]{"wooden", "iron", "gold"})
		{
			BufferedImage other = new BufferedImage(64, 56, BufferedImage.TYPE_INT_ARGB);
			Graphics2D o = other.createGraphics();
			new RewardsArt(tokens).chest(o, tier, 0, 0, 64, 1, 0, null);
			o.dispose();
			assertTrue(tier + " shows its open lid", (other.getRGB(32, 6) >>> 24) > 200 && (other.getRGB(32, 16) >>> 24) > 200);
		}
		assertTrue("prismatic facets are coloured: " + hues, !hues.isEmpty());
		assertTrue("the crystal reads dark, not pastel: " + dark + " of " + painted, dark > painted / 4);
	}

	@Test
	public void theDecemberMedallionDrawsTheFrostCrystal()
	{
		RewardsArt art = new RewardsArt(tokens);
		assertEquals("snowfall", art.monthGlyph(0));
		assertEquals("frost", art.monthGlyph(11));
		assertEquals("frost", art.monthGlyph(CelebrationText.monthIndex("2026-12")));
		assertEquals("frost", art.monthGlyph(-1));
		BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		art.monthlyMedallion(g, 11, 0, 0, 64, 1);
		g.dispose();
		assertEquals("the crystal's core is iceHi", tokens.color("iceHi").getRGB(), image.getRGB(32, 32));
		assertEquals("the crystal's arm is white", Color.WHITE.getRGB(), image.getRGB(32, 22));
		int ring = image.getRGB(32, 2);
		float hue = Color.RGBtoHSB((ring >> 16) & 255, (ring >> 8) & 255, ring & 255, null)[0] * 360;
		assertTrue("the December ring is hue 210: " + hue, Math.abs(hue - 210) < 12);
	}
}
