package net.runelite.client.plugins.microbot.api.npc;

import net.runelite.api.Player;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.api.AbstractEntityQueryable;
import net.runelite.client.plugins.microbot.api.IEntityQueryable;
import net.runelite.client.plugins.microbot.api.npc.models.Rs2NpcModel;

import java.util.stream.Stream;

public final class Rs2NpcQueryable extends AbstractEntityQueryable<Rs2NpcQueryable, Rs2NpcModel>
        implements IEntityQueryable<Rs2NpcQueryable, Rs2NpcModel> {

    public Rs2NpcQueryable() {
        super();
    }

    /** Keeps NPCs whose interacting target is the local player. Costs a client-thread hop per NPC from a script thread: prefer the *OnClientThread terminals. */
    public Rs2NpcQueryable interactingWithLocalPlayer() {
        return where(Rs2NpcModel::isInteractingWithPlayer);
    }

    /** Keeps the NPC the local player is currently interacting with (empty when idle). Costs a client-thread hop per NPC from a script thread: prefer the *OnClientThread terminals. */
    public Rs2NpcQueryable targetedByLocalPlayer() {
        return where(n -> Microbot.getClientThread().runOnClientThreadOptional(() -> {
            Player me = Microbot.getClient().getLocalPlayer();
            return me != null && me.getInteracting() == n.getNpc();
        }).orElse(false));
    }

    @Override
    protected Stream<Rs2NpcModel> initialSource() {
        return Microbot.getRs2NpcCache().getStream();
    }
}
