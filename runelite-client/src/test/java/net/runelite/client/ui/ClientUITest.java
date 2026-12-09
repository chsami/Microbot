package net.runelite.client.ui;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.encoder.PatternLayoutEncoder;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.ConsoleAppender;
import ch.qos.logback.core.joran.spi.ConsoleTarget;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import javax.inject.Provider;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.text.Document;
import net.runelite.api.Client;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.RuneLiteConfig;
import net.runelite.client.eventbus.EventBus;
import net.runelite.client.input.MouseManager;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.slf4j.LoggerFactory;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;

public class ClientUITest
{
	private ConfigManager configManager;
	private EventBus eventBus;
	private ClientUI clientUI;
	private PrintStream originalOut;
	private ConsoleAppender<ILoggingEvent> stdoutAppender;

	@Before
	public void setUp() throws Exception
	{
		originalOut = System.out;
		configManager = mock(ConfigManager.class);
		eventBus = new EventBus();
		Constructor<ClientUI> constructor = ClientUI.class.getDeclaredConstructor(RuneLiteConfig.class, MouseManager.class,
			Client.class, ConfigManager.class, Provider.class, EventBus.class, boolean.class, String.class, Provider.class, Provider.class);
		constructor.setAccessible(true);
		clientUI = constructor.newInstance(mock(RuneLiteConfig.class), null, null, configManager,
			(Provider<ClientThread>) () -> null, eventBus, false, "Microbot", null, null);
		eventBus.register(clientUI);
	}

	@After
	public void tearDown() throws Exception
	{
		System.setOut(originalOut);
		LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
		Logger root = context.getLogger(Logger.ROOT_LOGGER_NAME);
		ConsoleLogAppender consoleLogAppender = (ConsoleLogAppender) get("consoleLogAppender");
		if (consoleLogAppender != null)
		{
			consoleLogAppender.uninstall();
		}
		if (stdoutAppender != null)
		{
			root.detachAppender(stdoutAppender);
			stdoutAppender.stop();
			ConsoleLogAppender.bindStdoutAppenders(context, ConsoleTarget.SystemOut.getStream());
		}
	}

	@Test
	public void consoleInitializationKeepsStdoutLogLinesOutOfThePanel() throws Exception
	{
		ByteArrayOutputStream terminal = new ByteArrayOutputStream();
		System.setOut(new PrintStream(terminal, true, StandardCharsets.UTF_8));

		LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
		PatternLayoutEncoder encoder = new PatternLayoutEncoder();
		encoder.setContext(context);
		encoder.setPattern("%msg%n");
		encoder.start();
		stdoutAppender = new ConsoleAppender<>();
		stdoutAppender.setContext(context);
		stdoutAppender.setEncoder(encoder);
		stdoutAppender.start();
		Logger root = context.getLogger(Logger.ROOT_LOGGER_NAME);
		root.addAppender(stdoutAppender);

		AtomicReference<LogConsolePanel> panel = new AtomicReference<>();
		onEdt(() -> panel.set(new LogConsolePanel()));
		set("consolePanel", panel.get());
		Method initialize = ClientUI.class.getDeclaredMethod("initializeConsoleLogging");
		initialize.setAccessible(true);
		initialize.invoke(clientUI);

		String line = "console init probe " + System.nanoTime();
		root.warn(line);
		onEdt(() -> { });
		onEdt(() -> { });

		JTextArea textArea = (JTextArea) ((JScrollPane) panel.get().getComponent(0)).getViewport().getView();
		AtomicReference<String> text = new AtomicReference<>();
		onEdt(() ->
		{
			Document document = textArea.getDocument();
			text.set(document.getText(0, document.getLength()));
		});

		assertEquals(1, occurrences(text.get(), line));
		assertTrue(terminal.toString(StandardCharsets.UTF_8).contains(line));
	}

	private Object get(String name) throws ReflectiveOperationException
	{
		Field field = ClientUI.class.getDeclaredField(name);
		field.setAccessible(true);
		return field.get(clientUI);
	}

	private void set(String name, Object value) throws ReflectiveOperationException
	{
		Field field = ClientUI.class.getDeclaredField(name);
		field.setAccessible(true);
		field.set(clientUI, value);
	}

	private static int occurrences(String text, String needle)
	{
		int count = 0;
		for (int i = text.indexOf(needle); i >= 0; i = text.indexOf(needle, i + 1))
		{
			count++;
		}
		return count;
	}

	private static void onEdt(ThrowingRunnable runnable) throws Exception
	{
		AtomicReference<Exception> failure = new AtomicReference<>();
		SwingUtilities.invokeAndWait(() ->
		{
			try
			{
				runnable.run();
			}
			catch (Exception ex)
			{
				failure.set(ex);
			}
		});
		if (failure.get() != null)
		{
			throw failure.get();
		}
	}

	private interface ThrowingRunnable
	{
		void run() throws Exception;
	}
}
