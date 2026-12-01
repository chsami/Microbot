package net.runelite.client.plugins.microbot.util.events;

import java.lang.reflect.Field;
import java.util.function.Supplier;
import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.ScriptPauseController;
import net.runelite.client.plugins.microbot.util.input.InputArbiter;
import net.runelite.client.plugins.microbot.util.widget.Rs2Widget;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

public class WelcomeScreenDismissTest
{
	private Client client;
	private Widget play;
	private Widget ribbon;
	private Widget banner;
	private long now;
	private boolean paused;
	private boolean human;
	private MockedStatic<Rs2Widget> rs2Widget;
	private MockedStatic<ScriptPauseController> pauseController;
	private MockedStatic<InputArbiter> inputArbiter;

	@Before
	public void before()
	{
		client = mock(Client.class);
		play = mock(Widget.class);
		ribbon = mock(Widget.class);
		banner = mock(Widget.class);
		when(client.getWidget(InterfaceID.WelcomeScreen.PLAY)).thenReturn(play);
		when(client.getWidget(InterfaceID.WelcomeScreen.URL)).thenReturn(ribbon);
		when(client.getWidget(InterfaceID.WelcomeScreen.BANNER)).thenReturn(banner);
		when(banner.isHidden()).thenReturn(true); // as after setHidden(true)
		now = 1_000_000;
		paused = false;
		human = false;
		WelcomeScreenDismiss.resetForTest();
		WelcomeScreenDismiss.nowMillis = () -> now;
		rs2Widget = mockStatic(Rs2Widget.class);
		pauseController = mockStatic(ScriptPauseController.class);
		pauseController.when(ScriptPauseController::isPaused).thenAnswer(call -> paused);
		inputArbiter = mockStatic(InputArbiter.class);
		inputArbiter.when(InputArbiter::isHuman).thenAnswer(call -> human);
	}

	@After
	public void after()
	{
		rs2Widget.close();
		pauseController.close();
		inputArbiter.close();
		WelcomeScreenDismiss.resetForTest();
	}

	@Test
	public void clicksVisiblePlayOnce()
	{
		assertTrue(WelcomeScreenDismiss.dismiss(client));
		rs2Widget.verify(() -> Rs2Widget.clickWidget(play), times(1));
	}

	@Test
	public void secondCallWithinCooldownDoesNotClick()
	{
		assertTrue(WelcomeScreenDismiss.dismiss(client));
		now += WelcomeScreenDismiss.COOLDOWN_MS - 1;
		assertFalse(WelcomeScreenDismiss.dismiss(client));
		now += 1;
		assertTrue(WelcomeScreenDismiss.dismiss(client));
		rs2Widget.verify(() -> Rs2Widget.clickWidget(play), times(2));
	}

	@Test
	public void hiddenPlayNotClicked()
	{
		when(play.isHidden()).thenReturn(true);
		assertFalse(WelcomeScreenDismiss.isVisible(client));
		assertFalse(WelcomeScreenDismiss.dismiss(client));
		rs2Widget.verify(() -> Rs2Widget.clickWidget(any(Widget.class)), never());
	}

	@Test
	public void bannerNotHiddenNotClickedAndNotOnCooldown()
	{
		when(banner.isHidden()).thenReturn(false);
		assertFalse(WelcomeScreenDismiss.dismiss(client));
		rs2Widget.verify(() -> Rs2Widget.clickWidget(any(Widget.class)), never());

		when(banner.isHidden()).thenReturn(true);
		assertTrue(WelcomeScreenDismiss.dismiss(client));
	}

	@Test
	public void pausedNotClicked()
	{
		paused = true;
		assertFalse(WelcomeScreenDismiss.dismiss(client));
		rs2Widget.verify(() -> Rs2Widget.clickWidget(any(Widget.class)), never());
	}

	@Test
	public void humanNotClicked()
	{
		human = true;
		assertFalse(WelcomeScreenDismiss.dismiss(client));
		rs2Widget.verify(() -> Rs2Widget.clickWidget(any(Widget.class)), never());
	}

	@Test
	public void pauseAllScriptsAloneDoesNotBlock()
	{
		Microbot.pauseAllScripts.set(true);
		try
		{
			assertTrue(WelcomeScreenDismiss.dismiss(client));
		}
		finally
		{
			Microbot.pauseAllScripts.set(false);
		}
	}

	@Test
	public void clearsRibbonListenersBeforeClick()
	{
		rs2Widget.when(() -> Rs2Widget.clickWidget(play)).thenAnswer(call ->
		{
			verify(ribbon).setOnClickListener((Object[]) null);
			verify(ribbon).setOnOpListener((Object[]) null);
			verify(banner).setHidden(true);
			return true;
		});
		assertTrue(WelcomeScreenDismiss.dismiss(client));
		rs2Widget.verify(() -> Rs2Widget.clickWidget(play), times(1));
	}

	@Test
	@SuppressWarnings("unchecked")
	public void welcomeScreenEventClicksThroughDismiss() throws Exception
	{
		ClientThread clientThread = mock(ClientThread.class);
		Object previousClient = swapStatic("client", client);
		Object previousClientThread = swapStatic("clientThread", clientThread);
		try
		{
			when(clientThread.invoke(any(Supplier.class))).thenAnswer(call -> ((Supplier<Object>) call.getArgument(0)).get());

			new WelcomeScreenEvent().execute();
			new WelcomeScreenEvent().execute();

			rs2Widget.verify(() -> Rs2Widget.clickWidget(play), times(1));
		}
		finally
		{
			swapStatic("client", previousClient);
			swapStatic("clientThread", previousClientThread);
		}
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
