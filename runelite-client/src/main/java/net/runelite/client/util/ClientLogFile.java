package net.runelite.client.util;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.sift.AbstractDiscriminator;
import java.io.File;
import java.nio.file.Paths;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Picks the log file that this client writes to, so that clients running side by side don't share one.
 * That is {@code client.log} until an account logs in, and {@code client-<account>.log} from then on.
 */
public final class ClientLogFile
{
	/**
	 * First line that a client writes to an account's log file.
	 */
	public static final String CONTINUED_MARKER = "Log continued from ";

	private static final String BASE_NAME = "client";

	private static volatile String name = BASE_NAME;
	private static volatile String account;

	private ClientLogFile()
	{
	}

	/**
	 * The log file that this client writes to now.
	 */
	public static File get()
	{
		return file(name);
	}

	/**
	 * The log file that every client writes to until its account is known.
	 */
	public static File beforeLogin()
	{
		return file(BASE_NAME);
	}

	/**
	 * Moves this client's log to the file of the given account. It stays there after a logout,
	 * until another account logs in.
	 */
	public static void useAccount(String accountName)
	{
		if (accountName == null || accountName.equals(account))
		{
			return;
		}
		account = accountName;
		String next = nameFor(accountName);
		if (next.equals(name))
		{
			return;
		}
		// not a static field: logback loads this class while it is still being set up
		Logger log = LoggerFactory.getLogger(ClientLogFile.class);
		log.info("Log continues in the file of the logged in account");
		String previous = name;
		name = next;
		log.info("{}{}", CONTINUED_MARKER, previous.equals(BASE_NAME) ? BASE_NAME + ".log" : "another account");
	}

	static String nameFor(String accountName)
	{
		String safe = accountName.replaceAll("[^A-Za-z0-9_-]", "_");
		return safe.isEmpty() ? BASE_NAME : BASE_NAME + "-" + safe;
	}

	private static File file(String name)
	{
		return Paths.get(System.getProperty("user.home"), ".runelite", "logs", name + ".log").toFile();
	}

	/**
	 * Tells logback.xml which file a line goes to.
	 */
	public static final class Discriminator extends AbstractDiscriminator<ILoggingEvent>
	{
		@Override
		public String getDiscriminatingValue(ILoggingEvent event)
		{
			return name;
		}

		@Override
		public String getKey()
		{
			return "CLIENT_LOG_NAME";
		}
	}
}
