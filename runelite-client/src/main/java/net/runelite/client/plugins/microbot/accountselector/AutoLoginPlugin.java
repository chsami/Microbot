package net.runelite.client.plugins.microbot.accountselector;

import com.google.inject.Provides;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.events.GameStateChanged;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.Notifier;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.config.ProfileManager;
import net.runelite.client.game.WorldService;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.ScriptStarted;
import net.runelite.client.plugins.microbot.breakhandler.BreakHandlerScript;
import net.runelite.client.plugins.microbot.breakhandler.breakhandlerv2.BreakHandlerV2Script;
import net.runelite.client.plugins.microbot.util.mouse.VirtualMouse;

import javax.inject.Inject;
import java.awt.*;

@PluginDescriptor(
        name = PluginDescriptor.Mocrosoft + "AutoLogin",
        description = "Microbot autologin plugin",
        version = "1.0.9",
        tags = {"account", "microbot", "login"},
        enabledByDefault = false
)
@Slf4j
public class AutoLoginPlugin extends Plugin {
    @Inject
    AutoLoginScript accountSelectorScript;

    @Inject
    AutoLoginConfig autoLoginConfig;

    @Inject
    TerminalLogoutHold terminalLogoutHold;
    @Provides
    AutoLoginConfig provideConfig(ConfigManager configManager) {
        return configManager.getConfig(AutoLoginConfig.class);
    }

    @Override
    protected void startUp() throws AWTException {
		Microbot.pauseAllScripts.compareAndSet(true, false);
        terminalLogoutHold.release();
        accountSelectorScript.run(autoLoginConfig);
    }

    protected void shutDown() {
        accountSelectorScript.shutdown();
    }

    @Subscribe
    public void onAutoLoginSuppressionRequest(AutoLoginSuppressionRequest event) {
        if (event.isRelease()) {
            accountSelectorScript.resumeAutoLogin();
        } else if (event.isRenewal()) {
            accountSelectorScript.renewAutoLoginSuppression();
        } else if (event.isLoggedOut()) {
            accountSelectorScript.holdAutoLoginLoggedOut();
        } else {
            accountSelectorScript.suppressAutoLogin();
        }
    }

    @Subscribe
    public void onGameStateChanged(GameStateChanged event) {
        accountSelectorScript.observeSuppressionGameState(event.getGameState());
    }

    @Subscribe
    public void onScriptStarted(ScriptStarted event) {
        // Existing loops do not emit this event each tick. A new gameplay run opts back in.
        if (event.getScript() instanceof AutoLoginScript
                || event.getScript() instanceof BreakHandlerScript
                || event.getScript() instanceof BreakHandlerV2Script) return;
        accountSelectorScript.resumeAutoLogin();
    }

}
