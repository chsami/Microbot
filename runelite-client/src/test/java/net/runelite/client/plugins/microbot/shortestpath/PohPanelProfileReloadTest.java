package net.runelite.client.plugins.microbot.shortestpath;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import javax.swing.SwingUtilities;
import net.runelite.api.coords.WorldPoint;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.events.ProfileChanged;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.shortestpath.pathfinder.PathfinderConfig;
import net.runelite.client.plugins.microbot.util.poh.PohTransport;
import net.runelite.client.plugins.microbot.util.poh.data.JewelleryBoxType;
import net.runelite.client.plugins.microbot.util.poh.data.MountedGlory;
import net.runelite.client.plugins.microbot.util.poh.data.NexusPortal;
import net.runelite.client.plugins.microbot.util.poh.data.PohPortal;
import net.runelite.client.plugins.microbot.util.poh.data.PohTeleport;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static net.runelite.client.plugins.microbot.shortestpath.ShortestPathPlugin.CONFIG_GROUP;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class PohPanelProfileReloadTest
{
	private static final WorldPoint EXIT_TILE = new WorldPoint(1925, 5711, 0);

	private Object previousConfigManager;
	private PohPanel previousInstance;
	private PathfinderConfig previousPathfinderConfig;
	private ConfigManager configManager;
	private PathfinderConfig pathfinderConfig;

	@Before
	public void setUp() throws Exception
	{
		previousConfigManager = configManagerField().get(null);
		previousInstance = PohPanel.instance;
		previousPathfinderConfig = ShortestPathPlugin.pathfinderConfig;
		configManager = mock(ConfigManager.class);
		configManagerField().set(null, configManager);
		pathfinderConfig = mock(PathfinderConfig.class);
		ShortestPathPlugin.pathfinderConfig = pathfinderConfig;
	}

	@After
	public void tearDown() throws Exception
	{
		configManagerField().set(null, previousConfigManager);
		PohPanel.instance = previousInstance;
		ShortestPathPlugin.pathfinderConfig = previousPathfinderConfig;
	}

	@Test
	public void reloadPicksUpValuesSavedInTheNewProfile()
	{
		PohPanel panel = new PohPanel(null);
		assertNull(PohPanel.getExitPortalTile());

		stubSavedPohValues();
		panel.reloadFromConfig();

		verify(pathfinderConfig).invalidateTransportRefreshCache();
		assertEquals(EXIT_TILE, PohPanel.getExitPortalTile());
		Set<PohTeleport> teleports = pohTeleportsAtExit();
		assertTrue(teleports.contains(PohPortal.VARROCK));
		assertTrue(teleports.contains(NexusPortal.values()[0]));
		assertTrue(teleports.contains(MountedGlory.EDGEVILLE));
		assertTrue(teleports.containsAll(JewelleryBoxType.ORNATE.getAvailableTeleports()));
	}

	@Test
	public void reloadDropsValuesMissingFromTheNewProfile()
	{
		stubSavedPohValues();
		PohPanel panel = new PohPanel(null);
		assertEquals(EXIT_TILE, PohPanel.getExitPortalTile());

		reset(configManager);
		panel.reloadFromConfig();

		assertNull(PohPanel.getExitPortalTile());
		Map<WorldPoint, Set<Transport>> input = new HashMap<>();
		assertSame(input, PohPanel.getAvailableTransports(input));
	}

	@Test
	public void profileChangedReloadsThePohPanel() throws Exception
	{
		ShortestPathPlugin plugin = new ShortestPathPlugin();
		PohPanel panel = new PohPanel(null);
		Field field = ShortestPathPlugin.class.getDeclaredField("pohPanel");
		field.setAccessible(true);
		field.set(plugin, panel);
		assertNull(PohPanel.getExitPortalTile());

		stubSavedPohValues();
		plugin.onProfileChanged(new ProfileChanged());
		SwingUtilities.invokeAndWait(() -> { });

		verify(pathfinderConfig).invalidateTransportRefreshCache();
		assertEquals(EXIT_TILE, PohPanel.getExitPortalTile());
		assertFalse(pohTeleportsAtExit().isEmpty());
	}

	private void stubSavedPohValues()
	{
		when(configManager.getConfiguration(CONFIG_GROUP, "pohExitPortalTile")).thenReturn("1925, 5711, 0");
		when(configManager.getConfiguration(CONFIG_GROUP, "Portal Room")).thenReturn(PohPortal.VARROCK.name());
		when(configManager.getConfiguration(CONFIG_GROUP, "Nexus Teleport")).thenReturn(NexusPortal.values()[0].name());
		when(configManager.<Boolean>getConfiguration(CONFIG_GROUP, "mountedGlory", Boolean.class)).thenReturn(Boolean.TRUE);
		when(configManager.<JewelleryBoxType>getConfiguration(CONFIG_GROUP, "jewelleryBox", JewelleryBoxType.class)).thenReturn(JewelleryBoxType.ORNATE);
	}

	private static Set<PohTeleport> pohTeleportsAtExit()
	{
		Map<WorldPoint, Set<Transport>> transports = PohPanel.getAvailableTransports(new HashMap<>());
		return transports.getOrDefault(EXIT_TILE, Set.of()).stream()
			.filter(PohTransport.class::isInstance)
			.map(t -> ((PohTransport) t).getTeleport())
			.collect(Collectors.toSet());
	}

	private static Field configManagerField() throws Exception
	{
		Field field = Microbot.class.getDeclaredField("configManager");
		field.setAccessible(true);
		return field;
	}
}
