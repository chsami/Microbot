package net.runelite.client.plugins.microbot.util.grandexchange;

import net.runelite.api.Client;
import net.runelite.api.GrandExchangeOffer;
import net.runelite.api.GrandExchangeOfferState;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.util.grandexchange.models.GrandExchangeOfferDetails;
import net.runelite.client.plugins.microbot.util.player.Rs2Player;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;
import java.util.Optional;
import java.util.concurrent.Callable;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class Rs2GrandExchangeOfferStateTest {
	private Client client;
	private Field clientField;
	private Field threadField;
	private Object previousClient;
	private Object previousThread;

	@Before
	public void setUp() throws Exception {
		client = mock(Client.class);
		ClientThread clientThread = mock(ClientThread.class);
		when(clientThread.runOnClientThreadOptional(any())).thenAnswer(invocation ->
			Optional.ofNullable(((Callable<?>) invocation.getArgument(0)).call()));
		clientField = Microbot.class.getDeclaredField("client");
		threadField = Microbot.class.getDeclaredField("clientThread");
		clientField.setAccessible(true);
		threadField.setAccessible(true);
		previousClient = clientField.get(null);
		previousThread = threadField.get(null);
		clientField.set(null, client);
		threadField.set(null, clientThread);
	}

	@After
	public void tearDown() throws Exception {
		clientField.set(null, previousClient);
		threadField.set(null, previousThread);
	}

	@Test
	public void offerPriceIsReadFromTheLongNewOfferVarp() {
		when(client.getVarpLongValue(Rs2GrandExchange.GE_NEWOFFER_PRICE_VARP)).thenReturn(3_000_000_000L);

		assertEquals(3_000_000_000L, Rs2GrandExchange.getOfferPrice());
		verify(client, never()).getVarbitValue(anyInt());
	}

	@Test
	public void offerPriceFallsBackToTheIntGetterWhenTheVarpIsStoredAsAnInt() {
		when(client.getVarpLongValue(Rs2GrandExchange.GE_NEWOFFER_PRICE_VARP))
			.thenThrow(new IllegalArgumentException("varp 5753 is an int"));
		when(client.getVarpValue(Rs2GrandExchange.GE_NEWOFFER_PRICE_VARP)).thenReturn(1_500_000);

		assertEquals(1_500_000L, Rs2GrandExchange.getOfferPrice());
	}

	@Test
	public void offerPriceDoesNotReadTheIntGetterWhenTheVarpIsStoredAsALong() {
		when(client.getVarpLongValue(Rs2GrandExchange.GE_NEWOFFER_PRICE_VARP)).thenReturn(1234L);

		assertEquals(1234L, Rs2GrandExchange.getOfferPrice());
		verify(client, never()).getVarpValue(anyInt());
	}

	@Test
	public void offerPriceChangeIsMeasuredAgainstTheIntVarp() {
		when(client.getVarpLongValue(Rs2GrandExchange.GE_NEWOFFER_PRICE_VARP))
			.thenThrow(new IllegalArgumentException("varp 5753 is an int"));
		when(client.getVarpValue(Rs2GrandExchange.GE_NEWOFFER_PRICE_VARP)).thenReturn(1234);

		assertFalse(GrandExchangeWidget.hasOfferPriceChanged(1234L));
		assertTrue(GrandExchangeWidget.hasOfferPriceChanged(1175L));
	}

	@Test
	public void offerPriceChangeIsMeasuredAgainstTheVarp() {
		when(client.getVarpLongValue(Rs2GrandExchange.GE_NEWOFFER_PRICE_VARP)).thenReturn(1234L);

		assertFalse(GrandExchangeWidget.hasOfferPriceChanged(1234L));
		assertTrue(GrandExchangeWidget.hasOfferPriceChanged(1175L));
	}

	@Test
	public void offerSetupStateFollowsTheSetupPanelNotTheDetailsPanel() {
		Widget setup = mock(Widget.class);
		Widget details = mock(Widget.class);
		when(client.getWidget(InterfaceID.GeOffers.SETUP)).thenReturn(setup);
		when(client.getWidget(InterfaceID.GeOffers.DETAILS)).thenReturn(details);
		when(client.getWidget(InterfaceID.GE_OFFERS, 15)).thenReturn(details);
		when(details.isHidden()).thenReturn(true);

		when(setup.isHidden()).thenReturn(false);
		assertTrue(Rs2GrandExchange.isOfferScreenOpen());
		assertTrue(Rs2GrandExchange.isOfferSetupOpen());

		when(setup.isHidden()).thenReturn(true);
		assertFalse(Rs2GrandExchange.isOfferScreenOpen());
		assertFalse(Rs2GrandExchange.isOfferSetupOpen());
	}

	@Test
	public void slotIsNotAvailableWhenOffersArrayIsNullOrClientThreadTimesOut() throws Exception {
		try (MockedStatic<Rs2Player> player = mockStatic(Rs2Player.class)) {
			player.when(Rs2Player::isMember).thenReturn(true);
			GrandExchangeOffer empty = mock(GrandExchangeOffer.class);
			when(empty.getState()).thenReturn(GrandExchangeOfferState.EMPTY);

			when(client.getGrandExchangeOffers()).thenReturn(null);
			assertFalse(Rs2GrandExchange.isSlotAvailable(GrandExchangeSlots.ONE));
			assertNull(Rs2GrandExchange.getAvailableSlot());

			when(client.getGrandExchangeOffers()).thenReturn(new GrandExchangeOffer[]{empty});
			assertTrue(Rs2GrandExchange.isSlotAvailable(GrandExchangeSlots.ONE));
		}
	}

	@Test
	public void timeoutGivesNoFreeSlotAndNoOccupiedSlotWithOneClientThreadRead() throws Exception {
		try (MockedStatic<Rs2Player> player = mockStatic(Rs2Player.class)) {
			player.when(Rs2Player::isMember).thenReturn(true);
			ClientThread timedOut = mock(ClientThread.class);
			when(timedOut.runOnClientThreadOptional(any())).thenReturn(Optional.empty());
			threadField.set(null, timedOut);

			assertNull(Rs2GrandExchange.getAvailableSlot());
			verify(timedOut, times(1)).runOnClientThreadOptional(any());
		}
	}

	private GrandExchangeOffer offer(GrandExchangeOfferState state, int itemId, int sold, int total) {
		GrandExchangeOffer offer = mock(GrandExchangeOffer.class);
		when(offer.getState()).thenReturn(state);
		when(offer.getItemId()).thenReturn(itemId);
		when(offer.getQuantitySold()).thenReturn(sold);
		when(offer.getTotalQuantity()).thenReturn(total);
		when(offer.getPrice()).thenReturn(100L);
		when(offer.getSpent()).thenReturn(sold * 100L);
		return offer;
	}

	private void timeOutClientThread() throws Exception {
		ClientThread timedOut = mock(ClientThread.class);
		when(timedOut.runOnClientThreadOptional(any())).thenReturn(Optional.empty());
		threadField.set(null, timedOut);
	}

	@Test
	public void offerReadsComeFromOneClientThreadSnapshot() {
		GrandExchangeOffer[] offers = new GrandExchangeOffer[8];
		offers[0] = offer(GrandExchangeOfferState.BOUGHT, 995, 10, 10);
		offers[1] = offer(GrandExchangeOfferState.SELLING, 561, 3, 10);
		when(client.getGrandExchangeOffers()).thenReturn(offers);

		assertTrue(Rs2GrandExchange.hasBoughtOffer());
		assertFalse(Rs2GrandExchange.hasSoldOffer());
		assertFalse(Rs2GrandExchange.hasFinishedSellingOffers());
		assertTrue(Rs2GrandExchange.hasFinishedBuyingOffers());
		assertEquals(GrandExchangeSlots.TWO, Rs2GrandExchange.findSlotForItem(561, true));
		assertEquals(1, Rs2GrandExchange.getCompletedOffers().size());
		assertEquals(2, Rs2GrandExchange.getActiveOfferSlotsByProgress().size());
		assertEquals(GrandExchangeSlots.TWO, Rs2GrandExchange.getActiveOfferSlotsByProgress().get(0));

		GrandExchangeOfferDetails details = Rs2GrandExchange.getOfferDetails(GrandExchangeSlots.TWO);
		assertEquals(561, details.getItemId());
		assertEquals(3, details.getQuantitySold());
		assertEquals(10, details.getTotalQuantity());
		assertTrue(details.isSelling());
		assertEquals(3, Rs2GrandExchange.getItemsSoldFromOffer(GrandExchangeSlots.TWO));
		assertNull(Rs2GrandExchange.getOfferDetails(GrandExchangeSlots.THREE));
		assertEquals(995, Rs2GrandExchange.hasBuyOffer(995).getItemId());
	}

	@Test
	public void offerReadsFallBackToNoneOnTimeout() throws Exception {
		timeOutClientThread();

		assertFalse(Rs2GrandExchange.hasBoughtOffer());
		assertFalse(Rs2GrandExchange.hasFinishedBuyingOffers());
		assertFalse(Rs2GrandExchange.hasSoldOffer(GrandExchangeSlots.ONE));
		assertTrue(Rs2GrandExchange.getCompletedOffers().isEmpty());
		assertTrue(Rs2GrandExchange.getActiveOfferSlotsByProgress().isEmpty());
		assertNull(Rs2GrandExchange.getOfferDetails(GrandExchangeSlots.ONE));
		assertNull(Rs2GrandExchange.getOfferDetailsForCancellation(GrandExchangeSlots.ONE));
		assertNull(Rs2GrandExchange.findSlotForItem(561, true));
		assertNull(Rs2GrandExchange.hasSellOffer(561));
		assertEquals(0, Rs2GrandExchange.getItemsBoughtFromOffer(GrandExchangeSlots.ONE));
		assertFalse(Rs2GrandExchange.isCancelledOfferWithItems(GrandExchangeSlots.ONE));
	}

	@Test
	public void slotIsNotAvailableWhenTheClientThreadCallReturnsEmpty() throws Exception {
		try (MockedStatic<Rs2Player> player = mockStatic(Rs2Player.class)) {
			player.when(Rs2Player::isMember).thenReturn(true);
			timeOutClientThread();

			assertFalse(Rs2GrandExchange.isSlotAvailable(GrandExchangeSlots.ONE));
		}
	}

	@Test
	public void activeAndAvailableSlotsEachTakeOneClientThreadRead() throws Exception {
		try (MockedStatic<Rs2Player> player = mockStatic(Rs2Player.class);
			 MockedStatic<GrandExchangeWidget> widgets = mockStatic(GrandExchangeWidget.class)) {
			player.when(Rs2Player::isMember).thenReturn(true);
			widgets.when(() -> GrandExchangeWidget.getSlot(any())).thenReturn(mock(Widget.class));
			GrandExchangeOffer[] offers = new GrandExchangeOffer[8];
			offers[0] = offer(GrandExchangeOfferState.BUYING, 995, 0, 10);
			when(client.getGrandExchangeOffers()).thenReturn(offers);
			ClientThread counting = mock(ClientThread.class);
			when(counting.runOnClientThreadOptional(any())).thenAnswer(invocation ->
				Optional.ofNullable(((Callable<?>) invocation.getArgument(0)).call()));
			threadField.set(null, counting);

			assertEquals(1, Rs2GrandExchange.getActiveOfferSlots().length);
			verify(counting, times(1)).runOnClientThreadOptional(any());
			assertEquals(7, Rs2GrandExchange.getAvailableSlots().length);
			verify(counting, times(2)).runOnClientThreadOptional(any());
		}
	}

	@Test
	public void cancelSpecificOffersLeavesAnOfferThatNeverCancelsOutOfTheResult() {
		try (MockedStatic<Rs2GrandExchange> ge = mockStatic(Rs2GrandExchange.class, CALLS_REAL_METHODS);
			 MockedStatic<GrandExchangeWidget> widgets = mockStatic(GrandExchangeWidget.class);
			 MockedStatic<Microbot> microbot = mockStatic(Microbot.class, CALLS_REAL_METHODS)) {
			ge.when(Rs2GrandExchange::isOpen).thenReturn(true);
			ge.when(Rs2GrandExchange::isOfferScreenOpen).thenReturn(false);
			ge.when(() -> Rs2GrandExchange.collectOffer(any(GrandExchangeSlots.class), anyBoolean())).thenReturn(true);
			Widget slotWidget = mock(Widget.class);
			widgets.when(() -> GrandExchangeWidget.getSlot(any())).thenReturn(slotWidget);
			microbot.when(() -> Microbot.doInvoke(any(), any())).thenAnswer(invocation -> null);
			GrandExchangeOffer[] offers = new GrandExchangeOffer[8];
			offers[0] = offer(GrandExchangeOfferState.BUYING, 995, 0, 10);
			when(client.getGrandExchangeOffers()).thenReturn(offers);

			assertTrue(Rs2GrandExchange.cancelSpecificOffers(java.util.Collections.singletonList(GrandExchangeSlots.ONE), true).isEmpty());
			ge.verify(() -> Rs2GrandExchange.collectOffer(any(GrandExchangeSlots.class), anyBoolean()), never());
		}
	}

	private int collectCalls;

	private java.util.List<java.util.Map<String, Object>> cancelSlotOneThatEndsAs(
		GrandExchangeOfferState endState, java.util.List<ch.qos.logback.classic.spi.ILoggingEvent> logged) {
		java.util.concurrent.atomic.AtomicBoolean aborted = new java.util.concurrent.atomic.AtomicBoolean();
		collectCalls = 0;
		ch.qos.logback.classic.Logger logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(Rs2GrandExchange.class);
		ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent> appender = new ch.qos.logback.core.read.ListAppender<>();
		appender.start();
		logger.addAppender(appender);
		try (MockedStatic<Rs2GrandExchange> ge = mockStatic(Rs2GrandExchange.class, CALLS_REAL_METHODS);
			 MockedStatic<GrandExchangeWidget> widgets = mockStatic(GrandExchangeWidget.class);
			 MockedStatic<Microbot> microbot = mockStatic(Microbot.class, CALLS_REAL_METHODS)) {
			ge.when(Rs2GrandExchange::isOpen).thenReturn(true);
			ge.when(Rs2GrandExchange::isOfferScreenOpen).thenReturn(false);
			ge.when(() -> Rs2GrandExchange.collectOffer(any(GrandExchangeSlots.class), anyBoolean())).thenAnswer(i -> {
				collectCalls++;
				return true;
			});
			widgets.when(() -> GrandExchangeWidget.getSlot(any())).thenReturn(mock(Widget.class));
			microbot.when(() -> Microbot.doInvoke(any(), any())).thenAnswer(invocation -> {
				aborted.set(true);
				return null;
			});
			GrandExchangeOffer offer = mock(GrandExchangeOffer.class);
			when(offer.getState()).thenAnswer(i -> aborted.get() ? endState : GrandExchangeOfferState.BUYING);
			when(offer.getItemId()).thenReturn(995);
			when(offer.getTotalQuantity()).thenReturn(10);
			when(offer.getPrice()).thenReturn(100L);
			GrandExchangeOffer[] offers = new GrandExchangeOffer[8];
			offers[0] = offer;
			when(client.getGrandExchangeOffers()).thenReturn(offers);

			java.util.List<java.util.Map<String, Object>> result = Rs2GrandExchange.cancelSpecificOffers(
				java.util.Collections.singletonList(GrandExchangeSlots.ONE), true);
			logged.addAll(appender.list);
			return result;
		} finally {
			logger.detachAppender(appender);
		}
	}

	@Test
	public void offerThatFinishedBeforeTheAbortIsCollectedNotReturnedAndNotWarned() {
		java.util.List<ch.qos.logback.classic.spi.ILoggingEvent> logged = new java.util.ArrayList<>();
		assertTrue(cancelSlotOneThatEndsAs(GrandExchangeOfferState.BOUGHT, logged).isEmpty());
		assertEquals(1, collectCalls);
		assertTrue(logged.stream().noneMatch(e -> e.getLevel() == ch.qos.logback.classic.Level.WARN));
		assertTrue(logged.stream().anyMatch(e -> e.getFormattedMessage().contains("finished before it could be cancelled")));
	}

	@Test
	public void offerStillActiveAfterTheAbortIsWarnedAndLeft() {
		java.util.List<ch.qos.logback.classic.spi.ILoggingEvent> logged = new java.util.ArrayList<>();
		assertTrue(cancelSlotOneThatEndsAs(GrandExchangeOfferState.BUYING, logged).isEmpty());
		assertEquals(0, collectCalls);
		assertTrue(logged.stream().anyMatch(e -> e.getLevel() == ch.qos.logback.classic.Level.WARN
			&& e.getFormattedMessage().contains("did not cancel in time")));
	}

	@Test
	public void cancelledSellOfferIsFoundOnlyAsASellOffer() {
		GrandExchangeOffer[] offers = new GrandExchangeOffer[8];
		offers[0] = offer(GrandExchangeOfferState.CANCELLED_SELL, 561, 3, 10);
		when(client.getGrandExchangeOffers()).thenReturn(offers);

		assertEquals(GrandExchangeSlots.ONE, Rs2GrandExchange.findSlotForItem(561, true));
		assertNull(Rs2GrandExchange.findSlotForItem(561, false));
	}

	@Test
	public void cancelledOfferReportsQuantitiesFilledBeforeTheCancelLanded() {
		java.util.concurrent.atomic.AtomicBoolean cancelled = new java.util.concurrent.atomic.AtomicBoolean();
		try (MockedStatic<Rs2GrandExchange> ge = mockStatic(Rs2GrandExchange.class, CALLS_REAL_METHODS);
			 MockedStatic<GrandExchangeWidget> widgets = mockStatic(GrandExchangeWidget.class);
			 MockedStatic<Microbot> microbot = mockStatic(Microbot.class, CALLS_REAL_METHODS)) {
			ge.when(Rs2GrandExchange::isOpen).thenReturn(true);
			ge.when(Rs2GrandExchange::isOfferScreenOpen).thenReturn(false);
			ge.when(() -> Rs2GrandExchange.collectOffer(any(GrandExchangeSlots.class), anyBoolean())).thenReturn(true);
			widgets.when(() -> GrandExchangeWidget.getSlot(any())).thenReturn(mock(Widget.class));
			microbot.when(() -> Microbot.doInvoke(any(), any())).thenAnswer(invocation -> {
				cancelled.set(true);
				return null;
			});
			GrandExchangeOffer offer = mock(GrandExchangeOffer.class);
			when(offer.getState()).thenAnswer(i -> cancelled.get()
				? GrandExchangeOfferState.CANCELLED_BUY : GrandExchangeOfferState.BUYING);
			when(offer.getItemId()).thenReturn(995);
			when(offer.getTotalQuantity()).thenReturn(10);
			when(offer.getPrice()).thenReturn(100L);
			when(offer.getQuantitySold()).thenAnswer(i -> cancelled.get() ? 5 : 3);
			when(offer.getSpent()).thenAnswer(i -> cancelled.get() ? 500L : 300L);
			GrandExchangeOffer[] offers = new GrandExchangeOffer[8];
			offers[0] = offer;
			when(client.getGrandExchangeOffers()).thenReturn(offers);

			java.util.List<java.util.Map<String, Object>> result = Rs2GrandExchange.cancelSpecificOffers(
				java.util.Collections.singletonList(GrandExchangeSlots.ONE), true);

			assertEquals(1, result.size());
			assertEquals(5, result.get(0).get("remainingQuantity"));
			assertEquals(5, result.get(0).get("quantitySold"));
		}
	}

	@Test
	public void availableSlotsComeFromOneSnapshotAndOccupiedSlotsAreDetected() {
		try (MockedStatic<Rs2Player> player = mockStatic(Rs2Player.class)) {
			player.when(Rs2Player::isMember).thenReturn(false);
			GrandExchangeOffer busy = mock(GrandExchangeOffer.class);
			when(busy.getState()).thenReturn(GrandExchangeOfferState.BUYING);
			GrandExchangeOffer[] offers = new GrandExchangeOffer[8];
			offers[0] = busy;
			when(client.getGrandExchangeOffers()).thenReturn(offers);

			assertFalse(Rs2GrandExchange.isSlotAvailable(GrandExchangeSlots.ONE));
			assertEquals(GrandExchangeSlots.TWO, Rs2GrandExchange.getAvailableSlot());
			assertEquals(2, Rs2GrandExchange.getAvailableSlotsCount());
		}
	}
}
