package net.runelite.client.plugins.microbot.rewards;

import com.google.gson.JsonObject;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.Month;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.Locale;

final class CelebrationText
{
	private static final DateTimeFormatter LOCAL_TIME = DateTimeFormatter.ofPattern("EEE HH:mm", Locale.ENGLISH);

	private CelebrationText()
	{
	}

	static String title(Celebration c, RewardsState state)
	{
		switch (c.kind)
		{
			case "daily_goal":
				return "Daily goal met";
			case "streak_extended":
				return c.number("to", 0) + "-day streak!";
			case "streak_milestone":
				return c.number("days", 0) + "-day streak!";
			case "quest_complete":
			{
				String title = questTitle(c, state);
				return title == null ? "Quest complete" : title;
			}
			case Celebration.CHEST_OPEN:
				return reward(c.data);
			case "chest_ready":
				return "A chest is ready";
			case "achievement_tier":
			{
				String title = c.text("title");
				return (title == null ? pretty(c.text("family")) : title) + " " + roman((int) c.number("tier", 1));
			}
			case "league_result":
				return leagueTitle(c);
			case "prism_rain":
				return "+" + c.number("amount", 0) + " Prisms";
			case "freeze_used":
				return "Streak saved!";
			case "streak_lost":
				return "Your " + c.number("lost", 0) + "-day streak ended";
			case "streak_repaired":
				return "Streak repaired";
			case "boost_started":
				return "Spark Boost · 2x";
			case "monthly_badge":
				return monthName(c.text("month")) + " badge";
			default:
				return "Reward";
		}
	}

	static String subtitle(Celebration c, RewardsState state)
	{
		switch (c.kind)
		{
			case "daily_goal":
				return c.number("sparks", 0) + "/" + c.number("goal", 0) + " Sparks today";
			case "streak_extended":
				return c.flag("tierChanged") ? "Your flame grew to " + pretty(c.text("flameTier")) : "Come back tomorrow to keep it burning";
			case "streak_milestone":
				return c.text("chestId") != null ? "Milestone chest waiting in the Rewards panel" : "Milestone reached";
			case "quest_complete":
				return c.flag("allDone") ? "All 3 done · " + pretty(c.text("chestTier")) + " chest in the panel" : pretty(c.text("chestTier")) + " chest waiting in the Rewards panel";
			case Celebration.CHEST_OPEN:
			{
				JsonObject chest = c.data;
				JsonObject reward = RewardsState.object(chest, "reward");
				String rarity = reward == null ? null : RewardsState.text(reward, "rarity");
				String tier = RewardsState.text(chest, "finalTier");
				boolean upgraded = RewardsState.bool(chest, "upgraded", false);
				String from = RewardsState.text(chest, "tier");
				return (rarity == null ? "" : pretty(rarity) + " · ") + pretty(tier == null ? from : tier) + " chest"
					+ (upgraded && from != null && !from.equals(tier) ? " · upgraded from " + pretty(from) + "!" : upgraded ? " · upgraded!" : "");
			}
			case "achievement_tier":
				return "+" + c.number("prisms", 0) + " Prisms";
			case "league_result":
				return leagueSubtitle(c);
			case "prism_rain":
				return reason(c.text("reason"));
			case "freeze_used":
				long left = c.number("freezesLeft", 0);
				return c.number("streak", 0) + "-day streak kept · " + (left == 1 ? "1 freeze left" : left + " freezes left");
			case "streak_lost":
			{
				Instant until = RewardsState.instant(c.text("repairUntil"));
				return until == null ? "Start a new one today" : "Repair it in the Rewards panel by " + LOCAL_TIME.format(LocalDateTime.ofInstant(until, ZoneId.systemDefault()));
			}
			case "streak_repaired":
				return c.number("streak", 0) + " days and still burning";
			case "boost_started":
			{
				Instant ends = RewardsState.instant(c.text("endsAt"));
				Instant made = c.createdAt == null ? Instant.now() : c.createdAt;
				long minutes = ends == null ? 15 : Math.max(1, Math.round((ends.getEpochSecond() - made.getEpochSecond()) / 60.0));
				return "What you do yourself counts double for " + minutes + " min";
			}
			case "monthly_badge":
				return pretty(c.text("key")) + " challenge complete";
			default:
				return "";
		}
	}

	static String toast(Celebration c, RewardsState state)
	{
		String sub = subtitle(c, state);
		return sub == null || sub.isEmpty() ? title(c, state) : title(c, state) + " · " + sub;
	}

	static String more(int count)
	{
		return "+" + count + " more reward" + (count == 1 ? "" : "s") + " · open the Rewards panel";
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

	static String reward(JsonObject chest)
	{
		JsonObject reward = RewardsState.object(chest, "reward");
		if (reward == null)
		{
			return "Chest opened";
		}
		String kind = RewardsState.text(reward, "kind");
		long amount = RewardsState.number(reward, "amount", 0);
		if ("prisms".equals(kind))
		{
			return "+" + amount + " Prisms";
		}
		long bonus = RewardsState.number(reward, "bonusPrisms", 0);
		String extra = bonus > 0 ? " + " + bonus + " Prisms" : "";
		if ("boost".equals(kind))
		{
			return "Spark Boost · " + amount + " min" + extra;
		}
		if ("freeze".equals(kind))
		{
			return (amount > 1 ? amount + " Streak Freezes" : "Streak Freeze") + extra;
		}
		if ("cosmetic".equals(kind))
		{
			String item = RewardsState.text(reward, "itemKey");
			String type = item == null || item.indexOf('_') < 0 ? null : item.substring(0, item.indexOf('_'));
			String label = "frame".equals(type) ? "New frame: " : "title".equals(type) ? "New title: " : "theme".equals(type) ? "New theme: " : "New: ";
			return label + pretty(item);
		}
		return "Chest opened";
	}

	private static String leagueTitle(Celebration c)
	{
		String result = c.text("result");
		String tier = pretty(c.text("tier"));
		String next = pretty(c.text("newTier"));
		if ("champion".equals(result))
		{
			return "Champion of the " + tier + " League!";
		}
		if ("promoted".equals(result))
		{
			return "Promoted to the " + next + " League!";
		}
		if ("demoted".equals(result))
		{
			return "Moved to the " + next + " League";
		}
		if ("unranked".equals(result))
		{
			return "Not ranked this week";
		}
		return "You stayed in the " + tier + " League";
	}

	private static String leagueSubtitle(Celebration c)
	{
		String result = c.text("result");
		long prisms = c.number("prisms", 0);
		String paid = prisms > 0 ? " · +" + prisms + " Prisms" : "";
		if ("demoted".equals(result) || "stayed".equals(result))
		{
			return "Finished #" + c.number("rank", 0) + paid + " · Win it back this week";
		}
		if ("unranked".equals(result))
		{
			return "Earn Sparks yourself to join a league";
		}
		return "Finished #" + c.number("rank", 0) + paid;
	}

	static boolean bigLeague(Celebration c)
	{
		String result = c.text("result");
		return "promoted".equals(result) || "champion".equals(result);
	}

	static String reason(String reason)
	{
		String base = reason == null ? "" : reason.split("[:.]", 2)[0];
		switch (base)
		{
			case "streak_milestone":
				return "Streak milestone";
			case "chest":
				return "From a chest";
			case "league":
			case "league_result":
				return "League reward";
			case "achievement":
			case "achievement_tier":
				return "Achievement reward";
			case "monthly":
			case "monthly_badge":
				return "Monthly challenge";
			case "admin":
				return "From the Microbot team";
			case "welcome":
				return "Welcome gift";
			default:
				return "Reward";
		}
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

	static String rarityOfChestTier(String tier)
	{
		if (tier == null)
		{
			return "common";
		}
		switch (tier)
		{
			case "iron":
				return "uncommon";
			case "gold":
				return "rare";
			case "prismatic":
				return "epic";
			default:
				return "common";
		}
	}
}
