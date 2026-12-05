package net.runelite.client.plugins.microbot.rewards;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.LinkedHashSet;
import java.util.Set;

final class GameEffects
{
	static final int FIREWORKS = 199;
	static final int BIG_FIREWORKS = 1388;
	static final int SPOTANIM_KEY = 0x5245;

	private GameEffects()
	{
	}

	static int[] sounds(RewardsTokens tokens, Celebration c)
	{
		String key = OsrsScene.kindKey(c);
		JsonElement moment = tokens.at("osrs", "sound", "byMoment", key);
		if (moment == null)
		{
			moment = tokens.at("osrs", "sound", "byMoment", c.kind);
		}
		Set<Integer> ids = new LinkedHashSet<>();
		if (moment != null && moment.isJsonObject() && moment.getAsJsonObject().has("sfx"))
		{
			for (JsonElement name : moment.getAsJsonObject().getAsJsonArray("sfx"))
			{
				JsonElement id = tokens.at("osrs", "sound", "effects", name.getAsString());
				if (id instanceof JsonArray)
				{
					id.getAsJsonArray().forEach(e -> ids.add(e.getAsInt()));
				}
				else if (id != null && id.isJsonPrimitive())
				{
					ids.add(id.getAsInt());
				}
			}
		}
		if (OsrsScene.size(tokens, c) == OsrsScene.Size.BIG)
		{
			JsonElement fanfare = tokens.at("osrs", "sound", "effects", "fanfare");
			JsonElement firework = tokens.at("osrs", "sound", "effects", "firework");
			if (fanfare != null && ("league_result:promoted".equals(key) || "league_result:champion".equals(key)))
			{
				ids.add(fanfare.getAsInt());
			}
			else if (firework != null)
			{
				ids.add(firework.getAsInt());
			}
		}
		return ids.stream().mapToInt(Integer::intValue).toArray();
	}

	static int spotanim(RewardsTokens tokens, Celebration c)
	{
		if (OsrsScene.size(tokens, c) != OsrsScene.Size.BIG)
		{
			return -1;
		}
		String key = OsrsScene.kindKey(c);
		if ("league_result:champion".equals(key) || "streak_milestone".equals(c.kind) && c.number("days", 0) >= 365)
		{
			return BIG_FIREWORKS;
		}
		return FIREWORKS;
	}

	static boolean hasChat(RewardsTokens tokens, Celebration c)
	{
		JsonElement chat = tokens.at("osrs", "chat");
		return chat instanceof JsonObject && chat.getAsJsonObject().has(c.kind);
	}
}
