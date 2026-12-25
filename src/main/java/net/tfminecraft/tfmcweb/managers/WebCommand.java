package net.tfminecraft.tfmcweb.managers;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import net.tfminecraft.tfmcweb.Cache;
import net.tfminecraft.tfmcweb.TFMCWeb;
import net.tfminecraft.tfmcweb.Texts;
import net.tfminecraft.tfmcweb.api.ProvinceSystemClient;
import net.tfminecraft.tfmcweb.api.ProvinceSystemClient.IdentityStatus;
import net.tfminecraft.tfmcweb.api.ProvinceSystemClient.SimpleResult;
import net.tfminecraft.tfmcweb.cache.LinkCache;
import net.tfminecraft.tfmcweb.entitlements.PlayerMetaSyncService;
import net.tfminecraft.tfmcweb.gate.DiscordGateService;
import net.tfminecraft.tfmcweb.luckperms.LuckPermsBridge;
import net.tfminecraft.tfmcweb.patreon.PatreonRankWriter;
import net.tfminecraft.tlibs.feedback.Arg;
import net.tfminecraft.tlibs.feedback.SharedText;

/**
 * Admin /web status|reload|lookup|unlink|reconcile|syncmeta.
 */
public final class WebCommand implements CommandExecutor, TabCompleter {

	private static final List<String> SUBS = Arrays.asList(
		"status", "reload", "lookup", "unlink", "reconcile", "syncmeta"
	);

	private final JavaPlugin plugin;
	private final LinkCache linkCache;
	private final DiscordGateService gateService;
	private final PatreonRankWriter rankWriter;
	private final LuckPermsBridge luckPermsBridge;

	public WebCommand(JavaPlugin plugin, LinkCache linkCache, DiscordGateService gateService) {
		this(plugin, linkCache, gateService, null);
	}

	public WebCommand(
		JavaPlugin plugin,
		LinkCache linkCache,
		DiscordGateService gateService,
		PatreonRankWriter rankWriter
	) {
		this(plugin, linkCache, gateService, rankWriter, null);
	}

	public WebCommand(
		JavaPlugin plugin,
		LinkCache linkCache,
		DiscordGateService gateService,
		PatreonRankWriter rankWriter,
		LuckPermsBridge luckPermsBridge
	) {
		this.plugin = plugin;
		this.linkCache = linkCache;
		this.gateService = gateService;
		this.rankWriter = rankWriter;
		this.luckPermsBridge = luckPermsBridge;
	}

	@Override
	public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
		if (!sender.hasPermission("tfmcweb.admin")) {
			Texts.send(sender, SharedText.NO_PERMISSION);
			return true;
		}
		if (args.length == 0) {
			Texts.send(sender, "web.usage");
			return true;
		}
		String sub = args[0].toLowerCase(Locale.ROOT);
		switch (sub) {
			case "status":
				return cmdStatus(sender);
			case "reload":
				return cmdReload(sender);
			case "lookup":
				return cmdLookup(sender, args);
			case "unlink":
				return cmdUnlink(sender, args);
			case "reconcile":
				return cmdReconcile(sender);
			case "syncmeta":
				return cmdSyncMeta(sender, args);
			default:
				Texts.send(sender, "web.unknown");
				return true;
		}
	}

	private boolean cmdStatus(CommandSender sender) {
		Texts.send(sender, "web.checking");
		Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
			SimpleResult ping = ProvinceSystemClient.ping();
			Bukkit.getScheduler().runTask(plugin, () -> {
				detail(sender, "api.base-url", Cache.apiBaseUrl.isEmpty() ? "(unset)" : Cache.apiBaseUrl);
				detail(sender, "plugin-key", Cache.pluginKey.isEmpty() ? "(unset)" : "(set)");
				detail(sender, "link cache entries", linkCache.size());
				detail(sender, "RPCharacters gate", gateService.isRpcAvailable() ? "yes" : "no");
				detail(sender, "patreon", patreonStatus());
				detail(sender, "luckperms-bridge", luckPermsBridgeStatus());
				if (ping.ok) {
					Texts.send(sender, "web.reachable");
				} else {
					Texts.send(sender, "web.unreachable",
						Arg.text("reason", ping.error != null ? ping.error : "unreachable"));
				}
			});
		});
		return true;
	}

	private boolean cmdReload(CommandSender sender) {
		if (plugin instanceof TFMCWeb) {
			((TFMCWeb) plugin).reloadLocalConfig();
		} else {
			plugin.reloadConfig();
		}
		Texts.reload(plugin);
		Texts.send(sender, "web.reloaded");
		detail(sender, "api.base-url", Cache.apiBaseUrl.isEmpty() ? "(unset)" : Cache.apiBaseUrl);
		detail(sender, "patreon", patreonStatus());
		detail(sender, "luckperms-bridge", luckPermsBridgeStatus());
		return true;
	}

	/** One line of a status list. */
	private static void detail(CommandSender sender, String name, Object value) {
		Texts.send(sender, "web.detail", Arg.text("name", name), Arg.text("value", value));
	}

	private String patreonStatus() {
		boolean running = rankWriter != null && rankWriter.isRunning();
		return PatreonRankWriter.statusText(running);
	}

	private String luckPermsBridgeStatus() {
		if (luckPermsBridge == null) {
			return LuckPermsBridge.statusText(false);
		}
		return luckPermsBridge.statusDetail();
	}

	private boolean cmdSyncMeta(CommandSender sender, String[] args) {
		if (args.length >= 2) {
			OfflinePlayer target = resolvePlayer(args[1]);
			if (target == null || target.getUniqueId() == null) {
				Texts.send(sender, SharedText.UNKNOWN_PLAYER, Arg.text("name", args[1]));
				return true;
			}
			Player online = Bukkit.getPlayer(target.getUniqueId());
			if (online == null || !online.isOnline()) {
				Texts.send(sender, "web.sync-offline");
				return true;
			}
			PlayerMetaSyncService.pushForPlayer(online);
			Texts.send(sender, "web.sync-one", Arg.text("player", online.getName()));
			return true;
		}
		PlayerMetaSyncService.pushAllOnlineAsync();
		Texts.send(sender, "web.sync-all");
		return true;
	}

	private boolean cmdLookup(CommandSender sender, String[] args) {
		if (args.length < 2) {
			Texts.send(sender, "web.lookup-usage");
			return true;
		}
		OfflinePlayer target = resolvePlayer(args[1]);
		if (target == null || target.getUniqueId() == null) {
			Texts.send(sender, SharedText.UNKNOWN_PLAYER, Arg.text("name", args[1]));
			return true;
		}
		UUID uuid = target.getUniqueId();
		LinkCache.Entry cached = linkCache.get(uuid);
		Texts.send(sender, "web.lookup", Arg.text("player", args[1]), Arg.text("uuid", uuid));
		if (cached != null) {
			lookupState(sender, "cache", cached.linked, cached.eligible, cached.inGrace,
				cached.graceUntil, cached.discordUsername);
		} else {
			Texts.send(sender, "web.lookup-uncached");
		}

		Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
			IdentityStatus status = ProvinceSystemClient.getIdentityStatus(uuid.toString());
			Bukkit.getScheduler().runTask(plugin, () -> {
				if (!status.ok) {
					Texts.send(sender, "web.lookup-failed", Arg.text("reason", String.valueOf(status.error)));
					return;
				}
				linkCache.putFromStatus(uuid, status);
				lookupState(sender, "live", status.linked, status.eligible, status.inGrace,
					status.graceUntil, status.discordUsername);
				Player online = Bukkit.getPlayer(uuid);
				if (online != null && online.isOnline()) {
					gateService.applyGate(online, status.eligible);
				}
			});
		});
		return true;
	}

	private boolean cmdUnlink(CommandSender sender, String[] args) {
		if (args.length < 2) {
			Texts.send(sender, "web.unlink-usage");
			return true;
		}
		OfflinePlayer target = resolvePlayer(args[1]);
		if (target == null || target.getUniqueId() == null) {
			Texts.send(sender, SharedText.UNKNOWN_PLAYER, Arg.text("name", args[1]));
			return true;
		}
		UUID uuid = target.getUniqueId();
		Texts.send(sender, "web.unlinking", Arg.text("player", args[1]));
		Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
			SimpleResult result = ProvinceSystemClient.unlinkDiscord(uuid.toString());
			Bukkit.getScheduler().runTask(plugin, () -> {
				if (!result.ok) {
					Texts.send(sender, "web.unlink-failed", Arg.text("reason", String.valueOf(result.error)));
					return;
				}
				linkCache.putUnlinked(uuid);
				Player online = Bukkit.getPlayer(uuid);
				if (online != null && online.isOnline()) {
					gateService.applyGate(online, false);
				} else {
					gateService.applyGate(uuid, false);
				}
				Texts.send(sender, "web.unlinked", Arg.text("player", args[1]));
			});
		});
		return true;
	}

	private boolean cmdReconcile(CommandSender sender) {
		List<Player> online = new ArrayList<>(Bukkit.getOnlinePlayers());
		Texts.send(sender, "web.reconciling", Arg.text("count", online.size()));
		Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
			int ok = 0;
			int fail = 0;
			List<Runnable> applies = new ArrayList<>();
			for (Player player : online) {
				IdentityStatus status = ProvinceSystemClient.getIdentityStatus(
					player.getUniqueId().toString()
				);
				if (!status.ok) {
					fail++;
					continue;
				}
				ok++;
				UUID uuid = player.getUniqueId();
				boolean eligible = status.eligible;
				applies.add(() -> {
					linkCache.putFromStatus(uuid, status);
					Player p = Bukkit.getPlayer(uuid);
					if (p != null && p.isOnline()) {
						gateService.applyGate(p, eligible);
					}
				});
			}
			final int okFinal = ok;
			final int failFinal = fail;
			Bukkit.getScheduler().runTask(plugin, () -> {
				for (Runnable r : applies) {
					r.run();
				}
				Texts.send(sender, "web.reconciled", Arg.text("ok", okFinal), Arg.text("failed", failFinal));
			});
		});
		return true;
	}

	private static OfflinePlayer resolvePlayer(String name) {
		if (name == null || name.isBlank()) {
			return null;
		}
		Player online = Bukkit.getPlayerExact(name);
		if (online != null) {
			return online;
		}
		@SuppressWarnings("deprecation")
		OfflinePlayer offline = Bukkit.getOfflinePlayer(name);
		return offline;
	}

	private static String nullSafe(String s) {
		return s == null || s.isBlank() ? "-" : s;
	}

	/** Two chat lines for the command sender. Blank values stay visible as "-". */
	private static void lookupState(CommandSender sender, String source, boolean linked, boolean eligible,
			boolean inGrace, String graceUntil, String discordUsername) {
		Texts.send(sender, "web.lookup-state",
			Arg.text("source", source),
			Arg.text("linked", linked),
			Arg.text("eligible", eligible),
			Arg.text("in-grace", inGrace),
			Arg.text("grace-until", nullSafe(graceUntil)));
		Texts.send(sender, "web.lookup-name", Arg.text("name", nullSafe(discordUsername)));
	}

	@Override
	public List<String> onTabComplete(
		CommandSender sender,
		Command command,
		String alias,
		String[] args
	) {
		if (!sender.hasPermission("tfmcweb.admin")) {
			return Collections.emptyList();
		}
		if (args.length == 1) {
			String p = args[0].toLowerCase(Locale.ROOT);
			return SUBS.stream().filter(s -> s.startsWith(p)).collect(Collectors.toList());
		}
		if (args.length == 2
			&& ("lookup".equalsIgnoreCase(args[0])
				|| "unlink".equalsIgnoreCase(args[0])
				|| "syncmeta".equalsIgnoreCase(args[0]))) {
			String p = args[1].toLowerCase(Locale.ROOT);
			return Bukkit.getOnlinePlayers().stream()
				.map(Player::getName)
				.filter(n -> n.toLowerCase(Locale.ROOT).startsWith(p))
				.collect(Collectors.toList());
		}
		return Collections.emptyList();
	}
}
