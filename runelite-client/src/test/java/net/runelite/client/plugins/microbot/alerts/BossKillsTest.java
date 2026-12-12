package net.runelite.client.plugins.microbot.alerts;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;
import net.runelite.api.ChatMessageType;
import net.runelite.client.plugins.chatcommands.ChatCommandsPlugin;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public class BossKillsTest
{
	private static final long ACCOUNT = 42L;

	private final BossKills kills = new BossKills();

	@Test
	public void theCatalogIsEveryHiscoreBossThenGuardiansOfTheRift()
	{
		assertEquals("Abyssal Sire", BossKills.names().get(0));
		assertEquals(BossKills.GUARDIANS_OF_THE_RIFT, BossKills.names().get(BossKills.names().size() - 1));
		assertTrue(BossKills.names().contains("Kree'Arra"));
		assertTrue(BossKills.names().contains("Tombs of Amascut: Expert Mode"));
		for (String name : BossKills.names())
		{
			assertEquals(name, BossKills.name(name));
		}
	}

	@Test
	public void chatNamesMapToTheHiscoreNameLikeChatCommandsDoes()
	{
		assertEquals("Kree'Arra", BossKills.name("Kree'arra"));
		assertEquals("Barrows Chests", BossKills.name("Barrows chest"));
		assertEquals("The Gauntlet", BossKills.name("Gauntlet"));
		assertEquals("The Corrupted Gauntlet", BossKills.name("Corrupted Gauntlet"));
		assertEquals("The Hueycoatl", BossKills.name("Hueycoatl"));
		assertEquals("Lunar Chests", BossKills.name("Lunar Chest"));
		assertEquals("Theatre of Blood: Hard Mode", BossKills.name("Theatre of Blood: Hard Mode"));
		assertEquals("Theatre of Blood: Hard Mode", BossKills.name("theatre of blood hard mode"));
		assertEquals("Chambers of Xeric: Challenge Mode", BossKills.name("Chambers of Xeric Challenge Mode"));
		assertEquals("TzKal-Zuk", BossKills.name("tzkal-zuk"));
		assertNull(BossKills.name("Vorkath (Echo)"));
		assertNull(BossKills.name("Hunter Rumours"));
		assertNull(BossKills.name(""));
	}

	@Test
	public void killCountMessagesAreRead()
	{
		kills.chat(ACCOUNT, "Your Vorkath kill count is: <col=ff0000>1,412</col>.");
		kills.chat(ACCOUNT, "Your Kree'arra kill count is: <col=ff0000>12</col>.");
		kills.chat(ACCOUNT, "Your Barrows chest count is: <col=ff0000>5</col>.");
		kills.chat(ACCOUNT, "Your completed Theatre of Blood: Hard Mode count is: <col=ff0000>3</col>.");
		kills.chat(ACCOUNT, "Your subdued Wintertodt count is: <col=ff0000>40</col>.");
		kills.chat(ACCOUNT, "Amount of rifts you have closed: <col=ff0000>77</col>.");

		Map<String, Integer> expected = new LinkedHashMap<>();
		expected.put("Vorkath", 1412);
		expected.put("Kree'Arra", 12);
		expected.put("Barrows Chests", 5);
		expected.put("Theatre of Blood: Hard Mode", 3);
		expected.put("Wintertodt", 40);
		expected.put("Guardians of the Rift", 77);
		assertEquals(expected, kills.pending(ACCOUNT));
	}

	@Test
	public void otherMessagesAndUnknownActivitiesAreIgnored()
	{
		kills.chat(ACCOUNT, "You have completed <col=ff0000>3</col> rumours for the Hunter Guild.");
		kills.chat(ACCOUNT, "Your Hallowed Sepulchre count is: <col=ff0000>3</col>.");
		kills.chat(ACCOUNT, "Your Vorkath is: <col=ff0000>3</col>.");
		kills.chat(-1, "Your Vorkath kill count is: <col=ff0000>4</col>.");

		assertTrue(kills.pending(ACCOUNT).isEmpty());
	}

	@Test
	public void theFirstSnapshotCarriesEveryKnownCountThenOnlyChangedOnes()
	{
		Map<String, Integer> config = new HashMap<>();
		config.put("vorkath", 400);
		config.put("kree'arra", 12);
		config.put("theatre of blood hard mode", 2);
		kills.seed(ACCOUNT, stored(ACCOUNT, config::get));

		Map<String, Integer> first = kills.pending(ACCOUNT);
		assertEquals(Map.of("Vorkath", 400, "Kree'Arra", 12, "Theatre of Blood: Hard Mode", 2), first);
		kills.sent(ACCOUNT, first);
		assertTrue(kills.pending(ACCOUNT).isEmpty());

		kills.chat(ACCOUNT, "Your Vorkath kill count is: <col=ff0000>401</col>.");
		kills.chat(ACCOUNT, "Your Kree'arra kill count is: <col=ff0000>12</col>.");
		kills.chat(ACCOUNT, "Your Zulrah kill count is: <col=ff0000>1</col>.");

		Map<String, Integer> next = kills.pending(ACCOUNT);
		assertEquals(Map.of("Vorkath", 401, "Zulrah", 1), next);
		kills.sent(ACCOUNT, next);
		assertTrue(kills.pending(ACCOUNT).isEmpty());
	}

	@Test
	public void anUnsentSnapshotIsSentAgain()
	{
		kills.chat(ACCOUNT, "Your Vorkath kill count is: <col=ff0000>401</col>.");
		assertEquals(Map.of("Vorkath", 401), kills.pending(ACCOUNT));
		assertEquals(Map.of("Vorkath", 401), kills.pending(ACCOUNT));
	}

	@Test
	public void seedingKeepsCountsReadFromChatAndRunsOncePerAccount()
	{
		kills.chat(ACCOUNT, "Your Vorkath kill count is: <col=ff0000>401</col>.");
		kills.seed(ACCOUNT, stored(ACCOUNT, key -> 5));
		Map<String, Integer> pending = kills.pending(ACCOUNT);
		assertEquals(Integer.valueOf(401), pending.get("Vorkath"));
		assertEquals(Integer.valueOf(5), pending.get("Zulrah"));
		kills.sent(ACCOUNT, pending);

		kills.seed(ACCOUNT, stored(ACCOUNT, key -> 9));
		assertTrue(kills.pending(ACCOUNT).isEmpty());
	}

	@Test
	public void anotherAccountStartsOverWithEveryCount()
	{
		kills.seed(ACCOUNT, stored(ACCOUNT, key -> "vorkath".equals(key) ? 400 : null));
		kills.sent(ACCOUNT, kills.pending(ACCOUNT));

		kills.seed(7L, stored(7L, key -> "zulrah".equals(key) ? 9 : null));

		assertTrue(kills.pending(ACCOUNT).isEmpty());
		assertEquals(Map.of("Zulrah", 9), kills.pending(7L));
	}

	@Test
	public void countsOutsideTheContractRangeAreDropped()
	{
		kills.record(ACCOUNT, "Vorkath", -1);
		kills.record(ACCOUNT, "Zulrah", BossKills.MAX_KC + 1);
		kills.record(ACCOUNT, "vorkath", 3);

		assertEquals(Map.of("Vorkath", 3), kills.pending(ACCOUNT));
	}

	@Test
	public void readsTheSameChatTypesAsChatCommands()
	{
		assertTrue(BossKills.readsChat(ChatMessageType.GAMEMESSAGE));
		assertTrue(BossKills.readsChat(ChatMessageType.SPAM));
		assertFalse(BossKills.readsChat(ChatMessageType.PUBLICCHAT));
	}

	@Test
	public void seedingWaitsForTheProfileOfThisAccountAndSkipsZeroCounts()
	{
		Map<String, Integer> config = new HashMap<>();
		config.put("vorkath", 400);
		config.put("zulrah", 0);

		kills.seed(ACCOUNT, stored(7L, config::get));
		assertTrue(kills.pending(ACCOUNT).isEmpty());

		kills.seed(ACCOUNT, stored(ACCOUNT, config::get));
		assertEquals(Map.of("Vorkath", 400), kills.pending(ACCOUNT));
	}

	@Test
	public void theCopiedPatternsAndNamesMatchChatCommands() throws Exception
	{
		assertEquals(((Pattern) upstream("KILLCOUNT_PATTERN")).pattern(), BossKills.KILLCOUNT_PATTERN.pattern());
		assertEquals(((Pattern) upstream("KILLCOUNT_PATTERN")).flags(), BossKills.KILLCOUNT_PATTERN.flags());
		assertEquals(((Pattern) upstream("GUARDIANS_OF_THE_RIFT_PATTERN")).pattern(), BossKills.GUARDIANS_OF_THE_RIFT_PATTERN.pattern());
		assertEquals(((Pattern) upstream("GUARDIANS_OF_THE_RIFT_PATTERN")).flags(), BossKills.GUARDIANS_OF_THE_RIFT_PATTERN.flags());
		assertEquals(upstream("KILLCOUNT_RENAMES"), BossKills.KILLCOUNT_RENAMES);
		Method longBossName = ChatCommandsPlugin.class.getDeclaredMethod("longBossName", String.class);
		longBossName.setAccessible(true);
		for (String name : BossKills.names())
		{
			assertEquals(name, ((String) longBossName.invoke(null, name)).toLowerCase(), BossKills.longName(name).toLowerCase());
		}
	}

	private static Object upstream(String field) throws Exception
	{
		Field f = ChatCommandsPlugin.class.getDeclaredField(field);
		f.setAccessible(true);
		return f.get(null);
	}

	private static BossKills.Stored stored(long owner, Function<String, Integer> config)
	{
		return new BossKills.Stored()
		{
			@Override
			public boolean holds(long accountHash)
			{
				return accountHash == owner;
			}

			@Override
			public Integer killcount(String key)
			{
				return config.apply(key);
			}
		};
	}
}
