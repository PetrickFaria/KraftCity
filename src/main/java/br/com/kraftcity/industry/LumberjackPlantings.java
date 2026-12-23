package br.com.kraftcity.industry;

import br.com.kraftcity.persistence.KraftSavedData;

import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.registries.BuiltInRegistries;

/** Per-dimension provenance, independent of which worker operates a post. */
public final class LumberjackPlantings extends SavedData {
    private static final SavedDataType<LumberjackPlantings> TYPE = KraftSavedData.type(
            "kraftcity_lumberjack_plantings", LumberjackPlantings::new, LumberjackPlantings::read, LumberjackPlantings::save);
    record Plot(UUID id,Identifier block,List<BlockPos> roots,boolean ready){}
    private record Growth(Identifier block,List<BlockPos> roots){}
    private static final Map<ServerLevel,List<Growth>> CAPTURED_GROWTH=new WeakHashMap<>();
    private final Map<BlockPos,Identifier> seedlings=new HashMap<>();
    private final Map<BlockPos,Plot> grownRoots=new HashMap<>();
    private final Map<UUID,Plot> plots=new HashMap<>();

    static LumberjackPlantings get(ServerLevel level){
        return KraftSavedData.get(level, TYPE);
    }

    static void placed(ServerLevel level,BlockPos pos,BlockState state){
        if(!(state.getBlock() instanceof SaplingBlock)||EmploymentData.get(level).stations().stream().noneMatch(
            station->station.profession==Profession.LUMBERJACK&&station.dimension.equals(level.dimension())
                &&IndustrialWork.area(level,station).contains(Vec3.atCenterOf(pos))))return;
        get(level).remember(pos,state);
    }

    private void remember(BlockPos pos,BlockState state){
        var previous=grownRoots.get(pos);
        if(previous!=null)remove(previous);
        seedlings.put(pos.immutable(),BuiltInRegistries.BLOCK.getKey(state.getBlock()));
        setDirty();
    }

    static void playerBroke(ServerLevel level,BlockPos pos){
        var data=get(level);
        if(data.seedlings.remove(pos)!=null)data.setDirty();
        var grown=data.grownRoots.get(pos);
        if(grown!=null)data.remove(grown);
    }

    public static void grew(ServerLevel level,BlockState sapling,List<BlockPos> footprint){
        var data=get(level);
        if(footprint.stream().noneMatch(pos->data.seedlings.containsKey(pos)||LumberjackTrees.placed(level,pos)))return;
        var growth=new Growth(BuiltInRegistries.BLOCK.getKey(sapling.getBlock()),
            footprint.stream().map(BlockPos::immutable).toList());
        // Forge can still roll back the tree after a player uses bone meal.
        if(level.captureBlockSnapshots)
            CAPTURED_GROWTH.computeIfAbsent(level,key->new ArrayList<>()).add(growth);
        else data.confirmGrowth(level,growth);
    }

    static void settleGrowth(ServerLevel level){
        var captured=CAPTURED_GROWTH.remove(level);
        if(captured==null)return;
        var data=get(level);
        for(var growth:captured)data.confirmGrowth(level,growth);
    }

    private void confirmGrowth(ServerLevel level,Growth growth){
        if(growth.roots().stream().anyMatch(pos->!level.getBlockState(pos).is(BlockTags.LOGS)))return;
        LumberjackTrees.confirmNaturalRoots(level,growth.roots());
        boolean registered=growth.roots().stream().allMatch(pos->growth.block().equals(seedlings.get(pos)));
        for(var pos:growth.roots())if(seedlings.remove(pos)!=null)setDirty();
        if(registered)add(new Plot(UUID.randomUUID(),growth.block(),growth.roots(),false));
    }

    void claim(CompoundTag job){
        Set<BlockPos> roots=new HashSet<>();
        Arrays.stream(job.getLongArray("roots").orElseGet(() -> new long[0])).mapToObj(BlockPos::of).forEach(roots::add);
        var plot=grownRoots.get(BlockPos.of(job.getLongOr("base", 0L)));
        if(plot!=null&&roots.equals(Set.copyOf(plot.roots())))job.store("planting", net.minecraft.core.UUIDUtil.CODEC,plot.id());
    }

    void completed(CompoundTag job){
        Plot plot;
        if(job.read("planting", net.minecraft.core.UUIDUtil.CODEC).isPresent()){
            plot=plots.get(job.read("planting", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        }else if(br.com.kraftcity.persistence.NbtTypes.contains(job, "planting_seed", Tag.TAG_STRING)){
            var block=Identifier.tryParse(job.getStringOr("planting_seed", ""));
            var roots=Arrays.stream(job.getLongArray("roots").orElseGet(() -> new long[0])).mapToObj(BlockPos::of).distinct().toList();
            if(block==null||roots.size()!=1&&roots.size()!=4)return;
            plot=new Plot(UUID.randomUUID(),block,roots,false);
            job.store("planting", net.minecraft.core.UUIDUtil.CODEC,plot.id());
        }else return;
        if(plot==null||plot.ready())return;
        remove(plot);
        var conflicts=plots.values().stream().filter(Plot::ready)
            .filter(previous->previous.roots().stream().anyMatch(plot.roots()::contains)).toList();
        for(var previous:conflicts)remove(previous);
        add(new Plot(plot.id(),plot.block(),plot.roots(),true));
    }

    List<Plot> ready(){
        return plots.values().stream().filter(Plot::ready).toList();
    }

    Plot ready(UUID id){
        var plot=plots.get(id);
        return plot!=null&&plot.ready()?plot:null;
    }

    boolean pending(Plot plot){return plot.equals(plots.get(plot.id()));}

    void replanted(Plot plot,BlockState state){
        remove(plot);
        for(var pos:plot.roots())remember(pos,state);
    }

    private void add(Plot plot){
        if(!plot.ready())for(var root:plot.roots()){
            var previous=grownRoots.get(root);
            if(previous!=null)remove(previous);
        }
        plots.put(plot.id(),plot);
        if(!plot.ready())for(var root:plot.roots())grownRoots.put(root,plot);
        setDirty();
    }

    private void remove(Plot plot){
        plots.remove(plot.id());
        if(!plot.ready())for(var root:plot.roots())grownRoots.remove(root,plot);
        setDirty();
    }

    private static LumberjackPlantings read(CompoundTag nbt){
        var data=new LumberjackPlantings();
        for(var entry:nbt.getListOrEmpty("seedlings")){
            var row=(CompoundTag)entry;
            var block=Identifier.tryParse(row.getStringOr("block", ""));
            if(block!=null)data.seedlings.put(BlockPos.of(row.getLongOr("pos", 0L)),block);
        }
        for(var entry:nbt.getListOrEmpty("plots")){
            var row=(CompoundTag)entry;
            var block=Identifier.tryParse(row.getStringOr("block", ""));
            var roots=Arrays.stream(row.getLongArray("roots").orElseGet(() -> new long[0])).mapToObj(BlockPos::of).distinct().toList();
            if(block!=null&&row.read("id", net.minecraft.core.UUIDUtil.CODEC).isPresent()&&(roots.size()==1||roots.size()==4))
                data.add(new Plot(row.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(),block,roots,row.getBooleanOr("ready", false)));
        }
        return data;
    }

    private CompoundTag save(CompoundTag nbt){
        var starts=new ListTag();
        seedlings.forEach((pos,block)->{
            var row=new CompoundTag();
            row.putLong("pos",pos.asLong());
            row.putString("block",block.toString());
            starts.add(row);
        });
        var records=new ListTag();
        for(var plot:plots.values()){
            var row=new CompoundTag();
            row.store("id", net.minecraft.core.UUIDUtil.CODEC,plot.id());
            row.putString("block",plot.block().toString());
            row.putLongArray("roots",plot.roots().stream().mapToLong(BlockPos::asLong).toArray());
            row.putBoolean("ready",plot.ready());
            records.add(row);
        }
        nbt.put("seedlings",starts);
        nbt.put("plots",records);
        return nbt;
    }
}
