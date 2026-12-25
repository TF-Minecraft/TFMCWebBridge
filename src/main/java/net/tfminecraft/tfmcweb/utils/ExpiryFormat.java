package net.tfminecraft.tfmcweb.utils;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;

import org.bukkit.entity.Player;

import net.tfminecraft.tfmcweb.Texts;
import net.tfminecraft.tlibs.feedback.Arg;

/**
 * Friendly times from API UTC ISO (...Z).
 */
public final class ExpiryFormat {

	private static final DateTimeFormatter MOMENT =
		DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm 'UTC'", Locale.ENGLISH).withZone(ZoneOffset.UTC);

	private ExpiryFormat() {}

	/** Tells the player how long a code or link still works. Says nothing when the time is missing or unreadable. */
	public static void send(Player player, String expiresAtIso) {
		Instant end = parse(expiresAtIso);
		if (end == null) {
			return;
		}
		Duration left = Duration.between(Instant.now(), end);
		if (left.isNegative() || left.isZero()) {
			Texts.send(player, "site.expired");
			return;
		}
		long hours = left.toHours();
		Texts.send(player, "site.expires",
			Arg.text("time", hours >= 1 ? hours + "h" : Math.max(1, left.toMinutes()) + "m"));
	}

	/** e.g. "10 October 2026, 00:00 UTC", or the value itself when it is not a time. */
	public static String moment(String iso) {
		Instant at = parse(iso);
		return at == null ? iso : MOMENT.format(at);
	}

	private static Instant parse(String iso) {
		try {
			return iso == null ? null : Instant.parse(iso);
		} catch (DateTimeParseException e) {
			return null;
		}
	}
}
