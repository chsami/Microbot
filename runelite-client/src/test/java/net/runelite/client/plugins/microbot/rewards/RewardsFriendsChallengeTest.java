package net.runelite.client.plugins.microbot.rewards;

import static net.runelite.client.plugins.microbot.rewards.RewardsFixtures.parsed;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonObject;
import java.awt.Container;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;
import org.junit.Test;

public class RewardsFriendsChallengeTest
{
	static final String AT = CasinoFramesTest.AT;

	static
	{
		CasinoAtlas.get().preload("core");
		CasinoAtlas.get().preload("bits");
	}

	static JsonObject active(int days, int met, int paused, String today)
	{
		return RewardsFixtures.json("{'available': false, 'lockedReason': 'active', 'cost': 50, 'minStreak': 3, 'options': [{'days': 7, 'back': 100}, {'days': 14, 'back': 200}],"
			+ "'active': {'id': 'chl_3f2a9c1b7d4e', 'days': " + days + ", 'back': " + (days == 14 ? 200 : 100) + ", 'cost': 50, 'startDay': '2026-12-02', 'startedAt': '2026-12-02T09:00:00Z',"
			+ "'metDays': " + met + ", 'pausedDays': " + paused + ", 'today': '" + today + "', 'cancelUntil': '2026-12-03T02:00:00Z'}, 'last': null}");
	}

	static JsonObject last(String status, int met, int returned)
	{
		return RewardsFixtures.json("{'available': true, 'lockedReason': null, 'cost': 50, 'minStreak': 3, 'options': [{'days': 7, 'back': 100}, {'days': 14, 'back': 200}], 'active': null,"
			+ "'last': {'id': 'chl_3f2a9c1b7d4e', 'days': 7, 'back': 100, 'cost': 50, 'status': '" + status + "', 'metDays': " + met + ", 'returned': " + returned + ", 'endedAt': '2026-12-04T10:00:00Z'}}");
	}

	static JsonObject available()
	{
		return RewardsFixtures.json("{'available': true, 'lockedReason': null, 'cost': 50, 'minStreak': 3, 'options': [{'days': 7, 'back': 100}, {'days': 14, 'back': 200}], 'active': null, 'last': null}");
	}

	static JsonObject friends(int count, int requests, String quest)
	{
		return RewardsFixtures.json("{'count': " + count + ", 'max': 50, 'requests': " + requests + ", 'questInvites': 0, 'quest': " + quest + "}");
	}

	static String quest(String status, int mine, int theirs)
	{
		return "{'id': 'fq_4d5e6f708192', 'week': '2026-W49', 'status': '" + status + "', 'friend': {'ref': 'f_9c2e41aa07b3d5e1', 'name': 'Merry Otter', 'frame': 'frame_ember', 'bitColor': 'bit_ember'},"
			+ "'target': 5, 'mine': " + mine + ", 'theirs': " + theirs + ", 'daysLeft': 3, 'endsAt': '2026-12-07T00:00:00Z', 'chestId': " + ("done".equals(status) ? "'ch_77'" : "null") + "}";
	}

	static JsonObject board()
	{
		return RewardsFixtures.json("{'enabled': true, 'available': true, 'code': 'K7Q3M-9XHDA', 'max': 50, 'count': 4,"
			+ "'board': {'week': '2026-W49', 'endsAt': '2026-12-07T00:00:00Z', 'rows': ["
			+ "{'rank': 1, 'isMe': false, 'ref': 'f_9c2e41aa07b3d5e1', 'name': 'Merry Otter', 'frame': 'frame_ember', 'bitColor': 'bit_ember', 'weeklySparks': 514},"
			+ "{'rank': 2, 'isMe': false, 'ref': 'f_1b2c3d4e5f607182', 'name': 'Calm Heron with a very long display name', 'frame': null, 'bitColor': null, 'weeklySparks': 402},"
			+ "{'rank': 3, 'isMe': false, 'ref': 'f_2b2c3d4e5f607182', 'name': 'Quiet Lynx', 'frame': null, 'bitColor': 'bit_mint', 'weeklySparks': 233},"
			+ "{'rank': 4, 'isMe': true, 'ref': null, 'name': 'Swift Penguin', 'frame': 'frame_frost', 'bitColor': 'bit_mint', 'weeklySparks': 212},"
			+ "{'rank': null, 'isMe': false, 'ref': 'f_3b2c3d4e5f607182', 'name': 'Bold Badger', 'frame': null, 'bitColor': null, 'weeklySparks': null}]},"
			+ "'quest': null, 'questInvites': []}");
	}

	static RewardsState state(JsonObject challenge, JsonObject friends, JsonObject friendsBoard)
	{
		JsonObject s = CasinoFramesTest.richState();
		if (challenge != null)
		{
			s.add("challenge", challenge);
		}
		if (friends != null)
		{
			s.add("friends", friends);
		}
		return RewardsState.parse(s, CasinoFramesTest.board(), friendsBoard);
	}

	static Path out()
	{
		File dir = new File("build", "rewards-frames/client-friends");
		dir.mkdirs();
		return dir.toPath();
	}

	static Celebration challengeDone(int days)
	{
		return parsed("c" + days, "prism_rain", "client", 2, AT, "{'amount': " + (days == 14 ? 200 : 100) + ", 'reason': 'challenge', 'challenge': {'id': 'chl_3f2a9c1b7d4e', 'days': " + days + ", 'metDays': " + days + "}}");
	}

	static Celebration friendQuest()
	{
		return parsed("fq", "friend_quest", "server", 2, AT,
			"{'id': 'fq_4d5e6f708192', 'week': '2026-W49', 'result': 'done', 'friend': {'name': 'Merry Otter', 'frame': 'frame_ember', 'bitColor': 'bit_ember'}, 'mine': 5, 'theirs': 5, 'target': 5,"
				+ "'chestId': 'ch_77', 'chestTier': 'gold'}");
	}

	static Celebration lostWithChallenge()
	{
		return parsed("sl", "streak_lost", "server", 2, AT, "{'lost': 23, 'repairUntil': '2026-12-06T23:00:00Z', 'challenge': {'id': 'chl_3f2a9c1b7d4e', 'days': 7, 'metDays': 4, 'cost': 50}}");
	}

	@Test
	public void absentFieldsHideEverythingQuietly()
	{
		RewardsState s = state(null, null, null);
		assertNull(s.challenge);
		assertNull(s.friends);
		assertEquals(0, RewardsPanel.challengeHeight(s, 225));
		assertNull(RewardsPanel.challengeTooltip(s));
		JsonObject raw = CasinoFramesTest.richState();
		raw.add("challenge", com.google.gson.JsonNull.INSTANCE);
		raw.add("friends", com.google.gson.JsonNull.INSTANCE);
		RewardsState nulls = RewardsState.parse(raw, null, RewardsFixtures.json("{'enabled': true, 'available': false}"));
		assertNull(nulls.challenge);
		assertNull(nulls.friends);
		RewardsState locked = state(RewardsFixtures.json("{'available': false, 'lockedReason': 'streak_short', 'cost': 50, 'options': [], 'active': null, 'last': null}"), null, null);
		assertEquals("a locked challenge with nothing to show has no row", 0, RewardsPanel.challengeHeight(locked, 225));
	}

	@Test
	public void theChallengeRowFollowsItsState()
	{
		RewardsState seven = state(active(7, 3, 1, "pending"), null, null);
		assertEquals(3, seven.challenge.active.metDays);
		assertEquals(1, seven.challenge.active.pausedDays);
		assertEquals(46, RewardsPanel.challengeHeight(seven, 225));
		assertEquals(54, RewardsPanel.challengeHeight(state(active(14, 9, 0, "met"), null, null), 225));
		assertEquals(30, RewardsPanel.challengeHeight(state(last("completed", 7, 100), null, null), 225));
		assertEquals(30, RewardsPanel.challengeHeight(state(available(), null, null), 225));
		assertEquals("3 of 7 days done", CelebrationText.challengeProgress(seven.challenge.active));
		String tip = RewardsPanel.challengeTooltip(seven);
		assertTrue(tip, tip.contains("Meet your goal today to count it") && tip.contains("Paused 1 day so far") && tip.contains("+100 Prisms when you finish"));
		assertFalse("the cancel window has closed by serverNow", tip.contains("full refund"));
		assertTrue(RewardsPanel.challengeTooltip(state(available(), null, null)).contains("Put in 50 Prisms, meet your goal on 7 days and get 100 Prisms back."));
	}

	@Test
	public void everyEndedChallengeHasItsOwnLine()
	{
		assertEquals("Streak Challenge complete", CelebrationText.challengeLastTitle(state(last("completed", 7, 100), null, null).challenge.last));
		assertEquals("7 of 7 days · +100 Prisms", CelebrationText.challengeLastSub(state(last("completed", 7, 100), null, null).challenge.last));
		assertEquals("Streak Challenge ended", CelebrationText.challengeLastTitle(state(last("failed", 4, 0), null, null).challenge.last));
		assertEquals("A missed day ended it after 4 of 7 days. The 50 Prisms were not returned.", CelebrationText.challengeLastSub(state(last("failed", 4, 0), null, null).challenge.last));
		assertEquals("Cancelled · 50 Prisms returned", CelebrationText.challengeLastSub(state(last("cancelled", 1, 50), null, null).challenge.last));
		assertEquals("Stopped after 2 of 7 days", CelebrationText.challengeLastSub(state(last("stopped", 2, 0), null, null).challenge.last));
		assertEquals("Ended by the Microbot team", CelebrationText.challengeLastSub(state(last("ended_admin", 2, 50), null, null).challenge.last));
		assertEquals("Streak Challenge complete", CelebrationText.reason("challenge"));
	}

	@Test
	public void friendsReadFromStateAndTheBoard()
	{
		RewardsState s = state(null, friends(4, 1, quest("active", 3, 2)), board());
		assertEquals(4, s.friends.count);
		assertEquals(1, s.friends.requests);
		assertEquals("Friend quest 3/5 with Merry Otter", CelebrationText.friendQuestLine(s.friends.quest));
		List<RewardsState.FriendRow> rows = RewardsPanel.friendRows(s.friends);
		assertEquals("top 3 plus you", 4, rows.size());
		assertTrue(rows.get(3).me);
		assertNull("hidden Sparks stay null, never 0", s.friends.board.get(4).weeklySparks);
		assertNull(s.friends.board.get(4).rank);
		assertEquals(8 + 24 + 36 + 4 * 20 + 4 + 24, RewardsPanel.friendsCardHeight(s));
		RewardsState alone = state(null, friends(0, 0, "null"), null);
		assertTrue(RewardsPanel.friendsAlone(alone.friends));
		assertEquals(8 + 24, RewardsPanel.friendsCardHeight(alone));
		RewardsState noBoard = state(null, friends(4, 0, "null"), null);
		assertEquals("the board waits for GET /friends", 8 + 24 + 24, RewardsPanel.friendsCardHeight(noBoard));
		assertEquals("Invited Merry Otter · waiting for them", CelebrationText.friendQuestLine(state(null, friends(4, 0, quest("invited", 0, 0)), null).friends.quest));
		assertEquals("Friend quest complete", CelebrationText.friendQuestLine(state(null, friends(4, 0, quest("done", 5, 5)), null).friends.quest));
		assertEquals("Friend quest ended at 3/5. A new week starts on Monday.", CelebrationText.friendQuestLine(state(null, friends(4, 0, quest("expired", 3, 4)), null).friends.quest));
		assertEquals("This week's friend quest ended", CelebrationText.friendQuestLine(state(null, friends(4, 0, quest("ended", 1, 0)), null).friends.quest));
		JsonObject invited = board();
		invited.add("questInvites", RewardsFixtures.json("{'a': [{'id': 'fq_1', 'from': {'ref': 'f_1', 'name': 'Calm Heron'}, 'expiresAt': '2026-12-06T00:00:00Z'}]}").get("a"));
		RewardsState asked = state(null, friends(4, 0, "null"), invited);
		assertEquals("Calm Heron invited you to a friend quest", RewardsPanel.friendsQuestText(asked.friends));
	}

	@Test
	public void theFriendsBoardIsFetchedAtMostEveryFiveMinutesWhileShown()
	{
		long now = 1_000_000_000_000L;
		assertFalse("off while the option is off", RewardsPlugin.friendsDue(false, true, 0, now));
		assertFalse("not while the panel is hidden", RewardsPlugin.friendsDue(true, false, 0, now));
		assertTrue(RewardsPlugin.friendsDue(true, true, 0, now));
		assertFalse(RewardsPlugin.friendsDue(true, true, now - 60_000_000_000L, now));
		assertTrue(RewardsPlugin.friendsDue(true, true, now - RewardsPlugin.FRIENDS_NANOS, now));
	}

	@Test
	public void theChallengeReturnIsAMidMomentWithItsOwnTimeline() throws IOException
	{
		RewardsState s = state(active(7, 6, 0, "met"), null, null);
		Celebration c = challengeDone(7);
		assertEquals(CasinoScene.CHALLENGE, CasinoScene.kindKey(c));
		assertEquals(CasinoScene.Size.MID, CasinoScene.size(c));
		assertEquals(CasinoScene.Size.MINOR, CasinoScene.size(parsed("p", "prism_rain", "server", 4, AT, "{'amount': 40, 'reason': 'admin'}")));
		assertEquals(List.of("chime", "counterTick"), CasinoSound.cues(RewardsTokens.get(), c));
		CasinoScene full = new CasinoScene(c, s, CasinoScene.Mode.FULL, null);
		assertEquals(3400, full.duration());
		for (double ms : new double[]{300, 800, 1600, 2400})
		{
			BufferedImage image = CasinoFramesTest.render(full, 1280, 800, ms, 1);
			ImageIO.write(image, "png", out().resolve("mid-prism_rain-challenge-1280x800-" + (int) ms + ".png").toFile());
		}
		assertEquals("every pip lit once the pips have played", 7, full.pipsLit);
		CasinoFramesTest.render(full, 765, 503, 700, 1);
		assertTrue("pips light one by one: " + full.pipsLit, full.pipsLit > 0 && full.pipsLit < 7);
		ImageIO.write(CasinoFramesTest.render(full, 765, 503, 2400, 1), "png", out().resolve("mid-prism_rain-challenge-765x503.png").toFile());
		CasinoScene fourteen = new CasinoScene(challengeDone(14), s, CasinoScene.Mode.FULL, null);
		ImageIO.write(CasinoFramesTest.render(fourteen, 765, 503, 2400, 1), "png", out().resolve("mid-prism_rain-challenge-14-765x503.png").toFile());
		assertEquals(14, fourteen.pipsLit);
		CasinoScene calm = new CasinoScene(c, s, CasinoScene.Mode.CALM, null);
		BufferedImage early = CasinoFramesTest.render(calm, 765, 503, 400, 1);
		BufferedImage late = CasinoFramesTest.render(calm, 765, 503, 2000, 1);
		ImageIO.write(late, "png", out().resolve("mid-prism_rain-challenge-reduced.png").toFile());
		assertEquals("reduced frames at 400 and 2000 ms are identical", 0, CasinoFramesTest.changedPixels(early, late));
		assertEquals(7, calm.pipsLit);
		assertEquals(CasinoScene.CALM_MS, calm.duration());
		CasinoScene toast = new CasinoScene(c, s, CasinoScene.Mode.TOAST, null);
		ImageIO.write(CasinoFramesTest.render(toast, 765, 503, 1500, 1), "png", out().resolve("toast-prism_rain-challenge.png").toFile());
		assertEquals(CasinoScene.Size.MINOR, toast.size);
		assertTrue(toast.titleLines >= 1);
		assertEquals("7 of 7 days · +100 Prisms", CelebrationText.challengeDoneSub(c));
	}

	@Test
	public void aFriendQuestIsAMinorCardAndALostChallengeIsNamed() throws IOException
	{
		RewardsState s = state(null, friends(4, 0, quest("done", 5, 5)), board());
		CasinoScene friend = new CasinoScene(friendQuest(), s, CasinoScene.Mode.FULL, null);
		assertEquals(CasinoScene.Size.MINOR, friend.size);
		assertEquals(2600, friend.duration());
		assertEquals(List.of("chime"), CasinoSound.cues(RewardsTokens.get(), friendQuest()));
		ImageIO.write(CasinoFramesTest.render(friend, 765, 503, 1200, 1), "png", out().resolve("minor-friend_quest.png").toFile());
		assertEquals("a long minor title wraps instead of being cut", 2, friend.titleLines);
		assertEquals(null, CasinoScene.splitTitle("Daily goal", 132));
		CasinoScene lost = new CasinoScene(lostWithChallenge(), s, CasinoScene.Mode.FULL, null);
		ImageIO.write(CasinoFramesTest.render(lost, 765, 503, 1500, 1), "png", out().resolve("mid-streak_lost-challenge.png").toFile());
		assertEquals("Your Streak Challenge ended after 4 of 7 days", lost.challengeLine);
		CasinoScene lostCard = new CasinoScene(lostWithChallenge(), s, CasinoScene.Mode.TOAST, null);
		ImageIO.write(CasinoFramesTest.render(lostCard, 765, 503, 1500, 1), "png", out().resolve("toast-streak_lost-challenge.png").toFile());
		assertEquals("Your Streak Challenge ended after 4 of 7 days", lostCard.challengeLine);
		CasinoScene plain = new CasinoScene(parsed("sl2", "streak_lost", "server", 2, AT, "{'lost': 23, 'repairUntil': '2026-12-06T23:00:00Z'}"), s, CasinoScene.Mode.FULL, null);
		CasinoFramesTest.render(plain, 765, 503, 1500, 1);
		assertNull(plain.challengeLine);
	}

	@Test
	public void newMomentsKeepTheTextMinimumAndTheCopyRules()
	{
		RewardsState s = state(active(7, 6, 0, "met"), friends(4, 0, quest("done", 5, 5)), board());
		for (Celebration c : new Celebration[]{challengeDone(7), challengeDone(14), friendQuest(), lostWithChallenge()})
		{
			for (CasinoScene.Mode mode : CasinoScene.Mode.values())
			{
				CasinoDraw.resetSmallestText();
				CasinoScene scene = new CasinoScene(c, s, mode, null);
				CasinoFramesTest.render(scene, 765, 503, mode == CasinoScene.Mode.FULL ? 2400 : 1500, 1);
				assertTrue(c.kind + " " + mode + " draws '" + CasinoDraw.smallestRun + "' at " + CasinoDraw.smallestText, CasinoDraw.smallestText >= CasinoScene.TEXT_MIN - 0.05);
			}
		}
		for (String key : new String[]{"challengeDoneTitle", "challengeDoneSub", "challengeLostLine", "challengeProgress", "friendQuestDoneTitle", "friendQuestDoneSub", "friendQuestRow",
			"friendsManageOther", "friendsHidden", "challengeName"})
		{
			assertFalse(key, CasinoFramesTest.BANNED.matcher(CelebrationText.casino(key)).find());
		}
	}

	@Test
	public void thePanelRendersTheChallengeAndFriendsRowsAt225() throws Exception
	{
		JsonObject[][] cases = {
			{active(7, 3, 1, "pending"), friends(4, 1, quest("active", 3, 2)), board()},
			{active(14, 9, 0, "met"), friends(4, 0, quest("done", 5, 5)), board()},
			{last("completed", 7, 100), friends(0, 0, "null"), null},
			{last("failed", 4, 0), friends(2, 0, quest("invited", 0, 0)), null},
			{available(), friends(4, 0, "null"), board()},
		};
		String[] names = {"active-7", "active-14-done-quest", "completed-no-friends", "failed-invited", "available"};
		for (int i = 0; i < cases.length; i++)
		{
			RewardsState s = state(cases[i][0], cases[i][1], cases[i][2]);
			for (int width : new int[]{205, 225, 252})
			{
				BufferedImage[] image = new BufferedImage[1];
				CasinoDraw.resetSmallestText();
				SwingUtilities.invokeAndWait(() -> image[0] = panel(s, width, 2));
				assertTrue(names[i] + " at " + width + " draws '" + CasinoDraw.smallestRun + "' at " + CasinoDraw.smallestText, CasinoDraw.smallestText >= RewardsPanel.TEXT_MIN - 0.05);
				if (width == 225)
				{
					ImageIO.write(image[0], "png", out().resolve("panel-" + names[i] + "-225@2x.png").toFile());
				}
			}
		}
		BufferedImage[] none = new BufferedImage[2];
		SwingUtilities.invokeAndWait(() ->
		{
			none[0] = panel(state(null, null, null), 225, 1);
			none[1] = panel(RewardsState.parse(CasinoFramesTest.richState(), CasinoFramesTest.board()), 225, 1);
		});
		assertEquals("without the new fields the panel is unchanged", 0, CasinoFramesTest.changedPixels(none[0], none[1]));
	}

	static BufferedImage panel(RewardsState s, int width, int scale)
	{
		RewardsPanelTest.FakeActions actions = new RewardsPanelTest.FakeActions();
		actions.low = true;
		RewardsPanel panel = new RewardsPanel(actions);
		panel.setSize(width, 2000);
		panel.show(s);
		layout(panel);
		layout(panel);
		int height = Math.min(2000, panel.getPreferredSize().height + 20);
		panel.setSize(width, height);
		layout(panel);
		BufferedImage image = new BufferedImage(width * scale, height * scale, BufferedImage.TYPE_INT_ARGB);
		Graphics2D g = image.createGraphics();
		g.scale(scale, scale);
		panel.paint(g);
		g.dispose();
		panel.stop();
		return image;
	}

	private static void layout(Container c)
	{
		c.invalidate();
		c.doLayout();
		for (java.awt.Component child : c.getComponents())
		{
			if (child instanceof Container)
			{
				layout((Container) child);
			}
		}
	}
}
