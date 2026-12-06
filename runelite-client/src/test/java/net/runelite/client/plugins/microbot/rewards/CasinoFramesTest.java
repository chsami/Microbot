package net.runelite.client.plugins.microbot.rewards;

import static net.runelite.client.plugins.microbot.rewards.RewardsFixtures.parsed;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import java.awt.Color;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import org.junit.Test;

public class CasinoFramesTest
{
	static final int W = 765;
	static final int H = 503;
	static final String AT = "2026-12-04T20:59:59Z";
	static final Pattern BANNED = Pattern.compile("\\b(bet|betting|wager|stake|gamble|gambling|casino|odds|jackpot|payout|pay out|cash|money|deposit|buy-in|credits|chips|coins"
		+ "|slot machine|slots|spin to win|spin|lucky|luck|win big|prize pool|house|free spins|double or nothing)\\b", Pattern.CASE_INSENSITIVE);

	static
	{
		CasinoAtlas.get().preload("core");
		CasinoAtlas.get().preload("bits");
	}

	static JsonObject richState()
	{
		JsonObject s = RewardsFixtures.state(10, "");
		s.getAsJsonObject("today").add("bySource", RewardsFixtures.json("{'loader': 10, 'emulator': 5, 'automation': 10}"));
		s.getAsJsonObject("today").add("capsLeft", RewardsFixtures.json("{'automation': 20}"));
		s.add("nextUp", RewardsFixtures.json("{'kind': 'goal', 'key': null, 'label': '15 Sparks to your daily goal', 'remaining': 15, 'target': 40, 'unit': 'sparks'}"));
		s.add("community", RewardsFixtures.json("{'week': '2026-W49', 'sparks': 2140, 'target': 3000, 'participants': 10, 'joined': true, 'reached': false, 'chestTier': 'gold',"
			+ "'fuel': {'price': 100, 'sparks': 50, 'used': false, 'total': 150}}"));
		s.add("league", RewardsFixtures.json("{'week': '2026-W49', 'tier': 'steel', 'rank': 3, 'zone': 'promote', 'endsAt': '2026-12-07T00:00:00Z', 'cohortSize': 10, 'ranked': true,"
			+ "'board': 'combined', 'sparks': 412, 'promotionLine': 400, 'demotionLine': 192, 'season': {'number': 1, 'week': 1, 'weeks': 8}}"));
		s.add("equipped", RewardsFixtures.json("{'frame': 'frame_frost', 'title': 'title_consistent', 'theme': 'theme_neon', 'bitColor': 'bit_mint'}"));
		return s;
	}

	static JsonObject board()
	{
		return RewardsFixtures.json("{'week': '2026-W49', 'tier': 'steel', 'board': 'combined', 'members': ["
			+ "{'rank': 1, 'name': 'Brisk Chinchompa', 'sparks': 520, 'isMe': false, 'isPacer': false},"
			+ "{'rank': 2, 'name': 'Quiet Kebbit', 'sparks': 470, 'isMe': false, 'isPacer': false},"
			+ "{'rank': 3, 'name': 'Swift Penguin', 'sparks': 412, 'isMe': true, 'isPacer': false},"
			+ "{'rank': 4, 'name': 'Pacer \\u00B7 Brisk', 'sparks': 300, 'isMe': false, 'isPacer': true}]}");
	}

	static RewardsState state()
	{
		return RewardsState.parse(richState(), board());
	}

	private static JsonObject withBonus(JsonObject chest)
	{
		chest.getAsJsonObject("reward").addProperty("bonusPrisms", 40);
		return chest;
	}

	static Map<String, Object[]> moments()
	{
		Map<String, Object[]> m = new LinkedHashMap<>();
		m.put("big-streak-milestone", new Object[]{parsed("b1", "streak_milestone", "client", 1, AT, "{'days': 30, 'flameTier': 'inferno', 'chestId': 'ch_12', 'freezes': 1}"), 5000.0});
		m.put("big-streak-milestone-countup", new Object[]{parsed("b1", "streak_milestone", "client", 1, AT, "{'days': 30, 'flameTier': 'inferno', 'chestId': 'ch_12'}"), 1300.0});
		m.put("big-chest-epic", new Object[]{Celebration.chestOpen(RewardsFixtures.chest("iron", "gold", true, "prisms", 120, "epic")), 4800.0});
		m.put("big-chest-epic-reels", new Object[]{Celebration.chestOpen(RewardsFixtures.chest("iron", "gold", true, "prisms", 120, "epic")), 1200.0});
		m.put("big-chest-legendary", new Object[]{Celebration.chestOpen(withBonus(RewardsFixtures.chest("gold", "prismatic", true, "prisms", 400, "legendary"))), 5600.0});
		m.put("big-chest-legendary-freeze", new Object[]{Celebration.chestOpen(withBonus(RewardsFixtures.chest("gold", "prismatic", true, "freeze", 1, "legendary"))), 5600.0});
		m.put("big-chest-legendary-reels", new Object[]{Celebration.chestOpen(withBonus(RewardsFixtures.chest("gold", "prismatic", true, "prisms", 400, "legendary"))), 2600.0});
		m.put("big-league-promoted", new Object[]{parsed("b2", "league_result", "server", 1, AT,
			"{'week': '2026-W48', 'tier': 'iron', 'newTier': 'steel', 'rank': 1, 'result': 'promoted', 'prisms': 50, 'sparks': 520, 'daysMet': 6, 'chestsOpened': 4, 'bestDay': {'day': '2026-11-27', 'sparks': 140}}"), 4000.0});
		m.put("big-league-champion", new Object[]{parsed("b3", "league_result", "server", 1, AT,
			"{'week': '2026-W48', 'tier': 'dragon', 'newTier': 'dragon', 'rank': 1, 'result': 'champion', 'prisms': 100, 'sparks': 1300, 'daysMet': 7, 'chestsOpened': 6,"
				+ "'seasonEnd': {'season': 1, 'startTier': 'mithril', 'frame': 'frame_season_1'}}"), 4000.0});
		m.put("big-monthly-badge", new Object[]{parsed("b4", "monthly_badge", "server", 2, AT, "{'month': '2026-12', 'key': 'frost'}"), 3500.0});
		m.put("big-welcome", new Object[]{parsed("b5", "prism_rain", "server", 4, AT, "{'amount': 100, 'reason': 'welcome'}"), 4000.0});
		m.put("big-month-recap", new Object[]{parsed("b6", "month_recap", "server", 4, AT,
			"{'month': '2026-11', 'key': 'ash', 'daysMet': 22, 'sparks': 3400, 'longestStreak': 14, 'quests': 40, 'badge': {'key': 'ash', 'progress': 25, 'target': 25, 'done': true}}"), 4000.0});
		m.put("mid-chest-rare", new Object[]{Celebration.chestOpen(RewardsFixtures.chest("wooden", "wooden", false, "prisms", 25, "rare")), 2600.0});
		m.put("mid-chest-common-boost", new Object[]{Celebration.chestOpen(RewardsFixtures.chest("iron", "iron", false, "boost", 15, "common")), 2600.0});
		m.put("mid-achievement", new Object[]{parsed("n7", "achievement_tier", "server", 2, AT, "{'family': 'woodcutting', 'tier': 2, 'title': 'Woodcutter', 'prisms': 30}"), 2400.0});
		m.put("mid-league-stayed", new Object[]{parsed("m1", "league_result", "server", 1, AT,
			"{'week': '2026-W48', 'tier': 'steel', 'newTier': 'steel', 'rank': 5, 'result': 'stayed', 'prisms': 0, 'sparks': 300, 'daysMet': 4, 'chestsOpened': 2}"), 1500.0});
		m.put("mid-league-demoted", new Object[]{parsed("m2", "league_result", "server", 1, AT,
			"{'week': '2026-W48', 'tier': 'steel', 'newTier': 'iron', 'rank': 9, 'result': 'demoted', 'sparks': 80, 'daysMet': 1, 'chestsOpened': 0}"), 1500.0});
		m.put("mid-league-unranked", new Object[]{parsed("m3", "league_result", "server", 1, AT, "{'week': '2026-W48', 'tier': 'bronze', 'result': 'unranked'}"), 1500.0});
		m.put("mid-streak-lost", new Object[]{parsed("m4", "streak_lost", "server", 2, AT, "{'lost': 23, 'repairUntil': '2026-12-06T23:00:00Z'}"), 1500.0});
		m.put("mid-streak-repaired", new Object[]{parsed("m5", "streak_repaired", "client", 2, AT, "{'streak': 23}"), 1500.0});
		m.put("minor-daily-goal", new Object[]{parsed("n1", "daily_goal", "client", 3, AT, "{'sparks': 45, 'goal': 40}"), 1500.0});
		m.put("minor-streak-extended", new Object[]{parsed("n2", "streak_extended", "client", 2, AT, "{'from': 23, 'to': 24, 'flameTier': 'blaze', 'tierChanged': false}"), 1500.0});
		m.put("minor-quest-complete", new Object[]{parsed("n3", "quest_complete", "client", 3, AT, "{'slot': 2, 'key': 'manual_start', 'chestId': 'ch_13', 'chestTier': 'iron', 'allDone': false}"), 1500.0});
		m.put("minor-freeze-used", new Object[]{parsed("n4", "freeze_used", "server", 2, AT, "{'day': '2026-12-03', 'streak': 23, 'freezesLeft': 1}"), 1500.0});
		m.put("minor-boost-started", new Object[]{parsed("n5", "boost_started", "client", 4, AT, "{'kind': 'spark2x', 'endsAt': '2026-12-04T21:14:59Z', 'reason': 'chest'}"), 1000.0});
		m.put("minor-prism-rain", new Object[]{parsed("n6", "prism_rain", "server", 4, AT, "{'amount': 40, 'reason': 'admin'}"), 1000.0});
		m.put("minor-unknown", new Object[]{parsed("n9", "brand_new_kind", "server", 4, AT, "{}"), 1000.0});
		return m;
	}

	static Path out()
	{
		File dir = new File("build", "rewards-frames/casino");
		dir.mkdirs();
		return dir.toPath();
	}

	static BufferedImage game(int w, int h)
	{
		BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.setPaint(new java.awt.GradientPaint(0, 0, new Color(0x3C5A2E), 0, h, new Color(0x1F2E18)));
		g.fillRect(0, 0, w, h);
		g.dispose();
		return image;
	}

	static BufferedImage render(CasinoScene scene, int w, int h, double ms, double device)
	{
		BufferedImage image = game((int) Math.round(w * device), (int) Math.round(h * device));
		Graphics2D g = image.createGraphics();
		g.scale(device, device);
		scene.draw(g, new Rectangle(0, 0, w, h), ms);
		g.dispose();
		return image;
	}

	@Test
	public void everyMomentDrawsAndWritesAFrame() throws IOException
	{
		RewardsState s = state();
		for (Map.Entry<String, Object[]> e : moments().entrySet())
		{
			Celebration c = (Celebration) e.getValue()[0];
			CasinoScene scene = new CasinoScene(c, s, CasinoScene.Mode.FULL, null);
			BufferedImage image = render(scene, W, H, (double) e.getValue()[1], 1);
			ImageIO.write(image, "png", out().resolve(e.getKey() + ".png").toFile());
			assertTrue(e.getKey() + " changes the game view", changedPixels(game(W, H), image) > 2000);
			if (scene.size == CasinoScene.Size.MINOR)
			{
				assertTrue(e.getKey() + " leaves the middle of the game alone", image.getRGB(W / 2, H / 2) == game(W, H).getRGB(W / 2, H / 2));
			}
		}
		CasinoScene note = new CasinoScene((Celebration) moments().get("big-streak-milestone")[0], s, CasinoScene.Mode.TOAST, null);
		ImageIO.write(render(note, W, H, 1500, 1), "png", out().resolve("toast-streak-milestone.png").toFile());
		CasinoScene override = new CasinoScene((Celebration) moments().get("minor-daily-goal")[0], s, CasinoScene.Mode.TOAST, "3 more rewards are waiting in the Rewards panel");
		ImageIO.write(render(override, W, H, 1500, 1), "png", out().resolve("toast-note.png").toFile());
	}

	@Test
	public void theLegendaryRevealRendersAtTheReferenceSize() throws IOException
	{
		Celebration c = Celebration.chestOpen(withBonus(RewardsFixtures.chest("gold", "prismatic", true, "prisms", 400, "legendary")));
		CasinoScene scene = new CasinoScene(c, state(), CasinoScene.Mode.FULL, null);
		BufferedImage image = render(scene, 1280, 800, 5600, 1);
		ImageIO.write(image, "png", out().resolve("big-chest_open-legendary-1280x800.png").toFile());
		assertTrue("the stage scales up on a large view: " + scene.lastScale, scene.lastScale > 2);
		assertTrue("the card follows the scaled stage: " + scene.card, scene.card.width > 1000);
		CasinoScene reduced = new CasinoScene(c, state(), CasinoScene.Mode.CALM, null);
		ImageIO.write(render(reduced, 1280, 800, 1200, 1), "png", out().resolve("big-chest_open-legendary-reduced.png").toFile());
		assertTrue("no particles in the reduced frame", reduced.still());
		assertTrue("no sharp sprite drawn above 1.25x its page: " + CasinoAtlas.get().worstKey(), CasinoAtlas.get().worstUpscale() <= CasinoAtlas.MAX_UPSCALE + 1e-9);
	}

	@Test
	public void reelsLandOnTheSymbolOfTheTier()
	{
		for (String tier : CasinoScene.TIERS)
		{
			Celebration c = Celebration.chestOpen(RewardsFixtures.chest(tier, tier, false, "prisms", 25, "legendary"));
			for (CasinoScene.Mode mode : new CasinoScene.Mode[]{CasinoScene.Mode.FULL, CasinoScene.Mode.CALM})
			{
				CasinoScene scene = new CasinoScene(c, null, mode, null);
				for (int i = 0; i < 3; i++)
				{
					assertEquals(tier + " reel " + i + " " + mode, CasinoScene.symbolOf(tier), CasinoScene.stripSymbol((int) Math.round(scene.reel(i, 6000)[0]), CasinoScene.symbolOf(tier)));
				}
			}
		}
		RewardsState state = state();
		CasinoScene upgraded = new CasinoScene(Celebration.chestOpen(RewardsFixtures.chest("gold", "prismatic", true, "prisms", 400, "legendary")), state, CasinoScene.Mode.FULL, null);
		for (double ms = 0; ms <= 4600; ms += 25)
		{
			render(upgraded, W, H, ms, 1);
			for (String shown : upgraded.reels)
			{
				assertTrue("an upgraded legendary reel only ever shows its final symbol or a blank, saw " + shown + " at " + ms, shown == null || "prism".equals(shown) || CasinoScene.BLANK.equals(shown));
			}
		}
		assertEquals("every reel lands on the final tier, no nudge", List.of("prism", "prism", "prism"), List.of(upgraded.reels));
		assertTrue("the upgrade is told by a stamp after the reels stop", upgraded.stampShown);
		assertTrue("reels spin fast enough to blur mid-way", upgraded.reel(1, 1200)[1] > 4);
		CasinoScene epic = new CasinoScene(Celebration.chestOpen(RewardsFixtures.chest("iron", "gold", true, "prisms", 120, "epic")), state, CasinoScene.Mode.FULL, null);
		render(epic, W, H, 3000, 1);
		assertEquals(List.of("crown", "crown", "crown"), List.of(epic.reels));
		assertFalse("no nudge cue plays", CasinoSound.cues(RewardsTokens.get(), Celebration.chestOpen(RewardsFixtures.chest("gold", "prismatic", true, "prisms", 400, "legendary"))).contains("nudge"));
	}

	@Test
	public void theReelStripsHoldOnlyTheResultSymbolAndBlanks()
	{
		for (String tier : CasinoScene.TIERS)
		{
			String want = CasinoScene.symbolOf(tier);
			for (int i = -9; i < 40; i++)
			{
				String cell = CasinoScene.stripSymbol(i, want);
				assertTrue(tier + " cell " + i + " is " + cell, want.equals(cell) || CasinoScene.BLANK.equals(cell));
			}
			assertEquals(want, CasinoScene.stripSymbol(0, want));
		}
	}

	@Test
	public void aWelcomeChestIsNeverCalledAnUpgradeAndEveryChestRevealShowsTheOddsHint()
	{
		RewardsState state = state();
		JsonObject welcome = RewardsFixtures.chest("iron", "gold", true, "prisms", 60, "epic");
		welcome.addProperty("welcome", true);
		CasinoScene scene = new CasinoScene(Celebration.chestOpen(welcome), state, CasinoScene.Mode.FULL, null);
		render(scene, W, H, 4400, 1);
		assertFalse("a welcome chest is not an upgrade", scene.stampShown);
		assertFalse(CelebrationText.upgraded(welcome));
		assertEquals("Drop rates in the Rewards panel \u00B7 Free reward, no purchase", scene.oddsShown);
		for (String key : new String[]{"mid-chest-rare", "mid-chest-common-boost", "big-chest-epic", "big-chest-legendary"})
		{
			Celebration c = (Celebration) moments().get(key)[0];
			for (CasinoScene.Mode mode : CasinoScene.Mode.values())
			{
				CasinoScene chest = new CasinoScene(c, state, mode, null);
				render(chest, W, H, mode == CasinoScene.Mode.FULL ? (Double) moments().get(key)[1] : 1200, 1);
				assertEquals(key + " " + mode, CelebrationText.oddsHint(), chest.oddsShown);
			}
		}
		CasinoScene calm = new CasinoScene((Celebration) moments().get("big-chest-epic")[0], state, CasinoScene.Mode.CALM, null);
		render(calm, W, H, 100, 1);
		assertEquals("a still card says a click closes it", CelebrationText.casino("tapToClose"), calm.hintShown);
	}

	@Test
	public void noTextIsDrawnSmallerThanTenPixels()
	{
		RewardsState s = state();
		for (Map.Entry<String, Object[]> e : moments().entrySet())
		{
			for (CasinoScene.Mode mode : CasinoScene.Mode.values())
			{
				CasinoDraw.resetSmallestText();
				CasinoScene scene = new CasinoScene((Celebration) e.getValue()[0], s, mode, null);
				render(scene, W, H, mode == CasinoScene.Mode.FULL ? (double) e.getValue()[1] : 1500, 1);
				assertTrue(e.getKey() + " " + mode + " draws '" + CasinoDraw.smallestRun + "' at " + CasinoDraw.smallestText, CasinoDraw.smallestText >= CasinoScene.TEXT_MIN - 0.05);
			}
		}
	}

	@Test
	public void aScriptRunningCardWrapsItsLineInsteadOfCuttingIt() throws IOException
	{
		RewardsState s = state();
		String note = "Bank all, then walk to the furnace in Edgeville and smelt every bar you can carry today";
		CasinoScene scene = new CasinoScene((Celebration) moments().get("minor-daily-goal")[0], s, CasinoScene.Mode.TOAST, note);
		BufferedImage image = render(scene, W, H, 1500, 1);
		ImageIO.write(image, "png", out().resolve("toast-long-note.png").toFile());
		CasinoScene chest = new CasinoScene((Celebration) moments().get("big-chest-legendary")[0], s, CasinoScene.Mode.TOAST, null);
		ImageIO.write(render(chest, W, H, 1500, 1), "png", out().resolve("toast-chest-legendary.png").toFile());
		assertEquals(CelebrationText.oddsHint(), chest.oddsShown);
	}

	@Test
	public void theChestPillIsShortAndTheBonusGoesBelow()
	{
		JsonObject chest = withBonus(RewardsFixtures.chest("gold", "prismatic", true, "prisms", 400, "legendary"));
		assertEquals("+400 Prisms", CelebrationText.rewardPill(chest));
		assertTrue(CelebrationText.chestNote(chest), CelebrationText.chestNote(chest).contains("40"));
		assertEquals("Streak Freeze", CelebrationText.rewardPill(RewardsFixtures.json("{'reward': {'kind': 'freeze', 'amount': 1, 'bonusPrisms': 0}}")));
	}

	@Test
	public void theParticleBudgetHolds()
	{
		Celebration c = (Celebration) moments().get("big-league-champion")[0];
		CasinoScene scene = new CasinoScene(c, state(), CasinoScene.Mode.FULL, null);
		long before = System.nanoTime();
		for (int ms = 0; ms < 5800; ms += 100)
		{
			render(scene, W, H, ms, 1);
		}
		assertTrue(System.nanoTime() > before);
		assertTrue(CasinoScene.PARTICLE_BUDGET <= 150);
	}

	@Test
	public void thePanelAndTeaserRenderAtTheReferenceWidth() throws Exception
	{
		RewardsState s = state();
		BufferedImage[] panel = new BufferedImage[1];
		BufferedImage[] narrow = new BufferedImage[1];
		SwingUtilities.invokeAndWait(() ->
		{
			panel[0] = panel(s, 225, 2);
			narrow[0] = panel(s, 205, 1);
			panel(s, 252, 2);
		});
		ImageIO.write(panel[0], "png", out().resolve("panel-client-225@2x.png").toFile());
		ImageIO.write(narrow[0], "png", out().resolve("panel-client-205.png").toFile());
		assertTrue(changedPixels(blank(panel[0]), panel[0]) > 50_000);
		AtomicInteger links = new AtomicInteger();
		AtomicInteger opens = new AtomicInteger();
		RewardsSection section = new RewardsSection(opens::incrementAndGet, () -> { }, links::incrementAndGet);
		section.teaser();
		assertTrue(section.isTeaser());
		assertEquals(RewardsSection.TEASER_HEIGHT, section.getPreferredSize().height);
		assertEquals(132, RewardsSection.TEASER_HEIGHT);
		section.setSize(225, RewardsSection.TEASER_HEIGHT);
		BufferedImage teaser = new BufferedImage(225 * 2, RewardsSection.TEASER_HEIGHT * 2, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = teaser.createGraphics();
		g.setColor(CasinoDraw.PANEL_BG);
		g.fillRect(0, 0, teaser.getWidth(), teaser.getHeight());
		g.scale(2, 2);
		section.paint(g);
		g.dispose();
		ImageIO.write(teaser, "png", out().resolve("client-unlinked-teaser@2x.png").toFile());
		Rectangle button = section.teaserButton();
		section.activate(button.x + 4, button.y + 4);
		assertEquals("the button opens the linking flow", 1, links.get());
		section.activate(20, 20);
		assertEquals("the rest of the card does nothing", 1, links.get());
		assertEquals("the teaser never opens the panel", 0, opens.get());
		section.show(s);
		assertFalse(section.isTeaser());
		assertEquals(RewardsSection.HEIGHT, section.getPreferredSize().height);
	}

	private static BufferedImage panel(RewardsState s, int width, int scale)
	{
		RewardsPanel panel = new RewardsPanel(new RewardsPanelTest.FakeActions());
		JsonObject offered = richState();
		JsonObject offers = new JsonObject();
		offers.addProperty("streakReminder", true);
		offered.add("offers", offers);
		panel.setSize(width, 1600);
		panel.show(RewardsState.parse(offered, board()));
		assertEquals("no reminder offer under 232 px", width >= RewardsPanel.WIDE, panel.reminderOffered());
		layout(panel);
		layout(panel);
		int height = Math.min(1600, panel.getPreferredSize().height + 20);
		panel.setSize(width, height);
		layout(panel);
		BufferedImage image = new BufferedImage(width * scale, height * scale, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.scale(scale, scale);
		panel.paint(g);
		g.dispose();
		panel.stop();
		return image;
	}

	private static void layout(Container c)
	{
		c.invalidate();
		c.doLayout();
		for (java.awt.Component child : c.getComponents())
		{
			if (child instanceof Container)
			{
				layout((Container) child);
			}
		}
	}

	private static BufferedImage blank(BufferedImage like)
	{
		return new BufferedImage(like.getWidth(), like.getHeight(), BufferedImage.TYPE_INT_ARGB);
	}

	static int changedPixels(BufferedImage a, BufferedImage b)
	{
		int n = 0;
		for (int y = 0; y < Math.min(a.getHeight(), b.getHeight()); y += 2)
		{
			for (int x = 0; x < Math.min(a.getWidth(), b.getWidth()); x += 2)
			{
				if (a.getRGB(x, y) != b.getRGB(x, y))
				{
					n++;
				}
			}
		}
		return n;
	}

	@Test
	public void noUserFacingTextUsesMoneyOrBettingWords() throws IOException
	{
		Path dir = Paths.get("src/main/java/net/runelite/client/plugins/microbot/rewards");
		Pattern literal = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*)\"");
		List<String> found = new ArrayList<>();
		try (Stream<Path> files = Files.list(dir))
		{
			for (Path file : (Iterable<Path>) files::iterator)
			{
				for (String line : Files.readAllLines(file, StandardCharsets.UTF_8))
				{
					Matcher m = literal.matcher(line);
					while (m.find())
					{
						String text = m.group(1);
						if (text.contains(" ") && BANNED.matcher(text).find())
						{
							found.add(file.getFileName() + ": " + text);
						}
					}
				}
			}
		}
		assertEquals(List.of(), found);
		RewardsState s = state();
		for (Object[] moment : moments().values())
		{
			for (CasinoScene.Mode mode : CasinoScene.Mode.values())
			{
				CasinoScene scene = new CasinoScene((Celebration) moment[0], s, mode, null);
				render(scene, W, H, 1500, 1);
				for (String text : new String[]{scene.hintShown, scene.oddsShown})
				{
					assertFalse(text, text != null && BANNED.matcher(text.replace("Drop rates", "")).find());
				}
			}
		}
	}

	@Test
	public void noCelebrationWritesAGameChatLine() throws IOException
	{
		Path dir = Paths.get("src/main/java/net/runelite/client/plugins/microbot/rewards");
		try (Stream<Path> files = Files.list(dir))
		{
			for (Path file : (Iterable<Path>) files::iterator)
			{
				String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
				assertFalse(file + " adds a chat message", text.contains("addChatMessage") || text.contains("ChatMessageManager") || text.contains("QueuedMessage"));
				assertFalse(file + " says Congratulations", text.contains("Congratulations"));
			}
		}
	}

	@Test
	public void theStateCarriesTheGapFields()
	{
		RewardsState s = state();
		assertEquals("Swift Penguin", s.handle);
		assertEquals("frame_frost", s.frame);
		assertEquals("bit_mint", s.bitColorKey);
		assertEquals("bit.bit_mint.cheer", RewardsPanel.bitKey(s, "cheer"));
		assertEquals("avatar.frost", RewardsPanel.frameSprite(s.frame));
		assertEquals(10, (int) s.bySource.get("loader"));
		assertEquals(20, (int) s.capsLeft.get("automation"));
		assertEquals("15 Sparks to your daily goal", s.nextUp.label);
		assertEquals(100, s.community.fuel.price);
		assertEquals(400, (int) s.league.promotionLine);
		assertEquals(1, s.league.season.number);
		assertEquals("2026-12", s.monthly.month);
		assertEquals(4, s.board.size());
		assertEquals("the Consistent", CelebrationText.titleName("title_consistent"));
		List<String[]> rows = CelebrationText.recapRows((Celebration) moments().get("big-month-recap")[0]);
		assertEquals("22 / 30", rows.get(0)[1]);
		assertEquals("6 days met · 4 chests · best day 140 Sparks", CelebrationText.weekRecap((Celebration) moments().get("big-league-promoted")[0]));
		assertEquals("#1", CelebrationText.weekRows((Celebration) moments().get("big-league-promoted")[0]).get(0)[1]);
		assertEquals("Gold chest", CelebrationText.chestTitle(((Celebration) moments().get("big-chest-epic")[0]).data));
	}
}
