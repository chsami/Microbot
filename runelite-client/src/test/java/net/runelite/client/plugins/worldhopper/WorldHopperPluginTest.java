package net.runelite.client.plugins.worldhopper;

import java.util.EnumSet;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.client.callback.ClientThread;
import net.runelite.http.api.worlds.World;
import net.runelite.http.api.worlds.WorldRegion;
import net.runelite.http.api.worlds.WorldType;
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
public class WorldHopperPluginTest
{
	private static final int WORLD_ID = 302;

	@Mock
	private Client client;

	@Mock
	private ClientThread clientThread;

	@InjectMocks
	private WorldHopperPlugin plugin;

	@Test
	public void hopsToWorldWithoutRegion()
	{
		net.runelite.api.World rsWorld = hopTo(null);

		verify(rsWorld).setId(WORLD_ID);
		verify(rsWorld, never()).setLocation(anyInt());
		verify(client).changeWorld(rsWorld);
	}

	@Test
	public void hopsToWorldWithRegion()
	{
		net.runelite.api.World rsWorld = hopTo(WorldRegion.UNITED_KINGDOM);

		verify(rsWorld).setLocation(WorldRegion.UNITED_KINGDOM.getId());
		verify(client).changeWorld(rsWorld);
	}

	private net.runelite.api.World hopTo(WorldRegion region)
	{
		net.runelite.api.World rsWorld = mock(net.runelite.api.World.class);
		when(client.isClientThread()).thenReturn(true);
		when(client.createWorld()).thenReturn(rsWorld);
		when(client.getGameState()).thenReturn(GameState.LOGIN_SCREEN);

		plugin.hopTo(World.builder()
			.id(WORLD_ID)
			.types(EnumSet.of(WorldType.MEMBERS))
			.address("localhost")
			.activity("-")
			.region(region)
			.players(100)
			.build());

		ArgumentCaptor<Runnable> task = ArgumentCaptor.forClass(Runnable.class);
		verify(clientThread).invoke(task.capture());
		task.getValue().run();
		return rsWorld;
	}
}
