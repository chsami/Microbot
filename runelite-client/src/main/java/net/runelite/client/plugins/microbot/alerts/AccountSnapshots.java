package net.runelite.client.plugins.microbot.alerts;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import lombok.Value;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.Item;
import net.runelite.api.ItemContainer;
import net.runelite.api.Player;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.Skill;
import net.runelite.api.gameval.InventoryID;
import net.runelite.api.gameval.VarPlayerID;
import net.runelite.api.gameval.VarbitID;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.RuneScapeProfileType;
import net.runelite.client.game.ItemManager;
import net.runelite.client.plugins.microbot.bans.BanLedger;
import net.runelite.client.util.Text;

final class AccountSnapshots
{
	static final long EVERY_MS = 5 * 60_000L;
	static final int TOP_BANK = 50;
	static final String KILLCOUNT_GROUP = "killcount";
	private static final String[] ACCOUNT_TYPES = {"normal", "iron", "uim", "hcim", "gim", "hcgim", "ugim"};

	static final class Line
	{
		final int id;
		final String name;
		final long quantity;
		final long price;
		final Integer slot;

		Line(int id, String name, long quantity, long price, Integer slot)
		{
			this.id = id;
			this.name = name;
			this.quantity = quantity;
			this.price = price;
			this.slot = slot;
		}

		long value()
		{
			return quantity * price;
		}
	}

	static final class Read
	{
		final String name;
		final long accountHash;
		final List<String> skillNames = new ArrayList<>();
		final List<long[]> skills = new ArrayList<>();
		final List<String> completed = new ArrayList<>();
		int inProgress;
		int total;
		int questPoints;
		Integer accountType;
		boolean standard = true;
		int doom;
		final List<Line> inventory = new ArrayList<>();
		final List<Line> equipment = new ArrayList<>();
		List<Line> bank;

		Read(String name, long accountHash)
		{
			this.name = name;
			this.accountHash = accountHash;
		}
	}

	@Value
	static class Pending
	{
		JsonObject json;
		long accountHash;
		String name;
		long at;
		boolean withBank;
		Map<String, Integer> bosses;
	}

	private final ConfigManager configManager;
	private final BossKills bosses = new BossKills();
	private long sentHash = -1;
	private String sentName;
	private long sentAt = Long.MIN_VALUE / 2;
	private boolean bankSent;
	private long bankHash = -1;
	private JsonObject bank;

	AccountSnapshots(ConfigManager configManager)
	{
		this.configManager = configManager;
	}

	BossKills bosses()
	{
		return bosses;
	}

	Pending due(Client client, ItemManager items, long nowMs)
	{
		Player me = client.getLocalPlayer();
		if (me == null || me.getName() == null
			|| !mayBeDue(client.getAccountHash(), Text.sanitize(me.getName()), client.getItemContainer(InventoryID.BANK) != null, nowMs))
		{
			return null;
		}
		Read read = read(client, items);
		if (read == null)
		{
			return null;
		}
		bosses.seed(read.accountHash, BossKills.stored(configManager));
		if (read.doom > 0)
		{
			bosses.record(read.accountHash, BossKills.DOOM_OF_MOKHAIOTL, read.doom);
		}
		return due(read, nowMs);
	}

	synchronized boolean mayBeDue(long accountHash, String name, boolean bankRead, long nowMs)
	{
		return accountHash != sentHash || !name.equals(sentName) || (bankRead && !bankSent) || nowMs - sentAt >= EVERY_MS;
	}

	synchronized Pending due(Read read, long nowMs)
	{
		if (read.accountHash != bankHash)
		{
			bankHash = read.accountHash;
			bank = null;
		}
		if (read.bank != null)
		{
			bank = bank(read.bank, Instant.ofEpochMilli(nowMs).toString());
		}
		if (!mayBeDue(read.accountHash, read.name, read.bank != null, nowMs))
		{
			return null;
		}
		Map<String, Integer> kills = bosses.pending(read.accountHash);
		return new Pending(json(read, bank, kills), read.accountHash, read.name, nowMs, bank != null, kills);
	}

	synchronized void sent(Pending pending)
	{
		if (pending.getAccountHash() != sentHash || !pending.getName().equals(sentName))
		{
			bankSent = false;
		}
		sentHash = pending.getAccountHash();
		sentName = pending.getName();
		sentAt = pending.getAt();
		bankSent |= pending.isWithBank();
		bosses.sent(pending.getAccountHash(), pending.getBosses());
	}

	static String accountType(int varbit)
	{
		return varbit >= 0 && varbit < ACCOUNT_TYPES.length ? ACCOUNT_TYPES[varbit] : null;
	}

	static JsonObject json(Read read, JsonObject bank, Map<String, Integer> kills)
	{
		JsonObject o = new JsonObject();
		o.addProperty("name", read.name);
		JsonArray skills = new JsonArray();
		for (int i = 0; i < read.skills.size(); i++)
		{
			JsonObject s = new JsonObject();
			s.addProperty("name", read.skillNames.get(i));
			s.addProperty("level", read.skills.get(i)[0]);
			s.addProperty("xp", read.skills.get(i)[1]);
			skills.add(s);
		}
		o.add("skills", skills);
		o.addProperty("questPoints", read.questPoints);
		JsonArray quests = new JsonArray();
		read.completed.forEach(quests::add);
		o.add("questsCompleted", quests);
		o.addProperty("questsInProgress", read.inProgress);
		o.addProperty("questsTotal", read.total);
		o.add("inventory", lines(read.inventory));
		o.add("equipment", lines(read.equipment));
		if (bank != null)
		{
			o.add("bank", bank);
		}
		if (read.accountHash != -1 && read.standard)
		{
			o.addProperty("accountKey", BanLedger.accountKey(read.accountHash));
		}
		String type = read.accountType == null ? null : accountType(read.accountType);
		if (type != null)
		{
			o.addProperty("accountType", type);
		}
		if (kills != null && !kills.isEmpty())
		{
			JsonArray list = new JsonArray();
			kills.forEach((name, kc) ->
			{
				JsonObject b = new JsonObject();
				b.addProperty("name", name);
				b.addProperty("kc", kc);
				list.add(b);
			});
			o.add("bosses", list);
		}
		return o;
	}

	static JsonObject bank(List<Line> lines, String readAt)
	{
		long value = 0;
		for (Line line : lines)
		{
			value += line.value();
		}
		List<Line> top = new ArrayList<>(lines);
		top.sort(Comparator.comparingLong(Line::value).reversed());
		JsonObject o = new JsonObject();
		o.addProperty("value", value);
		o.addProperty("items", lines.size());
		o.addProperty("readAt", readAt);
		o.add("top", lines(top.subList(0, Math.min(TOP_BANK, top.size()))));
		return o;
	}

	private static JsonArray lines(List<Line> lines)
	{
		JsonArray out = new JsonArray();
		for (Line line : lines)
		{
			JsonObject i = new JsonObject();
			i.addProperty("id", line.id);
			i.addProperty("name", line.name);
			i.addProperty("quantity", line.quantity);
			i.addProperty("price", line.price);
			if (line.slot != null)
			{
				i.addProperty("slot", line.slot);
			}
			out.add(i);
		}
		return out;
	}

	static Read read(Client client, ItemManager items)
	{
		Player me = client.getLocalPlayer();
		if (client.getGameState() != GameState.LOGGED_IN || me == null || me.getName() == null || me.getName().isBlank()
			|| client.getSkillExperience(Skill.HITPOINTS) <= 0)
		{
			return null;
		}
		Read read = new Read(Text.sanitize(me.getName()), client.getAccountHash());
		for (Skill skill : Skill.values())
		{
			read.skillNames.add(skill.getName());
			read.skills.add(new long[]{client.getRealSkillLevel(skill), client.getSkillExperience(skill)});
		}
		for (Quest quest : Quest.values())
		{
			read.total++;
			QuestState state = quest.getState(client);
			if (state == QuestState.FINISHED)
			{
				read.completed.add(quest.getName());
			}
			else if (state == QuestState.IN_PROGRESS)
			{
				read.inProgress++;
			}
		}
		read.questPoints = client.getVarpValue(VarPlayerID.QP);
		read.accountType = client.getVarbitValue(VarbitID.IRONMAN);
		read.standard = RuneScapeProfileType.getCurrent(client) == RuneScapeProfileType.STANDARD;
		read.doom = client.getVarpValue(VarPlayerID.DOM_LEVEL_HIGHSCORES);
		read.inventory.addAll(lines(client.getItemContainer(InventoryID.INV), items, false));
		read.equipment.addAll(lines(client.getItemContainer(InventoryID.WORN), items, true));
		ItemContainer bankItems = client.getItemContainer(InventoryID.BANK);
		read.bank = bankItems == null ? null : lines(bankItems, items, false);
		return read;
	}

	private static List<Line> lines(ItemContainer container, ItemManager items, boolean withSlot)
	{
		List<Line> out = new ArrayList<>();
		if (container == null)
		{
			return out;
		}
		Item[] slots = container.getItems();
		for (int slot = 0; slot < slots.length; slot++)
		{
			Item item = slots[slot];
			if (item != null && item.getId() > 0 && item.getQuantity() > 0)
			{
				int id = items.canonicalize(item.getId());
				out.add(new Line(item.getId(), items.getItemComposition(id).getName(), item.getQuantity(),
					Math.max(0, items.getItemPrice(id)), withSlot ? slot : null));
			}
		}
		return out;
	}
}
