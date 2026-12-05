package net.runelite.client.plugins.microbot.rewards;

import com.google.gson.JsonElement;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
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
	static final int TICK_MS = 600;
	static final long AWAKE_NANOS = 8_000_000_000L;
	static final int REMINDER_DONE_MS = 1200;
	static final int FUEL_CONFIRM_MS = 4000;
	static final Color MUTED = OsrsUi.GREY;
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
	private final OsrsUi ui;
	private final OsrsText text;
	private final PixelArt art = PixelArt.get();
	private final Section header = new Section(this::headerHeight, this::paintHeader);
	private final Section goal = new Section(this::goalHeight, this::paintGoal);
	private final Section quests = new Section(this::questsHeight, this::paintQuests);
	private final Section repairCard = new Section(this::repairHeight, this::paintRepair);
	private final Section nextUp = new Section(this::nextHeight, this::paintNext);
	private final Section league = new Section(this::leagueHeight, this::paintLeague);
	private final Section community = new Section(this::communityHeight, this::paintCommunity);
	private final Section monthly = new Section(this::monthlyHeight, this::paintMonthly);
	private final Section status = new Section(this::statusHeight, this::paintStatus);
	private final StoneButton checkin;
	private final StoneButton openChest;
	private final StoneButton repair;
	private final StoneButton fuel;
	private final StoneButton remindMe;
	private final StoneButton notNow;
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
	private long startNanos = System.nanoTime();
	private long awakeUntil;
	private boolean busy;
	private boolean fueling;
	private boolean fuelArmed;
	private String fuelDoneWeek;
	private final Timer fuelDisarm;

	RewardsPanel(Actions actions, GameAssets assets)
	{
		super(false);
		this.actions = actions;
		this.ui = new OsrsUi(assets);
		this.text = ui.text;
		checkin = new StoneButton(ui, "Check in for today", false);
		openChest = new StoneButton(ui, "Open chest", true);
		repair = new StoneButton(ui, "Repair", true);
		fuel = new StoneButton(ui, "Fuel", false);
		remindMe = new StoneButton(ui, "Remind me at 20:00", true);
		notNow = new StoneButton(ui, "Not now", false);
		setLayout(new BorderLayout());
		setOpaque(true);
		setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
		JPanel body = column();
		body.add(header);
		remindMe.setToolTipText("Remind me at 20:00 your local time if my streak is at risk");
		remindMe.addActionListener(e -> remind(true));
		notNow.setToolTipText("Hide this offer. You can turn the reminder on later on the Rewards hub");
		notNow.addActionListener(e -> remind(false));
		reminderRow.add(gap(4));
		reminderRow.add(remindMe);
		reminderRow.add(gap(2));
		reminderRow.add(notNow);
		reminderRow.setVisible(false);
		body.add(reminderRow);
		reminderDone = new Timer(REMINDER_DONE_MS, e ->
		{
			reminderNote = null;
			reminderRow.setVisible(false);
			header.refresh();
		});
		reminderDone.setRepeats(false);
		body.add(gap(4));
		body.add(goal);
		body.add(gap(4));
		checkin.setToolTipText("Counts as today's check-in on Microbot Rewards (+5 Sparks). Any click in this panel does the same");
		checkin.addActionListener(e -> checkedIn());
		body.add(checkin);
		body.add(gap(6));
		body.add(quests);
		body.add(gap(4));
		openChest.setToolTipText("While a script runs you get a short note instead of the opening animation");
		openChest.addActionListener(e -> openChest());
		body.add(openChest);
		body.add(gap(4));
		body.add(repairCard);
		repair.addActionListener(e -> repairNow());
		body.add(repair);
		body.add(gap(4));
		body.add(nextUp);
		body.add(gap(4));
		body.add(league);
		body.add(gap(4));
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
		body.add(gap(6));
		StoneButton hub = new StoneButton(ui, "Open Rewards hub", false);
		hub.setToolTipText("Your full streak calendar, league table, achievements and shop on the Microbot dashboard");
		hub.addActionListener(e -> actions.openHub());
		body.add(hub);
		body.add(gap(6));
		StoneButton settingsToggle = new StoneButton(ui, "Settings", false);
		settingsToggle.addActionListener(e ->
		{
			settingsBody.setVisible(!settingsBody.isVisible());
			revalidate();
		});
		body.add(settingsToggle);
		settingsBody.add(gap(4));
		settingsBody.add(new Section((s, w) -> 14, (g, s, w) -> text.draw(g, "Celebrations over the game", 0, 11, OsrsText.Face.P11, OsrsUi.ORANGE, OsrsUi.SHADOW, OsrsText.Align.LEFT)));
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
		soundBox.setToolTipText("Plays the game's own sound effects at your sound effect volume");
		style(soundBox);
		soundBox.addActionListener(e -> actions.sound(soundBox.isSelected()));
		settingsBody.add(soundBox);
		chipBox.setSelected(actions.chip());
		style(chipBox);
		chipBox.addActionListener(e -> actions.chip(chipBox.isSelected()));
		settingsBody.add(chipBox);
		settingsBody.add(new Section((s, w) -> 12 * text.wrap(SETTINGS_NOTE, OsrsText.Face.P11, w, 4).size() + 4,
			(g, s, w) -> lines(g, text.wrap(SETTINGS_NOTE, OsrsText.Face.P11, w, 4), 0, 11, MUTED)));
		StoneButton off = new StoneButton(ui, "Turn Microbot Rewards off", false);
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
		show(null);
	}

	static final String SETTINGS_NOTE = "Celebrations play only in the focused client: small notes while a script runs, still cards when the game runs slowly. A click on the game skips one after a moment.";

	private void style(JCheckBox box)
	{
		box.setAlignmentX(LEFT_ALIGNMENT);
		box.setOpaque(false);
		box.setForeground(OsrsUi.WHITE);
		box.setFont(OsrsText.ttf(OsrsText.Face.P11));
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
		ui.stone(g, 0, 0, getWidth(), getHeight());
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
		}

		void refresh()
		{
			revalidate();
			repaint();
		}

		@Override
		public Dimension getPreferredSize()
		{
			return new Dimension(RewardsPanel.WIDTH, sizer.height(state, RewardsPanel.WIDTH));
		}

		@Override
		public Dimension getMaximumSize()
		{
			return new Dimension(Integer.MAX_VALUE, sizer.height(state, RewardsPanel.WIDTH));
		}

		@Override
		protected void paintComponent(Graphics graphics)
		{
			if (getHeight() <= 0)
			{
				return;
			}
			Graphics2D g = (Graphics2D) graphics.create();
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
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

	private void lines(Graphics2D g, List<String> lines, int x, int baseline, Color colour)
	{
		int y = baseline;
		for (String line : lines)
		{
			text.draw(g, line, x, y, OsrsText.Face.P11, colour, OsrsUi.SHADOW, OsrsText.Align.LEFT);
			y += 12;
		}
	}

	private int headerHeight(RewardsState s, int w)
	{
		return 98;
	}

	private void paintHeader(Graphics2D g, RewardsState s, int w)
	{
		text.draw(g, "Rewards", w / 2, 13, OsrsText.Face.B12, OsrsUi.ORANGE, OsrsUi.SHADOW, OsrsText.Align.CENTER);
		if (s == null)
		{
			text.draw(g, "Loading your rewards...", 0, 40, OsrsText.Face.P11, MUTED, OsrsUi.SHADOW, OsrsText.Align.LEFT);
			return;
		}
		boolean bob = !actions.lowCpu() && ((System.nanoTime() - startNanos) / 1_000_000L / TICK_MS) % 2 == 1;
		BufferedImage frame = art.profileFrame(s.frame, pose(s), s.bitColorKey, s.bitColor, ui.assets.sprite(OsrsUi.STONE_BG));
		g.drawImage(frame, 0, 18 + (bob && pose(s) == PixelArt.Pose.IDLE ? -1 : 0), null);
		int tx = frame.getWidth() + 6;
		int tw = w - tx;
		int ny = 32;
		if (s.handle != null)
		{
			text.draw(g, text.fit(s.handle, OsrsText.Face.B12, tw), tx, ny, OsrsText.Face.B12, OsrsUi.WHITE, OsrsUi.SHADOW, OsrsText.Align.LEFT);
			ny += 14;
		}
		String title = CelebrationText.titleName(s.title);
		if (title != null)
		{
			text.draw(g, text.fit(title, OsrsText.Face.B12, tw), tx, ny, OsrsText.Face.B12, titleColour(s.title), OsrsUi.SHADOW, OsrsText.Align.LEFT);
		}
		BufferedImage prism = RewardsChipOverlay.prismIcon(art);
		g.drawImage(prism, tx, 52, null);
		text.draw(g, String.valueOf(s.prisms) + " Prisms", tx + 18, 63, OsrsText.Face.P11, OsrsUi.YELLOW, OsrsUi.SHADOW, OsrsText.Align.LEFT);
		int fy = 70;
		g.drawImage(art.flame(s.flameTier, 20, System.nanoTime() / 1e6), 0, fy, null);
		text.draw(g, s.streak + " day streak", 22, fy + 12, OsrsText.Face.B12, OsrsUi.YELLOW, OsrsUi.SHADOW, OsrsText.Align.LEFT);
		String sub = "Longest " + s.longest + " · " + todayLine(s);
		text.draw(g, text.fit(sub, OsrsText.Face.P11, w - 22), 22, fy + 25, OsrsText.Face.P11, s.atRisk ? OsrsUi.WARN : MUTED, OsrsUi.SHADOW, OsrsText.Align.LEFT);
		BufferedImage cube = art.freeze();
		int slots = Math.max(1, s.maxFreezes);
		for (int i = 0; i < slots; i++)
		{
			int x = w - 14 * (slots - i);
			if (i < s.freezes)
			{
				g.drawImage(cube, x, fy + 2, null);
			}
			else
			{
				g.setColor(OsrsUi.OUTLINE);
				g.drawRect(x, fy + 2, 11, 11);
			}
		}
	}

	Color titleColour(String key)
	{
		String badge = CelebrationText.monthBadge(key);
		Color month = badge == null ? null : art.monthLight(badge);
		if (month != null)
		{
			return month;
		}
		return CelebrationText.shopTitle(key) ? OsrsUi.ORANGE : OsrsUi.YELLOW;
	}

	private int goalHeight(RewardsState s, int w)
	{
		if (s == null)
		{
			return 0;
		}
		int h = 36;
		if (!s.boosts.isEmpty())
		{
			h += 12;
		}
		h += 12 * breakdown(s, w).size();
		if (reminderNote != null)
		{
			h += 12;
		}
		return h;
	}

	List<String> breakdown(RewardsState s, int w)
	{
		List<String> out = new ArrayList<>();
		String from = sourceLine(s.bySource);
		if (from != null)
		{
			out.addAll(text.wrap(from, OsrsText.Face.P11, w, 2));
		}
		String caps = capsLine(s.capsLeft);
		if (caps != null)
		{
			out.add(text.fit(caps, OsrsText.Face.P11, w));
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
			text.draw(g, text.fit(reminderNote, OsrsText.Face.P11, w), 0, y + 10, OsrsText.Face.P11, reminderNoteColour, OsrsUi.SHADOW, OsrsText.Align.LEFT);
			y += 12;
		}
		text.draw(g, "Daily goal", 0, y + 10, OsrsText.Face.P11, OsrsUi.ORANGE, OsrsUi.SHADOW, OsrsText.Align.LEFT);
		text.draw(g, s.todaySparks + " / " + s.goal + " Sparks", w, y + 10, OsrsText.Face.P11, OsrsUi.WHITE, OsrsUi.SHADOW, OsrsText.Align.RIGHT);
		OsrsUi.bar(g, 0, y + 13, w, 8, s.goal <= 0 ? 0 : s.todaySparks / (double) s.goal);
		boolean warn = s.atRisk || s.goalMet && !s.humanSeen;
		text.draw(g, text.fit(goalNote(s), OsrsText.Face.P11, w), 0, y + 32, OsrsText.Face.P11, warn ? OsrsUi.WARN : s.goalMet ? OsrsUi.GREEN : MUTED, OsrsUi.SHADOW,
			OsrsText.Align.LEFT);
		y += 36;
		if (!s.boosts.isEmpty())
		{
			RewardsState.Boost boost = s.boosts.get(0);
			String left = boost.endsAt == null || s.serverNow == null ? "" : " · " + Math.max(1, Duration.between(s.serverNow, boost.endsAt).toMinutes()) + " min left";
			text.draw(g, "2x Sparks" + left, 0, y + 8, OsrsText.Face.P11, OsrsUi.GREEN, OsrsUi.SHADOW, OsrsText.Align.LEFT);
			y += 12;
		}
		lines(g, breakdown(s, w), 0, y + 8, MUTED);
	}

	private static final int QUEST_PAD = 10;

	private int questsHeight(RewardsState s, int w)
	{
		if (s == null)
		{
			return 0;
		}
		if (s.quests.isEmpty())
		{
			return 16 + 12 * 2;
		}
		int h = 16;
		for (RewardsState.Quest q : s.quests)
		{
			h += questRow(q, w);
		}
		return h;
	}

	private int questRow(RewardsState.Quest q, int w)
	{
		return QUEST_PAD + 12 * (titleLines(q, w).size() + statusLines(q, w).size());
	}

	private List<String> statusLines(RewardsState.Quest q, int w)
	{
		return text.wrap(questStatus(q), OsrsText.Face.P11, w - 42, 2);
	}

	static String questStatus(RewardsState.Quest q)
	{
		if (q.done)
		{
			return q.chestTier != null && !q.chestOpened ? "Chest ready" : "Done";
		}
		return q.pendingHuman ? q.progress + " / " + q.target + " · check in or switch a script on yourself" : q.progress + " / " + q.target;
	}

	private List<String> titleLines(RewardsState.Quest q, int w)
	{
		String full = q.title == null ? CelebrationText.pretty(q.key) : q.title;
		return text.wrap(full, OsrsText.Face.P11, w - 42, 2);
	}

	private void paintQuests(Graphics2D g, RewardsState s, int w)
	{
		if (s == null)
		{
			return;
		}
		text.draw(g, "Daily quests", 0, 11, OsrsText.Face.B12, OsrsUi.ORANGE, OsrsUi.SHADOW, OsrsText.Align.LEFT);
		int y = 16;
		if (s.quests.isEmpty())
		{
			lines(g, text.wrap("Daily quests arrive soon. Sparks you earn still count for your goal.", OsrsText.Face.P11, w, 2), 0, y + 10, MUTED);
			return;
		}
		for (RewardsState.Quest q : s.quests)
		{
			Color colour = q.done ? OsrsUi.GREEN : q.progress > 0 || q.pendingHuman ? OsrsUi.YELLOW : OsrsUi.RED;
			List<String> titles = titleLines(q, w);
			int ty = y + 10;
			for (String line : titles)
			{
				text.draw(g, line, 0, ty, OsrsText.Face.P11, colour, OsrsUi.SHADOW, OsrsText.Align.LEFT);
				ty += 12;
			}
			for (String line : statusLines(q, w))
			{
				text.draw(g, line, 0, ty, OsrsText.Face.P11, q.pendingHuman ? OsrsUi.YELLOW : q.done ? OsrsUi.GREEN : MUTED, OsrsUi.SHADOW, OsrsText.Align.LEFT);
				ty += 12;
			}
			if (q.chestTier != null)
			{
				BufferedImage casket = casket(q.chestTier);
				g.drawImage(casket, w - casket.getWidth(), y, null);
			}
			y += questRow(q, w);
		}
	}

	private BufferedImage casket(String tier)
	{
		BufferedImage shipped = GameAssets.Shipped.get("casket-" + tier + "-1");
		return shipped != null ? shipped : art.casket(tier, 1);
	}

	private int repairHeight(RewardsState s, int w)
	{
		return s == null || s.repair == null ? 0 : 12 * repairLines(s, w).size() + 4;
	}

	private List<String> repairLines(RewardsState s, int w)
	{
		List<String> out = new ArrayList<>();
		String until = s.repair.until == null ? "" : " before " + TIME.format(LocalDateTime.ofInstant(s.repair.until, ZoneId.systemDefault()));
		out.addAll(text.wrap("Your " + s.repair.lostStreak + "-day streak broke. Bring it back" + until + ".", OsrsText.Face.P11, w, 2));
		String earn = earnBack(s.repair);
		if (!earn.isEmpty())
		{
			out.addAll(text.wrap(earn, OsrsText.Face.P11, w, 3));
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
		lines(g, repairLines(s, w), 0, 10, OsrsUi.WARN);
	}

	private int nextHeight(RewardsState s, int w)
	{
		return s == null || s.nextUp == null ? 0 : 12 * text.wrap("Next up: " + s.nextUp.label, OsrsText.Face.P11, w, 2).size() + 2;
	}

	private void paintNext(Graphics2D g, RewardsState s, int w)
	{
		if (s == null || s.nextUp == null)
		{
			return;
		}
		List<String> wrapped = text.wrap("Next up: " + s.nextUp.label, OsrsText.Face.P11, w, 2);
		List<String> coloured = new ArrayList<>();
		for (int i = 0; i < wrapped.size(); i++)
		{
			String line = wrapped.get(i);
			coloured.add(i == 0 && line.startsWith("Next up:") ? "<col=ff981f>Next up:</col>" + line.substring("Next up:".length()) : line);
		}
		lines(g, coloured, 0, 10, OsrsUi.WHITE);
	}

	private int leagueHeight(RewardsState s, int w)
	{
		if (s == null)
		{
			return 0;
		}
		return 36 + 12 * leagueLines(s, w).size() + 12 * boardRows(s).size();
	}

	List<String> leagueLines(RewardsState s, int w)
	{
		List<String> out = new ArrayList<>();
		RewardsState.League l = s.league;
		if (l == null)
		{
			return out;
		}
		if (!l.ranked)
		{
			out.addAll(text.wrap("Earn Sparks yourself this week to be ranked.", OsrsText.Face.P11, w, 2));
			return out;
		}
		if ("combined".equals(l.board) && l.promotionLine != null)
		{
			out.add("<col=ffff00>Promotion line: " + l.promotionLine + "</col> · you " + l.sparks);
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

	private void paintLeague(Graphics2D g, RewardsState s, int w)
	{
		if (s == null)
		{
			return;
		}
		RewardsState.League l = s.league;
		if (l == null)
		{
			text.draw(g, "League", 0, 11, OsrsText.Face.B12, OsrsUi.ORANGE, OsrsUi.SHADOW, OsrsText.Align.LEFT);
			text.draw(g, "Leagues start with your first Sparks this week", 0, 26, OsrsText.Face.P11, MUTED, OsrsUi.SHADOW, OsrsText.Align.LEFT);
			return;
		}
		BufferedImage kite = kite(l.tier);
		g.drawImage(kite, -2, 0, null);
		String head = CelebrationText.pretty(l.tier) + " League" + (l.ranked ? " · #" + l.rank : "");
		text.draw(g, text.fit(head, OsrsText.Face.B12, w - 38), 36, 13, OsrsText.Face.B12, OsrsUi.ORANGE, OsrsUi.SHADOW, OsrsText.Align.LEFT);
		if (l.ranked)
		{
			Color zc = "promote".equals(l.zone) ? OsrsUi.GREEN : "demote".equals(l.zone) ? OsrsUi.WARN : OsrsUi.WHITE;
			text.draw(g, zone(l.zone), 36, 26, OsrsText.Face.P11, zc, OsrsUi.SHADOW, OsrsText.Align.LEFT);
		}
		int y = 36;
		for (String line : leagueLines(s, w))
		{
			text.draw(g, line, 0, y + 8, OsrsText.Face.P11, MUTED, OsrsUi.SHADOW, OsrsText.Align.LEFT);
			y += 12;
		}
		for (RewardsState.Member m : boardRows(s))
		{
			Color col = m.me ? OsrsUi.YELLOW : m.pacer ? MUTED : OsrsUi.WHITE;
			text.draw(g, String.valueOf(m.rank), 10, y + 8, OsrsText.Face.P11, col, OsrsUi.SHADOW, OsrsText.Align.RIGHT);
			String name = m.me ? "You" : m.name;
			text.draw(g, text.fit(name, OsrsText.Face.P11, w - 60), 16, y + 8, OsrsText.Face.P11, col, OsrsUi.SHADOW, OsrsText.Align.LEFT);
			text.draw(g, String.valueOf(m.sparks), w, y + 8, OsrsText.Face.P11, col, OsrsUi.SHADOW, OsrsText.Align.RIGHT);
			y += 12;
		}
	}

	private BufferedImage kite(String tier)
	{
		BufferedImage shipped = tier == null ? null : GameAssets.Shipped.get("kite-" + tier + "-1");
		if (shipped != null)
		{
			return shipped;
		}
		JsonElement id = tier == null ? null : art.tokens.at("osrs", "assets", "kiteshield", tier);
		BufferedImage item = id == null || !id.isJsonPrimitive() ? null : ui.assets.item(id.getAsInt());
		return item != null ? item : art.kite(tier, 1);
	}

	private int communityHeight(RewardsState s, int w)
	{
		return s == null || s.community == null ? 0 : 36 + (communityNote(s) == null ? 0 : 12);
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
		text.draw(g, "Community quest", 0, 10, OsrsText.Face.P11, OsrsUi.ORANGE, OsrsUi.SHADOW, OsrsText.Align.LEFT);
		text.draw(g, c.sparks + " / " + c.target, w, 10, OsrsText.Face.P11, OsrsUi.WHITE, OsrsUi.SHADOW, OsrsText.Align.RIGHT);
		OsrsUi.bar(g, 0, 13, w, 8, c.target <= 0 ? 0 : c.sparks / (double) c.target);
		String who = c.participants == 1 ? "1 player" : c.participants + " players";
		String line = c.reached ? "Reached! " + CelebrationText.pretty(c.chestTier) + " chest for everyone in it" : who + " · " + CelebrationText.pretty(c.chestTier) + " chest if reached";
		text.draw(g, text.fit(line, OsrsText.Face.P11, w), 0, 32, OsrsText.Face.P11, c.reached ? OsrsUi.GREEN : MUTED, OsrsUi.SHADOW, OsrsText.Align.LEFT);
		String note = communityNote(s);
		if (note != null)
		{
			text.draw(g, text.fit(note, OsrsText.Face.P11, w), 0, 44, OsrsText.Face.P11, MUTED, OsrsUi.SHADOW, OsrsText.Align.LEFT);
		}
	}

	private int monthlyHeight(RewardsState s, int w)
	{
		return s == null || s.monthly == null ? 0 : 20;
	}

	private void paintMonthly(Graphics2D g, RewardsState s, int w)
	{
		if (s == null || s.monthly == null)
		{
			return;
		}
		RewardsState.Monthly m = s.monthly;
		g.drawImage(art.monthMedallion(m.key, 16), 0, 1, null);
		String line = CelebrationText.pretty(m.key) + " challenge: " + m.progress + " / " + m.target;
		text.draw(g, text.fit(line, OsrsText.Face.P11, w - 60), 20, 13, OsrsText.Face.P11, OsrsUi.WHITE, OsrsUi.SHADOW, OsrsText.Align.LEFT);
		if (m.done)
		{
			text.draw(g, "Done", w, 13, OsrsText.Face.P11, OsrsUi.GREEN, OsrsUi.SHADOW, OsrsText.Align.RIGHT);
		}
	}

	private int statusHeight(RewardsState s, int w)
	{
		int n = text.wrap(chestNote + " " + statusText, OsrsText.Face.P11, w, 3).size();
		return (chestNote.isEmpty() && statusText.isEmpty() ? 0 : 12 * n + 2) + (dashboardNote.isEmpty() ? 0 : 12 * text.wrap(dashboardNote, OsrsText.Face.P11, w, 2).size());
	}

	private void paintStatus(Graphics2D g, RewardsState s, int w)
	{
		int y = 10;
		if (!chestNote.isEmpty() || !statusText.isEmpty())
		{
			List<String> wrapped = text.wrap((chestNote + " " + statusText).trim(), OsrsText.Face.P11, w, 3);
			lines(g, wrapped, 0, y, MUTED);
			y += 12 * wrapped.size() + 2;
		}
		if (!dashboardNote.isEmpty())
		{
			lines(g, text.wrap(dashboardNote, OsrsText.Face.P11, w, 2), 0, y, OsrsUi.WARN);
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
				reminderNoteColour = OsrsUi.GREEN;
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
			reminderNoteColour = OsrsUi.WARN;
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
			reminderRow.setVisible(s != null && s.reminderOffer);
		}
		RewardsState.Chest chest = s == null ? null : s.firstChest();
		openChest.setVisible(chest != null);
		if (chest != null)
		{
			openChest.setText("Open " + CelebrationText.pretty(chest.tier) + " chest" + (s.chests.size() > 1 ? " (" + s.chests.size() + ")" : ""));
		}
		repair.setVisible(s != null && s.repair != null);
		if (s != null && s.repair != null)
		{
			repair.setText("Repair for " + s.repair.costPrisms + " Prisms");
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
		for (Section section : new Section[]{header, goal, quests, repairCard, nextUp, league, community, monthly, status})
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
		header.repaint();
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

	static PixelArt.Pose pose(RewardsState s)
	{
		if (s.repair != null || s.streak == 0 && s.longest > 0)
		{
			return PixelArt.Pose.SAD;
		}
		if (s.atRisk)
		{
			return PixelArt.Pose.WORRIED;
		}
		if ("frozen".equals(s.streakToday))
		{
			return PixelArt.Pose.SLEEPY;
		}
		if (s.goalMet && s.humanSeen)
		{
			return PixelArt.Pose.CHEER;
		}
		return PixelArt.Pose.IDLE;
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
