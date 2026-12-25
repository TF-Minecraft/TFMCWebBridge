package net.tfminecraft.tfmcweb.managers;

import java.util.List;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import net.tfminecraft.tfmcweb.Texts;
import net.tfminecraft.tfmcweb.api.ProvinceSystemClient;
import net.tfminecraft.tfmcweb.cache.LinkCache;
import net.tfminecraft.tfmcweb.gate.DiscordGateService;
import net.tfminecraft.tfmcweb.utils.ChatMessages;
import net.tfminecraft.tfmcweb.utils.ExpiryFormat;
import net.tfminecraft.tfmcweb.utils.SiteErrors;
import net.tfminecraft.tlibs.feedback.Arg;
import net.tfminecraft.tlibs.feedback.SharedText;

/**
 * /linkdiscord — start Discord account link (async HTTP).
 */
public final class LinkDiscordCommand implements CommandExecutor, TabCompleter {

	private final JavaPlugin plugin;
	private final LinkCache linkCache;
	private final DiscordGateService gateService;

	public LinkDiscordCommand(
		JavaPlugin plugin,
		LinkCache linkCache,
		DiscordGateService gateService
	) {
		this.plugin = plugin;
		this.linkCache = linkCache;
		this.gateService = gateService;
	}

	@Override
	public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
		return List.of();
	}

	@Override
	public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
		if (!(sender instanceof Player)) {
			Texts.send(sender, SharedText.PLAYERS_ONLY);
			return true;
		}

		Player player = (Player) sender;
		String uuid = player.getUniqueId().toString();
		String name = player.getName();

		Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
			ProvinceSystemClient.CodeResult result = ProvinceSystemClient.startDiscordLink(uuid, name);
			Bukkit.getScheduler().runTask(plugin, () -> {
				if (!player.isOnline()) {
					return;
				}
				if (!result.ok) {
					Texts.send(player, SiteErrors.reply(result.error, "discord.link-failed"));
					return;
				}
				if (result.alreadyLinked) {
					String dname = result.discordUsername;
					linkCache.putLinked(player.getUniqueId(), null, dname);
					gateService.applyGate(player, true);
					if (dname != null && !dname.isBlank()) {
						Texts.send(player, "discord.already-linked", Arg.text("name", dname.trim()));
					} else {
						Texts.send(player, "discord.already-linked-unnamed");
					}
					return;
				}
				ChatMessages.sendCopyableCode(player, "discord.code", result.code);
				Texts.send(player, "discord.how-to");
				ExpiryFormat.send(player, result.expiresAt);
			});
		});
		return true;
	}
}
