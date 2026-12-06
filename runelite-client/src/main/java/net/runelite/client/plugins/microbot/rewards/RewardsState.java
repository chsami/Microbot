package net.runelite.client.plugins.microbot.rewards;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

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
	public final boolean streakReminder;
	public final String theme;
	public final String title;
	public final String frame;
	public final String bitColorKey;
	public final JsonObject bitColor;
	public final Map<String, Integer> bySource;
	public final Map<String, Integer> capsLeft;
	public final List<String> week;
	public final NextUp nextUp;
	public final Community community;
	public final List<Member> board;
	public final String handle;
	public final Challenge challenge;
	public final Friends friends;
	public final List<Celebration> pending;

	private RewardsState(JsonObject o, JsonObject leagueBoard, JsonObject friendsBoard)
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
		bySource = counts(object(today, "bySource"));
		capsLeft = counts(object(today, "capsLeft"));
		JsonObject s = object(o, "streak");
		streak = (int) number(s, "current", 0);
		longest = (int) number(s, "longest", 0);
		streakToday = text(s, "today");
		String tier = text(s, "flameTier");
		flameTier = tier == null ? CasinoScene.flameTierOf(streak) : tier;
		freezes = (int) number(s, "freezes", 0);
		maxFreezes = (int) number(s, "maxFreezes", 2);
		atRisk = bool(s, "atRisk", false);
		JsonObject r = object(s, "repair");
		JsonObject earnBack = object(r, "earnBack");
		repair = r == null ? null : new Repair(instant(text(r, "until")), (int) number(r, "costPrisms", 300), (int) number(r, "lostStreak", 0),
			earnBack != null && bool(earnBack, "available", false), earnBack != null && bool(earnBack, "goalMet", false), (int) number(earnBack, "questsDone", 0));
		List<String> days = new ArrayList<>();
		for (JsonObject d : objects(s, "week"))
		{
			days.add(text(d, "status"));
		}
		week = Collections.unmodifiableList(days);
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
			c.add(new Chest(text(item, "id"), text(item, "tier"), text(item, "source"), bool(item, "welcome", false)));
		}
		chests = Collections.unmodifiableList(c);
		List<Boost> b = new ArrayList<>();
		for (JsonObject item : objects(o, "boosts"))
		{
			b.add(new Boost(text(item, "kind"), instant(text(item, "endsAt"))));
		}
		boosts = Collections.unmodifiableList(b);
		JsonObject l = object(o, "league");
		JsonObject season = object(l, "season");
		league = l == null ? null : new League(text(l, "tier"), (int) number(l, "rank", 0), text(l, "zone"), instant(text(l, "endsAt")), (int) number(l, "cohortSize", 0),
			bool(l, "ranked", false), text(l, "board"), (int) number(l, "sparks", 0), integer(l, "promotionLine"), integer(l, "demotionLine"),
			season == null ? null : new Season((int) number(season, "number", 0), (int) number(season, "week", 0), (int) number(season, "weeks", 8)));
		JsonObject m = object(o, "monthly");
		monthly = m == null ? null : new Monthly(text(m, "month"), text(m, "key"), (int) number(m, "progress", 0), (int) number(m, "target", 0), bool(m, "done", false));
		JsonObject n = object(o, "nextUp");
		nextUp = n == null || text(n, "label") == null ? null : new NextUp(text(n, "kind"), text(n, "key"), text(n, "label"), (int) number(n, "remaining", 0), (int) number(n, "target", 0));
		JsonObject cm = object(o, "community");
		JsonObject fuel = object(cm, "fuel");
		community = cm == null ? null : new Community(text(cm, "week"), (int) number(cm, "sparks", 0), (int) number(cm, "target", 0), (int) number(cm, "participants", 0), bool(cm, "joined", false),
			bool(cm, "reached", false), instant(text(cm, "endsAt")), text(cm, "chestTier"), fuel == null ? null : new Fuel((int) number(fuel, "price", 100), (int) number(fuel, "sparks", 50),
			bool(fuel, "used", false), (int) number(fuel, "total", 0)));
		JsonObject settings = object(o, "settings");
		celebrations = settings == null || text(settings, "celebrations") == null ? "full" : text(settings, "celebrations");
		sound = bool(settings, "sound", false);
		reminderOffer = bool(object(o, "offers"), "streakReminder", false);
		streakReminder = bool(settings, "streakReminder", false);
		JsonObject equipped = object(o, "equipped");
		theme = text(equipped, "theme");
		title = text(equipped, "title");
		frame = text(equipped, "frame");
		bitColorKey = text(equipped, "bitColor");
		bitColor = object(o, "bitColor");
		List<Member> rows = new ArrayList<>();
		String me = null;
		for (JsonObject item : objects(leagueBoard, "members"))
		{
			Member row = new Member((int) number(item, "rank", rows.size() + 1), text(item, "name"), number(item, "sparks", 0), bool(item, "isMe", false), bool(item, "isPacer", false),
				text(item, "pacerLabel"));
			rows.add(row);
			if (row.me && row.name != null)
			{
				me = row.name;
			}
		}
		board = Collections.unmodifiableList(rows);
		handle = me;
		challenge = Challenge.parse(object(o, "challenge"));
		friends = Friends.parse(object(o, "friends"), friendsBoard);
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
		return parse(o, null);
	}

	public static RewardsState parse(JsonObject o, JsonObject leagueBoard)
	{
		return parse(o, leagueBoard, null);
	}

	public static RewardsState parse(JsonObject o, JsonObject leagueBoard, JsonObject friendsBoard)
	{
		return new RewardsState(o == null ? new JsonObject() : o, leagueBoard, friendsBoard);
	}

	public int weekMet()
	{
		int met = 0;
		int from = Math.max(0, week.size() - 7);
		for (int i = from; i < week.size(); i++)
		{
			String d = week.get(i);
			if ("met".equals(d) || "frozen".equals(d) || "repaired".equals(d))
			{
				met++;
			}
		}
		return week.isEmpty() ? Math.min(7, streak) : met;
	}

	static Map<String, Integer> counts(JsonObject o)
	{
		Map<String, Integer> out = new LinkedHashMap<>();
		if (o == null)
		{
			return Collections.unmodifiableMap(out);
		}
		for (String key : o.keySet())
		{
			out.put(key, (int) number(o, key, 0));
		}
		return Collections.unmodifiableMap(out);
	}

	static Integer integer(JsonObject o, String key)
	{
		if (o == null || !o.has(key) || o.get(key).isJsonNull() || !o.get(key).isJsonPrimitive())
		{
			return null;
		}
		return (int) number(o, key, 0);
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
		public final boolean welcome;

		Chest(String id, String tier, String source, boolean welcome)
		{
			this.id = id;
			this.tier = tier;
			this.source = source;
			this.welcome = welcome;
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
		public final String board;
		public final int sparks;
		public final Integer promotionLine;
		public final Integer demotionLine;
		public final Season season;

		League(String tier, int rank, String zone, Instant endsAt, int cohortSize, boolean ranked, String board, int sparks, Integer promotionLine, Integer demotionLine, Season season)
		{
			this.board = board;
			this.sparks = sparks;
			this.promotionLine = promotionLine;
			this.demotionLine = demotionLine;
			this.season = season;
			this.tier = tier;
			this.rank = rank;
			this.zone = zone;
			this.endsAt = endsAt;
			this.cohortSize = cohortSize;
			this.ranked = ranked;
		}
	}

	public static final class Season
	{
		public final int number;
		public final int week;
		public final int weeks;

		Season(int number, int week, int weeks)
		{
			this.number = number;
			this.week = week;
			this.weeks = weeks;
		}
	}

	public static final class NextUp
	{
		public final String kind;
		public final String key;
		public final String label;
		public final int remaining;
		public final int target;

		NextUp(String kind, String key, String label, int remaining, int target)
		{
			this.kind = kind;
			this.key = key;
			this.label = label;
			this.remaining = remaining;
			this.target = target;
		}
	}

	public static final class Fuel
	{
		public final int price;
		public final int sparks;
		public final boolean used;
		public final int total;

		Fuel(int price, int sparks, boolean used, int total)
		{
			this.price = price;
			this.sparks = sparks;
			this.used = used;
			this.total = total;
		}
	}

	public static final class Community
	{
		public final String week;
		public final int sparks;
		public final int target;
		public final int participants;
		public final boolean joined;
		public final boolean reached;
		public final Instant endsAt;
		public final String chestTier;
		public final Fuel fuel;

		Community(String week, int sparks, int target, int participants, boolean joined, boolean reached, Instant endsAt, String chestTier, Fuel fuel)
		{
			this.week = week;
			this.sparks = sparks;
			this.target = target;
			this.participants = participants;
			this.joined = joined;
			this.reached = reached;
			this.endsAt = endsAt;
			this.chestTier = chestTier;
			this.fuel = fuel;
		}
	}

	public static final class Member
	{
		public final int rank;
		public final String name;
		public final long sparks;
		public final boolean me;
		public final boolean pacer;
		public final String pacerLabel;

		Member(int rank, String name, long sparks, boolean me, boolean pacer, String pacerLabel)
		{
			this.rank = rank;
			this.name = name == null ? "?" : name;
			this.sparks = sparks;
			this.me = me;
			this.pacer = pacer;
			this.pacerLabel = pacerLabel;
		}
	}

	public static final class Monthly
	{
		public final String month;
		public final String key;
		public final int progress;
		public final int target;
		public final boolean done;

		Monthly(String month, String key, int progress, int target, boolean done)
		{
			this.month = month;
			this.key = key;
			this.progress = progress;
			this.target = target;
			this.done = done;
		}
	}

	public static final class Challenge
	{
		public final boolean available;
		public final String lockedReason;
		public final int cost;
		public final int days;
		public final int back;
		public final Active active;
		public final Last last;

		Challenge(boolean available, String lockedReason, int cost, int days, int back, Active active, Last last)
		{
			this.available = available;
			this.lockedReason = lockedReason;
			this.cost = cost;
			this.days = days;
			this.back = back;
			this.active = active;
			this.last = last;
		}

		static Challenge parse(JsonObject o)
		{
			if (o == null)
			{
				return null;
			}
			int cost = (int) number(o, "cost", 50);
			JsonObject a = object(o, "active");
			Active active = a == null ? null : new Active(text(a, "id"), (int) number(a, "days", 7), (int) number(a, "back", 0), (int) number(a, "cost", cost),
				(int) number(a, "metDays", 0), (int) number(a, "pausedDays", 0), text(a, "today"), instant(text(a, "cancelUntil")));
			JsonObject l = object(o, "last");
			Last last = l == null ? null : new Last(text(l, "id"), (int) number(l, "days", 7), (int) number(l, "back", 0), (int) number(l, "cost", cost), text(l, "status"),
				(int) number(l, "metDays", 0), (int) number(l, "returned", 0));
			List<JsonObject> options = objects(o, "options");
			JsonObject first = options.isEmpty() ? null : options.get(0);
			return new Challenge(bool(o, "available", false), text(o, "lockedReason"), cost, (int) number(first, "days", 7), (int) number(first, "back", 100), active, last);
		}
	}

	public static final class Active
	{
		public final String id;
		public final int days;
		public final int back;
		public final int cost;
		public final int metDays;
		public final int pausedDays;
		public final String today;
		public final Instant cancelUntil;

		Active(String id, int days, int back, int cost, int metDays, int pausedDays, String today, Instant cancelUntil)
		{
			this.id = id;
			this.days = days;
			this.back = back;
			this.cost = cost;
			this.metDays = metDays;
			this.pausedDays = pausedDays;
			this.today = today;
			this.cancelUntil = cancelUntil;
		}
	}

	public static final class Last
	{
		public final String id;
		public final int days;
		public final int back;
		public final int cost;
		public final String status;
		public final int metDays;
		public final int returned;

		Last(String id, int days, int back, int cost, String status, int metDays, int returned)
		{
			this.id = id;
			this.days = days;
			this.back = back;
			this.cost = cost;
			this.status = status;
			this.metDays = metDays;
			this.returned = returned;
		}
	}

	public static final class Friends
	{
		public final int count;
		public final int max;
		public final int requests;
		public final int questInvites;
		public final FriendQuest quest;
		public final List<FriendRow> board;
		public final String inviteFrom;

		Friends(int count, int max, int requests, int questInvites, FriendQuest quest, List<FriendRow> board, String inviteFrom)
		{
			this.count = count;
			this.max = max;
			this.requests = requests;
			this.questInvites = questInvites;
			this.quest = quest;
			this.board = board;
			this.inviteFrom = inviteFrom;
		}

		static Friends parse(JsonObject o, JsonObject full)
		{
			if (o == null)
			{
				return null;
			}
			JsonObject q = object(o, "quest");
			JsonObject friend = object(q, "friend");
			FriendQuest quest = q == null ? null : new FriendQuest(text(q, "id"), text(q, "status"), text(friend, "name"), text(friend, "bitColor"), (int) number(q, "target", 5),
				(int) number(q, "mine", 0), (int) number(q, "theirs", 0), (int) number(q, "daysLeft", 0), text(q, "chestId"));
			List<FriendRow> rows = new ArrayList<>();
			String inviteFrom = null;
			if (full != null && bool(full, "available", false))
			{
				for (JsonObject item : objects(object(full, "board"), "rows"))
				{
					rows.add(new FriendRow(integer(item, "rank"), bool(item, "isMe", false), text(item, "name"), text(item, "bitColor"), integer(item, "weeklySparks")));
				}
				for (JsonObject item : objects(full, "questInvites"))
				{
					String name = text(object(item, "from"), "name");
					if (inviteFrom == null && name != null)
					{
						inviteFrom = name;
					}
				}
			}
			return new Friends((int) number(o, "count", 0), (int) number(o, "max", 50), (int) number(o, "requests", 0), (int) number(o, "questInvites", 0), quest,
				Collections.unmodifiableList(rows), inviteFrom);
		}
	}

	public static final class FriendQuest
	{
		public final String id;
		public final String status;
		public final String friendName;
		public final String friendBitColor;
		public final int target;
		public final int mine;
		public final int theirs;
		public final int daysLeft;
		public final String chestId;

		FriendQuest(String id, String status, String friendName, String friendBitColor, int target, int mine, int theirs, int daysLeft, String chestId)
		{
			this.id = id;
			this.status = status;
			this.friendName = friendName;
			this.friendBitColor = friendBitColor;
			this.target = target;
			this.mine = mine;
			this.theirs = theirs;
			this.daysLeft = daysLeft;
			this.chestId = chestId;
		}
	}

	public static final class FriendRow
	{
		public final Integer rank;
		public final boolean me;
		public final String name;
		public final String bitColor;
		public final Integer weeklySparks;

		FriendRow(Integer rank, boolean me, String name, String bitColor, Integer weeklySparks)
		{
			this.rank = rank;
			this.me = me;
			this.name = name == null ? "?" : name;
			this.bitColor = bitColor;
			this.weeklySparks = weeklySparks;
		}
	}
}
