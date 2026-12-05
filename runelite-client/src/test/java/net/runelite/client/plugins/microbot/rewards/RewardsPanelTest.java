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
			made[0] = new RewardsPanel(actions, RewardsArt.get());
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
			RewardsPanel panel = new RewardsPanel(actions, RewardsArt.get());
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
			made[0] = new RewardsPanel(actions, RewardsArt.get());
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
			other[0] = new RewardsPanel(actions, RewardsArt.get());
			other[0].show(RewardsState.parse(offered));
			other[0].clickNotNow();
		});
		assertEquals(List.of("remind", "remind", "dismiss"), actions.reminders);
		assertFalse(other[0].reminderOffered());
	}

	@Test
	public void flatButtonsKeepReadableContrast()
	{
		assertTrue(contrast(RewardsPanel.MUTED, new Color(0x282828)) >= 4.5);
		assertTrue(contrast(FlatButton.TEXT, FlatButton.FILL) >= 4.5);
		assertTrue(contrast(FlatButton.PRIMARY_TEXT, FlatButton.PRIMARY_FILL) >= 4.5);
		assertTrue(contrast(FlatButton.PRIMARY_TEXT, FlatButton.PRIMARY_HOVER) >= 4.5);
		FlatButton button = new FlatButton("Open chest", true);
		assertEquals(FlatButton.PRIMARY_FILL, button.fill());
		button.setEnabled(false);
		assertEquals(FlatButton.DISABLED_FILL, button.fill());
		assertEquals(FlatButton.DISABLED_TEXT, button.textColour());
		assertFalse(button.isContentAreaFilled());
		assertEquals(FlatButton.HEIGHT, button.getPreferredSize().height);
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
		assertEquals(RewardsArt.Pose.WORRIED, RewardsPanel.pose(risky));
		assertEquals("Your streak needs 15 more Sparks today", RewardsPanel.goalNote(risky));
		assertEquals("today: at risk", RewardsPanel.todayLine(risky));
		RewardsState botOnly = RewardsState.parse(RewardsFixtures.json("{'enabled': true, 'stateVersion': 2, 'today': {'sparks': 45, 'goal': 40, 'goalMet': true, 'humanSeen': false},"
			+ "'streak': {'current': 3, 'longest': 3, 'today': 'pending', 'atRisk': false}}"));
		assertEquals("Bots alone don't keep your streak: check in", RewardsPanel.goalNote(botOnly));
		RewardsState done = RewardsState.parse(RewardsFixtures.json("{'enabled': true, 'stateVersion': 2, 'today': {'sparks': 45, 'goal': 40, 'goalMet': true, 'humanSeen': true},"
			+ "'streak': {'current': 3, 'longest': 3, 'today': 'met', 'atRisk': false}}"));
		assertEquals(RewardsArt.Pose.CHEER, RewardsPanel.pose(done));
		assertEquals("today: done", RewardsPanel.todayLine(done));
	}

	@Test
	public void soundsAreShortAndQuiet()
	{
		float gain = RewardsTokens.get().masterGain();
		assertEquals(0.251, gain, 0.01);
		for (String kind : new String[]{"chime", "whoosh", "tick", "fanfare", "ice", "zap", "stinger"})
		{
			short[] pcm = RewardsSounds.synth(kind, "legendary", gain);
			assertTrue(kind + " " + pcm.length, pcm.length > 100 && pcm.length < RewardsSounds.RATE * 3);
			int peak = 0;
			for (short s : pcm)
			{
				peak = Math.max(peak, Math.abs(s));
			}
			assertTrue(kind + " peak " + peak, peak > 100 && peak <= Short.MAX_VALUE * gain + 2);
		}
	}
}
