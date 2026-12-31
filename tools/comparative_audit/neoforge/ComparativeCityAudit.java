package br.com.kraftcity.employment;

import br.com.kraftcity.builder.Blueprint;
import br.com.kraftcity.builder.BuilderData;
import br.com.kraftcity.compat.WorkerActor;
import br.com.kraftcity.industry.ButcherWork;
import br.com.kraftcity.workforce.WorkforceData;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.ResidentialMeals;
import br.com.residenciasaldeoes.block.IronPlateBlock;
import br.com.residenciasaldeoes.block.IronPlateBlock.Food;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.data.ResidenceData;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid="residenciasaldeoes")
public final class ComparativeCityAudit {
    private static final Path CHECKPOINT=Path.of("completed-phase");
    private static final Path INITIALIZED = Path.of("audit-initialized");
    private static final String LAYOUT = System.getProperty("kraftcity.audit.layout", "");
    private static final boolean EXTENDED = !LAYOUT.isEmpty();
    private static final boolean URBAN = LAYOUT.equals("urban");
    private static final boolean PREPARE_ONLY = Boolean.getBoolean("kraftcity.audit.prepare");
    private static final boolean PROFILE_ONLY = Boolean.getBoolean("kraftcity.audit.profile");
    private static final int BENCHMARK_RESIDENTS = Integer.getInteger("kraftcity.audit.residents", 0);
    private static final boolean BENCHMARK = BENCHMARK_RESIDENTS > 0;
    private static final int WARMUP = BENCHMARK ? positiveProperty("warmup", 300) : 0;
    private static final int SHARED_RESIDENTS = 6;
    private static final int RESIDENTS_PER_COHORT = Profession.values().length + 1;
    private static final int COHORTS = BENCHMARK
            ? Math.ceilDiv(BENCHMARK_RESIDENTS - SHARED_RESIDENTS, RESIDENTS_PER_COHORT)
            : positiveProperty("cohorts", 3);
    private static final int TICKS = positiveProperty("ticks", 120_000);
    private static final int ROWS = (COHORTS + 2) / 3;
    private static final long[] tickTimes = new long[TICKS];
    private static long tickStart, wallStart, cpuStart, peakUsedHeap, peakRss;
    private static final Path PROCESS_STATUS = Path.of("/proc/self/status");
    private static final int FLOOR=64;
    private static final BlockPos SHARED=new BlockPos(101,FLOOR,56);
    private static final BlockPos DOOR=SHARED.north(3).above();
    private static final BlockPos ROAD=SHARED.north(7).above();
    private static boolean doorOpen;
    private static final List<UUID> CONTROLLED_HOSTILES = new ArrayList<>();
    private static final Map<UUID,Long> stillSince=new HashMap<>();
    private static final Map<UUID,BlockPos> lastTarget=new HashMap<>();
    private static final Set<String> stalls=new HashSet<>();
    private static final UUID OWNER=UUID.fromString("0e32eb30-66c2-4820-a515-ac9e1c7b7582");
    private static final Map<UUID,Frame> previous=new HashMap<>();
    private static long begin,lastSample;
    private static int phase;
    private record Frame(BlockPos pos,boolean sleeping,boolean eating,long xp) {}

    private static int positiveProperty(String name, int fallback) {
        String property = System.getProperty("kraftcity.audit." + name, "");
        int value = property.isEmpty() ? fallback : Integer.parseInt(property);
        if (value < 1) throw new IllegalArgumentException("Invalid audit " + name + ": " + value);
        return value;
    }

    @SubscribeEvent
    public static void beforeTick(ServerTickEvent.Pre event) {
        if (begin == 0) return;
        tickStart = System.nanoTime();
        if (BENCHMARK && event.getServer().overworld().getGameTime() == begin + WARMUP) {
            wallStart = tickStart;
            cpuStart = processCpuTime();
        }
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) throws Exception {
        if (!Boolean.getBoolean("kraftcity.comparative.sprint")) return;
        var server = event.getServer();
        var level = server.overworld();
        if (begin == 0) {
            if (BENCHMARK && (!EXTENDED || BENCHMARK_RESIDENTS <= SHARED_RESIDENTS || !PREPARE_ONLY && !PROFILE_ONLY))
                throw new IllegalArgumentException("A population benchmark requires a city layout and seed or profile mode");
            boolean seeded = EXTENDED && Files.exists(INITIALIZED);
            int loadTick = 60;
            if (server.getTickCount() == loadTick && !Files.exists(CHECKPOINT) && !seeded) {
                int lastZ = EXTENDED ? (112 + (ROWS - 1) * 125) / 16 + 1 : 7;
                int lastX = EXTENDED ? (Math.min(COHORTS, 3) * 112 + 5) / 16 : 20;
                // Residents can retreat to the adjoining street chunks during combat or emergencies.
                int first = EXTENDED ? -2 : -1;
                // Both city layouts allow western patrols beyond the initial street chunks.
                int firstX = EXTENDED ? -5 : first;
                for (int x = firstX; x <= lastX; x++) for (int z = first; z <= lastZ; z++) {
                    level.getChunk(x, z);
                    level.setChunkForced(x, z, true);
                }
            }
            if (server.getTickCount() < 140) return;
            phase = Files.exists(CHECKPOINT) ? 1 + Integer.parseInt(Files.readString(CHECKPOINT).strip()) : 1;
            if (phase == 1 && !seeded) {
                prepare(level);
                if (EXTENDED) Files.writeString(INITIALIZED, LAYOUT + " cohorts=" + COHORTS + "\n");
            } else if (!EXTENDED) {
                level.setDayTime(120_000);
            }
            int residents = ResidenceData.get(level).homes().stream().mapToInt(home -> home.residents.size()).sum();
            if (BENCHMARK) require(residents == BENCHMARK_RESIDENTS, "Unexpected population: " + residents);
            if (PREPARE_ONLY) {
                LogUtils.getLogger().info("FINAL_AUDIT_SEED layout={} cohorts={} residents={}", LAYOUT, COHORTS, residents);
                server.halt(false);
                return;
            }
            begin = level.getGameTime();
            LogUtils.getLogger().info("COMPARATIVE_CITY_BEGIN phase={} tick={} daytime={}", phase, begin, level.getDayTime());
            report(level, true);
            wallStart = System.nanoTime();
            cpuStart = processCpuTime();
            if (!BENCHMARK) server.tickRateManager().requestGameToSprint(TICKS);
            return;
        }
        long elapsed = level.getGameTime() - begin - WARMUP;
        if (elapsed <= 0) return;
        if (elapsed > 0 && elapsed <= TICKS) tickTimes[(int) elapsed - 1] = System.nanoTime() - tickStart;
        if (!PROFILE_ONLY && elapsed > 0) events(level, elapsed + (phase - 1L) * TICKS);
        if (elapsed % 40 == 0 && elapsed != lastSample) {
            lastSample = elapsed;
            Runtime runtime = Runtime.getRuntime();
            peakUsedHeap = Math.max(peakUsedHeap, runtime.totalMemory() - runtime.freeMemory());
            if (BENCHMARK) peakRss = Math.max(peakRss, residentBytes());
            if (!PROFILE_ONLY) report(level, elapsed % 24000 == 0);
        }
        if (BENCHMARK && elapsed == TICKS / 2) {
            // Include both normal work and the regular evening return to residences.
            level.setDayTime(level.getDayTime() - Math.floorMod(level.getDayTime(), 24_000) + 12_750);
        }
        if (elapsed == TICKS) {
            if (EXTENDED) writeMetrics();
            report(level, true);
            LogUtils.getLogger().info("COMPARATIVE_CITY_END phase={} realTicks={} daytime={}", phase, elapsed, level.getDayTime());
            Files.writeString(CHECKPOINT, Integer.toString(phase));
            server.halt(false);
        }
    }

    private static long processCpuTime() {
        return ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os
            ? os.getProcessCpuTime() : -1;
    }

    private static long residentBytes() throws java.io.IOException {
        try (var status = Files.newBufferedReader(PROCESS_STATUS)) {
            for (String line; (line = status.readLine()) != null;) {
                if (line.startsWith("VmRSS:")) return Long.parseLong(line.split("\\s+")[1]) * 1024;
            }
        }
        throw new java.io.IOException("VmRSS is missing from " + PROCESS_STATUS);
    }

    private static void writeMetrics() throws Exception {
        long wall = System.nanoTime() - wallStart;
        long cpu = processCpuTime() - cpuStart;
        try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(Path.of("ticks-" + phase + ".bin"))))) {
            for (long duration : tickTimes) out.writeLong(duration);
        }
        var ordered = tickTimes.clone();
        Arrays.sort(ordered);
        double mean = Arrays.stream(tickTimes).average().orElseThrow() / 1_000_000D;
        double p95 = ordered[(int) Math.ceil(TICKS * .95) - 1] / 1_000_000D;
        double p99 = ordered[(int) Math.ceil(TICKS * .99) - 1] / 1_000_000D;
        if (BENCHMARK) {
            LogUtils.getLogger().info("RESIDENT_BENCHMARK residents={} ticks={} warmup={} meanMs={} p95Ms={} p99Ms={} tps={} rssBytes={} heapBytes={} cpuPercent={} cpuMsPerTick={}",
                BENCHMARK_RESIDENTS, TICKS, WARMUP, mean, p95, p99, TICKS * 1_000_000_000D / wall,
                peakRss, peakUsedHeap, 100D * cpu / wall, cpu / (TICKS * 1_000_000D));
            return;
        }
        LogUtils.getLogger().info("FINAL_AUDIT_METRICS layout={} cohorts={} phase={} ticks={} meanMs={} p95Ms={} p99Ms={} sprintTps={} peakHeapBytes={} cpuNs={} wallNs={}",
            LAYOUT, COHORTS, phase, TICKS, mean, p95, p99, TICKS * 1_000_000_000D / wall, peakUsedHeap, cpu, wall);
    }

    private static void events(ServerLevel level,long elapsed) {
        long time=elapsed%24000;
        long day=elapsed/24000;
        if(time==6000&&day%4==1)level.setWeatherParameters(0,3900,true,day%8==5);
        if(time==10000)level.setWeatherParameters(14000,0,false,false);
        if(time==11480||time==14400){
            var state=level.getBlockState(DOOR);
            ((DoorBlock)state.getBlock()).setOpen(null,level,state,DOOR,true);
            LogUtils.getLogger().info("COMPARATIVE_CITY_EVENT time={} door=open",elapsed);
        }
        if(time==12530)level.setBlockAndUpdate(ROAD,Blocks.STONE.defaultBlockState());
        if(time==12930)level.setBlockAndUpdate(ROAD,Blocks.AIR.defaultBlockState());
        if (EXTENDED) FinalAuditScenarios.events(level, time, day, URBAN);
        if(time==3200&&day%2==0){
            var slime=spawn(level,EntityType.SLIME,new BlockPos(82,FLOOR+1,49));
            slime.setSize(2,true);
            slime.setPersistenceRequired();
            var zombie=spawn(level,EntityType.ZOMBIE,new BlockPos(81,FLOOR+1,50));
            zombie.setPersistenceRequired();
            if (EXTENDED && !URBAN) {
                CONTROLLED_HOSTILES.add(slime.getUUID());
                CONTROLLED_HOSTILES.add(zombie.getUUID());
            }
            LogUtils.getLogger().info("COMPARATIVE_CITY_EVENT time={} hostile=slime,zombie",elapsed);
        }
        if (time == 4400 && !CONTROLLED_HOSTILES.isEmpty()) {
            for (var id : CONTROLLED_HOSTILES) {
                var hostile = level.getEntity(id);
                if (hostile != null) hostile.discard();
            }
            CONTROLLED_HOSTILES.clear();
            LogUtils.getLogger().info("COMPARATIVE_CITY_EVENT time={} controlled_hostile_window_closed",elapsed);
        }
        if(time==6600&&day%3==1)for(var station:EmploymentData.get(level).stations()){
            if(station.profession!=Profession.LUMBERJACK||station.pos.getX()>110)continue;
            for(int slot=0;slot<9;slot++)station.setItem(slot,new ItemStack(Items.STICK,64));
            LogUtils.getLogger().info("COMPARATIVE_CITY_EVENT time={} stock=full post={}",elapsed,station.pos);
            break;
        }
    }

    private static void prepare(ServerLevel level) {

        level.setDayTime(0);
        level.setWeatherParameters(10*24000,0,false,false);
        fill(level,new BlockPos(-5,FLOOR,-6),new BlockPos(EXTENDED ? Math.min(COHORTS, 3) * 112 - 10 : 326, FLOOR, 112 + (ROWS - 1) * 125),Blocks.STONE);
        if (EXTENDED && URBAN) FinalAuditScenarios.publicWorks(level);
        var owner=WorkerActor.get(level,new GameProfile(OWNER,"ParityCity"));
        for(int cohort=0;cohort<COHORTS;cohort++) for(int index=0;index<RESIDENTS_PER_COHORT;index++){
            if (BENCHMARK && cohort * RESIDENTS_PER_COHORT + index >= BENCHMARK_RESIDENTS - SHARED_RESIDENTS) break;
            boolean archer=index==Profession.values().length;
            var profession=archer?Profession.SOLDIER:Profession.values()[index];
            var post=new BlockPos(4+(cohort%3)*112+index%4*25,FLOOR+(profession==Profession.GRILL_COOK?1:0),4+index/4*21+(cohort/3)*125);
            int layout = (index + cohort) % (EXTENDED ? 8 : 6);
            var anchor=post.atY(FLOOR + (EXTENDED ? FinalAuditScenarios.height(layout) : layout == 0 ? 0 : layout < 3 ? 4 : 8)).south(12);
            var bed = EXTENDED ? FinalAuditScenarios.home(level, anchor, layout, URBAN, index, cohort)
                : home(level, anchor, layout);
            var block=WorkModule.PROFESSIONAL.get(profession);
            var work=block!=null?block.get():switch(profession.sector) {
                case BUILDER->WorkModule.BUILDER.get();
                case MILITARY->WorkModule.MILITARY.get();
                case COMMERCIAL->WorkModule.COMMERCIAL.get();
                default->throw new IllegalStateException("Missing post "+profession);
            };
            level.setBlockAndUpdate(post,work.defaultBlockState());
            var worker=spawn(level,EntityType.VILLAGER,bed.west(2).south());
            worker.setAge(0);
            worker.setVillagerData(worker.getVillagerData().withProfession(worker.registryAccess(),
                    net.minecraft.world.entity.npc.villager.VillagerProfession.NONE));
            String role=(archer?"ARCHER":profession.name())+"-"+(cohort+1);
            worker.getPersistentData().putString("KraftAuditRole",role);
            worker.setCustomName(Component.literal(role));
            worker.setCustomNameVisible(true);
            require(ResidenceData.get(level).link(level,anchor,worker).equals("ok"),"Could not link "+profession);
            var station=((WorkBlockEntity)level.getBlockEntity(post)).station();
            owner.setPos(Vec3.atBottomCenterOf(post.east().above()));
            station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,40));
            var result=Employment.hire(owner,station,worker.getUUID(),profession);
            require(result.equals("ok"),"Could not hire "+profession+": "+result+" tracked="+(level.getEntity(worker.getUUID())==worker));
            var discard=post.west(2).atY(FLOOR+1);
            level.setBlockAndUpdate(discard,Blocks.BARREL.defaultBlockState());
            station.setChanged();
            setupPost(level,station,worker,discard,owner);
            WorkforceData.get(level).setProgress(worker.getUUID(),profession.id(),1+cohort*2,0);
            if (EXTENDED && profession == Profession.SOLDIER)
                FinalAuditScenarios.military(station, cohort, archer);
            if(archer){
                station.equipment.setItem(0,new ItemStack(Items.BOW));
                station.setItem(0,new ItemStack(Items.ARROW,64));
                if (!EXTENDED) station.military.putString("mode","GUARD");
            }
            station.setChanged();
            LogUtils.getLogger().info("COMPARATIVE_CITY_WORKER {} {} home={} post={} layout={}",role,worker.getUUID(),anchor,post,layout);
        }
        home(level,SHARED,0);
        ((ResidentialAnchorBlockEntity)level.getBlockEntity(SHARED)).setDimensions(15,7);
        if (EXTENDED) {
            var table = SHARED.south(2).west().above();
            level.setBlockAndUpdate(table.above(), Blocks.AIR.defaultBlockState());
            var support = SHARED.offset(-2, 0, -1);
            level.setBlockAndUpdate(support, Blocks.STONE.defaultBlockState());
            FinalAuditScenarios.plate(level, support.above(), Food.BREAD);
        }
        for(int i=0;i<SHARED_RESIDENTS;i++){
            placeBed(level,SHARED.offset(-3+i,1,2),Direction.SOUTH);
            var resident=spawn(level,EntityType.VILLAGER,ROAD.offset(i%3-1,0,-2-i/3));
            String role="RESIDENT-"+(i+1);
            resident.getPersistentData().putString("KraftAuditRole",role);
            require(ResidenceData.get(level).link(level,SHARED,resident).equals("ok"),"Could not link "+role);
            LogUtils.getLogger().info("COMPARATIVE_CITY_WORKER {} {} home={} post=none layout=shared",role,resident.getUUID(),SHARED);
        }
        for(int row=-8;row<=-4;row++)for(int side:new int[]{-1,1})
            fill(level,SHARED.offset(side,1,row),SHARED.offset(side,2,row),Blocks.STONE);
        for(int x=-5;x<=5;x++)for(int z=-13;z<=-11;z++)if(Math.abs(x)>1){
            level.setBlockAndUpdate(SHARED.offset(x,-1,z),Blocks.WATER.defaultBlockState());
            level.setBlockAndUpdate(SHARED.offset(x,0,z),Blocks.AIR.defaultBlockState());
        }
        BuilderData.get(level).charge=500;
        BuilderData.get(level).setDirty();
    }

    private static BlockPos home(ServerLevel level,BlockPos anchor,int layout) {
        int height=anchor.getY()-FLOOR;
        for(int y=FLOOR+4;y<=anchor.getY();y+=4)
            fill(level,anchor.offset(-3,0,-3).atY(y),anchor.offset(3,0,3).atY(y),Blocks.STONE);
        if(layout==2||layout==4||layout==5){
            int start=layout==5?anchor.getY()-4:FLOOR;
            for(int y=start+1;y<=anchor.getY();y++){
                var rung=anchor.east(4).atY(y);
                level.setBlockAndUpdate(rung.east(),Blocks.STONE.defaultBlockState());
                level.setBlockAndUpdate(rung,Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING,Direction.WEST));
            }
        }
        if(layout==1||layout==3||layout==5){
            int max=layout==5?4:height;
            var stairs=Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING,Direction.EAST);
            for(int i=1;i<=max;i++)level.setBlockAndUpdate(anchor.west(max+4-i).atY(FLOOR+i),stairs);
            if(layout==5)fill(level,anchor.offset(-3,-4,-3),anchor.offset(4,-4,3),Blocks.STONE);
        }
        level.setBlockAndUpdate(anchor,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        ((ResidentialAnchorBlockEntity)level.getBlockEntity(anchor)).setDimensions(9,6);
        var bed=anchor.east().above();
        placeBed(level,bed,Direction.WEST);
        var table=anchor.south(2).west().above();
        level.setBlockAndUpdate(table,Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(table.above(),ResidenciasDosAldeoes.IRON_PLATE.get().defaultBlockState());
        IronPlateBlock.add(level,table.above(),Food.BREAD,7);
        var door=anchor.north(3).above();
        var oak=Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING,Direction.NORTH);
        level.setBlockAndUpdate(door,oak);
        level.setBlockAndUpdate(door.above(),oak.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER));
        for(int x=-3;x<=3;x++)if(x!=0)fill(level,door.east(x),door.east(x).above(),Blocks.STONE);
        if(height==0){
            var extra=anchor.south(3).above();
            level.setBlockAndUpdate(extra,oak);
            level.setBlockAndUpdate(extra.above(),oak.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER));
        }
        return bed;
    }

    static void placeBed(ServerLevel level,BlockPos head,Direction towardFoot){
        var red=Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING,towardFoot.getOpposite());
        level.setBlockAndUpdate(head.relative(towardFoot),red);
        level.setBlockAndUpdate(head,red.setValue(BedBlock.PART,BedPart.HEAD));
    }
    private static <T extends Entity> T spawn(ServerLevel level,EntityType<T> type,BlockPos pos) {
        var entity=Objects.requireNonNull(type.create(level,EntitySpawnReason.COMMAND));
        entity.setPos(Vec3.atBottomCenterOf(pos));
        require(level.addFreshEntity(entity),"Entity did not spawn "+type);
        return entity;
    }

    private static void fill(ServerLevel level,BlockPos min,BlockPos max,Block block) {
        for(var pos:BlockPos.betweenClosed(min,max))level.setBlockAndUpdate(pos,block.defaultBlockState());
    }

    private static void require(boolean okay,String message) {
        if(!okay)throw new IllegalStateException(message);
    }

    private static void setupPost(ServerLevel level,EmploymentData.Station station,Villager worker,BlockPos discard,net.minecraft.server.level.ServerPlayer owner) {
        var post=station.pos;
        var barrel=(BarrelBlockEntity)level.getBlockEntity(discard);
        var identity=UUID.randomUUID();
        br.com.kraftcity.persistence.KraftBlockMetadata.get(barrel).store("KraftCityDiscardIdentity",net.minecraft.core.UUIDUtil.CODEC,identity);
        station.industry.store("discard_binding_id",net.minecraft.core.UUIDUtil.CODEC,identity);
        station.industry.putLong("discard_binding_pos",discard.asLong());
        switch(station.profession){
            case FARMER -> {
                station.setItem(EmploymentData.TOOL,new ItemStack(Items.IRON_HOE));
                station.setItem(EmploymentData.INPUT_A,new ItemStack(Items.WHEAT_SEEDS,64));
                for(int x=-2;x<=2;x++)if(x!=0)for(int z=-2;z<=2;z++){
                    var soil=post.offset(x,0,z);
                    level.setBlockAndUpdate(soil,Blocks.FARMLAND.defaultBlockState());
                    level.setBlockAndUpdate(soil.above(),Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,7));
                }
                level.setBlockAndUpdate(post.north(2),Blocks.WATER.defaultBlockState());
                barrel.setItem(0,new ItemStack(Items.WHEAT,64));
                barrel.setItem(1,new ItemStack(Items.SUGAR_CANE,32));
            }
            case BUTCHER,BREEDER,SHEPHERD,WOLF_TRAINER -> {
                int radius=3;
                for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++)
                    if(Math.max(Math.abs(x),Math.abs(z))==radius)
                        level.setBlockAndUpdate(post.offset(x,1,z),Blocks.OAK_FENCE.defaultBlockState());
                level.setBlockAndUpdate(post.south(radius).above(),Blocks.OAK_FENCE_GATE.defaultBlockState()
                        .setValue(FenceGateBlock.FACING,Direction.SOUTH));
                switch(station.profession){
                    case BUTCHER -> {
                        var cows=br.com.kraftcity.industry.HerdQuotas.Species.COW;
                        for(int i=0;i<2;i++)require(br.com.kraftcity.industry.HerdQuotas.adjust(level,station,cows,1),"Cannot set the two-cow herd");
                        station.setItem(3,new ItemStack(Items.BUCKET,3));
                        spawn(level,EntityType.COW,post.east().above());
                        spawn(level,EntityType.COW,post.east(2).south().above());
                        station.setItem(EmploymentData.TOOL,new ItemStack(Items.IRON_AXE));
                        station.setItem(EmploymentData.INPUT_B,new ItemStack(Items.WHEAT,32));
                        barrel.setItem(0,new ItemStack(Items.BEEF,20));
                        barrel.setItem(1,new ItemStack(Items.MILK_BUCKET));
                        barrel.setItem(2,new ItemStack(Items.EGG,12));
                    }
                    case BREEDER -> {
                        var chickens=br.com.kraftcity.industry.HerdQuotas.Species.CHICKEN;
                        for(int i=0;i<2;i++)require(br.com.kraftcity.industry.HerdQuotas.adjust(level,station,chickens,1),"Cannot set the chicken flock");
                        spawn(level,EntityType.CHICKEN,post.east().above());
                        spawn(level,EntityType.CHICKEN,post.east(2).south().above());
                        station.setItem(EmploymentData.INPUT_B,new ItemStack(Items.WHEAT_SEEDS,32));
                    }
                    case SHEPHERD -> {
                        spawn(level,EntityType.SHEEP,post.east().above());
                        spawn(level,EntityType.SHEEP,post.east(2).south().above());
                        station.setItem(EmploymentData.TOOL,new ItemStack(Items.SHEARS));
                    }
                    case WOLF_TRAINER -> {
                        spawn(level,EntityType.WOLF,post.east().above());
                        station.setItem(EmploymentData.INPUT_A,new ItemStack(Items.BONE,32));
                    }
                    default -> throw new IllegalStateException();
                }
            }
            case FISHERMAN -> {
                fill(level,post.offset(-3,-4,-3),post.offset(3,-1,3),Blocks.STONE);
                fill(level,post.offset(-2,-3,-2),post.offset(2,-1,2),Blocks.WATER);
                for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++)if(x!=0)
                    level.setBlockAndUpdate(post.offset(x,0,z),Blocks.AIR.defaultBlockState());
                station.setItem(EmploymentData.TOOL,new ItemStack(Items.FISHING_ROD));
            }
            case AQUARIST -> {
                fill(level,post.offset(-2,1,-2),post.offset(2,6,2),Blocks.GLASS);
                fill(level,post.offset(-1,1,-1),post.offset(1,6,1),Blocks.WATER);
                // Leave the residence entrance and its two-block clearance open.
                // The ramp approaches the original tank rim from the side of the street.
                var ramp = EXTENDED ? post.east(3) : post;
                for (int step = 0; step < 6; step++)
                    level.setBlockAndUpdate(ramp.south(9 - step).above(step), Blocks.STONE.defaultBlockState());
                fill(level, post.south(3).above(6), ramp.south(3).above(6), Blocks.STONE);
                station.setItem(0,new ItemStack(Items.COD_BUCKET));
                station.setItem(1,new ItemStack(Items.COD_BUCKET));
            }
            case BEEKEEPER -> {
                var hive=post.east(2).above();
                level.setBlockAndUpdate(hive,Blocks.BEEHIVE.defaultBlockState().setValue(BeehiveBlock.HONEY_LEVEL,5));
                spawn(level,EntityType.BEE,hive.south());
                for(int z=-3;z<=3;z++)level.setBlockAndUpdate(post.east(3).above().south(z),Blocks.POPPY.defaultBlockState());
                station.setItem(EmploymentData.COMMON,new ItemStack(Items.SHEARS));
            }
            case BAKER -> {
                station.setItem(0,new ItemStack(Items.WHEAT,48));
                barrel.setItem(0,new ItemStack(Items.BREAD,32));
            }
            case CONFECTIONER -> {
                station.setItem(0,new ItemStack(Items.WHEAT,24));
                station.setItem(1,new ItemStack(Items.SUGAR_CANE,20));
                station.setItem(2,new ItemStack(Items.MILK_BUCKET));
                station.setItem(3,new ItemStack(Items.EGG,16));
                barrel.setItem(0,new ItemStack(Items.CAKE));
            }
            case GRILL_COOK -> {
                station.setItem(0,new ItemStack(Items.BEEF,40));
                station.setItem(EmploymentData.EQUIPMENT,new ItemStack(Items.COAL,32));
                barrel.setItem(0,new ItemStack(Items.COOKED_BEEF,32));
            }
            case LUMBERJACK -> {
                var soil = post.east(2);
                var sapling = soil.above();
                level.setBlockAndUpdate(soil, Blocks.DIRT.defaultBlockState());
                var mature = Blocks.OAK_SAPLING.defaultBlockState().setValue(SaplingBlock.STAGE, 1);
                level.setBlockAndUpdate(sapling, mature);
                ((SaplingBlock) Blocks.OAK_SAPLING).advanceTree(level, sapling, mature, level.getRandom());
                require(level.getBlockState(sapling).is(net.minecraft.tags.BlockTags.LOGS),
                        "Vanilla oak did not grow at " + sapling);
                station.setItem(EmploymentData.TOOL, new ItemStack(Items.IRON_AXE));
            }
            case COLLECTOR -> {
                level.addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(level,
                        post.getX()+1.5,post.getY()+1,post.getZ()+1.5,new ItemStack(Items.STICK,32)));
            }
            case MINER -> {
                fill(level,post.offset(-1,1,-7),post.offset(1,3,-4),Blocks.STONE);
                station.setItem(EmploymentData.TOOL,new ItemStack(Items.IRON_PICKAXE));
                var origin=post.north(4).above(2);
                owner.setPos(Vec3.atBottomCenterOf(origin.south(2).below()));
                var menu=new WorkMenu(1,owner.getInventory(),station,false,null);
                br.com.kraftcity.industry.MinerWork.configure(owner,menu,station,3,true);
                var hit=new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(origin).relative(Direction.SOUTH,.5),
                        Direction.SOUTH,origin,false);
                require(br.com.kraftcity.industry.MinerWork.select(new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock(
                        owner,net.minecraft.world.InteractionHand.MAIN_HAND,origin,hit)), "Could not select the mining face");
            }
            case SOLDIER -> station.equipment.setItem(0,new ItemStack(Items.IRON_SWORD));
            case BUILDER -> construction(level,worker,post);
        }
        barrel.setChanged();
        station.setChanged();
    }

    private static void construction(ServerLevel level,Villager worker,BlockPos post) {
        var data=BuilderData.get(level);
        if (EXTENDED && data.jobs.values().stream().filter(job -> !job.cancelled && !job.verified).count()
                >= br.com.kraftcity.builder.BuilderModule.MAX_JOBS.get()) {
            LogUtils.getLogger().info("FINAL_AUDIT_BUILDER_IDLE worker={} post={} reason=active_job_limit", worker.getUUID(), post);
            return;
        }
        var cells=new ArrayList<Blueprint.Cell>();
        for(int x=0;x<4;x++)for(int y=0;y<2;y++)for(int z=0;z<4;z++)
            cells.add(new Blueprint.Cell(new BlockPos(x,y,z),Blocks.BRICKS.defaultBlockState()));
        var blueprint=new Blueprint(UUID.randomUUID(),"Casa da auditoria",new BlockPos(4,2,4),cells,"audit:house");
        data.library.put(blueprint.id,blueprint);
        var paper=new BuilderData.Paper(UUID.randomUUID(),blueprint.id,OWNER);
        paper.issued=true;
        paper.confirmed=true;
        paper.dimension=level.dimension();
        paper.origin=post.east(4).north(4).above();
        data.papers.put(paper.id,paper);
        var status = data.start(paper.id, false);
        require(status.equals("Obra iniciada."), "Could not begin the city construction at " + paper.origin + ": " + status);
        data.jobs.get(paper.job).workers.put(worker.getUUID(),0);
        data.personalStock(worker.getUUID()).setItem(0,new ItemStack(Items.BRICKS,32));
        data.setDirty();
    }

    private static void report(ServerLevel level,boolean full) {
        var residence=ResidenceData.get(level);
        var data=WorkforceData.get(level);
        long now=level.getGameTime();
        for(var home:residence.homes())for(var id:home.residents){
            var station=EmploymentData.get(level).assigned(id);
            if(!(level.getEntity(id) instanceof Villager worker)){
                if(full)LogUtils.getLogger().info("COMPARATIVE_CITY_MISSING {} {} tick={}",station==null?"RESIDENT":station.profession,id,now);
                continue;
            }
            String role=worker.getPersistentData().getStringOr("KraftAuditRole","");
            if(role.isEmpty()) continue;
            long xp=station==null?0:data.progress(id,station.profession.id()).xp();
            boolean eating=ResidentialMeals.eating(worker);
            var frame=new Frame(worker.blockPosition(),worker.isSleeping(),eating,xp);
            var old=previous.put(id,frame);
            var target=worker.getNavigation().getTargetPos();
            boolean moving=target!=null&&!worker.getNavigation().isDone();
            String state=frame.sleeping?"sleep":Employment.fleeing(worker)?"flee":
                    worker.getPersistentData().contains("residenciasaldeoes_night_door_task")?"door":eating?"eat":moving?"walk":"idle";
            var formerTarget=lastTarget.put(id,target);
            if(old==null||!old.pos.equals(frame.pos)||!Objects.equals(target,formerTarget)||!moving)
                stillSince.put(id,now);
            long stalledFor=now-stillSince.getOrDefault(id,now);
            if(moving&&stalledFor>=120&&stalls.add(role+"|"+target+"|"+level.getDayTime()/24000)){
                var near=level.getEntitiesOfClass(Villager.class,worker.getBoundingBox().inflate(1.2),other->other!=worker);
                LogUtils.getLogger().info("COMPARATIVE_CITY_STALL time={} role={} pos={} target={} ticks={} near={}",
                        level.getDayTime(),role,frame.pos,target,stalledFor,near.size());
            }
            if(full||old==null||old.eating!=frame.eating||old.sleeping!=frame.sleeping||old.xp!=frame.xp||!Objects.equals(target,formerTarget)){
                LogUtils.getLogger().info("COMPARATIVE_CITY_STATE phase={} time={} role={} id={} pos={} target={} home={} state={} sleep={} eat={} hunger={} xp={} hp={} hand={}",
                        phase,level.getDayTime(),role,id,frame.pos,target,home.contains(frame.pos),state,frame.sleeping,
                        eating,residence.residentHunger(id),xp,worker.getHealth(),worker.getMainHandItem().getItem());
            }
        }
        var state=level.getBlockState(DOOR);
        if(state.getBlock() instanceof DoorBlock&&(full||doorOpen!=state.getValue(DoorBlock.OPEN))){
            doorOpen=state.getValue(DoorBlock.OPEN);
            LogUtils.getLogger().info("COMPARATIVE_CITY_DOOR time={} open={}",level.getDayTime(),doorOpen);
        }
        if(full){
            LogUtils.getLogger().info("COMPARATIVE_CITY_PERFORMANCE tick={} meanMs={}",level.getGameTime(),level.getServer().getAverageTickTimeNanos()/1_000_000D);
            var builder=BuilderData.get(level);
            LogUtils.getLogger().info("COMPARATIVE_CITY_BUILD charge={} jobs={}",builder.charge,builder.jobs.values().stream()
                    .map(job->job.placed+":"+job.verified+":"+job.status).toList());
            for(var station:EmploymentData.get(level).stations()){
                if(station.profession==null||station.worker==null)continue;
                var storage=level.getBlockEntity(BlockPos.of(station.industry.getLongOr("discard_binding_pos",0)));
                var contents=new ArrayList<String>();
                if(storage instanceof BarrelBlockEntity barrel)
                    for(int i=0;i<barrel.getContainerSize();i++)if(!barrel.getItem(i).isEmpty())contents.add(barrel.getItem(i).toString());
                LogUtils.getLogger().info("COMPARATIVE_CITY_POST time={} {} output={} commerce={} productionStatus={}",level.getDayTime(),
                        station.profession,contents,station.commerce,station.industry.getStringOr("mining_status",""));
                if(station.profession==Profession.BUTCHER){
                    var bounds=br.com.kraftcity.industry.IndustrialWork.area(level,station);
                    var cows=level.getEntitiesOfClass(net.minecraft.world.entity.animal.cow.Cow.class,bounds,cow->bounds.contains(cow.position()));
                    LogUtils.getLogger().info("COMPARATIVE_CITY_HERD time={} recorded={} adults={} calves={} tags={}",level.getDayTime(),
                            ButcherWork.recordedAnimalCount(station),cows.stream().filter(cow->!cow.isBaby()).count(),
                            cows.stream().filter(cow->cow.isBaby()).count(),station.industry.getListOrEmpty("butcher_herd"));
                }
            }
        }
    }
}
