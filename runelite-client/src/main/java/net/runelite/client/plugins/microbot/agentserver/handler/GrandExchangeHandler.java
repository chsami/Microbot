package net.runelite.client.plugins.microbot.agentserver.handler;

import com.google.common.base.Strings;
import com.google.gson.Gson;
import com.sun.net.httpserver.HttpExchange;
import net.runelite.client.plugins.microbot.util.grandexchange.GrandExchangeAction;
import net.runelite.client.plugins.microbot.util.grandexchange.GrandExchangeRequest;
import net.runelite.client.plugins.microbot.util.grandexchange.Rs2GrandExchange;
import net.runelite.client.plugins.microbot.util.grandexchange.VerifiedGrandExchange;
import net.runelite.client.plugins.microbot.util.grandexchange.VerifiedGrandExchange.CollectResult;
import net.runelite.client.plugins.microbot.util.grandexchange.VerifiedGrandExchange.Inventory;
import net.runelite.client.plugins.microbot.util.grandexchange.VerifiedGrandExchange.ItemInfo;
import net.runelite.client.plugins.microbot.util.grandexchange.VerifiedGrandExchange.Offer;
import net.runelite.client.plugins.microbot.util.grandexchange.VerifiedGrandExchange.SubmitStage;
import net.runelite.client.plugins.microbot.util.inventory.Rs2Inventory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Grand Exchange endpoints. Writes are serialized with the bank endpoints through a shared lock, so the
 * preconditions each write checks (inventory, offers) cannot be changed by another server request
 * while it runs. Player and script actions are not covered by the lock.
 */
public class GrandExchangeHandler extends AgentHandler {

	private static final String BASE_PATH = "/ge";
	private static final Set<String> EXPECTED_FIELDS = new HashSet<>(Arrays.asList(
			"slot", "item", "itemId", "state", "price", "done", "total", "spent"));

	private final ReentrantLock lock;

	public GrandExchangeHandler(Gson gson) {
		this(gson, new ReentrantLock());
	}

	public GrandExchangeHandler(Gson gson, ReentrantLock lock) {
		super(gson);
		this.lock = lock;
	}

	@Override
	public String getPath() {
		return BASE_PATH;
	}

	@Override
	protected void handleRequest(HttpExchange exchange) throws IOException {
		String sub = getSubPath(exchange, BASE_PATH);
		try {
			if (sub.isEmpty() || sub.equals("/")) {
				requireGet(exchange);
				sendJson(exchange, 200, offers());
				return;
			}
			if (!lock.tryLock()) {
				sendFailure(exchange, "busy", "Another Grand Exchange or bank request is still running");
				return;
			}
			try {
				handleWrite(exchange, sub);
			} finally {
				lock.unlock();
			}
		} catch (HttpMethodException e) {
			sendJson(exchange, 405, errorResponse(e.getMessage()));
		}
	}

	private void handleWrite(HttpExchange exchange, String sub) throws IOException, HttpMethodException {
		switch (sub) {
			case "/open":
				requirePost(exchange);
				if (requireOpenExchange(exchange)) {
					sendResult(exchange, true);
				}
				break;
			case "/buy":
				requirePost(exchange);
				handleOffer(exchange, true);
				break;
			case "/sell":
				requirePost(exchange);
				handleOffer(exchange, false);
				break;
			case "/collect":
				requirePost(exchange);
				handleCollect(exchange);
				break;
			case "/abort":
				requirePost(exchange);
				handleAbort(exchange);
				break;
			case "/close":
				requirePost(exchange);
				Rs2GrandExchange.closeExchange();
				sendResult(exchange, !Rs2GrandExchange.isOpen());
				break;
			default:
				sendJson(exchange, 404, errorResponse("Unknown endpoint: " + BASE_PATH + sub));
		}
	}

	// ------------------------------------------------------------------ buy / sell

	private void handleOffer(HttpExchange exchange, boolean buying) throws IOException {
		Map<String, Object> body = readJsonBody(exchange);
		int quantity = requirePositiveWholeNumber(body, "quantity");
		int price = requirePositiveWholeNumber(body, "price");
		ItemInfo item = resolveItem(body);

		Inventory inventory = VerifiedGrandExchange.readInventory();
		if (inventory == null) {
			sendFailure(exchange, "inventory_unavailable", "Inventory could not be read; nothing was done");
			return;
		}
		Map<String, Object> shortfall = preflight(buying, item.id, quantity, price, inventory);
		if (shortfall != null) {
			Map<String, Object> result = offers();
			result.put("success", false);
			result.putAll(shortfall);
			sendJson(exchange, 409, result);
			return;
		}
		if (!requireOpenExchange(exchange)) {
			return;
		}
		Offer[] before = VerifiedGrandExchange.readOffers();
		if (before == null) {
			sendFailure(exchange, "offers_unavailable", "Offers could not be read; nothing was done");
			return;
		}
		if (Rs2GrandExchange.getAvailableSlotsCount() == 0) {
			sendFailure(exchange, "no_free_slot", "Every Grand Exchange slot is in use; collect or abort an offer first");
			return;
		}

		SubmitStage stage = VerifiedGrandExchange.submit(GrandExchangeRequest.builder()
				.action(buying ? GrandExchangeAction.BUY : GrandExchangeAction.SELL)
				.itemName(item.name)
				.itemId(item.id)
				.inventoryItemId(buying ? 0 : inventory.offerId(item.id))
				.verifySetup(true)
				.exact(true)
				.quantity(quantity)
				.price(price)
				.build());
		Offer placed = stage == SubmitStage.CONFIRM_CLICKED
				? VerifiedGrandExchange.awaitSubmitted(before, item.id, buying, quantity, price)
				: null;

		Map<String, Object> result = offers();
		result.put("success", placed != null);
		result.put("itemId", item.id);
		if (placed != null) {
			result.put("outcome", "submitted");
			result.put("offer", placed.toMap());
			sendJson(exchange, 200, result);
		} else if (stage == SubmitStage.NOT_CONFIRMED) {
			result.put("outcome", "not_submitted");
			result.put("errorCode", "setup_failed");
			result.put("error", "The offer setup did not match the request (or could not be completed); it was abandoned before confirming");
			sendJson(exchange, 409, result);
		} else {
			result.put("outcome", "unknown");
			result.put("errorCode", "unverified");
			result.put("error", "Confirm was clicked but no matching new offer was observed; query GET /ge before retrying");
			sendJson(exchange, 409, result);
		}
	}

	private static ItemInfo resolveItem(Map<String, Object> body) {
		String name = getStringField(body, "name");
		Integer itemId = body.get("itemId") != null ? requirePositiveWholeNumber(body, "itemId") : null;
		if (itemId == null && Strings.isNullOrEmpty(name)) {
			throw new BadRequestException("Field 'name' or 'itemId' is required");
		}
		String[] error = new String[1];
		ItemInfo item = VerifiedGrandExchange.resolveItem(itemId, Strings.emptyToNull(name), error);
		if (item == null) {
			throw new BadRequestException(error[0] == null ? "Unknown item" : error[0]);
		}
		return item;
	}

	/**
	 * Checks fresh inventory before any offer setup. Bank holdings and GE proceeds never count.
	 *
	 * @return null when the inventory covers the offer, otherwise the error fields of a 409 response
	 */
	static Map<String, Object> preflight(boolean buying, int itemId, int quantity, int price, Inventory inventory) {
		long required = buying ? Math.multiplyExact((long) quantity, (long) price) : quantity;
		int countedId = buying ? VerifiedGrandExchange.COINS : itemId;
		long available = inventory.count(countedId);
		if (available >= required) {
			return null;
		}
		Map<String, Object> error = new LinkedHashMap<>();
		error.put("errorCode", buying ? "insufficient_funds" : "insufficient_items");
		error.put("error", buying
				? "Inventory holds " + available + " coins; the offer needs " + required
				: "Inventory holds " + available + " of item " + itemId + " (noted and unnoted); the offer needs " + required);
		error.put("itemId", countedId);
		error.put("required", required);
		error.put("available", available);
		return error;
	}

	// ------------------------------------------------------------------ abort

	private void handleAbort(HttpExchange exchange) throws IOException {
		Map<String, Object> body = readJsonBody(exchange);
		Offer before = target(exchange, body, true);
		if (before == null) {
			return;
		}
		if (!before.isActive()) {
			Map<String, Object> result = offers();
			result.put("success", true);
			result.put("outcome", "already_terminal");
			result.put("before", before.toMap());
			result.put("after", before.toMap());
			sendJson(exchange, 200, result);
			return;
		}
		if (!requireOpenExchange(exchange)) {
			return;
		}
		Object expected = body.get("expectedOffer");
		boolean clicked = VerifiedGrandExchange.abort(before, guard(expected));
		Offer after = VerifiedGrandExchange.readOffer(before.slot);

		Map<String, Object> result = offers();
		String[] outcome = abortOutcome(before, after, clicked, after == null ? null : expectedMismatch(after, expected));
		result.put("success", outcome[1] == null);
		result.put("outcome", outcome[0]);
		if (outcome[1] != null) {
			result.put("errorCode", outcome[1]);
			result.put("error", outcome[2]);
		}
		result.put("before", before.toMap());
		result.put("after", after == null ? null : after.toMap());
		sendJson(exchange, outcome[1] == null ? 200 : 409, result);
	}

	/**
	 * {outcome, errorCode or null, error or null} from what was observed after the abort attempt.
	 * {@code guardMismatch} is the expectedOffer mismatch of {@code after}, or null when it still matches.
	 */
	static String[] abortOutcome(Offer before, Offer after, boolean clicked, String guardMismatch) {
		if (!before.sameOrder(after)) {
			return new String[]{"unknown", "offer_changed",
					"Slot " + before.slot + " no longer holds the offer; it was collected or replaced outside this request"};
		}
		if (!clicked && guardMismatch != null && after.isActive()) {
			return new String[]{"not_cancelled", "offer_changed",
					"The offer changed before the abort click (" + guardMismatch + "); nothing was clicked"};
		}
		if (after.isCancelled()) {
			return new String[]{"cancelled", null, null};
		}
		if (!after.isActive()) {
			return new String[]{"completed", null, null};
		}
		if (!clicked) {
			return new String[]{"not_cancelled", "ui_unavailable", "The abort option could not be used; nothing was clicked"};
		}
		return new String[]{"unknown", "unverified", "Abort was clicked but the offer is still active; query GET /ge before retrying"};
	}

	// ------------------------------------------------------------------ collect

	private void handleCollect(HttpExchange exchange) throws IOException {
		Map<String, Object> body = readJsonBody(exchange);
		Boolean bank = getBooleanField(body, "toBank");
		boolean toBank = bank == null || bank;
		Boolean noted = getBooleanField(body, "noted");
		boolean targeted = body.get("slot") != null;
		if (noted != null && (toBank || !targeted)) {
			throw new BadRequestException("'noted' applies only to slot collection with \"toBank\": false");
		}
		if (!targeted) {
			if (body.get("expectedOffer") != null) {
				throw new BadRequestException("'expectedOffer' requires 'slot'");
			}
			if (requireFreeInventorySlot(exchange) && requireOpenExchange(exchange)) {
				sendBulkResult(exchange, VerifiedGrandExchange.collectAll(toBank), toBank);
			}
			return;
		}
		Offer before = target(exchange, body, false);
		if (before == null || !requireOpenExchange(exchange)) {
			return;
		}
		CollectResult collected = VerifiedGrandExchange.collect(before, toBank, noted, guard(body.get("expectedOffer")));
		Offer after = VerifiedGrandExchange.readOffer(before.slot);

		boolean success = collected.errorCode == null;
		Map<String, Object> result = offers();
		result.put("success", success);
		result.put("outcome", success ? "collected" : collected.clicked ? "unknown" : "not_collected");
		if (!success) {
			result.put("errorCode", collected.errorCode);
			result.put("error", collected.error);
		}
		result.put("destination", toBank ? "bank" : "inventory");
		result.put("collected", collected.collections.stream()
				.map(VerifiedGrandExchange.Collection::toMap).collect(Collectors.toList()));
		result.put("before", before.toMap());
		result.put("after", after == null ? null : after.toMap());
		sendJson(exchange, success ? 200 : 409, result);
	}

	private void sendBulkResult(HttpExchange exchange, VerifiedGrandExchange.BulkResult r, boolean toBank) throws IOException {
		boolean success = r.errorCode == null;
		Map<String, Object> result = offers();
		result.put("success", success);
		result.put("outcome", r.outcome);
		if (!success) {
			result.put("errorCode", r.errorCode);
			result.put("error", r.error);
		}
		result.put("destination", toBank ? "bank" : "inventory");
		result.put("before", r.before.stream().map(Offer::toMap).collect(Collectors.toList()));
		result.put("cleared", r.cleared);
		result.put("remaining", r.remaining);
		result.put("partial", r.partial);
		result.put("unverified", r.unverified);
		if (!toBank) {
			result.put("received", r.received.entrySet().stream().map(e -> {
				Map<String, Object> item = new LinkedHashMap<>();
				item.put("itemId", e.getKey());
				item.put("quantity", e.getValue());
				return item;
			}).collect(Collectors.toList()));
		}
		sendJson(exchange, success ? 200 : 409, result);
	}

	// ------------------------------------------------------------------ targeting

	/** Reads the targeted offer fresh and applies the optional expectedOffer guard; sends the 409 itself on failure. */
	private Offer target(HttpExchange exchange, Map<String, Object> body, boolean allowName) throws IOException {
		Integer slot = null;
		String name = null;
		if (body.get("slot") != null) {
			slot = requirePositiveWholeNumber(body, "slot");
			if (slot > VerifiedGrandExchange.SLOT_COUNT) {
				throw new BadRequestException("Field 'slot' must be between 1 and " + VerifiedGrandExchange.SLOT_COUNT);
			}
		} else if (allowName) {
			name = getStringField(body, "name");
			if (Strings.isNullOrEmpty(name)) {
				throw new BadRequestException("Field 'slot' or 'name' is required");
			}
		} else {
			throw new BadRequestException("Field 'slot' is required");
		}
		Object expected = body.get("expectedOffer");
		validateExpected(expected);

		Offer[] offers = VerifiedGrandExchange.readOffers();
		if (offers == null) {
			sendFailure(exchange, "offers_unavailable", "Offers could not be read; nothing was done");
			return null;
		}
		String[] error = new String[2];
		Offer offer = findTarget(offers, slot, name, error);
		if (offer == null) {
			sendFailure(exchange, error[0], error[1]);
			return null;
		}
		String mismatch = expectedMismatch(offer, expected);
		if (mismatch != null) {
			Map<String, Object> result = offers();
			result.put("success", false);
			result.put("errorCode", "offer_changed");
			result.put("error", "expectedOffer does not match slot " + offer.slot + ": " + mismatch);
			result.put("before", offer.toMap());
			sendJson(exchange, 409, result);
			return null;
		}
		return offer;
	}

	static Offer findTarget(Offer[] offers, Integer slot, String name, String[] error) {
		if (slot != null) {
			Offer offer = offers[slot - 1];
			if (offer == null) {
				error[0] = "empty_slot";
				error[1] = "Slot " + slot + " is empty";
			}
			return offer;
		}
		List<Offer> matches = new ArrayList<>();
		for (Offer offer : offers) {
			if (offer != null && name.equalsIgnoreCase(offer.item)) {
				matches.add(offer);
			}
		}
		if (matches.size() == 1) {
			return matches.get(0);
		}
		error[0] = matches.isEmpty() ? "offer_not_found" : "ambiguous_offer";
		error[1] = matches.isEmpty() ? "No offer for '" + name + "'"
				: "Several offers for '" + name + "' (slots " + matches.stream().map(o -> String.valueOf(o.slot))
						.collect(Collectors.joining(", ")) + "); target one with 'slot'";
		return null;
	}

	static void validateExpected(Object expected) {
		if (expected == null) {
			return;
		}
		if (!(expected instanceof Map)) {
			throw new BadRequestException("Field 'expectedOffer' must be an object");
		}
		for (Object key : ((Map<?, ?>) expected).keySet()) {
			if (!EXPECTED_FIELDS.contains(String.valueOf(key))) {
				throw new BadRequestException("Unknown expectedOffer field '" + key + "'; allowed: " + EXPECTED_FIELDS);
			}
		}
	}

	/** The expectedOffer guard as a predicate over a live offer; always true without one. */
	static Predicate<Offer> guard(Object expected) {
		return offer -> offer != null && expectedMismatch(offer, expected) == null;
	}

	/** Compares every field the caller supplied with the fresh observation; null when all agree. */
	static String expectedMismatch(Offer offer, Object expected) {
		if (expected == null) {
			return null;
		}
		Map<String, Object> actual = offer.toMap();
		for (Map.Entry<?, ?> entry : ((Map<?, ?>) expected).entrySet()) {
			String key = String.valueOf(entry.getKey());
			Object want = entry.getValue();
			Object have = actual.get(key);
			boolean same;
			if (have instanceof Number) {
				same = want instanceof Number && ((Number) want).doubleValue() == ((Number) have).doubleValue();
			} else {
				same = want != null && have != null && String.valueOf(want).equalsIgnoreCase(String.valueOf(have));
			}
			if (!same) {
				return key + " expected " + want + ", found " + have;
			}
		}
		return null;
	}

	// ------------------------------------------------------------------ shared

	/**
	 * JSON numbers arrive as doubles, so 1.9 would otherwise become a price of 1.
	 */
	static int requirePositiveWholeNumber(Map<String, Object> body, String key) {
		Object value = body.get(key);
		double number;
		try {
			number = value instanceof Number ? ((Number) value).doubleValue() : Double.parseDouble(String.valueOf(value).trim());
		} catch (NumberFormatException e) {
			number = Double.NaN;
		}
		if (number != Math.rint(number) || number < 1 || number > Integer.MAX_VALUE) {
			throw new BadRequestException("Field '" + key + "' must be a whole number of at least 1");
		}
		return (int) number;
	}

	private boolean requireOpenExchange(HttpExchange exchange) throws IOException {
		if (Rs2GrandExchange.isOpen() || Rs2GrandExchange.openExchange()) {
			return true;
		}
		sendFailure(exchange, "not_at_exchange", "Not at the Grand Exchange; POST /walk there first");
		return false;
	}

	private boolean requireFreeInventorySlot(HttpExchange exchange) throws IOException {
		if (!Rs2Inventory.isFull()) {
			return true;
		}
		sendFailure(exchange, "inventory_full",
				"Inventory is full; collecting now would deposit the whole inventory into the bank, so free a slot first");
		return false;
	}

	private void sendFailure(HttpExchange exchange, String errorCode, String error) throws IOException {
		Map<String, Object> result = offers();
		result.put("success", false);
		result.put("errorCode", errorCode);
		result.put("error", error);
		sendJson(exchange, 409, result);
	}

	private void sendResult(HttpExchange exchange, boolean success) throws IOException {
		Map<String, Object> result = offers();
		result.put("success", success);
		sendJson(exchange, success ? 200 : 409, result);
	}

	/** {@code offers} is null when the client has not loaded them (for example while logged out). */
	private Map<String, Object> offers() {
		Map<String, Object> result = new LinkedHashMap<>();
		result.put("open", Rs2GrandExchange.isOpen());
		Offer[] offers = VerifiedGrandExchange.readOffers();
		result.put("offers", offers == null ? null : Arrays.stream(offers)
				.filter(o -> o != null).map(Offer::toMap).collect(Collectors.toList()));
		return result;
	}
}
