package com.drigohhh.megusmporigins.skyborn.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;

// A pena de luz que cai das asas da Skyborn quando ela voa: desce devagar balançando de um lado para o outro, girando,
// sempre acesa, e some aos poucos no fim (textura particle/light_feather)
public class LightFeatherParticle extends TextureSheetParticle {
    private final float swayPhase;
    private final float spin;

    protected LightFeatherParticle(ClientLevel level, double x, double y, double z, double dx, double dy, double dz) {
        super(level, x, y, z, dx, dy, dz);
        this.xd = dx;
        this.yd = dy;
        this.zd = dz;
        this.gravity = 0.015f;
        this.friction = 0.94f;
        this.lifetime = 40 + this.random.nextInt(30);
        this.quadSize = 0.09f + this.random.nextFloat() * 0.05f;
        this.swayPhase = this.random.nextFloat() * Mth.TWO_PI;
        this.spin = (this.random.nextFloat() - 0.5f) * 0.12f;
        this.roll = this.random.nextFloat() * Mth.TWO_PI;
        this.oRoll = this.roll;
    }

    @Override
    public void tick() {
        super.tick();
        float sway = Mth.sin(this.age * 0.25f + this.swayPhase) * 0.02f;
        this.xd += sway;
        this.zd += Mth.cos(this.age * 0.25f + this.swayPhase) * 0.01f;
        this.oRoll = this.roll;
        this.roll += this.spin;
        float left = 1.0f - (float) this.age / this.lifetime;
        this.alpha = Math.min(1.0f, left * 3.0f);
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }

    @Override
    protected int getLightColor(float partialTick) {
        return 0xF000F0;
    }

    public static class Provider implements ParticleProvider<SimpleParticleType> {
        private final SpriteSet sprites;

        public Provider(SpriteSet sprites) {
            this.sprites = sprites;
        }

        @Override
        public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
                                       double dx, double dy, double dz) {
            LightFeatherParticle particle = new LightFeatherParticle(level, x, y, z, dx, dy, dz);
            particle.pickSprite(this.sprites);
            return particle;
        }
    }
}
