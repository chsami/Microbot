package net.runelite.client.ui;

import java.awt.image.BufferedImage;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import net.runelite.api.Client;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.RuneLiteConfig;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.events.ClientShutdown;
import org.junit.Before;
import org.junit.Test;
import org.mockito.InOrder;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class SidebarTest
{
	private static final String CONFIG_GROUP = "runelite";
	private static final String SIDEBAR_TAB = "clientSidebarTab";
	private static final String SIDEBAR_CLOSED = "clientSidebarClosed";

	private ConfigManager configManager;
	private EventBus eventBus;
	private Sidebar sidebar;

	@Before
	public void setUp() throws Exception
	{
		configManager = mock(ConfigManager.class);
		eventBus = new EventBus();
		AtomicReference<Sidebar> created = new AtomicReference<>();
		onEdt(() -> created.set(new Sidebar(mock(Client.class), mock(RuneLiteConfig.class), new ClientToolbarPanel(), configManager, eventBus)));
		sidebar = created.get();
	}

	@Test
	public void removingTheOpenTabStoresTheTabShownInstead() throws Exception
	{
		NavigationButton first = button("First", 1);
		NavigationButton second = button("Second", 2);
		onEdt(() ->
		{
			sidebar.add(first);
			sidebar.add(second);
			sidebar.openPanel(first);
			sidebar.openPanel(second);
			sidebar.remove(second);
		});

		InOrder order = inOrder(configManager);
		order.verify(configManager).setConfiguration(CONFIG_GROUP, SIDEBAR_TAB, "Second");
		order.verify(configManager).setConfiguration(CONFIG_GROUP, SIDEBAR_TAB, "First");
		assertTrue(sidebar.isPanelOpen(first));
	}

	@Test
	public void removingTheOpenTabBeforeTheLastTabSelectsTheLastTab() throws Exception
	{
		NavigationButton first = button("First", 1);
		NavigationButton second = button("Second", 2);
		NavigationButton third = button("Third", 3);
		onEdt(() ->
		{
			sidebar.add(first);
			sidebar.add(second);
			sidebar.add(third);
			sidebar.openPanel(third);
			sidebar.openPanel(second);
			clearInvocations(configManager);
			sidebar.remove(second);
		});

		assertTrue(sidebar.isPanelOpen(third));
		assertNull(sidebar.findSidebarNavigation("Second"));
		verify(configManager).setConfiguration(CONFIG_GROUP, SIDEBAR_TAB, "Third");
	}

	@Test
	public void removingTheOpenTabWhileClosingKeepsTheSavedTab() throws Exception
	{
		NavigationButton first = button("First", 1);
		NavigationButton second = button("Second", 2);
		onEdt(() ->
		{
			sidebar.add(first);
			sidebar.add(second);
			sidebar.openPanel(first);
			sidebar.openPanel(second);
		});
		clearInvocations(configManager);

		eventBus.post(new ClientShutdown());
		onEdt(() -> sidebar.remove(second));

		verify(configManager, never()).setConfiguration(eq(CONFIG_GROUP), eq(SIDEBAR_TAB), any(String.class));
		verify(configManager, never()).unsetConfiguration(CONFIG_GROUP, SIDEBAR_TAB);
	}

	@Test
	public void removingTheOpenTabWhileClosingDoesNotReopenAClosedSidebar() throws Exception
	{
		NavigationButton first = button("First", 1);
		NavigationButton second = button("Second", 2);
		onEdt(() ->
		{
			sidebar.add(first);
			sidebar.add(second);
			sidebar.openPanel(first);
			sidebar.openPanel(second);
			sidebar.toggleSidebar();
		});
		clearInvocations(configManager);

		eventBus.post(new ClientShutdown());
		onEdt(() -> sidebar.remove(second));

		verify(configManager, never()).setConfiguration(eq(CONFIG_GROUP), eq(SIDEBAR_CLOSED), any(Boolean.class));
		verify(configManager, never()).unsetConfiguration(CONFIG_GROUP, SIDEBAR_CLOSED);
		assertFalse(sidebar.isSidebarOpen());
	}

	@Test
	public void addingTheSavedTabRestoresItWithoutSavingAgain() throws Exception
	{
		when(configManager.getConfiguration(CONFIG_GROUP, SIDEBAR_TAB)).thenReturn("Second");
		NavigationButton first = button("First", 1);
		NavigationButton second = button("Second", 2);
		onEdt(() ->
		{
			sidebar.add(first);
			sidebar.add(second);
		});

		assertTrue(sidebar.isPanelOpen(second));
		verify(configManager, never()).setConfiguration(eq(CONFIG_GROUP), eq(SIDEBAR_TAB), anyString());
	}

	@Test
	public void savedTabIsNotRestoredAfterStartupFinished() throws Exception
	{
		when(configManager.getConfiguration(CONFIG_GROUP, SIDEBAR_TAB)).thenReturn("Late");
		NavigationButton late = button("Late", 1);
		onEdt(() ->
		{
			sidebar.finishTabRestore();
			sidebar.add(late);
		});

		assertFalse(sidebar.isPanelOpen(late));
		assertEquals(late, sidebar.findSidebarNavigation("Late"));
	}

	private static NavigationButton button(String tooltip, int priority)
	{
		return NavigationButton.builder()
			.id(tooltip)
			.tooltip(tooltip)
			.priority(priority)
			.icon(new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB))
			.panel(new PluginPanel()
			{
			})
			.build();
	}

	private static void onEdt(ThrowingRunnable runnable) throws Exception
	{
		AtomicReference<Exception> failure = new AtomicReference<>();
		SwingUtilities.invokeAndWait(() ->
		{
			try
			{
				runnable.run();
			}
			catch (Exception ex)
			{
				failure.set(ex);
			}
		});
		if (failure.get() != null)
		{
			throw failure.get();
		}
	}

	private interface ThrowingRunnable
	{
		void run() throws Exception;
	}
}
