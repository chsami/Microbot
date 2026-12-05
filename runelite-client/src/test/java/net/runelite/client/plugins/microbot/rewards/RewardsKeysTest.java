package net.runelite.client.plugins.microbot.rewards;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class RewardsKeysTest
{
	@Test
	public void aManualStartKeyFitsTheContract()
	{
		String runId = RewardsKeys.newRunId();
		assertTrue(runId, runId.matches("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}"));
		assertNotEquals(runId, RewardsKeys.newRunId());
		String key = RewardsKeys.manualStart(runId);
		assertEquals("run:" + runId + ":manual", key);
		assertTrue(RewardsKeys.valid(key));
	}

	@Test
	public void aQuestKeyUsesTheFirstTwelveHexOfTheAccountHash()
	{
		String acct = RewardsKeys.acct12(123456789L);
		assertEquals(RewardsKeys.sha256Hex("123456789").substring(0, 12), acct);
		assertEquals("osrs:quest:" + acct + ":cooks_assistant", RewardsKeys.questComplete(123456789L, "cooks_assistant"));
		assertTrue(RewardsKeys.valid(RewardsKeys.questComplete(-42L, "recipe_for_disaster_another_cooks_quest_and_more")));
		assertTrue(RewardsKeys.questComplete(1L, "x".repeat(80)).length() <= RewardsKeys.MAX_KEY);
	}

	@Test
	public void anOverLongIdIsHashedToTwentyFourHex()
	{
		assertEquals(RewardsKeys.sha256Hex("y".repeat(70)).substring(0, 24), RewardsKeys.fit("y".repeat(70), 40));
		assertEquals("short", RewardsKeys.fit("short", 40));
	}

	@Test
	public void theQuestCompleteGameMessageGivesTheQuestName()
	{
		assertEquals("Cook's Assistant", RewardsKeys.questFromMessage("Congratulations, you've completed a quest: <col=0000ff>Cook's Assistant</col>"));
		assertEquals("Imp Catcher", RewardsKeys.questFromMessage("Congratulations, you've completed a quest: @q_mes@Imp Catcher"));
		assertNull(RewardsKeys.questFromMessage("Congratulations! Quest complete!"));
		assertNull(RewardsKeys.questFromMessage("You have completed 5 tasks"));
		assertEquals("cooks_assistant", RewardsKeys.slug("Cook's Assistant"));
		assertEquals("the_knights_sword", RewardsKeys.slug("The Knight's Sword"));
		assertEquals("rag_and_bone_man_i", RewardsKeys.slug("Rag and Bone Man I"));
	}

	@Test
	public void textFieldsAreCappedAndChestIdsCleanedForThePath()
	{
		assertEquals(64, RewardsKeys.text("z".repeat(100)).length());
		assertEquals("unknown", RewardsKeys.text(""));
		assertEquals("ch_12..x", RewardsKeys.pathSegment("ch_12/../x"));
	}
}
