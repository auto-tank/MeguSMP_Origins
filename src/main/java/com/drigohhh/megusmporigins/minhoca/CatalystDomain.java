package com.drigohhh.megusmporigins.minhoca;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.util.Modifiers;
import com.drigohhh.megusmporigins.util.PlayerMemory;
import com.drigohhh.megusmporigins.util.PrivateGlowTracker;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// O que o alcance de um catalisador faz com quem entra nele, com a dona no jogo (em qualquer forma). Conta para os
// jogadores e os mobs hostis, menos os aliados dela e as Minhocas Cósmicas na forma Espacial.
// - Todo jogador que entra (aliado ou não) é avisado.
// - Nível 5: quem entra fica com um contorno roxo que só a dona vê, por 15s.
// - Nível 10: 25% mais lento (35% no nível 20).
// - Nível 15: +25% de dano de raios e de qualquer Minhoca Cósmica (35% no nível 20).
// A conta é uma vez por segundo.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class CatalystDomain {
    private static final ResourceLocation SLOW_ID = MeguSMPOrigins.id("worm_domain_slow");
    private static final int CHECK_TICKS = 20;
    private static final int REVEAL_TICKS = 15 * 20;
    private static final PrivateGlowTracker GLOW =
            new PrivateGlowTracker("megusmp_origins_worm_domain", ChatFormatting.DARK_PURPLE);

    // Quem está no alcance de alguém: a dona, o estágio dela, quando entrou e quando foi visto pela última vez
    private static final class Guest {
        final LivingEntity entity;
        final UUID owner;
        final long enteredAt;
        long seenAt;
        int stage;
        boolean foe;

        Guest(LivingEntity entity, UUID owner, long now) {
            this.entity = entity;
            this.owner = owner;
            this.enteredAt = now;
        }
    }

    private static final Map<UUID, Guest> GUESTS = PlayerMemory.untilServerStops();

    private CatalystDomain() {}

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        long now = server.overworld().getGameTime();
        boolean check = server.getTickCount() % CHECK_TICKS == 10;
        if (!check && GUESTS.isEmpty()) {
            return;
        }
        if (check) {
            for (ServerPlayer owner : server.getPlayerList().getPlayers()) {
                if (CosmicWorm.isWorm(owner)) {
                    scan(owner, now);
                }
            }
            for (Iterator<Guest> it = GUESTS.values().iterator(); it.hasNext(); ) {
                Guest guest = it.next();
                if (guest.seenAt < now) {
                    it.remove();
                    Modifiers.remove(guest.entity, Attributes.MOVEMENT_SPEED, SLOW_ID);
                }
            }
        }
        for (ServerPlayer owner : server.getPlayerList().getPlayers()) {
            if (CosmicWorm.isWorm(owner) && WormStage.of(owner) >= 1) {
                if (check) {
                    GLOW.show(owner, GUESTS.values().stream().filter(guest -> guest.foe && guest.owner.equals(owner.getUUID())
                            && now - guest.enteredAt < REVEAL_TICKS && guest.entity.level() == owner.level())
                            .map(guest -> guest.entity).toList());
                }
                GLOW.tick(owner, now);
            }
        }
    }

    private static void scan(ServerPlayer owner, long now) {
        int stage = WormStage.of(owner);
        Set<UUID> counted = new HashSet<>();
        for (Catalysts.Entry entry : Catalysts.active(owner)) {
            ServerLevel level = owner.server.getLevel(entry.dimension);
            if (level == null) {
                continue;
            }
            int radius = Catalysts.radius(owner, entry);
            ChunkPos chunk = new ChunkPos(entry.pos);
            // Os jogadores direto da lista; os mobs só se há alguém por perto (sem ninguém, os chunks nem estão carregados)
            for (ServerPlayer player : level.players()) {
                if (player != owner && !player.isSpectator() && Catalysts.covers(owner, entry, level, player.chunkPosition())
                        && counted.add(player.getUUID())) {
                    visit(owner, player, stage, now);
                }
            }
            if (stage < 1 || !level.isLoaded(entry.pos)) {
                continue;
            }
            AABB area = new AABB(new ChunkPos(chunk.x - radius, chunk.z - radius).getMinBlockX(), level.getMinBuildHeight(),
                    new ChunkPos(chunk.x - radius, chunk.z - radius).getMinBlockZ(),
                    new ChunkPos(chunk.x + radius, chunk.z + radius).getMaxBlockX() + 1, level.getMaxBuildHeight(),
                    new ChunkPos(chunk.x + radius, chunk.z + radius).getMaxBlockZ() + 1);
            for (LivingEntity mob : level.getEntitiesOfClass(LivingEntity.class, area,
                    living -> living instanceof Enemy && !(living instanceof Player) && living.isAlive())) {
                if (counted.add(mob.getUUID())) {
                    visit(owner, mob, stage, now);
                }
            }
        }
    }

    private static void visit(ServerPlayer owner, LivingEntity entity, int stage, long now) {
        Guest guest = GUESTS.get(entity.getUUID());
        // Alcances de duas donas no mesmo lugar: vale o de quem o pegou primeiro
        if (guest != null && !guest.owner.equals(owner.getUUID()) && guest.seenAt >= now - CHECK_TICKS) {
            return;
        }
        if (guest == null || guest.entity != entity) {
            guest = new Guest(entity, owner.getUUID(), now);
            GUESTS.put(entity.getUUID(), guest);
            if (entity instanceof ServerPlayer player) {
                player.displayClientMessage(Component.translatable("message.megusmp_origins.worm.domain_entered")
                        .withStyle(ChatFormatting.LIGHT_PURPLE), true);
                player.playNotifySound(SoundEvents.PORTAL_TRIGGER, SoundSource.PLAYERS, 0.25f, 1.6f);
            }
        }
        guest.seenAt = now;
        guest.stage = stage;
        guest.foe = MediadorAllies.isHarmableFoe(owner, entity)
                && !(entity instanceof ServerPlayer player && CosmicWorm.isForm(player, WormForm.SPATIAL));
        Modifiers.setOrRemove(entity, Attributes.MOVEMENT_SPEED, SLOW_ID,
                !guest.foe || stage < 2 ? 0 : stage >= 4 ? -0.35 : -0.25, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    }

    @SubscribeEvent
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (GUESTS.isEmpty() || event.getEntity().level().isClientSide) {
            return;
        }
        Guest guest = GUESTS.get(event.getEntity().getUUID());
        if (guest == null || !guest.foe || guest.stage < 3) {
            return;
        }
        boolean worm = event.getSource().getEntity() instanceof Player attacker && CosmicWorm.isWorm(attacker);
        if (worm || event.getSource().is(DamageTypeTags.IS_LIGHTNING)) {
            event.setAmount(event.getAmount() * (guest.stage >= 4 ? 1.35f : 1.25f));
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        GLOW.forget(id);
        GUESTS.remove(id);
    }

    // Para os testes e o comando: quem está no alcance dos catalisadores desta dona
    static List<LivingEntity> guestsOf(ServerPlayer owner) {
        return GUESTS.values().stream().filter(guest -> guest.owner.equals(owner.getUUID())).map(guest -> guest.entity).toList();
    }
}
