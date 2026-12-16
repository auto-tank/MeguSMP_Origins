package com.drigohhh.megusmporigins.phantomfantasia;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

// O disfarce do Poltergeist: como o jogador aparece enquanto está num corpo. Num mob, ele é desenhado como o mob
// (com os dados completos dele: bebê, tamanho do slime, cores, profissão...) e fica com o tamanho exato dele; no corpo de
// outro jogador, é desenhado com a skin (e o modelo do CPM) da vítima. O servidor manda o disfarce para quem enxerga o
// jogador (DisguisePayload); cada lado guarda o seu, e a classe não usa nada do cliente. flies: o corpo é de um mob que
// voa, e ele voa nele (Poltergeist.inFlyingBody).
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class PoltergeistDisguise {
    public static final int MOB = 1;
    public static final int PLAYER = 2;

    public record Disguise(int kind, ResourceLocation type, CompoundTag data, @Nullable UUID skinOwner, String name,
                           EntityDimensions size, boolean flies) {
        public CompoundTag toTag() {
            CompoundTag tag = new CompoundTag();
            tag.putInt("kind", kind);
            tag.putString("type", type.toString());
            tag.put("data", data);
            if (skinOwner != null) {
                tag.putUUID("skin", skinOwner);
            }
            tag.putString("name", name);
            tag.putFloat("width", size.width());
            tag.putFloat("height", size.height());
            tag.putFloat("eye", size.eyeHeight());
            tag.putBoolean("flies", flies);
            return tag;
        }

        @Nullable
        public static Disguise fromTag(CompoundTag tag) {
            if (!tag.contains("kind")) {
                return null;
            }
            ResourceLocation type = ResourceLocation.tryParse(tag.getString("type"));
            if (type == null) {
                return null;
            }
            EntityDimensions size = EntityDimensions.scalable(tag.getFloat("width"), tag.getFloat("height"))
                    .withEyeHeight(tag.getFloat("eye"));
            return new Disguise(tag.getInt("kind"), type, tag.getCompound("data"),
                    tag.hasUUID("skin") ? tag.getUUID("skin") : null, tag.getString("name"), size, tag.getBoolean("flies"));
        }
    }

    // Servidor: por UUID do jogador. Cliente: pelo id de rede (num jogo sozinho os dois lados ficam na mesma memória)
    private static final Map<UUID, Disguise> SERVER = new HashMap<>();
    private static final Map<Integer, Disguise> CLIENT = new HashMap<>();

    private PoltergeistDisguise() {}

    @Nullable
    public static Disguise of(Player player) {
        return player.level().isClientSide ? CLIENT.get(player.getId()) : SERVER.get(player.getUUID());
    }

    static void setServer(Player player, @Nullable Disguise disguise) {
        if (disguise == null) {
            SERVER.remove(player.getUUID());
        } else {
            SERVER.put(player.getUUID(), disguise);
        }
    }

    // Chegou um disfarce do servidor (ver DisguisePayload)
    public static void setClient(int entityId, @Nullable Disguise disguise) {
        if (disguise == null) {
            CLIENT.remove(entityId);
        } else {
            CLIENT.put(entityId, disguise);
        }
    }

    public static Map<Integer, Disguise> clientView() {
        return CLIENT;
    }

    public static void clearClient() {
        CLIENT.clear();
    }

    // Num mob: a hitbox e os olhos do mob, em qualquer pose
    @SubscribeEvent
    public static void onSize(EntityEvent.Size event) {
        if (event.getEntity() instanceof Player player && player.isAddedToLevel()) {
            Disguise disguise = of(player);
            if (disguise != null && disguise.kind() == MOB) {
                event.setNewSize(disguise.size());
            }
        }
    }
}
