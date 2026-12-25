package net.tfminecraft.tfmcweb.managers;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import net.tfminecraft.tfmcweb.Texts;
import net.tfminecraft.tfmcweb.api.PatreonClient;
import net.tfminecraft.tfmcweb.api.PatreonClient.LinkStartResult;
import net.tfminecraft.tfmcweb.api.PatreonClient.StatusResult;
import net.tfminecraft.tfmcweb.api.PatreonClient.UnlinkResult;
import net.tfminecraft.tfmcweb.utils.ChatMessages;
import net.tfminecraft.tfmcweb.utils.ExpiryFormat;
import net.tfminecraft.tfmcweb.utils.SiteErrors;
import net.tfminecraft.tlibs.feedback.Arg;
import net.tfminecraft.tlibs.feedback.SharedText;

/**
 * /patreon — supporter status and unlink. HTTP stays off the main thread.
 */
public final class PatreonCommand implements CommandExecutor, TabCompleter {

	private final JavaPlugin plugin;

	public PatreonCommand(JavaPlugin plugin) {
		this.plugin = plugin;
	}

	@Override
	public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
		if (!(sender instanceof Player player)) {
			Texts.send(sender, SharedText.PLAYERS_ONLY);
			return true;
		}
		if (args.length == 1 && "unlink".equals(args[0].toLowerCase(Locale.ROOT))) {
			unlink(player);
			return true;
		}
		if (args.length != 0) {
			Texts.send(player, "patreon.usage");
			return true;
		}
		status(player);
		return true;
	}

	private void status(Player player) {
		String uuid = player.getUniqueId().toString();
		String name = player.getName();
		Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
			StatusResult result = PatreonClient.status(uuid);
			LinkStartResult link = null;
			if (result.ok && !result.linked) {
				link = PatreonClient.startLink(uuid, name);
			}
			LinkStartResult started = link;
			Bukkit.getScheduler().runTask(plugin, () -> deliverStatus(player, result, started));
		});
	}

	private void deliverStatus(Player player, StatusResult result, LinkStartResult link) {
		if (!player.isOnline()) {
			return;
		}
		if (!result.ok) {
			Texts.send(player, SiteErrors.reply(result.error, "patreon.status-failed"));
			return;
		}
		if (!result.linked) {
			Texts.send(player, "patreon.not-linked");
			if (link == null || !link.ok) {
				Texts.send(player, SiteErrors.reply(link == null ? null : link.error, "patreon.link-failed"));
				return;
			}
			ChatMessages.sendOpenUrl(player, "patreon.link", link.authorizeUrl);
			ExpiryFormat.send(player, link.expiresAt);
			return;
		}
		Texts.send(player, "patreon.linked");
		if (result.patreonName != null) {
			Texts.send(player, "patreon.name", Arg.text("name", result.patreonName));
		}
		String tier = result.tierName != null ? result.tierName : result.tierKey;
		if (tier != null) {
			Texts.send(player, "patreon.tier", Arg.text("tier", tier));
		} else {
			Texts.send(player, "patreon.no-tier");
		}
		if (result.graceUntil != null) {
			Texts.send(player, "patreon.grace", Arg.text("date", ExpiryFormat.moment(result.graceUntil)));
		}
	}

	private void unlink(Player player) {
		String uuid = player.getUniqueId().toString();
		Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
			UnlinkResult result = PatreonClient.unlink(uuid);
			Bukkit.getScheduler().runTask(plugin, () -> deliverUnlink(player, result));
		});
	}

	private void deliverUnlink(Player player, UnlinkResult result) {
		if (!player.isOnline()) {
			return;
		}
		if (!result.ok) {
			Texts.send(player, SiteErrors.reply(result.error, "patreon.unlink-failed"));
			return;
		}
		if (!result.unlinked) {
			Texts.send(player, "patreon.nothing-linked");
			return;
		}
		Texts.send(player, "patreon.unlinked");
	}

	@Override
	public List<String> onTabComplete(
		CommandSender sender,
		Command command,
		String alias,
		String[] args
	) {
		if (args.length == 1 && "unlink".startsWith(args[0].toLowerCase(Locale.ROOT))) {
			return List.of("unlink");
		}
		return Collections.emptyList();
	}
}
