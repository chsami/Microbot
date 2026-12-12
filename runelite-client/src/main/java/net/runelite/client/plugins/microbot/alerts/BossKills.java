package net.runelite.client.plugins.microbot.alerts;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import net.runelite.api.ChatMessageType;
import net.runelite.client.hiscore.HiscoreSkill;
import net.runelite.client.hiscore.HiscoreSkillType;
import net.runelite.client.plugins.chatcommands.ChatCommandsPlugin;

final class BossKills
{
	static final String GUARDIANS_OF_THE_RIFT = "Guardians of the Rift";
	static final int MAX_KC = 100_000_000;

	private static final List<String> NAMES;
	private static final Map<String, String> BY_KEY = new HashMap<>();

	static
	{
		List<String> names = new ArrayList<>();
		for (HiscoreSkill skill : HiscoreSkill.values())
		{
			if (skill.getType() == HiscoreSkillType.BOSS)
			{
				names.add(skill.getName());
			}
		}
		names.add(GUARDIANS_OF_THE_RIFT);
		NAMES = Collections.unmodifiableList(names);
		for (String name : NAMES)
		{
			BY_KEY.putIfAbsent(plainKey(name), name);
			BY_KEY.putIfAbsent(key(name), name);
		}
	}

	private long accountHash = -1;
	private boolean seeded;
	private boolean firstSent;
	private final Map<String, Integer> known = new LinkedHashMap<>();
	private final Map<String, Integer> sent = new HashMap<>();

	static List<String> names()
	{
		return NAMES;
	}

	static String name(String raw)
	{
		if (raw == null || raw.isBlank())
		{
			return null;
		}
		String renamed = ChatCommandsPlugin.KILLCOUNT_RENAMES.getOrDefault(raw.trim(), raw.trim());
		String name = BY_KEY.get(plainKey(renamed));
		return name != null ? name : BY_KEY.get(key(renamed));
	}

	static String configKey(String name)
	{
		return key(name);
	}

	private static String key(String name)
	{
		return plainKey(ChatCommandsPlugin.longBossName(name));
	}

	private static String plainKey(String name)
	{
		return name.replace(":", "").trim().toLowerCase(Locale.ROOT);
	}

	static boolean readsChat(ChatMessageType type)
	{
		return type == ChatMessageType.GAMEMESSAGE || type == ChatMessageType.SPAM || type == ChatMessageType.TRADE
			|| type == ChatMessageType.FRIENDSCHATNOTIFICATION;
	}

	synchronized void seed(long accountHash, Function<String, Integer> config)
	{
		account(accountHash);
		if (seeded || accountHash == -1)
		{
			return;
		}
		seeded = true;
		for (String name : NAMES)
		{
			Integer kc = config.apply(configKey(name));
			if (kc == null)
			{
				kc = config.apply(plainKey(name));
			}
			if (kc != null && valid(kc))
			{
				known.putIfAbsent(name, kc);
			}
		}
	}

	synchronized void chat(long accountHash, String message)
	{
		if (message == null || accountHash == -1)
		{
			return;
		}
		Matcher matcher = ChatCommandsPlugin.KILLCOUNT_PATTERN.matcher(message);
		if (matcher.find())
		{
			String pre = matcher.group("pre");
			String post = matcher.group("post");
			if ((pre != null && !pre.isEmpty()) || (post != null && !post.isEmpty()))
			{
				record(accountHash, matcher.group("boss"), parse(matcher.group("kc")));
			}
			return;
		}
		matcher = ChatCommandsPlugin.GUARDIANS_OF_THE_RIFT_PATTERN.matcher(message);
		if (matcher.find())
		{
			record(accountHash, GUARDIANS_OF_THE_RIFT, parse(matcher.group(1)));
		}
	}

	synchronized void record(long accountHash, String raw, int kc)
	{
		if (accountHash == -1 || !valid(kc))
		{
			return;
		}
		String name = name(raw);
		if (name == null)
		{
			return;
		}
		account(accountHash);
		known.put(name, kc);
	}

	synchronized Map<String, Integer> pending(long accountHash)
	{
		Map<String, Integer> out = new LinkedHashMap<>();
		if (accountHash == -1 || accountHash != this.accountHash)
		{
			return out;
		}
		for (Map.Entry<String, Integer> entry : known.entrySet())
		{
			if (!firstSent || !entry.getValue().equals(sent.get(entry.getKey())))
			{
				out.put(entry.getKey(), entry.getValue());
			}
		}
		return out;
	}

	synchronized void sent(long accountHash, Map<String, Integer> bosses)
	{
		if (accountHash == -1 || accountHash != this.accountHash)
		{
			return;
		}
		sent.putAll(bosses);
		firstSent = true;
	}

	private void account(long accountHash)
	{
		if (accountHash != this.accountHash)
		{
			this.accountHash = accountHash;
			seeded = false;
			firstSent = false;
			known.clear();
			sent.clear();
		}
	}

	private static boolean valid(int kc)
	{
		return kc >= 0 && kc <= MAX_KC;
	}

	private static int parse(String digits)
	{
		try
		{
			return Integer.parseInt(digits.replace(",", ""));
		}
		catch (NumberFormatException e)
		{
			return -1;
		}
	}
}
