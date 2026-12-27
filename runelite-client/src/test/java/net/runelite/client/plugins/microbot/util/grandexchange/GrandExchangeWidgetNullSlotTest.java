package net.runelite.client.plugins.microbot.util.grandexchange;

import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.plugins.microbot.util.widget.Rs2Widget;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class GrandExchangeWidgetNullSlotTest {
	@Test
	public void getSlotReturnsNullForNullSlot() {
		assertNull(GrandExchangeWidget.getSlot(null));
	}

	@Test
	public void getOfferBuyButtonReturnsNullForNullSlot() {
		assertNull(GrandExchangeWidget.getOfferBuyButton(null));
	}

	@Test
	public void getOfferSellButtonReturnsNullForNullSlot() {
		assertNull(GrandExchangeWidget.getOfferSellButton(null));
	}

	@Test
	public void getConfirmReturnsNullWhenOfferContainerMissing() {
		try (MockedStatic<Rs2Widget> widgets = Mockito.mockStatic(Rs2Widget.class)) {
			widgets.when(() -> Rs2Widget.getWidget(InterfaceID.GE_OFFERS, 26)).thenReturn(null);
			assertNull(GrandExchangeWidget.getConfirm());
		}
	}

	@Test
	public void getConfirmReturnsNullWhenOfferContainerHasNoDynamicChildren() {
		Widget container = mock(Widget.class);
		when(container.getDynamicChildren()).thenReturn(null);
		try (MockedStatic<Rs2Widget> widgets = Mockito.mockStatic(Rs2Widget.class)) {
			widgets.when(() -> Rs2Widget.getWidget(InterfaceID.GE_OFFERS, 26)).thenReturn(container);
			assertNull(GrandExchangeWidget.getConfirm());
		}
	}

	@Test
	public void getConfirmFindsButtonInOfferContainer() {
		Widget container = mock(Widget.class);
		Widget button = mock(Widget.class);
		when(container.getDynamicChildren()).thenReturn(new Widget[]{button});
		try (MockedStatic<Rs2Widget> widgets = Mockito.mockStatic(Rs2Widget.class)) {
			widgets.when(() -> Rs2Widget.getWidget(InterfaceID.GE_OFFERS, 26)).thenReturn(container);
			widgets.when(() -> Rs2Widget.findWidget(eq("Confirm"), anyList(), anyBoolean())).thenReturn(button);
			assertSame(button, GrandExchangeWidget.getConfirm());
		}
	}

	@Test
	public void getCollectButtonsSkipsNullChildren() {
		Widget parent = mock(Widget.class);
		Widget button = mock(Widget.class);
		when(button.getActions()).thenReturn(new String[]{null, "Collect"});
		when(parent.getChildren()).thenReturn(new Widget[]{null, button, null});
		try (MockedStatic<Rs2Widget> widgets = Mockito.mockStatic(Rs2Widget.class)) {
			widgets.when(() -> Rs2Widget.isWidgetVisible(InterfaceID.GE_OFFERS, 24)).thenReturn(true);
			widgets.when(() -> Rs2Widget.getWidget(InterfaceID.GE_OFFERS, 24)).thenReturn(parent);
			assertArrayEquals(new Widget[]{button}, GrandExchangeWidget.getCollectButtons());
		}
	}

	@Test
	public void getCollectButtonsReturnsEmptyWhenAllChildrenNull() {
		Widget parent = mock(Widget.class);
		when(parent.getChildren()).thenReturn(new Widget[]{null, null});
		try (MockedStatic<Rs2Widget> widgets = Mockito.mockStatic(Rs2Widget.class)) {
			widgets.when(() -> Rs2Widget.isWidgetVisible(InterfaceID.GE_OFFERS, 24)).thenReturn(true);
			widgets.when(() -> Rs2Widget.getWidget(InterfaceID.GE_OFFERS, 24)).thenReturn(parent);
			assertEquals(0, GrandExchangeWidget.getCollectButtons().length);
		}
	}
}
