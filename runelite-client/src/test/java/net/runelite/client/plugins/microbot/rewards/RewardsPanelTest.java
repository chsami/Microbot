package net.runelite.client.plugins.microbot.rewards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import org.junit.Test;

public class RewardsPanelTest
{
	static final class FakeActions implements RewardsPanel.Actions
	{
		final AtomicInteger checkins = new AtomicInteger();
		final AtomicInteger fuels = new AtomicInteger();
		final List<String> reminders = new ArrayList<>();
		boolean checked;
		boolean low;

		@Override
		public void checkin()
		{
			checkins.incrementAndGet();
			checked = true;
		}

		@Override
		public boolean checkedInToday()
		{
			return checked;
		}

		@Override
		public void openChest(String id)
		{
		}

		@Override
		public void repair()
		{
		}

		@Override
		public void fuel()
		{
			fuels.incrementAndGet();
		}

		@Override
		public void remindMe()
		{
			reminders.add("remind");
		}

		@Override
		public void dismissReminder()
		{
			reminders.add("dismiss");
		}

		@Override
		public void openHub()
		{
		}

		@Override
		public void celebrations(RewardsConfig.Celebrations mode)
		{
		}

		@Override
		public RewardsConfig.Celebrations celebrations()
		{
			return RewardsConfig.Celebrations.FULL;
		}

		@Override
		public void sound(boolean on)
		{
		}

		@Override
		public boolean sound()
		{
			return false;
		}

		@Override
		public void chip(boolean on)
		{
		}

		@Override
		public boolean chip()
		{
			return false;
		}

		@Override
		public boolean lowCpu()
		{
			return low;
		}

		@Override
		public void opened()
		{
		}

		@Override
		public void turnOff()
		{
		}
	}

	@Test
	public void aClickAnywhereInThePanelChecksInOncePerDay() throws Exception
	{
		FakeActions actions = new FakeActions();
		RewardsPanel[] made = new RewardsPanel[1];
		SwingUtilities.invokeAndWait(() ->
		{
			made[0] = new RewardsPanel(actions);
			made[0].show(RewardsState.parse(RewardsFixtures.state(10, "")));
		});
		RewardsPanel panel = made[0];
		SwingUtilities.invokeAndWait(() ->
		{
			panel.dispatchEvent(new MouseEvent(panel, MouseEvent.MOUSE_PRESSED, 0, 0, 5, 5, 1, false, MouseEvent.BUTTON1));
			panel.dispatchEvent(new MouseEvent(panel, MouseEvent.MOUSE_PRESSED, 0, 0, 5, 5, 1, false, MouseEvent.BUTTON1));
		});
		assertEquals(1, actions.checkins.get());
		assertFalse("a hidden panel runs no timer", panel.animating());
	}

	@Test
	public void thePanelDrawsTheStreakGoalAndQuests() throws Exception
	{
		FakeActions actions = new FakeActions();
		BufferedImage image = new BufferedImage(RewardsPanel.WIDTH + 20, 780, BufferedImage.TYPE_INT_RGB);
		SwingUtilities.invokeAndWait(() ->
		{
			RewardsPanel panel = new RewardsPanel(actions);
			JsonObject offered = RewardsFixtures.state(10, "");
			JsonObject offers = new JsonObject();
			offers.addProperty("streakReminder", true);
			offered.add("offers", offers);
			panel.show(RewardsState.parse(offered));
			panel.setSize(RewardsPanel.WIDTH + 20, 780);
			layout(panel);
			Graphics2D g = image.createGraphics();
			panel.paint(g);
			g.dispose();
			panel.stop();
		});
		File out = new File("build", "rewards-frames");
		out.mkdirs();
		ImageIO.write(image, "png", new File(out, "panel.png"));
		int bright = 0;
		for (int y = 0; y < 200; y++)
		{
			for (int x = 0; x < image.getWidth(); x++)
			{
				int rgb = image.getRGB(x, y);
				if (((rgb >> 16) & 0xFF) > 200)
				{
					bright++;
				}
			}
		}
		assertTrue("flame, number and Bit are drawn: " + bright, bright > 100);
	}

	@Test
	public void theReminderOfferIsARowThatAsksOnce() throws Exception
	{
		FakeActions actions = new FakeActions();
		RewardsPanel[] made = new RewardsPanel[1];
		SwingUtilities.invokeAndWait(() ->
		{
			made[0] = new RewardsPanel(actions);
			made[0].show(RewardsState.parse(RewardsFixtures.state(10, "")));
		});
		assertFalse("no offer without offers.streakReminder", made[0].reminderOffered());
		JsonObject offered = RewardsFixtures.state(11, "");
		JsonObject offers = new JsonObject();
		offers.addProperty("streakReminder", true);
		offered.add("offers", offers);
		SwingUtilities.invokeAndWait(() -> made[0].show(RewardsState.parse(offered)));
		assertTrue(made[0].reminderOffered());
		SwingUtilities.invokeAndWait(() -> made[0].clickRemindMe());
		assertEquals(List.of("remind"), actions.reminders);
		assertFalse(made[0].reminderOffered());
		SwingUtilities.invokeAndWait(() -> made[0].reminderSaved(false));
		assertTrue("a failed save puts the offer back", made[0].reminderOffered());
		SwingUtilities.invokeAndWait(() -> made[0].clickRemindMe());
		SwingUtilities.invokeAndWait(() -> made[0].reminderSaved(true));
		assertEquals(List.of("remind", "remind"), actions.reminders);
		SwingUtilities.invokeAndWait(() -> made[0].show(RewardsState.parse(offered)));
		assertFalse("answered once, never asked again this session", made[0].reminderOffered());
		RewardsPanel[] other = new RewardsPanel[1];
		SwingUtilities.invokeAndWait(() ->
		{
			other[0] = new RewardsPanel(actions);
			other[0].show(RewardsState.parse(offered));
			other[0].clickNotNow();
		});
		assertEquals(List.of("remind", "remind", "dismiss"), actions.reminders);
		assertFalse(other[0].reminderOffered());
	}

	@Test
	public void casinoButtonsKeepReadableContrast()
	{
		assertTrue(contrast(RewardsPanel.MUTED, CasinoDraw.PANEL_BG) >= 4.5);
		assertTrue(contrast(CasinoDraw.GOLD, CasinoDraw.PANEL_BG) >= 4.5);
		assertTrue(contrast(Color.WHITE, CasinoDraw.DEEP) >= 4.5);
		assertTrue(contrast(CasinoButton.DISABLED_TEXT, CasinoDraw.PANEL_BG) >= 4.5);
		CasinoButton button = new CasinoButton("Open chest", CasinoButton.Style.CRIMSON, 32);
		assertTrue(button.primary());
		assertEquals(Color.WHITE, button.textColour());
		button.setEnabled(false);
		assertEquals(CasinoButton.DISABLED_TEXT, button.textColour());
		assertFalse(button.isContentAreaFilled());
		assertEquals(32, button.getPreferredSize().height);
	}

	@Test
	public void theFuelButtonShowsOnceAWeekAndSendsOneRequest() throws Exception
	{
		FakeActions actions = new FakeActions();
		JsonObject json = RewardsFixtures.state(10, "");
		json.add("community", RewardsFixtures.json("{'week': '2026-W49', 'sparks': 900, 'target': 1200, 'participants': 4, 'joined': true, 'reached': false,"
			+ "'chestTier': 'gold', 'fuel': {'price': 100, 'sparks': 50, 'used': false, 'total': 0}}"));
		json.getAsJsonObject("wallet").addProperty("prisms", 250);
		RewardsState s = RewardsState.parse(json);
		RewardsPanel[] made = new RewardsPanel[1];
		SwingUtilities.invokeAndWait(() ->
		{
			made[0] = new RewardsPanel(actions);
			made[0].show(s);
			made[0].clickFuel();
		});
		assertEquals("the first click only asks to confirm", 0, actions.fuels.get());
		SwingUtilities.invokeAndWait(() ->
		{
			made[0].clickFuel();
			made[0].clickFuel();
		});
		assertEquals("the second click spends, a third while it is sending does nothing", 1, actions.fuels.get());
		assertEquals(null, made[0].communityNote(s));
		JsonObject used = RewardsFixtures.state(10, "");
		used.add("community", RewardsFixtures.json("{'sparks': 950, 'target': 1200, 'participants': 4, 'chestTier': 'gold', 'fuel': {'price': 100, 'sparks': 50, 'used': true, 'total': 50}}"));
		RewardsState after = RewardsState.parse(used);
		SwingUtilities.invokeAndWait(() -> made[0].fuelled("You fuelled the community bar", true));
		assertFalse("a fuelled week hides the button before the next update", made[0].fuelShown());
		SwingUtilities.invokeAndWait(() -> made[0].show(after));
		assertFalse(made[0].fuelShown());
		assertEquals("You fuelled the bar this week (+50)", made[0].communityNote(after));
	}

	@Test
	public void theTodayBreakdownReadsTheState()
	{
		assertEquals("Today: Client 12 \u00B7 Scripts 30", RewardsPanel.sourceLine(java.util.Map.of("client", 12, "automation", 30)));
		assertEquals("Scripts can earn 10 more Sparks today", RewardsPanel.capsLine(java.util.Map.of("automation", 10)));
		assertEquals("Script Sparks are maxed for today", RewardsPanel.capsLine(java.util.Map.of("automation", 0)));
		RewardsState s = RewardsState.parse(RewardsFixtures.state(3, ""));
		assertEquals("50 / 50 \u00B7 check in or switch a script on yourself", RewardsPanel.questStatus(s.quests.get(2)));
		assertEquals(null, RewardsPanel.sourceLine(java.util.Map.of()));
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

	private static void layout(java.awt.Container c)
	{
		c.doLayout();
		for (java.awt.Component child : c.getComponents())
		{
			if (child instanceof java.awt.Container)
			{
				layout((java.awt.Container) child);
			}
		}
	}

	@Test
	public void bitAndTheGoalLineFollowTheDay()
	{
		RewardsState risky = RewardsState.parse(RewardsFixtures.state(10, ""));
		assertEquals("worried", RewardsPanel.pose(risky));
		assertEquals("Your streak needs 15 more Sparks today", RewardsPanel.goalNote(risky));
		assertEquals("today: at risk", RewardsPanel.todayLine(risky));
		RewardsState botOnly = RewardsState.parse(RewardsFixtures.json("{'enabled': true, 'stateVersion': 2, 'today': {'sparks': 45, 'goal': 40, 'goalMet': true, 'humanSeen': false},"
			+ "'streak': {'current': 3, 'longest': 3, 'today': 'pending', 'atRisk': false}}"));
		assertEquals("Bots alone don't keep your streak: check in", RewardsPanel.goalNote(botOnly));
		RewardsState done = RewardsState.parse(RewardsFixtures.json("{'enabled': true, 'stateVersion': 2, 'today': {'sparks': 45, 'goal': 40, 'goalMet': true, 'humanSeen': true},"
			+ "'streak': {'current': 3, 'longest': 3, 'today': 'met', 'atRisk': false}}"));
		assertEquals("cheer", RewardsPanel.pose(done));
		assertEquals("today: done", RewardsPanel.todayLine(done));
	}

	@Test
	public void soundCuesComeFromTheCasinoTokensAndAreSynthesised()
	{
		RewardsTokens tokens = RewardsTokens.get();
		Celebration legendary = Celebration.chestOpen(RewardsFixtures.chest("gold", "prismatic", true, "prisms", 400, "legendary"));
		assertEquals(List.of("reelStop", "nudge", "lidPop", "stinger.legendary", "ribbon", "counterTick"), CasinoSound.cues(tokens, legendary));
		Celebration rare = Celebration.chestOpen(RewardsFixtures.chest("wooden", "wooden", false, "prisms", 25, "rare"));
		assertEquals(List.of("reelStop", "nudge", "lidPop", "stinger.rare"), CasinoSound.cues(tokens, rare));
		Celebration demoted = RewardsFixtures.parsed("c2", "league_result", "server", 1, "2026-12-04T20:59:59Z", "{'tier': 'steel', 'newTier': 'iron', 'result': 'demoted'}");
		assertEquals(List.of(), CasinoSound.cues(tokens, demoted));
		Celebration daily = RewardsFixtures.parsed("c3", "daily_goal", "client", 3, "2026-12-04T20:59:59Z", "{'sparks': 45, 'goal': 40}");
		assertEquals(List.of("chime"), CasinoSound.cues(tokens, daily));
		float[] samples = CasinoSound.render(CasinoSound.cues(tokens, legendary), legendary);
		assertTrue(samples.length > CasinoSound.RATE * 4);
		byte[] pcm = CasinoSound.pcm(samples);
		assertEquals(samples.length * 2, pcm.length);
		assertFalse("sound is off unless the player turns it on", new RewardsConfig()
		{
		}.rewardsSound());
	}
}
