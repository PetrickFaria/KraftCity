package br.com.residenciasaldeoes;

import br.com.residenciasaldeoes.data.ResidenceData;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Blocks;

/** Checks the actual particle pixels and client-synchronized effect colors in the Forge scene. */
public final class ResidentRegenerationVisualCheck {
    private static final BlockPos HOME = new BlockPos(4, -59, -8);
    private static volatile int residentId;
    private static volatile int comparisonId;
    private static int ticks;
    private static boolean captured;

    public static boolean tick(Minecraft client) {
        var server = client.getSingleplayerServer();
        var viewer = client.player.getUUID();
        if (++ticks == 1) server.execute(() -> {
            var level = server.overworld();
            for (var pos : BlockPos.betweenClosed(new BlockPos(0, -59, -12), new BlockPos(11, -55, -4))) {
                if (pos.getY() == -59 || pos.getZ() == -12 || pos.getX() == 0 || pos.getX() == 11)
                    level.setBlockAndUpdate(pos, br.com.kraftcity.test.ForgeFixtures.concrete(net.minecraft.world.item.DyeColor.LIGHT_GRAY).defaultBlockState());
            }
            level.setBlockAndUpdate(HOME, ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
            var resident = spawn(level, 4.35);
            var comparison = spawn(level, 6.65);
            var data = ResidenceData.get(level);
            if (!data.link(level, HOME, resident).equals("ok")) throw new IllegalStateException("Visual resident could not link");
            data.setResidentHunger(resident.getUUID(), 14);
            ResidentHunger.feed(data, resident, 2);
            comparison.addEffect(vanillaRegeneration());
            server.getPlayerList().getPlayer(viewer).teleportTo(level, 5.5, -58, -4.2, java.util.Set.of(), 180, 8, true);
            residentId = resident.getId();
            comparisonId = comparison.getId();
        });
        if (ticks > 220) throw new IllegalStateException("Regeneration particle comparison did not render");
        if (!captured && ticks >= 15 && ticks % 3 == 0
                && client.level.getEntity(residentId) instanceof Villager resident
                && client.level.getEntity(comparisonId) instanceof Villager comparison
                && ((FullnessRegeneration.ParticleColor) resident).kraftcity$hasFullnessHeart()
                && particleColor(comparison) == MobEffects.REGENERATION.value().getColor()
                && captureParticles(client)) {
            captured = true;
            server.execute(() -> server.getPlayerList().getPlayer(viewer).addEffect(vanillaRegeneration()));
        }
        if (!captured || particleColor(client.player) != MobEffects.REGENERATION.value().getColor()) return false;
        server.execute(() -> {
            var level = server.overworld();
            var data = ResidenceData.get(level);
            var resident = level.getEntity(residentId);
            data.unlink(level, resident.getUUID());
            resident.discard();
            level.getEntity(comparisonId).discard();
            level.setBlockAndUpdate(HOME, br.com.kraftcity.test.ForgeFixtures.concrete(net.minecraft.world.item.DyeColor.LIGHT_GRAY).defaultBlockState());
            server.getPlayerList().getPlayer(viewer).removeEffect(MobEffects.REGENERATION);
        });
        System.out.println("RESIDENT_GREEN_REGENERATION_REAL_CLIENT_PASSED");
        return true;
    }

    private static Villager spawn(ServerLevel level, double x) {
        var villager = net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        villager.snapTo(x, -58, -8, 0, 0);
        villager.setNoAi(true);
        level.addFreshEntity(villager);
        return villager;
    }

    private static MobEffectInstance vanillaRegeneration() {
        return new MobEffectInstance(MobEffects.REGENERATION, 300);
    }

    private static int particleColor(LivingEntity entity) {
        return ((FullnessRegeneration.ParticleColor) entity).kraftcity$particleColor();
    }

    private static final br.com.kraftcity.test.VisualFrameProbe FRAME = new br.com.kraftcity.test.VisualFrameProbe();

    private static boolean captureParticles(Minecraft client) {
        return FRAME.check(client, image -> {
            int green = 0, lilac = 0;
            for (int y = image.getHeight() / 5; y < image.getHeight() * 4 / 5; y++) {
                for (int x = image.getWidth() / 5; x < image.getWidth() * 4 / 5; x++) {
                    int pixel = br.com.kraftcity.client.GeneratedTextures.pixelAbgr(image, x, y);
                    int red = pixel & 255, g = (pixel >> 8) & 255, blue = (pixel >> 16) & 255;
                    if (x < image.getWidth() / 2 && g > red + 24 && g > blue + 20 && blue > red + 20) green++;
                    if (x > image.getWidth() / 2 && red > g + 22 && blue > g + 16 && red >= blue) lilac++;
                }
            }
            if (green < 4 || lilac < 4) return false;
            br.com.kraftcity.test.VisualFrameProbe.save(image, "visual-resident-regeneration.png");
            return true;
        });
    }
}
