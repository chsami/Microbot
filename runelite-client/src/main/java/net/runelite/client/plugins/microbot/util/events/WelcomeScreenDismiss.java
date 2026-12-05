package net.runelite.client.plugins.microbot.util.events;

import com.google.common.annotations.VisibleForTesting;
import lombok.extern.slf4j.Slf4j;
import net.runelite.api.Client;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.widgets.Widget;
import net.runelite.client.plugins.microbot.util.security.LoginManager;
import net.runelite.client.plugins.microbot.util.widget.Rs2Widget;

import java.util.function.LongSupplier;

/**
 * The one "Click here to play" click. WelcomeScreenEvent and the login finisher both go through here,
 * so the button is never clicked twice within {@link #COOLDOWN_MS}.
 */
@Slf4j
public final class WelcomeScreenDismiss
{
	public static final long COOLDOWN_MS = 2_000;

	@VisibleForTesting
	static LongSupplier nowMillis = System::currentTimeMillis;
	// No click yet; half of MIN_VALUE keeps now - lastClickAt from overflowing.
	private static long lastClickAt = Long.MIN_VALUE / 2;

	private WelcomeScreenDismiss()
	{
	}

	public static boolean isVisible(Client client)
	{
		Widget play = client.getWidget(InterfaceID.WelcomeScreen.PLAY);
		return play != null && !play.isHidden();
	}

	/** Client thread only. Returns true when it clicked. */
	public static boolean dismiss(Client client)
	{
		if (LoginManager.inputHeld() || nowMillis.getAsLong() - lastClickAt < COOLDOWN_MS || !isVisible(client))
		{
			return false;
		}

		Widget updateBottomRibbon = client.getWidget(InterfaceID.WelcomeScreen.URL);
		if (updateBottomRibbon != null)
		{
			updateBottomRibbon.setOnClickListener((Object[]) null);
			updateBottomRibbon.setOnOpListener((Object[]) null);
			log.info("Welcome screen: Cleared update ribbon listener to avoid accidental page opening.");
		}
		else
		{
			log.info("Welcome screen: Update ribbon widget is null");
		}

		Widget newsBanner = client.getWidget(InterfaceID.WelcomeScreen.BANNER);
		if (newsBanner != null)
		{
			newsBanner.setHidden(true);
			log.info("Welcome screen: Cleared banner to avoid accidental page openings.");
		}
		else
		{
			log.info("Welcome screen: Banner widget is null");
		}

		boolean wasNewsBannerHandled = newsBanner == null || newsBanner.isHidden();
		boolean wasUpdateRibbonHandled = updateBottomRibbon == null || updateBottomRibbon.getOnOpListener() == null;
		if (!wasUpdateRibbonHandled || !wasNewsBannerHandled)
		{
			log.info("Welcome screen: required UI not ready (bannerHandled={} ribbonHandled={})",
				wasNewsBannerHandled, wasUpdateRibbonHandled);
			return false;
		}

		log.info("Welcome screen: Clicking play button.");
		Rs2Widget.clickWidget(client.getWidget(InterfaceID.WelcomeScreen.PLAY));
		lastClickAt = nowMillis.getAsLong();
		return true;
	}

	@VisibleForTesting
	public static void resetForTest()
	{
		nowMillis = System::currentTimeMillis;
		lastClickAt = Long.MIN_VALUE / 2;
	}
}
