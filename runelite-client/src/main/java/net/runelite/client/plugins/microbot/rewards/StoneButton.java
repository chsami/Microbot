package net.runelite.client.plugins.microbot.rewards;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import javax.swing.BorderFactory;
import javax.swing.ButtonModel;
import javax.swing.JButton;

final class StoneButton extends JButton
{
	static final int HEIGHT = 22;
	static final Color DISABLED_TEXT = new Color(0x9F9F9F);
	static final Color FOCUS = OsrsUi.YELLOW;

	private final OsrsUi ui;
	private boolean primary;

	StoneButton(OsrsUi ui, String text, boolean primary)
	{
		super(text);
		this.ui = ui;
		this.primary = primary;
		setContentAreaFilled(false);
		setBorderPainted(false);
		setFocusPainted(false);
		setOpaque(false);
		setRolloverEnabled(true);
		setBorder(BorderFactory.createEmptyBorder());
		setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		setAlignmentX(LEFT_ALIGNMENT);
	}

	boolean primary()
	{
		return primary;
	}

	Color textColour()
	{
		if (!isEnabled())
		{
			return DISABLED_TEXT;
		}
		return primary ? OsrsUi.ORANGE : OsrsUi.WHITE;
	}

	@Override
	public Dimension getPreferredSize()
	{
		return new Dimension(RewardsPanel.WIDTH, HEIGHT);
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
		ButtonModel model = getModel();
		boolean hover = isEnabled() && (model.isRollover() || model.isPressed());
		ui.button(g, 0, model.isPressed() ? 1 : 0, getWidth(), getHeight() - 1, getText(), textColour(), hover);
		if (isFocusOwner())
		{
			g.setColor(FOCUS);
			g.drawRect(1, 1, getWidth() - 3, getHeight() - 4);
		}
		g.dispose();
	}
}
