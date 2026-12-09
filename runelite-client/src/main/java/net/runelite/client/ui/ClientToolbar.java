/*
 * Copyright (c) 2017, Adam <Adam@sigterm.info>
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND
 * ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.runelite.client.ui;

import java.awt.Rectangle;
import javax.inject.Inject;
import javax.inject.Provider;
import javax.inject.Singleton;
import javax.swing.SwingUtilities;

/**
 * Plugin toolbar.
 */
@Singleton
public class ClientToolbar
{
	private final Provider<ClientToolbarPanel> clientToolbar;
	private final Provider<Sidebar> sidebar;

	@Inject
	private ClientToolbar(
		Provider<ClientToolbarPanel> clientToolbar,
		Provider<Sidebar> sidebar
	)
	{
		this.clientToolbar = clientToolbar;
		this.sidebar = sidebar;
	}

	public void addNavigation(NavigationButton button)
	{
		SwingUtilities.invokeLater(() ->
		{
			if (button.getPanel() != null)
			{
				sidebar.get().add(button);
			}
			else
			{
				clientToolbar.get().add(button, true);
			}
		});
	}

	public void removeNavigation(final NavigationButton button)
	{
		SwingUtilities.invokeLater(() ->
		{
			if (button.getPanel() != null)
			{
				sidebar.get().remove(button);
			}
			else
			{
				clientToolbar.get().remove(button);
			}
		});
	}

	public void openPanel(NavigationButton button)
	{
		assert SwingUtilities.isEventDispatchThread() : "must be on EDT";
		sidebar.get().openPanel(button);
	}

	public Rectangle getNavigationBounds(NavigationButton button)
	{
		assert SwingUtilities.isEventDispatchThread() : "must be on EDT";
		if (button == null)
		{
			return null;
		}
		if (button.getPanel() == null)
		{
			return Sidebar.screenBounds(clientToolbar.get().get(button));
		}
		return sidebar.get().getNavigationBounds(button);
	}

	public NavigationButton findSidebarNavigation(String tooltip)
	{
		assert SwingUtilities.isEventDispatchThread() : "must be on EDT";
		return sidebar.get().findSidebarNavigation(tooltip);
	}

	public Rectangle getSidebarBounds()
	{
		assert SwingUtilities.isEventDispatchThread() : "must be on EDT";
		return sidebar.get().getSidebarBounds();
	}

	public Rectangle getSidebarTabsBounds()
	{
		assert SwingUtilities.isEventDispatchThread() : "must be on EDT";
		return sidebar.get().getSidebarTabsBounds();
	}

	public boolean isSidebarOpen()
	{
		assert SwingUtilities.isEventDispatchThread() : "must be on EDT";
		return sidebar.get().isSidebarOpen();
	}

	public boolean isPanelOpen(NavigationButton button)
	{
		assert SwingUtilities.isEventDispatchThread() : "must be on EDT";
		return sidebar.get().isPanelOpen(button);
	}
}
