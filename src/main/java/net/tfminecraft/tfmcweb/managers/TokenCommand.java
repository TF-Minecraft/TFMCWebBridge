package net.tfminecraft.tfmcweb.managers;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import net.tfminecraft.tfmcweb.Cache;
import net.tfminecraft.tfmcweb.Texts;
import net.tfminecraft.tfmcweb.Texts.Reply;
import net.tfminecraft.tfmcweb.api.ProvinceSystemClient;
import net.tfminecraft.tfmcweb.api.ProvinceSystemClient.FeatureCodeResult;
import net.tfminecraft.tfmcweb.api.ProvinceSystemClient.SimpleResult;
import net.tfminecraft.tfmcweb.utils.ChatMessages;
import net.tfminecraft.tfmcweb.utils.ExpiryFormat;
import net.tfminecraft.tfmcweb.utils.SiteErrors;
import net.tfminecraft.tlibs.feedback.Arg;
import net.tfminecraft.tlibs.feedback.SharedText;

/**
 * /token create … — scoped feature codes.
 * /token resetcooldowns &lt;player&gt; — staff clear of shared skin+drink cooldown.
 */
public final class TokenCommand implements CommandExecutor, TabCompleter {

	private static final String PERM_CREATE = "tfmcweb.token.create";
	private static final String PERM_CREATE_STAFF = "tfmcweb.token.create.staff";
	private static final String PERM_RESET = "tfmcweb.token.resetcooldowns";

	private final JavaPlugin plugin;

	public TokenCommand(JavaPlugin plugin) {
		this.plugin = plugin;
	}

	/** The create command with the kinds this player may use here, or null when there is none. */
	private static String createCommand(Player player) {
		boolean canCreate = player.hasPermission(PERM_CREATE);
		List<String> kinds = new ArrayList<>();
		for (String kind : List.of("skin", "drink", "profile")) {
			if (canCreate && Cache.isTokenScopeEnabled(kind)) {
				kinds.add(kind);
			}
		}
		if (player.hasPermission(PERM_CREATE_STAFF) && Cache.isTokenScopeEnabled("skin_staff")) {
			kinds.add("skin staff");
		}
		return kinds.isEmpty() ? null : "/token create <" + String.join("|", kinds) + ">";
	}

	/** Sends a text about the create command, or says that tokens can't be created here. */
	private static void sendCreate(Player player, String key) {
		String create = createCommand(player);
		if (create == null) {
			Texts.send(player, "token.disabled");
		} else {
			Texts.send(player, key, Arg.text("command", create));
		}
	}

	@Override
	public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
		String sub = args.length == 0 ? "" : args[0].trim().toLowerCase(Locale.ROOT);
		if ("resetcooldowns".equals(sub)) {
			return handleResetCooldowns(sender, args);
		}
		if ("create".equals(sub)) {
			return handleCreate(sender, args);
		}
		sendUsage(sender);
		return true;
	}

	private void sendUsage(CommandSender sender) {
		boolean canCreate = sender instanceof Player
			&& (sender.hasPermission(PERM_CREATE) || sender.hasPermission(PERM_CREATE_STAFF));
		boolean canReset = sender.hasPermission(PERM_RESET);
		if (canCreate) {
			sendCreate((Player) sender, "token.usage");
		}
		if (canReset) {
			Texts.send(sender, "cooldowns.usage");
		}
		if (!canCreate && !canReset) {
			Texts.send(sender, SharedText.NO_PERMISSION);
		}
	}

	private boolean handleResetCooldowns(CommandSender sender, String[] args) {
		if (!sender.hasPermission(PERM_RESET)) {
			Texts.send(sender, SharedText.NO_PERMISSION);
			return true;
		}
		if (args.length != 2) {
			Texts.send(sender, "cooldowns.usage");
			return true;
		}

		OfflinePlayer target = resolvePlayer(args[1]);
		if (target == null || target.getUniqueId() == null
			|| (!target.hasPlayedBefore() && !target.isOnline())) {
			Texts.send(sender, SharedText.UNKNOWN_PLAYER, Arg.text("name", args[1]));
			return true;
		}

		String uuid = target.getUniqueId().toString();
		String name = target.getName() != null ? target.getName() : uuid;
		String staffUuid = sender instanceof Player
			? ((Player) sender).getUniqueId().toString()
			: null;

		Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
			SimpleResult result = ProvinceSystemClient.resetCosmeticMintCooldowns(uuid, staffUuid);
			Bukkit.getScheduler().runTask(plugin, () -> {
				if (sender instanceof Player player && !player.isOnline()) {
					return;
				}
				if (!result.ok) {
					Texts.send(sender, "cooldowns.failed", Arg.text("reason", String.valueOf(result.error)));
					return;
				}
				Texts.send(sender, "cooldowns.reset", Arg.text("player", name));
			});
		});
		return true;
	}

	private boolean handleCreate(CommandSender sender, String[] args) {
		if (!(sender instanceof Player)) {
			Texts.send(sender, SharedText.PLAYERS_ONLY);
			return true;
		}
		Player player = (Player) sender;
		boolean canCreate = player.hasPermission(PERM_CREATE);
		boolean canStaff = player.hasPermission(PERM_CREATE_STAFF);
		if (!canCreate && !canStaff) {
			Texts.send(player, SharedText.NO_PERMISSION);
			return true;
		}

		String kind = args.length < 2 ? "" : args[1].trim().toLowerCase(Locale.ROOT);
		boolean staffSkin = "skin".equals(kind) && args.length == 3 && "staff".equalsIgnoreCase(args[2].trim());
		boolean ordinary = List.of("skin", "drink", "profile").contains(kind) && args.length == 2;
		if (!staffSkin && !ordinary) {
			sendCreate(player, "token.usage");
			return true;
		}
		if (staffSkin ? !canStaff : !canCreate) {
			Texts.send(player, SharedText.NO_PERMISSION);
			return true;
		}
		String scope = staffSkin ? "skin_staff" : kind;
		if (!Cache.isTokenScopeEnabled(scope)) {
			sendCreate(player, "token.not-available");
			return true;
		}

		String uuid = player.getUniqueId().toString();
		Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
			Reply refusal = Cache.isSharedMintScope(scope)
				? TokenCooldownService.checkSharedMint(player, scope) : null;
			if (refusal != null) {
				Bukkit.getScheduler().runTask(plugin, () -> {
					if (player.isOnline()) {
						Texts.send(player, refusal);
					}
				});
				return;
			}

			FeatureCodeResult result = ProvinceSystemClient.issueFeatureCode(uuid, scope);
			Bukkit.getScheduler().runTask(plugin, () -> {
				if (!player.isOnline()) {
					return;
				}
				if (!result.ok) {
					Texts.send(player, SiteErrors.reply(result.error, "token.failed"));
					return;
				}
				switch (scope) {
					case "skin_staff" -> sendCode(player, "token.staff-skin-code", "token.staff-skin-how-to", result);
					case "profile" -> sendCode(player, "token.profile-code", "token.profile-how-to", result);
					case "drink" -> sendCode(player, "token.drink-code", "token.drink-how-to", result);
					default -> sendCode(player, "token.skin-code", "token.skin-how-to", result);
				}
			});
		});
		return true;
	}

	private static void sendCode(Player player, String codeKey, String howToKey, FeatureCodeResult result) {
		ChatMessages.sendCopyableCode(player, codeKey, result.code);
		Texts.send(player, howToKey);
		ExpiryFormat.send(player, result.expiresAt);
	}

	@Override
	public List<String> onTabComplete(
		CommandSender sender,
		Command command,
		String alias,
		String[] args
	) {
		boolean canCreate = sender.hasPermission(PERM_CREATE);
		boolean canStaff = sender.hasPermission(PERM_CREATE_STAFF);
		boolean canReset = sender.hasPermission(PERM_RESET);
		if (!canCreate && !canStaff && !canReset) {
			return Collections.emptyList();
		}
		if (args.length == 1) {
			String p = args[0].toLowerCase(Locale.ROOT);
			List<String> out = new ArrayList<>();
			if ((canCreate || canStaff) && "create".startsWith(p)) {
				out.add("create");
			}
			if (canReset && "resetcooldowns".startsWith(p)) {
				out.add("resetcooldowns");
			}
			return out;
		}
		if (args.length == 2 && "resetcooldowns".equalsIgnoreCase(args[0]) && canReset) {
			String p = args[1].toLowerCase(Locale.ROOT);
			List<String> out = new ArrayList<>();
			for (Player online : Bukkit.getOnlinePlayers()) {
				String name = online.getName();
				if (name != null && name.toLowerCase(Locale.ROOT).startsWith(p)) {
					out.add(name);
				}
			}
			return out;
		}
		if (args.length == 2 && "create".equalsIgnoreCase(args[0])) {
			String p = args[1].toLowerCase(Locale.ROOT);
			List<String> out = new ArrayList<>();
			if (((canCreate && Cache.isTokenScopeEnabled("skin"))
				|| (canStaff && Cache.isTokenScopeEnabled("skin_staff"))) && "skin".startsWith(p)) {
				out.add("skin");
			}
			if (canCreate) {
				if (Cache.isTokenScopeEnabled("drink") && "drink".startsWith(p)) {
					out.add("drink");
				}
				if (Cache.isTokenScopeEnabled("profile") && "profile".startsWith(p)) {
					out.add("profile");
				}
			}
			return out;
		}
		if (args.length == 3
			&& "create".equalsIgnoreCase(args[0])
			&& "skin".equalsIgnoreCase(args[1])
			&& canStaff
			&& Cache.isTokenScopeEnabled("skin_staff")) {
			String p = args[2].toLowerCase(Locale.ROOT);
			if ("staff".startsWith(p)) {
				return Collections.singletonList("staff");
			}
		}
		return Collections.emptyList();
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
}
