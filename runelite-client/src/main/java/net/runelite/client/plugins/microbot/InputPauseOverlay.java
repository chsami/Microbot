package net.runelite.client.plugins.microbot;

import net.runelite.client.plugins.microbot.util.input.InputArbiter;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.TitleComponent;

import javax.inject.Inject;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;

public class InputPauseOverlay extends OverlayPanel {
    @Inject
    InputPauseOverlay(MicrobotPlugin plugin) {
        super(plugin);
        setPosition(OverlayPosition.TOP_RIGHT);
        setLayer(OverlayLayer.ALWAYS_ON_TOP);
    }

    @Override
    public Dimension render(Graphics2D graphics) {
        if (!InputArbiter.isHuman()) {
            return null;
        }

        panelComponent.setPreferredSize(new Dimension(200, 300));
        panelComponent.getChildren().add(TitleComponent.builder()
                .text("Paused for your input")
                .color(Color.YELLOW)
                .build());

        return super.render(graphics);
    }
}
