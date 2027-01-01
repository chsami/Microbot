package net.runelite.client.plugins.microbot;

import ch.qos.logback.classic.LoggerContext;
import com.google.inject.Provides;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.*;
import net.runelite.api.events.*;
import net.runelite.api.gameval.InventoryID;
import net.runelite.client.RuneLite;
import net.runelite.client.RuneLiteProperties;
import net.runelite.client.chat.ChatColorType;
import net.runelite.client.chat.ChatMessageBuilder;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.chat.QueuedMessage;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ClientShutdown;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.events.OverlayMenuClicked;
import net.runelite.client.events.PluginChanged;
import net.runelite.client.events.RuneScapeProfileChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.plugins.microbot.accountselector.TerminalLogoutHold;
import net.runelite.client.plugins.microbot.alerts.ClientAlertReporter;
import net.runelite.client.plugins.microbot.externalplugins.PluginResources;
import net.runelite.client.plugins.microbot.bans.BanTelemetry;
import net.runelite.client.plugins.microbot.alerts.DashboardSync;
import net.runelite.client.plugins.microbot.alerts.DeviceLinkFlow;
import net.runelite.client.plugins.microbot.diagnostics.BugReportTracker;
import net.runelite.client.plugins.microbot.diagnostics.FlightRecorder;
import net.runelite.client.plugins.microbot.diagnostics.ScriptErrorReporter;
import net.runelite.client.plugins.microbot.pouch.PouchOverlay;
import net.runelite.client.plugins.microbot.ui.MicrobotPluginConfigurationDescriptor;
import net.runelite.client.plugins.microbot.ui.MicrobotPluginListPanel;
import net.runelite.client.plugins.microbot.ui.MicrobotHelpMenu;
import net.runelite.client.plugins.microbot.ui.MicrobotTopLevelConfigPanel;
import net.runelite.client.plugins.microbot.ui.MicrobotTour;
import net.runelite.client.plugins.microbot.util.bank.Rs2Bank;
import net.runelite.client.plugins.microbot.util.death.Rs2Death;
import net.runelite.client.plugins.microbot.util.equipment.Rs2Equipment;
import net.runelite.client.plugins.microbot.util.huntkit.Rs2HuntKit;
import net.runelite.client.plugins.microbot.util.inventory.Rs2Gembag;
import net.runelite.client.plugins.microbot.util.inventory.Rs2Inventory;
import net.runelite.client.plugins.microbot.util.input.CanvasInputListener;
import net.runelite.client.plugins.microbot.util.input.InputArbiter;
import net.runelite.client.plugins.microbot.util.inventory.Rs2RunePouch;
import net.runelite.client.plugins.microbot.util.overlay.GembagOverlay;
import net.runelite.client.plugins.microbot.util.player.Rs2Player;
import net.runelite.client.plugins.microbot.util.reflection.Rs2Reflection;
import net.runelite.client.plugins.microbot.util.walker.Rs2Walker;
import net.runelite.client.plugins.microbot.util.walker.recovery.CantReachTargetRecovery;
import net.runelite.client.plugins.microbot.util.leaguetransport.Rs2LeaguesTransport;
import net.runelite.client.plugins.microbot.util.leaguetransport.SeasonalTransportHandlers;
import net.runelite.client.plugins.microbot.api.boat.Rs2BoatCache;
import net.runelite.client.plugins.microbot.util.shop.Rs2Shop;
import net.runelite.client.plugins.microbot.util.tabs.Rs2Tab;
import net.runelite.client.plugins.microbot.util.widget.Rs2Widget;
import net.runelite.client.plugins.microbot.util.security.HopBudget;
import net.runelite.client.plugins.microbot.util.security.LoginFinisher;
import net.runelite.client.plugins.microbot.util.security.LoginManager;
import net.runelite.client.plugins.microbot.util.security.MembershipRecorder;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.ui.overlay.OverlayMenuEntry;
import net.runelite.client.util.ClientLogFile;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.ResetResistantAttachment;

import org.slf4j.LoggerFactory;

import javax.inject.Inject;
import javax.inject.Provider;
import javax.inject.Singleton;
import javax.swing.*;
import java.awt.AWTException;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ScheduledExecutorService;
@PluginDescriptor(
	name = PluginDescriptor.Default + "Microbot",
	description = "Microbot",
	tags = {"main", "microbot", "parent"},
	alwaysOn = true,
	hidden = true,
	priority = true
)
@Slf4j
public class MicrobotPlugin extends Plugin
{
	/**
	 * Max age of {@code lastTransportAttempt} for attributing locked-region chat to a click.
	 * Canonical value is {@link Rs2LeaguesTransport#LEAGUES_LOCK_CHAT_MAX_ATTEMPT_AGE_MS}; kept here for script compatibility.
	 *
	 * @apiNote Treat as stable external API: renames or semantic changes break scripts — note in changelog when modifying.
	 */
	public static final long LEAGUES_LOCK_CHAT_MAX_ATTEMPT_AGE_MS = Rs2LeaguesTransport.LEAGUES_LOCK_CHAT_MAX_ATTEMPT_AGE_MS;
	private static final String HWID_SPOOF_PROPERTY = "microbot.hwid.spoof";
	private EnumSet<WorldType> lastWorldTypeProfile = null;
	private final HwidSpoofCheck hwidSpoofCheck = new HwidSpoofCheck();

	@Inject
	private Provider<MicrobotPluginListPanel> pluginListPanelProvider;

	@Inject
	private ChatMessageManager chatMessageManager;

	@Inject
	private Provider<MicrobotTopLevelConfigPanel> topLevelConfigPanelProvider;

	@Inject
	private ClientToolbar clientToolbar;

	@Inject
	private ConfigManager configManager;

	@Inject
	private MicrobotConfig microbotConfig;

	@Inject
	private ScheduledExecutorService executor;

	private final MembershipRecorder membershipRecorder = new MembershipRecorder(() -> this.eventBus.post(new MembershipRecorder.MembershipSaved()));

	private MicrobotTopLevelConfigPanel topLevelConfigPanel;

	private NavigationButton navButton;
	private InputSelector inputSelector;
	private static final int INPUT_SYNC_MS = 2000;
	private Timer inputSyncTimer;
	private boolean anyScriptRunning;

	@Provides
	@Singleton
	MicrobotConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(MicrobotConfig.class);
	}

	@Inject
	private OverlayManager overlayManager;
	@Inject
	private MicrobotOverlay microbotOverlay;
	@Inject
	private InputPauseOverlay inputPauseOverlay;
	@Inject
	private GembagOverlay gembagOverlay;
	@Inject
	private PouchOverlay pouchOverlay;
	@Inject
	private EventBus eventBus;
	private GameChatAppender gameChatAppender;
	private ResetResistantAttachment gameChatAttachment;
	private ResetResistantAttachment scriptErrorAttachment;

	@Inject
	private MicrobotVersionChecker microbotVersionChecker;

	@Inject
	private ScriptErrorReporter scriptErrorReporter;

	@Inject
	private FlightRecorder flightRecorder;

	@Inject
	private ClientAlertReporter clientAlertReporter;

	@Inject
	private BanTelemetry banTelemetry;

	@Inject
	private DashboardSync dashboardSync;

	@Inject
	private TerminalLogoutHold terminalLogoutHold;

	@Inject
	private DeviceLinkFlow deviceLinkFlow;

	@Inject
	private MicrobotHelpMenu helpMenu;

	@Inject
	private BugReportTracker bugReportTracker;

	@Inject
	private MicrobotTour tour;
	
	// Widget change tracking for overlay cache invalidation
	private volatile boolean widgetLayoutChanged = false;
	private Rectangle lastCheckedBounds = null;
	private boolean lastOverlapResult = false;
	/**
	 * Initializes the cache system and registers all caches with the EventBus.
	 * Cache loading from configuration will happen later during game events.
	 */
	@Override
	protected void startUp() throws AWTException
	{
		log.info("Microbot: {} - {}", RuneLiteProperties.getMicrobotVersion(), RuneLiteProperties.getMicrobotCommit());
		log.info("JVM: {} {}", System.getProperty("java.vendor"), System.getProperty("java.runtime.version"));

		microbotVersionChecker.checkForUpdate();

		gameChatAppender = new GameChatAppender();
		gameChatAppender.setName("GAME_CHAT");

		System.setProperty(HWID_SPOOF_PROPERTY, Boolean.toString(microbotConfig.spoofDeviceId()));

		// Set pattern based on new configuration
		String pattern = microbotConfig.getGameChatLogPattern().getPattern();
		gameChatAppender.setPattern(pattern);

		final LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
		gameChatAttachment = gameChatAppender.install(context, microbotConfig::enableGameChatLogging);
		scriptErrorAttachment = scriptErrorReporter.install(context);
		flightRecorder.start();
		eventBus.register(clientAlertReporter);
		clientAlertReporter.start();
		eventBus.register(banTelemetry);
		banTelemetry.start();
		eventBus.register(dashboardSync);
		dashboardSync.start();
		eventBus.register(deviceLinkFlow);
		eventBus.register(terminalLogoutHold);

		// Initialize the cached configuration in GameChatAppender
		GameChatAppender.updateConfiguration(
			microbotConfig.enableGameChatLogging(),
			microbotConfig.getGameChatLogLevel().getLevel(),
			microbotConfig.onlyMicrobotLogging()
		);

		Microbot.pauseAllScripts.set(false);
		InputArbiter.setDisabled(microbotConfig.disableInputYielding());
		InputArbiter.setMotionThresholdPx(microbotConfig.inputMotionThresholdPx());
		InputArbiter.setIdleResumeMs(microbotConfig.inputIdleResumeMs());
		applyHopBudgetConfig();
		executor.execute(() -> HopBudget.getInstance().persistTo(
				new File(RuneLite.RUNELITE_DIR, HopBudget.FILE_NAME).toPath(), HopBudget.networkKey()));
		CanvasInputListener.attach();
		applyMovementConfig();
		Microbot.getBlockingEventManager().start();

		MicrobotPluginListPanel pluginListPanel = pluginListPanelProvider.get();
		pluginListPanel.addFakePlugin(new MicrobotPluginConfigurationDescriptor(
			"Microbot", "Microbot client settings",
			new String[]{"client"},
			microbotConfig, configManager.getConfigDescriptor(microbotConfig)
		));
		pluginListPanel.rebuildPluginList();

		topLevelConfigPanel = topLevelConfigPanelProvider.get();

		final BufferedImage icon = ImageUtil.loadImageResource(getClass(), "microbot_config_icon_lg.png");

		navButton = NavigationButton.builder()
			.tooltip("Community Plugins")
			.icon(icon)
			.priority(0)
			.panel(topLevelConfigPanel)
			.build();

		clientToolbar.addNavigation(navButton);

		inputSelector = new InputSelector(clientToolbar);
		syncInputToScripts(); // scripts that were started before this plugin was listening
		// Events miss a script whose loop died with its plugin still on, and a stop whose shutDown() threw.
		inputSyncTimer = new Timer(INPUT_SYNC_MS, e -> syncInputToScripts());
		inputSyncTimer.start();
		helpMenu.install();
		bugReportTracker.start();
		eventBus.register(tour);
		tour.install(navButton);

		Microbot.getPouchScript().startUp();

		Rs2Walker.setSeasonalTransportHandlers(SeasonalTransportHandlers.defaultHandlerList());

		if (overlayManager != null)
		{
			overlayManager.add(microbotOverlay);
			overlayManager.add(inputPauseOverlay);
			overlayManager.add(gembagOverlay);
			overlayManager.add(pouchOverlay);
		}

	}

	protected void shutDown()
	{
		if (inputSelector != null) inputSelector.shutDown();
		CanvasInputListener.detach();
		overlayManager.remove(microbotOverlay);
		overlayManager.remove(inputPauseOverlay);
		overlayManager.remove(gembagOverlay);
		overlayManager.remove(pouchOverlay);
		clientToolbar.removeNavigation(navButton);
		eventBus.unregister(tour);
		tour.uninstall();
		helpMenu.uninstall();
		bugReportTracker.stop();
		gameChatAttachment.remove();
		scriptErrorAttachment.remove();
		flightRecorder.stop();
		eventBus.unregister(clientAlertReporter);
		clientAlertReporter.stop();
		eventBus.unregister(banTelemetry);
		banTelemetry.stop();
		eventBus.unregister(dashboardSync);
		dashboardSync.stop();
		eventBus.unregister(deviceLinkFlow);
		eventBus.unregister(terminalLogoutHold);
		deviceLinkFlow.stop();
		microbotVersionChecker.shutdown();
		if (inputSyncTimer != null)
		{
			inputSyncTimer.stop();
		}
	}

	@Subscribe
	public void onPluginChanged(PluginChanged event)
	{
		syncInputToScripts();
	}

	// a plugin that was already on starting (or restarting) a script: no PluginChanged for that
	@Subscribe
	public void onScriptStarted(ScriptStarted event)
	{
		syncInputToScripts();
	}

	// With the setting off this reports "none running", so input it turned off earlier comes back.
	// Read on the EDT, where plugins start and stop, so a queued older reading can never land after a newer one.
	private void syncInputToScripts()
	{
		SwingUtilities.invokeLater(() ->
		{
			if (inputSelector == null)
			{
				return;
			}
			PluginManager pluginManager = Microbot.getPluginManager();
			boolean running = pluginManager.getPlugins().stream()
				.anyMatch(plugin -> pluginManager.isActive(plugin) && isVisible(plugin)
					&& PluginResources.hasRunningScript(plugin.getClass().getClassLoader()));
			endMovementOverrides(running);
			inputSelector.scriptsRunning(microbotConfig.disableInputWhileRunning() && running);
		});
	}

	void endMovementOverrides(boolean running)
	{
		if (anyScriptRunning && !running)
		{
			applyMovementConfig();
		}
		anyScriptRunning = running;
	}

	private void applyMovementConfig()
	{
		Microbot.enableAutoRunOn = microbotConfig.enableAutoRunOn();
		Microbot.useStaminaPotsIfNeeded = microbotConfig.useStaminaPotsIfNeeded();
	}

	// Only Hub and side-loaded jars register Scripts, so this needs no isExternal flag; hidden plugins never count.
	private static boolean isVisible(Plugin plugin)
	{
		PluginDescriptor descriptor = plugin.getClass().getAnnotation(PluginDescriptor.class);
		return descriptor != null && !descriptor.hidden();
	}

	@Subscribe
	public void onStatChanged(StatChanged statChanged)
	{
		Microbot.setIsGainingExp(true);
	}

	@Subscribe
	public void onRuneScapeProfileChanged(RuneScapeProfileChanged event)
	{
		Rs2Bank.invalidateBankMirrorCache(null);
		Rs2Bank.restoreBankMirrorCache();
		String newProfile = event.getNewProfile();
		String oldProfile = event.getPreviousProfile();
		if ((newProfile != null && !newProfile.isEmpty()) &&
			(oldProfile == null || oldProfile.isEmpty() || !newProfile.equals(oldProfile))
		)
		{
			log.info("\nReceived RuneScape profile change event from '{}' to '{}'", oldProfile, newProfile);
		}
		
	}

	@Subscribe
	public void onItemContainerChanged(ItemContainerChanged event)
	{
		Microbot.getPouchScript().onItemContainerChanged(event);
		if (event.getContainerId() == InventoryID.INV)
		{
			Rs2Inventory.storeInventoryItemsInMemory(event);
		}
		else if (event.getContainerId() == InventoryID.WORN)
		{
			Rs2Equipment.storeEquipmentItemsInMemory(event);
		}
		else if (event.getContainerId() == InventoryID.BANK)
		{
			Rs2Bank.updateLocalBank(event);
		}
		else if (event.getContainerId() == InventoryID.HUNTSMANS_KIT)
		{
			Rs2HuntKit.updateLocalKit(event);
		}
		else if (Arrays.stream(getShopContainerIds()).anyMatch(sid -> Objects.equals(event.getContainerId(), sid))) {
			Rs2Shop.storeShopItemsInMemory(event, event.getContainerId());
		}
	}

	/**
	 * Retrieves all currently open container IDs from {@link InventoryID}
	 * and excludes specific container IDs.
	 *
	 * @return an array of open container IDs excluding the specified excluded IDs
	 */
	private int[] getShopContainerIds()
	{
		Field[] fields = InventoryID.class.getFields();
		List<Integer> openContainerIds = new ArrayList<>();
		int[] excludedIds = { 90, 93, 94, 95 };

		for (Field field : fields)
		{
			if (field.getType() != int.class)
				continue;

			try
			{
				int containerId = field.getInt(null);
				ItemContainer container = Microbot.getClient().getItemContainer(containerId);
				
				if (container != null && container.getItems() != null && container.getItems().length > 0) {
					boolean hasItems = Arrays.stream(container.getItems())
						.anyMatch(item -> item != null && item.getId() != -1);
						
					if (hasItems && Arrays.stream(excludedIds).noneMatch(excludedId -> excludedId == containerId)) {
						openContainerIds.add(containerId);
					}
				}
			}
			catch (IllegalAccessException e)
            {
                log.error("Failed to access field: {}", field.getName(), e);
            }
		}
		return openContainerIds.stream().mapToInt(Integer::intValue).toArray();
	}



	@Subscribe
	public void onGameStateChanged(GameStateChanged gameStateChanged)
	{
	   LoginManager.onGameStateEvent(gameStateChanged.getGameState());
	   if (isLoginServerRequest(LoginManager.getLastKnownGameState(), gameStateChanged.getGameState()))
	   {
		   executor.execute(() -> HopBudget.getInstance().recordHop());
	   }
	   if (gameStateChanged.getGameState() == GameState.LOGGED_IN)
	   {
		   // Region-based login detection logic
		   final Client client = Microbot.getClient();
		   if (client != null) {
				EnumSet<WorldType> worldTypeProfile = normalizeWorldTypesForProfileComparison(client.getWorldType());
				if (lastWorldTypeProfile != null && !lastWorldTypeProfile.equals(worldTypeProfile))
				{
					Rs2Bank.invalidateBankMirrorCache("world-type-profile-transition");
				}
				lastWorldTypeProfile = worldTypeProfile;
				int[] currentRegions = client.getTopLevelWorldView().getMapRegions();
				boolean wasLoggedIn = LoginManager.getLastKnownGameState() == GameState.LOGGED_IN;
				if (!wasLoggedIn) {
					LoginManager.markLoggedIn();
					Rs2RunePouch.fullUpdate();
				}
				if (currentRegions != null) {
					Microbot.setLastKnownRegions(currentRegions.clone());
				}
		   }
		   hwidSpoofCheck.loggedIn(microbotConfig.spoofDeviceId()).ifPresent(this::reportHwidSpoofProblem);
	   }
	   if (gameStateChanged.getGameState() == GameState.LOGIN_SCREEN || gameStateChanged.getGameState() == GameState.HOPPING)
	   {
		   hwidSpoofCheck.loginStarted();
	   }
	   if (gameStateChanged.getGameState() == GameState.LOGIN_SCREEN)
	   {
		   membershipRecorder.reset();
	   }
	   if (gameStateChanged.getGameState() == GameState.HOPPING || gameStateChanged.getGameState() == GameState.LOGIN_SCREEN || gameStateChanged.getGameState() == GameState.CONNECTION_LOST)
	   {
		   // Clear all cache states when logging out through Rs2CacheManager
		   //Rs2CacheManager.emptyCacheState(); // should not be nessary here, handled in ClientShutdown event,
		   // and we also handle correct cache loading in onRuneScapeProfileChanged event
		   LoginManager.markLoggedOut(gameStateChanged.getGameState(), executor);
		   Microbot.setLastKnownRegions(null);
		   Rs2LeaguesTransport.onLogout();
		   CantReachTargetRecovery.reset();
	   }
	   if (gameStateChanged.getGameState() == GameState.LOGIN_SCREEN_AUTHENTICATOR)
	   {
		   // The authenticator screen answers a submitted login.
		   LoginManager.markLoggedOut(GameState.LOGIN_SCREEN_AUTHENTICATOR, executor);
	   }
	   if (gameStateChanged.getGameState() == GameState.LOGIN_SCREEN)
	   {
		   Rs2Bank.onLoginScreen();
	   }
	   LoginFinisher.onGameState(gameStateChanged.getGameState(), LoginManager.getLastKnownGameState(),
		   microbotConfig.dismissWelcomeAfterManualLogin());
	   // update last known game state to track login/logout transitions
	   LoginManager.setLastKnownGameState(gameStateChanged.getGameState());
	}

	private void reportHwidSpoofProblem(HwidSpoofCheck.Problem problem)
	{
		log.info(problem.logMessage());
		problem.chatMessage().ifPresent(message -> chatMessageManager.queue(QueuedMessage.builder()
			.type(ChatMessageType.CONSOLE)
			.runeLiteFormattedMessage(new ChatMessageBuilder()
				.append(ChatColorType.HIGHLIGHT)
				.append(message)
				.build())
			.build()));
	}

	static boolean isLoginServerRequest(GameState previous, GameState next)
	{
		if (next == GameState.HOPPING)
		{
			return previous != GameState.HOPPING;
		}
		return next == GameState.LOGGING_IN
				&& previous != GameState.HOPPING
				&& previous != GameState.LOGGING_IN;
	}

	private void applyHopBudgetConfig()
	{
		HopBudget.getInstance().configure(
				microbotConfig.enableHopLimit(),
				microbotConfig.hopLimitCapacity(),
				microbotConfig.hopLimitRefillPerHour(),
				microbotConfig.hopLimitReserve());
	}

	private static EnumSet<WorldType> normalizeWorldTypesForProfileComparison(EnumSet<WorldType> rawTypes)
	{
		EnumSet<WorldType> normalized = rawTypes == null
				? EnumSet.noneOf(WorldType.class)
				: rawTypes.clone();
		// Profile compare should ignore normal-world and combat-variant flags.
		normalized.remove(WorldType.MEMBERS);
		normalized.remove(WorldType.PVP);
		normalized.remove(WorldType.BOUNTY);
		normalized.remove(WorldType.SKILL_TOTAL);
		normalized.remove(WorldType.HIGH_RISK);
		normalized.remove(WorldType.LAST_MAN_STANDING);
		return normalized;
	}

	@Subscribe
	public void onVarClientIntChanged(VarClientIntChanged event)
	{
		Rs2Tab.onVarClientIntChanged(event);
	}

	@Subscribe
	public void onVarbitChanged(VarbitChanged event)
	{
		Rs2Player.handlePotionTimers(event);
		Rs2Player.handleTeleblockTimer(event);
		Rs2RunePouch.onVarbitChanged(event);
		Rs2Death.onVarbitChanged(event);
	}

	@Subscribe
	public void onAnimationChanged(AnimationChanged event)
	{
		Rs2Player.handleAnimationChanged(event);
	}

	@Subscribe
	public void onActorDeath(ActorDeath event)
	{
		Rs2Death.handleActorDeath(event);
	}

	@Subscribe(priority = 999)
	private void onMenuEntryAdded(MenuEntryAdded event)
	{
		if (ScriptPauseController.isPaused()) return;
		final MenuEntry targetMenu = Microbot.targetMenu;
		if (targetMenu != null && event.getType() != targetMenu.getType().getId())
		{
			Microbot.getClient().getMenu().setMenuEntries(new MenuEntry[]{});
		}

		if (targetMenu != null)
		{
			MenuEntry entry =
				Microbot.getClient().getMenu().createMenuEntry(-1)
                    .setItemId(0)
					.setOption(targetMenu.getOption())
					.setTarget(targetMenu.getTarget())
					.setIdentifier(targetMenu.getIdentifier())
					.setType(targetMenu.getType())
					.setParam0(targetMenu.getParam0())
					.setParam1(targetMenu.getParam1())
                    .setWorldViewId(targetMenu.getWorldViewId())
					.setForceLeftClick(false);

			if (targetMenu.getItemId() > 0)
			{
				try
				{
					Rs2Reflection.setItemId(entry, targetMenu.getItemId());
				}
				catch (IllegalAccessException | InvocationTargetException e)
				{
					log.error(e.getMessage(), e);
				}
			}
			Microbot.getClient().getMenu().setMenuEntries(new MenuEntry[]{entry});
		}
	}

	@Subscribe
	private void onMenuOptionClicked(MenuOptionClicked event)
	{
		Microbot.getPouchScript().onMenuOptionClicked(event);
		Rs2Gembag.onMenuOptionClicked(event);
		Microbot.targetMenu = null;
		CantReachTargetRecovery.menuClicked(event.getMenuAction(), event.getId());
		if (microbotConfig.enableMenuEntryLogging()) log.info(event.getMenuEntry().toString());
	}

	@Subscribe
	private void onChatMessage(ChatMessage event)
	{
		if (event.getType() == ChatMessageType.ENGINE)
		{
			String msg = event.getMessage();
			if (msg != null && msg.equalsIgnoreCase("I can't reach that!"))
			{
				CantReachTargetRecovery.cantReach();
			}
		}
		if (event.getType() == ChatMessageType.GAMEMESSAGE)
		{
			String msg = event.getMessage();
			if (msg != null && containsIgnoreCase(msg, "you can't log into a non-members"))
			{
				Microbot.markNonMembersHopRefused(Rs2Player.getWorldLocation());
			}

			// Leagues: "haven't unlocked access to X area" -> blacklist last transport dest.
			if (msg != null)
			{
				Rs2LeaguesTransport.onLockedRegionGameMessage(msg);
				Rs2Bank.onGameMessage(msg);
			}
		}
		Microbot.getPouchScript().onChatMessage(event);
		Rs2Gembag.onChatMessage(event);
	}

	private static boolean containsIgnoreCase(String haystack, String needle)
	{
		if (haystack == null || needle == null || needle.isEmpty())
		{
			return false;
		}
		int hLen = haystack.length();
		int nLen = needle.length();
		if (nLen > hLen)
		{
			return false;
		}
		for (int i = 0; i <= hLen - nLen; i++)
		{
			if (haystack.regionMatches(true, i, needle, 0, nLen))
			{
				return true;
			}
		}
		return false;
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged ev)
	{
		if (ev.getGroup().equals(MicrobotConfig.configGroup)) {
			switch (ev.getKey()) {
				case MicrobotConfig.keyEnableAutoRunOn:
					Microbot.enableAutoRunOn = microbotConfig.enableAutoRunOn();
					break;
				case MicrobotConfig.keyUseStaminaPotsIfNeeded:
					Microbot.useStaminaPotsIfNeeded = microbotConfig.useStaminaPotsIfNeeded();
					break;
				case MicrobotConfig.keySpoofDeviceId:
					System.setProperty(HWID_SPOOF_PROPERTY, Boolean.toString(microbotConfig.spoofDeviceId()));
					break;
				case MicrobotConfig.keyDisableInputWhileRunning:
					syncInputToScripts();
					break;
				case MicrobotConfig.keyDisableInputYielding:
					InputArbiter.setDisabled(microbotConfig.disableInputYielding());
					break;
				case MicrobotConfig.keyInputMotionThresholdPx:
					InputArbiter.setMotionThresholdPx(microbotConfig.inputMotionThresholdPx());
					break;
				case MicrobotConfig.keyInputIdleResumeMs:
					InputArbiter.setIdleResumeMs(microbotConfig.inputIdleResumeMs());
					break;
				case MicrobotConfig.keyEnableHopLimit:
				case MicrobotConfig.keyHopLimitCapacity:
				case MicrobotConfig.keyHopLimitRefillPerHour:
				case MicrobotConfig.keyHopLimitReserve:
					applyHopBudgetConfig();
					break;
				case MicrobotConfig.keyEnableGameChatLogging:
				case MicrobotConfig.keyGameChatLogPattern:
				case MicrobotConfig.keyGameChatLogLevel:
				case MicrobotConfig.keyOnlyMicrobotLogging:
					// Handle any logging-related configuration changes
					final boolean shouldBeStarted = microbotConfig.enableGameChatLogging();

					// Update the cached configuration in GameChatAppender
					GameChatAppender.updateConfiguration(
							microbotConfig.enableGameChatLogging(),
							microbotConfig.getGameChatLogLevel().getLevel(),
							microbotConfig.onlyMicrobotLogging()
					);

					if (shouldBeStarted) {
						// Update pattern if needed
						String pattern = microbotConfig.getGameChatLogPattern().getPattern();
						gameChatAppender.setPattern(pattern);

						if (!gameChatAppender.isStarted()) {
							gameChatAppender.start();
						}
					} else if (gameChatAppender.isStarted()) {
						gameChatAppender.stop();
					}
					break;
				default:
					break;
			}
		}
		if (ev.getKey().equals("displayPouchCounter"))
		{
			if (Objects.equals(ev.getNewValue(), "true"))
			{
				Microbot.getPouchScript().startUp();
			}
			else
			{
				Microbot.getPouchScript().shutdown();
			}
		}
	}

	@Subscribe
	public void onWidgetLoaded(WidgetLoaded event)
	{
		Rs2RunePouch.onWidgetLoaded(event);
		if (event.getGroupId() == 12)
		{
			Rs2Bank.onBankWidgetLoaded();
		}
		
		// Mark that widget layout has changed for cache invalidation
		widgetLayoutChanged = true;
		log.debug("Widget {} loaded, layout changed", event.getGroupId());
	}

	@Subscribe
	public void onWidgetClosed(WidgetClosed event)
	{
		// Mark that widget layout has changed for cache invalidation
		widgetLayoutChanged = true;
		log.debug("Widget {} closed, layout changed", event.getGroupId());
	}

	@Subscribe
	public void onHitsplatApplied(HitsplatApplied event)
	{
		// Case 1: Hitsplat applied to the local player (indicates someone or something is attacking you)
		if (event.getActor().equals(Microbot.getClient().getLocalPlayer()))
		{
			if (!event.getHitsplat().isOthers())
			{
				Rs2Player.updateCombatTime();
			}
			// Tick stamp only for hitsplats taken by the player, like IdleNotifierPlugin
			if (event.getHitsplat().isMine())
			{
				Rs2Player.recordCombatTick(Microbot.getClient().getTickCount());
			}
		}

		// Case 2: Hitsplat is applied to another player (indicates you are attacking another player)
		else if (event.getActor() instanceof Player)
		{
			if (event.getHitsplat().isMine())
			{
				Rs2Player.updateCombatTime();
			}
		}

		// Case 3: Hitsplat is applied to an NPC (indicates you are attacking an NPC)
		else if (event.getActor() instanceof NPC)
		{
			if (event.getHitsplat().isMine())
			{
				Rs2Player.updateCombatTime();
			}
		}
	}

	@Subscribe
	public void onOverlayMenuClicked(OverlayMenuClicked overlayMenuClicked)
	{
		OverlayMenuEntry overlayMenuEntry = overlayMenuClicked.getEntry();
		if (overlayMenuEntry.getMenuAction() == MenuAction.RUNELITE_OVERLAY_CONFIG)
		{
			Overlay overlay = overlayMenuClicked.getOverlay();
			Plugin plugin = overlay.getPlugin();
			if (plugin == null)
			{
				return;
			}

			// Expand config panel for plugin
			SwingUtilities.invokeLater(() ->
			{
				clientToolbar.openPanel(navButton);
				topLevelConfigPanel.openConfigurationPanel(plugin.getName());
			});
		}
	}

	@Subscribe
	public void onGameTick(GameTick event)
	{
		// Cheap identity check: a stale registration leaves the arbiter deaf with no other symptom.
		CanvasInputListener.attach();

		// Start Leagues teleport calibration ASAP after login (non-blocking; prompts for consent once).
		Rs2LeaguesTransport.tickLeaguesCalibration();

		Player localPlayer = Microbot.getClient().getLocalPlayer();
		if (localPlayer != null)
		{
			scriptErrorReporter.rememberPlayerName(localPlayer.getName());
			ClientLogFile.useAccount(localPlayer.getName());
		}

		membershipRecorder.onGameTick(Microbot.getClient(), configManager, executor);
		LoginFinisher.onGameTick(Microbot.getClient());
	}

	@Subscribe
	public void onClientTick(ClientTick event)
	{
		LoginFinisher.onClientTick(Microbot.getClient());
	}

	@Subscribe(priority = 100)
	private void onClientShutdown(ClientShutdown e)
	{

	}

	/**
	 * Dynamically checks if any visible widget overlaps with the specified bounds
	 * @param overlayBoundsCanvas The bounds to check for widget overlap
	 * @return true if any visible widget overlaps with the specified bounds
	 */
	public boolean hasWidgetOverlapWithBounds(Rectangle overlayBoundsCanvas) {
		if (overlayBoundsCanvas == null || Microbot.getClient() == null) {
			return false;
		}

	   int viewportXOffset = Microbot.getClient().getViewportXOffset();
	   int viewportYOffset = Microbot.getClient().getViewportYOffset();

		// Use cached result if widget layout hasn't changed and bounds are the same
		if (!this.widgetLayoutChanged && overlayBoundsCanvas.equals(this.lastCheckedBounds)) {
			return this.lastOverlapResult;
		}

	   boolean result = Microbot.getClientThread().runOnClientThreadOptional(() -> {
		   try {
			   return Rs2Widget.checkBoundsOverlapWidgetInMainModal(overlayBoundsCanvas, viewportXOffset, viewportYOffset);
		   } catch (Exception e) {
			   log.debug("Error checking widget overlap: {}", e.getMessage());
			   return false;
		   }
	   }).orElse(false);

		// Cache the result
		widgetLayoutChanged = false;
		lastCheckedBounds = new Rectangle(overlayBoundsCanvas);
		lastOverlapResult = result;

		return result;
	}

    @Subscribe
    public void onWorldViewLoaded(WorldViewLoaded event)
    {
        Microbot.getWorldViewIds().add(event.getWorldView().getId());
    }

    @Subscribe
    public void onWorldViewUnloaded(WorldViewUnloaded event)
    {
        Microbot.getWorldViewIds().remove(event.getWorldView().getId());
    }
}
