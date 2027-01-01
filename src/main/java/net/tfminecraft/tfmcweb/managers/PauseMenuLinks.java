package net.tfminecraft.tfmcweb.managers;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.bukkit.ServerLinks;
import org.bukkit.ServerLinks.ServerLink;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import net.kyori.adventure.text.Component;
import net.tfminecraft.tfmcweb.Cache;

/** The buttons under Esc > Server Links, from pause-menu-links in config.yml. */
public final class PauseMenuLinks {

	private final JavaPlugin plugin;
	private final List<ServerLink> added = new ArrayList<>();

	public PauseMenuLinks(JavaPlugin plugin) {
		this.plugin = plugin;
	}

	/** Replace this plugin's links with the configured ones. Joining players get them from the server. */
	public void refresh() {
		ServerLinks links = plugin.getServer().getServerLinks();
		boolean had = !added.isEmpty();
		stop();
		for (Map<?, ?> row : Cache.pauseMenuLinks) {
			String label = text(row.get("label"));
			URI url = webAddress(text(row.get("url")));
			if (label.isEmpty() || url == null) {
				plugin.getLogger().warning(
					"Skipped a pause-menu-links entry: it needs a label and an http(s) url: " + row
				);
				continue;
			}
			added.add(links.addLink(Component.text(label), url));
		}
		if (had || !added.isEmpty()) {
			for (Player player : plugin.getServer().getOnlinePlayers()) {
				player.sendLinks(links);
			}
		}
	}

	/** Take our links off the server, which keeps them when the plugin is disabled. */
	public void stop() {
		ServerLinks links = plugin.getServer().getServerLinks();
		added.forEach(links::removeLink);
		added.clear();
	}

	private static String text(Object value) {
		return value == null ? "" : String.valueOf(value).trim();
	}

	/** Null for anything the game client would refuse to open. */
	private static URI webAddress(String value) {
		try {
			URI url = URI.create(value);
			boolean web = "https".equalsIgnoreCase(url.getScheme()) || "http".equalsIgnoreCase(url.getScheme());
			return web && url.getHost() != null ? url : null;
		} catch (IllegalArgumentException e) {
			return null;
		}
	}
}
