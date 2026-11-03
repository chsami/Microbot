package net.runelite.client.plugins.microbot.util.tile;

import lombok.Getter;
import net.runelite.api.*;
import net.runelite.api.coords.Direction;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.plugins.devtools.MovementFlag;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.shortestpath.WorldPointUtil;
import net.runelite.client.plugins.microbot.shortestpath.pathfinder.CollisionMap;
import net.runelite.client.plugins.microbot.util.antiban.Rs2AntibanSettings;
import net.runelite.client.plugins.microbot.util.coords.Rs2LocalPoint;
import net.runelite.client.plugins.microbot.util.coords.Rs2WorldArea;
import net.runelite.client.plugins.microbot.util.coords.Rs2WorldPoint;
import net.runelite.client.plugins.microbot.api.tileobject.models.Rs2TileObjectModel;
import net.runelite.client.plugins.microbot.api.tileobject.models.TileObjectType;
import net.runelite.client.plugins.microbot.util.misc.Rs2UiHelper;
import net.runelite.client.plugins.microbot.util.player.Rs2Player;
import net.runelite.client.plugins.microbot.util.walker.Rs2Walker;
import org.intellij.lang.annotations.MagicConstant;

import java.awt.Rectangle;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public abstract class Rs2Tile implements Tile {
    private static final Map<WorldPoint, Integer> dangerousGraphicsObjectTilesInternal = new ConcurrentHashMap<>();
    @Getter
    private static final Map<WorldPoint, Integer> dangerousGraphicsObjectTiles = Collections.unmodifiableMap(dangerousGraphicsObjectTilesInternal);

    private static final Map<WorldPoint, Integer> dangerousWorldTilesInternal = new ConcurrentHashMap<>();
    private static final Map<LocalPoint, Integer> dangerousLocalTilesInternal = new ConcurrentHashMap<>();
    @Getter
    private static final Map<LocalPoint, Integer> dangerousLocalTiles =
            Collections.unmodifiableMap(dangerousLocalTilesInternal);



    private static ScheduledExecutorService tileExecutor;

    private static final int FLAG_DATA_SIZE = 104;

    private static final ThreadLocal<int[][]> DIRECTIONS_TL = ThreadLocal.withInitial(() -> new int[128][128]);
    private static final ThreadLocal<int[][]> DISTANCES_TL = ThreadLocal.withInitial(() -> new int[128][128]);
    private static final ThreadLocal<int[]> BUFFER_X_TL = ThreadLocal.withInitial(() -> new int[4096]);
    private static final ThreadLocal<int[]> BUFFER_Y_TL = ThreadLocal.withInitial(() -> new int[4096]);

    /**
     * Runs collision / scene reads on the client thread when the caller is off-thread (e.g. script executor).
     */
    private static <T> T runClientRead(Supplier<T> supplier, T ifNoClient) {
        final Client client = Microbot.getClient();
        if (client == null) {
            return ifNoClient;
        }
        if (client.isClientThread()) {
            return supplier.get();
        }
        return Microbot.getClientThread().invoke(supplier);
    }

    private static boolean runClientReadBoolean(BooleanSupplier action) {
        return Boolean.TRUE.equals(runClientRead(() -> action.getAsBoolean(), false));
    }

    /**
     * Initializes the tile executor
     * This will handle the removal of dangerous tiles after a certain amount of time
     */
    public static void init() {
        if (tileExecutor != null) return;

        tileExecutor = Executors.newSingleThreadScheduledExecutor();
        tileExecutor.scheduleWithFixedDelay(() -> {
            // Update old world tiles (legacy)
            if (!dangerousGraphicsObjectTilesInternal.isEmpty()) {
                dangerousGraphicsObjectTilesInternal.replaceAll((wp, time) -> time - 600);
                dangerousGraphicsObjectTilesInternal.entrySet().removeIf(entry -> entry.getValue() <= 0);
            }

            // Update new world tiles
            if (!dangerousWorldTilesInternal.isEmpty()) {
                dangerousWorldTilesInternal.replaceAll((wp, time) -> time - 600);
                dangerousWorldTilesInternal.entrySet().removeIf(entry -> entry.getValue() <= 0);
            }

            // Update local tiles (overlay)
            if (!dangerousLocalTilesInternal.isEmpty()) {
                dangerousLocalTilesInternal.replaceAll((lp, time) -> time - 600);
                dangerousLocalTilesInternal.entrySet().removeIf(entry -> entry.getValue() <= 0);
            }
        }, 0, 600, TimeUnit.MILLISECONDS);
    }

    /**
     * Adds a dangerous tile to the list of dangerous tiles
     * @param graphicsObject the graphics object
     * @param time the time a tile is dangerous in milliseconds
     */
    public static void addDangerousGraphicsObjectTile(GraphicsObject graphicsObject, int time) {
        final WorldPoint worldPoint = Microbot.getClient().getTopLevelWorldView().getScene().isInstance() ?
                WorldPoint.fromLocalInstance(Microbot.getClient(), graphicsObject.getLocation()) :
                WorldPoint.fromLocal(Microbot.getClient(), graphicsObject.getLocation());

        if (worldPoint == null) return;

        dangerousGraphicsObjectTilesInternal.merge(worldPoint, time, Math::max);

        if (Rs2Player.getWorldLocation().equals(worldPoint)) {
            Microbot.getClientThread().runOnSeperateThread(() -> {
                final WorldPoint safeTile = Rs2Tile.getSafeTile();
                System.out.println(safeTile);
                Rs2Walker.walkFastCanvas(safeTile);
                return true;
            });
        }
    }

    /**
     * Adds a dangerous tile from a gameobject, to the list of dangerous tiles
     * @param gameObject the gameobject object
     * @param time the time a tile is dangerous in milliseconds
     */
    public static void addDangerousGameObjectTile(GameObject gameObject, int time) {
        if (gameObject == null) return;

        WorldPoint worldPoint = gameObject.getWorldLocation();
        if (worldPoint == null) return;

        dangerousGraphicsObjectTilesInternal.merge(worldPoint, time, Math::max);

        if (Rs2Player.getWorldLocation().equals(worldPoint)) {
            Microbot.getClientThread().runOnSeperateThread(() -> {
                final WorldPoint safeTile = Rs2Tile.getSafeTile();
                System.out.println(safeTile);
                Rs2Walker.walkFastCanvas(safeTile);
                return true;
            });
        }
    }

    public static void addDangerousGraphicsObjectTileForInstances(GraphicsObject graphicsObject, int time)
    {
        if (graphicsObject == null) return;

        // Get local point directly from graphics object
        LocalPoint lp = graphicsObject.getLocation();
        if (lp == null) return;

        // Convert to a world point in the current instance
        WorldPoint wp = WorldPoint.fromLocalInstance(Microbot.getClient(), lp);
        if (wp == null) return;

        // --- GENERIC FILTER: reject "ghost" tiles too far from player ---
        WorldPoint playerWp = Rs2Player.getWorldLocation();
        if (playerWp == null || wp.distanceTo(playerWp) > 10) {
            Microbot.log("Filtered ghost graphics too far away: " + wp);
            return;
        }

        // Store in both maps (world for dodging, local for overlay)
        dangerousWorldTilesInternal.merge(wp, time, Math::max);
        dangerousLocalTilesInternal.merge(lp, time, Math::max);

        Microbot.log("Graphics added: Local=" + lp + " | World=" + wp
                + " | Total local=" + dangerousLocalTilesInternal.size()
                + " | Total world=" + dangerousWorldTilesInternal.size());
    }

    public static Map<WorldPoint, Integer> getDangerousGraphicsObjectTiles() {
        return Collections.unmodifiableMap(dangerousWorldTilesInternal);
    }

    public static Map<LocalPoint, Integer> getDangerousLocalTiles() {
        return Collections.unmodifiableMap(dangerousLocalTilesInternal);
    }

    /**
     * Returns a safe tile based on dangerous tiles
     *
     * @return list of safe tile, sorted on the closest tile to the player
     */
    public static List<WorldPoint> getSafeTiles(int radius) {
        List<WorldPoint> safeTiles = new ArrayList<>();

        for (WorldPoint walkableTile : getWalkableTilesAroundPlayer(radius)) {
            boolean isDangerousTile = getDangerousGraphicsObjectTiles().containsKey(walkableTile);
            if (isDangerousTile) continue;
            safeTiles.add(walkableTile);
        }
        return safeTiles;
    }

    public static WorldPoint getSafeTile() {

        List<WorldPoint> safeTiles = getSafeTiles(4)
                .stream()
                .sorted(Comparator.comparingInt(value -> value.distanceTo(Rs2Player.getWorldLocation()))).collect(Collectors.toList());
        if (safeTiles.isEmpty()) return null;

        return safeTiles.get(0);
    }

    public static boolean isWalkable(Tile tile) {
        return runClientReadBoolean(() -> isWalkableTileInternal(tile));
    }

    private static boolean isWalkableTileInternal(Tile tile) {
        if (tile == null) return false;

        final int[][] flags = getFlagsInternal();
        if (flags == null) return false;

        return isWalkable(flags, tile.getSceneLocation().getX(), tile.getSceneLocation().getY());
    }

    public static boolean isWalkable(WorldPoint worldPoint) {
        return runClientReadBoolean(() -> isWalkableWorldPointInternal(worldPoint));
    }

    private static boolean isWalkableWorldPointInternal(WorldPoint worldPoint) {
        if (worldPoint == null) return false;

        final WorldView wv = Microbot.getClient().getTopLevelWorldView();
        if (wv == null) return false;

        return isWalkableLocalInternal(LocalPoint.fromWorld(wv, worldPoint));
    }

    private static int[][] getFlagsInternal() {
        final WorldView wv = Microbot.getClient().getTopLevelWorldView();
        if (wv == null) return null;

        final CollisionData[] collisionData = wv.getCollisionMaps();
        if (collisionData == null) return null;

        return collisionData[wv.getPlane()].getFlags();
    }

    private static boolean isFlagSet(int data, @MagicConstant(flagsFromClass = CollisionDataFlag.class) int flag) {
        return (data & flag) != 0;
    }

    @SuppressWarnings("MagicConstant")
    private static boolean isAnyFlagSet(int data, @MagicConstant(flagsFromClass = CollisionDataFlag.class) int... flags) {
        final int combinedFlag = Arrays.stream(flags).reduce(0, (i, j) -> i | j);
        return isFlagSet(data, combinedFlag);
    }

    private static boolean isWalkable(int[][] flags, int x, int y) {
        return !isFlagSet(flags[x][y], CollisionDataFlag.BLOCK_MOVEMENT_FULL);
    }

    public static boolean isWalkable(LocalPoint localPoint) {
        return runClientReadBoolean(() -> isWalkableLocalInternal(localPoint));
    }

    private static boolean isWalkableLocalInternal(LocalPoint localPoint) {
        if (localPoint == null) return false;

        final int[][] flags = getFlagsInternal();
        if (flags == null) return false;

        final int data = flags[localPoint.getSceneX()][localPoint.getSceneY()];
        return !isFlagSet(data, CollisionDataFlag.BLOCK_MOVEMENT_FULL);
    }

    public static List<WorldPoint> getWalkableTilesAroundPlayer(int radius) {
        return getWalkableTilesAroundTile(Rs2Player.getWorldLocation(), radius);
    }

    public static List<WorldPoint> getWalkableTilesAroundTile(WorldPoint point, int radius) {
        return runClientRead(() -> getWalkableTilesAroundTileInternal(point, radius), Collections.emptyList());
    }

    private static List<WorldPoint> getWalkableTilesAroundTileInternal(WorldPoint point, int radius) {
        int useRadius = radius;
        final LocalPoint localPoint = LocalPoint.fromWorld(Microbot.getClient().getTopLevelWorldView(), point);
        if (localPoint == null) return Collections.emptyList();

        final int[][] flags = getFlagsInternal();
        if (flags == null) return Collections.emptyList(); // this differs from original impl. would return all tiles

        final int sceneX = localPoint.getSceneX();
        final int sceneY = localPoint.getSceneY();
        // limit radius to the size of flags
        if (sceneX - useRadius < 0 || sceneX + useRadius >= FLAG_DATA_SIZE) {
            useRadius = Math.min(sceneX, FLAG_DATA_SIZE - sceneX - 1);
        }
        if (sceneY - useRadius < 0 || sceneY + useRadius >= FLAG_DATA_SIZE) {
            useRadius = Math.min(sceneY, FLAG_DATA_SIZE - sceneY - 1);
        }

        final List<WorldPoint> worldPoints = new ArrayList<>();
        for (int dx = -useRadius; dx <= useRadius; dx++) {
            for (int dy = -useRadius; dy <= useRadius; dy++) {
                if (dx == 0 && dy == 0) continue; // Skip the player's current position
                if (!isWalkable(flags, sceneX + dx, sceneY + dy)) continue;
                worldPoints.add(new WorldPoint(point.getX() + dx, point.getY() + dy, point.getPlane()));
            }
        }
        return worldPoints;
    }

    /**
     * This method calculates the reachable tiles from a given starting tile without
     * considering any collision data. It is essentially a wrapper around the
     * getReachableTilesFromTile method that sets the 'ignoreCollision' parameter
     * to true, meaning collision checks will be bypassed during the distance
     * calculation.
     *
     * The method performs the same distance calculation but disregards movement
     * restrictions imposed by collisions, allowing for a broader range of reachable
     * tiles.
     *
     * @param tile The starting tile from which reachable tiles will be calculated.
     * @param distance The maximum distance to calculate to neighboring tiles.
     * @return A HashMap containing WorldPoints and their corresponding distances
     *         from the start tile, ignoring collision data.
     */
    public static HashMap<WorldPoint, Integer> getReachableTilesFromTileIgnoreCollision(WorldPoint tile, int distance) {
        return getReachableTilesFromTile(tile, distance, true);
    }

    /**
     * This method calculates the distances to a specified tile in the game world
     * using a breadth-first search (BFS) algorithm, considering movement restrictions
     * and collision data. The distances are stored in a HashMap where the key is a
     * WorldPoint (representing a tile location), and the value is the distance
     * from the starting tile. The method accounts for movement flags that block
     * movement in specific directions (east, west, north, south) and removes
     * unreachable tiles based on collision data.
     *
     * The method iterates over a range of distances, progressively updating
     * reachable tiles and adding them to the tileDistances map. It checks if a
     * tile can be reached by verifying its collision flags and whether it’s blocked
     * for movement in any direction.
     *
     * @param tile The starting tile for the distance calculation.
     * @param distance The maximum distance to calculate to neighboring tiles.
     * @param ignoreCollision If true, ignores collision data during the calculation.
     * @return A HashMap containing WorldPoints and their corresponding distances from the start tile.
     */
    public static HashMap<WorldPoint, Integer> getReachableTilesFromTile(WorldPoint tile, int distance, boolean ignoreCollision) {
        return runClientRead(() -> getReachableTilesFromTileInternal(tile, distance, ignoreCollision), new HashMap<>());
    }

    private static HashMap<WorldPoint, Integer> getReachableTilesFromTileInternal(WorldPoint tile, int distance, boolean ignoreCollision) {
        final HashMap<WorldPoint, Integer> tileDistances = new HashMap<>();
        if (tile == null) return tileDistances;

        final int[][] flags = getFlagsInternal();
        if (flags == null) return tileDistances;

        final WorldView wv = Microbot.getClient().getTopLevelWorldView();
        final boolean isInstance = wv.getScene().isInstance();

        final ArrayDeque<WorldPoint> queue = new ArrayDeque<>();
        tileDistances.put(tile, 0);
        queue.add(tile);

        while (!queue.isEmpty()) {
            final WorldPoint point = queue.poll();
            final int dist = tileDistances.get(point);

            final LocalPoint lp;
            if (isInstance) {
                WorldPoint instancePoint = WorldPoint.toLocalInstance(wv, point).stream().findFirst().orElse(null);
                if (instancePoint == null) continue;
                lp = LocalPoint.fromWorld(wv, instancePoint);
            } else {
                lp = LocalPoint.fromWorld(wv, point);
            }
            if (lp == null) continue;

            final int sx = lp.getSceneX();
            final int sy = lp.getSceneY();
            if (!isWithinBounds(sx, sy)) continue;

            final int data = flags[sx][sy];

            if (!ignoreCollision && !tile.equals(point)) {
                if ((data & CollisionDataFlag.BLOCK_MOVEMENT_FULL) != 0) {
                    tileDistances.remove(point);
                    continue;
                }
            }

            if (dist >= distance) continue;

            final boolean canE = ignoreCollision || (data & CollisionDataFlag.BLOCK_MOVEMENT_EAST) == 0;
            final boolean canW = ignoreCollision || (data & CollisionDataFlag.BLOCK_MOVEMENT_WEST) == 0;
            final boolean canN = ignoreCollision || (data & CollisionDataFlag.BLOCK_MOVEMENT_NORTH) == 0;
            final boolean canS = ignoreCollision || (data & CollisionDataFlag.BLOCK_MOVEMENT_SOUTH) == 0;

            if (canE) {
                WorldPoint neighbor = point.dx(1);
                if (tileDistances.putIfAbsent(neighbor, dist + 1) == null)
                    queue.add(neighbor);
            }
            if (canW) {
                WorldPoint neighbor = point.dx(-1);
                if (tileDistances.putIfAbsent(neighbor, dist + 1) == null)
                    queue.add(neighbor);
            }
            if (canN) {
                WorldPoint neighbor = point.dy(1);
                if (tileDistances.putIfAbsent(neighbor, dist + 1) == null)
                    queue.add(neighbor);
            }
            if (canS) {
                WorldPoint neighbor = point.dy(-1);
                if (tileDistances.putIfAbsent(neighbor, dist + 1) == null)
                    queue.add(neighbor);
            }

            if (canN && canE && isWithinBounds(sx + 1, sy) && isWithinBounds(sx, sy + 1) && isWithinBounds(sx + 1, sy + 1)
                    && (ignoreCollision || (flags[sx + 1][sy] & (CollisionDataFlag.BLOCK_MOVEMENT_FULL | CollisionDataFlag.BLOCK_MOVEMENT_NORTH)) == 0)
                    && (ignoreCollision || (flags[sx][sy + 1] & (CollisionDataFlag.BLOCK_MOVEMENT_FULL | CollisionDataFlag.BLOCK_MOVEMENT_EAST)) == 0)
                    && (ignoreCollision || (flags[sx + 1][sy + 1] & CollisionDataFlag.BLOCK_MOVEMENT_FULL) == 0)) {
                WorldPoint neighbor = new WorldPoint(point.getX() + 1, point.getY() + 1, point.getPlane());
                if (tileDistances.putIfAbsent(neighbor, dist + 1) == null)
                    queue.add(neighbor);
            }
            if (canN && canW && isWithinBounds(sx - 1, sy) && isWithinBounds(sx, sy + 1) && isWithinBounds(sx - 1, sy + 1)
                    && (ignoreCollision || (flags[sx - 1][sy] & (CollisionDataFlag.BLOCK_MOVEMENT_FULL | CollisionDataFlag.BLOCK_MOVEMENT_NORTH)) == 0)
                    && (ignoreCollision || (flags[sx][sy + 1] & (CollisionDataFlag.BLOCK_MOVEMENT_FULL | CollisionDataFlag.BLOCK_MOVEMENT_WEST)) == 0)
                    && (ignoreCollision || (flags[sx - 1][sy + 1] & CollisionDataFlag.BLOCK_MOVEMENT_FULL) == 0)) {
                WorldPoint neighbor = new WorldPoint(point.getX() - 1, point.getY() + 1, point.getPlane());
                if (tileDistances.putIfAbsent(neighbor, dist + 1) == null)
                    queue.add(neighbor);
            }
            if (canS && canE && isWithinBounds(sx + 1, sy) && isWithinBounds(sx, sy - 1) && isWithinBounds(sx + 1, sy - 1)
                    && (ignoreCollision || (flags[sx + 1][sy] & (CollisionDataFlag.BLOCK_MOVEMENT_FULL | CollisionDataFlag.BLOCK_MOVEMENT_SOUTH)) == 0)
                    && (ignoreCollision || (flags[sx][sy - 1] & (CollisionDataFlag.BLOCK_MOVEMENT_FULL | CollisionDataFlag.BLOCK_MOVEMENT_EAST)) == 0)
                    && (ignoreCollision || (flags[sx + 1][sy - 1] & CollisionDataFlag.BLOCK_MOVEMENT_FULL) == 0)) {
                WorldPoint neighbor = new WorldPoint(point.getX() + 1, point.getY() - 1, point.getPlane());
                if (tileDistances.putIfAbsent(neighbor, dist + 1) == null)
                    queue.add(neighbor);
            }
            if (canS && canW && isWithinBounds(sx - 1, sy) && isWithinBounds(sx, sy - 1) && isWithinBounds(sx - 1, sy - 1)
                    && (ignoreCollision || (flags[sx - 1][sy] & (CollisionDataFlag.BLOCK_MOVEMENT_FULL | CollisionDataFlag.BLOCK_MOVEMENT_SOUTH)) == 0)
                    && (ignoreCollision || (flags[sx][sy - 1] & (CollisionDataFlag.BLOCK_MOVEMENT_FULL | CollisionDataFlag.BLOCK_MOVEMENT_WEST)) == 0)
                    && (ignoreCollision || (flags[sx - 1][sy - 1] & CollisionDataFlag.BLOCK_MOVEMENT_FULL) == 0)) {
                WorldPoint neighbor = new WorldPoint(point.getX() - 1, point.getY() - 1, point.getPlane());
                if (tileDistances.putIfAbsent(neighbor, dist + 1) == null)
                    queue.add(neighbor);
            }
        }

        return tileDistances;
    }

    public static HashMap<WorldPoint, Integer> getReachableTilesFromTile(WorldPoint tile) {
        return getReachableTilesFromTile(tile, Integer.MAX_VALUE, false);
    }

    /**
     * This method calculates the reachable tiles from a given starting tile
     * considering collision data during the distance calculation. It is a wrapper
     * around the getReachableTilesFromTile method that sets the 'ignoreCollision'
     * parameter to false, meaning collision checks will be applied when calculating
     * reachable tiles.
     *
     * The method calculates the distance to neighboring tiles while taking into
     * account any movement restrictions imposed by collision data, ensuring that
     * only tiles that are not blocked for movement are considered reachable.
     *
     * @param tile The starting tile from which reachable tiles will be calculated.
     * @param distance The maximum distance to calculate to neighboring tiles.
     * @return A HashMap containing WorldPoints and their corresponding distances
     *         from the start tile, considering collision data.
     */
    public static HashMap<WorldPoint, Integer> getReachableTilesFromTile(WorldPoint tile, int distance) {
        return getReachableTilesFromTile(tile, distance, false);
    }

    /**
     * This method checks if a given target tile (WorldPoint) is reachable from the
     * player's current location, considering collision data and the plane of the
     * world. The method uses a breadth-first search (BFS) algorithm to traverse
     * neighboring tiles while checking for movement blocks in the four cardinal
     * directions (north, south, east, west). It ensures the target tile is within
     * the same plane as the player and that movement between tiles is not blocked.
     *
     * The method initializes a queue to explore the world grid, marking visited
     * tiles to avoid revisiting. It checks the flags for collision data to determine
     * whether movement is allowed in each direction, and only adds neighboring tiles
     * to the queue if they are not blocked. Finally, it verifies if the target point
     * has been visited during the traversal and returns true if reachable, false otherwise.
     *
     * @param targetPoint The WorldPoint representing the target tile to check for
     *                    reachability.
     * @return True if the target tile is reachable from the player's location,
     *         otherwise false.
     */
    public static boolean isTileReachable(WorldPoint targetPoint) {
        return runClientReadBoolean(() -> isTileReachableInternal(targetPoint));
    }

    /**
     * Whether a single step from {@code from} to {@code to} is currently permitted by the CLIENT's
     * collision data — the live flags the server drives, so a door that has just opened clears its
     * blocking flag here on the same tick.
     * <p>
     * This is the direct answer to "can I walk through that door now", and it is deliberately not
     * {@link #isTileReachable}: that runs a BFS, so a shut door with a long way round it still reports
     * the far tile as reachable, and it costs a whole scene search. This reads one flag.
     * <p>
     * Answers {@code false} for anything it cannot decide — off-scene, an instance (raw coordinates
     * make the scene conversion unreliable), or a plane other than the one loaded. Callers use it to
     * release early, so an unknown must never read as "open".
     *
     * @return true only when the step is known to be unobstructed
     */
    public static boolean isEdgePassable(WorldPoint from, WorldPoint to) {
        return runClientReadBoolean(() -> isEdgePassableInternal(from, to));
    }

    /**
     * Why the last {@link #isEdgePassable} call answered as it did. A bare {@code false} is ambiguous
     * between "the door is shut" and "this could not be decided", and callers that release a wait on
     * {@code true} behave very differently depending on which it was.
     */
    private static volatile String lastEdgeDecision = "-";

    /** @see #lastEdgeDecision */
    public static String lastEdgeDecision() {
        return lastEdgeDecision;
    }

    private static boolean isEdgePassableInternal(WorldPoint from, WorldPoint to) {
        if (from == null || to == null || from.getPlane() != to.getPlane()) {
            lastEdgeDecision = "bad-args";
            return false;
        }

        final int dx = to.getX() - from.getX();
        final int dy = to.getY() - from.getY();
        if (dx == 0 && dy == 0) {
            lastEdgeDecision = "same-tile";
            return true;
        }
        if (Math.abs(dx) > 1 || Math.abs(dy) > 1) {
            lastEdgeDecision = "not-adjacent";
            return false;
        }

        final WorldView wv = Microbot.getClient().getTopLevelWorldView();
        if (wv == null) {
            lastEdgeDecision = "no-worldview";
            return false;
        }
        if (wv.getPlane() != from.getPlane()) {
            lastEdgeDecision = "plane-not-loaded";
            return false;
        }
        // Instance scenes repeat template chunks, so world -> scene by base offset is wrong there.
        if (wv.getScene() != null && wv.getScene().isInstance()) {
            lastEdgeDecision = "instance";
            return false;
        }

        final int[][] flags = getFlagsInternal();
        if (flags == null) {
            lastEdgeDecision = "no-flags";
            return false;
        }

        final int fx = from.getX() - Microbot.getClient().getBaseX();
        final int fy = from.getY() - Microbot.getClient().getBaseY();
        final int tx = fx + dx;
        final int ty = fy + dy;
        if (!isWithinBounds(fx, fy) || !isWithinBounds(tx, ty)) {
            lastEdgeDecision = "off-scene";
            return false;
        }

        boolean allowed = isStepAllowed(flags, fx, fy, dx, dy);
        lastEdgeDecision = allowed ? "open" : "blocked";
        return allowed;
    }

    /**
     * The collision rule alone, with no client reads: is a single {@code (dx, dy)} step out of
     * {@code (fx, fy)} unobstructed by these flags? Split out so the cardinal/diagonal rules are
     * covered by a decision table rather than only by a live client.
     */
    static boolean isStepAllowed(int[][] flags, int fx, int fy, int dx, int dy) {
        if (dx == 0 && dy == 0) return true;
        final int tx = fx + dx;
        final int ty = fy + dy;

        if ((flags[tx][ty] & CollisionDataFlag.BLOCK_MOVEMENT_FULL) != 0) return false;

        if (dx == 0 || dy == 0) {
            return (flags[fx][fy] & cardinalBlockFlag(dx, dy)) == 0;
        }
        // Diagonal: both cardinal components must be clear, and so must the two tiles cut through —
        // the same rule the reachability search uses for corners.
        return (flags[fx][fy] & cardinalBlockFlag(dx, 0)) == 0
                && (flags[fx][fy] & cardinalBlockFlag(0, dy)) == 0
                && (flags[tx][fy] & (CollisionDataFlag.BLOCK_MOVEMENT_FULL | cardinalBlockFlag(0, dy))) == 0
                && (flags[fx][ty] & (CollisionDataFlag.BLOCK_MOVEMENT_FULL | cardinalBlockFlag(dx, 0))) == 0;
    }

    private static int cardinalBlockFlag(int dx, int dy) {
        if (dx > 0) return CollisionDataFlag.BLOCK_MOVEMENT_EAST;
        if (dx < 0) return CollisionDataFlag.BLOCK_MOVEMENT_WEST;
        if (dy > 0) return CollisionDataFlag.BLOCK_MOVEMENT_NORTH;
        return CollisionDataFlag.BLOCK_MOVEMENT_SOUTH;
    }

    private static boolean isTileReachableInternal(WorldPoint targetPoint) {
        if (targetPoint == null) return false;

        final WorldPoint playerLoc = Rs2Player.getWorldLocation();
        if (playerLoc == null) return false;

        if (targetPoint.getPlane() != playerLoc.getPlane()) return false;
        if (CollisionMap.ignoreCollisionPacked.contains(WorldPointUtil.packWorldPoint(targetPoint))) return true;

        final int[][] flags = getFlagsInternal();
        if (flags == null) return false;

        final boolean[][] visited = reachableFromPlayer(flags, playerLoc);

        return isVisited(targetPoint, visited);
    }

    private static boolean[][] reachableFromPlayer(int[][] flags, WorldPoint playerLoc) {
        final int startX;
        final int startY;
        if (Microbot.getClient().getTopLevelWorldView().getScene().isInstance()) {
            LocalPoint localPoint = Rs2Player.getLocalLocation();
            startX = localPoint.getSceneX();
            startY = localPoint.getSceneY();
        } else {
            startX = playerLoc.getX() - Microbot.getClient().getBaseX();
            startY = playerLoc.getY() - Microbot.getClient().getBaseY();
        }
        return reachableFrom(flags, startX, startY);
    }

    static boolean[][] reachableFrom(int[][] flags, int startX, int startY) {
        final boolean[][] visited = new boolean[FLAG_DATA_SIZE][FLAG_DATA_SIZE];
        if (!isWithinBounds(startX, startY)) return visited;

        final int startPoint = (startX << 16) | startY;

        ArrayDeque<Integer> queue = new ArrayDeque<>();
        queue.add(startPoint);
        visited[startX][startY] = true;

        while (!queue.isEmpty()) {
            int point = queue.poll();
            int x = point >> 16;
            int y = point & 0xFFFF;

            if (isWithinBounds(x, y)) {
                boolean canN = (flags[x][y] & CollisionDataFlag.BLOCK_MOVEMENT_NORTH) == 0;
                boolean canS = (flags[x][y] & CollisionDataFlag.BLOCK_MOVEMENT_SOUTH) == 0;
                boolean canE = (flags[x][y] & CollisionDataFlag.BLOCK_MOVEMENT_EAST) == 0;
                boolean canW = (flags[x][y] & CollisionDataFlag.BLOCK_MOVEMENT_WEST) == 0;

                checkAndAddNeighbour(queue, visited, flags, x, y, -1, 0, CollisionDataFlag.BLOCK_MOVEMENT_WEST);
                checkAndAddNeighbour(queue, visited, flags, x, y, 1, 0, CollisionDataFlag.BLOCK_MOVEMENT_EAST);
                checkAndAddNeighbour(queue, visited, flags, x, y, 0, -1, CollisionDataFlag.BLOCK_MOVEMENT_SOUTH);
                checkAndAddNeighbour(queue, visited, flags, x, y, 0, 1, CollisionDataFlag.BLOCK_MOVEMENT_NORTH);

                if (canN && canE && isWithinBounds(x + 1, y + 1)
                        && !visited[x + 1][y + 1]
                        && (flags[x + 1][y] & (CollisionDataFlag.BLOCK_MOVEMENT_FULL | CollisionDataFlag.BLOCK_MOVEMENT_NORTH)) == 0
                        && (flags[x][y + 1] & (CollisionDataFlag.BLOCK_MOVEMENT_FULL | CollisionDataFlag.BLOCK_MOVEMENT_EAST)) == 0
                        && (flags[x + 1][y + 1] & CollisionDataFlag.BLOCK_MOVEMENT_FULL) == 0) {
                    queue.add(((x + 1) << 16) | (y + 1));
                    visited[x + 1][y + 1] = true;
                }
                if (canN && canW && isWithinBounds(x - 1, y + 1)
                        && !visited[x - 1][y + 1]
                        && (flags[x - 1][y] & (CollisionDataFlag.BLOCK_MOVEMENT_FULL | CollisionDataFlag.BLOCK_MOVEMENT_NORTH)) == 0
                        && (flags[x][y + 1] & (CollisionDataFlag.BLOCK_MOVEMENT_FULL | CollisionDataFlag.BLOCK_MOVEMENT_WEST)) == 0
                        && (flags[x - 1][y + 1] & CollisionDataFlag.BLOCK_MOVEMENT_FULL) == 0) {
                    queue.add(((x - 1) << 16) | (y + 1));
                    visited[x - 1][y + 1] = true;
                }
                if (canS && canE && isWithinBounds(x + 1, y - 1)
                        && !visited[x + 1][y - 1]
                        && (flags[x + 1][y] & (CollisionDataFlag.BLOCK_MOVEMENT_FULL | CollisionDataFlag.BLOCK_MOVEMENT_SOUTH)) == 0
                        && (flags[x][y - 1] & (CollisionDataFlag.BLOCK_MOVEMENT_FULL | CollisionDataFlag.BLOCK_MOVEMENT_EAST)) == 0
                        && (flags[x + 1][y - 1] & CollisionDataFlag.BLOCK_MOVEMENT_FULL) == 0) {
                    queue.add(((x + 1) << 16) | (y - 1));
                    visited[x + 1][y - 1] = true;
                }
                if (canS && canW && isWithinBounds(x - 1, y - 1)
                        && !visited[x - 1][y - 1]
                        && (flags[x - 1][y] & (CollisionDataFlag.BLOCK_MOVEMENT_FULL | CollisionDataFlag.BLOCK_MOVEMENT_SOUTH)) == 0
                        && (flags[x][y - 1] & (CollisionDataFlag.BLOCK_MOVEMENT_FULL | CollisionDataFlag.BLOCK_MOVEMENT_WEST)) == 0
                        && (flags[x - 1][y - 1] & CollisionDataFlag.BLOCK_MOVEMENT_FULL) == 0) {
                    queue.add(((x - 1) << 16) | (y - 1));
                    visited[x - 1][y - 1] = true;
                }
            }
        }

        return visited;
    }

    public static boolean isTileObjectReachable(TileObject tileObject) {
        return runClientReadBoolean(() -> isTileObjectReachableInternal(tileObject));
    }

    private static boolean isTileObjectReachableInternal(TileObject tileObject) {
        if (tileObject == null) return false;

        final WorldPoint playerLoc = Rs2Player.getWorldLocation();
        if (playerLoc == null || tileObject.getPlane() != playerLoc.getPlane()) return false;

        final LocalPoint objectLocal = tileObject.getLocalLocation();
        if (objectLocal == null || !objectLocal.isInScene()) return false;

        if (CollisionMap.ignoreCollisionPacked.contains(WorldPointUtil.packWorldPoint(tileObject.getWorldLocation()))) return true;

        final int[][] flags = getFlagsInternal();
        if (flags == null) return false;

        int orientation = 0;
        if (tileObject instanceof WallObject) {
            WallObject wall = (WallObject) tileObject;
            orientation = wall.getOrientationA() | wall.getOrientationB();
        }

        return canInteractFromReachableTile(flags, reachableFromPlayer(flags, playerLoc),
                objectLocal.getSceneX(), objectLocal.getSceneY(), orientation);
    }

    public static boolean isLocalTileInteractableFromReachableTile(LocalPoint target) {
        return runClientReadBoolean(() -> isLocalTileInteractableFromReachableTileInternal(target));
    }

    private static boolean isLocalTileInteractableFromReachableTileInternal(LocalPoint target) {
        if (target == null || !target.isInScene()) return false;

        final WorldPoint playerLoc = Rs2Player.getWorldLocation();
        if (playerLoc == null) return false;

        final int[][] flags = getFlagsInternal();
        if (flags == null) return false;

        return canInteractFromReachableTile(flags, reachableFromPlayer(flags, playerLoc),
                target.getSceneX(), target.getSceneY(), 0);
    }

    public static WorldPoint getStandingTileBeside(WorldPoint target) {
        return runClientRead(() -> getStandingTileBesideInternal(target), null);
    }

    private static WorldPoint getStandingTileBesideInternal(WorldPoint target) {
        if (target == null) return null;

        final WorldView wv = Microbot.getClient().getTopLevelWorldView();
        final WorldPoint playerLoc = Rs2Player.getWorldLocation();
        if (wv == null || playerLoc == null || target.getPlane() != wv.getPlane()) return null;

        final LocalPoint targetLocal = LocalPoint.fromWorld(wv, target);
        if (targetLocal == null || !targetLocal.isInScene()) return null;

        final int[][] flags = getFlagsInternal();
        if (flags == null) return null;

        int[] offset = standingOffsetBeside(flags, targetLocal.getSceneX(), targetLocal.getSceneY(),
                playerLoc.getX() - target.getX(), playerLoc.getY() - target.getY());
        return offset == null ? null : target.dx(offset[0]).dy(offset[1]);
    }

    static int[] standingOffsetBeside(int[][] flags, int x, int y, int playerDx, int playerDy) {
        if (!isWithinBounds(x, y)) return null;
        if (isWalkable(flags, x, y)) return new int[]{0, 0};

        int[] best = null;
        int bestDistance = Integer.MAX_VALUE;
        for (int[] side : CARDINAL_SIDES) {
            int nx = x + side[0];
            int ny = y + side[1];
            if (!isWithinBounds(nx, ny) || !isWalkable(flags, nx, ny)) continue;
            if ((flags[nx][ny] & side[2]) != 0 || (flags[x][y] & side[3]) != 0) continue;
            int distance = Math.max(Math.abs(playerDx - side[0]), Math.abs(playerDy - side[1]));
            if (distance < bestDistance) {
                bestDistance = distance;
                best = new int[]{side[0], side[1]};
            }
        }
        return best;
    }

    static boolean canInteractFromReachableTile(int[][] flags, boolean[][] reachable, int x, int y, int wallOrientation) {
        if (!isWithinBounds(x, y)) return false;
        if (reachable[x][y]) return true;

        for (int[] edge : WALL_EDGES) {
            if ((wallOrientation & edge[0]) == 0) continue;
            int nx = x + edge[1];
            int ny = y + edge[2];
            if (isWithinBounds(nx, ny) && reachable[nx][ny]) return true;
        }

        for (int[] side : CARDINAL_SIDES) {
            if (isBehindWallFace(wallOrientation, side[0], side[1])) continue;
            int nx = x + side[0];
            int ny = y + side[1];
            if (!isWithinBounds(nx, ny) || !reachable[nx][ny]) continue;
            if ((flags[nx][ny] & side[2]) == 0 && (flags[x][y] & side[3]) == 0) return true;
        }

        return false;
    }

    public static boolean isGameObjectInteractableFromReachableTile(GameObject gameObject) {
        return runClientReadBoolean(() -> isGameObjectInteractableFromReachableTileInternal(gameObject));
    }

    private static boolean isGameObjectInteractableFromReachableTileInternal(GameObject gameObject) {
        if (gameObject == null) return false;

        final WorldView wv = Microbot.getClient().getTopLevelWorldView();
        final Player player = Microbot.getClient().getLocalPlayer();
        if (wv == null || player == null) return false;

        final WorldView objectWv = gameObject.getWorldView();
        final WorldView playerWv = player.getWorldView();
        if (objectWv == null || playerWv == null || !objectWv.isTopLevel() || !playerWv.isTopLevel()) return false;
        if (gameObject.getPlane() != wv.getPlane()) return false;

        final Point sceneMin = gameObject.getSceneMinLocation();
        final Point sceneMax = gameObject.getSceneMaxLocation();
        final LocalPoint playerLocal = player.getLocalLocation();
        if (sceneMin == null || sceneMax == null || playerLocal == null) return false;

        if (CollisionMap.ignoreCollisionPacked.contains(WorldPointUtil.packWorldPoint(gameObject.getWorldLocation()))) return true;

        final int[][] flags = getFlagsInternal();
        if (flags == null) return false;

        return canInteractWithFootprintFromReachableTile(flags,
                reachableFrom(flags, playerLocal.getSceneX(), playerLocal.getSceneY()),
                sceneMin.getX(), sceneMin.getY(), sceneMax.getX(), sceneMax.getY());
    }

    static boolean canInteractWithFootprintFromReachableTile(int[][] flags, boolean[][] reachable,
                                                             int minX, int minY, int maxX, int maxY) {
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                if (canInteractFromReachableTile(flags, reachable, x, y, 0)) return true;
            }
        }
        return false;
    }

    private static boolean isBehindWallFace(int wallOrientation, int dx, int dy) {
        for (int[] edge : WALL_EDGES) {
            if ((wallOrientation & edge[0]) != 0 && edge[1] == -dx && edge[2] == -dy) return true;
        }
        return false;
    }

    private static final int[][] WALL_EDGES = {
            {1, -1, 0}, {2, 0, 1}, {4, 1, 0}, {8, 0, -1},
            {16, -1, 0}, {16, 0, 1}, {32, 1, 0}, {32, 0, 1},
            {64, 1, 0}, {64, 0, -1}, {128, -1, 0}, {128, 0, -1}
    };

    private static final int[][] CARDINAL_SIDES = {
            {-1, 0, CollisionDataFlag.BLOCK_MOVEMENT_EAST, CollisionDataFlag.BLOCK_MOVEMENT_WEST},
            {1, 0, CollisionDataFlag.BLOCK_MOVEMENT_WEST, CollisionDataFlag.BLOCK_MOVEMENT_EAST},
            {0, -1, CollisionDataFlag.BLOCK_MOVEMENT_NORTH, CollisionDataFlag.BLOCK_MOVEMENT_SOUTH},
            {0, 1, CollisionDataFlag.BLOCK_MOVEMENT_SOUTH, CollisionDataFlag.BLOCK_MOVEMENT_NORTH}
    };

    /**
     * Checks if any of the tiles immediately surrounding the given object are walkable & reachable.
     * The object is defined by its position (worldPoint) and its size (sizeX x sizeY).
     *
     * @param worldPoint The central point of the object.
     * @param sizeX      The size of the object along the X-axis.
     * @param sizeY      The size of the object along the Y-axis.
     * @return true if any surrounding tile is walkable, false otherwise.
     */
    public static boolean areSurroundingTilesWalkable(WorldPoint worldPoint, int sizeX, int sizeY) {
        return runClientReadBoolean(() -> areSurroundingTilesWalkableInternal(worldPoint, sizeX, sizeY));
    }

    private static boolean areSurroundingTilesWalkableInternal(WorldPoint worldPoint, int sizeX, int sizeY) {
        int plane = worldPoint.getPlane();

        // Calculate the boundaries of the object
        int minX = worldPoint.getX() - (sizeX - 1) / 2;
        int minY = worldPoint.getY() - (sizeY - 1) / 2;
        int maxX = minX + sizeX - 1;
        int maxY = minY + sizeY - 1;

        // Loop over the tiles surrounding the object
        for (int x = minX - 1; x <= maxX + 1; x++) {
            for (int y = minY - 1; y <= maxY + 1; y++) {
                // Skip the tiles that are part of the object itself
                if (x >= minX && x <= maxX && y >= minY && y <= maxY) {
                    continue;
                }

                // Check if the surrounding tile is walkable
                if (isTileReachableInternal(new WorldPoint(x, y, plane))) {
                    return true;
                }
            }
        }

        return false;
    }

    /**
     * This method checks if the given coordinates (x, y) are within the valid bounds
     * of the game world grid. It ensures that the coordinates are non-negative and
     * within the range of the grid dimensions (0 to 103 for both x and y).
     *
     * The method is used to prevent out-of-bounds errors when accessing world tiles
     * by ensuring that the coordinates provided for the tile are within the valid
     * range before performing further operations.
     *
     * @param x The x-coordinate of the tile to check.
     * @param y The y-coordinate of the tile to check.
     * @return True if the coordinates are within bounds (0 <= x, y < {@code FLAG_DATA_SIZE}), otherwise false.
     */
    private static boolean isWithinBounds(int x, int y) {
        return x >= 0 && y >= 0 && x < FLAG_DATA_SIZE && y < FLAG_DATA_SIZE;
    }

    /**
     * This method checks a neighboring tile and adds it to the queue if it is valid
     * and not blocked for movement. It considers both the current tile's collision
     * data and the neighboring tile’s collision flags to determine whether movement
     * in the specified direction (dx, dy) is possible. The method ensures the neighboring
     * tile is within bounds, hasn't been visited, and doesn't have movement restrictions
     * (such as full-block movement or movement in the specified direction).
     *
     * The method performs a bitwise check on the tile’s flags to determine if movement
     * in the given direction is allowed and ensures that the neighboring tile is not
     * already visited before adding it to the queue.
     *
     * @param queue The queue that stores the coordinates of tiles to be visited.
     * @param visited A 2D boolean array tracking which tiles have already been visited.
     * @param flags A 2D array containing the collision flags for each tile.
     * @param x The current tile’s x-coordinate.
     * @param y The current tile’s y-coordinate.
     * @param dx The change in x-coordinate for the neighboring tile.
     * @param dy The change in y-coordinate for the neighboring tile.
     * @param blockMovementFlag The collision flag that blocks movement in a given direction.
     */
    private static void checkAndAddNeighbour(ArrayDeque<Integer> queue, boolean[][] visited, int[][] flags, int x, int y, int dx, int dy, int blockMovementFlag) {
        int nx = x + dx;
        int ny = y + dy;

        if (isWithinBounds(nx, ny) && !visited[nx][ny] && (flags[x][y] & blockMovementFlag) == 0 && (flags[nx][ny] & CollisionDataFlag.BLOCK_MOVEMENT_FULL) == 0) {
            queue.add((nx << 16) | ny);
            visited[nx][ny] = true;
        }
    }

    /**
     * This method checks whether a given WorldPoint has been visited during the
     * traversal of the game world. It calculates the tile’s local coordinates relative
     * to the base coordinates, considering whether the client is in an instanced region
     * or not. The method then checks if the calculated coordinates are within bounds
     * and if the tile has been marked as visited in the provided visited array.
     *
     * The method ensures that the given WorldPoint corresponds to a valid tile on
     * the game map by verifying if its coordinates fall within the bounds of the
     * world grid, and if so, it checks whether that tile has already been visited
     * during the search or traversal process.
     *
     * @param worldPoint The WorldPoint representing the tile to check for visit status.
     * @param visited A 2D boolean array tracking visited tiles during world traversal.
     * @return True if the tile has been visited and is within bounds, otherwise false.
     */
    private static boolean isVisited(WorldPoint worldPoint, boolean[][] visited) {
        int baseX = 0;
        int baseY = 0;
        int x = 0;
        int y = 0;
        if (Microbot.getClient().getTopLevelWorldView().getScene().isInstance()) {
            LocalPoint localPoint = Rs2LocalPoint.fromWorldInstance(worldPoint);
            if (localPoint == null) {
                return false;
            }
            x = localPoint.getSceneX();
            y = localPoint.getSceneY();
        } else {
            baseX = Microbot.getClient().getTopLevelWorldView().getBaseX();
            baseY = Microbot.getClient().getTopLevelWorldView().getBaseY();
            x = worldPoint.getX() - baseX;
            y = worldPoint.getY() - baseY;
        }


        return isWithinBounds(x, y) && visited[x][y];
    }

    /**
     * Gets the neighboring tile in the specified direction from the source tile.
     * <p>
     * This method calculates the neighboring tile based on the given direction
     * (NORTH, SOUTH, EAST, WEST) and returns the corresponding WorldPoint.
     *
     * @param direction The direction in which to find the neighboring tile.
     * @param source    The source tile from which to find the neighboring tile.
     *
     * @return The neighboring tile in the specified direction.
     *
     * @throws IllegalArgumentException if the direction is not one of the expected values.
     */
    private static WorldPoint getNeighbour(Direction direction, WorldPoint source) {
        switch (direction) {
            case NORTH:
                return source.dy(1);
            case SOUTH:
                return source.dy(-1);
            case WEST:
                return source.dx(-1);
            case EAST:
                return source.dx(1);
            default:
                throw new IllegalArgumentException();
        }
    }

    /**
     * Finds the nearest walkable tile from the given source tile.
     * <p>
     * This method iterates through all possible directions (NORTH, SOUTH, EAST, WEST)
     * from the source tile and checks if the neighboring tile in that direction is walkable.
     * If a walkable tile is found, it is returned.
     *
     * @param source The source tile from which to find the nearest walkable tile.
     *
     * @return The nearest walkable tile, or null if no walkable tile is found.
     */
    public static WorldPoint getNearestWalkableTile(WorldPoint source) {
        return runClientRead(() -> getNearestWalkableTileWorldInternal(source), null);
    }

    private static WorldPoint getNearestWalkableTileWorldInternal(WorldPoint source) {
        for (Direction direction : Direction.values()) {
            WorldPoint neighbour = getNeighbour(direction, source);
            if (neighbour.equals(Rs2Player.getWorldLocation())) continue;
            if (isWalkableWorldPointInternal(neighbour)) {
                return neighbour;
            }
        }

        return null;
    }

    /**
     * This method attempts to find the nearest walkable tile from a given source
     * tile that has a line of sight, meaning there are no obstacles or walls blocking
     * the path. It first checks if the source tile itself is walkable, considering
     * both its tile validity and whether it is free of obstacles. If the source tile
     * is walkable, it is returned immediately.
     *
     * If the source tile is not walkable, the method checks the neighboring tiles
     * in all directions (north, south, east, west, etc.) to find the closest walkable
     * tile. It excludes the player’s current location from being considered as a
     * valid neighbor. The method ensures that each neighbor is not blocked by walls
     * and that it is valid and walkable, or alternatively a bank booth.
     *
     * If no walkable tile is found, the method returns null.
     *
     * @param source The WorldPoint representing the source tile from which to
     *               search for a walkable neighbor.
     * @return The nearest walkable tile with a line of sight, or null if no such
     *         tile is found.
     */
    public static WorldPoint getNearestWalkableTileWithLineOfSight(WorldPoint source) {
        return runClientRead(() -> getNearestWalkableTileWithLineOfSightInternal(source), null);
    }

    private static WorldPoint getNearestWalkableTileWithLineOfSightInternal(WorldPoint source) {
        final WorldView wv = Microbot.getClient().getTopLevelWorldView();
        if (wv == null) return null;

        // check if source is walkable
        if (!tileHasWallsInternal(source)
                && isValidTileInternal(getTileInternal(source.getX(), source.getY()))
                && (isWalkableLocalInternal(LocalPoint.fromWorld(wv, source.getX(), source.getY())) || isBankBoothInternal(source))) {
            return source;
        }
        //check if neightbours are walkable
        for (Direction direction : Direction.values()) {
            WorldPoint neighbour = getNeighbour(direction, source);
            if (neighbour.equals(Rs2Player.getWorldLocation())) continue;
            if (!tileHasWallsInternal(neighbour)
                    && isValidTileInternal(getTileInternal(neighbour.getX(), neighbour.getY()))
                    && (isWalkableLocalInternal(LocalPoint.fromWorld(wv, neighbour.getX(), neighbour.getY())) || isBankBoothInternal(neighbour))) {
                return neighbour;
            }
        }

        return null;
    }

    /**
     * Finds the nearest walkable tile around a specified game object that the player can interact with.
     *
     * <p>This method calculates the closest walkable tile adjacent to the given game object, considering the player's current position.
     * It ensures that both the player and the object are on the same plane before proceeding. The method retrieves interactable points
     * around the object, filters out non-walkable tiles, and selects the closest one to the player.</p>
     *
     * @param tileObject The {@link GameObject} for which to find the nearest walkable tile.
     * @return An {@link Rs2WorldPoint} representing the nearest walkable tile around the object, or {@code null} if none are found.
     */
    public static Rs2WorldPoint getNearestWalkableTile(GameObject tileObject) {
        return runClientRead(() -> getNearestWalkableTileForObjectInternal(tileObject), null);
    }

    private static Rs2WorldPoint getNearestWalkableTileForObjectInternal(GameObject tileObject) {
        // Cache player's location and top-level world view
        Rs2WorldPoint playerLocation = Rs2Player.getRs2WorldPoint();
        WorldView topLevelWorldView = Microbot.getClient().getTopLevelWorldView();

        // Check if player and object are on the same plane
        if (playerLocation.getWorldPoint() == null || playerLocation.getPlane() != tileObject.getWorldLocation().getPlane()) {
            return null;
        }

        // Get the world area of the game object
        Rs2WorldArea gameObjectArea = new Rs2WorldArea(Objects.requireNonNull(new Rs2TileObjectModel(tileObject).getWorldArea()));

        // Get interactable points around the game object
        List<WorldPoint> interactablePoints = getInteractablePoints(gameObjectArea, topLevelWorldView);

        if (interactablePoints.isEmpty()) {
            return null; // No interactable points found
        }

        // Filter points that are walkable
        List<WorldPoint> walkablePoints = interactablePoints.stream()
                .filter(Rs2Tile::isWalkableWorldPointInternal)
                .collect(Collectors.toList());

        if (walkablePoints.isEmpty()) {
            return null; // No walkable points available
        }

        // Find the nearest walkable interact point to the player
        WorldPoint nearestPoint = walkablePoints.stream()
                .min(Comparator.comparingInt(wp -> Rs2WorldPoint.quickDistance(playerLocation.getWorldPoint(), wp)))
                .orElse(null);

        return new Rs2WorldPoint(nearestPoint);
    }

    /**
     * Retrieves a list of interactable points around a given game object area.
     *
     * <p>This method calculates interactable points around the specified game object area. If no initial interactable points
     * are found, it expands the area and collects new points, excluding those within the original object area. It also filters out
     * points from which the object cannot be reached via melee attacks or points that have walls obstructing interaction.</p>
     *
     * @param gameObjectArea   The {@link Rs2WorldArea} representing the area of the game object.
     * @param topLevelWorldView The top-level {@link WorldView} of the game client.
     * @return A {@link List} of {@link WorldPoint} objects that are interactable around the game object.
     */
    private static List<WorldPoint> getInteractablePoints(Rs2WorldArea gameObjectArea, WorldView topLevelWorldView) {
        // Get initial interactable points
        List<WorldPoint> interactablePoints = new ArrayList<>(gameObjectArea.getInteractable());

        if (interactablePoints.isEmpty()) {
            // If no interactable points, expand the area and get new points
            Rs2WorldArea expandedArea = gameObjectArea.offset(1);
            interactablePoints = expandedArea.toWorldPointList();

            // Remove points inside the game object area
            interactablePoints.removeIf(gameObjectArea::contains);

            // Remove points from which the object cannot be melee'd
            interactablePoints.removeIf(point -> !gameObjectArea.canMelee(topLevelWorldView, new Rs2WorldArea(point.toWorldArea())));
        } else {
            // Filter points from which the object can be melee'd
            interactablePoints = interactablePoints.stream()
                    .filter(point -> gameObjectArea.canMelee(topLevelWorldView, new Rs2WorldArea(point.toWorldArea())))
                    .collect(Collectors.toList());

            if (interactablePoints.isEmpty()) {
                // If no melee points, remove points with walls
                interactablePoints = gameObjectArea.getInteractable();
                interactablePoints.removeIf(Rs2Tile::tileHasWallsInternal);
            }
        }

        return interactablePoints;
    }

    /**
     * This method checks if the given tile (WorldPoint) contains any walls or
     * obstacles by searching through the game’s wall objects. It filters the
     * list of wall objects to find any that match the provided source tile's
     * location. If a wall object is found at the specified location, the method
     * returns true, indicating that the tile has walls; otherwise, it returns false.
     *
     * The method utilizes the stream API to filter the wall objects and check if
     * any of them match the WorldPoint provided. If no matching wall object is
     * found, the tile is considered free of walls.
     *
     * @param source The WorldPoint representing the tile to check for walls.
     * @return True if the tile has walls or obstacles, false otherwise.
     */
    public static boolean tileHasWalls(WorldPoint source) {
        return runClientReadBoolean(() -> tileHasWallsInternal(source));
    }

    private static boolean tileHasWallsInternal(WorldPoint source) {
        return Microbot.getRs2TileObjectCache().query()
                .fromWorldView()
                .ofType(TileObjectType.WALL)
                .where(x -> Objects.equals(source, x.getRuneLiteWorldLocation()))
                .first() != null;
    }

    /**
     * This method checks if the given tile (WorldPoint) contains a bank booth.
     * It searches through the game’s game objects to find any object that matches
     * the specified location. If a game object is found at the given WorldPoint,
     * the method retrieves its object composition and checks if its name is "bank booth".
     *
     * If the object at the tile is a bank booth (case-insensitive), the method
     * returns true; otherwise, it returns false. If no game object is found at
     * the specified location, the method returns false.
     *
     * @param source The WorldPoint representing the tile to check for a bank booth.
     * @return True if the tile contains a bank booth, false otherwise.
     */
    public static boolean isBankBooth(WorldPoint source) {
        return runClientReadBoolean(() -> isBankBoothInternal(source));
    }

    private static boolean isBankBoothInternal(WorldPoint source) {
        Rs2TileObjectModel gameObject = Microbot.getRs2TileObjectCache().query()
                .fromWorldView()
                .ofType(TileObjectType.GAME)
                .where(x -> Objects.equals(source, x.getRuneLiteWorldLocation()))
                .first();
        return gameObject != null && "bank booth".equalsIgnoreCase(gameObject.getName());
    }

    /**
     * This method retrieves the tile at the specified coordinates (x, y) on the current plane.
     * It first creates a WorldPoint for the given coordinates and checks if the point is within
     * the scene using the `isInScene` method. If the WorldPoint is valid and within the scene,
     * it converts the WorldPoint to a LocalPoint, then retrieves and returns the corresponding
     * Tile from the game scene.
     *
     * If the WorldPoint is out of bounds or the LocalPoint is null, the method returns null
     * to indicate that no valid tile is found at the given coordinates.
     *
     * @param x The x-coordinate of the tile.
     * @param y The y-coordinate of the tile.
     * @return The Tile at the specified coordinates, or null if the tile is invalid or not in the scene.
     */
    public static Tile getTile(int x, int y) {
        return runClientRead(() -> getTileInternal(x, y), null);
    }

    private static Tile getTileInternal(int x, int y) {
        WorldPoint worldPoint = new WorldPoint(x, y, Microbot.getClient().getTopLevelWorldView().getPlane());
        LocalPoint localPoint;

        if (Microbot.getClient().getTopLevelWorldView().getScene().isInstance()) {
            localPoint = Rs2LocalPoint.fromWorldInstance(worldPoint);
        } else {
            localPoint = LocalPoint.fromWorld(Microbot.getClient().getTopLevelWorldView(), worldPoint);
        }

        if (localPoint == null) return null;

        return Microbot.getClient().getTopLevelWorldView().getScene().getTiles()[worldPoint.getPlane()][localPoint.getSceneX()][localPoint.getSceneY()];
    }

    /**
     * This method checks if the given Tile is valid for movement. It retrieves the collision
     * flags for the tile’s location from the game’s collision map and checks if any movement
     * restrictions are applied. The method returns true if the tile has no movement flags
     * (i.e., it is not blocked), indicating the tile is valid for movement. Otherwise, it returns
     * false if the tile is blocked by movement flags.
     *
     * The method utilizes the collision map for the current plane and the `MovementFlag` class
     * to determine whether the tile is accessible or restricted by obstacles.
     *
     * @param tile The Tile to check for validity.
     * @return True if the tile is valid (not blocked by movement restrictions), false otherwise.
     */
    public static boolean isValidTile(Tile tile) {
        return runClientReadBoolean(() -> isValidTileInternal(tile));
    }

    private static boolean isValidTileInternal(Tile tile) {
        if (tile == null) return false;
        int[][] flags = Microbot.getClient().getCollisionMaps()[Microbot.getClient().getPlane()].getFlags();
        int data = flags[tile.getSceneLocation().getX()][tile.getSceneLocation().getY()];

        Set<MovementFlag> movementFlags = MovementFlag.getSetFlags(data);

        if (movementFlags.isEmpty())
        {
            return true;
        }
        return false;
    }

    /**
     * This method finds a path from the source tile to the destination tile using BFS.
     * Unlike the checkpoint method, this version returns every single tile along the path.
     * It performs a breadth-first search with collision checking, and then backtracks from the
     * destination (or closest reachable tile) to the source, adding each tile encountered.
     *
     * @param source The starting tile.
     * @param other The destination tile.
     * @return A list of tiles representing every step from the source to the destination,
     *         or null if no path is found.
     */
    public static List<Tile> fullPathTo(Tile source, Tile other) {
        return runClientRead(() -> fullPathToInternal(source, other), null);
    }

    private static List<Tile> fullPathToInternal(Tile source, Tile other) {
        if (source == null || other == null) {
            return null;
        }
        int z = source.getPlane();
        if (z != other.getPlane()) {
            return null;
        }

        CollisionData[] collisionData = Microbot.getClient().getTopLevelWorldView().getCollisionMaps();
        if (collisionData == null) {
            return null;
        }

        int[][] directions = new int[128][128];
        int[][] distances = new int[128][128];
        int[] bufferX = new int[4096];
        int[] bufferY = new int[4096];

        // Initialize the directions and distances arrays
        for (int i = 0; i < 128; ++i) {
            for (int j = 0; j < 128; ++j) {
                directions[i][j] = 0;
                distances[i][j] = Integer.MAX_VALUE;
            }
        }

        Point p1 = source.getSceneLocation();
        Point p2 = other.getSceneLocation();

        int middleX = p1.getX();
        int middleY = p1.getY();
        int currentX = middleX;
        int currentY = middleY;
        int offsetX = 64;
        int offsetY = 64;

        // Start position: mark as visited
        directions[offsetX][offsetY] = 99;
        distances[offsetX][offsetY] = 0;
        int index1 = 0;
        bufferX[0] = currentX;
        int index2 = 1;
        bufferY[0] = currentY;
        int[][] collisionDataFlags = collisionData[z].getFlags();

        boolean isReachable = false;

        // BFS search for the destination tile
        while (index1 != index2) {
            currentX = bufferX[index1];
            currentY = bufferY[index1];
            index1 = (index1 + 1) & 4095;
            int currentMapX = currentX - middleX + offsetX;
            int currentMapY = currentY - middleY + offsetY;

            if ((currentX == p2.getX()) && (currentY == p2.getY())) {
                isReachable = true;
                break;
            }

            int currentDistance = distances[currentMapX][currentMapY] + 1;

            // Check all eight possible directions:
            // West
            if (currentMapX > 0 && directions[currentMapX - 1][currentMapY] == 0 &&
                    (collisionDataFlags[currentX - 1][currentY] & 19136776) == 0) {
                bufferX[index2] = currentX - 1;
                bufferY[index2] = currentY;
                index2 = (index2 + 1) & 4095;
                directions[currentMapX - 1][currentMapY] = 2;
                distances[currentMapX - 1][currentMapY] = currentDistance;
            }
            // East
            if (currentMapX < 127 && directions[currentMapX + 1][currentMapY] == 0 &&
                    (collisionDataFlags[currentX + 1][currentY] & 19136896) == 0) {
                bufferX[index2] = currentX + 1;
                bufferY[index2] = currentY;
                index2 = (index2 + 1) & 4095;
                directions[currentMapX + 1][currentMapY] = 8;
                distances[currentMapX + 1][currentMapY] = currentDistance;
            }
            // South
            if (currentMapY > 0 && directions[currentMapX][currentMapY - 1] == 0 &&
                    (collisionDataFlags[currentX][currentY - 1] & 19136770) == 0) {
                bufferX[index2] = currentX;
                bufferY[index2] = currentY - 1;
                index2 = (index2 + 1) & 4095;
                directions[currentMapX][currentMapY - 1] = 1;
                distances[currentMapX][currentMapY - 1] = currentDistance;
            }
            // North
            if (currentMapY < 127 && directions[currentMapX][currentMapY + 1] == 0 &&
                    (collisionDataFlags[currentX][currentY + 1] & 19136800) == 0) {
                bufferX[index2] = currentX;
                bufferY[index2] = currentY + 1;
                index2 = (index2 + 1) & 4095;
                directions[currentMapX][currentMapY + 1] = 4;
                distances[currentMapX][currentMapY + 1] = currentDistance;
            }
            // South-West
            if (currentMapX > 0 && currentMapY > 0 && directions[currentMapX - 1][currentMapY - 1] == 0 &&
                    (collisionDataFlags[currentX - 1][currentY - 1] & 19136782) == 0 &&
                    (collisionDataFlags[currentX - 1][currentY] & 19136776) == 0 &&
                    (collisionDataFlags[currentX][currentY - 1] & 19136770) == 0) {
                bufferX[index2] = currentX - 1;
                bufferY[index2] = currentY - 1;
                index2 = (index2 + 1) & 4095;
                directions[currentMapX - 1][currentMapY - 1] = 3;
                distances[currentMapX - 1][currentMapY - 1] = currentDistance;
            }
            // North-West
            if (currentMapX > 0 && currentMapY < 127 && directions[currentMapX - 1][currentMapY + 1] == 0 &&
                    (collisionDataFlags[currentX - 1][currentY + 1] & 19136824) == 0 &&
                    (collisionDataFlags[currentX - 1][currentY] & 19136776) == 0 &&
                    (collisionDataFlags[currentX][currentY + 1] & 19136800) == 0) {
                bufferX[index2] = currentX - 1;
                bufferY[index2] = currentY + 1;
                index2 = (index2 + 1) & 4095;
                directions[currentMapX - 1][currentMapY + 1] = 6;
                distances[currentMapX - 1][currentMapY + 1] = currentDistance;
            }
            // South-East
            if (currentMapX < 127 && currentMapY > 0 && directions[currentMapX + 1][currentMapY - 1] == 0 &&
                    (collisionDataFlags[currentX + 1][currentY - 1] & 19136899) == 0 &&
                    (collisionDataFlags[currentX + 1][currentY] & 19136896) == 0 &&
                    (collisionDataFlags[currentX][currentY - 1] & 19136770) == 0) {
                bufferX[index2] = currentX + 1;
                bufferY[index2] = currentY - 1;
                index2 = (index2 + 1) & 4095;
                directions[currentMapX + 1][currentMapY - 1] = 9;
                distances[currentMapX + 1][currentMapY - 1] = currentDistance;
            }
            // North-East
            if (currentMapX < 127 && currentMapY < 127 && directions[currentMapX + 1][currentMapY + 1] == 0 &&
                    (collisionDataFlags[currentX + 1][currentY + 1] & 19136992) == 0 &&
                    (collisionDataFlags[currentX + 1][currentY] & 19136896) == 0 &&
                    (collisionDataFlags[currentX][currentY + 1] & 19136800) == 0) {
                bufferX[index2] = currentX + 1;
                bufferY[index2] = currentY + 1;
                index2 = (index2 + 1) & 4095;
                directions[currentMapX + 1][currentMapY + 1] = 12;
                distances[currentMapX + 1][currentMapY + 1] = currentDistance;
            }
        }

        // If the destination wasn't directly reached, find the closest reachable tile within a 21x21 area.
        if (!isReachable) {
            int upperboundDistance = Integer.MAX_VALUE;
            int pathLength = Integer.MAX_VALUE;
            int checkRange = 10;
            int approxDestinationX = p2.getX();
            int approxDestinationY = p2.getY();
            for (int i = approxDestinationX - checkRange; i <= approxDestinationX + checkRange; ++i) {
                for (int j = approxDestinationY - checkRange; j <= approxDestinationY + checkRange; ++j) {
                    int currentMapX = i - middleX + offsetX;
                    int currentMapY = j - middleY + offsetY;
                    if (currentMapX >= 0 && currentMapY >= 0 &&
                            currentMapX < 128 && currentMapY < 128 && distances[currentMapX][currentMapY] < 100) {

                        int deltaX = Math.abs(i - approxDestinationX);
                        int deltaY = Math.abs(j - approxDestinationY);
                        int distanceSquared = deltaX * deltaX + deltaY * deltaY;

                        if (distanceSquared < upperboundDistance ||
                                (distanceSquared == upperboundDistance && distances[currentMapX][currentMapY] < pathLength)) {
                            upperboundDistance = distanceSquared;
                            pathLength = distances[currentMapX][currentMapY];
                            currentX = i;
                            currentY = j;
                        }
                    }
                }
            }
            if (upperboundDistance == Integer.MAX_VALUE) {
                return null;
            }
        }

        // Backtrack from the found destination (or closest tile) to the source,
        // adding every tile along the path.
        List<Tile> fullPath = new ArrayList<>();
        Tile[][][] tiles = Microbot.getClient().getScene().getTiles();
        fullPath.add(tiles[source.getPlane()][currentX][currentY]);

        while (p1.getX() != currentX || p1.getY() != currentY) {
            int direction = directions[currentX - middleX + offsetX][currentY - middleY + offsetY];
            if ((direction & 2) != 0) {
                ++currentX;
            } else if ((direction & 8) != 0) {
                --currentX;
            }
            if ((direction & 1) != 0) {
                ++currentY;
            } else if ((direction & 4) != 0) {
                --currentY;
            }
            fullPath.add(tiles[source.getPlane()][currentX][currentY]);
        }

        // The backtracked path runs from the destination (or nearest tile) back to the source,
        // so we reverse it to have the path go from source to destination.
        Collections.reverse(fullPath);
        return fullPath;
    }


    /**
     * This method attempts to find a path from the source tile to the destination tile
     * using a pathfinding algorithm. It employs a breadth-first search (BFS) approach
     * that considers the game's collision data and movement restrictions for each tile.
     * The method calculates the shortest possible path to the target tile while accounting
     * for walkability, obstacles, and the ability to traverse tiles in all directions (north,
     * south, east, west, and diagonal directions). It returns a list of tiles representing the
     * path from the source to the destination.
     *
     * The algorithm checks the walkability of each tile by evaluating the collision flags for
     * each tile and moves through the tiles that are not blocked. If the target tile is unreachable,
     * the method attempts to find the closest reachable tile within a 21x21 area surrounding the target
     * tile.
     *
     * If a valid path is found, the method traces the path from the destination back to the source
     * using the directions and distances calculated during the search. It then constructs and returns
     * a list of checkpoint tiles along the path (up to a maximum of 25 tiles).
     *
     * @param source The starting tile from which to find the path.
     * @param other The destination tile to reach.
     * @return A list of tiles representing the path from source to destination, or null if no path is found.
     */
    public static List<Tile> pathTo(Tile source, Tile other) {
        return runClientRead(() -> pathToInternal(source, other), null);
    }

    private static List<Tile> pathToInternal(Tile source, Tile other) {
        if (source == null || other == null)
        {
            return null;
        }
        int z = source.getPlane();
        if (z != other.getPlane())
        {
            return null;
        }

        CollisionData[] collisionData = Microbot.getClient().getTopLevelWorldView().getCollisionMaps();
        if (collisionData == null)
        {
            return null;
        }

        int[][] directions = DIRECTIONS_TL.get();
        int[][] distances = DISTANCES_TL.get();
        int[] bufferX = BUFFER_X_TL.get();
        int[] bufferY = BUFFER_Y_TL.get();

        for (int i = 0; i < 128; ++i)
        {
            Arrays.fill(directions[i], 0);
            Arrays.fill(distances[i], Integer.MAX_VALUE);
        }

        Point p1 = source.getSceneLocation();
        Point p2 = other.getSceneLocation();

        int middleX = p1.getX();
        int middleY = p1.getY();
        int currentX = middleX;
        int currentY = middleY;
        int offsetX = 64;
        int offsetY = 64;
        // Initialise directions and distances for starting tile
        directions[offsetX][offsetY] = 99;
        distances[offsetX][offsetY] = 0;
        int index1 = 0;
        bufferX[0] = currentX;
        int index2 = 1;
        bufferY[0] = currentY;
        int[][] collisionDataFlags = collisionData[z].getFlags();

        boolean isReachable = false;

        while (index1 != index2)
        {
            currentX = bufferX[index1];
            currentY = bufferY[index1];
            index1 = index1 + 1 & 4095;
            // currentX is for the local coordinate while currentMapX is for the index in the directions and distances arrays
            int currentMapX = currentX - middleX + offsetX;
            int currentMapY = currentY - middleY + offsetY;
            if ((currentX == p2.getX()) && (currentY == p2.getY()))
            {
                isReachable = true;
                break;
            }

            int currentDistance = distances[currentMapX][currentMapY] + 1;
            if (currentMapX > 0 && directions[currentMapX - 1][currentMapY] == 0 && (collisionDataFlags[currentX - 1][currentY] & 19136776) == 0)
            {
                // Able to move 1 tile west
                bufferX[index2] = currentX - 1;
                bufferY[index2] = currentY;
                index2 = index2 + 1 & 4095;
                directions[currentMapX - 1][currentMapY] = 2;
                distances[currentMapX - 1][currentMapY] = currentDistance;
            }

            if (currentMapX < 127 && directions[currentMapX + 1][currentMapY] == 0 && (collisionDataFlags[currentX + 1][currentY] & 19136896) == 0)
            {

                // Able to move 1 tile east
                bufferX[index2] = currentX + 1;
                bufferY[index2] = currentY;
                index2 = index2 + 1 & 4095;
                directions[currentMapX + 1][currentMapY] = 8;
                distances[currentMapX + 1][currentMapY] = currentDistance;
            }

            if (currentMapY > 0 && directions[currentMapX][currentMapY - 1] == 0 && (collisionDataFlags[currentX][currentY - 1] & 19136770) == 0)
            {
                // Able to move 1 tile south
                bufferX[index2] = currentX;
                bufferY[index2] = currentY - 1;
                index2 = index2 + 1 & 4095;
                directions[currentMapX][currentMapY - 1] = 1;
                distances[currentMapX][currentMapY - 1] = currentDistance;
            }

            if (currentMapY < 127 && directions[currentMapX][currentMapY + 1] == 0 && (collisionDataFlags[currentX][currentY + 1] & 19136800) == 0)
            {
                // Able to move 1 tile north
                bufferX[index2] = currentX;
                bufferY[index2] = currentY + 1;
                index2 = index2 + 1 & 4095;
                directions[currentMapX][currentMapY + 1] = 4;
                distances[currentMapX][currentMapY + 1] = currentDistance;
            }

            if (currentMapX > 0 && currentMapY > 0 && directions[currentMapX - 1][currentMapY - 1] == 0 && (collisionDataFlags[currentX - 1][currentY - 1] & 19136782) == 0 && (collisionDataFlags[currentX - 1][currentY] & 19136776) == 0 && (collisionDataFlags[currentX][currentY - 1] & 19136770) == 0)
            {
                // Able to move 1 tile south-west
                bufferX[index2] = currentX - 1;
                bufferY[index2] = currentY - 1;
                index2 = index2 + 1 & 4095;
                directions[currentMapX - 1][currentMapY - 1] = 3;
                distances[currentMapX - 1][currentMapY - 1] = currentDistance;
            }

            if (currentMapX > 0 && currentMapY < 127 && directions[currentMapX - 1][currentMapY + 1] == 0 && (collisionDataFlags[currentX - 1][currentY + 1] & 19136824) == 0 && (collisionDataFlags[currentX - 1][currentY] & 19136776) == 0 && (collisionDataFlags[currentX][currentY + 1] & 19136800) == 0)
            {
                // Able to move 1 tile north-west
                bufferX[index2] = currentX - 1;
                bufferY[index2] = currentY + 1;
                index2 = index2 + 1 & 4095;
                directions[currentMapX - 1][currentMapY + 1] = 6;
                distances[currentMapX - 1][currentMapY + 1] = currentDistance;
            }

            if (currentMapX < 127 && currentMapY > 0 && directions[currentMapX + 1][currentMapY - 1] == 0 && (collisionDataFlags[currentX + 1][currentY - 1] & 19136899) == 0 && (collisionDataFlags[currentX + 1][currentY] & 19136896) == 0 && (collisionDataFlags[currentX][currentY - 1] & 19136770) == 0)
            {
                // Able to move 1 tile south-east
                bufferX[index2] = currentX + 1;
                bufferY[index2] = currentY - 1;
                index2 = index2 + 1 & 4095;
                directions[currentMapX + 1][currentMapY - 1] = 9;
                distances[currentMapX + 1][currentMapY - 1] = currentDistance;
            }

            if (currentMapX < 127 && currentMapY < 127 && directions[currentMapX + 1][currentMapY + 1] == 0 && (collisionDataFlags[currentX + 1][currentY + 1] & 19136992) == 0 && (collisionDataFlags[currentX + 1][currentY] & 19136896) == 0 && (collisionDataFlags[currentX][currentY + 1] & 19136800) == 0)
            {
                // Able to move 1 tile north-east
                bufferX[index2] = currentX + 1;
                bufferY[index2] = currentY + 1;
                index2 = index2 + 1 & 4095;
                directions[currentMapX + 1][currentMapY + 1] = 12;
                distances[currentMapX + 1][currentMapY + 1] = currentDistance;
            }
        }
        if (!isReachable)
        {
            // Try find a different reachable tile in the 21x21 area around the target tile, as close as possible to the target tile
            int upperboundDistance = Integer.MAX_VALUE;
            int pathLength = Integer.MAX_VALUE;
            int checkRange = 10;
            int approxDestinationX = p2.getX();
            int approxDestinationY = p2.getY();
            for (int i = approxDestinationX - checkRange; i <= checkRange + approxDestinationX; ++i)
            {
                for (int j = approxDestinationY - checkRange; j <= checkRange + approxDestinationY; ++j)
                {
                    int currentMapX = i - middleX + offsetX;
                    int currentMapY = j - middleY + offsetY;
                    if (currentMapX >= 0 && currentMapY >= 0 && currentMapX < 128 && currentMapY < 128 && distances[currentMapX][currentMapY] < 100)
                    {
                        int deltaX = 0;
                        if (i < approxDestinationX)
                        {
                            deltaX = approxDestinationX - i;
                        }
                        else if (i > approxDestinationX)
                        {
                            deltaX = i - (approxDestinationX);
                        }

                        int deltaY = 0;
                        if (j < approxDestinationY)
                        {
                            deltaY = approxDestinationY - j;
                        }
                        else if (j > approxDestinationY)
                        {
                            deltaY = j - (approxDestinationY);
                        }

                        int distanceSquared = deltaX * deltaX + deltaY * deltaY;
                        if (distanceSquared < upperboundDistance || distanceSquared == upperboundDistance && distances[currentMapX][currentMapY] < pathLength)
                        {
                            upperboundDistance = distanceSquared;
                            pathLength = distances[currentMapX][currentMapY];
                            currentX = i;
                            currentY = j;
                        }
                    }
                }
            }
            if (upperboundDistance == Integer.MAX_VALUE)
            {
                // No path found
                return null;
            }
        }

        // Getting path from directions and distances
        bufferX[0] = currentX;
        bufferY[0] = currentY;
        int index = 1;
        int directionNew;
        int directionOld;
        for (directionNew = directionOld = directions[currentX - middleX + offsetX][currentY - middleY + offsetY]; p1.getX() != currentX || p1.getY() != currentY; directionNew = directions[currentX - middleX + offsetX][currentY - middleY + offsetY])
        {
            if (directionNew != directionOld)
            {
                // "Corner" of the path --> new checkpoint tile
                directionOld = directionNew;
                bufferX[index] = currentX;
                bufferY[index++] = currentY;
            }

            if ((directionNew & 2) != 0)
            {
                ++currentX;
            }
            else if ((directionNew & 8) != 0)
            {
                --currentX;
            }

            if ((directionNew & 1) != 0)
            {
                ++currentY;
            }
            else if ((directionNew & 4) != 0)
            {
                --currentY;
            }
        }

        int checkpointTileNumber = 1;
        Tile[][][] tiles = Microbot.getClient().getScene().getTiles();
        List<Tile> checkpointTiles = new ArrayList<>();
        while (index-- > 0)
        {
            checkpointTiles.add(tiles[source.getPlane()][bufferX[index]][bufferY[index]]);
            if (checkpointTileNumber == 25)
            {
                // Pathfinding only supports up to the 25 first checkpoint tiles
                break;
            }
            checkpointTileNumber++;
        }
        return checkpointTiles;
    }

    /**
     * Hovers over the given tile using the natural mouse.
     *
     * @param tile The tile to hover over.
     * @return True if successfully hovered, otherwise false.
     */
    public static boolean hoverOverTile(Tile tile) {
        if (!Rs2AntibanSettings.naturalMouse) {
            if (Rs2AntibanSettings.devDebug)
                Microbot.log("Natural mouse is not enabled, can't hover");
            return false;
        }

        Rectangle clickbox = Rs2UiHelper.getTileClickbox(tile);

        // A fallback clickbox means the tile is not on screen and we should return false
        if (Rs2UiHelper.isFallbackRectangle(clickbox)) return false;
        Point point = Rs2UiHelper.getClickingPoint(clickbox, true);

        Microbot.getNaturalMouse().moveTo(point.getX(), point.getY());
        return true;
    }
}
