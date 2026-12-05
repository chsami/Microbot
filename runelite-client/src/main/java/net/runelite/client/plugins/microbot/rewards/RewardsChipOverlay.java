package net.runelite.client.plugins.microbot.rewards;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.function.Supplier;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

final class RewardsChipOverlay extends Overlay
{
	static final int HEIGHT = 28;

	private final Supplier<RewardsArt> art;
	private volatile boolean enabled;
	private volatile RewardsState state;
	private BufferedImage image;
	private RewardsState drawn;

	RewardsChipOverlay(Supplier<RewardsArt> art)
	{
		this.art = art;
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
		if (s.atRisk)
		{
			double pulse = 0.5 + 0.5 * Math.sin(System.nanoTime() / 1e9 * Math.PI * 2 / 1.6);
			RewardsArt made = art.get();
			graphics.setColor(RewardsArt.alpha(made.atRisk, 0.4 + 0.6 * pulse));
			graphics.setStroke(new BasicStroke(2f));
			graphics.draw(new RoundRectangle2D.Double(1, 1, shown.getWidth() - 2, shown.getHeight() - 2, HEIGHT, HEIGHT));
		}
		return new Dimension(shown.getWidth(), shown.getHeight());
	}

	private synchronized BufferedImage image(RewardsState s)
	{
		if (image != null && drawn == s)
		{
			return image;
		}
		RewardsArt made = art.get();
		String streak = String.valueOf(s.streak);
		String prisms = String.valueOf(s.prisms);
		BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
		Graphics2D p = probe.createGraphics();
		p.setFont(CelebrationScene.LABEL);
		FontMetrics fm = p.getFontMetrics();
		int width = 8 + 20 + fm.stringWidth(streak) + 10 + 18 + fm.stringWidth(prisms) + 10 + (s.chests.isEmpty() ? 0 : 10);
		p.dispose();
		BufferedImage next = new BufferedImage(width, HEIGHT, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = next.createGraphics();
		RewardsArt.smooth(g);
		RoundRectangle2D pill = new RoundRectangle2D.Double(0.5, 0.5, width - 1, HEIGHT - 1, HEIGHT, HEIGHT);
		g.setPaint(new GradientPaint(0, 0, RewardsArt.alpha(made.panelHi, 0.95), 0, HEIGHT, RewardsArt.alpha(made.panel, 0.95)));
		g.fill(pill);
		g.setColor(RewardsArt.alpha(made.ink, 0.9));
		g.draw(pill);
		double fill = s.goal <= 0 ? 0 : Math.min(1, s.todaySparks / (double) s.goal);
		g.setColor(RewardsArt.alpha(made.tokens.color("goalA"), 0.9));
		g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(new java.awt.geom.Arc2D.Double(4, 4, HEIGHT - 8, HEIGHT - 8, 90, -360 * fill, java.awt.geom.Arc2D.OPEN));
		String tier = s.flameTier == null ? RewardsArt.flameTier(s.streak) : s.flameTier;
		made.flame(g, tier, 14, HEIGHT - 6, 18, 0, 0, 0);
		g.setFont(CelebrationScene.LABEL);
		g.setColor(Color.WHITE);
		int x = 28;
		g.drawString(streak, x, 18);
		x += g.getFontMetrics().stringWidth(streak) + 10;
		made.prism(g, x, 6, 15);
		x += 18;
		g.drawString(prisms, x, 18);
		x += g.getFontMetrics().stringWidth(prisms) + 6;
		if (!s.chests.isEmpty())
		{
			g.setColor(made.spark);
			g.fill(new java.awt.geom.Ellipse2D.Double(x, 10, 7, 7));
		}
		g.dispose();
		image = next;
		drawn = s;
		return next;
	}
}
