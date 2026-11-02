package com.drigohhh.drismp.fantasma;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.phantomfantasia.GhostlyComposition;
import com.drigohhh.drismp.registry.fantasma.FantasmaRegistry;
import com.drigohhh.drismp.registry.phantomfantasia.PhantomFantasiaRegistry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

// Forma espectral do Fantasma (a base das duas classes): é o estado normal dele, e só a Possessão (BodyPossession) o
// tira dela, por 1 hora. Na forma espectral:
// - os mobs não o veem (não miram nele) e nada o atinge (só o void e o /kill);
// - os outros jogadores o veem, translúcido (SpectralFormClient), mas não conseguem feri-lo;
// - ele não fere nada (a não ser pela própria Possessão), não quebra nem coloca blocos e não usa itens, mas abre
//   portas, aperta botões, abre fornalha, mesa de trabalho etc. (o clique direito no bloco continua valendo, só o
//   uso do item na mão é bloqueado).
// O estado vem dos atributos sincronizados drismp:fantasma e drismp:possessed, então o cliente sabe o mesmo que o
// servidor (é assim que o cliente também para de quebrar blocos e desenha o jogador translúcido).
// O Phantom Fantasia também tem a marca do Fantasma e usa esta forma como base, com diferenças que nunca valem para o
// Fantasma: ele pega itens e XP do chão, abre o corpo do mod Corpse, e o dano nele fica por conta de
// GhostlyComposition, que pode deixá-lo tangível por um tempo (aí os mobs e os projéteis voltam a alcançá-lo).
@EventBusSubscriber(modid = DriSMP.MODID)
public final class SpectralForm {
    // Mobs nesse raio que estavam mirando nele esquecem o alvo (a cada segundo, e ao voltar para a forma espectral)
    private static final double FORGET_RADIUS = 64;
    private static final int FORGET_INTERVAL_TICKS = 20;

    private SpectralForm() {}

    public static boolean isFantasma(Player player) {
        return player.getAttributeValue(FantasmaRegistry.FANTASMA) > 0;
    }

    public static boolean isPossessing(Player player) {
        return player.getAttributeBaseValue(FantasmaRegistry.POSSESSED) > 0;
    }

    // O Phantom Fantasia num corpo (Poltergeist) também sai da forma espectral, e quem teve o corpo tomado por ele entra
    // nela até recuperá-lo; o Fantasma nunca usa esses atributos
    public static boolean isSpectral(Player player) {
        if (player.getAttributeValue(PhantomFantasiaRegistry.HIJACKED) > 0) {
            return true;
        }
        return isFantasma(player) && !isPossessing(player)
                && player.getAttributeValue(PhantomFantasiaRegistry.BODY) == PhantomFantasiaRegistry.BODY_GHOST;
    }

    // Na forma espectral e fora do alcance de tudo (o Phantom Fantasia tangível pode ser alcançado)
    public static boolean isUntouchable(Player player) {
        return isSpectral(player) && !GhostlyComposition.isTangible(player);
    }

    public static void forgetTargets(ServerPlayer player) {
        for (Mob mob : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(FORGET_RADIUS))) {
            if (mob.getTarget() == player) {
                mob.setTarget(null);
            }
            Brain<?> brain = mob.getBrain();
            if (brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
                    && brain.getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) == player) {
                brain.eraseMemory(MemoryModuleType.ATTACK_TARGET);
            }
        }
    }

    // Quem já estava mirando nele antes de ele virar Fantasma (ou de o corpo explodir) também desiste
    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % FORGET_INTERVAL_TICKS != 0) {
            return;
        }
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            if (isUntouchable(player)) {
                forgetTargets(player);
            }
        }
    }

    // Nada causa dano nele (só o void e o /kill), e ele não causa dano em nada além da Possessão
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        if (event.getEntity() instanceof Player player && isSpectral(player)) {
            if (!GhostlyComposition.isPhantom(player)) {
                event.setCanceled(true);
            }
            return;
        }
        if (event.getSource().getEntity() instanceof Player player && isSpectral(player)
                && !event.getSource().is(BodyPossession.POSSESSION)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onAttack(AttackEntityEvent event) {
        if (isSpectral(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    // Mobs não conseguem mirar em quem não enxergam
    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent event) {
        if (event.getNewAboutToBeSetTarget() instanceof Player player && isUntouchable(player)) {
            event.setCanceled(true);
        }
    }

    // Flechas e outros projéteis atravessam
    @SubscribeEvent
    public static void onProjectileImpact(ProjectileImpactEvent event) {
        if (event.getRayTraceResult() instanceof EntityHitResult hit
                && hit.getEntity() instanceof Player player && isUntouchable(player)) {
            event.setCanceled(true);
        }
    }

    // Cancelado também no cliente: assim ele nem começa a quebrar o bloco (sem as rachaduras)
    @SubscribeEvent
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (isSpectral(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (isSpectral(event.getPlayer())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getEntity() instanceof Player player && isSpectral(player)) {
            event.setCanceled(true);
        }
    }

    // O bloco ainda responde ao clique (porta, botão, alavanca, fornalha, mesa de trabalho...), mas o item na mão não
    // é usado nele (sem colocar blocos, baldes, isqueiro etc.)
    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (isSpectral(event.getEntity())) {
            event.setUseItem(TriState.FALSE);
        }
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (isSpectral(event.getEntity())) {
            event.setCanceled(true);
        }
    }

    // Só o Phantom Fantasia ainda abre o corpo do mod Corpse (para pegar os itens de volta depois de morrer)
    @SubscribeEvent
    public static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (isSpectral(event.getEntity()) && !GhostlyComposition.canOpenCorpse(event.getEntity(), event.getTarget())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (isSpectral(event.getEntity()) && !GhostlyComposition.canOpenCorpse(event.getEntity(), event.getTarget())) {
            event.setCanceled(true);
        }
    }

    // Só o Fantasma: o Phantom Fantasia pega itens e XP normalmente
    @SubscribeEvent
    public static void onItemPickup(ItemEntityPickupEvent.Pre event) {
        if (isSpectral(event.getPlayer()) && !GhostlyComposition.isPhantom(event.getPlayer())) {
            event.setCanPickup(TriState.FALSE);
        }
    }

    @SubscribeEvent
    public static void onXpPickup(PlayerXpEvent.PickupXp event) {
        if (isSpectral(event.getEntity()) && !GhostlyComposition.isPhantom(event.getEntity())) {
            event.setCanceled(true);
        }
    }
}
