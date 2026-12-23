package br.com.kraftcity.industry;

import br.com.kraftcity.compat.BlockInteraction;
import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

public final class FarmerWork {
    public static final int HEIGHT=3;
    private static final int HARVEST_UPDATE=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE;
    private FarmerWork(){}

    public static List<BlockPos> zigzag(BlockPos post,int size){
        var path=new ArrayList<BlockPos>(size*size);
        for(int row=0;row<size;row++){
            for(int column=0;column<size;column++){
                int x=(row%2==0?column:size-1-column)-size/2;
                path.add(post.offset(x,1,row-size/2));
            }
        }
        return path;
    }

    static boolean inside(EmploymentData.Station s,int size,BlockPos pos){
        int height=pos.getY()-s.pos.getY();
        return height>=1&&height<=HEIGHT&&Math.abs(pos.getX()-s.pos.getX())<=size/2&&Math.abs(pos.getZ()-s.pos.getZ())<=size/2;
    }
    static BlockState plant(ItemStack seed){
        if(seed.is(Items.SUGAR_CANE))return Blocks.SUGAR_CANE.defaultBlockState();
        Block block=seed.getItem() instanceof BlockItem item?item.getBlock():Blocks.AIR;
        return block instanceof CropBlock||block instanceof StemBlock||block==Blocks.SUGAR_CANE?block.defaultBlockState():null;
    }
    private static Item seed(ServerLevel level,BlockPos pos,BlockState state){
        var stack=state.getCloneItemStack(level,pos,false);
        var planted=plant(stack);
        return planted!=null&&planted.getBlock()==state.getBlock()?stack.getItem():Items.AIR;
    }

    static boolean usableHoe(ItemStack stack) {
        return !stack.isEmpty() && stack.is(net.minecraft.tags.ItemTags.HOES)
            && (!stack.isDamageableItem() || stack.getDamageValue() < stack.getMaxDamage());
    }

    static boolean obtainHoe(ServerLevel level, EmploymentData.Station station, Villager worker) {
        return WorkerTools.obtain(level, station, worker, WorkerTools.Tool.HOE,
                FarmerWork::usableHoe, "farmer_craft_hoe") != WorkerTools.Result.UNAVAILABLE;
    }

    private static final java.util.Map<Villager, Item> SEED_ROUTE=new java.util.WeakHashMap<>();

    static boolean supplying(Villager worker){
        return SEED_ROUTE.containsKey(worker);
    }

    private static boolean supplySeed(ServerLevel level, EmploymentData.Station station, Villager worker,
            List<BlockPos> plots, int size) {
        if(worker.isNoAi())return false;
        var preferred=SEED_ROUTE.get(worker);
        var missing=new java.util.LinkedHashSet<Item>();
        var pending=station.industry.getCompoundOrEmpty("farmer_replant");
        boolean fallow=false;
        for(var base:plots)for(int y=0;y<HEIGHT;y++){
            var pos=base.above(y);
            if(!level.hasChunkAt(pos)||!level.isEmptyBlock(pos)||reservedFruitSpace(level,station,size,pos))continue;
            var soil=level.getBlockState(pos.below());
            if(!soil.is(Blocks.FARMLAND)&&!tillable(soil))continue;
            String crop=pending.getStringOr(Long.toString(pos.asLong()), "");
            if(crop.isEmpty()){fallow=true;continue;}
            var type=net.minecraft.resources.Identifier.tryParse(crop);
            if(type==null)continue;
            var seeds=seed(level,pos,net.minecraftforge.registries.ForgeRegistries.BLOCKS.getValue(type).defaultBlockState());
            if(seeds!=Items.AIR)missing.add(seeds);
        }
        if(fallow)missing.add(Items.WHEAT_SEEDS);
        if(preferred!=null&&missing.remove(preferred)){
            var ordered=new java.util.LinkedHashSet<Item>();
            ordered.add(preferred);
            ordered.addAll(missing);
            missing=ordered;
        }
        for(var seed:missing){
            if(IndustrialWork.find(station,stack->stack.is(seed),0,EmploymentData.COMMON)>=0)continue;
            if(br.com.kraftcity.commerce.SpecialtyWork.supplyFromProfessions(level,station,worker,
                    java.util.EnumSet.allOf(Profession.class),stack->stack.is(seed),1,"farmer_seed_"+net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(seed))){
                SEED_ROUTE.put(worker,seed);
                return true;
            }
        }
        SEED_ROUTE.remove(worker);
        return false;
    }

    static boolean tick(ServerLevel l,EmploymentData.Station s,Villager v){
        var tool=s.getItem(27);
        if(!usableHoe(tool)){
            IndustrialWork.alert(l,s,"tool","Falta enxada/arador utilizável.");
            FarmerLogistics.stayInField(l,s,v);
            return false;
        }
        int size=IndustrialRules.size(l,s);
        if(s.industry.getIntOr("zigzag_size", 0)!=size||s.industry.contains("zigzag_corner")){
            s.industry.putInt("zigzag_size",size);
            s.industry.remove("zigzag_corner");
            s.industry.putInt("zigzag_harvest",0);
            s.industry.putInt("zigzag_plant",0);
            s.setChanged();
        }
        var path=zigzag(s.pos,size);
        if(supplying(v)&&supplySeed(l,s,v,path,size))return true;
        if(plantCane(l,s,v,size,path,tool))return true;
        if(harvest(l,s,v,size,path,tool))return true;
        if(clearFruitSpace(l,s,v,size,path))return true;
        if(sow(l,s,v,size,path,tool))return true;
        if(s.getItem(28).is(Items.BONE_MEAL)){
            for(var base:path)for(int y=0;y<HEIGHT;y++){
                var pos=base.above(y);
                if(!l.hasChunkAt(pos)||FarmerLogistics.deferred(v,pos,l.getGameTime()))continue;
                var state=l.getBlockState(pos);
                if(!(state.getBlock() instanceof CropBlock crop)||crop.isMaxAge(state)||seed(l,pos,state)==Items.AIR)continue;
                int travel=FarmerLogistics.approachCell(l,v,pos,false);
                if(travel<0)continue;
                if(travel==0||harvestCrop(l,s,v,pos,state,crop,tool))return true;
                FarmerLogistics.defer(v,pos,l.getGameTime());
            }
        }
        return supplySeed(l,s,v,path,size);
    }

    private static boolean harvest(ServerLevel l,EmploymentData.Station s,Villager v,int size,List<BlockPos> path,ItemStack tool){
        int total=path.size()*HEIGHT;
        int cursor=s.industry.getIntOr("zigzag_harvest", 0);
        for(int scan=0;scan<total;scan++){
            int index=Math.floorMod(cursor+scan,total);
            var pos=path.get(index/HEIGHT).above(index%HEIGHT);
            if(!l.hasChunkAt(pos))continue;
            var state=l.getBlockState(pos);
            boolean crop=state.getBlock() instanceof CropBlock c&&c.isMaxAge(state)&&seed(l,pos,state)!=Items.AIR;
            boolean cane=state.is(Blocks.SUGAR_CANE)&&ripeCane(l,s,size,pos);
            boolean fruit=stemForFruit(l,s,size,pos,state);
            if(!crop&&!cane&&!fruit)continue;
            if(FarmerLogistics.deferred(v,pos,l.getGameTime()))continue;
            int travel=FarmerLogistics.approachCell(l,v,cane?pos.below():pos,cane||fruit);
            if(travel<0)continue;
            if(travel>0&&!(crop?harvestCrop(l,s,v,pos,state,(CropBlock)state.getBlock(),tool)
                    :harvestSpecial(l,s,v,pos,state,cane,tool))){
                FarmerLogistics.defer(v,pos,l.getGameTime());
                continue;
            }
            s.industry.putInt("zigzag_harvest",travel==0?index:(index+1)%total);
            s.setChanged();
            return true;
        }
        return false;
    }

    private static boolean ripeCane(ServerLevel level,EmploymentData.Station station,int size,BlockPos middle){
        var root=middle.below();
        return inside(station,size,root)&&inside(station,size,middle.above())
            &&level.getBlockState(root).is(Blocks.SUGAR_CANE)&&!level.getBlockState(root.below()).is(Blocks.SUGAR_CANE)
            &&level.getBlockState(root).canSurvive(level,root)
            &&level.getBlockState(middle.above()).is(Blocks.SUGAR_CANE)&&!level.getBlockState(middle.above(2)).is(Blocks.SUGAR_CANE);
    }

    private static boolean same(ServerLevel l,EmploymentData.Station s,Villager v,BlockPos pos,BlockState state,ItemStack tool){
        return s.getItem(27)==tool&&v.getUUID().equals(s.worker)&&Employment.valid(l,v.getUUID())
            &&l.hasChunkAt(pos)&&l.getBlockState(pos)==state;
    }
    private static Item mainCrop(BlockState state, Item seed, List<ItemStack> drops) {
        if (state.is(Blocks.WHEAT)) return Items.WHEAT;
        if (state.is(Blocks.BEETROOTS)) return Items.BEETROOT;
        if (state.is(Blocks.CARROTS) || state.is(Blocks.POTATOES)) return seed;
        var products = drops.stream().filter(stack -> !stack.isEmpty() && !stack.is(seed))
            .map(ItemStack::getItem).distinct().toList();
        return products.size() == 1 ? products.get(0) : Items.AIR;
    }

    private static boolean harvestCrop(ServerLevel l,EmploymentData.Station s,Villager v,BlockPos pos,BlockState state,CropBlock crop,ItemStack tool){
        if(!crop.isMaxAge(state)){
            var meal=s.getItem(28);
            if(IndustrialWork.allowed(l,s,v,pos,null,"bonemeal")&&same(l,s,v,pos,state,tool)
                &&s.getItem(28)==meal&&meal.is(Items.BONE_MEAL)&&crop.isValidBonemealTarget(l,pos,state,net.minecraft.world.level.block.BonemealSource.MOB)){
                if(crop.isBonemealSuccess(l,l.getRandom(),pos,state,net.minecraft.world.level.block.BonemealSource.MOB))crop.performBonemeal(l,l.getRandom(),pos,state,net.minecraft.world.level.block.BonemealSource.MOB);
                s.removeItem(28,1);
                return true;
            }
            return false;
        }
        HarvestTrace.selection(l,s.pos,v,pos,state);
        if(!IndustrialWork.breakAllowed(l,s,v,pos)||!same(l,s,v,pos,state,tool))return false;
        var replanted=crop.getStateForAge(0);
        if(!replanted.canSurvive(l,pos)||!IndustrialWork.placeAllowed(l,s,v,pos,replanted)||!same(l,s,v,pos,state,tool)
            ||!replanted.canSurvive(l,pos))return false;
        var drops=new ArrayList<>(Block.getDrops(state,l,pos,l.getBlockEntity(pos),v,tool));
        Item seed=seed(l,pos,state);
        var naturalSeed=drops.stream().filter(x->x.is(seed)&&!x.isEmpty()).findFirst().orElse(ItemStack.EMPTY);
        boolean fromDrop=!naturalSeed.isEmpty();
        if(fromDrop)naturalSeed.shrink(1);
        int input=fromDrop?-1:IndustrialWork.find(s,x->x.is(seed),0,EmploymentData.COMMON);
        Item produce = mainCrop(state, seed, drops);
        if (produce != Items.AIR) {
            var main = drops.stream().filter(stack -> stack.is(produce) && !stack.isEmpty()).findFirst()
                .map(ItemStack::copy).orElseGet(() -> new ItemStack(produce));
            drops.removeIf(stack -> stack.is(produce));
            main.setCount(ProfessionalToolOutput.cropYield(tool, l.getRandom()));
            drops.add(main);
        }
        drops.removeIf(ItemStack::isEmpty);
        var capacity = ProfessionalToolOutput.multiplied(drops, stack -> stack.is(produce),
            ProfessionalToolOutput.capacityMultiplier(tool));
        boolean replant=fromDrop||input>=0;
        if(!IndustrialWork.exchange(s,input,1,capacity,false)){
            FarmerLogistics.blockedOutput(s,input,1,capacity);
            IndustrialWork.alert(l,s,"space","Inventário cheio; colheita preservada no terreno.");return false;
        }
        if(!l.setBlock(pos,replant?replanted:Blocks.AIR.defaultBlockState(),HARVEST_UPDATE))return false;
        if(input>=0)s.removeItem(input,1);
        int multiplier = produce == Items.AIR ? 1 : ProfessionalToolOutput.goldMultiplier(tool, l.getRandom());
        for(var stack : ProfessionalToolOutput.multiplied(drops, item -> item.is(produce), multiplier))
            dropHarvest(l,s,pos,stack,false);
        FarmerLogistics.rescan(v);
        if(!replant){
            var pending=s.industry.getCompoundOrEmpty("farmer_replant");
            pending.putString(Long.toString(pos.asLong()),net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(crop).toString());
            s.industry.put("farmer_replant",pending);
            IndustrialWork.alert(l,s,"seed","Falta semente para replantar a mesma cultura.");
        }
        state.getSounds(l,pos,v).breakSound().ifPresent(sound -> l.playSound(null,pos,sound.value(),net.minecraft.sounds.SoundSource.BLOCKS,.8F,1F));
        traceHarvest(v,pos,state,l.getBlockState(pos));
        v.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
        IndustrialRules.wear(l,s,tool);
        IndustrialRules.progress(l,s);
        return true;
    }

    private static boolean stemForFruit(ServerLevel l,EmploymentData.Station s,int size,BlockPos pos,BlockState fruit){
        var stem=fruit.is(Blocks.MELON)?Blocks.ATTACHED_MELON_STEM:fruit.is(Blocks.PUMPKIN)?Blocks.ATTACHED_PUMPKIN_STEM:null;
        if(stem==null)return false;
        for(var direction:Direction.Plane.HORIZONTAL){
            var at=pos.relative(direction);
            if(!inside(s,size,at)||!l.hasChunkAt(at))continue;
            var state=l.getBlockState(at);
            if(state.is(stem)&&state.getValue(AttachedStemBlock.FACING)==direction.getOpposite())return true;
        }
        return false;
    }
    private static boolean harvestSpecial(ServerLevel l,EmploymentData.Station s,Villager v,BlockPos pos,BlockState state,boolean cane,ItemStack tool){
        HarvestTrace.selection(l,s.pos,v,pos,state);
        var upper=l.getBlockState(pos.above());
        if(!IndustrialWork.breakAllowed(l,s,v,pos)||cane&&!IndustrialWork.breakAllowed(l,s,v,pos.above())
            ||!same(l,s,v,pos,state,tool)||cane&&(l.getBlockState(pos.above())!=upper||!ripeCane(l,s,IndustrialRules.size(l,s),pos))
            ||!cane&&!stemForFruit(l,s,IndustrialRules.size(l,s),pos,state))return false;
        var drops=cane?List.of(new ItemStack(Items.SUGAR_CANE,2)):Block.getDrops(state,l,pos,null,v,tool);
        Item produce = cane ? Items.SUGAR_CANE : state.is(Blocks.MELON)
            ? (drops.stream().anyMatch(stack -> stack.is(Items.MELON)) ? Items.MELON : Items.MELON_SLICE)
            : Items.PUMPKIN;
        var capacity = ProfessionalToolOutput.multiplied(drops, stack -> stack.is(produce),
            ProfessionalToolOutput.capacityMultiplier(tool));
        if(!IndustrialWork.outputs(s,capacity,false)){
            FarmerLogistics.blockedOutput(s,-1,0,capacity);
            IndustrialWork.alert(l,s,"space","Inventário cheio; colheita preservada no terreno.");return false;
        }
        if(cane&&!l.setBlock(pos.above(),Blocks.AIR.defaultBlockState(),HARVEST_UPDATE))return false;
        if(!l.setBlock(pos,Blocks.AIR.defaultBlockState(),HARVEST_UPDATE)){
            if(cane)l.setBlock(pos.above(),upper,HARVEST_UPDATE);
            return false;
        }
        int multiplier = drops.stream().anyMatch(stack -> stack.is(produce))
            ? ProfessionalToolOutput.goldMultiplier(tool, l.getRandom()) : 1;
        if(cane){
            traceHarvest(v,pos.above(),upper,l.getBlockState(pos.above()));
            if(l.getGameRules().get(GameRules.BLOCK_DROPS)){
                dropHarvest(l,s,pos,new ItemStack(Items.SUGAR_CANE,multiplier),true);
                dropHarvest(l,s,pos.above(),new ItemStack(Items.SUGAR_CANE,multiplier),true);
            }
            FarmerLogistics.rescan(v);
        }else{
            var attached=state.is(Blocks.MELON)?Blocks.ATTACHED_MELON_STEM:Blocks.ATTACHED_PUMPKIN_STEM;
            var mature=(state.is(Blocks.MELON)?Blocks.MELON_STEM:Blocks.PUMPKIN_STEM).defaultBlockState().setValue(StemBlock.AGE,7);
            for(var side:Direction.Plane.HORIZONTAL){
                var stem=pos.relative(side);
                if(!l.hasChunkAt(stem)||!inside(s,IndustrialRules.size(l,s),stem))continue;
                var before=l.getBlockState(stem);
                if(before.is(attached)&&before.getValue(AttachedStemBlock.FACING)==side.getOpposite()){
                    l.setBlock(stem,mature,HARVEST_UPDATE);
                    traceHarvest(v,stem,before,mature);
                }
            }
            for(var stack : ProfessionalToolOutput.multiplied(drops, item -> item.is(produce), multiplier))
                dropHarvest(l,s,pos,stack,false);
            FarmerLogistics.rescan(v);
        }
        state.getSounds(l,pos,v).breakSound().ifPresent(sound -> l.playSound(null,pos,sound.value(),net.minecraft.sounds.SoundSource.BLOCKS,.8F,1F));
        traceHarvest(v,pos,state,l.getBlockState(pos));
        v.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
        IndustrialRules.wear(l,s,tool);
        IndustrialRules.progress(l,s);
        return true;
    }

    private static void dropHarvest(ServerLevel level,EmploymentData.Station station,BlockPos pos,ItemStack stack,boolean raised){
        if(stack.isEmpty())return;
        var drop=new ItemEntity(level,pos.getX()+.5,pos.getY()+(raised?.4:.2),pos.getZ()+.5,stack);
        drop.setDeltaMovement(0,raised?.075:0,0);
        if(raised)drop.setDefaultPickUpDelay();
        drop.getPersistentData().store(FarmerLogistics.HARVEST_STATION, net.minecraft.core.UUIDUtil.CODEC,station.id);
        level.addFreshEntity(drop);
    }

    private static BlockPos fruitSpace(ServerLevel l,EmploymentData.Station s,int size,BlockPos stem){
        BlockPos farmland=null;
        for(var direction:Direction.Plane.HORIZONTAL){
            var pos=stem.relative(direction);
            if(!inside(s,size,pos)||!l.hasChunkAt(pos)||!l.getBlockState(pos).isAir())continue;
            var soil=l.getBlockState(pos.below());
            if(soil.is(BlockTags.DIRT))return pos;
            if(farmland==null&&soil.is(Blocks.FARMLAND))farmland=pos;
        }
        return farmland;
    }
    private static boolean clearFruitSpace(ServerLevel l,EmploymentData.Station s,Villager v,int size,List<BlockPos> path){
        for(var base:path)for(int y=0;y<HEIGHT;y++){
            var stem=base.above(y);
            if(!l.hasChunkAt(stem))continue;
            var state=l.getBlockState(stem);
            if(!(state.getBlock() instanceof StemBlock)||state.getValue(StemBlock.AGE)!=7)continue;
            BlockPos candidate=null;
            boolean ready=false;
            for(var direction:Direction.Plane.HORIZONTAL){
                var pos=stem.relative(direction);
                if(!inside(s,size,pos)||!l.hasChunkAt(pos))continue;
                var soil=l.getBlockState(pos.below());
                var obstacle=l.getBlockState(pos);
                if(obstacle.isAir()&&soil.is(BlockTags.DIRT)){
                    ready=true;
                    break;
                }
                if(!soil.is(Blocks.FARMLAND))continue;
                if(obstacle.isAir()||candidate==null&&(obstacle.is(Blocks.SHORT_GRASS)||obstacle.is(Blocks.FERN)||obstacle.is(Blocks.DEAD_BUSH))){
                    if(candidate==null||!l.getBlockState(candidate).isAir())candidate=pos;
                }
            }
            if(ready)continue;
            if(candidate!=null){
                int travel=FarmerLogistics.approachCell(l,v,candidate,false);
                if(travel==0)return true;
                if(travel>0&&v.onGround()&&IndustrialWork.allowed(l,s,v,candidate.below(),null,"farmer_fruit_space")){
                    var obstacle=l.getBlockState(candidate);
                    if(!obstacle.isAir()){
                        if(!IndustrialWork.breakAllowed(l,s,v,candidate)||l.getBlockState(candidate)!=obstacle
                            ||!l.destroyBlock(candidate,true,v))continue;
                    }
                    if(l.getBlockState(stem)==state&&l.getBlockState(candidate).isAir()
                        &&l.getBlockState(candidate.below()).is(Blocks.FARMLAND)
                        &&FarmerLogistics.jumpOn(v,candidate.below(),stem))return true;
                }
            }
            IndustrialWork.alert(l,s,"fruit_space","Caule maduro sem espaço lateral livre; cultivos vizinhos preservados.");
        }
        return false;
    }

    private static boolean plantCane(ServerLevel l,EmploymentData.Station s,Villager v,int size,List<BlockPos> path,ItemStack tool){
        int slot=IndustrialWork.find(s,stack->stack.is(Items.SUGAR_CANE),0,EmploymentData.COMMON);
        var cane=Blocks.SUGAR_CANE.defaultBlockState();
        if(slot>=0)for(var base:path)for(int y=0;y<HEIGHT;y++){
            var pos=base.above(y);
            if(!l.hasChunkAt(pos)||!l.getBlockState(pos).isAir()
                ||l.getBlockState(pos.below()).is(Blocks.SUGAR_CANE)||!cane.canSurvive(l,pos))continue;
            if(!hasWater(l,s,size,pos)||FarmerLogistics.deferred(v,pos,l.getGameTime()))continue;
            int travel=FarmerLogistics.approachCell(l,v,pos,false);
            if(travel<0)continue;
            if(travel==0)return true;
            if(sowAt(l,s,v,pos,slot,tool)){
                s.industry.putBoolean("farmer_cane_planted",true);
                s.setChanged();
                return true;
            }
            FarmerLogistics.defer(v,pos,l.getGameTime());
        }
        if(s.industry.getBooleanOr("farmer_cane_planted", false)){
            s.industry.remove("farmer_cane_planted");
            s.industry.putInt("zigzag_plant",0);
            s.industry.putInt("zigzag_harvest",0);
            s.setChanged();
        }
        return false;
    }

    private static boolean hasWater(ServerLevel l,EmploymentData.Station s,int size,BlockPos crop){
        for(var side:Direction.Plane.HORIZONTAL){
            var adjacent=crop.relative(side);
            var water=adjacent.below();
            if(inside(s,size,adjacent)&&l.hasChunkAt(water)&&l.getBlockState(water).is(Blocks.WATER))return true;
        }
        return false;
    }

    private static void traceHarvest(Villager v,BlockPos pos,BlockState before,BlockState after){
        com.mojang.logging.LogUtils.getLogger().debug(
            "Farmer {} at {} harvest changed {}: {} -> {}",v.getUUID(),v.position(),pos,before,after);
    }

    private static boolean reservedFruitSpace(ServerLevel l,EmploymentData.Station s,int size,BlockPos pos){
        for(var direction:Direction.Plane.HORIZONTAL){
            var stem=pos.relative(direction);
            if(inside(s,size,stem)&&l.hasChunkAt(stem)&&l.getBlockState(stem).getBlock() instanceof StemBlock
                &&pos.equals(fruitSpace(l,s,size,stem)))return true;
        }
        return false;
    }
    private static boolean sow(ServerLevel l,EmploymentData.Station s,Villager v,int size,List<BlockPos> path,ItemStack tool){
        if(IndustrialWork.find(s,x->plant(x)!=null,0,EmploymentData.COMMON)<0)return false;
        var pending=s.industry.getCompoundOrEmpty("farmer_replant");
        int total=path.size()*HEIGHT;
        int cursor=s.industry.getIntOr("zigzag_plant", 0);
        // An empty plot with a saved species is maintained before opening a new one.
        for(boolean repair:new boolean[]{true,false}){
            if(repair&&pending.isEmpty())continue;
            for(int scan=0;scan<total;scan++){
                int index=Math.floorMod(cursor+scan,total);
                var pos=path.get(index/HEIGHT).above(index%HEIGHT);
                var key=Long.toString(pos.asLong());
                if(pending.contains(key)!=repair||!l.hasChunkAt(pos))continue;
                var state=l.getBlockState(pos);
                if(!state.isAir()){
                    if(repair){pending.remove(key);s.setChanged();}
                    continue;
                }
                if(reservedFruitSpace(l,s,size,pos)||FarmerLogistics.deferred(v,pos,l.getGameTime()))continue;
                int slot=sowingSlot(l,s,size,pos);
                if(slot<0)continue;
                int travel=FarmerLogistics.approachCell(l,v,pos,false);
                if(travel<0)continue;
                if(travel>0&&!sowAt(l,s,v,pos,slot,tool)){
                    FarmerLogistics.defer(v,pos,l.getGameTime());
                    continue;
                }
                s.industry.putInt("zigzag_plant",travel==0?index:(index+1)%total);
                s.setChanged();
                return true;
            }
        }
        return false;
    }
    private static int sowingSlot(ServerLevel l,EmploymentData.Station s,int size,BlockPos pos){
        var key=Long.toString(pos.asLong());
        var pending=s.industry.getCompoundOrEmpty("farmer_replant").getStringOr(key, "");
        var soil=l.getBlockState(pos.below());
        if(!soil.is(Blocks.FARMLAND)&&!tillable(soil))return -1;
        int slot=-1,best=0;
        for(int i=0;i<EmploymentData.COMMON;i++){
            var candidate=plant(s.getItem(i));
            if(candidate==null||!pending.isEmpty()&&!net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(candidate.getBlock()).toString().equals(pending))continue;
            if(candidate.is(Blocks.SUGAR_CANE))continue;
            boolean stem=candidate.getBlock() instanceof StemBlock;
            int border=Math.max(Math.abs(pos.getX()-s.pos.getX()),Math.abs(pos.getZ()-s.pos.getZ()));
            if(stem&&(border!=size/2||fruitSpace(l,s,size,pos)==null))continue;
            int priority=stem?2:1;
            if(priority>best){slot=i;best=priority;}
        }
        return slot;
    }

    private static boolean tillable(BlockState soil){
        return soil.is(Blocks.DIRT)||soil.is(Blocks.GRASS_BLOCK)||soil.is(Blocks.COARSE_DIRT)||soil.is(Blocks.ROOTED_DIRT);
    }
    private static boolean sowAt(ServerLevel l,EmploymentData.Station s,Villager v,BlockPos pos,int slot,ItemStack tool){
        var seed=s.getItem(slot);
        var crop=plant(seed);
        var ground=pos.below();
        var soil=l.getBlockState(ground);
        if(crop==null||!IndustrialWork.placeAllowed(l,s,v,pos,crop)
            ||s.getItem(slot)!=seed||!same(l,s,v,pos,Blocks.AIR.defaultBlockState(),tool))return false;
        boolean till=!crop.is(Blocks.SUGAR_CANE)&&tillable(soil);
        if(till){
            if(!br.com.kraftcity.builder.BuilderSafety.routingAreas(l,v,net.minecraft.world.phys.AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(ground))).isEmpty()
                    ||!IndustrialWork.breakAllowed(l,s,v,ground))return false;
            var actor=IndustrialWork.actor(l,s,v);
            var hit=new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(ground),
                net.minecraft.core.Direction.UP,ground,false);
            boolean canInteract = BlockInteraction.canUseItem(actor,InteractionHand.MAIN_HAND,ground,hit);
            if(!canInteract)return false;
            var result=soil.is(Blocks.COARSE_DIRT)||soil.is(Blocks.ROOTED_DIRT)
                ?Blocks.DIRT.defaultBlockState():Blocks.FARMLAND.defaultBlockState();
            if(!IndustrialWork.placeAllowed(l,s,v,ground,result)||s.getItem(slot)!=seed||l.getBlockState(ground)!=soil
                    ||!same(l,s,v,pos,Blocks.AIR.defaultBlockState(),tool))return false;
            var transform=tool.get(net.minecraft.core.component.DataComponents.BLOCK_TRANSFORMER);
            if(transform==null)return false;
            var held=actor.getMainHandItem();
            actor.setItemInHand(InteractionHand.MAIN_HAND,tool.copy());
            try {
                var context=new net.minecraft.world.item.context.UseOnContext(actor,InteractionHand.MAIN_HAND,hit);
                if(!transform.value().transformBlock(context).consumesAction()||!l.getBlockState(ground).is(result.getBlock()))return false;
            } finally {
                actor.setItemInHand(InteractionHand.MAIN_HAND,held);
            }
            // Coarse and rooted dirt first become ordinary dirt. Plant only after a later pass.
            if(!result.is(Blocks.FARMLAND)){
                IndustrialRules.wear(l,s,tool);
                v.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
                return true;
            }
        }
        if(crop.canSurvive(l,pos)&&l.setBlock(pos,crop,3)){
            s.removeItem(slot,1);
            v.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
            s.industry.getCompoundOrEmpty("farmer_replant").remove(Long.toString(pos.asLong()));
            s.setChanged();
            if(till)IndustrialRules.wear(l,s,tool);
            return true;
        }else if(till){
            l.setBlock(ground,soil,3);
        }
        return false;
    }
}
