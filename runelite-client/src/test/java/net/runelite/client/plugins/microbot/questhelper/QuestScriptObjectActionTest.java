package net.runelite.client.plugins.microbot.questhelper;

import org.junit.Test;

import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class QuestScriptObjectActionTest
{
	private static final String[] TRAPDOOR = {"Open", null, null, "Pick-lock", "Examine"};

	@Test
	public void stepTextWithoutHyphenMatchesHyphenatedAction()
	{
		assertEquals("Pick-lock", QuestScript.chooseObjectAction(
			Collections.singletonList("Picklock the trapdoor south of the stage and go down it."), TRAPDOOR, false));
	}

	@Test
	public void stepTextWithSpaceMatchesHyphenatedAction()
	{
		assertEquals("Pick-lock", QuestScript.chooseObjectAction(
			Collections.singletonList("Pick lock the trapdoor."), TRAPDOOR, false));
	}

	@Test
	public void emptyStepTextFallsBackToOpenWithoutLockpickOrLockedMessage()
	{
		assertEquals("Open", QuestScript.chooseObjectAction(Collections.singletonList(""), TRAPDOOR, false));
	}

	@Test
	public void fallbackPrefersPickLockWhenOpenWouldFailOnLockedObject()
	{
		assertEquals("Pick-lock", QuestScript.chooseObjectAction(Collections.singletonList(""), TRAPDOOR, true));
	}

	@Test
	public void explicitOpenInStepTextIsKept()
	{
		assertEquals("Open", QuestScript.chooseObjectAction(
			Collections.singletonList("Open the trapdoor."), TRAPDOOR, true));
	}

	@Test
	public void fallbackWithoutPickLockActionStaysOnFirstAction()
	{
		String[] door = {"Open", null, null, null, "Examine"};
		assertEquals("Open", QuestScript.chooseObjectAction(Collections.singletonList(""), door, true));
	}

	@Test
	public void nonOpenDefaultIsNotReplaced()
	{
		String[] chest = {"Search", null, "Pick-lock", null, "Examine"};
		assertEquals("Search", QuestScript.chooseObjectAction(Collections.singletonList(""), chest, true));
	}

	@Test
	public void nullInputs()
	{
		assertEquals("", QuestScript.chooseObjectAction(Collections.singletonList("Open it."), null, true));
		assertEquals("Open", QuestScript.chooseObjectAction(null, TRAPDOOR, false));
	}

	@Test
	public void detectsLockedGameMessages()
	{
		assertTrue(QuestScript.isLockedMessage("This trapdoor seems totally locked."));
		assertTrue(QuestScript.isLockedMessage("The door is locked."));
		assertFalse(QuestScript.isLockedMessage("You pick the lock on the trapdoor."));
		assertFalse(QuestScript.isLockedMessage("The trapdoor is unlocked."));
		assertFalse(QuestScript.isLockedMessage(null));
	}
}
