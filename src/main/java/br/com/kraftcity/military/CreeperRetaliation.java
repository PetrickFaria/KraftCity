package br.com.kraftcity.military;

import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/** Only the Creeper's target selection changes. Its movement and attack remain native. */
public final class CreeperRetaliation extends TargetGoal {
    private UUID shooterId;

    private CreeperRetaliation(Mob creeper) {
        super(creeper, true);
        setFlags(java.util.EnumSet.of(Goal.Flag.TARGET));
        setUnseenMemoryTicks(100);
    }

    static void damaged(LivingDamageEvent.Post event) {
        if (event.getNewDamage() <= 0 || !(event.getEntity() instanceof Mob creeper)
                || !(creeper.level() instanceof ServerLevel) || !creeper.isAlive()
                || !MilitaryHostility.creeper(creeper)
                || !(event.getSource().getDirectEntity() instanceof Projectile projectile)
                || !(projectile.getOwner() instanceof Villager shooter) || !archer(shooter)
                || !creeper.canAttack(shooter)) return;
        var goal = find(creeper);
        if (goal == null) {
            goal = new CreeperRetaliation(creeper);
            creeper.targetSelector.addGoal(0, goal);
        }
        goal.shooterId = shooter.getUUID();
    }

    public static boolean permits(Mob mob, LivingEntity target) {
        if (!(target instanceof Villager shooter) || !archer(shooter)) return false;
        var goal = find(mob);
        return goal != null && shooter.getUUID().equals(goal.shooterId);
    }

    private static CreeperRetaliation find(Mob mob) {
        for (var wrapped : mob.targetSelector.getAvailableGoals()) {
            if (wrapped.getGoal() instanceof CreeperRetaliation goal) return goal;
        }
        return null;
    }

    private static boolean archer(Villager shooter) {
        return shooter.isAlive() && Military.isSoldier(shooter)
                && MilitaryRole.of(Military.station(shooter)) == MilitaryRole.ARCHER;
    }

    private LivingEntity validShooter() {
        if (shooterId == null || !(mob.level() instanceof ServerLevel level)
                || !(level.getEntity(shooterId) instanceof Villager shooter) || !archer(shooter)
                || !mob.canAttack(shooter) || mob.distanceToSqr(shooter) > getFollowDistance() * getFollowDistance()) {
            shooterId = null;
            return null;
        }
        return shooter;
    }

    @Override
    public boolean canUse() {
        return validShooter() != null;
    }

    @Override
    public void start() {
        super.start();
        targetMob = validShooter();
        if (targetMob != null) mob.setTarget(targetMob);
    }

    @Override
    public boolean canContinueToUse() {
        var shooter = validShooter();
        if (shooter == null) return false;
        if (targetMob != shooter) {
            super.start();
            targetMob = shooter;
        }
        if (mob.getTarget() != targetMob) mob.setTarget(targetMob);
        return mob.getTarget() == targetMob && super.canContinueToUse();
    }

    @Override
    public void stop() {
        shooterId = null;
        super.stop();
    }
}
