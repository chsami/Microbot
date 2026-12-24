package net.runelite.client.plugins.microbot.util.grandexchange;

import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;
import net.runelite.api.GameState;
import net.runelite.api.GrandExchangeOffer;
import net.runelite.api.GrandExchangeOfferState;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.MenuAction;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.util.menu.NewMenuEntry;
import net.runelite.client.plugins.microbot.util.misc.Rs2UiHelper;
import net.runelite.client.plugins.microbot.util.widget.Rs2Widget;

import static net.runelite.client.plugins.microbot.util.Global.sleepUntil;

/**
 * Strict, verified Grand Exchange operations for external callers (the Agent Server).
 * <p>
 * Every operation reads state in client-thread snapshots, acts from a worker thread, and verifies
 * the outcome from fresh observations. Nothing here collects implicitly, falls back to bulk
 * collection, deposits inventory, or retries a click that may already have taken effect.
 * Existing {@link Rs2GrandExchange} helpers keep their behavior for scripts.
 */
public final class VerifiedGrandExchange {
    public static final int COINS = 995;
    public static final int SLOT_COUNT = 8;
    private static final int WAIT_MS = 5000;

    private VerifiedGrandExchange() { }

    // ------------------------------------------------------------------ snapshots

    /** One immutable observation of an occupied offer slot. {@code slot} is 1-based. */
    public static final class Offer {
        public final int slot;
        public final int itemId;
        public final String item;
        public final GrandExchangeOfferState state;
        public final long price;
        public final int done;
        public final int total;
        public final long spent;

        public Offer(int slot, int itemId, String item, GrandExchangeOfferState state, long price, int done, int total, long spent) {
            this.slot = slot;
            this.itemId = itemId;
            this.item = item;
            this.state = state;
            this.price = price;
            this.done = done;
            this.total = total;
            this.spent = spent;
        }

        public boolean isBuy() {
            return state == GrandExchangeOfferState.BUYING || state == GrandExchangeOfferState.BOUGHT
                    || state == GrandExchangeOfferState.CANCELLED_BUY;
        }

        public boolean isActive() {
            return state == GrandExchangeOfferState.BUYING || state == GrandExchangeOfferState.SELLING;
        }

        public boolean isCancelled() {
            return state == GrandExchangeOfferState.CANCELLED_BUY || state == GrandExchangeOfferState.CANCELLED_SELL;
        }

        /** Same order identity: slots are reused, so item, side, price and size must all agree. */
        public boolean sameOrder(Offer other) {
            return other != null && other.slot == slot && other.itemId == itemId && other.isBuy() == isBuy()
                    && other.price == price && other.total == total;
        }

        /** The same field names and order as the existing {@code GET /ge} offer objects. */
        public Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("slot", slot);
            map.put("item", item);
            map.put("itemId", itemId);
            map.put("state", state.name());
            map.put("price", price);
            map.put("done", done);
            map.put("total", total);
            map.put("spent", spent);
            return map;
        }
    }

    /** All eight slots, indexed 0-7 (null = empty); null when the offers are not loaded or the read timed out. */
    public static Offer[] readOffers() {
        return Microbot.getClientThread().runOnClientThreadOptional(() -> {
            if (Microbot.getClient().getGameState() != GameState.LOGGED_IN) {
                return null;
            }
            GrandExchangeOffer[] offers = Microbot.getClient().getGrandExchangeOffers();
            if (offers == null) {
                return null;
            }
            Offer[] result = new Offer[SLOT_COUNT];
            for (int i = 0; i < offers.length && i < SLOT_COUNT; i++) {
                GrandExchangeOffer o = offers[i];
                if (o == null || o.getState() == GrandExchangeOfferState.EMPTY || o.getItemId() <= 0) {
                    continue;
                }
                String name = Microbot.getItemManager().getItemComposition(o.getItemId()).getName();
                result[i] = new Offer(i + 1, o.getItemId(), name, o.getState(), o.getPrice(),
                        o.getQuantitySold(), o.getTotalQuantity(), o.getSpent());
            }
            return result;
        }).orElse(null);
    }

    public static Offer readOffer(int slot) {
        Offer[] offers = readOffers();
        return offers == null ? null : offers[slot - 1];
    }

    /** Canonical (unnoted) item identity resolved from an ID and/or a name. */
    public static final class ItemInfo {
        public final int id;
        public final String name;

        public ItemInfo(int id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    /**
     * Resolves a tradeable item to its canonical unnoted form. A noted ID resolves to its unnoted item.
     * Runs the lookup on the client thread; errors are reported through {@code error[0]}, because
     * exceptions thrown inside a client-thread call are swallowed.
     *
     * @return the item, or null with {@code error[0]} describing why it was rejected
     */
    public static ItemInfo resolveItem(Integer itemId, String name, String[] error) {
        return Microbot.getClientThread().runOnClientThreadOptional(() -> {
            int id;
            if (itemId != null) {
                id = itemId;
            } else {
                List<Integer> ids = new ArrayList<>();
                Microbot.getItemManager().search(name).forEach(p -> {
                    if (name.equalsIgnoreCase(p.getName()) && !ids.contains(p.getId())) ids.add(p.getId());
                });
                if (ids.size() != 1) {
                    error[0] = ids.isEmpty() ? "No tradeable item is named '" + name + "'"
                            : "Item name '" + name + "' matches several items " + ids + "; pass itemId";
                    return null;
                }
                id = ids.get(0);
            }
            ItemComposition item = Microbot.getItemManager().getItemComposition(id);
            if (item.getNote() != -1) {
                item = Microbot.getItemManager().getItemComposition(item.getLinkedNoteId());
            }
            if (item.getPlaceholderTemplateId() != -1 || item.getName() == null || "null".equalsIgnoreCase(item.getName())) {
                error[0] = "Unknown item " + id;
                return null;
            }
            if (!item.isTradeable()) {
                error[0] = "Item " + item.getId() + " (" + item.getName() + ") is not tradeable on the Grand Exchange";
                return null;
            }
            if (name != null && !name.equalsIgnoreCase(item.getName())) {
                error[0] = "itemId " + item.getId() + " is '" + item.getName() + "', not '" + name + "'";
                return null;
            }
            return new ItemInfo(item.getId(), item.getName());
        }).orElseGet(() -> {
            if (error[0] == null) error[0] = "Item lookup unavailable";
            return null;
        });
    }

    /** Fresh inventory counts: canonical ID to total quantity, and canonical ID to actual ID to quantity. */
    public static final class Inventory {
        public final Map<Integer, Long> canonical;
        public final Map<Integer, Map<Integer, Long>> actual;
        public final int freeSlots;

        public Inventory(Map<Integer, Long> canonical, Map<Integer, Map<Integer, Long>> actual, int freeSlots) {
            this.canonical = canonical;
            this.actual = actual;
            this.freeSlots = freeSlots;
        }

        public long count(int canonicalId) {
            return canonical.getOrDefault(canonicalId, 0L);
        }

        /** The actual (possibly noted) inventory ID holding most of the item, or 0 when absent. */
        public int offerId(int canonicalId) {
            return actual.getOrDefault(canonicalId, Collections.emptyMap()).entrySet().stream()
                    .max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(0);
        }
    }

    /** Reads the inventory container directly on the client thread; null when unavailable. */
    public static Inventory readInventory() {
        return Microbot.getClientThread().runOnClientThreadOptional(() -> {
            ItemContainer container = Microbot.getClient().getItemContainer(InventoryID.INV);
            if (container == null) {
                return null;
            }
            Map<Integer, Long> canonical = new HashMap<>();
            Map<Integer, Map<Integer, Long>> actual = new HashMap<>();
            int used = 0;
            for (Item item : container.getItems()) {
                if (item == null || item.getId() <= 0 || item.getQuantity() <= 0) continue;
                used++;
                ItemComposition comp = Microbot.getItemManager().getItemComposition(item.getId());
                int canonicalId = comp.getNote() != -1 ? comp.getLinkedNoteId() : item.getId();
                canonical.merge(canonicalId, (long) item.getQuantity(), Long::sum);
                actual.computeIfAbsent(canonicalId, k -> new HashMap<>()).merge(item.getId(), (long) item.getQuantity(), Long::sum);
            }
            return new Inventory(canonical, actual, Math.max(0, 28 - used));
        }).orElse(null);
    }

    // ------------------------------------------------------------------ submit

    /** How far a verified submission got. */
    public enum SubmitStage {
        /** Confirm was never clicked: this request cannot have placed an offer. */
        NOT_CONFIRMED,
        /** Confirm was clicked; the offer still has to be observed. */
        CONFIRM_CLICKED
    }

    public static SubmitStage submit(GrandExchangeRequest request) {
        AtomicBoolean confirmClicked = new AtomicBoolean();
        Rs2GrandExchange.processOffer(request, confirmClicked);
        return confirmClicked.get() ? SubmitStage.CONFIRM_CLICKED : SubmitStage.NOT_CONFIRMED;
    }

    /**
     * Waits for a new offer matching the request exactly, in a slot that was empty before or that held a
     * finished offer for a different order (bulk collection can still be clearing it when the new offer lands).
     */
    public static Offer awaitSubmitted(Offer[] before, int itemId, boolean buy, int quantity, int price) {
        Offer[] found = new Offer[1];
        sleepUntil(() -> {
            Offer[] now = readOffers();
            found[0] = now == null ? null : findSubmitted(before, now, itemId, buy, quantity, price);
            return found[0] != null;
        }, WAIT_MS);
        return found[0];
    }

    public static Offer findSubmitted(Offer[] before, Offer[] after, int itemId, boolean buy, int quantity, int price) {
        for (int i = 0; i < SLOT_COUNT; i++) {
            Offer o = after[i];
            boolean freed = before[i] == null || (!before[i].isActive() && !before[i].sameOrder(o));
            if (freed && o != null && o.itemId == itemId && o.isBuy() == buy
                    && o.total == quantity && o.price == price) {
                return o;
            }
        }
        return null;
    }

    /** Runs before confirmation: the setup screen must show exactly the requested item, side, quantity and price. */
    static boolean setupMatches(GrandExchangeRequest request) {
        return Microbot.getClientThread().runOnClientThreadOptional(() ->
                Rs2GrandExchange.isOfferSetupOpen()
                && Microbot.getClient().getVarpValue(VarPlayerID.TRADINGPOST_SEARCH) == request.getItemId()
                && Microbot.getClient().getVarbitValue(VarbitID.GE_NEWOFFER_TYPE)
                    == (request.getAction() == GrandExchangeAction.BUY ? 0 : 1)
                && Rs2GrandExchange.getOfferQuantity() == request.getQuantity()
                && Rs2GrandExchange.getOfferPrice() == request.getPrice()).orElse(false);
    }

    // ------------------------------------------------------------------ abort

    /**
     * Clicks "Abort offer" once if the slot still holds the same active order, then waits up to five
     * seconds for it to leave the active state. Never collects. {@code guard} (the caller's expectedOffer)
     * is rechecked against the live offer immediately before the click.
     *
     * @return whether the abort click was sent
     */
    public static boolean abort(Offer before, Predicate<Offer> guard) {
        if (!toOverview()) return false;
        Click click = Microbot.getClientThread().runOnClientThreadOptional(() -> {
            Offer now = readOfferOnClientThread(before.slot);
            if (!before.sameOrder(now) || !guard.test(now) || !now.isActive() || Rs2GrandExchange.isOfferScreenOpen()) return null;
            Widget widget = GrandExchangeWidget.getSlot(GrandExchangeSlots.values()[before.slot - 1]);
            return widget == null || widget.isHidden() ? null : new Click(widget, "Abort offer", 2, 2, -1);
        }).orElse(null);
        if (click == null) return false;
        click.send();
        sleepUntil(() -> {
            Offer now = readOffer(before.slot);
            return !before.sameOrder(now) || !now.isActive();
        }, WAIT_MS);
        return true;
    }

    // ------------------------------------------------------------------ collect

    /** One planned click on a collection box of the viewed offer. */
    public static final class Collection {
        public final int index;
        public final int itemId;
        public final int quantity;
        /** Inventory ID expected to receive the items; -1 when going to the bank. */
        public final int outputId;
        public final String action;
        final int actionIndex;
        public boolean verified;

        Collection(int index, int itemId, int quantity, int outputId, String action, int actionIndex) {
            this.index = index;
            this.itemId = itemId;
            this.quantity = quantity;
            this.outputId = outputId;
            this.action = action;
            this.actionIndex = actionIndex;
        }

        public Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("itemId", itemId);
            map.put("quantity", quantity);
            map.put("action", action);
            if (outputId > 0) map.put("receivedId", outputId);
            map.put("verified", verified);
            return map;
        }
    }

    /** Result of a targeted collection. {@code errorCode} is set when it stopped before finishing. */
    public static final class CollectResult {
        public final List<Collection> collections = new ArrayList<>();
        public String errorCode;
        public String error;
        /** True once any collection click was sent. */
        public boolean clicked;

        CollectResult fail(String code, String message) {
            errorCode = code;
            error = message;
            return this;
        }
    }

    /**
     * Collects every currently collectable box of one offer, without cancelling it and without any
     * fallback to "Collect all". Form and inventory space are checked for every box before the first click.
     * {@code guard} (the caller's expectedOffer) is rechecked against the live offer when the details screen
     * is opened, when the boxes are planned, and immediately before every box is clicked.
     * A bank collection counts only on evidence: the finished offer left its slot, or the box emptied while
     * the player is logged in and this offer's details screen is still shown.
     */
    public static CollectResult collect(Offer before, boolean toBank, Boolean noted, Predicate<Offer> guard) {
        Predicate<Offer> holds = now -> before.sameOrder(now) && guard.test(now);
        CollectResult result = new CollectResult();
        if (!toOverview()) return result.fail("ui_unavailable", "Could not return to the Grand Exchange overview");
        Click view = Microbot.getClientThread().runOnClientThreadOptional(() -> {
            if (!holds.test(readOfferOnClientThread(before.slot)) || Rs2GrandExchange.isOfferScreenOpen()) return null;
            Widget widget = GrandExchangeWidget.getSlot(GrandExchangeSlots.values()[before.slot - 1]);
            return widget == null || widget.isHidden() ? null : new Click(widget, "View offer", 1, 2, -1);
        }).orElse(null);
        if (view == null) return result.fail("offer_changed", CHANGED.apply(before.slot));
        view.send();
        try {
            if (!sleepUntil(() -> Rs2Widget.isWidgetVisible(InterfaceID.GE_OFFERS, 15), 3000)) {
                return result.fail("ui_unavailable", "The offer details screen did not open");
            }
            String[] error = new String[2];
            List<Collection> plan = Microbot.getClientThread().runOnClientThreadOptional(() -> {
                if (!holds.test(readOfferOnClientThread(before.slot))) {
                    error[0] = "offer_changed";
                    error[1] = CHANGED.apply(before.slot);
                    return null;
                }
                return planOnClientThread(before, toBank, noted, error);
            }).orElse(null);
            if (plan == null) {
                return result.fail(error[0] == null ? "ui_unavailable" : error[0],
                        error[1] == null ? "Could not read the collection boxes" : error[1]);
            }
            for (Collection collection : plan) {
                Click click = Microbot.getClientThread().runOnClientThreadOptional(() -> {
                    if (!holds.test(readOfferOnClientThread(before.slot))) return null;
                    Widget child = collectionWidget(collection.index);
                    if (child == null || child.getItemId() != collection.itemId || child.getItemQuantity() != collection.quantity
                            || actionIndex(child.getActions(), collection.action) != collection.actionIndex) return null;
                    return new Click(child, collection.action, collection.actionIndex + 1, child.getIndex(), child.getItemId());
                }).orElse(null);
                if (click == null) {
                    return result.fail("offer_changed", "The offer or its collection box changed before it was clicked");
                }
                long held = toBank ? 0 : exactInventoryQuantity(collection.outputId);
                if (held < 0) return result.fail("ui_unavailable", "Inventory unavailable");
                result.collections.add(collection);
                result.clicked = true;
                click.send();
                // Inventory: the received items are the proof. Bank: see bankCollectionObserved.
                collection.verified = sleepUntil(() -> Microbot.getClientThread().runOnClientThreadOptional(() -> {
                    if (!toBank) return exactInventoryQuantity(collection.outputId) >= held + collection.quantity;
                    return bankCollectionObserved(before, collection, readBankView(before.slot, collection.index));
                }).orElse(false), WAIT_MS);
                if (!collection.verified) {
                    return result.fail("unverified", "Collection of " + collection.quantity + " x " + collection.itemId + " was not observed");
                }
            }
            return result;
        } finally {
            toOverview();
        }
    }

    private static final java.util.function.IntFunction<String> CHANGED =
            slot -> "Slot " + slot + " no longer holds the same offer, or it no longer matches expectedOffer";

    /** What the client shows after a bank collection click. Read on the client thread. */
    static final class BankView {
        /** Logged in and the offer array was readable, so a null {@code offer} really is an empty slot. */
        final boolean offersReadable;
        final Offer offer;
        /** The details screen and its collection container are visible. */
        final boolean detailsShown;
        /** The box at the collected index is absent, hidden, or no longer actionable. */
        final boolean boxGone;
        final int boxItemId;
        final int boxQuantity;

        BankView(boolean offersReadable, Offer offer, boolean detailsShown, boolean boxGone, int boxItemId, int boxQuantity) {
            this.offersReadable = offersReadable;
            this.offer = offer;
            this.detailsShown = detailsShown;
            this.boxGone = boxGone;
            this.boxItemId = boxItemId;
            this.boxQuantity = boxQuantity;
        }
    }

    /**
     * Whether a bank collection is proven by what the client shows. A missing or hidden box alone is not
     * evidence (the screen may have closed or the player disconnected); it counts only while logged in,
     * with the same offer still in the slot and its details screen still shown. A finished offer leaving
     * its slot proves all its proceeds were collected, but only when the offer array was actually read:
     * an unreadable array is never taken for an empty slot.
     */
    static boolean bankCollectionObserved(Offer before, Collection collection, BankView view) {
        if (view == null || !view.offersReadable) return false;
        if (!before.isActive() && view.offer == null) return true;
        if (!before.sameOrder(view.offer) || !view.detailsShown) return false;
        return view.boxGone || view.boxItemId != collection.itemId || view.boxQuantity < collection.quantity;
    }

    /** Must be called on the client thread. */
    private static BankView readBankView(int slot, int index) {
        boolean loggedIn = Microbot.getClient().getGameState() == GameState.LOGGED_IN;
        GrandExchangeOffer[] offers = loggedIn ? Microbot.getClient().getGrandExchangeOffers() : null;
        boolean readable = offers != null && slot - 1 < offers.length;
        Offer offer = readable ? readOfferOnClientThread(slot) : null;
        boolean shown = readable && Rs2GrandExchange.isOpen()
                && Rs2Widget.isWidgetVisible(InterfaceID.GE_OFFERS, 15) && Rs2Widget.isWidgetVisible(InterfaceID.GE_OFFERS, 24);
        Widget child = shown ? collectionWidget(index) : null;
        boolean gone = child == null || child.isHidden() || child.getType() == 0 || nonNull(child.getActions()).isEmpty();
        return new BankView(readable, offer, shown, gone, child == null ? -1 : child.getItemId(), child == null ? 0 : child.getItemQuantity());
    }

    /** Result of a verified bulk collection. */
    public static final class BulkResult {
        /** Offers observed before the click (all occupied slots). */
        public List<Offer> before = new ArrayList<>();
        /** Slots of finished offers that were cleared by the collection. */
        public final List<Integer> cleared = new ArrayList<>();
        /** Slots of finished offers still present after the wait. */
        public final List<Integer> remaining = new ArrayList<>();
        /** Slots of active offers with fills; their collection is not visible in offer state. */
        public final List<Integer> partial = new ArrayList<>();
        /** Slots whose proceeds may or may not have been collected (the partly filled active offers). */
        public final List<Integer> unverified = new ArrayList<>();
        /** Inventory change by actual item ID (inventory destination only). */
        public final Map<Integer, Long> received = new LinkedHashMap<>();
        public boolean clicked;
        public String outcome;
        public String errorCode;
        public String error;
    }

    /**
     * "Collect all" with verification. Finished offers must leave their slots. Proceeds of active, partly
     * filled offers cannot be attributed (an inventory change may come from any slot), so whenever such
     * offers were present the result is unknown and lists them; use slot collection for those. The
     * inventory change is reported, never used as proof.
     */
    public static BulkResult collectAll(boolean toBank) {
        BulkResult result = new BulkResult();
        Offer[] before = readOffers();
        Inventory inventoryBefore = toBank ? null : readInventory();
        if (before == null || (!toBank && inventoryBefore == null)) {
            return evaluateBulk(result, null, null, toBank, false, "Offers or inventory could not be read; nothing was done");
        }
        if (!hasCollectable(before)) {
            return evaluateBulk(result, before, before, toBank, false, null);
        }
        if (!toOverview()) {
            return evaluateBulk(result, before, null, toBank, false, "Could not return to the Grand Exchange overview");
        }
        boolean clicked = Rs2GrandExchange.collectAll(toBank);
        if (clicked) {
            sleepUntil(() -> {
                Offer[] now = readOffers();
                return now != null && finishedStillPresent(before, now).isEmpty();
            }, WAIT_MS);
        }
        Offer[] after = readOffers();
        if (!toBank && clicked) {
            // Give the inventory a moment to reflect items from partly filled offers too.
            sleepUntil(() -> !inventoryDelta(inventoryBefore, readInventory()).isEmpty(), 1200);
            result.received.putAll(inventoryDelta(inventoryBefore, readInventory()));
        }
        return evaluateBulk(result, before, after, toBank, clicked, clicked ? null : "The collect button could not be used");
    }

    static boolean hasCollectable(Offer[] offers) {
        for (Offer o : offers) {
            if (o != null && (!o.isActive() || o.done > 0)) return true;
        }
        return false;
    }

    static List<Offer> finishedStillPresent(Offer[] before, Offer[] now) {
        List<Offer> present = new ArrayList<>();
        for (Offer o : before) {
            if (o != null && !o.isActive() && o.sameOrder(now[o.slot - 1])) present.add(o);
        }
        return present;
    }

    /** Pure decision from observations; {@code received} must already be filled for the inventory. */
    static BulkResult evaluateBulk(BulkResult r, Offer[] before, Offer[] after, boolean toBank, boolean clicked, String failure) {
        if (before == null) {
            r.outcome = "not_collected";
            r.errorCode = "ui_unavailable";
            r.error = failure;
            return r;
        }
        r.clicked = clicked;
        for (Offer o : before) {
            if (o == null) continue;
            r.before.add(o);
            if (o.isActive()) {
                if (o.done > 0) r.partial.add(o.slot);
            }
        }
        if (!hasCollectable(before)) {
            r.outcome = "nothing_to_collect";
            return r;
        }
        if (!clicked) {
            r.outcome = "not_collected";
            r.errorCode = "ui_unavailable";
            r.error = failure;
            return r;
        }
        if (after == null) {
            r.outcome = "unknown";
            r.errorCode = "offers_unavailable";
            r.error = "The collect button was clicked but the offers could not be read afterwards";
            return r;
        }
        for (Offer o : before) {
            if (o == null || o.isActive()) continue;
            (o.sameOrder(after[o.slot - 1]) ? r.remaining : r.cleared).add(o.slot);
        }
        r.unverified.addAll(r.partial);
        if (!r.remaining.isEmpty()) {
            r.outcome = "unknown";
            r.errorCode = "unverified";
            r.error = "Finished offers in slots " + r.remaining + " were not cleared"
                    + (r.partial.isEmpty() ? "" : "; proceeds of active offers in slots " + r.partial + " are unverified")
                    + "; query GET /ge before retrying";
        } else if (!r.partial.isEmpty()) {
            r.outcome = "unknown";
            r.errorCode = "unverified";
            r.error = (r.cleared.isEmpty() ? "" : "Finished offers in slots " + r.cleared + " were collected; ")
                    + "proceeds of partly filled active offers in slots " + r.partial
                    + " cannot be verified by bulk collection. Check them with slot collection";
        } else {
            r.outcome = "collected";
        }
        return r;
    }

    static Map<Integer, Long> inventoryDelta(Inventory before, Inventory after) {
        Map<Integer, Long> delta = new LinkedHashMap<>();
        if (before == null || after == null) return delta;
        Map<Integer, Long> was = new HashMap<>();
        before.actual.values().forEach(m -> m.forEach((id, q) -> was.merge(id, q, Long::sum)));
        Map<Integer, Long> now = new HashMap<>();
        after.actual.values().forEach(m -> m.forEach((id, q) -> now.merge(id, q, Long::sum)));
        now.forEach((id, q) -> {
            long d = q - was.getOrDefault(id, 0L);
            if (d != 0) delta.put(id, d);
        });
        was.forEach((id, q) -> {
            if (!now.containsKey(id)) delta.put(id, -q);
        });
        return delta;
    }

    /** Plans every collection for the viewed offer; rejects unsupported forms and missing space before any click. */
    private static List<Collection> planOnClientThread(Offer offer, boolean toBank, Boolean noted, String[] error) {
        if (!Rs2Widget.isWidgetVisible(InterfaceID.GE_OFFERS, 15)) return null;
        ItemComposition offered = Microbot.getItemManager().getItemComposition(offer.itemId);
        Set<Integer> belongs = new HashSet<>();
        belongs.add(offer.itemId);
        belongs.add(COINS);
        if (offered.getLinkedNoteId() > 0) belongs.add(offered.getLinkedNoteId());

        Inventory inventory = readInventory();
        if (inventory == null) return null;
        int freeSlots = inventory.freeSlots;
        Set<Integer> newStacks = new HashSet<>();
        List<Collection> plan = new ArrayList<>();
        for (Widget child : GrandExchangeWidget.getCollectButtons()) {
            if (child.getItemId() <= 0 || child.getItemQuantity() <= 0) continue;
            if (!belongs.contains(child.getItemId())) {
                error[0] = "offer_changed";
                error[1] = "The details screen shows item " + child.getItemId() + ", which does not belong to slot " + offer.slot;
                return null;
            }
            ItemComposition item = Microbot.getItemManager().getItemComposition(child.getItemId());
            if (item.getNote() != -1) item = Microbot.getItemManager().getItemComposition(item.getLinkedNoteId());
            boolean noteable = !item.isStackable() && item.getLinkedNoteId() > 0;
            String action = collectionAction(child.getActions(), toBank, noted, noteable, child.getItemQuantity());
            int index = actionIndex(child.getActions(), action);
            if (index < 0 && action.startsWith("Collect-")) {
                // A single item's box says "Collect-item"/"Collect-note" rather than the plural.
                action = action.substring(0, action.length() - 1);
                index = actionIndex(child.getActions(), action);
            }
            if (index < 0) {
                error[0] = "form_unavailable";
                error[1] = "The client offers no '" + action + "' for " + child.getItemQuantity() + " x " + item.getName()
                        + "; available: " + String.join(", ", nonNull(child.getActions()));
                return null;
            }
            int outputId = -1;
            if (!toBank) {
                outputId = action.startsWith("Collect-note") ? item.getLinkedNoteId()
                        : action.startsWith("Collect-item") ? item.getId() : child.getItemId();
                ItemComposition output = Microbot.getItemManager().getItemComposition(outputId);
                int outputCanonical = output.getNote() != -1 ? output.getLinkedNoteId() : outputId;
                long held = inventory.actual.getOrDefault(outputCanonical, Collections.emptyMap()).getOrDefault(outputId, 0L);
                if (output.isStackable()) {
                    if (held + child.getItemQuantity() > Integer.MAX_VALUE) {
                        error[0] = "insufficient_inventory_space";
                        error[1] = "The stack of " + output.getName() + " would exceed the maximum stack size";
                        return null;
                    }
                    if (held == 0 && newStacks.add(outputId)) freeSlots--;
                } else {
                    freeSlots -= child.getItemQuantity();
                }
                if (freeSlots < 0) {
                    error[0] = "insufficient_inventory_space";
                    error[1] = "Not enough free inventory slots to collect slot " + offer.slot + " to the inventory";
                    return null;
                }
            }
            plan.add(new Collection(child.getIndex(), child.getItemId(), child.getItemQuantity(), outputId, action, index));
        }
        if (plan.isEmpty()) {
            error[0] = "nothing_to_collect";
            error[1] = "Slot " + offer.slot + " has nothing to collect";
            return null;
        }
        return plan;
    }

    /**
     * The menu option for one collection box. Unnoteable and stackable items (coins, arrows) always use
     * "Collect"; {@code noted} only chooses between "Collect-notes" and "Collect-items" for noteable items.
     * Omitted {@code noted} keeps the client's usual choice (items for a single item, notes otherwise).
     */
    public static String collectionAction(String[] actions, boolean toBank, Boolean noted, boolean noteable, int quantity) {
        if (toBank) return "Bank";
        if (!noteable) return "Collect";
        if (noted != null) return noted ? "Collect-notes" : "Collect-items";
        String preferred = quantity == 1 ? "Collect-items" : "Collect-notes";
        if (actionIndex(actions, preferred) >= 0) return preferred;
        String singular = preferred.substring(0, preferred.length() - 1);
        return actionIndex(actions, singular) >= 0 ? singular : "Collect";
    }

    public static int actionIndex(String[] actions, String desired) {
        if (actions == null) return -1;
        for (int i = 0; i < actions.length; i++) {
            if (desired.equals(actions[i])) return i;
        }
        return -1;
    }

    private static List<String> nonNull(String[] actions) {
        List<String> list = new ArrayList<>();
        if (actions != null) {
            for (String a : actions) if (a != null && !a.isEmpty()) list.add(a);
        }
        return list;
    }

    // ------------------------------------------------------------------ helpers

    /** Leaves any open offer screen without acting on it. */
    private static boolean toOverview() {
        if (!Rs2GrandExchange.isOpen()) return false;
        if (Rs2GrandExchange.isOfferScreenOpen()) {
            Rs2GrandExchange.backToOverview();
        }
        return !Rs2GrandExchange.isOfferScreenOpen();
    }

    /** Must be called on the client thread. */
    private static Offer readOfferOnClientThread(int slot) {
        if (Microbot.getClient().getGameState() != GameState.LOGGED_IN) return null;
        GrandExchangeOffer[] offers = Microbot.getClient().getGrandExchangeOffers();
        if (offers == null || slot - 1 >= offers.length) return null;
        GrandExchangeOffer o = offers[slot - 1];
        if (o == null || o.getState() == GrandExchangeOfferState.EMPTY || o.getItemId() <= 0) return null;
        String name = Microbot.getItemManager().getItemComposition(o.getItemId()).getName();
        return new Offer(slot, o.getItemId(), name, o.getState(), o.getPrice(), o.getQuantitySold(), o.getTotalQuantity(), o.getSpent());
    }

    private static Widget collectionWidget(int index) {
        if (!Rs2Widget.isWidgetVisible(InterfaceID.GE_OFFERS, 24)) return null;
        Widget parent = Rs2Widget.getWidget(InterfaceID.GE_OFFERS, 24);
        return parent == null ? null : parent.getChild(index);
    }

    private static long exactInventoryQuantity(int id) {
        return Microbot.getClientThread().runOnClientThreadOptional(() -> {
            ItemContainer container = Microbot.getClient().getItemContainer(InventoryID.INV);
            if (container == null) return null;
            long total = 0;
            for (Item item : container.getItems()) {
                if (item != null && item.getId() == id) total += item.getQuantity();
            }
            return total;
        }).orElse(-1L);
    }

    private static final class Click {
        final NewMenuEntry entry;
        final Rectangle bounds;

        Click(Widget widget, String action, int identifier, int param0, int itemId) {
            entry = new NewMenuEntry().option(action).target("").identifier(identifier)
                    .type(MenuAction.CC_OP).param0(param0).param1(widget.getId()).itemId(itemId).forceLeftClick(false);
            Rectangle b = widget.getBounds();
            bounds = b != null && Rs2UiHelper.isRectangleWithinCanvas(b) ? b : Rs2UiHelper.getDefaultRectangle();
        }

        void send() {
            Microbot.doInvoke(entry, bounds);
        }
    }
}
