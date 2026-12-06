package net.runelite.client.plugins.microbot.rewards;

import com.google.gson.JsonObject;
import java.time.Instant;

public final class Celebration
{
	public static final String CHEST_OPEN = "chest_open";

	public final String id;
	public final String kind;
	public final String origin;
	public final int priority;
	public final Instant createdAt;
	public final JsonObject data;
	final boolean local;

	Celebration(String id, String kind, String origin, int priority, Instant createdAt, JsonObject data, boolean local)
	{
		this.id = id;
		this.kind = kind;
		this.origin = origin;
		this.priority = priority;
		this.createdAt = createdAt;
		this.data = data == null ? new JsonObject() : data;
		this.local = local;
	}

	static Celebration parse(JsonObject o)
	{
		String id = RewardsState.text(o, "id");
		String kind = RewardsState.text(o, "kind");
		if (id == null || kind == null)
		{
			return null;
		}
		return new Celebration(id, kind, RewardsState.text(o, "origin"), (int) RewardsState.number(o, "priority", 3), RewardsState.instant(RewardsState.text(o, "createdAt")),
			RewardsState.object(o, "data"), false);
	}

	static Celebration chestOpen(JsonObject chest)
	{
		String id = RewardsState.text(chest, "id");
		return new Celebration("chest:" + (id == null ? "?" : id), CHEST_OPEN, RewardsApi.SOURCE, 0, null, chest, true);
	}

	public String text(String key)
	{
		return RewardsState.text(data, key);
	}

	public long number(String key, long fallback)
	{
		return RewardsState.number(data, key, fallback);
	}

	public boolean flag(String key)
	{
		return RewardsState.bool(data, key, false);
	}

	long seed()
	{
		long h = 1125899906842597L;
		for (int i = 0; i < id.length(); i++)
		{
			h = 31 * h + id.charAt(i);
		}
		return h;
	}
}
