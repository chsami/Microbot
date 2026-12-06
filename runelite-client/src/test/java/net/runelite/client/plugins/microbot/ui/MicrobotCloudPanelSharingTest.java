package net.runelite.client.plugins.microbot.ui;

import java.awt.Component;
import java.awt.Container;
import java.awt.event.MouseEvent;
import java.awt.event.MouseListener;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import net.runelite.client.plugins.microbot.alerts.BotAlertStatus;
import net.runelite.client.plugins.microbot.alerts.DeviceLinkFlow;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import org.junit.Test;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class MicrobotCloudPanelSharingTest
{
	@Test
	public void theLinkPanelSaysWhatTheStatsPowerAndListsWhatIsShared() throws Exception
	{
		DeviceLinkFlow flow = mock(DeviceLinkFlow.class);
		when(flow.status()).thenReturn(BotAlertStatus.NOT_LINKED);
		SwingUtilities.invokeAndWait(() ->
		{
			MicrobotCloudPanel panel = new MicrobotCloudPanel(flow);
			assertNotNull(findLabel(panel, MicrobotCloudPanel.html(MicrobotCloudPanel.SHARING, 170)));
			JLabel toggle = findLabel(panel, MicrobotCloudPanel.SHARED_TOGGLE);
			assertNotNull(toggle);
			assertEquals(MicrobotCloudPanel.html(MicrobotCloudPanel.SHARED, 220), toggle.getToolTipText());
			assertTrue(toggle.getToolTipText().contains("Ban reports and hourly script run time"));
			assertFalse(panel.isSharedListVisible());

			MouseEvent click = new MouseEvent(toggle, MouseEvent.MOUSE_CLICKED, 0, 0, 1, 1, 1, false);
			for (MouseListener listener : toggle.getMouseListeners())
			{
				listener.mouseClicked(click);
			}
			assertTrue(panel.isSharedListVisible());
			assertEquals(MicrobotCloudPanel.SHARED_HIDE, toggle.getText());
			panel.toggleShared();
			assertFalse(panel.isSharedListVisible());
			assertEquals(MicrobotCloudPanel.SHARED_TOGGLE, toggle.getText());
		});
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
