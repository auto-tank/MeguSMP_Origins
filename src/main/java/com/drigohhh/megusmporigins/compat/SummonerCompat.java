package com.drigohhh.megusmporigins.compat;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.TraceableEntity;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

// Quem invocou um mob, sem depender dos mods: o dono pelas interfaces do vanilla (TraceableEntity: Vex, presas do
// evocador e muitos mobs de mods; OwnableEntity: bichos domesticados) e, nas invocações do Iron's Spells (os mortos do
// Necromante, Raise Dead, vexes...), o IMagicSummon.getSummoner() dele, chamado por reflexão.
public final class SummonerCompat {
    private static final String IRONS_SUMMON = "io.redspace.ironsspellbooks.entity.mobs.IMagicSummon";
    // O getSummoner() de cada classe de mob que é invocação do Iron's Spells (vazio nas outras)
    private static final Map<Class<?>, Optional<Method>> IRONS_METHODS = new ConcurrentHashMap<>();

    private SummonerCompat() {}

    @Nullable
    public static Entity summonerOf(@Nullable Entity entity) {
        if (entity == null) {
            return null;
        }
        if (entity instanceof TraceableEntity traceable) {
            return traceable.getOwner();
        }
        if (entity instanceof OwnableEntity ownable) {
            return ownable.getOwner();
        }
        Method method = IRONS_METHODS.computeIfAbsent(entity.getClass(), SummonerCompat::findIronsMethod).orElse(null);
        if (method == null) {
            return null;
        }
        try {
            return method.invoke(entity) instanceof Entity summoner ? summoner : null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private static Optional<Method> findIronsMethod(Class<?> type) {
        if (!implementsNamed(type, IRONS_SUMMON)) {
            return Optional.empty();
        }
        try {
            return Optional.of(type.getMethod("getSummoner"));
        } catch (NoSuchMethodException e) {
            return Optional.empty();
        }
    }

    private static boolean implementsNamed(@Nullable Class<?> type, String name) {
        if (type == null) {
            return false;
        }
        if (type.getName().equals(name)) {
            return true;
        }
        for (Class<?> parent : type.getInterfaces()) {
            if (implementsNamed(parent, name)) {
                return true;
            }
        }
        return implementsNamed(type.getSuperclass(), name);
    }
}
