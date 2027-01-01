package com.drigohhh.megusmporigins.phantomfantasia;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.compat.IronsSpellbooksCompat;
import com.drigohhh.megusmporigins.compat.PlayerReviveCompat;
import com.drigohhh.megusmporigins.fragmentado.Arayashiki;
import com.drigohhh.megusmporigins.fragmentado.SpectralForm;
import com.drigohhh.megusmporigins.registry.fragmentado.FragmentadoRegistry;
import com.drigohhh.megusmporigins.registry.phantomfantasia.PhantomFantasiaRegistry;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Composição Fantasmagórica (passiva do Phantom Fantasia e do Fragmentado, igual nas duas). Ele usa a forma espectral do Fragmentado (SpectralForm: os mobs
// não o veem, nada o atinge, translúcido, tela desbotada, sem atacar, quebrar, colocar blocos nem usar itens, mas com o
// clique direito nos blocos), com as diferenças daqui:
// - pega itens e XP do chão, e não veste armaduras: o que estiver vestido na forma fantasmagórica volta ao inventário;
// - a fome fica sempre cheia e sem saturação, e ele cai devagar o tempo todo (Queda Lenta sem ícone);
// - não pega fogo de forma nenhuma, em qualquer forma (nem chamas, nem o dano de queimar ou de estar no fogo);
// - flutua com o voo vanilla (dois toques no espaço, liberado pelo atributo neoforge:creative_flight) por até 10s, no
//   máximo 10 blocos acima do chão (o limite fica no cliente, GhostFlightClient). Acabam os 10s, ele pousa ou para de
//   voar: só flutua de novo 2s depois. Um golpe com Julgamento corta o voo por 10s a partir do golpe. Num corpo de mob
//   que voa (Poltergeist.inFlyingBody), ele voa do mesmo jeito;
// - a vida dele é a do espírito (atributo megusmp_origins:spirit_health, barra azul em SpiritBarHud), não os corações vanilla,
//   que ficam sempre cheios na forma fantasmagórica. Só um golpe com uma arma com Julgamento o atinge: ele fica tangível
//   por 5s (renovados a cada golpe), e nesse tempo qualquer dano e os mobs o alcançam (SpectralForm.isUntouchable),
//   sempre na barra do espírito, e ele não flutua. Num corpo, o Julgamento fere o corpo (normal) e o espírito igual,
//   os dois protegidos pela armadura que o corpo veste e pelo efeito Resistência.
// - depois de 10s sem dano no espírito, ele recupera meio coração a cada 5s. Zerado, ele morre de verdade e direto,
//   sem passar pelo estado de caído do PlayerRevive (ver spiritDeath).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class GhostlyComposition {
    public static final ResourceKey<DamageType> SPIRIT_DEATH =
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "spirit_death"));
    // O corpo do mod Corpse
    private static final ResourceLocation CORPSE = ResourceLocation.fromNamespaceAndPath("corpse", "corpse");

    private static final double MAX_SPIRIT = PhantomFantasiaRegistry.MAX_SPIRIT_HEALTH;
    private static final int TANGIBLE_TICKS = 5 * 20;
    // A invencibilidade vanilla depois de um dano (LivingEntity.hurt)
    private static final int INVULNERABLE_TICKS = 20;
    private static final int REGEN_DELAY_TICKS = 10 * 20;
    private static final int REGEN_INTERVAL_TICKS = 5 * 20;
    private static final double REGEN_AMOUNT = 1.0;
    private static final int FLIGHT_TICKS = 10 * 20;
    private static final int FLIGHT_COOLDOWN_TICKS = 2 * 20;
    private static final int SMITE_NO_FLIGHT_TICKS = 10 * 20;
    public static final double MAX_FLIGHT_HEIGHT = 10.0;
    // A Queda Lenta é renovada antes de acabar
    private static final int SLOW_FALLING_TICKS = 40;
    private static final int SLOW_FALLING_RENEW_TICKS = 20;

    private static final ResourceLocation TANGIBLE_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "phantom_tangible");
    private static final ResourceLocation FLIGHT_ID = ResourceLocation.fromNamespaceAndPath(MeguSMPOrigins.MODID, "phantom_ghost_flight");

    private static final class Flight {
        int usedTicks;
        long cooldownUntil;
        boolean wasFlying;
    }

    // Só no servidor
    private static final Map<UUID, Long> TANGIBLE_UNTIL = new HashMap<>();
    private static final Map<UUID, Long> LAST_SPIRIT_DAMAGE = new HashMap<>();
    // O último dano no espírito dentro da invencibilidade (o lastHurt vanilla, que é protegido)
    private static final Map<UUID, Float> LAST_SPIRIT_HIT = new HashMap<>();
    // Quando começou a invencibilidade do espírito (gameTime do último dano que passou inteiro)
    private static final Map<UUID, Long> SPIRIT_HIT_AT = new HashMap<>();
    private static final Map<UUID, Flight> FLIGHT = new HashMap<>();
    // Espíritos zerados neste tick (dono → quem deu o golpe): morrem no fim do tick, fora do evento de dano
    private static final Map<UUID, Entity> DYING = new HashMap<>();

    private GhostlyComposition() {}

    // Valem nos dois lados: os atributos são sincronizados. A marca vem desta passiva, que o Fragmentado também tem
    // (as duas origens são iguais, menos a skill 2 do Phantom Fantasia)
    public static boolean isPhantom(Player player) {
        return player.getAttributeValue(PhantomFantasiaRegistry.PHANTOM_FANTASIA) > 0;
    }

    // A forma fantasmagórica: o Phantom Fantasia fora de um corpo
    public static boolean isGhost(Player player) {
        return isPhantom(player) && SpectralForm.isSpectral(player);
    }

    public static boolean isTangible(Player player) {
        return player.getAttributeValue(PhantomFantasiaRegistry.TANGIBLE) > 0;
    }

    // Na forma fantasmagórica ele não mexe em entidades, mas ainda abre o corpo do mod Corpse, que guarda os itens dele
    // depois de morrer (reconhecido pelo nome da entidade, sem depender do mod). Quem teve o corpo tomado pelo
    // Poltergeist não é Phantom Fantasia, então continua sem abrir nada.
    public static boolean canOpenCorpse(Player player, Entity target) {
        return isPhantom(player) && CORPSE.equals(BuiltInRegistries.ENTITY_TYPE.getKey(target.getType()));
    }

    public static double spirit(Player player) {
        return player.getAttributeBaseValue(PhantomFantasiaRegistry.SPIRIT_HEALTH);
    }

    private static void setSpirit(Player player, double value) {
        AttributeInstance instance = player.getAttribute(PhantomFantasiaRegistry.SPIRIT_HEALTH);
        if (instance != null) {
            instance.setBaseValue(Math.clamp(value, 0.0, MAX_SPIRIT));
        }
    }

    // ===== Dano =====

    // HIGH, como a forma espectral (que deixa o Phantom Fantasia por conta daqui)
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !isPhantom(player)) {
            return;
        }
        DamageSource source = event.getSource();
        // Com o espírito zerado (a morte de verdade a caminho) nada mais é segurado
        if (spirit(player) <= 0) {
            return;
        }
        boolean smite = isSmite(player, source);
        // A Evasão ou o Manto Abissal do Iron's Spellbooks vão esquivar o golpe (mais tarde, no mesmo evento): ele não
        // acerta nem o corpo nem o espírito. Na forma fantasmagórica, o golpe que atravessaria o espírito intangível
        // de qualquer jogo continua só atravessando (sem gastar a esquiva)
        boolean intangibleMiss = isGhost(player) && !smite && !isTangible(player)
                && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
        if (!intangibleMiss && IronsSpellbooksCompat.wouldEvade(player, source)) {
            return;
        }
        if (isGhost(player)) {
            // Na forma fantasmagórica os corações vanilla não contam: o que acerta vai para o espírito
            event.setCanceled(true);
            if (intangibleMiss) {
                return;
            }
            if (smite) {
                makeTangible(player, "O Julgamento te tornou tangível!");
            }
            hurtSpirit(player, source, afterInvulnerability(player, source, event.getAmount()));
        } else if (smite && Arayashiki.isUnsheathed(player)) {
            // A Arayashiki desembainhada (Fragmentado Evoluído): o Julgamento não fere o espírito, mas apaga um pouco dele
            // (soma Muga, 1 por nível)
            Arayashiki.onSmiteHit(player, smiteLevel(player, source));
        } else if (smite) {
            // Num corpo: o corpo leva o golpe normalmente e o espírito, o mesmo tanto depois da armadura e da
            // Resistência do corpo (com a invencibilidade dele)
            hurtSpirit(player, source, afterInvulnerability(player, source, afterBodyArmor(player, source, event.getAmount())));
        }
    }

    // A proteção do corpo protege o espírito também: os pontos de armadura e a resistência dela, o efeito Resistência
    // e os encantamentos de Proteção das peças, com as mesmas contas e na mesma ordem do vanilla
    // (LivingEntity.getDamageAfterArmorAbsorb e getDamageAfterMagicAbsorb; o valor deste evento vem antes delas)
    private static float afterBodyArmor(ServerPlayer player, DamageSource source, float amount) {
        if (amount <= 0) {
            return amount;
        }
        float reduced = amount;
        if (!source.is(DamageTypeTags.BYPASSES_ARMOR)) {
            reduced = CombatRules.getDamageAfterAbsorb(player, reduced, source, player.getArmorValue(),
                    (float) player.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
        }
        MobEffectInstance resistance = player.getEffect(MobEffects.DAMAGE_RESISTANCE);
        if (resistance != null && !source.is(DamageTypeTags.BYPASSES_RESISTANCE)) {
            // 20% a menos por nível, como no vanilla
            int blocked = (resistance.getAmplifier() + 1) * 5;
            reduced = Math.max(reduced * (25 - blocked) / 25.0f, 0.0f);
        }
        if (reduced > 0 && !source.is(DamageTypeTags.BYPASSES_ENCHANTMENTS)) {
            float protection = EnchantmentHelper.getDamageProtection(player.serverLevel(), player, source);
            if (protection > 0) {
                reduced = CombatRules.getDamageAfterMagicAbsorb(reduced, protection);
            }
        }
        return reduced;
    }

    // A invencibilidade de meio segundo depois de um dano no espírito, como a vanilla. Na forma fantasmagórica o dano
    // vanilla é cancelado, então o vanilla nunca a dava, e o que bate a cada tick (o bloco de magma, o cacto, o void)
    // tirava do espírito a cada tick. Dentro dela, só passa a diferença de um golpe mais forte que o último; o que tem
    // minecraft:bypasses_cooldown passa sempre. Devolve o quanto vai para o espírito.
    // O relógio é só do espírito (SPIRIT_HIT_AT), não o invulnerableTime vanilla: outros mods do modpack (magias,
    // afixos) zeram o invulnerableTime de quem acertam, e com isso o espírito ficava sem invencibilidade nenhuma. E num
    // corpo o invulnerableTime é o do corpo, que o vanilla confere depois deste evento.
    private static float afterInvulnerability(ServerPlayer player, DamageSource source, float amount) {
        if (source.is(DamageTypeTags.BYPASSES_COOLDOWN)) {
            return amount;
        }
        UUID id = player.getUUID();
        long now = player.level().getGameTime();
        Long hitAt = SPIRIT_HIT_AT.get(id);
        if (hitAt != null && now >= hitAt && now - hitAt < INVULNERABLE_TICKS / 2) {
            float last = LAST_SPIRIT_HIT.getOrDefault(id, 0.0f);
            if (amount <= last) {
                return 0.0f;
            }
            LAST_SPIRIT_HIT.put(id, amount);
            return amount - last;
        }
        SPIRIT_HIT_AT.put(id, now);
        LAST_SPIRIT_HIT.put(id, amount);
        return amount;
    }

    // O nível do Julgamento da arma do golpe (0 = sem)
    private static int smiteLevel(ServerPlayer player, DamageSource source) {
        ItemStack weapon = source.getWeaponItem();
        if (weapon == null || weapon.isEmpty()) {
            return 0;
        }
        return player.level().registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolder(Enchantments.SMITE)
                .map(weapon::getEnchantmentLevel).orElse(0);
    }

    // Uma arma com Julgamento (de jogador ou de mob)
    private static boolean isSmite(ServerPlayer player, DamageSource source) {
        ItemStack weapon = source.getWeaponItem();
        if (weapon == null || weapon.isEmpty()) {
            return false;
        }
        Holder<Enchantment> smite = player.level().registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolder(Enchantments.SMITE).orElse(null);
        return smite != null && weapon.getEnchantmentLevel(smite) > 0;
    }

    // O espírito desestabilizado (o Poltergeist que perdeu a disputa): as mesmas regras do Julgamento
    public static void destabilize(ServerPlayer player) {
        makeTangible(player, "Seu espírito ficou tangível!");
    }

    private static void makeTangible(ServerPlayer player, String message) {
        boolean was = isTangible(player);
        long now = player.level().getGameTime();
        TANGIBLE_UNTIL.put(player.getUUID(), now + TANGIBLE_TICKS);
        setTangible(player, true);
        // Sem flutuar por 10s a partir do golpe (os 5s tangível e mais 5s)
        Flight flight = FLIGHT.computeIfAbsent(player.getUUID(), id -> new Flight());
        flight.cooldownUntil = Math.max(flight.cooldownUntil, now + SMITE_NO_FLIGHT_TICKS);
        if (!was) {
            player.displayClientMessage(Component.literal(message), true);
        }
    }

    // Tangível enquanto algo o segura assim (o Mindless Dungeon conjurando): renovado a cada tick por quem segura, sem
    // mensagem e sem flutuar até 2s depois de soltar
    static void holdTangible(ServerPlayer player) {
        long now = player.level().getGameTime();
        TANGIBLE_UNTIL.merge(player.getUUID(), now + 2, Math::max);
        setTangible(player, true);
        Flight flight = FLIGHT.computeIfAbsent(player.getUUID(), id -> new Flight());
        flight.cooldownUntil = Math.max(flight.cooldownUntil, now + FLIGHT_COOLDOWN_TICKS);
    }

    private static void setTangible(ServerPlayer player, boolean tangible) {
        AttributeInstance instance = player.getAttribute(PhantomFantasiaRegistry.TANGIBLE);
        if (instance == null || (instance.getModifier(TANGIBLE_ID) != null) == tangible) {
            return;
        }
        if (tangible) {
            instance.addOrUpdateTransientModifier(new AttributeModifier(TANGIBLE_ID, 1.0, AttributeModifier.Operation.ADD_VALUE));
        } else {
            instance.removeModifier(TANGIBLE_ID);
        }
    }

    private static void hurtSpirit(ServerPlayer player, DamageSource source, float amount) {
        if (amount <= 0) {
            return;
        }
        double left = spirit(player) - amount;
        setSpirit(player, left);
        LAST_SPIRIT_DAMAGE.put(player.getUUID(), player.level().getGameTime());
        // O tranco e o som de quem levou dano, mesmo com o dano vanilla cancelado
        player.serverLevel().broadcastDamageEvent(player, source);
        if (left <= 0) {
            DYING.put(player.getUUID(), source.getEntity());
        }
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (DYING.isEmpty()) {
            return;
        }
        for (Map.Entry<UUID, Entity> dying : List.copyOf(DYING.entrySet())) {
            ServerPlayer player = event.getServer().getPlayerList().getPlayer(dying.getKey());
            if (player != null && player.isAlive()) {
                player.hurt(spiritDeath(player, dying.getValue()), Float.MAX_VALUE);
            }
        }
        DYING.clear();
    }

    // Apagado (a Muga da Arayashiki chegou a 100 em combate): o espírito zera e ele morre de verdade, com a mensagem de
    // apagado (e o último adversário, se houver). Pelo tipo de dano do PlayerRevive quando ele está instalado, como a
    // morte do espírito
    public static void erase(ServerPlayer player) {
        setSpirit(player, 0.0);
        Registry<DamageType> types = player.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE);
        Holder<DamageType> type = PlayerReviveCompat.bledToDeath(player.level())
                .<Holder<DamageType>>map(holder -> holder)
                .orElseGet(() -> types.getHolderOrThrow(FragmentadoRegistry.ERASED));
        LivingEntity opponent = player.getKillCredit();
        player.hurt(new DamageSource(type, opponent) {
            @Override
            public Component getLocalizedDeathMessage(LivingEntity killed) {
                Entity attacker = getEntity();
                return attacker != null
                        ? Component.translatable("death.attack.megusmp_origins.erased.player", killed.getDisplayName(), attacker.getDisplayName())
                        : Component.translatable("death.attack.megusmp_origins.erased", killed.getDisplayName());
            }
        }, Float.MAX_VALUE);
    }

    // A morte de verdade. O PlayerRevive sempre deixa morrer de vez (sem ficar caído nem deixar corpo) quem morre pelo
    // tipo de dano dele: com ele instalado, a morte do espírito usa esse tipo, sem config nenhuma, mas com a nossa
    // mensagem de morte. Sem ele, usa o nosso megusmp_origins:spirit_death.
    private static DamageSource spiritDeath(ServerPlayer player, @Nullable Entity killer) {
        Registry<DamageType> types = player.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE);
        Holder<DamageType> type = PlayerReviveCompat.bledToDeath(player.level())
                .<Holder<DamageType>>map(holder -> holder)
                .orElseGet(() -> types.getHolderOrThrow(SPIRIT_DEATH));
        return new DamageSource(type, killer) {
            @Override
            public Component getLocalizedDeathMessage(LivingEntity killed) {
                Entity attacker = getEntity();
                return attacker != null
                        ? Component.translatable("death.attack.megusmp_origins.spirit_death.player", killed.getDisplayName(), attacker.getDisplayName())
                        : Component.translatable("death.attack.megusmp_origins.spirit_death", killed.getDisplayName());
            }
        };
    }

    // ===== Fogo =====

    // Não pega fogo de forma nenhuma, em qualquer forma: sem o dano de queimar nem o de estar no fogo (a lava, o
    // espinho, o resto continuam como antes)
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onFireDamage(LivingIncomingDamageEvent event) {
        DamageSource source = event.getSource();
        if (event.getEntity() instanceof Player player && isPhantom(player)
                && (source.is(DamageTypes.ON_FIRE) || source.is(DamageTypes.IN_FIRE) || source.is(DamageTypes.CAMPFIRE))) {
            event.setCanceled(true);
        }
    }

    // E sem chamas no corpo nem a animação de quem está queimando, como no Pinóquio (RustingBody). Vale nos dois lados:
    // na lava o cliente também acende o fogo por conta própria, a cada tick.
    @SubscribeEvent
    public static void onFireTick(PlayerTickEvent.Post event) {
        Player player = event.getEntity();
        if (player.getRemainingFireTicks() > 0 && isPhantom(player)) {
            player.clearFire();
            if (!player.level().isClientSide) {
                player.setSharedFlagOnFire(false);
            }
        }
    }

    // ===== A cada tick =====

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!isPhantom(player)) {
            stopFlight(player);
            return;
        }
        long now = player.level().getGameTime();
        Long tangibleUntil = TANGIBLE_UNTIL.get(player.getUUID());
        boolean tangible = tangibleUntil != null && tangibleUntil > now;
        if (!tangible && tangibleUntil != null) {
            TANGIBLE_UNTIL.remove(player.getUUID());
        }
        setTangible(player, tangible);
        regenerate(player, now);

        if (!isGhost(player)) {
            // Num corpo de mob que voa (Poltergeist), o voo segue as mesmas regras; em qualquer outro corpo, sem voo
            if (Poltergeist.inFlyingBody(player)) {
                tickFlight(player, now);
            } else {
                stopFlight(player);
            }
            return;
        }
        FoodData food = player.getFoodData();
        food.setFoodLevel(20);
        food.setSaturation(0.0f);
        // Os corações vanilla ficam cheios, menos com o espírito zerado (aí eles não são mais segurados)
        if (spirit(player) > 0 && player.getHealth() < player.getMaxHealth()) {
            player.setHealth(player.getMaxHealth());
        }
        takeOffArmor(player);
        MobEffectInstance slowFalling = player.getEffect(MobEffects.SLOW_FALLING);
        if (slowFalling == null || slowFalling.getDuration() < SLOW_FALLING_RENEW_TICKS) {
            player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, SLOW_FALLING_TICKS, 0, true, false, false));
        }
        tickFlight(player, now);
    }

    private static void regenerate(ServerPlayer player, long now) {
        double spirit = spirit(player);
        Long last = LAST_SPIRIT_DAMAGE.get(player.getUUID());
        if (spirit < MAX_SPIRIT && (last == null || now - last >= REGEN_DELAY_TICKS) && now % REGEN_INTERVAL_TICKS == 0) {
            setSpirit(player, spirit + REGEN_AMOUNT);
        }
    }

    private static void takeOffArmor(ServerPlayer player) {
        boolean tookOff = false;
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (slot.getType() != EquipmentSlot.Type.HUMANOID_ARMOR) {
                continue;
            }
            ItemStack worn = player.getItemBySlot(slot);
            if (!worn.isEmpty()) {
                player.setItemSlot(slot, ItemStack.EMPTY);
                if (!player.getInventory().add(worn)) {
                    player.drop(worn, false);
                }
                tookOff = true;
            }
        }
        if (tookOff) {
            player.displayClientMessage(Component.literal("Um fantasma não consegue vestir armaduras"), true);
        }
    }

    // ===== Flutuar =====

    private static void tickFlight(ServerPlayer player, long now) {
        // No criativo e no espectador, quem manda no voo é o modo de jogo
        if (player.isCreative() || player.isSpectator()) {
            return;
        }
        Flight flight = FLIGHT.computeIfAbsent(player.getUUID(), id -> new Flight());
        Abilities abilities = player.getAbilities();
        if (abilities.flying) {
            flight.usedTicks++;
            flight.wasFlying = true;
            if (flight.usedTicks >= FLIGHT_TICKS || isTangible(player)) {
                endFlight(player, flight, now);
                return;
            }
        } else if (flight.wasFlying) {
            // Pousou ou parou de voar: o descanso começa
            endFlight(player, flight, now);
            return;
        }
        setMayFly(player, !isTangible(player) && now >= flight.cooldownUntil);
    }

    private static void endFlight(ServerPlayer player, Flight flight, long now) {
        flight.usedTicks = 0;
        flight.wasFlying = false;
        flight.cooldownUntil = Math.max(flight.cooldownUntil, now + FLIGHT_COOLDOWN_TICKS);
        setMayFly(player, false);
    }

    // O voo vem do atributo do NeoForge (neoforge:creative_flight), como modificador temporário: some sozinho ao sair do
    // jogo ou renascer. Sem ele, o voo para, a não ser que outra coisa (outro mod) também deixe voar.
    private static void setMayFly(ServerPlayer player, boolean mayFly) {
        AttributeInstance flight = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        if (flight == null) {
            return;
        }
        boolean has = flight.getModifier(FLIGHT_ID) != null;
        if (mayFly && !has) {
            flight.addTransientModifier(new AttributeModifier(FLIGHT_ID, 1.0, AttributeModifier.Operation.ADD_VALUE));
        } else if (!mayFly && has) {
            flight.removeModifier(FLIGHT_ID);
        }
        Abilities abilities = player.getAbilities();
        if (!mayFly && abilities.flying && !player.mayFly()) {
            abilities.flying = false;
            player.onUpdateAbilities();
        }
    }

    // Fora da forma fantasmagórica (ou de outra origem), o voo que nós demos sai
    private static void stopFlight(ServerPlayer player) {
        FLIGHT.remove(player.getUUID());
        if (!player.isCreative() && !player.isSpectator()) {
            setMayFly(player, false);
        }
    }

    // ===== Morte e saída =====

    // O espírito novo volta inteiro
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        if (event.isWasDeath()) {
            setSpirit(event.getEntity(), MAX_SPIRIT);
            clear(event.getEntity().getUUID());
        }
    }

    @SubscribeEvent
    public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        clear(event.getEntity().getUUID());
    }

    // Os tempos guardados aqui são do relógio do mundo: num jogo sozinho, o mundo seguinte começa com o relógio do
    // zero, então nada pode passar de um para o outro
    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        TANGIBLE_UNTIL.clear();
        LAST_SPIRIT_DAMAGE.clear();
        LAST_SPIRIT_HIT.clear();
        SPIRIT_HIT_AT.clear();
        FLIGHT.clear();
        DYING.clear();
    }

    private static void clear(UUID id) {
        TANGIBLE_UNTIL.remove(id);
        LAST_SPIRIT_DAMAGE.remove(id);
        LAST_SPIRIT_HIT.remove(id);
        SPIRIT_HIT_AT.remove(id);
        FLIGHT.remove(id);
        DYING.remove(id);
    }
}
