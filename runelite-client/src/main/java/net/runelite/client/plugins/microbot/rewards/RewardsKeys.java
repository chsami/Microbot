package net.runelite.client.plugins.microbot.rewards;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class RewardsKeys
{
	static final Pattern KEY = Pattern.compile("^[a-z0-9:._-]{3,64}$");
	static final int MAX_KEY = 64;
	static final int MAX_TEXT = 64;
	static final String CHECKIN = "checkin";
	private static final Pattern QUEST_DONE = Pattern.compile("congratulations, you've completed a quest: (.+)", Pattern.CASE_INSENSITIVE);
	private static final Pattern TAGS = Pattern.compile("<[^>]*>|@[a-z_]+@");

	private RewardsKeys()
	{
	}

	static boolean dayScoped(String key)
	{
		return CHECKIN.equals(key) || key.startsWith("dash:view:") || key.startsWith("emu:xp:");
	}

	static boolean valid(String key)
	{
		return key != null && KEY.matcher(key).matches();
	}

	public static String newRunId()
	{
		return UUID.randomUUID().toString();
	}

	static String manualStart(String runId)
	{
		return "run:" + fit(runId, MAX_KEY - "run:".length() - ":manual".length()) + ":manual";
	}

	static String questComplete(long accountHash, String questId)
	{
		String prefix = "osrs:quest:" + acct12(accountHash) + ":";
		return prefix + fit(questId, MAX_KEY - prefix.length());
	}

	static String acct12(long accountHash)
	{
		return sha256Hex(Long.toString(accountHash)).substring(0, 12);
	}

	static String questFromMessage(String message)
	{
		if (message == null)
		{
			return null;
		}
		String plain = TAGS.matcher(message).replaceAll("").trim();
		Matcher m = QUEST_DONE.matcher(plain);
		if (!m.matches())
		{
			return null;
		}
		String name = m.group(1).trim();
		while (name.endsWith(".") || name.endsWith("!"))
		{
			name = name.substring(0, name.length() - 1).trim();
		}
		return name.isEmpty() ? null : name;
	}

	static String slug(String text)
	{
		String lower = text == null ? "" : text.toLowerCase(Locale.ROOT).replace("'", "");
		StringBuilder out = new StringBuilder();
		boolean gap = false;
		for (int i = 0; i < lower.length(); i++)
		{
			char c = lower.charAt(i);
			if (c >= 'a' && c <= 'z' || c >= '0' && c <= '9')
			{
				if (gap && out.length() > 0)
				{
					out.append('_');
				}
				out.append(c);
				gap = false;
			}
			else
			{
				gap = true;
			}
		}
		return out.length() == 0 ? "unknown" : out.toString();
	}

	static String fit(String id, int room)
	{
		String clean = id == null ? "" : id.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]", "_");
		return clean.length() <= room && !clean.isEmpty() ? clean : sha256Hex(id == null ? "" : id).substring(0, 24);
	}

	static String text(String value)
	{
		if (value == null || value.isEmpty())
		{
			return "unknown";
		}
		return value.length() <= MAX_TEXT ? value : value.substring(0, MAX_TEXT);
	}

	static String pathSegment(String id)
	{
		return id == null ? "" : id.replaceAll("[^A-Za-z0-9_.-]", "");
	}

	static String sha256Hex(String text)
	{
		try
		{
			return hex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException e)
		{
			throw new IllegalStateException(e);
		}
	}

	private static String hex(byte[] bytes)
	{
		StringBuilder hex = new StringBuilder(bytes.length * 2);
		for (byte b : bytes)
		{
			hex.append(Character.forDigit((b >> 4) & 0xF, 16)).append(Character.forDigit(b & 0xF, 16));
		}
		return hex.toString();
	}
}
