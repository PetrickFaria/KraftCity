package br.com.kraftcity.military;

import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.ResidentialLadderRoute;
import br.com.kraftcity.logistics.DiscardBinding;
import br.com.kraftcity.logistics.DiscardChests;
import br.com.kraftcity.logistics.DiscardLids;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

final class MilitaryDiscard {
    private static final Map<Villager, Attempt> ATTEMPTS = new WeakHashMap<>();
    private record Attempt(BlockPos chest, Vec3 position, long lastProgress, long retryAt, Path walkingPath) {
        void stopWalking(Villager worker) {
            if (walkingPath != null && worker.getNavigation().getPath() == walkingPath) {
                worker.getNavigation().stop();
                worker.getMoveControl().setWait();
            }
        }
    }

    static void interrupt(Villager soldier) { ATTEMPTS.remove(soldier); }

    static boolean tick(ServerLevel level,EmploymentData.Station station,Villager worker,MilitaryArea area,Player owner,boolean resting) {
        var target = DiscardBinding.boundPosition(level, station);
        if (target == null || station.isEmpty()) return false;
        boolean following = !resting && Military.mode(station) == Military.Mode.FOLLOW;
        if (following && (owner == null || !area.contains(owner.position()) || worker.distanceToSqr(owner) > 49)) return false;

        var offers = new int[SoldierMenu.STORAGE];
        int reserve = MilitaryRole.of(station) == MilitaryRole.ARCHER ? MilitaryAmmo.LIMIT : 0;
        for (int i = 0; i < offers.length; i++) {
            var stack = station.getItem(i);
            int kept = MilitaryAmmo.arrow(stack) ? Math.min(reserve, stack.getCount()) : 0;
            reserve -= kept;
            offers[i] = stack.getCount() - kept;
        }
        if (!DiscardChests.hasOffers(offers)) {
            interrupt(worker);
            return false;
        }
        long now = level.getGameTime();
        var attempt = ATTEMPTS.get(worker);
        if (attempt == null || !target.equals(attempt.chest()))
            attempt = new Attempt(target, worker.position(), now, now, null);
        if (now < attempt.retryAt()) return false;
        if (worker.distanceToSqr(attempt.position()) > 1)
            attempt = new Attempt(target, worker.position(), now, now, attempt.walkingPath());
        if (now - attempt.lastProgress() < 100 && visit(level,station,worker,area,owner,following,target,offers)) {
            var path = worker.getNavigation().getPath();
            if (path != attempt.walkingPath()) {
                attempt = new Attempt(target, attempt.position(), attempt.lastProgress(), now, path);
            }
            ATTEMPTS.put(worker, attempt);
            return true;
        }
        attempt.stopWalking(worker);
        ATTEMPTS.put(worker, new Attempt(target, worker.position(), now + 100, now + 100, null));
        return false;
    }

    private static boolean visit(ServerLevel level,EmploymentData.Station station,Villager worker,MilitaryArea area,
                                 Player owner,boolean following,net.minecraft.core.BlockPos target,int[] offers){
        var center=Vec3.atCenterOf(target);
        if(!level.hasChunkAt(target)||following&&owner.distanceToSqr(center)>25
            ||!DiscardChests.accepts(level,station,worker,target,offers))return false;
        var horse=MilitaryMount.ridden(worker);
        var traveler = horse == null ? worker : horse;
        if (traveler.distanceToSqr(center) <= (horse == null ? 3 : 6.25)
                && DiscardLids.accessible(level,worker,target)) {
            if (horse == null) worker.getNavigation().stop();
            else MilitaryMount.brake(horse);
            int before=java.util.Arrays.stream(offers).sum();
            DiscardChests.deposit(level,station,worker,target,offers,"military_discard");
            return java.util.Arrays.stream(offers).sum()<before;
        }
        boolean walkingGuard = horse == null && Military.mode(station) == Military.Mode.GUARD;
        if (walkingGuard && worker.getBlockY() - target.getY() >= 2 && area.contains(center)) {
            var post = station.pos.above();
            if (worker.distanceToSqr(Vec3.atBottomCenterOf(post)) <= 16
                    && ResidentialLadderRoute.startWorkplace(level,worker,post,false,MilitaryArea.WALK)) return true;
        }
        for(var side:Direction.Plane.HORIZONTAL){
            // A horse centered on an adjacent block intersects a full chest.
            var beside=target.relative(side,horse == null ? 1 : 2);
            for(var feet:new BlockPos[]{beside,beside.below()}){
                var destination=Vec3.atBottomCenterOf(feet);
                if((!following||owner.distanceToSqr(destination)<=49)&&traveler.distanceToSqr(destination)>.25
                    &&(horse==null?(walkingGuard?area.walkToGuardDiscard(worker,destination):area.move(worker,destination,MilitaryArea.WALK))
                        :MilitaryMount.approachDiscard(level,horse,area,feet)))return true;
            }
        }
        return false;
    }

    private MilitaryDiscard(){}
}
