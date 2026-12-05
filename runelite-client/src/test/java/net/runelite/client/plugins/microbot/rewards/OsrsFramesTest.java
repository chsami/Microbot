package net.runelite.client.plugins.microbot.rewards;

import static net.runelite.client.plugins.microbot.rewards.RewardsFixtures.parsed;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import org.junit.Test;

public class OsrsFramesTest
{
	static final int W = 765;
	static final int H = 503;
	static final Rectangle VIEW = new Rectangle(4, 4, 512, 334);
	static final Rectangle FIXED = new Rectangle(0, 0, W, H);
	static final String AT = "2026-12-04T20:59:59Z";

	static final class DumpAssets implements GameAssets
	{
		private static final Pattern LINE = Pattern.compile("\\s*(\\d+)-0-\\d+x\\d+\\.png offset=(-?\\d+),(-?\\d+) max=(\\d+)x(\\d+)");
		private final Map<Integer, BufferedImage> sprites = new HashMap<>();
		private final Path root;
		private final Map<Integer, CacheFont> fonts = new HashMap<>();

		DumpAssets(Path root) throws IOException
		{
			this.root = root;
			for (String line : Files.readAllLines(root.resolve("sprites/manifest.txt")))
			{
				Matcher m = LINE.matcher(line);
				if (!m.matches())
				{
					continue;
				}
				int id = Integer.parseInt(m.group(1));
				File png = root.resolve("sprites").resolve(line.trim().split(" ")[0]).toFile();
				BufferedImage raw = ImageIO.read(png);
				BufferedImage padded = new BufferedImage(Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5)), BufferedImage.TYPE_INT_ARGB);
				padded.getGraphics().drawImage(raw, Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)), null);
				sprites.put(id, padded);
			}
		}

		@Override
		public BufferedImage sprite(int id)
		{
			return sprites.get(id);
		}

		@Override
		public BufferedImage item(int id)
		{
			File png = root.resolve("items").resolve(id + ".png").toFile();
			try
			{
				if (!png.exists())
				{
					return null;
				}
				BufferedImage raw = ImageIO.read(png);
				BufferedImage argb = new BufferedImage(raw.getWidth(), raw.getHeight(), BufferedImage.TYPE_INT_ARGB);
				argb.getGraphics().drawImage(raw, 0, 0, null);
				return argb;
			}
			catch (IOException e)
			{
				return null;
			}
		}

		@Override
		public CacheFont font(int id)
		{
			return fonts.computeIfAbsent(id, this::readFont);
		}

		private CacheFont readFont(int id)
		{
			Path file = root.resolve("fonts").resolve("font-" + id + ".json");
			if (!Files.exists(file))
			{
				return null;
			}
			try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8))
			{
				JsonObject o = new JsonParser().parse(reader).getAsJsonObject();
				int[] advances = new int[256];
				JsonArray adv = o.getAsJsonArray("advances");
				for (int i = 0; i < 256; i++)
				{
					advances[i] = adv.get(i).getAsInt();
				}
				CacheFont.Glyph[] glyphs = new CacheFont.Glyph[256];
				JsonArray list = o.getAsJsonArray("glyphs");
				for (int i = 0; i < 256 && i < list.size(); i++)
				{
					if (!list.get(i).isJsonObject())
					{
						continue;
					}
					JsonObject g = list.get(i).getAsJsonObject();
					int w = g.get("w").getAsInt();
					int h = g.get("h").getAsInt();
					boolean[] on = new boolean[w * h];
					JsonArray rows = g.getAsJsonArray("rows");
					for (int y = 0; y < h && y < rows.size(); y++)
					{
						String row = rows.get(y).getAsString();
						for (int x = 0; x < w && x < row.length(); x++)
						{
							on[y * w + x] = row.charAt(x) == '1';
						}
					}
					glyphs[i] = new CacheFont.Glyph(g.get("x").getAsInt(), g.get("y").getAsInt(), w, h, on);
				}
				return new CacheFont(o.get("ascent").getAsInt(), advances, glyphs);
			}
			catch (IOException | RuntimeException e)
			{
				return null;
			}
		}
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

	static Map<String, Object[]> moments()
	{
		Map<String, Object[]> m = new LinkedHashMap<>();
		m.put("big-streak-milestone", new Object[]{parsed("b1", "streak_milestone", "client", 1, AT, "{'days': 30, 'flameTier': 'inferno', 'chestId': 'ch_12', 'freezes': 1}"), 2600.0});
		m.put("big-streak-milestone-countup", new Object[]{parsed("b1", "streak_milestone", "client", 1, AT, "{'days': 30, 'flameTier': 'inferno', 'chestId': 'ch_12'}"), 1100.0});
		m.put("big-chest-epic", new Object[]{Celebration.chestOpen(RewardsFixtures.chest("iron", "gold", true, "prisms", 120, "epic")), 2200.0});
		m.put("big-chest-epic-shake", new Object[]{Celebration.chestOpen(RewardsFixtures.chest("iron", "gold", true, "prisms", 120, "epic")), 1000.0});
		m.put("big-chest-legendary", new Object[]{Celebration.chestOpen(withBonus(RewardsFixtures.chest("gold", "prismatic", true, "freeze", 1, "legendary"))), 2400.0});
		m.put("big-league-promoted", new Object[]{parsed("b2", "league_result", "server", 1, AT,
			"{'week': '2026-W48', 'tier': 'iron', 'newTier': 'steel', 'rank': 1, 'result': 'promoted', 'prisms': 50, 'sparks': 520, 'daysMet': 6, 'chestsOpened': 4, 'bestDay': {'day': '2026-11-27', 'sparks': 140}}"), 2000.0});
		m.put("big-league-champion", new Object[]{parsed("b3", "league_result", "server", 1, AT,
			"{'week': '2026-W48', 'tier': 'dragon', 'newTier': 'dragon', 'rank': 1, 'result': 'champion', 'prisms': 100, 'sparks': 1300, 'daysMet': 7, 'chestsOpened': 6,"
				+ "'seasonEnd': {'season': 1, 'startTier': 'mithril', 'frame': 'frame_season_1'}}"), 2000.0});
		m.put("big-monthly-badge", new Object[]{parsed("b4", "monthly_badge", "server", 2, AT, "{'month': '2026-12', 'key': 'frost'}"), 2000.0});
		m.put("big-welcome", new Object[]{parsed("b5", "prism_rain", "server", 4, AT, "{'amount': 100, 'reason': 'welcome'}"), 2000.0});
		m.put("big-month-recap", new Object[]{parsed("b6", "month_recap", "server", 4, AT,
			"{'month': '2026-11', 'key': 'ash', 'daysMet': 22, 'sparks': 3400, 'longestStreak': 14, 'quests': 40, 'badge': {'key': 'ash', 'progress': 25, 'target': 25, 'done': true}}"), 2000.0});
		m.put("mid-chest-rare", new Object[]{Celebration.chestOpen(RewardsFixtures.chest("wooden", "wooden", false, "prisms", 25, "rare")), 2000.0});
		m.put("mid-chest-common-boost", new Object[]{Celebration.chestOpen(RewardsFixtures.chest("iron", "iron", false, "boost", 15, "common")), 2000.0});
		m.put("mid-league-stayed", new Object[]{parsed("m1", "league_result", "server", 1, AT,
			"{'week': '2026-W48', 'tier': 'steel', 'newTier': 'steel', 'rank': 5, 'result': 'stayed', 'prisms': 0, 'sparks': 300, 'daysMet': 4, 'chestsOpened': 2}"), 1500.0});
		m.put("mid-league-demoted", new Object[]{parsed("m2", "league_result", "server", 1, AT,
			"{'week': '2026-W48', 'tier': 'steel', 'newTier': 'iron', 'rank': 9, 'result': 'demoted', 'sparks': 80, 'daysMet': 1, 'chestsOpened': 0}"), 1500.0});
		m.put("mid-league-unranked", new Object[]{parsed("m3", "league_result", "server", 1, AT, "{'week': '2026-W48', 'tier': 'bronze', 'result': 'unranked'}"), 1500.0});
		m.put("mid-streak-lost", new Object[]{parsed("m4", "streak_lost", "server", 2, AT, "{'lost': 23, 'repairUntil': '2026-12-06T23:00:00Z'}"), 1500.0});
		m.put("mid-streak-repaired", new Object[]{parsed("m5", "streak_repaired", "client", 2, AT, "{'streak': 23}"), 1500.0});
		m.put("minor-daily-goal", new Object[]{parsed("n1", "daily_goal", "client", 3, AT, "{'sparks': 45, 'goal': 40}"), 2000.0});
		m.put("minor-streak-extended", new Object[]{parsed("n2", "streak_extended", "client", 2, AT, "{'from': 23, 'to': 24, 'flameTier': 'blaze', 'tierChanged': false}"), 2000.0});
		m.put("minor-quest-complete", new Object[]{parsed("n3", "quest_complete", "client", 3, AT, "{'slot': 2, 'key': 'manual_start', 'chestId': 'ch_13', 'chestTier': 'iron', 'allDone': false}"), 2000.0});
		m.put("minor-freeze-used", new Object[]{parsed("n4", "freeze_used", "server", 2, AT, "{'day': '2026-12-03', 'streak': 23, 'freezesLeft': 1}"), 2000.0});
		m.put("minor-boost-started", new Object[]{parsed("n5", "boost_started", "client", 4, AT, "{'kind': 'spark2x', 'endsAt': '2026-12-04T21:14:59Z', 'reason': 'chest'}"), 2000.0});
		m.put("minor-prism-rain", new Object[]{parsed("n6", "prism_rain", "server", 4, AT, "{'amount': 40, 'reason': 'admin'}"), 2000.0});
		m.put("minor-achievement", new Object[]{parsed("n7", "achievement_tier", "server", 2, AT, "{'family': 'woodcutting', 'tier': 2, 'title': 'Woodcutter', 'prisms': 30}"), 2000.0});
		m.put("minor-chest-ready", new Object[]{parsed("n8", "chest_ready", "server", 5, AT, "{'chestId': 'ch_20', 'tier': 'gold'}"), 2000.0});
		return m;
	}

	private static JsonObject withBonus(JsonObject chest)
	{
		chest.getAsJsonObject("reward").addProperty("bonusPrisms", 40);
		return chest;
	}

	static BufferedImage game(Rectangle view)
	{
		BufferedImage image = new BufferedImage(view.x * 2 + view.width + (view == VIEW ? 241 : 0), view.y * 2 + view.height + (view == VIEW ? 157 : 0), BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.setColor(new Color(0x3A4A22));
		g.fillRect(0, 0, image.getWidth(), image.getHeight());
		g.setColor(new Color(0x4A5A2C));
		for (int y = 0; y < image.getHeight(); y += 16)
		{
			for (int x = (y / 16) % 2 * 16; x < image.getWidth(); x += 32)
			{
				g.fillRect(x, y, 16, 16);
			}
		}
		g.dispose();
		return image;
	}

	static BufferedImage render(GameAssets assets, Celebration c, RewardsState state, OsrsScene.Mode mode, Rectangle view, double ms)
	{
		BufferedImage image = game(view);
		Graphics2D g = image.createGraphics();
		OsrsScene scene = new OsrsScene(c, state, mode, PixelArt.get(), new OsrsUi(assets), null);
		assertTrue(c.kind + " still plays at " + ms, scene.draw(g, view, ms));
		g.dispose();
		return image;
	}

	static RewardsState state()
	{
		return RewardsState.parse(richState(), board());
	}

	static Path out(String variant)
	{
		String dir = System.getenv("REWARDS_FRAMES");
		if (dir == null || dir.isEmpty())
		{
			return null;
		}
		Path path = Paths.get(dir, variant);
		path.toFile().mkdirs();
		return path;
	}

	static List<Object[]> variants() throws IOException
	{
		List<Object[]> list = new ArrayList<>();
		list.add(new Object[]{"fallback", GameAssets.NONE});
		String dump = System.getenv("REWARDS_DUMP");
		if (dump != null && Files.isDirectory(Paths.get(dump, "sprites")))
		{
			list.add(new Object[]{"real", new DumpAssets(Paths.get(dump))});
		}
		return list;
	}

	@Test
	public void everyMomentDrawsInItsOsrsFrame() throws IOException
	{
		RewardsState state = state();
		for (Object[] variant : variants())
		{
			GameAssets assets = (GameAssets) variant[1];
			Path dir = out((String) variant[0]);
			for (Map.Entry<String, Object[]> e : moments().entrySet())
			{
				Celebration c = (Celebration) e.getValue()[0];
				double ms = (Double) e.getValue()[1];
				BufferedImage before = game(FIXED);
				BufferedImage image = render(assets, c, state, OsrsScene.Mode.FULL, FIXED, ms);
				OsrsScene.Size size = OsrsScene.size(RewardsTokens.get(), c);
				assertEquals(e.getKey(), e.getKey().substring(0, e.getKey().indexOf('-')), size.name().toLowerCase());
				Rectangle box = changed(before, image);
				assertNotNull(e.getKey() + " draws something", box);
				if (size == OsrsScene.Size.BIG)
				{
					Rectangle scroll = new Rectangle((W - OsrsScene.SCROLL_W) / 2, (H - OsrsScene.SCROLL_H) / 2, OsrsScene.SCROLL_W, OsrsScene.SCROLL_H);
					assertTrue(e.getKey() + " stays inside the centred scroll box: " + box, scroll.contains(box));
					assertEquals(e.getKey() + " the scroll paper starts at its left edge", scroll.x + 16, box.x);
				}
				else if (size == OsrsScene.Size.MINOR)
				{
					assertEquals(e.getKey() + " popup sits at the top", OsrsScene.POPUP_TOP, box.y);
					assertTrue(e.getKey() + " popup is small: " + box, box.height < 100);
				}
				else
				{
					assertTrue(e.getKey() + " window sits in the middle: " + box, box.y > 100 && box.y + box.height < H - 100);
				}
				if (dir != null)
				{
					ImageIO.write(image, "png", dir.resolve(e.getKey() + ".png").toFile());
				}
			}
			if (dir != null)
			{
				Celebration milestone = (Celebration) moments().get("big-streak-milestone")[0];
				ImageIO.write(render(assets, milestone, state, OsrsScene.Mode.FULL, VIEW, 2600), "png", dir.resolve("fixed-view-streak-milestone.png").toFile());
				ImageIO.write(render(assets, milestone, state, OsrsScene.Mode.TOAST, FIXED, 500), "png", dir.resolve("toast-script-running.png").toFile());
				ImageIO.write(render(assets, milestone, state, OsrsScene.Mode.CALM, FIXED, 400), "png", dir.resolve("reduced-streak-milestone.png").toFile());
				BufferedImage note = game(FIXED);
				Graphics2D g = note.createGraphics();
				new OsrsScene(milestone, state, OsrsScene.Mode.TOAST, PixelArt.get(), new OsrsUi(assets), CelebrationText.more(3)).draw(g, FIXED, 500);
				g.dispose();
				ImageIO.write(note, "png", dir.resolve("toast-more.png").toFile());
			}
		}
	}

	@Test
	public void theReducedBigMomentIsOneStillFrame()
	{
		RewardsState state = state();
		for (String key : new String[]{"big-streak-milestone", "big-chest-epic", "big-league-promoted", "big-welcome"})
		{
			Celebration c = (Celebration) moments().get(key)[0];
			BufferedImage early = render(GameAssets.NONE, c, state, OsrsScene.Mode.CALM, FIXED, 400);
			BufferedImage late = render(GameAssets.NONE, c, state, OsrsScene.Mode.CALM, FIXED, 2000);
			assertNull(key + " frames at 400 and 2000 ms are identical", changed(early, late));
		}
	}

	@Test
	public void noScrollTextRunsUnderBit() throws IOException
	{
		RewardsState state = state();
		for (Object[] variant : variants())
		{
			GameAssets assets = (GameAssets) variant[1];
			for (Map.Entry<String, Object[]> e : moments().entrySet())
			{
				Celebration c = (Celebration) e.getValue()[0];
				if (OsrsScene.size(RewardsTokens.get(), c) != OsrsScene.Size.BIG)
				{
					continue;
				}
				for (OsrsScene.Mode mode : new OsrsScene.Mode[]{OsrsScene.Mode.FULL, OsrsScene.Mode.CALM})
				{
					for (double ms : new double[]{(Double) e.getValue()[1], 1500, 2400})
					{
						OsrsScene scene = new OsrsScene(c, state, mode, PixelArt.get(), new OsrsUi(assets), null);
						BufferedImage image = game(FIXED);
						Graphics2D g = image.createGraphics();
						scene.draw(g, FIXED, ms);
						g.dispose();
						if (scene.bitBox.isEmpty())
						{
							continue;
						}
						assertFalse(e.getKey() + " records its scroll text", scene.inked.isEmpty());
						for (Rectangle run : scene.inked)
						{
							assertFalse(e.getKey() + " " + variant[0] + " " + mode + " at " + ms + ": text " + run + " runs under Bit " + scene.bitBox, run.intersects(scene.bitBox));
						}
					}
				}
			}
		}
	}

	@Test
	public void theWelcomeLineWrapsBesideBitInsteadOfUnderIt()
	{
		Celebration c = (Celebration) moments().get("big-welcome")[0];
		OsrsScene scene = new OsrsScene(c, state(), OsrsScene.Mode.CALM, PixelArt.get(), new OsrsUi(GameAssets.NONE), null);
		Graphics2D g = game(FIXED).createGraphics();
		scene.draw(g, FIXED, 0);
		g.dispose();
		int x = (W - OsrsScene.SCROLL_W) / 2;
		int lines = 0;
		for (Rectangle run : scene.inked)
		{
			if (run.y + run.height > (H - OsrsScene.SCROLL_H) / 2 + 230)
			{
				lines++;
				assertTrue("line starts right of Bit: " + run, run.x >= x + OsrsScene.TEXT_LEFT);
			}
		}
		assertEquals("the first-item line wraps onto the two lower scroll lines", 2, lines);
	}

	@Test
	public void thePopupOpensAndClosesLikeTheGamePopup() throws IOException
	{
		RewardsState state = state();
		Celebration c = (Celebration) moments().get("minor-daily-goal")[0];
		OsrsScene scene = new OsrsScene(c, state, OsrsScene.Mode.FULL, PixelArt.get(), new OsrsUi(GameAssets.NONE), null);
		assertEquals("the open and close come on top of the hold", RewardsTokens.get().num(0, "durationMs", "daily_goal") + 2 * OsrsScene.POPUP_IN_MS, scene.duration(), 0.01);
		Rectangle full = box(scene, OsrsScene.POPUP_IN_MS + 500);
		Rectangle first = box(scene, 0);
		assertEquals("the popup starts as a thin line", 2, first.height);
		assertTrue("the line starts narrow: " + first, first.width < full.width / 4);
		assertEquals("the line grows from the centre", full.x + full.width / 2, first.x + first.width / 2, 1);
		Rectangle wide = box(scene, OsrsScene.POPUP_GROW_MS - 1);
		assertEquals("the line stays thin while it widens", 2, wide.height);
		assertTrue("the line widens", wide.width > first.width);
		Rectangle opening = box(scene, OsrsScene.POPUP_GROW_MS + OsrsScene.POPUP_OPEN_MS / 2);
		assertEquals("full width before it opens down", full.width, opening.width);
		assertTrue("it opens out from the line: " + opening, opening.height > 2 && opening.height < full.height);
		assertEquals("fully open at the top of the view", OsrsScene.POPUP_TOP, full.y);
		assertEquals("open until the close starts", full, box(scene, scene.duration() - OsrsScene.POPUP_IN_MS - 1));
		Rectangle closing = box(scene, scene.duration() - 1);
		assertEquals("it closes back to a thin line", 2, closing.height);
		assertTrue("and narrows away: " + closing, closing.width < full.width / 4);
		for (int ms = 0; ms < scene.duration(); ms += OsrsScene.POPUP_STEP_MS)
		{
			Rectangle b = box(scene, ms);
			assertTrue("every step stays inside the popup: " + b + " at " + ms, full.contains(b));
		}
		OsrsScene calm = new OsrsScene(c, state, OsrsScene.Mode.CALM, PixelArt.get(), new OsrsUi(GameAssets.NONE), null);
		assertEquals(OsrsScene.CALM_MS, calm.duration());
		Rectangle still = box(calm, 0);
		assertEquals("reduced shows the whole popup at once", full.height, still.height);
		assertEquals("reduced keeps it whole until it goes", still, box(calm, calm.duration() - 1));
		OsrsScene toast = new OsrsScene(c, state, OsrsScene.Mode.TOAST, PixelArt.get(), new OsrsUi(GameAssets.NONE), null);
		assertEquals("the script-running popup opens the same way", 2, box(toast, 0).height);
		BufferedImage early = render(GameAssets.NONE, c, state, OsrsScene.Mode.FULL, FIXED, 0);
		Rectangle drawn = changed(game(FIXED), early);
		assertNotNull("the first frame shows the line", drawn);
		assertTrue("nothing outside the line is drawn: " + drawn, drawn.height <= 2);
		for (Object[] variant : variants())
		{
			Path dir = out((String) variant[0]);
			if (dir == null)
			{
				continue;
			}
			for (int ms : new int[]{0, 300, 600, 900, 1150, 1500})
			{
				ImageIO.write(render((GameAssets) variant[1], c, state, OsrsScene.Mode.FULL, FIXED, ms), "png", dir.resolve("popup-open-" + ms + "ms.png").toFile());
			}
			ImageIO.write(render((GameAssets) variant[1], c, state, OsrsScene.Mode.FULL, FIXED, scene.duration() - 1150), "png", dir.resolve("popup-closing-1150ms-left.png").toFile());
			ImageIO.write(render((GameAssets) variant[1], c, state, OsrsScene.Mode.FULL, FIXED, scene.duration() - 400), "png", dir.resolve("popup-closing-400ms-left.png").toFile());
			ImageIO.write(render((GameAssets) variant[1], c, state, OsrsScene.Mode.CALM, FIXED, 0), "png", dir.resolve("popup-reduced-0ms.png").toFile());
		}
	}

	private static Rectangle box(OsrsScene scene, double ms)
	{
		Graphics2D g = game(FIXED).createGraphics();
		assertTrue("still showing at " + ms, scene.draw(g, FIXED, ms));
		g.dispose();
		return new Rectangle(scene.popupBox);
	}

	@Test
	public void panelWarningsReadOnTheStone()
	{
		assertTrue("warning text contrast " + contrast(OsrsUi.WARN, OsrsUi.STONE), contrast(OsrsUi.WARN, OsrsUi.STONE) >= 4.5);
	}

	private static double contrast(Color a, Color b)
	{
		double la = luminance(a);
		double lb = luminance(b);
		return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
	}

	private static double luminance(Color c)
	{
		double[] v = {c.getRed() / 255.0, c.getGreen() / 255.0, c.getBlue() / 255.0};
		for (int i = 0; i < 3; i++)
		{
			v[i] = v[i] <= 0.03928 ? v[i] / 12.92 : Math.pow((v[i] + 0.055) / 1.055, 2.4);
		}
		return 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2];
	}

	@Test
	public void bitStandsClearOfTheScrollArt() throws IOException
	{
		RewardsState state = state();
		for (Object[] variant : variants())
		{
			GameAssets assets = (GameAssets) variant[1];
			for (Map.Entry<String, Object[]> e : moments().entrySet())
			{
				Celebration c = (Celebration) e.getValue()[0];
				if (OsrsScene.size(RewardsTokens.get(), c) != OsrsScene.Size.BIG)
				{
					continue;
				}
				for (double ms : new double[]{(Double) e.getValue()[1], 1500, 2400, 4000})
				{
					OsrsScene scene = new OsrsScene(c, state, OsrsScene.Mode.FULL, PixelArt.get(), new OsrsUi(assets), null);
					Graphics2D g = game(FIXED).createGraphics();
					boolean showing = scene.draw(g, FIXED, ms);
					g.dispose();
					if (!showing || scene.bitImage == null)
					{
						continue;
					}
					for (OsrsScene.Placed art : scene.placed)
					{
						assertFalse(e.getKey() + " " + variant[0] + " at " + ms + ": Bit touches the art at " + art.x + "," + art.y, touches(scene.bitImage, scene.bitBox.x, scene.bitBox.y, art));
					}
				}
			}
		}
	}

	private static boolean touches(BufferedImage bit, int bx, int by, OsrsScene.Placed art)
	{
		for (int y = 0; y < bit.getHeight(); y++)
		{
			for (int x = 0; x < bit.getWidth(); x++)
			{
				if ((bit.getRGB(x, y) >>> 24) == 0)
				{
					continue;
				}
				int ax = bx + x - art.x;
				int ay = by + y - art.y;
				if (ax >= 0 && ay >= 0 && ax < art.image.getWidth() && ay < art.image.getHeight() && (art.image.getRGB(ax, ay) >>> 24) != 0)
				{
					return true;
				}
			}
		}
		return false;
	}

	@Test
	public void theChestShakesInWholePixelsThenSwapsTier()
	{
		RewardsState state = state();
		Celebration c = (Celebration) moments().get("big-chest-epic")[0];
		BufferedImage still = render(GameAssets.NONE, c, state, OsrsScene.Mode.FULL, FIXED, 200);
		BufferedImage left = render(GameAssets.NONE, c, state, OsrsScene.Mode.FULL, FIXED, 960);
		BufferedImage right = render(GameAssets.NONE, c, state, OsrsScene.Mode.FULL, FIXED, 1020);
		assertNotNull("the chest moves during the shake", changed(still, left));
		assertNotNull("the shake steps every 60 ms", changed(left, right));
		BufferedImage after = render(GameAssets.NONE, c, state, OsrsScene.Mode.FULL, FIXED, 3000);
		BufferedImage later = render(GameAssets.NONE, c, state, OsrsScene.Mode.FULL, FIXED, 3002);
		Rectangle twinkleOnly = changed(after, later);
		assertTrue("after the reveal only twinkles change: " + twinkleOnly, twinkleOnly == null || twinkleOnly.width <= 16);
	}

	@Test
	public void theCountUpLandsOnTheStreak()
	{
		RewardsState state = state();
		Celebration c = (Celebration) moments().get("big-streak-milestone")[0];
		BufferedImage end = render(GameAssets.NONE, c, state, OsrsScene.Mode.FULL, FIXED, 1800);
		BufferedImage mid = render(GameAssets.NONE, c, state, OsrsScene.Mode.FULL, FIXED, 1000);
		BufferedImage calm = render(GameAssets.NONE, c, state, OsrsScene.Mode.CALM, FIXED, 10);
		int y = (H - OsrsScene.SCROLL_H) / 2 + 196;
		Rectangle numberRow = new Rectangle((W - 120) / 2, y - 30, 120, 34);
		assertNotNull("the number counts up", changed(crop(mid, numberRow), crop(end, numberRow)));
		assertNull("reduced shows the end number", changed(crop(calm, numberRow), crop(end, numberRow)));
	}

	@Test
	public void theChatLinesFollowTheGameTemplates()
	{
		RewardsTokens tokens = RewardsTokens.get();
		RewardsState state = state();
		assertEquals("Congratulations, you've met your daily goal: <col=06600c>45/40 Sparks</col>.", CelebrationText.chat((Celebration) moments().get("minor-daily-goal")[0], state, tokens));
		assertEquals("Daily quest complete: <col=06600c>Start a script yourself</col>. Your Iron chest is ready.", CelebrationText.chat((Celebration) moments().get("minor-quest-complete")[0], state, tokens));
		assertEquals("Spark Boost active: 2x Sparks for 15 minutes.", CelebrationText.chat((Celebration) moments().get("minor-boost-started")[0], state, tokens));
		assertEquals("Congratulations, you have earned the <col=06600c>Frost</col> badge!", CelebrationText.chat((Celebration) moments().get("big-monthly-badge")[0], state, tokens));
		assertEquals("Your November recap is ready.", CelebrationText.chat((Celebration) moments().get("big-month-recap")[0], state, tokens));
		assertEquals("League week 2026-W48: rank 1 in the Iron League.", CelebrationText.chat((Celebration) moments().get("big-league-promoted")[0], state, tokens));
		assertNull("no template, no chat line", CelebrationText.chat((Celebration) moments().get("minor-chest-ready")[0], state, tokens));
	}

	@Test
	public void theStateCarriesTheGapFields()
	{
		RewardsState s = state();
		assertEquals("Swift Penguin", s.handle);
		assertEquals("frame_frost", s.frame);
		assertEquals("bit_mint", s.bitColorKey);
		assertEquals(10, (int) s.bySource.get("loader"));
		assertEquals(20, (int) s.capsLeft.get("automation"));
		assertEquals("15 Sparks to your daily goal", s.nextUp.label);
		assertEquals(100, s.community.fuel.price);
		assertEquals(400, (int) s.league.promotionLine);
		assertEquals(1, s.league.season.number);
		assertEquals("2026-12", s.monthly.month);
		assertEquals(4, s.board.size());
		assertEquals("the Consistent", CelebrationText.titleName("title_consistent"));
		assertEquals("the Ashwalker", CelebrationText.titleName("title_month_ash"));
		assertEquals("Ash Champion", CelebrationText.titleName("title_month_ash_holder"));
		List<String[]> rows = CelebrationText.recapRows((Celebration) moments().get("big-month-recap")[0]);
		assertEquals("22 / 30", rows.get(0)[1]);
		assertEquals("Ash", rows.get(4)[1]);
		assertEquals("6 days met · 4 chests · best day 140", CelebrationText.weekRecap((Celebration) moments().get("big-league-promoted")[0]));
		assertEquals("#1", CelebrationText.weekRows((Celebration) moments().get("big-league-promoted")[0]).get(0)[1]);
		assertEquals("You open the Gold chest and find: 120 Prisms.", CelebrationText.chat((Celebration) moments().get("big-chest-epic")[0], s, RewardsTokens.get()));
		assertFalse(RewardsState.parse(RewardsFixtures.state(3, "")).board.size() > 0);
	}

	@Test
	public void thePanelAndChipDrawInTheSidePanelStyle() throws Exception
	{
		RewardsState state = state();
		for (Object[] variant : variants())
		{
			GameAssets assets = (GameAssets) variant[1];
			Path dir = out((String) variant[0]);
			BufferedImage image = new BufferedImage(RewardsPanel.WIDTH + 20, 900, BufferedImage.TYPE_INT_ARGB);
			SwingUtilities.invokeAndWait(() ->
			{
				RewardsPanel panel = new RewardsPanel(new RewardsPanelTest.FakeActions(), assets);
				panel.show(state);
				panel.setSize(RewardsPanel.WIDTH + 20, 900);
				layoutAll(panel);
				Graphics2D g = image.createGraphics();
				panel.paint(g);
				g.dispose();
				panel.stop();
			});
			int orange = 0;
			for (int y = 0; y < 30; y++)
			{
				for (int x = 0; x < image.getWidth(); x++)
				{
					if ((image.getRGB(x, y) & 0xFFFFFF) == 0xFF981F)
					{
						orange++;
					}
				}
			}
			assertTrue("the panel title is OSRS orange: " + orange, orange > 10);
			BufferedImage chip = RewardsChipOverlay.draw(new OsrsUi(assets), PixelArt.get(), state);
			assertEquals(RewardsChipOverlay.HEIGHT, chip.getHeight());
			if (dir != null)
			{
				ImageIO.write(image, "png", dir.resolve("panel.png").toFile());
				ImageIO.write(PixelArt.scale(chip, 2), "png", dir.resolve("chip-2x.png").toFile());
			}
		}
	}

	private static void layoutAll(java.awt.Container c)
	{
		c.doLayout();
		for (java.awt.Component child : c.getComponents())
		{
			if (child instanceof java.awt.Container)
			{
				layoutAll((java.awt.Container) child);
			}
		}
	}

	static BufferedImage crop(BufferedImage image, Rectangle r)
	{
		return image.getSubimage(r.x, r.y, r.width, r.height);
	}

	static Rectangle changed(BufferedImage a, BufferedImage b)
	{
		int x0 = Integer.MAX_VALUE;
		int y0 = Integer.MAX_VALUE;
		int x1 = -1;
		int y1 = -1;
		for (int y = 0; y < a.getHeight(); y++)
		{
			for (int x = 0; x < a.getWidth(); x++)
			{
				if (a.getRGB(x, y) != b.getRGB(x, y))
				{
					x0 = Math.min(x0, x);
					y0 = Math.min(y0, y);
					x1 = Math.max(x1, x);
					y1 = Math.max(y1, y);
				}
			}
		}
		return x1 < 0 ? null : new Rectangle(x0, y0, x1 - x0 + 1, y1 - y0 + 1);
	}
}
