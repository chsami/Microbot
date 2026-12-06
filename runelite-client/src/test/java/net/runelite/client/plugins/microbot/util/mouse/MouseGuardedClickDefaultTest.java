package net.runelite.client.plugins.microbot.util.mouse;

import java.awt.Polygon;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import net.runelite.api.Point;
import net.runelite.client.plugins.microbot.util.menu.NewMenuEntry;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

/** A Mouse subclass written before the guarded click (as in Hub plugins) still compiles and gets a working default. */
public class MouseGuardedClickDefaultTest
{
	/** Implements only the abstract methods; does not override click(Point, BooleanSupplier). */
	private static final class OldMouse extends Mouse
	{
		final List<Point> clicks = new ArrayList<>();

		@Override public void setLastClick(Point point) { }
		@Override public Mouse click(int x, int y) { return click(new Point(x, y)); }
		@Override public Mouse click(double x, double y) { return click(new Point((int) x, (int) y)); }
		@Override public Mouse click(Rectangle rectangle) { return this; }
		@Override public Mouse click(int x, int y, boolean rightClick) { return click(new Point(x, y)); }
		@Override public Mouse click(Point point) { clicks.add(point); return this; }
		@Override public Mouse click(Point point, boolean rightClick) { return click(point); }
		@Override public Mouse click(Point point, NewMenuEntry entry) { return click(point); }
		@Override public Mouse click() { return this; }
		@Override public Mouse move(Point point) { return this; }
		@Override public Mouse move(Rectangle rect) { return this; }
		@Override public Mouse move(int x, int y) { return this; }
		@Override public Mouse move(double x, double y) { return this; }
		@Override public Mouse move(Polygon polygon) { return this; }
		@Override public Mouse scrollDown(Point point) { return this; }
		@Override public Mouse scrollUp(Point point) { return this; }
		@Override public Mouse drag(Point startPoint, Point endPoint) { return this; }
		@Override public java.awt.Point getMousePosition() { return null; }
	}

	@Test
	public void defaultGuardedClickClicksWhenTheGuardHolds()
	{
		OldMouse mouse = new OldMouse();
		assertSame(mouse, mouse.click(new Point(365, 250), () -> true));
		assertEquals(1, mouse.clicks.size());
		assertEquals(new Point(365, 250), mouse.clicks.get(0));
	}

	@Test
	public void defaultGuardedClickRefusesWithoutClicking()
	{
		OldMouse mouse = new OldMouse();
		assertSame(mouse, mouse.click(new Point(365, 250), () -> false));
		assertTrue(mouse.clicks.isEmpty());
	}
}
