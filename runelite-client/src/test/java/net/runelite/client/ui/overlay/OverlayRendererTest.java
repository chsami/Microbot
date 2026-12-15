package net.runelite.client.ui.overlay;

import com.google.inject.Guice;
import com.google.inject.testing.fieldbinder.Bind;
import com.google.inject.testing.fieldbinder.BoundFieldModule;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;
import javax.inject.Inject;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.client.chat.ChatMessageManager;
import net.runelite.client.config.FontType;
import net.runelite.client.config.RuneLiteConfig;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.input.KeyManager;
import net.runelite.client.input.MouseManager;
import net.runelite.client.ui.ClientUI;
import static org.junit.Assert.assertTrue;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import static org.mockito.Mockito.when;
import org.mockito.junit.MockitoJUnitRunner;

@RunWith(MockitoJUnitRunner.class)
public class OverlayRendererTest
{
	@Inject
	private OverlayRenderer overlayRenderer;

	@Mock @Bind
	private Client client;

	@Mock @Bind
	private OverlayManager overlayManager;

	@Mock @Bind
	private RuneLiteConfig runeLiteConfig;

	@Mock @Bind
	private MouseManager mouseManager;

	@Mock @Bind
	private KeyManager keyManager;

	@Mock @Bind
	private ClientUI clientUI;

	@Mock @Bind
	private EventBus eventBus;

	@Mock @Bind
	private ChatMessageManager chatMessageManager;

	@Mock @Bind
	private SnapCorners snapCorners;

	@Test
	public void overlayBuiltAgainstARemovedApiDoesNotStopTheFrame()
	{
		Guice.createInjector(BoundFieldModule.of(this)).injectMembers(this);
		when(client.getGameState()).thenReturn(GameState.LOGGED_IN);
		when(client.getRealDimensions()).thenReturn(new Dimension(800, 600));
		when(runeLiteConfig.dynamicOverlayFont()).thenReturn(FontType.REGULAR);
		when(runeLiteConfig.tooltipFont()).thenReturn(FontType.REGULAR);
		when(runeLiteConfig.interfaceFont()).thenReturn(FontType.REGULAR);

		boolean[] nextRendered = new boolean[1];
		Overlay stale = new Overlay()
		{
			@Override
			public Dimension render(Graphics2D graphics)
			{
				throw new NoSuchMethodError("drawOutline");
			}
		};
		Overlay next = new Overlay()
		{
			@Override
			public Dimension render(Graphics2D graphics)
			{
				nextRendered[0] = true;
				return null;
			}
		};
		stale.setPosition(OverlayPosition.DYNAMIC);
		next.setPosition(OverlayPosition.DYNAMIC);
		when(overlayManager.getLayer(OverlayLayer.ABOVE_SCENE)).thenReturn(List.of(stale, next));

		overlayRenderer.renderOverlayLayer(new BufferedImage(10, 10, BufferedImage.TYPE_INT_ARGB).createGraphics(), OverlayLayer.ABOVE_SCENE);

		assertTrue(nextRendered[0]);
	}
}
