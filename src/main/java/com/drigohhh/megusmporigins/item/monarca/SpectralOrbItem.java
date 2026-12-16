package com.drigohhh.megusmporigins.item.monarca;

import com.drigohhh.megusmporigins.combat.CombatLogRestore;
import com.drigohhh.megusmporigins.entity.monarca.SpectralOrbEntity;
import com.drigohhh.megusmporigins.registry.monarca.MonarcaRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

// Orbe Espectral: o que sobra de um mob capturado pela Posse do Absurdo.
// Guarda o mob como ele era (tipo, variante, tamanho, equipamento, nome) para a Utopia Assombrada invocar o espectro.
// No chão ele vira a entidade própria dele (SpectralOrbEntity): só jogadores o pegam, nunca mobs.
public class SpectralOrbItem extends Item {
    private static final String KEY_BEAST = "Beast";
    private static final String KEY_BEAST_ID = "BeastId";

    // Estado do momento da morte que não faz sentido no espectro: posição, vida, efeitos, montarias, dados de outros mods...
    private static final List<String> STRIPPED_KEYS = List.of(
            "UUID", "Pos", "Motion", "Rotation", "Health", "DeathTime", "HurtTime", "HurtByTimestamp",
            "FallDistance", "FallFlying", "Fire", "HasVisualFire", "TicksFrozen", "Air", "OnGround", "PortalCooldown",
            "AbsorptionAmount", "active_effects", "Brain", "leash", "Passengers", "Tags", "Glowing", "Invulnerable",
            "NoAI", "NoGravity", "Silent", "PersistenceRequired", "CanPickUpLoot", "DeathLootTable", "DeathLootTableSeed",
            "ignited", "InWaterTime", "DrownedConversionTime", "StrayConversionTime", "ConversionTime",
            "NeoForgeData", "neoforge:attachments"
    );

    public SpectralOrbItem(Properties properties) {
        super(properties);
    }

    public static ItemStack capture(Mob mob) {
        CompoundTag beast = new CompoundTag();
        if (!mob.saveAsPassenger(beast)) {
            return ItemStack.EMPTY;
        }
        STRIPPED_KEYS.forEach(beast::remove);
        // O bloco que o enderman segurava ficaria no orbe e cairia de novo a cada invocação
        if (mob instanceof EnderMan) {
            beast.remove("carriedBlockState");
        }

        CompoundTag data = new CompoundTag();
        data.put(KEY_BEAST, beast);
        // Identifica a besta para não haver dois espectros dela em campo ao mesmo tempo
        data.putUUID(KEY_BEAST_ID, UUID.randomUUID());

        ItemStack orb = new ItemStack(MonarcaRegistry.SPECTRAL_ORB.get());
        orb.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
        orb.set(DataComponents.ITEM_NAME, Component.translatable("item.megusmp_origins.spectral_orb.named", mob.getName()));
        return orb;
    }

    // Cópia dos dados do mob (com "id"), pronta para EntityType.create
    @Nullable
    public static CompoundTag beast(ItemStack orb) {
        CompoundTag data = data(orb);
        return data != null && data.contains(KEY_BEAST, CompoundTag.TAG_COMPOUND) ? data.getCompound(KEY_BEAST) : null;
    }

    @Nullable
    public static UUID beastId(ItemStack orb) {
        CompoundTag data = data(orb);
        return data != null && data.hasUUID(KEY_BEAST_ID) ? data.getUUID(KEY_BEAST_ID) : null;
    }

    // Tipo do mob guardado no orbe. Lê sem copiar os dados, porque o cliente chama isso a cada quadro para desenhar o ícone.
    @Nullable
    public static EntityType<?> beastType(ItemStack orb) {
        CustomData custom = isOrb(orb) ? orb.get(DataComponents.CUSTOM_DATA) : null;
        if (custom == null) {
            return null;
        }
        @SuppressWarnings("deprecation")
        CompoundTag data = custom.getUnsafe();
        ResourceLocation id = ResourceLocation.tryParse(data.getCompound(KEY_BEAST).getString("id"));
        return id == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(id).orElse(null);
    }

    public static boolean isOrb(ItemStack stack) {
        return stack.is(MonarcaRegistry.SPECTRAL_ORB.get());
    }

    @Nullable
    private static CompoundTag data(ItemStack orb) {
        if (!isOrb(orb)) {
            return null;
        }
        CustomData custom = orb.get(DataComponents.CUSTOM_DATA);
        return custom == null ? null : custom.copyTag();
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return true;
    }

    @Override
    public boolean hasCustomEntity(ItemStack stack) {
        return true;
    }

    // O NeoForge troca a entidade de item vanilla por esta sempre que o orbe cai no mundo (captura, Q, morte, baú
    // quebrado...) e também nos orbes que já estavam no chão. No /megusmp_origins_restore ele continua item, para ser devolvido
    @Nullable
    @Override
    public Entity createEntity(Level level, Entity location, ItemStack stack) {
        return level instanceof ServerLevel serverLevel && !CombatLogRestore.isCapturing()
                ? SpectralOrbEntity.replacing(serverLevel, location, stack) : null;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        if (stack.has(MonarcaRegistry.IN_FIELD.get())) {
            tooltip.add(Component.literal("Em campo (clique direito 2x para desfazer)").withStyle(ChatFormatting.WHITE));
        } else {
            tooltip.add(Component.literal("Guarde na sua Utopia Assombrada").withStyle(ChatFormatting.DARK_AQUA));
        }
    }
}
