package net.runelite.client.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.slf4j.LoggerFactory;

public class ClientLogFileTest
{
	private static final String READY = "ready:";

	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	@Test
	public void namesAreNumberedAndReused() throws Exception
	{
		Path logs = folder.getRoot().toPath().resolve("logs");
		try (ClientLogFile.Claim first = ClientLogFile.claim(logs);
			ClientLogFile.Claim third = claimThirdAfterReleasingSecond(logs))
		{
			assertEquals("client", first.name);
			assertEquals("client-3", third.name);
			try (ClientLogFile.Claim next = ClientLogFile.claim(logs))
			{
				assertEquals("client-2", next.name);
			}
		}
	}

	private static ClientLogFile.Claim claimThirdAfterReleasingSecond(Path logs) throws Exception
	{
		try (ClientLogFile.Claim second = ClientLogFile.claim(logs))
		{
			assertEquals("client-2", second.name);
			return ClientLogFile.claim(logs);
		}
	}

	@Test
	public void fallsBackToTheSharedNameWhenTheFolderIsUnusable() throws Exception
	{
		assertEquals("client", ClientLogFile.claim(folder.newFile("logs").toPath()).name);
	}

	@Test(timeout = 60_000)
	public void clientsRunningSideBySideWriteToTheirOwnFile() throws Exception
	{
		File home = folder.newFolder("home");
		Path logs = home.toPath().resolve(".runelite").resolve("logs");
		List<Process> clients = new ArrayList<>();
		try
		{
			for (String id : List.of("one", "two", "three"))
			{
				clients.add(startClient(home, id, "client" + (clients.isEmpty() ? "" : "-" + (clients.size() + 1)) + ".log"));
			}

			assertOnlyMentions(logs.resolve("client.log"), "one");
			assertOnlyMentions(logs.resolve("client-2.log"), "two");
			assertOnlyMentions(logs.resolve("client-3.log"), "three");

			// a client that is killed has no chance to clean up
			Process killed = clients.get(1);
			killed.destroyForcibly();
			assertTrue(killed.waitFor(20, TimeUnit.SECONDS));
			clients.add(startClient(home, "four", "client-2.log"));
		}
		finally
		{
			clients.forEach(Process::destroyForcibly);
		}
	}

	private static Process startClient(File home, String id, String expectedLog) throws Exception
	{
		Process process = new ProcessBuilder(
			Path.of(System.getProperty("java.home"), "bin", "java").toString(),
			"-Duser.home=" + home, "-cp", System.getProperty("java.class.path"),
			FakeClient.class.getName(), id)
			.redirectError(ProcessBuilder.Redirect.INHERIT)
			.start();
		BufferedReader out = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
		String line = out.readLine();
		while (line != null && !line.startsWith(READY))
		{
			line = out.readLine();
		}
		assertEquals(READY + expectedLog, line);
		return process;
	}

	private static void assertOnlyMentions(Path log, String id) throws Exception
	{
		String text = Files.readString(log);
		for (String other : List.of("one", "two", "three"))
		{
			assertEquals(log + " mentions " + other, other.equals(id), text.contains("hello from " + other));
		}
		assertFalse(text.isEmpty());
	}

	public static final class FakeClient
	{
		public static void main(String[] args) throws Exception
		{
			LoggerFactory.getLogger(FakeClient.class).info("hello from {}", args[0]);
			System.out.println(READY + ClientLogFile.get().getName());
			System.in.read();
		}
	}
}
