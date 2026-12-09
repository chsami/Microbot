package net.runelite.client.plugins.config;

import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.inject.Provider;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.externalplugins.ExternalPluginManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class PluginListPanelTest
{
	@PluginDescriptor(name = "Good Plugin")
	public static class GoodPlugin extends Plugin
	{
	}

	@PluginDescriptor(name = "Broken Plugin")
	public static class BrokenPlugin extends Plugin
	{
	}

	private PluginManager pluginManager;
	private PluginListPanel panel;

	@Before
	public void setUp()
	{
		pluginManager = mock(PluginManager.class);
		@SuppressWarnings("unchecked")
		Provider<ConfigPanel> configPanelProvider = mock(Provider.class);
		panel = new PluginListPanel(
			mock(ConfigManager.class),
			pluginManager,
			mock(ExternalPluginManager.class),
			mock(EventBus.class),
			configPanelProvider);
	}

	@Test
	public void refreshBeforeRebuildDoesNotThrow()
	{
		panel.refresh();
		panel.savePinnedPlugins();
		panel.openConfigurationPanel("Good Plugin");
		assertTrue(listedNames(panel).isEmpty());
	}

	@Test
	public void rebuildSkipsPluginThatFailsToDescribe()
	{
		GoodPlugin good = new GoodPlugin();
		BrokenPlugin broken = new BrokenPlugin();
		when(pluginManager.getPlugins()).thenReturn(Arrays.asList(broken, good));
		when(pluginManager.getPluginConfigProxy(broken)).thenThrow(new IllegalStateException("bad config"));

		panel.rebuildPluginList();
		panel.refresh();

		assertEquals(Arrays.asList("Good Plugin"), listedNames(panel));
	}

	private static List<String> listedNames(Container root)
	{
		List<String> names = new ArrayList<>();
		for (Component component : root.getComponents())
		{
			if (component instanceof PluginListItem)
			{
				names.add(((PluginListItem) component).getPluginConfig().getName());
			}
			else if (component instanceof Container)
			{
				names.addAll(listedNames((Container) component));
			}
		}
		return names;
	}
}
