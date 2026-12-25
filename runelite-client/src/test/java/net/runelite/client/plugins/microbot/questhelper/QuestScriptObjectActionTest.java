package net.runelite.client.plugins.microbot.questhelper;

import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.questhelper.questhelpers.QuestHelper;
import net.runelite.client.plugins.microbot.questhelper.steps.DetailedQuestStep;
import net.runelite.client.plugins.microbot.questhelper.steps.QuestStep;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mock;

public class QuestScriptObjectActionTest
{
	private static final String[] TRAPDOOR = {"Open", null, null, "Pick-lock", "Examine"};
	private static final int TRAPDOOR_ID = 15766;
	private static final int OTHER_DOOR_ID = 1543;
	private static final String TRYING = "Quest helper: Trapdoor is locked, trying Pick-lock";

	private final QuestStep trapdoorStep = new DetailedQuestStep(mock(QuestHelper.class), "Picklock the trapdoor.");
	private final QuestStep nextStep = new DetailedQuestStep(mock(QuestHelper.class), "Talk to Zanik.");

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
		assertFalse(QuestScript.isLockedMessage("The door is not locked."));
		assertFalse(QuestScript.isLockedMessage("This door isn't locked."));
		assertFalse(QuestScript.isLockedMessage(null));
	}

	@Test
	public void detectsPickLockMessages()
	{
		assertTrue(QuestScript.isPickLockFailedMessage("You fail to pick the lock."));
		assertFalse(QuestScript.isPickLockFailedMessage("You need a Thieving level of 32 to pick this lock."));
		assertFalse(QuestScript.isPickLockFailedMessage(null));
		assertTrue(QuestScript.isThievingLevelMessage("You need a Thieving level of 32 to pick this lock."));
		assertFalse(QuestScript.isThievingLevelMessage("Congratulations, you've just advanced your Thieving level."));
		assertTrue(QuestScript.isPickLockSuccessMessage("You manage to pick the lock."));
		assertTrue(QuestScript.isPickLockSuccessMessage("You pick the lock on the trapdoor."));
		assertFalse(QuestScript.isPickLockSuccessMessage("You attempt to pick the lock."));
		assertFalse(QuestScript.isPickLockSuccessMessage("You fail to pick the lock."));
		assertFalse(QuestScript.isPickLockSuccessMessage(null));
	}

	@Test
	public void withoutLockedMessageObjectKeepsOpen()
	{
		QuestScript script = new QuestScript();
		assertEquals("Open", choose(script, TRAPDOOR_ID));
		assertEquals("Open", choose(script, TRAPDOOR_ID));
		assertNull(script.pickLockStatus());
	}

	@Test
	public void lockedMessageAfterOpenSwitchesThatObjectToPickLock()
	{
		QuestScript script = lockedTrapdoor();

		assertEquals("Pick-lock", choose(script, TRAPDOOR_ID));
		assertEquals(TRYING, script.pickLockStatus());
		assertEquals("Pick-lock", choose(script, TRAPDOOR_ID));
		assertEquals("Open", choose(script, OTHER_DOOR_ID));
		assertNull(script.pickLockStatus());
	}

	@Test
	public void lockedMessageWithoutOurOpenClickIsIgnored()
	{
		QuestScript script = new QuestScript();
		script.onGameMessage("The door is locked.");
		assertEquals("Open", choose(script, TRAPDOOR_ID));
	}

	@Test
	public void randomFailuresSayItIsStillTrying()
	{
		QuestScript script = lockedTrapdoor();
		choose(script, TRAPDOOR_ID);

		script.onGameMessage("You fail to pick the lock.");
		script.onGameMessage("You fail to pick the lock.");
		assertEquals(TRYING, script.pickLockStatus());
		script.onGameMessage("You fail to pick the lock.");

		assertEquals("Pick-lock", choose(script, TRAPDOOR_ID));
		assertEquals("Quest helper: failed to pick the lock on Trapdoor 3 times, still trying", script.pickLockStatus());
		assertFalse(script.stopForPickLockLevel());
	}

	@Test
	public void successfulPickClearsLockStateAndStatus()
	{
		QuestScript script = lockedTrapdoor();
		choose(script, TRAPDOOR_ID);
		script.onGameMessage("You fail to pick the lock.");
		script.onGameMessage("You fail to pick the lock.");
		script.onGameMessage("You fail to pick the lock.");
		Microbot.status = script.pickLockStatus();

		script.onGameMessage("You manage to pick the lock.");

		assertEquals("Quest helper: continuing", Microbot.status);
		assertNull(script.pickLockStatus());
		assertEquals("Open", choose(script, TRAPDOOR_ID));
		script.onGameMessage("This trapdoor seems totally locked.");
		assertEquals("Pick-lock", choose(script, TRAPDOOR_ID));
		assertEquals(TRYING, script.pickLockStatus());
	}

	@Test
	public void stepChangeClearsLockStateAndStatus()
	{
		QuestScript script = lockedTrapdoor();
		choose(script, TRAPDOOR_ID);
		Microbot.status = script.pickLockStatus();

		script.clearLockedObject(trapdoorStep);
		assertEquals(TRYING, Microbot.status);
		assertEquals("Pick-lock", choose(script, TRAPDOOR_ID));

		script.clearLockedObject(nextStep);
		assertEquals("Quest helper: continuing", Microbot.status);
		assertEquals("Open", choose(script, TRAPDOOR_ID));
	}

	@Test
	public void thievingLevelTooLowStopsWithReasonOnFirstMessage()
	{
		QuestScript script = lockedTrapdoor();
		choose(script, TRAPDOOR_ID);

		script.onGameMessage("You need a Thieving level of 32 to pick this lock.");

		assertTrue(script.stopForPickLockLevel());
		assertEquals("Quest helper: you need a higher Thieving level to pick the lock on Trapdoor. Train Thieving or open it manually, then restart.",
			Microbot.status);
		assertFalse(script.stopForPickLockLevel());
	}

	@Test
	public void pickLockMessagesAreIgnoredWhenNotPickingALock()
	{
		QuestScript script = new QuestScript();
		choose(script, TRAPDOOR_ID);
		script.onGameMessage("You need a Thieving level of 32 to pick this lock.");
		script.onGameMessage("You fail to pick the lock.");

		assertFalse(script.stopForPickLockLevel());
		assertNull(script.pickLockStatus());
	}

	@Test
	public void notLockedMessageGoesBackToOpen()
	{
		QuestScript script = lockedTrapdoor();
		assertEquals("Pick-lock", choose(script, TRAPDOOR_ID));

		script.onGameMessage("The trapdoor is not locked.");

		assertNull(script.pickLockStatus());
		assertEquals("Open", choose(script, TRAPDOOR_ID));
	}

	@Test
	public void stoppingTheScriptForgetsTheLock()
	{
		QuestScript script = lockedTrapdoor();
		choose(script, TRAPDOOR_ID);
		script.onGameMessage("You need a Thieving level of 32 to pick this lock.");

		script.stopLoop();

		assertFalse(script.stopForPickLockLevel());
		assertEquals("Open", choose(script, TRAPDOOR_ID));
	}

	@Test
	public void turningTheScriptOffForgetsTheLock()
	{
		QuestScript script = lockedTrapdoor();
		choose(script, TRAPDOOR_ID);
		script.onGameMessage("You need a Thieving level of 32 to pick this lock.");

		script.cancelInFlightIteration();
		script.onGameMessage("This trapdoor seems totally locked.");

		assertFalse(script.stopForPickLockLevel());
		assertEquals("Open", choose(script, TRAPDOOR_ID));
	}

	private QuestScript lockedTrapdoor()
	{
		QuestScript script = new QuestScript();
		assertEquals("Open", choose(script, TRAPDOOR_ID));
		script.onGameMessage("This trapdoor seems totally locked.");
		return script;
	}

	private String choose(QuestScript script, int objectId)
	{
		return script.chooseObjectAction(trapdoorStep, objectId, objectId == TRAPDOOR_ID ? "Trapdoor" : "Door",
			Collections.singletonList(""), TRAPDOOR);
	}
}

