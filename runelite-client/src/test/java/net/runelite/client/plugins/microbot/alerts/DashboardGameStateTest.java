package net.runelite.client.plugins.microbot.alerts;

import com.google.gson.JsonObject;
import net.runelite.api.Client;
import com.google.gson.JsonArray;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.Player;
import net.runelite.api.gameval.InventoryID;
import net.runelite.client.game.ItemManager;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class DashboardGameStateTest
{
	@Test
	public void loggedInStateCarriesThePlayerName()
	{
		JsonObject state = capture(GameState.LOGGED_IN, player("Iron Man"));

		assertEquals("LOGGED_IN", state.get("status").getAsString());
		assertEquals("Iron Man", state.get("playerName").getAsString());
	}

	@Test
	public void playerNameIsNullUntilTheNameLoads()
	{
		JsonObject state = capture(GameState.LOGGED_IN, player(null));

		assertTrue(state.get("playerName").isJsonNull());
		assertTrue(state.has("world"));
	}

	@Test
	public void playerNameIsLeftOutWhenNotLoggedIn()
	{
		assertFalse(capture(GameState.LOGIN_SCREEN, player("Iron Man")).has("playerName"));
		assertFalse(capture(GameState.LOGGED_IN, null).has("playerName"));
	}

	@Test
	public void equipmentKeepsEachItemsWornSlot()
	{
		Client client = mock(Client.class);
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		Player player = player("Iron Man");
		when(client.getLocalPlayer()).thenReturn(player);
		ItemContainer worn = mock(ItemContainer.class);
		when(worn.getItems()).thenReturn(new Item[]{new Item(1153, 1), new Item(-1, 0), new Item(-1, 0), new Item(1323, 1)});
		when(client.getItemContainer(InventoryID.WORN)).thenReturn(worn);
		ItemManager itemManager = mock(ItemManager.class);
		ItemComposition composition = mock(ItemComposition.class);
		when(composition.getName()).thenReturn("Iron full helm", "Iron scimitar");
		when(itemManager.getItemComposition(anyInt())).thenReturn(composition);

		JsonArray equipment = DashboardGameState.capture(client, itemManager, new XpTracker(), new QuestCounter()).getAsJsonArray("equipment");

		assertEquals(2, equipment.size());
		assertEquals(0, equipment.get(0).getAsJsonObject().get("slot").getAsInt());
		assertEquals("Iron full helm", equipment.get(0).getAsJsonObject().get("name").getAsString());
		assertEquals(3, equipment.get(1).getAsJsonObject().get("slot").getAsInt());
		assertEquals(1323, equipment.get(1).getAsJsonObject().get("id").getAsInt());
	}

	private static Player player(String name)
	{
		Player player = mock(Player.class);
		when(player.getName()).thenReturn(name);
		return player;
	}

	private static JsonObject capture(GameState gameState, Player player)
	{
		Client client = mock(Client.class);
		when(client.getGameState()).thenReturn(gameState);
		when(client.getLocalPlayer()).thenReturn(player);
		return DashboardGameState.capture(client, mock(ItemManager.class), new XpTracker(), new QuestCounter());
	}
}
