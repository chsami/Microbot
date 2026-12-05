package net.runelite.client.plugins.microbot.rewards;

import static net.runelite.client.plugins.microbot.rewards.RewardsFixtures.parsed;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.Test;

public class CelebrationSceneTest
{
	static final int W = 765;
	static final int H = 503;
	static final File FRAMES = new File("build", "rewards-frames");

	static List<Celebration> everyKind()
	{
		List<Celebration> all = new ArrayList<>();
		all.add(parsed("a1", "daily_goal", "client", 3, "2026-12-04T20:59:59Z", "{'sparks': 45, 'goal': 40}"));
		all.add(parsed("a2", "streak_extended", "client", 2, "2026-12-04T20:59:59Z", "{'from': 6, 'to': 7, 'flameTier': 'blaze', 'tierChanged': true}"));
		all.add(parsed("a3", "streak_milestone", "client", 1, "2026-12-04T20:59:59Z", "{'days': 30, 'flameTier': 'inferno', 'chestId': 'ch_9'}"));
		all.add(parsed("a4", "quest_complete", "client", 3, "2026-12-04T20:59:59Z", "{'slot': 2, 'key': 'manual_start', 'chestId': 'ch_13', 'chestTier': 'iron', 'allDone': true}"));
		all.add(Celebration.chestOpen(RewardsFixtures.chest("wooden", "wooden", false, "prisms", 6, "common")));
		all.add(Celebration.chestOpen(RewardsFixtures.chest("gold", "prismatic", true, "prisms", 300, "legendary")));
		all.add(parsed("a5", "achievement_tier", "server", 2, "2026-12-04T20:59:59Z", "{'family': 'wildfire', 'tier': 3, 'title': 'Wildfire', 'prisms': 40}"));
		all.add(parsed("a6", "league_result", "server", 1, "2026-12-04T20:59:59Z", "{'week': '2026-W49', 'tier': 'steel', 'newTier': 'mithril', 'rank': 2, 'result': 'promoted', 'prisms': 30}"));
		all.add(parsed("a7", "league_result", "server", 1, "2026-12-04T20:59:59Z", "{'week': '2026-W49', 'tier': 'steel', 'newTier': 'iron', 'rank': 9, 'result': 'demoted', 'prisms': 0}"));
		all.add(parsed("a8", "prism_rain", "server", 4, "2026-12-04T20:59:59Z", "{'amount': 50, 'reason': 'streak_milestone'}"));
		all.add(parsed("a9", "freeze_used", "server", 2, "2026-12-04T20:59:59Z", "{'day': '2026-12-03', 'streak': 23, 'freezesLeft': 1}"));
		all.add(parsed("b1", "streak_lost", "server", 2, "2026-12-04T20:59:59Z", "{'lost': 23, 'repairUntil': '2026-12-06T23:00:00Z'}"));
		all.add(parsed("b2", "streak_repaired", "server", 2, "2026-12-04T20:59:59Z", "{'streak': 23}"));
		all.add(parsed("b3", "boost_started", "server", 4, "2026-12-04T20:59:59Z", "{'kind': 'spark2x', 'endsAt': '2026-12-04T21:14:59Z', 'reason': 'chest'}"));
		all.add(Celebration.chestOpen(RewardsFixtures.chest("iron", "gold", true, "prisms", 120, "epic")));
		all.add(Celebration.chestOpen(RewardsFixtures.chest("iron", "iron", false, "boost", 0, "rare")));
		all.add(parsed("b5", "league_result", "server", 1, "2026-12-04T20:59:59Z", "{'week': '2026-W49', 'tier': 'rune', 'newTier': 'dragon', 'rank': 1, 'result': 'champion', 'prisms': 100}"));
		all.add(parsed("b6", "prism_rain", "server", 1, "2026-12-04T20:59:59Z", "{'amount': 100, 'reason': 'welcome'}"));
		all.add(parsed("b4", "monthly_badge", "server", 2, "2026-12-04T20:59:59Z", "{'month': '2026-12', 'key': 'frost'}"));
		return all;
	}

	private static int painted(BufferedImage image)
	{
		int count = 0;
		for (int y = 0; y < image.getHeight(); y += 2)
		{
			for (int x = 0; x < image.getWidth(); x += 2)
			{
				if ((image.getRGB(x, y) >>> 24) > 0)
				{
					count++;
				}
			}
		}
		return count;
	}

	@Test
	public void everyKindDrawsInEveryModeAndEnds() throws Exception
	{
		FRAMES.mkdirs();
		RewardsState state = RewardsState.parse(RewardsFixtures.state(10, ""));
		for (Celebration c : everyKind())
		{
			for (CelebrationScene.Mode mode : CelebrationScene.Mode.values())
			{
				Particles particles = new Particles(RewardsTokens.get());
				CelebrationScene scene = new CelebrationScene(c, state, mode, RewardsArt.get(), mode == CelebrationScene.Mode.FULL ? particles : null, state.theme, null);
				long duration = scene.duration();
				assertTrue(c.kind + " " + duration, duration >= 1200 && duration <= CelebrationOverlay.LONGEST_MS);
				for (double ms = 0; ms < duration; ms += 50)
				{
					BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
					Graphics2D g = image.createGraphics();
					assertTrue(scene.draw(g, W, H, ms));
					g.dispose();
					if (ms == 1200 || ms == 400 || ms == 2000)
					{
						assertTrue(c.kind + " " + mode + " at " + ms + " drew " + painted(image), painted(image) > 100);
						if (mode != CelebrationScene.Mode.TOAST)
						{
							BufferedImage shot = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
							Graphics2D s = shot.createGraphics();
							s.setColor(new Color(0x3E5B2A));
							s.fillRect(0, 0, W, H);
							s.drawImage(image, 0, 0, null);
							s.dispose();
							ImageIO.write(shot, "png", new File(FRAMES, c.id.replace(':', '-') + "-" + mode + "-" + (int) ms + ".png"));
						}
					}
				}
				assertTrue(particles.count() <= particles.capacity());
				BufferedImage end = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
				Graphics2D g = end.createGraphics();
				assertFalse(scene.draw(g, W, H, duration));
				g.dispose();
			}
		}
	}

	@Test
	public void aBigMomentFillsThePoolButNeverPastIt()
	{
		Particles particles = new Particles(RewardsTokens.get());
		RewardsState state = RewardsState.parse(RewardsFixtures.state(10, ""));
		CelebrationScene scene = new CelebrationScene(Celebration.chestOpen(RewardsFixtures.chest("gold", "prismatic", true, "prisms", 300, "legendary")), state,
			CelebrationScene.Mode.FULL, RewardsArt.get(), particles, null, null);
		int most = 0;
		for (double ms = 0; ms < 2500; ms += 16)
		{
			BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = image.createGraphics();
			scene.draw(g, W, H, ms);
			g.dispose();
			most = Math.max(most, particles.count());
		}
		assertEquals(RewardsTokens.get().pool(), most);
	}

	@Test
	public void textsReadLikeTheCatalogue()
	{
		RewardsState state = RewardsState.parse(RewardsFixtures.state(10, ""));
		List<Celebration> all = everyKind();
		assertEquals("Daily goal met", CelebrationText.title(all.get(0), state));
		assertEquals("45/40 Sparks today", CelebrationText.subtitle(all.get(0), state));
		assertEquals("Start a script yourself", CelebrationText.title(all.get(3), state));
		assertEquals("+300 Prisms", CelebrationText.title(all.get(5), state));
		assertEquals("Legendary · Prismatic chest · upgraded from Gold!", CelebrationText.subtitle(all.get(5), state));
		assertEquals("Promoted to the Mithril League!", CelebrationText.title(all.get(7), state));
		assertEquals("Finished #9 · Win it back this week", CelebrationText.subtitle(all.get(8), state));
		assertEquals("Streak saved!", CelebrationText.title(all.get(10), state));
		assertEquals("23-day streak kept · 1 freeze left", CelebrationText.subtitle(all.get(10), state));
		assertEquals("All 3 done · Iron chest in the panel", CelebrationText.subtitle(all.get(3), state));
		assertEquals("What you do yourself counts double for 15 min", CelebrationText.subtitle(all.get(13), state));
		assertEquals("Streak milestone", CelebrationText.reason("streak_milestone"));
		assertEquals("From the Microbot team", CelebrationText.reason("admin.adjust:12"));
		assertEquals("December badge", CelebrationText.title(all.get(18), state));
		assertEquals("Frost challenge complete", CelebrationText.subtitle(all.get(18), state));
		assertEquals("+3 more rewards · open the Rewards panel", CelebrationText.more(3));
	}
}
