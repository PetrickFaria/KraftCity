package br.com.kraftcity.military;

import br.com.kraftcity.employment.EmploymentData;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

final class MilitaryWater {
    private static final WeakHashMap<Villager, Swim> SWIMMING = new WeakHashMap<>();
    private record Swim(boolean couldFloat, long retryAt, long lastWet, boolean expandSearch, BlockPos bank) {}

    private MilitaryWater() {}

    static void clear(Villager soldier) {
        var previous = SWIMMING.remove(soldier);
        if (previous == null) return;
        soldier.getNavigation().setCanFloat(previous.couldFloat());
        soldier.getNavigation().stop();
    }

    static boolean handle(ServerLevel level, EmploymentData.Station station, Villager soldier,
                          MilitaryArea area, Player leader) {
        var navigation = soldier.getNavigation();
        var previous = SWIMMING.get(soldier);
        long now = level.getGameTime();
        boolean wet = soldier.isInWaterOrBubble();
        // The feet can clear the surface on every bob while still over the pool.
        boolean crossingSurface = previous != null && !soldier.isOnGround() && now - previous.lastWet() <= 12;
        if ((!wet && !crossingSurface) || soldier.isPassenger() || soldier.isNoAi()) {
            clear(soldier);
            return false;
        }
        if (previous == null) {
            previous = new Swim(navigation.canFloat(), Long.MIN_VALUE, now, false, null);
            navigation.setCanFloat(true);
            navigation.stop();
            soldier.stopUsingItem();
            station.military.remove("drawAt");
        }
        if (wet) {
            soldier.getJumpControl().jump();
            if (soldier.getFluidHeight(FluidTags.WATER) > .3) {
                var motion = soldier.getDeltaMovement();
                if (motion.y < .075) soldier.setDeltaMovement(motion.x, .075, motion.z);
            }
        }

        var bank = previous.bank();
        long retryAt = previous.retryAt();
        boolean expand = previous.expandSearch();
        if (now >= retryAt) {
            boolean following = leader != null && area.contains(leader.position())
                    && soldier.distanceToSqr(leader) > 49
                    && area.move(soldier, leader.position(), MilitaryArea.WALK);
            if (following) {
                var target = navigation.getTargetPos();
                bank = target != null && dryBank(level, target) ? target.immutable() : null;
            } else if (bank == null || !surfaceRoute(level, soldier, bank)) {
                bank = seekBank(level, soldier, area, expand ? 32 : 10);
            }
            boolean active = following || bank != null;
            expand = !active && !expand;
            retryAt = now + (active || expand ? 20 : 80);
        }

        if (bank != null && surfaceRoute(level, soldier, bank)) {
            moveToBank(soldier, bank, wet);
        } else if (wet && navigation.isInProgress()) {
            var path = navigation.getPath();
            var next = path.getEntityPosAtNode(soldier, path.getNextNodeIndex());
            var delta = next.subtract(soldier.position());
            var forward = new Vec3(delta.x, 0, delta.z).normalize().scale(.08);
            if (level.noCollision(soldier, soldier.getBoundingBox().move(forward))) {
                var motion = soldier.getDeltaMovement();
                soldier.setDeltaMovement(forward.x, motion.y, forward.z);
            }
        }
        SWIMMING.put(soldier, new Swim(previous.couldFloat(), retryAt, wet ? now : previous.lastWet(), expand, bank));
        return true;
    }

    private static void moveToBank(Villager soldier, BlockPos bank, boolean wet) {
        var delta = Vec3.atBottomCenterOf(bank).subtract(soldier.position());
        var forward = new Vec3(delta.x, 0, delta.z).normalize().scale(.11);
        var motion = soldier.getDeltaMovement();
        double rise = wet && delta.y > .05 ? Math.max(motion.y, .19) : motion.y;
        soldier.setDeltaMovement(forward.x, rise, forward.z);
    }

    private static boolean surfaceRoute(ServerLevel level, Villager soldier, BlockPos bank) {
        if (!dryBank(level, bank)) return false;
        var delta = Vec3.atBottomCenterOf(bank).subtract(soldier.position());
        if (delta.y < -.65 || delta.y > 1.15 || delta.horizontalDistanceSqr() > 64) return false;
        // Check room for the whole villager along the surface and atop the bank.
        var up = new Vec3(0, Math.max(0, delta.y), 0);
        int steps = Math.max(1, (int)Math.ceil(delta.horizontalDistance() * 2));
        for (int step = 0; step <= steps; step++) {
            var offset = up.add(delta.x * step / steps, 0, delta.z * step / steps);
            if (!level.hasChunkAt(new BlockPos(soldier.position().add(offset)))
                    || !level.noCollision(soldier, soldier.getBoundingBox().move(offset))) return false;
        }
        return true;
    }

    private static boolean dryBank(ServerLevel level, BlockPos cell) {
        return level.hasChunkAt(cell) && level.getFluidState(cell).isEmpty()
                && level.getFluidState(cell.above()).isEmpty()
                && level.getBlockState(cell).getCollisionShape(level, cell).isEmpty()
                && level.getBlockState(cell.above()).getCollisionShape(level, cell.above()).isEmpty()
                && level.getBlockState(cell.below()).isFaceSturdy(level, cell.below(), Direction.UP);
    }

    private static BlockPos seekBank(ServerLevel level, Villager soldier, MilitaryArea area, int radius) {
        var origin = soldier.blockPosition();
        var banks = new ArrayList<BlockPos>();
        for (var cell : BlockPos.betweenClosed(origin.offset(-radius, -1, -radius), origin.offset(radius, 3, radius))) {
            if (area.contains(Vec3.atBottomCenterOf(cell)) && dryBank(level, cell)) banks.add(cell.immutable());
        }
        banks.sort(Comparator.comparingDouble(cell -> soldier.distanceToSqr(Vec3.atBottomCenterOf(cell))));
        for (var bank : banks.stream().limit(20).toList()) {
            var landing = Vec3.atBottomCenterOf(bank);
            if (surfaceRoute(level, soldier, bank) || area.move(soldier, landing, MilitaryArea.WALK)) return bank;
        }
        return null;
    }
}
