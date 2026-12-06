package net.runelite.client.plugins.microbot.rewards;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.util.Locale;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

final class RewardsChipOverlay extends Overlay
{
	static final int WIDTH = 148;
	static final int HEIGHT = 30;
	static final int BOOST_W = 20;

	private volatile boolean enabled;
	private volatile RewardsState state;
	private BufferedImage image;
	private RewardsState drawn;
	private int drawnScale;

	RewardsChipOverlay()
	{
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
			}
		}
	}

	void state(RewardsState next)
	{
		state = next;
	}

	boolean showing()
	{
		RewardsState s = state;
		return enabled && s != null && !s.gated();
	}

	@Override
	public Dimension render(Graphics2D graphics)
	{
		RewardsState s = state;
		if (!enabled || s == null || s.gated())
		{
			return null;
		}
		int k = CasinoAtlas.deviceScale(graphics) > CasinoAtlas.USE_2X ? 2 : 1;
		BufferedImage shown;
		if (CasinoAtlas.get().usable("core"))
		{
			shown = image(s, k);
		}
		else
		{
			CasinoAtlas.get().loadAsync("core");
			synchronized (this)
			{
				shown = image;
			}
			if (shown == null)
			{
				return null;
			}
		}
		int w = shown.getWidth() / k;
		int h = shown.getHeight() / k;
		Object hint = graphics.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
		graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		graphics.drawImage(shown, 0, 0, w, h, null);
		if (hint != null)
		{
			graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, hint);
		}
		return new Dimension(w, h);
	}

	synchronized BufferedImage image(RewardsState s, int k)
	{
		if (image != null && drawn == s && drawnScale == k)
		{
			return image;
		}
		image = draw(s, k);
		drawn = s;
		drawnScale = k;
		return image;
	}

	static int width(RewardsState s)
	{
		return WIDTH + (s.boosts.isEmpty() ? 0 : BOOST_W) + Math.max(0, (int) Math.ceil(CasinoDraw.measure(prisms(s.prisms), prismText()) - 44));
	}

	static String prisms(long value)
	{
		return String.format(Locale.ENGLISH, "%,d", value);
	}

	private static CasinoDraw.Text prismText()
	{
		return CasinoDraw.Text.of(12, 800, CasinoDraw.WHITE).left();
	}

	static BufferedImage draw(RewardsState s, int k)
	{
		int w = width(s);
		int h = HEIGHT;
		BufferedImage out = new BufferedImage((w + 4) * k, (h + 4) * k, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = out.createGraphics();
		g.scale(k, k);
		CasinoDraw.quality(g);
		chip(g, 0, 0, w, h, s);
		g.dispose();
		return out;
	}

	static void chip(Graphics2D g, double x, double y, double w, double h, RewardsState s)
	{
		CasinoAtlas atlas = CasinoAtlas.get();
		g.setColor(new Color(0, 0, 0, 90));
		g.fill(CasinoDraw.rr(x + 1, y + 2, w, h, 7));
		g.setColor(new Color(0x0C0A09));
		g.fill(CasinoDraw.rr(x, y, w, h, 7));
		CasinoDraw.tile(g, x + 3, y + 3, w - 6, h - 6, 5, new Color(0, 0, 0, 51), null);
		atlas.nine(g, "frame.iron.s", x, y, w, h, 1);
		String tier = s.streak <= 0 ? "out" : s.flameTier == null ? CasinoScene.flameTierOf(s.streak) : s.flameTier;
		if (!atlas.has("flame." + tier + ".s"))
		{
			tier = "blaze";
		}
		if (s.atRisk)
		{
			atlas.draw(g, "glow.gold", x + 17, y + 15, .7, .7, 0, 1, 1, true);
		}
		atlas.draw(g, "flame." + tier + ".s", x + 17, y + 14, 1);
		CasinoDraw.goldText(g, String.valueOf(s.streak), x + 29, y + 15.5, 13, false, -1);
		double px = x + 64;
		atlas.draw(g, "prism.s", px, y + 15, .95);
		CasinoDraw.text(g, prisms(s.prisms), px + 10, y + 15.5, prismText());
		double right = x + w - 16;
		if (!s.boosts.isEmpty())
		{
			atlas.draw(g, "word.2X", right - 22, y + 15, .32);
		}
		double frac = s.goal <= 0 ? 0 : Math.min(1, s.todaySparks / (double) s.goal);
		g.setStroke(new BasicStroke(3.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.setColor(new Color(0x0E0C0B));
		g.draw(new Ellipse2D.Double(right - 7.5, y + 15 - 7.5, 15, 15));
		if (frac > 0)
		{
			g.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
			g.setColor(frac >= 1 ? new Color(0xFFC23A) : new Color(0xFF4A1A));
			g.draw(new Arc2D.Double(right - 7.5, y + 15 - 7.5, 15, 15, 90, -360 * frac, Arc2D.OPEN));
		}
		if (s.atRisk)
		{
			g.setStroke(new BasicStroke(1.6f));
			g.setColor(CasinoDraw.AT_RISK);
			g.draw(new Ellipse2D.Double(right - 11, y + 4, 22, 22));
			CasinoDraw.text(g, "!", right, y + 15.5, CasinoDraw.Text.of(10, 900, CasinoDraw.AT_RISK));
		}
		if (!s.chests.isEmpty())
		{
			Shape dot = new Ellipse2D.Double(x + w - 8, y, 8, 8);
			g.setPaint(CasinoDraw.goldFlat(y, y + 8));
			g.fill(dot);
			g.setStroke(new BasicStroke(1f));
			g.setColor(CasinoDraw.INK);
			g.draw(dot);
		}
	}
}
