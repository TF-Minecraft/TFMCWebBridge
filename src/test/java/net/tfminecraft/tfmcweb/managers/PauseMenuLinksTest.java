package net.tfminecraft.tfmcweb.managers;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.tfminecraft.tfmcweb.Cache;
import net.tfminecraft.tfmcweb.TestState;
import net.tfminecraft.tfmcweb.loaders.ConfigLoader;
import org.bukkit.Server;
import org.bukkit.ServerLinks;
import org.bukkit.ServerLinks.ServerLink;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

class PauseMenuLinksTest {
    @TempDir Path temp;
    private TestState state;
    private final List<String> shown = new ArrayList<>();
    private final ServerLinks links = mock(ServerLinks.class);
    private final Logger logger = mock(Logger.class);
    private final Player player = mock(Player.class);
    private PauseMenuLinks menu;

    @BeforeEach void setup() throws Exception {
        state = new TestState();
        shown.add("someone else's");
        Map<ServerLink, String> ours = new java.util.HashMap<>();
        when(links.addLink(any(Component.class), any(URI.class))).thenAnswer(call -> {
            String row = ((TextComponent) call.getArgument(0)).content() + " " + call.getArgument(1);
            ServerLink link = mock(ServerLink.class);
            ours.put(link, row);
            shown.add(row);
            return link;
        });
        when(links.removeLink(any())).thenAnswer(call -> shown.remove(ours.get(call.<ServerLink>getArgument(0))));
        Server server = mock(Server.class);
        when(server.getServerLinks()).thenReturn(links);
        doReturn(List.of(player)).when(server).getOnlinePlayers();
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getServer()).thenReturn(server);
        when(plugin.getLogger()).thenReturn(logger);
        menu = new PauseMenuLinks(plugin);
    }

    @AfterEach void cleanup() throws Exception { state.close(); }

    private void load(String yaml) throws Exception {
        Path file = temp.resolve("config.yml");
        Files.writeString(file, yaml);
        new ConfigLoader().load(file.toFile());
        menu.refresh();
    }

    @Test void aConfigWithoutTheListShowsNothing() throws Exception {
        load("realm:\n  id: main\n");
        assertEquals(List.of("someone else's"), shown);
        verify(player, never()).sendLinks(any());
    }

    @Test void reloadingReplacesOnlyOurOwnLinksAndTellsOnlinePlayers() throws Exception {
        load("pause-menu-links:\n  - {label: Wiki, url: 'https://a.example/wiki'}\n  - {label: Site, url: 'http://a.example/#x'}\n");
        assertEquals(List.of("someone else's", "Wiki https://a.example/wiki", "Site http://a.example/#x"), shown);
        load("pause-menu-links:\n  - {label: Site, url: 'https://a.example'}\n");
        assertEquals(List.of("someone else's", "Site https://a.example"), shown);
        load("");
        assertEquals(List.of("someone else's"), shown);
        verify(player, times(3)).sendLinks(links);
        verifyNoInteractions(logger);
    }

    @Test void disablingTakesOurLinksOffTheServer() throws Exception {
        load("pause-menu-links:\n  - {label: Wiki, url: 'https://a.example/wiki'}\n");
        menu.stop();
        assertEquals(List.of("someone else's"), shown);
    }

    @Test void brokenRowsAreSkippedWithAWarning() throws Exception {
        load("""
            pause-menu-links:
              - {label: ' ', url: 'https://a.example'}
              - {label: No address}
              - {label: Script, url: 'file:///etc'}
              - {label: No host, url: 'https:/x'}
              - {label: Spaces, url: 'https://a b'}
              - {label: Good, url: ' https://a.example '}
            """);
        assertEquals(List.of("someone else's", "Good https://a.example"), shown);
        verify(logger, times(5)).warning(contains("pause-menu-links"));
    }

    @Test void theShippedListIsValid() throws Exception {
        try (var reader = new InputStreamReader(
            getClass().getResourceAsStream("/config.yml"), StandardCharsets.UTF_8)) {
            Cache.pauseMenuLinks = YamlConfiguration.loadConfiguration(reader).getMapList("pause-menu-links");
        }
        menu.refresh();
        assertEquals("Tell Staff Anonymously https://tfminecraft.net/#feedback", shown.get(1));
        assertEquals(5, shown.size());
        verifyNoInteractions(logger);
    }
}
