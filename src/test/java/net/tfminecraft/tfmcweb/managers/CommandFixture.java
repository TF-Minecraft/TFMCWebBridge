package net.tfminecraft.tfmcweb.managers;

import static org.mockito.Mockito.*;
import java.util.*;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.tfminecraft.tfmcweb.*;
import net.tfminecraft.tfmcweb.api.ProvinceSystemClient;
import net.tfminecraft.tfmcweb.cache.LinkCache;
import net.tfminecraft.tfmcweb.gate.DiscordGateService;
import net.tfminecraft.tlibs.feedback.Message;
import net.tfminecraft.tlibs.feedback.MessageType;
import net.tfminecraft.tlibs.feedback.SentMessages;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitScheduler;
import org.mockito.MockedStatic;

final class CommandFixture implements AutoCloseable {
    final TestState state=new TestState();
    final JavaPlugin plugin=mock(JavaPlugin.class);
    final Player player=mock(Player.class);
    final CommandSender console=mock(CommandSender.class);
    final UUID id=UUID.randomUUID();
    final LinkCache cache=new LinkCache();
    final DiscordGateService gate=mock(DiscordGateService.class);
    final BukkitScheduler scheduler=mock(BukkitScheduler.class);
    final Logger logger=mock(Logger.class);
    final MockedStatic<Bukkit> bukkit=mockStatic(Bukkit.class);
    final MockedStatic<ProvinceSystemClient> api=mockStatic(ProvinceSystemClient.class, call -> call.getMethod().getName().equals("jsonString") ? call.callRealMethod() : org.mockito.Answers.RETURNS_DEFAULTS.answer(call));
    private final SentMessages sent=SentMessages.record();
    private final List<String> shared=new ArrayList<>();
    CommandFixture() throws Exception {
        when(plugin.getLogger()).thenReturn(logger);when(player.getUniqueId()).thenReturn(id);when(player.getName()).thenReturn("Ada");
        when(player.getPlayer()).thenReturn(player);when(player.isOnline()).thenReturn(true);when(player.hasPlayedBefore()).thenReturn(true);when(console.getName()).thenReturn("Console");
        for(CommandSender one:List.of(player,console))doAnswer(c->{shared.add(PlainTextComponentSerializer.plainText().serialize(c.getArgument(0)));return null;}).when(one).sendMessage(any(Component.class));
        bukkit.when(Bukkit::getScheduler).thenReturn(scheduler);bukkit.when(()->Bukkit.getPlayerExact("Ada")).thenReturn(player);
        bukkit.when(()->Bukkit.getPlayer(id)).thenReturn(player);bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(player));
        doAnswer(c->{c.getArgument(1,Runnable.class).run();return null;}).when(scheduler).runTask(eq(plugin),any(Runnable.class));
        doAnswer(c->{c.getArgument(1,Runnable.class).run();return null;}).when(scheduler).runTaskAsynchronously(eq(plugin),any(Runnable.class));
    }
    void permissions(CommandSender sender,boolean allowed){when(sender.hasPermission(anyString())).thenReturn(allowed);}
    /** What was shown since the last {@link #clear()}, without the prefix of staff messages. */
    List<String> texts(){List<String> all=new ArrayList<>(shared);for(Message one:shown())all.add(one.plain());return all;}
    List<Message> shown(){return sent.all().stream().map(SentMessages.Sent::message).toList();}
    /** The kinds of message this person was sent. */
    Set<MessageType> types(CommandSender to){Set<MessageType> types=new HashSet<>();sent.all().stream().filter(one->one.to()==to).forEach(one->types.add(one.message().type()));return types;}
    void clear(){sent.clear();shared.clear();}
    boolean contains(String text){return texts().stream().anyMatch(s->s.contains(text));}
    @Override public void close() throws Exception {sent.close();api.close();bukkit.close();state.close();}
}
