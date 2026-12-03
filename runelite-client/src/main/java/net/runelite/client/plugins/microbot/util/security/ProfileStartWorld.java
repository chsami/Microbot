package net.runelite.client.plugins.microbot.util.security;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import javax.annotation.Nullable;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.RuneLiteProperties;
import net.runelite.client.config.ConfigProfile;
import net.runelite.client.config.ProfileManager;
import net.runelite.client.game.WorldClient;
import net.runelite.http.api.worlds.World;
import net.runelite.http.api.worlds.WorldResult;
import net.runelite.http.api.worlds.WorldType;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;

/**
 * Starts the client on a world that suits the launched {@code --profile}. Jagex's jav_config picks the start world
 * (often a members world, where an F2P login is refused), and the game reads it before any plugin runs.
 * Any doubt keeps Jagex's world.
 */
@Slf4j
public final class ProfileStartWorld
{
	// RuneLite's backup jav_config names it with runelite.worldparam; Jagex's own config does not
	private static final String DEFAULT_WORLD_PARAM = "12";
	private static final Pattern JAGEX_WORLD_ADDRESS = Pattern.compile("oldschool\\d+\\.runescape\\.com");
	private static final int MAX_PLAYER_COUNT = 1950;
	private static final int RANDOM_MEMBERS = -1;
	private static final int RANDOM_F2P = -2;

	private ProfileStartWorld()
	{
	}

	/**
	 * Rewrites the start world in the loaded jav_config. Never throws: any failure keeps Jagex's world.
	 *
	 * @param profileName the {@code --profile} launch argument, or null
	 */
	public static void apply(OkHttpClient okHttpClient, @Nullable String profileName, @Nullable String javConfigUrl,
		Map<String, String> classLoaderProperties, Map<String, String> appletProperties)
	{
		apply(okHttpClient, profileName, javConfigUrl, classLoaderProperties, appletProperties, ProfileManager.profilesFile());
	}

	// the profiles file is a parameter so tests need no real home folder
	static void apply(OkHttpClient okHttpClient, @Nullable String profileName, @Nullable String javConfigUrl,
		Map<String, String> classLoaderProperties, Map<String, String> appletProperties, File profilesFile)
	{
		try
		{
			if (!enabled(profileName, javConfigUrl))
			{
				return;
			}
			ConfigProfile profile = findProfile(profilesFile, profileName);
			if (profile == null)
			{
				log.info("Start world: no saved profile matches the launch profile, keeping Jagex's world");
				return;
			}

			OkHttpClient quick = okHttpClient.newBuilder().callTimeout(3, TimeUnit.SECONDS).build();
			WorldResult worlds = new WorldClient(quick, HttpUrl.get(RuneLiteProperties.getApiBase())).lookupWorlds();
			if (worlds == null || worlds.getWorlds() == null)
			{
				log.info("Start world: no world list, keeping Jagex's world");
				return;
			}

			int jagexWorld = parseWorld(appletProperties.get(worldParam(classLoaderProperties)));
			World chosen = choose(profile.getSelectedWorld(), membership(profile, System.currentTimeMillis()), jagexWorld,
				worlds.getWorlds(), new Random());
			if (chosen != null && rewrite(classLoaderProperties, appletProperties, chosen))
			{
				log.info("Start world {} for the launch profile (Jagex offered {})", chosen.getId(), jagexWorld);
			}
		}
		catch (Exception | LinkageError e)
		{
			// the class only: a message can carry the user's folder path
			log.warn("Start world: could not apply the launch profile's world, keeping Jagex's world ({})", e.getClass().getSimpleName());
		}
	}

	/** Only a {@code --profile} launch on the default jav_config; a custom (seasonal, beta) jav_config is left alone. */
	static boolean enabled(@Nullable String profileName, @Nullable String javConfigUrl)
	{
		return profileName != null
			&& !Boolean.getBoolean("microbot.keepJagexStartWorld")
			&& Objects.equals(RuneLiteProperties.getJavConfig(), javConfigUrl);
	}

	/**
	 * @param selectedWorld the profile's choice: a world id, -1 random members, -2 random F2P, or null for none
	 * @param isMember the profile's recorded membership, or null when no login has recorded it yet
	 * @return the world to start on, or null to keep Jagex's
	 */
	@Nullable
	static World choose(@Nullable Integer selectedWorld, @Nullable Boolean isMember, int jagexWorldId, List<World> worlds, Random random)
	{
		if (selectedWorld == null && isMember == null)
		{
			return null;
		}
		World jagexWorld = find(worlds, jagexWorldId);
		// seasonal, beta, PvP and other special start worlds come from a deliberate launch; never move off them
		if (jagexWorld == null || !isOrdinary(jagexWorld))
		{
			return null;
		}

		// a recorded F2P account is refused on every members world, whatever the profile saved
		boolean f2pOnly = Boolean.FALSE.equals(isMember);
		if (selectedWorld != null && selectedWorld > 300)
		{
			World target = find(worlds, selectedWorld);
			if (target != null && isOrdinary(target) && isOpen(target) && !(f2pOnly && isMembers(target)))
			{
				return target.getId() != jagexWorldId ? target : null;
			}
		}

		boolean wantMembers;
		if (f2pOnly || Objects.equals(selectedWorld, RANDOM_F2P))
		{
			wantMembers = false;
		}
		else if (Objects.equals(selectedWorld, RANDOM_MEMBERS))
		{
			wantMembers = true;
		}
		else if (selectedWorld == null)
		{
			wantMembers = isMember;
		}
		else
		{
			return null;
		}
		if (isMembers(jagexWorld) == wantMembers)
		{
			return null;
		}

		List<World> pool = worlds.stream()
			.filter(ProfileStartWorld::isOrdinary)
			.filter(w -> isMembers(w) == wantMembers)
			.filter(ProfileStartWorld::isOpen)
			.collect(Collectors.toList());
		return pool.isEmpty() ? null : pool.get(random.nextInt(pool.size()));
	}

	static boolean rewrite(Map<String, String> classLoaderProperties, Map<String, String> appletProperties, World world)
	{
		// the address comes from a web API and becomes the game's codebase: only ever a Jagex game host
		if (world.getAddress() == null || !JAGEX_WORLD_ADDRESS.matcher(world.getAddress()).matches())
		{
			return false;
		}
		String codebase = "http://" + world.getAddress() + "/";
		String worldParam = worldParam(classLoaderProperties);
		classLoaderProperties.put("codebase", codebase);
		appletProperties.put(worldParam, Integer.toString(world.getId()));
		return true;
	}

	/** Read-only and unlocked: the ProfileManager lock is for writers (the launcher or another client may hold it), and a torn read just keeps Jagex's world. */
	@Nullable
	static ConfigProfile findProfile(File profiles, String name) throws IOException
	{
		if (!profiles.isFile())
		{
			return null;
		}
		try (Reader reader = Files.newBufferedReader(profiles.toPath(), StandardCharsets.UTF_8))
		{
			JsonElement list = new JsonParser().parse(reader).getAsJsonObject().get("profiles");
			// static launch-time path with no injector, so ProfileManager's injected Gson is not available
			ConfigProfile[] all = new Gson().fromJson(list, ConfigProfile[].class);
			return all == null ? null : Arrays.stream(all)
				.filter(p -> p != null && name.equals(p.getName()) && !p.isInternal())
				.findFirst().orElse(null);
		}
	}

	/** Null until a login has recorded it, so a new profile is never guessed to be F2P. */
	@Nullable
	static Boolean membership(ConfigProfile profile, long now)
	{
		boolean member = MembershipRecorder.isMember(profile, now);
		return member || profile.getMemberExpireDaysTimeStemp() > 0 ? member : null;
	}

	private static String worldParam(Map<String, String> classLoaderProperties)
	{
		String param = classLoaderProperties.get("runelite.worldparam");
		return param == null || param.isEmpty() ? DEFAULT_WORLD_PARAM : param;
	}

	private static int parseWorld(@Nullable String value)
	{
		try
		{
			return value == null ? -1 : Integer.parseInt(value.trim());
		}
		catch (NumberFormatException e)
		{
			return -1;
		}
	}

	@Nullable
	private static World find(List<World> worlds, int id)
	{
		return worlds.stream().filter(w -> w.getId() == id).findFirst().orElse(null);
	}

	private static boolean isMembers(World world)
	{
		return world.getTypes() != null && world.getTypes().contains(WorldType.MEMBERS);
	}

	// same test RuneLite's WorldSupplier uses for a safe start world: plain F2P or plain members
	private static boolean isOrdinary(World world)
	{
		return world.getTypes() == null || world.getTypes().isEmpty() || EnumSet.of(WorldType.MEMBERS).equals(world.getTypes());
	}

	// online (a negative count means offline) and under the player cap
	private static boolean isOpen(World world)
	{
		return world.getPlayers() >= 0 && world.getPlayers() < MAX_PLAYER_COUNT;
	}
}
