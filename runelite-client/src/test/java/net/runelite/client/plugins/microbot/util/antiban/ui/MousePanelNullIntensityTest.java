package net.runelite.client.plugins.microbot.util.antiban.ui;

import net.runelite.client.plugins.microbot.util.antiban.Rs2Antiban;
import net.runelite.client.plugins.microbot.util.antiban.enums.ActivityIntensity;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import javax.swing.JLabel;
import java.lang.reflect.Field;

import static org.junit.Assert.assertEquals;

public class MousePanelNullIntensityTest {

	@Before
	public void setUp() {
		Rs2Antiban.resetAntibanSettings(true);
	}

	@After
	public void tearDown() {
		Rs2Antiban.resetAntibanSettings(true);
	}

	@Test
	public void updateValuesFallsBackToExtremeWhenIntensityIsSetToNull() throws Exception {
		MousePanel panel = new MousePanel();
		Rs2Antiban.setActivityIntensity(ActivityIntensity.LOW);
		panel.updateValues();
		assertEquals("Mouse Speed: " + ActivityIntensity.LOW.getName(), speedLabel(panel).getText());

		Rs2Antiban.setActivityIntensity(null);
		panel.updateValues();

		assertEquals(ActivityIntensity.EXTREME, Rs2Antiban.getActivityIntensity());
		assertEquals("Mouse Speed: " + ActivityIntensity.EXTREME.getName(), speedLabel(panel).getText());
	}

	private static JLabel speedLabel(MousePanel panel) throws Exception {
		Field field = MousePanel.class.getDeclaredField("mouseSpeedLabel");
		field.setAccessible(true);
		return (JLabel) field.get(panel);
	}
}
