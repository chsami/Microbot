package net.runelite.client.plugins.microbot.alerts;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.Player;
import net.runelite.api.Skill;
import net.runelite.api.WorldType;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.RuneScapeProfile;
import net.runelite.client.config.RuneScapeProfileType;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.microbot.bans.BanLedger;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Before;
import org.junit.Test;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class AccountSnapshotsTest
{
	private static final long ACCOUNT = 123456789L;

	private final Client client = mock(Client.class);
	private final ItemManager items = mock(ItemManager.class);
	private final ConfigManager config = mock(ConfigManager.class);
	private final Player player = mock(Player.class);
	private final int[] stack = new int[1];
	private AccountSnapshots snapshots;

	@Before
	public void setUp()
	{
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(client.getLocalPlayer()).thenReturn(player);
		when(player.getName()).thenReturn("Quill mere");
		when(client.getAccountHash()).thenReturn(ACCOUNT);
		when(client.getSkillExperience(any(Skill.class))).thenReturn(0);
		when(client.getRealSkillLevel(any(Skill.class))).thenReturn(1);
		when(client.getSkillExperience(Skill.HITPOINTS)).thenReturn(1154);
		when(client.getRealSkillLevel(Skill.HITPOINTS)).thenReturn(10);
		when(client.getSkillExperience(Skill.WOODCUTTING)).thenReturn(302288);
		when(client.getRealSkillLevel(Skill.WOODCUTTING)).thenReturn(61);
		when(client.getVarbitValue(VarbitID.IRONMAN)).thenReturn(3);
		when(client.getVarpValue(VarPlayerID.QP)).thenReturn(7);
		when(client.getIntStack()).thenReturn(stack);
		doAnswer(invocation ->
		{
			stack[0] = 1;
			return null;
		}).when(client).runScript(any(Object[].class));
		ItemComposition logs = mock(ItemComposition.class);
		when(logs.getName()).thenReturn("Logs");
		when(items.canonicalize(anyInt())).thenAnswer(invocation -> invocation.getArgument(0));
		when(items.getItemComposition(anyInt())).thenReturn(logs);
		when(items.getItemPrice(anyInt())).thenReturn(48L);
		when(config.getRSProfileConfiguration(eq(AccountSnapshots.KILLCOUNT_GROUP), anyString(), eq(int.class))).thenReturn(null);
		when(config.getRSProfileConfiguration(AccountSnapshots.KILLCOUNT_GROUP, "vorkath", int.class)).thenReturn(412);
		when(config.getRSProfileKey()).thenReturn("rsprofile.main");
		when(config.getRSProfiles()).thenReturn(List.of(new RuneScapeProfile("Quill mere", RuneScapeProfileType.STANDARD, ACCOUNT, "rsprofile.main")));
		when(client.getWorldType()).thenReturn(EnumSet.noneOf(WorldType.class));
		snapshots = new AccountSnapshots(config);
	}

	@Test
	public void theSnapshotHasTheLoaderShapeAndTheHiscoresFields()
	{
		inventory(InventoryID.INV, new Item(1511, 27));

		JsonObject json = snapshots.due(client, items, 0).getJson();

		assertEquals("Quill mere", json.get("name").getAsString());
		JsonArray skills = json.getAsJsonArray("skills");
		assertEquals(Skill.values().length, skills.size());
		JsonObject woodcutting = find(skills, "Woodcutting");
		assertEquals(61, woodcutting.get("level").getAsInt());
		assertEquals(302288, woodcutting.get("xp").getAsLong());
		assertEquals(7, json.get("questPoints").getAsInt());
		assertTrue(json.get("questsTotal").getAsInt() > 100);
		assertEquals(0, json.getAsJsonArray("questsCompleted").size());
		JsonObject log = json.getAsJsonArray("inventory").get(0).getAsJsonObject();
		assertEquals(1511, log.get("id").getAsInt());
		assertEquals("Logs", log.get("name").getAsString());
		assertEquals(27, log.get("quantity").getAsInt());
		assertEquals(48, log.get("price").getAsInt());
		assertEquals(0, json.getAsJsonArray("equipment").size());
		assertFalse(json.has("bank"));
		assertEquals(BanLedger.accountKey(ACCOUNT), json.get("accountKey").getAsString());
		assertTrue(json.get("accountKey").getAsString().matches("[0-9a-f]{64}"));
		assertEquals("hcim", json.get("accountType").getAsString());
		JsonObject vorkath = json.getAsJsonArray("bosses").get(0).getAsJsonObject();
		assertEquals("Vorkath", vorkath.get("name").getAsString());
		assertEquals(412, vorkath.get("kc").getAsInt());
	}

	@Test
	public void leaguesDeadmanAndBetaWorldsLeaveOutTheAccountKey()
	{
		for (WorldType type : List.of(WorldType.SEASONAL, WorldType.DEADMAN, WorldType.BETA_WORLD))
		{
			when(client.getWorldType()).thenReturn(EnumSet.of(type));

			JsonObject json = new AccountSnapshots(config).due(client, items, 0).getJson();

			assertFalse(type.name(), json.has("accountKey"));
			assertTrue(json.has("skills"));
		}
	}

	@Test
	public void killCountsAreNotSeededFromAnotherAccountsProfile()
	{
		when(config.getRSProfiles()).thenReturn(List.of(new RuneScapeProfile("Other", RuneScapeProfileType.STANDARD, 7L, "rsprofile.main")));

		JsonObject json = snapshots.due(client, items, 0).getJson();

		assertFalse(json.has("bosses"));
	}

	@Test
	public void doomOfMokhaiotlIsReadFromItsVarp()
	{
		when(client.getVarpValue(VarPlayerID.DOM_LEVEL_HIGHSCORES)).thenReturn(14);

		AccountSnapshots.Pending pending = snapshots.due(client, items, 0);

		assertEquals(Integer.valueOf(14), pending.getBosses().get("Doom of Mokhaiotl"));
	}

	@Test
	public void accountTypesFollowTheContractTable()
	{
		assertEquals(List.of("normal", "iron", "uim", "hcim", "gim", "hcgim", "ugim"),
			List.of(AccountSnapshots.accountType(0), AccountSnapshots.accountType(1), AccountSnapshots.accountType(2),
				AccountSnapshots.accountType(3), AccountSnapshots.accountType(4), AccountSnapshots.accountType(5),
				AccountSnapshots.accountType(6)));
		assertNull(AccountSnapshots.accountType(7));
		assertNull(AccountSnapshots.accountType(-1));
	}

	@Test
	public void anUnknownAccountTypeAndAMissingHashAreLeftOut()
	{
		when(client.getVarbitValue(VarbitID.IRONMAN)).thenReturn(9);
		when(client.getAccountHash()).thenReturn(-1L);

		JsonObject json = snapshots.due(client, items, 0).getJson();

		assertFalse(json.has("accountType"));
		assertFalse(json.has("accountKey"));
		assertFalse(json.has("bosses"));
	}

	@Test
	public void nothingIsSentBeforeTheStatsAreLoadedOrWhenLoggedOut()
	{
		when(client.getSkillExperience(Skill.HITPOINTS)).thenReturn(0);
		assertNull(snapshots.due(client, items, 0));

		when(client.getSkillExperience(Skill.HITPOINTS)).thenReturn(1154);
		when(client.getGameState()).thenReturn(GameState.LOGIN_SCREEN);
		assertNull(snapshots.due(client, items, 0));
	}

	@Test
	public void aSnapshotIsDueEveryFiveMinutesOnANewAccountAndOnTheFirstBankRead()
	{
		AccountSnapshots.Pending first = snapshots.due(client, items, 0);
		assertNotNull(first);
		assertNotNull(snapshots.due(client, items, 1000));
		snapshots.sent(first);

		assertNull(snapshots.due(client, items, 1000));
		assertNotNull(snapshots.due(client, items, AccountSnapshots.EVERY_MS));

		inventory(InventoryID.BANK, new Item(995, 1_000_000));
		AccountSnapshots.Pending withBank = snapshots.due(client, items, 2000);
		assertNotNull(withBank);
		assertEquals(1, withBank.getJson().getAsJsonObject("bank").get("items").getAsInt());
		snapshots.sent(withBank);
		assertNull(snapshots.due(client, items, 3000));

		when(client.getAccountHash()).thenReturn(7L);
		assertNotNull(snapshots.due(client, items, 4000));
	}

	@Test
	public void laterSnapshotsCarryOnlyTheChangedKillCounts()
	{
		AccountSnapshots.Pending first = snapshots.due(client, items, 0);
		assertEquals(Map.of("Vorkath", 412), first.getBosses());
		snapshots.sent(first);

		AccountSnapshots.Pending unchanged = snapshots.due(client, items, AccountSnapshots.EVERY_MS);
		assertFalse(unchanged.getJson().has("bosses"));
		snapshots.sent(unchanged);

		snapshots.bosses().chat(ACCOUNT, "Your Vorkath kill count is: <col=ff0000>413</col>.");
		AccountSnapshots.Pending changed = snapshots.due(client, items, 2 * AccountSnapshots.EVERY_MS);
		assertEquals(Map.of("Vorkath", 413), changed.getBosses());
		assertEquals(1, changed.getJson().getAsJsonArray("bosses").size());
	}

	@Test
	public void theBankSummaryKeepsTheTopItemsByValue()
	{
		List<AccountSnapshots.Line> lines = List.of(
			new AccountSnapshots.Line(1511, "Logs", 10, 48, null),
			new AccountSnapshots.Line(995, "Coins", 1000, 1, null));

		JsonObject bank = AccountSnapshots.bank(lines, "2026-12-12T00:00:00Z");

		assertEquals(1480, bank.get("value").getAsLong());
		assertEquals(2, bank.get("items").getAsInt());
		assertEquals("Coins", bank.getAsJsonArray("top").get(0).getAsJsonObject().get("name").getAsString());
	}

	private void inventory(int id, Item... contents)
	{
		ItemContainer container = mock(ItemContainer.class);
		when(container.getItems()).thenReturn(contents);
		when(client.getItemContainer(id)).thenReturn(container);
	}

	private static JsonObject find(JsonArray skills, String name)
	{
		for (int i = 0; i < skills.size(); i++)
		{
			JsonObject skill = skills.get(i).getAsJsonObject();
			if (name.equals(skill.get("name").getAsString()))
			{
				return skill;
			}
		}
		throw new AssertionError(name);
	}
}
