package net.runelite.client.plugins.microbot.util.walker.lifecycle;

import com.google.common.util.concurrent.ThreadFactoryBuilder;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.Player;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.util.walker.Rs2PathApi;
import net.runelite.client.plugins.microbot.util.walker.Rs2PlannerShadowContext;
import net.runelite.client.plugins.microbot.util.walker.Rs2RouteRequest;
import net.runelite.client.plugins.microbot.util.player.Rs2Player;
import net.runelite.client.plugins.microbot.util.walker.Rs2Walker;
import net.runelite.client.ui.overlay.worldmap.WorldMapPoint;
import net.runelite.client.ui.overlay.worldmap.WorldMapPointManager;

import java.util.Set;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

@Slf4j
public final class Rs2WalkerLifecycleRuntime {

    private static final ThreadPoolExecutor ROUTE_REQUEST_EXECUTOR = new ThreadPoolExecutor(
            1, 1, 0L, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(1),
            new ThreadFactoryBuilder().setDaemon(true).setNameFormat("microbot-walker-route-request-%d").build(),
            Rs2WalkerLifecycleRuntime::discardOldestRouteRequest);
    private static volatile RouteRequestRecord lastSubmittedRouteRequest;
    private static volatile RouteRequestRecord lastStartedRouteRequest;
    private static volatile WorldPoint lastWarnedRouteTarget;

    private Rs2WalkerLifecycleRuntime() {
    }

    public static void applyWalkerDestination(WorldPoint target) {
        applyWalkerDestination(target, false);
    }

    /** Apply a destination while retaining whether the request was a recovery/replan. */
    public static void applyWalkerDestination(WorldPoint target, boolean replan) {
		applyWalkerDestination(target, replan
				? Rs2PlannerShadowContext.Invocation.ACTIVE_REPLAN
				: Rs2PlannerShadowContext.Invocation.ACTIVE_ROUTE);
	}

	/** Apply a destination with explicit, evidence-only invocation classification. */
	public static void applyWalkerDestination(
			WorldPoint target,
			Rs2PlannerShadowContext.Invocation invocation) {
        Objects.requireNonNull(invocation, "invocation");
		if (invocation == Rs2PlannerShadowContext.Invocation.SYNCHRONOUS_QUERY) {
			throw new IllegalArgumentException("active destination cannot be a synchronous query");
		}
        if (target == null) {
            return;
        }
        if (!Microbot.isLoggedIn()) {
            log.warn("Unable to apply walker destination: not logged in");
            return;
        }
        Client client = Microbot.getClient();
        if (client == null) {
            log.warn("Unable to apply walker destination: client unavailable");
            return;
        }
        Player localPlayer = Microbot.getClientThread().invoke(() -> client.getLocalPlayer());
        if (!Rs2PathApi.isStartPointSet() && localPlayer == null) {
            log.warn("Start point is not set and player is null");
            return;
        }

        WorldMapPointManager wmm = Microbot.getWorldMapPointManager();
        if (wmm == null) {
            Rs2Walker.clearWalkingRoute("walker:wmm-unavailable retry-setTarget dest=" + target);
            return;
        }
        wmm.removeIf(x -> x == Rs2PathApi.getMarker());
        WorldMapPoint marker = Rs2PathApi.createTargetMarker(target);
        Rs2PathApi.setMarker(marker);
        wmm.add(marker);

        WorldPoint start = Microbot.getClientThread().invoke(() -> {
            if (client.getTopLevelWorldView().isInstance()) {
                LocalPoint localLoc = Rs2Player.getLocalLocation();
                WorldPoint computed = localLoc != null ? WorldPoint.fromLocalInstance(client, localLoc) : null;
                if (computed == null) {
                    log.warn("[Walker] setTarget: instance localPoint conversion returned null (localLoc={} target={}) — falling back to raw world location",
                            localLoc, target);
                    computed = Rs2Player.getWorldLocation();
                }
                WorldPoint exitPortal = net.runelite.client.plugins.microbot.shortestpath.PohPanel.getExitPortalTile();
                if (exitPortal != null) {
                    Microbot.log("[Walker] In POH instance — remapping pathfinder start " + computed
                            + " -> exit portal " + exitPortal);
                    computed = exitPortal;
                }
                return computed;
            }
            return Rs2Player.getWorldLocation();
        });
        final WorldPoint effectiveStart = Rs2PathApi.isStartPointSet()
                ? Rs2PathApi.getActiveRouteStart().orElse(start)
                : start;
        Rs2PathApi.setLastLocation(effectiveStart);
        long submittedRouteGeneration = Rs2PathApi.getActiveRouteGeneration();
        submitRouteRequest(target, () -> requestActiveRoute(effectiveStart, target, invocation, submittedRouteGeneration));
    }

    private static RouteRequestOutcome requestActiveRoute(
            WorldPoint start,
            WorldPoint target,
            Rs2PlannerShadowContext.Invocation invocation,
            long submittedRouteGeneration) {
        if (start == null) {
            return RouteRequestOutcome.NO_START;
        }
        Set<WorldPoint> ends = Set.of(target);
        boolean inCave = Rs2Player.isInCave();
        int reachedDistance = reachedDistance();
        synchronized (Rs2PathApi.getPathfinderMutex()) {
            if (!target.equals(Rs2Walker.getCurrentTarget())
                    || isRoutePublishedSince(target, submittedRouteGeneration,
                    Rs2PathApi.getActiveRouteGeneration(), Rs2PathApi.getActiveRouteTargets())) {
                return RouteRequestOutcome.SKIPPED;
            }
            return restartActiveRoute(start, ends, inCave, reachedDistance, invocation)
                    ? RouteRequestOutcome.STARTED
                    : RouteRequestOutcome.NOT_READY;
        }
    }

    static boolean isRoutePublishedSince(
            WorldPoint target,
            long submittedRouteGeneration,
            long activeRouteGeneration,
            Set<WorldPoint> activeRouteTargets) {
        return activeRouteGeneration != submittedRouteGeneration
                && activeRouteTargets != null
                && activeRouteTargets.contains(target);
    }

    static RouteRequestRecord submitRouteRequest(WorldPoint target, Supplier<RouteRequestOutcome> request) {
        RouteRequestRecord record = new RouteRequestRecord(target, System.currentTimeMillis());
        lastSubmittedRouteRequest = record;
        ROUTE_REQUEST_EXECUTOR.execute(new RouteRequestTask(record, request));
        return record;
    }

    private static void discardOldestRouteRequest(Runnable task, ThreadPoolExecutor executor) {
        if (executor.isShutdown()) {
            return;
        }
        Runnable evicted = executor.getQueue().poll();
        if (evicted instanceof RouteRequestTask) {
            ((RouteRequestTask) evicted).record.finish(RouteRequestOutcome.DISCARDED, System.currentTimeMillis());
        }
        executor.execute(task);
    }

    private static void runRouteRequest(RouteRequestRecord record, Supplier<RouteRequestOutcome> request) {
        lastStartedRouteRequest = record;
        record.start(System.currentTimeMillis());
        RouteRequestOutcome outcome;
        try {
            outcome = request.get();
        } catch (RuntimeException e) {
            record.finish(RouteRequestOutcome.FAILED, System.currentTimeMillis());
            if (shouldWarnRouteRequest(record.target)) {
                log.warn("[Walker] Route planning to {} failed because of an internal error. The walk will retry. "
                        + "If this keeps happening, please report it with your client log.", formatPoint(record.target));
                log.info("[Walker] Route planning to {} failed: {}", formatPoint(record.target), e.getMessage(), e);
            } else {
                log.debug("[Walker] Route planning to {} failed: {}", formatPoint(record.target), e.getMessage(), e);
            }
            return;
        }
        record.finish(outcome, System.currentTimeMillis());
        if (outcome == RouteRequestOutcome.STARTED) {
            lastWarnedRouteTarget = null;
            return;
        }
        if (outcome != RouteRequestOutcome.NOT_READY && outcome != RouteRequestOutcome.NO_START) {
            return;
        }
        String reason = outcome == RouteRequestOutcome.NO_START
                ? "player location unknown - are you logged in?"
                : "Shortest Path plugin not ready - make sure it is enabled";
        if (shouldWarnRouteRequest(record.target)) {
            log.warn("[Walker] Could not start route planning to {} ({})", formatPoint(record.target), reason);
        } else {
            log.debug("[Walker] Could not start route planning to {} ({})", formatPoint(record.target), reason);
        }
    }

    private static boolean shouldWarnRouteRequest(WorldPoint target) {
        if (Objects.equals(lastWarnedRouteTarget, target)) {
            return false;
        }
        lastWarnedRouteTarget = target;
        return true;
    }

    public static String describeRouteRequests() {
        long now = System.currentTimeMillis();
        RouteRequestRecord submitted = lastSubmittedRouteRequest;
        RouteRequestRecord started = lastStartedRouteRequest;
        String description = "active=" + ROUTE_REQUEST_EXECUTOR.getActiveCount()
                + " queued=" + ROUTE_REQUEST_EXECUTOR.getQueue().size()
                + " lastSubmitted={" + (submitted == null ? "none" : submitted.describe(now)) + "}";
        if (started != null && started != submitted) {
            description += " lastStarted={" + started.describe(now) + "}";
        }
        return description;
    }

    public static String formatPoint(WorldPoint point) {
        return point == null ? "unknown" : point.getX() + ", " + point.getY() + ", " + point.getPlane();
    }

    public static boolean restartPathfinding(WorldPoint start, WorldPoint end) {
        return restartPathfinding(start, Set.of(end));
    }

    public static boolean restartPathfinding(WorldPoint start, Set<WorldPoint> ends) {
        return restartPathfinding(
                start, ends, Rs2PlannerShadowContext.Invocation.ACTIVE_ROUTE);
    }

    private static boolean restartPathfinding(
            WorldPoint start,
            Set<WorldPoint> ends,
            Rs2PlannerShadowContext.Invocation invocation) {
        if (start == null || ends == null || ends.isEmpty()) {
            return false;
        }
        return restartActiveRoute(start, ends, Rs2Player.isInCave(), reachedDistance(), invocation);
    }

    private static boolean restartActiveRoute(
            WorldPoint start,
            Set<WorldPoint> ends,
            boolean inCave,
            int reachedDistance,
            Rs2PlannerShadowContext.Invocation invocation) {
        return Rs2PathApi.restartActiveRoute(
                Rs2RouteRequest.toAny(start, ends)
                        .withRefreshTarget(ends.iterator().next())
                        .withRefreshPolicy(Rs2RouteRequest.RefreshPolicy.ALWAYS),
                inCave,
                reachedDistance,
                invocation);
    }

    private static int reachedDistance() {
        return Rs2Walker.config != null ? Rs2Walker.config.reachedDistance() : 10;
    }

    enum RouteRequestOutcome {
        QUEUED,
        RUNNING,
        SKIPPED,
        STARTED,
        NO_START,
        NOT_READY,
        FAILED,
        DISCARDED
    }

    private static final class RouteRequestTask implements Runnable {
        private final RouteRequestRecord record;
        private final Supplier<RouteRequestOutcome> request;

        private RouteRequestTask(RouteRequestRecord record, Supplier<RouteRequestOutcome> request) {
            this.record = record;
            this.request = request;
        }

        @Override
        public void run() {
            runRouteRequest(record, request);
        }
    }

    static final class RouteRequestRecord {
        private final WorldPoint target;
        private final long submittedAtMs;
        private volatile long startedAtMs;
        private volatile long finishedAtMs;
        private volatile RouteRequestOutcome outcome = RouteRequestOutcome.QUEUED;

        private RouteRequestRecord(WorldPoint target, long submittedAtMs) {
            this.target = target;
            this.submittedAtMs = submittedAtMs;
        }

        RouteRequestOutcome outcome() {
            return outcome;
        }

        private void start(long nowMs) {
            startedAtMs = nowMs;
            outcome = RouteRequestOutcome.RUNNING;
        }

        private void finish(RouteRequestOutcome result, long nowMs) {
            finishedAtMs = nowMs;
            outcome = result;
        }

        private String describe(long nowMs) {
            return "target=" + target
                    + " outcome=" + outcome
                    + " submittedAgoMs=" + (nowMs - submittedAtMs)
                    + " startedAgoMs=" + agoMs(startedAtMs, nowMs)
                    + " finishedAgoMs=" + agoMs(finishedAtMs, nowMs);
        }

        private static String agoMs(long atMs, long nowMs) {
            return atMs == 0L ? "-" : String.valueOf(nowMs - atMs);
        }
    }
}
