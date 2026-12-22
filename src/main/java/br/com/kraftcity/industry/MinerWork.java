package br.com.kraftcity.industry;

import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.WorkMenu;
import br.com.kraftcity.employment.WorkplaceVisits;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.listener.Priority;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;

public final class MinerWork {
    private static final String SELECT="KraftCityMiningSelection";
    private static final String TASK="mining_task";
    private static final int REACH_SQUARED=16;
    private static final int MAX_RANGE=100;
    private static final String CUT="cut";
    private static final java.util.Map<Villager,ActiveCut> CUTS=new java.util.WeakHashMap<>();
    private static final java.util.Map<Villager,Long> COMPLETED_AT=new java.util.WeakHashMap<>();

    private static final class ActiveCut {
        final BlockPos pos;
        final BlockState block;
        final ItemStack tool;
        final int duration;
        long last=Long.MIN_VALUE;
        int stage=-1;

        ActiveCut(BlockPos pos,BlockState block,ItemStack tool,int duration){
            this.pos=pos;
            this.block=block;
            this.tool=tool;
            this.duration=duration;
        }
    }

    public static int blockGoal(int level){return 100*Math.max(1,Math.min(IndustrialRules.MAX_LEVEL,level));}

    static int miningTicks(BlockState block,net.minecraft.world.entity.player.Player player,BlockPos pos){
        float progress=block.getDestroyProgress(player,player.level(),pos);
        if(!(progress>0))return Integer.MAX_VALUE;
        return (int)Math.ceil(Math.max(1,Math.ceil(1.0F/progress))*1.5);
    }

    static boolean cutting(Villager worker){
        return CUTS.containsKey(worker)||COMPLETED_AT.getOrDefault(worker,Long.MIN_VALUE)==worker.level().getGameTime();
    }

    static boolean nearingFace(Villager worker){
        var approach=APPROACHES.get(worker);
        return approach!=null&&worker.distanceToSqr(Vec3.atCenterOf(approach.block()))<=25
            &&(!worker.getNavigation().isDone()||worker.getMoveControl().hasWanted());
    }

    static void pause(Villager worker){
        var cut=CUTS.remove(worker);
        if(cut!=null&&worker.level() instanceof ServerLevel level)
            level.destroyBlockProgress(worker.getId(),cut.pos,-1);
    }

    static void finishTick(ServerLevel level,Villager worker){
        var cut=CUTS.get(worker);
        if(cut!=null&&cut.last!=level.getGameTime())pause(worker);
    }

    static boolean stagePickaxeSupply(ServerLevel level,EmploymentData.Station station,Villager worker){
        var task=station.industry.getCompoundOrEmpty(TASK);
        if(task.isEmpty()||task.getBooleanOr("pickaxe_supply_started", false))return false;
        boolean returning=task.getBooleanOr("pickaxe_supply_return", false);
        if((returning||worker.distanceToSqr(Vec3.atCenterOf(station.pos))>40*40)
                &&ProfessionalReturn.toPost(level,station,worker)){
            WorkplaceVisits.allowSupplyVisit(worker);
            if(!returning){task.putBoolean("pickaxe_supply_return",true);station.setChanged();}
            return true;
        }
        task.remove("pickaxe_supply_return");
        task.putBoolean("pickaxe_supply_started",true);
        station.setChanged();
        return false;
    }

    public static int selectedSize(EmploymentData.Station station) {
        int selected=station.industry.getIntOr("mining_size", 0);
        return validSize(selected,5)?selected:3;
    }

    public static boolean validSize(int size,int level) {
        return size>=3&&size<=1+2*Math.max(1,Math.min(5,level))&&size%2!=0;
    }

    public static void configure(ServerPlayer player,WorkMenu menu,EmploymentData.Station station,int size,boolean begin) {
        var level=player.level();
        if(station.profession!=Profession.MINER||station.worker==null||!Employment.valid(level,station.worker)
                ||player.isSpectator()||!player.mayBuild()||!level.mayInteract(player,station.pos)||!menu.getCarried().isEmpty())return;
        if(!begin){
            if(!validSize(size,IndustrialRules.level(level,station)))return;
            station.industry.putInt("mining_size",size);
            station.setChanged();
            return;
        }
        var selection=new CompoundTag();
        selection.store("station", net.minecraft.core.UUIDUtil.CODEC,station.id);
        selection.store("worker", net.minecraft.core.UUIDUtil.CODEC,station.worker);
        selection.putString("dimension",level.dimension().identifier().toString());
        selection.putLong("until",level.getGameTime()+600);
        player.getPersistentData().put(SELECT,selection);
        player.closeContainer();
        player.sendSystemMessage(Component.literal("Clique na face do bloco inicial. Agache e clique para cancelar."));
    }

    @SubscribeEvent(priority=Priority.HIGH)
    public static void select(PlayerInteractEvent.RightClickBlock event) {
        if(!(event.getEntity() instanceof ServerPlayer player)||!player.getPersistentData().contains(SELECT))return;
        var level=player.level();
        var tags=player.getPersistentData();
        var selection=tags.getCompoundOrEmpty(SELECT);
        if(level.getGameTime()>=selection.getLongOr("until", 0L)||!level.dimension().identifier().toString().equals(selection.getStringOr("dimension", ""))){
            tags.remove(SELECT);
            player.sendSystemMessage(Component.literal("A seleção de mineração expirou."));
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
        if(event.getHand()!=InteractionHand.MAIN_HAND)return;
        if(player.isShiftKeyDown()){
            tags.remove(SELECT);
            player.sendSystemMessage(Component.literal("Seleção de mineração cancelada."));
            return;
        }
        var station=EmploymentData.get(level).station(selection.read("station", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        var target=event.getPos();
        if(station==null||!station.at(level,station.pos)||station.profession!=Profession.MINER
                ||!selection.read("worker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(station.worker)||!Employment.valid(level,station.worker)
                ||player.isSpectator()||!player.mayBuild()||!level.mayInteract(player,station.pos)
                ||!level.mayInteract(player,target)||!level.getWorldBorder().isWithinBounds(target)
                ||player.getEyePosition().distanceToSqr(event.getHitVec().getLocation())>36
                ||!withinRange(station,target)||!canMine(level,target,level.getBlockState(target))){
            player.sendSystemMessage(Component.literal("Alvo fora do alcance, protegido ou incompatível com a mineração."));
            return;
        }
        // The hit face points out of the block. The tunnel proceeds into it.
        var direction=event.getFace().getOpposite();
        start(station,target,direction,selectedSize(station));
        tags.remove(SELECT);
        player.sendSystemMessage(Component.literal("Mineração registrada: "+direction.getName()+"."));
    }

    static void start(EmploymentData.Station station,BlockPos target,Direction direction,int size) {
        var task=new CompoundTag();
        task.putLong("origin",target.asLong());
        task.putString("direction",direction.getName());
        task.putInt("size",size);
        task.store("worker", net.minecraft.core.UUIDUtil.CODEC,station.worker);
        station.industry.put(TASK,task);
        station.industry.remove("mining_status");
        station.setChanged();
    }

    public static AABB circulation(BlockPos post) {
        return new AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(post.offset(-3,1,-3)),net.minecraft.world.phys.Vec3.atLowerCornerOf(post.offset(4,8,4)));
    }

    static boolean withinRange(EmploymentData.Station station,BlockPos pos) {
        return station.pos.distSqr(pos) <= MAX_RANGE*MAX_RANGE;
    }

    private static int horizontalDistance(BlockPos post,BlockPos pos,Direction direction) {
        return Math.abs((pos.getX()-post.getX())*direction.getStepX()
                +(pos.getZ()-post.getZ())*direction.getStepZ());
    }

    static BlockPos cell(BlockPos origin,Direction direction,int size,int depth,int index) {
        int radius=size/2;
        int x=index%size-radius;
        int row=index/size;
        var center=origin.relative(direction,depth);
        if(direction.getAxis().isVertical())return center.offset(x,0,row-radius);
        return center.relative(direction.getClockWise(),x).above(row-radius);
    }

    static boolean canMine(ServerLevel level,BlockPos pos,BlockState state) {
        return !state.isAir()&&!state.hasBlockEntity()&&!state.is(BlockTags.BEDS)
                &&state.getDestroySpeed(level,pos)>=0&&!state.is(BlockTags.WITHER_IMMUNE)
                &&(state.is(BlockTags.MINEABLE_WITH_PICKAXE)||state.is(BlockTags.BASE_STONE_OVERWORLD)
                    ||state.is(BlockTags.BASE_STONE_NETHER)||state.is(BlockTags.DIRT));
    }

    private enum Hazard {
        CHUNK("A frente depende de um trecho descarregado."),
        LAVA("Há lava junto à frente de mineração."),
        FLUID("Há líquido junto à frente de mineração."),
        FALLING_BLOCK("Há um bloco instável acima da frente de mineração.");

        final String message;
        Hazard(String message) { this.message=message; }
    }

    private static Hazard obstacle(ServerLevel level,BlockPos pos) {
        for(var side:Direction.values()){
            var neighbor=pos.relative(side);
            if(!level.hasChunkAt(neighbor))return Hazard.CHUNK;
            var fluid=level.getFluidState(neighbor);
            if(fluid.is(net.minecraft.tags.FluidTags.LAVA))return Hazard.LAVA;
            if(!fluid.isEmpty())return Hazard.FLUID;
        }
        return level.getBlockState(pos.above()).getBlock() instanceof FallingBlock
                ? Hazard.FALLING_BLOCK : null;
    }

    private record Approach(BlockPos block,BlockPos feet) {}
    private static final java.util.Map<Villager,Approach> APPROACHES=new java.util.WeakHashMap<>();
    private static final java.util.Map<Villager,String> ROUTE_OBSTACLES=new java.util.WeakHashMap<>();

    static boolean dryFooting(ServerLevel level, BlockPos feet) {
        if(!level.hasChunkAt(feet)||!level.getWorldBorder().isWithinBounds(feet))return false;
        for(var pos:java.util.List.of(feet.below(),feet,feet.above())){
            var state=level.getBlockState(pos);
            if(!state.getFluidState().isEmpty()||state.isBurning(level,pos)||state.is(Blocks.MAGMA_BLOCK)
                    ||state.is(Blocks.POWDER_SNOW))return false;
        }
        return true;
    }

    private static Vec3 standingAt(ServerLevel level, Villager worker, BlockPos feet) {
        if(!dryFooting(level,feet))return null;
        var ground=feet.below();
        var surface=level.getBlockState(ground).getCollisionShape(level, ground);
        if(surface.isEmpty())return null;
        // The path cell above a slab or stair is an integer coordinate. The
        // worker's feet and eye can both be half a block below that coordinate.
        var stand=Vec3.atBottomCenterOf(feet).add(0,surface.max(Direction.Axis.Y)-1,0);
        var box=worker.getBoundingBox().move(stand.subtract(worker.position())).deflate(.02);
        return level.getBlockCollisions(worker,box).iterator().hasNext()?null:stand;
    }

    private static boolean workReach(ServerLevel level,Villager worker,BlockPos pos) {
        return worker.onGround()&&!worker.isInWater()&&!worker.isInLava()
                &&!worker.blockPosition().equals(pos)&&!worker.blockPosition().below().equals(pos)
                &&visibleFace(level,worker,worker.getEyePosition(),pos);
    }

    private static boolean visibleFace(ServerLevel level,Villager worker,Vec3 eye,BlockPos pos){
        var block=Vec3.atCenterOf(pos);
        if(eye.distanceToSqr(block)>REACH_SQUARED)return false;
        for(var face:Direction.values()){
            var edge=block.add(face.getStepX()*.48,face.getStepY()*.48,face.getStepZ()*.48);
            var hit=level.clip(new net.minecraft.world.level.ClipContext(eye,edge,
                    net.minecraft.world.level.ClipContext.Block.COLLIDER,net.minecraft.world.level.ClipContext.Fluid.NONE,worker));
            if(hit.getType()==net.minecraft.world.phys.HitResult.Type.MISS||hit.getBlockPos().equals(pos))return true;
        }
        return false;
    }

    static int approach(ServerLevel level,Villager worker,BlockPos target,int size) {
        if(workReach(level,worker,target)){
            APPROACHES.remove(worker);
            ROUTE_OBSTACLES.remove(worker);
            FarmerLogistics.stopRoute(worker);
            return 1;
        }
        WorkplaceVisits.allowSupplyVisit(worker);
        return br.com.kraftcity.commerce.BakerWork.withLongPathSearch(worker,()->{
            var previous=APPROACHES.remove(worker);
            if(previous!=null&&previous.block.equals(target)&&standingAt(level,worker,previous.feet)!=null){
                int travel=approachFrom(level,worker,target,previous.feet);
                if(travel==0){APPROACHES.put(worker,previous);return 0;}
                if(travel==1)return 1;
            }
            var cells=new java.util.ArrayList<BlockPos>();
            int safeCells=0;
            for(int x=-3;x<=3;x++)for(int z=-3;z<=3;z++){
                for(int y=-Math.min(5,size/2+3);y<=2;y++){
                    var feet=target.offset(x,y,z);
                    if(target.equals(feet)||target.equals(feet.below())
                            ||previous!=null&&previous.block.equals(target)&&feet.equals(previous.feet))continue;
                    var stand=standingAt(level,worker,feet);
                    if(stand==null)continue;
                    safeCells++;
                    if(visibleFace(level,worker,stand.add(0,worker.getEyeHeight(),0),target))cells.add(feet);
                }
            }
            cells.sort(java.util.Comparator.comparingDouble(pos->pos.distToCenterSqr(worker.position())));
            for(var feet:cells){
                int travel=approachFrom(level,worker,target,feet);
                if(travel==0){APPROACHES.put(worker,new Approach(target,feet));return 0;}
                if(travel==1)return 1;
            }
            ROUTE_OBSTACLES.put(worker, safeCells==0 ? "Falta piso firme ou altura livre junto à frente."
                    : cells.isEmpty() ? "A frente ainda não tem uma face visível a partir de um apoio seguro."
                    : "Não foi encontrada uma rota segura de ida e volta até a frente.");
            return -1;
        });
    }

    private static int approachFrom(ServerLevel level, Villager worker, BlockPos target, BlockPos feet) {
        int result=FarmerLogistics.approachMiningCell(level,worker,feet);
        if(result!=1)return result;
        if(workReach(level,worker,target))return 1;
        var stand=standingAt(level,worker,feet);
        if(stand==null||!visibleFace(level,worker,stand.add(0,worker.getEyeHeight(),0),target)
                ||stand.subtract(worker.position()).horizontalDistanceSqr()<.0009)return -1;
        // Vanilla may advance past a waypoint as soon as the worker reaches
        // its edge. At a narrow working ledge the edge can obscure the face.
        worker.getMoveControl().setWantedPosition(stand.x,stand.y,stand.z,.25);
        return 0;
    }

    private static boolean equip(ServerLevel level,EmploymentData.Station station,Villager worker,BlockState target) {
        java.util.function.Predicate<ItemStack> compatible=stack->WorkerTools.usable(stack)
                &&stack.getItem() instanceof PickaxeItem
                &&(!target.requiresCorrectToolForDrops()||stack.isCorrectToolForDrops(target));
        var present=station.getItem(EmploymentData.TOOL);
        if(compatible.test(present))return true;
        var packed=station.getItem(EmploymentData.EQUIPMENT);
        if(compatible.test(packed)&&WorkshopMaterials.prepareSpare(station))return true;
        int spare=IndustrialWork.find(station,compatible,0,EmploymentData.COMMON);
        if(spare>=0){
            var replacement=station.getItem(spare);
            station.setItem(spare,present);
            station.setItem(EmploymentData.TOOL,replacement);
            return true;
        }
        if(target.requiresCorrectToolForDrops()&&!new ItemStack(Items.WOODEN_PICKAXE).isCorrectToolForDrops(target)){
            if(!(WorkerTools.usable(present)&&present.getItem() instanceof PickaxeItem)
                    &&WorkerTools.obtain(level,station,worker,WorkerTools.Tool.PICKAXE,
                        stack->stack.getItem() instanceof PickaxeItem,"miner_craft_pickaxe")==WorkerTools.Result.WORKING)
                return false;
            IndustrialWork.alert(level,station,"miner_tier","É necessária uma picareta de nível adequado para este bloco.");
            return false;
        }
        var result = WorkerTools.obtain(level, station, worker, WorkerTools.Tool.PICKAXE, compatible, "miner_craft_pickaxe");
        if (result == WorkerTools.Result.UNAVAILABLE)
            IndustrialWork.alert(level, station, "miner_wood", "Faltam materiais para fabricar uma picareta.");
        return result == WorkerTools.Result.READY;
    }

    private static BlockPos spiral(BlockPos center,int radius,int depth) {
        int side=2*radius, index=Math.floorMod(depth,side*4);
        if(index<side)return center.offset(-radius+index,0,-radius);
        if(index<side*2)return center.offset(radius,0,-radius+index-side);
        if(index<side*3)return center.offset(radius-index+side*2,0,radius);
        return center.offset(-radius,0,radius-index+side*3);
    }

    private static boolean makeStairs(ServerLevel level,net.minecraft.world.SimpleContainer stock) {
        var tested=new java.util.HashSet<net.minecraft.world.item.Item>();
        for(int slot=0;slot<stock.getContainerSize();slot++){
            var wood=stock.getItem(slot);
            var boards=wood.is(ItemTags.PLANKS)?wood:WorkshopMaterials.boards(level,wood);
            if(boards.isEmpty()||!tested.add(boards.getItem()))continue;
            var type=boards.getItem();
            int count=stock.countItem(type);
            int available=count;
            for(int log=0;log<stock.getContainerSize()&&available<6;log++){
                var item=stock.getItem(log);
                if(WorkshopMaterials.boards(level,item).is(type))available+=4*item.getCount();
            }
            if(available<6)continue;
            var grid=new net.minecraft.world.inventory.CraftingContainer(new net.minecraft.world.inventory.AbstractContainerMenu(null,-1){
                @Override public boolean stillValid(net.minecraft.world.entity.player.Player player){return false;}
                @Override public ItemStack quickMoveStack(net.minecraft.world.entity.player.Player player,int index){return ItemStack.EMPTY;}
            },3,3);
            var one=boards.copy();
            one.setCount(1);
            for(int cell:new int[]{0,3,4,6,7,8})grid.setItem(cell,one.copy());
            var recipe=level.getRecipeManager().getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING,grid,level).orElse(null);
            if(recipe==null)continue;
            var stairs=recipe.assemble(grid);
            if(!(stairs.getItem() instanceof BlockItem block)||!(block.getBlock() instanceof StairBlock)||stairs.getCount()!=4)continue;
            for(int missing=6-count;missing>0;missing-=4){
                if(!WorkshopMaterials.addBoards(level,stock,stack->stack.is(type)))return false;
            }
            if(WorkshopMaterials.consume(stock,stack->stack.is(type),6)!=6)return false;
            return WorkshopMaterials.add(stock,stairs);
        }
        return false;
    }

    private static boolean stairs(ServerLevel level,EmploymentData.Station station,Villager worker,
            BlockPos center,Direction direction,int size,int depth,CompoundTag task) {
        var anchor=direction==Direction.UP?center.below(2):center;
        var pos=spiral(anchor,size/2,depth);
        boolean landing=direction==Direction.DOWN&&depth>0&&depth%(size-1)==0;
        var existing=level.getBlockState(pos);
        if(existing.getBlock() instanceof StairBlock||landing&&pathSupport(existing)){
            task.remove("path_waiting");
            return true;
        }
        if(!level.isEmptyBlock(pos)||!withinRange(station,pos)||!level.getFluidState(pos).isEmpty())return false;
        if(approach(level,worker,pos,size)!=1)return false;
        var stock=WorkshopMaterials.snapshot(station);
        int slot=pathMaterial(level,stock,landing);
        if(slot<0){
            if(!task.contains("path_waiting")){
                task.putLong("path_waiting",pos.asLong());
                station.setChanged();
            }
            boolean supplying=landing?WorkshopMaterials.supply(level,station,worker,
                    stack->vanillaPlanks(stack)||vanillaPlanks(WorkshopMaterials.boards(level,stack)),1,"miner_landing_wood")
                    :WorkshopMaterials.supplyWood(level,station,worker,"miner_stair_wood");
            if(!supplying)
                IndustrialWork.alert(level,station,"miner_stair_wood",landing
                        ?"Falta madeira para construir o patamar da mina."
                        :"Falta madeira da mesma espécie para fabricar escadas.");
            return false;
        }
        var next=spiral(anchor,size/2,depth+1);
        var face=Direction.fromNormal(next.getX()-pos.getX(),0,next.getZ()-pos.getZ());
        if(direction==Direction.DOWN)face=face.getOpposite();
        var block=((BlockItem)stock.getItem(slot).getItem()).getBlock();
        var state=landing?block.defaultBlockState():block.defaultBlockState().setValue(StairBlock.FACING,face);
        if(!IndustrialWork.placeAllowed(level,station,worker,pos,state,"miner_stairs")
                ||!level.isEmptyBlock(pos)||!level.setBlock(pos,state,Block.UPDATE_ALL))return false;
        stock.removeItem(slot,1);
        WorkshopMaterials.commit(station,stock);
        task.remove("path_waiting");
        worker.swing(InteractionHand.MAIN_HAND);
        return true;
    }

    private static boolean pathSupport(BlockState state) {
        return state.getBlock() instanceof StairBlock||vanillaPlanks(new ItemStack(state.getBlock()));
    }

    private static boolean vanillaPlanks(ItemStack stack) {
        var id=net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(stack.getItem());
        return stack.is(ItemTags.PLANKS)&&id!=null&&id.getNamespace().equals("minecraft");
    }

    private static int pathMaterial(ServerLevel level,net.minecraft.world.SimpleContainer stock,boolean landing) {
        if(!landing){
            int slot=firstStair(stock);
            return slot>=0||!makeStairs(level,stock)?slot:firstStair(stock);
        }
        for(int pass=0;pass<2;pass++){
            for(int slot=0;slot<stock.getContainerSize();slot++)if(vanillaPlanks(stock.getItem(slot)))return slot;
            if(pass==0&&!WorkshopMaterials.addBoards(level,stock,MinerWork::vanillaPlanks))break;
        }
        return -1;
    }

    private static int firstStair(net.minecraft.world.SimpleContainer stock) {
        for(int slot=0;slot<stock.getContainerSize();slot++){
            if(stock.getItem(slot).getItem() instanceof BlockItem block&&block.getBlock() instanceof StairBlock)return slot;
        }
        return -1;
    }

    private static void stop(EmploymentData.Station station,CompoundTag task,String message) {
        task.putBoolean("return",true);
        station.industry.putString("mining_status",message);
        station.setChanged();
    }

    private static int skipOpenCells(ServerLevel level,EmploymentData.Station station,CompoundTag task,
            BlockPos origin,Direction direction,int size,int depth,int index) {
        int distance=horizontalDistance(station.pos,origin.relative(direction,depth),direction);
        if(distance>MAX_RANGE)return index;
        int next=index;
        for(;next<size*size;next++){
            var pos=cell(origin,direction,size,depth,next);
            if(!level.getWorldBorder().isWithinBounds(pos)||!level.hasChunkAt(pos)
                    ||!level.isEmptyBlock(pos)||!level.getFluidState(pos).isEmpty())break;
        }
        if(next!=index){
            task.putInt("cell",next);
            station.setChanged();
        }
        return next;
    }

    static boolean tick(ServerLevel level,EmploymentData.Station station,Villager worker) {
        if(!station.industry.contains(TASK))
            return MinerLighting.service(level,station,worker,selectedSize(station),true);
        var task=station.industry.getCompoundOrEmpty(TASK);
        if(!task.read("worker", net.minecraft.core.UUIDUtil.CODEC).isPresent()||!task.read("worker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(worker.getUUID())){
            station.industry.remove(TASK);
            station.setChanged();
            return false;
        }
        if(task.getBooleanOr("return", false)){
            if(MinerLighting.service(level,station,worker,selectedSize(station),false))return true;
            WorkplaceVisits.allowSupplyVisit(worker);
            if(IndustrialWork.resumeAtPost(level,station,worker))return true;
            station.industry.remove(TASK);
            station.setChanged();
            return false;
        }
        var direction=Direction.byName(task.getStringOr("direction", ""));
        int size=task.getIntOr("size", 0);
        if(direction==null||!validSize(size,IndustrialRules.level(level,station))){
            stop(station,task,"Seção de mineração indisponível.");
            return true;
        }
        if(WorkerTools.usable(station.getItem(EmploymentData.TOOL))
                &&MinerLighting.service(level,station,worker,size,true))return true;
        var origin=BlockPos.of(task.getLongOr("origin", 0L));
        int depth=task.getIntOr("depth", 0);
        int index=task.getIntOr("cell", 0);
        boolean vertical=direction.getAxis().isVertical();
        if(!vertical)index=skipOpenCells(level,station,task,origin,direction,size,depth,index);
        var pending=java.util.BitSet.valueOf(task.getLongArray("pending").orElseGet(() -> new long[0]));
        boolean revisiting=index>=size*size;
        if(revisiting&&!pending.isEmpty()){
            int first=pending.nextSetBit(task.getIntOr("pending_cursor", 0));
            index=first>=0?first:pending.nextSetBit(0);
        }else if(revisiting){
            if(vertical&&!stairs(level,station,worker,origin.relative(direction,depth),direction,size,depth,task))return true;
            boolean lightingCheckpoint=(depth+1)%10==0;
            if(lightingCheckpoint)MinerLighting.plan(level,station,origin,direction,size,depth);
            task.putInt("depth",depth+1);
            task.putInt("cell",0);
            task.remove("lit");
            task.remove("pending_cursor");
            station.setChanged();
            if(vertical||lightingCheckpoint)return true;
            // Advancing the horizontal cursor alone does not consume a cutting action.
            depth++;
            index=skipOpenCells(level,station,task,origin,direction,size,depth,0);
            if(index>=size*size)return true;
            revisiting=false;
        }
        var pos=cell(origin,direction,size,depth,index);
        int distance=vertical?depth:horizontalDistance(station.pos,pos,direction);
        if((vertical?!withinRange(station,pos):distance>MAX_RANGE)
                ||!level.getWorldBorder().isWithinBounds(pos)){
            stop(station,task,"Limite de mineração alcançado.");
            IndustrialWork.alert(level,station,"miner_range","Limite de mineração alcançado.");
            return true;
        }
        if(!level.hasChunkAt(pos)||revisiting&&task.getLongOr("pending_retry", 0L)>level.getGameTime())return true;
        var block=level.getBlockState(pos);
        if(direction==Direction.DOWN&&depth>0
                &&pos.equals(spiral(origin.relative(direction,depth),size/2,depth-1))
                &&pathSupport(level.getBlockState(pos.above()))){
            advance(station,task,index,revisiting,pending,distance);
            return true;
        }
        var fluid=level.getFluidState(pos);
        if(!fluid.isEmpty()){
            stopForHazard(level,station,task,fluid.is(net.minecraft.tags.FluidTags.LAVA)
                    ? Hazard.LAVA.message : Hazard.FLUID.message);
            return true;
        }
        if(block.isAir()){
            advance(station,task,index,revisiting,pending,distance);
            return true;
        }
        if(!canMine(level,pos,block)){
            stopForHazard(level,station,task,block.getDestroySpeed(level,pos)<0
                    ? "Há um bloco indestrutível na frente de mineração."
                    : "Há um bloco protegido ou incompatível na frente de mineração.");
            return true;
        }
        var danger=obstacle(level,pos);
        if(danger!=null){
            if(danger!=Hazard.CHUNK)stopForHazard(level,station,task,danger.message);
            else if(!danger.message.equals(station.industry.getStringOr("mining_status", ""))){
                station.industry.putString("mining_status",danger.message);
                station.setChanged();
            }
            return true;
        }
        if(!equip(level,station,worker,block))return true;
        if(task.contains("pickaxe_supply_started")||task.contains("pickaxe_supply_return")){
            task.remove("pickaxe_supply_started");
            task.remove("pickaxe_supply_return");
            station.setChanged();
        }
        int travel=approach(level,worker,pos,size);
        if(travel==0)return true;
        if(travel<0){
            if(!revisiting){
                pending.set(index);
                task.putLongArray("pending",pending.toLongArray());
                task.putInt("cell",index+1);
                task.remove("swing");
                station.setChanged();
                return true;
            }
            int failures=task.getIntOr("pending_failures", 0)+1;
            if(failures>=pending.cardinality()){
                task.putLong("pending_retry",level.getGameTime()+40);
                failures=0;
                var reason=ROUTE_OBSTACLES.getOrDefault(worker,"Aguardando uma passagem segura até a frente.");
                if(!reason.equals(task.getStringOr("route_reason", ""))){
                    task.putString("route_reason",reason);
                    station.industry.putString("mining_status",reason);
                    com.mojang.logging.LogUtils.getLogger().debug(
                            "Mining access: worker={} at={} post={} direction={} size={} depth={} cell={} face={} "
                                    + "navigation={} reason={}",
                            worker.getUUID(),worker.position(),station.pos,direction,size,depth,index,pos,
                            worker.getNavigation().getTargetPos(),reason);
                    IndustrialWork.alert(level,station,"miner_route",reason);
                }
            }
            task.putInt("pending_cursor",index+1);
            task.putInt("pending_failures",failures);
            station.setChanged();
            return true;
        }
        var tool=station.getItem(EmploymentData.TOOL);
        var active=CUTS.get(worker);
        if(active==null||!active.pos.equals(pos)||active.block!=block||active.tool!=tool){
            pause(worker);
            var actor=IndustrialWork.actor(level,station,worker);
            if(!cutAllowed(level,station,worker,pos,block,tool,actor)){
                stop(station,task,"Proteção recusou a escavação.");
                return true;
            }
            boolean onGround=actor.onGround();
            actor.setOnGround(true);
            int duration;
            try{duration=miningTicks(block,actor,pos);}
            finally{actor.setOnGround(onGround);}
            active=new ActiveCut(pos,block,tool,duration);
            CUTS.put(worker,active);
        }
        long now=level.getGameTime();
        if(active.last==now)return true;
        active.last=now;
        var saved=task.getCompoundOrEmpty(CUT);
        if(!saved.contains("pos")||saved.getLong("pos")!=pos.asLong()
                ||active.stage<0&&!saved.getCompound("block").equals(net.minecraft.nbt.NbtUtils.writeBlockState(block))){
            saved=new CompoundTag();
            saved.putLong("pos",pos.asLong());
            saved.put("block",net.minecraft.nbt.NbtUtils.writeBlockState(block));
            task.put(CUT,saved);
        }
        double completed=Math.min(1,Math.max(0,saved.getDouble("work"))+1.0/active.duration);
        saved.putDouble("work",completed);
        station.setChanged();
        int stage=Math.min(9,(int)(completed*10));
        if(active.stage!=stage){
            active.stage=stage;
            level.destroyBlockProgress(worker.getId(),pos,stage);
        }
        worker.swing(InteractionHand.MAIN_HAND);
        if(completed<1-1e-9)return true;
        var actor=IndustrialWork.actor(level,station,worker);
        if(!cutAllowed(level,station,worker,pos,block,tool,actor)){
            pause(worker);
            stop(station,task,"Proteção recusou a escavação.");
            return true;
        }
        var drops=Block.getDrops(block,level,pos,null,actor,tool);
        if(!IndustrialWork.outputs(station,drops,false)){
            FarmerLogistics.blockedOutput(station,-1,0,drops);
            return true;
        }
        if(!level.destroyBlock(pos,false,actor)||level.getBlockState(pos)==block)return true;
        pause(worker);
        COMPLETED_AT.put(worker,now);
        if(!IndustrialWork.outputs(station,drops,true))
            for(var drop:drops)Block.popResource(level,pos,drop);
        block.spawnAfterBreak(level,pos,tool,true);
        worker.swing(InteractionHand.MAIN_HAND);
        IndustrialRules.wear(level,station,tool);
        var workforce=br.com.kraftcity.workforce.WorkforceData.get(level);
        workforce.awardExperience(worker.getUUID(),Profession.MINER,1);
        advance(station,task,index,revisiting,pending,distance);
        if(!vertical)approachNextHorizontalCell(level,station,worker,task,origin,direction,size,depth,pending);
        return true;
    }

    private static boolean cutAllowed(ServerLevel level,EmploymentData.Station station,Villager worker,BlockPos pos,
            BlockState block,ItemStack tool,ServerPlayer actor){
        return level.mayInteract(actor,pos)&&IndustrialWork.breakAllowed(level,station,worker,pos)
            &&level.getBlockState(pos)==block&&station.getItem(EmploymentData.TOOL)==tool;
    }

    private static void approachNextHorizontalCell(ServerLevel level,EmploymentData.Station station,Villager worker,
            CompoundTag task,BlockPos origin,Direction direction,int size,int depth,java.util.BitSet pending){
        int index=skipOpenCells(level,station,task,origin,direction,size,depth,task.getIntOr("cell", 0));
        if(index>=size*size){
            index=pending.nextSetBit(task.getIntOr("pending_cursor", 0));
            if(index<0)index=pending.nextSetBit(0);
            if(index<0)return;
        }
        var target=cell(origin,direction,size,depth,index);
        if(!level.hasChunkAt(target)||!level.getWorldBorder().isWithinBounds(target)
                ||horizontalDistance(station.pos,target,direction)>MAX_RANGE)return;
        var block=level.getBlockState(target);
        var tool=station.getItem(EmploymentData.TOOL);
        if(WorkerTools.usable(tool)&&tool.getItem() instanceof PickaxeItem
                &&(!block.requiresCorrectToolForDrops()||tool.isCorrectToolForDrops(block))
                &&canMine(level,target,block)&&level.getFluidState(target).isEmpty()&&obstacle(level,target)==null){
            // Walking can begin before the next scheduled cut without bypassing any cutting checks.
            approach(level,worker,target,size);
        }
    }

    private static void stopForHazard(ServerLevel level, EmploymentData.Station station, CompoundTag task, String reason) {
        stop(station,task,reason);
        IndustrialWork.alert(level,station,"miner_hazard",reason);
    }

    private static void advance(EmploymentData.Station station,CompoundTag task,int index,boolean revisiting,java.util.BitSet pending,int distance) {
        if(revisiting){
            pending.clear(index);
            if(pending.isEmpty())task.remove("pending");
            else task.putLongArray("pending",pending.toLongArray());
            task.remove("pending_failures");
            task.remove("pending_retry");
            task.putInt("pending_cursor",index+1);
        }else task.putInt("cell",index+1);
        station.industry.putString("mining_status","Trecho "+(task.getIntOr("depth", 0)/task.getIntOr("size", 0)+1)
                +" · avanço "+distance+"/"+MAX_RANGE);
        task.remove("swing");
        task.remove(CUT);
        task.remove("route_reason");
        task.remove("route_retry");
        station.setChanged();
    }

    private MinerWork() {}
}
