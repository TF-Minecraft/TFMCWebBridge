package net.tfminecraft.tfmcweb;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.time.Instant;
import java.util.*;
import net.tfminecraft.tfmcweb.api.ProvinceSystemClient;
import net.tfminecraft.tfmcweb.cache.LinkCache;
import net.tfminecraft.tfmcweb.managers.TokenCooldownService;
import net.tfminecraft.tlibs.feedback.SentMessages;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.*;

class RuntimeUtilitiesTest {
    TestState state;
    @BeforeEach void setup() throws Exception {state=new TestState();}
    @AfterEach void cleanup() throws Exception {state.close();}
    @Test void cacheTracksIdentityGraceAndEligibility() {
        LinkCache cache=new LinkCache();UUID id=UUID.randomUUID();
        assertNull(cache.get(null));assertNull(cache.get(id));assertFalse(cache.isEligible(id));
        cache.put(null,LinkCache.Entry.unlinked());cache.put(id,null);assertEquals(0,cache.size());
        cache.putFromStatus(id,null);assertFalse(cache.get(id).linked);
        cache.putFromStatus(id,ProvinceSystemClient.IdentityStatus.fail("bad"));assertFalse(cache.isEligible(id));
        cache.putFromStatus(id,ProvinceSystemClient.IdentityStatus.fromJson("{\"linked\":true,\"eligible\":true,\"in_grace\":true,\"discord_user_id\":\"d\",\"discord_username\":\"Ada\",\"grace_until\":\"soon\"}"));
        assertTrue(cache.isEligible(id));assertEquals("soon",cache.get(id).graceUntil);
        cache.putGrace(id,null,"later");assertEquals("d",cache.get(id).discordUserId);assertEquals("Ada",cache.get(id).discordUsername);assertTrue(cache.get(id).inGrace);
        cache.clearGrace(id);assertFalse(cache.get(id).inGrace);assertEquals("Ada",cache.get(id).discordUsername);
        cache.clear(null);cache.clear(id);cache.clearGrace(id);assertTrue(cache.get(id).linked);assertNull(cache.get(id).discordUserId);
        cache.clear(id);cache.putGrace(id,null,"until");assertNull(cache.get(id).discordUserId);
        cache.putGrace(id,"new","until");assertEquals("new",cache.get(id).discordUserId);
        cache.putLinked(id,"discord","name");assertEquals("name",cache.get(id).discordUsername);assertEquals(1,cache.snapshot().size());
        cache.putUnlinked(id);assertFalse(cache.isEligible(id));cache.clear(id);assertEquals(0,cache.size());
    }
    @Test void cooldownPermissionOrderAndStatuses() {
        Player player=mock(Player.class);UUID id=UUID.randomUUID();when(player.getUniqueId()).thenReturn(id);
        Cache.tokenCooldownDefaultDays=-1;Cache.tokenCooldownGroups=Arrays.asList(null,new Cache.TokenCooldownGroup(null,1),new Cache.TokenCooldownGroup("rank.low",3),new Cache.TokenCooldownGroup("rank.high",1));
        assertEquals(-1,TokenCooldownService.resolveCooldownDays(null));assertEquals(-1,TokenCooldownService.resolveCooldownDays(player));
        assertEquals("token.rank-drink",TokenCooldownService.checkSharedMint(player,"DRINK").key());
        assertEquals("token.rank-skin",TokenCooldownService.checkSharedMint(player,null).key());
        when(player.hasPermission("rank.low")).thenReturn(true);when(player.hasPermission("rank.high")).thenReturn(true);assertEquals(1,TokenCooldownService.resolveCooldownDays(player));
        Cache.tokenCooldownGroups=List.of();Cache.tokenCooldownDefaultDays=0;assertNull(TokenCooldownService.checkSharedMint(player,"skin"));Cache.tokenCooldownDefaultDays=3;
        try(var api=mockStatic(ProvinceSystemClient.class);var sent=SentMessages.record()){
            for(String value:Arrays.asList(null," ","bad","2000-01-01 00:00:00","2000-01-01T00:00:00")){
                api.when(()->ProvinceSystemClient.getCosmeticMintStatus(id.toString())).thenReturn(ProvinceSystemClient.CosmeticMintStatus.success(value));assertNull(TokenCooldownService.checkSharedMint(player,"skin"));
            }
            api.when(()->ProvinceSystemClient.getCosmeticMintStatus(id.toString())).thenReturn(ProvinceSystemClient.CosmeticMintStatus.fail("Told by the site"));assertEquals("site.refused",TokenCooldownService.checkSharedMint(player,"skin").key());
            api.when(()->ProvinceSystemClient.getCosmeticMintStatus(id.toString())).thenReturn(ProvinceSystemClient.CosmeticMintStatus.fail(null));assertEquals("token.cooldown-unknown",TokenCooldownService.checkSharedMint(player,"skin").key());
            for(long remaining:new long[]{1800,7200,180000}){
                api.when(()->ProvinceSystemClient.getCosmeticMintStatus(id.toString())).thenReturn(ProvinceSystemClient.CosmeticMintStatus.success(Instant.now().minusSeconds(3*86400-remaining).toString()));
                Texts.Reply reply=TokenCooldownService.checkSharedMint(player,"skin");sent.clear();Texts.send(player,reply);String label=sent.all().getFirst().message().plain();assertTrue(label.startsWith("Skins and drinks share a cooldown: next in "));
                if(remaining==1800)assertTrue(label.endsWith("1h"));if(remaining==180000)assertTrue(label.contains("d "));
            }
        }
    }
}
