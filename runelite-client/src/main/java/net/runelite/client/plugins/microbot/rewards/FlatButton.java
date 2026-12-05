package net.runelite.client.plugins.microbot.rewards;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.geom.RoundRectangle2D;
import javax.swing.BorderFactory;
import javax.swing.ButtonModel;
import javax.swing.JButton;

final class FlatButton extends JButton
{
	static final Color FILL = RewardsTokens.parse("#3A3A3A");
	static final Color HOVER = RewardsTokens.parse("#454545");
	static final Color PRESSED = RewardsTokens.parse("#2F2F2F");
	static final Color BORDER = RewardsTokens.parse("#4A4A4A");
	static final Color TEXT = RewardsTokens.parse("#E6E6E6");
	static final Color DISABLED_FILL = RewardsTokens.parse("#2E2E2E");
	static final Color DISABLED_TEXT = RewardsTokens.parse("#7A7A7A");
	static final Color FOCUS = RewardsTokens.parse("#FFC83D");
	static final Color PRIMARY_FILL = RewardsTokens.parse("#E8B13A");
	static final Color PRIMARY_HOVER = RewardsTokens.parse("#FFC83D");
	static final Color PRIMARY_PRESSED = RewardsTokens.parse("#B97F12");
	static final Color PRIMARY_BORDER = RewardsTokens.parse("#8A5E0D");
	static final Color PRIMARY_TEXT = RewardsTokens.parse("#1B1726");
	static final int HEIGHT = 26;
	static final int PAD_X = 10;
	static final int RADIUS = 4;

	private boolean primary;

	FlatButton(String text)
	{
		this(text, false);
	}

	FlatButton(String text, boolean primary)
	{
		super(text);
		this.primary = primary;
		setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
		setContentAreaFilled(false);
		setBorderPainted(false);
		setFocusPainted(false);
		setOpaque(false);
		setRolloverEnabled(true);
		setBorder(BorderFactory.createEmptyBorder(0, PAD_X, 0, PAD_X));
		setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
	}

	void primary(boolean on)
	{
		if (primary != on)
		{
			primary = on;
			repaint();
		}
	}

	boolean primary()
	{
		return primary;
	}

	Color fill()
	{
		ButtonModel m = getModel();
		if (!isEnabled())
		{
			return DISABLED_FILL;
		}
		if (m.isPressed() && m.isArmed())
		{
			return primary ? PRIMARY_PRESSED : PRESSED;
		}
		if (m.isRollover())
		{
			return primary ? PRIMARY_HOVER : HOVER;
		}
		return primary ? PRIMARY_FILL : FILL;
	}

	Color textColour()
	{
		if (!isEnabled())
		{
			return DISABLED_TEXT;
		}
		return primary ? PRIMARY_TEXT : TEXT;
	}

	@Override
	public Dimension getPreferredSize()
	{
		FontMetrics fm = getFontMetrics(getFont());
		String text = getText() == null ? "" : getText();
		return new Dimension(fm.stringWidth(text) + PAD_X * 2, HEIGHT);
	}

	@Override
	public Dimension getMaximumSize()
	{
		return new Dimension(Integer.MAX_VALUE, HEIGHT);
	}

	@Override
	protected void paintComponent(Graphics graphics)
	{
		Graphics2D g = (Graphics2D) graphics.create();
		RewardsArt.smooth(g);
		int w = getWidth();
		int h = getHeight();
		RoundRectangle2D shape = new RoundRectangle2D.Double(0.5, 0.5, w - 1, h - 1, RADIUS * 2, RADIUS * 2);
		g.setColor(fill());
		g.fill(shape);
		g.setStroke(new BasicStroke(1f));
		g.setColor(isFocusOwner() ? FOCUS : !isEnabled() ? DISABLED_FILL.brighter() : primary ? PRIMARY_BORDER : BORDER);
		g.draw(shape);
		String text = getText() == null ? "" : getText();
		int room = w - PAD_X;
		Font font = getFont();
		while (font.getSize() > 10 && g.getFontMetrics(font).stringWidth(text) > room)
		{
			font = font.deriveFont(font.getSize2D() - 1);
		}
		g.setFont(font);
		FontMetrics fm = g.getFontMetrics();
		if (fm.stringWidth(text) > room)
		{
			String cut = text;
			while (cut.length() > 1 && fm.stringWidth(cut + "…") > room)
			{
				cut = cut.substring(0, cut.length() - 1);
			}
			text = cut.trim() + "…";
		}
		g.setColor(textColour());
		g.drawString(text, (w - fm.stringWidth(text)) / 2, (h - fm.getHeight()) / 2 + fm.getAscent());
		g.dispose();
	}
}
