package net.runelite.client.plugins.microbot.ui;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.function.Consumer;
import javax.inject.Inject;
import javax.inject.Singleton;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.Timer;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;
import javax.swing.border.MatteBorder;
import net.runelite.client.plugins.microbot.alerts.BotAlertStatus;
import net.runelite.client.plugins.microbot.alerts.DeviceLinkFlow;
import net.runelite.client.ui.ClientTheme;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.PanelFonts;
import net.runelite.client.util.LinkBrowser;

@Singleton
public class MicrobotCloudPanel extends JPanel
{
	private static final String DASHBOARD = "https://dashboard.microbot.cloud";
	static final String SHARING = "Your stats power your dashboard: progress, rewards and alerts.";
	static final String SHARED_TOGGLE = "What's shared";
	static final String SHARED_HIDE = "Hide what's shared";
	static final String SHARED = "<b>Sent while this client is linked:</b>\n"
		+ "\u2022 Character name, levels and XP gained\n"
		+ "\u2022 World, position, HP, prayer and run energy\n"
		+ "\u2022 Inventory, gear and what your script is doing\n"
		+ "\u2022 Scripts you have installed, and script stop and error messages\n"
		+ "\u2022 Screenshots when you ask for one on the dashboard (Allow dashboard screenshots)\n"
		+ "\u2022 Rewards: scripts you start, quests and daily check-ins (turn off in Microbot Rewards)\n"
		+ "\u2022 Input Recorder: mouse, game keys (never typed text), camera and menus, once Microbot gives you access (Upload my input)\n"
		+ "<b>Sent linked or not, without your account name (unlinked: asks before a ban report):</b>\n"
		+ "\u2022 Ban reports and hourly script run time (setting: Ban reports and script runtime)";
	private static final int TEXT_WIDTH = 170;
	private static final Icon EXPAND_ICON = new ArrowIcon(false);
	private static final Icon RETRACT_ICON = new ArrowIcon(true);

	private final DeviceLinkFlow deviceLinkFlow;
	private final JLabel title = new JLabel("Microbot Cloud");
	private final JLabel newBadge = newChip();
	private final JPanel body = new JPanel(new GridLayout(0, 1, 0, 4));
	private final JPanel content = new JPanel(new BorderLayout(0, 4));
	private final JPanel rewardsSlot = new JPanel(new BorderLayout());
	private final JLabel alertStatus = new JLabel();
	private final JButton alertAction = new JButton();
	private final JLabel sharingNote = wrapped(SHARING);
	private final JLabel sharedToggle = new JLabel(SHARED_TOGGLE);
	private final JLabel sharedText = wrapped(SHARED);
	private final Timer refresher = new Timer(1000, e -> refresh());
	private BotAlertStatus shown;
	private Runnable onUsed = () -> { };
	private Consumer<Boolean> onCollapseToggled = collapsed -> { };

	@Inject
	MicrobotCloudPanel(DeviceLinkFlow deviceLinkFlow)
	{
		this.deviceLinkFlow = deviceLinkFlow;

		setLayout(new BorderLayout());
		setBorder(new CompoundBorder(new MatteBorder(1, 0, 0, 0, ColorScheme.MEDIUM_GRAY_COLOR), new EmptyBorder(4, 10, 4, 10)));

		title.setForeground(ColorScheme.BRAND_ORANGE);
		title.setFont(PanelFonts.bold());
		title.setIconTextGap(6);
		title.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		title.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				boolean collapsed = content.isVisible();
				applyCollapsed(collapsed);
				onCollapseToggled.accept(collapsed);
				onUsed.run();
			}
		});
		JPanel header;
		newBadge.setVisible(false);
		if (ClientTheme.redesign())
		{
			header = new JPanel(new BorderLayout(6, 0));
			header.add(title, BorderLayout.CENTER);
			header.add(newBadge, BorderLayout.EAST);
		}
		else
		{
			header = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
			header.add(title);
			header.add(Box.createHorizontalStrut(6));
			header.add(newBadge);
		}
		add(header, BorderLayout.NORTH);

		body.setBorder(new EmptyBorder(4, 0, 0, 0));
		JLabel alertsName = new JLabel("Bot alerts");
		alertsName.setFont(PanelFonts.small());
		alertsName.setToolTipText("<html>Get a Discord or email alert when this client stops responding,<br>a script stops on an error or the game logs out</html>");
		JPanel alertsRow = new JPanel(new BorderLayout(6, 0));
		alertsRow.add(alertsName, BorderLayout.WEST);
		alertStatus.setFont(PanelFonts.small());
		alertStatus.setHorizontalAlignment(JLabel.RIGHT);
		alertsRow.add(alertStatus, BorderLayout.CENTER);
		body.add(alertsRow);

		alertAction.setFont(PanelFonts.small());
		alertAction.setFocusable(false);
		alertAction.addActionListener(e ->
		{
			deviceLinkFlow.start();
			refresh();
			onUsed.run();
		});
		body.add(alertAction);

		JButton dashboard = new JButton("Open dashboard");
		dashboard.setFont(PanelFonts.small());
		dashboard.setFocusable(false);
		dashboard.setToolTipText(DASHBOARD);
		dashboard.addActionListener(e ->
		{
			LinkBrowser.browse(DASHBOARD);
			onUsed.run();
		});
		body.add(dashboard);
		rewardsSlot.setBorder(new EmptyBorder(4, 0, 0, 0));
		rewardsSlot.setVisible(false);
		content.add(rewardsSlot, BorderLayout.NORTH);
		content.add(body, BorderLayout.CENTER);
		content.add(sharingPanel(), BorderLayout.SOUTH);
		add(content, BorderLayout.CENTER);

		applyCollapsed(false);
		refresh();
	}

	private JPanel sharingPanel()
	{
		JPanel sharing = new JPanel();
		sharing.setLayout(new BoxLayout(sharing, BoxLayout.Y_AXIS));
		sharing.setBorder(new EmptyBorder(2, 0, 0, 0));
		sharedToggle.setFont(PanelFonts.small());
		sharedToggle.setForeground(ColorScheme.BRAND_ORANGE);
		sharedToggle.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		sharedToggle.setToolTipText(html(SHARED, 220));
		sharedToggle.setBorder(new EmptyBorder(2, 0, 2, 0));
		sharedToggle.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				toggleShared();
			}
		});
		sharedText.setVisible(false);
		for (JComponent part : new JComponent[]{sharingNote, sharedToggle, sharedText})
		{
			part.setAlignmentX(Component.LEFT_ALIGNMENT);
			sharing.add(part);
		}
		return sharing;
	}

	private static JLabel wrapped(String text)
	{
		JLabel label = new JLabel(html(text, TEXT_WIDTH));
		label.setFont(PanelFonts.small());
		label.setForeground(ColorScheme.LIGHT_GRAY_COLOR);
		return label;
	}

	static String html(String text, int width)
	{
		return "<html><body style='width:" + width + "px'>" + text.replace("'", "&#39;").replace("\n", "<br>") + "</body></html>";
	}

	void toggleShared()
	{
		sharedText.setVisible(!sharedText.isVisible());
		sharedToggle.setText(sharedText.isVisible() ? SHARED_HIDE : SHARED_TOGGLE);
		revalidate();
		repaint();
	}

	boolean isSharedListVisible()
	{
		return sharedText.isVisible();
	}

	public void setActive(boolean active)
	{
		if (active)
		{
			refresh();
			refresher.start();
		}
		else
		{
			refresher.stop();
		}
	}

	static JLabel newChip()
	{
		JLabel chip = new JLabel("NEW");
		chip.setOpaque(true);
		chip.setBackground(ColorScheme.BRAND_ORANGE);
		chip.setForeground(ColorScheme.DARKER_GRAY_COLOR);
		chip.setFont(PanelFonts.small());
		chip.setBorder(new EmptyBorder(0, 4, 0, 4));
		chip.setToolTipText("New in Microbot");
		return chip;
	}

	void setNewBadgeVisible(boolean visible)
	{
		if (newBadge.isVisible() != visible)
		{
			newBadge.setVisible(visible);
			revalidate();
			repaint();
		}
	}

	boolean isNewBadgeVisible()
	{
		return newBadge.isVisible();
	}

	public void setRewards(JComponent section)
	{
		rewardsSlot.removeAll();
		if (section != null)
		{
			rewardsSlot.add(section, BorderLayout.CENTER);
		}
		rewardsSlot.setVisible(section != null);
		revalidate();
		repaint();
	}

	void onUsed(Runnable listener)
	{
		onUsed = listener == null ? () -> { } : listener;
	}

	void onCollapseToggled(Consumer<Boolean> listener)
	{
		onCollapseToggled = listener == null ? collapsed -> { } : listener;
	}

	boolean isCollapsed()
	{
		return !content.isVisible();
	}

	void collapse()
	{
		applyCollapsed(true);
	}

	void expand()
	{
		applyCollapsed(false);
	}

	private void applyCollapsed(boolean collapsed)
	{
		content.setVisible(!collapsed);
		title.setIcon(collapsed ? EXPAND_ICON : RETRACT_ICON);
		title.setToolTipText(collapsed ? "Show Microbot Cloud" : "Minimize Microbot Cloud");
		revalidate();
	}

	private void refresh()
	{
		BotAlertStatus status = deviceLinkFlow.status();
		if (status.isOn() && newBadge.isVisible())
		{
			setNewBadgeVisible(false);
			onUsed.run();
		}
		if (status == shown)
		{
			return;
		}
		shown = status;
		alertStatus.setText(status.getText());
		alertStatus.setForeground(status.isOn() ? ColorScheme.PROGRESS_COMPLETE_COLOR : ColorScheme.LIGHT_GRAY_COLOR);
		alertAction.setVisible(status.getAction() != null);
		if (status.getAction() != null)
		{
			alertAction.setText(status.getAction());
		}
	}

	private static class ArrowIcon implements Icon
	{
		private static final int SIZE = 8;
		private final boolean down;

		ArrowIcon(boolean down)
		{
			this.down = down;
		}

		@Override
		public void paintIcon(Component c, Graphics g, int x, int y)
		{
			Graphics2D g2 = (Graphics2D) g.create();
			g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g2.setColor(ColorScheme.LIGHT_GRAY_COLOR);
			if (down)
			{
				g2.fillPolygon(new int[]{x, x + SIZE, x + SIZE / 2}, new int[]{y + 2, y + 2, y + SIZE - 1}, 3);
			}
			else
			{
				g2.fillPolygon(new int[]{x + 1, x + SIZE - 2, x + 1}, new int[]{y, y + SIZE / 2, y + SIZE}, 3);
			}
			g2.dispose();
		}

		@Override
		public int getIconWidth()
		{
			return SIZE;
		}

		@Override
		public int getIconHeight()
		{
			return SIZE;
		}
	}
}
