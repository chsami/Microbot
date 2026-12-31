package net.runelite.client.plugins.microbot;

import net.runelite.client.plugins.microbot.util.input.InputArbiter;
import net.runelite.client.ui.overlay.OverlayLayer;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.awt.Graphics2D;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.mock;

public class InputPauseOverlayTest
{
	private final MicrobotPlugin plugin = mock(MicrobotPlugin.class);
	private final InputPauseOverlay overlay = new InputPauseOverlay(plugin);
	private Graphics2D graphics;

	@Before
	public void before()
	{
		InputArbiter.resetForTest();
		graphics = new BufferedImage(300, 300, BufferedImage.TYPE_INT_ARGB).createGraphics();
	}

	@After
	public void after()
	{
		graphics.dispose();
		InputArbiter.resetForTest();
	}

	@Test
	public void noticeIsDrawnAboveInterfacesWhileOtherMicrobotDrawingStaysUnderThem()
	{
		assertEquals(OverlayLayer.ALWAYS_ON_TOP, overlay.getLayer());
		assertEquals(OverlayLayer.UNDER_WIDGETS, new MicrobotOverlay(plugin, mock(MicrobotConfig.class)).getLayer());
	}

	@Test
	public void noticeIsShownOnlyWhileTheHumanOwnsInput()
	{
		assertNull(overlay.render(graphics));

		InputArbiter.onRealButtonPressed(MouseEvent.BUTTON1);

		assertNotNull(overlay.render(graphics));

		InputArbiter.resetForTest();

		assertNull(overlay.render(graphics));
	}
}
