package net.runelite.client.plugins.microbot.shortestpath;

import net.runelite.api.Client;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.WorldType;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.gameval.ItemID;
import net.runelite.client.plugins.microbot.shortestpath.pathfinder.Pathfinder;
import net.runelite.client.plugins.microbot.shortestpath.pathfinder.PathfinderConfig;
import net.runelite.client.plugins.microbot.shortestpath.pathfinder.PathEdge;
import net.runelite.client.plugins.microbot.shortestpath.pathfinder.SplitFlagMap;
import org.junit.BeforeClass;
import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Route-regression corpus: real end-to-end routes computed with the real pathfinder, collision map and
 * transport catalog, asserting the PROPERTIES that past live incidents depended on (uses the ferry, crosses
 * the gate, goes through the door, honest partial when unreachable) rather than exact tile sequences.
 * <p>
 * Every journey here was once a live failure or a live fix: pin it, and a data regression (a filtered
 * ferry, a lost transport row, a collision-map hole) fails the build instead of stranding a walk mid-quest.
 * Scenario "player state" (holding a Shantay ticket, holding coins) is expressed by filtering which
 * transports are usable, mirroring what PathfinderConfig's live refresh does with real inventory/quest
 * state — the pathfinder itself is exercised unmodified.
 */
public class WalkerRouteCorpusTest {

    private static SplitFlagMap collisionMap;
    private static HashMap<WorldPoint, Set<Transport>> allTransports;

    @BeforeClass
    public static void load() {
        collisionMap = SplitFlagMap.fromResources();
        allTransports = Transport.loadAllFromResources();
    }

    // ---- harness -----------------------------------------------------------------------------------

    /** A transport with no requirements at all — usable by any account in any state. */
    private static boolean unrestricted(Transport t) {
        return (t.getQuests() == null || t.getQuests().isEmpty())
                && (t.getItemIdRequirements() == null || t.getItemIdRequirements().isEmpty())
                && (t.getVarbits() == null || t.getVarbits().isEmpty())
                && (t.getVarplayers() == null || t.getVarplayers().isEmpty())
                && t.getCurrencyAmount() <= 0
                && Arrays.stream(t.getSkillLevels()).allMatch(l -> l <= 1);
    }

    /**
     * Config whose usable-transport set is {@code allTransports} filtered by {@code allow}, injected via
     * the same reflection seam the rest of this suite already uses for {@code calculationCutoffMillis} —
     * the live population path (refreshTransports) needs a client.
     */
    @SuppressWarnings("unchecked")
    private static PathfinderConfig configWith(Predicate<Transport> allow) {
        PathfinderConfig config = new PathfinderConfig(
                collisionMap, new HashMap<>(), Collections.emptyList(), null, null);
        try {
            Field cutoff = PathfinderConfig.class.getDeclaredField("calculationCutoffMillis");
            cutoff.setAccessible(true);
            cutoff.setLong(config, 10000);

            Field transportsField = PathfinderConfig.class.getDeclaredField("transports");
            transportsField.setAccessible(true);
            Map<WorldPoint, Set<Transport>> transports =
                    (Map<WorldPoint, Set<Transport>>) transportsField.get(config);

            Field packedField = PathfinderConfig.class.getDeclaredField("transportsPacked");
            packedField.setAccessible(true);
            PrimitiveIntHashMap<Set<Transport>> packed =
                    (PrimitiveIntHashMap<Set<Transport>>) packedField.get(config);

            for (Map.Entry<WorldPoint, Set<Transport>> e : allTransports.entrySet()) {
                if (e.getKey() == null) {
                    continue; // teleports (null origin) live in usableTeleports; not corpus scope
                }
                Set<Transport> allowed = e.getValue().stream().filter(allow).collect(Collectors.toSet());
                if (allowed.isEmpty()) {
                    continue;
                }
                transports.put(e.getKey(), allowed);
                packed.put(WorldPointUtil.packWorldPoint(e.getKey()), allowed);
            }
        } catch (Exception ex) {
            throw new RuntimeException("corpus transport injection failed", ex);
        }
        return config;
    }

    private static Pathfinder runPathfinder(PathfinderConfig config, WorldPoint from, WorldPoint to) {
        Pathfinder pf = new Pathfinder(config, from, to);
        pf.run();
        assertTrue("pathfinder did not complete for " + from + " -> " + to, pf.isDone());
        return pf;
    }

    private static List<WorldPoint> route(PathfinderConfig config, WorldPoint from, WorldPoint to) {
        return runPathfinder(config, from, to).getPath();
    }

    private static boolean selectsTransport(Pathfinder pathfinder, Predicate<Transport> predicate) {
        List<PathEdge> edges = pathfinder.getPathEdges();
        return edges != null && edges.stream().anyMatch(edge ->
                edge.getTransport() != null && predicate.test(edge.getTransport()));
    }

    private static boolean selectsTransportObject(Pathfinder pathfinder, int objectId) {
        return selectsTransport(pathfinder, transport -> transport.getObjectId() == objectId);
    }

    private static boolean arrives(List<WorldPoint> path, WorldPoint goal, int tolerance) {
        if (path == null || path.isEmpty()) {
            return false;
        }
        WorldPoint end = path.get(path.size() - 1);
        return end.getPlane() == goal.getPlane() && end.distanceTo2D(goal) <= tolerance;
    }

    private static boolean visits(List<WorldPoint> path, WorldPoint tile, int radius) {
        return path != null && path.stream().anyMatch(p ->
                p.getPlane() == tile.getPlane() && p.distanceTo2D(tile) <= radius);
    }

    private static boolean usesTransportType(List<WorldPoint> path, TransportType type) {
        if (path == null || path.size() < 2) {
            return false;
        }
        for (int index = 0; index < path.size() - 1; index++) {
            WorldPoint origin = path.get(index);
            WorldPoint destination = path.get(index + 1);
            if (allTransports.getOrDefault(origin, Collections.emptySet()).stream().anyMatch(transport ->
                    transport.getType() == type && destination.equals(transport.getDestination()))) {
                return true;
            }
        }
        return false;
    }

    private static boolean usesTransportObject(List<WorldPoint> path, int objectId) {
        if (path == null || path.size() < 2) {
            return false;
        }
        for (int index = 0; index < path.size() - 1; index++) {
            WorldPoint origin = path.get(index);
            WorldPoint destination = path.get(index + 1);
            if (allTransports.getOrDefault(origin, Collections.emptySet()).stream().anyMatch(transport ->
                    transport.getObjectId() == objectId && destination.equals(transport.getDestination()))) {
                return true;
            }
        }
        return false;
    }

    private static final WorldPoint LUMBRIDGE = new WorldPoint(3222, 3218, 0);

    // ---- baseline ----------------------------------------------------------------------------------

    @Test
    public void standardApeAtollSpellRetainsSourceAwareRequirementsWithoutMovingItsLanding() {
        WorldPoint reviewedLanding = new WorldPoint(2797, 2798, 1);
        Transport teleport = allTransports.getOrDefault(null, Collections.emptySet()).stream()
                .filter(transport -> transport.getType() == TransportType.TELEPORTATION_SPELL)
                .filter(transport -> reviewedLanding.equals(transport.getDestination()))
                .filter(transport -> "Ape Atoll Teleport".equals(transport.getDisplayInfo()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("standard Ape Atoll spell row is missing"));

        assertEquals("the requirement import must not change the reviewed landing",
                reviewedLanding, teleport.getDestination());
        assertEquals("fire, water, law and banana are separate AND-clauses",
                4, teleport.getItemRequirements().size());
        TransportItemRequirement fire = teleport.getItemRequirements().stream()
                .filter(requirement -> requirement.getAlternatives().containsKey(ItemID.FIRERUNE))
                .findFirst()
                .orElseThrow(() -> new AssertionError("fire-rune clause is missing"));
        TransportItemRequirement water = teleport.getItemRequirements().stream()
                .filter(requirement -> requirement.getAlternatives().containsKey(ItemID.WATERRUNE))
                .findFirst()
                .orElseThrow(() -> new AssertionError("water-rune clause is missing"));
        TransportItemRequirement banana = teleport.getItemRequirements().stream()
                .filter(requirement -> requirement.getAlternatives().containsKey(ItemID.BANANA))
                .findFirst()
                .orElseThrow(() -> new AssertionError("banana clause is missing"));

        assertTrue("one Twinflame staff must satisfy both elemental clauses",
                fire.getStaffAlternatives().contains(ItemID.TWINFLAME_STAFF)
                        && water.getStaffAlternatives().contains(ItemID.TWINFLAME_STAFF));
        assertTrue("ordinary inventory items must not become equipment providers",
                banana.getStaffAlternatives().isEmpty() && banana.getOffhandAlternatives().isEmpty());
    }

    @Test
    public void lumbridgeToGrandExchange_plainWalkArrives() {
        List<WorldPoint> path = route(configWith(WalkerRouteCorpusTest::unrestricted),
                LUMBRIDGE, new WorldPoint(3164, 3485, 0));
        assertTrue("baseline overland route must arrive", arrives(path, new WorldPoint(3164, 3485, 0), 5));
    }

    @Test
    public void mortMyreRepairedRopeBridgeEndRoutesToTheNorthBank() {
        WorldPoint bridgeNorthEnd = new WorldPoint(3502, 3430, 0);
        WorldPoint northBank = new WorldPoint(3502, 3432, 0);
        WorldPoint curpileFyod = new WorldPoint(3508, 3440, 0);
        List<WorldPoint> path = route(configWith(WalkerRouteCorpusTest::unrestricted),
                bridgeNorthEnd, curpileFyod);

        assertTrue("a player left on the last bridge tile must still reach Curpile Fyod",
                arrives(path, curpileFyod, 1));
        assertTrue("the route must leave the bridge by the Cross-bridge tree",
                path.size() > 1 && northBank.equals(path.get(1)));
        assertTrue(usesTransportObject(path, 5003));
    }

    @Test
    public void quetzalNetworkUsesCurrentQuetzacalliLanding() {
        WorldPoint aldarin = new WorldPoint(1389, 2901, 0);
        WorldPoint quetzacalli = new WorldPoint(1510, 3222, 0);
        List<WorldPoint> path = route(configWith(transport -> unrestricted(transport)
                        || transport.getType() == TransportType.QUETZAL),
                aldarin, quetzacalli);

        assertTrue("quetzal route must arrive at the current Gorge landing",
                arrives(path, quetzacalli, 1));
        assertTrue("the long Varlamore crossing must use the QUETZAL network",
                usesTransportType(path, TransportType.QUETZAL));
    }

    @Test
    public void riverDougneCanoeConnectsCastleWarsToTreeGnomeStronghold() {
        WorldPoint castleWarsStation = new WorldPoint(2439, 3135, 0);
        WorldPoint strongholdLanding = new WorldPoint(2523, 3408, 0);
        List<WorldPoint> path = route(configWith(transport -> unrestricted(transport)
                        || transport.getType() == TransportType.CANOE),
                castleWarsStation, strongholdLanding);

        assertTrue("River Dougne route must arrive at Tree Gnome Stronghold",
                arrives(path, strongholdLanding, 1));
        assertTrue("the long western crossing must use the CANOE network",
                usesTransportType(path, TransportType.CANOE));
    }

    @Test
    public void lagunaAuroraeSpiritTreeHasTheCompleteReviewedOutboundPerimeter() {
        Set<WorldPoint> reviewedOrigins = Set.of(
                new WorldPoint(1201, 2788, 0),
                new WorldPoint(1202, 2788, 0),
                new WorldPoint(1201, 2787, 0),
                new WorldPoint(1201, 2786, 0),
                new WorldPoint(1204, 2786, 0),
                new WorldPoint(1201, 2785, 0),
                new WorldPoint(1202, 2785, 0),
                new WorldPoint(1203, 2785, 0),
                new WorldPoint(1204, 2785, 0));
        WorldPoint grandExchange = new WorldPoint(3185, 3508, 0);

        for (WorldPoint origin : reviewedOrigins) {
            assertTrue("Laguna perimeter origin must offer the reviewed spirit-tree network: " + origin,
                    allTransports.getOrDefault(origin, Collections.emptySet()).stream()
                            .anyMatch(transport -> transport.getType() == TransportType.SPIRIT_TREE
                                    && transport.getObjectId() == 26262
                                    && grandExchange.equals(transport.getDestination())));
        }

        WorldPoint pohSpiritTree = new WorldPoint(2007, 5700, 0);
        assertFalse("POH spirit-tree execution is programmatic and must not be duplicated in static data",
                allTransports.getOrDefault(pohSpiritTree, Collections.emptySet()).stream()
                        .anyMatch(transport -> transport.getType() == TransportType.SPIRIT_TREE));
        assertFalse("the static destination list must not duplicate the programmatic POH spirit tree",
                allTransports.getOrDefault(null, Collections.emptySet()).stream()
                        .anyMatch(transport -> transport.getType() == TransportType.SPIRIT_TREE
                                && pohSpiritTree.equals(transport.getDestination())));

        WorldPoint northWestApproach = new WorldPoint(1201, 2788, 0);
        List<WorldPoint> path = route(configWith(transport -> unrestricted(transport)
                        || transport.getType() == TransportType.SPIRIT_TREE),
                northWestApproach, grandExchange);
        assertTrue("Laguna Aurorae must route outbound through its spirit tree",
                arrives(path, grandExchange, 1));
        assertTrue("the selected Laguna edge must retain the current object id",
                usesTransportObject(path, 26262));
    }

    @Test
    public void elementalWorkshopWallUsesConcreteObjectAndFailsClosedForUnverifiedKeyring() {
        WorldPoint south = new WorldPoint(2709, 3495, 0);
        WorldPoint north = new WorldPoint(2709, 3496, 0);
        Set<WorldPoint> endpoints = Set.of(south, north);

        for (WorldPoint origin : endpoints) {
            WorldPoint destination = origin.equals(south) ? north : south;
            Transport wall = allTransports.getOrDefault(origin, Collections.emptySet()).stream()
                    .filter(transport -> destination.equals(transport.getDestination()))
                    .filter(transport -> transport.getObjectId() == 26115)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError(
                            "Elemental Workshop wall edge is missing: " + origin + " -> " + destination));

            assertEquals("the reviewed wall action must remain explicit", "Open", wall.getAction());
            assertEquals("the wall has one OR-clause", 1, wall.getItemRequirements().size());
            assertEquals("only the concrete battered key is currently verifiable",
                    Collections.singleton(ItemID.ELEMENTAL_WORKSHOP_KEY),
                    wall.getItemRequirements().get(0).getItemIds());
            assertFalse("a steel key ring does not prove that it contains the battered key",
                    wall.getItemRequirements().get(0).getItemIds().contains(ItemID.FAVOUR_KEY_RING));
        }

        Predicate<Transport> batteredKeyState = transport -> unrestricted(transport)
                || transport.getItemRequirements().stream().allMatch(requirement ->
                        requirement.isSatisfiedBy(itemId ->
                                itemId == ItemID.ELEMENTAL_WORKSHOP_KEY ? 1 : 0));
        Pathfinder withKeyPathfinder = runPathfinder(configWith(batteredKeyState), south, north);
        List<WorldPoint> withKey = withKeyPathfinder.getPath();
        assertTrue("the concrete battered key must unlock the direct wall crossing",
                arrives(withKey, north, 0));
        assertTrue("the route must select the current Elemental Workshop wall object",
                selectsTransportObject(withKeyPathfinder, 26115));

        Predicate<Transport> keyRingOnlyState = transport -> unrestricted(transport)
                || transport.getItemRequirements().stream().allMatch(requirement ->
                        requirement.isSatisfiedBy(itemId -> itemId == ItemID.FAVOUR_KEY_RING ? 1 : 0));
        Pathfinder keyRingOnlyPathfinder = runPathfinder(configWith(keyRingOnlyState), south, north);
        List<WorldPoint> keyRingOnly = keyRingOnlyPathfinder.getPath();
        assertFalse("an unverified key-ring state must not select the wall transport",
                selectsTransportObject(keyRingOnlyPathfinder, 26115));
    }

    @Test
    public void lumbridgeFarmFenceUsesCurrentOneTileLanding() {
        WorldPoint south = new WorldPoint(3240, 3334, 0);
        WorldPoint north = new WorldPoint(3240, 3335, 0);
        List<WorldPoint> path = route(configWith(transport -> unrestricted(transport)
                        || transport.getObjectId() == 16518),
                south, north);

        assertTrue("the current fence landing must be reachable", arrives(path, north, 0));
        assertTrue("crossing the closed fence must select the agility shortcut edge",
                usesTransportType(path, TransportType.AGILITY_SHORTCUT));
    }

    @Test
    public void northernVarlamoreRocksUseCurrentEightTileLanding() {
        WorldPoint south = new WorldPoint(1324, 3777, 0);
        WorldPoint north = new WorldPoint(1324, 3785, 0);
        List<WorldPoint> path = route(configWith(transport -> unrestricted(transport)
                        || transport.getObjectId() == 34397),
                south, north);

        assertTrue("the reviewed northern landing must be reachable", arrives(path, north, 0));
        assertTrue("the rock face must select the agility shortcut edge",
                usesTransportType(path, TransportType.AGILITY_SHORTCUT));
    }

    @Test
    public void trollheimClimbingRocksUseBootsGatedAscent() {
        WorldPoint west = new WorldPoint(2820, 3635, 0);
        WorldPoint east = new WorldPoint(2822, 3635, 0);
        List<WorldPoint> path = route(configWith(transport -> unrestricted(transport)
                        || (transport.getType() == TransportType.AGILITY_SHORTCUT
                        && transport.getObjectId() == 3748)),
                west, east);

        assertTrue("the climbing-rock landing must be reachable", arrives(path, east, 0));
        assertTrue("the ascent must use the boots-gated agility edge",
                usesTransportType(path, TransportType.AGILITY_SHORTCUT));
    }

    @Test
    public void isafdarDenseForestChainUsesReviewedShortcutLandings() {
        WorldPoint south = new WorldPoint(2188, 3162, 0);
        WorldPoint north = new WorldPoint(2188, 3171, 0);
        Set<Integer> chainObjectIds = Set.of(3939, 3998, 3999);
        List<WorldPoint> path = route(configWith(transport -> unrestricted(transport)
                        || (transport.getType() == TransportType.AGILITY_SHORTCUT
                        && chainObjectIds.contains(transport.getObjectId()))),
                south, north);

        assertTrue("the three-obstacle forest chain must reach its reviewed northern landing",
                arrives(path, north, 0));
        assertTrue("the route must traverse the first dense-forest landing",
                visits(path, new WorldPoint(2188, 3165, 0), 0));
        assertTrue("the route must traverse the second dense-forest landing",
                visits(path, new WorldPoint(2188, 3168, 0), 0));
        assertTrue("the forest chain must use Agility-gated shortcut edges",
                usesTransportType(path, TransportType.AGILITY_SHORTCUT));
    }

    @Test
    public void brimhavenDungeonPipeUsesAgilityShortcut() {
        WorldPoint south = new WorldPoint(2698, 9492, 0);
        WorldPoint north = new WorldPoint(2698, 9500, 0);
        List<WorldPoint> path = route(configWith(transport -> unrestricted(transport)
                        || transport.getObjectId() == 21727), south, north);

        assertTrue("Brimhaven pipe route must reach the reviewed landing", arrives(path, north, 0));
        assertTrue("Brimhaven pipe route must use object 21727", usesTransportObject(path, 21727));
        assertTrue("Brimhaven pipe must be represented as an agility shortcut",
                usesTransportType(path, TransportType.AGILITY_SHORTCUT));
    }

    @Test
    public void karamjaRocksUseAgilityShortcut() {
        WorldPoint west = new WorldPoint(2791, 2978, 0);
        WorldPoint east = new WorldPoint(2795, 2978, 0);
        List<WorldPoint> path = route(configWith(transport -> unrestricted(transport)
                        || transport.getObjectId() == 2231), west, east);

        assertTrue("Karamja rocks route must reach the reviewed landing", arrives(path, east, 0));
        assertTrue("Karamja rocks route must use object 2231", usesTransportObject(path, 2231));
        assertTrue("Karamja rocks must be represented as an agility shortcut",
                usesTransportType(path, TransportType.AGILITY_SHORTCUT));
    }

    @Test
    public void lumbridgeCellarHoleUsesQuestProgressShortcut() {
        WorldPoint west = new WorldPoint(3219, 9618, 0);
        WorldPoint east = new WorldPoint(3221, 9618, 0);
        List<WorldPoint> path = route(configWith(transport -> unrestricted(transport)
                        || transport.getObjectId() == 6905), west, east);

        assertTrue("Lumbridge cellar route must reach the reviewed hole landing", arrives(path, east, 0));
        assertTrue("Lumbridge cellar route must use hole object 6905", usesTransportObject(path, 6905));
        assertTrue("Lumbridge cellar hole must be represented as an agility shortcut",
                usesTransportType(path, TransportType.AGILITY_SHORTCUT));
    }

    @Test
    public void slayerTowerGroundFloorChainUsesAgilityShortcut() {
        WorldPoint ground = new WorldPoint(3421, 3550, 0);
        WorldPoint firstFloor = new WorldPoint(3421, 3550, 1);
        List<WorldPoint> path = route(configWith(transport -> unrestricted(transport)
                        || transport.getObjectId() == 16537), ground, firstFloor);

        assertTrue("Slayer Tower chain must reach the first floor", arrives(path, firstFloor, 0));
        assertTrue("Slayer Tower route must use chain object 16537", usesTransportObject(path, 16537));
        assertTrue("Slayer Tower chain must be represented as an agility shortcut",
                usesTransportType(path, TransportType.AGILITY_SHORTCUT));
    }

    @Test
    public void darkmeyerWallChainUsesBothAgilityShortcuts() {
        WorldPoint west = new WorldPoint(3667, 3375, 0);
        WorldPoint middle = new WorldPoint(3670, 3375, 0);
        WorldPoint east = new WorldPoint(3673, 3375, 0);
        List<WorldPoint> path = route(configWith(transport -> unrestricted(transport)
                        || transport.getObjectId() == 39541
                        || transport.getObjectId() == 39542), west, east);

        assertTrue("Darkmeyer wall chain must reach the eastern landing", arrives(path, east, 0));
        assertTrue("Darkmeyer wall chain must cross the middle landing", visits(path, middle, 0));
        assertTrue("Darkmeyer wall chain must use west wall object 39542", usesTransportObject(path, 39542));
        assertTrue("Darkmeyer wall chain must use east wall object 39541", usesTransportObject(path, 39541));
        assertTrue("Darkmeyer walls must be represented as agility shortcuts",
                usesTransportType(path, TransportType.AGILITY_SHORTCUT));
    }

    // ---- Falador-area farm (the walk-1 "hairpin" report — resolved: no bug) ------------------------

    @Test
    public void farmFieldGoal_arrivesViaTheHonestTour() {
        // The reported 67-tile "out-and-back" was two parallel rows on OPPOSITE sides of the field
        // fence: the goal tile sits inside the enclosure, whose only mapped opening is the far west
        // corner, so the tour is the honest shortest path. Cold reproduction settled static-vs-live
        // in one run; live, the walk correctly ended within-distance on the road without walking the
        // loop. Pinned so a collision regression around the fence turns this into a loud failure.
        WorldPoint faladorCentre = new WorldPoint(2964, 3378, 0);
        WorldPoint fieldGoal = new WorldPoint(2930, 3449, 0);
        List<WorldPoint> path = route(configWith(WalkerRouteCorpusTest::unrestricted), faladorCentre, fieldGoal);
        assertTrue("goal inside the fenced field must remain reachable", arrives(path, fieldGoal, 5));
    }

    // ---- Tempoross / Ruins of Unkah (the route-flapping incident) ----------------------------------

    @Test
    public void ruinsOfUnkah_reachedViaTheFerry() {
        // The Unkah peninsula is ferry-only (probe-verified: no walkable approach exists). If the ferry
        // rows in boats.tsv are ever lost or gain a bogus requirement, this fails instead of the walker
        // bouncing between partial routes at the coast.
        WorldPoint unkahBank = new WorldPoint(3156, 2835, 0);
        List<WorldPoint> path = route(configWith(WalkerRouteCorpusTest::unrestricted), LUMBRIDGE, unkahBank);
        assertTrue("route to Ruins of Unkah must arrive", arrives(path, unkahBank, 5));
        assertTrue("route to Ruins of Unkah must use the ferry landing",
                visits(path, new WorldPoint(3148, 2843, 0), 3));
        assertTrue("route to Ruins of Unkah must contain a BOAT transport edge",
                usesTransportType(path, TransportType.BOAT));
    }

    @Test
    public void portSarimToMusaPoint_usesShipToTheDockLanding() {
        WorldPoint portSarim = new WorldPoint(3029, 3217, 0);
        WorldPoint musaPoint = new WorldPoint(2956, 3146, 0);
        List<WorldPoint> path = route(configWith(t -> unrestricted(t)
                        || (t.getType() == TransportType.SHIP
                        && t.getCurrencyAmount() == 30
                        && (t.getQuests() == null || t.getQuests().isEmpty()))),
                portSarim, musaPoint);

        assertTrue("30-coin ship route must arrive at Musa Point", arrives(path, musaPoint, 1));
        assertTrue("Port Sarim to Musa Point must contain a SHIP transport edge",
                usesTransportType(path, TransportType.SHIP));
        assertFalse("the ship lands on the Musa Point dock, so the route must not pass the deck tile",
                visits(path, new WorldPoint(2956, 3143, 1), 0));
    }

    @Test
    public void musaPointToPortSarim_usesShipToTheDockLanding() {
        WorldPoint musaPoint = new WorldPoint(2956, 3146, 0);
        WorldPoint portSarim = new WorldPoint(3029, 3217, 0);
        List<WorldPoint> path = route(configWith(t -> unrestricted(t)
                        || (t.getType() == TransportType.SHIP
                        && t.getCurrencyAmount() == 30
                        && (t.getQuests() == null || t.getQuests().isEmpty()))),
                musaPoint, portSarim);

        assertTrue("30-coin ship route must arrive at Port Sarim", arrives(path, portSarim, 1));
        assertTrue("Musa Point to Port Sarim must contain a SHIP transport edge",
                usesTransportType(path, TransportType.SHIP));
        assertFalse("the ship lands on the Port Sarim dock, so the route must not pass the deck tile",
                visits(path, new WorldPoint(3032, 3217, 1), 0));
    }

    @Test
    public void pandemoniumShipsAreQuestAndFareGatedDirectTerminalEdges() {
        WorldPoint portSarim = new WorldPoint(3029, 3217, 0);
        WorldPoint musaPoint = new WorldPoint(2956, 3146, 0);
        WorldPoint pandemonium = new WorldPoint(3064, 3003, 0);
        Object[][] reviewed = {
                {portSarim, pandemonium, 14979, "The Pandemonium", "Pandemonium"},
                {pandemonium, portSarim, 8631, "Port Sarim", "Port Sarim"},
                {musaPoint, pandemonium, 14985, "The Pandemonium", "Pandemonium"},
                {pandemonium, musaPoint, 8631, "Musa Point", "Musa Point"}
        };

        for (Object[] expectation : reviewed) {
            WorldPoint origin = (WorldPoint) expectation[0];
            WorldPoint destination = (WorldPoint) expectation[1];
            int npcId = (int) expectation[2];
            String action = (String) expectation[3];
            String display = (String) expectation[4];
            Transport ship = allTransports.getOrDefault(origin, Collections.emptySet()).stream()
                    .filter(transport -> destination.equals(transport.getDestination()))
                    .filter(transport -> transport.getType() == TransportType.SHIP)
                    .filter(transport -> transport.getObjectId() == npcId)
                    .findFirst()
                    .orElseThrow(() -> new AssertionError(
                            "Pandemonium ship edge is missing: " + origin + " -> " + destination));

            assertEquals("the current NPC menu action must remain exact", action, ship.getAction());
            assertEquals("the network label must remain stable", display, ship.getDisplayInfo());
            assertEquals("all four routes charge the reviewed fare", 30, ship.getCurrencyAmount());
            assertFalse("the Pandemonium quest gate must not be dropped", ship.getQuests().isEmpty());
            assertEquals(TransportExecutionRegistry.Executor.TERMINAL_TRAVEL,
                    TransportExecutionRegistry.executorFor(ship).orElse(null));
            assertEquals(TransportExecutionRegistry.TerminalTravelMode.DIRECT,
                    TransportExecutionRegistry.terminalTravelModeFor(ship).orElse(null));
        }

        Predicate<Transport> pandemoniumShip = transport -> transport.getType() == TransportType.SHIP
                && (transport.getObjectId() == 14979
                || transport.getObjectId() == 14985
                || transport.getObjectId() == 8631)
                && (pandemonium.equals(transport.getOrigin())
                || pandemonium.equals(transport.getDestination()));
        Pathfinder unlocked = runPathfinder(configWith(transport -> unrestricted(transport)
                        || pandemoniumShip.test(transport)),
                portSarim, pandemonium);
        assertTrue("the reviewed ship must reach the Pandemonium dock",
                arrives(unlocked.getPath(), pandemonium, 0));
        assertTrue("the selected path must own an explicit Pandemonium SHIP edge",
                selectsTransport(unlocked, pandemoniumShip));

        Pathfinder locked = runPathfinder(configWith(WalkerRouteCorpusTest::unrestricted),
                portSarim, pandemonium);
        assertFalse("without the quest and fare the planner must not select a Pandemonium ship",
                selectsTransport(locked, pandemoniumShip));
    }

    @Test
    public void treeGnomeVillageShortcut_usesElkoyNpcTravel() {
        WorldPoint mazeEntrance = new WorldPoint(2503, 3193, 0);
        WorldPoint villageSide = new WorldPoint(2515, 3159, 0);
        List<WorldPoint> path = route(configWith(t -> unrestricted(t)
                        || (t.getType() == TransportType.NPC && "Elkoy".equals(t.getName()))),
                mazeEntrance, villageSide);

        assertTrue("Elkoy shortcut must reach the village side", arrives(path, villageSide, 1));
        assertTrue("Tree Gnome Village shortcut must contain an NPC transport edge",
                usesTransportType(path, TransportType.NPC));
    }

    @Test
    public void temporossCove_staysAnHonestPartial() {
        // The arena template west of Unkah is unreachable from everywhere. The planner must say so via a
        // partial (endpoint far from the goal), never fabricate an arrival.
        WorldPoint cove = new WorldPoint(3044, 2870, 0);
        List<WorldPoint> path = route(configWith(WalkerRouteCorpusTest::unrestricted), LUMBRIDGE, cove);
        assertTrue("the cove route must return an honest partial path", path != null && !path.isEmpty());
        assertFalse("the cove must not be reachable", arrives(path, cove, 40));
    }

    // ---- Shantay Pass (the buy-at-gate fix) --------------------------------------------------------

    private static final WorldPoint NORTH_OF_GATE = new WorldPoint(3304, 3125, 0);
    private static final WorldPoint SOUTH_OF_GATE = new WorldPoint(3304, 3105, 0);
    private static final WorldPoint GATE = new WorldPoint(3304, 3116, 0);

    @Test
    public void shantaySouthbound_withTicket_crossesTheGate() {
        List<WorldPoint> path = route(configWith(t -> unrestricted(t)
                        || (t.getObjectId() == 4031 && t.getItemIdRequirements() != null
                        && !t.getItemIdRequirements().isEmpty())),
                NORTH_OF_GATE, SOUTH_OF_GATE);
        assertTrue("ticket holder must arrive south of the gate", arrives(path, SOUTH_OF_GATE, 3));
        assertTrue("ticket holder must cross AT the gate", visits(path, GATE, 2));
    }

    @Test
    public void shantaySouthbound_withCoinsOnly_crossesTheGate() {
        // Pins the buy-at-gate fix: 5 coins (no ticket) must keep the gate plannable, or the planner
        // detours several hundred tiles ("it starts then retargets").
        List<WorldPoint> path = route(configWith(t -> unrestricted(t)
                        || (t.getObjectId() == 4031 && t.getCurrencyAmount() == 5)),
                NORTH_OF_GATE, SOUTH_OF_GATE);
        assertTrue("coin holder must arrive south of the gate", arrives(path, SOUTH_OF_GATE, 3));
        assertTrue("coin holder must cross AT the gate", visits(path, GATE, 2));
    }

    @Test
    public void shantaySouthbound_withNothing_neverCrossesTheGate() {
        List<WorldPoint> path = route(configWith(WalkerRouteCorpusTest::unrestricted),
                NORTH_OF_GATE, SOUTH_OF_GATE);
        // Crossing means a path tile strictly SOUTH of the gate line at the pass. The previous
        // proximity proxy (visits within 2 of the gate) also failed a route that walks UP TO the
        // gate's north side and stops — which is exactly what the sealed-target fast path now
        // produces, and exactly what a player without coins does. (The proxy before THAT required
        // both flanking tiles at radius 0 and missed a diagonal crossing; measuring the crossing
        // itself ends the proxy games.)
        boolean crossed = path.stream().anyMatch(p -> p != null
                && p.getPlane() == GATE.getPlane()
                && p.getY() < GATE.getY()
                && Math.abs(p.getX() - GATE.getX()) <= 4);
        assertFalse("without a ticket or coins the route must not cross the gate", crossed);
        assertFalse("without a ticket or coins the route must not arrive south",
                arrives(path, SOUTH_OF_GATE, 3));
    }

    // ---- Varrock museum interior (the Kudos dead-end) ----------------------------------------------

    /**
     * The museum guard barrier (24536) is a MOVES-YOU gate, measured 2026-08-08 through the agent
     * server: one click on "Open" relocates the player across it (3447 -> 3446 -> 3447, reproduced
     * three times) and the gate never enters an open state, so the runtime door pipeline can never
     * resolve it. Two independent defects kept the museum interior unroutable: restrictions.tsv
     * banned the doorway tiles outright (planner could not stand there), and the barrier had no
     * catalog rows (executor had nothing to click). Assert the route SELECTS the transport rather
     * than merely passing near the gate tile — an earlier version of this test checked proximity and
     * would have passed on a route that never crossed.
     */
    @Test
    public void varrockMuseumGuardBarrierIsATransport() {
        PathfinderConfig config = configWith(WalkerRouteCorpusTest::unrestricted);
        Pathfinder pf = runPathfinder(config,
                new WorldPoint(3261, 3449, 0), new WorldPoint(3261, 3443, 0));
        assertTrue("route across the museum barrier must select gate 24536",
                selectsTransportObject(pf, 24536));
        assertTrue("route must arrive south of the barrier",
                arrives(pf.getPath(), new WorldPoint(3261, 3443, 0), 1));
    }

    // ---- Port Sarim, Wydin's shop (the door-poisoning incident) ------------------------------------

    @Test
    public void wydinsShop_isEnterableWithoutCircling() {
        // The door-poisoning incident: a mis-learned blocked edge turned entering Wydin's shop into an
        // endless circling loop. Pin that the shop interior stays reachable and short from the west side.
        // (The planner may pick either entrance; WHICH door is a cost choice, not a correctness property.)
        WorldPoint outside = new WorldPoint(3008, 3207, 0);
        WorldPoint inside = new WorldPoint(3014, 3206, 0);
        List<WorldPoint> path = route(configWith(WalkerRouteCorpusTest::unrestricted), outside, inside);
        assertTrue("must arrive inside the shop", arrives(path, inside, 2));
        assertTrue("route must be the short way in, not a loop (" + path.size() + " tiles)",
                path.size() < 40);
    }

    @Test
    public void wydinsShopDoorTransportRow_staysInTheCatalog() {
        // The west door edge (3012,3204 <-> 3011,3204) exists as a transport row because the collision
        // map holds that wall closed; the row is what makes the west-side approach plannable at all.
        Set<Transport> atDoor = allTransports.get(new WorldPoint(3012, 3204, 0));
        assertTrue("the Wydin shop door transport row must exist",
                atDoor != null && atDoor.stream().anyMatch(t ->
                        t.getDestination() != null
                                && t.getDestination().equals(new WorldPoint(3011, 3204, 0))));
    }

    @Test
    public void sturdyDoorTransportRows_stayInTheCatalog() {
        // A door that MOVES you through rather than swinging open (the Al Kharid toll-gate pattern):
        // measured live via the agent server on plane 1 — standing at (3026,3511) and opening put the
        // player on (3025,3511), and the reverse held. Collision cannot reveal this one: static and
        // resolved both report every edge passable there, so without these rows the walker plans
        // straight through and then has nothing to open. Both directions are pinned because the
        // measurement covered both.
        assertTransportEdge(new WorldPoint(3026, 3511, 1), new WorldPoint(3025, 3511, 1));
        assertTransportEdge(new WorldPoint(3025, 3511, 1), new WorldPoint(3026, 3511, 1));
    }

    /**
     * The Black Knights' Fortress ladder (object 17148 at 3025,3513,p1) sits behind the Sturdy door.
     * From inside the west room the ladder's own tile is NOT walkable and cannot be reached — the
     * quester stood one tile south of it, got "can't reach", then asked for another equally walled
     * tile. The usable approach is east of the ladder, and reaching it requires the door transport.
     * <p>
     * This pins the walker half of that incident: the route through the door exists. The remaining
     * half is the quester choosing an approach tile by proximity rather than by reachability.
     */
    @Test
    public void bkfLadderApproachIsReachableOnlyThroughTheSturdyDoor() {
        WorldPoint insideWestRoom = new WorldPoint(3024, 3512, 1);
        PathfinderConfig cfg = configWith(WalkerRouteCorpusTest::unrestricted);

        WorldPoint ladderTile = new WorldPoint(3025, 3513, 1);
        assertFalse("the ladder's own tile is an object tile and must stay unreachable",
                arrives(route(cfg, insideWestRoom, ladderTile), ladderTile, 0));

        WorldPoint eastOfLadder = new WorldPoint(3026, 3513, 1);
        assertTrue("the usable approach east of the ladder must be reachable through the door",
                arrives(route(cfg, insideWestRoom, eastOfLadder), eastOfLadder, 0));

        WorldPoint doorFarSide = new WorldPoint(3026, 3511, 1);
        assertTrue("the door's far side must be reachable, i.e. the transport row is doing its job",
                arrives(route(cfg, insideWestRoom, doorFarSide), doorFarSide, 0));
    }

    private static void assertTransportEdge(WorldPoint origin, WorldPoint destination) {
        Set<Transport> at = allTransports.get(origin);
        assertTrue("transport row " + origin + " -> " + destination + " must exist",
                at != null && at.stream().anyMatch(t ->
                        destination.equals(t.getDestination())));
    }

    // ---- White Wolf Mountain tunnel (Fishing Contest reward) ---------------------------------------

    /** Burthorpe/Taverley-side entrance and the Catherby-side exit of the under-mountain tunnel. */
    private static final WorldPoint TUNNEL_EAST_SURFACE = new WorldPoint(2877, 3482, 0);
    private static final WorldPoint TUNNEL_EAST_UNDER = new WorldPoint(2876, 9878, 0);
    private static final WorldPoint TUNNEL_WEST_UNDER = new WorldPoint(2820, 9882, 0);
    private static final WorldPoint TUNNEL_WEST_SURFACE = new WorldPoint(2820, 3486, 0);

    /** Tunnel stair object ids from transports.tsv lines 1255-1260. */
    private static boolean isWhiteWolfTunnel(Transport t) {
        int id = t.getObjectId();
        return id == 54 || id == 55 || id == 56 || id == 57;
    }

    /**
     * Fishing Contest unlocks the tunnel under White Wolf Mountain. The rows, the collision map and the
     * pathfinder were all correct — measured here: the cave is walkable end to end and a surface
     * crossing does route under the mountain once the transport is allowed. What failed live was the
     * runtime quest gate, because Fishing Contest is tracked by a VARPLAYER and the player-state cache
     * only refreshed varbit-tracked quests, so completing it mid-session never opened the gate.
     * <p>
     * Pinned so a lost row or a collision regression in the cave fails here instead of quietly sending
     * every Catherby-bound walk back over the mountain.
     */
    @Test
    public void whiteWolfTunnel_isRoutableWhenTheQuestGateOpens() {
        List<WorldPoint> underground = route(configWith(WalkerRouteCorpusTest::unrestricted),
                TUNNEL_EAST_UNDER, TUNNEL_WEST_UNDER);
        assertTrue("the tunnel cave must be walkable end to end",
                arrives(underground, TUNNEL_WEST_UNDER, 3));

        List<WorldPoint> surface = route(configWith(t -> unrestricted(t) || isWhiteWolfTunnel(t)),
                TUNNEL_EAST_SURFACE, TUNNEL_WEST_SURFACE);
        assertTrue("crossing must arrive on the Catherby side", arrives(surface, TUNNEL_WEST_SURFACE, 3));
        assertTrue("with the tunnel usable the route must go UNDER the mountain",
                visits(surface, TUNNEL_EAST_UNDER, 5));
    }

    /** Without the quest-gated tunnel the crossing must NOT dive into the cave. */
    @Test
    public void whiteWolfTunnel_notUsedWithoutTheQuest() {
        List<WorldPoint> surface = route(configWith(WalkerRouteCorpusTest::unrestricted),
                TUNNEL_EAST_SURFACE, TUNNEL_WEST_SURFACE);
        assertFalse("a player without Fishing Contest must not be routed through the tunnel",
                visits(surface, TUNNEL_EAST_UNDER, 5));
    }

    // ---- Draynor sewers (surface/underground transition coverage) ---------------------------------

    private static final WorldPoint DRAYNOR_SEWER_EAST_SURFACE = new WorldPoint(3118, 3243, 0);
    private static final WorldPoint DRAYNOR_SEWER_EAST_UNDER = new WorldPoint(3118, 9644, 0);
    private static final WorldPoint DRAYNOR_SEWER_WEST_UNDER = new WorldPoint(3084, 9673, 0);

    private static boolean isDraynorWestTransition(Transport transport) {
        WorldPoint origin = transport.getOrigin();
        WorldPoint destination = transport.getDestination();
        if (origin == null || destination == null) {
            return false;
        }
        boolean originWest = origin.getX() >= 3083 && origin.getX() <= 3085
                && (origin.getY() >= 3271 && origin.getY() <= 3273
                || origin.getY() >= 9671 && origin.getY() <= 9673);
        boolean destinationWest = destination.getX() >= 3083 && destination.getX() <= 3085
                && (destination.getY() >= 3271 && destination.getY() <= 3273
                || destination.getY() >= 9671 && destination.getY() <= 9673);
        return originWest && destinationWest;
    }

    @Test
    public void draynorSewer_eastEntranceConnectsSurfaceAndWestUnderground() {
        // Disable the west ladders so both directions must use the east transition and traverse the
        // underground corridor. This prevents a regression from being hidden by walking above ground
        // to a different trapdoor before entering the sewer.
        PathfinderConfig config = configWith(t -> unrestricted(t) && !isDraynorWestTransition(t));

        List<WorldPoint> descending = route(config, DRAYNOR_SEWER_EAST_SURFACE, DRAYNOR_SEWER_WEST_UNDER);
        assertTrue("east trapdoor must reach the west side of Draynor sewers",
                arrives(descending, DRAYNOR_SEWER_WEST_UNDER, 1));
        assertTrue("descent route must enter at the mapped east underground landing",
                visits(descending, DRAYNOR_SEWER_EAST_UNDER, 2));

        List<WorldPoint> ascending = route(config, DRAYNOR_SEWER_WEST_UNDER, DRAYNOR_SEWER_EAST_SURFACE);
        assertTrue("west sewer must return to the surface through the east ladder",
                arrives(ascending, DRAYNOR_SEWER_EAST_SURFACE, 1));
        assertTrue("ascent route must approach the mapped east underground ladder",
                visits(ascending, DRAYNOR_SEWER_EAST_UNDER, 2));
    }

    @Test
    public void draynorRoadPassesTheClosedSewerTrapdoorWithoutUsingIt() {
        WorldPoint trapdoor = new WorldPoint(3084, 3272, 0);
        WorldPoint goal = new WorldPoint(3080, 3252, 0);
        Pathfinder pathfinder = runPathfinder(configWith(WalkerRouteCorpusTest::unrestricted),
                new WorldPoint(3086, 3284, 0), goal);
        List<WorldPoint> path = pathfinder.getPath();

        assertTrue(arrives(path, goal, 1));
        assertTrue(visits(path, trapdoor, 1));
        assertFalse(selectsTransportObject(pathfinder, 6435));
        assertFalse(path.stream().anyMatch(point -> point.getY() > 9000));
    }

    private static final WorldPoint PORT_SARIM_MANHOLE = new WorldPoint(3018, 3231, 0);
    private static final WorldPoint DRAYNOR_BANK = new WorldPoint(3092, 3245, 0);

    private static List<Transport> portSarimRatPitTransports() {
        return allTransports.values().stream()
                .flatMap(Set::stream)
                .filter(t -> t.getObjectId() == 10321 || t.getObjectId() == 10309)
                .filter(t -> t.getOrigin() != null && t.getDestination() != null)
                .filter(t -> t.getOrigin().equals(PORT_SARIM_MANHOLE)
                        || t.getOrigin().equals(new WorldPoint(2962, 9650, 0)))
                .collect(Collectors.toList());
    }

    @Test
    public void portSarimRatPitManholeAndLadderAreMembersOnly() {
        List<Transport> rows = portSarimRatPitTransports();
        assertEquals("both Port Sarim rat-pit rows must stay in the catalog", 2, rows.size());
        for (Transport row : rows) {
            assertTrue("rat-pit transport must be members-only: " + row, row.isMembers());
        }
    }

    @Test
    public void portSarimRatPitManholeIsNotAdmittedOnFreeWorld() throws Exception {
        Client client = mock(Client.class);
        when(client.getWorldType()).thenReturn(EnumSet.noneOf(WorldType.class));
        PathfinderConfig config = new PathfinderConfig(
                collisionMap, new HashMap<>(), Collections.emptyList(), client, null);
        Method useTransport = PathfinderConfig.class.getDeclaredMethod(
                "useTransport", Transport.class, boolean.class);
        useTransport.setAccessible(true);

        List<Transport> rows = portSarimRatPitTransports();
        assertFalse(rows.isEmpty());
        for (Transport row : rows) {
            assertFalse("free world must not admit " + row, (Boolean) useTransport.invoke(config, row, false));
        }
    }

    @Test
    public void portSarimToDraynorBankOnFreeWorldStaysOnTheSurface() {
        Pathfinder pathfinder = runPathfinder(configWith(t -> unrestricted(t) && !t.isMembers()),
                new WorldPoint(3018, 3229, 0), DRAYNOR_BANK);
        List<WorldPoint> path = pathfinder.getPath();

        assertTrue(arrives(path, DRAYNOR_BANK, 2));
        assertFalse(selectsTransportObject(pathfinder, 10321));
        assertFalse(path.stream().anyMatch(point -> point.getY() > 9000));
    }

    @Test
    public void zanarisShedDoorRequiresLostCity() {
        Transport shed = allTransports.getOrDefault(new WorldPoint(3202, 3169, 0), Collections.emptySet()).stream()
                .filter(transport -> transport.getObjectId() == 2406)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Zanaris shed door row is missing"));

        assertTrue(shed.getQuests().containsKey(Quest.LOST_CITY));
        assertTrue(shed.isMembers());
        assertEquals(1, shed.getItemRequirements().size());
        assertTrue(shed.getItemRequirements().get(0).getAlternatives().containsKey(ItemID.DRAMEN_STAFF));
        assertTrue(shed.getItemRequirements().get(0).getAlternatives().containsKey(ItemID.LUNAR_MOONCLAN_LIMINAL_STAFF));
        assertFalse(unrestricted(shed));
    }

    // ---- Barrows mounds, individual crypts and randomized tunnel boundary -------------------------

    /**
     * Surface dig/route-anchor tile, deterministic individual-crypt stair/landing, sarcophagus approach
     * and exit-stair object id. These values are shared with Quest Helper's reviewed Barrows zones and
     * object steps; the fifth value is the sarcophagus object id, which must never become a static
     * tunnel edge because the empty crypt is randomized per run. A crypt exit can spawn on another tile
     * within its surface mound, so the surface point is a planner anchor rather than an exact live landing.
     */
    private static final Object[][] BARROWS_CRYPTS = {
            {new WorldPoint(3564, 3291, 0), new WorldPoint(3559, 9703, 3),
                    new WorldPoint(3554, 9699, 3), 20667, 20770},
            {new WorldPoint(3575, 3299, 0), new WorldPoint(3558, 9718, 3),
                    new WorldPoint(3555, 9713, 3), 20668, 20720},
            {new WorldPoint(3578, 3281, 0), new WorldPoint(3534, 9706, 3),
                    new WorldPoint(3539, 9702, 3), 20669, 20722},
            {new WorldPoint(3567, 3274, 0), new WorldPoint(3546, 9686, 3),
                    new WorldPoint(3549, 9683, 3), 20670, 20771},
            {new WorldPoint(3553, 3281, 0), new WorldPoint(3566, 9683, 3),
                    new WorldPoint(3568, 9686, 3), 20671, 20721},
            {new WorldPoint(3556, 3297, 0), new WorldPoint(3578, 9704, 3),
                    new WorldPoint(3572, 9706, 3), 20672, 20772}
    };

    private static boolean isSpadeDig(Transport transport) {
        return TransportExecutionRegistry.executorFor(transport).orElse(null)
                == TransportExecutionRegistry.Executor.BARROWS_DIG;
    }

    private static boolean usesExactTransport(List<WorldPoint> path, WorldPoint origin,
                                              WorldPoint destination,
                                              TransportExecutionRegistry.Executor executor) {
        if (path == null || path.size() < 2) {
            return false;
        }
        for (int index = 0; index < path.size() - 1; index++) {
            if (!origin.equals(path.get(index)) || !destination.equals(path.get(index + 1))) {
                continue;
            }
            if (allTransports.getOrDefault(origin, Collections.emptySet()).stream().anyMatch(transport ->
                    destination.equals(transport.getDestination())
                            && TransportExecutionRegistry.executorFor(transport).orElse(null) == executor)) {
                return true;
            }
        }
        return false;
    }

    @Test
    public void barrowsMoundsAndIndividualCryptExitsAreStaticallyRoutable() {
        PathfinderConfig withSpade = configWith(transport -> unrestricted(transport) || isSpadeDig(transport));
        PathfinderConfig withoutSpecialRequirements = configWith(WalkerRouteCorpusTest::unrestricted);

        for (Object[] crypt : BARROWS_CRYPTS) {
            WorldPoint surface = (WorldPoint) crypt[0];
            WorldPoint stair = (WorldPoint) crypt[1];
            WorldPoint sarcophagusApproach = (WorldPoint) crypt[2];
            int stairObjectId = (int) crypt[3];

            List<WorldPoint> entering = route(withSpade, surface, sarcophagusApproach);
            assertTrue("mound dig must enter the matching individual crypt: " + surface,
                    arrives(entering, sarcophagusApproach, 0));
            assertTrue("mound route must retain the exact spade executor edge: " + surface,
                    usesExactTransport(entering, surface, stair,
                            TransportExecutionRegistry.Executor.BARROWS_DIG));

            List<WorldPoint> leaving = route(withoutSpecialRequirements, sarcophagusApproach, surface);
            assertTrue("individual crypt must route to its own surface-mound anchor: " + stair,
                    arrives(leaving, surface, 2));
            assertTrue("crypt exit must use its reviewed staircase object: " + stairObjectId,
                    usesTransportObject(leaving, stairObjectId));
        }
    }

    @Test
    public void barrowsRandomSarcophagusTunnelIsNotInventedAsAStaticTransport() {
        Set<Integer> sarcophagusIds = Arrays.stream(BARROWS_CRYPTS)
                .map(crypt -> (Integer) crypt[4])
                .collect(Collectors.toSet());
        List<Transport> staticSarcophagusEdges = allTransports.values().stream()
                .flatMap(Set::stream)
                .filter(transport -> sarcophagusIds.contains(transport.getObjectId()))
                .collect(Collectors.toList());

        assertTrue("the empty sarcophagus is randomized and must be observed live, not statically routed: "
                        + staticSarcophagusEdges,
                staticSarcophagusEdges.isEmpty());

        WorldPoint surface = (WorldPoint) BARROWS_CRYPTS[0][0];
        WorldPoint tunnelChest = new WorldPoint(3551, 9695, 0);
        List<WorldPoint> attempted = route(
                configWith(transport -> unrestricted(transport) || isSpadeDig(transport)),
                surface, tunnelChest);
        assertFalse("a mound dig alone must not claim deterministic access to the randomized tunnel",
                arrives(attempted, tunnelChest, 2));
    }

    private static final WorldPoint BRINE_RAT_CAVERN_DIG = new WorldPoint(2748, 3732, 0);
    private static final WorldPoint BRINE_RAT_CAVERN_LANDING = new WorldPoint(2696, 10120, 0);
    private static final WorldPoint BRINE_RATS = new WorldPoint(2705, 10133, 0);
    private static final WorldPoint OLAF = new WorldPoint(2722, 3727, 0);

    @Test
    public void brineRatCavernIsEnteredByTheSpadeDigAndLeftByTheCaveExit() {
        List<WorldPoint> blocked = route(configWith(WalkerRouteCorpusTest::unrestricted), OLAF, BRINE_RATS);
        assertFalse("the cavern has no entry without the spade dig",
                arrives(blocked, BRINE_RATS, 2));

        List<WorldPoint> entering = route(
                configWith(transport -> unrestricted(transport) || isSpadeDig(transport)),
                OLAF, BRINE_RATS);
        assertTrue("the spade dig must reach the brine rats", arrives(entering, BRINE_RATS, 2));
        assertTrue("the cavern route must retain the exact spade executor edge",
                usesExactTransport(entering, BRINE_RAT_CAVERN_DIG, BRINE_RAT_CAVERN_LANDING,
                        TransportExecutionRegistry.Executor.BARROWS_DIG));

        List<WorldPoint> leaving = route(configWith(WalkerRouteCorpusTest::unrestricted), BRINE_RATS, OLAF);
        assertTrue("the cave exit must lead back to the surface", arrives(leaving, OLAF, 2));
        assertTrue("the cavern must be left through the cave exit object",
                usesTransportObject(leaving, 23158));
    }

    private static final WorldPoint GRAND_EXCHANGE = new WorldPoint(3166, 3487, 0);
    private static final WorldPoint KALPHITE_LAIR = new WorldPoint(3307, 9528, 0);
    private static final WorldPoint OFF_MAP = new WorldPoint(1, 1, 0);

    private static boolean isNetworkTransport(Transport transport) {
        return transport.getType() == TransportType.FAIRY_RING
                || transport.getType() == TransportType.SPIRIT_TREE
                || transport.getType() == TransportType.GNOME_GLIDER;
    }

    @Test
    public void grandExchangeToKalphiteLairTakesTheFairyRingAtForwardSearchCost() {
        PathfinderConfig config = configWith(transport -> unrestricted(transport) || isNetworkTransport(transport));

        Pathfinder forwardOnly = new Pathfinder(config, GRAND_EXCHANGE,
                new HashSet<>(Arrays.asList(KALPHITE_LAIR, OFF_MAP)));
        forwardOnly.run();
        assertTrue("forward search must reach the lair",
                arrives(forwardOnly.getPath(), KALPHITE_LAIR, 0));

        Pathfinder surfaceToUnderground = runPathfinder(config, GRAND_EXCHANGE, KALPHITE_LAIR);
        List<WorldPoint> path = surfaceToUnderground.getPath();

        assertTrue("surface to underground route must reach the lair", arrives(path, KALPHITE_LAIR, 0));
        assertTrue("surface to underground route must take the fairy ring beside the Grand Exchange: " + path,
                usesTransportType(path, TransportType.FAIRY_RING));
        assertFalse("surface to underground route must not detour through the Lumbridge castle cellar",
                visits(path, new WorldPoint(3219, 9618, 0), 5));
        assertTrue("surface to underground route cost " + surfaceToUnderground.getSelectedPathCost()
                        + " must not exceed the forward search cost " + forwardOnly.getSelectedPathCost(),
                surfaceToUnderground.getSelectedPathCost() <= forwardOnly.getSelectedPathCost());
    }

    private static final int WITCHS_HOUSE_FRONT_DOOR = 2861;
    private static final WorldPoint OUTSIDE_WITCHS_HOUSE = new WorldPoint(2898, 3473, 0);
    private static final WorldPoint INSIDE_WITCHS_HOUSE = new WorldPoint(2903, 3473, 0);

    @Test
    public void witchsHouseFrontDoorRequiresTheQuestAndTheKeyToEnter() {
        List<Transport> doors = allTransports.values().stream()
                .flatMap(Set::stream)
                .filter(t -> t.getObjectId() == WITCHS_HOUSE_FRONT_DOOR)
                .collect(Collectors.toList());
        assertEquals("both Witch's House front door rows must be loaded", 2, doors.size());

        for (Transport door : doors) {
            assertEquals("Witch's House front door not gated on the quest: " + door,
                    QuestState.IN_PROGRESS, door.getQuests().get(Quest.WITCHS_HOUSE));
            if (door.getOrigin().equals(new WorldPoint(2900, 3473, 0))) {
                assertEquals("entering the Witch's House must need the door key: " + door,
                        Collections.singleton(Collections.singleton(ItemID.WITCHES_DOORKEY)), door.getItemIdRequirements());
            }
        }
    }

    @Test
    public void witchsHouseWithoutTheQuest_neverRoutesThroughTheFrontDoor() {
        Pathfinder pathfinder = runPathfinder(configWith(WalkerRouteCorpusTest::unrestricted),
                OUTSIDE_WITCHS_HOUSE, INSIDE_WITCHS_HOUSE);
        assertFalse("an account without Witch's House must not be routed through the front door",
                selectsTransportObject(pathfinder, WITCHS_HOUSE_FRONT_DOOR));
        assertFalse("an account without Witch's House must not reach inside the house",
                arrives(pathfinder.getPath(), INSIDE_WITCHS_HOUSE, 0));
    }

    @Test
    public void witchsHouseWithTheQuestAndKey_entersThroughTheFrontDoor() {
        Pathfinder pathfinder = runPathfinder(configWith(t -> unrestricted(t)
                        || t.getObjectId() == WITCHS_HOUSE_FRONT_DOOR),
                OUTSIDE_WITCHS_HOUSE, INSIDE_WITCHS_HOUSE);
        assertTrue("a quester holding the key must reach inside the house",
                arrives(pathfinder.getPath(), INSIDE_WITCHS_HOUSE, 0));
        assertTrue("a quester holding the key must enter through the front door",
                selectsTransportObject(pathfinder, WITCHS_HOUSE_FRONT_DOOR));
    }

    private static final int HEROES_GUILD_SOUTH_DOOR = 2624;
    private static final int HEROES_GUILD_NORTH_DOOR = 2625;
    private static final int HEROES_GUILD_BASEMENT_LADDER = 17374;
    private static final WorldPoint OUTSIDE_HEROES_GUILD = new WorldPoint(2906, 3511, 0);
    private static final WorldPoint INSIDE_HEROES_GUILD = new WorldPoint(2897, 3510, 0);
    private static final WorldPoint HEROES_GUILD_BASEMENT = new WorldPoint(2893, 9907, 0);

    private static boolean isHeroesGuildEntrance(Transport t) {
        return t.getObjectId() == HEROES_GUILD_SOUTH_DOOR || t.getObjectId() == HEROES_GUILD_NORTH_DOOR;
    }

    @Test
    public void heroesGuildEntranceAndBasementLadderRequireHeroesQuest() {
        List<Transport> gated = allTransports.values().stream()
                .flatMap(Set::stream)
                .filter(t -> isHeroesGuildEntrance(t) || (t.getObjectId() == HEROES_GUILD_BASEMENT_LADDER
                        && HEROES_GUILD_BASEMENT.equals(t.getDestination())))
                .collect(Collectors.toList());
        assertEquals("four Heroes' Guild door rows and the basement ladder must be loaded", 5, gated.size());

        for (Transport transport : gated) {
            assertEquals("Heroes' Guild transport not gated on Heroes' Quest: " + transport,
                    QuestState.FINISHED, transport.getQuests().get(Quest.HEROES_QUEST));
        }
    }

    @Test
    public void heroesGuildWithoutTheQuest_neverEntersTheGuild() {
        Pathfinder intoGuild = runPathfinder(configWith(WalkerRouteCorpusTest::unrestricted),
                OUTSIDE_HEROES_GUILD, INSIDE_HEROES_GUILD);
        assertFalse("an account without Heroes' Quest must not reach inside the guild",
                arrives(intoGuild.getPath(), INSIDE_HEROES_GUILD, 0));
        assertFalse("an account without Heroes' Quest must not step through the guild entrance",
                visits(intoGuild.getPath(), new WorldPoint(2901, 3510, 0), 0)
                        || visits(intoGuild.getPath(), new WorldPoint(2901, 3511, 0), 0));

        Pathfinder intoBasement = runPathfinder(configWith(WalkerRouteCorpusTest::unrestricted),
                OUTSIDE_HEROES_GUILD, HEROES_GUILD_BASEMENT);
        assertFalse("an account without Heroes' Quest must not climb into the guild basement",
                selectsTransportObject(intoBasement, HEROES_GUILD_BASEMENT_LADDER));
    }

    @Test
    public void heroesGuildWithTheQuest_entersThroughTheEntranceDoor() {
        Pathfinder pathfinder = runPathfinder(configWith(t -> unrestricted(t)
                        || isHeroesGuildEntrance(t)),
                OUTSIDE_HEROES_GUILD, INSIDE_HEROES_GUILD);
        assertTrue("a Heroes' Quest finisher must reach inside the guild",
                arrives(pathfinder.getPath(), INSIDE_HEROES_GUILD, 0));
        assertTrue("a Heroes' Quest finisher must enter through the guild entrance door",
                selectsTransport(pathfinder, WalkerRouteCorpusTest::isHeroesGuildEntrance));
    }

    // ---- Doors the collision map keeps shut -------------------------------------------------------

    /**
     * The 2026-12-23 map closed doors that need a skill, quest or key, so each one only opens through
     * its transport row. Importing a map without those rows would cut off the rooms behind them.
     */
    @Test
    public void doorsClosedByTheCollisionMapAreCrossedByTheirTransport() {
        assertCrossesOnlyByTransport("Ardougne Sewers gate",
                new WorldPoint(2655, 9714, 0), new WorldPoint(2656, 9714, 0), 11722);
        assertCrossesOnlyByTransport("Chaos Druid Tower door",
                new WorldPoint(2565, 3356, 0), new WorldPoint(2564, 3356, 0), 11723);
        assertCrossesOnlyByTransport("Zanaris magic door",
                new WorldPoint(2466, 4434, 0), new WorldPoint(2466, 4433, 0), 12045);
        assertCrossesOnlyByTransport("Burgh de Rott broken fence",
                new WorldPoint(3538, 3260, 0), new WorldPoint(3538, 3262, 0), 18411);
    }

    private static void assertCrossesOnlyByTransport(String name, WorldPoint from, WorldPoint to, int objectId) {
        for (WorldPoint start : new WorldPoint[]{from, to}) {
            WorldPoint end = start.equals(from) ? to : from;
            Pathfinder open = runPathfinder(configWith(t -> t.getObjectId() == objectId), start, end);
            assertTrue(name + " must be crossable from " + start, arrives(open.getPath(), end, 0));
            assertTrue(name + " must be crossed by its transport from " + start,
                    selectsTransport(open, t -> t.getObjectId() == objectId));
        }
    }
}
