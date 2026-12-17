package net.runelite.client.plugins.microbot.ui;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ScheduledExecutorService;
import javax.swing.SwingUtilities;
import net.runelite.client.plugins.microbot.alerts.BotAlertStatus;
import net.runelite.client.plugins.microbot.alerts.DeviceLinkFlow;
import net.runelite.client.ui.ClientToolbar;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class MicrobotTourCollapseTest
{
	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	private Path file;
	private MicrobotCloudPanel panel;

	private void install(boolean savedCollapsed, boolean linked) throws Exception
	{
		file = folder.getRoot().toPath().resolve("onboarding.properties");
		// tour already seen so the auto-start gate stays off
		String saved = "tour.seenVersion=999\n" + (savedCollapsed ? "cloud.panel.collapsed=true\n" : "");
		Files.write(file, saved.getBytes(StandardCharsets.UTF_8));

		DeviceLinkFlow flow = mock(DeviceLinkFlow.class);
		when(flow.status()).thenReturn(linked ? BotAlertStatus.LINKED : BotAlertStatus.NOT_LINKED);
		ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
		doAnswer(i ->
		{
			((Runnable) i.getArgument(0)).run();
			return null;
		}).when(executor).execute(any(Runnable.class));
		SwingUtilities.invokeAndWait(() -> panel = new MicrobotCloudPanel(flow));

		MicrobotTour tour = new MicrobotTour(mock(ClientToolbar.class), mock(MicrobotHelpMenu.class), () -> null,
			() -> panel, flow, executor, new MicrobotTourState(file));
		tour.install(null);
		SwingUtilities.invokeAndWait(() -> { });
	}

	private boolean savedCollapsed() throws IOException
	{
		MicrobotTourState reloaded = new MicrobotTourState(file);
		reloaded.load();
		return reloaded.isCloudPanelCollapsed();
	}

	@Test
	public void restoresCollapsedWhenSavedAndNotLinked() throws Exception
	{
		install(true, false);
		assertTrue(panel.isCollapsed());
	}

	@Test
	public void staysExpandedWhenNothingSaved() throws Exception
	{
		install(false, false);
		assertFalse(panel.isCollapsed());
	}

	@Test
	public void linkedUsersAreNeverRestoredCollapsed() throws Exception
	{
		install(true, true);
		assertFalse(panel.isCollapsed());
	}

	@Test
	public void headerClicksSaveButTourExpandDoesNot() throws Exception
	{
		install(false, false);
		SwingUtilities.invokeAndWait(() -> MicrobotCloudPanelCollapseTest.click(panel));
		assertTrue(savedCollapsed());
		SwingUtilities.invokeAndWait(() -> MicrobotCloudPanelCollapseTest.click(panel));
		assertFalse(savedCollapsed());

		SwingUtilities.invokeAndWait(() -> MicrobotCloudPanelCollapseTest.click(panel));
		assertTrue(savedCollapsed());
		SwingUtilities.invokeAndWait(() -> panel.expand());
		assertTrue(savedCollapsed());
	}

	@Test
	public void clickBeforeLoadFinishesIsNotOverwrittenByTheLoad() throws Exception
	{
		file = folder.getRoot().toPath().resolve("onboarding.properties");
		Files.write(file, "tour.seenVersion=999\n".getBytes(StandardCharsets.UTF_8));
		DeviceLinkFlow flow = mock(DeviceLinkFlow.class);
		when(flow.status()).thenReturn(BotAlertStatus.NOT_LINKED);
		List<Runnable> queued = new ArrayList<>();
		ScheduledExecutorService executor = mock(ScheduledExecutorService.class);
		doAnswer(i ->
		{
			queued.add(i.getArgument(0));
			return null;
		}).when(executor).execute(any(Runnable.class));
		SwingUtilities.invokeAndWait(() -> panel = new MicrobotCloudPanel(flow));
		MicrobotTour tour = new MicrobotTour(mock(ClientToolbar.class), mock(MicrobotHelpMenu.class), () -> null,
			() -> panel, flow, executor, new MicrobotTourState(file));

		tour.install(null);
		SwingUtilities.invokeAndWait(() -> { });
		SwingUtilities.invokeAndWait(() -> MicrobotCloudPanelCollapseTest.click(panel)); // collapses, queues a save
		queued.remove(0).run(); // the load finishes before the click's save task runs
		SwingUtilities.invokeAndWait(() -> { }); // applyLoaded re-saves the user's choice
		while (!queued.isEmpty())
		{
			queued.remove(0).run();
		}

		assertTrue(panel.isCollapsed());
		assertTrue(savedCollapsed());
	}
}
