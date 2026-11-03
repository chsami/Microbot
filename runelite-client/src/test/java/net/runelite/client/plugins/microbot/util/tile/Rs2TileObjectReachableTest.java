package net.runelite.client.plugins.microbot.util.tile;

import net.runelite.api.CollisionDataFlag;
import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class Rs2TileObjectReachableTest {

    private static final int SIZE = 104;
    private static final int WALL_WEST = 1;
    private static final int WALL_NORTH = 2;
    private static final int NO_WALL = 0;

    private static int[][] openField() {
        return new int[SIZE][SIZE];
    }

    private static void wallBetweenColumns(int[][] flags, int westX) {
        for (int y = 0; y < SIZE; y++) {
            flags[westX][y] |= CollisionDataFlag.BLOCK_MOVEMENT_EAST;
            flags[westX + 1][y] |= CollisionDataFlag.BLOCK_MOVEMENT_WEST;
        }
    }

    private static void solidColumn(int[][] flags, int x) {
        for (int y = 0; y < SIZE; y++) {
            flags[x][y] |= CollisionDataFlag.BLOCK_MOVEMENT_FULL;
        }
    }

    private static boolean reach(int[][] flags, int playerX, int playerY, int x, int y, int orientation) {
        boolean[][] reachable = Rs2Tile.reachableFrom(flags, playerX, playerY);
        return Rs2Tile.canInteractFromReachableTile(flags, reachable, x, y, orientation);
    }

    private static boolean ownTileReachable(int[][] flags, int playerX, int playerY, int x, int y) {
        return Rs2Tile.reachableFrom(flags, playerX, playerY)[x][y];
    }

    @Test
    public void wallObjectOnBlockedTileIsReachableFromTheTileItFaces() {
        int[][] flags = openField();
        solidColumn(flags, 50);
        flags[49][50] |= CollisionDataFlag.BLOCK_MOVEMENT_EAST;

        assertFalse("own-tile rule rejects the vein", ownTileReachable(flags, 40, 50, 50, 50));
        assertTrue(reach(flags, 40, 50, 50, 50, WALL_WEST));
    }

    @Test
    public void wallObjectIsUnreachableWhenNoTileBesideItIs() {
        int[][] flags = openField();
        solidColumn(flags, 50);
        wallBetweenColumns(flags, 48);
        flags[49][50] |= CollisionDataFlag.BLOCK_MOVEMENT_EAST;

        assertFalse(reach(flags, 40, 50, 50, 50, WALL_WEST));
    }

    @Test
    public void wallObjectOnBlockedTileIsUnreachableFromBehindItsFace() {
        int[][] flags = openField();
        solidColumn(flags, 50);

        assertFalse(reach(flags, 60, 50, 50, 50, WALL_WEST));
        assertTrue("same tile from the front", reach(flags, 40, 50, 50, 50, WALL_WEST));
    }

    @Test
    public void closedDoorIsReachableFromBothSides() {
        int[][] flags = openField();
        wallBetweenColumns(flags, 49);

        assertFalse("own-tile rule rejects the door from the far side", ownTileReachable(flags, 40, 50, 50, 50));
        assertTrue("far side", reach(flags, 40, 50, 50, 50, WALL_WEST));
        assertTrue("near side", reach(flags, 60, 50, 50, 50, WALL_WEST));
    }

    @Test
    public void doorBetweenTwoUnreachableRoomsStaysUnreachable() {
        int[][] flags = openField();
        wallBetweenColumns(flags, 49);
        solidColumn(flags, 30);
        solidColumn(flags, 70);

        assertFalse(reach(flags, 20, 50, 50, 50, WALL_WEST));
        assertFalse(reach(flags, 80, 50, 50, 50, WALL_WEST));
    }

    @Test
    public void doorOnNorthEdgeUsesTheTileAcrossThatEdge() {
        int[][] flags = openField();
        for (int x = 0; x < SIZE; x++) {
            flags[x][50] |= CollisionDataFlag.BLOCK_MOVEMENT_NORTH;
            flags[x][51] |= CollisionDataFlag.BLOCK_MOVEMENT_SOUTH;
        }

        assertTrue(reach(flags, 50, 60, 50, 50, WALL_NORTH));
        assertFalse("orientation decides the side", reach(flags, 50, 60, 50, 50, WALL_WEST));
    }

    @Test
    public void decorativeObjectOnWallTileIsReachableFromOpenNeighbour() {
        int[][] flags = openField();
        solidColumn(flags, 50);

        assertFalse("own-tile rule rejects the decoration", ownTileReachable(flags, 45, 50, 50, 50));
        assertTrue(reach(flags, 45, 50, 50, 50, NO_WALL));
    }

    @Test
    public void decorativeObjectBehindWallStaysUnreachable() {
        int[][] flags = openField();
        wallBetweenColumns(flags, 49);

        assertFalse(reach(flags, 40, 50, 50, 50, NO_WALL));
    }

    @Test
    public void groundObjectOnSolidTileIsReachableFromNeighbour() {
        int[][] flags = openField();
        flags[50][50] = CollisionDataFlag.BLOCK_MOVEMENT_FULL;

        assertTrue(reach(flags, 45, 45, 50, 50, NO_WALL));
    }

    private static void walledRoom(int[][] flags, int minX, int minY, int maxX, int maxY) {
        for (int y = minY; y <= maxY; y++) {
            flags[minX - 1][y] |= CollisionDataFlag.BLOCK_MOVEMENT_EAST;
            flags[minX][y] |= CollisionDataFlag.BLOCK_MOVEMENT_WEST;
            flags[maxX][y] |= CollisionDataFlag.BLOCK_MOVEMENT_EAST;
            flags[maxX + 1][y] |= CollisionDataFlag.BLOCK_MOVEMENT_WEST;
        }
        for (int x = minX; x <= maxX; x++) {
            flags[x][minY - 1] |= CollisionDataFlag.BLOCK_MOVEMENT_NORTH;
            flags[x][minY] |= CollisionDataFlag.BLOCK_MOVEMENT_SOUTH;
            flags[x][maxY] |= CollisionDataFlag.BLOCK_MOVEMENT_NORTH;
            flags[x][maxY + 1] |= CollisionDataFlag.BLOCK_MOVEMENT_SOUTH;
        }
    }

    @Test
    public void itemOnTableInsideClosedRoomIsUnreachableUntilTheDoorOpens() {
        int[][] flags = openField();
        walledRoom(flags, 48, 48, 52, 52);
        flags[50][50] |= CollisionDataFlag.BLOCK_MOVEMENT_FULL;

        assertFalse("closed door", reach(flags, 40, 50, 50, 50, NO_WALL));
        assertTrue("inside the room", reach(flags, 51, 51, 50, 50, NO_WALL));

        flags[47][50] &= ~CollisionDataFlag.BLOCK_MOVEMENT_EAST;
        flags[48][50] &= ~CollisionDataFlag.BLOCK_MOVEMENT_WEST;

        assertTrue("open door", reach(flags, 40, 50, 50, 50, NO_WALL));
    }

    @Test
    public void standingTileForItemOnTableIsInsideTheRoomNotAcrossTheWall() {
        int[][] flags = openField();
        walledRoom(flags, 48, 48, 52, 52);
        flags[52][50] |= CollisionDataFlag.BLOCK_MOVEMENT_FULL;

        int[] offset = Rs2Tile.standingOffsetBeside(flags, 52, 50, 1, 0);

        assertNotNull(offset);
        assertFalse("hallway tile across the wall", offset[0] == 1 && offset[1] == 0);
        int standX = 52 + offset[0];
        int standY = 50 + offset[1];
        assertTrue("item usable from the standing tile", reach(flags, standX, standY, 52, 50, NO_WALL));
    }

    @Test
    public void standingTileIsTheTargetWhenItIsWalkable() {
        assertArrayEquals(new int[]{0, 0}, Rs2Tile.standingOffsetBeside(openField(), 50, 50, 5, 5));
    }

    @Test
    public void standingTileIsTheSideNearestThePlayer() {
        int[][] flags = openField();
        flags[50][50] |= CollisionDataFlag.BLOCK_MOVEMENT_FULL;

        assertArrayEquals(new int[]{0, 1}, Rs2Tile.standingOffsetBeside(flags, 50, 50, 0, 6));
        assertArrayEquals(new int[]{-1, 0}, Rs2Tile.standingOffsetBeside(flags, 50, 50, -6, 0));
    }

    @Test
    public void noStandingTileWhenEverySideIsWalledOrSolid() {
        int[][] flags = openField();
        flags[50][50] |= CollisionDataFlag.BLOCK_MOVEMENT_FULL
                | CollisionDataFlag.BLOCK_MOVEMENT_WEST | CollisionDataFlag.BLOCK_MOVEMENT_EAST
                | CollisionDataFlag.BLOCK_MOVEMENT_SOUTH;
        flags[50][51] |= CollisionDataFlag.BLOCK_MOVEMENT_FULL;

        assertNull(Rs2Tile.standingOffsetBeside(flags, 50, 50, 0, 6));
    }

    @Test
    public void noStandingTileOutsideScene() {
        assertNull(Rs2Tile.standingOffsetBeside(openField(), SIZE, 50, 0, 0));
    }

    @Test
    public void objectOnReachableTileIsReachable() {
        assertTrue(reach(openField(), 10, 10, 50, 50, NO_WALL));
    }

    @Test
    public void objectOutsideSceneIsUnreachable() {
        assertFalse(reach(openField(), 10, 10, SIZE, 50, WALL_WEST));
    }
}
