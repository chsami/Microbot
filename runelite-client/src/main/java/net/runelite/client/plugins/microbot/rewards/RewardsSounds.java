package net.runelite.client.plugins.microbot.rewards;

import java.util.SplittableRandom;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;

final class RewardsSounds
{
	static final int RATE = 22050;
	private static final double C6 = 1046.50;
	private static final double E6 = 1318.51;
	private static final double G6 = 1567.98;
	private static final double C7 = 2093.00;
	private static final double G5 = 783.99;
	private static final double G4 = 392.00;
	private static final double C5 = 523.25;
	private static final double E5 = 659.25;

	private final float gain;
	private ExecutorService executor;

	RewardsSounds(float gain)
	{
		this.gain = gain;
	}

	synchronized void play(String kind, String rarity)
	{
		if (executor == null)
		{
			executor = Executors.newSingleThreadExecutor(runnable ->
			{
				Thread thread = new Thread(runnable, "microbot-rewards-sound");
				thread.setDaemon(true);
				return thread;
			});
		}
		try
		{
			executor.execute(() ->
			{
				short[] pcm = synth(kind, rarity, gain);
				if (pcm.length > 0)
				{
					write(pcm);
				}
			});
		}
		catch (RejectedExecutionException ignored)
		{
		}
	}

	synchronized void close()
	{
		if (executor != null)
		{
			executor.shutdownNow();
			executor = null;
		}
	}

	static String soundFor(String kind, Celebration c)
	{
		switch (kind)
		{
			case "daily_goal":
			case "quest_complete":
				return "chime";
			case "streak_extended":
			case "streak_repaired":
				return "whoosh";
			case "streak_milestone":
			case "league_result":
			case "monthly_badge":
				return "fanfare";
			case "achievement_tier":
				return "chime";
			case "prism_rain":
				return "tick";
			case "freeze_used":
				return "ice";
			case "boost_started":
				return "zap";
			case Celebration.CHEST_OPEN:
				return "stinger";
			default:
				return null;
		}
	}

	static short[] synth(String kind, String rarity, float gain)
	{
		if (kind == null)
		{
			return new short[0];
		}
		switch (kind)
		{
			case "chime":
				return notes(new double[]{C6, E6, G6}, 80, 30, 400, gain, Wave.SINE);
			case "whoosh":
				return whoosh(350, gain);
			case "tick":
				return notes(new double[]{1200}, 0, 2, 40, gain * 0.7f, Wave.TRIANGLE);
			case "fanfare":
				return fanfare(gain);
			case "ice":
				return notes(new double[]{2637, 3520, 4699}, 0, 5, 600, gain * 0.6f, Wave.SINE);
			case "zap":
				return noise(80, gain * 0.6f, true);
			case "stinger":
				return stinger(rarity, gain);
			default:
				return new short[0];
		}
	}

	private enum Wave
	{
		SINE, TRIANGLE, SAW
	}

	private static short[] notes(double[] freqs, int gapMs, int attackMs, int decayMs, float gain, Wave wave)
	{
		int total = (gapMs * (freqs.length - 1) + attackMs + decayMs) * RATE / 1000;
		float[] mix = new float[total];
		for (int n = 0; n < freqs.length; n++)
		{
			int start = gapMs * n * RATE / 1000;
			int attack = Math.max(1, attackMs * RATE / 1000);
			int decay = Math.max(1, decayMs * RATE / 1000);
			for (int i = 0; i < attack + decay && start + i < total; i++)
			{
				double env = i < attack ? i / (double) attack : Math.exp(-4.0 * (i - attack) / decay);
				mix[start + i] += (float) (env * wave(wave, freqs[n], i));
			}
		}
		return pcm(mix, gain / Math.max(1, freqs.length * 0.6f));
	}

	private static double wave(Wave wave, double freq, int i)
	{
		double phase = (freq * i / RATE) % 1.0;
		switch (wave)
		{
			case TRIANGLE:
				return 4 * Math.abs(phase - 0.5) - 1;
			case SAW:
				return 2 * phase - 1;
			default:
				return Math.sin(2 * Math.PI * phase);
		}
	}

	private static short[] fanfare(float gain)
	{
		double[] seq = {G4, C5, E5, G5};
		int step = 120 * RATE / 1000;
		int hold = 500 * RATE / 1000;
		float[] mix = new float[step * seq.length + hold];
		double low = 0;
		double alpha = 2 * Math.PI * 2000 / (2 * Math.PI * 2000 + RATE);
		for (int i = 0; i < mix.length; i++)
		{
			int note = i / step;
			double freq = note < seq.length ? seq[note] : C6;
			int local = note < seq.length ? i % step : i - step * seq.length;
			int length = note < seq.length ? step : hold;
			double env = Math.min(1, local / (0.01 * RATE)) * (note < seq.length ? 1 - 0.4 * local / length : Math.exp(-2.5 * local / length));
			low += alpha * (wave(Wave.SAW, freq, i) - low);
			mix[i] = (float) (low * env);
		}
		return pcm(mix, gain);
	}

	private static short[] stinger(String rarity, float gain)
	{
		String r = rarity == null ? "common" : rarity;
		switch (r)
		{
			case "uncommon":
				return notes(new double[]{G5, C6}, 80, 10, 300, gain, Wave.SINE);
			case "rare":
				return notes(new double[]{C6, E6, G6}, 80, 10, 350, gain, Wave.SINE);
			case "epic":
				return notes(new double[]{C6, E6, G6, C7}, 80, 10, 400, gain, Wave.SINE);
			case "legendary":
			{
				short[] arp = notes(new double[]{C6, E6, G6, C7}, 60, 10, 300, gain, Wave.SINE);
				float[] trem = new float[RATE];
				for (int i = 0; i < trem.length; i++)
				{
					double env = Math.min(1, i / (0.02 * RATE)) * Math.exp(-2.0 * i / RATE);
					trem[i] = (float) (env * (0.6 + 0.4 * Math.sin(2 * Math.PI * 8 * i / RATE)) * Math.sin(2 * Math.PI * C7 * i / RATE));
				}
				short[] tail = pcm(trem, gain * 0.7f);
				short[] all = new short[arp.length + tail.length];
				System.arraycopy(arp, 0, all, 0, arp.length);
				System.arraycopy(tail, 0, all, arp.length, tail.length);
				return all;
			}
			default:
				return notes(new double[]{G5}, 0, 10, 300, gain, Wave.SINE);
		}
	}

	private static short[] whoosh(int ms, float gain)
	{
		int total = ms * RATE / 1000;
		float[] mix = new float[total];
		SplittableRandom rng = new SplittableRandom(7);
		double bp = 0;
		double lp = 0;
		for (int i = 0; i < total; i++)
		{
			double t = i / (double) total;
			double freq = 300 + (2400 - 300) * t;
			double f = 2 * Math.sin(Math.PI * freq / RATE);
			double input = rng.nextDouble() * 2 - 1;
			lp += f * bp;
			double hp = input - lp - 0.5 * bp;
			bp += f * hp;
			double env = Math.sin(Math.PI * t);
			mix[i] = (float) (bp * env);
		}
		return pcm(mix, gain * 0.8f);
	}

	private static short[] noise(int ms, float gain, boolean highPass)
	{
		int total = ms * RATE / 1000;
		float[] mix = new float[total];
		SplittableRandom rng = new SplittableRandom(11);
		double last = 0;
		for (int i = 0; i < total; i++)
		{
			double input = rng.nextDouble() * 2 - 1;
			double out = highPass ? input - last : input;
			last = input;
			mix[i] = (float) (out * 0.5 * (1 - i / (double) total));
		}
		return pcm(mix, gain);
	}

	private static short[] pcm(float[] mix, float gain)
	{
		float peak = 0;
		for (float v : mix)
		{
			peak = Math.max(peak, Math.abs(v));
		}
		float scale = peak > 1 ? gain / peak : gain;
		short[] out = new short[mix.length];
		for (int i = 0; i < mix.length; i++)
		{
			out[i] = (short) Math.round(Math.max(-1, Math.min(1, mix[i] * scale)) * Short.MAX_VALUE);
		}
		return out;
	}

	private static void write(short[] pcm)
	{
		AudioFormat format = new AudioFormat(RATE, 16, 1, true, false);
		byte[] bytes = new byte[pcm.length * 2];
		for (int i = 0; i < pcm.length; i++)
		{
			bytes[2 * i] = (byte) pcm[i];
			bytes[2 * i + 1] = (byte) (pcm[i] >> 8);
		}
		try (SourceDataLine line = AudioSystem.getSourceDataLine(format))
		{
			line.open(format, Math.min(bytes.length, RATE));
			line.start();
			line.write(bytes, 0, bytes.length);
			line.drain();
		}
		catch (Exception | LinkageError e)
		{
			return;
		}
	}
}
