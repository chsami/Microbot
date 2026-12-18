package net.runelite.client.plugins.microbot;

import java.awt.Canvas;
import java.awt.Component;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;
import net.runelite.api.Client;
import net.runelite.client.plugins.microbot.util.input.AwtEmitter;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.ClientUI;
import net.runelite.client.ui.NavigationButton;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class InputSelectorToolbarOrderTest
{
	private Component game;
	private Object previousGame;
	private Object previousClient;
	private boolean focusableBefore;
	private TreeSet<NavigationButton> toolbar;
	private InputSelector selector;

	@Before
	public void before() throws Exception
	{
		assertFalse("fixture: a previous test left scripts paused", ScriptPauseController.isPaused());
		game = new Canvas();
		previousGame = swap(ClientUI.class, "client", game);
		Client client = mock(Client.class);
		when(client.getCanvas()).thenReturn(new Canvas());
		previousClient = swap(Microbot.class, "client", client);
		focusableBefore = focusableSetting().getBoolean(null);

		toolbar = new TreeSet<>(comparator());
		toolbar.add(button(0, "Enable 'Semi-Auto' Questing"));
		toolbar.add(button(0, "Join Discord"));
		toolbar.add(button(0, "Take screenshot"));
		toolbar.add(button(90, "Report a problem"));
		toolbar.add(button(95, "Show console"));

		ClientToolbar clientToolbar = mock(ClientToolbar.class);
		doAnswer(invocation -> toolbar.add(invocation.getArgument(0))).when(clientToolbar).addNavigation(any());
		doAnswer(invocation -> toolbar.remove(invocation.getArgument(0))).when(clientToolbar).removeNavigation(any());
		selector = new InputSelector(clientToolbar);
	}

	@After
	public void after() throws Exception
	{
		selector.shutDown();
		swap(ClientUI.class, "client", previousGame);
		swap(Microbot.class, "client", previousClient);
		AwtEmitter.setCanvasFocusable(focusableBefore);
	}

	@Test
	public void inputButtonKeepsItsToolbarSlotWhenToggled()
	{
		int slot = inputSlot();
		assertEquals("Disable Input", tooltipAt(slot));

		selector.disableClick();
		assertEquals("Enable Input", tooltipAt(slot));
		assertEquals(slot, inputSlot());

		selector.enableClick();
		assertEquals("Disable Input", tooltipAt(slot));
		assertEquals(slot, inputSlot());
	}

	@Test
	public void inputButtonSitsRightBeforeThePauseButton()
	{
		assertEquals(pauseSlot() - 1, inputSlot());
		selector.disableClick();
		assertEquals(pauseSlot() - 1, inputSlot());
	}

	private int inputSlot()
	{
		List<String> tooltips = tooltips();
		int disable = tooltips.indexOf("Disable Input");
		return disable >= 0 ? disable : tooltips.indexOf("Enable Input");
	}

	private int pauseSlot()
	{
		List<String> tooltips = tooltips();
		for (int i = 0; i < tooltips.size(); i++)
		{
			if (tooltips.get(i).startsWith("Pause all scripts"))
			{
				return i;
			}
		}
		return -1;
	}

	private String tooltipAt(int slot)
	{
		return tooltips().get(slot);
	}

	private List<String> tooltips()
	{
		List<String> tooltips = new ArrayList<>();
		for (NavigationButton button : toolbar)
		{
			tooltips.add(button.getTooltip());
		}
		return tooltips;
	}

	private static NavigationButton button(int priority, String tooltip)
	{
		return NavigationButton.builder().tab(false).priority(priority).tooltip(tooltip).build();
	}

	@SuppressWarnings("unchecked")
	private static Comparator<NavigationButton> comparator() throws Exception
	{
		Field field = Class.forName("net.runelite.client.ui.ClientToolbarPanel").getDeclaredField("COMPARATOR");
		field.setAccessible(true);
		return (Comparator<NavigationButton>) field.get(null);
	}

	private static Field focusableSetting() throws NoSuchFieldException
	{
		Field field = AwtEmitter.class.getDeclaredField("focusableSetting");
		field.setAccessible(true);
		return field;
	}

	private static Object swap(Class<?> owner, String name, Object value) throws Exception
	{
		Field field = owner.getDeclaredField(name);
		field.setAccessible(true);
		Object old = field.get(null);
		field.set(null, value);
		return old;
	}
}
