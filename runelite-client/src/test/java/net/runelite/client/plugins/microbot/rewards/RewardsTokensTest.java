package net.runelite.client.plugins.microbot.rewards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import org.junit.Test;

public class RewardsTokensTest
{
	private final RewardsTokens tokens = RewardsTokens.get();

	@Test
	public void theCopyIsVersionFourWithTheCasinoBlock()
	{
		assertEquals("5", tokens.version());
		assertEquals(7.0, tokens.num(7, "no", "such", "path"), 0);
		assertNotNull(tokens.at("casino", "moments", "chest_open:legendary", "timeline"));
		assertEquals(6400, (int) tokens.num("casino", "moments", "chest_open:legendary", "durationMs"));
		assertEquals(2600, (int) tokens.num("bigMoment", "reducedMs"));
	}

	@Test
	public void durationsComeFromTheTokens()
	{
		assertEquals(1200, tokens.durationMs("skipAfter"));
		Celebration milestone = RewardsFixtures.parsed("c1", "streak_milestone", "client", 1, "2026-12-04T20:59:59Z", "{'days': 30}");
		assertEquals(6500, new CasinoScene(milestone, null, CasinoScene.Mode.FULL, null).duration());
		Celebration epic = Celebration.chestOpen(RewardsFixtures.chest("iron", "gold", true, "prisms", 120, "epic"));
		assertEquals(5600, new CasinoScene(epic, null, CasinoScene.Mode.FULL, null).duration());
		assertEquals(2600, new CasinoScene(epic, null, CasinoScene.Mode.CALM, null).duration());
		Celebration rare = Celebration.chestOpen(RewardsFixtures.chest("wooden", "wooden", false, "prisms", 25, "rare"));
		assertEquals(3600, new CasinoScene(rare, null, CasinoScene.Mode.FULL, null).duration());
		Celebration quest = RewardsFixtures.parsed("c2", "quest_complete", "client", 3, "2026-12-04T20:59:59Z", "{'slot': 1}");
		assertEquals(2200, new CasinoScene(quest, null, CasinoScene.Mode.FULL, null).duration());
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
		assertEquals(1, CasinoScene.eback(1, 2.2), 1e-9);
		assertTrue("pop overshoots", CasinoScene.eback(.7, 2.2) > 1);
		assertEquals(0, CasinoScene.reelProfile(0), 1e-9);
		assertEquals(1, CasinoScene.reelProfile(1), 1e-9);
	}

	@Test
	public void flameTiersFollowTheStreak()
	{
		assertEquals("out", CasinoScene.flameTierOf(0));
		assertEquals("ember", CasinoScene.flameTierOf(6));
		assertEquals("blaze", CasinoScene.flameTierOf(7));
		assertEquals("inferno", CasinoScene.flameTierOf(30));
		assertEquals("azure", CasinoScene.flameTierOf(364));
		assertEquals("prismatic", CasinoScene.flameTierOf(365));
	}

	@Test
	public void everySpriteTheClientUsesIsInTheAtlas()
	{
		CasinoAtlas atlas = CasinoAtlas.get();
		String[] keys = {"glow.ember", "glow.gold", "glow.white", "glow.cyan", "brush", "word.DAY_STREAK", "word.2X", "prism", "prism.s", "prism.l", "spark", "spark.s",
			"frame.iron.s", "ring.bezel", "wheel.face", "wheel.pointer", "icon.lock", "icon.bell", "icon.snowflake", "icon.check.ink", "arrow.up", "arrow.down", "arrow.right",
			"reel.shade", "ribbon.CHEST_REVEAL", "ribbon.LEGENDARY", "ribbon.EPIC", "ribbon.MILESTONE", "ribbon.PROMOTED", "ribbon.CHAMPION", "ribbon.NEW_BADGE",
			"ribbon.WELCOME", "ribbon.MONTH_RECAP", "ribbon.STREAK_SAVED", "chip.easy", "chip.medium", "chip.hard", "avatar.none", "month.frost"};
		for (String key : keys)
		{
			assertTrue(key, atlas.has(key));
		}
		for (String tier : CasinoScene.TIERS)
		{
			for (String state : new String[]{"closed", "ajar", "open", "s"})
			{
				assertTrue(tier + " " + state, atlas.has("chest." + tier + "." + state));
			}
		}
		for (String tier : new String[]{"out", "ember", "blaze", "inferno", "azure", "prismatic"})
		{
			assertTrue(tier, atlas.has("flame." + tier) && atlas.has("flame." + tier + ".s"));
		}
		for (String league : CasinoScene.LEAGUES)
		{
			assertTrue(league, atlas.has("badge." + league) && atlas.has("badge." + league + ".s"));
		}
		for (String tier : CasinoScene.TIERS)
		{
			String symbol = CasinoScene.symbolOf(tier);
			assertTrue(symbol, atlas.has("sym." + symbol) && atlas.has("sym." + symbol + ".blur"));
		}
		for (String pose : new String[]{"idle", "cheer", "wow", "sad", "worried", "sleepy", "wave"})
		{
			assertTrue(pose, atlas.has("bit.classic." + pose) && atlas.has("bit.classic." + pose + ".s"));
			for (String way : CasinoScene.COLOURWAYS)
			{
				assertTrue(way + " " + pose, atlas.has("bit." + way + "." + pose));
			}
		}
		for (int i = 0; i < 3; i++)
		{
			assertNotNull(atlas.meta("stone." + i).window);
		}
	}

	@Test
	public void theAtlasPicksTheSharpPageAndReleasesItsCuts()
	{
		assertEquals(1, CasinoAtlas.pick(1.0));
		assertEquals(2, CasinoAtlas.pick(1.5));
		assertEquals(2, CasinoAtlas.pick(2.0));
		CasinoAtlas atlas = CasinoAtlas.get();
		BufferedImage image = new BufferedImage(200, 200, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.scale(2, 2);
		assertTrue(atlas.draw(g, "chest.gold.closed", 50, 50, 1));
		g.dispose();
		assertTrue("a drawn sprite is opaque somewhere", RewardsTokensTest.opaque(image) > 100);
		assertTrue("never drawn above 1.25x its page: " + atlas.worstUpscale() + " " + atlas.worstKey(), atlas.worstUpscale() <= CasinoAtlas.MAX_UPSCALE + 1e-9);
		assertTrue(atlas.cached() > 0);
		atlas.release();
		assertEquals(0, atlas.cached());
		assertFalse("an unknown key draws nothing", atlas.draw(image.createGraphics(), "no.such.sprite", 0, 0, 1));
	}

	@Test
	public void theFontsComeFromTheJar()
	{
		assertEquals("Cinzel", CasinoFonts.base(CasinoFonts.CINZEL).getFamily());
		assertTrue(CasinoFonts.base(CasinoFonts.BLACK).getFontName().contains("Montserrat"));
		Font sized = CasinoFonts.font(false, 700, 11, 0);
		assertEquals(11f, sized.getSize2D(), 1e-6);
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
}
