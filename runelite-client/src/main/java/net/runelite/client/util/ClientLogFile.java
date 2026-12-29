package net.runelite.client.util;

import ch.qos.logback.core.PropertyDefinerBase;
import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;

/**
 * Picks the log file of this client, so that clients running side by side don't share one.
 * The first client gets {@code client.log}, the next ones {@code client-2.log}, {@code client-3.log} and so on.
 * A client holds a lock on its name until its process ends, after which the next client to start can reuse it.
 * <p>
 * logback.xml calls this while logging is being set up, so it must not log or load a class that does.
 */
public final class ClientLogFile extends PropertyDefinerBase
{
	private static final String BASE_NAME = "client";
	private static final int MAX_CLIENTS = 1000;

	private static Claim current;

	/**
	 * The log file that this client writes to.
	 */
	public static File get()
	{
		return new File(logsDir().toFile(), currentName() + ".log");
	}

	@Override
	public String getPropertyValue()
	{
		return currentName();
	}

	// logback asks again whenever it reloads its configuration, and the name has to stay the same
	private static synchronized String currentName()
	{
		if (current == null)
		{
			current = claim(logsDir());
		}
		return current.name;
	}

	private static Path logsDir()
	{
		return Paths.get(System.getProperty("user.home"), ".runelite", "logs");
	}

	static Claim claim(Path logsDir)
	{
		try
		{
			Files.createDirectories(logsDir);
			for (int number = 1; number <= MAX_CLIENTS; number++)
			{
				String name = number == 1 ? BASE_NAME : BASE_NAME + "-" + number;
				FileChannel channel = lock(logsDir.resolve(name + ".lock"));
				if (channel != null)
				{
					return new Claim(name, channel);
				}
			}
		}
		catch (IOException e)
		{
			System.err.println("Unable to reserve a log file for this client, using " + BASE_NAME + ".log: " + e);
		}
		return new Claim(BASE_NAME, null);
	}

	private static FileChannel lock(Path file) throws IOException
	{
		FileChannel channel = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
		FileLock lock = null;
		try
		{
			lock = channel.tryLock();
		}
		catch (OverlappingFileLockException e)
		{
			// held by this same process
		}
		finally
		{
			if (lock == null)
			{
				channel.close();
			}
		}
		return lock == null ? null : channel;
	}

	static final class Claim implements AutoCloseable
	{
		final String name;
		// kept open because closing it gives up the lock
		private final FileChannel channel;

		private Claim(String name, FileChannel channel)
		{
			this.name = name;
			this.channel = channel;
		}

		@Override
		public void close() throws IOException
		{
			if (channel != null)
			{
				channel.close();
			}
		}
	}
}
