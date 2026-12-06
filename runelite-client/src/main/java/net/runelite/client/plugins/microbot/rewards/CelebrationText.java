package net.runelite.client.plugins.microbot.rewards;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Month;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class CelebrationText
{
	static final String PLACE = "client";
	static final LocalTime REMINDER_AT = LocalTime.of(20, 0);
	static final String[] BADGES = {"snowfall", "ember", "thaw", "bloom", "sprout", "sunburst", "tide", "harvest", "gale", "lantern", "ash", "frost"};

	private CelebrationText()
	{
	}

	static String casino(String key, String... pairs)
	{
		JsonElement e = RewardsTokens.get().at("casino", "copy", "strings", key);
		return fill(e != null && e.isJsonPrimitive() ? e.getAsString() : null, pairs);
	}

	static String casinoIn(String group, String key, String... pairs)
	{
		JsonElement e = RewardsTokens.get().at("casino", "copy", "strings", group, key);
		return fill(e != null && e.isJsonPrimitive() ? e.getAsString() : null, pairs);
	}

	static String plural(String key, long n, String... pairs)
	{
		String form = n == 1 ? "one" : "other";
		String[] all = new String[pairs.length + 4];
		System.arraycopy(pairs, 0, all, 0, pairs.length);
		all[pairs.length] = "n";
		all[pairs.length + 1] = String.valueOf(n);
		all[pairs.length + 2] = "k";
		all[pairs.length + 3] = String.valueOf(n);
		return casinoIn(key, form, all);
	}

	private static String fill(String template, String... pairs)
	{
		if (template == null)
		{
			return "";
		}
		String out = template;
		for (int i = 0; i + 1 < pairs.length; i += 2)
		{
			out = out.replace("{" + pairs[i] + "}", pairs[i + 1] == null ? "" : pairs[i + 1]);
		}
		return out;
	}

	static String time(LocalTime time)
	{
		return DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(Locale.getDefault()).format(time);
	}

	static String reminderTime()
	{
		return casino("reminderTime", "time", time(REMINDER_AT));
	}

	static String repairDeadline(Instant until)
	{
		if (until == null)
		{
			return "";
		}
		LocalDateTime last = LocalDateTime.ofInstant(until, ZoneId.systemDefault()).minusMinutes(1);
		String day = last.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.getDefault());
		return casino("repairDeadline", "day", day, "time", time(last.toLocalTime()));
	}

	static String cancelUntil(Instant until)
	{
		if (until == null)
		{
			return "";
		}
		LocalDateTime last = LocalDateTime.ofInstant(until, ZoneId.systemDefault()).minusMinutes(1);
		String day = last.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.getDefault());
		return casino("challengeCancelUntil", "day", day, "time", time(last.toLocalTime()));
	}

	static String challengeProgress(RewardsState.Active a)
	{
		return casino("challengeProgress", "met", String.valueOf(Math.min(a.metDays, a.days)), "days", String.valueOf(a.days));
	}

	static String challengeTooltip(RewardsState.Active a, Instant now)
	{
		List<String> lines = new ArrayList<>();
		lines.add(challengeProgress(a));
		lines.add(casinoIn("challengeToday", "met".equals(a.today) ? "met" : "pending"));
		if (a.pausedDays > 0)
		{
			lines.add(plural("challengePaused", a.pausedDays));
		}
		lines.add(casino("challengeBack", "back", String.valueOf(a.back)));
		if (a.cancelUntil != null && (now == null || now.isBefore(a.cancelUntil)))
		{
			lines.add(cancelUntil(a.cancelUntil));
		}
		return String.join("<br>", lines);
	}

	static boolean challengeDone(RewardsState.Last last)
	{
		return "completed".equals(last.status);
	}

	static String challengeLastTitle(RewardsState.Last last)
	{
		return casino(challengeDone(last) ? "challengeDoneTitle" : "challengeEndedTitle");
	}

	static String challengeLastSub(RewardsState.Last last)
	{
		String days = String.valueOf(last.days);
		String met = String.valueOf(Math.min(last.metDays, last.days));
		switch (last.status == null ? "" : last.status)
		{
			case "completed":
				return casino("challengeDoneSub", "days", days, "back", String.valueOf(last.back));
			case "cancelled":
				return casino("challengeCancelledSub", "cost", String.valueOf(last.cost));
			case "stopped":
				return casino("challengeStoppedSub", "met", met, "days", days);
			case "ended_admin":
				return casino("challengeAdminSub");
			default:
				return casino("challengeEndedSub", "met", met, "days", days, "cost", String.valueOf(last.cost));
		}
	}

	static String challengeDoneSub(Celebration c)
	{
		JsonObject ch = RewardsState.object(c.data, "challenge");
		long days = RewardsState.number(ch, "days", 7);
		return casino("challengeDoneSub", "days", String.valueOf(days), "back", String.valueOf(c.number("amount", 0)));
	}

	static String challengeLostLine(Celebration c)
	{
		JsonObject ch = RewardsState.object(c.data, "challenge");
		if (ch == null)
		{
			return null;
		}
		long days = RewardsState.number(ch, "days", 7);
		return casino("challengeLostLine", "met", String.valueOf(Math.min(days, RewardsState.number(ch, "metDays", 0))), "days", String.valueOf(days));
	}

	static String friendQuestLine(RewardsState.FriendQuest q)
	{
		String name = q.friendName == null ? "your friend" : q.friendName;
		String mine = String.valueOf(Math.min(q.mine, q.target));
		String target = String.valueOf(q.target);
		switch (q.status == null ? "" : q.status)
		{
			case "invited":
				return casino("friendQuestInviteSent", "name", name);
			case "done":
				return casino("friendQuestDoneTitle");
			case "ended":
				return casino("friendQuestEnded");
			case "expired":
				return casino("friendQuestExpired", "mine", mine, "target", target);
			default:
				return casino("friendQuestRow", "mine", mine, "target", target, "name", name);
		}
	}

	static String friendQuestTooltip(RewardsState.FriendQuest q)
	{
		if (!"active".equals(q.status))
		{
			return null;
		}
		String name = q.friendName == null ? "your friend" : q.friendName;
		return casino("friendQuestProgress", "mine", String.valueOf(Math.min(q.mine, q.target)), "target", String.valueOf(q.target), "name", name,
			"theirs", String.valueOf(Math.min(q.theirs, q.target))) + "<br>" + plural("friendQuestDaysLeft", Math.max(0, q.daysLeft));
	}

	static String more(int count)
	{
		return plural("moreRewards", count, "place", casinoIn("moreRewardsPlace", PLACE));
	}

	static String atRiskToast(RewardsState s)
	{
		String sub = s.goalMet || s.sparksToGoal() <= 0 ? casino("atRiskBotsOnly") : casino("atRiskToastSub", "k", String.valueOf(s.sparksToGoal()));
		return casino("atRiskToastTitle", "n", String.valueOf(s.streak)) + " · " + sub;
	}

	static String atRiskLine(RewardsState s)
	{
		if (s.goalMet && !s.humanSeen)
		{
			return casino("atRiskBotsOnly");
		}
		return casino("atRiskChip", "k", String.valueOf(s.sparksToGoal()));
	}

	static String selfHint()
	{
		return casinoIn("selfHint", PLACE);
	}

	static String freezeShort(RewardsState s)
	{
		return casino("freezeShort", "k", String.valueOf(s.freezes), "max", String.valueOf(Math.max(1, s.maxFreezes)));
	}

	static String freezeTooltip(RewardsState s)
	{
		return casino("freezeTooltip", "k", String.valueOf(s.freezes), "max", String.valueOf(Math.max(1, s.maxFreezes)));
	}

	static JsonObject milestone(int days)
	{
		JsonElement list = RewardsTokens.get().at("casino", "milestones", "list");
		if (list != null && list.isJsonArray())
		{
			for (JsonElement e : list.getAsJsonArray())
			{
				JsonObject row = e.getAsJsonObject();
				if (row.get("days").getAsInt() == days)
				{
					return row;
				}
			}
		}
		JsonElement after = RewardsTokens.get().at("casino", "milestones", "after365");
		if (days > 365 && after != null && after.isJsonObject())
		{
			int every = after.getAsJsonObject().get("every").getAsInt();
			if (every > 0 && days % every == 0)
			{
				return after.getAsJsonObject();
			}
		}
		return null;
	}

	static String milestoneChest(int days)
	{
		JsonObject row = milestone(days);
		return row == null ? null : RewardsState.text(row, "chest");
	}

	static String milestoneShort(int days)
	{
		JsonObject row = milestone(days);
		return row == null ? null : RewardsState.text(row, "short");
	}

	static String milestonePill(int days)
	{
		JsonObject row = milestone(days);
		return row == null ? null : RewardsState.text(row, "pill");
	}

	static String milestoneNext(Integer next)
	{
		String reward = next == null ? null : milestoneShort(next);
		return reward == null ? null : casino("milestoneNext", "next", String.valueOf(next), "reward", reward);
	}

	static String milestoneTiny(Integer next)
	{
		String chest = next == null ? null : milestoneChest(next);
		return chest == null ? null : casino("milestoneNextTiny", "Tier", pretty(chest), "next", String.valueOf(next));
	}

	static boolean welcome(JsonObject chest)
	{
		return RewardsState.bool(chest, "welcome", false);
	}

	static String finalTier(JsonObject chest)
	{
		String f = RewardsState.text(chest, "finalTier");
		return f == null ? RewardsState.text(chest, "tier") : f;
	}

	static boolean upgraded(JsonObject chest)
	{
		String from = RewardsState.text(chest, "tier");
		String to = finalTier(chest);
		return !welcome(chest) && RewardsState.bool(chest, "upgraded", false) && from != null && !from.equals(to);
	}

	static String chestTitle(JsonObject chest)
	{
		return welcome(chest) ? casino("welcomeChest") : casino("chestTitle", "Tier", pretty(finalTier(chest)));
	}

	static String chestResult(JsonObject chest)
	{
		if (welcome(chest))
		{
			return casino("chestResultWelcome");
		}
		String tier = pretty(finalTier(chest));
		if (upgraded(chest))
		{
			return casino("chestResultUpgraded", "Tier", tier, "From", pretty(RewardsState.text(chest, "tier")));
		}
		return casino("chestResult", "Tier", tier, "Rarity", pretty(rarity(chest)));
	}

	static String rarity(JsonObject chest)
	{
		JsonObject reward = RewardsState.object(chest, "reward");
		String r = reward == null ? null : RewardsState.text(reward, "rarity");
		return r == null ? "common" : r;
	}

	static String rewardPill(JsonObject chest)
	{
		JsonObject reward = RewardsState.object(chest, "reward");
		if (reward == null)
		{
			return casino("rarityReward", "Rarity", pretty(rarity(chest)));
		}
		String kind = RewardsState.text(reward, "kind");
		String n = String.valueOf(RewardsState.number(reward, "amount", 0));
		if ("cosmetic".equals(kind))
		{
			return casinoIn("rewardPill", "cosmetic", "Item", itemName(RewardsState.text(reward, "itemKey")));
		}
		if ("boost".equals(kind) || "freeze".equals(kind) || "prisms".equals(kind))
		{
			return casinoIn("rewardPill", kind, "n", n);
		}
		return casino("rarityReward", "Rarity", pretty(rarity(chest)));
	}

	static long bonusPrisms(JsonObject chest)
	{
		JsonObject reward = RewardsState.object(chest, "reward");
		return reward == null ? 0 : RewardsState.number(reward, "bonusPrisms", 0);
	}

	static String chestNote(JsonObject chest)
	{
		long bonus = bonusPrisms(chest);
		return rewardPill(chest) + (bonus > 0 ? " · " + casino("chestBonus", "n", String.valueOf(bonus)) : "") + " · " + chestResult(chest);
	}

	static String freeLine()
	{
		return casino("freeLine");
	}

	static String oddsHint()
	{
		return casino("oddsLink") + " in the Rewards panel · " + casino("freeLine");
	}

	static String itemName(String key)
	{
		if (key == null || key.isEmpty())
		{
			return "";
		}
		if (key.startsWith("title_"))
		{
			return titleName(key);
		}
		return pretty(key);
	}

	static String titleName(String key)
	{
		if (key == null || key.isEmpty())
		{
			return null;
		}
		JsonElement name = RewardsTokens.get().at("casino", "copy", "strings", "titleNames", key);
		if (name != null && name.isJsonPrimitive())
		{
			return name.getAsString();
		}
		return key.startsWith("title_") ? key.substring("title_".length()) : key;
	}

	static String monthBadge(String key)
	{
		if (key == null || !key.startsWith("title_month_") && !key.startsWith("frame_month_"))
		{
			return null;
		}
		return key.substring(key.indexOf("month_") + 6).replace("_holder", "");
	}

	static boolean shopTitle(String key)
	{
		return "title_rookie".equals(key) || "title_collector".equals(key);
	}

	static String sourceLine(Map<String, Integer> bySource)
	{
		StringBuilder b = new StringBuilder();
		for (String key : new String[]{"loader", "client", "emulator", "dashboard", "automation", "system"})
		{
			Integer v = bySource.get(key);
			if (v != null && v > 0)
			{
				b.append(b.length() == 0 ? "" : " · ").append(casinoIn("sourceNames", key)).append(' ').append(v);
			}
		}
		return b.length() == 0 ? null : b.toString();
	}

	static List<String> capLines(Map<String, Integer> capsLeft)
	{
		List<String> out = new ArrayList<>();
		for (String key : new String[]{"human", "emulator", "automation", "mouse", "encounter"})
		{
			Integer v = capsLeft.get(key);
			if (v != null && v > 0)
			{
				out.add(casino("capLine", "source", casinoIn("capNames", key), "n", String.valueOf(v)));
			}
		}
		return out;
	}

	static long boostMinutes(Celebration c)
	{
		Instant ends = RewardsState.instant(c.text("endsAt"));
		Instant made = c.createdAt == null ? Instant.now() : c.createdAt;
		return ends == null ? 15 : Math.max(1, Math.round((ends.getEpochSecond() - made.getEpochSecond()) / 60.0));
	}

	static List<String[]> weekRows(Celebration c)
	{
		List<String[]> rows = new ArrayList<>();
		rows.add(new String[]{"Final rank", "#" + c.number("rank", 0)});
		rows.add(new String[]{"Sparks", String.format(Locale.ENGLISH, "%,d", c.number("sparks", 0))});
		if (c.data.has("daysMet"))
		{
			rows.add(new String[]{"Days met", c.number("daysMet", 0) + " / 7"});
		}
		if (c.data.has("chestsOpened"))
		{
			rows.add(new String[]{"Chests opened", String.valueOf(c.number("chestsOpened", 0))});
		}
		return rows;
	}

	static String weekRecap(Celebration c)
	{
		if (!c.data.has("daysMet") && !c.data.has("chestsOpened"))
		{
			return null;
		}
		long days = c.number("daysMet", 0);
		long chests = c.number("chestsOpened", 0);
		StringBuilder b = new StringBuilder();
		b.append(days == 1 ? "1 day met" : days + " days met");
		b.append(" · ").append(chests == 1 ? "1 chest" : chests + " chests");
		JsonObject best = RewardsState.object(c.data, "bestDay");
		if (best != null && RewardsState.number(best, "sparks", 0) > 0)
		{
			b.append(" · best day ").append(RewardsState.number(best, "sparks", 0)).append(" Sparks");
		}
		return b.toString();
	}

	static String week(String week)
	{
		if (week == null || !week.contains("-W"))
		{
			return null;
		}
		return "week " + week.substring(week.indexOf("-W") + 2).replaceFirst("^0", "");
	}

	static List<String[]> recapRows(Celebration c)
	{
		List<String[]> rows = new ArrayList<>();
		String month = c.text("month");
		rows.add(new String[]{"Days met", c.number("daysMet", 0) + " / " + daysIn(month)});
		rows.add(new String[]{"Sparks", String.format(Locale.ENGLISH, "%,d", c.number("sparks", 0))});
		rows.add(new String[]{"Longest streak", c.number("longestStreak", 0) + " days"});
		rows.add(new String[]{"Daily quests", String.valueOf(c.number("quests", 0))});
		JsonObject badge = RewardsState.object(c.data, "badge");
		String key = badge == null ? c.text("key") : RewardsState.text(badge, "key");
		boolean done = badge == null ? c.data.has("badge") && c.flag("badge") : RewardsState.bool(badge, "done", false);
		rows.add(new String[]{"Badge", done && key != null ? pretty(key) : "-"});
		return rows;
	}

	static int daysIn(String month)
	{
		try
		{
			return YearMonth.parse(month).lengthOfMonth();
		}
		catch (RuntimeException e)
		{
			return 30;
		}
	}

	static String nextMonthName(String month)
	{
		try
		{
			return YearMonth.parse(month).plusMonths(1).getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH);
		}
		catch (RuntimeException e)
		{
			return "the new month";
		}
	}

	static String questTitle(Celebration c, RewardsState state)
	{
		if (state == null)
		{
			return null;
		}
		long slot = c.number("slot", -1);
		for (RewardsState.Quest q : state.quests)
		{
			if (q.slot == slot && q.title != null)
			{
				return q.title;
			}
		}
		return null;
	}

	static String reason(String reason)
	{
		String base = reason == null ? "" : reason.split("[:.]", 2)[0];
		switch (base)
		{
			case "streak_milestone":
			case "milestone":
				return casinoIn("prismReasons", "milestone");
			case "chest":
				return casinoIn("prismReasons", "chest");
			case "league":
			case "league_result":
				return casinoIn("prismReasons", "league");
			case "achievement":
			case "achievement_tier":
				return casinoIn("prismReasons", "achievement");
			case "monthly":
			case "monthly_badge":
				return "Monthly challenge";
			case "admin":
				return casinoIn("prismReasons", "admin");
			case "welcome":
				return casinoIn("prismReasons", "welcome");
			case "challenge":
				return casinoIn("prismReasons", "challenge");
			default:
				return casino("unknown");
		}
	}

	static List<String> oddsLines(JsonObject odds)
	{
		List<String> out = new ArrayList<>();
		if (odds == null)
		{
			return out;
		}
		JsonArray tiers = odds.has("tiers") && odds.get("tiers").isJsonArray() ? odds.getAsJsonArray("tiers") : new JsonArray();
		for (JsonElement t : tiers)
		{
			if (!t.isJsonObject())
			{
				continue;
			}
			JsonObject tier = t.getAsJsonObject();
			out.add("#" + casino("chestTitle", "Tier", pretty(RewardsState.text(tier, "tier"))));
			for (JsonObject row : RewardsState.objects(tier, "rows"))
			{
				out.add(casino("oddsRow", "reward", oddsReward(row), "pct", pct(row)));
			}
		}
		JsonObject crit = RewardsState.object(odds, "crit");
		if (crit != null)
		{
			out.add(casino("oddsUpgrade", "normal", number(crit, "normal"), "boosted", number(crit, "boosted")));
		}
		if (RewardsState.object(odds, "welcome") != null)
		{
			out.add(casino("oddsWelcome"));
		}
		if (odds.has("freezeFullPrisms"))
		{
			out.add(casino("oddsFreezeFull"));
		}
		return out;
	}

	private static String oddsReward(JsonObject row)
	{
		String kind = RewardsState.text(row, "kind");
		String n = number(row, "amount");
		long bonus = RewardsState.number(row, "bonusPrisms", 0);
		String extra = bonus > 0 ? " · " + casino("chestBonus", "n", String.valueOf(bonus)) : "";
		if ("cosmetic".equals(kind))
		{
			List<String> names = new ArrayList<>();
			for (JsonElement r : row.has("rarities") && row.get("rarities").isJsonArray() ? row.getAsJsonArray("rarities") : new JsonArray())
			{
				names.add(r.getAsString());
			}
			return casino("oddsCosmetic", "rarities", String.join(" or ", names));
		}
		if ("boost".equals(kind) || "freeze".equals(kind) || "prisms".equals(kind))
		{
			return casinoIn("rewardPill", kind, "n", n) + extra;
		}
		return pretty(kind);
	}

	private static String pct(JsonObject row)
	{
		return number(row, "pct");
	}

	private static String number(JsonObject o, String key)
	{
		JsonElement e = o == null ? null : o.get(key);
		if (e == null || e.isJsonNull())
		{
			return "0";
		}
		double v = e.getAsDouble();
		return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(v);
	}

	static String pretty(String key)
	{
		if (key == null || key.isEmpty())
		{
			return "";
		}
		String text = key.replaceFirst("^(frame|title|theme|powerup)_", "").replace('_', ' ').replace('.', ' ').trim();
		if (text.isEmpty())
		{
			return "";
		}
		return Character.toUpperCase(text.charAt(0)) + text.substring(1);
	}

	static String roman(int n)
	{
		String[] numerals = {"I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
		return n >= 1 && n <= numerals.length ? numerals[n - 1] : String.valueOf(n);
	}

	static String monthName(String month)
	{
		try
		{
			int m = Integer.parseInt(month.substring(5, 7));
			return Month.of(m).getDisplayName(TextStyle.FULL, Locale.ENGLISH);
		}
		catch (RuntimeException e)
		{
			return "Monthly";
		}
	}

	static String seasonLine(Celebration c, RewardsState state)
	{
		JsonObject end = RewardsState.object(c.data, "seasonEnd");
		if (end != null)
		{
			return "Season " + (RewardsState.number(end, "season", 0) + 1) + " starts you in " + pretty(RewardsState.text(end, "startTier")) + ".";
		}
		RewardsState.Season season = state == null || state.league == null ? null : state.league.season;
		if (season != null)
		{
			return "Season " + season.number + " \u00B7 week " + season.week + " of " + season.weeks;
		}
		return null;
	}

	static int monthIndex(String month)
	{
		try
		{
			return Integer.parseInt(month.substring(5, 7)) - 1;
		}
		catch (RuntimeException e)
		{
			return 0;
		}
	}
}
