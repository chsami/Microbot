package net.runelite.client.plugins.microbot.util.input;

import java.awt.Canvas;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicInteger;
import net.runelite.api.Client;
import net.runelite.api.Point;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.util.mouse.BotEventGuard;
import net.runelite.client.plugins.microbot.util.mouse.VirtualMouse;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** A guarded click asks its guard on the dispatching thread, right before the press, and presses only on true. */
public class VirtualMouseGuardedClickTest
{
	private final AtomicInteger presses = new AtomicInteger();
	private final AtomicInteger asked = new AtomicInteger();
	private Object previousClient;
	private Object previousNaturalMouse;

	@Before
	public void before() throws Exception
	{
		Canvas canvas = new Canvas();
		canvas.addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				if (BotEventGuard.isSynthetic())
				{
					presses.incrementAndGet();
				}
			}
		});
		Client client = mock(Client.class);
		when(client.getCanvas()).thenReturn(canvas);
		when(client.isClientThread()).thenReturn(false);
		when(client.isStretchedEnabled()).thenReturn(false);
		previousClient = swapStatic("client", client);
		previousNaturalMouse = swapStatic("naturalMouse", null);
		PointerState.reset();
		InputArbiter.resetForTest();
		AwtEmitter.resetHeldButtonsForTest();
	}

	@After
	public void after() throws Exception
	{
		swapStatic("client", previousClient);
		swapStatic("naturalMouse", previousNaturalMouse);
		PointerState.reset();
		InputArbiter.resetForTest();
		AwtEmitter.resetHeldButtonsForTest();
		while (BotEventGuard.isSynthetic())
		{
			BotEventGuard.end();
		}
	}

	@Test(timeout = 10_000)
	public void guardFalseSendsNoPress()
	{
		new VirtualMouse().click(new Point(100, 50), () -> asked.incrementAndGet() < 0);
		assertEquals(1, asked.get());
		assertEquals(0, presses.get());
	}

	@Test(timeout = 10_000)
	public void guardTruePressesOnce()
	{
		new VirtualMouse().click(new Point(100, 50), () -> asked.incrementAndGet() > 0);
		assertEquals(1, asked.get());
		assertEquals(1, presses.get());
	}

	private static Object swapStatic(String name, Object value) throws Exception
	{
		Field field = Microbot.class.getDeclaredField(name);
		field.setAccessible(true);
		Object previous = field.get(null);
		field.set(null, value);
		return previous;
	}
}
