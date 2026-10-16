package com.drigohhh.drismp.registry.voidwalker;

import com.drigohhh.drismp.DriSMP;
import com.drigohhh.drismp.entity.voidwalker.RiftPortalEntity;
import com.drigohhh.drismp.voidwalker.ReturnPoint;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

// Registros do Voidwalker (Riftwalk e The Hollow)
public class VoidwalkerRegistry {
    public static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(BuiltInRegistries.ENTITY_TYPE, DriSMP.MODID);
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, DriSMP.MODID);

    // A fenda aberta pelo Riftwalk: só partículas, desenhadas pelo servidor
    public static final Supplier<EntityType<RiftPortalEntity>> RIFT_PORTAL = ENTITIES.register(
            "rift_portal",
            () -> EntityType.Builder.<RiftPortalEntity>of(RiftPortalEntity::new, MobCategory.MISC)
                    .sized(2.0f, 3.0f)
                    .fireImmune()
                    .clientTrackingRange(8)
                    .updateInterval(20)
                    .build("rift_portal")
    );

    // Para onde o portal do Ponto Zero devolve quem está no The Hollow (salvo com o jogador; só existe enquanto
    // ele está lá dentro, e não passa para o jogador renascido). O valor padrão nunca é usado: TheHollow checa hasData.
    public static final Supplier<AttachmentType<ReturnPoint>> RETURN_POINT = ATTACHMENTS.register(
            "hollow_return_point",
            () -> AttachmentType.builder(() -> new ReturnPoint(Level.OVERWORLD, Vec3.ZERO, 0, 0))
                    .serialize(ReturnPoint.CODEC)
                    .build()
    );

    public static void register(IEventBus modBus) {
        ENTITIES.register(modBus);
        ATTACHMENTS.register(modBus);
    }
}
