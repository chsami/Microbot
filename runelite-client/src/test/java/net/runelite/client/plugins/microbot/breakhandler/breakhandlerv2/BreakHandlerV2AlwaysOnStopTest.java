package net.runelite.client.plugins.microbot.breakhandler.breakhandlerv2;

import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.PluginManager;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.Script;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.concurrent.ScheduledExecutorService;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class BreakHandlerV2AlwaysOnStopTest {

    @PluginDescriptor(name = "Always On Stop Target", alwaysOn = true, hidden = true)
    static class AlwaysOnStopTargetPlugin extends Plugin {
    }

    private BreakHandlerV2Script script;
    private PluginManager pluginManager;
    private Object previousPluginManager;

    @Before
    public void setUp() throws Exception {
        Plugin plugin = new AlwaysOnStopTargetPlugin();
        pluginManager = mock(PluginManager.class);
        when(pluginManager.getPlugins()).thenReturn(Collections.singletonList(plugin));
        when(pluginManager.isPluginAlwaysOn(any(Plugin.class))).thenCallRealMethod();
        previousPluginManager = swapPluginManager(pluginManager);

        BreakHandlerV2Config config = mock(BreakHandlerV2Config.class);
        when(config.pluginToStop()).thenReturn(AlwaysOnStopTargetPlugin.class.getName());

        script = new BreakHandlerV2Script();
        setField("config", config);
        BreakHandlerV2State.setState(BreakHandlerV2State.BREAK_REQUESTED);
        Microbot.pauseAllScripts.set(false);
    }

    @After
    public void tearDown() throws Exception {
        swapPluginManager(previousPluginManager);
        Microbot.pauseAllScripts.set(false);
        BreakHandlerV2State.setState(BreakHandlerV2State.WAITING_FOR_BREAK);
        Field executor = Script.class.getDeclaredField("scheduledExecutorService");
        executor.setAccessible(true);
        ((ScheduledExecutorService) executor.get(script)).shutdownNow();
    }

    @Test(timeout = 4000)
    public void alwaysOnTargetIsHandledOncePerBreakWithoutStopping() throws Exception {
        invokeStop();
        invokeStop();

        assertEquals(true, getField("pluginStopTriggered"));
        assertEquals(false, getField("pluginRestartPending"));
        assertEquals(PluginStopOption.NONE_VALUE, getField("stoppedPluginClassName"));
        assertFalse(Microbot.pauseAllScripts.get());
        verify(pluginManager, never()).stopPlugin(any(Plugin.class));
        verify(pluginManager, never()).setPluginEnabled(any(Plugin.class), anyBoolean());
    }

    private void invokeStop() throws Exception {
        Method method = BreakHandlerV2Script.class.getDeclaredMethod("stopConfiguredPluginIfNeeded");
        method.setAccessible(true);
        method.invoke(script);
    }

    private void setField(String name, Object value) throws Exception {
        Field field = BreakHandlerV2Script.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(script, value);
    }

    private Object getField(String name) throws Exception {
        Field field = BreakHandlerV2Script.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(script);
    }

    private static Object swapPluginManager(Object value) throws Exception {
        Field field = Microbot.class.getDeclaredField("pluginManager");
        field.setAccessible(true);
        Object previous = field.get(null);
        field.set(null, value);
        return previous;
    }
}
