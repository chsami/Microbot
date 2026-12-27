package net.runelite.client.plugins.microbot.util.antiban.ui;

import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.util.antiban.Rs2Antiban;
import net.runelite.client.plugins.microbot.util.antiban.enums.Activity;
import net.runelite.client.plugins.microbot.util.antiban.enums.Category;
import net.runelite.client.plugins.microbot.util.antiban.enums.PlayStyle;
import org.junit.After;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import javax.swing.JLabel;
import java.lang.reflect.Field;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mockStatic;

public class MasterPanelLoadSettingsTest {

	@After
	public void tearDown() {
		Rs2Antiban.resetAntibanSettings(true);
	}

	@Test
	public void loadSettingsSurvivesResetBetweenPlayStyleReads() throws Exception {
		Rs2Antiban.resetAntibanSettings(true);
		MasterPanel panel = new MasterPanel();
		PlayStyle.CAUTIOUS.resetPlayStyle();
		Rs2Antiban.setPlayStyle(PlayStyle.CAUTIOUS);

		try (MockedStatic<Microbot> microbot = mockStatic(Microbot.class);
			 MockedStatic<Rs2Antiban> antiban = mockStatic(Rs2Antiban.class, Mockito.CALLS_REAL_METHODS)) {
			microbot.when(Microbot::isLoggedIn).thenReturn(true);
			antiban.when(Rs2Antiban::getPlayStyle).thenAnswer(invocation -> {
				Object current = invocation.callRealMethod();
				Rs2Antiban.resetAntibanSettings(true);
				return current;
			});
			antiban.when(Rs2Antiban::getCategory).thenReturn(Category.SKILLING_WOODCUTTING, (Category) null);
			antiban.when(Rs2Antiban::getActivity).thenReturn(Activity.GENERAL_WOODCUTTING, (Activity) null);

			panel.loadSettings();
		}

		assertNull(Rs2Antiban.getPlayStyle());
		assertEquals("Play Style: " + PlayStyle.CAUTIOUS.getName(), label(panel, "playStyleLabel").getText());
		assertTrue(label(panel, "playStyleChangeLabel").getText().matches("Play Style Change: \\d{2}:\\d{2}"));
		assertEquals("Category: " + Category.SKILLING_WOODCUTTING.getName(), label(panel, "profileLabel").getText());
		assertEquals("Activity: " + Activity.GENERAL_WOODCUTTING.getMethod(), label(panel, "activityLabel").getText());
	}

	private static JLabel label(MasterPanel panel, String name) throws Exception {
		Field field = MasterPanel.class.getDeclaredField(name);
		field.setAccessible(true);
		return (JLabel) field.get(panel);
	}
}
