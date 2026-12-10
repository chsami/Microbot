package net.runelite.client.plugins.microbot.util.walker;

import net.runelite.api.coords.WorldArea;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.plugins.microbot.shortestpath.Transport;
import net.runelite.client.plugins.microbot.shortestpath.TransportType;
import net.runelite.client.plugins.microbot.util.walker.transport.TransportDispatchTrace;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TerminalTravelObjectFootprintTest {

    private static final Transport RELLEKKA_TO_WEISS = new Transport(
            new WorldPoint(2711, 3732, 0),
            new WorldPoint(2849, 3968, 0),
            "",
            TransportType.BOAT,
            true,
            "Weiss",
            "Boat",
            21176,
            12);

    private static final String[] BOAT_ACTIONS = {"Iceberg", "Weiss"};

    @Test
    public void rellekkaBoatAdjacentToOriginIsCandidateDespiteFarCentre() {
        WorldArea boat = new WorldArea(2708, 3732, 3, 6, 0);

        assertTrue(Rs2WalkerTransports.isTerminalTravelObjectCompositionCandidate(
                RELLEKKA_TO_WEISS, boat, "Boat", BOAT_ACTIONS));
    }

    @Test
    public void footprintBeyondThreeTilesIsRejected() {
        WorldArea farBoat = new WorldArea(2704, 3732, 3, 6, 0);
        WorldArea otherPlane = new WorldArea(2708, 3732, 3, 6, 1);

        assertFalse(Rs2WalkerTransports.isTerminalTravelObjectCompositionCandidate(
                RELLEKKA_TO_WEISS, farBoat, "Boat", BOAT_ACTIONS));
        assertFalse(Rs2WalkerTransports.isTerminalTravelObjectCompositionCandidate(
                RELLEKKA_TO_WEISS, otherPlane, "Boat", BOAT_ACTIONS));
    }

    @Test
    public void missingTerminalObjectAtOriginCountsAsFallThrough() {
        TransportDispatchTrace trace = new TransportDispatchTrace();
        trace.refuse(TransportDispatchTrace.Refusal.OBJECT_MISSING);

        assertTrue(Rs2WalkerTransports.isDispatchFallThrough(RELLEKKA_TO_WEISS,
                TransportDispatchTrace.Verdict.REFUSED_WITHOUT_INTERACTION, trace));
        assertFalse(Rs2WalkerTransports.isDispatchFallThrough(RELLEKKA_TO_WEISS,
                TransportDispatchTrace.Verdict.DELIBERATE_SKIP, trace));

        Transport ordinaryObject = new Transport(
                RELLEKKA_TO_WEISS.getOrigin(), RELLEKKA_TO_WEISS.getDestination(), "", TransportType.TRANSPORT,
                true, "Weiss", "Boat", 21176, 12);
        assertFalse(Rs2WalkerTransports.isDispatchFallThrough(ordinaryObject,
                TransportDispatchTrace.Verdict.REFUSED_WITHOUT_INTERACTION, trace));
    }
}
