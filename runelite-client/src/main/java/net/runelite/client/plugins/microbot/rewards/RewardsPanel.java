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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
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
	static final int BREAKDOWN_MIN = 220;
	static final double TEXT_MIN = 10;
	static final int LINE = 13;
	static final String TOOLTIP = "<html><body style='width:200px'>";
	static final Color MUTED = J_MUTED;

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

		default void odds(java.util.function.Consumer<com.google.gson.JsonObject> done)
		{
			done.accept(null);
		}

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
	private final Section challengeRow = new Section(RewardsPanel::challengeHeight, this::paintChallenge);
	private final Section friendsCard = new Section(this::friendsHeight, this::paintFriends);
	private final Section goal = new Section(this::goalHeight, this::paintGoal);
	private final Section quests = new Section(this::questsHeight, this::paintQuests);
	private final Section repairCard = new Section(this::repairHeight, this::paintRepair);
	private final Section league = new Section(this::leagueHeight, this::paintLeague);
	private final Section prismsCard = new Section(this::prismsHeight, this::paintPrisms);
	private final Section nextUp = new Section(this::nextHeight, this::paintNext);
	private final Section community = new Section(this::communityHeight, this::paintCommunity);
	private final Section monthly = new Section(this::monthlyHeight, this::paintMonthly);
	private final Section oddsSection = new Section(this::oddsHeight, this::paintOdds);
	private final Section status = new Section(this::statusHeight, this::paintStatus);
	private final CasinoButton checkin;
	private final CasinoButton openChest;
	private final CasinoButton repair;
	private final CasinoButton fuel;
	private final CasinoButton remindMe;
	private final CasinoButton notNow;
	private final CasinoButton oddsButton;
	private boolean oddsOpen;
	private boolean oddsAsked;
	private boolean oddsLoaded;
	private List<String> oddsLines = new ArrayList<>();
	private final JPanel reminderRow = column();
	private final Timer reminderDone;
	private final JPanel settingsBody = column();
	private final JComboBox<RewardsConfig.Celebrations> celebrationsBox = new JComboBox<>(RewardsConfig.Celebrations.values());
	private final JCheckBox soundBox = new JCheckBox("Celebration sounds");
	private final JCheckBox chipBox = new JCheckBox(CelebrationText.casinoIn("chipSetting", "game"));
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
		remindMe = new CasinoButton(CelebrationText.casino("reminderOfferShort", "time", CelebrationText.reminderTime()), CasinoButton.Style.GHOST, 26);
		remindMe.icon("icon.bell");
		notNow = new CasinoButton(CelebrationText.casino("reminderOfferDismiss"), CasinoButton.Style.FLAT, 22);
		oddsButton = new CasinoButton(CelebrationText.casino("oddsLink"), CasinoButton.Style.FLAT, 22);
		setLayout(new BorderLayout());
		setOpaque(true);
		setBackground(CasinoDraw.PANEL_BG);
		setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
		JPanel body = column();
		body.add(header);
		body.add(identity);
		body.add(streakCard);
		challengeRow.addMouseListener(hubLink);
		body.add(challengeRow);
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
		friendsCard.addMouseListener(hubLink);
		body.add(friendsCard);
		body.add(gap(8));
		body.add(prismsCard);
		body.add(gap(10));
		openChest.setToolTipText("While a script runs you get a short note instead of the reveal");
		openChest.addActionListener(e -> openChest());
		body.add(openChest);
		oddsButton.setToolTipText(CelebrationText.casino("oddsTitle"));
		oddsButton.addActionListener(e -> toggleOdds());
		body.add(gap(2));
		body.add(oddsButton);
		body.add(oddsSection);
		remindMe.setToolTipText(CelebrationText.casino("reminderOffer", "time", CelebrationText.reminderTime()));
		remindMe.addActionListener(e -> remind(true));
		notNow.setToolTipText("Hide this offer. You can turn the reminder on later on the " + CelebrationText.casino("rewardsPage"));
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
		CasinoButton hub = new CasinoButton(CelebrationText.casinoIn("openRewardsPage", "dashboard"), CasinoButton.Style.FLAT, 24);
		hub.setToolTipText(CelebrationText.casinoIn("openRewardsPage", "other") + ": your full streak calendar, league table, achievements and shop");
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
		settingsBody.add(new Section((s, w) -> LINE * wrapped(SETTINGS_NOTE, small(), w, 9).size() + 4, (g, s, w) -> lines(g, wrapped(SETTINGS_NOTE, small(), w, 9), 0, 7, MUTED, small())));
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

	boolean wide()
	{
		return (getWidth() > 0 ? getWidth() : PluginPanel.PANEL_WIDTH) >= WIDE;
	}

	static final String SETTINGS_NOTE = "Celebrations play only in the focused client: small cards while a script runs, still cards when the game runs slowly. Click a celebration to see the result, click again to close it; clicks next to it go to the game. "
		+ CelebrationText.casino("celebrationsOff") + ".";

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
		return CasinoDraw.Text.of(TEXT_MIN, 600, MUTED).left();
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
			y += LINE;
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
			CasinoDraw.text(g, "Loading your rewards...", 0, 30, small());
		}
	}

	static String bitKey(RewardsState s, String pose)
	{
		return "bit." + CasinoScene.colourway(s == null ? null : s.bitColorKey) + "." + pose;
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
		double titleW = title == null ? 0 : Math.min(w - x - 60, CasinoDraw.measure(title, CasinoDraw.Text.of(TEXT_MIN, 700, WHITE)) + 16);
		String shownName = CasinoDraw.fit(name, w - x - (title == null ? 0 : titleW + 6), nt);
		double nw = CasinoDraw.text(g, shownName, x, 12, nt);
		if (title != null && titleW > 24)
		{
			String kind = CelebrationText.monthBadge(s.title) != null ? "month" : CelebrationText.shopTitle(s.title) || "title_consistent".equals(s.title) ? "shop" : "earned";
			double tx = x + nw + 6;
			atlas.nine(g, "chip.title." + kind, tx, 4, titleW, 17, 1);
			Color col = "earned".equals(kind) ? new Color(0x2A0606) : "month".equals(kind) ? new Color(0x9CC8F0) : WHITE;
			CasinoDraw.Text tt = CasinoDraw.Text.of(TEXT_MIN, 700, col);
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
		boolean narrow = w < NARROW;
		double tile = streak.length() >= 3 ? 19 : narrow ? 20 : 23;
		double fx = narrow ? 80 : 85;
		CasinoDraw.flaps(g, fx, 25, streak, tile, 1);
		atlas.draw(g, "word.DAY_STREAK", fx, 55, narrow ? .4 : .44);
		double rx = w - (narrow ? 6 : 8);
		CasinoDraw.Text rt = CasinoDraw.Text.of(TEXT_MIN, 600, J_MUTED).right();
		double upper = rx - (narrow ? 106 : 112);
		double lower = rx - (narrow ? 150 : 132);
		CasinoDraw.text(g, "Best " + Math.max(s.longest, s.streak), rx, 12, CasinoDraw.Text.of(TEXT_MIN, 700, TEXT).right());
		String next = CelebrationText.milestoneTiny(s.nextMilestone);
		if (next == null && s.nextMilestone != null)
		{
			next = "Next: day " + s.nextMilestone;
		}
		if (next != null)
		{
			CasinoDraw.text(g, CasinoDraw.fit(next, upper, rt), rx, 25, rt);
		}
		String freezes = CelebrationText.freezeShort(s);
		CasinoDraw.Text ft = CasinoDraw.Text.of(TEXT_MIN, 700, s.freezes > 0 ? CasinoDraw.ICE : J_MUTED).right();
		double fw = CasinoDraw.text(g, freezes, rx, 38, ft);
		atlas.draw(g, s.freezes > 0 ? "icon.snowflake" : "icon.snowflake.ink", rx - fw - 7, 37.5, .5, s.freezes > 0 ? 1 : .4);
		CasinoDraw.Text tl = CasinoDraw.Text.of(TEXT_MIN, s.atRisk ? 700 : 600, s.atRisk ? AT_RISK : J_MUTED).right();
		if (CasinoDraw.measure(todayLine(s), tl) <= lower)
		{
			CasinoDraw.text(g, todayLine(s), rx, 52, tl);
		}
	}

	static final int CHALLENGE_GAP = 6;
	static final int LINK_ROW = 24;
	static final double PIP = 8;
	static final double PIP_PITCH = 11;

	static int challengeHeight(RewardsState s, int w)
	{
		RewardsState.Challenge c = s == null ? null : s.challenge;
		if (c == null)
		{
			return 0;
		}
		if (c.active != null)
		{
			return CHALLENGE_GAP + (c.active.days > 7 ? 48 : 40);
		}
		if (c.last != null || c.available)
		{
			return CHALLENGE_GAP + LINK_ROW;
		}
		return 0;
	}

	static String challengeTooltip(RewardsState s)
	{
		RewardsState.Challenge c = s.challenge;
		if (c == null)
		{
			return null;
		}
		String open = CelebrationText.casinoIn("openRewardsPage", "other");
		if (c.active != null)
		{
			return TOOLTIP + CelebrationText.challengeTooltip(c.active, s.serverNow) + "<br>" + open + "</html>";
		}
		if (c.last != null)
		{
			return TOOLTIP + CelebrationText.challengeLastSub(c.last) + "<br>" + open + "</html>";
		}
		if (c.available)
		{
			return TOOLTIP + CelebrationText.casino("challengePitch", "cost", String.valueOf(c.cost), "days", String.valueOf(c.days), "back", String.valueOf(c.back)) + "<br>" + open + "</html>";
		}
		return null;
	}

	private String flameSmall(RewardsState s)
	{
		String tier = s.streak <= 0 || s.flameTier == null ? "ember" : s.flameTier;
		return atlas.has("flame." + tier + ".s") ? "flame." + tier + ".s" : "flame.ember.s";
	}

	private void paintChallenge(Graphics2D g, RewardsState s, int w)
	{
		if (challengeHeight(s, w) == 0)
		{
			return;
		}
		RewardsState.Challenge c = s.challenge;
		double y = CHALLENGE_GAP;
		if (c.active != null)
		{
			RewardsState.Active a = c.active;
			double h = a.days > 7 ? 48 : 40;
			CasinoDraw.panelBox(g, 0, y, w, h);
			g.setStroke(new BasicStroke(1f));
			g.setColor(CasinoDraw.alpha(GOLD, .35));
			g.draw(CasinoDraw.rr(.5, y + .5, w - 1, h - 1, 4));
			atlas.draw(g, flameSmall(s), 13, y + 13, .8);
			String back = "+" + a.back;
			CasinoDraw.Text bt = CasinoDraw.Text.of(10.5, 800, GOLD).right();
			double bw = CasinoDraw.text(g, back, w - 8, y + 12, bt);
			atlas.draw(g, "prism.s", w - 8 - bw - 8, y + 12, .55);
			CasinoDraw.Text nt = CasinoDraw.Text.of(11, 700, WHITE).left();
			CasinoDraw.text(g, CasinoDraw.fit(CelebrationText.casino("challengeName"), w - 26 - bw - 24, nt), 26, y + 12, nt);
			int perRow = 7;
			int rowsN = (a.days + perRow - 1) / perRow;
			int met = Math.min(a.metDays, a.days);
			double t = seconds();
			for (int i = 0; i < a.days; i++)
			{
				double px = 26 + PIP / 2 + (i % perRow) * PIP_PITCH;
				double py = y + 28 + (i / perRow) * PIP_PITCH;
				if (i < met)
				{
					atlas.draw(g, "flame.ember.s", px, py, PIP / 20);
				}
				else if (i == met && !"met".equals(a.today))
				{
					double pulse = t == 0 ? 1 : .6 + .4 * (.5 + .5 * Math.sin(t * Math.PI * 2 / 1.6));
					g.setStroke(new BasicStroke(1.5f));
					g.setColor(CasinoDraw.alpha(GOLD, pulse));
					g.draw(new java.awt.geom.Ellipse2D.Double(px - PIP / 2 + .75, py - PIP / 2 + .75, PIP - 1.5, PIP - 1.5));
				}
				else
				{
					g.setStroke(new BasicStroke(1f));
					g.setColor(new Color(0x3A3633));
					g.draw(new java.awt.geom.Ellipse2D.Double(px - PIP / 2 + .5, py - PIP / 2 + .5, PIP - 1, PIP - 1));
				}
			}
			double tx = 26 + perRow * PIP_PITCH + 4;
			CasinoDraw.Text pt = CasinoDraw.Text.of(TEXT_MIN, 700, FADED).left();
			List<String> progress = CasinoDraw.wrap(CelebrationText.challengeProgress(a), w - tx - 6, pt, rowsN);
			for (int i = 0; i < progress.size(); i++)
			{
				CasinoDraw.text(g, progress.get(i), tx, y + 28.5 + i * PIP_PITCH, pt);
			}
			return;
		}
		if (c.last != null)
		{
			RewardsState.Last l = c.last;
			boolean done = CelebrationText.challengeDone(l);
			CasinoDraw.panelBox(g, 0, y, w, LINK_ROW);
			atlas.draw(g, done ? flameSmall(s) : "flame.out.s", 12, y + 12, done ? .7 : .8);
			CasinoDraw.Text lt = CasinoDraw.Text.of(10.5, 700, done ? GOLD : TEXT).left();
			String title = CelebrationText.challengeLastTitle(l);
			double titleW = CasinoDraw.measure(title, lt);
			CasinoDraw.Text rt = CasinoDraw.Text.of(10.5, 800, GOLD).right();
			String back = "+" + l.returned;
			double rw = CasinoDraw.measure(back, rt) + 16;
			if (l.returned > 0 && 24 + titleW + 8 + rw <= w - 8)
			{
				CasinoDraw.text(g, back, w - 8, y + 12, rt);
				atlas.draw(g, "prism.s", w - 8 - rw + 8, y + 12, .55);
			}
			CasinoDraw.text(g, CasinoDraw.fit(title, w - 32, lt), 24, y + 12, lt);
			return;
		}
		atlas.draw(g, flameSmall(s), 10, y + 12, .7);
		CasinoDraw.Text lt = CasinoDraw.Text.of(10.5, 700, GOLD).left();
		double lw = CasinoDraw.text(g, CelebrationText.casino("challengeName"), 22, y + 12, lt);
		atlas.draw(g, "arrow.right", 22 + lw + 8, y + 12, .32);
	}

	static int friendsQuestRow(RewardsState.Friends f)
	{
		return f.quest != null || f.inviteFrom != null ? 36 : 0;
	}

	static boolean friendsAlone(RewardsState.Friends f)
	{
		return f.count == 0 && f.requests == 0 && f.quest == null && f.inviteFrom == null;
	}

	static List<RewardsState.FriendRow> friendRows(RewardsState.Friends f)
	{
		List<RewardsState.FriendRow> rows = new ArrayList<>();
		if (f.count <= 0)
		{
			return rows;
		}
		RewardsState.FriendRow me = null;
		for (RewardsState.FriendRow r : f.board)
		{
			if (rows.size() < 3)
			{
				rows.add(r);
			}
			else if (r.me && me == null)
			{
				me = r;
			}
		}
		if (me != null)
		{
			rows.add(me);
		}
		return rows;
	}

	private int friendsHeight(RewardsState s, int w)
	{
		return friendsCardHeight(s);
	}

	static int friendsCardHeight(RewardsState s)
	{
		RewardsState.Friends f = s == null ? null : s.friends;
		if (f == null)
		{
			return 0;
		}
		if (friendsAlone(f))
		{
			return 8 + LINK_ROW;
		}
		List<RewardsState.FriendRow> rows = friendRows(f);
		return 8 + LINK_ROW + friendsQuestRow(f) + (rows.isEmpty() ? 0 : 20 * rows.size() + 4) + LINK_ROW;
	}

	static String friendsQuestText(RewardsState.Friends f)
	{
		if (f.quest != null)
		{
			return CelebrationText.friendQuestLine(f.quest);
		}
		return f.inviteFrom == null ? null : CelebrationText.casino("friendQuestIncoming", "name", f.inviteFrom);
	}

	static String friendsTooltip(RewardsState s)
	{
		RewardsState.Friends f = s.friends;
		if (f == null)
		{
			return null;
		}
		List<String> lines = new ArrayList<>();
		if (f.requests > 0)
		{
			lines.add(CelebrationText.plural("friendsRequests", f.requests));
		}
		if (f.quest == null && f.inviteFrom != null)
		{
			lines.add(CelebrationText.casino("friendQuestIncoming", "name", f.inviteFrom));
		}
		String quest = f.quest == null ? null : CelebrationText.friendQuestTooltip(f.quest);
		if (quest != null)
		{
			lines.add(quest);
		}
		lines.add(friendsAlone(f) ? ADD_FRIENDS : f.count > 0 && lines.isEmpty() ? CelebrationText.casino("friendsManageOther") : CelebrationText.casinoIn("openRewardsPage", "other"));
		return TOOLTIP + String.join("\n", lines).replace("&", "&amp;").replace("<", "&lt;").replace("\n", "<br>") + "</html>";
	}

	private void paintFriends(Graphics2D g, RewardsState s, int w)
	{
		RewardsState.Friends f = s == null ? null : s.friends;
		if (f == null)
		{
			return;
		}
		double y = 8;
		if (friendsAlone(f))
		{
			atlas.draw(g, "icon.friends", 10, y + 12, .7);
			linkRow(g, ADD_FRIENDS, 22, y + 12, w - 24);
			return;
		}
		int h = friendsCardHeight(s) - 8;
		CasinoDraw.panelBox(g, 0, y, w, h);
		atlas.draw(g, "icon.friends", 14, y + 12, .8);
		CasinoDraw.Text ct = CasinoDraw.Text.of(10.5, 800, WHITE).left();
		String count = CelebrationText.plural("friendsCount", f.count);
		double cw = CasinoDraw.measure(count, ct);
		CasinoDraw.text(g, count, 28, y + 12.5, ct);
		if (f.requests > 0)
		{
			CasinoDraw.Text rt = CasinoDraw.Text.of(TEXT_MIN, 800, GOLD).right();
			CasinoDraw.text(g, CasinoDraw.fit(CelebrationText.plural("friendsRequests", f.requests), w - 8 - 28 - cw - 8, rt), w - 8, y + 12.5, rt);
		}
		y += LINK_ROW;
		String questText = friendsQuestText(f);
		if (questText != null)
		{
			RewardsState.FriendQuest q = f.quest;
			boolean muted = q != null && ("ended".equals(q.status) || "expired".equals(q.status));
			g.setColor(CasinoDraw.CARD);
			g.fill(CasinoDraw.rr(4, y, w - 8, 32, 4));
			g.setStroke(new BasicStroke(1f));
			g.setColor(muted ? CasinoDraw.CARD_EDGE : CasinoDraw.alpha(GOLD, .55));
			g.draw(CasinoDraw.rr(4.5, y + .5, w - 9, 31, 4));
			double a = muted ? .5 : 1;
			atlas.draw(g, bitKey(s, "idle") + ".s", 15, y + 18, .6, a);
			String theirs = CasinoScene.colourway(q == null ? null : q.friendBitColor);
			atlas.draw(g, "bit." + theirs + ".cheer.s", 29, y + 18, .6, a);
			boolean done = q != null && "done".equals(q.status);
			boolean stub = q != null && ("active".equals(q.status) || "invited".equals(q.status) || done);
			double tx = 42;
			double tw = w - tx - (stub ? 30 : 10);
			CasinoDraw.Text qt = CasinoDraw.Text.of(TEXT_MIN, 700, muted ? MUTED : TEXT).left();
			List<String> lines = CasinoDraw.wrap(questText, tw, qt, 2);
			double ly = y + 16 - (lines.size() - 1) * 6;
			for (String line : lines)
			{
				CasinoDraw.text(g, CasinoDraw.fit(line, tw, qt), tx, ly, qt);
				ly += 12;
			}
			if (stub)
			{
				atlas.draw(g, done ? "stamp.done" : "chest.gold.s", w - 20, y + 16, done ? .35 : .75);
			}
			y += 36;
		}
		List<RewardsState.FriendRow> rows = friendRows(f);
		if (!rows.isEmpty())
		{
			y += 2;
			String hidden = CelebrationText.casino("friendsHidden");
			String you = CelebrationText.casino("friendsBoardYou");
			for (RewardsState.FriendRow r : rows)
			{
				CasinoDraw.friendRow(g, 6, y + 10, w - 12, r.rank, r.me ? you : r.name, r.weeklySparks, hidden, r.me, 10);
				y += 20;
			}
			y += 2;
		}
		linkRow(g, f.count > 0 ? CelebrationText.casino("friendsManageOther") : ADD_FRIENDS, 8, y + 12, w - 16);
	}

	private void linkRow(Graphics2D g, String text, double x, double y, double maxW)
	{
		CasinoDraw.Text mt = CasinoDraw.Text.of(TEXT_MIN, 700, GOLD).left();
		boolean arrow = CasinoDraw.measure(text, mt) + 16 <= maxW;
		double mw = CasinoDraw.text(g, CasinoDraw.fit(text, maxW, mt), x, y, mt);
		if (arrow)
		{
			atlas.draw(g, "arrow.right", x + mw + 8, y, .32);
		}
	}

	static final String ADD_FRIENDS = "Add friends on the dashboard";

	private int goalHeight(RewardsState s, int w)
	{
		if (s == null)
		{
			return 0;
		}
		return goalBoxHeight(s, w) + (reminderNote != null ? 16 : 0);
	}

	static int goalBoxHeight(RewardsState s, int w)
	{
		return 45 + LINE * goalNoteLines(s, w).size() + (s.boosts.isEmpty() ? 0 : LINE) + LINE * breakdownLines(s, w).size() + 4;
	}

	static CasinoDraw.Text goalNoteText(RewardsState s)
	{
		boolean warn = s.atRisk || s.goalMet && !s.humanSeen;
		return CasinoDraw.Text.of(TEXT_MIN, warn ? 700 : 600, warn ? AT_RISK : !s.humanSeen ? SPARK_GOLD : J_MUTED).left();
	}

	static List<String> goalNoteLines(RewardsState s, int w)
	{
		String note = s.goalMet && s.humanSeen ? "Goal met \u00B7 " + CelebrationText.casino("goalWheel") + " for your streak" : goalNote(s);
		return CasinoDraw.wrap(note, w - 56 - 6, goalNoteText(s), 3);
	}

	static List<String> breakdownLines(RewardsState s, int w)
	{
		List<String> out = new ArrayList<>();
		if (w < BREAKDOWN_MIN)
		{
			return out;
		}
		String from = CelebrationText.sourceLine(s.bySource);
		if (from != null)
		{
			out.addAll(CasinoDraw.wrap("Today: " + from, w - 16, small(), 2));
		}
		for (String cap : CelebrationText.capLines(s.capsLeft))
		{
			out.add(CasinoDraw.fit(cap, w - 16, small()));
		}
		return out;
	}

	static String breakdown(RewardsState s)
	{
		List<String> lines = new ArrayList<>();
		String from = CelebrationText.sourceLine(s.bySource);
		if (from != null)
		{
			lines.add("Today: " + from);
		}
		List<String> caps = CelebrationText.capLines(s.capsLeft);
		if (!caps.isEmpty())
		{
			lines.add(CelebrationText.casino("capsTitle"));
			lines.addAll(caps);
		}
		lines.add(CelebrationText.casino("botsNote"));
		StringBuilder b = new StringBuilder(TOOLTIP);
		for (int i = 0; i < lines.size(); i++)
		{
			b.append(i == 0 ? "" : "<br>").append(lines.get(i).replace("&", "&amp;").replace("<", "&lt;"));
		}
		return b.append("</html>").toString();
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
			CasinoDraw.text(g, CasinoDraw.fit(reminderNote, w, small()), 0, 6, CasinoDraw.Text.of(TEXT_MIN, 700, reminderNoteColour).left());
			y += 16;
		}
		int h = goalBoxHeight(s, w);
		CasinoDraw.panelBox(g, 0, y, w, h);
		double frac = s.goal <= 0 ? 0 : Math.min(1, s.todaySparks / (double) s.goal);
		double t = seconds();
		CasinoDraw.goalRing(g, 28, y + 29, 17, frac, t, 12, s.goalMet, "chase");
		String number = String.valueOf(s.todaySparks);
		CasinoDraw.goldText(g, number, 28, y + 30, number.length() >= 3 ? 10 : 12, false, 0);
		double tx = 56;
		double tw = w - tx - 6;
		CasinoDraw.Text head = CasinoDraw.Text.of(11, 800, WHITE).left();
		CasinoDraw.text(g, CasinoDraw.fit(s.goalMet ? "Daily goal met" : "Daily goal", tw, head), tx, y + 16, head);
		CasinoDraw.text(g, s.todaySparks + " / " + s.goal + " " + CelebrationText.casino("sparksUnit"), tx, y + 31, CasinoDraw.Text.of(TEXT_MIN, 700, GOLD).left());
		CasinoDraw.Text nt = goalNoteText(s);
		int ly = y + 45;
		for (String line : goalNoteLines(s, w))
		{
			CasinoDraw.text(g, line, tx, ly, nt);
			ly += LINE;
		}
		if (!s.boosts.isEmpty())
		{
			RewardsState.Boost boost = s.boosts.get(0);
			long mins = boost.endsAt == null || s.serverNow == null ? 0 : (Math.max(0, Duration.between(s.serverNow, boost.endsAt).getSeconds()) + 59) / 60;
			String line = mins <= 0 ? CelebrationText.casino("boostTitle") : CelebrationText.casino("boostTitle") + " \u00B7 " + mins + " min left";
			atlas.draw(g, "spark.s", 14, ly, .55);
			CasinoDraw.Text bt = CasinoDraw.Text.of(TEXT_MIN, 800, SUCCESS).left();
			CasinoDraw.text(g, CasinoDraw.fit(line, w - 30, bt), 24, ly, bt);
			ly += LINE;
		}
		for (String line : breakdownLines(s, w))
		{
			CasinoDraw.text(g, line, 8, ly, small());
			ly += LINE;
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
			return 15 + LINE * 2 + 6;
		}
		int h = 15;
		for (RewardsState.Quest q : s.quests)
		{
			h += questRow(q, w) + 4;
		}
		return h + 4 + LINE * pendingLines(s, w).size();
	}

	int questRow(RewardsState.Quest q, int w)
	{
		return QUEST_ROW + (titleLines(q, w).size() > 1 ? 11 : 0);
	}

	static List<String> pendingLines(RewardsState s, int w)
	{
		String line = pendingLine(s);
		return line == null ? new ArrayList<>() : CasinoDraw.wrap(line, w, pendingText(), 4);
	}

	static CasinoDraw.Text pendingText()
	{
		return CasinoDraw.Text.of(TEXT_MIN, 700, SPARK_GOLD).left();
	}

	static String pendingLine(RewardsState s)
	{
		RewardsState.Quest only = null;
		int n = 0;
		for (RewardsState.Quest q : s.quests)
		{
			if (q.pendingHuman && !q.done)
			{
				only = q;
				n++;
			}
		}
		if (n == 0)
		{
			return null;
		}
		String lead = n == 1 ? (only.title == null ? CelebrationText.pretty(only.key) : only.title) + " is waiting for you. " : "";
		return lead + CelebrationText.selfHint();
	}

	static String questStatus(RewardsState.Quest q)
	{
		if (q.done)
		{
			return q.chestTier != null && !q.chestOpened ? "Chest ready" : "Done";
		}
		return q.pendingHuman ? q.progress + " / " + q.target + " \u00B7 " + CelebrationText.casino("selfHintTitle") : q.progress + " / " + q.target;
	}

	static CasinoDraw.Text questTitleText(boolean done)
	{
		return CasinoDraw.Text.of(TEXT_MIN, 700, done ? WHITE : TEXT).left();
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
		y += 6;
		for (String line : pendingLines(s, w))
		{
			CasinoDraw.text(g, line, 0, y, pendingText());
			y += LINE;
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
		g.setColor(done ? CasinoDraw.alpha(GOLD, .65) : q.pendingHuman ? CasinoDraw.alpha(SPARK_GOLD, .5) : CasinoDraw.CARD_EDGE);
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
		String value = Math.min(q.progress, Math.max(q.target, q.progress)) + "/" + q.target;
		CasinoDraw.Text vt = CasinoDraw.Text.of(TEXT_MIN, 800, done ? GOLD : q.pendingHuman ? SPARK_GOLD : FADED).left();
		double bw = w - (tx - x) - rw - 14 - CasinoDraw.measure(value, vt);
		double by = ty - 11 + rh * .29;
		CasinoDraw.progressBar(g, tx, by, bw, 4, q.target <= 0 ? 0 : q.progress / (double) q.target, false);
		CasinoDraw.text(g, value, tx + bw + 4, by + 2.5, vt);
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
		return s == null || s.repair == null ? 0 : LINE * repairLines(s, w).size() + 26;
	}

	private List<String> repairLines(RewardsState s, int w)
	{
		List<String> out = new ArrayList<>();
		CasinoDraw.Text t = CasinoDraw.Text.of(TEXT_MIN, 600, TEXT).left();
		String until = s.repair.until == null ? "" : " " + CelebrationText.repairDeadline(s.repair.until) + ".";
		out.addAll(CasinoDraw.wrap(CelebrationText.casino("streakLost", "n", String.valueOf(s.repair.lostStreak)) + "." + until, w - 16, t, 3));
		String earn = earnBack(s.repair);
		if (!earn.isEmpty())
		{
			out.addAll(CasinoDraw.wrap(earn, w - 16, t, 5));
		}
		return out;
	}

	static String earnBack(RewardsState.Repair repair)
	{
		if (!repair.earnBackAvailable)
		{
			return "";
		}
		return CelebrationText.casino("earnBackHow") + " \u00B7 goal " + (repair.earnBackGoalMet ? "met" : "to do") + ", quests "
			+ Math.min(3, repair.earnBackQuestsDone) + "/3";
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
			CasinoDraw.text(g, line, 8, y, CasinoDraw.Text.of(TEXT_MIN, 600, TEXT).left());
			y += LINE;
		}
	}

	private int leagueHeight(RewardsState s, int w)
	{
		if (s == null)
		{
			return 0;
		}
		List<RewardsState.Member> rows = boardRows(s);
		return 40 + LINE * leagueLines(s, w).size() + (rows.isEmpty() ? 0 : 20 * rows.size() + 6) + (hasPacer(rows) ? LINE * pacerLines(w).size() + 4 : 0);
	}

	static boolean hasPacer(List<RewardsState.Member> rows)
	{
		for (RewardsState.Member m : rows)
		{
			if (m.pacer)
			{
				return true;
			}
		}
		return false;
	}

	static List<String> pacerLines(int w)
	{
		return CasinoDraw.wrap(CelebrationText.casino("pacerExplainer"), w - 16, small(), 2);
	}

	static String pacerTooltip(List<RewardsState.Member> rows)
	{
		for (RewardsState.Member m : rows)
		{
			if (m.pacer)
			{
				return m.pacerLabel != null ? m.pacerLabel : CelebrationText.casino("pacerTooltip");
			}
		}
		return null;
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
			out.addAll(CasinoDraw.wrap(CelebrationText.casino("unrankedHint"), w - 16, t, 2));
			return out;
		}
		if ("combined".equals(l.board) && l.promotionLine != null)
		{
			out.addAll(CasinoDraw.wrap(CelebrationText.casino("promotionLine", "n", String.valueOf(l.promotionLine), "mine", String.valueOf(l.sparks)), w - 16, small(), 2));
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

	static List<RewardsState.Member> boardRows(RewardsState s)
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
			CasinoDraw.Text t = CasinoDraw.Text.of(TEXT_MIN, 600, J_MUTED).left();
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
			CasinoDraw.text(g, zone(l.zone), up || down ? 49 : 36, 28.5, CasinoDraw.Text.of(TEXT_MIN, 800, up ? GOLD : down ? RED_TEXT : FADED).left());
		}
		atlas.draw(g, "spark.s", w - 8 - sw - 8, 20, .7);
		CasinoDraw.text(g, sparks, w - 8, 20.5, st);
		double y = 40;
		for (String line : leagueLines(s, w))
		{
			CasinoDraw.text(g, CasinoDraw.fit(line, w - 16, small()), 8, y + 1, small());
			y += LINE;
		}
		List<RewardsState.Member> rows = boardRows(s);
		if (!rows.isEmpty())
		{
			y += 4;
			for (RewardsState.Member m : rows)
			{
				CasinoDraw.rankRow(g, 6, y + 8, w - 12, m.rank, m.me ? "You" : m.name, m.sparks, m.me, m.pacer, 10);
				y += 20;
			}
		}
		if (hasPacer(rows))
		{
			y += 6;
			for (String line : pacerLines(w))
			{
				CasinoDraw.text(g, line, 8, y, small());
				y += LINE;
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
		int digits = Math.max(3, String.valueOf(Math.max(0, s.prisms)).length());
		double cw = digits > 5 ? 12 : 15;
		double ow = CasinoDraw.odoWidth(digits, cw);
		CasinoDraw.text(g, "Prisms", 38, 13, CasinoDraw.Text.of(TEXT_MIN, 700, FADED).left());
		List<String> sub = CasinoDraw.wrap(CelebrationText.casino("walletSub"), w - 46 - ow - 12, small(), 2);
		for (int i = 0; i < sub.size(); i++)
		{
			CasinoDraw.text(g, sub.get(i), 38, 25 + i * 11, small());
		}
		CasinoDraw.odo(g, w - 8 - ow / 2, 22, s.prisms, cw, digits);
	}

	private int nextHeight(RewardsState s, int w)
	{
		return !showNextUp(s) ? 0 : LINE * CasinoDraw.wrap("Next up: " + s.nextUp.label, w, small(), 2).size() + 6;
	}

	static boolean showNextUp(RewardsState s)
	{
		return s != null && s.nextUp != null && !"goal".equals(s.nextUp.kind);
	}

	private void paintNext(Graphics2D g, RewardsState s, int w)
	{
		if (!showNextUp(s))
		{
			return;
		}
		List<String> wrapped = CasinoDraw.wrap("Next up: " + s.nextUp.label, w, CasinoDraw.Text.of(TEXT_MIN, 600, FADED).left(), 2);
		double y = 6;
		for (int i = 0; i < wrapped.size(); i++)
		{
			String line = wrapped.get(i);
			if (i == 0 && line.startsWith("Next up:"))
			{
				double lw = CasinoDraw.text(g, "Next up:", 0, y, CasinoDraw.Text.of(TEXT_MIN, 800, GOLD).left());
				CasinoDraw.text(g, line.substring("Next up:".length()), lw, y, CasinoDraw.Text.of(TEXT_MIN, 600, FADED).left());
			}
			else
			{
				CasinoDraw.text(g, line, 0, y, CasinoDraw.Text.of(TEXT_MIN, 600, FADED).left());
			}
			y += LINE;
		}
	}

	private int communityHeight(RewardsState s, int w)
	{
		return s == null || s.community == null ? 0 : 50 + (communityNote(s) == null ? 0 : LINE) + 4;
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
			return CelebrationText.casino("fuelDone", "sparks", String.valueOf(f.sparks));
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
		CasinoDraw.text(g, CelebrationText.casino("communityName"), 8, 11, CasinoDraw.Text.of(TEXT_MIN, 800, WHITE).left());
		CasinoDraw.text(g, c.sparks + " / " + c.target, w - 8, 11, CasinoDraw.Text.of(TEXT_MIN, 800, SPARK_GOLD).right());
		CasinoDraw.progressBar(g, 8, 20, w - 16, 5, c.target <= 0 ? 0 : c.sparks / (double) c.target, true);
		String who = c.participants == 1 ? "1 player" : c.participants + " players";
		String chestName = CelebrationText.casino("chestTitle", "Tier", CelebrationText.pretty(c.chestTier));
		String line = c.reached ? "Reached! " + chestName + " for everyone in it" : who + " \u00B7 " + chestName + " if reached";
		CasinoDraw.Text lt = CasinoDraw.Text.of(TEXT_MIN, c.reached ? 800 : 600, c.reached ? SUCCESS : J_MUTED).left();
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
		CasinoDraw.Text dt = CasinoDraw.Text.of(TEXT_MIN, 800, SUCCESS).right();
		double dw = done == null ? 0 : CasinoDraw.measure(done, dt) + 6;
		String line = CelebrationText.pretty(m.key) + " challenge: " + m.progress + " / " + m.target;
		CasinoDraw.Text lt = CasinoDraw.Text.of(TEXT_MIN, 700, TEXT).left();
		CasinoDraw.text(g, CasinoDraw.fit(line, w - 26 - dw, lt), 26, 12, lt);
		if (done != null)
		{
			CasinoDraw.text(g, done, w, 12, dt);
		}
	}

	private int statusHeight(RewardsState s, int w)
	{
		int n = CasinoDraw.wrap((chestNote + " " + statusText).trim(), w, small(), 4).size();
		return (chestNote.isEmpty() && statusText.isEmpty() ? 0 : LINE * n + 2) + (dashboardNote.isEmpty() ? 0 : LINE * CasinoDraw.wrap(dashboardNote, w, small(), 2).size());
	}

	private void paintStatus(Graphics2D g, RewardsState s, int w)
	{
		double y = 6;
		if (!chestNote.isEmpty() || !statusText.isEmpty())
		{
			List<String> wrapped = CasinoDraw.wrap((chestNote + " " + statusText).trim(), w, small(), 4);
			lines(g, wrapped, 0, y, J_MUTED, small());
			y += LINE * wrapped.size() + 2;
		}
		if (!dashboardNote.isEmpty())
		{
			lines(g, CasinoDraw.wrap(dashboardNote, w, small(), 2), 0, y, AT_RISK, small());
		}
	}

	private final MouseAdapter hubLink = new MouseAdapter()
	{
		@Override
		public void mouseClicked(MouseEvent e)
		{
			if (((Component) e.getSource()).getHeight() > 0)
			{
				actions.openHub();
			}
		}
	};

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
				reminderNote = CelebrationText.casino("reminderOn", "time", CelebrationText.reminderTime());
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
		oddsButton.setVisible(s != null);
		if (chest != null)
		{
			String name = chestName(chest);
			openChest.setText(chest.welcome ? "Open " + name : CelebrationText.casino("openChest"));
			openChest.setToolTipText(name + (s.chests.size() > 1 ? ", " + s.chests.size() + " waiting" : "")
				+ ". " + CelebrationText.freeLine() + ". While a script runs you get a short note instead of the reveal");
			openChest.icon("chest." + CasinoScene.validTier(chest.tier) + ".s");
			openChest.count(String.valueOf(s.chests.size()));
		}
		repair.setVisible(s != null && s.repair != null);
		if (s != null && s.repair != null)
		{
			repair.setText(CelebrationText.casino("repairButton", "price", String.valueOf(s.repair.costPrisms)));
			repair.icon("prism.s");
			repair.setEnabled(s.prisms >= s.repair.costPrisms);
			repair.setToolTipText(s.prisms >= s.repair.costPrisms ? null : "You have " + s.prisms + " Prisms" + (s.repair.earnBackAvailable ? ". Meeting your goal and all 3 quests in one day also brings it back" : ""));
		}
		RewardsState.Fuel f = s == null || s.community == null ? null : s.community.fuel;
		boolean fuelled = f != null && (f.used || fuelDoneWeek != null && fuelDoneWeek.equals(s.community.week == null ? "" : s.community.week));
		fuel.setVisible(f != null && !fuelled);
		if (f != null && !fuelled)
		{
			fuel.setText(fuelArmed ? "Click again to spend " + f.price + " Prisms" : fuelLabel(f));
			fuel.setEnabled(!fueling && s.prisms >= f.price);
			fuel.setToolTipText(CelebrationText.casino("fuelTooltip", "price", String.valueOf(f.price), "sparks", String.valueOf(f.sparks)));
		}
		dashboardNote = dashboardNote(s, (RewardsConfig.Celebrations) celebrationsBox.getSelectedItem());
		goal.setToolTipText(s == null ? null : breakdown(s));
		streakCard.setToolTipText(s == null ? null : streakTooltip(s));
		league.setToolTipText(s == null ? null : pacerTooltip(boardRows(s)));
		challengeRow.setToolTipText(s == null ? null : challengeTooltip(s));
		challengeRow.setCursor(java.awt.Cursor.getPredefinedCursor(challengeHeight(s, WIDTH) > 0 ? java.awt.Cursor.HAND_CURSOR : java.awt.Cursor.DEFAULT_CURSOR));
		friendsCard.setToolTipText(s == null ? null : friendsTooltip(s));
		friendsCard.setCursor(java.awt.Cursor.getPredefinedCursor(s != null && s.friends != null ? java.awt.Cursor.HAND_CURSOR : java.awt.Cursor.DEFAULT_CURSOR));
		for (Section section : new Section[]{header, identity, streakCard, challengeRow, goal, quests, repairCard, league, friendsCard, prismsCard, nextUp, community, monthly, oddsSection, status})
		{
			section.refresh();
		}
		revalidate();
		repaint();
		wake();
	}

	static String chestName(RewardsState.Chest chest)
	{
		return chest.welcome ? CelebrationText.casino("welcomeChest") : CelebrationText.casino("chestTitle", "Tier", CelebrationText.pretty(chest.tier));
	}

	static String fuelLabel(RewardsState.Fuel f)
	{
		return CelebrationText.casino("fuelButton", "sparks", String.valueOf(f.sparks), "price", String.valueOf(f.price));
	}

	static String streakTooltip(RewardsState s)
	{
		String next = CelebrationText.milestoneNext(s.nextMilestone);
		StringBuilder b = new StringBuilder(TOOLTIP);
		if (s.atRisk)
		{
			b.append(CelebrationText.atRiskLine(s)).append("<br>");
		}
		if (next != null)
		{
			b.append(next).append("<br>");
		}
		return b.append(CelebrationText.freezeTooltip(s)).append("</html>").toString();
	}

	private int oddsHeight(RewardsState s, int w)
	{
		if (!oddsButton.isVisible())
		{
			return 0;
		}
		int n = 1;
		if (oddsOpen)
		{
			n += oddsLines.isEmpty() ? 1 : wrappedOdds(w).size();
		}
		return LINE * n + 4;
	}

	private List<String> wrappedOdds(int w)
	{
		List<String> out = new ArrayList<>();
		for (String line : oddsLines)
		{
			if (line.startsWith("#"))
			{
				out.add(line);
			}
			else
			{
				out.addAll(CasinoDraw.wrap(line, w - 6, small(), 4));
			}
		}
		return out;
	}

	private void paintOdds(Graphics2D g, RewardsState s, int w)
	{
		if (!oddsButton.isVisible())
		{
			return;
		}
		CasinoDraw.text(g, CelebrationText.freeLine(), w / 2.0, 7, CasinoDraw.Text.of(TEXT_MIN, 600, MUTED));
		if (!oddsOpen)
		{
			return;
		}
		int y = 7 + LINE;
		if (oddsLines.isEmpty())
		{
			CasinoDraw.text(g, oddsAsked ? "Loading drop rates..." : "", 0, y, small());
			return;
		}
		for (String line : wrappedOdds(w))
		{
			if (line.startsWith("#"))
			{
				CasinoDraw.text(g, line.substring(1), 0, y, CasinoDraw.Text.of(TEXT_MIN, 800, GOLD).left());
			}
			else
			{
				CasinoDraw.text(g, line, 6, y, CasinoDraw.Text.of(TEXT_MIN, 600, TEXT).left());
			}
			y += LINE;
		}
	}

	private void toggleOdds()
	{
		oddsOpen = !oddsOpen;
		if (oddsOpen && !oddsLoaded && !oddsAsked)
		{
			oddsAsked = true;
			oddsLines = new ArrayList<>();
			actions.odds(this::oddsArrived);
		}
		oddsSection.refresh();
		revalidate();
	}

	void oddsArrived(com.google.gson.JsonObject odds)
	{
		oddsAsked = false;
		List<String> got = CelebrationText.oddsLines(odds);
		oddsLoaded = !got.isEmpty();
		if (got.isEmpty())
		{
			got.add("Drop rates are on the " + CelebrationText.casino("rewardsPage") + " on the dashboard");
		}
		oddsLines = got;
		oddsSection.refresh();
		revalidate();
	}

	boolean oddsOpen()
	{
		return oddsOpen;
	}

	List<String> oddsShown()
	{
		return oddsLines;
	}

	void clickOdds()
	{
		oddsButton.doClick(0);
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
		challengeRow.repaint();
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
		if (s.atRisk || s.goalMet && !s.humanSeen)
		{
			return CelebrationText.atRiskLine(s);
		}
		if (!s.humanSeen && pendingLine(s) == null)
		{
			return CelebrationText.selfHint();
		}
		if (s.goalMet)
		{
			return "Daily goal met";
		}
		return s.sparksToGoal() + " Sparks to your daily goal";
	}
}
