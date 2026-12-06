package net.runelite.client.plugins.microbot.rewards;

import com.google.gson.JsonObject;
import com.google.inject.Provides;
import java.awt.Canvas;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javax.inject.Inject;
import javax.inject.Provider;
import javax.swing.SwingUtilities;
import net.runelite.client.RuneLite;
import net.runelite.client.RuneLiteProperties;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.FocusChanged;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.PluginChanged;
import net.runelite.client.input.MouseAdapter;
import net.runelite.client.input.MouseManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.plugins.microbot.MicrobotApi;
import net.runelite.client.plugins.microbot.MicrobotConfig;
import net.runelite.client.plugins.microbot.ScriptStarted;
import net.runelite.client.plugins.microbot.alerts.ClientAlertReporter;
import net.runelite.client.plugins.microbot.alerts.ClientLinkToken;
import net.runelite.client.plugins.microbot.alerts.DeviceLinkFlow;
import net.runelite.client.plugins.microbot.ui.MicrobotCloudPanel;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.ClientUI;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.LinkBrowser;
import okhttp3.OkHttpClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@PluginDescriptor(
	name = "Microbot Rewards",
	description = "Your Microbot streak, daily goal, quests and chests, with celebrations over the game",
	tags = {"microbot", "rewards", "streak"},
	alwaysOn = true,
	hidden = true
)
public class RewardsPlugin extends Plugin
{
	static final long VISIBLE_POLL_SECONDS = 120;
	static final long HIDDEN_POLL_SECONDS = 600;
	static final long GATED_POLL_SECONDS = 3600;
	static final long RELEASE_SECONDS = 10;
	static final String HUB_PROPERTY = "microbot.rewards.hub";
	static final String HUB = "https://dashboard.microbot.cloud/rewards";
	static final int RISK_HOUR = 20;
	static final String TEST_MODE = "microbot.test.mode";
	static final long SCRIPT_CHECK_NANOS = 1_000_000_000L;
	static final long LEAGUE_NANOS = 120_000_000_000L;
	static final long FRIENDS_NANOS = 300_000_000_000L;
	private static final Logger log = LoggerFactory.getLogger(RewardsPlugin.class);

	@Inject
	private Client client;

	@Inject
	private ClientUI clientUI;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private ConfigManager configManager;

	@Inject
	private ClientLinkToken linkToken;

	@Inject
	private MicrobotApi microbotApi;

	@Inject
	private OkHttpClient okHttpClient;

	@Inject
	private PluginManager pluginManager;

	// a Provider, not the panel: plugins are created before the client installs its look and feel, and a panel built
	// then keeps Swing's default light look whatever the theme
	@Inject
	private Provider<MicrobotCloudPanel> cloudPanel;

	@Inject
	private MouseManager mouseManager;

	@Inject
	private DeviceLinkFlow deviceLinkFlow;

	private volatile ScheduledExecutorService executor;
	private volatile RewardsApi api;
	private volatile RewardsOutbox outbox;
	private final CelebrationQueue queue = new CelebrationQueue();
	private CelebrationOverlay overlay;
	private RewardsChipOverlay chip;
	private volatile RewardsPanel panel;
	private volatile NavigationButton button;
	private volatile RewardsState current;
	private volatile long heldVersion = -1;
	private volatile JsonObject leagueBoard;
	private volatile long leagueAt;
	private volatile JsonObject friendsBoard;
	private volatile long friendsAt;
	private volatile String fuelKey;
	private ScheduledFuture<?> nextPoll;
	private ScheduledFuture<?> release;
	private ScheduledFuture<?> wake;
	private volatile boolean running;
	private volatile int failures;
	private volatile LocalDate riskToastDay;
	private volatile long polledAt;
	private volatile RewardsSection section;
	private volatile long scriptCheckedAt;
	private volatile boolean scriptSeen;
	private final Object timers = new Object();
	private volatile JsonObject odds;
	private final OverlayClicks skipper = new OverlayClicks(() -> overlay);
	private final Runnable artLoaded = this::artLoaded;

	@Provides
	RewardsConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(RewardsConfig.class);
	}

	@Override
	protected void startUp()
	{
		if (RewardsConfig.killed(System.getProperty(RewardsConfig.KILL_SWITCH)) || Boolean.getBoolean(TEST_MODE))
		{
			log.info("Microbot Rewards is off for this run");
			return;
		}
		overlay = new CelebrationOverlay(queue, new Host(), this::viewport, System::nanoTime, CasinoAtlas::get);
		chip = new RewardsChipOverlay();
		overlayManager.add(overlay);
		overlayManager.add(chip);
		mouseManager.registerMouseListener(skipper);
		CasinoAtlas.get().blocking(false);
		CasinoAtlas.get().onLoaded(artLoaded);
		if (enabled())
		{
			begin();
		}
		else if (turnedOff())
		{
			showOff();
		}
	}

	@Override
	protected void shutDown()
	{
		end();
		if (overlay != null)
		{
			overlayManager.remove(overlay);
			overlayManager.remove(chip);
			mouseManager.unregisterMouseListener(skipper);
			CasinoAtlas.get().forget(artLoaded);
		}
		overlay = null;
		chip = null;
		SwingUtilities.invokeLater(() ->
		{
			if (section != null && !running)
			{
				section = null;
				cloudPanel.get().setRewards(null);
			}
		});
		CasinoAtlas.get().releaseAll();
		CasinoAtlas.get().blocking(true);
	}

	private void artLoaded()
	{
		SwingUtilities.invokeLater(() ->
		{
			RewardsState s = current;
			if (running && s != null && button == null)
			{
				showPanel(s);
			}
			RewardsPanel shown = panel;
			if (shown != null)
			{
				shown.repaint();
			}
			RewardsSection summary = section;
			if (summary != null)
			{
				summary.repaint();
			}
		});
	}

	boolean artInUse()
	{
		RewardsSection summary = section;
		RewardsChipOverlay shownChip = chip;
		return panelShowing() || summary != null && summary.isShowing() || shownChip != null && shownChip.showing();
	}

	Rectangle viewport()
	{
		int w = client.getViewportWidth();
		int h = client.getViewportHeight();
		if (w <= 0 || h <= 0)
		{
			return new Rectangle(0, 0, client.getCanvasWidth(), client.getCanvasHeight());
		}
		return new Rectangle(client.getViewportXOffset(), client.getViewportYOffset(), w, h);
	}

	private boolean turnedOff()
	{
		return "false".equalsIgnoreCase(configManager.getConfiguration(RewardsConfig.GROUP, RewardsConfig.ENABLED));
	}

	private void showOff()
	{
		SwingUtilities.invokeLater(() ->
		{
			if (running || overlay == null || !turnedOff())
			{
				return;
			}
			section().off();
		});
	}

	private void turnOn()
	{
		configManager.setConfiguration(RewardsConfig.GROUP, RewardsConfig.ENABLED, "true");
	}

	private boolean enabled()
	{
		return !"false".equalsIgnoreCase(configManager.getConfiguration(RewardsConfig.GROUP, RewardsConfig.ENABLED));
	}

	private synchronized void begin()
	{
		if (running)
		{
			return;
		}
		running = true;
		ScheduledExecutorService made = Executors.newSingleThreadScheduledExecutor(runnable ->
		{
			Thread thread = new Thread(runnable, "microbot-rewards");
			thread.setDaemon(true);
			return thread;
		});
		executor = made;
		api = RewardsApi.create(linkToken, microbotApi.apiUrl(), okHttpClient, appVersion());
		outbox = new RewardsOutbox(new File(RuneLite.RUNELITE_DIR, "microbot").toPath().resolve(RewardsOutbox.FILE));
		chip.enabled(configBool(RewardsConfig.OVERLAY, false));
		made.execute(() ->
		{
			outbox.load();
			poll();
		});
	}

	void end()
	{
		CelebrationOverlay shown;
		synchronized (this)
		{
			ManualStarts.clear();
			running = false;
			ScheduledExecutorService stopping = executor;
			executor = null;
			if (stopping != null)
			{
				stopping.shutdownNow();
			}
			nextPoll = null;
			synchronized (timers)
			{
				release = null;
				wake = null;
			}
			forgetAccount();
			queue.clear();
			current = null;
			heldVersion = -1;
			shown = overlay;
		}
		if (shown != null)
		{
			shown.stop();
		}
		hidePanel();
		RewardsChipOverlay shownChip = chip;
		if (shownChip != null)
		{
			shownChip.state(null);
		}
	}

	private static String appVersion()
	{
		String version = RuneLiteProperties.getMicrobotVersion();
		return version == null || version.trim().isEmpty() ? "client" : "client-" + version.trim();
	}

	private boolean configBool(String key, boolean fallback)
	{
		String value = configManager.getConfiguration(RewardsConfig.GROUP, key);
		return value == null ? fallback : "true".equalsIgnoreCase(value.trim());
	}

	private RewardsConfig.Celebrations localMode()
	{
		return RewardsConfig.Celebrations.parse(configManager.getConfiguration(RewardsConfig.GROUP, RewardsConfig.CELEBRATIONS));
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (overlay != null && running && MicrobotConfig.configGroup.equals(event.getGroup()) && MicrobotConfig.keyAlertLinkToken.equals(event.getKey()))
		{
			pollSoon();
			return;
		}
		if (!RewardsConfig.GROUP.equals(event.getGroup()) || overlay == null)
		{
			return;
		}
		if (RewardsConfig.ENABLED.equals(event.getKey()))
		{
			if (enabled())
			{
				begin();
			}
			else
			{
				end();
				showOff();
			}
		}
		if (RewardsConfig.OVERLAY.equals(event.getKey()))
		{
			chip.enabled(configBool(RewardsConfig.OVERLAY, false) && running);
		}
	}

	@Subscribe
	public void onFocusChanged(FocusChanged event)
	{
		CelebrationOverlay shown = overlay;
		if (event.isFocused() && running && shown != null && (shown.playing() || !queue.isEmpty()))
		{
			wakeOverlay();
		}
	}

	@Subscribe
	public void onChatMessage(ChatMessage event)
	{
		if (!running || event.getType() != ChatMessageType.GAMEMESSAGE)
		{
			return;
		}
		String quest = RewardsKeys.questFromMessage(event.getMessage());
		if (quest == null)
		{
			return;
		}
		long accountHash = client.getAccountHash();
		if (accountHash == -1)
		{
			return;
		}
		String questId = RewardsKeys.slug(quest);
		JsonObject payload = new JsonObject();
		payload.addProperty("questId", RewardsKeys.text(questId));
		queueEvent(new RewardsOutbox.Event(RewardsKeys.questComplete(accountHash, questId), "osrs.quest_complete", payload, Instant.now(), tz()));
	}

	@Subscribe
	public void onPluginChanged(PluginChanged event)
	{
		if (!event.isLoaded())
		{
			ManualStarts.forget(event.getPlugin());
		}
	}

	@Subscribe
	public void onScriptStarted(ScriptStarted event)
	{
		if (!running)
		{
			return;
		}
		String script = ManualStarts.claim(event.getScript(), System.nanoTime());
		if (script != null)
		{
			manualStart(script);
		}
	}

	private boolean scriptRunning()
	{
		long now = System.nanoTime();
		if (now - scriptCheckedAt < SCRIPT_CHECK_NANOS)
		{
			return scriptSeen;
		}
		boolean seen = false;
		for (Plugin plugin : pluginManager.getPlugins())
		{
			if (ClientAlertReporter.isScript(plugin) && pluginManager.isPluginActive(plugin))
			{
				seen = true;
				break;
			}
		}
		scriptSeen = seen;
		scriptCheckedAt = now;
		return seen;
	}

	private void manualStart(String script)
	{
		if (!running)
		{
			return;
		}
		String runId = RewardsKeys.newRunId();
		JsonObject payload = new JsonObject();
		payload.addProperty("runId", runId);
		payload.addProperty("script", RewardsKeys.text(script));
		queueEvent(new RewardsOutbox.Event(RewardsKeys.manualStart(runId), "script.manual_start", payload, Instant.now(), tz()));
	}

	private void queueEvent(RewardsOutbox.Event event)
	{
		run(() ->
		{
			if (!api.signedIn())
			{
				return;
			}
			if (outbox.add(event))
			{
				pollSoon();
			}
		});
	}

	private static String tz()
	{
		return ZoneId.systemDefault().getId();
	}

	private boolean run(Runnable task)
	{
		ScheduledExecutorService ex = executor;
		if (ex == null)
		{
			return false;
		}
		try
		{
			ex.execute(() ->
			{
				try
				{
					task.run();
				}
				catch (RuntimeException e)
				{
					log.warn("Rewards task failed", e);
				}
			});
		}
		catch (java.util.concurrent.RejectedExecutionException e)
		{
			return false;
		}
		return true;
	}

	private synchronized void schedule(long seconds)
	{
		ScheduledExecutorService ex = executor;
		if (ex == null)
		{
			return;
		}
		if (nextPoll != null)
		{
			nextPoll.cancel(false);
		}
		try
		{
			nextPoll = ex.schedule(this::pollSafely, seconds, TimeUnit.SECONDS);
		}
		catch (java.util.concurrent.RejectedExecutionException e)
		{
			nextPoll = null;
		}
	}

	private void pollSoon()
	{
		schedule(0);
	}

	private void pollSafely()
	{
		try
		{
			poll();
		}
		catch (RuntimeException e)
		{
			log.warn("Rewards poll failed", e);
			schedule(HIDDEN_POLL_SECONDS);
		}
	}

	private void poll()
	{
		if (!running)
		{
			return;
		}
		polledAt = System.nanoTime();
		if (!api.signedIn())
		{
			unlinked();
			schedule(HIDDEN_POLL_SECONDS);
			return;
		}
		if (outbox.owner(api.tokenOwner()))
		{
			forgetAccount();
			log.info("Microbot Rewards: a different account signed in; dropped the events it had not sent yet");
		}
		try
		{
			boolean sent = true;
			try
			{
				flush();
			}
			catch (RewardsApi.Failure f)
			{
				if (f.code == 401 || f.code == 429)
				{
					throw f;
				}
				sent = false;
				log.info("Microbot Rewards: sending events failed ({}); they stay queued", f.code);
			}
			catch (IOException e)
			{
				sent = false;
			}
			refreshLeague();
			JsonObject fresh = api.state();
			refreshFriends(fresh);
			apply(fresh);
			if (sent)
			{
				failures = 0;
			}
			RewardsState s = current;
			schedule(s == null || s.gated() ? GATED_POLL_SECONDS : panelShowing() || !queue.isEmpty() ? VISIBLE_POLL_SECONDS : HIDDEN_POLL_SECONDS);
		}
		catch (RewardsApi.Failure f)
		{
			if (f.code == 401)
			{
				unlinked();
				schedule(GATED_POLL_SECONDS);
				return;
			}
			if (f.code == 429)
			{
				schedule(f.retryAfterSeconds);
				return;
			}
			backoff("Microbot Rewards is busy; trying again soon");
		}
		catch (IOException e)
		{
			backoff("Can't reach Microbot right now; trying again soon");
		}
	}

	private void refreshLeague()
	{
		if (!panelShowing() || leagueAt != 0 && System.nanoTime() - leagueAt < LEAGUE_NANOS)
		{
			return;
		}
		leagueAt = System.nanoTime();
		try
		{
			JsonObject board = api.league();
			if (running)
			{
				leagueBoard = board.has("members") ? board : null;
			}
		}
		catch (IOException e)
		{
			log.debug("Could not read the league board: {}", e.getMessage());
		}
	}

	private void refreshFriends(JsonObject state)
	{
		if (!friendsDue(RewardsState.object(state, "friends") != null, panelShowing(), friendsAt, System.nanoTime()))
		{
			if (RewardsState.object(state, "friends") == null)
			{
				friendsBoard = null;
				friendsAt = 0;
			}
			return;
		}
		friendsAt = System.nanoTime();
		try
		{
			JsonObject board = api.friends();
			if (running)
			{
				friendsBoard = RewardsState.bool(board, "available", false) ? board : null;
			}
		}
		catch (IOException e)
		{
			log.debug("Could not read the friends board: {}", e.getMessage());
		}
	}

	static boolean friendsDue(boolean friendsOn, boolean showing, long fetchedAt, long now)
	{
		return friendsOn && showing && (fetchedAt == 0 || now - fetchedAt >= FRIENDS_NANOS);
	}

	private void backoff(String note)
	{
		failures = Math.min(failures + 1, 6);
		note(note);
		schedule(Math.min(HIDDEN_POLL_SECONDS, 30L << failures));
	}

	private void flush() throws IOException
	{
		for (int round = 0; round < 4; round++)
		{
			List<RewardsOutbox.Event> batch = outbox.batch();
			if (batch.isEmpty())
			{
				return;
			}
			JsonObject response;
			try
			{
				response = api.events(batch, Instant.now());
			}
			catch (RewardsApi.Failure f)
			{
				if (f.code != 400 && f.code != 422)
				{
					throw f;
				}
				Set<String> refused = new HashSet<>();
				for (RewardsOutbox.Event e : batch)
				{
					refused.add(e.key);
				}
				outbox.settled(batch, refused);
				log.warn("Microbot Rewards refused {} events ({}); dropped them", batch.size(), f.errorCode);
				continue;
			}
			Set<String> settled = new HashSet<>();
			if (!RewardsState.bool(response, "enabled", false))
			{
				for (RewardsOutbox.Event e : batch)
				{
					settled.add(e.key);
				}
				outbox.settled(batch, settled);
				return;
			}
			for (JsonObject result : RewardsState.objects(response, "results"))
			{
				String key = RewardsState.text(result, "idempotencyKey");
				if (key != null)
				{
					settled.add(key);
				}
			}
			if (settled.isEmpty())
			{
				return;
			}
			outbox.settled(batch, settled);
			offer(response);
		}
	}

	private void offer(JsonObject response)
	{
		long version = RewardsState.number(response, "stateVersion", 0);
		if (version < heldVersion)
		{
			return;
		}
		List<Celebration> made = new ArrayList<>();
		for (JsonObject item : RewardsState.objects(response, "celebrations"))
		{
			Celebration c = Celebration.parse(item);
			if (c != null)
			{
				made.add(c);
			}
		}
		if (!made.isEmpty())
		{
			queue.offer(made, version, Instant.now());
			wakeOverlay();
		}
	}

	void apply(JsonObject json)
	{
		if (!running || chip == null)
		{
			return;
		}
		RewardsState next = RewardsState.parse(json, leagueBoard, friendsBoard);
		if (next.gated())
		{
			gated();
			return;
		}
		if (next.stateVersion < heldVersion)
		{
			return;
		}
		heldVersion = next.stateVersion;
		current = next;
		chip.state(next);
		chip.enabled(configBool(RewardsConfig.OVERLAY, false));
		List<String> ids = new ArrayList<>();
		for (Celebration c : next.pending)
		{
			ids.add(c.id);
		}
		queue.reconcile(ids, next.stateVersion);
		queue.offer(next.pending, next.stateVersion, Instant.now());
		if (!queue.isEmpty())
		{
			wakeOverlay();
		}
		riskToast(next);
		SwingUtilities.invokeLater(() -> showPanel(next));
	}

	private void riskToast(RewardsState s)
	{
		LocalDate today = LocalDate.now();
		if (!riskToastDue(s, LocalTime.now(), today, riskToastDay))
		{
			return;
		}
		riskToastDay = today;
		CelebrationOverlay shown = overlay;
		if (shown != null && !"off".equals(mode()))
		{
			shown.toast(CelebrationText.atRiskToast(s));
		}
	}

	static boolean riskToastDue(RewardsState s, LocalTime time, LocalDate today, LocalDate shownOn)
	{
		return s.atRisk && s.streakReminder && time.getHour() >= RISK_HOUR && !today.equals(shownOn);
	}

	private void forgetAccount()
	{
		odds = null;
		leagueBoard = null;
		leagueAt = 0;
		friendsBoard = null;
		friendsAt = 0;
		fuelKey = null;
	}

	private void gated()
	{
		if (!running)
		{
			return;
		}
		forgetAccount();
		current = null;
		heldVersion = -1;
		if (chip != null)
		{
			chip.state(null);
		}
		hidePanel();
	}

	private void unlinked()
	{
		if (!running)
		{
			return;
		}
		forgetAccount();
		current = null;
		heldVersion = -1;
		if (chip != null)
		{
			chip.state(null);
		}
		SwingUtilities.invokeLater(() ->
		{
			if (!running || current != null)
			{
				return;
			}
			removePanel();
			RewardsSection summary = section();
			if (!summary.isTeaser())
			{
				summary.teaser();
			}
		});
	}

	private void wakeOverlay()
	{
		CelebrationOverlay shown = overlay;
		if (shown != null)
		{
			shown.wake();
		}
		synchronized (timers)
		{
			if (release != null)
			{
				release.cancel(false);
				release = null;
			}
		}
	}

	private void showPanel(RewardsState s)
	{
		if (!running)
		{
			return;
		}
		section().show(s);
		RewardsPanel shown = panel;
		if (shown == null && !CasinoAtlas.get().usable("core"))
		{
			CasinoAtlas.get().loadAsync("core");
			return;
		}
		if (shown == null)
		{
			shown = new RewardsPanel(new Actions());
			panel = shown;
			NavigationButton made = NavigationButton.builder()
				.tooltip("Microbot Rewards")
				.icon(icon())
				.priority(2)
				.panel(shown)
				.build();
			button = made;
			clientToolbar.addNavigation(made);
		}
		shown.show(s);
	}

	private RewardsSection section()
	{
		RewardsSection summary = section;
		if (summary == null)
		{
			summary = new RewardsSection(this::openFromCloud, this::turnOn, deviceLinkFlow::start);
			section = summary;
			cloudPanel.get().setRewards(summary);
		}
		return summary;
	}

	private void openPanel()
	{
		NavigationButton shown = button;
		if (shown != null)
		{
			clientToolbar.openPanel(shown);
		}
	}

	private void openFromCloud()
	{
		NavigationButton shown = button;
		if (shown != null)
		{
			clientToolbar.openPanel(shown);
		}
		new Actions().checkin();
	}

	private void hidePanel()
	{
		SwingUtilities.invokeLater(() ->
		{
			removePanel();
			RewardsSection summary = section;
			if (summary != null && !summary.isOff())
			{
				section = null;
				cloudPanel.get().setRewards(null);
			}
		});
	}

	private void removePanel()
	{
		NavigationButton shown = button;
		button = null;
		if (shown != null)
		{
			clientToolbar.removeNavigation(shown);
		}
		RewardsPanel old = panel;
		panel = null;
		if (old != null)
		{
			old.stop();
		}
	}

	private boolean panelShowing()
	{
		RewardsPanel shown = panel;
		return shown != null && shown.isShowing();
	}

	private void note(String text)
	{
		RewardsPanel shown = panel;
		if (shown != null)
		{
			SwingUtilities.invokeLater(() -> shown.note(text));
		}
	}

	static BufferedImage icon()
	{
		BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		CasinoDraw.quality(g);
		CasinoAtlas.Sprite flame = CasinoAtlas.get().meta("flame.blaze.s");
		double k = flame == null ? 1 : 16.0 / Math.max(flame.boxW, flame.boxH);
		CasinoAtlas.get().draw(g, "flame.blaze.s", 8, 8, k);
		g.dispose();
		return image;
	}

	private String mode()
	{
		RewardsState s = current;
		return CelebrationQueue.strictest(s == null ? "full" : s.celebrations, localMode().wire);
	}

	private void ack(List<String> ids)
	{
		if (ids.isEmpty())
		{
			return;
		}
		run(() ->
		{
			try
			{
				api.ack(ids);
			}
			catch (IOException e)
			{
				log.debug("Could not acknowledge celebrations: {}", e.getMessage());
			}
		});
	}

	CelebrationOverlay.Host overlayHost()
	{
		return new Host();
	}

	private final class Host implements CelebrationOverlay.Host
	{
		@Override
		public boolean focused()
		{
			return clientUI.isFocused();
		}

		@Override
		public boolean canvasShowing()
		{
			Canvas canvas = client.getCanvas();
			return canvas != null && canvas.isShowing();
		}

		@Override
		public boolean scriptRunning()
		{
			return RewardsPlugin.this.scriptRunning();
		}

		@Override
		public boolean lowCpu()
		{
			return false;
		}

		@Override
		public String mode()
		{
			return RewardsPlugin.this.mode();
		}


		@Override
		public RewardsState state()
		{
			return current;
		}

		@Override
		public Instant now()
		{
			return Instant.now();
		}

		@Override
		public void started(Celebration celebration, CelebrationQueue.Show show)
		{
			if (show == CelebrationQueue.Show.FULL && configBool(RewardsConfig.SOUND, false))
			{
				CasinoSound.play(celebration);
			}
		}

		@Override
		public void finished(Celebration celebration, CelebrationQueue.Show show)
		{
			if (CasinoScene.FRIEND_QUEST.equals(celebration.kind))
			{
				friendsAt = 0;
			}
			if (!celebration.local)
			{
				List<String> ids = new ArrayList<>();
				ids.add(celebration.id);
				ack(ids);
			}
		}

		@Override
		public void collapsed(List<Celebration> celebrations)
		{
			List<String> ids = new ArrayList<>();
			for (Celebration c : celebrations)
			{
				ids.add(c.id);
			}
			ack(ids);
		}

		@Override
		public void idle()
		{
			ScheduledExecutorService ex = executor;
			if (ex == null)
			{
				return;
			}
			synchronized (timers)
			{
				try
				{
					if (release != null)
					{
						release.cancel(false);
					}
					CelebrationOverlay shown = overlay;
					release = shown == null ? null : ex.schedule(() -> shown.release(!artInUse()), RELEASE_SECONDS, TimeUnit.SECONDS);
					Instant due = queue.nextDue();
					if (wake != null)
					{
						wake.cancel(false);
						wake = null;
					}
					if (due != null && shown != null)
					{
						long delay = Math.max(1, due.toEpochMilli() - System.currentTimeMillis());
						wake = ex.schedule(shown::wake, delay, TimeUnit.MILLISECONDS);
					}
				}
				catch (java.util.concurrent.RejectedExecutionException e)
				{
					release = null;
				}
			}
		}
	}

	private final class Actions implements RewardsPanel.Actions
	{
		@Override
		public void checkin()
		{
			run(() ->
			{
				if (api.signedIn() && outbox.checkin(LocalDate.now(), Instant.now(), tz()))
				{
					pollSoon();
				}
			});
		}

		@Override
		public void opened()
		{
			if (running && (System.nanoTime() - polledAt > 30_000_000_000L || leagueAt == 0))
			{
				pollSoon();
			}
		}

		@Override
		public boolean checkedInToday()
		{
			RewardsOutbox box = outbox;
			return box != null && box.checkedIn(LocalDate.now());
		}

		@Override
		public void openChest(String id)
		{
			run(() ->
			{
				String text;
				try
				{
					JsonObject response = api.openChest(id);
					JsonObject chest = RewardsState.object(response, "chest");
					if (chest != null)
					{
						queue.offer(List.of(Celebration.chestOpen(chest)), heldVersion, Instant.now());
						wakeOverlay();
					}
					offer(response);
					text = chest == null ? "" : CelebrationText.chestNote(chest);
				}
				catch (RewardsApi.Failure f)
				{
					text = chestFailure(f.errorCode);
				}
				catch (IOException e)
				{
					text = "Can't reach Microbot right now";
				}
				String shown = text;
				RewardsPanel p = panel;
				if (p != null)
				{
					SwingUtilities.invokeLater(() -> p.chestOpened(shown));
				}
				pollSoon();
			});
		}

		@Override
		public void repair()
		{
			run(() ->
			{
				try
				{
					offer(api.repair());
				}
				catch (RewardsApi.Failure f)
				{
					note("insufficient_prisms".equals(f.errorCode) ? "Not enough Prisms to repair the streak" : "The repair window has closed");
				}
				catch (IOException e)
				{
					note("Can't reach Microbot right now");
				}
				pollSoon();
			});
		}

		@Override
		public void fuel()
		{
			String key = fuelKey == null ? "fuel:" + UUID.randomUUID() : fuelKey;
			fuelKey = key;
			run(() ->
			{
				String text;
				boolean done = false;
				try
				{
					JsonObject response = api.fuel(key);
					fuelKey = null;
					done = true;
					text = RewardsState.bool(response, "alreadyFueled", false) ? "You already fuelled the Community quest this week" : "You fuelled the Community quest";
				}
				catch (RewardsApi.Failure f)
				{
					if (f.code >= 400 && f.code < 500 && f.code != 429)
					{
						fuelKey = null;
						done = "limit_reached".equals(f.errorCode);
					}
					text = "insufficient_prisms".equals(f.errorCode) ? "Not enough Prisms to fuel the Community quest" : "limit_reached".equals(f.errorCode) ? "You already fuelled the Community quest this week" : "The Community quest couldn't be fuelled; try again";
				}
				catch (IOException e)
				{
					text = "Can't reach Microbot right now";
				}
				String shown = text;
				boolean fuelled = done;
				RewardsPanel p = panel;
				if (p != null)
				{
					SwingUtilities.invokeLater(() -> p.fuelled(shown, fuelled));
				}
				pollSoon();
			});
		}

		@Override
		public void remindMe()
		{
			reminder("streakReminder");
		}

		@Override
		public void dismissReminder()
		{
			reminder("streakReminderOfferDismissed");
		}

		private void reminder(String key)
		{
			run(() ->
			{
				JsonObject changes = new JsonObject();
				changes.addProperty(key, true);
				boolean saved;
				try
				{
					api.settings(changes);
					saved = true;
				}
				catch (IOException e)
				{
					saved = false;
				}
				boolean ok = saved;
				RewardsPanel p = panel;
				if (p != null)
				{
					SwingUtilities.invokeLater(() -> p.reminderSaved(ok));
				}
				pollSoon();
			});
		}

		@Override
		public void openHub()
		{
			LinkBrowser.browse(System.getProperty(HUB_PROPERTY, HUB));
		}

		@Override
		public void odds(Consumer<JsonObject> done)
		{
			JsonObject have = odds;
			if (have != null)
			{
				done.accept(have);
				return;
			}
			boolean started = run(() ->
			{
				JsonObject got = null;
				try
				{
					RewardsApi client = api;
					JsonObject answer = client == null ? null : client.odds();
					if (answer != null && RewardsState.bool(answer, "enabled", true) && answer.has("tiers"))
					{
						got = answer;
						odds = answer;
					}
				}
				catch (IOException | RuntimeException e)
				{
					log.debug("Could not read the drop rates: {}", e.getMessage());
				}
				finally
				{
					JsonObject shown = got;
					SwingUtilities.invokeLater(() -> done.accept(shown));
				}
			});
			if (!started)
			{
				SwingUtilities.invokeLater(() -> done.accept(null));
			}
		}

		@Override
		public void celebrations(RewardsConfig.Celebrations mode)
		{
			configManager.setConfiguration(RewardsConfig.GROUP, RewardsConfig.CELEBRATIONS, mode.name());
		}

		@Override
		public RewardsConfig.Celebrations celebrations()
		{
			return localMode();
		}

		@Override
		public void sound(boolean on)
		{
			configManager.setConfiguration(RewardsConfig.GROUP, RewardsConfig.SOUND, String.valueOf(on));
		}

		@Override
		public boolean sound()
		{
			return configBool(RewardsConfig.SOUND, false);
		}

		@Override
		public void chip(boolean on)
		{
			configManager.setConfiguration(RewardsConfig.GROUP, RewardsConfig.OVERLAY, String.valueOf(on));
		}

		@Override
		public boolean chip()
		{
			return configBool(RewardsConfig.OVERLAY, false);
		}

		@Override
		public boolean lowCpu()
		{
			return false;
		}

		@Override
		public void turnOff()
		{
			configManager.setConfiguration(RewardsConfig.GROUP, RewardsConfig.ENABLED, "false");
		}
	}

	static final class OverlayClicks extends MouseAdapter
	{
		private final Supplier<CelebrationOverlay> overlay;
		private boolean swallowing;

		OverlayClicks(Supplier<CelebrationOverlay> overlay)
		{
			this.overlay = overlay;
		}

		@Override
		public MouseEvent mousePressed(MouseEvent e)
		{
			CelebrationOverlay shown = overlay.get();
			swallowing = shown != null && shown.working() && shown.press(e.getX(), e.getY());
			if (swallowing)
			{
				e.consume();
			}
			return e;
		}

		@Override
		public MouseEvent mouseReleased(MouseEvent e)
		{
			if (swallowing)
			{
				e.consume();
			}
			return e;
		}

		@Override
		public MouseEvent mouseClicked(MouseEvent e)
		{
			if (swallowing)
			{
				swallowing = false;
				e.consume();
			}
			return e;
		}
	}

	static String chestFailure(String code)
	{
		if ("expired".equals(code))
		{
			return "That chest expired";
		}
		if ("not_found".equals(code))
		{
			return "That chest is already gone";
		}
		if ("not_available".equals(code))
		{
			return "Chests can't be opened yet";
		}
		return "The chest didn't open; try again";
	}
}
