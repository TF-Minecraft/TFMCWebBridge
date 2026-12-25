package net.tfminecraft.tfmcweb.utils;

import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.tfminecraft.tfmcweb.Texts.Reply;
import net.tfminecraft.tlibs.feedback.Arg;

/** What a player reads when a website request failed. */
public final class SiteErrors {

	private static final Logger LOGGER = Logger.getLogger("TFMCWeb");
	private static final int LONGEST_REASON = 200;

	/** Not written for players: our own transport errors, web server pages, and names such as {@code player_uuid}. */
	private static final Pattern TECHNICAL = Pattern.compile(
		"(?s)(?:Could not reach API|API |Malformed |HTTP |Unauthorized|Internal Server Error|Not Found|[<{\\[]).*"
			+ "|.*_.*|\\S*"
	);

	/** The part of a technical error that can be logged: never what the website or a request held. */
	private static final Pattern CAUSE = Pattern.compile(
		"Could not reach API|API is not configured|API returned OK but no [A-Za-z ]+|Malformed [A-Za-z -]+"
			+ "|HTTP \\d{3}|Unauthorized|Internal Server Error|Not Found|[a-z]+(?:_[a-z]+)+$"
	);

	private SiteErrors() {}

	/** The website's own reason when it is written for players, otherwise the given text, with the cause logged. */
	public static Reply reply(String error, String otherwise) {
		String reason = error == null ? "" : error.trim();
		if (reason.length() <= LONGEST_REASON && !TECHNICAL.matcher(reason).matches()) {
			return new Reply("site.refused", Arg.text("reason", reason));
		}
		Matcher cause = CAUSE.matcher(reason);
		LOGGER.warning("Website request failed (" + otherwise + "): "
			+ (cause.lookingAt() ? cause.group() : "unexpected answer"));
		return new Reply(otherwise);
	}
}
