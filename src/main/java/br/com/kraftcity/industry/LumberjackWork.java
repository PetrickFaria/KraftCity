package br.com.kraftcity.industry;

import br.com.kraftcity.persistence.ItemMetadata;
import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.slf4j.Logger;

public final class LumberjackWork {
    static final boolean TRACE = Boolean.getBoolean("kraftcity.lumberjackDebug");
    static final Logger LOGGER = LogUtils.getLogger();
    private static final Map<Villager, String> LAST_STATE = new WeakHashMap<>();
    private static final String JOB = "lumberjack_tree";
    private static final String FINISHING = "lumberjack_finishing";
    public static final String CHOPPING_AXE = "KCLumberjackChopping";
    private static final int SEARCH_INTERVAL = 60;
    private static final int PICKUP_TIMEOUT_WITHOUT_TRANSFER = 200;
    private static final double WORK_REACH = 3;
    // Divisible by each tool's duration. Each log keeps the same fraction of work when the axe changes.
    private static final int WORK_PER_LOG = 42000;
    private static final Map<Villager, Session> SESSIONS = new WeakHashMap<>();

    private static final class Session {
        long scanAfter;
        long lastTick = Long.MIN_VALUE;
        int swingTicks;
        BlockPos chopping;
        ItemStack axe = ItemStack.EMPTY;
        Path path;
        long routeAfter;
        long stockAfter;
        long finishRetry;
        LumberjackPlantings.Plot planting;
        int seed = -1;
        int selectedWidth;
        long plantCheckAfter;
        final Map<PlantingAttempt,Long> plantingRetry = new HashMap<>();
        int crackStage = -1;
        boolean depositRoute;

        void suspendCut(Villager worker) {
            if(crackStage>=0&&chopping!=null&&worker.level() instanceof ServerLevel level)
                level.destroyBlockProgress(worker.getId(),chopping,-1);
            crackStage=-1;
        }

        void resetCut(Villager worker) {
            suspendCut(worker);
            chopping = null;
            swingTicks = 0;
            axe = ItemStack.EMPTY;
        }
    }

    public static AABB bounds(BlockPos origin, int width) {
        int min = -width / 2;
        int max = min + width;
        return new AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(origin.offset(min,-IndustrialRules.LUMBERJACK_BELOW,min)),
            net.minecraft.world.phys.Vec3.atLowerCornerOf(origin.offset(max,IndustrialRules.LUMBERJACK_ABOVE+1,max)));
    }

    public static AABB collectorBounds(BlockPos origin,int width){
        int radius=width/2;
        int vertical=IndustrialRules.COLLECTOR_HEIGHT/2;
        return new AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(origin.offset(-radius,-vertical,-radius)),net.minecraft.world.phys.Vec3.atLowerCornerOf(origin.offset(width-radius,vertical+1,width-radius)));
    }

    public static int cutTicks(ItemStack tool) {
        if (!(tool.is(net.minecraft.tags.ItemTags.AXES))||!WorkerTools.usable(tool)) return 0;
        return switch (IndustrialTools.tier(tool)) {
            case IndustrialTools.STONE -> 600;
            case 1 -> 500;
            case 2 -> 400;
            case 3 -> 300;
            case 4 -> 200;
            case 5 -> 100;
            default -> 700;
        };
    }

    public static boolean sapling(ItemStack item) {
        return item.getItem() instanceof BlockItem && (item.is(ItemTags.SAPLINGS) || item.is(Items.MANGROVE_PROPAGULE));
    }

    static void trace(Villager worker, String state) {
        if (TRACE && !state.equals(LAST_STATE.put(worker, state))) {
            LOGGER.info("Lumberjack worker={} {}", worker.getUUID(), state);
        }
    }

    static boolean startedTree(EmploymentData.Station station){
        var job=station.industry.getCompoundOrEmpty(JOB);
        return !job.isEmpty()&&(!job.contains("started")||job.getBooleanOr("started", false));
    }

    public static void pause(Villager worker) {
        var session = SESSIONS.remove(worker);
        if (session != null) {
            stop(worker,session);
            session.resetCut(worker);
            FarmerLogistics.release(worker);
        }
        IndustrialWork.restoreHand(worker);
    }

    static void unloaded(Villager worker){
        if(SESSIONS.containsKey(worker))pause(worker);
        else FarmerLogistics.release(worker);
    }

    private static boolean prepareAxe(ServerLevel level,EmploymentData.Station station,Villager worker,Session session){
        var fromChest="lumberjack_return_with_log";
        if(station.industry.getBooleanOr(fromChest, false)){
            if(IndustrialWork.resumeAtPost(level,station,worker))return true;
            station.industry.remove(fromChest);
            station.setChanged();
        }
        var result = WorkerTools.obtain(level, station, worker, WorkerTools.Tool.AXE,
                stack -> cutTicks(stack) > 0, "lumberjack_craft_axe");
        if (result == WorkerTools.Result.READY) return false;
        if (result == WorkerTools.Result.WORKING) {
            session.suspendCut(worker);
            session.path = null;
            IndustrialWork.displayTool(worker, ItemStack.EMPTY);
            return true;
        }
        IndustrialWork.alert(level,station,"lumberjack_axe","Falta machado ou tronco para fabricar a ferramenta.");
        return false;
    }

    static boolean tick(ServerLevel level, EmploymentData.Station station, Villager worker) {
        if (worker.isNoAi() || worker.isTrading() || worker.isPassenger() || worker.isInWater()) {
            trace(worker, "blocked: no AI, trading, riding or in water");
            pause(worker);
            return false;
        }
        var session = SESSIONS.computeIfAbsent(worker, key -> new Session());
        if (session.lastTick == level.getGameTime()) return session.chopping != null;
        if (session.lastTick != level.getGameTime() - 1) session.resetCut(worker);
        session.lastTick = level.getGameTime();
        AABB area = IndustrialWork.area(level, station);
        int width=(int)area.getXsize();
        if (session.selectedWidth!=width) {
            session.selectedWidth=width;
            session.scanAfter=0;
            session.planting=null;
            stop(worker,session);
            session.resetCut(worker);
        }
        var axe = station.getItem(EmploymentData.TOOL);
        if(cutTicks(axe)==0&&station.industry.getBooleanOr("lumberjack_return_with_log", false)){
            if(prepareAxe(level,station,worker,session))return true;
            axe=station.getItem(EmploymentData.TOOL);
        }
        var job = station.industry.getCompoundOrEmpty(JOB);
        if(job.read("worker", net.minecraft.core.UUIDUtil.CODEC).isPresent()&&!worker.getUUID().equals(job.read("worker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())){
            clear(station,worker,session);
            job=new CompoundTag();
        }
        if (!job.isEmpty() && !jobLoaded(level,job)) {
            stop(worker,session);
            session.resetCut(worker);
            IndustrialWork.displayTool(worker,ItemStack.EMPTY);
            return false;
        }
        if(!job.isEmpty()&&!eligibleInArea(area,job)){
            stop(worker,session);
            session.resetCut(worker);
            IndustrialWork.displayTool(worker,ItemStack.EMPTY);
            return false;
        }
        if(!job.isEmpty()&&job.getBooleanOr("started", false)){
            // A destroyed pending log cannot invalidate the saved rest of a partly felled tree.
            // Leave any replaced or player-placed block for the normal safety checks below.
            var logs=job.getListOrEmpty("logs");
            boolean changed=false;
            for(int index=logs.size()-1;index>=0;index--){
                var pos=BlockPos.of(logs.getCompoundOrEmpty(index).getLongOr("pos", 0L));
                if(level.isEmptyBlock(pos)){logs.remove(index);changed=true;}
            }
            if(changed){
                job.remove("planting");
                job.remove("planting_seed");
                station.setChanged();
            }
            if(logs.isEmpty()){
                finishTree(level,station,worker,session,job);
                job=new CompoundTag();
            }
        }
        if (!job.isEmpty() && level.getGameTime()%20==0 && !validJob(level, area, job)) {
            clear(station, worker, session);
            job = new CompoundTag();
        }
        boolean activeCut = !job.isEmpty() && (!job.contains("started") || job.getBooleanOr("started", false)) && cutTicks(axe) > 0;
        if (activeCut) {
            // A full inventory can block the next cut. Finish that delivery before resuming.
            if (session.depositRoute || session.stockAfter > 0) {
                session.depositRoute = FarmerLogistics.deliverCollected(level, station, worker);
                if (session.depositRoute || level.getGameTime() < session.stockAfter) {
                    IndustrialWork.displayTool(worker, ItemStack.EMPTY);
                    return true;
                }
            }
            if (chop(level, station, worker, session, area, job, axe)) return true;
        }
        if(session.depositRoute){
            session.depositRoute=FarmerLogistics.deliverCollected(level,station,worker);
            if(session.depositRoute)return true;
            FarmerLogistics.rescan(worker);
        }
        var finishing=station.industry.getCompoundOrEmpty(FINISHING);
        long now=level.getGameTime();
        long collectAfter=finishing.getLongOr("collect_after", 0L);
        if(!finishing.isEmpty()&&!finishing.getBooleanOr("collected", false)
                &&now-Math.max(collectAfter,FarmerLogistics.lastForestPickup(worker))>=PICKUP_TIMEOUT_WITHOUT_TRANSFER){
            // Several stranded items can alternate as targets without a single transfer.
            // Leave them on the ground for later and complete the recorded plot first.
            FarmerLogistics.release(worker);
            finishCollecting(station,finishing);
        }
        boolean picking=session.planting==null&&!finishing.getBooleanOr("collected", false);
        if(picking&&FarmerLogistics.collect(level,station,worker)){
            session.suspendCut(worker);
            session.path=null;
            IndustrialWork.displayTool(worker,ItemStack.EMPTY);
            return true;
        }
        if(picking&&FarmerLogistics.lumberjackPickupBlocked(worker)){
            session.depositRoute=FarmerLogistics.deliverCollected(level,station,worker);
            if(session.depositRoute){
                session.suspendCut(worker);
                session.path=null;
                IndustrialWork.displayTool(worker,ItemStack.EMPTY);
                return true;
            }
        }
        if(!job.isEmpty()){
            if(cutTicks(axe)==0){
                if(prepareAxe(level,station,worker,session))return true;
                axe=station.getItem(EmploymentData.TOOL);
                if(cutTicks(axe)==0){
                    session.resetCut(worker);
                    return false;
                }
            }
            return !activeCut&&chop(level,station,worker,session,area,job,axe);
        }
        session.resetCut(worker);
        if(!finishing.isEmpty()){
            if(!finishing.getBooleanOr("collected", false)){
                if(now<collectAfter||now<collectAfter+100&&FarmerLogistics.hasOwnForestDrops(level,station,pickupBounds(station,area)))return true;
                // Once the path to a plot is chosen, unrelated drops must not take over
                // movement again. The phase also survives a storm or a world restart.
                finishCollecting(station,finishing);
            }
            if(!finishing.getBooleanOr("planting_checked", false)){
                if(finishPlanting(level,station,worker,session,area,finishing))return true;
                finishing.putBoolean("planting_checked",true);
                station.setChanged();
            }
            if(now<session.finishRetry||finishDelivery(level,station,worker,session))return true;
            station.industry.remove(FINISHING);
            station.setChanged();
            session.scanAfter=now;
        }
        if(session.planting!=null&&plant(level,station,worker,session,area))return true;
        if(now>=session.scanAfter){
            session.scanAfter=now+SEARCH_INTERVAL;
            selectPlanting(level,station,worker,session,area,null);
            if(session.planting!=null&&plant(level,station,worker,session,area))return true;
            if(now>=station.industry.getLongOr("lumberjack_next_tree", 0L)){
                var tree=selectTree(level,station,worker,session,area);
                if(tree!=null){
                    job=write(level,tree,worker);
                    job.putBoolean("started",false);
                    station.industry.put(JOB,job);
                    station.setChanged();
                    if(cutTicks(axe)==0){
                        if(prepareAxe(level,station,worker,session))return true;
                        axe=station.getItem(EmploymentData.TOOL);
                        if(cutTicks(axe)==0)return false;
                    }
                    return chop(level,station,worker,session,area,job,axe);
                }
            }
            if(cutTicks(axe)==0&&IndustrialWork.find(station,LumberjackWork::sapling,0,EmploymentData.INPUT_A+1)<0
                    &&IndustrialWork.find(station,stack->stack.is(ItemTags.LOGS),0,EmploymentData.COMMON)<0)
                IndustrialWork.alert(level,station,"lumberjack_axe","Falta machado ou tronco para fabricar a ferramenta.");
        }
        stop(worker, session);
        IndustrialWork.displayTool(worker, ItemStack.EMPTY);
        return false;
    }

    private static void finishCollecting(EmploymentData.Station station,CompoundTag finishing){
        finishing.putBoolean("collected",true);
        station.setChanged();
    }

    private static boolean finishPlanting(ServerLevel level,EmploymentData.Station station,Villager worker,
                                          Session session,AABB area,CompoundTag finishing){
        if(!finishing.read("plot", net.minecraft.core.UUIDUtil.CODEC).isPresent())return false;
        var id=finishing.read("plot", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
        var plot=LumberjackPlantings.get(level).ready(id);
        if(plot==null)return false;
        var block=net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(plot.block());
        if(block!=null){
            var seed=new ItemStack(block,plot.roots().size());
            if(plantable(level,area,plot,seed)){
                int needed=plot.roots().size()-preparePlantingStock(station,seed,plot.roots().size());
                if(needed>0&&WorkshopMaterials.supply(level,station,worker,stack->stack.is(seed.getItem()),needed,
                        "lumberjack_sapling"))return true;
                if(session.planting==null)selectPlanting(level,station,worker,session,area,id);
                if(session.planting!=null&&plant(level,station,worker,session,area))return true;
            }
        }
        // The recorded plot stays ready. A missing sapling or an obstructed plot can be retried.
        IndustrialWork.alert(level,station,"lumberjack_replant","Replantio pendente no tronco original: falta muda compatível ou acesso.");
        return false;
    }

    private static int preparePlantingStock(EmploymentData.Station station,ItemStack seed,int needed){
        int target=-1;
        for(int slot=0;slot<=EmploymentData.INPUT_A;slot++){
            if(slot==EmploymentData.TOOL)continue;
            var stack=station.getItem(slot);
            if(!stack.is(seed.getItem()))continue;
            if(stack.getCount()>=needed)return needed;
            if(target<0){target=slot;continue;}
            var stored=station.getItem(target);
            if(!ItemStack.isSameItemSameComponents(stored,stack))continue;
            int move=Math.min(needed-stored.getCount(),stack.getCount());
            stored.grow(move);
            station.removeItem(slot,move);
            station.setChanged();
            if(stored.getCount()>=needed)return needed;
        }
        return target<0?0:station.getItem(target).getCount();
    }

    private static boolean finishDelivery(ServerLevel level,EmploymentData.Station station,Villager worker,Session session){
        if(!br.com.kraftcity.logistics.DiscardChests.hasOffers(FarmerLogistics.offers(station)))return false;
        if(br.com.kraftcity.logistics.DiscardBinding.boundPosition(level,station)==null){
            IndustrialWork.alert(level,station,"lumberjack_discard","Vincule um baú de descarte. Os recursos permanecem no posto.");
            return false;
        }
        if(!FarmerLogistics.deliverCollected(level,station,worker)){
            IndustrialWork.alert(level,station,"lumberjack_discard","O descarte aguarda espaço e acesso ao baú vinculado.");
            session.finishRetry=level.getGameTime()+40;
        }
        return true;
    }

    private static LumberjackTrees.Tree selectTree(ServerLevel level, EmploymentData.Station station, Villager worker, Session session, AABB area) {
        var bases = new ArrayList<BlockPos>();
        int reach = LumberjackTrees.RADIUS;
        int minX=(int)area.minX-reach, maxX=(int)area.maxX-1+reach;
        int minY=Math.max(level.getMinY()+1,(int)area.minY-LumberjackTrees.HEIGHT+1);
        int maxY=Math.min((level.getMaxY() + 1),(int)area.maxY)-1;
        int minZ=(int)area.minZ-reach, maxZ=(int)area.maxZ-1+reach;
        for(int cx=minX>>4;cx<=maxX>>4;cx++)for(int cz=minZ>>4;cz<=maxZ>>4;cz++){
            var chunk=level.getChunkSource().getChunkNow(cx,cz);
            if(chunk==null)continue;
            int x0=cx<<4, z0=cz<<4;
            for(int sy=minY>>4;sy<=maxY>>4;sy++){
                int y0=sy<<4;
                var section=chunk.getSection(level.getSectionIndex(y0));
                if(!section.maybeHas(state->state.is(BlockTags.LOGS)))continue;
                for(int x=Math.max(minX,x0);x<=Math.min(maxX,x0+15);x++)
                    for(int y=Math.max(minY,y0);y<=Math.min(maxY,y0+15);y++)
                        for(int z=Math.max(minZ,z0);z<=Math.min(maxZ,z0+15);z++){
                            if(!section.getBlockState(x&15,y&15,z&15).is(BlockTags.LOGS))continue;
                            var pos=new BlockPos(x,y,z);
                            if(LumberjackTrees.rootSupport(level.getBlockState(pos.below())))bases.add(pos);
                        }
            }
        }
        if (TRACE) LOGGER.info("Lumberjack worker={} level={} candidate roots={}", worker.getUUID(), IndustrialRules.level(level,station), bases.size());
        bases.sort(Comparator.<BlockPos>comparingDouble(pos -> Vec3.atBottomCenterOf(pos).distanceToSqr(worker.position())).thenComparingInt(BlockPos::getY));
        for (var base : bases) {
            var tree = LumberjackTrees.identify(level, base, area, station.pos);
            if (tree == null) continue;
            if (TRACE) LOGGER.info("Lumberjack worker={} found tree at {} with {} logs",
                    worker.getUUID(), base, tree.logs().size());
            if (overlapsJob(level, station, tree)) continue;
            var first = tree.logs().get(0).pos();
            if (!IndustrialWork.allowed(level, station, worker, first, null, "lumberjack_select")) continue;
            session.routeAfter = 0;
            var approach = choppingArea(area, tree.base(), first);
            if (chopReachable(level, worker, approach, first, tree.base(), station.pos)
                    || route(level, worker, session, approach, first, tree.base(), true)) return tree;
            if (TRACE) LOGGER.info("Lumberjack worker={} cannot reach tree at {}", worker.getUUID(), base);
        }
        return null;
    }

    private static boolean overlapsJob(ServerLevel level, EmploymentData.Station station, LumberjackTrees.Tree tree) {
        for (var other : EmploymentData.get(level).stations()) {
            if (other == station || !other.active || other.worker == null || other.profession != Profession.LUMBERJACK
                    || !other.dimension.equals(station.dimension) || !other.industry.contains(JOB)) continue;
            var logs = other.industry.getCompoundOrEmpty(JOB).getListOrEmpty("logs");
            for (var entry : logs) {
                long pos = ((CompoundTag) entry).getLongOr("pos", 0L);
                if (tree.logs().stream().anyMatch(log -> log.pos().asLong() == pos)) return true;
            }
        }
        return false;
    }

    private static CompoundTag write(ServerLevel level,LumberjackTrees.Tree tree,Villager worker) {
        var job = new CompoundTag();
        job.store("worker", net.minecraft.core.UUIDUtil.CODEC,worker.getUUID());
        job.putLong("base", tree.base().asLong());
        var roots = tree.logs().stream().map(LumberjackTrees.Log::pos)
                .filter(pos -> pos.getY()==tree.base().getY()).mapToLong(BlockPos::asLong).toArray();
        job.putLongArray("roots",roots);
        LumberjackPlantings.get(level).claim(job);
        if(!job.read("planting", net.minecraft.core.UUIDUtil.CODEC).isPresent()&&tree.sapling()!=null)
            job.putString("planting_seed",net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(tree.sapling()).toString());
        var logs = new ListTag();
        for (var log : tree.logs()) {
            var row = new CompoundTag();
            row.putLong("pos", log.pos().asLong());
            row.put("state", log.state());
            logs.add(row);
        }
        job.put("logs", logs);
        job.putLongArray("footprint", tree.logs().stream().mapToLong(log -> log.pos().asLong()).toArray());
        var bounds = AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(tree.base()));
        for (var log : tree.logs()) bounds=bounds.minmax(AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(log.pos())));
        job.putLong("drop_min", BlockPos.asLong((int)bounds.minX-1,(int)bounds.minY-2,(int)bounds.minZ-1));
        job.putLong("drop_max", BlockPos.asLong((int)bounds.maxX+1,(int)bounds.maxY,(int)bounds.maxZ+1));
        job.putLongArray("canopy", LumberjackCanopy.snapshot(level, tree.logs()));
        return job;
    }

    static AABB pickupBounds(EmploymentData.Station station,AABB area) {
        return forestPickupArea(area).minmax(certifiedPickupBounds(station,area));
    }

    static AABB forestPickupArea(AABB area) {
        return area.inflate(3);
    }

    static AABB certifiedPickupBounds(EmploymentData.Station station,AABB area) {
        var work=station.industry.getCompoundOrEmpty(JOB);
        if(work.isEmpty())work=station.industry.getCompoundOrEmpty(FINISHING);
        if(!work.contains("drop_min")||!work.contains("drop_max"))return area;
        return area.minmax(new AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(BlockPos.of(work.getLongOr("drop_min", 0L))),net.minecraft.world.phys.Vec3.atLowerCornerOf(BlockPos.of(work.getLongOr("drop_max", 0L)))));
    }

    private static boolean jobLoaded(ServerLevel level,CompoundTag job) {
        for (var row : job.getListOrEmpty("logs")) {
            if (!level.hasChunkAt(BlockPos.of(((CompoundTag)row).getLongOr("pos", 0L)))) return false;
        }
        return true;
    }

    private static boolean eligibleInArea(AABB area, CompoundTag job) {
        var footprint = job.getLongArray("footprint").orElseGet(() -> new long[0]);
        if (footprint.length == 0) {
            // Existing jobs already had their roots validated before the first strike.
            if (!area.contains(Vec3.atCenterOf(BlockPos.of(job.getLongOr("base", 0L))))) return false;
            for (long root : job.getLongArray("roots").orElseGet(() -> new long[0]))
                if (!area.contains(Vec3.atCenterOf(BlockPos.of(root)))) return false;
            return true;
        }
        return LumberjackTrees.halfInside(area, footprint);
    }

    private static AABB choppingArea(AABB area, BlockPos base, BlockPos target) {
        if (area.contains(Vec3.atCenterOf(target)) && area.contains(Vec3.atCenterOf(base))) return area;
        // This additional approach space exists only for a certified target in the active tree.
        var feet = new BlockPos(target.getX(), base.getY(), target.getZ());
        return area.minmax(AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(feet)).inflate(WORK_REACH, 2, WORK_REACH));
    }

    private static boolean validJob(ServerLevel level, AABB area, CompoundTag job) {
        BlockPos base = BlockPos.of(job.getLongOr("base", 0L));
        if (!eligibleInArea(area, job) || !LumberjackTrees.loaded(level, base)) return false;
        for (long key : job.getLongArray("roots").orElseGet(() -> new long[0])) {
            var root = BlockPos.of(key);
            if (!LumberjackTrees.loaded(level,root)
                    || !LumberjackTrees.rootSupport(level.getBlockState(root.below()))) return false;
        }
        var logs = job.getListOrEmpty("logs");
        if (logs.isEmpty() || logs.size() > LumberjackTrees.MAX_LOGS) return false;
        for (var row : logs) {
            var entry = (CompoundTag) row;
            BlockPos pos = BlockPos.of(entry.getLongOr("pos", 0L));
            if (!LumberjackTrees.loaded(level, pos) || LumberjackTrees.placed(level, pos)
                    || !entry.getCompoundOrEmpty("state").equals(NbtUtils.writeBlockState(level.getBlockState(pos)))) return false;
        }
        return true;
    }

    private static boolean chop(ServerLevel level, EmploymentData.Station station, Villager worker, Session session,
                                AABB area, CompoundTag job, ItemStack axe) {
        var logs = job.getListOrEmpty("logs");
        var first = logs.getCompoundOrEmpty(0);
        BlockPos target = BlockPos.of(first.getLongOr("pos", 0L)), base = BlockPos.of(job.getLongOr("base", 0L));
        if (!LumberjackTrees.loaded(level,target)
                || LumberjackTrees.placed(level,target)
                || !first.getCompoundOrEmpty("state").equals(NbtUtils.writeBlockState(level.getBlockState(target)))) {
            clear(station,worker,session);
            return false;
        }
        var approach = choppingArea(area, base, target);
        if (!chopReachable(level, worker, approach, target, base, station.pos)) {
            session.suspendCut(worker);
            IndustrialWork.displayTool(worker,axe);
            if (route(level, worker, session, approach, target, base, true)) {
                if (TRACE) trace(worker, "walking to log " + target);
                return true;
            }
            if (TRACE) trace(worker, "no clear path to log " + target);
            stop(worker,session);
            IndustrialWork.displayTool(worker,ItemStack.EMPTY);
            return false;
        }
        stop(worker, session);
        if(level.getGameTime()<session.stockAfter){
            IndustrialWork.displayTool(worker,ItemStack.EMPTY);
            return true;
        }
        session.stockAfter=0;
        var displayed=axe.copy();
        ItemMetadata.update(displayed, tag -> tag.putBoolean(CHOPPING_AXE, true));
        IndustrialWork.displayTool(worker,displayed);
        var aim=Vec3.atCenterOf(target);
        worker.getLookControl().setLookAt(aim.x,aim.y,aim.z);
        double dx=aim.x-worker.getX(),dz=aim.z-worker.getZ();
        if(dx*dx+dz*dz>.01)
            worker.setYBodyRot((float)(net.minecraft.util.Mth.atan2(dz,dx)*180/Math.PI)-90);
        int duration = cutTicks(axe);
        boolean sameLog = target.equals(session.chopping);
        boolean changedAxe = sameLog && !ItemStack.matches(axe, session.axe);
        if (!sameLog || changedAxe) {
            if (!job.getBooleanOr("started", false)) {
                job.putBoolean("started", true);
                station.setChanged();
            }
            session.resetCut(worker);
            session.chopping = target;
            session.axe = axe.copy();
            if (TRACE) trace(worker, "cutting log " + target + " for " + duration + " ticks");
        }
        if (session.crackStage < 0 || session.swingTicks % 16 == 0) worker.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
        session.swingTicks++;
        int work = first.getIntOr("cut_work", 0);
        if (!changedAxe && work < WORK_PER_LOG) {
            work = Math.min(WORK_PER_LOG, work + WORK_PER_LOG / duration);
            first.putInt("cut_work", work);
            EmploymentData.get(level).setDirty();
        }
        crack(level, worker, session, Math.min(9, work * 10 / WORK_PER_LOG));
        if (changedAxe || work < WORK_PER_LOG) return true;

        var old = level.getBlockState(target);
        var drops = Block.getDrops(old, level, target, null, worker, axe);
        var capacity = ProfessionalToolOutput.multiplied(drops, LumberjackWork::logDrop,
            ProfessionalToolOutput.capacityMultiplier(axe));
        if (!IndustrialWork.outputs(station, capacity, false)) {
            session.stockAfter=level.getGameTime()+20;
            session.suspendCut(worker);
            IndustrialWork.displayTool(worker,ItemStack.EMPTY);
            IndustrialWork.alert(level,station,"lumberjack_stock","Inventário cheio. Os troncos permanecem na árvore.");
            return true;
        }
        if (!level.mayInteract(IndustrialWork.actor(level,station,worker),target)
                || !IndustrialWork.breakAllowed(level,station,worker,target) || level.getBlockState(target) != old
                || !validJob(level,area,job) || !level.destroyBlock(target,false,worker)) {
            clear(station,worker,session);
            return false;
        }
        int multiplier = drops.stream().anyMatch(LumberjackWork::logDrop)
            ? ProfessionalToolOutput.goldMultiplier(axe, level.getRandom()) : 1;
        if(level.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.BLOCK_DROPS))
            for(var stack : ProfessionalToolOutput.multiplied(drops, LumberjackWork::logDrop, multiplier)){
            if(stack.isEmpty())continue;
            var drop=new ItemEntity(level,target.getX()+.5,target.getY()+.5,target.getZ()+.5,stack);
            drop.setDeltaMovement(Vec3.ZERO);
            drop.setDefaultPickUpDelay();
            drop.getPersistentData().store(FarmerLogistics.HARVEST_STATION, net.minecraft.core.UUIDUtil.CODEC,station.id);
            level.addFreshEntity(drop);
        }
        FarmerLogistics.rescan(worker);
        axe.hurtAndBreak(1,worker, InteractionHand.MAIN_HAND);
        if (TRACE) LOGGER.info("Lumberjack worker={} broke log {} using a {}-tick axe",worker.getUUID(),target,duration);
        station.industry.putLong("lumberjack_cut_count",station.industry.getLongOr("lumberjack_cut_count", 0L)+1);
        IndustrialRules.progress(level,station);
        logs.remove(0);
        session.resetCut(worker);
        if (logs.isEmpty()) {
            finishTree(level,station,worker,session,job);
        }
        station.setChanged();
        return true;
    }

    private static boolean logDrop(ItemStack stack) {
        return !stack.isEmpty() && stack.is(ItemTags.LOGS);
    }

    private static void finishTree(ServerLevel level,EmploymentData.Station station,Villager worker,Session session,CompoundTag job){
        LumberjackCanopy.finish(level,station,worker,job.getLongArray("canopy").orElseGet(() -> new long[0]));
        LumberjackPlantings.get(level).completed(job);
        var finishing=new CompoundTag();
        // Fresh drops need time to land and become collectible after the last cut.
        finishing.putLong("collect_after",level.getGameTime()+40);
        if(job.contains("drop_min")&&job.contains("drop_max")) {
            finishing.putLong("drop_min",job.getLongOr("drop_min", 0L));
            finishing.putLong("drop_max",job.getLongOr("drop_max", 0L));
        }
        if(job.read("planting", net.minecraft.core.UUIDUtil.CODEC).isPresent())finishing.store("plot", net.minecraft.core.UUIDUtil.CODEC,job.read("planting", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        station.industry.put(FINISHING,finishing);
        session.stockAfter=0;
        station.industry.putLong("lumberjack_next_tree",level.getGameTime()+100);
        clear(station,worker,session);
    }

    private static void crack(ServerLevel level,Villager worker,Session session,int stage){
        if(stage==session.crackStage&&session.swingTicks%20!=0)return;
        level.destroyBlockProgress(worker.getId(),session.chopping,stage);
        session.crackStage=stage;
    }

    private static void clear(EmploymentData.Station station, Villager worker, Session session) {
        station.industry.remove(JOB);
        station.setChanged();
        session.resetCut(worker);
        session.scanAfter = Math.max(session.scanAfter, worker.level().getGameTime()+10);
        session.routeAfter=0;
        stop(worker,session);
    }

    private static boolean chopReachable(ServerLevel level, Villager worker, AABB area,
                                         BlockPos target, BlockPos base, BlockPos post) {
        if (reachable(level, worker, area, target, base, true)) return true;
        // A short oak may grow around a worker whose idle walk ended on its own work post.
        // From the top of that block the worker can reach down to the adjoining root.
        return target.equals(base) && base.getY() == post.getY() && base.distManhattan(post) == 1
                && worker.onGround() && worker.blockPosition().equals(post.above()) && area.contains(worker.position());
    }

    private static boolean reachable(ServerLevel level, Villager worker, AABB area, BlockPos target, BlockPos base, boolean choppingTree) {
        if (!area.contains(worker.position())) return false;
        if (Math.abs(worker.getY()-base.getY()) > 2) return false;
        // Upper strokes extend only along the saved tree, with clear access from its base.
        return withinReach(worker.getX(), worker.getZ(), target, choppingTree)
                && clearStroke(level, worker, worker.getEyePosition(), target, choppingTree);
    }

    private static boolean withinReach(double x, double z, BlockPos target, boolean choppingTree) {
        double dx = Math.abs(x - target.getX() - .5), dz = Math.abs(z - target.getZ() - .5);
        if (choppingTree) {
            // Measure to the trunk face so a path ending slightly off its cell center can still work.
            dx = Math.max(0, dx - .5);
            dz = Math.max(0, dz - .5);
        }
        return dx * dx + dz * dz <= WORK_REACH * WORK_REACH;
    }

    private static boolean clearStroke(ServerLevel level, Villager worker, Vec3 eyes, BlockPos target, boolean choppingTree) {
        var center = Vec3.atCenterOf(target);
        if (clearTo(level, worker, eyes, target, center, choppingTree)) return true;
        if (!choppingTree) return false;
        // The post or an upper log may hide the center while an exposed edge can be reached.
        double x = Math.clamp(eyes.x, target.getX() + .0625, target.getX() + .9375);
        double z = Math.clamp(eyes.z, target.getZ() + .0625, target.getZ() + .9375);
        var xFace = new Vec3(x, center.y, center.z);
        var zFace = new Vec3(center.x, center.y, z);
        return clearChopFace(level, worker, eyes, target, xFace)
                || clearChopFace(level, worker, eyes, target, zFace)
                || clearTo(level, worker, eyes, target, center.add(0, -.4375, 0), true)
                || clearTo(level, worker, eyes, target, center.add(0, .4375, 0), true);
    }

    private static boolean clearChopFace(ServerLevel level, Villager worker, Vec3 eyes, BlockPos target, Vec3 face) {
        return clearTo(level, worker, eyes, target, face, true)
                || clearTo(level, worker, eyes, target, face.add(0, -.4375, 0), true)
                || clearTo(level, worker, eyes, target, face.add(0, .4375, 0), true);
    }

    private static boolean clearTo(ServerLevel level, Villager worker, Vec3 eyes, BlockPos target, Vec3 end, boolean choppingTree) {
        var hit = level.clip(new ClipContext(eyes, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, worker) {
            @Override
            public VoxelShape getBlockShape(BlockState state, BlockGetter world, BlockPos pos) {
                // A strike can reach through natural foliage; the navigation still uses its solid collision shape.
                if (choppingTree && state.getBlock() instanceof LeavesBlock && !state.getValue(LeavesBlock.PERSISTENT)) {
                    return Shapes.empty();
                }
                return super.getBlockShape(state, world, pos);
            }
        });
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(target);
    }

    private static boolean route(ServerLevel level, Villager worker, Session session, AABB area, BlockPos target, BlockPos base, boolean choppingTree) {
        return route(level, worker, session, area, target, base, choppingTree, List.of());
    }

    private static boolean route(ServerLevel level, Villager worker, Session session, AABB area, BlockPos target,
                                 BlockPos base, boolean choppingTree, List<BlockPos> plantingFootprint) {
        if (session.path != null && worker.getNavigation().getPath() == session.path && !worker.getNavigation().isDone()
                && session.path.getTarget().distSqr(new BlockPos(target.getX(),base.getY(),target.getZ())) <= 12) return true;
        if (level.getGameTime() < session.routeAfter) return false;
        var candidates = new ArrayList<BlockPos>();
        int radius = choppingTree ? (int) WORK_REACH : 2;
        for (var cell : BlockPos.betweenClosed(new BlockPos(target.getX()-radius,base.getY()-1,target.getZ()-radius),
                new BlockPos(target.getX()+radius,base.getY()+1,target.getZ()+radius))) {
            int dx = cell.getX() - target.getX(), dz = cell.getZ() - target.getZ();
            var feet = Vec3.atBottomCenterOf(cell);
            if ((dx != 0 || dz != 0 || choppingTree && target.getY()>=cell.getY()+2) && withinReach(feet.x, feet.z, target, choppingTree) && walkable(level, cell, area)) {
                var eyes = feet.add(0, worker.getEyeHeight(), 0);
                if (clearStroke(level, worker, eyes, target, choppingTree)
                        && plantingFootprint.stream().allMatch(plot -> plot.equals(target) || withinReach(feet.x, feet.z, plot, false)
                            && clearStroke(level, worker, eyes, plot, false))) {
                    candidates.add(cell.immutable());
                }
            }
        }
        candidates.sort(Comparator.comparingDouble(cell -> Vec3.atBottomCenterOf(cell).distanceToSqr(worker.position())));
        for (var cell : candidates) {
            if (cell.distSqr(worker.blockPosition()) == 0) continue;
            var navigation = worker.getNavigation();
            int distance = (int)Math.ceil(worker.position().distanceTo(Vec3.atBottomCenterOf(cell)));
            Path path;
            if (distance + 2 > worker.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.FOLLOW_RANGE)) {
                navigation.setMaxVisitedNodesMultiplier(4F);
                try {
                    path = navigation.createPath(cell, 0, distance + 24);
                } finally {
                    navigation.resetMaxVisitedNodesMultiplier();
                }
            } else {
                path = navigation.createPath(cell, 0);
            }
            if (path == null || !path.canReach() || !insidePath(path,area,worker)) continue;
            IndustrialIdle.interrupt(worker);
            if (worker.getNavigation().moveTo(path,Employment.WORK_SPEED)) {
                session.path = path;
                return true;
            }
        }
        session.routeAfter = level.getGameTime()+20;
        return false;
    }

    private static boolean insidePath(Path path, AABB area, Villager worker) {
        boolean inside = area.contains(worker.position());
        for (int i=0;i<path.getNodeCount();i++) {
            var node = path.getNode(i);
            if (area.contains(new Vec3(node.x+.5,node.y,node.z+.5))) inside = true;
            else if (inside) return false;
        }
        return inside;
    }

    private static boolean walkable(ServerLevel level, BlockPos pos, AABB area) {
        if (!area.contains(Vec3.atBottomCenterOf(pos)) || !LumberjackTrees.loaded(level,pos)) return false;
        return level.getFluidState(pos).isEmpty() && level.getBlockState(pos).getCollisionShape(level,pos).isEmpty()
                && level.getBlockState(pos.above()).getCollisionShape(level,pos.above()).isEmpty()
                && level.getBlockState(pos.below()).isFaceSturdy(level,pos.below(),Direction.UP)
                && !level.getBlockState(pos.below()).is(Blocks.MAGMA_BLOCK);
    }

    private static void stop(Villager worker, Session session) {
        if (session.path != null && worker.getNavigation().getPath() == session.path) worker.getNavigation().stop();
        session.path = null;
    }

    private record PlantingAttempt(BlockPos pos, net.minecraft.world.item.Item item) {}

    static boolean hasPlantingStock(EmploymentData.Station station) {
        return IndustrialWork.find(station,LumberjackWork::sapling,0,EmploymentData.INPUT_A+1)>=0;
    }

    private static void selectPlanting(ServerLevel level, EmploymentData.Station station, Villager worker,
                                       Session session, AABB area, java.util.UUID required) {
        if(!hasPlantingStock(station))return;
        session.plantingRetry.values().removeIf(until->until<=level.getGameTime());
        var candidates=LumberjackPlantings.get(level).ready().stream()
            .filter(plot->(required==null||required.equals(plot.id()))&&area.contains(Vec3.atCenterOf(plot.roots().get(0))))
            .sorted(Comparator.comparingDouble(plot->worker.distanceToSqr(Vec3.atCenterOf(plot.roots().get(0)))))
            .toList();
        for(var plot:candidates){
            var pos=plot.roots().get(0);
            for(int slot=0;slot<=EmploymentData.INPUT_A;slot++){
                var seed=station.getItem(slot);
                if(slot==EmploymentData.TOOL||!plantable(level,area,plot,seed)
                    ||session.plantingRetry.containsKey(new PlantingAttempt(pos,seed.getItem())))continue;
                if(canPlantFromHere(level,worker,area,pos,plot.roots())||
                        route(level,worker,session,area,pos,pos,false,plot.roots())){
                    session.planting=plot;
                    session.seed=slot;
                    return;
                }
                session.plantingRetry.put(new PlantingAttempt(pos,seed.getItem()),level.getGameTime()+200);
            }
        }
    }

    private static boolean plantable(ServerLevel level,AABB area,LumberjackPlantings.Plot plot,ItemStack seed){
        if(!sapling(seed)||seed.getCount()<plot.roots().size())return false;
        var block=((BlockItem)seed.getItem()).getBlock();
        if(!plot.block().equals(net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(block)))return false;
        var plant=block.defaultBlockState();
        for(var root:plot.roots()){
            if(!area.contains(Vec3.atCenterOf(root))||!LumberjackTrees.loaded(level,root)
                ||!level.getWorldBorder().isWithinBounds(root)||!level.getBlockState(root).isAir()
                ||!level.getFluidState(root).isEmpty()||!plant.canSurvive(level,root))return false;
        }
        return true;
    }

    private static boolean canPlantFromHere(ServerLevel level, Villager worker, AABB area, BlockPos root, List<BlockPos> footprint) {
        return footprint.stream().allMatch(cell -> reachable(level, worker, area, cell, root, false));
    }

    private static boolean plant(ServerLevel level, EmploymentData.Station station, Villager worker, Session session, AABB area) {
        var seed = station.getItem(session.seed);
        var plot=session.planting;
        var pos=plot.roots().get(0);
        var cells=plot.roots();
        var plantings=LumberjackPlantings.get(level);
        boolean inReach = canPlantFromHere(level, worker, area, pos, cells);
        if (!inReach && level.getGameTime()<session.plantCheckAfter && session.path!=null
                && worker.getNavigation().getPath()==session.path && !worker.getNavigation().isDone()) return true;
        session.plantCheckAfter=level.getGameTime()+10;
        if (plantings.pending(plot)&&plantable(level,area,plot,seed)) {
            ItemStack display=seed.copy();
            display.setCount(1);
            IndustrialWork.displayTool(worker,display);
            if (!inReach) {
                if (route(level, worker, session, area, pos, pos, false, cells)) return true;
            } else {
                var block = ((BlockItem)seed.getItem()).getBlock().defaultBlockState();
                if (cells.stream().allMatch(cell -> reachable(level,worker,area,cell,pos,false)
                        && level.mayInteract(IndustrialWork.actor(level,station,worker),cell)
                        && IndustrialWork.placeAllowed(level,station,worker,cell,block)) && plantable(level,area,plot,seed)) {
                    var old = cells.stream().map(level::getBlockState).toList();
                    int placed = 0;
                    for (var cell : cells) {
                        if(!level.isEmptyBlock(cell)||!level.setBlock(cell,block,Block.UPDATE_ALL))break;
                        placed++;
                    }
                    if(placed==cells.size()&&cells.stream().allMatch(cell->level.getBlockState(cell).is(block.getBlock()))){
                        seed.shrink(placed);
                        plantings.replanted(plot,block);
                        worker.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
                        station.industry.putLong("lumberjack_plant_count",station.industry.getLongOr("lumberjack_plant_count", 0L)+placed);
                        IndustrialRules.progress(level,station);
                        session.planting = null;
                        stop(worker,session);
                        return true;
                    } else {
                        for(int i=0;i<placed;i++){
                            var cell=cells.get(i);
                            if(level.getBlockState(cell).is(block.getBlock()))level.setBlock(cell,old.get(i),Block.UPDATE_ALL);
                        }
                    }
                }
            }
        }
        session.plantingRetry.put(new PlantingAttempt(pos,seed.getItem()),level.getGameTime()+200);
        session.planting = null;
        stop(worker,session);
        return false;
    }

    private LumberjackWork() {}
}
