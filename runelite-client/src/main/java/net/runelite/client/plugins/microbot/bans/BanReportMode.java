package net.runelite.client.plugins.microbot.bans;

import lombok.AllArgsConstructor;

@AllArgsConstructor
public enum BanReportMode
{
	WHEN_LINKED("Always send when linked, else ask"),
	ASK("Ask me"),
	ALWAYS("Always send"),
	NEVER("Never send");

	private final String displayName;

	public BanReportMode resolve(boolean linked)
	{
		if (this != WHEN_LINKED)
		{
			return this;
		}
		return linked ? ALWAYS : ASK;
	}

	@Override
	public String toString()
	{
		return displayName;
	}
}
