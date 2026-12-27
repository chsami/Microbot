package net.runelite.client.plugins.defaultworld;

import java.util.Collections;
import java.util.EnumSet;
import java.util.function.BooleanSupplier;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.game.WorldService;
import net.runelite.http.api.worlds.World;
import net.runelite.http.api.worlds.WorldRegion;
import net.runelite.http.api.worlds.WorldResult;
import net.runelite.http.api.worlds.WorldType;
import static org.junit.Assert.assertTrue;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.ArgumentCaptor;
import static org.mockito.ArgumentMatchers.anyInt;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import org.mockito.junit.MockitoJUnitRunner;

@RunWith(MockitoJUnitRunner.class)
public class DefaultWorldPluginTest
{
	private static final int WORLD_ID = 302;

	@Mock
	private Client client;

	@Mock
	private ClientThread clientThread;

	@Mock
	private DefaultWorldConfig config;

	@Mock
	private WorldService worldService;

	@InjectMocks
	private DefaultWorldPlugin plugin;

	@Test
	public void appliesWorldWithoutRegion()
	{
		net.runelite.api.World rsWorld = applyWorld(null);

		verify(rsWorld).setId(WORLD_ID);
		verify(rsWorld, never()).setLocation(anyInt());
		verify(client).changeWorld(rsWorld);
	}

	@Test
	public void appliesWorldWithRegion()
	{
		net.runelite.api.World rsWorld = applyWorld(WorldRegion.UNITED_KINGDOM);

		verify(rsWorld).setLocation(WorldRegion.UNITED_KINGDOM.getId());
		verify(client).changeWorld(rsWorld);
	}

	private net.runelite.api.World applyWorld(WorldRegion region)
	{
		WorldResult worldResult = new WorldResult();
		worldResult.setWorlds(Collections.singletonList(World.builder()
			.id(WORLD_ID)
			.types(EnumSet.of(WorldType.MEMBERS))
			.address("localhost")
			.activity("-")
			.region(region)
			.players(100)
			.build()));

		net.runelite.api.World rsWorld = mock(net.runelite.api.World.class);
		when(client.getGameState()).thenReturn(GameState.LOGIN_SCREEN);
		when(client.createWorld()).thenReturn(rsWorld);
		when(config.getWorld()).thenReturn(WORLD_ID);
		when(worldService.getWorlds()).thenReturn(worldResult);

		plugin.startUp();

		ArgumentCaptor<BooleanSupplier> task = ArgumentCaptor.forClass(BooleanSupplier.class);
		verify(clientThread).invokeLater(task.capture());
		assertTrue(task.getValue().getAsBoolean());
		return rsWorld;
	}
}
