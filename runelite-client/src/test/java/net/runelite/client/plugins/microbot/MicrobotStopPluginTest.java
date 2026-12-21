package net.runelite.client.plugins.microbot;

import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import javax.swing.SwingUtilities;
import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class MicrobotStopPluginTest {

    @PluginDescriptor(name = "Always On Test", alwaysOn = true, hidden = true)
    static class AlwaysOnTestPlugin extends Plugin {
    }

    @PluginDescriptor(name = "Regular Test")
    static class RegularTestPlugin extends Plugin {
    }

    private PluginManager pluginManager;
    private Object previousPluginManager;

    @Before
    public void setUp() throws Exception {
        pluginManager = mock(PluginManager.class);
        when(pluginManager.isPluginAlwaysOn(any(Plugin.class))).thenCallRealMethod();
        previousPluginManager = swapPluginManager(pluginManager);
    }

    @After
    public void tearDown() throws Exception {
        swapPluginManager(previousPluginManager);
    }

    @Test
    public void stopPluginLeavesAlwaysOnPluginRegistered() throws Exception {
        Plugin plugin = new AlwaysOnTestPlugin();
        when(pluginManager.stopPlugin(plugin)).thenReturn(true);

        assertFalse(stopOnEdt(plugin));

        verify(pluginManager, never()).stopPlugin(any(Plugin.class));
        verify(pluginManager, never()).setPluginEnabled(any(Plugin.class), anyBoolean());
    }

    @Test
    public void stopPluginStillStopsRegularPlugin() throws Exception {
        Plugin plugin = new RegularTestPlugin();
        when(pluginManager.stopPlugin(plugin)).thenReturn(true);

        assertTrue(stopOnEdt(plugin));

        verify(pluginManager).setPluginEnabled(plugin, false);
        verify(pluginManager).stopPlugin(plugin);
    }

    @Test
    public void stopPluginWithoutPluginManagerDoesNothing() throws Exception {
        swapPluginManager(null);

        assertFalse(Microbot.stopPlugin(new RegularTestPlugin()));
        assertFalse(stopOnEdt(new RegularTestPlugin()));
    }

    private static boolean stopOnEdt(Plugin plugin) throws Exception {
        AtomicBoolean result = new AtomicBoolean();
        SwingUtilities.invokeAndWait(() -> result.set(Microbot.stopPlugin(plugin)));
        return result.get();
    }

    private static Object swapPluginManager(Object value) throws Exception {
        Field field = Microbot.class.getDeclaredField("pluginManager");
        field.setAccessible(true);
        Object previous = field.get(null);
        field.set(null, value);
        return previous;
    }
}
