package net.runelite.client.plugins.microbot.util.misc;

import java.time.LocalDate;
import java.time.Month;

public final class ChristmasSeason
{
	private ChristmasSeason()
	{
	}

	public static boolean isActive()
	{
		return isActive(LocalDate.now());
	}

	public static boolean isActive(LocalDate date)
	{
		return date.getMonth() == Month.DECEMBER && date.getDayOfMonth() <= 26;
	}
}
