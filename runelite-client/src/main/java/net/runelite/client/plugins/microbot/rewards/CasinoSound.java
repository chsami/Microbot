package net.runelite.client.plugins.microbot.rewards;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class CasinoSound
{
	static final int RATE = 22050;
	static final double MASTER = Math.pow(10, -12 / 20.0);
	static final double C6 = 1046.5;
	static final double E6 = 1318.5;
	static final double G6 = 1568.0;
	static final double C7 = 2093.0;
	static final double G4 = 392.0;
	static final double C5 = 523.25;
	static final double E5 = 659.25;
	static final double G5 = 783.99;
	private static final Logger log = LoggerFactory.getLogger(CasinoSound.class);
	private static final ExecutorService PLAYER = Executors.newSingleThreadExecutor(r ->
	{
		Thread t = new Thread(r, "microbot-rewards-sound");
		t.setDaemon(true);
		return t;
	});

	private CasinoSound()
	{
	}

	static List<String> cues(RewardsTokens tokens, Celebration c)
	{
		String key = CasinoScene.kindKey(c);
		String rarity = Celebration.CHEST_OPEN.equals(c.kind) ? CasinoScene.rarityOf(c) : null;
		JsonElement found = tokens.at("casino", "sound", "byMoment", key);
		if (found == null && Celebration.CHEST_OPEN.equals(c.kind))
		{
			found = tokens.at("casino", "sound", "byMoment", "chest_open:mid");
		}
		if (found == null)
		{
			found = tokens.at("casino", "sound", "byMoment", c.kind);
		}
		List<String> out = new ArrayList<>();
		if (found == null || !found.isJsonArray())
		{
			return out;
		}
		JsonArray a = found.getAsJsonArray();
		for (JsonElement e : a)
		{
			String cue = e.getAsString();
			if (rarity != null)
			{
				cue = cue.replace("<rarity>", rarity);
			}
			if (synthesised(cue) && !"nudge".equals(cue))
			{
				out.add(cue);
			}
		}
		if (Celebration.CHEST_OPEN.equals(c.kind) && CelebrationText.upgraded(c.data) && !out.contains("stamp"))
		{
			out.add("stamp");
		}
		return out;
	}

	static boolean synthesised(String cue)
	{
		switch (cue)
		{
			case "chime":
			case "ribbon":
			case "fanfare":
			case "lidPop":
			case "flap":
			case "ice":
			case "zap":
			case "whoosh":
			case "counterTick":
			case "stamp":
			case "reelStop":
			case "wheelLand":
				return true;
			default:
				return cue.startsWith("stinger.");
		}
	}

	static int offsetMs(String cue, CasinoScene scene)
	{
		switch (cue)
		{
			case "ribbon":
			case "fanfare":
				return (int) scene.at("ribbon.scale", scene.at("head.scale", 0));
			case "lidPop":
				return (int) scene.at("chest.lid", 0);
			case "reelStop":
				int[] stops = scene.stops();
				return Celebration.CHEST_OPEN.equals(scene.c.kind) ? stops[stops.length - 1] : 0;
			case "stamp":
				int[] last = scene.stops();
				return Celebration.CHEST_OPEN.equals(scene.c.kind) ? last[last.length - 1] + CasinoScene.STAMP_AFTER_MS : 0;
			case "flap":
				return (int) scene.at("flaps.count", 0);
			case "counterTick":
				return (int) scene.at("pill.scale", scene.at("amount.count", scene.at("number.count", 0)));
			default:
				return cue.startsWith("stinger.") ? (int) scene.at("chest.lid", 0) + 60 : 0;
		}
	}

	static float[] render(List<String> cues, Celebration c)
	{
		CasinoScene scene = new CasinoScene(c, null, CasinoScene.Mode.FULL, null);
		int lengthMs = 0;
		for (String cue : cues)
		{
			lengthMs = Math.max(lengthMs, offsetMs(cue, scene) + 1400);
		}
		float[] out = new float[RATE * lengthMs / 1000];
		Random noise = new Random(7);
		for (String cue : cues)
		{
			int at = offsetMs(cue, scene) * RATE / 1000;
			cue(out, at, cue, noise);
		}
		return out;
	}

	static void cue(float[] out, int at, String cue, Random noise)
	{
		switch (cue)
		{
			case "chime":
			case "wheelLand":
				triad(out, at, 80, new double[]{C6, E6, G6}, 400);
				break;
			case "ribbon":
				saw(out, at, G4, 90);
				saw(out, at + ms(90), C5, 90);
				saw(out, at + ms(180), E5, 90);
				saw(out, at + ms(270), C6, 300);
				break;
			case "fanfare":
				double[] notes = {G4, C5, E5, G5};
				for (int i = 0; i < notes.length; i++)
				{
					saw(out, at + ms(120 * i), notes[i], 120);
				}
				saw(out, at + ms(480), C6, 500);
				break;
			case "lidPop":
				noise(out, at, 60, noise, 1);
				triad(out, at + ms(40), 60, new double[]{C6, E6, G6}, 400);
				break;
			case "flap":
				for (int i = 0; i < 4; i++)
				{
					noise(out, at + ms(70 * i), 12, noise, .5);
				}
				break;
			case "ice":
				for (double f : new double[]{2637, 3520, 4699})
				{
					tone(out, at, f, 600, 5, .25, 0);
				}
				break;
			case "zap":
				noise(out, at, 80, noise, .7);
				break;
			case "whoosh":
				for (int i = 0; i < 6; i++)
				{
					noise(out, at + ms(55 * i), 60, noise, .15 + .1 * Math.sin(Math.PI * i / 5));
				}
				break;
			case "counterTick":
				for (int i = 0; i < 6; i++)
				{
					tone(out, at + ms(60 * i), 1200 * Math.pow(2, i / 12.0), 30, 2, .35, 1);
				}
				break;
			case "stamp":
				tone(out, at, 120, 70, 2, .9, 0);
				triad(out, at + ms(60), 80, new double[]{C6, E6, G6}, 400);
				break;
			case "reelStop":
				tone(out, at, 120, 90, 2, .7, 0);
				noise(out, at, 15, noise, .4);
				break;
			default:
				stinger(out, at, cue.substring("stinger.".length()));
		}
	}

	static void stinger(float[] out, int at, String rarity)
	{
		double[] notes;
		switch (rarity.toLowerCase(Locale.ROOT))
		{
			case "uncommon":
				notes = new double[]{G5, C6};
				break;
			case "rare":
				notes = new double[]{C6, E6, G6};
				break;
			case "epic":
			case "legendary":
				notes = new double[]{C6, E6, G6, C7};
				break;
			default:
				notes = new double[]{G5};
		}
		triad(out, at, "legendary".equals(rarity) ? 60 : 80, notes, 400);
		if ("legendary".equals(rarity))
		{
			for (int i = 0; i < ms(1000) && at + ms(240) + i < out.length; i++)
			{
				double t = i / (double) RATE;
				out[at + ms(240) + i] += (float) (.12 * Math.sin(2 * Math.PI * C7 * t) * (.6 + .4 * Math.sin(2 * Math.PI * 7 * t)) * (1 - i / (double) ms(1000)));
			}
		}
	}

	private static int ms(int v)
	{
		return v * RATE / 1000;
	}

	private static void triad(float[] out, int at, int gapMs, double[] notes, int decayMs)
	{
		for (int i = 0; i < notes.length; i++)
		{
			tone(out, at + ms(gapMs * i), notes[i], decayMs, 30, .3, 0);
		}
	}

	private static void saw(float[] out, int at, double f, int lengthMs)
	{
		int n = ms(lengthMs);
		double y = 0;
		for (int i = 0; i < n && at + i < out.length; i++)
		{
			double t = i / (double) RATE;
			double raw = 2 * ((t * f) % 1) - 1;
			y += (raw - y) * .45;
			double env = Math.min(1, i / (double) ms(8)) * Math.min(1, (n - i) / (double) ms(20));
			out[at + i] += (float) (.22 * y * env);
		}
	}

	static void tone(float[] out, int at, double f, int decayMs, int attackMs, double gain, int wave)
	{
		int n = ms(decayMs + attackMs);
		for (int i = 0; i < n && at + i < out.length; i++)
		{
			if (at + i < 0)
			{
				continue;
			}
			double t = i / (double) RATE;
			double phase = (t * f) % 1;
			double v = wave == 1 ? 1 - 4 * Math.abs(phase - .5) : Math.sin(2 * Math.PI * phase);
			double attack = attackMs <= 0 ? 1 : Math.min(1, i / (double) ms(attackMs));
			double env = attack * Math.exp(-3.0 * Math.max(0, i - ms(attackMs)) / ms(Math.max(1, decayMs)));
			out[at + i] += (float) (gain * v * env);
		}
	}

	private static void noise(float[] out, int at, int lengthMs, Random r, double gain)
	{
		int n = ms(lengthMs);
		double prev = 0;
		for (int i = 0; i < n && at + i < out.length; i++)
		{
			double white = r.nextDouble() * 2 - 1;
			double hp = white - prev;
			prev = white;
			out[at + i] += (float) (gain * .3 * hp * (1 - i / (double) n));
		}
	}

	static byte[] pcm(float[] samples)
	{
		byte[] out = new byte[samples.length * 2];
		for (int i = 0; i < samples.length; i++)
		{
			double v = Math.max(-1, Math.min(1, samples[i] * MASTER * 2));
			short s = (short) Math.round(v * Short.MAX_VALUE);
			out[2 * i] = (byte) s;
			out[2 * i + 1] = (byte) (s >> 8);
		}
		return out;
	}

	static void play(Celebration c)
	{
		List<String> cues = cues(RewardsTokens.get(), c);
		if (cues.isEmpty())
		{
			return;
		}
		PLAYER.execute(() ->
		{
			byte[] bytes = pcm(render(cues, c));
			AudioFormat format = new AudioFormat(RATE, 16, 1, true, false);
			try (SourceDataLine line = AudioSystem.getSourceDataLine(format))
			{
				line.open(format, RATE);
				line.start();
				line.write(bytes, 0, bytes.length);
				line.drain();
			}
			catch (Exception | LinkageError e)
			{
				log.debug("Rewards sound could not play: {}", e.toString());
			}
		});
	}
}
