package com.drigohhh.megusmporigins.tecelao;

import com.drigohhh.megusmporigins.MeguSMPOrigins;
import com.drigohhh.megusmporigins.entity.tecelao.IllusionCloneEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

import java.util.ArrayList;
import java.util.List;

// Mobs enxergam a duplicata da Projeção de Duplicatas como um jogador: para cada meta "mirar no jogador mais próximo"
// do mob, ele ganha uma igual, com a mesma prioridade e as mesmas regras (alcance, visão, filtros), que mira na
// duplicata. Quem vier primeiro (jogador ou duplicata) vira o alvo, como entre dois jogadores.
// Só cobre a meta padrão do vanilla (zumbis, esqueletos, creepers, bruxas, saqueadores, blazes, slimes e quase todos
// os mobs de mods) e as variações da aranha (só no escuro) e do shulker. Metas com regras próprias (enderman que
// precisa ser encarado, abelha e urso polar irritados) e mobs com "cérebro" (piglin, hoglin, warden) ficam de fora.
@EventBusSubscriber(modid = MeguSMPOrigins.MODID)
public final class CloneTargeting {
    private CloneTargeting() {}

    @SubscribeEvent
    public static void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Mob mob)) {
            return;
        }
        List<WrappedGoal> playerGoals = new ArrayList<>();
        for (WrappedGoal wrapped : mob.targetSelector.getAvailableGoals()) {
            Goal goal = wrapped.getGoal();
            if (goal instanceof CloneTargetGoal) {
                return; // já recebeu (entrou no mundo de novo)
            }
            if (goal instanceof NearestAttackableTargetGoal<?> nearest && targetsPlayers(nearest)) {
                playerGoals.add(wrapped);
            }
        }
        for (WrappedGoal wrapped : playerGoals) {
            NearestAttackableTargetGoal<?> original = (NearestAttackableTargetGoal<?>) wrapped.getGoal();
            boolean onlyInDarkness = original.getClass().getEnclosingClass() == Spider.class;
            mob.targetSelector.addGoal(wrapped.getPriority(), new CloneTargetGoal(mob, original, onlyInDarkness));
        }
    }

    private static boolean targetsPlayers(NearestAttackableTargetGoal<?> goal) {
        if (!Player.class.isAssignableFrom(goal.targetType)) {
            return false;
        }
        Class<?> type = goal.getClass();
        return type == NearestAttackableTargetGoal.class
                || type.getEnclosingClass() == Spider.class
                || type.getEnclosingClass() == Shulker.class;
    }

    private static final class CloneTargetGoal extends NearestAttackableTargetGoal<IllusionCloneEntity> {
        private final boolean onlyInDarkness;

        CloneTargetGoal(Mob mob, NearestAttackableTargetGoal<?> original, boolean onlyInDarkness) {
            // O construtor reduz o intervalo pela metade de novo (reducedTickDelay); o dobro compensa
            super(mob, IllusionCloneEntity.class, original.randomInterval * 2, original.mustSee, original.mustReach, null);
            this.targetConditions = original.targetConditions;
            this.onlyInDarkness = onlyInDarkness;
        }

        @Override
        public boolean canUse() {
            if (!DuplicateProjection.hasActiveClones()) {
                return false;
            }
            if (onlyInDarkness && mob.getLightLevelDependentMagicValue() >= 0.5f) {
                return false;
            }
            return super.canUse();
        }
    }
}
