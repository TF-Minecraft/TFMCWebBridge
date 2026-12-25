package net.tfminecraft.tfmcweb;

import java.util.logging.Level;
import java.util.logging.Logger;

import org.bukkit.command.CommandSender;
import org.bukkit.plugin.Plugin;

import net.kyori.adventure.text.Component;
import net.tfminecraft.tlibs.feedback.Arg;
import net.tfminecraft.tlibs.feedback.Message;
import net.tfminecraft.tlibs.feedback.MessageType;
import net.tfminecraft.tlibs.feedback.PluginMessages;
import net.tfminecraft.tlibs.feedback.SharedText;

/**
 * Every text TFMCWeb shows, from {@code messages.yml}. The file gives each text its type, and with it the colour
 * and the place on screen. Until {@link #load} the copy in the jar is used.
 *
 * <p>Showing a text never throws: it must not stop the link, gate or warning it is about. What is logged here
 * names the text only, never a value in it, because that can be a code or a link.
 */
public final class Texts {

	/** A text picked now and sent later, for example from a worker thread. */
	public record Reply(String key, Arg... args) {}

	static final Logger LOGGER = Logger.getLogger("TFMCWeb");
	private static final PluginMessages BUNDLED = PluginMessages.bundled(TFMCWeb.class);
	private static volatile PluginMessages messages = BUNDLED;

	private Texts() {}

	/** Throws a {@link LinkageError} when TLibs is too old to have these messages. */
	static void load(Plugin plugin) {
		try {
			messages = PluginMessages.load(plugin);
		} catch (RuntimeException failed) {
			LOGGER.log(Level.SEVERE, "Could not load messages.yml, using the shipped texts", failed);
		}
	}

	/** Reads the server's file again. A file that cannot be read keeps the texts it had. */
	public static void reload(Plugin plugin) {
		if (messages == BUNDLED) {
			load(plugin);
			return;
		}
		try {
			messages.reload();
		} catch (RuntimeException failed) {
			LOGGER.log(Level.SEVERE, "Could not reload messages.yml, keeping the texts it had", failed);
		}
	}

	/** Sends a text, unless the server's file left it blank. */
	public static void send(CommandSender to, String key, Arg... args) {
		sendWith(to, "", key, args);
	}

	public static void send(CommandSender to, Reply reply) {
		send(to, reply.key(), reply.args());
	}

	/** Sends a text that must show this value. When the server's file dropped it, the shipped text is used. */
	public static void sendWith(CommandSender to, String value, String key, Arg... args) {
		try {
			Message message = messages.get(key, MessageType.INFO, args);
			if (!message.plain().contains(value)) {
				message = BUNDLED.get(key, MessageType.INFO, args);
			}
			if (!message.plain().isBlank()) {
				message.send(to);
			}
		} catch (RuntimeException failed) {
			warn(key, failed);
		}
	}

	/** Sends wording every plugin shares, without its sound: these commands never had one. */
	public static void send(CommandSender to, SharedText text, Arg... args) {
		try {
			Message message = messages.shared(text, args);
			if (!message.plain().isBlank()) {
				to.sendMessage(message.component());
			}
		} catch (RuntimeException failed) {
			warn(text.name(), failed);
		}
	}

	/** A text to put inside another one, such as what shows when the mouse is over a code. */
	public static Component component(String key) {
		try {
			return messages.get(key, MessageType.INFO).component();
		} catch (RuntimeException failed) {
			warn(key, failed);
			return Component.empty();
		}
	}

	private static void warn(String key, RuntimeException failed) {
		LOGGER.log(Level.WARNING, "Could not show message '" + key + "'", failed);
	}
}
