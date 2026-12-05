package net.runelite.client.plugins.microbot.rewards;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class RewardsState
{
	public final boolean enabled;
	public final String reason;
	public final long stateVersion;
	public final Instant serverNow;
	public final long sparksTotal;
	public final long prisms;
	public final int todaySparks;
	public final int goal;
	public final boolean goalMet;
	public final boolean humanSeen;
	public final int streak;
	public final int longest;
	public final String streakToday;
	public final String flameTier;
	public final int freezes;
	public final int maxFreezes;
	public final boolean atRisk;
	public final Repair repair;
	public final Integer nextMilestone;
	public final List<Quest> quests;
	public final List<Chest> chests;
	public final List<Boost> boosts;
	public final League league;
	public final Monthly monthly;
	public final String celebrations;
	public final boolean sound;
	public final boolean reminderOffer;
	public final String theme;
	public final String title;
	public final List<Celebration> pending;

	private RewardsState(JsonObject o)
	{
		enabled = bool(o, "enabled", false);
		reason = text(o, "reason");
		stateVersion = number(o, "stateVersion", 0);
		serverNow = instant(text(o, "serverNow"));
		JsonObject wallet = object(o, "wallet");
		sparksTotal = number(wallet, "sparksTotal", 0);
		prisms = number(wallet, "prisms", 0);
		JsonObject today = object(o, "today");
		todaySparks = (int) number(today, "sparks", 0);
		goal = (int) number(today, "goal", 40);
		goalMet = bool(today, "goalMet", false);
		humanSeen = bool(today, "humanSeen", false);
		JsonObject s = object(o, "streak");
		streak = (int) number(s, "current", 0);
		longest = (int) number(s, "longest", 0);
		streakToday = text(s, "today");
		String tier = text(s, "flameTier");
		flameTier = tier == null ? RewardsArt.flameTier(streak) : tier;
		freezes = (int) number(s, "freezes", 0);
		maxFreezes = (int) number(s, "maxFreezes", 2);
		atRisk = bool(s, "atRisk", false);
		JsonObject r = object(s, "repair");
		JsonObject earnBack = object(r, "earnBack");
		repair = r == null ? null : new Repair(instant(text(r, "until")), (int) number(r, "costPrisms", 300), (int) number(r, "lostStreak", 0),
			earnBack != null && bool(earnBack, "available", false), earnBack != null && bool(earnBack, "goalMet", false), (int) number(earnBack, "questsDone", 0));
		nextMilestone = s != null && s.has("nextMilestone") && !s.get("nextMilestone").isJsonNull() ? s.get("nextMilestone").getAsInt() : null;
		List<Quest> q = new ArrayList<>();
		for (JsonObject item : objects(o, "quests"))
		{
			JsonObject chest = object(item, "chest");
			q.add(new Quest((int) number(item, "slot", q.size() + 1), text(item, "key"), text(item, "difficulty"), text(item, "title"), (int) number(item, "target", 1),
				(int) number(item, "progress", 0), bool(item, "done", false), bool(item, "pendingHuman", false), chest == null ? null : text(chest, "id"),
				chest == null ? null : text(chest, "tier"), chest != null && bool(chest, "opened", false)));
		}
		quests = Collections.unmodifiableList(q);
		List<Chest> c = new ArrayList<>();
		for (JsonObject item : objects(o, "chests"))
		{
			c.add(new Chest(text(item, "id"), text(item, "tier"), text(item, "source")));
		}
		chests = Collections.unmodifiableList(c);
		List<Boost> b = new ArrayList<>();
		for (JsonObject item : objects(o, "boosts"))
		{
			b.add(new Boost(text(item, "kind"), instant(text(item, "endsAt"))));
		}
		boosts = Collections.unmodifiableList(b);
		JsonObject l = object(o, "league");
		league = l == null ? null : new League(text(l, "tier"), (int) number(l, "rank", 0), text(l, "zone"), instant(text(l, "endsAt")), (int) number(l, "cohortSize", 0),
			bool(l, "ranked", false));
		JsonObject m = object(o, "monthly");
		monthly = m == null ? null : new Monthly(text(m, "key"), (int) number(m, "progress", 0), (int) number(m, "target", 0), bool(m, "done", false));
		JsonObject settings = object(o, "settings");
		celebrations = settings == null || text(settings, "celebrations") == null ? "full" : text(settings, "celebrations");
		sound = bool(settings, "sound", false);
		reminderOffer = bool(object(o, "offers"), "streakReminder", false);
		JsonObject equipped = object(o, "equipped");
		theme = text(equipped, "theme");
		title = text(equipped, "title");
		List<Celebration> p = new ArrayList<>();
		for (JsonObject item : objects(o, "pendingCelebrations"))
		{
			Celebration made = Celebration.parse(item);
			if (made != null)
			{
				p.add(made);
			}
		}
		pending = Collections.unmodifiableList(p);
	}

	public static RewardsState parse(JsonObject o)
	{
		return new RewardsState(o == null ? new JsonObject() : o);
	}

	public boolean gated()
	{
		return !enabled;
	}

	public Chest firstChest()
	{
		return chests.isEmpty() ? null : chests.get(0);
	}

	public int sparksToGoal()
	{
		return Math.max(0, goal - todaySparks);
	}

	static JsonObject object(JsonObject o, String key)
	{
		if (o == null)
		{
			return null;
		}
		JsonElement e = o.get(key);
		return e != null && e.isJsonObject() ? e.getAsJsonObject() : null;
	}

	static List<JsonObject> objects(JsonObject o, String key)
	{
		List<JsonObject> list = new ArrayList<>();
		if (o == null)
		{
			return list;
		}
		JsonElement e = o.get(key);
		if (e == null || !e.isJsonArray())
		{
			return list;
		}
		JsonArray array = e.getAsJsonArray();
		for (JsonElement item : array)
		{
			if (item.isJsonObject())
			{
				list.add(item.getAsJsonObject());
			}
		}
		return list;
	}

	static String text(JsonObject o, String key)
	{
		if (o == null)
		{
			return null;
		}
		JsonElement e = o.get(key);
		return e == null || e.isJsonNull() || !e.isJsonPrimitive() ? null : e.getAsString();
	}

	static long number(JsonObject o, String key, long fallback)
	{
		if (o == null)
		{
			return fallback;
		}
		JsonElement e = o.get(key);
		if (e == null || e.isJsonNull() || !e.isJsonPrimitive())
		{
			return fallback;
		}
		try
		{
			return e.getAsLong();
		}
		catch (NumberFormatException ex)
		{
			return fallback;
		}
	}

	static boolean bool(JsonObject o, String key, boolean fallback)
	{
		if (o == null)
		{
			return fallback;
		}
		JsonElement e = o.get(key);
		return e == null || e.isJsonNull() || !e.isJsonPrimitive() ? fallback : e.getAsBoolean();
	}

	static Instant instant(String text)
	{
		if (text == null)
		{
			return null;
		}
		try
		{
			return Instant.parse(text);
		}
		catch (DateTimeParseException e)
		{
			try
			{
				return java.time.OffsetDateTime.parse(text).toInstant();
			}
			catch (DateTimeParseException again)
			{
				return null;
			}
		}
	}

	public static final class Repair
	{
		public final Instant until;
		public final int costPrisms;
		public final int lostStreak;
		public final boolean earnBackAvailable;
		public final boolean earnBackGoalMet;
		public final int earnBackQuestsDone;

		Repair(Instant until, int costPrisms, int lostStreak, boolean earnBackAvailable, boolean earnBackGoalMet, int earnBackQuestsDone)
		{
			this.until = until;
			this.costPrisms = costPrisms;
			this.lostStreak = lostStreak;
			this.earnBackAvailable = earnBackAvailable;
			this.earnBackGoalMet = earnBackGoalMet;
			this.earnBackQuestsDone = earnBackQuestsDone;
		}
	}

	public static final class Quest
	{
		public final int slot;
		public final String key;
		public final String difficulty;
		public final String title;
		public final int target;
		public final int progress;
		public final boolean done;
		public final boolean pendingHuman;
		public final String chestId;
		public final String chestTier;
		public final boolean chestOpened;

		Quest(int slot, String key, String difficulty, String title, int target, int progress, boolean done, boolean pendingHuman, String chestId, String chestTier,
			boolean chestOpened)
		{
			this.slot = slot;
			this.key = key;
			this.difficulty = difficulty;
			this.title = title;
			this.target = target;
			this.progress = progress;
			this.done = done;
			this.pendingHuman = pendingHuman;
			this.chestId = chestId;
			this.chestTier = chestTier;
			this.chestOpened = chestOpened;
		}

		public double fraction()
		{
			return target <= 0 ? (done ? 1 : 0) : Math.min(1, progress / (double) target);
		}
	}

	public static final class Chest
	{
		public final String id;
		public final String tier;
		public final String source;

		Chest(String id, String tier, String source)
		{
			this.id = id;
			this.tier = tier;
			this.source = source;
		}
	}

	public static final class Boost
	{
		public final String kind;
		public final Instant endsAt;

		Boost(String kind, Instant endsAt)
		{
			this.kind = kind;
			this.endsAt = endsAt;
		}
	}

	public static final class League
	{
		public final String tier;
		public final int rank;
		public final String zone;
		public final Instant endsAt;
		public final int cohortSize;
		public final boolean ranked;

		League(String tier, int rank, String zone, Instant endsAt, int cohortSize, boolean ranked)
		{
			this.tier = tier;
			this.rank = rank;
			this.zone = zone;
			this.endsAt = endsAt;
			this.cohortSize = cohortSize;
			this.ranked = ranked;
		}
	}

	public static final class Monthly
	{
		public final String key;
		public final int progress;
		public final int target;
		public final boolean done;

		Monthly(String key, int progress, int target, boolean done)
		{
			this.key = key;
			this.progress = progress;
			this.target = target;
			this.done = done;
		}
	}
}
