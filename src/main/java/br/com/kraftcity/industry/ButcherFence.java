package br.com.kraftcity.industry;

import net.minecraft.core.registries.BuiltInRegistries;

import br.com.kraftcity.commerce.SpecialtyWork;
import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.residenciasaldeoes.mixin.MobGoalsAccessor;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class ButcherFence {
    private static final String PLANKS = "butcher_planks";
    private static final String STICKS = "butcher_sticks";
    private static final String FENCES = "butcher_fences";
    private static final String GATE = "butcher_gate";
    private static final String SUPPLY = "husbandry_fence_parts";
    private static final String RETIRED_STOCK = "husbandry_retired_stock";
    private static final List<String> OLD_TASK = List.of(PLANKS,STICKS,FENCES,GATE,SUPPLY,"fence_piece_credit",
            "fence_credit_species","husbandry_fence_placements","husbandry_previous_radius","husbandry_logs_needed");
    private static final double GATE_LANDING_TOLERANCE = .55;
    private static final int CROSSING_TICKS=80;
    private static final int RECOVERY_PATH_LIMIT = 64;
    private static final int RECOVERY_APPROACH_TICKS_PER_BLOCK = 20;
    private record GatePass(UUID animal,long expires){}
    private static final Map<ServerLevel,Map<BlockPos,GatePass>> EVICTIONS=new WeakHashMap<>();
    private record GateCrossing(BlockPos gate, Direction direction, BlockPos exit) {}
    private record EvictionPlan(BlockPos destination, GateCrossing crossing, long expires, boolean extendedRecovery) {}
    private static final Map<Animal,EvictionPlan> EVICTION_MOVEMENT=new WeakHashMap<>();
    private static final Map<Animal,Long> EVICTION_RETRY=new WeakHashMap<>();
    private static final AbstractContainerMenu CRAFTING = new AbstractContainerMenu(null, -1) {
        @Override public boolean stillValid(net.minecraft.world.entity.player.Player player) { return false; }
        @Override public ItemStack quickMoveStack(net.minecraft.world.entity.player.Player player, int slot) { return ItemStack.EMPTY; }
    };

    private ButcherFence() {}

    private static ItemStack stock(EmploymentData.Station station, String key) {
        return br.com.kraftcity.persistence.ItemStackNbt.read(station.industry.getCompoundOrEmpty(key));
    }

    private static void store(EmploymentData.Station station, String key, ItemStack stack) {
        if (stack.isEmpty()) station.industry.remove(key);
        else station.industry.put(key, br.com.kraftcity.persistence.ItemStackNbt.write(stack));
        station.setChanged();
    }

    static ItemStack craft(ServerLevel level, ItemStack... input) {
        var cells=net.minecraft.core.NonNullList.withSize(9,ItemStack.EMPTY);
        for(int i=0;i<input.length;i++)cells.set(i,input[i].copy());
        var grid=net.minecraft.world.item.crafting.CraftingInput.ofPositioned(3,3,cells).input();
        return level.getServer().getRecipeManager().getRecipeFor(RecipeType.CRAFTING,grid,level)
                .map(net.minecraft.world.item.crafting.RecipeHolder::value)
                .filter(recipe->recipe.getRemainingItems(grid).stream().allMatch(ItemStack::isEmpty))
                .map(recipe->recipe.assemble(grid,level.registryAccess())).orElse(ItemStack.EMPTY);
    }

    private static ItemStack product(ServerLevel level, ItemStack planks, boolean gate) {
        var stick = new ItemStack(Items.STICK);
        return gate ? craft(level, stick, planks, stick, stick, planks, stick)
                    : craft(level, planks, stick, planks, planks, stick, planks);
    }

    private static ItemStack usablePlanks(ServerLevel level, ItemStack log) {
        if (!log.is(ItemTags.LOGS)) return ItemStack.EMPTY;
        var planks = craft(level, log);
        if (!planks.is(ItemTags.PLANKS)) return ItemStack.EMPTY;
        var fence = product(level, planks, false);
        var gate = product(level, planks, true);
        if (!(fence.getItem() instanceof BlockItem rail) || !rail.getBlock().defaultBlockState().is(BlockTags.FENCES)
                || !(gate.getItem() instanceof BlockItem entry) || !(entry.getBlock() instanceof FenceGateBlock)) return ItemStack.EMPTY;
        return planks;
    }

    private static boolean canBuild(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(pos)
                || !level.isEmptyBlock(pos) || !level.isEmptyBlock(pos.above())
                || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) return false;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            var nearby = level.getBlockState(pos.relative(side));
            if (nearby.getBlock() instanceof net.minecraft.world.level.block.DoorBlock) return false;
        }
        return true;
    }

    static boolean builds(Profession profession){
        return profession==Profession.SHEPHERD;
    }

    static void retire(ServerLevel level,EmploymentData.Station station){
        if(station.profession!=Profession.BUTCHER&&station.profession!=Profession.BREEDER)return;
        var state=station.industry;
        var stock=state.getListOrEmpty(RETIRED_STOCK);
        boolean changed=false;
        if(OLD_TASK.stream().anyMatch(state::contains)){
            for(var key:List.of(PLANKS,STICKS,FENCES,GATE))saveRetired(stock,stock(station,key));
            for(var item:reservedPieces(station))saveRetired(stock,item);
            saveRetired(stock,remainingPieces(level,station));
            OLD_TASK.forEach(state::remove);
            var alerts=state.getCompoundOrEmpty("alerts");
            for(var key:List.of("fence_gate","fence_terrain","fence_access"))alerts.remove(key);
            changed=true;
        }
        for(int i=stock.size()-1;i>=0;i--){
            var item=br.com.kraftcity.persistence.ItemStackNbt.read(stock.getCompoundOrEmpty(i));
            if(item.isEmpty()||IndustrialWork.insert(station,item,true)){
                stock.remove(i);
                changed=true;
            }
        }
        if(changed){
            if(stock.isEmpty())state.remove(RETIRED_STOCK);
            else state.put(RETIRED_STOCK,stock);
            station.setChanged();
        }
    }

    private static void saveRetired(ListTag stock,ItemStack item){
        if(!item.isEmpty())stock.add(br.com.kraftcity.persistence.ItemStackNbt.write(item));
    }

    static boolean tick(ServerLevel level, EmploymentData.Station station, Villager worker) {
        if(!builds(station.profession))return false;
        int r = IndustrialRules.size(level, station) / 2 + 1;
        int y = fenceHeight(level, station, r);
        var center = station.pos.atY(y);
        var perimeter = new ArrayList<BlockPos>();
        var openings = new ArrayList<BlockPos>();
        var gates = new ArrayList<BlockPos>();
        for (int x = -r; x <= r; x++) {
            for (int z = -r; z <= r; z++) {
                if (Math.abs(x) != r && Math.abs(z) != r) continue;
                var pos = center.offset(x, 0, z);
                if (!level.hasChunkAt(pos)) return false;
                var state = level.getBlockState(pos);
                if (state.getBlock() instanceof FenceGateBlock) gates.add(pos);
                if (state.is(BlockTags.FENCES) || state.getBlock() instanceof FenceGateBlock) continue;
                if (canBuild(level, pos)) openings.add(pos);
                perimeter.add(pos);
            }
        }
        Direction front=level.getBlockState(station.pos).getValue(br.com.kraftcity.employment.WorkBlock.FACING);
        boolean hasGate = gates.stream().anyMatch(pos->usableGate(level,center,pos,r));
        if (perimeter.isEmpty()) {
            if(relocateGate(level,station,worker,center,r,gates,front))return true;
            if(hasGate){
                if(station.industry.contains("husbandry_previous_radius")){
                    station.industry.remove("husbandry_previous_radius");
                    station.setChanged();
                }
                return recoverOldFence(level,station,worker,center,r,gates);
            }
            var frontCenter=center.relative(front,r);
            var side=front.getClockWise();
            for(int offset=1-r;offset<r;offset++){
                var pos=frontCenter.relative(side,offset);
                if(ownedRail(level,station,pos))openings.add(pos);
            }
        }
        if (openings.size() < perimeter.size())
            IndustrialWork.alert(level, station, "fence_terrain", "Há posições do cercado bloqueadas ou sem apoio no nível do posto.");
        var gatePos = hasGate ? null : gateSite(level, center, r, openings, front);
        if (!hasGate && gatePos == null) {
            IndustrialWork.alert(level, station, "fence_gate", "O perímetro externo tem obstáculos, desníveis ou falta de apoio junto à passagem.");
            return false;
        }
        if (openings.isEmpty()) return false;
        boolean gate = gatePos != null;
        String productKey = gate ? GATE : FENCES;
        int fencesNeeded=perimeter.isEmpty()?0:openings.size()-(gate?1:0);
        int readiness=prepare(level,station,worker,fencesNeeded,gate);
        if(readiness<=0)return readiness==0;
        var stack=stock(station,productKey);
        if(stack.isEmpty()){
            stack=takeReserved(station,gate);
            if(stack.isEmpty())return true;
        }
        var targets = new ArrayList<BlockPos>();
        if (gate) targets.add(gatePos);
        else {
            openings.sort(Comparator.comparingInt((BlockPos pos)->pos.getZ()).thenComparingInt(pos->
                ((pos.getZ()-center.getZ()+r)&1)==0?pos.getX():-pos.getX()));
            for (var opening : openings) {
                if (!workStands(level,opening).isEmpty()
                        && level.getEntities(worker, placementVolume(opening)).isEmpty()) targets.add(opening);
            }
        }
        if (targets.isEmpty()) return false;

        for (var target : targets) {
            if (worker.getBoundingBox().intersects(placementVolume(target))) {
                for(var stand:workStands(level,target))
                    if(gateLanding(level,worker,stand)==0)return true;
            }
            // Either side of the enclosure is a valid work position if the villager can reach the opening.
            var targetCenter=Vec3.atCenterOf(target);
            if(worker.distanceToSqr(targetCenter)<=4.5 && FarmerLogistics.visible(level,worker,targetCenter,target)
                    && place(level,station,worker,stack,target,r,gate,productKey)) {
                worker.getNavigation().stop();
                return true;
            }
        }
        var workerPos = worker.blockPosition();
        boolean outside=Math.abs(workerPos.getX()-center.getX())>r||Math.abs(workerPos.getZ()-center.getZ())>r;
        boolean requiresExterior=targets.stream().flatMap(pos->workStands(level,pos).stream())
            .noneMatch(stand->Math.abs(stand.getX()-center.getX())<r&&Math.abs(stand.getZ()-center.getZ())<r);
        if(leaveFenceTop(level,worker,center,r,requiresExterior))return true;
        if(outside!=requiresExterior&&crossGates(level,worker,center,r,gates,requiresExterior,null)==0)return true;
        for (var target : targets) {
            if (!vacant(level, target)) continue;
            var stands=workStands(level,target);
            stands.sort(Comparator.comparingDouble(stand->stand.distToCenterSqr(worker.position())));
            for(var stand:stands){
                int travel=FarmerLogistics.approachWalkableCell(level,worker,stand);
                if(travel==0)return true;
                if(travel>0&&place(level,station,worker,stack,target,r,gate,productKey))return true;
            }
        }
        IndustrialWork.alert(level, station, "fence_access", "Há posições do cercado sem acesso seguro para construção.");
        return false;
    }

    static void forgetPlacement(ServerLevel level, BlockPos position){
        String key=Long.toString(position.asLong());
        for(var station:EmploymentData.get(level).stations()){
            if(!station.at(level,station.pos)||!builds(station.profession))continue;
            var owned=station.industry.getCompoundOrEmpty("husbandry_fence_placements");
            if(!owned.contains(key))continue;
            owned.remove(key);
            station.setChanged();
        }
    }

    private static boolean recoverOldFence(ServerLevel level,EmploymentData.Station station,Villager worker,
                                           BlockPos center,int radius,List<BlockPos> gates){
        var owned=station.industry.getCompoundOrEmpty("husbandry_fence_placements");
        var placements=new ArrayList<>(owned.keySet());
        placements.sort(Comparator.comparingDouble(key->BlockPos.of(Long.parseLong(key)).distToCenterSqr(worker.position())));
        for(String key:placements){
            var pos=BlockPos.of(Long.parseLong(key));
            if(Math.abs(pos.getY()-center.getY())>2||Math.max(Math.abs(pos.getX()-center.getX()),Math.abs(pos.getZ()-center.getZ()))>=radius)continue;
            if(!level.hasChunkAt(pos))continue;
            var state=level.getBlockState(pos);
            if(!owned.getStringOr(key, "").equals(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString())){
                owned.remove(key);
                station.setChanged();
                continue;
            }
            if(!vacant(level,pos))continue;
            var item=new ItemStack(state.getBlock());
            if(!IndustrialWork.insert(station,item,false))return false;
            var target=Vec3.atCenterOf(pos);
            if(worker.distanceToSqr(target)>4.5||!FarmerLogistics.visible(level,worker,target,pos)){
                double distance=Math.max(Math.abs(worker.getX()-center.getX()-.5),Math.abs(worker.getZ()-center.getZ()-.5));
                int oldRadius=Math.max(Math.abs(pos.getX()-center.getX()),Math.abs(pos.getZ()-center.getZ()));
                if(crossGates(level,worker,center,radius,gates,distance<=oldRadius,pos)>=0
                        ||FarmerLogistics.approachCell(level,worker,pos,true)==0)return true;
                if(outsideRing(center,worker.blockPosition(),radius)
                    &&crossGates(level,worker,center,radius,gates,false,null)>=0)return true;
                continue;
            }
            if(!station.industry.getListOrEmpty("butcher_herd").isEmpty()){
                var open=gates.stream().filter(gate->level.getBlockState(gate).getBlock() instanceof FenceGateBlock
                    &&level.getBlockState(gate).getValue(FenceGateBlock.OPEN)).findFirst().orElse(null);
                if(open!=null){
                    if(worker.distanceToSqr(Vec3.atCenterOf(open))<9)
                        FarmerLogistics.approachWalkableCell(level,worker,open.relative(inward(center,open,radius),2));
                    return true;
                }
            }
            if(!IndustrialWork.breakAllowed(level,station,worker,pos)||level.getBlockState(pos)!=state||!vacant(level,pos))continue;
            if(!level.removeBlock(pos,false))continue;
            owned.remove(key);
            if(!IndustrialWork.insert(station,item,true))Block.popResource(level,pos,item);
            station.setChanged();
            return true;
        }
        return false;
    }

    static boolean returnInside(ServerLevel level,EmploymentData.Station station,Villager worker){
        if(IndustrialWork.area(level,station).contains(worker.position()))return false;
        int floor=station.industry.contains("butcher_fence_y")?station.industry.getIntOr("butcher_fence_y", 0):station.pos.getY()+1;
        var center=station.pos.atY(floor);
        for(var direction:Direction.Plane.HORIZONTAL)
            if(FarmerLogistics.approachWalkableCell(level,worker,center.relative(direction,2))==0)return true;
        return false;
    }

    static Direction manualGateInward(EmploymentData.Station station,BlockPos gate,net.minecraft.world.level.block.state.BlockState state,AABB area){
        var facing=state.getValue(FenceGateBlock.FACING);
        if(!area.inflate(2,0,2).contains(Vec3.atBottomCenterOf(gate)))return null;
        var toward=station.pos.subtract(gate);
        int projection=toward.getX()*facing.getStepX()+toward.getZ()*facing.getStepZ();
        if(projection==0)return null;
        var inward=projection>0?facing:facing.getOpposite();
        return area.contains(Vec3.atBottomCenterOf(gate.relative(inward,2)))
                &&!area.contains(Vec3.atBottomCenterOf(gate.relative(inward.getOpposite(),2)))?inward:null;
    }

    static Boolean evictionBlocked(ServerLevel level,BlockPos gate,Animal animal){
        var passes=EVICTIONS.get(level);
        if(passes==null)return null;
        var pass=passes.get(gate);
        if(pass==null)return null;
        if(level.getGameTime()>=pass.expires){
            passes.remove(gate);
            return null;
        }
        return !pass.animal.equals(animal.getUUID());
    }

    private static final String EVICTION_LEASES="herd_gate_leases";
    private record Guide(UUID animal, long until) {}
    private static final Map<Villager, Guide> GUIDING = new java.util.WeakHashMap<>();

    static boolean guiding(ServerLevel level, Villager worker, Animal animal) {
        var guide = GUIDING.get(worker);
        return guide != null && guide.until > level.getGameTime() && guide.animal.equals(animal.getUUID());
    }

    static void cancelGuide(ServerLevel level,Animal animal){
        var plan=EVICTION_MOVEMENT.remove(animal);
        if(plan==null)return;
        animal.getNavigation().stop();
        if(plan.crossing()==null)return;
        var passes=EVICTIONS.get(level);
        if(passes==null)return;
        var gate=plan.crossing().gate();
        var pass=passes.get(gate);
        if(pass!=null&&pass.animal().equals(animal.getUUID()))passes.remove(gate);
    }

    static boolean evict(ServerLevel level,EmploymentData.Station station,Villager worker,Animal animal){
        var area = IndustrialWork.area(level, station);
        return guideThroughManualGate(level,station,worker,animal,false,area,manualGates(level,station,area));
    }

    static boolean returnBreeder(ServerLevel level,EmploymentData.Station station,Villager worker,Animal animal,
                                 AABB area,List<BlockPos> gates){
        return guideThroughManualGate(level,station,worker,animal,true,area,gates);
    }

    static boolean crossingGate(ServerLevel level, Animal animal) {
        var plan = EVICTION_MOVEMENT.get(animal);
        return plan != null && plan.crossing() != null && plan.expires() > level.getGameTime();
    }

    private static boolean guideThroughManualGate(ServerLevel level,EmploymentData.Station station,Villager worker,
                                                  Animal animal,boolean returning,AABB area,List<BlockPos> gates){
        if(EVICTION_RETRY.getOrDefault(animal,Long.MIN_VALUE)>level.getGameTime())return false;
        gates.sort(Comparator.comparingDouble(gate->gate.distToCenterSqr(animal.position())));
        for(var gate:gates){
            if(Boolean.TRUE.equals(evictionBlocked(level,gate,animal)))continue;
            var inside=manualGateInward(station,gate,level.getBlockState(gate),area);
            if(inside==null)continue;
            var direction=returning?inside:inside.getOpposite();
            var approach=direction.getOpposite();
            var landing=passageEnd(level,gate.relative(approach),approach);
            var exit=passageEnd(level,gate.relative(direction,2),direction);
            if(exit==null)exit=passageEnd(level,gate.relative(direction),direction);
            if(landing==null||exit==null||returning&&!area.contains(Vec3.atBottomCenterOf(exit)))continue;
            var nav=animal.getNavigation();
            var crossing=new GateCrossing(gate,direction,exit);
            var movement=EVICTION_MOVEMENT.get(animal);
            if(movement!=null&&crossing.equals(movement.crossing())){
                var passes=EVICTIONS.get(level);
                if(passes!=null&&Boolean.FALSE.equals(evictionBlocked(level,gate,animal))){
                    reserveCrossing(level,station,worker,animal,gate,passes);
                    requestEvictionMovement(level,animal,exit,crossing);
                    return guide(level,worker,animal);
                }
            }
            var lane = animalCrossingLane(animal, landing, exit);
            if(worker.distanceToSqr(animal)>9&&worker.distanceToSqr(Vec3.atCenterOf(gate))>6.25){
                if (animal.distanceToSqr(Vec3.atBottomCenterOf(landing)) <= 2.25
                        && approachClearGateSide(level, worker, gate, landing, approach, lane)) return guide(level, worker, animal);
                if(FarmerLogistics.approachLivestock(level,worker,animal)==0)return guide(level,worker,animal);
                if(returning&&FarmerLogistics.approachWalkableCell(level,worker,gate.relative(inside))==0)
                    return guide(level,worker,animal);
                continue;
            }
            if(!IndustrialWork.allowed(level,station,worker,animal.blockPosition(),animal,"guide_herd"))continue;
            if (alignOffCenterAnimal(level, animal, gate, approach, movement)) return guide(level,worker,animal);
            if(animal.distanceToSqr(Vec3.atBottomCenterOf(landing))>2.25){
                boolean continuingRecovery = returning && movement != null && movement.extendedRecovery()
                        && landing.equals(movement.destination()) && movement.expires() > level.getGameTime();
                double normalRange = Math.max(16, animal.getAttributeValue(Attributes.FOLLOW_RANGE));
                boolean extendedRecovery = continuingRecovery || returning
                        && animal.distanceToSqr(Vec3.atBottomCenterOf(landing)) > normalRange * normalRange;
                var path = continuingRecovery ? null : animalApproachPath(animal, landing, extendedRecovery);
                if (continuingRecovery || path != null && path.canReach()) {
                    requestEvictionMovement(level, animal, landing, null, extendedRecovery);
                    return guide(level,worker,animal);
                }
                continue;
            }
            if(worker.distanceToSqr(Vec3.atCenterOf(gate))>6.25||worker.getBoundingBox().intersects(lane)){
                if(approachClearGateSide(level,worker,gate,landing,approach,lane))return guide(level,worker,animal);
                continue;
            }
            boolean wasClosed=!level.getBlockState(gate).getValue(FenceGateBlock.OPEN);
            if(!br.com.kraftcity.employment.WorkerGates.openFenceGate(level,worker,gate))continue;
            if(wasClosed || returning)rememberGateLease(station,gate);
            var passes=EVICTIONS.computeIfAbsent(level,key->new java.util.HashMap<>());
            passes.put(gate,new GatePass(animal.getUUID(),level.getGameTime()+40));
            var path=nav.createPath(exit,0);
            if(steerThroughGate(level,animal,crossing)||path!=null&&path.canReach()){
                if(station.profession==Profession.BUTCHER)rememberGateLease(station,gate);
                reserveCrossing(level,station,worker,animal,gate,passes);
                requestEvictionMovement(level,animal,exit,crossing);
                worker.getNavigation().stop();
                return guide(level,worker,animal);
            }
            // Keep the opening exclusive until the normal gate lease closes it.
        }
        if(returning)return false;
        if(gates.isEmpty()&&area.contains(animal.position())&&guideToOpenExit(level,station,worker,animal,area))return true;
        IndustrialWork.alert(level,station,"herd_exit","Animal excedente aguardando uma saída segura pelo portão.");
        return false;
    }

    private static boolean alignOffCenterAnimal(ServerLevel level, Animal animal, BlockPos gate,
                                                Direction approach, EvictionPlan movement) {
        if (animal.getBbWidth() < .8 || level.getBlockState(gate).getValue(FenceGateBlock.OPEN)) return false;
        var coordinates = animal.position().subtract(Vec3.atBottomCenterOf(gate));
        var axis = Vec3.atLowerCornerOf(approach.getUnitVec3i());
        double along = coordinates.dot(axis);
        double side = coordinates.subtract(axis.scale(along)).horizontalDistance();
        if (along < 0 || along > 1.5 || side < .65 || side > 2.5 || Math.abs(coordinates.y) > .15) return false;
        var staging = passageEnd(level, gate.relative(approach, 2), approach);
        if (staging == null || animal.distanceToSqr(Vec3.atBottomCenterOf(staging)) <= .36) return false;
        if (movement != null && movement.crossing() == null && staging.equals(movement.destination())) return true;
        // Move away from the fence before turning, so broad mobs clear the side posts.
        var path = animal.getNavigation().createPath(staging, 0);
        if (path == null || !path.canReach()) return false;
        requestEvictionMovement(level, animal, staging, null);
        return true;
    }

    private static AABB animalCrossingLane(Animal animal,BlockPos landing,BlockPos exit){
        var landingCenter=Vec3.atBottomCenterOf(landing);
        var exitCenter=Vec3.atBottomCenterOf(exit);
        double halfWidth=animal.getBbWidth()*.5+.1;
        return new AABB(landingCenter,exitCenter).inflate(halfWidth,0,halfWidth)
            .expandTowards(0,animal.getBbHeight(),0);
    }

    private static boolean approachClearGateSide(ServerLevel level,Villager worker,BlockPos gate,
                                                  BlockPos landing,Direction approach,AABB lane){
        // Clear the lane from the side the worker already occupies. Otherwise a
        // worker inside the pen can try to walk into the livestock waiting outside.
        var fromGate = worker.position().subtract(Vec3.atBottomCenterOf(gate));
        if (fromGate.dot(Vec3.atLowerCornerOf(approach.getUnitVec3i())) < 0) {
            approach = approach.getOpposite();
            landing = passageEnd(level, gate.relative(approach), approach);
            if (landing == null) return false;
        }
        var left = approach.getCounterClockWise();
        var right = approach.getClockWise();
        var fartherFromGate = landing.relative(approach);
        // The sides immediately next to a narrow opening can be blocked by fences or livestock.
        var stands = new ArrayList<>(List.of(landing.relative(left), landing.relative(right),
                landing.relative(left, 2), landing.relative(right, 2),
                fartherFromGate.relative(left), fartherFromGate.relative(right)));
        stands.sort(Comparator.comparingDouble(stand -> stand.distToCenterSqr(worker.position())));
        stands.add(fartherFromGate);
        for(var stand:stands){
            var feet=Vec3.atBottomCenterOf(stand);
            if(feet.distanceToSqr(Vec3.atCenterOf(gate))>6.25
                    ||worker.getBoundingBox().move(feet.subtract(worker.position())).intersects(lane))continue;
            var from = worker.position();
            double distance = from.distanceTo(feet);
            if (distance <= 1.25 && Math.abs(from.y - feet.y) < .1
                    && directLanding(level, worker, from, feet, distance)) {
                // A completed path can leave the edge of the worker's body in the animal's lane.
                worker.getNavigation().stop();
                worker.getMoveControl().setWantedPosition(feet.x, feet.y, feet.z,
                        IndustrialWork.professionalSpeed(level, worker));
                return true;
            }
            if (FarmerLogistics.approachGateSide(level, worker, stand) == 0) return true;
        }
        return false;
    }

    private static void reserveCrossing(ServerLevel level,EmploymentData.Station station,Villager worker,
                                        Animal animal,BlockPos gate,Map<BlockPos,GatePass> passes){
        // Keep a valid movement plan usable even if the worker misses a work check.
        long until=level.getGameTime()+CROSSING_TICKS;
        passes.put(gate,new GatePass(animal.getUUID(),until));
        if(java.util.Arrays.stream(station.industry.getLongArray(EVICTION_LEASES).orElseGet(() -> new long[0])).anyMatch(pos->pos==gate.asLong()))
            br.com.kraftcity.employment.WorkerGates.restoreFenceGateLease(level,worker,gate,until);
    }

    private static void rememberGateLease(EmploymentData.Station station,BlockPos gate){
        var leased=station.industry.getLongArray(EVICTION_LEASES).orElseGet(() -> new long[0]);
        if(java.util.Arrays.stream(leased).anyMatch(pos->pos==gate.asLong()))return;
        station.industry.putLongArray(EVICTION_LEASES,java.util.stream.LongStream.concat(
            java.util.Arrays.stream(leased),java.util.stream.LongStream.of(gate.asLong())).toArray());
        station.setChanged();
    }

    static void trackBreederGate(ServerLevel level,EmploymentData.Station station,BlockPos gate){
        if(manualGateInward(station,gate,level.getBlockState(gate),IndustrialWork.area(level,station))!=null)
            rememberGateLease(station,gate);
    }

    static List<BlockPos> manualGates(ServerLevel level,EmploymentData.Station station,AABB area){
        var gates=new ArrayList<BlockPos>();
        var search=area.inflate(2,0,2);
        for(var pos:BlockPos.betweenClosed(BlockPos.containing(search.minX,search.minY,search.minZ),
                BlockPos.containing(search.maxX,search.maxY-1,search.maxZ))){
            if(!level.hasChunkAt(pos))continue;
            var state=level.getBlockState(pos);
            if(state.getBlock() instanceof FenceGateBlock&&manualGateInward(station,pos,state,area)!=null)
                gates.add(pos.immutable());
        }
        return gates;
    }

    static boolean enterSupplyPen(ServerLevel level,EmploymentData.Station station,Villager worker){
        var area=IndustrialWork.area(level,station);
        if(area.contains(worker.position()))return false;
        var gates=manualGates(level,station,area);
        gates.sort(Comparator.comparingDouble(gate->gate.distToCenterSqr(worker.position())));
        for(var gate:gates){
            var state=level.getBlockState(gate);
            if(!(state.getBlock() instanceof FenceGateBlock))continue;
            var direction=manualGateInward(station,gate,state,area);
            if(direction!=null&&crossGate(level,worker,gate,direction,null)>=0)return true;
        }
        return false;
    }

    private static boolean guideToOpenExit(ServerLevel level,EmploymentData.Station station,Villager worker,
                                           Animal animal,AABB area){
        var exits=new ArrayList<BlockPos>();
        var origin=animal.blockPosition();
        for(var direction:Direction.Plane.HORIZONTAL){
            var exit=origin;
            while(area.contains(Vec3.atBottomCenterOf(exit)))exit=exit.relative(direction);
            exits.add(exit);
        }
        exits.sort(Comparator.comparingDouble(exit->exit.distToCenterSqr(animal.position())));
        for(var exit:exits){
            if(!level.hasChunkAt(exit)||!canBuild(level,exit))continue;
            var path=animal.getNavigation().createPath(exit,0);
            if(path==null||!path.canReach())continue;
            if(worker.distanceToSqr(animal)>9)return FarmerLogistics.approachLivestock(level,worker,animal)==0&&guide(level,worker,animal);
            if(!IndustrialWork.allowed(level,station,worker,animal.blockPosition(),animal,"guide_herd"))return false;
            requestEvictionMovement(level,animal,exit,null);
            return guide(level,worker,animal);
        }
        return false;
    }

    private static Path animalApproachPath(Animal animal, BlockPos destination, boolean extendedRecovery) {
        var navigation = animal.getNavigation();
        var path = navigation.createPath(destination, 0);
        if (!extendedRecovery || path != null && path.canReach()) return path;
        int distance = (int) Math.ceil(animal.position().distanceTo(Vec3.atBottomCenterOf(destination)));
        if (distance >= RECOVERY_PATH_LIMIT) return path;

        // A lost animal can be within a reachable street yet beyond its normal AI follow range.
        // Extend this individual search without changing the animal's regular navigation range.
        if (path != null && path == navigation.getPath()) navigation.stop();
        int range = Math.min(RECOVERY_PATH_LIMIT, Math.max(32, distance + 16));
        navigation.setMaxVisitedNodesMultiplier(4);
        try {
            var extended = navigation.createPath(destination, 0, range);
            if (extended == null || !extended.canReach()) return extended;
            int height = animal.getBlockY();
            for (int index = extended.getNextNodeIndex(); index < extended.getNodeCount(); index++) {
                int nextHeight = extended.getNode(index).asBlockPos().getY();
                if (height - nextHeight > 1) return null;
                height = nextHeight;
            }
            return extended;
        } finally {
            navigation.resetMaxVisitedNodesMultiplier();
        }
    }

    private static void requestEvictionMovement(ServerLevel level,Animal animal,BlockPos destination,GateCrossing crossing){
        requestEvictionMovement(level, animal, destination, crossing, false);
    }

    private static void requestEvictionMovement(ServerLevel level, Animal animal, BlockPos destination,
                                                GateCrossing crossing, boolean extendedRecovery) {
        long duration = CROSSING_TICKS;
        if (extendedRecovery) {
            // The approach can outlast a short crossing while the worker walks around the pen.
            // Stalled movement still ends at the goal's regular progress limit.
            int distance = (int) Math.ceil(animal.position().distanceTo(Vec3.atBottomCenterOf(destination)));
            duration += RECOVERY_APPROACH_TICKS_PER_BLOCK * Math.min(distance, RECOVERY_PATH_LIMIT);
        }
        var plan = new EvictionPlan(destination, crossing, level.getGameTime() + duration, extendedRecovery);
        if (EVICTION_MOVEMENT.put(animal, plan) != null) return;
        var goals=((MobGoalsAccessor)animal).kraftcity$goals();
        if(goals.getAvailableGoals().stream().noneMatch(entry->entry.getGoal() instanceof EvictionMovement))
            goals.addGoal(0,new EvictionMovement(level,animal));
    }

    private static final class EvictionMovement extends Goal {
        private final ServerLevel level;
        private final Animal animal;
        private long lastRepath;
        private long lastProgress;
        private BlockPos formerDestination;
        private BlockPos detour;
        private Vec3 progressFrom;

        private EvictionMovement(ServerLevel level,Animal animal){
            this.level=level;
            this.animal=animal;
            setFlags(EnumSet.of(Flag.MOVE,Flag.LOOK));
        }

        @Override public boolean canUse(){
            if(animal.level()!=level)return false;
            var plan=EVICTION_MOVEMENT.get(animal);
            if(plan==null)return false;
            var route=plan.crossing();
            if(level.getGameTime()<plan.expires()&&(route==null||openForAnimal(route)))return true;
            EVICTION_MOVEMENT.remove(animal);
            return false;
        }

        @Override public boolean canContinueToUse(){return canUse();}
        @Override public boolean requiresUpdateEveryTick(){return true;}

        @Override public void start(){
            animal.getNavigation().stop();
            lastRepath=Long.MIN_VALUE;
            formerDestination=null;
            detour=null;
        }

        @Override public void stop(){animal.getNavigation().stop();}

        @Override public void tick(){
            var plan=EVICTION_MOVEMENT.get(animal);
            if(plan==null)return;
            var destination=plan.destination();
            var route=plan.crossing();
            long now=level.getGameTime();
            if(!destination.equals(formerDestination)||animal.position().distanceToSqr(progressFrom)>.04){
                formerDestination=destination;
                progressFrom=animal.position();
                lastProgress=now;
            }
            var navigation=animal.getNavigation();
            if(animal.distanceToSqr(Vec3.atBottomCenterOf(destination))<.10){
                if(route!=null)cancelGuide(level,animal);
                else navigation.stop();
                return;
            }
            if(now-lastProgress>=60){
                cancelGuide(level,animal);
                EVICTION_RETRY.put(animal,now+40);
                return;
            }
            if(route!=null&&steerThroughGate(level,animal,route))return;
            if(!navigation.isDone()&&(destination.equals(navigation.getTargetPos())
                    ||route==null&&detour!=null&&detour.equals(navigation.getTargetPos()))
                    &&(route!=null||FarmerLogistics.clearOfNearbyLivestock(level,animal,navigation.getPath())))return;
            if(lastRepath!=Long.MIN_VALUE&&now<lastRepath+10)return;
            lastRepath=now;
            var path = animalApproachPath(animal, destination, plan.extendedRecovery());
            if(path!=null&&path.canReach()&&(route!=null||FarmerLogistics.clearOfNearbyLivestock(level,animal,path))){
                detour=null;
                navigation.moveTo(path,1);
            }else if(route==null){
                bypassLivestock(destination);
            }
        }

        private void bypassLivestock(BlockPos destination){
            var current=animal.blockPosition();
            var candidates=new ArrayList<BlockPos>();
            for(var direction:Direction.Plane.HORIZONTAL){
                candidates.add(current.relative(direction,2));
                candidates.add(current.relative(direction).relative(direction.getClockWise()));
            }
            candidates.sort(Comparator.comparingDouble(destination::distSqr));
            var navigation=animal.getNavigation();
            navigation.stop();
            for(var candidate:candidates){
                var path=navigation.createPath(candidate,0);
                if(path!=null&&path.canReach()&&FarmerLogistics.clearOfNearbyLivestock(level,animal,path)
                        &&navigation.moveTo(path,1)){
                    detour=candidate;
                    return;
                }
            }
        }

        private boolean openForAnimal(GateCrossing route){
            var state=level.getBlockState(route.gate());
            return state.getBlock() instanceof FenceGateBlock&&state.getValue(FenceGateBlock.OPEN)
                &&Boolean.FALSE.equals(evictionBlocked(level,route.gate(),animal));
        }
    }

    static boolean steerThroughGate(ServerLevel level, Animal animal, BlockPos gate, Direction direction, BlockPos exit) {
        return steerThroughGate(level, animal, new GateCrossing(gate, direction, exit));
    }

    private static boolean steerThroughGate(ServerLevel level,Animal animal,GateCrossing route){
        var start=animal.position();
        var gate=Vec3.atBottomCenterOf(route.gate());
        var axis=Vec3.atLowerCornerOf(route.direction().getUnitVec3i());
        var difference=start.subtract(gate);
        double progress=difference.dot(axis);
        var exit=Vec3.atBottomCenterOf(route.exit());
        double extent=exit.subtract(gate).dot(axis);
        if(Math.abs(difference.y)>.1||progress < -2||progress > extent-.07||route.exit().getY()!=route.gate().getY())return false;
        var centered=gate.add(axis.scale(progress));
        double lateralDistance=start.distanceTo(centered);
        // A normal path can accept an off-center node before a wide animal clears the fence posts.
        double clearance=Math.max(.025,(1-animal.getBbWidth())*.5-.015);
        boolean align=lateralDistance>clearance;
        var destination=align?centered:progress<.7?gate.add(axis.scale(.95)):exit;
        double distance=start.distanceTo(destination);
        if(distance>2.8)return false;
        if(!directLanding(level,animal,start,destination,distance)){
            // Back away from the fence posts only when they actually obstruct centering.
            // A fixed setback near a clear approach can repeatedly interrupt the same turn.
            if(!align||Math.abs(progress)>=1.2)return false;
            double clearSide=progress<=0?-1.2:1.2;
            destination=start.add(axis.scale(clearSide-progress));
            if(!directLanding(level,animal,start,destination,Math.abs(clearSide-progress)))return false;
        }
        animal.getNavigation().stop();
        double speed=align?Math.max(.25,Math.min(.65,lateralDistance*4)):1.0;
        animal.getMoveControl().setWantedPosition(destination.x,destination.y,destination.z,speed);
        return true;
    }

    static boolean restoreEvictionLeases(ServerLevel level,EmploymentData.Station station,Villager worker){
        var leased=station.industry.getLongArray(EVICTION_LEASES).orElseGet(() -> new long[0]);
        if(leased.length==0)return false;
        var passes=EVICTIONS.getOrDefault(level,Map.of());
        var pending=java.util.Arrays.stream(leased).filter(pos->{
            var gate=BlockPos.of(pos);
            var pass=passes.get(gate);
            return br.com.kraftcity.employment.WorkerGates.restoreFenceGateLease(level,worker,gate,
                    pass==null?Long.MIN_VALUE:pass.expires());
        }).toArray();
        if(leased.length!=pending.length){
            if(pending.length==0)station.industry.remove(EVICTION_LEASES);
            else station.industry.putLongArray(EVICTION_LEASES,pending);
            station.setChanged();
        }
        if(worker.isNoAi()||worker.isSleeping())return false;
        for(long pos:pending){
            var gate=BlockPos.of(pos);
            var pass=passes.get(gate);
            if(pass!=null&&level.getGameTime()<pass.expires())continue;
            if(clearGateForClosing(level,station,worker,gate))return true;
        }
        return false;
    }

    private static boolean clearGateForClosing(ServerLevel level,EmploymentData.Station station,Villager worker,BlockPos gate){
        if(worker.distanceToSqr(Vec3.atCenterOf(gate))>6.25||!level.hasChunkAt(gate))return false;
        var state=level.getBlockState(gate);
        if(!(state.getBlock() instanceof FenceGateBlock))return false;
        var closedShape=state.setValue(FenceGateBlock.OPEN,false).getCollisionShape(level,gate);
        if (closedShape.isEmpty()) return false;
        var closed=closedShape.bounds().move(gate).inflate(.08);
        var inward=manualGateInward(station,gate,state,IndustrialWork.area(level,station));
        if(inward==null)return false;
        if (closed.intersects(worker.getBoundingBox())) {
            var axis=Vec3.atLowerCornerOf(inward.getUnitVec3i());
            var offset=worker.position().subtract(Vec3.atBottomCenterOf(gate));
            double motion=worker.getDeltaMovement().dot(axis);
            if(!worker.getNavigation().isDone()&&!worker.horizontalCollision&&offset.dot(axis)*motion>0.005)return false;
            var direction=offset.dot(axis)<0?inward.getOpposite():inward;
            var landing=passageEnd(level,gate.relative(direction),direction);
            return landing!=null&&gateLanding(level,worker,landing)>=0;
        }
        if (station.profession!=Profession.BREEDER) return false;
        var exit=passageEnd(level,gate.relative(inward,2),inward);
        if(exit==null)return false;
        for(var animal:level.getEntitiesOfClass(Animal.class,closed,candidate->candidate.isAlive()&&ButcherWork.owns(station,candidate))){
            // The animal's center can already be in the pen while its body is
            // still blocking the gate. Finish that crossing before closing it.
            if(!IndustrialWork.allowed(level,station,worker,animal.blockPosition(),animal,"guide_herd"))continue;
            var crossing=new GateCrossing(gate,inward,exit);
            if(!steerThroughGate(level,animal,crossing))continue;
            reserveCrossing(level,station,worker,animal,gate,EVICTIONS.computeIfAbsent(level,key->new java.util.HashMap<>()));
            requestEvictionMovement(level,animal,exit,crossing);
            return guide(level,worker,animal);
        }
        return false;
    }

    private static boolean guide(ServerLevel level,Villager worker,Animal animal){
        GUIDING.put(worker,new Guide(animal.getUUID(),level.getGameTime()+80));
        return true;
    }

    private static AABB placementVolume(BlockPos target) {
        return AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(target)).expandTowards(0, .5, 0);
    }

    private static boolean vacant(ServerLevel level, BlockPos target) {
        return level.getEntities(null, placementVolume(target)).isEmpty();
    }

    private static boolean place(ServerLevel level, EmploymentData.Station station, Villager worker,
                                 ItemStack stack, BlockPos target, int r, boolean gate, String productKey) {
        var state = ((BlockItem) stack.getItem()).getBlock().defaultBlockState();
        var previous=level.getBlockState(target);
        boolean replacingRail=gate&&ownedRail(level,station,target);
        if (gate) {
            var direction=inward(station.pos,target,r);
            if(!safePassage(level,target,direction))return false;
            state=state.setValue(FenceGateBlock.FACING,direction);
        }
        if (!vacant(level, target) || (!replacingRail&&!canBuild(level, target)) || !state.canSurvive(level, target)
                || (replacingRail&&!IndustrialWork.breakAllowed(level,station,worker,target))
                || !IndustrialWork.placeAllowed(level, station, worker, target, state, "build_fence")
                || level.getBlockState(target)!=previous || !vacant(level,target)
                || (!replacingRail&&!canBuild(level,target))) return false;
        if (!level.setBlock(target, state, Block.UPDATE_ALL)) return false;
        if(replacingRail){
            var recovered=new ItemStack(previous.getBlock());
            if(!recovered.isEmpty())reserved(station).add(br.com.kraftcity.persistence.ItemStackNbt.write(recovered));
        }
        stack.shrink(1);
        store(station, productKey, stack);
        var owned=station.industry.getCompoundOrEmpty("husbandry_fence_placements");
        owned.putString(Long.toString(target.asLong()),net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
        station.industry.put("husbandry_fence_placements",owned);
        station.setChanged();
        return true;
    }

    private static boolean ownedRail(ServerLevel level,EmploymentData.Station station,BlockPos pos){
        return level.getBlockState(pos).is(BlockTags.WOODEN_FENCES)
                &&ownsBlock(level,station.industry.getCompoundOrEmpty("husbandry_fence_placements"),pos);
    }

    static boolean leadsOutThroughGate(ServerLevel level,EmploymentData.Station station,Villager worker,Path path){
        var center=station.pos;
        int radius=IndustrialRules.size(level,station)/2+1;
        if(outsideRing(center,worker.blockPosition(),radius)||!outsideRing(center,path.getTarget(),radius)
                ||worker.blockPosition().getY()!=center.getY()+1)return false;
        for(int i=path.getNextNodeIndex();i<path.getNodeCount();i++){
            var pos=path.getNode(i).asBlockPos();
            int edge=Math.max(Math.abs(pos.getX()-center.getX()),Math.abs(pos.getZ()-center.getZ()));
            if(edge==radius&&pos.getY()==center.getY()+1&&level.hasChunkAt(pos)
                    &&level.getBlockState(pos).getBlock() instanceof FenceGateBlock&&usableGate(level,center,pos,radius))return true;
        }
        return false;
    }

    /** Guide the villager through aligned gates one cell at a time. */
    private static int crossGates(ServerLevel level,Villager worker,BlockPos center,int radius,
                                  List<BlockPos> gates,boolean leaving,BlockPos workTarget){
        gates.sort(Comparator.comparingDouble(pos->pos.distToCenterSqr(worker.position())));
        for(var gate:gates){
            if(!usableGate(level,center,gate,radius))continue;
            var direction=inward(center,gate,radius);
            if(leaving)direction=direction.getOpposite();
            int travel=crossGate(level,worker,gate,direction,workTarget);
            if(travel>=0)return travel;
        }
        return -1;
    }

    private static int crossGate(ServerLevel level,Villager worker,BlockPos gate,Direction direction,BlockPos workTarget){
        var reverse=direction.getOpposite();
        var start=passageEnd(level,gate.relative(reverse),reverse);
        var finish=passageEnd(level,gate.relative(direction),direction);
        if(start==null||finish==null)return -1;
        var origin=Vec3.atBottomCenterOf(start);
        var axis=Vec3.atLowerCornerOf(direction.getUnitVec3i());
        var offset=worker.position().subtract(origin);
        double progress=offset.dot(axis);
        int length=start.distManhattan(finish);
        if(workTarget!=null){
            double projected=Vec3.atBottomCenterOf(workTarget).subtract(origin).dot(axis);
            length=Math.clamp((int)Math.round(projected),1,length);
            finish=start.relative(direction,length);
            if(finish.distSqr(workTarget)>4)return -1;
        }
        if(progress<-.55||progress>length+.55||offset.subtract(axis.scale(progress)).lengthSqr()>.36)
            return gateLanding(level,worker,start)>=0?0:-1;
        int step=Math.max(1,Math.min(length,1+(int)Math.floor(progress+GATE_LANDING_TOLERANCE)));
        var next=start.relative(direction,step);
        boolean gateCell=level.getBlockState(next).getBlock() instanceof FenceGateBlock;
        if(gateCell&&!br.com.kraftcity.employment.WorkerGates.openFenceGate(level,worker,next))return -1;
        int travel=gateCell&&workTarget!=null?recoveryGateLanding(level,worker,next):gateLanding(level,worker,next);
        return travel<0||next.equals(finish)?travel:0;
    }

    private static int recoveryGateLanding(ServerLevel level,Villager worker,BlockPos gate){
        var start=worker.position();
        var end=Vec3.atBottomCenterOf(gate);
        double distance=start.distanceTo(end);
        if(distance<=4&&Math.abs(start.y-end.y)<.1&&directLanding(level,worker,start,end,distance)){
            if(distance<=.18)return 1;
            // A one-node route may finish while the worker's feet are still outside the gate cell.
            worker.getNavigation().stop();
            worker.getMoveControl().setWantedPosition(end.x,end.y,end.z,IndustrialWork.professionalSpeed(level,worker));
            return 0;
        }
        return gateLanding(level,worker,gate);
    }

    private static int gateLanding(ServerLevel level,Villager worker,BlockPos destination){
        var start=worker.position();
        var end=Vec3.atBottomCenterOf(destination);
        double distance=start.distanceTo(end);
        if (distance > GATE_LANDING_TOLERANCE && distance <= 4 && Math.abs(start.y-end.y) < .1
                && directLanding(level,worker,start,end,distance)){
            var navigation=worker.getNavigation();
            var active=navigation.getPath();
            if (active!=null && !navigation.isDone() && destination.equals(active.getTarget())
                    && active.getNodeCount()==1) return 0;
            var node=new Node(destination.getX(),destination.getY(),destination.getZ());
            if (navigation.moveTo(new Path(List.of(node),destination,true),IndustrialWork.professionalSpeed(level,worker))) return 0;
        }
        return FarmerLogistics.approachWalkableCell(level,worker,destination);
    }

    private static boolean leaveFenceTop(ServerLevel level,Villager worker,BlockPos center,int radius,boolean exterior){
        var current=worker.blockPosition();
        var support=level.getBlockState(current.below());
        if(worker.isNoAi()||Math.abs(worker.getY()-center.getY()-1.5)>.1
                ||!support.is(BlockTags.FENCES)&&!(support.getBlock() instanceof FenceGateBlock))return false;
        var origin=worker.position();
        var landings=new ArrayList<BlockPos>();
        for(var at:BlockPos.betweenClosed(current.offset(-3,-1,-3),current.offset(3,-1,3))){
            int distance=Math.max(Math.abs(at.getX()-center.getX()),Math.abs(at.getZ()-center.getZ()));
            if(distance!=radius&&(distance>radius)==exterior&&canBuild(level,at))landings.add(at.immutable());
        }
        landings.sort(Comparator.comparingDouble(at->at.distToCenterSqr(origin)));
        for(var landing:landings){
            var end=Vec3.atBottomCenterOf(landing);
            var edge=new Vec3(end.x,origin.y,end.z);
            if(!collisionFreeSegment(level,worker,origin,edge)||!collisionFreeSegment(level,worker,edge,end))continue;
            var navigation=worker.getNavigation();
            if(landing.equals(navigation.getTargetPos())&&!navigation.isDone())return true;
            var node=new Node(landing.getX(),landing.getY(),landing.getZ());
            if(navigation.moveTo(new Path(List.of(node),landing,true),IndustrialWork.professionalSpeed(level,worker)))return true;
        }
        return false;
    }

    private static boolean collisionFreeSegment(ServerLevel level,Villager worker,Vec3 start,Vec3 end){
        int samples=(int)Math.ceil(start.distanceTo(end)*5);
        for(int i=1;i<=samples;i++){
            var point=start.lerp(end,i/(double)samples);
            var feet=BlockPos.containing(point);
            var box=worker.getBoundingBox().move(point.subtract(worker.position())).deflate(.01);
            if(!level.hasChunkAt(feet)||!level.getFluidState(feet).isEmpty()||!level.noCollision(worker,box))return false;
        }
        return true;
    }

    static boolean directLanding(ServerLevel level,Mob worker,Vec3 start,Vec3 end,double distance){
        int samples=(int)Math.ceil(distance*5);
        for(int i=1;i<=samples;i++){
            var sample=start.lerp(end,i/(double)samples);
            var feet=BlockPos.containing(sample);
            var support=feet.below();
            var box=worker.getBoundingBox().move(sample.subtract(start)).deflate(.01);
            if(!level.hasChunkAt(feet)||!level.getFluidState(feet).isEmpty()
                ||!level.getBlockState(support).isFaceSturdy(level,support,Direction.UP))return false;
            if(worker instanceof Animal?level.getBlockCollisions(worker,box).iterator().hasNext()
                :!level.noCollision(worker,box))return false;
        }
        return true;
    }

    private static int fenceHeight(ServerLevel level, EmploymentData.Station station, int radius) {
        int selected = station.industry.getIntOr("butcher_fence_y", 0);
        if (station.industry.contains("butcher_fence_y") && Math.abs(selected - station.pos.getY()) <= 2) return selected;
        int best = -1;
        int y = station.pos.getY() + 1;
        for (int offset : new int[]{1, 0, -1, 2, -2}) {
            int score = 0;
            int height = station.pos.getY() + offset;
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    if (Math.abs(x) != radius && Math.abs(z) != radius) continue;
                    var cell = station.pos.offset(x, offset, z);
                    if (!level.hasChunkAt(cell)) return y;
                    var state = level.getBlockState(cell);
                    if (state.is(BlockTags.FENCES) || state.getBlock() instanceof FenceGateBlock) score += 3;
                    else if (canBuild(level, cell)) score++;
                }
            }
            if (score > best) {
                best = score;
                y = height;
            }
        }
        if (best > 0) {
            station.industry.putInt("butcher_fence_y", y);
            station.setChanged();
        }
        return y;
    }

    private static List<BlockPos> workStands(ServerLevel level,BlockPos target){
        var stands=new ArrayList<BlockPos>(8);
        for(int dx=-1;dx<=1;dx++){
            for(int dz=-1;dz<=1;dz++){
                if(dx==0&&dz==0)continue;
                var stand=target.offset(dx,0,dz);
                if(canBuild(level,stand))stands.add(stand);
            }
        }
        return stands;
    }

    private static boolean usableGate(ServerLevel level,BlockPos center,BlockPos pos,int radius){
        int dx=Math.abs(pos.getX()-center.getX());
        int dz=Math.abs(pos.getZ()-center.getZ());
        if(dx==dz)return false;
        Direction inside=inward(center,pos,radius);
        return level.getBlockState(pos).getValue(FenceGateBlock.FACING).getAxis()==inside.getAxis()
            &&passageEnd(level,pos.relative(inside),inside)!=null
            &&passageEnd(level,pos.relative(inside.getOpposite()),inside.getOpposite())!=null;
    }

    private static BlockPos passageEnd(ServerLevel level,BlockPos pos,Direction direction){
        // An older fence ring remains intact while the new one is built. Several
        // neighboring aligned gates can form one passage between the rings.
        int span=IndustrialRules.maximumSize(Profession.BUTCHER,5)/2+2;
        for(int i=0;i<span;i++){
            if(canBuild(level,pos))return pos;
            if(!level.hasChunkAt(pos)||!level.isEmptyBlock(pos.above()))return null;
            var state=level.getBlockState(pos);
            if(!(state.getBlock() instanceof FenceGateBlock)
                    ||state.getValue(FenceGateBlock.FACING).getAxis()!=direction.getAxis())return null;
            pos=pos.relative(direction);
        }
        return null;
    }

    private static Direction inward(BlockPos center, BlockPos pos, int radius) {
        int dx = pos.getX() - center.getX();
        if (Math.abs(dx) == radius) return dx > 0 ? Direction.WEST : Direction.EAST;
        return pos.getZ() > center.getZ() ? Direction.NORTH : Direction.SOUTH;
    }

    private static BlockPos gateSite(ServerLevel level, BlockPos center, int radius, List<BlockPos> openings, Direction front) {
        var middle=center.relative(front,radius);
        var sides=front.getClockWise();
        for(int distance=0;distance<radius;distance++){
            var left=middle.relative(sides,distance);
            if(openings.contains(left)&&safePassage(level,left,front))return left;
            var right=middle.relative(sides,-distance);
            if(distance>0&&openings.contains(right)&&safePassage(level,right,front))return right;
        }
        return null;
    }

    private static boolean safePassage(ServerLevel level,BlockPos gate,Direction front){
        return passageEnd(level,gate.relative(front),front)!=null
            &&passageEnd(level,gate.relative(front.getOpposite()),front.getOpposite())!=null;
    }

    private static boolean relocateGate(ServerLevel level,EmploymentData.Station station,Villager worker,
                                        BlockPos center,int radius,List<BlockPos> gates,Direction front){
        var owned=station.industry.getCompoundOrEmpty("husbandry_fence_placements");
        if(gates.stream().anyMatch(pos->onSide(center,pos,front,radius)))return false;
        var old=gates.stream().filter(pos->ownsBlock(level,owned,pos)).findFirst().orElse(null);
        if(old==null)return false;
        var options=new ArrayList<BlockPos>();
        var middle=center.relative(front,radius);
        for(int offset=1-radius;offset<radius;offset++){
            var pos=middle.relative(front.getClockWise(),offset);
            if(level.getBlockState(pos).is(BlockTags.WOODEN_FENCES)&&ownsBlock(level,owned,pos))options.add(pos);
        }
        var next=gateSite(level,center,radius,options,front);
        if(next==null){
            IndustrialWork.alert(level,station,"fence_front","Sem passagem frontal segura entre as peças automáticas. O portão atual foi preservado.");
            return false;
        }
        if(!vacant(level,old)||!vacant(level,next))return false;
        var target=Vec3.atCenterOf(next);
        if(worker.distanceToSqr(target)>4.5||!FarmerLogistics.visible(level,worker,target,next)){
            var stands=workStands(level,next);
            boolean outside=outsideRing(center,worker.blockPosition(),radius);
            stands.sort(Comparator.comparingInt((BlockPos stand)->outsideRing(center,stand,radius)==outside?0:1)
                .thenComparingDouble(stand->stand.distToCenterSqr(worker.position())));
            for(var stand:stands){
                int travel=FarmerLogistics.approachWalkableCell(level,worker,stand);
                if(travel==0)return true;
                if(travel>0&&FarmerLogistics.visible(level,worker,target,next))break;
            }
            if(worker.distanceToSqr(target)>4.5||!FarmerLogistics.visible(level,worker,target,next))return false;
        }
        var rail=level.getBlockState(next);
        var entry=level.getBlockState(old);
        var moved=entry.getBlock().defaultBlockState().setValue(FenceGateBlock.FACING,front.getOpposite());
        if(!IndustrialWork.breakAllowed(level,station,worker,next)||!IndustrialWork.breakAllowed(level,station,worker,old)
                ||!IndustrialWork.placeAllowed(level,station,worker,next,moved,"build_fence")
                ||!IndustrialWork.placeAllowed(level,station,worker,old,rail,"build_fence")
                ||level.getBlockState(next)!=rail||level.getBlockState(old)!=entry
                ||!vacant(level,old)||!vacant(level,next)||!safePassage(level,next,front))return false;
        if(!level.setBlock(next,moved,Block.UPDATE_ALL))return false;
        if(!level.setBlock(old,rail.getBlock().defaultBlockState(),Block.UPDATE_ALL)){
            level.setBlock(next,rail,Block.UPDATE_ALL);
            return false;
        }
        owned.putString(Long.toString(next.asLong()),net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(moved.getBlock()).toString());
        owned.putString(Long.toString(old.asLong()),net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(rail.getBlock()).toString());
        station.setChanged();
        return true;
    }

    private static boolean outsideRing(BlockPos center,BlockPos pos,int radius){
        return Math.max(Math.abs(pos.getX()-center.getX()),Math.abs(pos.getZ()-center.getZ()))>radius;
    }

    private static boolean onSide(BlockPos center,BlockPos pos,Direction front,int radius){
        return (pos.getX()-center.getX())*front.getStepX()+(pos.getZ()-center.getZ())*front.getStepZ()==radius;
    }

    private static boolean ownsBlock(ServerLevel level,net.minecraft.nbt.CompoundTag owned,BlockPos pos){
        return owned.getStringOr(Long.toString(pos.asLong()), "").equals(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).toString());
    }

    static ItemStack remainingPieces(ServerLevel level,EmploymentData.Station station){
        int credit=station.industry.getIntOr("fence_piece_credit", 0);
        if(credit<=0)return ItemStack.EMPTY;
        var species=stock(station,"fence_credit_species");
        var pieces=product(level,species,false);
        if(pieces.isEmpty())return species;
        pieces.setCount(Math.min(10,credit));
        return pieces;
    }

    private static boolean gate(ItemStack stack){
        return stack.getItem() instanceof BlockItem part&&part.getBlock() instanceof FenceGateBlock;
    }

    private static boolean rail(ItemStack stack){
        return stack.getItem() instanceof BlockItem part&&part.getBlock().defaultBlockState().is(BlockTags.FENCES);
    }

    private static ListTag reserved(EmploymentData.Station station){
        if(!br.com.kraftcity.persistence.NbtTypes.contains(station.industry, SUPPLY, Tag.TAG_LIST))station.industry.put(SUPPLY,new ListTag());
        return (ListTag)station.industry.get(SUPPLY);
    }

    static List<ItemStack> reservedPieces(EmploymentData.Station station){
        var items=station.industry.getListOrEmpty(SUPPLY);
        var pieces=new ArrayList<ItemStack>();
        for(int i=0;i<items.size();i++){
            var stack=br.com.kraftcity.persistence.ItemStackNbt.read(items.getCompoundOrEmpty(i));
            if(!stack.isEmpty())pieces.add(stack);
        }
        return pieces;
    }

    private static ItemStack takeReserved(EmploymentData.Station station,boolean gate){
        var items=reserved(station);
        for(int i=0;i<items.size();i++){
            var stack=br.com.kraftcity.persistence.ItemStackNbt.read(items.getCompoundOrEmpty(i));
            if(!(gate?gate(stack):rail(stack)))continue;
            items.remove(i);
            store(station,gate?GATE:FENCES,stack);
            return stack;
        }
        return ItemStack.EMPTY;
    }

    private static int reservedCount(EmploymentData.Station station,boolean gate){
        int total=stock(station,gate?GATE:FENCES).getCount();
        var items=reserved(station);
        for(int i=0;i<items.size();i++){
            var stack=br.com.kraftcity.persistence.ItemStackNbt.read(items.getCompoundOrEmpty(i));
            if(gate?gate(stack):rail(stack))total+=stack.getCount();
        }
        return total;
    }

    private static int reserveExisting(EmploymentData.Station station,boolean gate,int missing){
        for(int slot=0;slot<EmploymentData.COMMON&&missing>0;slot++){
            var stack=station.getItem(slot);
            if(!(gate?gate(stack):rail(stack)))continue;
            var taken=station.removeItem(slot,Math.min(stack.getCount(),missing));
            reserved(station).add(br.com.kraftcity.persistence.ItemStackNbt.write(taken));
            missing-=taken.getCount();
        }
        return Math.max(0,missing);
    }

    private static int prepare(ServerLevel level,EmploymentData.Station station,Villager worker,
                                   int fencesNeeded,boolean gateNeeded){
        int fences=reserveExisting(station,false,fencesNeeded-reservedCount(station,false));
        int gates=gateNeeded?reserveExisting(station,true,1-reservedCount(station,true)):0;
        int credit=station.industry.getIntOr("fence_piece_credit", 0);
        var species=stock(station,"fence_credit_species");
        while(fences+gates>0){
            if(credit<=0){
                int slot=IndustrialWork.find(station,stack->!usablePlanks(level,stack).isEmpty(),0,EmploymentData.COMMON);
                if(slot<0){
                    int logs=(fences+gates+9)/10;
                    station.industry.putInt("husbandry_logs_needed",logs);
                    station.setChanged();
                    return SpecialtyWork.supplyFromProfessions(level,station,worker,java.util.Set.of(Profession.LUMBERJACK),
                        stack->!usablePlanks(level,stack).isEmpty(),logs,"husbandry_fence_supply")?0:-1;
                }
                species=usablePlanks(level,station.getItem(slot));
                species.setCount(1);
                store(station,"fence_credit_species",species);
                station.removeItem(slot,1);
                credit=10;
            }
            boolean makeGate=gates>0;
            var part=product(level,species,makeGate);
            if(part.isEmpty())return -1;
            int count=Math.min(credit,makeGate?gates:fences);
            part.setCount(count);
            reserved(station).add(br.com.kraftcity.persistence.ItemStackNbt.write(part));
            credit-=count;
            station.industry.putInt("fence_piece_credit",credit);
            station.setChanged();
            if(makeGate)gates-=count;else fences-=count;
        }
        if(station.industry.contains("husbandry_logs_needed")){
            station.industry.remove("husbandry_logs_needed");
            station.setChanged();
        }
        return 1;
    }
}
