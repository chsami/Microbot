package net.runelite.client.plugins.microbot.rewards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.awt.Canvas;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.InvocationEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import javax.swing.JToggleButton;
import javax.swing.SwingUtilities;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import org.junit.After;
import org.junit.Test;

public class ManualStartsTest
{
	static final class WoodcuttingScript
	{
	}

	@PluginDescriptor(name = "<html>[M] Woodcutting</html>")
	static final class WoodcuttingPlugin extends Plugin
	{
		private final WoodcuttingScript script = new WoodcuttingScript();
	}

	@PluginDescriptor(name = "Mining")
	static final class MiningPlugin extends Plugin
	{
		private Object script;
	}

	@After
	public void clear()
	{
		ManualStarts.clear();
	}

	@Test
	public void onlyAMouseOrKeyEventOnASwingControlCountsAsYourClick()
	{
		JToggleButton toggle = new JToggleButton();
		assertTrue(ManualStarts.human(new MouseEvent(toggle, MouseEvent.MOUSE_RELEASED, 0, 0, 1, 1, 1, false, MouseEvent.BUTTON1)));
		assertTrue(ManualStarts.human(new KeyEvent(toggle, KeyEvent.KEY_RELEASED, 0, 0, KeyEvent.VK_SPACE, ' ')));
		assertFalse(ManualStarts.human(new MouseEvent(new Canvas(), MouseEvent.MOUSE_RELEASED, 0, 0, 1, 1, 1, false, MouseEvent.BUTTON1)));
		assertFalse(ManualStarts.human(new InvocationEvent(toggle, () -> { })));
		assertFalse(ManualStarts.human(new ActionEvent(toggle, ActionEvent.ACTION_PERFORMED, "on")));
		assertFalse(ManualStarts.human(null));
	}

	@Test
	public void theScriptOfAPluginYouTurnedOnClaimsTheStartOnce()
	{
		WoodcuttingPlugin plugin = new WoodcuttingPlugin();
		ManualStarts.mark(plugin, 0);
		assertNull(ManualStarts.claim(new WoodcuttingScript(), 1));
		assertEquals("Woodcutting", ManualStarts.claim(plugin.script, 1));
		assertNull(ManualStarts.claim(plugin.script, 2));
	}

	@Test
	public void turningThePluginOffBeforeItsScriptStartsForgetsTheClick()
	{
		WoodcuttingPlugin plugin = new WoodcuttingPlugin();
		ManualStarts.mark(plugin, 0);
		ManualStarts.forget(plugin);
		assertNull(ManualStarts.claim(plugin.script, 1));
	}

	@Test
	public void aStartLongAfterTheClickIsNotYours()
	{
		WoodcuttingPlugin plugin = new WoodcuttingPlugin();
		ManualStarts.mark(plugin, 0);
		assertNull(ManualStarts.claim(plugin.script, ManualStarts.WINDOW_NANOS + 1));
	}

	@Test
	public void aScriptOfAnotherPluginDoesNotTakeTheClick()
	{
		WoodcuttingPlugin woodcutting = new WoodcuttingPlugin();
		MiningPlugin mining = new MiningPlugin();
		mining.script = new Object();
		ManualStarts.mark(mining, 0);
		assertNull(ManualStarts.claim(woodcutting.script, 1));
		assertEquals("Mining", ManualStarts.claim(mining.script, 1));
	}

	@Test
	public void aToggleFromAnotherThreadOrADoClickIsNotCounted() throws Exception
	{
		WoodcuttingPlugin plugin = new WoodcuttingPlugin();
		ManualStarts.toggledOn(plugin);
		JToggleButton toggle = new JToggleButton();
		toggle.addActionListener(e -> ManualStarts.toggledOn(plugin));
		SwingUtilities.invokeAndWait(toggle::doClick);
		assertNull(ManualStarts.claim(plugin.script, System.nanoTime()));
	}

	@Test
	public void aRealClickOnTheToggleCounts() throws Exception
	{
		WoodcuttingPlugin plugin = new WoodcuttingPlugin();
		JToggleButton toggle = new JToggleButton();
		CountDownLatch pressed = new CountDownLatch(1);
		toggle.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseReleased(MouseEvent e)
			{
				ManualStarts.toggledOn(plugin);
				pressed.countDown();
			}
		});
		Toolkit.getDefaultToolkit().getSystemEventQueue().postEvent(new MouseEvent(toggle, MouseEvent.MOUSE_RELEASED, System.currentTimeMillis(), 0, 4, 4, 1, false,
			MouseEvent.BUTTON1));
		assertTrue(pressed.await(5, TimeUnit.SECONDS));
		assertEquals("Woodcutting", ManualStarts.claim(plugin.script, System.nanoTime()));
	}
}
