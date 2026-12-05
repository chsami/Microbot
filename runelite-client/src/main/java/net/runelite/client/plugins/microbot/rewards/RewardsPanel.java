package net.runelite.client.plugins.microbot.rewards;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.event.HierarchyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.Timer;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.PluginPanel;

final class RewardsPanel extends PluginPanel
{
	static final int WIDTH = PluginPanel.PANEL_WIDTH - 20;
	static final int FPS = 30;
	static final long AWAKE_NANOS = 8_000_000_000L;
	static final int TITLE_WIDTH = WIDTH - 54;
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("EEE HH:mm", Locale.ENGLISH);
	static final Color MUTED = new Color(0xADADAD);
	static final int REMINDER_DONE_MS = 1200;

	interface Actions
	{
		void checkin();

		boolean checkedInToday();

		void openChest(String id);

		void repair();

		void remindMe();

		void dismissReminder();

		void openHub();

		void celebrations(RewardsConfig.Celebrations mode);

		RewardsConfig.Celebrations celebrations();

		void sound(boolean on);

		boolean sound();

		void chip(boolean on);

		boolean chip();

		boolean lowCpu();

		void opened();

		void turnOff();
	}

	private final Actions actions;
	private final RewardsArt art;
	private final Hero hero = new Hero();
	private final Goal goal = new Goal();
	private final JPanel quests = column();
	private final JButton checkin = new FlatButton("Check in for today");
	private final JButton openChest = new FlatButton("Open chest", true);
	private final JLabel chestNote = small("", MUTED);
	private final JPanel repairCard = column();
	private final JLabel repairText = small("", ColorScheme.TEXT_COLOR);
	private final JButton repair = new FlatButton("", true);
	private final JPanel reminderRow = column();
	private final JButton remindMe = new FlatButton("Remind me at 20:00 if at risk", true);
	private final JLabel notNow = small("Not now", new Color(0xCFC8DC));
	private final JLabel reminderOn = small("Reminder on", Color.WHITE);
	private final Timer reminderDone;
	private boolean reminderAnswered;
	private boolean reminderOnWanted;
	private final JLabel league = small("", ColorScheme.TEXT_COLOR);
	private final JLabel leagueNote = small("", MUTED);
	private final JLabel monthly = small("", ColorScheme.TEXT_COLOR);
	private final JLabel status = small("", MUTED);
	private final JPanel settingsBody = column();
	private final JComboBox<RewardsConfig.Celebrations> celebrationsBox = new JComboBox<>(RewardsConfig.Celebrations.values());
	private final JLabel dashboardWins = small("", MUTED);
	private final JCheckBox soundBox = new JCheckBox("Celebration sounds");
	private final JCheckBox chipBox = new JCheckBox("Rewards chip in the game");
	private final Timer timer;
	private final Map<String, BufferedImage[]> flames = new HashMap<>();
	private volatile RewardsState state;
	private long startNanos = System.nanoTime();
	private long awakeUntil;
	private boolean busy;

	RewardsPanel(Actions actions, RewardsArt art)
	{
		super(false);
		this.actions = actions;
		this.art = art;
		setLayout(new BorderLayout());
		setBackground(ColorScheme.DARK_GRAY_COLOR);
		setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
		JPanel body = column();
		JLabel title = new JLabel("Microbot Rewards");
		title.setFont(FontManager.getRunescapeBoldFont());
		title.setForeground(ColorScheme.BRAND_ORANGE);
		title.setAlignmentX(LEFT_ALIGNMENT);
		body.add(title);
		body.add(gap(6));
		body.add(hero);
		body.add(gap(8));
		remindMe.setAlignmentX(LEFT_ALIGNMENT);
		remindMe.setToolTipText("Remind me at 20:00 your local time if my streak is at risk");
		remindMe.addActionListener(e -> remind(true));
		notNow.setAlignmentX(LEFT_ALIGNMENT);
		notNow.setHorizontalAlignment(JLabel.RIGHT);
		notNow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 16));
		notNow.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		notNow.setToolTipText("Hide this offer. You can turn the reminder on later on the Rewards hub");
		notNow.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				remind(false);
			}
		});
		reminderRow.add(gap(6));
		reminderRow.add(remindMe);
		reminderRow.add(gap(2));
		reminderRow.add(notNow);
		reminderRow.add(reminderOn);
		reminderOn.setVisible(false);
		reminderRow.setVisible(false);
		body.add(reminderRow);
		reminderDone = new Timer(REMINDER_DONE_MS, e -> reminderRow.setVisible(false));
		reminderDone.setRepeats(false);
		body.add(gap(8));
		body.add(goal);
		body.add(gap(6));
		checkin.setAlignmentX(LEFT_ALIGNMENT);
		checkin.setToolTipText("Counts as today's check-in on Microbot Rewards (+5 Sparks). Any click in this panel does the same");
		checkin.addActionListener(e -> checkedIn());
		body.add(checkin);
		body.add(gap(10));
		body.add(heading("Today's quests"));
		body.add(gap(4));
		body.add(quests);
		body.add(gap(6));
		openChest.setAlignmentX(LEFT_ALIGNMENT);
		openChest.setToolTipText("While a script runs you get a short note instead of the opening animation");
		openChest.addActionListener(e -> openChest());
		body.add(openChest);
		body.add(chestNote);
		repairCard.setBackground(new Color(0x3A2A2A));
		repairCard.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(art.atRisk), BorderFactory.createEmptyBorder(6, 6, 6, 6)));
		repairCard.add(repairText);
		repairCard.add(gap(4));
		repair.setAlignmentX(LEFT_ALIGNMENT);
		repair.addActionListener(e -> repairNow());
		repairCard.add(repair);
		body.add(gap(6));
		body.add(repairCard);
		body.add(gap(10));
		body.add(heading("League"));
		body.add(league);
		body.add(leagueNote);
		body.add(gap(4));
		body.add(monthly);
		body.add(gap(10));
		JButton hub = new FlatButton("Open Rewards hub");
		hub.setToolTipText("Your full streak calendar, league table, achievements and shop on the Microbot dashboard");
		hub.setAlignmentX(LEFT_ALIGNMENT);
		hub.addActionListener(e -> actions.openHub());
		body.add(hub);
		body.add(gap(10));
		JButton settingsToggle = new FlatButton("Settings");
		settingsToggle.setAlignmentX(LEFT_ALIGNMENT);
		settingsToggle.addActionListener(e ->
		{
			settingsBody.setVisible(!settingsBody.isVisible());
			revalidate();
		});
		body.add(settingsToggle);
		JLabel celebrationsLabel = small("Celebrations over the game", ColorScheme.TEXT_COLOR);
		settingsBody.add(gap(4));
		settingsBody.add(celebrationsLabel);
		celebrationsBox.setAlignmentX(LEFT_ALIGNMENT);
		celebrationsBox.setMaximumSize(new Dimension(WIDTH, 26));
		celebrationsBox.setSelectedItem(actions.celebrations());
		celebrationsBox.addActionListener(e ->
		{
			actions.celebrations((RewardsConfig.Celebrations) celebrationsBox.getSelectedItem());
			dashboardWins.setText(dashboardNote(state, (RewardsConfig.Celebrations) celebrationsBox.getSelectedItem()));
		});
		settingsBody.add(celebrationsBox);
		dashboardWins.setForeground(art.atRisk);
		settingsBody.add(dashboardWins);
		soundBox.setSelected(actions.sound());
		soundBox.setAlignmentX(LEFT_ALIGNMENT);
		soundBox.setBackground(ColorScheme.DARK_GRAY_COLOR);
		soundBox.addActionListener(e -> actions.sound(soundBox.isSelected()));
		settingsBody.add(soundBox);
		chipBox.setSelected(actions.chip());
		chipBox.setAlignmentX(LEFT_ALIGNMENT);
		chipBox.setBackground(ColorScheme.DARK_GRAY_COLOR);
		chipBox.addActionListener(e -> actions.chip(chipBox.isSelected()));
		settingsBody.add(chipBox);
		settingsBody.add(small("<html>Celebrations play only in the focused client: small notes while a script runs, still cards when the game runs slowly. A click on the game skips one after a moment.</html>", MUTED));
		JButton off = new FlatButton("Turn Microbot Rewards off");
		off.setAlignmentX(LEFT_ALIGNMENT);
		off.setToolTipText("Hides this panel and the Rewards card and sends nothing more. Turn it back on from the card under Microbot Cloud");
		off.addActionListener(e -> actions.turnOff());
		settingsBody.add(gap(6));
		settingsBody.add(off);
		settingsBody.setVisible(false);
		body.add(settingsBody);
		body.add(gap(8));
		body.add(status);
		add(body, BorderLayout.NORTH);
		listenForCheckin(this);
		timer = new Timer(1000 / FPS, e -> tick());
		timer.setCoalesce(true);
		addHierarchyListener(e ->
		{
			if ((e.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0)
			{
				if (isShowing())
				{
					actions.opened();
				}
				wake();
			}
		});
		show(null);
	}

	private static JPanel column()
	{
		JPanel panel = new JPanel();
		panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
		panel.setBackground(ColorScheme.DARK_GRAY_COLOR);
		panel.setAlignmentX(LEFT_ALIGNMENT);
		return panel;
	}

	private static Component gap(int height)
	{
		Component gap = Box.createVerticalStrut(height);
		((JComponent) gap).setAlignmentX(LEFT_ALIGNMENT);
		return gap;
	}

	private static JLabel heading(String text)
	{
		JLabel label = new JLabel(text);
		label.setFont(FontManager.getRunescapeBoldFont());
		label.setForeground(ColorScheme.TEXT_COLOR);
		label.setAlignmentX(LEFT_ALIGNMENT);
		return label;
	}

	private static JLabel small(String text, Color color)
	{
		JLabel label = new JLabel(text);
		label.setFont(FontManager.getRunescapeSmallFont());
		label.setForeground(color);
		label.setAlignmentX(LEFT_ALIGNMENT);
		return label;
	}

	private final MouseAdapter press = new MouseAdapter()
	{
		@Override
		public void mousePressed(MouseEvent e)
		{
			checkedIn();
		}

		@Override
		public void mouseEntered(MouseEvent e)
		{
			wake();
		}
	};

	private void listenForCheckin(Container container)
	{
		addPress(container, press);
	}

	private static void addPress(Component component, MouseAdapter press)
	{
		component.addMouseListener(press);
		if (component instanceof Container)
		{
			for (Component child : ((Container) component).getComponents())
			{
				addPress(child, press);
			}
		}
	}

	private void checkedIn()
	{
		if (!actions.checkedInToday())
		{
			actions.checkin();
		}
		checkin.setVisible(false);
	}

	private void openChest()
	{
		RewardsState shown = state;
		RewardsState.Chest chest = shown == null ? null : shown.firstChest();
		if (chest == null || busy)
		{
			return;
		}
		busy = true;
		openChest.setEnabled(false);
		chestNote.setText("Opening…");
		actions.openChest(chest.id);
	}

	void chestOpened(String text)
	{
		busy = false;
		openChest.setEnabled(true);
		chestNote.setText(text == null ? "" : text);
	}

	private void remind(boolean on)
	{
		if (reminderAnswered)
		{
			return;
		}
		reminderAnswered = true;
		remindMe.setVisible(false);
		notNow.setVisible(false);
		reminderOn.setForeground(MUTED);
		reminderOn.setText(on ? "Turning the reminder on…" : "Hiding the offer…");
		reminderOn.setVisible(true);
		reminderOnWanted = on;
		if (on)
		{
			actions.remindMe();
		}
		else
		{
			actions.dismissReminder();
		}
		revalidate();
	}

	void reminderSaved(boolean ok)
	{
		if (!reminderAnswered)
		{
			return;
		}
		if (ok)
		{
			if (reminderOnWanted)
			{
				reminderOn.setForeground(art.tokens.color("success"));
				reminderOn.setText("Reminder on");
				reminderDone.restart();
			}
			else
			{
				reminderRow.setVisible(false);
			}
		}
		else
		{
			reminderAnswered = false;
			remindMe.setVisible(true);
			notNow.setVisible(true);
			reminderOn.setForeground(art.atRisk);
			reminderOn.setText("<html>" + (reminderOnWanted ? "Couldn't turn the reminder on, try again" : "Couldn't reach Microbot, try again") + "</html>");
		}
		revalidate();
	}

	boolean reminderOffered()
	{
		return reminderRow.isVisible() && remindMe.isVisible();
	}

	void clickRemindMe()
	{
		remindMe.doClick(0);
	}

	void clickNotNow()
	{
		remind(false);
	}

	private void repairNow()
	{
		repair.setEnabled(false);
		actions.repair();
	}

	void note(String text)
	{
		status.setText(text == null ? "" : "<html>" + text + "</html>");
	}

	void show(RewardsState next)
	{
		state = next;
		RewardsState s = next;
		checkin.setVisible(!actions.checkedInToday() && !checkinDone(s));
		if (s == null && reminderAnswered)
		{
			reminderAnswered = false;
			remindMe.setVisible(true);
			notNow.setVisible(true);
			reminderOn.setVisible(false);
		}
		if (!reminderAnswered)
		{
			reminderRow.setVisible(s != null && s.reminderOffer);
		}
		quests.removeAll();
		if (s == null)
		{
			quests.add(small("Loading your rewards…", MUTED));
			openChest.setVisible(false);
			repairCard.setVisible(false);
			league.setText("");
			leagueNote.setText("");
			monthly.setText("");
		}
		else
		{
			if (s.quests.isEmpty())
			{
				quests.add(small("<html>Daily quests arrive soon. Sparks you earn still count for your goal.</html>", MUTED));
			}
			for (RewardsState.Quest q : s.quests)
			{
				QuestRow row = new QuestRow(q);
				addPress(row, press);
				quests.add(row);
				quests.add(gap(4));
			}
			RewardsState.Chest chest = s.firstChest();
			openChest.setVisible(chest != null);
			if (chest != null)
			{
				openChest.setText("Open " + CelebrationText.pretty(chest.tier) + " chest" + (s.chests.size() > 1 ? " (" + s.chests.size() + " ready)" : ""));
			}
			repairCard.setVisible(s.repair != null);
			if (s.repair != null)
			{
				String until = s.repair.until == null ? "" : " before " + TIME.format(LocalDateTime.ofInstant(s.repair.until, ZoneId.systemDefault()));
				repairText.setText("<html>Your " + s.repair.lostStreak + "-day streak broke. Bring it back" + until + "." + earnBack(s.repair) + "</html>");
				repair.setText("Repair for " + s.repair.costPrisms + " Prisms");
				repair.setEnabled(s.prisms >= s.repair.costPrisms);
				repair.setToolTipText(s.prisms >= s.repair.costPrisms ? null : "You have " + s.prisms + " Prisms" + (s.repair.earnBackAvailable ? ". Meeting your goal and all 3 quests in one day also brings it back" : ""));
			}
			if (s.league == null)
			{
				league.setText("Leagues start soon");
				leagueNote.setText("");
			}
			else if (!s.league.ranked)
			{
				league.setText(CelebrationText.pretty(s.league.tier) + " League");
				leagueNote.setText("<html>Earn Sparks yourself this week to be ranked.</html>");
			}
			else
			{
				league.setText(CelebrationText.pretty(s.league.tier) + " · #" + s.league.rank + " · " + zone(s.league.zone));
				leagueNote.setText("<html>Some rivals are pace-setters, not real users." + endsIn(s.league.endsAt, s.serverNow) + "</html>");
			}
			monthly.setText(s.monthly == null ? "" : CelebrationText.pretty(s.monthly.key) + " challenge: " + s.monthly.progress + "/" + s.monthly.target + (s.monthly.done ? " · done" : ""));
		}
		dashboardWins.setText(dashboardNote(s, (RewardsConfig.Celebrations) celebrationsBox.getSelectedItem()));
		hero.repaint();
		goal.repaint();
		revalidate();
		repaint();
		wake();
	}

	static String earnBack(RewardsState.Repair repair)
	{
		if (!repair.earnBackAvailable)
		{
			return "";
		}
		return "<br>Or earn it back free: meet your goal and finish all 3 quests in one day (goal " + (repair.earnBackGoalMet ? "met" : "to do")
			+ ", quests " + Math.min(3, repair.earnBackQuestsDone) + "/3).";
	}

	static String fit(String text, FontMetrics fm, int width)
	{
		if (fm.stringWidth(text) <= width)
		{
			return text;
		}
		String cut = text;
		while (cut.length() > 1 && fm.stringWidth(cut + "…") > width)
		{
			cut = cut.substring(0, cut.length() - 1);
		}
		return cut.trim() + "…";
	}

	static String[] wrap(String text, FontMetrics fm, int width)
	{
		if (fm.stringWidth(text) <= width)
		{
			return new String[]{text};
		}
		String[] words = text.split(" ");
		StringBuilder first = new StringBuilder();
		int i = 0;
		while (i < words.length)
		{
			String next = first.length() == 0 ? words[i] : first + " " + words[i];
			if (fm.stringWidth(next) > width && first.length() > 0)
			{
				break;
			}
			first.setLength(0);
			first.append(next);
			i++;
		}
		if (i >= words.length)
		{
			return new String[]{fit(first.toString(), fm, width)};
		}
		String rest = String.join(" ", java.util.Arrays.copyOfRange(words, i, words.length));
		return new String[]{fit(first.toString(), fm, width), fit(rest, fm, width)};
	}

	private static String html(String text)
	{
		return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
	}

	static String dashboardNote(RewardsState s, RewardsConfig.Celebrations local)
	{
		if (s == null || local == null || CelebrationQueue.strictest(s.celebrations, local.wire).equals(local.wire))
		{
			return "";
		}
		return "<html>Your dashboard setting (" + CelebrationText.pretty(s.celebrations) + ") wins while it is calmer</html>";
	}

	RewardsState state()
	{
		return state;
	}

	private static String zone(String zone)
	{
		if ("promote".equals(zone))
		{
			return "Promotion zone";
		}
		if ("demote".equals(zone))
		{
			return "Demotion zone";
		}
		return "Safe";
	}

	private static String endsIn(Instant endsAt, Instant now)
	{
		if (endsAt == null || now == null)
		{
			return "";
		}
		Duration left = Duration.between(now, endsAt);
		if (left.isNegative())
		{
			return "";
		}
		long days = left.toDays();
		return days > 0 ? " Week ends in " + days + "d." : " Week ends in " + Math.max(1, left.toHours()) + "h.";
	}

	void wake()
	{
		awakeUntil = System.nanoTime() + AWAKE_NANOS;
		animate();
	}

	void animate()
	{
		boolean wanted = isShowing() && state != null && !actions.lowCpu() && System.nanoTime() - awakeUntil < 0;
		if (wanted && !timer.isRunning())
		{
			timer.start();
		}
		else if (!wanted && timer.isRunning())
		{
			timer.stop();
		}
	}

	boolean animating()
	{
		return timer.isRunning();
	}

	void stop()
	{
		timer.stop();
		flames.clear();
	}

	private void tick()
	{
		if (!isShowing() || System.nanoTime() - awakeUntil >= 0)
		{
			timer.stop();
			return;
		}
		hero.repaint();
	}

	private double seconds()
	{
		return (System.nanoTime() - startNanos) / 1e9;
	}

	private BufferedImage flameFrame(String tier, double seconds, boolean still)
	{
		BufferedImage[] frames = flames.computeIfAbsent(tier, t -> art.flameFrames(t, 64, FPS, FPS));
		int index = still ? 0 : (int) (seconds * FPS) % frames.length;
		return frames[index];
	}

	private final class Hero extends JComponent
	{
		Hero()
		{
			setPreferredSize(new Dimension(WIDTH, 128));
			setMaximumSize(new Dimension(Integer.MAX_VALUE, 128));
			setAlignmentX(LEFT_ALIGNMENT);
		}

		@Override
		protected void paintComponent(Graphics graphics)
		{
			Graphics2D g = (Graphics2D) graphics.create();
			RewardsArt.smooth(g);
			int w = getWidth();
			int h = getHeight();
			RewardsState s = state;
			boolean risk = s != null && s.atRisk;
			double t = seconds();
			RoundRectangle2D card = new RoundRectangle2D.Double(0.5, 0.5, w - 1, h - 1, 14, 14);
			g.setPaint(new GradientPaint(0, 0, art.panelHi, 0, h, art.panel));
			g.fill(card);
			double pulse = risk && !actions.lowCpu() ? 0.5 + 0.5 * Math.sin(t * Math.PI * 2 / 1.6) : 1;
			g.setColor(risk ? RewardsArt.alpha(art.atRisk, 0.45 + 0.55 * pulse) : RewardsArt.alpha(art.panelHi.brighter(), 0.8));
			g.setStroke(new BasicStroke(risk ? 2f : 1f));
			g.draw(card);
			if (s == null)
			{
				g.setFont(FontManager.getRunescapeFont());
				g.setColor(MUTED);
				g.drawString("Loading…", 14, h / 2 + 4);
				g.dispose();
				return;
			}
			String tier = s.flameTier == null ? RewardsArt.flameTier(s.streak) : s.flameTier;
			boolean still = actions.lowCpu();
			g.setPaint(new java.awt.RadialGradientPaint(new java.awt.geom.Point2D.Double(40, 50), 40f, new float[]{0f, 1f},
				new Color[]{RewardsArt.alpha(art.flameColors(tier, t)[1], 0.35), RewardsArt.alpha(art.flameColors(tier, t)[1], 0)}));
			g.fill(new Ellipse2D.Double(0, 10, 80, 80));
			if ("prismatic".equals(tier))
			{
				art.flame(g, tier, 40, 74, 60, still ? 0 : t, still ? 0 : 1, 0);
			}
			else
			{
				g.drawImage(flameFrame(tier, t, still), 8, 12, null);
			}
			g.setFont(CelebrationScene.BIG.deriveFont(36f));
			g.setColor(Color.WHITE);
			String number = String.valueOf(s.streak);
			g.drawString(number, 76, 48);
			g.setFont(FontManager.getRunescapeBoldFont());
			g.setColor(ColorScheme.TEXT_COLOR);
			g.drawString("day streak", 78, 64);
			g.setFont(FontManager.getRunescapeSmallFont());
			g.setColor(risk ? art.atRisk : MUTED);
			g.drawString(todayLine(s), 78, 78);
			g.setColor(MUTED);
			g.drawString("Longest " + s.longest, 78, 91);
			for (int i = 0; i < Math.max(1, s.maxFreezes); i++)
			{
				art.freezeCube(g, 12 + i * 20, h - 24, 14, i < s.freezes);
			}
			g.setColor(MUTED);
			g.drawString(s.freezes == 1 ? "1 freeze" : s.freezes + " freezes", 16 + Math.max(1, s.maxFreezes) * 20, h - 13);
			String prisms = String.valueOf(s.prisms);
			g.setFont(FontManager.getRunescapeBoldFont());
			FontMetrics fm = g.getFontMetrics();
			int px = w - 12 - fm.stringWidth(prisms);
			art.prism(g, px - 22, h - 28, 18);
			g.setColor(Color.WHITE);
			g.drawString(prisms, px, h - 13);
			art.bit(g, pose(s), w - 44, 4, 38, still ? 0 : t);
			g.dispose();
		}
	}

	static String todayLine(RewardsState s)
	{
		if ("met".equals(s.streakToday))
		{
			return "today: done";
		}
		if ("frozen".equals(s.streakToday))
		{
			return "today: frozen";
		}
		return s.atRisk ? "today: at risk" : "today: to do";
	}

	static RewardsArt.Pose pose(RewardsState s)
	{
		if (s.repair != null || s.streak == 0 && s.longest > 0)
		{
			return RewardsArt.Pose.SAD;
		}
		if (s.atRisk)
		{
			return RewardsArt.Pose.WORRIED;
		}
		if ("frozen".equals(s.streakToday))
		{
			return RewardsArt.Pose.SLEEPY;
		}
		if (s.goalMet && s.humanSeen)
		{
			return RewardsArt.Pose.CHEER;
		}
		return RewardsArt.Pose.IDLE;
	}

	static boolean checkinDone(RewardsState s)
	{
		if (s == null)
		{
			return false;
		}
		for (RewardsState.Quest q : s.quests)
		{
			if (RewardsKeys.CHECKIN.equals(q.key) && (q.done || q.progress >= q.target))
			{
				return true;
			}
		}
		return false;
	}

	static String goalNote(RewardsState s)
	{
		if (s.goalMet && !s.humanSeen)
		{
			return "Bots alone don't keep your streak: check in";
		}
		if (s.atRisk)
		{
			return "Your streak needs " + s.sparksToGoal() + " more Sparks today";
		}
		if (s.goalMet)
		{
			return "Daily goal met";
		}
		return s.sparksToGoal() + " Sparks to your daily goal";
	}

	private final class Goal extends JComponent
	{
		Goal()
		{
			setPreferredSize(new Dimension(WIDTH, 74));
			setMaximumSize(new Dimension(Integer.MAX_VALUE, 74));
			setAlignmentX(LEFT_ALIGNMENT);
		}

		@Override
		protected void paintComponent(Graphics graphics)
		{
			RewardsState s = state;
			if (s == null)
			{
				return;
			}
			Graphics2D g = (Graphics2D) graphics.create();
			RewardsArt.smooth(g);
			int w = getWidth();
			g.setFont(FontManager.getRunescapeBoldFont());
			g.setColor(ColorScheme.TEXT_COLOR);
			art.spark(g, 7, 9, 14);
			g.drawString("Daily goal", 17, 14);
			String count = s.todaySparks + " / " + s.goal + " Sparks";
			FontMetrics fm = g.getFontMetrics();
			g.drawString(count, w - fm.stringWidth(count) - 2, 14);
			RoundRectangle2D track = new RoundRectangle2D.Double(0, 20, w - 1, 12, 12, 12);
			g.setColor(art.panel);
			g.fill(track);
			double fill = s.goal <= 0 ? 0 : Math.min(1, s.todaySparks / (double) s.goal);
			if (fill > 0)
			{
				g.setPaint(new GradientPaint(0, 0, art.tokens.color("goalA"), w, 0, art.tokens.color("goalB")));
				g.fill(new RoundRectangle2D.Double(0, 20, Math.max(12, (w - 1) * fill), 12, 12, 12));
				g.setColor(new Color(255, 255, 255, 70));
				g.fill(new RoundRectangle2D.Double(2, 21, Math.max(8, (w - 5) * fill), 4, 4, 4));
			}
			g.setColor(RewardsArt.alpha(art.ink, 0.9));
			g.draw(track);
			g.setFont(FontManager.getRunescapeSmallFont());
			boolean warn = s.atRisk || s.goalMet && !s.humanSeen;
			g.setColor(warn ? art.atRisk : s.goalMet ? art.tokens.color("success") : MUTED);
			g.drawString(goalNote(s), 0, 46);
			if (!s.boosts.isEmpty())
			{
				RewardsState.Boost boost = s.boosts.get(0);
				String left = boost.endsAt == null || s.serverNow == null ? "" : " · " + Math.max(1, Duration.between(s.serverNow, boost.endsAt).toMinutes()) + " min";
				String chip = "2x Sparks" + left;
				int cw = g.getFontMetrics().stringWidth(chip) + 6;
				g.setColor(RewardsArt.alpha(art.spark, 0.25));
				g.fill(new RoundRectangle2D.Double(0, 56, cw + 14, 16, 16, 16));
				art.spark(g, 9, 64, 11);
				g.setColor(art.spark);
				g.drawString(chip, 16, 68);
			}
			g.dispose();
		}
	}

	private final class QuestRow extends JPanel
	{
		QuestRow(RewardsState.Quest q)
		{
			setLayout(new BorderLayout(6, 0));
			setBackground(ColorScheme.DARKER_GRAY_COLOR);
			setBorder(BorderFactory.createEmptyBorder(5, 6, 5, 6));
			setAlignmentX(LEFT_ALIGNMENT);
			setMaximumSize(new Dimension(Integer.MAX_VALUE, 76));
			JPanel text = new JPanel();
			text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
			text.setOpaque(false);
			String full = q.title == null ? CelebrationText.pretty(q.key) : q.title;
			JLabel title = small(full, ColorScheme.TEXT_COLOR);
			title.setFont(FontManager.getRunescapeFont());
			String[] lines = wrap(full, title.getFontMetrics(title.getFont()), TITLE_WIDTH);
			title.setText(lines.length == 1 ? lines[0] : "<html>" + html(lines[0]) + "<br>" + html(lines[1]) + "</html>");
			if (!String.join(" ", lines).equals(full))
			{
				title.setToolTipText(full);
			}
			text.add(title);
			text.add(gap(3));
			text.add(new Bar(q));
			text.add(gap(3));
			String line = q.done ? "Done" : q.pendingHuman ? "Check in or switch a script on yourself" : q.progress + " / " + q.target;
			JLabel action = small(line, q.pendingHuman ? art.atRisk : q.done ? art.tokens.color("success") : MUTED);
			String[] statusLines = wrap(line, action.getFontMetrics(action.getFont()), TITLE_WIDTH);
			action.setText(statusLines.length == 1 ? statusLines[0] : "<html>" + html(statusLines[0]) + "<br>" + html(statusLines[1]) + "</html>");
			text.add(action);
			if (q.pendingHuman)
			{
				setToolTipText("Reached. It completes once you check in or switch a script on yourself today: bots alone don't finish quests");
				title.setToolTipText(getToolTipText());
			}
			add(text, BorderLayout.CENTER);
			add(new ChestIcon(q), BorderLayout.EAST);
		}
	}

	private final class Bar extends JComponent
	{
		private final RewardsState.Quest quest;

		Bar(RewardsState.Quest quest)
		{
			this.quest = quest;
			setAlignmentX(LEFT_ALIGNMENT);
			setPreferredSize(new Dimension(TITLE_WIDTH, 4));
			setMaximumSize(new Dimension(Integer.MAX_VALUE, 4));
		}

		@Override
		protected void paintComponent(Graphics graphics)
		{
			Graphics2D g = (Graphics2D) graphics.create();
			RewardsArt.smooth(g);
			int w = getWidth();
			g.setColor(new Color(0x3A3A3A));
			g.fill(new RoundRectangle2D.Double(0, 0, w, 4, 4, 4));
			double fill = quest.done ? 1 : quest.fraction();
			if (fill > 0)
			{
				g.setColor(quest.done ? art.tokens.color("success") : quest.pendingHuman ? art.atRisk : art.spark);
				g.fill(new RoundRectangle2D.Double(0, 0, Math.max(4, w * fill), 4, 4, 4));
			}
			g.dispose();
		}
	}

	private final class ChestIcon extends JComponent
	{
		private final RewardsState.Quest quest;

		ChestIcon(RewardsState.Quest quest)
		{
			this.quest = quest;
			setPreferredSize(new Dimension(30, 28));
			setToolTipText(quest.chestTier == null ? null : CelebrationText.pretty(quest.chestTier) + " chest" + (quest.done && !quest.chestOpened ? " · ready to open" : ""));
		}

		@Override
		protected void paintComponent(Graphics graphics)
		{
			if (quest.chestTier == null)
			{
				return;
			}
			Graphics2D g = (Graphics2D) graphics.create();
			RewardsArt.smooth(g);
			boolean ready = quest.done && !quest.chestOpened;
			if (ready)
			{
				Color glow = art.tokens.rarity(CelebrationText.rarityOfChestTier(quest.chestTier));
				g.setPaint(new java.awt.RadialGradientPaint(new java.awt.geom.Point2D.Double(15, 14), 15f, new float[]{0f, 1f},
					new Color[]{RewardsArt.alpha(glow, 0.55), RewardsArt.alpha(glow, 0)}));
				g.fill(new Ellipse2D.Double(0, -1, 30, 30));
			}
			Graphics2D faded = (Graphics2D) g.create();
			if (!quest.done)
			{
				faded.setComposite(java.awt.AlphaComposite.getInstance(java.awt.AlphaComposite.SRC_OVER, 0.55f));
			}
			art.chest(faded, quest.chestTier, 3, 3, 24, quest.chestOpened ? 1 : 0, 0, null);
			faded.dispose();
			g.dispose();
		}
	}
}
