package net.runelite.client.plugins.microbot.agentserver.handler;

import com.google.gson.Gson;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.ConfigProfile;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.util.security.LoginManager;
import org.junit.Test;
import org.mockito.MockedStatic;

import static org.junit.Assert.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

public class LoginHandlerProfileWaitTest {

	@Test(timeout = 10_000)
	public void anotherProfileLoggingInAfterADropIsNotReportedAsThisLogin() {
		Client client = mock(Client.class);
		when(client.getGameState()).thenReturn(GameState.LOGIN_SCREEN);
		ConfigProfile requested = profile(1);
		ConfigProfile other = profile(2);
		try (MockedStatic<Microbot> microbot = mockStatic(Microbot.class);
			 MockedStatic<LoginManager> loginManager = mockStatic(LoginManager.class))
		{
			microbot.when(Microbot::getConfigManager).thenReturn(mock(ConfigManager.class));
			// logged in, dropped during the stability wait, then another profile logs in
			microbot.when(Microbot::isLoggedIn).thenReturn(true, false, false, true);
			loginManager.when(LoginManager::getActiveProfile).thenReturn(requested, other);

			LoginHandler.LoginResult result = new LoginHandler(new Gson(), client).waitForLoginResult(8, "player", 1);

			assertSame(LoginHandler.PROFILE_CHANGED, result);
		}
	}

	@Test(timeout = 10_000)
	public void aProfileSwitchMadeWhileStayingLoggedInIsReported() {
		Client client = mock(Client.class);
		ConfigProfile requested = profile(1);
		ConfigProfile other = profile(2);
		try (MockedStatic<Microbot> microbot = mockStatic(Microbot.class);
			 MockedStatic<LoginManager> loginManager = mockStatic(LoginManager.class))
		{
			microbot.when(Microbot::getConfigManager).thenReturn(mock(ConfigManager.class));
			// logs in on the requested profile and stays logged in; then the user switches profile by hand
			microbot.when(Microbot::isLoggedIn).thenReturn(true);
			loginManager.when(LoginManager::getActiveProfile).thenReturn(requested, requested, other);

			LoginHandler.LoginResult result = new LoginHandler(new Gson(), client).waitForLoginResult(8, "player", 1);

			assertSame(LoginHandler.PROFILE_CHANGED, result);
		}
	}

	private static ConfigProfile profile(long id) {
		ConfigProfile profile = mock(ConfigProfile.class);
		when(profile.getId()).thenReturn(id);
		return profile;
	}
}
