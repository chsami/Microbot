package net.runelite.client.plugins.microbot.rewards;

import static net.runelite.client.plugins.microbot.rewards.CasinoDraw.AT_RISK;
import static net.runelite.client.plugins.microbot.rewards.CasinoDraw.FADED;
import static net.runelite.client.plugins.microbot.rewards.CasinoDraw.GOLD;
import static net.runelite.client.plugins.microbot.rewards.CasinoDraw.J_MUTED;
import static net.runelite.client.plugins.microbot.rewards.CasinoDraw.J_TEXT;
import static net.runelite.client.plugins.microbot.rewards.CasinoDraw.RED_TEXT;
import static net.runelite.client.plugins.microbot.rewards.CasinoDraw.SPARK_GOLD;
import static net.runelite.client.plugins.microbot.rewards.CasinoDraw.SUCCESS;
import static net.runelite.client.plugins.microbot.rewards.CasinoDraw.TEXT;
import static net.runelite.client.plugins.microbot.rewards.CasinoDraw.WHITE;

import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.HierarchyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.Timer;
import net.runelite.client.ui.PluginPanel;

final class RewardsPanel extends PluginPanel
{
	static final int WIDTH = PluginPanel.PANEL_WIDTH - 16;
	static final int WIDE = 232;
	static final int NARROW = WIDE - 16;
	static final int TICK_MS = 125;
	static final long AWAKE_NANOS = 8_000_000_000L;
	static final int REMINDER_DONE_MS = 1200;
	static final int FUEL_CONFIRM_MS = 4000;
	static final int HEADER_H = 48;
	static final int RULE_Y = 38;
	static final int QUEST_ROW = 36;
	static final Color MUTED = J_MUTED;
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("EEE HH:mm", Locale.ENGLISH);

	interface Actions
	{
		void checkin();

		boolean checkedInToday();

		void openChest(String id);

		void repair();

		void fuel();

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
	private final CasinoAtlas atlas = CasinoAtlas.get();
	private final Section header = new Section(this::headerHeight, this::paintHeader);
	private final Section identity = new Section(this::identityHeight, this::paintIdentity);
	private final Section streakCard = new Section(this::streakHeight, this::paintStreak);
	private final Section goal = new Section(this::goalHeight, this::paintGoal);
	private final Section quests = new Section(this::questsHeight, this::paintQuests);
	private final Section repairCard = new Section(this::repairHeight, this::paintRepair);
	private final Section league = new Section(this::leagueHeight, this::paintLeague);
	private final Section prismsCard = new Section(this::prismsHeight, this::paintPrisms);
	private final Section nextUp = new Section(this::nextHeight, this::paintNext);
	private final Section community = new Section(this::communityHeight, this::paintCommunity);
	private final Section monthly = new Section(this::monthlyHeight, this::paintMonthly);
	private final Section status = new Section(this::statusHeight, this::paintStatus);
	private final CasinoButton checkin;
	private final CasinoButton openChest;
	private final CasinoButton repair;
	private final CasinoButton fuel;
	private final CasinoButton remindMe;
	private final CasinoButton notNow;
	private final JPanel reminderRow = column();
	private final Timer reminderDone;
	private final JPanel settingsBody = column();
	private final JComboBox<RewardsConfig.Celebrations> celebrationsBox = new JComboBox<>(RewardsConfig.Celebrations.values());
	private final JCheckBox soundBox = new JCheckBox("Celebration sounds");
	private final JCheckBox chipBox = new JCheckBox("Rewards chip in the game");
	private final Timer timer;
	private volatile RewardsState state;
	private boolean reminderAnswered;
	private boolean reminderOnWanted;
	private String reminderNote;
	private Color reminderNoteColour = MUTED;
	private String chestNote = "";
	private String statusText = "";
	private String dashboardNote = "";
	private final long startNanos = System.nanoTime();
	private long awakeUntil;
	private boolean busy;
	private boolean fueling;
	private boolean fuelArmed;
	private String fuelDoneWeek;
	private final Timer fuelDisarm;

	RewardsPanel(Actions actions)
	{
		super();
		this.actions = actions;
		checkin = new CasinoButton("Check in for today", CasinoButton.Style.GHOST, 24);
		openChest = new CasinoButton("Open chest", CasinoButton.Style.CRIMSON, 32);
		repair = new CasinoButton("Repair", CasinoButton.Style.CRIMSON, 28);
		fuel = new CasinoButton("Fuel", CasinoButton.Style.GHOST, 24);
		remindMe = new CasinoButton("Remind me at 8 PM", CasinoButton.Style.GHOST, 26);
		remindMe.icon("icon.bell");
		notNow = new CasinoButton("Not now", CasinoButton.Style.FLAT, 22);
		setLayout(new BorderLayout());
		setOpaque(true);
		setBackground(CasinoDraw.PANEL_BG);
		setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
		JPanel body = column();
		body.add(header);
		body.add(identity);
		body.add(streakCard);
		body.add(gap(8));
		body.add(goal);
		body.add(gap(4));
		checkin.setToolTipText("Counts as today's check-in on Microbot Rewards (+5 Sparks). Any click in this panel does the same");
		checkin.addActionListener(e -> checkedIn());
		body.add(checkin);
		body.add(gap(6));
		body.add(quests);
		body.add(repairCard);
		repair.addActionListener(e -> repairNow());
		body.add(repair);
		body.add(gap(4));
		body.add(league);
		body.add(gap(8));
		body.add(prismsCard);
		body.add(gap(10));
		openChest.setToolTipText("While a script runs you get a short note instead of the reveal");
		openChest.addActionListener(e -> openChest());
		body.add(openChest);
		remindMe.setToolTipText("Remind me at 8 PM your local time if my streak is at risk");
		remindMe.addActionListener(e -> remind(true));
		notNow.setToolTipText("Hide this offer. You can turn the reminder on later on the Rewards hub");
		notNow.addActionListener(e -> remind(false));
		reminderRow.add(gap(8));
		reminderRow.add(remindMe);
		reminderRow.add(gap(4));
		reminderRow.add(notNow);
		reminderRow.setVisible(false);
		body.add(reminderRow);
		reminderDone = new Timer(REMINDER_DONE_MS, e ->
		{
			reminderNote = null;
			reminderRow.setVisible(false);
			goal.refresh();
		});
		reminderDone.setRepeats(false);
		body.add(gap(8));
		body.add(nextUp);
		body.add(community);
		fuel.addActionListener(e -> fuelNow());
		fuelDisarm = new Timer(FUEL_CONFIRM_MS, e ->
		{
			fuelArmed = false;
			show(state);
		});
		fuelDisarm.setRepeats(false);
		body.add(fuel);
		body.add(gap(4));
		body.add(monthly);
		body.add(gap(4));
		CasinoButton hub = new CasinoButton("Open Rewards on the dashboard", CasinoButton.Style.FLAT, 24);
		hub.setToolTipText("Your full streak calendar, league table, achievements and shop on the Microbot dashboard");
		hub.addActionListener(e -> actions.openHub());
		body.add(hub);
		body.add(gap(6));
		CasinoButton settingsToggle = new CasinoButton("Settings", CasinoButton.Style.FLAT, 22);
		settingsToggle.addActionListener(e ->
		{
			settingsBody.setVisible(!settingsBody.isVisible());
			revalidate();
		});
		body.add(settingsToggle);
		settingsBody.add(gap(6));
		settingsBody.add(new Section((s, w) -> 14, (g, s, w) -> CasinoDraw.text(g, "Celebrations over the game", 0, 7, CasinoDraw.Text.of(10, 700, GOLD).left())));
		celebrationsBox.setAlignmentX(LEFT_ALIGNMENT);
		celebrationsBox.setMaximumSize(new Dimension(WIDTH, 24));
		celebrationsBox.setSelectedItem(actions.celebrations());
		celebrationsBox.addActionListener(e ->
		{
			actions.celebrations((RewardsConfig.Celebrations) celebrationsBox.getSelectedItem());
			dashboardNote = dashboardNote(state, (RewardsConfig.Celebrations) celebrationsBox.getSelectedItem());
			status.refresh();
		});
		settingsBody.add(celebrationsBox);
		soundBox.setSelected(actions.sound());
		soundBox.setToolTipText("Short synthesised chimes for celebrations, off by default");
		style(soundBox);
		soundBox.addActionListener(e -> actions.sound(soundBox.isSelected()));
		settingsBody.add(soundBox);
		chipBox.setSelected(actions.chip());
		style(chipBox);
		chipBox.addActionListener(e -> actions.chip(chipBox.isSelected()));
		settingsBody.add(chipBox);
		settingsBody.add(new Section((s, w) -> 13 * wrapped(SETTINGS_NOTE, small(), w, 4).size() + 4, (g, s, w) -> lines(g, wrapped(SETTINGS_NOTE, small(), w, 4), 0, 7, MUTED, small())));
		CasinoButton off = new CasinoButton("Turn Microbot Rewards off", CasinoButton.Style.FLAT, 22);
		off.setToolTipText("Hides this panel and the Rewards card and sends nothing more. Turn it back on from the card under Microbot Cloud");
		off.addActionListener(e -> actions.turnOff());
		settingsBody.add(gap(6));
		settingsBody.add(off);
		settingsBody.setVisible(false);
		body.add(settingsBody);
		body.add(gap(6));
		body.add(status);
		add(body, BorderLayout.NORTH);
		listenForCheckin(this);
		timer = new Timer(TICK_MS, e -> tick());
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
		addComponentListener(new java.awt.event.ComponentAdapter()
		{
			@Override
			public void componentResized(java.awt.event.ComponentEvent e)
			{
				RewardsState s = state;
				if (!reminderAnswered && s != null && reminderRow.isVisible() != (s.reminderOffer && wide()))
				{
					reminderRow.setVisible(s.reminderOffer && wide());
					revalidate();
				}
			}
		});
		show(null);
	}

	static final String PENDING_HUMAN = "Check in to count it";

	boolean wide()
	{
		return (getWidth() > 0 ? getWidth() : PluginPanel.PANEL_WIDTH) >= WIDE;
	}

	static final String SETTINGS_NOTE = "Celebrations play only in the focused client: small cards while a script runs, still cards when the game runs slowly. A click on the game skips one after a moment.";

	private void style(JCheckBox box)
	{
		box.setAlignmentX(LEFT_ALIGNMENT);
		box.setOpaque(false);
		box.setForeground(J_TEXT);
		box.setFont(CasinoFonts.font(false, 500, 11, 0));
	}

	private static JPanel column()
	{
		JPanel panel = new JPanel();
		panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
		panel.setOpaque(false);
		panel.setAlignmentX(LEFT_ALIGNMENT);
		return panel;
	}

	private static Component gap(int height)
	{
		Component gap = Box.createVerticalStrut(height);
		((JComponent) gap).setAlignmentX(LEFT_ALIGNMENT);
		return gap;
	}

	@Override
	protected void paintComponent(Graphics graphics)
	{
		Graphics2D g = (Graphics2D) graphics.create();
		g.setColor(CasinoDraw.PANEL_BG);
		g.fillRect(0, 0, getWidth(), getHeight());
		if (header.isShowing() || header.getParent() != null)
		{
			Rectangle at = javax.swing.SwingUtilities.convertRectangle(header.getParent(), header.getBounds(), this);
			BufferedImage rule = atlas.brand("red-border.png");
			CasinoDraw.quality(g);
			g.drawImage(rule, 0, at.y + RULE_Y, getWidth(), at.y + RULE_Y + 4, 0, 0, Math.min(rule.getWidth(), 240), rule.getHeight(), null);
		}
		g.dispose();
	}

	private final class Section extends JComponent
	{
		private final Sizer sizer;
		private final Drawer drawer;

		Section(Sizer sizer, Drawer drawer)
		{
			this.sizer = sizer;
			this.drawer = drawer;
			setAlignmentX(LEFT_ALIGNMENT);
			setOpaque(false);
			addComponentListener(new java.awt.event.ComponentAdapter()
			{
				private int laidOut = RewardsPanel.WIDTH;

				@Override
				public void componentResized(java.awt.event.ComponentEvent e)
				{
					if (getWidth() != laidOut)
					{
						laidOut = getWidth();
						revalidate();
					}
				}
			});
		}

		void refresh()
		{
			revalidate();
			repaint();
		}

		int width()
		{
			return getWidth() > 0 ? getWidth() : RewardsPanel.WIDTH;
		}

		@Override
		public Dimension getPreferredSize()
		{
			return new Dimension(RewardsPanel.WIDTH, sizer.height(state, width()));
		}

		@Override
		public Dimension getMaximumSize()
		{
			return new Dimension(Integer.MAX_VALUE, sizer.height(state, width()));
		}

		@Override
		protected void paintComponent(Graphics graphics)
		{
			if (getHeight() <= 0)
			{
				return;
			}
			Graphics2D g = (Graphics2D) graphics.create();
			CasinoDraw.quality(g);
			drawer.paint(g, state, getWidth());
			g.dispose();
		}
	}

	interface Sizer
	{
		int height(RewardsState s, int width);
	}

	interface Drawer
	{
		void paint(Graphics2D g, RewardsState s, int width);
	}

	static CasinoDraw.Text small()
	{
		return CasinoDraw.Text.of(9, 600, MUTED).left();
	}

	static List<String> wrapped(String text, CasinoDraw.Text t, int w, int max)
	{
		return CasinoDraw.wrap(text, w, t, max);
	}

	private static void lines(Graphics2D g, List<String> lines, double x, double middle, Color colour, CasinoDraw.Text t)
	{
		double y = middle;
		for (String line : lines)
		{
			CasinoDraw.Text c = CasinoDraw.Text.of(t.size, t.weight, colour).left();
			CasinoDraw.text(g, line, x, y, c);
			y += t.size + 4;
		}
	}

	double seconds()
	{
		return actions.lowCpu() ? 0 : (System.nanoTime() - startNanos) / 1e9;
	}

	private int headerHeight(RewardsState s, int w)
	{
		return HEADER_H;
	}

	private void paintHeader(Graphics2D g, RewardsState s, int w)
	{
		atlas.draw(g, "brush", -4 + 48, 15 + 12.5, 96 / 248.0, .9);
		CasinoDraw.text(g, "REWARDS", 2, 11, CasinoDraw.Text.serif(15, WHITE).left().ls(1.5).shadow());
		String pose = s == null ? "idle" : pose(s);
		atlas.draw(g, bitKey(s, pose) + ".s", w - 14, 12, 1);
		if (s == null)
		{
			CasinoDraw.text(g, "Loading your rewards...", 0, 30, CasinoDraw.Text.of(9, 600, MUTED).left());
		}
	}

	static String bitKey(RewardsState s, String pose)
	{
		String way = s == null ? null : s.bitColorKey;
		String colour = "classic";
		if (way != null)
		{
			for (String known : CasinoScene.COLOURWAYS)
			{
				if (known.equals(way))
				{
					colour = known;
				}
			}
		}
		return "bit." + colour + "." + pose;
	}

	private int identityHeight(RewardsState s, int w)
	{
		return s == null || s.handle == null && CelebrationText.titleName(s.title) == null ? 0 : 28;
	}

	static String frameSprite(String frame)
	{
		if (frame == null || frame.isEmpty() || "none".equals(frame))
		{
			return "avatar.none";
		}
		String month = CelebrationText.monthBadge(frame);
		if (month != null)
		{
			return "avatar.month." + month;
		}
		if (frame.startsWith("frame_season_"))
		{
			return "avatar.season";
		}
		return "avatar." + frame.replace("frame_", "");
	}

	private void paintIdentity(Graphics2D g, RewardsState s, int w)
	{
		if (s == null || identityHeight(s, w) == 0)
		{
			return;
		}
		String frame = frameSprite(s.frame);
		if (!atlas.has(frame))
		{
			frame = "avatar.none";
		}
		atlas.draw(g, frame, 11, 12, .34);
		double x = 26;
		String name = s.handle == null ? "You" : s.handle;
		CasinoDraw.Text nt = CasinoDraw.Text.of(10.5, 800, WHITE).left();
		String title = CelebrationText.titleName(s.title);
		double titleW = title == null ? 0 : Math.min(w - x - 60, CasinoDraw.measure(title, CasinoDraw.Text.of(9, 700, WHITE)) + 16);
		String shownName = CasinoDraw.fit(name, w - x - (title == null ? 0 : titleW + 6), nt);
		double nw = CasinoDraw.text(g, shownName, x, 12, nt);
		if (title != null && titleW > 24)
		{
			String kind = CelebrationText.monthBadge(s.title) != null ? "month" : CelebrationText.shopTitle(s.title) || "title_consistent".equals(s.title) ? "shop" : "earned";
			double tx = x + nw + 6;
			atlas.nine(g, "chip.title." + kind, tx, 4, titleW, 17, 1);
			Color col = "earned".equals(kind) ? new Color(0x2A0606) : "month".equals(kind) ? new Color(0x9CC8F0) : WHITE;
			CasinoDraw.Text tt = CasinoDraw.Text.of(9, 700, col);
			CasinoDraw.text(g, CasinoDraw.fit(title, titleW - 12, tt), tx + titleW / 2, 12.5, tt);
		}
	}

	private int streakHeight(RewardsState s, int w)
	{
		return s == null ? 0 : 66;
	}

	private void paintStreak(Graphics2D g, RewardsState s, int w)
	{
		if (s == null)
		{
			return;
		}
		CasinoDraw.panelBox(g, 0, 0, w, 66);
		if (s.atRisk)
		{
			g.setStroke(new BasicStroke(1f));
			g.setColor(CasinoDraw.alpha(AT_RISK, .8));
			g.draw(CasinoDraw.rr(.5, .5, w - 1, 65, 4));
		}
		String tier = s.streak <= 0 ? "out" : s.flameTier == null ? CasinoScene.flameTierOf(s.streak) : s.flameTier;
		if (!atlas.has("flame." + tier))
		{
			tier = "blaze";
		}
		double t = seconds();
		double flicker = t == 0 ? 1 : 1 + .03 * Math.sin(t * 9) + .02 * Math.sin(t * 23);
		atlas.draw(g, "glow.ember", 28, 36, 1.4, .3, 0, 1, 1, true);
		atlas.draw(g, "flame." + tier, 26, 33 + 22 * (1 - flicker), 44 / 96.0, 1, 0, 1, flicker, false);
		String streak = String.valueOf(Math.max(0, s.streak));
		double tile = streak.length() >= 3 ? 19 : 23;
		CasinoDraw.flaps(g, 85, 25, streak, tile, 1);
		atlas.draw(g, "word.DAY_STREAK", 85, 55, .44);
		boolean narrow = w < NARROW;
		double rx = w - (narrow ? 6 : 8);
		CasinoDraw.text(g, "Best " + Math.max(s.longest, s.streak), rx, narrow ? 15 : 14, CasinoDraw.Text.of(narrow ? 9 : 9.5, 700, TEXT).right());
		String tierAt = s.nextMilestone == null ? null : CelebrationText.pretty(CasinoScene.milestoneTier(s.nextMilestone));
		String next = s.nextMilestone == null ? null : narrow ? tierAt + " at " + s.nextMilestone : tierAt + " chest";
		if (next != null)
		{
			CasinoDraw.text(g, next, rx, narrow ? 29 : 28, CasinoDraw.Text.of(narrow ? 8.5 : 9, 600, J_MUTED).right());
			if (!narrow)
			{
				CasinoDraw.text(g, "at day " + s.nextMilestone, rx, 40, CasinoDraw.Text.of(9, 600, J_MUTED).right());
			}
		}
		int slots = Math.min(5, Math.max(0, s.maxFreezes));
		for (int i = 0; i < slots; i++)
		{
			double cx = rx - 5 - (slots - 1 - i) * 12;
			atlas.draw(g, i < s.freezes ? "icon.snowflake" : "icon.snowflake.ink", cx, 54, .62, i < s.freezes ? 1 : .35);
		}
	}

	private int goalHeight(RewardsState s, int w)
	{
		if (s == null)
		{
			return 0;
		}
		int h = 45 + 12 * goalNoteLines(s, w).size();
		if (!s.boosts.isEmpty())
		{
			h += 13;
		}
		h += 12 * breakdown(s, w).size();
		if (reminderNote != null)
		{
			h += 16;
		}
		return h;
	}

	static CasinoDraw.Text goalNoteText(RewardsState s)
	{
		boolean warn = s.atRisk || s.goalMet && !s.humanSeen;
		return CasinoDraw.Text.of(9, warn ? 700 : 600, warn ? AT_RISK : J_MUTED).left();
	}

	static List<String> goalNoteLines(RewardsState s, int w)
	{
		String note = s.goalMet && s.humanSeen ? "Goal wheel: +1 streak day" : goalNote(s);
		return CasinoDraw.wrap(note, w - 56 - 6, goalNoteText(s), 2);
	}

	List<String> breakdown(RewardsState s, int w)
	{
		List<String> out = new ArrayList<>();
		CasinoDraw.Text t = small();
		String from = sourceLine(s.bySource);
		if (from != null)
		{
			out.addAll(CasinoDraw.wrap(from, w - 16, t, 2));
		}
		String caps = capsLine(s.capsLeft);
		if (caps != null)
		{
			out.add(CasinoDraw.fit(caps, w - 16, t));
		}
		return out;
	}

	static String sourceLine(Map<String, Integer> bySource)
	{
		StringBuilder b = new StringBuilder();
		String[][] names = {{"loader", "Loader"}, {"client", "Client"}, {"emulator", "Emulator"}, {"dashboard", "Dashboard"}, {"automation", "Scripts"}, {"system", "Bonus"}};
		for (String[] n : names)
		{
			Integer v = bySource.get(n[0]);
			if (v != null && v > 0)
			{
				b.append(b.length() == 0 ? "Today: " : " · ").append(n[1]).append(' ').append(v);
			}
		}
		return b.length() == 0 ? null : b.toString();
	}

	static String capsLine(Map<String, Integer> capsLeft)
	{
		Integer bots = capsLeft.get("automation");
		if (bots == null)
		{
			return null;
		}
		return bots <= 0 ? "Script Sparks are maxed for today" : "Scripts can earn " + bots + " more Sparks today";
	}

	private void paintGoal(Graphics2D g, RewardsState s, int w)
	{
		if (s == null)
		{
			return;
		}
		int y = 0;
		if (reminderNote != null)
		{
			CasinoDraw.text(g, CasinoDraw.fit(reminderNote, w, small()), 0, 6, CasinoDraw.Text.of(9, 700, reminderNoteColour).left());
			y += 16;
		}
		int h = goalHeight(s, w) - y;
		CasinoDraw.panelBox(g, 0, y, w, h);
		double frac = s.goal <= 0 ? 0 : Math.min(1, s.todaySparks / (double) s.goal);
		double t = seconds();
		CasinoDraw.goalRing(g, 28, y + 29, 17, frac, t, 12, s.goalMet, s.goalMet ? "chase" : "chase");
		String number = String.valueOf(s.todaySparks);
		CasinoDraw.goldText(g, number, 28, y + 30, number.length() >= 3 ? 10 : 12, false, 0);
		double tx = 56;
		double tw = w - tx - 6;
		CasinoDraw.Text head = CasinoDraw.Text.of(11, 800, WHITE).left();
		CasinoDraw.text(g, CasinoDraw.fit(s.goalMet ? "Daily goal met" : "Daily goal", tw, head), tx, y + 16, head);
		CasinoDraw.text(g, s.todaySparks + " / " + s.goal + " Sparks", tx, y + 31, CasinoDraw.Text.of(9.5, 700, GOLD).left());
		CasinoDraw.Text nt = goalNoteText(s);
		int ly = y + 45;
		for (String line : goalNoteLines(s, w))
		{
			CasinoDraw.text(g, line, tx, ly, nt);
			ly += 12;
		}
		ly += 1;
		if (!s.boosts.isEmpty())
		{
			RewardsState.Boost boost = s.boosts.get(0);
			String left = boost.endsAt == null || s.serverNow == null ? "" : " · " + Math.max(1, Duration.between(s.serverNow, boost.endsAt).toMinutes()) + " min left";
			atlas.draw(g, "spark.s", 14, ly + 2, .55);
			CasinoDraw.text(g, "2x Sparks" + left, 24, ly + 2, CasinoDraw.Text.of(9, 800, SUCCESS).left());
			ly += 13;
		}
		for (String line : breakdown(s, w))
		{
			CasinoDraw.text(g, line, 8, ly + 1, small());
			ly += 12;
		}
	}

	private int questsHeight(RewardsState s, int w)
	{
		if (s == null)
		{
			return 0;
		}
		if (s.quests.isEmpty())
		{
			return 15 + 13 * 2 + 6;
		}
		int h = 15;
		for (RewardsState.Quest q : s.quests)
		{
			h += questRow(q, w) + 4;
		}
		return h + 4;
	}

	int questRow(RewardsState.Quest q, int w)
	{
		return QUEST_ROW + (titleLines(q, w).size() > 1 ? 11 : 0) + (q.pendingHuman && !q.done ? 11 : 0);
	}

	static String questStatus(RewardsState.Quest q)
	{
		if (q.done)
		{
			return q.chestTier != null && !q.chestOpened ? "Chest ready" : "Done";
		}
		return q.pendingHuman ? q.progress + " / " + q.target + " · check in or switch a script on yourself" : q.progress + " / " + q.target;
	}

	static CasinoDraw.Text questTitleText(boolean done)
	{
		return CasinoDraw.Text.of(9.6, 700, done ? WHITE : TEXT).left();
	}

	List<String> titleLines(RewardsState.Quest q, int w)
	{
		String full = q.title == null ? CelebrationText.pretty(q.key) : q.title;
		return CasinoDraw.wrap(full, questTextWidth(w), questTitleText(q.done), 2);
	}

	static double questTextWidth(int w)
	{
		return w - QUEST_ROW * .98 - 24 - 8;
	}

	static String questIcon(RewardsState.Quest q)
	{
		String key = q.key == null ? "unknown" : q.key;
		String icon = RewardsTokens.get().str("casino", "questRow", "icons", key);
		if (icon == null)
		{
			for (String prefix : new String[]{"sparks_", "emu_play", "script", "emu_kills", "dash_pages"})
			{
				if (key.startsWith(prefix))
				{
					icon = RewardsTokens.get().str("casino", "questRow", "icons", prefix.startsWith("sparks") ? "sparks_20" : prefix.startsWith("emu_play") ? "emu_play_10"
						: prefix.startsWith("script") ? "script_finish" : prefix.startsWith("emu_kills") ? "emu_kills_5" : "dash_pages_2");
				}
			}
		}
		return icon == null ? "bolt" : icon;
	}

	static String questDifficulty(RewardsState.Quest q)
	{
		if (q.difficulty != null)
		{
			String d = q.difficulty.toLowerCase(Locale.ROOT);
			if ("easy".equals(d) || "medium".equals(d) || "hard".equals(d))
			{
				return d;
			}
		}
		return q.slot == 1 ? "easy" : q.slot == 3 ? "hard" : "medium";
	}

	private void paintQuests(Graphics2D g, RewardsState s, int w)
	{
		if (s == null)
		{
			return;
		}
		CasinoDraw.text(g, "Daily quests", 0, 6, CasinoDraw.Text.of(10.5, 700, TEXT).left());
		int y = 15;
		if (s.quests.isEmpty())
		{
			lines(g, CasinoDraw.wrap("Daily quests arrive soon. Sparks you earn still count for your goal.", w, small(), 2), 0, y + 7, MUTED, small());
			return;
		}
		int done = 0;
		for (RewardsState.Quest q : s.quests)
		{
			done += q.done ? 1 : 0;
		}
		CasinoDraw.text(g, done + " / " + s.quests.size(), w, 6, CasinoDraw.Text.of(10.5, 800, GOLD).right());
		for (RewardsState.Quest q : s.quests)
		{
			int h = questRow(q, w);
			questRow(g, 0, y, w, h, q);
			y += h + 4;
		}
	}

	private void questRow(Graphics2D g, double x, double y, double w, double h, RewardsState.Quest q)
	{
		boolean done = q.done;
		g.setColor(CasinoDraw.CARD);
		g.fill(CasinoDraw.rr(x, y, w, h, 4));
		if (done)
		{
			g.setColor(new Color(139, 16, 16, 56));
			g.fill(CasinoDraw.rr(x, y, w, h, 4));
		}
		g.setStroke(new BasicStroke(1f));
		g.setColor(done ? CasinoDraw.alpha(GOLD, .65) : q.pendingHuman ? CasinoDraw.alpha(AT_RISK, .5) : CasinoDraw.CARD_EDGE);
		g.draw(CasinoDraw.rr(x + .5, y + .5, w - 1, h - 1, 4));
		double rh = QUEST_ROW;
		double r = rh * .29;
		double cx = x + rh * .5;
		double cy = y + Math.min(h / 2, rh / 2 + 4);
		atlas.draw(g, "chip." + questDifficulty(q), cx, cy, r / 15);
		String icon = done ? "icon.check.ink" : "icon." + questIcon(q) + ".ink";
		atlas.draw(g, atlas.has(icon) ? icon : "icon.bolt.ink", cx, cy, r / 15 * .95);
		double tx = x + rh * .98;
		List<String> titles = titleLines(q, (int) w);
		double ty = y + rh * .33;
		for (String line : titles)
		{
			CasinoDraw.text(g, line, tx, ty, questTitleText(done));
			ty += 11;
		}
		double rw = 24;
		double bw = w - (tx - x) - rw - 32;
		double by = ty - 11 + rh * .29;
		CasinoDraw.progressBar(g, tx, by, bw, 4, q.target <= 0 ? 0 : q.progress / (double) q.target, false);
		String value = Math.min(q.progress, Math.max(q.target, q.progress)) + "/" + q.target;
		CasinoDraw.Text vt = CasinoDraw.Text.of(7.9, 800, done ? GOLD : FADED).left();
		CasinoDraw.text(g, CasinoDraw.fit(value, 30, vt), tx + bw + 4, by + 2.5, vt);
		if (q.pendingHuman && !done)
		{
			CasinoDraw.Text pt = CasinoDraw.Text.of(8.5, 700, AT_RISK).left();
			CasinoDraw.text(g, CasinoDraw.fit(PENDING_HUMAN, w - (tx - x) - 6, pt), tx, by + 12, pt);
		}
		if (q.chestTier != null)
		{
			String tier = CasinoScene.validTier(q.chestTier);
			double pulse = done && !q.chestOpened && seconds() > 0 ? .2 + .3 * (.5 + .5 * Math.sin(seconds() * TAU_OVER_1600)) : done && !q.chestOpened ? .35 : 0;
			if (pulse > 0)
			{
				atlas.draw(g, "glow.gold", x + w - rw / 2 - 4, y + rh * .45, .5, pulse, 0, 1, 1, true);
			}
			atlas.draw(g, "chest." + tier + ".s", x + w - rw / 2 - 4, y + rh * .45, rh / 36 * .8, q.chestOpened ? .45 : 1);
		}
	}

	private static final double TAU_OVER_1600 = Math.PI * 2 / 1.6;

	private int repairHeight(RewardsState s, int w)
	{
		return s == null || s.repair == null ? 0 : 13 * repairLines(s, w).size() + 26;
	}

	private List<String> repairLines(RewardsState s, int w)
	{
		List<String> out = new ArrayList<>();
		CasinoDraw.Text t = CasinoDraw.Text.of(9, 600, TEXT).left();
		String until = s.repair.until == null ? "" : " before " + TIME.format(LocalDateTime.ofInstant(s.repair.until, ZoneId.systemDefault()));
		out.addAll(CasinoDraw.wrap("Your " + s.repair.lostStreak + "-day streak broke. Bring it back" + until + ".", w - 16, t, 2));
		String earn = earnBack(s.repair);
		if (!earn.isEmpty())
		{
			out.addAll(CasinoDraw.wrap(earn, w - 16, t, 3));
		}
		return out;
	}

	static String earnBack(RewardsState.Repair repair)
	{
		if (!repair.earnBackAvailable)
		{
			return "";
		}
		return "Or earn it back free: meet your goal and finish all 3 quests in one day (goal " + (repair.earnBackGoalMet ? "met" : "to do") + ", quests "
			+ Math.min(3, repair.earnBackQuestsDone) + "/3).";
	}

	private void paintRepair(Graphics2D g, RewardsState s, int w)
	{
		if (s == null || s.repair == null)
		{
			return;
		}
		int h = repairHeight(s, w) - 4;
		CasinoDraw.panelBox(g, 0, 0, w, h);
		g.setColor(CasinoDraw.alpha(CasinoDraw.RED, .6));
		g.draw(CasinoDraw.rr(.5, .5, w - 1, h - 1, 4));
		atlas.draw(g, "flame.out.s", 12, 11, 1);
		CasinoDraw.text(g, "STREAK ENDED", 24, 11, CasinoDraw.Text.serif(10, RED_TEXT).left().ls(1));
		double y = 26;
		for (String line : repairLines(s, w))
		{
			CasinoDraw.text(g, line, 8, y, CasinoDraw.Text.of(9, 600, TEXT).left());
			y += 13;
		}
	}

	private int leagueHeight(RewardsState s, int w)
	{
		if (s == null)
		{
			return 0;
		}
		List<RewardsState.Member> rows = boardRows(s);
		return 40 + 12 * leagueLines(s, w).size() + (rows.isEmpty() ? 0 : 18 * rows.size() + 6);
	}

	List<String> leagueLines(RewardsState s, int w)
	{
		List<String> out = new ArrayList<>();
		RewardsState.League l = s.league;
		if (l == null)
		{
			return out;
		}
		CasinoDraw.Text t = small();
		if (!l.ranked)
		{
			out.addAll(CasinoDraw.wrap("Earn Sparks yourself this week to be ranked.", w - 16, t, 2));
			return out;
		}
		if ("combined".equals(l.board) && l.promotionLine != null)
		{
			out.add("Promotion line: " + l.promotionLine + " · you " + l.sparks);
		}
		if (l.season != null)
		{
			out.add("Season " + l.season.number + " · week " + l.season.week + " of " + l.season.weeks);
		}
		String ends = endsIn(l.endsAt, s.serverNow);
		if (!ends.isEmpty())
		{
			out.add(ends);
		}
		return out;
	}

	List<RewardsState.Member> boardRows(RewardsState s)
	{
		List<RewardsState.Member> rows = new ArrayList<>();
		if (s.league == null || !s.league.ranked)
		{
			return rows;
		}
		RewardsState.Member me = null;
		for (RewardsState.Member m : s.board)
		{
			if (rows.size() < 3)
			{
				rows.add(m);
			}
			else if (m.me)
			{
				me = m;
			}
		}
		if (me != null)
		{
			rows.add(me);
		}
		return rows;
	}

	static String leagueSprite(String tier)
	{
		for (String known : CasinoScene.LEAGUES)
		{
			if (known.equals(tier))
			{
				return "badge." + known + ".s";
			}
		}
		return "badge.bronze.s";
	}

	private void paintLeague(Graphics2D g, RewardsState s, int w)
	{
		if (s == null)
		{
			return;
		}
		int h = leagueHeight(s, w);
		CasinoDraw.panelBox(g, 0, 0, w, h);
		RewardsState.League l = s.league;
		if (l == null)
		{
			atlas.draw(g, "badge.bronze.s", 18, 19, .95, .45);
			CasinoDraw.text(g, "League", 36, 14, CasinoDraw.Text.of(10.5, 800, WHITE).left());
			CasinoDraw.Text t = CasinoDraw.Text.of(8.5, 600, J_MUTED).left();
			CasinoDraw.text(g, CasinoDraw.fit("Leagues start with your first Sparks this week", w - 42, t), 36, 28, t);
			return;
		}
		atlas.draw(g, leagueSprite(l.tier), 18, 19, .95, l.ranked ? 1 : .55);
		String sparks = String.valueOf(l.sparks);
		CasinoDraw.Text st = CasinoDraw.Text.of(10.5, 800, SPARK_GOLD).right();
		double sw = CasinoDraw.measure(sparks, st);
		String head = CelebrationText.pretty(l.tier) + " League" + (l.ranked ? " · #" + l.rank : "");
		CasinoDraw.Text ht = CasinoDraw.Text.of(10.5, 800, WHITE).left();
		CasinoDraw.text(g, CasinoDraw.fit(head, w - 36 - sw - 22, ht), 36, 14, ht);
		if (l.ranked)
		{
			boolean up = "promote".equals(l.zone);
			boolean down = "demote".equals(l.zone);
			if (up || down)
			{
				atlas.draw(g, up ? "arrow.up" : "arrow.down", 41, 28, .5);
			}
			CasinoDraw.text(g, zone(l.zone), up || down ? 49 : 36, 28.5, CasinoDraw.Text.of(9, 800, up ? GOLD : down ? RED_TEXT : FADED).left());
		}
		atlas.draw(g, "spark.s", w - 8 - sw - 8, 20, .7);
		CasinoDraw.text(g, sparks, w - 8, 20.5, st);
		double y = 40;
		for (String line : leagueLines(s, w))
		{
			CasinoDraw.text(g, CasinoDraw.fit(line, w - 16, small()), 8, y + 1, small());
			y += 12;
		}
		List<RewardsState.Member> rows = boardRows(s);
		if (!rows.isEmpty())
		{
			y += 4;
			for (RewardsState.Member m : rows)
			{
				CasinoDraw.rankRow(g, 6, y + 7, w - 12, m.rank, m.me ? "You" : m.name, m.sparks, m.me, 9);
				y += 18;
			}
		}
	}

	private int prismsHeight(RewardsState s, int w)
	{
		return s == null ? 0 : 44;
	}

	private void paintPrisms(Graphics2D g, RewardsState s, int w)
	{
		if (s == null)
		{
			return;
		}
		CasinoDraw.panelBox(g, 0, 0, w, 44);
		atlas.draw(g, "glow.cyan", 20, 22, .7, .3, 0, 1, 1, true);
		atlas.draw(g, "prism", 20, 22, .68);
		CasinoDraw.text(g, "Prisms", 38, 15, CasinoDraw.Text.of(9.5, 700, FADED).left());
		CasinoDraw.text(g, "free currency", 38, 29, CasinoDraw.Text.of(8.5, 600, J_MUTED).left());
		int digits = Math.max(3, String.valueOf(Math.max(0, s.prisms)).length());
		double cw = digits > 5 ? 12 : 15;
		double ow = CasinoDraw.odoWidth(digits, cw);
		CasinoDraw.odo(g, w - 8 - ow / 2, 22, s.prisms, cw, digits);
	}

	private int nextHeight(RewardsState s, int w)
	{
		return s == null || s.nextUp == null ? 0 : 13 * CasinoDraw.wrap("Next up: " + s.nextUp.label, w, small(), 2).size() + 6;
	}

	private void paintNext(Graphics2D g, RewardsState s, int w)
	{
		if (s == null || s.nextUp == null)
		{
			return;
		}
		List<String> wrapped = CasinoDraw.wrap("Next up: " + s.nextUp.label, w, CasinoDraw.Text.of(9, 600, FADED).left(), 2);
		double y = 6;
		for (int i = 0; i < wrapped.size(); i++)
		{
			String line = wrapped.get(i);
			if (i == 0 && line.startsWith("Next up:"))
			{
				double lw = CasinoDraw.text(g, "Next up:", 0, y, CasinoDraw.Text.of(9, 800, GOLD).left());
				CasinoDraw.text(g, line.substring("Next up:".length()), lw, y, CasinoDraw.Text.of(9, 600, FADED).left());
			}
			else
			{
				CasinoDraw.text(g, line, 0, y, CasinoDraw.Text.of(9, 600, FADED).left());
			}
			y += 13;
		}
	}

	private int communityHeight(RewardsState s, int w)
	{
		return s == null || s.community == null ? 0 : 50 + (communityNote(s) == null ? 0 : 12) + 4;
	}

	String communityNote(RewardsState s)
	{
		RewardsState.Fuel f = s.community.fuel;
		if (f == null)
		{
			return null;
		}
		if (f.used)
		{
			return "You fuelled the bar this week (+" + f.sparks + ")";
		}
		return s.prisms < f.price ? "Fuel costs " + f.price + " Prisms" : null;
	}

	private void paintCommunity(Graphics2D g, RewardsState s, int w)
	{
		if (s == null || s.community == null)
		{
			return;
		}
		RewardsState.Community c = s.community;
		int h = communityHeight(s, w) - 4;
		CasinoDraw.panelBox(g, 0, 0, w, h);
		CasinoDraw.text(g, "Community quest", 8, 11, CasinoDraw.Text.of(10, 800, WHITE).left());
		CasinoDraw.text(g, c.sparks + " / " + c.target, w - 8, 11, CasinoDraw.Text.of(9, 800, SPARK_GOLD).right());
		CasinoDraw.progressBar(g, 8, 20, w - 16, 5, c.target <= 0 ? 0 : c.sparks / (double) c.target, true);
		String who = c.participants == 1 ? "1 player" : c.participants + " players";
		String line = c.reached ? "Reached! " + CelebrationText.pretty(c.chestTier) + " chest for everyone in it" : who + " · " + CelebrationText.pretty(c.chestTier) + " chest if reached";
		CasinoDraw.Text lt = CasinoDraw.Text.of(9, c.reached ? 800 : 600, c.reached ? SUCCESS : J_MUTED).left();
		CasinoDraw.text(g, CasinoDraw.fit(line, w - 16, lt), 8, 36, lt);
		String note = communityNote(s);
		if (note != null)
		{
			CasinoDraw.text(g, CasinoDraw.fit(note, w - 16, small()), 8, 48, small());
		}
	}

	private int monthlyHeight(RewardsState s, int w)
	{
		return s == null || s.monthly == null ? 0 : 26;
	}

	private void paintMonthly(Graphics2D g, RewardsState s, int w)
	{
		if (s == null || s.monthly == null)
		{
			return;
		}
		RewardsState.Monthly m = s.monthly;
		String key = m.key != null && atlas.has("month." + m.key) ? m.key : CelebrationText.BADGES[Math.max(0, Math.min(11, CelebrationText.monthIndex(m.month)))];
		atlas.draw(g, "month." + key, 11, 12, .2, m.done ? 1 : .6);
		String done = m.done ? "Done" : null;
		CasinoDraw.Text dt = CasinoDraw.Text.of(9, 800, SUCCESS).right();
		double dw = done == null ? 0 : CasinoDraw.measure(done, dt) + 6;
		String line = CelebrationText.pretty(m.key) + " challenge: " + m.progress + " / " + m.target;
		CasinoDraw.Text lt = CasinoDraw.Text.of(9, 700, TEXT).left();
		CasinoDraw.text(g, CasinoDraw.fit(line, w - 26 - dw, lt), 26, 12, lt);
		if (done != null)
		{
			CasinoDraw.text(g, done, w, 12, dt);
		}
	}

	private int statusHeight(RewardsState s, int w)
	{
		int n = CasinoDraw.wrap((chestNote + " " + statusText).trim(), w, small(), 3).size();
		return (chestNote.isEmpty() && statusText.isEmpty() ? 0 : 13 * n + 2) + (dashboardNote.isEmpty() ? 0 : 13 * CasinoDraw.wrap(dashboardNote, w, small(), 2).size());
	}

	private void paintStatus(Graphics2D g, RewardsState s, int w)
	{
		double y = 6;
		if (!chestNote.isEmpty() || !statusText.isEmpty())
		{
			List<String> wrapped = CasinoDraw.wrap((chestNote + " " + statusText).trim(), w, small(), 3);
			lines(g, wrapped, 0, y, J_MUTED, small());
			y += 13 * wrapped.size() + 2;
		}
		if (!dashboardNote.isEmpty())
		{
			lines(g, CasinoDraw.wrap(dashboardNote, w, small(), 2), 0, y, AT_RISK, small());
		}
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
		chestNote = "Opening...";
		status.refresh();
		actions.openChest(chest.id);
	}

	void chestOpened(String result)
	{
		busy = false;
		openChest.setEnabled(true);
		chestNote = result == null ? "" : result;
		status.refresh();
	}

	private void fuelNow()
	{
		RewardsState s = state;
		RewardsState.Fuel f = s == null || s.community == null ? null : s.community.fuel;
		if (fueling || f == null)
		{
			return;
		}
		if (!fuelArmed)
		{
			fuelArmed = true;
			fuel.setText("Click again to spend " + f.price + " Prisms");
			fuelDisarm.restart();
			return;
		}
		fuelArmed = false;
		fuelDisarm.stop();
		fueling = true;
		fuel.setEnabled(false);
		actions.fuel();
	}

	void clickFuel()
	{
		fuelNow();
	}

	boolean fuelShown()
	{
		return fuel.isVisible();
	}

	void fuelled(String result, boolean done)
	{
		fueling = false;
		if (done)
		{
			RewardsState s = state;
			fuelDoneWeek = s == null || s.community == null || s.community.week == null ? "" : s.community.week;
		}
		note(result);
		show(state);
	}

	private void remind(boolean on)
	{
		if (reminderAnswered)
		{
			return;
		}
		reminderAnswered = true;
		reminderRow.setVisible(false);
		reminderNote = on ? "Turning the reminder on..." : "Hiding the offer...";
		reminderNoteColour = MUTED;
		reminderOnWanted = on;
		if (on)
		{
			actions.remindMe();
		}
		else
		{
			actions.dismissReminder();
		}
		goal.refresh();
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
				reminderNote = "Reminder on";
				reminderNoteColour = SUCCESS;
				reminderDone.restart();
			}
			else
			{
				reminderNote = null;
			}
		}
		else
		{
			reminderAnswered = false;
			reminderRow.setVisible(true);
			reminderNote = reminderOnWanted ? "Couldn't turn the reminder on, try again" : "Couldn't reach Microbot, try again";
			reminderNoteColour = AT_RISK;
		}
		goal.refresh();
		revalidate();
	}

	boolean reminderOffered()
	{
		return reminderRow.isVisible();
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

	void note(String note)
	{
		statusText = note == null ? "" : note;
		status.refresh();
	}

	String noteText()
	{
		return (chestNote + " " + statusText).trim();
	}

	void show(RewardsState next)
	{
		state = next;
		RewardsState s = next;
		checkin.setVisible(s != null && !actions.checkedInToday() && !checkinDone(s));
		if (s == null && reminderAnswered)
		{
			reminderAnswered = false;
			reminderNote = null;
		}
		if (!reminderAnswered)
		{
			reminderRow.setVisible(s != null && s.reminderOffer && wide());
		}
		RewardsState.Chest chest = s == null ? null : s.firstChest();
		openChest.setVisible(chest != null);
		if (chest != null)
		{
			openChest.setText("Open chest");
			openChest.setToolTipText(CelebrationText.pretty(chest.tier) + " chest" + (s.chests.size() > 1 ? ", " + s.chests.size() + " waiting" : "")
				+ ". While a script runs you get a short note instead of the reveal");
			openChest.icon("chest." + CasinoScene.validTier(chest.tier) + ".s");
			openChest.count(String.valueOf(s.chests.size()));
		}
		repair.setVisible(s != null && s.repair != null);
		if (s != null && s.repair != null)
		{
			repair.setText("Repair · " + s.repair.costPrisms + " Prisms");
			repair.icon("prism.s");
			repair.setEnabled(s.prisms >= s.repair.costPrisms);
			repair.setToolTipText(s.prisms >= s.repair.costPrisms ? null : "You have " + s.prisms + " Prisms" + (s.repair.earnBackAvailable ? ". Meeting your goal and all 3 quests in one day also brings it back" : ""));
		}
		RewardsState.Fuel f = s == null || s.community == null ? null : s.community.fuel;
		boolean fuelled = f != null && (f.used || fuelDoneWeek != null && fuelDoneWeek.equals(s.community.week == null ? "" : s.community.week));
		fuel.setVisible(f != null && !fuelled);
		if (f != null && !fuelled)
		{
			fuel.setText(fuelArmed ? "Click again to spend " + f.price + " Prisms" : "Add " + f.sparks + " to the community bar");
			fuel.setEnabled(!fueling && s.prisms >= f.price);
			fuel.setToolTipText("Adds " + f.sparks + " Sparks to this week's community bar, once a week. Your own league and goal Sparks don't change");
		}
		dashboardNote = dashboardNote(s, (RewardsConfig.Celebrations) celebrationsBox.getSelectedItem());
		for (Section section : new Section[]{header, identity, streakCard, goal, quests, repairCard, league, prismsCard, nextUp, community, monthly, status})
		{
			section.refresh();
		}
		revalidate();
		repaint();
		wake();
	}

	static String dashboardNote(RewardsState s, RewardsConfig.Celebrations local)
	{
		if (s == null || local == null || CelebrationQueue.strictest(s.celebrations, local.wire).equals(local.wire))
		{
			return "";
		}
		return "Your dashboard setting (" + CelebrationText.pretty(s.celebrations) + ") wins while it is calmer";
	}

	RewardsState state()
	{
		return state;
	}

	static String zone(String zone)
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

	static String endsIn(Instant endsAt, Instant now)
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
		return days > 0 ? "Week ends in " + days + "d" : "Week ends in " + Math.max(1, left.toHours()) + "h";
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
	}

	private void tick()
	{
		if (!isShowing() || System.nanoTime() - awakeUntil >= 0)
		{
			timer.stop();
			return;
		}
		streakCard.repaint();
		goal.repaint();
		quests.repaint();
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

	static String pose(RewardsState s)
	{
		if (s.repair != null || s.streak == 0 && s.longest > 0)
		{
			return "sad";
		}
		if (s.atRisk)
		{
			return "worried";
		}
		if ("frozen".equals(s.streakToday))
		{
			return "sleepy";
		}
		if (s.goalMet && s.humanSeen)
		{
			return "cheer";
		}
		return "idle";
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
}
