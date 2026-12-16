package net.runelite.client.plugins.microbot.util.reachable;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import lombok.Getter;
import net.runelite.api.Client;
import net.runelite.api.CollisionData;
import net.runelite.api.CollisionDataFlag;
import net.runelite.api.Player;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.shortestpath.WorldPointUtil;

public class Rs2Reachable {
    private static int lastUpdateTick = 0;
    private static WorldPoint lastStart;
    private static volatile Set<Integer> playerReachableTiles;
    private static volatile int playerReachableTick = -1;
    @Getter
    private static Set<Integer> reachableTiles;

    private static final int REGION_SIZE = 104;

    public static boolean isReachable(WorldPoint target) {
        if (target == null) {
            return false;
        }
        int tick = Microbot.getClient().getTickCount();
        Set<Integer> reachableTiles = playerReachableTiles;
        if (reachableTiles == null || playerReachableTick != tick) {
            reachableTiles = Microbot.getClientThread().invoke(() -> {
                Player player = Microbot.getClient().getLocalPlayer();
                return getReachableTiles(player == null ? null : player.getWorldLocation());
            });
            playerReachableTiles = reachableTiles;
            playerReachableTick = tick;
        }
        int packedPoint = WorldPointUtil.packWorldPoint(
                target.getX(),
                target.getY(),
                target.getPlane()
        );
        return reachableTiles.contains(packedPoint);
    }

    public static Set<Integer> getReachableTiles(WorldPoint start) {
        Client client = Microbot.getClient();
        int tick = client.getTickCount();

        // Reuse cache for this tick
        if (reachableTiles != null && lastUpdateTick == tick && Objects.equals(lastStart, start)) {
            return reachableTiles;
        }

        return Microbot.getClientThread().invoke(() -> {
            Client c = Microbot.getClient();
            WorldView worldView = c.getTopLevelWorldView();
            if (worldView == null) {
                reachableTiles = new HashSet<>();
                lastUpdateTick = tick;
                lastStart = start;
                return reachableTiles;
            }

            CollisionData[] collisionMaps = worldView.getCollisionMaps();
            if (collisionMaps == null) {
                reachableTiles = new HashSet<>();
                lastUpdateTick = tick;
                lastStart = start;
                return reachableTiles;
            }

            int plane = worldView.getPlane();
            int[][] collisionFlags = collisionMaps[plane].getFlags();

            boolean[][] visited = new boolean[REGION_SIZE][REGION_SIZE];
            int[] openQueue = new int[REGION_SIZE * REGION_SIZE];
            int head = 0;
            int tail = 0;

            int worldBaseX = worldView.getBaseX();
            int worldBaseY = worldView.getBaseY();

            if (start == null || start.getPlane() != plane) {
                reachableTiles = new HashSet<>();
                lastUpdateTick = tick;
                lastStart = start;
                return reachableTiles;
            }

            int localStartX = start.getX() - worldBaseX;
            int localStartY = start.getY() - worldBaseY;

            if (localStartX < 0 || localStartY < 0
                    || localStartX >= REGION_SIZE || localStartY >= REGION_SIZE) {
                reachableTiles = new HashSet<>();
                lastUpdateTick = tick;
                lastStart = start;
                return reachableTiles;
            }

            int startKey = (localStartX << 16) | localStartY;
            openQueue[tail++] = startKey;
            visited[localStartX][localStartY] = true;

            while (head < tail) {
                int tileKey = openQueue[head++];
                int localX = tileKey >> 16;
                int localY = tileKey & 0xFFFF;

                int tileFlags = collisionFlags[localX][localY];

                // South
                int southY = localY - 1;
                if (southY >= 0
                        && (tileFlags & CollisionDataFlag.BLOCK_MOVEMENT_SOUTH) == 0
                        && (collisionFlags[localX][southY] & CollisionDataFlag.BLOCK_MOVEMENT_FULL) == 0
                        && !visited[localX][southY]) {
                    openQueue[tail++] = (localX << 16) | southY;
                    visited[localX][southY] = true;
                }

                // North
                int northY = localY + 1;
                if (northY < REGION_SIZE
                        && (tileFlags & CollisionDataFlag.BLOCK_MOVEMENT_NORTH) == 0
                        && (collisionFlags[localX][northY] & CollisionDataFlag.BLOCK_MOVEMENT_FULL) == 0
                        && !visited[localX][northY]) {
                    openQueue[tail++] = (localX << 16) | northY;
                    visited[localX][northY] = true;
                }

                // West
                int westX = localX - 1;
                if (westX >= 0
                        && (tileFlags & CollisionDataFlag.BLOCK_MOVEMENT_WEST) == 0
                        && (collisionFlags[westX][localY] & CollisionDataFlag.BLOCK_MOVEMENT_FULL) == 0
                        && !visited[westX][localY]) {
                    openQueue[tail++] = (westX << 16) | localY;
                    visited[westX][localY] = true;
                }

                // East
                int eastX = localX + 1;
                if (eastX < REGION_SIZE
                        && (tileFlags & CollisionDataFlag.BLOCK_MOVEMENT_EAST) == 0
                        && (collisionFlags[eastX][localY] & CollisionDataFlag.BLOCK_MOVEMENT_FULL) == 0
                        && !visited[eastX][localY]) {
                    openQueue[tail++] = (eastX << 16) | localY;
                    visited[eastX][localY] = true;
                }
            }

            Set<Integer> reachablePackedPoints = new HashSet<>();

            for (int x = 0; x < REGION_SIZE; x++) {
                for (int y = 0; y < REGION_SIZE; y++) {
                    if (visited[x][y]) {
                        int worldX = worldBaseX + x;
                        int worldY = worldBaseY + y;
                        reachablePackedPoints.add(
                                WorldPointUtil.packWorldPoint(worldX, worldY, plane)
                        );
                    }
                }
            }

            reachableTiles = reachablePackedPoints;
            lastUpdateTick = tick;
            lastStart = start;
            return reachableTiles;
        });
    }
}
