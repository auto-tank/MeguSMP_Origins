package com.drigohhh.megusmporigins.pinoquio;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.pinoquio.DroppedHeartEntity;
import com.drigohhh.megusmporigins.item.pinoquio.ClockworkHeartItem;
import com.drigohhh.megusmporigins.item.pinoquio.HeartOwner;
import com.drigohhh.megusmporigins.pinoquio.HeartRecords.Record;
import com.drigohhh.megusmporigins.pinoquio.HeartRecords.Where;
import com.drigohhh.megusmporigins.registry.pinoquio.PinoquioRegistry;
import com.drigohhh.megusmporigins.util.SafeSlots;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.CompoundContainer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// Onde está o Órgão P de cada Pinóquio petrificado (o estado fica em HeartRecords):
// - no chão: a entidade DroppedHeartEntity avisa a posição;
// - com um jogador: o item avisa pelo inventoryTick, e todo tick os cursores e as telas abertas são conferidos;
// - num bloco-container (baú, barril, fornalha...): quando um jogador o põe lá pela tela.
// Se ele estava com um jogador e sumiu sem ir para nenhum desses lugares (lixeira, criativo, /clear, baú do End,
// mochila, rede de armazenamento...), tentaram apagá-lo: o dono vira o coração na hora, ao lado de quem o carregava.
// Cópias de vidas passadas (devolvidas, viradas em coração, duplicadas) viram pó assim que alguém as toca.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class HeartTracker {
    // O pulsar (12s) recomeça quando acaba, a 50% do volume no chão e no inventário de alguém
    private static final int PULSE_SOUND_TICKS = 240;
    private static final float PULSE_VOLUME = 0.5f;
    // Uma das vozes a cada 20s: no chão, no volume cheio; no inventário de alguém, a 20%
    private static final int VOICE_INTERVAL_TICKS = 20 * 20;
    private static final float CARRIED_VOICE_VOLUME = 0.2f;
    private static final int POSITION_UPDATE_TICKS = 20;
    // Raio da busca por containers quando uma máquina (hopper, Create...) o tirou de onde ele foi visto
    private static final int SEARCH_RADIUS = 8;
    // Até onde procurar as metades de um baú duplo em volta de quem está com ele aberto
    private static final int DOUBLE_CHEST_REACH = 6;
    // Meia largura da hitbox da forma de coração (a de um jogador; só a altura cai para 1 bloco), para achar onde cabe
    private static final double HEART_HALF_WIDTH = 0.3;

    // Último pulsar e última voz de cada Órgão P (dono → gameTime), só no servidor
    private static final Map<UUID, Long> LAST_SOUND = new HashMap<>();
    private static final Map<UUID, Long> LAST_VOICE = new HashMap<>();

    private HeartTracker() {}

    // Onde o dono aparece ao virar o coração
    public record Spot(ServerLevel level, Vec3 pos) {}

    public static boolean isHeart(ItemStack stack) {
        return ClockworkHeartItem.ownerOf(stack) != null;
    }

    // Vale nos dois lados (o cliente usa para o braço balançar ao devolver o Órgão P)
    public static boolean isHeartOf(ItemStack stack, UUID owner) {
        HeartOwner heart = ClockworkHeartItem.ownerOf(stack);
        return heart != null && heart.owner().equals(owner);
    }

    // O registro que essa cópia representa, ou null se ela é de uma vida passada
    @Nullable
    public static Record recordOf(MinecraftServer server, ItemStack stack) {
        HeartOwner heart = ClockworkHeartItem.ownerOf(stack);
        if (heart == null) {
            return null;
        }
        Record record = HeartRecords.get(server).get(heart.owner());
        return record != null && !record.heartForm && record.life.equals(heart.life()) ? record : null;
    }

    private static boolean isCurrent(ItemStack stack, Record record) {
        HeartOwner heart = ClockworkHeartItem.ownerOf(stack);
        return heart != null && heart.owner().equals(record.owner) && heart.life().equals(record.life);
    }

    public static boolean canPickUp(ServerPlayer player) {
        return ClockworkBody.state(player) == ClockworkBody.NORMAL;
    }

    // ===== No chão =====

    // A entidade foi criada (ejetada do peito, largada ou caída de alguém)
    public static void onGround(DroppedHeartEntity heart) {
        if (heart.level() instanceof ServerLevel level) {
            Record record = recordOf(level.getServer(), heart.getItem());
            if (record != null) {
                setGround(level, record, heart);
            }
        }
    }

    public static void onGroundTick(DroppedHeartEntity heart) {
        ServerLevel level = (ServerLevel) heart.level();
        Record record = recordOf(level.getServer(), heart.getItem());
        if (record == null) {
            crumble(level, heart.position());
            heart.discard();
            return;
        }
        if (record.where != Where.GROUND || !heart.getUUID().equals(record.heartEntity)
                || heart.tickCount % POSITION_UPDATE_TICKS == 0) {
            setGround(level, record, heart);
        }
        heartSounds(level, heart, record.owner, 1.0f);
    }

    private static void setGround(ServerLevel level, Record record, DroppedHeartEntity heart) {
        if (record.where != Where.GROUND) {
            LAST_SOUND.remove(record.owner);
        }
        record.where = Where.GROUND;
        record.heartEntity = heart.getUUID();
        record.dimension = level.dimension();
        record.position = heart.position();
        HeartRecords.get(level.getServer()).setDirty();
    }

    // /kill na entidade: tentaram apagar o Órgão P
    public static void onHeartKilled(DroppedHeartEntity heart) {
        ServerLevel level = (ServerLevel) heart.level();
        Record record = recordOf(level.getServer(), heart.getItem());
        if (record != null) {
            setGround(level, record, heart);
            ClockworkBody.onHeartDeleted(level.getServer(), record);
        }
    }

    public static void onHeartLostInVoid(DroppedHeartEntity heart) {
        ServerLevel level = (ServerLevel) heart.level();
        Record record = recordOf(level.getServer(), heart.getItem());
        if (record != null) {
            ClockworkBody.onHeartLost(level.getServer(), record);
        }
    }

    // ===== Com um jogador =====

    public static void onCarriedTick(ServerPlayer player, ItemStack stack) {
        Record record = recordOf(player.server, stack);
        if (record == null) {
            stack.setCount(0);
            crumble(player.serverLevel(), player.position());
            return;
        }
        setCarried(player, record);
        heartSounds(player.serverLevel(), player, record.owner, CARRIED_VOICE_VOLUME);
    }

    public static void onPickedUp(ServerPlayer player, ItemStack stack) {
        Record record = recordOf(player.server, stack);
        if (record != null) {
            setCarried(player, record);
        }
    }

    private static void setCarried(ServerPlayer player, Record record) {
        boolean sameCarrier = record.where == Where.CARRIED && player.getUUID().equals(record.carrier);
        if (sameCarrier && player.tickCount % POSITION_UPDATE_TICKS != 0) {
            return;
        }
        if (!sameCarrier) {
            LAST_SOUND.remove(record.owner);
        }
        record.where = Where.CARRIED;
        record.carrier = player.getUUID();
        record.heartEntity = null;
        record.dimension = player.level().dimension();
        record.position = player.position();
        HeartRecords.get(player.server).setDirty();
    }

    private static void setContainer(ServerPlayer player, Record record, BlockPos pos) {
        Vec3 center = Vec3.atCenterOf(pos);
        if (record.where == Where.CONTAINER && record.position.equals(center) && record.dimension == player.level().dimension()) {
            return;
        }
        record.where = Where.CONTAINER;
        record.carrier = player.getUUID();
        record.heartEntity = null;
        record.dimension = player.level().dimension();
        record.position = center;
        HeartRecords.get(player.server).setDirty();
    }

    // Todo tick (chamado por ClockworkBody enquanto existe algum Pinóquio fora do normal)
    static void scan(MinecraftServer server) {
        // Cursores e telas abertas: na mão do mouse ele conta como carregado; num bloco-container, como guardado nele;
        // em qualquer outra tela (grade de craft, lixeira, baú do End aberto...), ainda com quem está mexendo
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            AbstractContainerMenu menu = player.containerMenu;
            ItemStack cursor = menu.getCarried();
            if (isHeart(cursor)) {
                Record record = recordOf(server, cursor);
                if (record == null) {
                    menu.setCarried(ItemStack.EMPTY);
                    crumble(player.serverLevel(), player.position());
                } else {
                    setCarried(player, record);
                }
            }
            for (Slot slot : menu.slots) {
                if (slot.container == player.getInventory() || !isHeart(SafeSlots.item(slot))) {
                    continue;
                }
                Record record = recordOf(server, SafeSlots.item(slot));
                if (record == null) {
                    slot.set(ItemStack.EMPTY);
                    crumble(player.serverLevel(), player.position());
                    continue;
                }
                BlockPos pos = containerPos(slot.container, player);
                if (pos != null) {
                    setContainer(player, record, pos);
                } else {
                    setCarried(player, record);
                }
            }
        }

        // Estava com um jogador e sumiu
        for (Record record : List.copyOf(HeartRecords.get(server).all())) {
            if (record.heartForm || record.where != Where.CARRIED || record.carrier == null) {
                continue;
            }
            ServerPlayer carrier = server.getPlayerList().getPlayer(record.carrier);
            if (carrier == null || !carrier.isAlive() || holds(carrier, record)) {
                continue;
            }
            record.where = Where.UNKNOWN;
            record.dimension = carrier.level().dimension();
            record.position = carrier.position();
            HeartRecords.get(server).setDirty();
            ClockworkBody.onHeartDeleted(server, record);
        }
    }

    private static boolean holds(ServerPlayer player, Record record) {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (isCurrent(inventory.getItem(i), record)) {
                return true;
            }
        }
        AbstractContainerMenu menu = player.containerMenu;
        if (isCurrent(menu.getCarried(), record)) {
            return true;
        }
        for (Slot slot : menu.slots) {
            if (isCurrent(SafeSlots.item(slot), record)) {
                return true;
            }
        }
        return false;
    }

    // Ao fechar a tela de um baú (ou fornalha, barril...), o Órgão P que ficou lá dentro passa a contar como guardado
    // nele, mesmo que tenha sido posto e a tela fechada no mesmo tick
    @SubscribeEvent
    public static void onContainerClose(PlayerContainerEvent.Close event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        for (Slot slot : event.getContainer().slots) {
            if (slot.container == player.getInventory() || !isHeart(SafeSlots.item(slot))) {
                continue;
            }
            Record record = recordOf(player.server, SafeSlots.item(slot));
            BlockPos pos = record == null ? null : containerPos(slot.container, player);
            if (pos != null) {
                setContainer(player, record, pos);
            }
        }
    }

    // Quem carregava morreu: ele cai no chão como sempre (e não vai parar dentro do corpo do mod Corpse)
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onDrops(LivingDropsEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel level)) {
            return;
        }
        event.getDrops().removeIf(drop -> {
            if (!isHeart(drop.getItem())) {
                return false;
            }
            level.addFreshEntity(DroppedHeartEntity.replacing(level, drop, drop.getItem()));
            return true;
        });
    }

    // O bloco de um container aberto: o próprio bloco, ou uma das metades de um baú duplo
    @Nullable
    private static BlockPos containerPos(Container container, ServerPlayer player) {
        if (container instanceof BlockEntity blockEntity) {
            return blockEntity.getBlockPos();
        }
        if (container instanceof CompoundContainer compound) {
            BlockPos center = player.blockPosition();
            for (BlockPos pos : BlockPos.betweenClosed(center.offset(-DOUBLE_CHEST_REACH, -DOUBLE_CHEST_REACH, -DOUBLE_CHEST_REACH),
                    center.offset(DOUBLE_CHEST_REACH, DOUBLE_CHEST_REACH, DOUBLE_CHEST_REACH))) {
                if (player.level().getBlockEntity(pos) instanceof Container half && compound.contains(half)) {
                    return pos.immutable();
                }
            }
        }
        return null;
    }

    // ===== Virar o coração =====

    // Tira o Órgão P de onde ele estiver e diz onde o dono deve aparecer
    static Spot takeHeart(MinecraftServer server, Record record) {
        ServerLevel level = server.getLevel(record.dimension);
        if (level == null) {
            level = server.overworld();
        }
        Vec3 pos = record.position;
        ServerPlayer carrier = record.carrier == null ? null : server.getPlayerList().getPlayer(record.carrier);
        switch (record.where) {
            case GROUND -> {
                Entity heart = record.heartEntity == null ? null : level.getEntity(record.heartEntity);
                if (heart != null) {
                    pos = heart.position();
                    heart.discard();
                }
            }
            // Com alguém (ou sumido das mãos de alguém): aparece ao lado dessa pessoa
            case CARRIED, UNKNOWN -> {
                if (carrier != null) {
                    removeFrom(carrier, record.owner);
                    level = carrier.serverLevel();
                    pos = beside(carrier);
                }
            }
            // Num container: sai na frente dele (procurando em volta, se uma máquina o levou para outro)
            case CONTAINER -> {
                BlockPos seen = BlockPos.containing(pos);
                BlockPos found = removeFromContainers(level, seen, record.owner);
                pos = Vec3.atBottomCenterOf(inFrontOf(level, found != null ? found : seen));
            }
        }
        return new Spot(level, freeSpotAbove(level, pos));
    }

    private static void removeFrom(ServerPlayer player, UUID owner) {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (isHeartOf(inventory.getItem(i), owner)) {
                inventory.setItem(i, ItemStack.EMPTY);
            }
        }
        AbstractContainerMenu menu = player.containerMenu;
        if (isHeartOf(menu.getCarried(), owner)) {
            menu.setCarried(ItemStack.EMPTY);
        }
        for (Slot slot : menu.slots) {
            if (isHeartOf(SafeSlots.item(slot), owner)) {
                slot.set(ItemStack.EMPTY);
            }
        }
        menu.broadcastChanges();
    }

    // Devolve o bloco do container de onde o Órgão P saiu, ou null se não o achou
    @Nullable
    private static BlockPos removeFromContainers(ServerLevel level, BlockPos seen, UUID owner) {
        if (level.getBlockEntity(seen) instanceof Container container && removeFrom(container, owner)) {
            return seen;
        }
        int minChunkX = SectionPos.blockToSectionCoord(seen.getX() - SEARCH_RADIUS);
        int maxChunkX = SectionPos.blockToSectionCoord(seen.getX() + SEARCH_RADIUS);
        int minChunkZ = SectionPos.blockToSectionCoord(seen.getZ() - SEARCH_RADIUS);
        int maxChunkZ = SectionPos.blockToSectionCoord(seen.getZ() + SEARCH_RADIUS);
        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                for (BlockEntity blockEntity : List.copyOf(level.getChunk(chunkX, chunkZ).getBlockEntities().values())) {
                    BlockPos pos = blockEntity.getBlockPos();
                    if (pos.distSqr(seen) <= SEARCH_RADIUS * SEARCH_RADIUS && blockEntity instanceof Container container
                            && removeFrom(container, owner)) {
                        return pos;
                    }
                }
            }
        }
        return null;
    }

    private static boolean removeFrom(Container container, UUID owner) {
        boolean removed = false;
        for (int i = 0; i < container.getContainerSize(); i++) {
            if (isHeartOf(container.getItem(i), owner)) {
                container.setItem(i, ItemStack.EMPTY);
                removed = true;
            }
        }
        if (removed) {
            container.setChanged();
        }
        return removed;
    }

    // A frente de baús, barris, fornalhas e afins; sem frente, em cima
    private static BlockPos inFrontOf(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            return pos.relative(state.getValue(BlockStateProperties.HORIZONTAL_FACING));
        }
        if (state.hasProperty(BlockStateProperties.FACING)) {
            return pos.relative(state.getValue(BlockStateProperties.FACING));
        }
        return pos.above();
    }

    // Um passo à frente de quem carregava (ou no lugar dele, se ali for parede)
    private static Vec3 beside(ServerPlayer carrier) {
        Vec3 ahead = carrier.position().add(Vec3.directionFromRotation(0, carrier.getYRot()));
        return carrier.level().noCollision(heartBox(ahead)) ? ahead : carrier.position();
    }

    // Soterrado: sobe até o primeiro lugar com espaço para o corpo de 1 bloco
    private static Vec3 freeSpotAbove(ServerLevel level, Vec3 pos) {
        Vec3 start = new Vec3(pos.x, Math.floor(pos.y), pos.z);
        for (int dy = 0; start.y + dy < level.getMaxBuildHeight(); dy++) {
            Vec3 at = start.add(0, dy, 0);
            if (level.noCollision(heartBox(at))) {
                return at;
            }
        }
        return pos;
    }

    private static AABB heartBox(Vec3 feet) {
        return new AABB(feet.x - HEART_HALF_WIDTH, feet.y, feet.z - HEART_HALF_WIDTH,
                feet.x + HEART_HALF_WIDTH, feet.y + 1.0, feet.z + HEART_HALF_WIDTH);
    }

    // ===== Efeitos =====

    // Cópia de uma vida passada: se desfaz em fumaça com um estalo
    private static void crumble(ServerLevel level, Vec3 pos) {
        level.sendParticles(ParticleTypes.SMOKE, pos.x, pos.y + 0.5, pos.z, 8, 0.15, 0.15, 0.15, 0.02);
        level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 0.5f, 1.4f);
    }

    // Os sons seguem quem os emite (a entidade no chão ou quem o carrega): o pulsar recomeça quando acaba, e as vozes
    // vêm a cada 20s, sem reiniciar a contagem quando ele troca de lugar
    private static void heartSounds(ServerLevel level, Entity source, UUID owner, float voiceVolume) {
        playEvery(LAST_SOUND, PULSE_SOUND_TICKS, level, source, owner, PinoquioRegistry.HEART_PULSE.get(), PULSE_VOLUME);
        playEvery(LAST_VOICE, VOICE_INTERVAL_TICKS, level, source, owner, PinoquioRegistry.HEART_VOICE.get(), voiceVolume);
    }

    private static void playEvery(Map<UUID, Long> lastPlayed, int interval, ServerLevel level, Entity source, UUID owner,
                                  SoundEvent sound, float volume) {
        long now = level.getGameTime();
        Long last = lastPlayed.get(owner);
        if (last == null || now - last >= interval || now < last) {
            lastPlayed.put(owner, now);
            level.playSound(null, source, sound, SoundSource.PLAYERS, volume, 1.0f);
        }
    }
}
