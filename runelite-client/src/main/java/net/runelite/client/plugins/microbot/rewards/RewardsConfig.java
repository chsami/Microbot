package net.runelite.client.plugins.microbot.rewards;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;

@ConfigGroup(RewardsConfig.GROUP)
public interface RewardsConfig extends Config
{
	String GROUP = "microbotrewards";
	String ENABLED = "rewardsEnabled";
	String CELEBRATIONS = "rewardsCelebrations";
	String OVERLAY = "rewardsOverlay";
	String SOUND = "rewardsSound";
	String KILL_SWITCH = "microbot.rewards";

	enum Celebrations
	{
		FULL("full", "Full"),
		REDUCED("reduced", "Reduced"),
		OFF("off", "Off");

		final String wire;
		private final String label;

		Celebrations(String wire, String label)
		{
			this.wire = wire;
			this.label = label;
		}

		@Override
		public String toString()
		{
			return label;
		}

		static Celebrations parse(String stored)
		{
			if (stored != null)
			{
				for (Celebrations c : values())
				{
					if (c.name().equalsIgnoreCase(stored.trim()) || c.wire.equalsIgnoreCase(stored.trim()))
					{
						return c;
					}
				}
			}
			return FULL;
		}
	}

	@ConfigItem(
		keyName = ENABLED,
		name = "Microbot Rewards",
		description = "Shows your streak, daily goal and quests in the Rewards panel and sends what you do to your Microbot account. Off sends nothing",
		position = 1
	)
	default boolean rewardsEnabled()
	{
		return true;
	}

	@ConfigItem(
		keyName = CELEBRATIONS,
		name = "Celebrations",
		description = "Full plays the animated celebrations over the game, Reduced shows calm cards without particles, Off shows none",
		position = 2
	)
	default Celebrations rewardsCelebrations()
	{
		return Celebrations.FULL;
	}

	@ConfigItem(
		keyName = OVERLAY,
		name = "Show the Rewards bar in the game",
		description = "Draws the Rewards bar with your streak and Prisms in the top-right corner of the game",
		position = 3
	)
	default boolean rewardsOverlay()
	{
		return false;
	}

	@ConfigItem(
		keyName = SOUND,
		name = "Celebration sounds",
		description = "Plays short chimes with celebrations",
		position = 4
	)
	default boolean rewardsSound()
	{
		return false;
	}

	static boolean killed(String property)
	{
		return property != null && "off".equalsIgnoreCase(property.trim());
	}
}
