package br.com.residenciasaldeoes.mixin;

import br.com.residenciasaldeoes.data.ResidenceData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.core.registries.BuiltInRegistries;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(NearestAttackableTargetGoal.class)
abstract class ResidentHostileTargetMixin extends TargetGoal {
    @Shadow @Final protected Class<? extends LivingEntity> targetType;
    @Shadow protected LivingEntity target;
    @Shadow protected TargetingConditions targetConditions;

    private ResidentHostileTargetMixin(Mob mob, boolean mustSee) {
        super(mob, mustSee);
    }

    @Inject(method = "findTarget", at = @At("RETURN"))
    private void kraftcity$findResidentTarget(CallbackInfo callback) {
        if (target != null || (targetType != Player.class && targetType != ServerPlayer.class)
                || !(mob.level() instanceof ServerLevel level) || !(mob instanceof Enemy)
                || mob instanceof NeutralMob || mob instanceof Creeper) return;
        // Specialized goals may require a Player or depend on a separate aggro trigger.
        // The spider's vanilla subclass only gates activation by ambient brightness.
        if (!NearestAttackableTargetGoal.class.equals(getClass())
                && !(mob instanceof Spider && getClass().getEnclosingClass() == Spider.class)) return;
        var type = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType());
        if (type == null || !type.getNamespace().equals("minecraft")) return;
        var data = ResidenceData.get(level);
        if (data.homes().isEmpty()) return;
        var residents = level.getEntitiesOfClass(Villager.class, mob.getBoundingBox().inflate(getFollowDistance()), resident -> {
            var home = data.owner(resident.getUUID());
            return home != null && home.dimension.equals(level.dimension());
        });
        target = level.getNearestEntity(residents, targetConditions, mob, mob.getX(), mob.getEyeY(), mob.getZ());
    }
}
