package net.runelite.client.plugins.microbot.rewards;

import java.awt.AWTEvent;
import java.awt.Component;
import java.awt.EventQueue;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.lang.reflect.Field;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;

public final class ManualStarts
{
	static final long WINDOW_NANOS = 60_000_000_000L;
	private static final Map<Plugin, Long> PENDING = new WeakHashMap<>();

	private ManualStarts()
	{
	}

	public static void toggledOn(Plugin plugin)
	{
		if (plugin == null || !EventQueue.isDispatchThread() || !human(EventQueue.getCurrentEvent()))
		{
			return;
		}
		mark(plugin, System.nanoTime());
	}

	static void mark(Plugin plugin, long now)
	{
		synchronized (PENDING)
		{
			prune(now);
			PENDING.put(plugin, now);
		}
	}

	static String claim(Object script, long now)
	{
		if (script == null)
		{
			return null;
		}
		Plugin owner = null;
		synchronized (PENDING)
		{
			prune(now);
			for (Plugin plugin : PENDING.keySet())
			{
				if (holds(plugin, script))
				{
					owner = plugin;
					break;
				}
			}
			if (owner != null)
			{
				PENDING.remove(owner);
			}
		}
		return owner == null ? null : name(owner);
	}

	public static void forget(Plugin plugin)
	{
		if (plugin == null)
		{
			return;
		}
		synchronized (PENDING)
		{
			PENDING.remove(plugin);
		}
	}

	static void clear()
	{
		synchronized (PENDING)
		{
			PENDING.clear();
		}
	}

	private static void prune(long now)
	{
		Iterator<Long> marks = PENDING.values().iterator();
		while (marks.hasNext())
		{
			if (now - marks.next() > WINDOW_NANOS)
			{
				marks.remove();
			}
		}
	}

	static boolean holds(Plugin plugin, Object script)
	{
		for (Class<?> type = plugin.getClass(); type != null && Plugin.class.isAssignableFrom(type); type = type.getSuperclass())
		{
			for (Field field : type.getDeclaredFields())
			{
				if (field.getType().isPrimitive() || !field.getType().isInstance(script))
				{
					continue;
				}
				try
				{
					field.setAccessible(true);
					if (field.get(plugin) == script)
					{
						return true;
					}
				}
				catch (IllegalAccessException | RuntimeException e)
				{
					continue;
				}
			}
		}
		return false;
	}

	static String name(Plugin plugin)
	{
		PluginDescriptor descriptor = plugin.getClass().getAnnotation(PluginDescriptor.class);
		String name = descriptor == null ? plugin.getClass().getSimpleName() : descriptor.name();
		String plain = name.replaceAll("<[^>]*>", "").replaceFirst("^\\[[^\\]]*]\\s*", "").trim();
		return plain.isEmpty() ? plugin.getClass().getSimpleName() : plain;
	}

	static boolean human(AWTEvent event)
	{
		if (!(event instanceof MouseEvent) && !(event instanceof KeyEvent))
		{
			return false;
		}
		Object source = event.getSource();
		if (!(source instanceof Component))
		{
			return false;
		}
		Component component = (Component) source;
		return !(component instanceof java.awt.Canvas);
	}
}
