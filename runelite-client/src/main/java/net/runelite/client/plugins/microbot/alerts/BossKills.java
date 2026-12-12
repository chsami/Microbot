package net.runelite.client.plugins.microbot.alerts;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.runelite.api.ChatMessageType;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.RuneScapeProfile;
import net.runelite.client.hiscore.HiscoreSkill;
import net.runelite.client.hiscore.HiscoreSkillType;

final class BossKills
{
	static final Pattern KILLCOUNT_PATTERN = Pattern.compile("Your (?<pre>completion count for |subdued |completed )?(?:<col=[0-9a-f]{6}>)?(?<boss>.+?)(?:</col>)? (?<post>(?:(?:kill|harvest|lap|completion|success|Total Ticket) )?(?:count )?)is: ?(?:<col=[0-9a-f]{6}>|@.+?@)(?<kc>[0-9,]+)</col>");
	static final Pattern GUARDIANS_OF_THE_RIFT_PATTERN = Pattern.compile("Amount of Rifts you have closed: <col=ff0000>([0-9,]+)</col>\\.", Pattern.CASE_INSENSITIVE);
	static final Map<String, String> KILLCOUNT_RENAMES = Map.of("Barrows chest", "Barrows Chests");
	static final Map<String, String> LONG_NAMES = Map.of(
		"Chambers of Xeric: Challenge Mode", "Chambers of Xeric Challenge Mode",
		"Lunar Chests", "Lunar Chest",
		"The Gauntlet", "Gauntlet",
		"The Corrupted Gauntlet", "Corrupted Gauntlet",
		"The Hueycoatl", "Hueycoatl",
		"The Leviathan", "Leviathan",
		"The Whisperer", "Whisperer",
		"Theatre of Blood: Hard Mode", "Theatre of Blood Hard Mode",
		"The Fractured Archive", "Fractured Archive",
		"Tombs of Amascut: Expert Mode", "Tombs of Amascut Expert Mode");
	static final String GUARDIANS_OF_THE_RIFT = "Guardians of the Rift";
	static final String DOOM_OF_MOKHAIOTL = "Doom of Mokhaiotl";
	static final int MAX_KC = 100_000_000;

	private static final List<String> NAMES;
	private static final Map<String, String> BY_KEY = new HashMap<>();

	interface Stored
	{
		boolean holds(long accountHash);

		Integer killcount(String key);
	}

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
		String renamed = KILLCOUNT_RENAMES.getOrDefault(raw.trim(), raw.trim());
		String name = BY_KEY.get(plainKey(renamed));
		return name != null ? name : BY_KEY.get(key(renamed));
	}

	static String longName(String name)
	{
		return LONG_NAMES.getOrDefault(name, name);
	}

	static String configKey(String name)
	{
		return key(name);
	}

	static Stored stored(ConfigManager config)
	{
		return new Stored()
		{
			@Override
			public boolean holds(long accountHash)
			{
				String profile = config.getRSProfileKey();
				if (profile == null)
				{
					return false;
				}
				for (RuneScapeProfile p : config.getRSProfiles())
				{
					if (profile.equals(p.getKey()))
					{
						return p.getAccountHash() == accountHash;
					}
				}
				return false;
			}

			@Override
			public Integer killcount(String key)
			{
				try
				{
					return config.getRSProfileConfiguration(AccountSnapshots.KILLCOUNT_GROUP, key, int.class);
				}
				catch (RuntimeException e)
				{
					return null;
				}
			}
		};
	}

	private static String key(String name)
	{
		return plainKey(longName(name));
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

	synchronized void seed(long accountHash, Stored stored)
	{
		if (accountHash == -1 || stored == null)
		{
			return;
		}
		account(accountHash);
		if (seeded || !stored.holds(accountHash))
		{
			return;
		}
		seeded = true;
		for (String name : NAMES)
		{
			Integer kc = stored.killcount(configKey(name));
			if (kc == null)
			{
				kc = stored.killcount(plainKey(name));
			}
			if (kc != null && kc > 0 && valid(kc))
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
		Matcher matcher = KILLCOUNT_PATTERN.matcher(message);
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
		matcher = GUARDIANS_OF_THE_RIFT_PATTERN.matcher(message);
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
