package net.runelite.client.plugins.microbot.util.item;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.globval.enums.InterfaceTab;
import net.runelite.client.plugins.microbot.util.inventory.Rs2Inventory;
import net.runelite.client.plugins.microbot.util.inventory.Rs2ItemModel;
import net.runelite.client.plugins.microbot.util.magic.Rs2Magic;
import net.runelite.client.plugins.microbot.util.magic.Rs2Spells;
import net.runelite.client.plugins.microbot.util.npc.Rs2NpcModel;
import net.runelite.client.plugins.microbot.util.tabs.Rs2Tab;

import java.util.Arrays;
import java.util.Objects;

import static net.runelite.client.plugins.microbot.util.Global.sleepUntil;

@Getter
@RequiredArgsConstructor
public enum Rs2EnsouledHead {
    // Level 16 - Basic Reanimation
    GOBLIN("Ensouled goblin head", 13448, 13447, 16, Rs2Spells.BASIC_REANIMATION),
    MONKEY("Ensouled monkey head", 13451, 13450, 16, Rs2Spells.BASIC_REANIMATION),
    IMP("Ensouled imp head", 13454, 13453, 16, Rs2Spells.BASIC_REANIMATION),
    MINOTAUR("Ensouled minotaur head", 13457, 13456, 16, Rs2Spells.BASIC_REANIMATION),
    SCORPION("Ensouled scorpion head", 13460, 13459, 16, Rs2Spells.BASIC_REANIMATION),
    BEAR("Ensouled bear head", 13463, 13462, 16, Rs2Spells.BASIC_REANIMATION),
    UNICORN("Ensouled unicorn head", 13466, 13465, 16, Rs2Spells.BASIC_REANIMATION),

    // Level 41 - Adept Reanimation
    DOG("Ensouled dog head", 13469, 13468, 41, Rs2Spells.ADEPT_REANIMATION),
    CHAOS_DRUID("Ensouled chaos druid head", 13472, 13471, 41, Rs2Spells.ADEPT_REANIMATION),
    GIANT("Ensouled giant head", 13475, 13474, 41, Rs2Spells.ADEPT_REANIMATION),
    OGRE("Ensouled ogre head", 13478, 13477, 41, Rs2Spells.ADEPT_REANIMATION),
    ELF("Ensouled elf head", 13481, 13480, 41, Rs2Spells.ADEPT_REANIMATION),
    TROLL("Ensouled troll head", 13484, 13483, 41, Rs2Spells.ADEPT_REANIMATION),
    HORROR("Ensouled horror head", 13487, 13486, 41, Rs2Spells.ADEPT_REANIMATION),

    // Level 72 - Expert Reanimation
    KALPHITE("Ensouled kalphite head", 13490, 13489, 72, Rs2Spells.EXPERT_REANIMATION),
    DAGANNOTH("Ensouled dagannoth head", 13493, 13492, 72, Rs2Spells.EXPERT_REANIMATION),
    BLOODVELD("Ensouled bloodveld head", 13496, 13495, 72, Rs2Spells.EXPERT_REANIMATION),
    TZHAAR("Ensouled tzhaar head", 13499, 13498, 72, Rs2Spells.EXPERT_REANIMATION),
    DEMON("Ensouled demon head", 13502, 13501, 72, Rs2Spells.EXPERT_REANIMATION),
    HELLHOUND("Ensouled hellhound head", 26997, 26996, 72, Rs2Spells.EXPERT_REANIMATION),

    // Level 90 - Master Reanimation
    AVIANSIE("Ensouled aviansie head", 13505, 13504, 90, Rs2Spells.MASTER_REANIMATION),
    ABYSSAL("Ensouled abyssal head", 13508, 13507, 90, Rs2Spells.MASTER_REANIMATION),
    DRAGON("Ensouled dragon head", 13511, 13510, 90, Rs2Spells.MASTER_REANIMATION),
    ALL_IN_BANK("All", 1337, 0, 0, null);

    private final String name;
    /** Tradeable item id (what the bank, GE and price tables know). */
    private final int ItemId;
    /** Id of the freshly dropped head: cache says untradeable and unpriced, but the game turns it into ItemId on trade. 0 = none. */
    private final int dropItemId;
    private final int magicLevelRequirement;
    private final Rs2Spells magicSpell;

    public boolean hasRequirements() {
        return Rs2Magic.canCast(magicSpell);
    }

    public Rs2ItemModel getInventoryHead() {
        return dropItemId > 0 ? Rs2Inventory.get(getItemId(), dropItemId) : Rs2Inventory.get(getItemId());
    }

    /**
     * Reanimates the ensouled head found in inventory
     *
     * @return
     */
    public boolean reanimate() {
        Rs2ItemModel head = getInventoryHead();
        if (head == null || !Rs2Magic.cast(magicSpell)) {
            return false;
        }
        sleepUntil(() -> Microbot.getClientThread().runOnClientThreadOptional(() -> Rs2Tab.getCurrentTab() == InterfaceTab.INVENTORY).orElse(false), 5000);
        return Rs2Inventory.interact(head, "Reanimate");
    }

    public static Rs2EnsouledHead getReanimatableHead() {
        return Rs2Inventory.items().map(Rs2EnsouledHead::forItem).filter(Objects::nonNull).filter(Rs2EnsouledHead::hasRequirements).findFirst().orElse(null);
    }

    public static Rs2EnsouledHead forItem(Rs2ItemModel item) {
        if (item == null) return null;
        int itemId = item.getId();
        return forItemId(itemId);
    }

    public static Rs2EnsouledHead forItemId(int itemId) {
        return Arrays.stream(values()).filter(e -> e.getItemId() == itemId || (e.dropItemId > 0 && e.dropItemId == itemId)).findFirst().orElse(null);
    }

    /** True for a drop-version ensouled head id (cache: untradeable, no GE price). */
    public static boolean isDropId(int itemId) {
        return itemId > 0 && Arrays.stream(values()).anyMatch(e -> e.dropItemId == itemId);
    }

    /** GE value of a drop-version head stack via its tradeable twin (the drop id has no price). Runs the lookup on the client thread. */
    public static long dropGeValue(int dropItemId, int quantity) {
        return Microbot.getClientThread().runOnClientThreadOptional(() ->
                Microbot.getItemManager().getItemPrice(tradeableIdOf(dropItemId)) * Math.max(1, quantity)).orElse(0L);
    }

    /** The tradeable twin of a drop-version head id; every other id is returned unchanged. */
    public static int tradeableIdOf(int itemId) {
        return Arrays.stream(values()).filter(e -> itemId > 0 && e.dropItemId == itemId).mapToInt(Rs2EnsouledHead::getItemId).findFirst().orElse(itemId);
    }

    public static boolean isNpcReanimated(Rs2NpcModel npc) {
        if (npc == null) return false;
        String name = npc.getName();
        if (name == null) return false;
        return name.contains("Reanimated");
    }

}
