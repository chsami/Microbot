package net.runelite.client.plugins.microbot.rewards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import com.google.gson.JsonObject;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.imageio.ImageIO;
import org.junit.Test;

public class RewardsApiTest
{
	static final String TOKEN = "mbc_" + "a".repeat(43);

	private String token = TOKEN;
	private final List<String> calls = new ArrayList<>();
	private RewardsApi.Answer answer = new RewardsApi.Answer(200, "{'enabled': false, 'reason': 'admin_only'}".replace('\'', '"'), null);

	private final RewardsApi client = new RewardsApi(() -> Optional.ofNullable(token), "https://microbot.cloud/api/", (method, url, headers, body) ->
	{
		calls.add(method + " " + url + " " + headers.keySet() + " " + body);
		return answer;
	}, "client-test");

	interface Call
	{
		void run() throws Exception;
	}

	private static RewardsApi.Failure fails(Call call)
	{
		try
		{
			call.run();
		}
		catch (RewardsApi.Failure f)
		{
			return f;
		}
		catch (Exception e)
		{
			throw new AssertionError("expected a rewards failure", e);
		}
		fail("expected a rewards failure");
		return null;
	}

	@Test
	public void itCallsOnlyTheRewardsRoutesOfTheApiHostWithTheClientToken() throws Exception
	{
		JsonObject state = client.state();
		assertFalse(RewardsState.parse(state).enabled);
		assertEquals("admin_only", RewardsState.parse(state).reason);
		assertEquals(List.of("GET https://microbot.cloud/api/rewards/state [X-Microbot-Client-Token] null"), calls);
		assertEquals(RewardsKeys.sha256Hex(TOKEN).substring(0, 16), client.tokenOwner());
	}

	@Test
	public void signedOutItSendsNothing()
	{
		token = null;
		assertFalse(client.signedIn());
		assertNull(client.tokenOwner());
		fails(client::state);
		assertEquals(List.of(), calls);
	}

	@Test
	public void eventsGoOutInTheContractsEnvelope() throws Exception
	{
		JsonObject payload = new JsonObject();
		payload.addProperty("runId", "5b2f0a3c-9d4e-4f61-8a7b-1c2d3e4f5a6b");
		payload.addProperty("script", "Woodcutting");
		RewardsOutbox.Event event = new RewardsOutbox.Event("run:5b2f0a3c-9d4e-4f61-8a7b-1c2d3e4f5a6b:manual", "script.manual_start", payload, Instant.parse("2026-12-04T20:11:03Z"), "UTC");
		client.events(List.of(event), Instant.parse("2026-12-04T20:11:09Z"));
		String sent = calls.get(0);
		assertTrue(sent, sent.startsWith("POST https://microbot.cloud/api/rewards/events"));
		JsonObject body = RewardsFixtures.json(sent.substring(sent.indexOf('{')).replace('"', '\''));
		assertEquals(2, body.get("v").getAsInt());
		assertEquals("client-test", body.get("appVersion").getAsString());
		assertEquals("2026-12-04T20:11:09Z", body.get("sentAt").getAsString());
		JsonObject first = body.getAsJsonArray("events").get(0).getAsJsonObject();
		assertEquals("client", first.get("source").getAsString());
		assertEquals("script.manual_start", first.get("type").getAsString());
		assertEquals("Woodcutting", first.getAsJsonObject("payload").get("script").getAsString());
		assertFalse("clients never send amounts", first.has("sparks"));
	}

	@Test
	public void rateLimitsAndConflictsComeBackWithTheirDetails()
	{
		answer = new RewardsApi.Answer(429, "", "17");
		RewardsApi.Failure limited = fails(client::state);
		assertEquals(17, limited.retryAfterSeconds);
		answer = new RewardsApi.Answer(409, "{\"code\": \"not_available\"}", null);
		RewardsApi.Failure conflict = fails(() -> client.openChest("ch_12"));
		assertEquals("not_available", conflict.errorCode);
		assertTrue(calls.get(1), calls.get(1).startsWith("POST https://microbot.cloud/api/rewards/chests/ch_12/open"));
		assertTrue("the open says where it came from: " + calls.get(1), calls.get(1).endsWith("{\"source\":\"client\"}"));
		assertEquals(60, RewardsApi.retryAfter("soon"));
		assertEquals("Chests can't be opened yet", RewardsPlugin.chestFailure("not_available"));
	}

	@Test
	public void theStateReadsTheContractShape()
	{
		RewardsState s = RewardsState.parse(RewardsFixtures.state(1842, RewardsFixtures.celebration("c_9f2e", "daily_goal", "emulator", 3, "2026-12-04T20:11:03Z",
			"{'sparks': 95, 'goal': 40}")));
		assertTrue(s.enabled);
		assertEquals(1842, s.stateVersion);
		assertEquals(23, s.streak);
		assertEquals("blaze", s.flameTier);
		assertEquals(340, s.prisms);
		assertEquals(3, s.quests.size());
		assertTrue(s.quests.get(2).pendingHuman);
		assertEquals("ch_12", s.firstChest().id);
		assertEquals("steel", s.league.tier);
		assertEquals("theme_neon", s.theme);
		assertEquals(1, s.pending.size());
		assertEquals("emulator", s.pending.get(0).origin);
		assertEquals(15, s.sparksToGoal());
		RewardsState empty = RewardsState.parse(RewardsFixtures.json("{'enabled': true, 'stateVersion': 1, 'league': null, 'quests': [], 'monthly': null}"));
		assertNull(empty.league);
		assertTrue(empty.quests.isEmpty());
		assertEquals("out", empty.flameTier);
	}

	@Test
	public void theChestBonusAndTheFreeEarnBackShow()
	{
		JsonObject boost = RewardsFixtures.json("{'tier': 'iron', 'finalTier': 'iron', 'reward': {'kind': 'boost', 'amount': 30, 'bonusPrisms': 40}}");
		assertEquals("Spark Boost · 30 min", CelebrationText.rewardPill(boost));
		assertTrue(CelebrationText.chestNote(boost), CelebrationText.chestNote(boost).startsWith("Spark Boost · 30 min · ") && CelebrationText.chestNote(boost).contains("40"));
		RewardsState open = RewardsState.parse(RewardsFixtures.json("{'enabled': true, 'stateVersion': 3, 'streak': {'current': 1, 'repair': "
			+ "{'until': '2026-12-06T23:00:00Z', 'costPrisms': 300, 'lostStreak': 23, 'earnBack': {'goalMet': true, 'questsDone': 1, 'available': true}}}}"));
		assertTrue(open.repair.earnBackAvailable);
		assertTrue(RewardsPanel.earnBack(open.repair).contains("quests 1/3"));
		RewardsState used = RewardsState.parse(RewardsFixtures.json("{'enabled': true, 'stateVersion': 3, 'streak': {'current': 1, 'repair': "
			+ "{'until': '2026-12-06T23:00:00Z', 'costPrisms': 300, 'lostStreak': 23, 'earnBack': {'goalMet': false, 'questsDone': 0, 'available': false}}}}"));
		assertFalse(used.repair.earnBackAvailable);
		assertEquals("", RewardsPanel.earnBack(used.repair));
	}

	@Test
	public void theCloudSectionSumsUpTheDay() throws Exception
	{
		RewardsState s = RewardsState.parse(RewardsFixtures.state(1842, ""));
		assertEquals("23-day streak", RewardsSection.streakLine(s));
		assertEquals("25 / 40 Sparks", RewardsSection.goalLine(s));
		assertTrue(RewardsSection.tooltip(s).contains("A chest is waiting"));
		RewardsState none = RewardsState.parse(RewardsFixtures.json("{'enabled': true, 'stateVersion': 1, 'quests': []}"));
		assertEquals("Start a streak today", RewardsSection.streakLine(none));
		RewardsSection section = new RewardsSection(() -> { }, () -> { }, () -> { });
		section.show(s);
		section.setSize(RewardsPanel.WIDTH, RewardsSection.HEIGHT);
		BufferedImage image = new BufferedImage(RewardsPanel.WIDTH, RewardsSection.HEIGHT, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		section.paint(g);
		g.dispose();
		File out = new File("build", "rewards-frames");
		out.mkdirs();
		ImageIO.write(image, "png", new File(out, "cloud-section.png"));
		assertTrue((image.getRGB(14, 14) >>> 24) > 0);
		assertTrue(RewardsSection.tooltip(s).contains("Prisms: 340"));
		assertTrue(RewardsPanel.checkinDone(s));
		assertFalse(RewardsPanel.checkinDone(none));
		assertEquals("Your 23-day streak is at risk · 15 more Sparks today keeps it", CelebrationText.atRiskToast(s));
		section.off();
		assertTrue(section.isOff());
		BufferedImage offImage = new BufferedImage(RewardsPanel.WIDTH, RewardsSection.HEIGHT, BufferedImage.TYPE_INT_ARGB);
		Graphics2D og = offImage.createGraphics();
		section.paint(og);
		og.dispose();
		ImageIO.write(offImage, "png", new File(out, "cloud-section-off.png"));
		section.show(s);
		assertFalse(section.isOff());
	}
}
