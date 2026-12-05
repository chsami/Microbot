package net.runelite.client.plugins.microbot.rewards;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.image.BufferedImage;

final class OsrsUi
{
	static final int STONE_BG = 897;
	static final int STEEL_BG = 297;
	static final int HOVER_BG = 1040;
	static final int[] NOTIFICATION = {820, 821, 822, 823, 824, 825, 826, 827, STONE_BG};
	static final int[] STEEL = {310, 311, 312, 313, 314, 315, 172, 173, 2546, STEEL_BG};
	static final int[] BUTTON = {913, 914, 915, 916, 917, 918, 919, 920, STEEL_BG};
	static final int WINDOW_CLOSE = 535;
	static final int SCROLL_CLOSE = 539;
	static final Color STONE = new Color(0x3E3529);
	static final Color STONE_DARK = new Color(0x2A241C);
	static final Color STONE_LIGHT = new Color(0x5A5245);
	static final Color STEEL_FILL = new Color(0x494034);
	static final Color FRAME_DARK = new Color(0x0E0E0C);
	static final Color FRAME_MID = new Color(0x2C2C29);
	static final Color FRAME_LIGHT = new Color(0x464644);
	static final Color NOTE_EDGE = new Color(0x575040);
	static final Color NOTE_EDGE_LIGHT = new Color(0x60594A);
	static final Color NOTE_EDGE_DARK = new Color(0x4F4836);
	static final Color OUTLINE = new Color(0x000001);
	static final Color WIDGET_OUTER = new Color(0x0E0E0C);
	static final Color WIDGET_INNER = new Color(0x474745);
	static final Color ORANGE = new Color(0xFF981F);
	static final Color YELLOW = new Color(0xFFFF00);
	static final Color WHITE = Color.WHITE;
	static final Color GREEN = new Color(0x0DC10D);
	static final Color RED = new Color(0xFF0000);
	static final Color WARN = ORANGE;
	static final Color CYAN = new Color(0x00FFFF);
	static final Color GREY = new Color(0xC8C8C8);
	static final Color MUTED = new Color(0x9F9F9F);
	static final Color INK = new Color(0x321E25);
	static final Color INK2 = new Color(0x37242B);
	static final Color INK_ACCENT = new Color(0x7A1E0A);
	static final Color BIG_NUMBER = new Color(0x5A1E0A);
	static final Color BIG_NUMBER_SHADOW = new Color(0xC8A86A);
	static final Color SHADOW = Color.BLACK;
	static final Color BAR_TRACK = new Color(0x3C0000);
	static final Color BAR_FILL = new Color(0x00B000);
	static final Color PIP_ON = ORANGE;
	static final Color PIP_HI = new Color(0xFFD27A);
	static final Color PIP_OFF = new Color(0x2B241C);
	static final Color STACK_K = Color.WHITE;
	static final Color STACK_M = new Color(0x00FF80);

	final GameAssets assets;
	final OsrsText text;

	OsrsUi(GameAssets assets)
	{
		this.assets = assets == null ? GameAssets.NONE : assets;
		this.text = new OsrsText(this.assets);
	}

	boolean realNotification()
	{
		return assets.sprites(NOTIFICATION);
	}

	boolean realSteel()
	{
		return assets.sprites(STEEL);
	}

	boolean realButton()
	{
		return assets.sprites(BUTTON);
	}

	static void tile(Graphics2D g, BufferedImage image, int x, int y, int w, int h)
	{
		if (image == null || w <= 0 || h <= 0)
		{
			return;
		}
		Shape clip = g.getClip();
		g.clipRect(x, y, w, h);
		for (int yy = y; yy < y + h; yy += image.getHeight())
		{
			for (int xx = x; xx < x + w; xx += image.getWidth())
			{
				g.drawImage(image, xx, yy, null);
			}
		}
		g.setClip(clip);
	}

	private static void part(Graphics2D g, BufferedImage image, int sx, int sy, int sw, int sh, int dx, int dy)
	{
		if (sw <= 0 || sh <= 0)
		{
			return;
		}
		g.drawImage(image, dx, dy, dx + sw, dy + sh, sx, sy, sx + sw, sy + sh, null);
	}

	void stone(Graphics2D g, int x, int y, int w, int h)
	{
		BufferedImage bg = assets.sprite(STONE_BG);
		if (bg != null)
		{
			tile(g, bg, x, y, w, h);
			return;
		}
		g.setColor(STONE);
		g.fillRect(x, y, w, h);
	}

	void notification(Graphics2D g, int x, int y, int w, int h)
	{
		if (!realNotification())
		{
			drawnNotification(g, x, y, w, h);
			return;
		}
		tile(g, assets.sprite(STONE_BG), x, y, w, h);
		BufferedImage top = assets.sprite(820);
		BufferedImage left = assets.sprite(821);
		BufferedImage bottom = assets.sprite(822);
		BufferedImage right = assets.sprite(823);
		for (int xx = 32; xx < w - 32; xx += 32)
		{
			int cw = Math.min(32, w - 32 - xx);
			part(g, top, 0, 13, cw, 7, x + xx, y);
			part(g, bottom, 0, 13, cw, 7, x + xx, y + h - 7);
		}
		for (int yy = 32; yy < h - 32; yy += 32)
		{
			int ch = Math.min(32, h - 32 - yy);
			part(g, left, 13, 0, 7, ch, x, y + yy);
			part(g, right, 13, 0, 7, ch, x + w - 7, y + yy);
		}
		g.drawImage(assets.sprite(824), x, y, null);
		g.drawImage(assets.sprite(825), x + w - 32, y, null);
		g.drawImage(assets.sprite(826), x, y + h - 32, null);
		g.drawImage(assets.sprite(827), x + w - 32, y + h - 32, null);
	}

	private static void drawnNotification(Graphics2D g, int x, int y, int w, int h)
	{
		g.setColor(STONE);
		g.fillRect(x, y, w, h);
		g.setColor(OUTLINE);
		g.drawRect(x, y, w - 1, h - 1);
		g.setColor(NOTE_EDGE);
		g.fillRect(x + 1, y + 1, w - 2, 5);
		g.fillRect(x + 1, y + h - 6, w - 2, 5);
		g.fillRect(x + 1, y + 1, 5, h - 2);
		g.fillRect(x + w - 6, y + 1, 5, h - 2);
		g.setColor(NOTE_EDGE_LIGHT);
		g.fillRect(x + 1, y + 1, w - 2, 1);
		g.fillRect(x + 1, y + 1, 1, h - 2);
		g.setColor(NOTE_EDGE_DARK);
		g.fillRect(x + 1, y + h - 2, w - 2, 1);
		g.fillRect(x + w - 2, y + 1, 1, h - 2);
		g.setColor(OUTLINE);
		g.drawRect(x + 6, y + 6, w - 13, h - 13);
		rivet(g, x + 2, y + 2);
		rivet(g, x + w - 5, y + 2);
		rivet(g, x + 2, y + h - 5);
		rivet(g, x + w - 5, y + h - 5);
	}

	private static void rivet(Graphics2D g, int x, int y)
	{
		g.setColor(OUTLINE);
		g.fillRect(x, y, 3, 3);
		g.setColor(new Color(0x8C8B7C));
		g.fillRect(x, y, 2, 2);
	}

	void steel(Graphics2D g, int x, int y, int w, int h, int divider)
	{
		if (!realSteel())
		{
			drawnSteel(g, x, y, w, h, divider);
			return;
		}
		tile(g, assets.sprite(STEEL_BG), x, y, w, h);
		BufferedImage l = assets.sprite(172);
		BufferedImage r = assets.sprite(315);
		BufferedImage t = assets.sprite(314);
		BufferedImage b = assets.sprite(173);
		for (int yy = 30; yy < h - 30; yy += 36)
		{
			int ch = Math.min(36, h - 30 - yy);
			part(g, l, 15, 0, 6, ch, x, y + yy);
			part(g, r, 15, 0, 6, ch, x + w - 6, y + yy);
		}
		for (int xx = 25; xx < w - 25; xx += 36)
		{
			int cw = Math.min(36, w - 25 - xx);
			part(g, t, 0, 15, cw, 6, x + xx, y);
			part(g, b, 0, 15, cw, 6, x + xx, y + h - 6);
		}
		if (divider > 0)
		{
			BufferedImage d = assets.sprite(2546);
			for (int xx = 5; xx < w - 5; xx += 36)
			{
				int cw = Math.min(36, w - 5 - xx);
				part(g, d, 0, 15, cw, 6, x + xx, y + divider);
			}
		}
		g.drawImage(assets.sprite(310), x, y, null);
		g.drawImage(assets.sprite(311), x + w - 25, y, null);
		g.drawImage(assets.sprite(312), x, y + h - 30, null);
		g.drawImage(assets.sprite(313), x + w - 25, y + h - 30, null);
	}

	private static void drawnSteel(Graphics2D g, int x, int y, int w, int h, int divider)
	{
		g.setColor(STEEL_FILL);
		g.fillRect(x, y, w, h);
		steelBand(g, x, y, w, 6, true);
		steelBand(g, x, y + h - 6, w, 6, true);
		steelBand(g, x, y, 6, h, false);
		steelBand(g, x + w - 6, y, 6, h, false);
		if (divider > 0)
		{
			steelBand(g, x + 5, y + divider, w - 10, 6, true);
		}
	}

	private static void steelBand(Graphics2D g, int x, int y, int w, int h, boolean horizontal)
	{
		Color[] ramp = {FRAME_DARK, FRAME_MID, FRAME_LIGHT, FRAME_MID, new Color(0x252522), FRAME_DARK};
		for (int i = 0; i < ramp.length; i++)
		{
			g.setColor(ramp[i]);
			if (horizontal)
			{
				g.fillRect(x, y + i, w, 1);
			}
			else
			{
				g.fillRect(x + i, y, 1, h);
			}
		}
	}

	void close(Graphics2D g, int id, int x, int y)
	{
		BufferedImage sprite = assets.sprite(id);
		if (sprite != null)
		{
			g.drawImage(sprite, x, y, null);
			return;
		}
		if (id == WINDOW_CLOSE)
		{
			g.setColor(OUTLINE);
			g.fillRect(x, y, 21, 21);
			g.setColor(new Color(0x736249));
			g.fillRect(x + 1, y + 1, 19, 19);
			g.setColor(new Color(0x1E1A13));
			cross(g, x + 5, y + 5, 11, 2);
			return;
		}
		g.setColor(OUTLINE);
		cross(g, x + 4, y + 4, 16, 5);
		g.setColor(new Color(0xFF9800));
		cross(g, x + 5, y + 5, 14, 3);
	}

	private static void cross(Graphics2D g, int x, int y, int size, int thick)
	{
		for (int i = 0; i < size; i++)
		{
			g.fillRect(x + i - thick / 2, y + i, thick, 1);
			g.fillRect(x + size - 1 - i - thick / 2, y + i, thick, 1);
		}
	}

	void button(Graphics2D g, int x, int y, int w, int h, String label, Color colour, boolean hover)
	{
		if (realButton())
		{
			BufferedImage fill = assets.sprite(hover && assets.sprite(HOVER_BG) != null ? HOVER_BG : STEEL_BG);
			tile(g, fill, x, y, w, h);
			BufferedImage[] c = new BufferedImage[8];
			for (int i = 0; i < 8; i++)
			{
				c[i] = assets.sprite(BUTTON[i]);
			}
			for (int yy = 9; yy < h - 9; yy++)
			{
				part(g, c[4], 0, 0, Math.min(9, c[4].getWidth()), 1, x, y + yy);
				part(g, c[6], 0, 0, Math.min(9, c[6].getWidth()), 1, x + w - 9, y + yy);
			}
			for (int xx = 9; xx < w - 9; xx++)
			{
				part(g, c[5], 0, 0, 1, Math.min(9, c[5].getHeight()), x + xx, y);
				part(g, c[7], 0, 0, 1, Math.min(9, c[7].getHeight()), x + xx, y + h - 9);
			}
			g.drawImage(c[0], x, y, null);
			g.drawImage(c[1], x + w - 9, y, null);
			g.drawImage(c[2], x, y + h - 9, null);
			g.drawImage(c[3], x + w - 9, y + h - 9, null);
		}
		else
		{
			g.setColor(hover ? new Color(0x544B40) : STEEL_FILL);
			g.fillRect(x, y, w, h);
			g.setColor(OUTLINE);
			g.drawRect(x, y, w - 1, h - 1);
			g.setColor(new Color(0x7A796C));
			g.fillRect(x + 1, y + 1, w - 2, 1);
			g.fillRect(x + 1, y + 1, 1, h - 2);
			g.setColor(new Color(0x343026));
			g.fillRect(x + 1, y + h - 2, w - 2, 1);
			g.fillRect(x + w - 2, y + 1, 1, h - 2);
			rivet(g, x + 2, y + 2);
			rivet(g, x + w - 5, y + h - 5);
		}
		if (label != null && !label.isEmpty())
		{
			String shown = text.fit(label, OsrsText.Face.P12, w - 12);
			text.draw(g, shown, x + w / 2, y + h / 2 + 5, OsrsText.Face.P12, colour, SHADOW, OsrsText.Align.CENTER);
		}
	}

	static void widgetBox(Graphics2D g, int x, int y, int w, int h)
	{
		g.setColor(WIDGET_OUTER);
		g.drawRect(x, y, w - 1, h - 1);
		g.setColor(WIDGET_INNER);
		g.drawRect(x + 1, y + 1, w - 3, h - 3);
	}

	static void bar(Graphics2D g, int x, int y, int w, int h, double fraction)
	{
		g.setColor(Color.BLACK);
		g.fillRect(x, y, w, h);
		g.setColor(BAR_TRACK);
		g.fillRect(x + 1, y + 1, w - 2, h - 2);
		int fw = (int) ((w - 2) * Math.max(0, Math.min(1, fraction)));
		if (fw > 0)
		{
			g.setColor(BAR_FILL);
			g.fillRect(x + 1, y + 1, fw, h - 2);
		}
	}

	static void pips(Graphics2D g, int x, int y, int filled, int total)
	{
		for (int i = 0; i < total; i++)
		{
			int px = x + i * 9;
			g.setColor(OUTLINE);
			g.fillRect(px, y, 7, 7);
			g.setColor(i < filled ? PIP_ON : PIP_OFF);
			g.fillRect(px + 1, y + 1, 5, 5);
			if (i < filled)
			{
				g.setColor(PIP_HI);
				g.fillRect(px + 1, y + 1, 2, 1);
			}
		}
	}

	static String stack(long n)
	{
		if (n >= 10_000_000)
		{
			return n / 1_000_000 + "M";
		}
		if (n >= 100_000)
		{
			return n / 1000 + "K";
		}
		return String.valueOf(n);
	}

	static Color stackColour(long n)
	{
		return n >= 10_000_000 ? STACK_M : n >= 100_000 ? STACK_K : YELLOW;
	}

	void slotItem(Graphics2D g, BufferedImage icon, int x, int y, long quantity)
	{
		if (icon != null)
		{
			g.drawImage(icon, x, y, null);
		}
		if (quantity > 1)
		{
			text.draw(g, stack(quantity), x, y + 9, OsrsText.Face.P11, stackColour(quantity), SHADOW, OsrsText.Align.LEFT);
		}
	}
}
