package net.runelite.client.plugins.microbot.agentserver.handler;

import com.google.gson.Gson;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import net.runelite.api.Client;
import net.runelite.api.GrandExchangeOffer;
import net.runelite.api.GrandExchangeOfferState;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.util.grandexchange.GrandExchangeRequest;
import net.runelite.client.plugins.microbot.util.grandexchange.Rs2GrandExchange;
import net.runelite.client.plugins.microbot.util.grandexchange.VerifiedGrandExchange;
import net.runelite.client.plugins.microbot.util.grandexchange.VerifiedGrandExchange.CollectResult;
import net.runelite.client.plugins.microbot.util.grandexchange.VerifiedGrandExchange.Inventory;
import net.runelite.client.plugins.microbot.util.grandexchange.VerifiedGrandExchange.ItemInfo;
import net.runelite.client.plugins.microbot.util.grandexchange.VerifiedGrandExchange.Offer;
import net.runelite.client.plugins.microbot.util.grandexchange.VerifiedGrandExchange.SubmitStage;
import net.runelite.client.plugins.microbot.util.inventory.Rs2Inventory;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.locks.ReentrantLock;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class GrandExchangeHandlerTest {

	private static final int GOLD_BAR = 2357;

	private MockedStatic<Microbot> microbot;
	private MockedStatic<Rs2GrandExchange> grandExchange;
	private MockedStatic<Rs2Inventory> inventory;
	private MockedStatic<VerifiedGrandExchange> verified;
	private ByteArrayOutputStream responseBody;
	private Offer[] slots;

	@Before
	public void setUp() {
		Client client = mock(Client.class);
		when(client.getGrandExchangeOffers()).thenReturn(new GrandExchangeOffer[0]);
		microbot = Mockito.mockStatic(Microbot.class);
		microbot.when(Microbot::getClient).thenReturn(client);
		grandExchange = Mockito.mockStatic(Rs2GrandExchange.class);
		inventory = Mockito.mockStatic(Rs2Inventory.class);
		verified = Mockito.mockStatic(VerifiedGrandExchange.class);
		slots = new Offer[VerifiedGrandExchange.SLOT_COUNT];
		verified.when(VerifiedGrandExchange::readOffers).thenAnswer(i -> slots.clone());
		verified.when(() -> VerifiedGrandExchange.readOffer(anyInt())).thenAnswer(i -> slots[(int) i.getArgument(0) - 1]);
		verified.when(() -> VerifiedGrandExchange.resolveItem(any(), any(), any()))
				.thenReturn(new ItemInfo(GOLD_BAR, "Gold bar"));
		grandExchange.when(Rs2GrandExchange::getAvailableSlotsCount).thenReturn(8);
		responseBody = new ByteArrayOutputStream();
	}

	@After
	public void tearDown() {
		verified.close();
		inventory.close();
		grandExchange.close();
		microbot.close();
	}

	// ------------------------------------------------------------------ buy / sell

	@Test
	public void buyWithEveryGeSlotInUseIsRefused() throws IOException {
		holding(VerifiedGrandExchange.COINS, 1500);
		grandExchange.when(Rs2GrandExchange::isOpen).thenReturn(true);
		grandExchange.when(Rs2GrandExchange::getAvailableSlotsCount).thenReturn(0);
		HttpExchange exchange = post("/ge/buy", "{\"name\":\"Gold bar\",\"quantity\":10,\"price\":150}");

		handler().handleRequest(exchange);

		verify(exchange).sendResponseHeaders(eq(409), anyLong());
		assertEquals("no_free_slot", json().get("errorCode"));
		verified.verify(() -> VerifiedGrandExchange.submit(any()), never());
	}

	@Test
	public void buyAwayFromTheExchangeIsRefusedWithoutWalking() throws IOException {
		holding(VerifiedGrandExchange.COINS, 1500);
		HttpExchange exchange = post("/ge/buy", "{\"name\":\"Gold bar\",\"quantity\":10,\"price\":150}");

		handler().handleRequest(exchange);

		verify(exchange).sendResponseHeaders(eq(409), anyLong());
		assertTrue(response().contains("POST /walk"));
		verified.verify(() -> VerifiedGrandExchange.submit(any()), never());
	}

	@Test
	public void buyByNameAtTheOpenExchangeReturnsTheObservedOffer() throws IOException {
		grandExchange.when(Rs2GrandExchange::isOpen).thenReturn(true);
		holding(VerifiedGrandExchange.COINS, 1500);
		verified.when(() -> VerifiedGrandExchange.submit(any())).thenReturn(SubmitStage.CONFIRM_CLICKED);
		Offer placed = offer(2, GrandExchangeOfferState.BOUGHT, 150, 10, 10);
		verified.when(() -> VerifiedGrandExchange.awaitSubmitted(any(), eq(GOLD_BAR), eq(true), eq(10), eq(150)))
				.thenReturn(placed);
		HttpExchange exchange = post("/ge/buy", "{\"name\":\"Gold bar\",\"quantity\":10,\"price\":150}");

		handler().handleRequest(exchange);

		verify(exchange).sendResponseHeaders(eq(200), anyLong());
		Map<?, ?> body = json();
		assertEquals(true, body.get("success"));
		assertEquals("submitted", body.get("outcome"));
		assertEquals("BOUGHT", ((Map<?, ?>) body.get("offer")).get("state"));
		ArgumentCaptor<GrandExchangeRequest> request = ArgumentCaptor.forClass(GrandExchangeRequest.class);
		verified.verify(() -> VerifiedGrandExchange.submit(request.capture()));
		assertTrue(request.getValue().isVerifySetup());
		assertEquals(GOLD_BAR, request.getValue().getItemId());
	}

	@Test
	public void mismatchedNameAndItemIdAreRejectedBeforeReadingInventory() throws IOException {
		verified.when(() -> VerifiedGrandExchange.resolveItem(eq(GOLD_BAR), eq("Iron bar"), any())).thenAnswer(i -> {
			((String[]) i.getArgument(2))[0] = "itemId 2357 is 'Gold bar', not 'Iron bar'";
			return null;
		});
		HttpExchange exchange = post("/ge/buy", "{\"name\":\"Iron bar\",\"itemId\":2357,\"quantity\":1,\"price\":1}");

		try {
			handler().handleRequest(exchange);
			throw new AssertionError("expected a 400");
		} catch (AgentHandler.BadRequestException e) {
			assertTrue(e.getMessage().contains("not 'Iron bar'"));
		}
		verified.verify(VerifiedGrandExchange::readInventory, never());
	}

	@Test(expected = AgentHandler.BadRequestException.class)
	public void buyWithoutNameOrItemIdIsRejected() throws IOException {
		handler().handleRequest(post("/ge/buy", "{\"quantity\":1,\"price\":1}"));
	}

	@Test
	public void insufficientCoinsAreRefusedBeforeOpeningTheExchange() throws IOException {
		holding(VerifiedGrandExchange.COINS, 1499);
		HttpExchange exchange = post("/ge/buy", "{\"itemId\":2357,\"quantity\":10,\"price\":150}");

		handler().handleRequest(exchange);

		verify(exchange).sendResponseHeaders(eq(409), anyLong());
		Map<?, ?> body = json();
		assertEquals(false, body.get("success"));
		assertEquals("insufficient_funds", body.get("errorCode"));
		assertEquals(1500.0, body.get("required"));
		assertEquals(1499.0, body.get("available"));
		assertTrue(body.containsKey("offers"));
		grandExchange.verify(Rs2GrandExchange::openExchange, never());
		verified.verify(() -> VerifiedGrandExchange.submit(any()), never());
	}

	@Test
	public void insufficientItemsAreRefusedForASell() throws IOException {
		holding(GOLD_BAR, 4);
		HttpExchange exchange = post("/ge/sell", "{\"name\":\"Gold bar\",\"quantity\":5,\"price\":150}");

		handler().handleRequest(exchange);

		Map<?, ?> body = json();
		assertEquals("insufficient_items", body.get("errorCode"));
		assertEquals((double) GOLD_BAR, body.get("itemId"));
		verified.verify(() -> VerifiedGrandExchange.submit(any()), never());
	}

	@Test
	public void sellOffersTheActualNotedId() throws IOException {
		grandExchange.when(Rs2GrandExchange::isOpen).thenReturn(true);
		Map<Integer, Long> actual = new HashMap<>();
		actual.put(GOLD_BAR, 2L);
		actual.put(GOLD_BAR + 1, 8L);
		verified.when(VerifiedGrandExchange::readInventory).thenReturn(
				new Inventory(Map.of(GOLD_BAR, 10L), Map.of(GOLD_BAR, actual), 20));
		verified.when(() -> VerifiedGrandExchange.submit(any())).thenReturn(SubmitStage.CONFIRM_CLICKED);

		handler().handleRequest(post("/ge/sell", "{\"name\":\"Gold bar\",\"quantity\":10,\"price\":150}"));

		ArgumentCaptor<GrandExchangeRequest> request = ArgumentCaptor.forClass(GrandExchangeRequest.class);
		verified.verify(() -> VerifiedGrandExchange.submit(request.capture()));
		assertEquals(GOLD_BAR + 1, request.getValue().getInventoryItemId());
		assertEquals(GOLD_BAR, request.getValue().getItemId());
		assertEquals("unknown", json().get("outcome"));
	}

	@Test
	public void abandonedSetupIsReportedAsNotSubmitted() throws IOException {
		grandExchange.when(Rs2GrandExchange::isOpen).thenReturn(true);
		holding(VerifiedGrandExchange.COINS, 1500);
		verified.when(() -> VerifiedGrandExchange.submit(any())).thenReturn(SubmitStage.NOT_CONFIRMED);
		HttpExchange exchange = post("/ge/buy", "{\"name\":\"Gold bar\",\"quantity\":10,\"price\":150}");

		handler().handleRequest(exchange);

		verify(exchange).sendResponseHeaders(eq(409), anyLong());
		assertEquals("not_submitted", json().get("outcome"));
		verified.verify(() -> VerifiedGrandExchange.awaitSubmitted(any(), anyInt(), anyBoolean(), anyInt(), anyInt()), never());
	}

	@Test
	public void unobservedSubmissionIsReportedAsUnknown() throws IOException {
		grandExchange.when(Rs2GrandExchange::isOpen).thenReturn(true);
		holding(VerifiedGrandExchange.COINS, 1500);
		verified.when(() -> VerifiedGrandExchange.submit(any())).thenReturn(SubmitStage.CONFIRM_CLICKED);
		HttpExchange exchange = post("/ge/buy", "{\"name\":\"Gold bar\",\"quantity\":10,\"price\":150}");

		handler().handleRequest(exchange);

		verify(exchange).sendResponseHeaders(eq(409), anyLong());
		Map<?, ?> body = json();
		assertEquals("unknown", body.get("outcome"));
		assertEquals("unverified", body.get("errorCode"));
	}

	@Test
	public void preflightPassesOnExactBalancesAndReportsShortfalls() {
		Inventory inv = new Inventory(Map.of(VerifiedGrandExchange.COINS, 1500L, GOLD_BAR, 10L), Map.of(), 20);
		assertNull(GrandExchangeHandler.preflight(true, GOLD_BAR, 10, 150, inv));
		assertNull(GrandExchangeHandler.preflight(false, GOLD_BAR, 10, 1, inv));
		Map<String, Object> shortfall = GrandExchangeHandler.preflight(false, GOLD_BAR, 11, 1, inv);
		assertEquals(11L, shortfall.get("required"));
		assertEquals(10L, shortfall.get("available"));
	}

	@Test
	public void preflightMultipliesWithoutOverflow() {
		Inventory inv = new Inventory(Map.of(VerifiedGrandExchange.COINS, (long) Integer.MAX_VALUE), Map.of(), 20);
		Map<String, Object> shortfall = GrandExchangeHandler.preflight(true, GOLD_BAR, Integer.MAX_VALUE, Integer.MAX_VALUE, inv);
		assertEquals((long) Integer.MAX_VALUE * Integer.MAX_VALUE, shortfall.get("required"));
		assertEquals("insufficient_funds", shortfall.get("errorCode"));
	}

	// ------------------------------------------------------------------ abort

	@Test
	public void abortBySlotCancelsWithoutCollectingEvenWithAFullInventory() throws IOException {
		grandExchange.when(Rs2GrandExchange::isOpen).thenReturn(true);
		inventory.when(Rs2Inventory::isFull).thenReturn(true);
		Offer active = offer(3, GrandExchangeOfferState.BUYING, 150, 4, 10);
		slots[2] = active;
		Offer unrelated = offer(5, GrandExchangeOfferState.SELLING, 9, 0, 1);
		slots[4] = unrelated;
		verified.when(() -> VerifiedGrandExchange.abort(any(), any())).thenAnswer(i -> {
			slots[2] = offer(3, GrandExchangeOfferState.CANCELLED_BUY, 150, 4, 10);
			return true;
		});
		HttpExchange exchange = post("/ge/abort", "{\"slot\":3}");

		handler().handleRequest(exchange);

		verify(exchange).sendResponseHeaders(eq(200), anyLong());
		Map<?, ?> body = json();
		assertEquals("cancelled", body.get("outcome"));
		assertEquals(4.0, ((Map<?, ?>) body.get("after")).get("done"));
		verified.verify(() -> VerifiedGrandExchange.abort(eq(active), any()));
		verified.verify(() -> VerifiedGrandExchange.abort(eq(unrelated), any()), never());
		grandExchange.verify(() -> Rs2GrandExchange.collectAll(anyBoolean()), never());
		grandExchange.verify(() -> Rs2GrandExchange.abortOffer(any(), anyBoolean()), never());
		verified.verify(() -> VerifiedGrandExchange.collect(any(), anyBoolean(), any(), any()), never());
	}

	@Test
	public void legacyAbortByNameAlsoStopsCollecting() throws IOException {
		grandExchange.when(Rs2GrandExchange::isOpen).thenReturn(true);
		slots[0] = offer(1, GrandExchangeOfferState.BUYING, 150, 0, 10);
		verified.when(() -> VerifiedGrandExchange.abort(any(), any())).thenAnswer(i -> {
			slots[0] = offer(1, GrandExchangeOfferState.CANCELLED_BUY, 150, 0, 10);
			return true;
		});

		handler().handleRequest(post("/ge/abort", "{\"name\":\"gold bar\"}"));

		assertEquals("cancelled", json().get("outcome"));
		grandExchange.verify(() -> Rs2GrandExchange.collectAll(anyBoolean()), never());
	}

	@Test
	public void ambiguousNameIsRefused() throws IOException {
		slots[0] = offer(1, GrandExchangeOfferState.BUYING, 150, 0, 10);
		slots[1] = offer(2, GrandExchangeOfferState.BUYING, 140, 0, 10);
		HttpExchange exchange = post("/ge/abort", "{\"name\":\"Gold bar\"}");

		handler().handleRequest(exchange);

		verify(exchange).sendResponseHeaders(eq(409), anyLong());
		assertEquals("ambiguous_offer", json().get("errorCode"));
		verified.verify(() -> VerifiedGrandExchange.abort(any(), any()), never());
	}

	@Test
	public void emptySlotIsRefused() throws IOException {
		handler().handleRequest(post("/ge/abort", "{\"slot\":4}"));

		assertEquals("empty_slot", json().get("errorCode"));
		verified.verify(() -> VerifiedGrandExchange.abort(any(), any()), never());
	}

	@Test(expected = AgentHandler.BadRequestException.class)
	public void slotOutOfRangeIsRejected() throws IOException {
		handler().handleRequest(post("/ge/abort", "{\"slot\":9}"));
	}

	@Test
	public void terminalOfferIsReportedWithoutAnotherClick() throws IOException {
		slots[0] = offer(1, GrandExchangeOfferState.BOUGHT, 150, 10, 10);
		HttpExchange exchange = post("/ge/abort", "{\"slot\":1}");

		handler().handleRequest(exchange);

		verify(exchange).sendResponseHeaders(eq(200), anyLong());
		assertEquals("already_terminal", json().get("outcome"));
		verified.verify(() -> VerifiedGrandExchange.abort(any(), any()), never());
	}

	@Test
	public void expectedOfferMismatchIsRefused() throws IOException {
		slots[0] = offer(1, GrandExchangeOfferState.BUYING, 150, 6, 10);
		HttpExchange exchange = post("/ge/abort", "{\"slot\":1,\"expectedOffer\":{\"itemId\":2357,\"done\":5}}");

		handler().handleRequest(exchange);

		verify(exchange).sendResponseHeaders(eq(409), anyLong());
		Map<?, ?> body = json();
		assertEquals("offer_changed", body.get("errorCode"));
		assertTrue(String.valueOf(body.get("error")).contains("done expected 5"));
		verified.verify(() -> VerifiedGrandExchange.abort(any(), any()), never());
	}

	@Test(expected = AgentHandler.BadRequestException.class)
	public void unknownExpectedOfferFieldIsRejected() throws IOException {
		slots[0] = offer(1, GrandExchangeOfferState.BUYING, 150, 6, 10);
		handler().handleRequest(post("/ge/abort", "{\"slot\":1,\"expectedOffer\":{\"qty\":5}}"));
	}

	@Test
	public void expectedOfferEchoedFromGetMatches() {
		Offer offer = offer(1, GrandExchangeOfferState.BUYING, 150, 6, 10);
		Map<?, ?> echoed = new Gson().fromJson(new Gson().toJson(offer.toMap()), Map.class);
		assertNull(GrandExchangeHandler.expectedMismatch(offer, echoed));
	}

	@Test
	public void abortOutcomesFollowTheObservedState() {
		Offer before = offer(1, GrandExchangeOfferState.BUYING, 150, 2, 10);
		assertEquals("completed", GrandExchangeHandler.abortOutcome(before, offer(1, GrandExchangeOfferState.BOUGHT, 150, 10, 10), true, null)[0]);
		assertArrayEquals(new String[]{"unknown", "unverified"}, Arrays.copyOf(GrandExchangeHandler.abortOutcome(before, before, true, null), 2));
		assertEquals("not_cancelled", GrandExchangeHandler.abortOutcome(before, before, false, null)[0]);
		assertEquals("offer_changed", GrandExchangeHandler.abortOutcome(before, null, true, null)[1]);
		assertEquals("offer_changed", GrandExchangeHandler.abortOutcome(before, offer(1, GrandExchangeOfferState.BUYING, 151, 0, 10), true, null)[1]);
	}

	// ------------------------------------------------------------------ collect

	@Test
	public void collectWithAFullInventoryIsRefusedInsteadOfBanking() throws IOException {
		grandExchange.when(Rs2GrandExchange::isOpen).thenReturn(true);
		inventory.when(Rs2Inventory::isFull).thenReturn(true);
		HttpExchange exchange = post("/ge/collect", "{\"toBank\":true}");

		handler().handleRequest(exchange);

		verify(exchange).sendResponseHeaders(eq(409), anyLong());
		grandExchange.verify(() -> Rs2GrandExchange.collectAll(anyBoolean()), never());
	}

	@Test
	public void bulkCollectStillDefaultsToTheBank() throws IOException {
		grandExchange.when(Rs2GrandExchange::isOpen).thenReturn(true);
		VerifiedGrandExchange.BulkResult done = new VerifiedGrandExchange.BulkResult();
		done.outcome = "collected";
		verified.when(() -> VerifiedGrandExchange.collectAll(anyBoolean())).thenReturn(done);

		HttpExchange exchange = post("/ge/collect", "{}");
		handler().handleRequest(exchange);
		verified.verify(() -> VerifiedGrandExchange.collectAll(true));
		verify(exchange).sendResponseHeaders(eq(200), anyLong());
		assertEquals("bank", json().get("destination"));

		handler().handleRequest(post("/ge/collect", "{\"toBank\":false}"));
		verified.verify(() -> VerifiedGrandExchange.collectAll(false));
	}

	@Test
	public void unverifiedBulkCollectIsReportedAsAFailure() throws IOException {
		grandExchange.when(Rs2GrandExchange::isOpen).thenReturn(true);
		VerifiedGrandExchange.BulkResult unverified = new VerifiedGrandExchange.BulkResult();
		unverified.outcome = "unknown";
		unverified.errorCode = "unverified";
		unverified.error = "Finished offers in slots [1] were not cleared";
		unverified.remaining.add(1);
		verified.when(() -> VerifiedGrandExchange.collectAll(anyBoolean())).thenReturn(unverified);
		HttpExchange exchange = post("/ge/collect", "{\"toBank\":false}");

		handler().handleRequest(exchange);

		verify(exchange).sendResponseHeaders(eq(409), anyLong());
		Map<?, ?> body = json();
		assertEquals(false, body.get("success"));
		assertEquals("unknown", body.get("outcome"));
		assertTrue(body.containsKey("received"));
	}

	@Test(expected = AgentHandler.BadRequestException.class)
	public void notedToTheBankIsRejected() throws IOException {
		handler().handleRequest(post("/ge/collect", "{\"slot\":1,\"noted\":true}"));
	}

	@Test(expected = AgentHandler.BadRequestException.class)
	public void notedWithBulkCollectionIsRejected() throws IOException {
		handler().handleRequest(post("/ge/collect", "{\"toBank\":false,\"noted\":true}"));
	}

	@Test
	public void slotCollectPassesTheRequestedForm() throws IOException {
		grandExchange.when(Rs2GrandExchange::isOpen).thenReturn(true);
		slots[0] = offer(1, GrandExchangeOfferState.BUYING, 150, 4, 10);
		verified.when(() -> VerifiedGrandExchange.collect(any(), anyBoolean(), any(), any())).thenReturn(new CollectResult());
		HttpExchange exchange = post("/ge/collect", "{\"slot\":1,\"toBank\":false,\"noted\":false}");

		handler().handleRequest(exchange);

		verify(exchange).sendResponseHeaders(eq(200), anyLong());
		Map<?, ?> body = json();
		assertEquals("collected", body.get("outcome"));
		assertEquals("inventory", body.get("destination"));
		assertEquals(4.0, ((Map<?, ?>) body.get("before")).get("done"));
		verified.verify(() -> VerifiedGrandExchange.collect(eq(slots[0]), eq(false), eq(false), any()));
		grandExchange.verify(() -> Rs2GrandExchange.collectAll(anyBoolean()), never());
	}

	@Test
	public void failedSlotCollectNeverFallsBackToCollectAll() throws IOException {
		grandExchange.when(Rs2GrandExchange::isOpen).thenReturn(true);
		slots[0] = offer(1, GrandExchangeOfferState.BOUGHT, 150, 10, 10);
		CollectResult failed = new CollectResult();
		failed.errorCode = "form_unavailable";
		failed.error = "no Collect-notes";
		verified.when(() -> VerifiedGrandExchange.collect(any(), anyBoolean(), any(), any())).thenReturn(failed);
		HttpExchange exchange = post("/ge/collect", "{\"slot\":1,\"toBank\":false,\"noted\":true}");

		handler().handleRequest(exchange);

		verify(exchange).sendResponseHeaders(eq(409), anyLong());
		Map<?, ?> body = json();
		assertEquals("not_collected", body.get("outcome"));
		assertEquals("form_unavailable", body.get("errorCode"));
		grandExchange.verify(() -> Rs2GrandExchange.collectAll(anyBoolean()), never());
		verified.verify(() -> VerifiedGrandExchange.collectAll(anyBoolean()), never());
	}

	@Test
	@SuppressWarnings("unchecked")
	public void slotCollectHandsTheExpectedOfferGuardToTheCollector() throws IOException {
		grandExchange.when(Rs2GrandExchange::isOpen).thenReturn(true);
		slots[0] = offer(1, GrandExchangeOfferState.BUYING, 150, 4, 10);
		ArgumentCaptor<java.util.function.Predicate<Offer>> guard = ArgumentCaptor.forClass(java.util.function.Predicate.class);
		verified.when(() -> VerifiedGrandExchange.collect(any(), anyBoolean(), any(), guard.capture())).thenReturn(new CollectResult());

		handler().handleRequest(post("/ge/collect", "{\"slot\":1,\"toBank\":false,\"expectedOffer\":{\"done\":4,\"spent\":600}}"));

		assertTrue(guard.getValue().test(slots[0]));
		// A fill after the request was read must stop the collection.
		assertFalse(guard.getValue().test(offer(1, GrandExchangeOfferState.BUYING, 150, 5, 10)));
		assertFalse(guard.getValue().test(null));
	}

	@Test
	public void abortRefusedByTheGuardIsReportedAsOfferChanged() throws IOException {
		grandExchange.when(Rs2GrandExchange::isOpen).thenReturn(true);
		slots[0] = offer(1, GrandExchangeOfferState.BUYING, 150, 4, 10);
		verified.when(() -> VerifiedGrandExchange.abort(any(), any())).thenAnswer(i -> {
			slots[0] = offer(1, GrandExchangeOfferState.BUYING, 150, 5, 10);
			return false;
		});
		HttpExchange exchange = post("/ge/abort", "{\"slot\":1,\"expectedOffer\":{\"done\":4}}");

		handler().handleRequest(exchange);

		verify(exchange).sendResponseHeaders(eq(409), anyLong());
		assertEquals("not_cancelled", json().get("outcome"));
		assertEquals("offer_changed", json().get("errorCode"));
	}

	@Test
	public void slotCollectOmittedNotedUsesTheClientDefault() throws IOException {
		grandExchange.when(Rs2GrandExchange::isOpen).thenReturn(true);
		slots[0] = offer(1, GrandExchangeOfferState.BOUGHT, 150, 10, 10);
		verified.when(() -> VerifiedGrandExchange.collect(any(), anyBoolean(), any(), any())).thenReturn(new CollectResult());

		handler().handleRequest(post("/ge/collect", "{\"slot\":1,\"toBank\":false}"));

		verified.verify(() -> VerifiedGrandExchange.collect(eq(slots[0]), eq(false), isNull(), any()));
	}

	// ------------------------------------------------------------------ lock

	@Test
	public void bankAndExchangeWritesShareOneLock() throws Exception {
		ReentrantLock lock = new ReentrantLock();
		CountDownLatch held = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		Thread holder = new Thread(() -> {
			lock.lock();
			held.countDown();
			try {
				release.await();
			} catch (InterruptedException ignored) {
				Thread.currentThread().interrupt();
			} finally {
				lock.unlock();
			}
		});
		holder.start();
		held.await();
		try {
			HttpExchange ge = post("/ge/open", "{}");
			new GrandExchangeHandler(new Gson(), lock).handleRequest(ge);
			verify(ge).sendResponseHeaders(eq(409), anyLong());
			assertEquals("busy", json().get("errorCode"));
			grandExchange.verify(Rs2GrandExchange::openExchange, never());

			HttpExchange bank = post("/bank/deposit", "{}");
			new BankHandler(new Gson(), lock).handleRequest(bank);
			verify(bank).sendResponseHeaders(eq(409), anyLong());
			assertEquals("busy", json().get("errorCode"));
			assertEquals(false, json().get("success"));
		} finally {
			release.countDown();
			holder.join();
		}
		assertFalse(lock.isLocked());
	}

	// ------------------------------------------------------------------ numbers

	@Test(expected = AgentHandler.BadRequestException.class)
	public void fractionalPriceIsRejected() {
		GrandExchangeHandler.requirePositiveWholeNumber(Map.of("price", 1.9), "price");
	}

	@Test(expected = AgentHandler.BadRequestException.class)
	public void zeroIsRejected() {
		GrandExchangeHandler.requirePositiveWholeNumber(Map.of("quantity", 0.0), "quantity");
	}

	@Test(expected = AgentHandler.BadRequestException.class)
	public void missingValueIsRejected() {
		GrandExchangeHandler.requirePositiveWholeNumber(Map.of(), "quantity");
	}

	@Test(expected = AgentHandler.BadRequestException.class)
	public void valuesAboveIntRangeAreRejected() {
		GrandExchangeHandler.requirePositiveWholeNumber(Map.of("price", 2147483648.0), "price");
	}

	@Test
	public void wholeNumbersFromJsonOrTextAreAccepted() {
		assertEquals(72, GrandExchangeHandler.requirePositiveWholeNumber(Map.of("price", 72.0), "price"));
		assertEquals(505, GrandExchangeHandler.requirePositiveWholeNumber(Map.of("quantity", "505"), "quantity"));
	}

	// ------------------------------------------------------------------ helpers

	private GrandExchangeHandler handler() {
		responseBody.reset();
		return new GrandExchangeHandler(new Gson());
	}

	private void holding(int canonicalId, long quantity) {
		verified.when(VerifiedGrandExchange::readInventory).thenReturn(new Inventory(
				Map.of(canonicalId, quantity), Map.of(canonicalId, Map.of(canonicalId, quantity)), 20));
	}

	private static Offer offer(int slot, GrandExchangeOfferState state, long price, int done, int total) {
		return new Offer(slot, GOLD_BAR, "Gold bar", state, price, done, total, done * price);
	}

	private String response() {
		return responseBody.toString(StandardCharsets.UTF_8);
	}

	private Map<?, ?> json() {
		return new Gson().fromJson(response(), LinkedHashMap.class);
	}

	private HttpExchange post(String path, String json) {
		responseBody.reset();
		HttpExchange exchange = mock(HttpExchange.class);
		when(exchange.getRequestMethod()).thenReturn("POST");
		when(exchange.getRequestURI()).thenReturn(URI.create(path));
		when(exchange.getRequestHeaders()).thenReturn(new Headers());
		when(exchange.getRequestBody()).thenReturn(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
		when(exchange.getResponseHeaders()).thenReturn(new Headers());
		when(exchange.getResponseBody()).thenReturn(responseBody);
		return exchange;
	}
}
