package com.drigohhh.megusmporigins.weaponmaster;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.weaponmaster.ThrownWeaponEntity;
import com.drigohhh.megusmporigins.item.weaponmaster.ArsenalWeaponItem;
import com.drigohhh.megusmporigins.item.weaponmaster.OmegaItem;
import com.drigohhh.megusmporigins.mediador.MediadorAllies;
import com.drigohhh.megusmporigins.network.SkillKeyPayload;
import com.drigohhh.megusmporigins.registry.weaponmaster.WeaponMasterRegistry;
import com.drigohhh.megusmporigins.skillclock.KeyPress;
import com.drigohhh.megusmporigins.util.Sweep;
import com.drigohhh.megusmporigins.util.WeaponUpgrades;
import net.minecraft.commands.Commands;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.GrindstoneEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.AnvilRepairEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// Weapon Master: o Blade Domain e o Non-ending Arsenal (as duas teclas do NeoOrigins só rodam /megusmp_origins_blade_domain e
// /megusmp_origins_arsenal_throw) e a passiva A blade's a poor companion for a road trip.
// - Blade Domain: um toque na tecla saca a primeira arma disponível, na ordem de Arsenal (drawNext). Segurar a tecla por
//   0,3s abre um menu de 5 espaços (BladeDomainMenu) com as armas, na mesma ordem: clicar numa arma a saca para a mão;
//   clicar de novo com ela na mão a guarda. Uma arma fora por vez: sacar outra guarda a da mão.
//   Rodízio: cada arma sai uma vez por rodada; quando a quinta sai, a rodada recomeça do zero e as cinco voltam a
//   ficar disponíveis (a quinta também, depois de guardada). Guardada pelo menu, no próprio espaço, sem ter acertado
//   ninguém, a arma volta para o rodízio como se não tivesse saído (storeFromMenu); sacar outra guarda a da mão como
//   usada.
// - A arma só existe na mão: mudar de espaço na hotbar, ir para a outra mão ou para o cursor, abrir um baú ou outro
//   menu, sair do jogo, morrer ou deixar de ser Weapon Master a guarda na hora (o item some; ver ArsenalWeaponItem).
// - Non-ending Arsenal: a tecla arremessa a arma da mão (ThrownWeaponEntity), que volta para o Domain quando o dono a
//   pega do chão ou depois de 20s. Arremessada, ela continua fora do Domain; ao voltar, conta como usada se acertou
//   alguém e volta disponível no rodízio se errou (refund).
// - Efeitos: Viperidae, Igna e Obscura aplicam o efeito delas no golpe e no arremesso (applyHitEffect); a Nereid cura
//   e dá absorção ao ser sacada, uma vez por rodada (NEREID_BLESSED); a Arashi dá Velocidade II e Salto I enquanto está na mão.
//   O golpe em área (todas têm, como as espadas) dá só o dano da varredura em quem está em volta do alvo.
// - Passiva: com qualquer arma na mão, Velocidade I e +1 nível de Afiação (sharpnessBonus).
// - Enquanto o Dull Edge (o 1º Ato, DullEdge) dura, as armas estão nele: sacar, guardar e arremessar ficam travados.
// - Evoluído: na forma do Magnum Opus: Rendezvous (Rendezvous) as armas estão quebradas (shatter): a primeira tecla é o
//   Irreverence and Opposition, a segunda não faz nada (o Vaultbreaker é passivo). No fim elas voltam inteiras (renew).
// - Bigorna e pedra de amolar: com uma arma na mão ao abrir uma delas, a arma pode ir para lá, receber livros de
//   encantamento de espada ou perder os encantamentos (devolvendo XP). O que sai de lá vira aquela arma dali em diante
//   (UPGRADED_WEAPONS, uma versão por arma). Ao fechar, ela volta para o Domain, sem gastar o rodízio se não acertou
//   ninguém (storeFromMenu).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class BladeDomain {
    // Segurando a tecla do Blade Domain por esse tempo, abre o menu; soltando antes, saca a próxima arma
    private static final int HOLD_TICKS = 6;
    private static final float THROW_VELOCITY = 2.5f;
    // Nereid: 2 corações de cura e 5 de absorção por 2 minutos (como a maçã dourada)
    private static final float NEREID_HEAL = 4.0f;
    private static final float NEREID_ABSORPTION = 10.0f;
    private static final int NEREID_ABSORPTION_TICKS = 2 * 60 * 20;
    // Arashi: renovados enquanto ela estiver na mão; somem logo depois de guardar
    private static final int ARASHI_EFFECT_TICKS = 30;
    private static final int ARASHI_RENEW_TICKS = 10;
    // Os efeitos do golpe e do arremesso
    private static final int HIT_EFFECT_TICKS = 3 * 20;
    private static final ResourceLocation SHARPNESS_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "weapon_master_sharpness");
    private static final ResourceLocation SPEED_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "weapon_master_speed");
    private static final double SPEED_BONUS = 0.2;

    // Só no servidor: a arma na mão de cada Weapon Master e as que estão arremessadas
    private static final class Domain {
        @Nullable
        Arsenal drawn;
        final Set<Arsenal> thrown = EnumSet.noneOf(Arsenal.class);
        // A arma da mão já acertou alguém desde que foi sacada (aí guardá-la sempre conta como usada)
        boolean drawnHit;
        // O rodízio de antes de sacar a arma da mão, para desfazer o saque se ela for guardada sem uso: as armas usadas,
        // se o saque fechou a rodada (a quinta arma zera o rodízio) e se a Nereid já tinha abençoado
        int usedBeforeDraw;
        boolean drawClosedRound;
        boolean blessedBeforeDraw;
        // Com uma bigorna ou pedra de amolar aberta: a arma da mão pode estar em qualquer lugar até o menu fechar
        boolean upgrading;
    }

    private static final Map<UUID, Domain> DOMAINS = new HashMap<>();
    // Contagem de apertos de tecla de habilidade no último arremesso (ver WindUp): segurar a tecla não repete
    private static final KeyPress KEY = new KeyPress();
    // O mesmo para a tecla do Blade Domain
    private static final KeyPress DOMAIN_KEY = new KeyPress();
    // Quem está com a tecla do Blade Domain segura, ainda sem saber se é toque ou menu: há quantos ticks
    private static final Map<UUID, Integer> HOLDING = new HashMap<>();

    private BladeDomain() {}

    // Vale nos dois lados: o atributo é sincronizado
    public static boolean isWeaponMaster(Player player) {
        return player.getAttributeValue(WeaponMasterRegistry.WEAPON_MASTER) > 0;
    }

    private static Domain domain(ServerPlayer player) {
        return DOMAINS.computeIfAbsent(player.getUUID(), id -> new Domain());
    }

    // ===== O estado de cada arma =====

    public enum State { AVAILABLE, USED, IN_HAND, THROWN }

    public static State state(ServerPlayer player, Arsenal weapon) {
        Domain domain = domain(player);
        if (domain.drawn == weapon) {
            return State.IN_HAND;
        }
        if (domain.thrown.contains(weapon)) {
            return State.THROWN;
        }
        return (used(player) & weapon.bit()) != 0 ? State.USED : State.AVAILABLE;
    }

    private static int used(ServerPlayer player) {
        return player.getData(WeaponMasterRegistry.USED_WEAPONS);
    }

    // A arma está na mão de quem a sacou, no espaço selecionado (ou em qualquer lugar com a bigorna ou a pedra de amolar
    // aberta): qualquer outra cópia é apagada (ArsenalWeaponItem)
    public static boolean isDrawnHere(ServerPlayer player, Arsenal weapon, ItemStack stack, boolean selected) {
        Domain domain = DOMAINS.get(player.getUUID());
        return domain != null && domain.drawn == weapon && isWeaponMaster(player)
                && (domain.upgrading || (selected && player.getMainHandItem() == stack));
    }

    // A arma como ela está: a que saiu da bigorna ou da pedra de amolar, ou a nova
    static ItemStack createWeapon(ServerPlayer player, Arsenal weapon) {
        return WeaponUpgrades.create(player, WeaponMasterRegistry.UPGRADED_WEAPONS, weapon.id, weapon.item());
    }

    private static boolean isUpgrading(ServerPlayer player) {
        Domain domain = DOMAINS.get(player.getUUID());
        return domain != null && domain.upgrading;
    }

    // ===== Comandos das teclas =====

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("megusmp_origins_blade_domain")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    pressDomain(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
        event.getDispatcher().register(Commands.literal("megusmp_origins_arsenal_throw")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> {
                    throwHeld(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    // ===== A tecla do Blade Domain: toque ou segurar =====

    private static void pressDomain(ServerPlayer player) {
        if (!isWeaponMaster(player) || !DOMAIN_KEY.isFresh(player) || isUpgrading(player)) {
            return;
        }
        if (Rendezvous.isActive(player)) {
            Irreverence.press(player);
            return;
        }
        // Num toque rápido a tecla já chega solta aqui (ver SkillKeyPayload)
        if (SkillKeyPayload.isHeld(player)) {
            HOLDING.put(player.getUUID(), 0);
        } else {
            drawNext(player);
        }
    }

    private static void tickHold(ServerPlayer player) {
        Integer ticks = HOLDING.get(player.getUUID());
        if (ticks == null) {
            return;
        }
        // Morreu, virou espectador ou abriu outro menu no meio: não é toque nem menu
        if (player.isDeadOrDying() || player.isSpectator() || player.containerMenu != player.inventoryMenu) {
            HOLDING.remove(player.getUUID());
        } else if (!SkillKeyPayload.isHeld(player)) {
            HOLDING.remove(player.getUUID());
            drawNext(player);
        } else if (ticks + 1 >= HOLD_TICKS) {
            HOLDING.remove(player.getUUID());
            BladeDomainMenu.open(player);
        } else {
            HOLDING.put(player.getUUID(), ticks + 1);
        }
    }

    // A primeira arma disponível, da esquerda para a direita no menu
    private static void drawNext(ServerPlayer player) {
        if (DullEdge.isCasting(player)) {
            player.displayClientMessage(Component.literal("As armas estão no Dull Edge"), true);
            return;
        }
        for (Arsenal weapon : Arsenal.values()) {
            if (state(player, weapon) == State.AVAILABLE) {
                draw(player, weapon);
                return;
            }
        }
        player.displayClientMessage(Component.literal("Nenhuma outra arma disponível no Blade Domain"), true);
    }

    // ===== Sacar e guardar =====

    // Clique no espaço da arma, no menu: guarda se ela está na mão (sem ter acertado ninguém, ela volta para o rodízio
    // como se não tivesse saído, ver storeUnused), saca se ela está disponível
    static void clicked(ServerPlayer player, Arsenal weapon) {
        if (DullEdge.isCasting(player)) {
            player.displayClientMessage(Component.literal("As armas estão no Dull Edge"), true);
            return;
        }
        switch (state(player, weapon)) {
            case IN_HAND -> storeFromMenu(player, weapon);
            case AVAILABLE -> draw(player, weapon);
            case USED -> player.displayClientMessage(Component.translatable("item.megusmp_origins." + weapon.id)
                    .append(Component.literal(" já foi usada nesta rodada: saque as outras antes")), true);
            case THROWN -> player.displayClientMessage(Component.translatable("item.megusmp_origins." + weapon.id)
                    .append(Component.literal(" foi arremessada: pegue-a de volta")), true);
        }
    }

    private static void draw(ServerPlayer player, Arsenal weapon) {
        Domain domain = domain(player);
        store(player, false);
        Inventory inventory = player.getInventory();
        ItemStack inHand = inventory.getSelected();
        if (!inHand.isEmpty()) {
            // O que estava na mão vai para outro espaço; sem espaço, a arma não sai
            int free = inventory.getFreeSlot();
            if (free < 0) {
                player.displayClientMessage(Component.literal("Abra espaço no inventário para sacar uma arma"), true);
                return;
            }
            inventory.setItem(free, inHand);
        }
        inventory.setItem(inventory.selected, createWeapon(player, weapon));
        domain.drawn = weapon;
        domain.drawnHit = false;
        domain.usedBeforeDraw = used(player);
        domain.blessedBeforeDraw = player.getData(WeaponMasterRegistry.NEREID_BLESSED);
        int used = used(player) | weapon.bit();
        domain.drawClosedRound = used == Arsenal.ALL;
        player.setData(WeaponMasterRegistry.USED_WEAPONS, domain.drawClosedRound ? 0 : used);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.ARMOR_EQUIP_NETHERITE.value(), SoundSource.PLAYERS, 1.0f, 1.2f);
        // A bênção da Nereid vem uma vez por rodada (sacar e guardar sem uso não a repete)
        if (weapon == Arsenal.NEREID && !domain.blessedBeforeDraw) {
            nereidBlessing(player);
            player.setData(WeaponMasterRegistry.NEREID_BLESSED, true);
        }
        // A rodada fechou: a próxima começa sem a bênção
        if (domain.drawClosedRound) {
            player.setData(WeaponMasterRegistry.NEREID_BLESSED, false);
        }
    }

    // Guardada pelo menu, clicando no próprio espaço dela. Se ela não acertou ninguém desde que saiu, volta para o
    // rodízio como se não tivesse sido sacada (o saque errado tem volta); se acertou, conta como usada, como sempre.
    // Sacar outra arma guarda a da mão como usada (draw), igual a antes.
    private static void storeFromMenu(ServerPlayer player, Arsenal weapon) {
        Domain domain = domain(player);
        boolean unused = !domain.drawnHit;
        store(player, true);
        if (!unused) {
            return;
        }
        if (domain.drawClosedRound) {
            // O saque tinha fechado a rodada: ela volta a ser a de antes, sem esta arma
            player.setData(WeaponMasterRegistry.USED_WEAPONS, domain.usedBeforeDraw & ~weapon.bit());
            player.setData(WeaponMasterRegistry.NEREID_BLESSED, domain.blessedBeforeDraw || weapon == Arsenal.NEREID);
            domain.drawClosedRound = false;
        } else {
            player.setData(WeaponMasterRegistry.USED_WEAPONS, used(player) & ~weapon.bit());
        }
        player.displayClientMessage(Component.translatable("item.megusmp_origins." + weapon.id)
                .append(Component.literal(" guardada sem uso: continua disponível")), true);
    }

    // Guarda a arma da mão (se houver): o item some de onde estiver
    static void store(ServerPlayer player, boolean sound) {
        Domain domain = DOMAINS.get(player.getUUID());
        if (domain == null || domain.drawn == null) {
            return;
        }
        if (domain.upgrading) {
            // Saindo da bigorna ou da pedra de amolar: a arma que estiver com ele (a que saiu de lá) vira a dele
            domain.upgrading = false;
            adoptFromInventory(player);
        }
        removeCopies(player, domain.drawn);
        domain.drawn = null;
        if (sound) {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.ARMOR_EQUIP_GENERIC.value(), SoundSource.PLAYERS, 0.8f, 1.4f);
        }
    }

    private static void removeCopies(ServerPlayer player, Arsenal weapon) {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (inventory.getItem(i).getItem() instanceof ArsenalWeaponItem item && item.weapon() == weapon) {
                inventory.setItem(i, ItemStack.EMPTY);
            }
        }
        if (player.containerMenu.getCarried().getItem() instanceof ArsenalWeaponItem item && item.weapon() == weapon) {
            player.containerMenu.setCarried(ItemStack.EMPTY);
        }
    }

    private static void nereidBlessing(ServerPlayer player) {
        player.heal(NEREID_HEAL);
        float absorption = player.getAbsorptionAmount();
        // O efeito vanilla abre espaço para a absorção (o atributo de absorção máxima); a quantidade é acertada depois
        player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, NEREID_ABSORPTION_TICKS, 2));
        player.setAbsorptionAmount(Math.max(absorption, NEREID_ABSORPTION));
    }

    // ===== A forma do Magnum Opus: Rendezvous =====

    // Todas as armas se quebram: a da mão some e as arremessadas também (ThrownWeaponEntity)
    static void shatter(ServerPlayer player) {
        store(player, false);
        HOLDING.remove(player.getUUID());
        domain(player).thrown.clear();
    }

    // Refeitas no fim da forma: uma rodada nova, com as cinco
    static void renew(ServerPlayer player) {
        player.setData(WeaponMasterRegistry.USED_WEAPONS, 0);
        player.setData(WeaponMasterRegistry.NEREID_BLESSED, false);
    }

    // ===== Arremessar =====

    private static void throwHeld(ServerPlayer player) {
        if (!isWeaponMaster(player) || !KEY.isFresh(player) || isUpgrading(player)) {
            return;
        }
        if (Rendezvous.isActive(player)) {
            if (Rendezvous.hasRisen(player)) {
                player.displayClientMessage(Component.literal("Vaultbreaker é passiva: acerte golpes com a Ômega"), true);
            }
            return;
        }
        if (DullEdge.isCasting(player)) {
            player.displayClientMessage(Component.literal("As armas estão no Dull Edge"), true);
            return;
        }
        Domain domain = domain(player);
        Arsenal weapon = domain.drawn;
        if (weapon == null || !(player.getMainHandItem().getItem() instanceof ArsenalWeaponItem)) {
            player.displayClientMessage(Component.literal("Saque uma arma do Blade Domain para arremessar"), true);
            return;
        }
        ItemStack stack = player.getMainHandItem().copy();
        removeCopies(player, weapon);
        domain.drawn = null;
        domain.thrown.add(weapon);
        ThrownWeaponEntity thrown = new ThrownWeaponEntity(player.serverLevel(), player, weapon, stack);
        thrown.shootFromRotation(player, player.getXRot(), player.getYRot(), 0.0f, THROW_VELOCITY, 1.0f);
        player.serverLevel().addFreshEntity(thrown);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, 1.0f, 0.9f);
    }

    // A arma arremessada voltou (pega pelo dono, tempo esgotado ou sumiu do mundo)
    public static void returnThrown(UUID owner, Arsenal weapon) {
        Domain domain = DOMAINS.get(owner);
        if (domain != null) {
            domain.thrown.remove(weapon);
        }
    }

    // O arremesso errou: a arma volta disponível no rodízio
    public static void refund(ServerPlayer player, Arsenal weapon) {
        player.setData(WeaponMasterRegistry.USED_WEAPONS, used(player) & ~weapon.bit());
        // Se a arma da mão for guardada sem uso e desfizer o fechamento de uma rodada, esta continua disponível
        Domain domain = DOMAINS.get(player.getUUID());
        if (domain != null) {
            domain.usedBeforeDraw &= ~weapon.bit();
        }
    }

    public static boolean isThrown(UUID owner, Arsenal weapon) {
        Domain domain = DOMAINS.get(owner);
        return domain != null && domain.thrown.contains(weapon);
    }

    // ===== Efeitos =====

    // Viperidae, Igna e Obscura no golpe e no arremesso; Arashi e Nereid não têm efeito em quem é atingido
    public static void applyHitEffect(Arsenal weapon, LivingEntity target) {
        switch (weapon) {
            case VIPERIDAE -> target.addEffect(new MobEffectInstance(MobEffects.POISON, HIT_EFFECT_TICKS, 1));
            case IGNA -> target.igniteForSeconds(HIT_EFFECT_TICKS / 20.0f);
            case OBSCURA -> {
                target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, HIT_EFFECT_TICKS, 0));
                if (target instanceof ServerPlayer player) {
                    player.playNotifySound(SoundEvents.AMBIENT_CAVE.value(), SoundSource.AMBIENT, 1.0f, 1.0f);
                }
            }
            default -> {
            }
        }
    }

    // O golpe corpo a corpo com uma das armas na mão
    @SubscribeEvent
    public static void onDamage(LivingDamageEvent.Post event) {
        DamageSource source = event.getSource();
        if (source.is(DamageTypes.PLAYER_ATTACK) && source.getDirectEntity() instanceof ServerPlayer player
                && player.getMainHandItem().getItem() instanceof ArsenalWeaponItem item && event.getNewDamage() > 0) {
            // Os aliados, e quem só foi pego pelo golpe em área, levam só o dano, sem o efeito da arma
            if (!MediadorAllies.isAlly(player, event.getEntity()) && !Sweep.isSwept(player, event.getEntity(), source)) {
                applyHitEffect(item.weapon(), event.getEntity());
            }
            // Acertou alguém: guardar esta arma agora conta como usada
            Domain domain = DOMAINS.get(player.getUUID());
            if (domain != null && domain.drawn == item.weapon()) {
                domain.drawnHit = true;
            }
        }
    }

    // ===== A cada tick =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!isWeaponMaster(player)) {
            HOLDING.remove(player.getUUID());
            if (DOMAINS.containsKey(player.getUUID())) {
                store(player, false);
                DOMAINS.remove(player.getUUID());
            }
            removeModifier(player);
            return;
        }
        tickHold(player);
        Domain domain = domain(player);
        if (domain.upgrading && domain.drawn != null) {
            if (WeaponUpgrades.isUpgradeMenu(player.containerMenu)) {
                adoptFromInventory(player);
            } else {
                // O menu fechou sem o evento (desconexão do menu, por exemplo)
                storeFromMenu(player, domain.drawn);
            }
        } else if (domain.drawn != null && !(player.getMainHandItem().getItem() instanceof ArsenalWeaponItem item && item.weapon() == domain.drawn)) {
            // A arma saiu da mão (outro espaço, outra mão, cursor...): volta para o Domain
            store(player, false);
        }
        if (domain.drawn == Arsenal.ARASHI && player.tickCount % ARASHI_RENEW_TICKS == 0) {
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, ARASHI_EFFECT_TICKS, 1, true, false, true));
            player.addEffect(new MobEffectInstance(MobEffects.JUMP, ARASHI_EFFECT_TICKS, 0, true, false, true));
        }
        sharpnessBonus(player);
    }

    // Com qualquer arma na mão (espadas, machados, tridente, maça e as do Arsenal): Velocidade I (os mesmos +20% do efeito,
    // sem o ícone) e +1 nível de Afiação, o dano a mais que esse nível daria (1 sem Afiação, 0,5 a cada nível depois disso)
    private static void sharpnessBonus(ServerPlayer player) {
        ItemStack held = player.getMainHandItem();
        boolean weapon = held.is(ItemTags.SHARP_WEAPON_ENCHANTABLE) || held.getItem() instanceof TridentItem
                || held.getItem() instanceof MaceItem || held.getItem() instanceof ArsenalWeaponItem
                || held.getItem() instanceof OmegaItem;
        if (!weapon) {
            removeModifier(player);
            return;
        }
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && speed.getModifier(SPEED_ID) == null) {
            speed.addTransientModifier(new AttributeModifier(SPEED_ID, SPEED_BONUS, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
        Holder<Enchantment> sharpness = player.level().registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolder(Enchantments.SHARPNESS).orElse(null);
        int level = sharpness == null ? 0 : held.getEnchantmentLevel(sharpness);
        double bonus = level == 0 ? 1.0 : 0.5;
        AttributeInstance instance = player.getAttribute(Attributes.ATTACK_DAMAGE);
        if (instance == null) {
            return;
        }
        AttributeModifier current = instance.getModifier(SHARPNESS_ID);
        if (current == null || current.amount() != bonus) {
            instance.addOrUpdateTransientModifier(new AttributeModifier(SHARPNESS_ID, bonus, AttributeModifier.Operation.ADD_VALUE));
        }
    }

    private static void removeModifier(ServerPlayer player) {
        AttributeInstance instance = player.getAttribute(Attributes.ATTACK_DAMAGE);
        if (instance != null && instance.getModifier(SHARPNESS_ID) != null) {
            instance.removeModifier(SHARPNESS_ID);
        }
        AttributeInstance speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null && speed.getModifier(SPEED_ID) != null) {
            speed.removeModifier(SPEED_ID);
        }
    }

    // ===== O que guarda a arma =====

    // Qualquer menu que não seja o inventário dele nem o próprio Blade Domain: a arma não pode ir parar num baú. A bigorna
    // e a pedra de amolar podem recebê-la
    @SubscribeEvent
    public static void onContainerOpen(PlayerContainerEvent.Open event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || event.getContainer() instanceof InventoryMenu
                || event.getContainer() instanceof BladeDomainMenu) {
            return;
        }
        Domain domain = DOMAINS.get(player.getUUID());
        if (domain != null && domain.drawn != null && WeaponUpgrades.isUpgradeMenu(event.getContainer())) {
            domain.upgrading = true;
        } else {
            store(player, false);
        }
    }

    // ===== Bigorna e pedra de amolar =====

    // O menu já devolveu o que estava nele (para o inventário ou para o chão): a arma volta para o Domain
    @SubscribeEvent
    public static void onContainerClose(PlayerContainerEvent.Close event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Domain domain = DOMAINS.get(player.getUUID());
            if (domain != null && domain.upgrading && domain.drawn != null) {
                storeFromMenu(player, domain.drawn);
            }
        }
    }

    // O resultado da bigorna (com os livros) vira aquela arma dali em diante
    @SubscribeEvent
    public static void onAnvilRepair(AnvilRepairEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && isWeaponMaster(player)) {
            saveWeapon(player, event.getOutput());
        }
    }

    // Pegou o resultado da pedra de amolar: a arma já fica sem os encantamentos aqui, junto com o XP (ver WeaponUpgrades).
    // LOWEST: depois dos mods que cancelam o evento
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onGrindstoneTake(GrindstoneEvent.OnTakeItem event) {
        if (!(event.getPlayer() instanceof ServerPlayer player) || !isWeaponMaster(player)) {
            return;
        }
        ItemStack input = event.getTopItem().getItem() instanceof ArsenalWeaponItem ? event.getTopItem() : event.getBottomItem();
        if (input.getItem() instanceof ArsenalWeaponItem) {
            saveWeapon(player, WeaponUpgrades.disenchanted(input));
        }
    }

    // Com o menu aberto e ao fechá-lo (o evento da bigorna não traz o resultado pego com shift+clique): a arma que
    // estiver no inventário ou no cursor é a que ele quer manter
    private static void adoptFromInventory(ServerPlayer player) {
        if (isWeaponMaster(player)) {
            saveWeapon(player, WeaponUpgrades.findInInventory(player, stack -> stack.getItem() instanceof ArsenalWeaponItem));
        }
    }

    private static void saveWeapon(ServerPlayer player, ItemStack stack) {
        if (stack.getItem() instanceof ArsenalWeaponItem item) {
            WeaponUpgrades.save(player, WeaponMasterRegistry.UPGRADED_WEAPONS, item.weapon().id, stack);
        }
    }

    // Na morte ela não cai (nem vai para o corpo do Corpse): HIGHEST, antes dos outros mods pegarem os drops
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDrops(LivingDropsEvent event) {
        event.getDrops().removeIf(drop -> drop.getItem().getItem() instanceof ArsenalWeaponItem);
        if (event.getEntity() instanceof ServerPlayer player) {
            Domain domain = DOMAINS.get(player.getUUID());
            if (domain != null) {
                domain.drawn = null;
                domain.upgrading = false;
            }
        }
    }

    // Sai do jogo com ela guardada; as arremessadas voltam sozinhas (ThrownWeaponEntity some sem o dono)
    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            store(player, false);
            DOMAINS.remove(player.getUUID());
            HOLDING.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        DOMAINS.clear();
        HOLDING.clear();
    }
}
