package net.runelite.client.plugins.microbot.rewards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.Test;
import org.junit.Before;
import org.junit.Rule;
import org.junit.rules.TemporaryFolder;

public class RewardsOutboxTest
{
	@Rule
	public TemporaryFolder folder = new TemporaryFolder();

	private Path dir;

	@Before
	public void makeDir()
	{
		dir = folder.getRoot().toPath();
	}

	private static RewardsOutbox.Event event(String key)
	{
		JsonObject payload = new JsonObject();
		payload.addProperty("questId", "cooks_assistant");
		return new RewardsOutbox.Event(key, "osrs.quest_complete", payload, Instant.parse("2026-12-04T20:11:03Z"), "Europe/Amsterdam");
	}

	@Test
	public void aRetryReusesTheKeyTimeAndPayloadAfterARestart()
	{
		RewardsOutbox box = new RewardsOutbox(dir.resolve(RewardsOutbox.FILE));
		box.load();
		box.owner("owner-a");
		assertTrue(box.add(event("osrs:quest:abcdefabcdef:cooks_assistant")));
		String before = box.batch().get(0).toJson().toString();
		RewardsOutbox again = new RewardsOutbox(dir.resolve(RewardsOutbox.FILE));
		again.load();
		assertFalse(again.owner("owner-a"));
		assertEquals(1, again.size());
		assertEquals(before, again.batch().get(0).toJson().toString());
		JsonObject sent = again.batch().get(0).toJson();
		assertEquals("client", sent.get("source").getAsString());
		assertEquals("2026-12-04T20:11:03Z", sent.get("occurredAt").getAsString());
	}

	@Test
	public void theSameKeyIsQueuedOnceAndBadKeysNever()
	{
		RewardsOutbox box = new RewardsOutbox(null);
		assertTrue(box.add(event("run:labc:manual")));
		assertFalse(box.add(event("run:labc:manual")));
		assertFalse(box.add(event("Bad Key!")));
		assertEquals(1, box.size());
	}

	@Test
	public void itHoldsAtMostTwoHundredAndSendsFiftyAtATime()
	{
		RewardsOutbox box = new RewardsOutbox(null);
		for (int i = 0; i < 230; i++)
		{
			box.add(event("run:l" + i + ":manual"));
		}
		assertEquals(RewardsOutbox.MAX_EVENTS, box.size());
		assertEquals("run:l30:manual", box.keys().get(0));
		List<RewardsOutbox.Event> batch = box.batch();
		assertEquals(RewardsOutbox.BATCH, batch.size());
		box.settled(batch, Set.of(batch.get(0).key, batch.get(1).key));
		assertEquals(198, box.size());
	}

	@Test
	public void anotherAccountDropsWhatTheFirstHadNotSent()
	{
		RewardsOutbox box = new RewardsOutbox(dir.resolve(RewardsOutbox.FILE));
		box.load();
		box.owner("owner-a");
		box.add(event("run:l1:manual"));
		box.checkin(LocalDate.of(2026, 12, 4), Instant.now(), "UTC");
		assertTrue(box.owner("owner-b"));
		assertEquals(0, box.size());
		assertFalse(box.checkedIn(LocalDate.of(2026, 12, 4)));
		assertFalse(box.owner(null));
	}

	@Test
	public void aCheckInIsSentOncePerLocalDay()
	{
		RewardsOutbox box = new RewardsOutbox(dir.resolve(RewardsOutbox.FILE));
		LocalDate today = LocalDate.of(2026, 12, 4);
		assertTrue(box.checkin(today, Instant.now(), "UTC"));
		assertFalse(box.checkin(today, Instant.now(), "UTC"));
		assertTrue(box.checkedIn(today));
		assertEquals(List.of("checkin"), box.keys());
		box.settled(box.batch(), Set.of("checkin"));
		assertTrue(box.checkin(today.plusDays(1), Instant.now(), "UTC"));
		RewardsOutbox again = new RewardsOutbox(dir.resolve(RewardsOutbox.FILE));
		again.load();
		assertTrue(again.checkedIn(today.plusDays(1)));
	}

	@Test
	public void yesterdaysUnsentCheckInDoesNotBlockTodays()
	{
		RewardsOutbox box = new RewardsOutbox(dir.resolve(RewardsOutbox.FILE));
		assertTrue(box.checkin(LocalDate.of(2026, 12, 4), Instant.parse("2026-12-04T22:00:00Z"), "UTC"));
		assertTrue(box.checkin(LocalDate.of(2026, 12, 5), Instant.parse("2026-12-05T08:00:00Z"), "UTC"));
		assertEquals(List.of("checkin", "checkin"), box.keys());
		List<RewardsOutbox.Event> first = box.batch().subList(0, 1);
		box.settled(first, Set.of("checkin"));
		assertEquals(1, box.size());
		assertEquals(Instant.parse("2026-12-05T08:00:00Z"), box.batch().get(0).occurredAt);
	}

	@Test
	public void twoClientsOnOneFileKeepEachOthersEvents()
	{
		RewardsOutbox one = new RewardsOutbox(dir.resolve(RewardsOutbox.FILE));
		RewardsOutbox two = new RewardsOutbox(dir.resolve(RewardsOutbox.FILE));
		one.load();
		two.load();
		assertTrue(one.add(event("run:la:manual")));
		assertTrue(two.add(event("run:lb:manual")));
		assertTrue(one.add(event("run:lc:manual")));
		RewardsOutbox fresh = new RewardsOutbox(dir.resolve(RewardsOutbox.FILE));
		fresh.load();
		assertEquals(List.of("run:la:manual", "run:lb:manual", "run:lc:manual"), fresh.keys());
		two.settled(two.batch(), Set.of("run:la:manual"));
		fresh.load();
		assertEquals(List.of("run:lb:manual", "run:lc:manual"), fresh.keys());
	}

	@Test
	public void aBrokenFileStartsEmpty() throws Exception
	{
		Path file = dir.resolve(RewardsOutbox.FILE);
		java.nio.file.Files.writeString(file, "{not json");
		RewardsOutbox box = new RewardsOutbox(file);
		box.load();
		assertEquals(0, box.size());
	}
}
