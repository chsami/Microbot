package net.runelite.client.eventbus;

import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import org.junit.Test;

public class EventBusLinkageErrorTest
{
	@Test
	public void subscriberBuiltAgainstARemovedApiDoesNotStopTheOthers()
	{
		List<Throwable> errors = new ArrayList<>();
		EventBus eventBus = new EventBus(errors::add);
		OutdatedSubscriber outdated = new OutdatedSubscriber();
		HealthySubscriber healthy = new HealthySubscriber();
		eventBus.register(outdated);
		eventBus.register(healthy);

		eventBus.post(new TestEvent());

		assertEquals(1, errors.size());
		assertSame(outdated.failure, errors.get(0));
		assertEquals(1, healthy.calls);
	}

	public static class TestEvent
	{
	}

	public static class OutdatedSubscriber
	{
		private final NoSuchMethodError failure = new NoSuchMethodError("getHealth");

		@Subscribe(priority = 1)
		public void onTestEvent(TestEvent event)
		{
			throw failure;
		}
	}

	public static class HealthySubscriber
	{
		private int calls;

		@Subscribe
		public void onTestEvent(TestEvent event)
		{
			calls++;
		}
	}
}
