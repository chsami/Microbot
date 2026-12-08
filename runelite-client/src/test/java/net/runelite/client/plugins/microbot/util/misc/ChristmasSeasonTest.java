package net.runelite.client.plugins.microbot.util.misc;

import java.time.LocalDate;
import net.runelite.client.ui.SplashScreen;
import net.runelite.client.util.ImageUtil;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class ChristmasSeasonTest
{
	@Test
	public void activeFromFirstToTwentySixthOfDecember()
	{
		assertTrue(ChristmasSeason.isActive(LocalDate.of(2026, 12, 1)));
		assertTrue(ChristmasSeason.isActive(LocalDate.of(2026, 12, 25)));
		assertTrue(ChristmasSeason.isActive(LocalDate.of(2026, 12, 26)));
	}

	@Test
	public void inactiveOutsideTheSeason()
	{
		assertFalse(ChristmasSeason.isActive(LocalDate.of(2026, 11, 30)));
		assertFalse(ChristmasSeason.isActive(LocalDate.of(2026, 12, 27)));
		assertFalse(ChristmasSeason.isActive(LocalDate.of(2027, 1, 1)));
		assertFalse(ChristmasSeason.isActive(LocalDate.of(2026, 10, 31)));
	}

	@Test
	public void returnsEveryYear()
	{
		assertTrue(ChristmasSeason.isActive(LocalDate.of(2027, 12, 10)));
	}

	@Test
	public void christmasSplashLoads()
	{
		assertEquals(200, ImageUtil.loadImageResource(SplashScreen.class, "microbot_splash_christmas.png").getWidth());
	}
}
