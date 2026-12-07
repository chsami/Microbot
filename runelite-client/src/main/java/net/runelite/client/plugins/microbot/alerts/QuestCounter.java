package net.runelite.client.plugins.microbot.alerts;

import net.runelite.api.Client;
import net.runelite.api.Quest;
import net.runelite.api.QuestState;
import net.runelite.api.Skill;
import net.runelite.api.gameval.VarPlayerID;

final class QuestCounter
{
	static final long RECOUNT_MS = 10 * 60 * 1000L;

	private long accountHash = -1;
	private int questPoints = -1;
	private long countedAt;
	private Integer completed;

	Integer completed(Client client, long nowMs)
	{
		if (client.getSkillExperience(Skill.HITPOINTS) <= 0)
		{
			return null;
		}
		long hash = client.getAccountHash();
		int points = client.getVarpValue(VarPlayerID.QP);
		if (completed == null || hash != accountHash || points != questPoints || nowMs - countedAt >= RECOUNT_MS)
		{
			int count = 0;
			for (Quest quest : Quest.values())
			{
				if (quest.getState(client) == QuestState.FINISHED)
				{
					count++;
				}
			}
			accountHash = hash;
			questPoints = points;
			countedAt = nowMs;
			completed = count;
		}
		return completed > 0 ? completed : null;
	}
}
