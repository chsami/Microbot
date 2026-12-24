package net.runelite.client.plugins.microbot.util.grandexchange;

import net.runelite.api.GrandExchangeOfferState;
import net.runelite.client.plugins.microbot.util.grandexchange.VerifiedGrandExchange.Inventory;
import net.runelite.client.plugins.microbot.util.grandexchange.VerifiedGrandExchange.Offer;
import org.junit.Test;

import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class VerifiedGrandExchangeTest {

	private static final String[] NOTEABLE = {"Collect-notes", "Collect-items", "Bank", "Examine"};
	private static final String[] PLAIN = {null, "Collect", "Bank", "Examine"};

	@Test
	public void bankAlwaysUsesBank() {
		assertEquals("Bank", VerifiedGrandExchange.collectionAction(NOTEABLE, true, null, true, 5));
		assertEquals("Bank", VerifiedGrandExchange.collectionAction(PLAIN, true, null, false, 5));
	}

	@Test
	public void explicitFormIsRequestedEvenForASingleItem() {
		assertEquals("Collect-notes", VerifiedGrandExchange.collectionAction(NOTEABLE, false, true, true, 1));
		assertEquals("Collect-items", VerifiedGrandExchange.collectionAction(NOTEABLE, false, false, true, 20));
		// A singleton whose box lacks the requested form must fail, not silently collect the other form.
		assertEquals(-1, VerifiedGrandExchange.actionIndex(PLAIN,
				VerifiedGrandExchange.collectionAction(PLAIN, false, true, true, 1)));
	}

	@Test
	public void stackableAndUnnoteableItemsStayAsTheyAre() {
		assertEquals("Collect", VerifiedGrandExchange.collectionAction(PLAIN, false, true, false, 1000));
		assertEquals("Collect", VerifiedGrandExchange.collectionAction(PLAIN, false, false, false, 1000));
	}

	@Test
	public void omittedFormKeepsTheClientDefault() {
		assertEquals("Collect-items", VerifiedGrandExchange.collectionAction(NOTEABLE, false, null, true, 1));
		assertEquals("Collect-notes", VerifiedGrandExchange.collectionAction(NOTEABLE, false, null, true, 2));
		assertEquals("Collect", VerifiedGrandExchange.collectionAction(PLAIN, false, null, true, 2));
	}

	@Test
	public void singleItemBoxUsesSingularOptionNames() {
		// Observed on the live client for a single Gold bar: "Collect-item", "Collect-note", "Bank", "Examine".
		String[] single = {"Collect-item", "Collect-note", "Bank", "Examine"};
		assertEquals("Collect-item", VerifiedGrandExchange.collectionAction(single, false, null, true, 1));
	}

	@Test
	public void actionIndexMatchesExactly() {
		assertEquals(1, VerifiedGrandExchange.actionIndex(PLAIN, "Collect"));
		assertEquals(-1, VerifiedGrandExchange.actionIndex(null, "Collect"));
		assertEquals(-1, VerifiedGrandExchange.actionIndex(PLAIN, "collect"));
	}

	@Test
	public void submittedOfferMustBeInAPreviouslyEmptySlot() {
		Offer[] before = new Offer[8];
		before[0] = offer(1, GrandExchangeOfferState.BUYING, 150, 0, 10);
		Offer[] after = before.clone();
		assertNull(VerifiedGrandExchange.findSubmitted(before, after, 2357, true, 10, 150));

		after[3] = offer(4, GrandExchangeOfferState.BOUGHT, 150, 10, 10);
		assertSame(after[3], VerifiedGrandExchange.findSubmitted(before, after, 2357, true, 10, 150));
		assertNull(VerifiedGrandExchange.findSubmitted(before, after, 2357, false, 10, 150));
		assertNull(VerifiedGrandExchange.findSubmitted(before, after, 2357, true, 10, 149));
	}

	@Test
	public void submittedOfferMayReplaceAFinishedOfferInTheSameSlot() {
		// Seen live: a bulk collect was still clearing slot 1 when the new offer landed there.
		Offer[] before = new Offer[8];
		before[0] = new Offer(1, 892, "Rune arrow", GrandExchangeOfferState.CANCELLED_BUY, 109, 0, 504, 0);
		Offer[] after = new Offer[8];
		after[0] = new Offer(1, 892, "Rune arrow", GrandExchangeOfferState.BUYING, 111, 0, 495, 0);
		assertSame(after[0], VerifiedGrandExchange.findSubmitted(before, after, 892, true, 495, 111));
		// An identical finished order cannot be told apart from the new one: stay unknown.
		before[0] = new Offer(1, 892, "Rune arrow", GrandExchangeOfferState.BOUGHT, 111, 495, 495, 0);
		after[0] = new Offer(1, 892, "Rune arrow", GrandExchangeOfferState.BOUGHT, 111, 495, 495, 0);
		assertNull(VerifiedGrandExchange.findSubmitted(before, after, 892, true, 495, 111));
		// An active offer occupying the slot is never mistaken for the new one.
		before[0] = new Offer(1, 892, "Rune arrow", GrandExchangeOfferState.BUYING, 111, 0, 495, 0);
		assertNull(VerifiedGrandExchange.findSubmitted(before, after, 892, true, 495, 111));
	}

	@Test
	public void reusedSlotIsNotTheSameOrder() {
		Offer original = offer(2, GrandExchangeOfferState.BUYING, 150, 3, 10);
		assertTrue(original.sameOrder(offer(2, GrandExchangeOfferState.CANCELLED_BUY, 150, 3, 10)));
		assertFalse(original.sameOrder(offer(2, GrandExchangeOfferState.SELLING, 150, 0, 10)));
		assertFalse(original.sameOrder(offer(2, GrandExchangeOfferState.BUYING, 150, 0, 11)));
		assertFalse(original.sameOrder(null));
	}

	@Test
	public void inventoryCountsNotedAndUnnotedTogether() {
		Inventory inv = new Inventory(Map.of(2357, 10L), Map.of(2357, Map.of(2357, 2L, 2358, 8L)), 10);
		assertEquals(10L, inv.count(2357));
		assertEquals(2358, inv.offerId(2357));
		assertEquals(0L, inv.count(995));
		assertEquals(0, inv.offerId(995));
	}

	@Test
	public void bulkCollectIsVerifiedByFinishedOffersLeaving() {
		Offer bought = offer(1, GrandExchangeOfferState.BOUGHT, 52, 10, 10);
		Offer cancelled = offer(2, GrandExchangeOfferState.CANCELLED_SELL, 57, 3, 10);
		Offer resting = offer(3, GrandExchangeOfferState.BUYING, 50, 0, 10);
		Offer[] before = slots(bought, cancelled, resting);

		VerifiedGrandExchange.BulkResult ok = VerifiedGrandExchange.evaluateBulk(
				new VerifiedGrandExchange.BulkResult(), before, slots(null, null, resting), true, true, null);
		assertEquals("collected", ok.outcome);
		assertNull(ok.errorCode);
		assertEquals(java.util.List.of(1, 2), ok.cleared);

		VerifiedGrandExchange.BulkResult stuck = VerifiedGrandExchange.evaluateBulk(
				new VerifiedGrandExchange.BulkResult(), before, slots(bought, null, resting), true, true, null);
		assertEquals("unknown", stuck.outcome);
		assertEquals(java.util.List.of(1), stuck.remaining);
	}

	@Test
	public void bulkCollectWithNothingCollectableDoesNotClick() {
		Offer[] before = slots(offer(1, GrandExchangeOfferState.BUYING, 50, 0, 10));
		assertFalse(VerifiedGrandExchange.hasCollectable(before));
		assertEquals("nothing_to_collect", VerifiedGrandExchange.evaluateBulk(
				new VerifiedGrandExchange.BulkResult(), before, before, true, false, null).outcome);
	}

	@Test
	public void partlyFilledActiveOffersAreNeverReportedAsCollected() {
		Offer partial = offer(1, GrandExchangeOfferState.BUYING, 50, 4, 10);
		Offer[] before = slots(partial);
		VerifiedGrandExchange.BulkResult toBank = VerifiedGrandExchange.evaluateBulk(
				new VerifiedGrandExchange.BulkResult(), before, before, true, true, null);
		assertEquals("unknown", toBank.outcome);
		assertTrue(toBank.error.contains("slot collection"));
		assertEquals(java.util.List.of(1), toBank.unverified);

		// An inventory change is not attributable to the active offer, so it is not proof.
		VerifiedGrandExchange.BulkResult inv = new VerifiedGrandExchange.BulkResult();
		inv.received.put(2357, 4L);
		VerifiedGrandExchange.BulkResult r = VerifiedGrandExchange.evaluateBulk(inv, before, before, false, true, null);
		assertEquals("unknown", r.outcome);
		assertEquals("unverified", r.errorCode);
		assertEquals(java.util.List.of(1), r.unverified);
	}

	@Test
	public void clearingOneFinishedOfferDoesNotHideUnverifiedActiveProceeds() {
		Offer bought = offer(1, GrandExchangeOfferState.BOUGHT, 52, 10, 10);
		Offer partial = offer(2, GrandExchangeOfferState.SELLING, 57, 3, 10);
		Offer[] before = slots(bought, partial);
		for (boolean toBank : new boolean[]{true, false}) {
			VerifiedGrandExchange.BulkResult r = new VerifiedGrandExchange.BulkResult();
			if (!toBank) r.received.put(2357, 10L);
			VerifiedGrandExchange.evaluateBulk(r, before, slots(null, partial), toBank, true, null);
			assertEquals("unknown", r.outcome);
			assertEquals("unverified", r.errorCode);
			assertEquals(java.util.List.of(1), r.cleared);
			assertEquals(java.util.List.of(2), r.unverified);
		}
	}

	@Test
	public void bankCollectionNeedsEvidence() {
		Offer active = offer(1, GrandExchangeOfferState.BUYING, 50, 4, 10);
		Offer bought = offer(2, GrandExchangeOfferState.BOUGHT, 50, 10, 10);
		VerifiedGrandExchange.Collection box = new VerifiedGrandExchange.Collection(2, 2357, 4, -1, "Bank", 0);

		// Box gone, but the player is logged out or the details screen closed: no evidence.
		assertFalse(VerifiedGrandExchange.bankCollectionObserved(active, box,
				new VerifiedGrandExchange.BankView(false, null, false, true, -1, 0)));
		assertFalse(VerifiedGrandExchange.bankCollectionObserved(active, box,
				new VerifiedGrandExchange.BankView(true, active, false, true, -1, 0)));
		assertFalse(VerifiedGrandExchange.bankCollectionObserved(bought, box,
				new VerifiedGrandExchange.BankView(false, null, false, true, -1, 0)));
		// The slot changed under the open screen.
		assertFalse(VerifiedGrandExchange.bankCollectionObserved(active, box,
				new VerifiedGrandExchange.BankView(true, offer(1, GrandExchangeOfferState.BUYING, 51, 4, 10), true, true, -1, 0)));
		// The box still holds the items.
		assertFalse(VerifiedGrandExchange.bankCollectionObserved(active, box,
				new VerifiedGrandExchange.BankView(true, active, true, false, 2357, 4)));
		// Evidence: the box emptied on the same live details screen.
		assertTrue(VerifiedGrandExchange.bankCollectionObserved(active, box,
				new VerifiedGrandExchange.BankView(true, active, true, true, -1, 0)));
		// Logged in but the offer array could not be read: not an empty slot.
		assertFalse(VerifiedGrandExchange.bankCollectionObserved(bought, box,
				new VerifiedGrandExchange.BankView(false, null, true, true, -1, 0)));
		// Evidence: a finished offer left its slot in a readable offer array.
		assertTrue(VerifiedGrandExchange.bankCollectionObserved(bought, box,
				new VerifiedGrandExchange.BankView(true, null, false, true, -1, 0)));
	}

	@Test
	public void failedClickIsNotCollected() {
		Offer[] before = slots(offer(1, GrandExchangeOfferState.BOUGHT, 52, 10, 10));
		VerifiedGrandExchange.BulkResult r = VerifiedGrandExchange.evaluateBulk(
				new VerifiedGrandExchange.BulkResult(), before, null, true, false, "no button");
		assertEquals("not_collected", r.outcome);
		assertEquals("ui_unavailable", r.errorCode);
	}

	@Test
	public void inventoryDeltaCountsActualIds() {
		Inventory before = new Inventory(Map.of(995, 100L), Map.of(995, Map.of(995, 100L)), 27);
		Inventory after = new Inventory(Map.of(995, 180L, 2357, 10L),
				Map.of(995, Map.of(995, 180L), 2357, Map.of(2358, 10L)), 26);
		Map<Integer, Long> delta = VerifiedGrandExchange.inventoryDelta(before, after);
		assertEquals(Long.valueOf(80), delta.get(995));
		assertEquals(Long.valueOf(10), delta.get(2358));
	}

	private static Offer[] slots(Offer... offers) {
		Offer[] all = new Offer[8];
		for (Offer o : offers) {
			if (o != null) all[o.slot - 1] = o;
		}
		return all;
	}

	private static Offer offer(int slot, GrandExchangeOfferState state, long price, int done, int total) {
		return new Offer(slot, 2357, "Gold bar", state, price, done, total, done * price);
	}
}
