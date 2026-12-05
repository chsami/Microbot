package net.runelite.client.plugins.microbot.rewards;

import static net.runelite.client.plugins.microbot.rewards.RewardsFixtures.parsed;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.HashMap;
import java.util.SplittableRandom;
import javax.imageio.ImageIO;
import org.junit.Test;

public class StageSceneTest
{
	static final File FRAMES = new File("build", "rewards-frames/v2");
	private final RewardsTokens tokens = RewardsTokens.get();
	private final RewardsState state = RewardsState.parse(RewardsFixtures.state(10, ""));

	static Celebration milestone()
	{
		return parsed("m1", "streak_milestone", "server", 1, "2026-12-04T20:59:59Z", "{'days': 30, 'flameTier': 'inferno', 'chestId': 'ch_9', 'freezes': 1}");
	}

	static Celebration legendary()
	{
		return Celebration.chestOpen(RewardsFixtures.chest("gold", "prismatic", true, "prisms", 300, "legendary"));
	}

	static Celebration promoted()
	{
		return parsed("p1", "league_result", "server", 1, "2026-12-04T20:59:59Z", "{'week': '2026-W49', 'tier': 'steel', 'newTier': 'mithril', 'rank': 2, 'result': 'promoted', 'prisms': 30}");
	}

	static Celebration monthly()
	{
		return parsed("b4", "monthly_badge", "server", 2, "2026-12-04T20:59:59Z", "{'month': '2026-12', 'key': 'frost'}");
	}

	static Celebration welcome()
	{
		return parsed("w1", "prism_rain", "server", 1, "2026-12-04T20:59:59Z", "{'amount': 100, 'reason': 'welcome'}");
	}

	static Celebration rain()
	{
		return parsed("r1", "prism_rain", "server", 4, "2026-12-04T20:59:59Z", "{'amount': 100, 'reason': 'streak_milestone'}");
	}

	private BufferedImage render(Celebration c, CelebrationScene.Mode mode, int w, int h, double at)
	{
		Particles particles = new Particles(tokens);
		CelebrationScene scene = new CelebrationScene(c, state, mode, RewardsArt.get(), mode == CelebrationScene.Mode.FULL ? particles : null, state.theme, null);
		BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		for (double ms = 0; ms <= at; ms += 16)
		{
			image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = image.createGraphics();
			scene.draw(g, w, h, Math.min(ms, at));
			g.dispose();
			if (ms < at && ms + 16 > at)
			{
				ms = at - 16;
			}
		}
		return image;
	}

	private static BufferedImage onGame(BufferedImage overlay)
	{
		int w = overlay.getWidth();
		int h = overlay.getHeight();
		BufferedImage shot = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		Graphics2D s = shot.createGraphics();
		for (int y = 0; y < h; y += 16)
		{
			for (int x = 0; x < w; x += 16)
			{
				s.setColor(((x + y) / 16) % 2 == 0 ? new Color(0x3E5B2A) : new Color(0x46632F));
				s.fillRect(x, y, 16, 16);
			}
		}
		s.setColor(new Color(0x1E1A14));
		s.fillOval(w - 170, 8, 150, 150);
		s.drawImage(overlay, 0, 0, null);
		s.dispose();
		return shot;
	}

	private void save(String name, BufferedImage image) throws Exception
	{
		FRAMES.mkdirs();
		ImageIO.write(onGame(image), "png", new File(FRAMES, name + ".png"));
	}

	@Test
	public void writesTheReferenceFrames() throws Exception
	{
		save("bm-milestone-1280x800-3400", render(milestone(), CelebrationScene.Mode.FULL, 1280, 800, 3400));
		save("bm-milestone-count-1280x800-1760", render(milestone(), CelebrationScene.Mode.FULL, 1280, 800, 1760));
		save("bm-milestone-765x503-3400", render(milestone(), CelebrationScene.Mode.FULL, 765, 503, 3400));
		save("bm-legendary-crit-1280x800-1150", render(legendary(), CelebrationScene.Mode.FULL, 1280, 800, 1150));
		save("bm-legendary-bloom-1280x800-1450", render(legendary(), CelebrationScene.Mode.FULL, 1280, 800, 1450));
		save("bm-legendary-1280x800-3300", render(legendary(), CelebrationScene.Mode.FULL, 1280, 800, 3300));
		save("bm-promotion-1280x800-3000", render(promoted(), CelebrationScene.Mode.FULL, 1280, 800, 3000));
		save("bm-monthly-1280x800-2200", render(monthly(), CelebrationScene.Mode.FULL, 1280, 800, 2200));
		save("bm-welcome-1280x800-2400", render(welcome(), CelebrationScene.Mode.FULL, 1280, 800, 2400));
		save("reduced-legendary-1280x800", render(legendary(), CelebrationScene.Mode.CALM, 1280, 800, 1000));
		save("prism-rain-1280x800-1300", render(rain(), CelebrationScene.Mode.FULL, 1280, 800, 1300));
		save("mid-rare-765x503-2000", render(Celebration.chestOpen(RewardsFixtures.chest("iron", "iron", false, "prisms", 40, "rare")), CelebrationScene.Mode.FULL, 765, 503, 2000));
		save("minor-quest-765x503-900", render(parsed("q1", "quest_complete", "loader", 3, "2026-12-04T20:59:59Z", "{'slot': 2, 'key': 'manual_start', 'chestId': 'ch_13', 'chestTier': 'iron'}"),
			CelebrationScene.Mode.FULL, 765, 503, 900));
		assertTrue(new File(FRAMES, "bm-legendary-1280x800-3300.png").length() > 0);
	}

	@Test
	public void bigKindsAndMidChestsGoToTheStage()
	{
		assertTrue(StageScene.big(tokens, "streak_milestone"));
		assertTrue(StageScene.big(tokens, "chest_open:legendary"));
		assertTrue(StageScene.big(tokens, StageScene.WELCOME));
		assertFalse(StageScene.big(tokens, "chest_open:rare"));
		assertEquals("chest_open:legendary", StageScene.kindKey(legendary()));
		assertEquals("league_result:promoted", StageScene.kindKey(promoted()));
		assertEquals(StageScene.WELCOME, StageScene.kindKey(welcome()));
		assertEquals("prism_rain:streak_milestone", StageScene.kindKey(rain()));
		assertTrue(StageScene.handles(tokens, Celebration.chestOpen(RewardsFixtures.chest("wooden", "wooden", false, "prisms", 6, "common"))));
		assertFalse(StageScene.handles(tokens, rain()));
	}

	@Test
	public void theStageScalesWithTheViewWithinItsClamp()
	{
		StageScene stage = new StageScene(legendary(), state, RewardsArt.get(), null, new SplittableRandom(1), new int[]{0}, false);
		assertEquals(1280 / 600.0, stage.scale(1280, 800), 1e-9);
		assertEquals(0.5, stage.scale(200, 120), 1e-9);
		assertEquals(2.4, stage.scale(4000, 3000), 1e-9);
	}

	@Test
	public void theTimelineReadsTheTokenRows()
	{
		HashMap<String, Double> vars = new HashMap<>();
		vars.put("N", 30.0);
		Timeline milestone = Timeline.of(tokens, "streak_milestone", vars);
		assertEquals(0, milestone.value("number.count", 0, -1), 1e-9);
		assertEquals(30, milestone.value("number.count", 4000, -1), 1e-9);
		Timeline chest = Timeline.of(tokens, "chest_open:legendary", vars);
		assertEquals(0, chest.value("lid.deg", 1000, -1), 1e-9);
		assertEquals(chest.value("lid.deg", 9000, 0), chest.value("lid.deg", 20000, 0), 1e-9);
		assertTrue(Math.abs(chest.value("lid.deg", 9000, 0)) > 90);
		assertEquals(3, chest.events("burst").size());
		chest.without("burst", 2).retime("settle", 2400, 4500);
		assertEquals(2, chest.events("burst").size());
		assertEquals(4500, chest.end("settle", 0), 1e-9);
		assertEquals(-5, chest.value("no.such.track", 100, -5), 1e-9);
	}

	@Test
	public void bitJumpsAtTheCountAndSquashesOnLanding()
	{
		BitActing acting = new BitActing(tokens);
		assertNull(acting.state("streak_milestone", 100, false));
		BitActing.Frame apex = acting.state("streak_milestone", 1750, false);
		assertNotNull(apex);
		assertTrue("apex at the count: " + apex.dy, apex.dy <= -15);
		assertEquals(RewardsArt.Pose.CHEER, apex.pose);
		BitActing.Frame land = acting.state("streak_milestone", 1230 + 840, false);
		assertTrue("contact squash " + land.sx + "x" + land.sy, land.sy < 0.85 && land.sx > 1.1);
		BitActing.Frame still = acting.state("streak_milestone", 1750, true);
		assertEquals(0, still.dy, 1e-9);
		BitActing.Frame sad = acting.state("streak_lost", 3000, false);
		assertEquals(RewardsArt.Pose.SAD, sad.pose);
		assertEquals(RewardsArt.Pose.WAVE, acting.state(StageScene.WELCOME, 3000, false).pose);
	}

	@Test
	public void theLidNeverVanishesWhileItOpens()
	{
		RewardsArt art = RewardsArt.get();
		for (String tier : StageScene.CHEST_TIERS)
		{
			int lastTop = -1;
			for (int step = 0; step <= 100; step++)
			{
				BufferedImage image = new BufferedImage(128, 112, BufferedImage.TYPE_INT_ARGB);
				Graphics2D g = image.createGraphics();
				art.chest(g, tier, 0, 0, 128, step / 100.0, 0, null);
				g.dispose();
				int lid = 0;
				int top = -1;
				for (int y = 0; y < 50; y++)
				{
					for (int x = 20; x < 108; x++)
					{
						if ((image.getRGB(x, y) >>> 24) > 200)
						{
							lid++;
							top = top < 0 ? y : top;
						}
					}
				}
				assertTrue(tier + " lid at open " + step + "% drew " + lid, lid > 400);
				if (lastTop >= 0)
				{
					assertTrue(tier + " lid jumps from " + lastTop + " to " + top + " at " + step + "%", Math.abs(top - lastTop) <= 8);
				}
				lastTop = top;
			}
		}
	}

	@Test
	public void reducedBigMomentsHoldOneStaticFrame()
	{
		for (Celebration c : new Celebration[]{milestone(), legendary(), promoted(), monthly(), welcome()})
		{
			BufferedImage a = render(c, CelebrationScene.Mode.CALM, 765, 503, 400);
			BufferedImage b = render(c, CelebrationScene.Mode.CALM, 765, 503, 2000);
			assertArrayEquals(c.kind + " reduced frames differ", a.getRGB(0, 0, 765, 503, null, 0, 765), b.getRGB(0, 0, 765, 503, null, 0, 765));
		}
	}

	@Test
	public void theReducedLegendaryKeepsItsRarityColour()
	{
		BufferedImage image = render(legendary(), CelebrationScene.Mode.CALM, 1280, 800, 1000);
		Color legendary = tokens.rarity("legendary");
		int near = 0;
		for (int y = 400; y < 800; y += 2)
		{
			for (int x = 300; x < 980; x += 2)
			{
				Color p = new Color(image.getRGB(x, y), true);
				if (p.getAlpha() > 200 && Math.abs(p.getRed() - legendary.getRed()) < 30 && Math.abs(p.getGreen() - legendary.getGreen()) < 30 && Math.abs(p.getBlue() - legendary.getBlue()) < 30)
				{
					near++;
				}
			}
		}
		assertTrue("the rarity word and border use the rarity colour: " + near, near > 40);
	}

	@Test
	public void thePrismRainCounterStartsAtTheOldBalanceInATopCentrePill()
	{
		StageScene.PrismRain rain = new StageScene.PrismRain(tokens, RewardsArt.get(), 7, 100, 240, "Streak milestone");
		assertEquals(240, rain.counter(0));
		assertEquals(340, rain.counter(5000));
		long total = 0;
		for (int i = 0; i < 50; i++)
		{
			total += StageScene.PrismRain.landed(100, 50, i);
		}
		assertEquals(100, total);
		BufferedImage image = new BufferedImage(1280, 800, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		double[] pill = rain.pill(1280, 800, 800 / 360.0, g, "240");
		g.dispose();
		assertEquals(640, pill[0] + pill[2] / 2, 1e-6);
		assertTrue("pill top " + pill[1], pill[1] >= 10 && pill[1] + pill[3] < 80);
		assertTrue("the pill stays off the minimap", pill[0] + pill[2] < 1280 - 170);
	}

	@Test
	public void theWelcomeRainLandsBeforeTheMomentEnds()
	{
		StageScene stage = new StageScene(welcome(), state, RewardsArt.get(), null, new SplittableRandom(1), new int[]{0}, false);
		double rain = 5200 + StageScene.PrismRain.length(tokens, 100);
		assertTrue(stage.duration + " < " + rain, stage.duration >= rain);
		assertTrue(stage.duration <= CelebrationOverlay.LONGEST_MS);
		StageScene.PrismRain shards = new StageScene.PrismRain(tokens, RewardsArt.get(), 1, 100, 240, "Welcome gift");
		assertEquals(340, shards.counter(StageScene.PrismRain.length(tokens, 100) - tokens.num("prismRain", "delta", "durMs")));
	}

	@Test
	public void burstsSpreadAroundTheWholeCircle()
	{
		Particles particles = new Particles(tokens);
		particles.spread(new SplittableRandom(3), tokens, 400, 300, 80, 2, new Color[]{Color.WHITE}, new int[]{0});
		particles.update(0.2f);
		int[] sectors = new int[8];
		for (int i = 0; i < particles.count(); i++)
		{
			double a = Math.atan2(particles.y(i) - 300, particles.x(i) - 400);
			sectors[(int) Math.floor((a + Math.PI) / (2 * Math.PI) * 8) % 8]++;
		}
		for (int i = 0; i < 8; i++)
		{
			assertTrue("sector " + i + " holds " + sectors[i], sectors[i] >= 4);
		}
	}
}
