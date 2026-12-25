package net.tfminecraft.tfmcweb;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import net.tfminecraft.tfmcweb.Texts.Reply;
import net.tfminecraft.tfmcweb.utils.ChatMessages;
import net.tfminecraft.tfmcweb.utils.ExpiryFormat;
import net.tfminecraft.tfmcweb.utils.SiteErrors;
import net.tfminecraft.tlibs.feedback.Arg;
import net.tfminecraft.tlibs.feedback.Channel;
import net.tfminecraft.tlibs.feedback.Message;
import net.tfminecraft.tlibs.feedback.MessageType;
import net.tfminecraft.tlibs.feedback.PluginMessages;
import net.tfminecraft.tlibs.feedback.SentMessages;
import net.tfminecraft.tlibs.feedback.SharedText;

class TextsTest {
	private static final Pattern KEY =
		Pattern.compile("\"((?:site|discord|patreon|token|cooldowns|warning|web)\\.[a-z-]+)\"");

	@TempDir Path directory;
	private final Plugin plugin = mock(Plugin.class);
	private final Player player = mock(Player.class);
	private final List<String> logged = new ArrayList<>();
	private final Handler log = new Handler() {
		@Override public void publish(LogRecord line) { logged.add(line.getMessage()); }
		@Override public void flush() {}
		@Override public void close() {}
	};
	private SentMessages sent;

	@BeforeEach
	void setUp() throws IOException {
		when(plugin.getName()).thenReturn("TFMCWeb");
		when(plugin.getDataFolder()).thenReturn(directory.toFile());
		when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
		when(plugin.getResource(anyString()))
			.thenAnswer(call -> TextsTest.class.getResourceAsStream("/" + call.getArgument(0)));
		Texts.LOGGER.addHandler(log);
		sent = SentMessages.record();
		load("");
	}

	@AfterEach
	void shippedTexts() throws IOException {
		load("");
		sent.close();
		Texts.LOGGER.removeHandler(log);
	}

	private void load(String live) throws IOException {
		Files.writeString(directory.resolve("messages.yml"), live);
		Texts.load(plugin);
	}

	private List<String> said() {
		List<String> texts = sent.all().stream().map(one -> one.message().plain()).toList();
		sent.clear();
		return texts;
	}

	private static Set<String> keys() {
		YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new InputStreamReader(
			TextsTest.class.getResourceAsStream("/messages.yml"), StandardCharsets.UTF_8));
		Set<String> keys = new TreeSet<>();
		for (String group : yaml.getKeys(false)) {
			for (String key : yaml.getConfigurationSection(group).getKeys(false)) {
				keys.add(group + "." + key);
			}
		}
		return keys;
	}

	@Test
	void everyKeyInCodeExistsAndEveryKeyInTheFileIsUsed() throws IOException {
		Set<String> used = new TreeSet<>();
		try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
			for (Path file : files.filter(path -> path.toString().endsWith(".java")
				&& !path.toString().contains("loaders")).toList()) {
				Matcher key = KEY.matcher(Files.readString(file));
				while (key.find()) {
					used.add(key.group(1));
				}
			}
		}
		assertEquals(keys(), used);
		assertEquals(List.of(), PluginMessages.load(plugin).problems());
	}

	@Test
	void everyTextStaysInChatAndPlayersNeverSeeThePluginName() {
		PluginMessages messages = PluginMessages.bundled(TFMCWeb.class);
		for (String key : keys()) {
			Message message = messages.get(key, MessageType.INFO);
			assertEquals(Set.of(Channel.CHAT), message.channels(), key);
			assertFalse(message.plain().contains("TFMCWeb"), key);
			boolean staff = key.startsWith("web.") || key.startsWith("cooldowns.")
				|| key.startsWith("warning.") && !key.equals("warning.received");
			if (!staff) {
				assertNotEquals(MessageType.STAFF, message.type(), key);
			} else {
				assertTrue(Set.of(MessageType.STAFF, MessageType.LIST).contains(message.type()), key);
			}
		}
		Texts.send(player, "discord.how-to");
		assertEquals(List.of("In Discord, run /linkdiscord <code> with that code in any channel on the server."), said());
	}

	@Test
	void blankTextsAreSilentUnlessTheyHoldACodeALinkOrAWarning() throws IOException {
		load("discord: {code: '', unlinked: ' '}\npatreon: {link: 'Click below'}\nwarning: {received: ''}");
		Texts.send(player, "discord.unlinked");
		assertEquals(List.of(), said());
		ChatMessages.sendCopyableCode(player, "discord.code", "SAMPLE");
		ChatMessages.sendOpenUrl(player, "patreon.link", "https://example.test/link");
		Texts.sendWith(player, "be nice", "warning.received", Arg.text("reason", "be nice"));
		assertEquals(List.of("Your Discord link code: SAMPLE (click to copy)",
			"Link your Patreon account: https://example.test/link", "Warning: be nice"), said());
	}

	@Test
	void theServersWordingWinsAndABrokenFileKeepsIt() throws IOException {
		load("discord: {unlinked: 'Gone.'}");
		Files.writeString(directory.resolve("messages.yml"), "discord: {unlinked: 'Gone");
		Texts.reload(plugin);
		Texts.send(player, "discord.unlinked");
		assertEquals(List.of("Gone."), said());
	}

	@Test
	void aReloadLoadsTheServersFileWhenTheStartCouldNot() throws Exception {
		var current = Texts.class.getDeclaredField("messages");
		var bundled = Texts.class.getDeclaredField("BUNDLED");
		current.setAccessible(true);
		bundled.setAccessible(true);
		current.set(null, bundled.get(null));
		Files.writeString(directory.resolve("messages.yml"), "discord: {unlinked: 'Gone.'}");
		Texts.reload(plugin);
		Texts.send(player, "discord.unlinked");
		assertEquals(List.of("Gone."), said());
	}

	@Test
	void failingTextsAreLoggedAndNeverThrown() throws Exception {
		PluginMessages broken = mock(PluginMessages.class);
		Message blank = PluginMessages.bundled(TFMCWeb.class).text(" ", MessageType.ERROR);
		when(broken.shared(eq(SharedText.NO_PERMISSION), any(Arg[].class))).thenReturn(blank);
		when(broken.shared(eq(SharedText.PLAYERS_ONLY), any(Arg[].class))).thenThrow(new IllegalStateException("style"));
		doThrow(new IllegalStateException("disk")).when(broken).reload();
		when(broken.get(anyString(), any(MessageType.class), any(Arg[].class))).thenThrow(new IllegalStateException("text"));
		try (var factory = mockStatic(PluginMessages.class)) {
			factory.when(() -> PluginMessages.load(plugin)).thenThrow(new IllegalStateException("folder")).thenReturn(broken);
			Texts.load(plugin);
			Texts.load(plugin);
		}
		Texts.reload(plugin);
		Texts.send(player, "discord.unlinked");
		assertEquals(Component.empty(), Texts.component("site.copy-hover"));
		Texts.send(player, SharedText.NO_PERMISSION);
		Texts.send(player, SharedText.PLAYERS_ONLY);
		verify(player, never()).sendMessage(any(Component.class));
		assertEquals(List.of(), said());
		assertEquals(5, logged.size(), logged.toString());
	}

	@Test
	void codesCopyAndOnlyWebAddressesOpen() {
		sent.close();
		ChatMessages.sendCopyableCode(player, "discord.code", "SAMPLE");
		ChatMessages.sendOpenUrl(player, "patreon.link", "https://example.test/link");
		for (String other : List.of("not a url", "not-a-url", "mailto:a@b.test", "https:authorize")) {
			ChatMessages.sendOpenUrl(player, "patreon.link", other);
		}
		var shown = org.mockito.ArgumentCaptor.forClass(Component.class);
		verify(player, times(6)).sendMessage(shown.capture());
		List<ClickEvent> clicks = new ArrayList<>();
		shown.getAllValues().forEach(text -> collect(text, clicks));
		assertEquals(List.of(ClickEvent.copyToClipboard("SAMPLE"), ClickEvent.openUrl("https://example.test/link")), clicks);
		assertEquals("Link your Patreon account: not a url",
			PlainTextComponentSerializer.plainText().serialize(shown.getAllValues().get(2)));
	}

	private static void collect(Component text, List<ClickEvent> clicks) {
		if (text.clickEvent() != null) {
			clicks.add(text.clickEvent());
		}
		text.children().forEach(child -> collect(child, clicks));
	}

	@Test
	void sharedWordingKeepsItsWordsAndMakesNoSound() {
		Texts.send(player, SharedText.UNKNOWN_PLAYER, Arg.text("name", "Ada"));
		var shown = org.mockito.ArgumentCaptor.forClass(Component.class);
		verify(player).sendMessage(shown.capture());
		assertEquals("No player found called Ada.",
			PlainTextComponentSerializer.plainText().serialize(shown.getValue()));
		verify(player, never()).playSound(any(net.kyori.adventure.sound.Sound.class), any(net.kyori.adventure.sound.Sound.Emitter.class));
	}

	@Test
	void playersReadTheWebsitesReasonButNoTechnicalOne() {
		Reply told = SiteErrors.reply(" Link Discord in-game with /linkdiscord first ", "token.failed");
		assertEquals("site.refused", told.key());
		Texts.send(player, told);
		assertEquals(List.of("Link Discord in-game with /linkdiscord first"), said());
		for (String readable : List.of("Denied", "Already linked to alex_smith")) {
			assertEquals("site.refused", SiteErrors.reply(readable, "token.failed").key(), readable);
		}
		assertEquals(List.of(), logged);

		for (String technical : new String[] { null, "", "Could not reach API: Connection refused",
			"API is not configured (api.base-url / api.plugin-key in config.yml).", "Unauthorized (check api.plugin-key). x",
			"HTTP 502", "Internal Server Error", "Not Found", "Malformed Patreon status", "patreon_disabled",
			"player_uuid is required", "<html>\nBad gateway</html>", "{\"code\":\"SECRET\"}", "Malformed token SECRET",
			"some_secret_words", "scope must be 'skin'", "a ".repeat(150) }) {
			assertEquals("token.failed", SiteErrors.reply(technical, "token.failed").key(), technical);
		}
		assertTrue(logged.contains("Website request failed (token.failed): Could not reach API"));
		assertTrue(logged.contains("Website request failed (token.failed): HTTP 502"));
		assertTrue(logged.contains("Website request failed (token.failed): patreon_disabled"));
		assertTrue(logged.stream().noneMatch(line -> line.contains("SECRET") || line.contains("secret") || line.contains("refused")));
	}

	@Test
	void timesReadWell() {
		Instant now = Instant.now();
		for (String unreadable : new String[] { null, "", "bad" }) {
			ExpiryFormat.send(player, unreadable);
		}
		assertEquals(List.of(), said());
		ExpiryFormat.send(player, now.minusSeconds(1).toString());
		ExpiryFormat.send(player, now.plusSeconds(7500).toString());
		ExpiryFormat.send(player, now.plusSeconds(1830).toString());
		ExpiryFormat.send(player, now.plusSeconds(5).toString());
		assertEquals(List.of("Expired", "Expires in ~2h", "Expires in ~30m", "Expires in ~1m"), said());
		assertEquals("10 October 2026, 00:00 UTC", ExpiryFormat.moment("2026-10-10T00:00:00Z"));
		assertEquals("soon", ExpiryFormat.moment("soon"));
	}
}
