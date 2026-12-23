package net.runelite.client.plugins.microbot.util.antiban;

import net.runelite.api.gameval.AnimationID;
import net.runelite.client.plugins.microbot.util.player.Rs2Player;
import org.junit.Test;
import org.mockito.MockedStatic;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.mockStatic;

public class Rs2AntibanMiningAnimationTest {

	private static final int[] TRAILBLAZER_RELOADED_PICKAXE_ANIMATIONS = {
		AnimationID.HUMAN_MINING_TRAILBLAZER_RELOADED_PICKAXE_WALL,
		AnimationID.HUMAN_MINING_TRAILBLAZER_RELOADED_PICKAXE_NO_INFERNAL_WALL,
		AnimationID.SANG_MINING_WALL_TRAILBLAZER_RELOADED_PICKAXE,
		AnimationID.SANG_MINING_WALL_TRAILBLAZER_RELOADED_PICKAXE_NO_INFERNAL,
		AnimationID.HUMAN_MINING_TRAILBLAZER_RELOADED_PICKAXE,
		AnimationID.HUMAN_MINING_TRAILBLAZER_RELOADED_PICKAXE_NO_INFERNAL,
		AnimationID.HUMAN_MINING_HET_TRAILBLAZER_RELOADED_PICKAXE,
		AnimationID.HUMAN_MINING_HET_TRAILBLAZER_RELOADED_PICKAXE_NO_INFERNAL,
		AnimationID.HUMAN_MINING_TRAILBLAZER_RELOADED_PICKAXE_NOREACHFORWARD,
		AnimationID.HUMAN_MINING_TRAILBLAZER_RELOADED_PICKAXE_NO_INFERNAL_NOREACHFORWARD,
		AnimationID.HUMAN_MINING_ZALCANO_TRAILBLAZER_RELOADED_PICKAXE,
		AnimationID.HUMAN_MINING_ZALCANO_TRAILBLAZER_RELOADED_PICKAXE_NO_INFERNAL
	};

	@Test
	public void trailblazerReloadedPickaxeAnimationsCountAsMining() {
		try (MockedStatic<Rs2Player> player = mockStatic(Rs2Player.class)) {
			for (int animation : TRAILBLAZER_RELOADED_PICKAXE_ANIMATIONS) {
				player.when(Rs2Player::getAnimation).thenReturn(animation);
				assertTrue("animation " + animation, Rs2Antiban.isMining());
			}
		}
	}

	@Test
	public void idleAndNonMiningAnimationsDoNotCountAsMining() {
		try (MockedStatic<Rs2Player> player = mockStatic(Rs2Player.class)) {
			player.when(Rs2Player::getAnimation).thenReturn(-1);
			assertFalse(Rs2Antiban.isMining());

			player.when(Rs2Player::getAnimation).thenReturn(AnimationID.HUMAN_WOODCUTTING_TRAILBLAZER_RELOADED_AXE);
			assertFalse(Rs2Antiban.isMining());
		}
	}
}
