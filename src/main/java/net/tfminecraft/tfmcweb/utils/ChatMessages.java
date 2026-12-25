package net.tfminecraft.tfmcweb.utils;

import java.net.URI;
import java.util.Locale;

import org.bukkit.entity.Player;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.TextDecoration;
import net.tfminecraft.tfmcweb.Texts;
import net.tfminecraft.tlibs.feedback.Arg;

/**
 * Chat lines with something to click. The click is added here, so no wording can change what it does.
 */
public final class ChatMessages {

	private ChatMessages() {}

	/** Shows a link as {@code {link}}. Only a real web address can be clicked. */
	public static void sendOpenUrl(Player player, String key, String url) {
		Component link = Component.text(url);
		if (httpUrl(url)) {
			link = link.decorate(TextDecoration.UNDERLINED)
				.clickEvent(ClickEvent.openUrl(url))
				.hoverEvent(HoverEvent.showText(Texts.component("site.open-hover")));
		}
		Texts.sendWith(player, url, key, Arg.component("link", link));
	}

	/** Shows a code as {@code {code}} that copies to the clipboard when clicked. */
	public static void sendCopyableCode(Player player, String key, String code) {
		Component copy = Component.text(code)
			.decorate(TextDecoration.BOLD)
			.clickEvent(ClickEvent.copyToClipboard(code))
			.hoverEvent(HoverEvent.showText(Texts.component("site.copy-hover")));
		Texts.sendWith(player, code, key, Arg.component("code", copy));
	}

	private static boolean httpUrl(String url) {
		try {
			URI uri = URI.create(url);
			String scheme = uri.getScheme();
			if (scheme == null) {
				return false;
			}
			String normalized = scheme.toLowerCase(Locale.ROOT);
			return uri.getHost() != null
				&& ("http".equals(normalized) || "https".equals(normalized));
		} catch (IllegalArgumentException e) {
			return false;
		}
	}
}
