package net.runelite.client.plugins.microbot.util.settings;

import net.runelite.api.Client;
import net.runelite.api.widgets.ComponentID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.util.Global;
import net.runelite.client.plugins.microbot.util.tabs.Rs2Tab;
import net.runelite.client.plugins.microbot.util.widget.Rs2Widget;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.function.BooleanSupplier;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

public class Rs2SettingsTurnOffMusicTest
{
	private MockedStatic<Microbot> microbot;
	private MockedStatic<Global> global;
	private MockedStatic<Rs2Tab> tabs;
	private MockedStatic<Rs2Widget> widgets;
	private Client client;

	@Before
	@SuppressWarnings("unchecked")
	public void setUp()
	{
		client = mock(Client.class);
		ClientThread clientThread = mock(ClientThread.class);
		when(clientThread.runOnClientThreadOptional(any(Callable.class)))
			.thenAnswer(inv -> Optional.ofNullable(((Callable<Object>) inv.getArgument(0)).call()));

		microbot = Mockito.mockStatic(Microbot.class);
		microbot.when(Microbot::getClient).thenReturn(client);
		microbot.when(Microbot::getClientThread).thenReturn(clientThread);

		global = Mockito.mockStatic(Global.class);
		global.when(() -> Global.sleepUntil(any(BooleanSupplier.class), anyInt()))
			.thenAnswer(inv -> ((BooleanSupplier) inv.getArgument(0)).getAsBoolean());

		tabs = Mockito.mockStatic(Rs2Tab.class);
		widgets = Mockito.mockStatic(Rs2Widget.class);
	}

	@After
	public void tearDown()
	{
		widgets.close();
		tabs.close();
		global.close();
		microbot.close();
	}

	private Widget slider(Widget... children)
	{
		Widget slider = mock(Widget.class);
		when(slider.getStaticChildren()).thenReturn(children);
		return slider;
	}

	private Widget button(String action)
	{
		Widget button = mock(Widget.class);
		when(button.getActions()).thenReturn(new String[]{action});
		return button;
	}

	private void sliders(Widget music, Widget soundEffect, Widget areaSound)
	{
		when(client.getWidget(ComponentID.SETTINGS_SIDE_MUSIC_SLIDER)).thenReturn(music);
		when(client.getWidget(ComponentID.SETTINGS_SIDE_SOUND_EFFECT_SLIDER)).thenReturn(soundEffect);
		when(client.getWidget(ComponentID.SETTINGS_SIDE_AREA_SOUND_SLIDER)).thenReturn(areaSound);
	}

	@Test
	public void slidersWithoutStaticChildrenDoNotThrowOrClick()
	{
		sliders(slider(), slider(), slider());

		Rs2Settings.turnOffMusic();

		widgets.verify(() -> Rs2Widget.clickWidget(any(Widget.class)), never());
	}

	@Test
	public void missingSliderWidgetDoesNotThrowOrClick()
	{
		sliders(null, slider(button("Mute")), slider(button("Mute")));

		Rs2Settings.turnOffMusic();

		widgets.verify(() -> Rs2Widget.clickWidget(any(Widget.class)), never());
	}

	@Test
	public void loadedSlidersMuteOnlyAudibleChannels()
	{
		Widget music = button("Mute");
		Widget soundEffect = button("Unmute");
		Widget areaSound = button("Mute");
		sliders(slider(music), slider(soundEffect), slider(areaSound));

		Rs2Settings.turnOffMusic();

		widgets.verify(() -> Rs2Widget.clickWidget(music));
		widgets.verify(() -> Rs2Widget.clickWidget(soundEffect), never());
		widgets.verify(() -> Rs2Widget.clickWidget(areaSound));
	}
}
