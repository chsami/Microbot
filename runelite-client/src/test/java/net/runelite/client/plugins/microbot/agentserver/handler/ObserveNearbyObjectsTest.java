package net.runelite.client.plugins.microbot.agentserver.handler;

import net.runelite.api.coords.WorldPoint;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.api.playerstate.Rs2PlayerStateCache;
import net.runelite.client.plugins.microbot.api.tileobject.Rs2TileObjectCache;
import net.runelite.client.plugins.microbot.api.tileobject.Rs2TileObjectQueryable;
import net.runelite.client.plugins.microbot.api.tileobject.models.Rs2TileObjectModel;
import net.runelite.client.plugins.microbot.api.tileobject.models.TileObjectType;
import org.junit.Test;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

public class ObserveNearbyObjectsTest {

	@Test
	public void sortsWithoutReadingLocationPerComparisonWhenLocationsChange() {
		WorldPoint player = new WorldPoint(3200, 3200, 0);
		Random random = new Random(7);
		AtomicInteger locationReads = new AtomicInteger();
		List<Rs2TileObjectModel> objects = new ArrayList<>();
		for (int i = 0; i < 500; i++) {
			Rs2TileObjectModel object = mock(Rs2TileObjectModel.class);
			when(object.getId()).thenReturn(i);
			when(object.getTileObjectType()).thenReturn(TileObjectType.GAME);
			when(object.getWorldLocation()).thenAnswer(invocation -> {
				locationReads.incrementAndGet();
				return new WorldPoint(player.getX() + random.nextInt(30), player.getY(), 0);
			});
			objects.add(object);
		}

		Rs2TileObjectQueryable query = mock(Rs2TileObjectQueryable.class);
		when(query.within(anyInt())).thenReturn(query);
		when(query.toList()).thenReturn(objects);
		when(query.toListOnClientThread()).thenReturn(objects);
		Rs2TileObjectCache cache = mock(Rs2TileObjectCache.class);
		when(cache.query()).thenReturn(query);
		Rs2PlayerStateCache playerState = mock(Rs2PlayerStateCache.class);
		when(playerState.getLocalPlayerPosition()).thenReturn(player);
		ClientThread clientThread = mock(ClientThread.class);
		when(clientThread.invoke(any(Supplier.class))).thenAnswer(invocation -> ((Supplier<?>) invocation.getArgument(0)).get());

		try (MockedStatic<Microbot> microbot = mockStatic(Microbot.class, CALLS_REAL_METHODS)) {
			microbot.when(Microbot::getRs2TileObjectCache).thenReturn(cache);
			microbot.when(Microbot::getRs2PlayerStateCache).thenReturn(playerState);
			microbot.when(Microbot::getClientThread).thenReturn(clientThread);

			List<Map<String, Object>> result = ObserveHandler.nearbyObjects(30, 10);

			assertEquals(10, result.size());
			assertEquals(objects.size() + result.size(), locationReads.get());
		}
	}
}
