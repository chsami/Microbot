package net.runelite.client.plugins.microbot.rewards;

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.function.Supplier;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

final class RewardsChipOverlay extends Overlay
{
	static final int HEIGHT = 22;

	private final Supplier<GameAssets> assets;
	private volatile boolean enabled;
	private volatile RewardsState state;
	private OsrsUi ui;
	private BufferedImage image;
	private RewardsState drawn;
	private boolean drawnReal;

	RewardsChipOverlay(Supplier<GameAssets> assets)
	{
		this.assets = assets;
		setPosition(OverlayPosition.TOP_RIGHT);
		setLayer(OverlayLayer.ABOVE_WIDGETS);
		setPriority(PRIORITY_LOW);
	}

	void enabled(boolean on)
	{
		enabled = on;
		if (!on)
		{
			synchronized (this)
			{
				image = null;
				drawn = null;
				ui = null;
			}
		}
	}

	void state(RewardsState next)
	{
		state = next;
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		RewardsState s = state;
		if (!enabled || s == null || s.gated())
		{
			return null;
		}
		BufferedImage shown = image(s);
		graphics.drawImage(shown, 0, 0, null);
		return new Dimension(shown.getWidth(), shown.getHeight());
	}

	synchronized BufferedImage image(RewardsState s)
	{
		if (ui == null)
		{
			ui = new OsrsUi(assets.get());
		}
		boolean real = ui.assets.sprite(OsrsUi.STONE_BG) != null;
		if (image != null && drawn == s && drawnReal == real)
		{
			return image;
		}
		image = draw(ui, PixelArt.get(), s);
		drawn = s;
		drawnReal = real;
		return image;
	}

	static BufferedImage prismIcon(PixelArt art)
	{
		BufferedImage full = art.prism(1);
		BufferedImage small = new BufferedImage(15, 14, BufferedImage.TYPE_INT_ARGB);
		for (int y = 0; y < 14; y++)
		{
			for (int x = 0; x < 15; x++)
			{
				small.setRGB(x, y, full.getRGB(2 + x * 2, 2 + y * 2));
			}
		}
		return small;
	}

	static BufferedImage draw(OsrsUi ui, PixelArt art, RewardsState s)
	{
		String streak = s.atRisk ? s.streak + "!" : String.valueOf(s.streak);
		String prisms = OsrsUi.stack(s.prisms);
		boolean boosted = !s.boosts.isEmpty();
		int streakW = ui.text.width(streak, OsrsText.Face.P11);
		int prismW = ui.text.width(prisms, OsrsText.Face.P11);
		int w = 19 + streakW + 6 + 17 + prismW + 6 + (boosted ? ui.text.width("2x", OsrsText.Face.P11) + 6 : 0) + (s.chests.isEmpty() ? 4 : 10);
		w = Math.max(64, w);
		BufferedImage out = new BufferedImage(w, HEIGHT, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = out.createGraphics();
		ui.stone(g, 0, 0, w, HEIGHT);
		OsrsUi.widgetBox(g, 0, 0, w, HEIGHT);
		g.drawImage(art.flame(s.flameTier, 15, 0), 4, 3, null);
		int x = 19;
		ui.text.draw(g, streak, x, 15, OsrsText.Face.P11, s.atRisk ? OsrsUi.WARN : OsrsUi.YELLOW, OsrsUi.SHADOW, OsrsText.Align.LEFT);
		x += streakW + 6;
		g.drawImage(prismIcon(art), x, 4, null);
		x += 17;
		ui.text.draw(g, prisms, x, 15, OsrsText.Face.P11, OsrsUi.stackColour(s.prisms), OsrsUi.SHADOW, OsrsText.Align.LEFT);
		x += prismW + 6;
		if (boosted)
		{
			ui.text.draw(g, "2x", x, 15, OsrsText.Face.P11, OsrsUi.GREEN, OsrsUi.SHADOW, OsrsText.Align.LEFT);
		}
		if (!s.chests.isEmpty())
		{
			g.setColor(OsrsUi.ORANGE);
			g.fillRect(w - 9, 3, 5, 5);
		}
		g.dispose();
		return out;
	}
}
