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
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ClientLogFileTest
{
	private static final String READY = "ready:";

	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	@Test
	public void accountNamesBecomeSafeFileNames()
	{
		assertEquals("client-Zezima", ClientLogFile.nameFor("Zezima"));
		assertEquals("client-Iron_Man-1", ClientLogFile.nameFor("Iron\u00A0Man-1"));
		assertEquals("client-___x_y", ClientLogFile.nameFor("../x/y"));
		assertEquals("client", ClientLogFile.nameFor(""));
	}

	@Test(timeout = 60_000)
	public void clientsRunningSideBySideWriteToTheFileOfTheirAccount() throws Exception
	{
		File home = folder.newFolder("home");
		Path logs = home.toPath().resolve(".runelite").resolve("logs");
		List<Process> clients = new ArrayList<>();
		try
		{
			clients.add(startClient(home, "client-Main_One.log", "Main One"));
			clients.add(startClient(home, "client-Alt.log", "Alt"));
			clients.add(startClient(home, "client-Second.log", "First", "Second"));

			String shared = Files.readString(logs.resolve("client.log"));
			assertEquals(3, shared.split("before login", -1).length - 1);
			assertFalse(shared.contains("playing"));

			assertOnlyPlays(logs.resolve("client-Main_One.log"), "Main One");
			assertOnlyPlays(logs.resolve("client-Alt.log"), "Alt");
			assertOnlyPlays(logs.resolve("client-First.log"), "First");
			assertOnlyPlays(logs.resolve("client-Second.log"), "Second");
		}
		finally
		{
			clients.forEach(Process::destroyForcibly);
		}
	}

	private static Process startClient(File home, String expectedLog, String... accounts) throws Exception
	{
		List<String> command = new ArrayList<>(List.of(
			Path.of(System.getProperty("java.home"), "bin", "java").toString(),
			"-Duser.home=" + home, "-cp", System.getProperty("java.class.path"),
			FakeClient.class.getName()));
		command.addAll(List.of(accounts));
		Process process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT).start();
		BufferedReader out = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
		String line = out.readLine();
		while (line != null && !line.startsWith(READY))
		{
			line = out.readLine();
		}
		assertEquals(READY + expectedLog, line);
		return process;
	}

	private static void assertOnlyPlays(Path log, String account) throws Exception
	{
		List<String> lines = Files.readAllLines(log);
		assertTrue(lines.get(0), lines.get(0).contains(ClientLogFile.CONTINUED_MARKER));
		assertTrue(lines.get(1), lines.get(1).endsWith("playing " + account));
		assertEquals(1, lines.stream().filter(line -> line.contains("playing")).count());
	}

	public static final class FakeClient
	{
		public static void main(String[] accounts) throws Exception
		{
			Logger log = LoggerFactory.getLogger(FakeClient.class);
			log.info("before login");
			for (String account : accounts)
			{
				ClientLogFile.useAccount(account);
				ClientLogFile.useAccount(account);
				log.info("playing {}", account);
			}
			System.out.println(READY + ClientLogFile.get().getName());
			System.in.read();
		}
	}
}
