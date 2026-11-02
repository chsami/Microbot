package net.runelite.client.plugins.microbot.accountselector;

import java.util.concurrent.atomic.AtomicInteger;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.client.config.ConfigProfile;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.util.security.LoginLockout;
import net.runelite.client.plugins.microbot.util.security.LoginManager;
import net.runelite.client.plugins.microbot.util.world.RegionPreference;
import net.runelite.client.plugins.microbot.util.world.Rs2WorldUtil;
import net.runelite.client.plugins.microbot.util.world.WorldSelectionMode;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import static org.junit.Assert.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

public class AutoLoginPreferredWorldTest {
    private static final int MEMBERS_WORLD = 360;
    private static final int F2P_WORLD = 301;

    private final AtomicInteger worldLogins = new AtomicInteger();
    private final AtomicInteger lastWorld = new AtomicInteger(-1);
    private final AtomicInteger profileLogins = new AtomicInteger();
    private AutoLoginConfig config;
    private ConfigProfile profile;
    private AutoLoginScript script;
    private MockedStatic<Microbot> microbot;
    private MockedStatic<LoginManager> loginManager;
    private MockedStatic<Rs2WorldUtil> worldUtil;

    @Before public void setUp() {
        LoginLockout.getInstance().recordSuccessfulLogin();
        Client client = mock(Client.class);
        when(client.getGameState()).thenReturn(GameState.LOGIN_SCREEN);
        when(client.getLoginIndex()).thenReturn(2);

        config = mock(AutoLoginConfig.class);
        when(config.usePreferredWorld()).thenReturn(true);
        when(config.world()).thenReturn(MEMBERS_WORLD);
        when(config.worldSelectionMode()).thenReturn(WorldSelectionMode.CURRENT_PREFERRED_WORLD);
        when(config.regionPreference()).thenReturn(RegionPreference.ANY_REGION);
        when(config.loginRetryDelay()).thenReturn(5);
        when(config.maxLoginRetries()).thenReturn(5);
        when(config.enableLoginWatchdog()).thenReturn(false);

        profile = mock(ConfigProfile.class);

        microbot = mockStatic(Microbot.class);
        microbot.when(Microbot::getClient).thenReturn(client);
        microbot.when(Microbot::isLoggedIn).thenReturn(false);

        loginManager = mockStatic(LoginManager.class, CALLS_REAL_METHODS);
        loginManager.when(LoginManager::getActiveProfile).thenReturn(profile);
        loginManager.when(() -> LoginManager.login(anyInt())).thenAnswer(call -> {
            worldLogins.incrementAndGet();
            lastWorld.set(call.getArgument(0));
            return true;
        });
        loginManager.when(LoginManager::login).thenAnswer(call -> {
            profileLogins.incrementAndGet();
            return true;
        });

        worldUtil = mockStatic(Rs2WorldUtil.class);

        script = new AutoLoginScript();
    }

    @After public void tearDown() {
        worldUtil.close();
        loginManager.close();
        microbot.close();
        LoginLockout.getInstance().recordSuccessfulLogin();
    }

    @Test public void memberAccountUsesPreferredWorld() {
        worldUtil.when(() -> Rs2WorldUtil.canAccessWorld(MEMBERS_WORLD)).thenReturn(true);

        script.processAutoLoginStateMachine(config);

        assertEquals(1, worldLogins.get());
        assertEquals(MEMBERS_WORLD, lastWorld.get());
        assertEquals(0, profileLogins.get());
    }

    @Test public void freeAccountWithRandomF2pProfileSkipsMembersPreferredWorld() {
        worldUtil.when(() -> Rs2WorldUtil.canAccessWorld(MEMBERS_WORLD)).thenReturn(false);
        when(profile.getSelectedWorld()).thenReturn(-2);

        script.processAutoLoginStateMachine(config);

        assertEquals(0, worldLogins.get());
        assertEquals(1, profileLogins.get());
    }

    @Test public void freeAccountWithProfileWorldUsesProfileWorld() {
        worldUtil.when(() -> Rs2WorldUtil.canAccessWorld(MEMBERS_WORLD)).thenReturn(false);
        when(profile.getSelectedWorld()).thenReturn(F2P_WORLD);

        script.processAutoLoginStateMachine(config);

        assertEquals(1, worldLogins.get());
        assertEquals(F2P_WORLD, lastWorld.get());
    }

    @Test public void freeAccountInRandomModeSkipsMembersPreferredWorld() {
        worldUtil.when(() -> Rs2WorldUtil.canAccessWorld(MEMBERS_WORLD)).thenReturn(false);
        when(config.worldSelectionMode()).thenReturn(WorldSelectionMode.RANDOM_WORLD);
        worldUtil.when(() -> Rs2WorldUtil.getRandomAccessibleWorldFromRegion(any(), anyBoolean(), anyBoolean(), anyBoolean()))
                .thenReturn(F2P_WORLD);

        script.processAutoLoginStateMachine(config);

        assertEquals(1, worldLogins.get());
        assertEquals(F2P_WORLD, lastWorld.get());
    }

    @Test public void preferredModeWithoutPreferredToggleStillChecksAccess() {
        when(config.usePreferredWorld()).thenReturn(false);
        worldUtil.when(() -> Rs2WorldUtil.canAccessWorld(MEMBERS_WORLD)).thenReturn(false);
        when(profile.getSelectedWorld()).thenReturn(-2);

        script.processAutoLoginStateMachine(config);

        assertEquals(0, worldLogins.get());
        assertEquals(1, profileLogins.get());
    }
}
