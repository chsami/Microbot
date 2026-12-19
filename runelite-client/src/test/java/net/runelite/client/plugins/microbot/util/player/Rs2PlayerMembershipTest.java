package net.runelite.client.plugins.microbot.util.player;

import java.lang.reflect.Field;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.WorldType;
import net.runelite.api.gameval.VarClientID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.game.WorldService;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.api.playerstate.Rs2PlayerStateCache;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class Rs2PlayerMembershipTest {
    private final Map<String, Object> original = new HashMap<>();
    private Client client;
    private Rs2PlayerStateCache stateCache;
    private WorldService worldService;
    private ClientThread clientThread;

    @Before
    public void setUp() throws Exception {
        client = mock(Client.class);
        stateCache = mock(Rs2PlayerStateCache.class);
        worldService = mock(WorldService.class);
        clientThread = mock(ClientThread.class);
        replace("client", client);
        replace("rs2PlayerStateCache", stateCache);
        replace("worldService", worldService);
        replace("clientThread", clientThread);
        when(clientThread.runOnClientThreadOptional(any())).thenAnswer(invocation ->
                Optional.ofNullable(((Callable<?>) invocation.getArgument(0)).call()));
        when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
        when(client.getWorldType()).thenReturn(EnumSet.noneOf(WorldType.class));
        when(stateCache.getVarpValue(VarPlayerID.ACCOUNT_CREDIT)).thenReturn(0);
        when(client.getVarcIntValue(VarClientID.PLAYERMEMBER)).thenReturn(0);
    }

    private void replace(String name, Object value) throws Exception {
        Field field = Microbot.class.getDeclaredField(name);
        field.setAccessible(true);
        original.put(name, field.get(null));
        field.set(null, value);
    }

    @After
    public void tearDown() throws Exception {
        for (Map.Entry<String, Object> entry : original.entrySet()) {
            Field field = Microbot.class.getDeclaredField(entry.getKey());
            field.setAccessible(true);
            field.set(null, entry.getValue());
        }
    }

    @Test
    public void remainingCreditDaysIsMember() {
        when(stateCache.getVarpValue(VarPlayerID.ACCOUNT_CREDIT)).thenReturn(14);
        assertTrue(Rs2Player.isMember());
    }

    @Test
    public void memberFlagWithZeroCreditDaysIsMember() {
        when(client.getVarcIntValue(VarClientID.PLAYERMEMBER)).thenReturn(1);
        assertTrue(Rs2Player.isMember());
    }

    @Test
    public void loggedInOnMembersWorldWithZeroCreditDaysIsMember() {
        when(client.getWorldType()).thenReturn(EnumSet.of(WorldType.MEMBERS));
        assertTrue(Rs2Player.isMember());
    }

    @Test
    public void freeToPlayAccountOnFreeWorldIsNotMember() {
        assertFalse(Rs2Player.isMember());
    }

    @Test
    public void membersWorldSelectedWhileLoggedOutDoesNotMakeMember() {
        when(client.getGameState()).thenReturn(GameState.LOGIN_SCREEN);
        when(client.getWorldType()).thenReturn(EnumSet.of(WorldType.MEMBERS));
        assertFalse(Rs2Player.isMember());
    }

    @Test
    public void membersWorldTypeIsMemberWorldWithoutWorldList() {
        when(worldService.getWorlds()).thenReturn(null);
        when(client.getWorldType()).thenReturn(EnumSet.of(WorldType.MEMBERS));
        assertTrue(Rs2Player.isInMemberWorld());
    }

    @Test
    public void freeWorldWithoutWorldListIsNotMemberWorld() {
        when(worldService.getWorlds()).thenReturn(null);
        assertFalse(Rs2Player.isInMemberWorld());
    }
}
