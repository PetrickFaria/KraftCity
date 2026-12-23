package br.com.kraftcity.builder;

import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.ICancellableEvent;
import br.com.kraftcity.employment.EmploymentData;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.core.registries.BuiltInRegistries;

/** Server-side, read-only inspection of a possible placement. */
public final class BuilderPlanning {
    public static final int MARK_LIMIT = 32;

    public enum Status {
        READY("Livres"), SATISFIED("Já corretos"), CONFLICT("Conflito"), PROTECTED("Protegido"),
        UNSUPPORTED("Sem suporte"), OUTSIDE("Fora do mundo"), UNLOADED("Chunk indisponível"),
        UNKNOWN("Bloco incompatível");

        public final String label;

        Status(String label) {
            this.label = label;
        }
    }

    public record Placement(BlockPos origin, int rotation, int mirror) {
        public BlockPos target(Blueprint blueprint, int index) {
            return origin.offset(Blueprint.transform(blueprint.cells.get(index).pos(),blueprint.size,rotation,mirror));
        }

        public BlockState state(Blueprint blueprint, int index) {
            return Blueprint.transform(blueprint.cells.get(index).state(),rotation,mirror);
        }
    }

    public record Mark(BlockPos pos, Status status) {}

    public static final class Scan {
        final Blueprint blueprint;
        final Placement placement;
        private final int[] counts = new int[Status.values().length];
        private final List<Mark> problems = new ArrayList<>();
        private final List<Mark> satisfied = new ArrayList<>();
        private final Map<Item,Integer> remaining = new LinkedHashMap<>();
        private final Map<BlockPos,BlockState> conflicts = new LinkedHashMap<>();
        private Mark blocking;
        private final HashSet<Integer> chargedPairs = new HashSet<>();
        private String boundsError = "";
        private int cursor;

        public Scan(Blueprint blueprint, Placement placement) {
            this.blueprint = blueprint;
            this.placement = placement;
        }

        public int advance(ServerLevel level, ServerPlayer player, int budget) {
            if (cursor == 0) boundsError = boundsError(level,placement,blueprint);
            int start = cursor;
            var terrain = new ProjectedTerrain(level,(at,actual)->{
                var local=blueprint.untransform(at.subtract(placement.origin),placement.rotation,placement.mirror);
                var index=blueprint.indices.get(local);
                if(index==null||blueprint.unresolved(local))return actual;
                var desired=placement.state(blueprint,index);
                return BuilderWork.available(actual,desired)?desired:actual;
            });
            while (cursor < blueprint.cells.size() && cursor - start < budget) {
                int index = cursor++;
                var at = placement.target(blueprint,index);
                BlockState desired;
                try {
                    desired = placement.state(blueprint,index);
                } catch (RuntimeException incompatible) {
                    desired = null;
                }
                boolean unknown = desired == null || blueprint.unresolved(blueprint.cells.get(index).pos());
                Status status = inspect(level,player,terrain,at,desired,unknown);
                counts[status.ordinal()]++;
                if (status == Status.SATISFIED) {
                    if (satisfied.size() < MARK_LIMIT) satisfied.add(new Mark(at,status));
                } else {
                    if(status==Status.CONFLICT)conflicts.put(at,level.getBlockState(at));
                    else if(status!=Status.READY&&blocking==null)blocking=new Mark(at,status);
                    if (status != Status.READY && problems.size() < MARK_LIMIT) problems.add(new Mark(at,status));
                    if (!unknown && status != Status.UNKNOWN) {
                        int peer = blueprint.peer(index);
                        var item = Blueprint.material(desired);
                        if (item != Items.AIR && (peer < 0 || chargedPairs.add(Math.min(index,peer)))) {
                            remaining.merge(item,Blueprint.materialAmount(desired),Integer::sum);
                        }
                        boolean water = !level.isOutsideBuildHeight(at) && level.hasChunkAt(at)
                            ? BuilderWork.needsWater(level,at,desired) : Blueprint.waterlogged(desired);
                        if (water) remaining.merge(Items.WATER_BUCKET,1,Integer::sum);
                    }
                }
            }
            return cursor - start;
        }

        public boolean complete() { return cursor == blueprint.cells.size(); }

        public int count(Status status) { return counts[status.ordinal()]; }

        public Map<Item,Integer> remaining() { return Map.copyOf(remaining); }

        public Map<BlockPos,BlockState> conflicts() { return Map.copyOf(conflicts); }

        public boolean authorizedBy(Map<BlockPos,BlockState> approval) {
            return complete()&&error().isEmpty()&&approval.entrySet().containsAll(conflicts.entrySet());
        }

        public String error() {
            if (!boundsError.isEmpty()) return boundsError;
            if (!blueprint.problems.isEmpty()) return blueprint.problems.get(0);
            if(blocking!=null)return blocking.status.label+" em "+blocking.pos.toShortString();
            return "";
        }

        public CompoundTag report(ServerLevel level, ServerPlayer player, BuilderData data, EmploymentData.Station station) {
            var tag = new CompoundTag();
            tag.putIntArray("counts",counts);
            tag.putString("error",error());
            var markers = new ListTag();
            for (var mark : problems) markers.add(tag(mark));
            for (var mark : satisfied) markers.add(tag(mark));
            tag.put("marks",markers);
            var external = station == null ? Map.<Item,Integer>of() : BuilderSupply.available(level,station,player,remaining);
            var rows=BuilderNetwork.materialRows(data,blueprint.materials,remaining,external,BuilderWork.reservedStock(level,data,null));
            for(var entry:rows)((CompoundTag)entry).putBoolean("sourcesKnown",station!=null);
            tag.put("rows",rows);
            return tag;
        }

        public void save(BuilderData.Paper paper) { save(paper,Map.of()); }

        public void save(BuilderData.Paper paper,Map<BlockPos,BlockState> approval) {
            if(!authorizedBy(approval))throw new IllegalArgumentException("Unconfirmed builder terrain");
            var materials = new CompoundTag();
            remaining.forEach((item,amount) -> materials.putInt(BuiltInRegistries.ITEM.getKey(item).toString(),amount));
            paper.plan = new CompoundTag();
            paper.plan.put("remaining",materials);
            paper.plan.putIntArray("counts",counts);
            if(conflicts.isEmpty())return;
            var palette=new ListTag();
            var indexes=new LinkedHashMap<BlockState,Integer>();
            var entries=new long[conflicts.size()*2];
            int offset=0;
            for(var entry:conflicts.entrySet()){
                int index=indexes.computeIfAbsent(entry.getValue(),state->{
                    int next=palette.size();
                    palette.add(NbtUtils.writeBlockState(state));
                    return next;
                });
                entries[offset++]=entry.getKey().asLong();
                entries[offset++]=index;
            }
            paper.plan.put("replacementPalette",palette);
            paper.plan.putLongArray("replacements",entries);
        }

        private static CompoundTag tag(Mark mark) {
            var tag = new CompoundTag();
            tag.putLong("pos",mark.pos.asLong());
            tag.putInt("status",mark.status.ordinal());
            return tag;
        }
    }

    public static Map<BlockPos,BlockState> approved(CompoundTag plan) {
        if(plan==null||!br.com.kraftcity.persistence.NbtTypes.contains(plan, "replacements", Tag.TAG_LONG_ARRAY))return Map.of();
        var palette=plan.getListOrEmpty("replacementPalette");
        var states=new ArrayList<BlockState>(palette.size());
        for (var raw : palette) {
            if (!(raw instanceof CompoundTag state)) return Map.of();
            if (!state.contains("Name") && state.contains("id")) {
                var current = new CompoundTag();
                current.putString("Name", state.getStringOr("id", ""));
                state.getCompound("properties").ifPresent(properties -> current.put("Properties", properties));
                state = current;
            }
            states.add(NbtUtils.readBlockState(net.minecraft.core.registries.BuiltInRegistries.BLOCK, state));
        }
        var entries=plan.getLongArray("replacements").orElseGet(() -> new long[0]);
        if(entries.length%2!=0)return Map.of();
        var result=new LinkedHashMap<BlockPos,BlockState>();
        for(int i=0;i<entries.length;i+=2){
            long index=entries[i+1];
            if(index<0||index>=states.size())return Map.of();
            result.put(BlockPos.of(entries[i]),states.get((int)index));
        }
        return Map.copyOf(result);
    }

    static boolean replaceable(ServerLevel level,BlockPos at,BlockState previous) {
        return level.getBlockEntity(at)==null&&!Blueprint.unsafe(previous)&&Blueprint.pairOffset(previous)==null&&previous.getDestroySpeed(level,at)>=0;
    }

    private static String boundsError(ServerLevel level, Placement placement, Blueprint blueprint) {
        var origin = placement.origin;
        var size = blueprint.transformedSize(placement.rotation);
        var end = origin.offset(size).offset(-1,-1,-1);
        if (!level.isInWorldBounds(origin) || !level.isInWorldBounds(end)
                || level.isOutsideBuildHeight(origin) || level.isOutsideBuildHeight(end)
                || !level.getWorldBorder().isWithinBounds(origin) || !level.getWorldBorder().isWithinBounds(end)) {
            return "Dimensões do esquema ultrapassam os limites do mundo.";
        }
        return "";
    }

    private static Status inspect(ServerLevel level, ServerPlayer player, ProjectedTerrain terrain, BlockPos at,
                                  BlockState desired, boolean unknown) {
        if (!level.isInWorldBounds(at) || !level.getWorldBorder().isWithinBounds(at)) return Status.OUTSIDE;
        if (!level.hasChunkAt(at)) return Status.UNLOADED;
        if (unknown || Blueprint.unsafe(desired) || Blueprint.material(desired) == Items.AIR) return Status.UNKNOWN;
        if (!player.mayBuild() || !level.mayInteract(player,at)) return Status.PROTECTED;
        var previous = level.getBlockState(at);
        if (BuilderWork.installed(level,at,previous,desired)) return Status.SATISFIED;
        if(!replaceable(level,at,previous)||!mayInspect(level,player,at,Access.TERRAIN))return Status.PROTECTED;
        terrain.unloaded = false;
        try {
            var below = at.below();
            boolean survives = (!(desired.getBlock() instanceof FallingBlock)
                || terrain.getBlockState(below).isFaceSturdy(terrain,below,Direction.UP)) && desired.canSurvive(terrain,at);
            if (terrain.unloaded) return Status.UNLOADED;
            if(!survives)return Status.UNSUPPORTED;
            return BuilderWork.available(previous,desired)?Status.READY:Status.CONFLICT;
        } catch (RuntimeException error) {
            return Status.UNSUPPORTED;
        }
    }

    public enum Access { TERRAIN, STOCK, CAPTURE }

    /** Claim integrations can deny read-only planning checks without simulating a player click. */
    public static final class AccessCheck extends Event implements ICancellableEvent {

        public final ServerLevel level;
        public final ServerPlayer player;
        public final BlockPos pos;
        public final Access access;

        private AccessCheck(ServerLevel level,ServerPlayer player,BlockPos pos,Access access) {
            this.level=level;
            this.player=player;
            this.pos=pos;
            this.access=access;
        }
    }

    static boolean mayInspect(ServerLevel level,ServerPlayer player,BlockPos pos,Access access) {
        return player.mayBuild() && level.mayInteract(player,pos)
            && !net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new AccessCheck(level,player,pos,access)).isCanceled();
    }

    /** Supplies planned neighbors to vanilla support checks without writing a block or loading a chunk. */
    static final class ProjectedTerrain implements LevelReader {
        private final ServerLevel level;
        private final java.util.function.BiFunction<BlockPos,BlockState,BlockState> overlay;
        private boolean unloaded;

        ProjectedTerrain(ServerLevel level, java.util.function.BiFunction<BlockPos,BlockState,BlockState> overlay) {
            this.level = level;
            this.overlay = overlay;
        }

        @Override public BlockState getBlockState(BlockPos at) {
            if (level.isOutsideBuildHeight(at)) return Blocks.VOID_AIR.defaultBlockState();
            if (!hasChunk(at.getX() >> 4,at.getZ() >> 4)) return Blocks.VOID_AIR.defaultBlockState();
            return overlay.apply(at,level.getBlockState(at));
        }

        @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
        @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
        @Override public ChunkAccess getChunk(int x,int z,ChunkStatus status,boolean load) {
            var chunk = level.getChunkSource().getChunkNow(x,z);
            if (chunk == null) unloaded = true;
            return chunk;
        }
        @Override public boolean hasChunk(int x,int z) { return getChunk(x,z,ChunkStatus.FULL,false) != null; }
        @Override public BlockGetter getChunkForCollisions(int x,int z) { return hasChunk(x,z) ? this : null; }
        @Override public int getHeight(Heightmap.Types type,int x,int z) {
            return hasChunk(x >> 4,z >> 4) ? level.getHeight(type,x,z) : level.getMinY();
        }
        @Override public float getShade(net.minecraft.core.Direction direction, boolean shade) { return level.getShade(direction,shade); }
        @Override public int getBlockTint(BlockPos pos, net.minecraft.world.level.ColorResolver resolver) { return level.getBlockTint(pos,resolver); }
        @Override public int getSkyDarken() { return level.getSkyDarken(); }
        @Override public net.minecraft.world.level.biome.BiomeManager getBiomeManager() { return level.getBiomeManager(); }
        @Override public Holder<Biome> getUncachedNoiseBiome(int x,int y,int z) { return level.getUncachedNoiseBiome(x,y,z); }
        @Override public boolean isClientSide() { return false; }
        @Override public int getSeaLevel() { return level.getSeaLevel(); }
        @Override public DimensionType dimensionType() { return level.dimensionType(); }
        @Override public LevelLightEngine getLightEngine() { return level.getLightEngine(); }
        @Override public net.minecraft.world.attribute.EnvironmentAttributeReader environmentAttributes() { return level.environmentAttributes(); }
        @Override public net.minecraft.core.RegistryAccess registryAccess() { return level.registryAccess(); }
        @Override public net.minecraft.world.flag.FeatureFlagSet enabledFeatures() { return level.enabledFeatures(); }
        @Override public WorldBorder getWorldBorder() { return level.getWorldBorder(); }
        @Override public List<VoxelShape> getEntityCollisions(Entity entity,AABB box) { return List.of(); }
    }

    private BuilderPlanning() {}
}
