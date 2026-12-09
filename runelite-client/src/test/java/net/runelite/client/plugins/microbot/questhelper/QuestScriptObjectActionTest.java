package net.runelite.client.plugins.microbot.questhelper;

import net.runelite.client.plugins.microbot.Microbot;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class QuestScriptObjectActionTest
{
	private static final String[] TRAPDOOR = {"Open", null, null, "Pick-lock", "Examine"};
	private static final int TRAPDOOR_ID = 15766;
	private static final int OTHER_DOOR_ID = 1543;

	private String previousStatus;

	@Before
	public void setUp()
	{
		previousStatus = Microbot.status;
		Microbot.status = "";
	}

	@After
	public void tearDown()
	{
		Microbot.status = previousStatus;
	}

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

	@Test
	public void detectsPickLockFailureMessages()
	{
		assertTrue(QuestScript.isPickLockFailedMessage("You fail to pick the lock."));
		assertTrue(QuestScript.isPickLockFailedMessage("You need a Thieving level of 32 to pick this lock."));
		assertFalse(QuestScript.isPickLockFailedMessage("Congratulations, you've just advanced your Thieving level."));
		assertFalse(QuestScript.isPickLockFailedMessage(null));
	}

	@Test
	public void withoutLockedMessageObjectKeepsOpen()
	{
		QuestScript script = new QuestScript();
		assertEquals("Open", script.chooseObjectAction(TRAPDOOR_ID, "Trapdoor", Collections.singletonList(""), TRAPDOOR));
		assertEquals("Open", script.chooseObjectAction(TRAPDOOR_ID, "Trapdoor", Collections.singletonList(""), TRAPDOOR));
	}

	@Test
	public void lockedMessageAfterOpenSwitchesThatObjectToPickLockWithStatus()
	{
		QuestScript script = new QuestScript();
		assertEquals("Open", script.chooseObjectAction(TRAPDOOR_ID, "Trapdoor", Collections.singletonList(""), TRAPDOOR));
		script.onGameMessage("This trapdoor seems totally locked.");

		assertEquals("Pick-lock", script.chooseObjectAction(TRAPDOOR_ID, "Trapdoor", Collections.singletonList(""), TRAPDOOR));
		assertEquals("Quest helper: Trapdoor is locked, trying Pick-lock", Microbot.status);
		assertEquals("Pick-lock", script.chooseObjectAction(TRAPDOOR_ID, "Trapdoor", Collections.singletonList(""), TRAPDOOR));
		assertEquals("Open", script.chooseObjectAction(OTHER_DOOR_ID, "Door", Collections.singletonList(""), TRAPDOOR));
	}

	@Test
	public void lockedMessageWithoutOurOpenClickIsIgnored()
	{
		QuestScript script = new QuestScript();
		script.onGameMessage("The door is locked.");
		assertEquals("Open", script.chooseObjectAction(TRAPDOOR_ID, "Trapdoor", Collections.singletonList(""), TRAPDOOR));
	}

	@Test
	public void repeatedPickLockFailuresTellThePlayerWhy()
	{
		QuestScript script = new QuestScript();
		script.chooseObjectAction(TRAPDOOR_ID, "Trapdoor", Collections.singletonList(""), TRAPDOOR);
		script.onGameMessage("This trapdoor seems totally locked.");
		script.chooseObjectAction(TRAPDOOR_ID, "Trapdoor", Collections.singletonList(""), TRAPDOOR);

		script.onGameMessage("You fail to pick the lock.");
		script.onGameMessage("You fail to pick the lock.");
		assertEquals("Quest helper: Trapdoor is locked, trying Pick-lock", Microbot.status);
		script.onGameMessage("You fail to pick the lock.");

		String cantPick = "Quest helper: can't pick the lock on Trapdoor. Check your Thieving level or open it manually.";
		assertEquals(cantPick, Microbot.status);
		assertEquals("Pick-lock", script.chooseObjectAction(TRAPDOOR_ID, "Trapdoor", Collections.singletonList(""), TRAPDOOR));
		assertEquals(cantPick, Microbot.status);
	}
}
