package net.runelite.client.plugins.microbot.util.events;

import lombok.extern.slf4j.Slf4j;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.client.plugins.microbot.BlockingEvent;
import net.runelite.client.plugins.microbot.BlockingEventPriority;
import net.runelite.client.plugins.microbot.Microbot;
import net.runelite.client.plugins.microbot.util.widget.Rs2Widget;

import java.util.function.Supplier;

import static net.runelite.client.plugins.microbot.util.Global.sleepUntil;

@Slf4j
public class WelcomeScreenEvent implements BlockingEvent {
    
    @Override
    public boolean validate() {
        return Microbot.isLoggedIn() && Rs2Widget.isWidgetVisible(InterfaceID.WelcomeScreen.PLAY);
    }

    @Override
    public boolean execute() {
        // Widget mutations must run on the client thread; this event executes on Microbot-BlockingEvent.
        Boolean clickedPlay = Microbot.getClientThread().invoke((Supplier<Boolean>) () -> WelcomeScreenDismiss.dismiss(Microbot.getClient()));

        if (Boolean.TRUE.equals(clickedPlay)) {
            sleepUntil(() -> !validate());
        }

        return !validate();
    }

    @Override
    public BlockingEventPriority priority() {
        return BlockingEventPriority.HIGHEST;
    }
}
