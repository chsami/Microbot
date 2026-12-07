package net.runelite.client.ui;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RadialGradientPaint;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Random;
import javax.swing.JComponent;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/**
 * Transparent Christmas layer for the splash screen. Installed as the glass pane; only gifts are clickable.
 */
final class SnowOverlay extends JComponent
{
	private static final int CRYSTAL_R = 13;
	private static final Color PILE = new Color(0xf3f8ff);
	private static final Color GOLD = new Color(0xe9c46a);

	private final SnowWorld world = new SnowWorld(new Random(), 30);
	private final BufferedImage logo;
	private final JComponent logoLabel;
	private final JComponent bar;
	private final BufferedImage[] crystals = new BufferedImage[SnowWorld.CRYSTAL_VARIANTS];
	private final BufferedImage dot = makeDot();
	private final Timer timer = new Timer(33, e -> tick());
	private long last;
	private int ticks;

	SnowOverlay(BufferedImage logo, JComponent logoLabel, JComponent bar)
	{
		this.logo = logo;
		this.logoLabel = logoLabel;
		this.bar = bar;
		Random r = new Random();
		for (int i = 0; i < crystals.length; i++)
		{
			crystals[i] = makeCrystal(r);
		}
		setOpaque(false);
		setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		addMouseListener(new MouseAdapter()
		{
			@Override
			public void mousePressed(MouseEvent e)
			{
				world.click(e.getX(), e.getY());
			}
		});
	}

	void start()
	{
		last = System.nanoTime();
		timer.start();
	}

	void stop()
	{
		timer.stop();
	}

	@Override
	public void removeNotify()
	{
		stop();
		super.removeNotify();
	}

	/** Only gifts take mouse events, so the close button, text selection and window drag keep working. */
	@Override
	public boolean contains(int x, int y)
	{
		return world.hit(x, y);
	}

	private void tick()
	{
		long now = System.nanoTime();
		float dt = Math.min(0.1f, (now - last) / 1e9f);
		last = now;
		if (getWidth() <= 0)
		{
			return;
		}
		if (ticks++ % 15 == 0 || getWidth() != world.width || getHeight() != world.height)
		{
			Point lp = SwingUtilities.convertPoint(logoLabel, 0, 0, this);
			Point ip = new Point(lp.x + (logoLabel.getWidth() - logo.getWidth()) / 2,
				lp.y + (logoLabel.getHeight() - logo.getHeight()) / 2);
			Point bp = SwingUtilities.convertPoint(bar, 0, 0, this);
			world.setSurfaces(getWidth(), getHeight(),
				SnowWorld.buildBase(getWidth(), logo, ip, new Rectangle(bp.x, bp.y, bar.getWidth(), bar.getHeight())));
		}
		world.step(dt);
		repaint();
	}

	@Override
	protected void paintComponent(Graphics graphics)
	{
		Graphics2D g = (Graphics2D) graphics.create();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		for (SnowWorld.Flake f : world.flakes)
		{
			if (f.z < 0.55f)
			{
				paintFlake(g, f);
			}
		}
		paintPiles(g);
		for (SnowWorld.Gift gift : world.gifts)
		{
			paintGift(g, gift);
		}
		for (SnowWorld.Flake f : world.flakes)
		{
			if (f.z >= 0.55f)
			{
				paintFlake(g, f);
			}
		}
		for (SnowWorld.Bit b : world.bits)
		{
			g.setColor(new Color((b.rgb & 0xffffff) | (Math.round(255 * (1 - b.life / b.max)) << 24), true));
			g.fillRect(Math.round(b.x) - 2, Math.round(b.y) - 1, 4, 3);
		}
		g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 12));
		for (SnowWorld.Toast ts : world.toasts)
		{
			float p = ts.age / SnowWorld.TOAST_SECONDS;
			int a = Math.round(255 * (1 - p));
			int x = Math.round(ts.x - g.getFontMetrics().stringWidth(ts.text) / 2f);
			int y = Math.round(ts.y - 18 - 40 * p);
			g.setColor(new Color(0, 0, 0, a * 3 / 4));
			g.drawString(ts.text, x + 1, y + 1);
			g.setColor(new Color(GOLD.getRed(), GOLD.getGreen(), GOLD.getBlue(), a));
			g.drawString(ts.text, x, y);
		}
		g.dispose();
	}

	private void paintFlake(Graphics2D g, SnowWorld.Flake f)
	{
		g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, f.alpha));
		if (f.crystal)
		{
			AffineTransform at = new AffineTransform();
			at.translate(f.x, f.y);
			at.rotate(f.rot);
			double s = f.r / CRYSTAL_R;
			at.scale(s, s);
			at.translate(-CRYSTAL_R - 1, -CRYSTAL_R - 1);
			g.drawImage(crystals[f.variant], at, null);
		}
		else
		{
			g.drawImage(dot, Math.round(f.x - f.r * 1.5f), Math.round(f.y - f.r * 1.5f),
				Math.max(2, Math.round(f.r * 3)), Math.max(2, Math.round(f.r * 3)), null);
		}
		g.setComposite(AlphaComposite.SrcOver);
	}

	private void paintPiles(Graphics2D g)
	{
		float[] b = world.base;
		float[] h = world.pile;
		int i = 0;
		while (i < b.length)
		{
			if (b[i] == SnowWorld.NONE || h[i] < 0.05f)
			{
				i++;
				continue;
			}
			int a = i;
			while (i < b.length && b[i] != SnowWorld.NONE && h[i] >= 0.05f)
			{
				i++;
			}
			Path2D.Float path = new Path2D.Float();
			path.moveTo(a * SnowWorld.COL, b[a] + 1.5f);
			for (int k = a; k < i; k++)
			{
				path.lineTo(k * SnowWorld.COL + 1, b[k] - h[k]);
			}
			path.lineTo(i * SnowWorld.COL, b[i - 1] + 1.5f);
			for (int k = i - 1; k >= a; k--)
			{
				path.lineTo(k * SnowWorld.COL + 1, b[k] + 1.5f);
			}
			path.closePath();
			g.translate(0, 1);
			g.setColor(new Color(0, 0, 0, 70));
			g.fill(path);
			g.translate(0, -1);
			g.setColor(PILE);
			g.fill(path);
		}
	}

	private void paintGift(Graphics2D g, SnowWorld.Gift gift)
	{
		Graphics2D g2 = (Graphics2D) g.create();
		g2.translate(gift.x, gift.y);
		g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, gift.alpha()));
		float pulse = 0.3f + 0.15f * (float) Math.sin(System.nanoTime() / 3e8);
		g2.setPaint(new RadialGradientPaint(0, 0, 22, new float[]{0f, 1f},
			new Color[]{new Color(233, 196, 106, Math.round(pulse * 255)), new Color(233, 196, 106, 0)}));
		g2.fillOval(-22, -22, 44, 44);
		g2.setStroke(new BasicStroke(1.2f));
		if (gift.cracker)
		{
			g2.rotate(-0.5);
			Path2D.Float cones = new Path2D.Float();
			cones.moveTo(-9, -5);
			cones.lineTo(-14, 0);
			cones.lineTo(-9, 5);
			cones.moveTo(9, -5);
			cones.lineTo(14, 0);
			cones.lineTo(9, 5);
			g2.setColor(new Color(0xd4a017));
			g2.fill(cones);
			g2.setColor(new Color(0xc1121f));
			g2.fillRect(-9, -5, 18, 10);
			g2.setColor(Color.WHITE);
			g2.fillRect(-2, -5, 4, 10);
			g2.setColor(new Color(0, 0, 0, 90));
			g2.drawRect(-9, -5, 18, 10);
		}
		else
		{
			int[] xs = {-11, 11, 11, 5, 0, -5, -11};
			int[] ys = {9, 9, -7, 0, -7, 0, -7};
			g2.setColor(new Color(SnowWorld.COLORS[gift.color]));
			g2.fillPolygon(xs, ys, xs.length);
			g2.setColor(new Color(0x2a2a2a));
			g2.drawPolygon(xs, ys, xs.length);
		}
		g2.dispose();
	}

	private static BufferedImage makeDot()
	{
		BufferedImage img = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setPaint(new RadialGradientPaint(16, 16, 16, new float[]{0f, 0.4f, 1f},
			new Color[]{Color.WHITE, new Color(255, 255, 255, 200), new Color(255, 255, 255, 0)}));
		g.fillRect(0, 0, 32, 32);
		g.dispose();
		return img;
	}

	/** Six arms, each with 2-4 side branches; variants differ in branch count, spacing and length. */
	private static BufferedImage makeCrystal(Random r)
	{
		int size = 2 * CRYSTAL_R + 2;
		BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = img.createGraphics();
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setColor(new Color(0xd7ecff));
		g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.translate(size / 2.0, size / 2.0);
		int branches = 2 + r.nextInt(3);
		double start = 0.3 + r.nextDouble() * 0.15;
		double len = 0.22 + r.nextDouble() * 0.12;
		for (int k = 0; k < 6; k++)
		{
			g.rotate(Math.PI / 3);
			g.draw(new Line2D.Double(0, 0, CRYSTAL_R, 0));
			for (int b = 0; b < branches; b++)
			{
				double d = CRYSTAL_R * (start + (0.95 - start) * b / branches);
				double l = CRYSTAL_R * len * (1 - d / CRYSTAL_R * 0.4);
				g.draw(new Line2D.Double(d, 0, d + l * 0.5, l * 0.87));
				g.draw(new Line2D.Double(d, 0, d + l * 0.5, -l * 0.87));
			}
		}
		g.dispose();
		return img;
	}
}
