package net.runelite.client.plugins.microbot.rewards;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import javax.swing.JPanel;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.PanelFonts;

final class RewardsSection extends JPanel
{
	static final int HEIGHT = 40;

	private final RewardsArt art;
	static final String OFF_TEXT = "Rewards are off · click to turn on";

	private RewardsState state;
	private boolean off;
	private boolean hover;

	RewardsSection(RewardsArt art, Runnable open, Runnable turnOn)
	{
		this.art = art;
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
			RewardsArt.smooth(g);
			int w = getWidth();
			int h = getHeight();
			RoundRectangle2D card = new RoundRectangle2D.Double(0.5, 0.5, w - 1, h - 1, 8, 8);
			g.setColor(hover ? ColorScheme.DARK_GRAY_HOVER_COLOR : ColorScheme.DARKER_GRAY_COLOR);
			g.fill(card);
			if (s == null)
			{
				art.flame(g, "out", 14, 29, 18, 0, 0, 1);
				g.setFont(PanelFonts.small());
				g.setColor(hover ? Color.WHITE : ColorScheme.LIGHT_GRAY_COLOR);
				g.drawString(RewardsPanel.fit(OFF_TEXT, g.getFontMetrics(), Math.max(10, w - 36)), 28, h / 2 + 4);
				return;
			}
			if (s.atRisk)
			{
				g.setColor(RewardsArt.alpha(art.atRisk, 0.9));
				g.setStroke(new BasicStroke(1.5f));
				g.draw(card);
			}
			String tier = s.flameTier == null ? RewardsArt.flameTier(s.streak) : s.flameTier;
			art.flame(g, tier, 14, 21, 18, 0, 0, s.streak <= 0 ? 1 : 0);
			g.setFont(PanelFonts.bold());
			FontMetrics bold = g.getFontMetrics();
			String prisms = String.valueOf(s.prisms);
			int prismsWidth = bold.stringWidth(prisms);
			int right = w - 8;
			g.setColor(Color.WHITE);
			g.drawString(prisms, right - prismsWidth, 16);
			art.prism(g, right - prismsWidth - 16, 4, 13);
			int textRight = right - prismsWidth - 20;
			if (!s.chests.isEmpty())
			{
				g.setColor(art.spark);
				g.fill(new Ellipse2D.Double(textRight - 8, 8, 6, 6));
				textRight -= 12;
			}
			g.setColor(s.atRisk ? art.atRisk : Color.WHITE);
			g.drawString(RewardsPanel.fit(streakLine(s), bold, Math.max(10, textRight - 28)), 28, 16);
			int barX = 28;
			int barY = 25;
			int barH = 6;
			g.setFont(PanelFonts.small());
			FontMetrics small = g.getFontMetrics();
			String goal = s.todaySparks + "/" + s.goal;
			int goalWidth = small.stringWidth(goal);
			int barW = Math.max(10, w - 8 - goalWidth - 6 - barX);
			RoundRectangle2D track = new RoundRectangle2D.Double(barX, barY, barW, barH, barH, barH);
			g.setColor(art.tokens.color("goalTrack").brighter());
			g.fill(track);
			double fill = s.goal <= 0 ? 0 : Math.min(1, s.todaySparks / (double) s.goal);
			if (fill > 0)
			{
				g.setPaint(new GradientPaint(barX, 0, art.tokens.color("goalA"), barX + barW, 0, art.tokens.color("goalB")));
				g.fill(new RoundRectangle2D.Double(barX, barY, Math.max(barH, barW * fill), barH, barH, barH));
			}
			g.setColor(s.goalMet ? art.tokens.color("success") : ColorScheme.LIGHT_GRAY_COLOR);
			g.drawString(goal, w - 8 - goalWidth, barY + barH + 1);
		}
		finally
		{
			g.dispose();
		}
	}
}
