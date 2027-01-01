package net.runelite.client.plugins.microbot;

import java.lang.reflect.Field;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class MicrobotPluginMovementOverrideTest
{
	private MicrobotPlugin plugin;
	private boolean previousAutoRun;
	private boolean previousStamina;

	@Before
	public void setUp() throws Exception
	{
		previousAutoRun = Microbot.enableAutoRunOn;
		previousStamina = Microbot.useStaminaPotsIfNeeded;
		MicrobotConfig config = mock(MicrobotConfig.class);
		when(config.enableAutoRunOn()).thenReturn(false);
		when(config.useStaminaPotsIfNeeded()).thenReturn(true);
		plugin = new MicrobotPlugin();
		Field field = MicrobotPlugin.class.getDeclaredField("microbotConfig");
		field.setAccessible(true);
		field.set(plugin, config);
		Microbot.enableAutoRunOn = true;
		Microbot.useStaminaPotsIfNeeded = false;
	}

	@After
	public void tearDown()
	{
		Microbot.enableAutoRunOn = previousAutoRun;
		Microbot.useStaminaPotsIfNeeded = previousStamina;
	}

	@Test
	public void overridesLastWhileAnyScriptRuns()
	{
		plugin.endMovementOverrides(true);
		plugin.endMovementOverrides(true);

		assertTrue(Microbot.enableAutoRunOn);
		assertFalse(Microbot.useStaminaPotsIfNeeded);
	}

	@Test
	public void savedSettingsReturnWhenTheLastScriptStops()
	{
		plugin.endMovementOverrides(true);
		plugin.endMovementOverrides(false);

		assertFalse(Microbot.enableAutoRunOn);
		assertTrue(Microbot.useStaminaPotsIfNeeded);
	}

	@Test
	public void anOverrideSetBeforeItsScriptStartsIsKept()
	{
		plugin.endMovementOverrides(false);

		assertTrue(Microbot.enableAutoRunOn);
		assertFalse(Microbot.useStaminaPotsIfNeeded);
	}
}
