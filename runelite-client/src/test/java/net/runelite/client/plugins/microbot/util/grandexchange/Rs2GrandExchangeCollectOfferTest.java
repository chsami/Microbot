package net.runelite.client.plugins.microbot.util.grandexchange;

import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.util.Global;
import net.runelite.client.plugins.microbot.util.menu.NewMenuEntry;
import net.runelite.client.plugins.microbot.util.misc.Rs2UiHelper;
import net.runelite.client.plugins.microbot.util.widget.Rs2Widget;
import org.junit.Test;
import org.mockito.Answers;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class Rs2GrandExchangeCollectOfferTest {
	@Test
	public void clicksTheRemainingBoxAtItsOwnIndexWhenTheFirstBoxIsNull() {
		assertEquals(List.of(3), collectedIndexes(mock(Widget.class), mock(Widget.class), null, box(3)));
	}

	@Test
	public void clicksBothBoxesAtTheirOwnIndex() {
		assertEquals(List.of(2, 3), collectedIndexes(mock(Widget.class), mock(Widget.class), box(2), box(3)));
	}

	private static Widget box(int index) {
		Widget box = mock(Widget.class);
		when(box.getIndex()).thenReturn(index);
		when(box.getActions()).thenReturn(new String[]{null, "Collect", "Bank"});
		return box;
	}

	private static List<Integer> collectedIndexes(Widget... children) {
		Widget itemName = mock(Widget.class);
		when(itemName.getText()).thenReturn("Oak plank");
		Widget slot = mock(Widget.class);
		when(slot.getChild(19)).thenReturn(itemName);
		Widget parent = mock(Widget.class);
		when(parent.getChildren()).thenReturn(children);
		try (MockedStatic<Microbot> microbot = Mockito.mockStatic(Microbot.class);
			 MockedStatic<Rs2UiHelper> uiHelper = Mockito.mockStatic(Rs2UiHelper.class);
			 MockedStatic<Rs2Widget> widgets = Mockito.mockStatic(Rs2Widget.class);
			 MockedStatic<Global> global = Mockito.mockStatic(Global.class, invocation ->
				 invocation.getMethod().getReturnType() == boolean.class ? true : Answers.RETURNS_DEFAULTS.answer(invocation)))
		{
			ClientThread clientThread = mock(ClientThread.class);
			when(clientThread.runOnClientThreadOptional(any())).thenAnswer(invocation ->
				Optional.ofNullable(((Callable<?>) invocation.getArgument(0)).call()));
			microbot.when(Microbot::getClientThread).thenReturn(clientThread);
			widgets.when(() -> Rs2Widget.getWidget(InterfaceID.GE_OFFERS, 7)).thenReturn(slot);
			widgets.when(() -> Rs2Widget.getWidget(InterfaceID.GE_OFFERS, 24)).thenReturn(parent);
			widgets.when(() -> Rs2Widget.isWidgetVisible(InterfaceID.GE_OFFERS, 15)).thenReturn(true);
			widgets.when(() -> Rs2Widget.isWidgetVisible(InterfaceID.GE_OFFERS, 24)).thenReturn(true);

			assertTrue(Rs2GrandExchange.collectOffer(GrandExchangeSlots.ONE, true));

			ArgumentCaptor<NewMenuEntry> entries = ArgumentCaptor.forClass(NewMenuEntry.class);
			int boxes = (int) Arrays.stream(children).filter(c -> c != null && c.getActions() != null).count();
			microbot.verify(() -> Microbot.doInvoke(entries.capture(), any()), Mockito.times(boxes + 1));
			return entries.getAllValues().stream()
				.filter(entry -> "Bank".equals(entry.getOption()))
				.map(NewMenuEntry::getParam0)
				.collect(Collectors.toList());
		}
	}
}
