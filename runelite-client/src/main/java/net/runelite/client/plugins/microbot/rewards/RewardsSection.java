package net.runelite.client.plugins.microbot.rewards;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.function.Supplier;
import javax.swing.JPanel;

final class RewardsSection extends JPanel
{
	static final int HEIGHT = 40;

	static final Color HOVER = new Color(255, 255, 255, 24);
	private final Supplier<GameAssets> assets;
	private OsrsUi ui;
	static final String OFF_TEXT = "Rewards are off · click to turn on";

	private RewardsState state;
	private boolean off;
	private boolean hover;

	RewardsSection(Supplier<GameAssets> assets, Runnable open, Runnable turnOn)
	{
		this.assets = assets;
		setOpaque(false);
		setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		setFocusable(false);
		getAccessibleContext().setAccessibleName("Microbot Rewards");
		addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				if (off)
				{
					turnOn.run();
				}
				else if (state != null)
				{
					open.run();
				}
			}

			@Override
			public void mouseEntered(MouseEvent e)
			{
				hover = true;
				repaint();
			}

			@Override
			public void mouseExited(MouseEvent e)
			{
				hover = false;
				repaint();
			}
		});
	}

	void show(RewardsState next)
	{
		off = false;
		state = next;
		setToolTipText(tooltip(next));
		repaint();
	}

	void off()
	{
		off = true;
		state = null;
		setToolTipText("Microbot Rewards is off on this client: no streak card, Rewards panel or events. Click to turn it back on");
		repaint();
	}

	boolean isOff()
	{
		return off;
	}

	RewardsState shown()
	{
		return state;
	}

	@Override
	public Dimension getPreferredSize()
	{
		return new Dimension(super.getPreferredSize().width, HEIGHT);
	}

	@Override
	public Dimension getMaximumSize()
	{
		return new Dimension(Integer.MAX_VALUE, HEIGHT);
	}

	static String streakLine(RewardsState s)
	{
		if (s.streak <= 0)
		{
			return "Start a streak today";
		}
		return s.streak + "-day streak";
	}

	static String goalLine(RewardsState s)
	{
		return s.todaySparks + " / " + s.goal + " Sparks";
	}

	static String tooltip(RewardsState s)
	{
		if (s == null)
		{
			return null;
		}
		StringBuilder text = new StringBuilder("<html>Microbot Rewards: ").append(streakLine(s).toLowerCase(java.util.Locale.ROOT))
			.append(", ").append(goalLine(s)).append(" today<br>Prisms: ").append(s.prisms);
		if (!s.chests.isEmpty())
		{
			text.append("<br>A chest is waiting");
		}
		if (s.atRisk)
		{
			text.append("<br>").append(RewardsPanel.goalNote(s));
		}
		return text.append("<br>Click to open your streak, daily goal and quests (counts as today's check-in)</html>").toString();
	}

	@Override
	protected void paintComponent(Graphics graphics)
	{
		RewardsState s = state;
		if (s == null && !off)
		{
			return;
		}
		Graphics2D g = (Graphics2D) graphics.create();
		try
		{
			OsrsUi ui = ui();
			PixelArt art = PixelArt.get();
			int w = getWidth();
			int h = getHeight();
			ui.stone(g, 0, 0, w, h);
			OsrsUi.widgetBox(g, 0, 0, w, h);
			if (hover)
			{
				g.setColor(HOVER);
				g.fillRect(2, 2, w - 4, h - 4);
			}
			if (s == null)
			{
				BufferedImage flame = art.flame("out", 20, 0);
				g.drawImage(flame, 6, (h - flame.getHeight()) / 2, null);
				ui.text.draw(g, ui.text.fit(OFF_TEXT, OsrsText.Face.P11, Math.max(10, w - 36)), 30, h / 2 + 4, OsrsText.Face.P11, hover ? OsrsUi.WHITE : OsrsUi.GREY,
					OsrsUi.SHADOW, OsrsText.Align.LEFT);
				return;
			}
			if (s.atRisk)
			{
				g.setColor(OsrsUi.RED);
				g.drawRect(1, 1, w - 3, h - 3);
			}
			String tier = s.flameTier == null ? PixelArt.flameTier(s.streak) : s.flameTier;
			BufferedImage flame = art.flame(s.streak <= 0 ? "out" : tier, 20, 0);
			g.drawImage(flame, 6, (h - flame.getHeight()) / 2, null);
			String prisms = OsrsUi.stack(s.prisms);
			int prismsWidth = ui.text.width(prisms, OsrsText.Face.P11);
			int right = w - 6;
			ui.text.draw(g, prisms, right, 15, OsrsText.Face.P11, OsrsUi.stackColour(s.prisms), OsrsUi.SHADOW, OsrsText.Align.RIGHT);
			BufferedImage prism = RewardsChipOverlay.prismIcon(art);
			g.drawImage(prism, right - prismsWidth - 17, 4, null);
			int textRight = right - prismsWidth - 21;
			if (!s.chests.isEmpty())
			{
				g.setColor(OsrsUi.ORANGE);
				g.fillRect(textRight - 7, 7, 5, 5);
				textRight -= 11;
			}
			ui.text.draw(g, ui.text.fit(streakLine(s), OsrsText.Face.B12, Math.max(10, textRight - 30)), 30, 15, OsrsText.Face.B12, s.atRisk ? OsrsUi.WARN : OsrsUi.YELLOW,
				OsrsUi.SHADOW, OsrsText.Align.LEFT);
			String goal = s.todaySparks + "/" + s.goal;
			int goalWidth = ui.text.width(goal, OsrsText.Face.P11);
			int barX = 30;
			int barW = Math.max(10, w - 6 - goalWidth - 6 - barX);
			OsrsUi.bar(g, barX, 23, barW, 8, s.goal <= 0 ? 0 : s.todaySparks / (double) s.goal);
			ui.text.draw(g, goal, w - 6, 32, OsrsText.Face.P11, s.goalMet ? OsrsUi.GREEN : OsrsUi.WHITE, OsrsUi.SHADOW, OsrsText.Align.RIGHT);
		}
		finally
		{
			g.dispose();
		}
	}

	private OsrsUi ui()
	{
		GameAssets now = assets.get();
		if (ui == null || ui.assets != now)
		{
			ui = new OsrsUi(now);
		}
		return ui;
	}
}
