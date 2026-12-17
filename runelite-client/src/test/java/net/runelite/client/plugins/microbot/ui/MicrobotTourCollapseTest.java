package net.runelite.client.plugins.microbot.ui;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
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
	private MicrobotTour tour;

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

		tour = new MicrobotTour(mock(ClientToolbar.class), mock(MicrobotHelpMenu.class), () -> null,
			() -> panel, flow, executor, new MicrobotTourState(file));
		tour.install(null);
		SwingUtilities.invokeAndWait(() -> { });
	}

	private void call(String method, Class<?> type, Object arg) throws Exception
	{
		Method m = type == null ? MicrobotTour.class.getDeclaredMethod(method) : MicrobotTour.class.getDeclaredMethod(method, type);
		m.setAccessible(true);
		SwingUtilities.invokeAndWait(() ->
		{
			try
			{
				if (type == null)
				{
					m.invoke(tour);
				}
				else
				{
					m.invoke(tour, arg);
				}
			}
			catch (ReflectiveOperationException e)
			{
				throw new AssertionError(e);
			}
		});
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
	public void linkedUsersAreRestoredCollapsedToo() throws Exception
	{
		install(true, true);
		assertTrue(panel.isCollapsed());
	}

	@Test
	public void tourPutsACollapsedPanelBackWhenItLeavesTheCloudStep() throws Exception
	{
		install(true, false);
		call("prepare", MicrobotTourStep.class, MicrobotTourStep.MICROBOT_CLOUD);
		assertFalse(panel.isCollapsed());
		setCurrent(MicrobotTourStep.MICROBOT_CLOUD);
		call("end", null, null);
		assertTrue(panel.isCollapsed());
	}

	@Test
	public void tourLeavesAnOpenPanelOpenAndRespectsAClickDuringTheStep() throws Exception
	{
		install(false, false);
		call("prepare", MicrobotTourStep.class, MicrobotTourStep.MICROBOT_CLOUD);
		setCurrent(MicrobotTourStep.MICROBOT_CLOUD);
		call("end", null, null);
		assertFalse(panel.isCollapsed());

		install(true, false);
		call("prepare", MicrobotTourStep.class, MicrobotTourStep.MICROBOT_CLOUD);
		SwingUtilities.invokeAndWait(() -> MicrobotCloudPanelCollapseTest.click(panel)); // player collapses, then re-opens
		SwingUtilities.invokeAndWait(() -> MicrobotCloudPanelCollapseTest.click(panel));
		setCurrent(MicrobotTourStep.MICROBOT_CLOUD);
		call("end", null, null);
		assertFalse(panel.isCollapsed());
	}

	@Test
	public void usingThePanelDuringTheStepKeepsItOpen() throws Exception
	{
		install(true, false);
		call("prepare", MicrobotTourStep.class, MicrobotTourStep.MICROBOT_CLOUD);
		Field f = MicrobotCloudPanel.class.getDeclaredField("alertAction");
		f.setAccessible(true);
		SwingUtilities.invokeAndWait(() ->
		{
			try
			{
				((javax.swing.JButton) f.get(panel)).doClick(); // "Link to Microbot account"
			}
			catch (IllegalAccessException e)
			{
				throw new AssertionError(e);
			}
		});
		setCurrent(MicrobotTourStep.MICROBOT_CLOUD);
		call("end", null, null);
		assertFalse(panel.isCollapsed());
	}

	@Test
	public void closingBeforeTheStepIsShownStillRestoresThePanel() throws Exception
	{
		install(true, false);
		call("prepare", MicrobotTourStep.class, MicrobotTourStep.MICROBOT_CLOUD);
		assertFalse(panel.isCollapsed());
		call("end", null, null); // current is still null: closed inside the settle delay
		assertTrue(panel.isCollapsed());
	}

	@Test
	public void showingAnotherStepRestoresThePanel() throws Exception
	{
		install(true, false);
		call("prepare", MicrobotTourStep.class, MicrobotTourStep.MICROBOT_CLOUD);
		assertFalse(panel.isCollapsed());
		// show() needs a live callout, so use the same hook it does: restore on any non-cloud step
		call("restoreCloudPanel", null, null);
		assertTrue(panel.isCollapsed());
		call("restoreCloudPanel", null, null); // no-op once the flag is clear
		assertTrue(panel.isCollapsed());
	}

	private void setCurrent(MicrobotTourStep step) throws Exception
	{
		Field f = MicrobotTour.class.getDeclaredField("current");
		f.setAccessible(true);
		f.set(tour, step);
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
