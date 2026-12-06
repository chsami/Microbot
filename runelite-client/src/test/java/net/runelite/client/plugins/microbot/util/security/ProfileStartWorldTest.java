package net.runelite.client.plugins.microbot.util.security;

import java.io.File;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Response;
import okhttp3.ResponseBody;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import net.runelite.client.RuneLiteProperties;
import net.runelite.client.config.ConfigProfile;
import net.runelite.http.api.worlds.World;
import net.runelite.http.api.worlds.WorldType;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ProfileStartWorldTest
{
	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	private static final long NOW = 1700000000000L;
	private static final long DAY = 24L * 60 * 60 * 1000;

	private static final World F2P_301 = world(301, EnumSet.noneOf(WorldType.class));
	private static final World F2P_451 = world(451, EnumSet.noneOf(WorldType.class));
	private static final World MEMBERS_519 = world(519, EnumSet.of(WorldType.MEMBERS));
	private static final World MEMBERS_360 = world(360, EnumSet.of(WorldType.MEMBERS));
	private static final World PVP_F2P = world(325, EnumSet.of(WorldType.PVP));
	private static final World SEASONAL = world(445, EnumSet.of(WorldType.MEMBERS, WorldType.SEASONAL));
	private static final List<World> WORLDS = Arrays.asList(F2P_301, F2P_451, MEMBERS_519, MEMBERS_360, PVP_F2P, SEASONAL);

	@Test
	public void randomF2pProfileOnAMembersStartWorldMovesToAnOrdinaryF2pWorld()
	{
		assertOrdinaryF2p(ProfileStartWorld.choose(-2, null, 519, WORLDS, new Random(1)));
	}

	@Test
	public void randomF2pProfileOnAnF2pStartWorldStays()
	{
		assertNull(ProfileStartWorld.choose(-2, false, 301, WORLDS, new Random(1)));
	}

	@Test
	public void randomMembersProfileOnAnF2pStartWorldMovesToMembers()
	{
		World chosen = ProfileStartWorld.choose(-1, true, 301, WORLDS, new Random(1));
		assertTrue(chosen == MEMBERS_519 || chosen == MEMBERS_360);
	}

	@Test
	public void specificWorldIsUsedUnlessAlreadyOnIt()
	{
		assertEquals(F2P_451, ProfileStartWorld.choose(451, null, 519, WORLDS, new Random(1)));
		assertEquals(MEMBERS_360, ProfileStartWorld.choose(360, null, 301, WORLDS, new Random(1)));
		assertNull(ProfileStartWorld.choose(519, true, 519, WORLDS, new Random(1)));
	}

	@Test
	public void savedSpecialWorldIsNotUsedAtLaunch()
	{
		// the saved PvP / seasonal world is skipped; the F2P profile falls back to an ordinary F2P world
		assertOrdinaryF2p(ProfileStartWorld.choose(325, false, 519, WORLDS, new Random(1)));
		assertOrdinaryF2p(ProfileStartWorld.choose(445, false, 519, WORLDS, new Random(1)));
		// a members profile already on an ordinary members world keeps Jagex's world
		assertNull(ProfileStartWorld.choose(445, true, 519, WORLDS, new Random(1)));
	}

	@Test
	public void savedWorldThatIsOfflineOrFullIsNotUsed()
	{
		for (int players : new int[] {-1, 2000})
		{
			World saved = World.builder().id(451).types(EnumSet.noneOf(WorldType.class)).players(players)
				.address("oldschool151.runescape.com").build();
			List<World> worlds = Arrays.asList(F2P_301, saved, MEMBERS_519);
			// unknown membership keeps Jagex's world; a recorded F2P account falls back to an online F2P world
			assertNull(ProfileStartWorld.choose(451, null, 519, worlds, new Random(1)));
			assertEquals(F2P_301, ProfileStartWorld.choose(451, false, 519, worlds, new Random(1)));
		}
	}

	@Test
	public void specificWorldMissingFromTheListKeepsJagexWorld()
	{
		assertNull(ProfileStartWorld.choose(999, null, 519, WORLDS, new Random(1)));
	}

	@Test
	public void noChoiceFollowsRecordedMembership()
	{
		assertOrdinaryF2p(ProfileStartWorld.choose(null, false, 519, WORLDS, new Random(1)));
		assertNull(ProfileStartWorld.choose(null, true, 519, WORLDS, new Random(1)));
	}

	@Test
	public void noChoiceAndUnknownMembershipKeepsJagexWorld()
	{
		assertNull(ProfileStartWorld.choose(null, null, 519, WORLDS, new Random(1)));
	}

	@Test
	public void recordedF2pNeverGetsASavedMembersWorld()
	{
		assertOrdinaryF2p(ProfileStartWorld.choose(360, false, 519, WORLDS, new Random(1)));
		assertNull(ProfileStartWorld.choose(360, false, 301, WORLDS, new Random(1)));
	}

	@Test
	public void recordedF2pNeverGetsRandomMembers()
	{
		assertOrdinaryF2p(ProfileStartWorld.choose(-1, false, 519, WORLDS, new Random(1)));
		assertNull(ProfileStartWorld.choose(-1, false, 301, WORLDS, new Random(1)));
	}

	@Test
	public void recordedF2pLeavesAMembersJagexWorldEvenWithAMissingSavedWorld()
	{
		assertOrdinaryF2p(ProfileStartWorld.choose(999, false, 519, WORLDS, new Random(1)));
	}

	@Test
	public void unknownMembershipKeepsASavedMembersWorld()
	{
		assertEquals(MEMBERS_360, ProfileStartWorld.choose(360, null, 301, WORLDS, new Random(1)));
		World chosen = ProfileStartWorld.choose(-1, null, 301, WORLDS, new Random(1));
		assertTrue(chosen == MEMBERS_519 || chosen == MEMBERS_360);
	}

	@Test
	public void specialStartWorldIsNeverMoved()
	{
		assertNull(ProfileStartWorld.choose(-2, false, 445, WORLDS, new Random(1)));
		assertNull(ProfileStartWorld.choose(-2, false, 325, WORLDS, new Random(1)));
	}

	@Test
	public void unknownStartWorldIsNeverMoved()
	{
		assertNull(ProfileStartWorld.choose(-2, false, 1234, WORLDS, new Random(1)));
	}

	@Test
	public void noOrdinaryWorldOfTheWantedKindKeepsJagexWorld()
	{
		assertNull(ProfileStartWorld.choose(-2, false, 519, Arrays.asList(MEMBERS_519, PVP_F2P), new Random(1)));
	}

	@Test
	public void membershipIsUnknownUntilALoginRecordsIt()
	{
		assertNull(ProfileStartWorld.membership(profile(false, 0, 0), NOW));
		assertEquals(Boolean.FALSE, ProfileStartWorld.membership(profile(false, 0, NOW), NOW));
		assertEquals(Boolean.TRUE, ProfileStartWorld.membership(profile(true, 0, 0), NOW));
	}

	@Test
	public void recordedMembershipRunsOut()
	{
		assertEquals(Boolean.TRUE, ProfileStartWorld.membership(profile(true, 5, NOW), NOW + 4 * DAY));
		assertEquals(Boolean.FALSE, ProfileStartWorld.membership(profile(true, 5, NOW), NOW + 6 * DAY));
		// a member recorded with no credit days (Bond or grandfathered) stays a member
		assertEquals(Boolean.TRUE, ProfileStartWorld.membership(profile(true, 0, NOW), NOW + 6 * DAY));
	}

	@Test
	public void rewriteChangesOnlyCodebaseAndWorldParam()
	{
		Map<String, String> classLoader = new HashMap<>();
		classLoader.put("codebase", "http://oldschool219.runescape.com/");
		classLoader.put("initial_jar", "gamepack.jar");
		Map<String, String> applet = new HashMap<>();
		applet.put("12", "519");
		applet.put("25", "242");

		assertTrue(ProfileStartWorld.rewrite(classLoader, applet, F2P_451));

		assertEquals("http://oldschool151.runescape.com/", classLoader.get("codebase"));
		assertEquals("gamepack.jar", classLoader.get("initial_jar"));
		assertEquals("451", applet.get("12"));
		assertEquals("242", applet.get("25"));
		assertEquals(2, applet.size());
	}

	@Test
	public void rewriteRefusesAWorldOffJagexsHosts()
	{
		Map<String, String> classLoader = new HashMap<>();
		classLoader.put("codebase", "http://oldschool219.runescape.com/");
		Map<String, String> applet = new HashMap<>();
		applet.put("12", "519");

		for (String address : Arrays.asList("evil.example.com", "oldschool1.runescape.com.evil.example", "oldschool1.runescape.com/x", ""))
		{
			World bad = World.builder().id(451).types(EnumSet.noneOf(WorldType.class)).address(address).build();
			assertFalse(address, ProfileStartWorld.rewrite(classLoader, applet, bad));
		}
		assertFalse(ProfileStartWorld.rewrite(classLoader, applet, World.builder().id(451).build()));

		assertEquals("http://oldschool219.runescape.com/", classLoader.get("codebase"));
		assertEquals("519", applet.get("12"));
	}

	@Test
	public void findsTheLaunchedProfileByNameNotTheActiveOne() throws Exception
	{
		File profiles = folder.newFile("profiles.json");
		Files.write(profiles.toPath(), ("{\"profiles\":["
			+ "{\"id\":1,\"name\":\"user\",\"isMember\":true,\"selectedWorld\":-1,\"active\":true},"
			+ "{\"id\":2,\"name\":\"other\",\"isMember\":false,\"selectedWorld\":-2,\"memberExpireDaysTimeStemp\":5},"
			+ "{\"id\":3,\"name\":\"$rsprofile\",\"isMember\":false}]}").getBytes(StandardCharsets.UTF_8));

		ConfigProfile found = ProfileStartWorld.findProfile(profiles, "other");
		assertNotNull(found);
		assertEquals(Integer.valueOf(-2), found.getSelectedWorld());
		assertEquals(5L, found.getMemberExpireDaysTimeStemp());
		assertNull(ProfileStartWorld.findProfile(profiles, "$rsprofile"));
		assertNull(ProfileStartWorld.findProfile(profiles, "nobody"));
		assertNull(ProfileStartWorld.findProfile(new File(folder.getRoot(), "missing.json"), "other"));
	}

	@Test
	public void aDamagedProfilesFileGivesNoProfileOrAnExceptionApplyCatches() throws Exception
	{
		for (String content : Arrays.asList("not json {{", "[1,2,3]", "{\"profiles\":[{\"id\":1,\"name\":\"other\",\"selectedWorld\":\"x\"}]}"))
		{
			File profiles = folder.newFile();
			Files.write(profiles.toPath(), content.getBytes(StandardCharsets.UTF_8));
			try
			{
				assertNull(content, ProfileStartWorld.findProfile(profiles, "other"));
			}
			catch (java.io.IOException | RuntimeException e)
			{
				// apply() catches exactly these and keeps Jagex's world
			}
		}
	}

	@Test
	public void onlyRunsForAProfileOnTheDefaultJavConfig()
	{
		String javConfig = RuneLiteProperties.getJavConfig();
		assertNotNull(javConfig);
		assertTrue(ProfileStartWorld.enabled("user", javConfig));
		assertFalse(ProfileStartWorld.enabled(null, javConfig));
		assertFalse(ProfileStartWorld.enabled("user", "https://example.test/jav_config.ws"));
		assertFalse(ProfileStartWorld.enabled("user", null));
	}

	@Test
	public void optOutPropertyKeepsJagexWorld()
	{
		System.setProperty("microbot.keepJagexStartWorld", "true");
		try
		{
			assertFalse(ProfileStartWorld.enabled("user", RuneLiteProperties.getJavConfig()));
		}
		finally
		{
			System.clearProperty("microbot.keepJagexStartWorld");
		}
	}

	private static final String WORLD_LIST = "{\"worlds\":["
		+ "{\"id\":519,\"types\":[\"MEMBERS\"],\"address\":\"oldschool219.runescape.com\",\"players\":100},"
		+ "{\"id\":301,\"types\":[],\"address\":\"oldschool1.runescape.com\",\"players\":100},"
		+ "{\"id\":360,\"types\":[\"MEMBERS\"],\"address\":\"oldschool60.runescape.com\",\"players\":100},"
		+ "{\"id\":325,\"types\":[\"PVP\"],\"address\":\"oldschool25.runescape.com\",\"players\":100}]}";

	private File profilesWith(String profileJson) throws Exception
	{
		File profiles = folder.newFile();
		Files.write(profiles.toPath(), ("{\"profiles\":[" + profileJson + "]}").getBytes(StandardCharsets.UTF_8));
		return profiles;
	}

	private static OkHttpClient worldListClient(AtomicInteger calls, boolean fail)
	{
		return new OkHttpClient.Builder().addInterceptor(chain ->
		{
			calls.incrementAndGet();
			if (fail)
			{
				throw new IOException("offline");
			}
			return new Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
				.body(ResponseBody.create(MediaType.get("application/json"), WORLD_LIST)).build();
		}).build();
	}

	private static Map<String, String> jagexCodebase()
	{
		Map<String, String> m = new HashMap<>();
		m.put("codebase", "http://oldschool219.runescape.com/");
		return m;
	}

	private static Map<String, String> jagexApplet()
	{
		Map<String, String> m = new HashMap<>();
		m.put("12", "519");
		return m;
	}

	@Test
	public void applyMovesARecordedF2pProfileOffAMembersStartWorld() throws Exception
	{
		File profiles = profilesWith("{\"id\":1,\"name\":\"alt\",\"isMember\":false,\"memberExpireDaysTimeStemp\":" + System.currentTimeMillis() + "}");
		Map<String, String> classLoader = jagexCodebase();
		Map<String, String> applet = jagexApplet();

		ProfileStartWorld.apply(worldListClient(new AtomicInteger(), false), "alt", RuneLiteProperties.getJavConfig(), classLoader, applet, profiles);

		assertEquals("301", applet.get("12"));
		assertEquals("http://oldschool1.runescape.com/", classLoader.get("codebase"));
	}

	@Test
	public void applyUsesARecordedMembersProfilesSavedMembersWorld() throws Exception
	{
		File profiles = profilesWith("{\"id\":1,\"name\":\"main\",\"isMember\":true,\"selectedWorld\":360}");
		Map<String, String> classLoader = jagexCodebase();
		Map<String, String> applet = jagexApplet();
		classLoader.put("codebase", "http://oldschool1.runescape.com/");
		applet.put("12", "301");

		ProfileStartWorld.apply(worldListClient(new AtomicInteger(), false), "main", RuneLiteProperties.getJavConfig(), classLoader, applet, profiles);

		assertEquals("360", applet.get("12"));
		assertEquals("http://oldschool60.runescape.com/", classLoader.get("codebase"));
	}

	@Test
	public void applyKeepsJagexWorldWhenTheWorldListFails() throws Exception
	{
		File profiles = profilesWith("{\"id\":1,\"name\":\"alt\",\"isMember\":false,\"memberExpireDaysTimeStemp\":" + System.currentTimeMillis() + "}");
		Map<String, String> classLoader = jagexCodebase();
		Map<String, String> applet = jagexApplet();

		ProfileStartWorld.apply(worldListClient(new AtomicInteger(), true), "alt", RuneLiteProperties.getJavConfig(), classLoader, applet, profiles);

		assertEquals(jagexCodebase(), classLoader);
		assertEquals(jagexApplet(), applet);
	}

	@Test
	public void applyDoesNothingWithTheOptOutProperty() throws Exception
	{
		File profiles = profilesWith("{\"id\":1,\"name\":\"alt\",\"isMember\":false,\"memberExpireDaysTimeStemp\":" + System.currentTimeMillis() + "}");
		Map<String, String> classLoader = jagexCodebase();
		Map<String, String> applet = jagexApplet();
		AtomicInteger calls = new AtomicInteger();

		System.setProperty("microbot.keepJagexStartWorld", "true");
		try
		{
			ProfileStartWorld.apply(worldListClient(calls, false), "alt", RuneLiteProperties.getJavConfig(), classLoader, applet, profiles);
		}
		finally
		{
			System.clearProperty("microbot.keepJagexStartWorld");
		}

		assertEquals(0, calls.get());
		assertEquals(jagexCodebase(), classLoader);
		assertEquals(jagexApplet(), applet);
	}

	private static void assertOrdinaryF2p(World chosen)
	{
		assertNotNull(chosen);
		assertTrue(chosen == F2P_301 || chosen == F2P_451);
	}

	private static ConfigProfile profile(boolean member, long days, long recordedAt)
	{
		ConfigProfile profile = new com.google.gson.Gson().fromJson("{\"id\":1,\"name\":\"user\"}", ConfigProfile.class);
		profile.setMember(member);
		profile.setMemberExpireDays(days);
		profile.setMemberExpireDaysTimeStemp(recordedAt);
		return profile;
	}

	private static World world(int id, EnumSet<WorldType> types)
	{
		return World.builder()
			.id(id)
			.types(types)
			.players(100)
			.address("oldschool" + (id - 300) + ".runescape.com")
			.build();
	}
}
