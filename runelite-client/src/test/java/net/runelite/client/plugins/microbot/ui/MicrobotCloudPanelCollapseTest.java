package net.runelite.client.plugins.microbot.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import net.runelite.client.plugins.microbot.alerts.BotAlertStatus;
import net.runelite.client.plugins.microbot.alerts.DeviceLinkFlow;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class MicrobotCloudPanelCollapseTest
{
	@Test
	public void headerClicksReportTheNewStateAndProgrammaticChangesDoNot() throws Exception
	{
		DeviceLinkFlow flow = mock(DeviceLinkFlow.class);
		when(flow.status()).thenReturn(BotAlertStatus.NOT_LINKED);
		SwingUtilities.invokeAndWait(() ->
		{
			MicrobotCloudPanel panel = new MicrobotCloudPanel(flow);
			List<Boolean> toggles = new ArrayList<>();
			panel.onCollapseToggled(toggles::add);

			click(panel);
			assertTrue(panel.isCollapsed());
			click(panel);
			assertFalse(panel.isCollapsed());
			assertEquals(List.of(true, false), toggles);

			panel.collapse();
			assertTrue(panel.isCollapsed());
			panel.expand();
			assertFalse(panel.isCollapsed());
			assertEquals(2, toggles.size());
		});
	}

	static void click(MicrobotCloudPanel panel)
	{
		JLabel title = findLabel(panel, "Microbot Cloud");
		MouseEvent click = new MouseEvent(title, MouseEvent.MOUSE_CLICKED, 0, 0, 1, 1, 1, false);
		for (MouseListener listener : title.getMouseListeners())
		{
			listener.mouseClicked(click);
		}
	}

	private static JLabel findLabel(Container container, String text)
	{
		for (Component component : container.getComponents())
		{
			if (component instanceof JLabel && text.equals(((JLabel) component).getText()))
			{
				return (JLabel) component;
			}
			if (component instanceof Container)
			{
				JLabel found = findLabel((Container) component, text);
				if (found != null)
				{
					return found;
				}
			}
		}
		return null;
	}
}
