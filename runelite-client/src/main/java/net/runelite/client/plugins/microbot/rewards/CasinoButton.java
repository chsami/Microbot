package net.runelite.client.plugins.microbot.rewards;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.util.Locale;
import javax.swing.BorderFactory;
import javax.swing.ButtonModel;
import javax.swing.JButton;

final class CasinoButton extends JButton
{
	enum Style
	{
		CRIMSON, GHOST, FLAT
	}

	static final Color DISABLED_TEXT = new Color(0x9F9F9F);
	static final Color FOCUS = CasinoDraw.GOLD;

	private final Style style;
	private final int height;
	private String icon;
	private String count;

	CasinoButton(String text, Style style, int height)
	{
		super(text);
		this.style = style;
		this.height = height;
		setContentAreaFilled(false);
		setBorderPainted(false);
		setFocusPainted(false);
		setOpaque(false);
		setRolloverEnabled(true);
		setBorder(BorderFactory.createEmptyBorder());
		setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		setAlignmentX(LEFT_ALIGNMENT);
	}

	Style style()
	{
		return style;
	}

	boolean primary()
	{
		return style == Style.CRIMSON;
	}

	void icon(String key)
	{
		icon = key;
		repaint();
	}

	void count(String value)
	{
		count = value;
		repaint();
	}

	Color textColour()
	{
		if (!isEnabled())
		{
			return DISABLED_TEXT;
		}
		switch (style)
		{
			case CRIMSON:
				return Color.WHITE;
			case GHOST:
				return new Color(0xFFE9A3);
			default:
				return CasinoDraw.J_TEXT;
		}
	}

	@Override
	public Dimension getPreferredSize()
	{
		return new Dimension(RewardsPanel.WIDTH, height);
	}

	@Override
	public Dimension getMaximumSize()
	{
		return new Dimension(Integer.MAX_VALUE, height);
	}

	@Override
	protected void paintComponent(Graphics graphics)
	{
		Graphics2D g = (Graphics2D) graphics.create();
		CasinoDraw.quality(g);
		ButtonModel model = getModel();
		boolean hover = isEnabled() && (model.isRollover() || model.isPressed());
		int w = getWidth();
		int h = getHeight();
		double dy = model.isPressed() ? 1 : 0;
		String text = getText();
		if (style == Style.CRIMSON && isEnabled())
		{
			CasinoDraw.crimsonBtn(g, 0, dy, w, h - 1, text.toUpperCase(Locale.ROOT), Math.min(11, h * .36), icon, h / 40.0 * .9, count, 1);
			if (hover)
			{
				g.setColor(new Color(255, 255, 255, 22));
				g.fill(CasinoDraw.rr(0, dy, w, h - 1, 4));
			}
		}
		else if (style == Style.GHOST || style == Style.CRIMSON)
		{
			Color edge = !isEnabled() ? new Color(0x4C4C4C) : hover ? CasinoDraw.GOLD : new Color(232, 183, 26, 140);
			Color fill = hover ? new Color(232, 183, 26, 26) : new Color(255, 255, 255, 10);
			double fs = Math.min(10, h * .4);
			CasinoDraw.Text t = CasinoDraw.Text.of(fs, 700, textColour());
			String shown = CasinoDraw.fit(text, w - (icon == null ? 12 : 34), t);
			CasinoDraw.ghostBtn(g, 0, dy, w, h - 1, shown, fs, isEnabled() ? icon : null, textColour(), edge, fill);
		}
		else
		{
			CasinoDraw.flatBtn(g, 0, dy, w, h - 1, text, Math.min(10, h * .42), hover, isEnabled());
		}
		if (isFocusOwner())
		{
			g.setStroke(new BasicStroke(1f));
			g.setColor(FOCUS);
			g.draw(CasinoDraw.rr(1.5, 1.5, w - 3, h - 4, 3));
		}
		g.dispose();
	}
}
