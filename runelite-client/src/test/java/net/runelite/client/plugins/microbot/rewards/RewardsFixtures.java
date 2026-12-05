package net.runelite.client.plugins.microbot.rewards;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

final class RewardsFixtures
{
	private RewardsFixtures()
	{
	}

	static JsonObject json(String text)
	{
		return new JsonParser().parse(text.replace('\'', '"')).getAsJsonObject();
	}

	static JsonObject state(long version, String pending)
	{
		return json("{'enabled': true, 'stateVersion': " + version + ", 'serverNow': '2026-12-04T21:00:00Z', 'tz': 'Europe/Amsterdam',"
			+ "'wallet': {'sparksTotal': 5120, 'prisms': 340},"
			+ "'today': {'day': '2026-12-04', 'sparks': 25, 'goal': 40, 'goalMet': false, 'humanSeen': true, 'surfaces': ['client']},"
			+ "'streak': {'current': 23, 'longest': 41, 'today': 'pending', 'flameTier': 'blaze', 'freezes': 1, 'maxFreezes': 2, 'atRisk': true, 'repair': null, 'nextMilestone': 30, 'week': []},"
			+ "'quests': [{'slot': 1, 'key': 'checkin', 'difficulty': 'easy', 'title': 'Check in on any surface', 'target': 1, 'progress': 1, 'done': true, 'pendingHuman': false, 'chest': {'id': 'ch_12', 'tier': 'wooden', 'opened': false}},"
			+ "{'slot': 2, 'key': 'manual_start', 'difficulty': 'medium', 'title': 'Start a script yourself', 'target': 2, 'progress': 1, 'done': false, 'pendingHuman': false, 'chest': {'id': 'ch_13', 'tier': 'iron', 'opened': false}},"
			+ "{'slot': 3, 'key': 'sparks_50', 'difficulty': 'hard', 'title': 'Earn 50 Sparks', 'target': 50, 'progress': 50, 'done': false, 'pendingHuman': true, 'chest': {'id': 'ch_14', 'tier': 'gold', 'opened': false}}],"
			+ "'chests': [{'id': 'ch_12', 'tier': 'wooden', 'source': 'quest', 'expiresAt': '2026-12-11T00:00:00Z'}],"
			+ "'boosts': [{'kind': 'spark2x', 'endsAt': '2026-12-04T21:12:00Z'}],"
			+ "'league': {'week': '2026-W49', 'tier': 'steel', 'rank': 3, 'zone': 'promote', 'endsAt': '2026-12-07T00:00:00Z', 'cohortSize': 10, 'ranked': true},"
			+ "'monthly': {'month': '2026-12', 'key': 'frost', 'progress': 11, 'target': 25, 'done': false},"
			+ "'settings': {'dailyGoal': 40, 'celebrations': 'full', 'sound': true, 'showNameInLeague': false, 'streakReminder': false, 'tz': 'Europe/Amsterdam'},"
			+ "'equipped': {'frame': null, 'title': null, 'theme': 'theme_neon'},"
			+ "'pendingCelebrations': [" + pending + "]}");
	}

	static String celebration(String id, String kind, String origin, int priority, String createdAt, String data)
	{
		return "{'id': '" + id + "', 'kind': '" + kind + "', 'origin': '" + origin + "', 'priority': " + priority + ", 'createdAt': '" + createdAt + "', 'data': " + data + "}";
	}

	static Celebration parsed(String id, String kind, String origin, int priority, String createdAt, String data)
	{
		return Celebration.parse(json(celebration(id, kind, origin, priority, createdAt, data)));
	}

	static JsonObject chest(String tier, String finalTier, boolean upgraded, String kind, int amount, String rarity)
	{
		return json("{'id': 'ch_" + finalTier + "', 'tier': '" + tier + "', 'finalTier': '" + finalTier + "', 'upgraded': " + upgraded + ", 'reward': {'kind': '" + kind + "', 'amount': "
			+ amount + ", 'itemKey': null, 'rarity': '" + rarity + "'}}");
	}
}
