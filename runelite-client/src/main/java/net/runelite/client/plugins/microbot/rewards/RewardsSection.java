package net.runelite.client.plugins.microbot.rewards;

import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;
import javax.swing.JPanel;

final class RewardsSection extends JPanel
{
	static final int HEIGHT = 44;
	static final int TEASER_HEIGHT = 132;
	static final int TEASER_PAD = 10;
	static final int TEASER_BUTTON = 26;
	static final Color HOVER = new Color(255, 255, 255, 18);
	static final String OFF_TEXT = "Rewards are off · click to turn on";
	static final String TEASER_TEXT = "Link your Microbot account to start a streak and earn chests";
	static final String TEASER_BUTTON_TEXT = "LINK ACCOUNT";

	enum Look
	{
		NONE, CARD, OFF, TEASER
	}

	private final Runnable open;
	private final Runnable turnOn;
	private final Runnable link;
	private RewardsState state;
	private Look look = Look.NONE;
	private boolean hover;
	private boolean buttonHover;

	RewardsSection(Runnable open, Runnable turnOn, Runnable link)
	{
		this.open = open;
		this.turnOn = turnOn;
		this.link = link;
		setOpaque(false);
		setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
		setFocusable(true);
		getAccessibleContext().setAccessibleName("Microbot Rewards");
		addMouseListener(new MouseAdapter()
		{
			@Override
			public void mouseClicked(MouseEvent e)
			{
				activate(e.getX(), e.getY());
			}

			@Override
			public void mouseEntered(MouseEvent e)
			{
				hover = true;
				repaint();
			}

			@Override
			public void mouseExited(MouseEvent e)
			{
				hover = false;
				buttonHover = false;
				repaint();
			}
		});
		addMouseMotionListener(new MouseAdapter()
		{
			@Override
			public void mouseMoved(MouseEvent e)
			{
				boolean on = look == Look.TEASER && teaserButton().contains(e.getPoint());
				if (on != buttonHover)
				{
					buttonHover = on;
					repaint();
				}
				setCursor(Cursor.getPredefinedCursor(look != Look.TEASER || on ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
			}
		});
		addKeyListener(new KeyAdapter()
		{
			@Override
			public void keyPressed(KeyEvent e)
			{
				if (e.getKeyCode() == KeyEvent.VK_ENTER || e.getKeyCode() == KeyEvent.VK_SPACE)
				{
					Rectangle b = teaserButton();
					activate(look == Look.TEASER ? b.x + 1 : 0, look == Look.TEASER ? b.y + 1 : 0);
				}
			}
		});
	}

	void activate(int x, int y)
	{
		switch (look)
		{
			case OFF:
				turnOn.run();
				break;
			case TEASER:
				if (teaserButton().contains(x, y))
				{
					link.run();
				}
				break;
			case CARD:
				if (state != null)
				{
					open.run();
				}
				break;
			default:
		}
	}

	void show(RewardsState next)
	{
		look = next == null ? Look.NONE : Look.CARD;
		state = next;
		setToolTipText(tooltip(next));
		changed();
	}

	void off()
	{
		look = Look.OFF;
		state = null;
		setToolTipText("Microbot Rewards is off on this client: no streak card, Rewards panel or events. Click to turn it back on");
		changed();
	}

	void teaser()
	{
		look = Look.TEASER;
		state = null;
		setToolTipText("Rewards needs your Microbot account. Nothing is recorded or sent until you link it");
		changed();
	}

	private void changed()
	{
		getAccessibleContext().setAccessibleDescription(look == Look.TEASER ? TEASER_TEXT : look == Look.OFF ? OFF_TEXT : state == null ? null : streakLine(state));
		revalidate();
		repaint();
	}

	boolean isOff()
	{
		return look == Look.OFF;
	}

	boolean isTeaser()
	{
		return look == Look.TEASER;
	}

	Look look()
	{
		return look;
	}

	RewardsState shown()
	{
		return state;
	}

	Rectangle teaserButton()
	{
		int w = Math.max(1, getWidth());
		return new Rectangle(TEASER_PAD, TEASER_HEIGHT - TEASER_PAD - TEASER_BUTTON, w - 2 * TEASER_PAD, TEASER_BUTTON);
	}

	@Override
	public Dimension getPreferredSize()
	{
		return new Dimension(super.getPreferredSize().width, height());
	}

	@Override
	public Dimension getMaximumSize()
	{
		return new Dimension(Integer.MAX_VALUE, height());
	}

	int height()
	{
		return look == Look.TEASER ? TEASER_HEIGHT : look == Look.NONE ? 0 : HEIGHT;
	}

	static String streakLine(RewardsState s)
	{
		if (s.streak <= 0)
		{
			return "Start a streak today";
		}
		return s.streak + "-day streak";
	}

	static String goalLine(RewardsState s)
	{
		return s.todaySparks + " / " + s.goal + " Sparks";
	}

	static String tooltip(RewardsState s)
	{
		if (s == null)
		{
			return null;
		}
		StringBuilder text = new StringBuilder("<html>Microbot Rewards: ").append(streakLine(s).toLowerCase(java.util.Locale.ROOT))
			.append(", ").append(goalLine(s)).append(" today<br>Prisms: ").append(s.prisms);
		if (!s.chests.isEmpty())
		{
			text.append("<br>A chest is waiting");
		}
		if (s.atRisk)
		{
			text.append("<br>").append(RewardsPanel.goalNote(s));
		}
		return text.append("<br>Click to open your streak, daily goal and quests (counts as today's check-in)</html>").toString();
	}

	@Override
	protected void paintComponent(Graphics graphics)
	{
		if (look == Look.NONE)
		{
			return;
		}
		Graphics2D g = (Graphics2D) graphics.create();
		try
		{
			CasinoDraw.quality(g);
			int w = getWidth();
			if (look == Look.TEASER)
			{
				teaser(g, 0, 0, w, buttonHover, isFocusOwner());
				return;
			}
			int h = HEIGHT;
			CasinoDraw.panelBox(g, 0, 0, w, h);
			if (hover)
			{
				g.setColor(HOVER);
				g.fill(CasinoDraw.rr(1, 1, w - 2, h - 2, 4));
			}
			if (isFocusOwner())
			{
				g.setColor(CasinoDraw.GOLD);
				g.draw(CasinoDraw.rr(1.5, 1.5, w - 3, h - 3, 4));
			}
			CasinoAtlas atlas = CasinoAtlas.get();
			RewardsState s = state;
			if (s == null)
			{
				atlas.draw(g, "flame.out.s", 16, h / 2.0, 1);
				CasinoDraw.Text t = CasinoDraw.Text.of(10, 600, hover ? CasinoDraw.WHITE : CasinoDraw.FADED).left();
				CasinoDraw.text(g, CasinoDraw.fit(OFF_TEXT, w - 38, t), 30, h / 2.0, t);
				return;
			}
			if (s.atRisk)
			{
				g.setColor(CasinoDraw.alpha(CasinoDraw.AT_RISK, .8));
				g.draw(CasinoDraw.rr(.5, .5, w - 1, h - 1, 4));
			}
			String tier = s.streak <= 0 ? "out" : s.flameTier == null ? CasinoScene.flameTierOf(s.streak) : s.flameTier;
			if (!atlas.has("flame." + tier + ".s"))
			{
				tier = "blaze";
			}
			atlas.draw(g, "glow.ember", 17, 22, .8, .25, 0, 1, 1, true);
			atlas.draw(g, "flame." + tier + ".s", 17, 21, 1.2);
			String prisms = RewardsChipOverlay.prisms(s.prisms);
			CasinoDraw.Text pt = CasinoDraw.Text.of(10.5, 800, CasinoDraw.WHITE).right();
			double pw = CasinoDraw.measure(prisms, pt);
			double right = w - 8;
			CasinoDraw.text(g, prisms, right, 14, pt);
			atlas.draw(g, "prism.s", right - pw - 9, 14, .8);
			double textRight = right - pw - 20;
			if (!s.chests.isEmpty())
			{
				atlas.draw(g, "chest." + CasinoScene.validTier(s.chests.get(0).tier) + ".s", textRight - 8, 14, .8);
				textRight -= 20;
			}
			CasinoDraw.Text st = CasinoDraw.Text.of(11, 800, s.atRisk ? CasinoDraw.AT_RISK : CasinoDraw.WHITE).left();
			CasinoDraw.text(g, CasinoDraw.fit(streakLine(s), Math.max(10, textRight - 34), st), 34, 14, st);
			String goal = s.todaySparks + "/" + s.goal;
			CasinoDraw.Text gt = CasinoDraw.Text.of(10, 800, s.goalMet ? CasinoDraw.SUCCESS : CasinoDraw.SPARK_GOLD).right();
			double gw = CasinoDraw.measure(goal, gt);
			CasinoDraw.progressBar(g, 34, 28, Math.max(10, w - 8 - gw - 6 - 34), 5, s.goal <= 0 ? 0 : s.todaySparks / (double) s.goal, s.goalMet);
			CasinoDraw.text(g, goal, w - 8, 30.5, gt);
		}
		finally
		{
			g.dispose();
		}
	}

	static void teaser(Graphics2D g, double x, double y, double w, boolean buttonHover, boolean focused)
	{
		CasinoAtlas atlas = CasinoAtlas.get();
		double h = TEASER_HEIGHT;
		double pad = TEASER_PAD;
		CasinoDraw.panelBox(g, x, y, w, h);
		Shape clip = g.getClip();
		g.clip(CasinoDraw.rr(x, y, w, h, 4));
		atlas.draw(g, "glow.ember", x + 38, y + 50, 1.6, .3, 0, 1, 1, true);
		g.setClip(clip);
		atlas.draw(g, "chest.wooden.closed", x + 38, y + 44, .7);
		atlas.draw(g, "icon.lock", x + 38, y + 47, .62);
		CasinoDraw.text(g, "Rewards", x + 72, y + 22, CasinoDraw.Text.serif(13, CasinoDraw.WHITE).left().shadow());
		CasinoDraw.Text body = CasinoDraw.Text.of(10, 500, CasinoDraw.FADED).left();
		List<String> lines = CasinoDraw.wrap(TEASER_TEXT, w - 72 - pad, body, 4);
		double ly = y + 40;
		for (String line : lines)
		{
			CasinoDraw.text(g, line, x + 72, ly, body);
			ly += 14;
		}
		double bx = x + pad;
		double by = y + h - pad - TEASER_BUTTON;
		double bw = w - 2 * pad;
		CasinoDraw.crimsonBtn(g, bx, by, bw, TEASER_BUTTON, TEASER_BUTTON_TEXT, 10.5, null, 0, null, 1);
		if (buttonHover)
		{
			g.setColor(new Color(255, 255, 255, 22));
			g.fill(CasinoDraw.rr(bx, by, bw, TEASER_BUTTON, 4));
		}
		if (focused)
		{
			g.setColor(CasinoDraw.GOLD);
			g.draw(CasinoDraw.rr(bx + 1.5, by + 1.5, bw - 3, TEASER_BUTTON - 3, 3));
		}
	}
}
