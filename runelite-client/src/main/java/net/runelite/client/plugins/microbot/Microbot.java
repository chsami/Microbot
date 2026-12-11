package net.runelite.client.plugins.microbot;

import com.google.inject.Injector;
import it.unimi.dsi.fastutil.ints.IntSet;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Point;
import net.runelite.api.*;
import net.runelite.api.annotations.Component;
import net.runelite.api.annotations.Varbit;
import net.runelite.api.annotations.Varp;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.events.ItemContainerChanged;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.VarClientID;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetModalMode;
import net.runelite.client.Notifier;
import net.runelite.client.RuneLite;
import net.runelite.client.RuneLiteDebug;
import net.runelite.client.RuneLiteProperties;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.ProfileManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.game.ItemManager;
import net.runelite.client.game.NPCManager;
import net.runelite.client.game.SpriteManager;
import net.runelite.client.game.WorldService;
import net.runelite.client.input.MouseManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginInstantiationException;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.plugins.loottracker.LootTrackerRecord;
import net.runelite.client.plugins.microbot.configs.SpecialAttackConfigs;
import net.runelite.client.plugins.microbot.pouch.PouchScript;
import net.runelite.client.plugins.microbot.util.bank.Rs2Bank;
import net.runelite.client.plugins.microbot.util.combat.Rs2Combat;
import net.runelite.client.plugins.microbot.util.dialogues.Rs2Dialogue;
import net.runelite.client.plugins.microbot.util.inventory.Rs2ItemModel;
import net.runelite.client.plugins.microbot.util.shop.Rs2Shop;
import net.runelite.client.plugins.microbot.util.item.Rs2ItemManager;
import net.runelite.client.plugins.microbot.util.keyboard.Rs2Keyboard;
import net.runelite.client.plugins.microbot.util.math.Rs2Random;
import net.runelite.client.plugins.microbot.util.menu.NewMenuEntry;
import net.runelite.client.plugins.microbot.util.misc.Rs2UiHelper;
import net.runelite.client.plugins.microbot.util.mouse.Mouse;
import net.runelite.client.plugins.microbot.util.player.Rs2Player;
import net.runelite.client.plugins.microbot.util.mouse.VirtualMouse;
import net.runelite.client.plugins.microbot.util.mouse.naturalmouse.NaturalMouse;
import net.runelite.client.plugins.microbot.api.boat.Rs2BoatCache;
import net.runelite.client.plugins.microbot.util.GameTickBroadcaster;
import net.runelite.client.plugins.microbot.api.npc.Rs2NpcCache;
import net.runelite.client.plugins.microbot.api.player.Rs2PlayerCache;
import net.runelite.client.plugins.microbot.api.playerstate.Rs2PlayerStateCache;
import net.runelite.client.plugins.microbot.api.tileitem.Rs2TileItemCache;
import net.runelite.client.plugins.microbot.api.tileobject.Rs2TileObjectCache;
import net.runelite.client.plugins.microbot.util.security.HopBudget;
import net.runelite.client.plugins.microbot.util.security.LoginManager;
import net.runelite.client.plugins.microbot.util.widget.Rs2Widget;
import net.runelite.client.ui.overlay.infobox.InfoBoxManager;
import net.runelite.client.ui.overlay.tooltip.TooltipManager;
import net.runelite.client.ui.overlay.worldmap.WorldMapOverlay;
import net.runelite.client.ui.overlay.worldmap.WorldMapPointManager;
import net.runelite.client.util.WorldUtil;
import net.runelite.http.api.worlds.World;
import org.slf4j.event.Level;

import javax.inject.Inject;
import javax.swing.Timer;
import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.lang.reflect.Field;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

import static net.runelite.client.plugins.microbot.util.Global.*;

@Slf4j
@NoArgsConstructor
public class Microbot {
    //Version path used to load the client faster when developing by checking version number
    //If the version is the same as the current version we do not download the latest .jar
    //Resulting in a faster startup
    private static final String VERSION_FILE_PATH = "debug_temp_version.txt";
    private static final ScheduledExecutorService xpSchedulor = Executors.newSingleThreadScheduledExecutor();
    @Getter
    private static final SpecialAttackConfigs specialAttackConfigs = new SpecialAttackConfigs();
    public static volatile MenuEntry targetMenu;
    public static boolean isGainingExp = false;
    public static AtomicBoolean pauseAllScripts = new AtomicBoolean(false);
    public static String status = "IDLE";

    // Feature Flags
    public static boolean enableAutoRunOn = true;
    public static boolean useStaminaPotsIfNeeded = true;
    public static int runEnergyThreshold = 1000;
    /**
     * Reactive unreachable-interaction recovery. When the game prints "I can't reach that!"
     * (a shut door or wall between the player and a clicked NPC/object), the next interact call
     * routes through the walker — which opens doors — before re-clicking. ON by default since
     * 2026-08-08: it was off, nothing in the repo enabled it, and the only recovery path in the
     * interaction layer was dead code — every script clicking through a wall stalled silently.
     * Left as a flag so a plugin with its own recovery can opt out.
     */
    public static boolean isCantReachTargetDetectionEnabled = true;

    @Getter
    @Inject
    public static MouseManager mouseManager;
    @Getter
    @Inject
    public static NaturalMouse naturalMouse;
    @Getter
    private static Mouse mouse = new VirtualMouse();
    @Getter
    @Inject
    private static Client client;
    @Getter
    @Inject
    private static ClientThread clientThread;
    @Getter
    @Inject
    private static EventBus eventBus;
    @Getter
    @Inject
    private static WorldMapPointManager worldMapPointManager;
    @Getter
    @Inject
    private static SpriteManager spriteManager;
    @Getter
    @Inject
    private static ItemManager itemManager;
    @Getter
    @Inject
    private static Notifier notifier;
    @Getter
    @Inject
    private static NPCManager npcManager;
    @Getter
    @Inject
    private static ProfileManager profileManager;
    @Getter
    @Inject
    private static ConfigManager configManager;
    @Getter
    @Inject
    private static WorldService worldService;
    @Getter
    @Inject
    private static PluginManager pluginManager;
    @Getter
    @Inject
    private static WorldMapOverlay worldMapOverlay;
    @Getter
    @Inject
    private static InfoBoxManager infoBoxManager;
    @Getter
    @Inject
    private static ChatMessageManager chatMessageManager;
    @Getter
    @Inject
    private static TooltipManager tooltipManager;
    private static ScheduledFuture<?> xpSchedulorFuture;
    private static volatile net.runelite.api.World quickHopTargetWorld;
    private static final int WORLD_SWITCHER_LOAD_TIMEOUT_MS = 5000;
    private static final int WORLD_SWITCHER_REOPEN_INTERVAL_MS = 600;
    private static final int HOP_WAIT_MIN_IDLE_MARGIN_TICKS = 3000;
    private static final int HOP_WAIT_MAX_IDLE_MARGIN_TICKS = 10000;
    /**
     * PouchScript is injected in the main MicrobotPlugin as it's being used in multiple scripts
     */
    @Getter
    @Inject
    private static PouchScript pouchScript;
    /**
     * Tracks the last known map regions for login/region change detection.
     */
    @Getter
    @Setter
    private static int[] lastKnownRegions = null;

    /**
     * Tracks the last GameState for login/region change detection.
     */
    @Getter
    @Setter
    private static GameState lastGameState = null;

    public static boolean cantReachTarget = false;
    public static volatile boolean cantHopWorld = false;
    private static volatile WorldPoint cantHopWorldLocation = null;

    public static int cantReachTargetRetries = 0;

    @Getter
    private static final BlockingEventManager blockingEventManager = new BlockingEventManager();

    @Getter
    private static Rs2ItemManager rs2ItemManager = new Rs2ItemManager();

    @Inject
    @Getter
    private static Rs2PlayerStateCache rs2PlayerStateCache;

    @Inject
    @Getter
    private static Rs2NpcCache rs2NpcCache;

    @Inject
    @Getter
    private static Rs2PlayerCache rs2PlayerCache;

    @Inject
    @Getter
    private static Rs2TileItemCache rs2TileItemCache;

    @Inject
    @Getter
    private static Rs2TileObjectCache rs2TileObjectCache;

    @Inject
    @Getter
    private static Rs2BoatCache rs2BoatCache;

    @Inject
    @Getter
    private static GameTickBroadcaster gameTickBroadcaster;

    @Getter
    private static final Set<Integer> worldViewIds = ConcurrentHashMap.newKeySet();
    /**
     * Get the total runtime of the script
     *
     * @return the {@link Duration} the account has been logged in
     */
    public static Duration getLoginTime() {
        return LoginManager.getLoginDuration();
    }

    /**
     * Checking the Report button will ensure that we are logged in, as there seems to be a small moment in time
     * when at the welcome screen that Rs2Settings.isLevelUpNotificationsEnabled() will return true then turn back to false
     * even if {@code Varbits.DISABLE_LEVEL_UP_INTERFACE} is 1 after clicking play button
     */
    @Component
    private static final int REPORT_BUTTON_COMPONENT_ID = 10616833;

    public static boolean isDebug() {
        return java.lang.management.ManagementFactory.getRuntimeMXBean().
                getInputArguments().toString().contains("-agentlib:jdwp");
    }

    public static boolean isTelemetryDisabled() {
        if (Boolean.getBoolean("microbot.disableTelemetry")) {
            return true;
        }
        try {
            net.runelite.client.config.ConfigManager cm = configManager;
            if (cm == null) return false;
            String value = cm.getConfiguration(MicrobotConfig.configGroup, MicrobotConfig.keyDisableTelemetry);
            return Boolean.parseBoolean(value);
        } catch (Exception ex) {
            return false;
        }
    }

    private static final String INSTALL_SEED_KEY = "installSeed";
    private static volatile Long cachedInstallSeed = null;

    public static long getInstallSeed() {
        Long cached = cachedInstallSeed;
        if (cached != null) return cached;
        synchronized (Microbot.class) {
            if (cachedInstallSeed != null) return cachedInstallSeed;
            long seed = 0L;
            try {
                net.runelite.client.config.ConfigManager cm = configManager;
                if (cm != null) {
                    String stored = cm.getConfiguration(MicrobotConfig.configGroup, INSTALL_SEED_KEY);
                    if (stored != null && !stored.isEmpty()) {
                        try {
                            seed = Long.parseLong(stored);
                        } catch (NumberFormatException ignored) {
                        }
                    }
                    if (seed == 0L) {
                        seed = new java.security.SecureRandom().nextLong();
                        if (seed == 0L) seed = 1L;
                        cm.setConfiguration(MicrobotConfig.configGroup, INSTALL_SEED_KEY, Long.toString(seed));
                    }
                }
            } catch (Exception ignored) {
            }
            if (seed == 0L) {
                seed = new java.security.SecureRandom().nextLong();
                if (seed == 0L) seed = 1L;
            }
            cachedInstallSeed = seed;
            return seed;
        }
    }

    public static int getVarbitValue(@Varbit int varbit) {
        return rs2PlayerStateCache.getVarbitValue(varbit);
    }

    public static int getVarbitPlayerValue(@Varp int varpId) {
        return rs2PlayerStateCache.getVarpValue(varpId);
    }

    public static EnumComposition getEnum(int id) {
        return getClientThread().runOnClientThreadOptional(() -> getClient().getEnum(id)).orElse(null);
    }

    public static StructComposition getStructComposition(int structId) {
        return getClientThread().runOnClientThreadOptional(() -> getClient().getStructComposition(structId)).orElse(null);
    }

    public static List<Integer> getDBTableRows(int table) {
        return getClientThread().runOnClientThreadOptional(() -> getClient().getDBTableRows(table)).orElse(new ArrayList<>());
    }

    public static Object[] getDBTableField(int rowID, int column, int tupleIndex) {
        return getClientThread().runOnClientThreadOptional(() -> getClient().getDBTableField(rowID, column, tupleIndex)).orElse(new Object[]{});
    }

    public static List<Integer> getDBRowsByValue(int table, int column, int tupleIndex, Object value) {
        return getClientThread().runOnClientThreadOptional(() -> getClient().getDBRowsByValue(table, column, tupleIndex, value)).orElse(new ArrayList<>());
    }

    public static void setIsGainingExp(boolean value) {
        isGainingExp = value;
        scheduleIsGainingExp();
    }

    public static void scheduleIsGainingExp() {
        if (xpSchedulorFuture != null && !xpSchedulorFuture.isDone()) {
            xpSchedulorFuture.cancel(true);
        }
        xpSchedulorFuture = xpSchedulor.schedule(() -> {
            isGainingExp = false;
        }, 4000, TimeUnit.MILLISECONDS);
    }

    public static boolean isLoggedIn() {
        return LoginManager.isLoggedIn();
    }

    public static boolean isHopping() {
        if (client == null) {
            return false;
        }
        GameState idx = client.getGameState();
        return idx == GameState.HOPPING;
    }

    /**
     * Attempts to hop to the specified world, handling confirmation dialogs and guarding against unsafe states
     * (interacting player, existing hop, invalid world). Returns {@code true} if a hop is initiated.
     */
    public static boolean hopToWorld(int worldNumber) {
        if (ScriptPauseController.isPaused()) {
            return false;
        }
        final long pauseGeneration = ScriptPauseController.getGeneration();
        if (!Microbot.isLoggedIn()) {
            return false;
        }
        if (Microbot.isHopping()) {
            log.error("Already hopping world");
            return true;
        }
        if (Microbot.getClient().getWorld() != worldNumber) {
            if (isNonMembersHopRefused(worldNumber)) {
                log.error("Can't hop to non-members world {} from a members-only area", worldNumber);
                return false;
            }
            String blocker = Microbot.getClientThread().runOnClientThreadOptional(Microbot::hopBlocker).orElse(null);
            if (blocker != null) {
                log.error(blocker);
                return false;
            }
            if (!awaitHopBudget(worldNumber)) {
                return false;
            }
        }
        final net.runelite.api.World[] target = new net.runelite.api.World[1];
        Optional<Boolean> preparation = Microbot.getClientThread().runOnClientThreadOptional(() -> {
            if (ScriptPauseController.isPaused() || pauseGeneration != ScriptPauseController.getGeneration()) {
                return false;
            }
            String blocker = hopBlocker();
            if (blocker != null) {
                log.error(blocker);
                return false;
            }
            if (quickHopTargetWorld != null || Microbot.getClient().getGameState() != GameState.LOGGED_IN) {
                log.error("Quick hop target world is not null or game state is not logged in");
                return false;
            }
            if (Microbot.getClient().getWorld() == worldNumber) {
                return true;
            }
            WorldService service = Microbot.getWorldService();
            net.runelite.http.api.worlds.WorldResult worlds = service == null ? null : service.getWorlds();
            if (worlds == null) {
                log.error("World list not loaded, cannot hop to world {}", worldNumber);
                return false;
            }
            World newWorld = worlds.findWorld(worldNumber);
            if (newWorld == null) {
                Microbot.getNotifier().notify("Invalid World");
                System.out.println("Tried to hop to an invalid world");
                return false;
            }
            final net.runelite.api.World rsWorld = Microbot.getClient().createWorld();
            if (rsWorld == null) return false;

            quickHopTargetWorld = rsWorld;
            target[0] = rsWorld;
            rsWorld.setActivity(newWorld.getActivity());
            rsWorld.setAddress(newWorld.getAddress());
            rsWorld.setId(newWorld.getId());
            rsWorld.setPlayerCount(newWorld.getPlayers());
            if (newWorld.getRegion() != null) {
                rsWorld.setLocation(newWorld.getRegion().getId());
            }
            rsWorld.setTypes(WorldUtil.toWorldTypes(newWorld.getTypes()));

            return true;
        });
        if (!preparation.isPresent()) {
            Microbot.getClientThread().invokeLater(() -> {
                if (target[0] != null && quickHopTargetWorld == target[0]) {
                    quickHopTargetWorld = null;
                }
            });
        }
        boolean prepared = preparation.orElse(false);
        if (target[0] != null) {
            boolean hopIssued;
            try {
                hopIssued = prepared && hopViaWorldSwitcher(target[0], WORLD_SWITCHER_LOAD_TIMEOUT_MS, pauseGeneration);
            } finally {
                quickHopTargetWorld = null;
            }
            if (prepared && !hopIssued && (ScriptPauseController.isPaused()
                    || pauseGeneration != ScriptPauseController.getGeneration())) {
                return false;
            }
            if (prepared && !hopIssued && !ScriptPauseController.isPaused()
                    && pauseGeneration == ScriptPauseController.getGeneration()) {
                log.warn("World switcher did not load in time, could not hop to world {}", worldNumber);
                return false;
            }
        }
        if (!prepared) {
            if (!ScriptPauseController.isPaused() && pauseGeneration == ScriptPauseController.getGeneration()) {
                log.error("Failed to hop to world {}", worldNumber);
            }
            return false;
        }
        // Wait off the client thread so sleeps actually block. The lambda above runs on
        // the client thread, where Global.sleep / sleepUntil early-return — so any post-hop
        // wait inside it is a no-op and the success check fires before the server has
        // even processed the request. That's the source of "Failed to hop" spam.
        if (Microbot.getClient().getWorld() != worldNumber) {
            sleepUntil(() -> Microbot.isHopping()
                            || Microbot.getClient().getWorld() == worldNumber
                            || Rs2Widget.getWidget(193, 0) != null, 5000);
        }
        boolean hopping = Microbot.isHopping() || Microbot.getClient().getWorld() == worldNumber;
        if (!hopping) {
            Widget confirmRoot = Rs2Widget.getWidget(193, 0);
            if (confirmRoot != null) {
                List<Widget> children = Arrays.stream(confirmRoot.getDynamicChildren()).collect(Collectors.toList());
                Widget switchWorldWidget =
                        sleepUntilNotNull(() -> Rs2Widget.findWidget("Switch world", children, true), 2000);
                if (switchWorldWidget != null && Rs2Widget.clickWidget(switchWorldWidget)) {
                    sleepUntil(() -> Microbot.isHopping()
                                    || Microbot.getClient().getWorld() == worldNumber, 4000);
                    hopping = Microbot.isHopping() || Microbot.getClient().getWorld() == worldNumber;
                }
            }
        }
        if (hopping) {
            // Block until the hop fully lands so callers don't race against HOPPING/LOGIN_SCREEN.
            sleepUntil(() -> Microbot.getClient().getWorld() == worldNumber
                            && Microbot.getClient().getGameState() == GameState.LOGGED_IN, 15000);
        }
        boolean success = Microbot.getClient().getWorld() == worldNumber;
        if (!success) {
            log.error("Failed to hop to world {}", worldNumber);
        }
        return success;
    }

    public static void markNonMembersHopRefused(WorldPoint location) {
        cantHopWorldLocation = location;
        cantHopWorld = true;
    }

    static boolean isNonMembersHopRefused(int worldNumber) {
        if (!cantHopWorld) {
            return false;
        }
        WorldPoint refusedAt = cantHopWorldLocation;
        if (refusedAt == null || !refusedAt.equals(Rs2Player.getWorldLocation())) {
            cantHopWorld = false;
            cantHopWorldLocation = null;
            return false;
        }
        WorldService service = getWorldService();
        net.runelite.http.api.worlds.WorldResult worlds = service == null ? null : service.getWorlds();
        World world = worlds == null ? null : worlds.findWorld(worldNumber);
        return world != null && !world.getTypes().contains(net.runelite.http.api.worlds.WorldType.MEMBERS);
    }

    private static String hopBlocker() {
        if (Rs2Combat.inCombat()) {
            return "Player is in combat, cannot hop worlds";
        }
        if (Rs2Bank.isOpen() || Rs2Shop.isOpen() || Rs2Dialogue.isInDialogue()) {
            return "Blocking widget open (bank/shop/dialogue), cannot hop worlds";
        }
        return null;
    }

    static boolean awaitHopBudget(int worldNumber) {
        HopBudget budget = HopBudget.getInstance();
        if (Microbot.getClient().isClientThread() || SwingUtilities.isEventDispatchThread()) {
            long waitMs = budget.cachedMillisUntilHopAllowed();
            if (waitMs <= 0) {
                return true;
            }
            log.warn("Hop limit reached - not hopping to world {}, next hop allowed in {}s",
                    worldNumber, TimeUnit.MILLISECONDS.toSeconds(waitMs));
            return false;
        }
        long waitMs = budget.millisUntilHopAllowed();
        if (waitMs <= 0) {
            return true;
        }
        log.info("Hop limit reached - waiting {}s before hopping to world {}",
                TimeUnit.MILLISECONDS.toSeconds(waitMs), worldNumber);
        String previousStatus = status;
        int idleMargin = Rs2Random.between(HOP_WAIT_MIN_IDLE_MARGIN_TICKS, HOP_WAIT_MAX_IDLE_MARGIN_TICKS);
        try {
            while (waitMs > 0) {
                if (!isLoggedIn()) {
                    log.info("Logged out while waiting for the hop limit - not hopping to world {}", worldNumber);
                    return false;
                }
                if (shouldPreventIdleLogout(idleMargin)) {
                    Rs2Keyboard.keyPress(KeyEvent.VK_BACK_SPACE);
                    idleMargin = Rs2Random.between(HOP_WAIT_MIN_IDLE_MARGIN_TICKS, HOP_WAIT_MAX_IDLE_MARGIN_TICKS);
                }
                status = "Hop limit - next hop in " + TimeUnit.MILLISECONDS.toSeconds(waitMs + 999) + "s";
                Thread.sleep(Math.min(waitMs, 1000L));
                waitMs = budget.millisUntilHopAllowed();
            }
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } finally {
            status = previousStatus;
        }
    }

    private static boolean shouldPreventIdleLogout(int idleMargin) {
        return Microbot.getClientThread().runOnClientThreadOptional(() -> {
            Client client = Microbot.getClient();
            return Rs2Player.checkIdleLogout(idleMargin)
                    && isNullOrEmpty(client.getVarcStrValue(VarClientID.CHATINPUT))
                    && isNullOrEmpty(client.getVarcStrValue(VarClientID.MESLAYERINPUT));
        }).orElse(false);
    }

    private static boolean isNullOrEmpty(String value) {
        return value == null || value.isEmpty();
    }

    static boolean hopViaWorldSwitcher(net.runelite.api.World rsWorld, int loadTimeoutMs) {
        return hopViaWorldSwitcher(rsWorld, loadTimeoutMs, ScriptPauseController.getGeneration());
    }

    static boolean hopViaWorldSwitcher(net.runelite.api.World rsWorld, int loadTimeoutMs, long pauseGeneration) {
        if (ScriptPauseController.isPaused() || pauseGeneration != ScriptPauseController.getGeneration()) {
            return false;
        }
        if (!isWorldSwitcherLoaded()) {
            boolean readyOrInvalidated = sleepUntil(
                    () -> pauseGeneration != ScriptPauseController.getGeneration() || isWorldSwitcherLoaded(),
                    () -> openWorldSwitcher(pauseGeneration), loadTimeoutMs, WORLD_SWITCHER_REOPEN_INTERVAL_MS);
            if (!readyOrInvalidated || ScriptPauseController.isPaused()
                    || pauseGeneration != ScriptPauseController.getGeneration()) {
                return false;
            }
        }
        return Microbot.getClientThread().runOnClientThreadOptional(() -> {
            if (ScriptPauseController.isPaused()) return false;
            if (pauseGeneration != ScriptPauseController.getGeneration()) return false;
            if (Microbot.getClient().getWidget(InterfaceID.Worldswitcher.BUTTONS) == null) {
                return false;
            }
            Microbot.getClient().hopToWorld(rsWorld);
            return true;
        }).orElse(false);
    }

    private static void openWorldSwitcher(long pauseGeneration) {
        if (ScriptPauseController.isPaused() || pauseGeneration != ScriptPauseController.getGeneration()) {
            return;
        }
        Microbot.getClientThread().runOnClientThreadOptional(() -> {
            if (ScriptPauseController.isPaused()) return false;
            if (pauseGeneration != ScriptPauseController.getGeneration()) return false;
            Microbot.getClient().openWorldHopper();
            return true;
        });
    }

    private static boolean isWorldSwitcherLoaded() {
        return Microbot.getClientThread().runOnClientThreadOptional(
                () -> Microbot.getClient().getWidget(InterfaceID.Worldswitcher.BUTTONS) != null).orElse(false);
    }

    public static String supplyMessage(String supplies) {
        String item = supplies == null ? "required supplies" : supplies.trim();
        item = item.replaceFirst("(?i)^ran out of supplies:\\s*", "")
                .replaceFirst("(?i)^(?:out of|missing|no|not enough|insufficient)\\s+", "")
                .replaceFirst("(?i)\\s+(?:not found|found|missing)(?: (?:in|from) (?:the )?bank)?[.!]?$", "")
                .replaceFirst("(?i)\\s+(?:remaining|in bank)[.!]?$", "")
                .replaceFirst("[.!]+$", "");
        if (item.isEmpty()) item = "required supplies";
        return "Ran out of supplies: " + item;
    }

    public static void showMessage(String message) {
        try {
            Runnable messageRunnable = () ->
            {
                JOptionPane.showConfirmDialog(null, message, "Message",
                        JOptionPane.DEFAULT_OPTION);
            };
            if (SwingUtilities.isEventDispatchThread()) {
                messageRunnable.run();
            } else if (client != null && client.isClientThread()) {
                // Never block the client thread on a modal dialog: the game freezes until someone clicks OK
                // (e.g. AntibanPlugin.onGameTick warning about BreakHandler while the user is away).
                SwingUtilities.invokeLater(messageRunnable);
            } else {
                SwingUtilities.invokeAndWait(messageRunnable);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.debug("Interrupted while displaying message {}", message);
        } catch (Exception ex) {
            log.error("Error displaying message {}:", message, ex);
        }
    }

    public static void showMessage(String message, int disposeTime) {
        try {
            Runnable messageRunnable = () ->
            {
                JOptionPane pane = new JOptionPane(message, JOptionPane.INFORMATION_MESSAGE);
                JDialog dialog = pane.createDialog("Message");
                dialog.setModal(false);
                dialog.setVisible(true);
                Timer timer = new Timer(disposeTime, e -> dialog.dispose());
                timer.setRepeats(false);
                timer.start();

            };
            if (SwingUtilities.isEventDispatchThread()) {
                messageRunnable.run();
            } else {
                SwingUtilities.invokeAndWait(messageRunnable);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            log.debug("Interrupted while displaying message {}", message);
        } catch (Exception ex) {
            log.error("Error displaying message {}:", message, ex);
        }
    }

    public static List<Rs2ItemModel> updateItemContainer(int id, ItemContainerChanged e) {
        if (e.getContainerId() == id) {
            List<Rs2ItemModel> list = new ArrayList<>();
            int i = -1;
            for (Item item : e.getItemContainer().getItems()) {
                if (item == null) {
                    i++;
                    continue;
                }
                i++; //increment before checking if it is a placeholder. This way the index will match the slots in the bank
                ItemComposition composition = Microbot.getItemManager().getItemComposition(item.getId());
                boolean isPlaceholder = composition.getPlaceholderTemplateId() > 0;
                if (isPlaceholder) {
                    continue;
                }

                list.add(new Rs2ItemModel(item, composition, i));
            }
            return list;
        }
        return null;
    }

    @SneakyThrows
    @SuppressWarnings("SpellCheckingInspection")
    private static boolean togglePlugin(Plugin plugin, boolean enable) {
        if (plugin == null) return false;
        if (!enable && getPluginManager().isPluginAlwaysOn(plugin)) return false;
        final AtomicBoolean success = new AtomicBoolean(false);
        Runnable runnable = () -> {
            try {
                getPluginManager().setPluginEnabled(plugin, enable);
                if (enable) {
                    success.set(getPluginManager().startPlugin(plugin));
                    getPluginManager().startPlugins();
                } else {
                    success.set(getPluginManager().stopPlugin(plugin));
                }
            } catch (PluginInstantiationException ex) {
                log.error("Error {}abling plugin ({}):", enable ? "en" : "dis", plugin.getClass().getSimpleName(), ex);
            }
        };

        if (SwingUtilities.isEventDispatchThread()) {
            runnable.run();
        } else {
            // Ensure the runnable is executed on the Event Dispatch Thread
            // This is necessary for Swing components and plugin management
            SwingUtilities.invokeLater(runnable);
        }

        return success.get();
    }

    /**
     * Starts the specified plugin by enabling it and starting all plugins in the plugin manager.
     * This method checks if the provided plugin is non-null before proceeding.
     *
     * @param plugin the plugin to be started.
     */
    public static boolean startPlugin(Plugin plugin) {
        return togglePlugin(plugin, true);
    }

    public static boolean startPlugin(Class<? extends Plugin> clazz) {
        return startPlugin(getPlugin(clazz));
    }

    public static boolean startPlugin(String className) {
        return startPlugin(getPlugin(className));
    }

    /**
     * Retrieves a plugin by its class name from the plugin manager.
     * This method searches through the available plugins and returns the one matching the specified class name.
     *
     * @param className the fully qualified class name of the plugin to retrieve.
     *                  For example: {@code BreakHandlerPlugin.getClass().getName()}.
     * @return the plugin instance matching the specified class name, or {@code null} if no such plugin is found.
     */
    public static Plugin getPlugin(String className) {
        return getPluginManager().getPlugins().stream()
                .filter(plugin -> plugin.getClass().getName().equals(className))
                .findFirst().orElse(null);
    }

    public static <T extends Plugin> T getPlugin(Class<T> clazz) {
        return getPluginManager().getPlugins().stream()
                .filter(plugin -> plugin.getClass() == clazz)
                .map(clazz::cast).findFirst().orElse(null);
    }

    /**
     * Stops the specified plugin using the plugin manager.
     * If the plugin is non-null, this method attempts to stop it and handles any instantiation exceptions.
     *
     * @param plugin the plugin to be stopped.
     */
    public static boolean stopPlugin(Plugin plugin) {
        return togglePlugin(plugin, false);
    }

    public static boolean stopPlugin(Class<? extends Plugin> clazz) {
        return stopPlugin(getPlugin(clazz));
    }

    public static boolean stopPlugin(String className) {
        return stopPlugin(getPlugin(className));
    }

    public static void doInvoke(NewMenuEntry entry, Rectangle rectangle) {
        doInvoke(entry, rectangle, false);
    }

    public static void doInvokeQuick(NewMenuEntry entry, Rectangle rectangle) {
        doInvoke(entry, rectangle, true);
    }

    private static void doInvoke(NewMenuEntry entry, Rectangle rectangle, boolean quick) {
        if (ScriptPauseController.isPaused()) {
            return;
        }
        try {
            Rectangle visible = Rs2UiHelper.isFallbackRectangle(rectangle) ? null : Rs2UiHelper.clipToCanvas(rectangle);
            if (visible == null) {
                click(new Rectangle(1, 1), entry, true, quick);
            } else {
                click(visible, entry, false, quick);
            }
        } catch (ArrayIndexOutOfBoundsException ex) {
            log.error("Error during doInvoke", ex);
            // Handle the error as needed
        }
    }

    public static void drag(Rectangle start, Rectangle end) {
        if (ScriptPauseController.isPaused()) {
            return;
        }
        if (start == null || end == null) {
            return;
        }
        if (!Rs2UiHelper.isRectangleWithinCanvas(start) || !Rs2UiHelper.isRectangleWithinCanvas(end)) {
            return;
        }
        Point startPoint = Rs2UiHelper.getClickingPoint(start, true);
        Point endPoint = Rs2UiHelper.getClickingPoint(end, true);
        mouse.drag(startPoint, endPoint);
        if (!Microbot.getClient().isClientThread()) {
            sleep(Rs2Random.logNormalBounded(50, 80));
        }
    }

    public static void click(Rectangle rectangle, NewMenuEntry entry) {
        click(rectangle, entry, true, false);
    }

    private static void click(Rectangle rectangle, NewMenuEntry entry, boolean resolveFallback, boolean quick) {
        if (ScriptPauseController.isPaused()) {
            return;
        }
        Point point = entry.getType() == MenuAction.WALK
                ? new Point(entry.getParam0(), entry.getParam1())
                : Rs2UiHelper.getClickingPoint(rectangle, true, resolveFallback);
        if (quick) {
            mouse.quickClick(point, entry);
        } else {
            mouse.click(point, entry);
        }

        if (!Microbot.getClient().isClientThread()) {
            sleep(Rs2Random.logNormalBounded(50, 100));
        }
    }

    public static void click(Rectangle rectangle) {
        if (ScriptPauseController.isPaused()) {
            return;
        }
        if (Rs2UiHelper.isFallbackRectangle(rectangle)) {
            return;
        }

        Point point = Rs2UiHelper.getClickingPoint(rectangle, true);
        mouse.click(point);


        if (!Microbot.getClient().isClientThread()) {
            sleep(Rs2Random.logNormalBounded(50, 80));
        }
    }

    @Deprecated(since = "Use LootTrackerPlugin.getAggregateLootRecords()", forRemoval = true)
    public static List<LootTrackerRecord> getAggregateLootRecords() {
        return new ArrayList<>();
    }

    @Deprecated(since = "Use LootTrackerPlugin.getAggregateLootRecords()", forRemoval = true)
    public static LootTrackerRecord getAggregateLootRecords(String npcName) {
        return null;
    }

    /**
     * Calculates the total GE value of loot records for a specific NPC.
     * This method uses reflection to access private methods and fields of the LootTrackerItem class.
     *
     * @param npcName name of the npc to get the loot records for
     * @return total GE value of the loot records
     */
    @Deprecated(since = "Use LootTrackerPlugin.getAggregateLootRecords()", forRemoval = true)
    public static long getAggregateLootRecordsTotalGevalue(String npcName) {
        return 0;
    }

    /**
     * Logs the stack trace of an exception to the console and chat.
     *
     * @param scriptName the name of the script where the exception occurred
     * @param ex         the exception
     */
    public static void logStackTrace(String scriptName, Exception ex) {
        log(scriptName, Level.ERROR, ex);
    }

    public static void log(String message) {
        log(message, Level.INFO);
    }

    public static void log(String format, Object... args) {
        log(String.format(format, args), Level.INFO);
    }

    public static void log(Level level, String format, Object... args) {
        log(String.format(format, args), level);
    }

    public static void log(String message, Level level) {
        log(message, level, null);
    }

    public static void log(String message, Level level, Exception ex) {
        if (message == null || message.isEmpty()) {
            return;
        }
        if (level == null) {
            return;
        }

        switch (level) {
            case WARN:
                log.warn(message);
                break;
            case ERROR:
                if (isInterruption(ex)) {
                    log.debug(message, ex);
                } else if (ex != null) {
                    log.error(message, ex);
                } else {
                    log.error(message);
                }
                break;
            case DEBUG:
                log.debug(message);
                break;
            default:
                log.info(message);
                break;
        }
    }

    static boolean isInterruption(Throwable ex) {
        Throwable t = ex;
        for (int depth = 0; t != null && depth < 64; depth++, t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof InterruptedException) {
                return true;
            }
        }
        return false;
    }

    /**
     * Opens a pop‑up interface with the specified title and description.
     * <p>
     * This method uses the client thread to invoke the creation of a modal interface
     * and displays the provided title and description. It ensures that the interface
     * is properly closed after it is displayed.
     * </p>
     *
     * <h3>Example:</h3>
     * <pre><code>
     * // show a popup titled "Microbot" with a formatted enabled message
     * Microbot.openPopUp(
     *     "Microbot",
     *     String.format(
     *         "S-1D:&lt;br&gt;&lt;br&gt;&lt;col=ffffff&gt;%s Enabled&lt;/col&gt;",
     *         "Antiban"
     *     )
     * );
     * </code></pre>
     *
     * @param title       The title to be displayed in the pop‑up.
     * @param description The description or message to be displayed in the pop‑up.
     */
    public static void openPopUp(String title, String description) {
        getClientThread().invoke(() -> {
            Client c = getClient();
            if (c.getGameState() != GameState.LOGGED_IN) {
                return;
            }
            int container = popUpContainer(c.getTopLevelInterfaceId());
            if (container == -1 || c.getWidget(container) == null) {
                return;
            }

            WidgetNode widgetNode;
            try {
                widgetNode = c.openInterface(container, InterfaceID.NOTIFICATION_DISPLAY, WidgetModalMode.MODAL_CLICKTHROUGH);
            } catch (IllegalStateException ex) {
                log.debug("Unable to open pop-up on component {}", container, ex);
                return;
            }

            // Run a client script to populate the interface with the title and description
            getClient().runScript(3343, title, description, -1);

            // Schedule a task to check the widget's state and close the interface if necessary
            getClientThread().invokeLater(() -> {
                Client client = getClient();
                if (client.getComponentTable().get(container) != widgetNode) {
                    return true;
                }

                Widget w = client.getWidget(InterfaceID.NOTIFICATION_DISPLAY, 1);
                if (w == null || w.getWidth() > 0) {
                    return false; // Exit if the widget is null or already displayed
                }

                // Close the interface if the widget is valid
                try {
                    client.closeInterface(widgetNode, true);
                } catch (IllegalArgumentException ex) {
                    log.debug("Pop-up on component {} was already closed", container, ex);
                }
                return true;
            });
        });
    }

    static int popUpContainer(int topLevelInterfaceId) {
        switch (topLevelInterfaceId) {
            case InterfaceID.TOPLEVEL:
                return InterfaceID.Toplevel.NOTIFICATIONS;
            case InterfaceID.TOPLEVEL_OSRS_STRETCH:
                return InterfaceID.ToplevelOsrsStretch.NOTIFICATIONS;
            case InterfaceID.TOPLEVEL_PRE_EOC:
                return InterfaceID.ToplevelPreEoc.NOTIFICATIONS;
            default:
                return -1;
        }
    }

    public static boolean isPluginEnabled(Plugin plugin) {
        return plugin != null && Microbot.getPluginManager().isPluginEnabled(plugin);
    }

    public static boolean isPluginEnabled(Class<? extends Plugin> clazz) {
        return isPluginEnabled(getPlugin(clazz));
    }

    private static boolean isPluginEnabled(String name) {
        return isPluginEnabled(getPlugin(name));
    }

    public static void writeVersionToFile(String version) throws IOException {
        try (BufferedWriter writer = new BufferedWriter(new FileWriter(VERSION_FILE_PATH))) {
            writer.write(version);
        }
    }

    public static boolean isFirstRun() {
        File file = new File(VERSION_FILE_PATH);
        // Check if the version file exists
        return !file.exists();
    }

    public static String readVersionFromFile() throws IOException {
        try (Scanner scanner = new Scanner(new File(VERSION_FILE_PATH))) {
            return scanner.hasNextLine() ? scanner.nextLine() : "";
        }
    }

    public static boolean shouldSkipVanillaClientDownload() {
        if (isDebug()) {
            try {
                String currentVersion = RuneLiteProperties.getVersion();
                if (Microbot.isFirstRun()) {
                    Microbot.writeVersionToFile(currentVersion);
                    System.out.println("First run in debug mode. Version written to file.");
                } else {
                    String storedVersion = Microbot.readVersionFromFile();
                    if (currentVersion.equals(storedVersion)) {
                        System.out.println("Running in debug mode. Version matches stored version.");
                        return true;
                    } else {
                        System.out.println("Version mismatch detected...updating client.");
                        Microbot.writeVersionToFile(currentVersion);
                    }
                }
            } catch (Exception ex) {
                log.error("Error while checking should download vanilla client:", ex);
            }
        }
        return false;
    }

    public static Injector getInjector() {
        if (RuneLiteDebug.getInjector() != null) {
            return RuneLiteDebug.getInjector();
        }
        return RuneLite.getInjector();
    }

    /**
     * Retrieves a list of active plugins that are part of the "microbot" package, excluding specific plugins.
     * <p>
     * This method filters the active plugins managed by the `pluginManager` to include only those whose
     * package name contains "microbot" (case-insensitive). It further excludes certain plugins based on
     * their class names, such as "QuestHelperPlugin", "MInventorySetupsPlugin", "MicrobotPlugin",
     * "ShortestPathPlugin", and "AntibanPlugin".
     *
     * @return a list of active plugins belonging to the "microbot" package, excluding the specified plugins.
     */
    public static List<Plugin> getActiveMicrobotPlugins() {
        return pluginManager.getActivePlugins().stream()
                .filter(x -> x.getClass().getPackage().getName().toLowerCase().contains("microbot"))
                .filter(x -> !x.getClass().getSimpleName().equalsIgnoreCase("QuestHelperPlugin")
                        && !x.getClass().getSimpleName().equalsIgnoreCase("MInventorySetupsPlugin")
                        && !x.getClass().getSimpleName().equalsIgnoreCase("MicrobotPlugin")
                        && !x.getClass().getSimpleName().equalsIgnoreCase("ShortestPathPlugin")
                        && !x.getClass().getSimpleName().equalsIgnoreCase("AntibanPlugin"))
                .collect(Collectors.toList());
    }

    /**
     * Retrieves a list of active `Script` instances from the currently active microbot plugins.
     * <p>
     * This method iterates through all active microbot plugins and inspects their fields using reflection
     * to find fields of type `Script` or its subclasses. The identified `Script` fields are extracted
     * and returned as a list.
     * <p>
     * Key Details:
     * - The method uses reflection to access the fields of each plugin class.
     * - Only fields that are assignable to the `Script` type are included.
     * - Private fields are made accessible via `field.setAccessible(true)` to retrieve their values.
     * - Any exceptions encountered during field access (e.g., `IllegalAccessException`) are logged, and
     * the corresponding field is skipped.
     * - Null values resulting from inaccessible or uninitialized fields are filtered out.
     *
     * @return a list of active `Script` instances extracted from the microbot plugins.
     */
    public static List<Script> getActiveScripts() {
        return getActiveMicrobotPlugins().stream()
                .flatMap(x -> {
                    // Get all fields of the class
                    Field[] fields = x.getClass().getDeclaredFields();

                    // Filter fields that are assignable to Script
                    return java.util.Arrays.stream(fields)
                            .filter(field -> Script.class.isAssignableFrom(field.getType()))
                            .map(field -> {
                                field.setAccessible(true); // Allow access to private fields
                                try {
                                    return (Script) field.get(x); // Map the field to a Script instance
                                } catch (IllegalAccessException ex) {
                                    log.error("Error getting active scripts", ex);
                                    return null; // Handle exception if field cannot be accessed
                                }
                            });
                })
                .filter(Objects::nonNull) // Exclude nulls
                .collect(Collectors.toList());
    }
}
