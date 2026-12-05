package br.com.kraftcity.industry;

import br.com.kraftcity.employment.*;
import br.com.kraftcity.logistics.DiscardChests;
import com.mojang.authlib.GameProfile;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.core.*;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.*;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.*;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.phys.*;
import net.minecraftforge.common.*;
import net.minecraftforge.common.util.*;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.event.entity.player.*;
import net.minecraftforge.event.level.BlockEvent;

/** Server-thread jobs. Scans are bounded and persisted; no chunk is force loaded. */
public final class IndustrialWork {
    private static final Map<Villager,Long> POST_ROUTE_RETRY=new WeakHashMap<>();

    public static boolean industrial(EmploymentData.Station s){return s.active&&s.worker!=null&&s.profession!=null&&s.sector==Profession.Sector.INDUSTRIAL;}
    public static boolean ownsNavigation(Villager v){
        if(br.com.residenciasaldeoes.ResidentialMeals.ownsNavigation(v))return false;
        if(!(v.level instanceof ServerLevel l))return false;
        var s=EmploymentData.get(l).assigned(v.getUUID());
        return s!=null&&industrial(s)&&(day(l)||FarmerLogistics.ending(v))&&!v.isSleeping()&&!l.isThundering()&&!Employment.fleeing(v)
            &&!v.getPersistentData().getBoolean("residenciasaldeoes_home_return_forced")
            &&!v.getPersistentData().contains("residenciasaldeoes_emerald_transfer")
            &&!v.getPersistentData().contains("residenciasaldeoes_night_door_task");
    }
    public static boolean eveningOnly(Profession profession){
        return profession==Profession.BUTCHER||profession==Profession.SHEPHERD;
    }
    public static double professionalSpeed(ServerLevel level,Villager worker){
        var station=EmploymentData.get(level).assigned(worker.getUUID());
        return station!=null&&eveningOnly(station.profession)?Employment.WALK_SPEED:Employment.WORK_SPEED;
    }
    public static boolean day(ServerLevel l){
        return br.com.residenciasaldeoes.VillagerResidenceEvents.civilianWorkHours(l.getDayTime());
    }
    public static AABB area(ServerLevel l,EmploymentData.Station s){if(s.sector==Profession.Sector.COMMERCIAL)return br.com.kraftcity.commerce.CommercialWork.area(s.pos,s.profession==Profession.GRILL_COOK);if(s.profession==Profession.COLLECTOR)return LumberjackWork.collectorBounds(s.pos,IndustrialRules.size(l,s));if(s.profession==Profession.LUMBERJACK)return LumberjackWork.bounds(s.pos,IndustrialRules.size(l,s));int r=IndustrialRules.size(l,s)/2;if(IndustrialRules.husbandry(s.profession))return IndustrialRules.butcherBounds(s.pos,r*2+1);if(s.profession==Profession.BEEKEEPER)return IndustrialRules.apiaryBounds(s.pos,r*2+1);return s.profession==Profession.FARMER ? new AABB(s.pos.offset(-r,1,-r),s.pos.offset(r+1,FarmerWork.HEIGHT+1,r+1)) : new AABB(s.pos.offset(-r,-3,-r),s.pos.offset(r+1,4,r+1));}
    public static void tick(ServerLevel l,EmploymentData.Station s){
        if(!industrial(s)||!l.hasChunkAt(s.pos)||!Employment.valid(l,s.worker)||!(l.getEntity(s.worker) instanceof Villager v))return;
        boolean returnsToPost=IndustrialRules.centeredArea(s.profession);
        if(returnsToPost&&(l.isThundering()||!day(l)||v.isSleeping()
                ||v.getPersistentData().getBoolean("residenciasaldeoes_home_return_forced")))
            v.getPersistentData().putBoolean("KCIndustrialReturnToPost",true);
        if(l.isThundering()||Employment.fleeing(v)){
            if(s.profession==Profession.LUMBERJACK){
                LumberjackWork.trace(v,"blocked: storm or danger");
                LumberjackWork.pause(v);
            }
            if(!FarmerLogistics.fieldWorker(s))FarmerLogistics.release(v);
            IndustrialIdle.interrupt(v);
            if(s.profession==Profession.BEEKEEPER){restoreHand(v);ApiaryWork.blocked(l,s,v,"storm_or_danger");}
            s.industry.remove("fish_elapsed");
            return;
        }
        if(!day(l)||v.isSleeping()){
            if(s.profession==Profession.LUMBERJACK){
                LumberjackWork.trace(v,"blocked: off duty or sleeping");
                LumberjackWork.pause(v);
            }
            IndustrialIdle.interrupt(v);
            if(s.profession==Profession.BEEKEEPER){restoreHand(v);ApiaryWork.blocked(l,s,v,"rest");}
            s.industry.remove("fish_elapsed");
            return;
        }
        if(!ownsNavigation(v)||br.com.kraftcity.employment.WorkplaceVisits.leaving(v)){
            if(s.profession==Profession.LUMBERJACK){
                LumberjackWork.trace(v,"blocked: residential or safety route");
                LumberjackWork.pause(v);
            }
            if(!FarmerLogistics.fieldWorker(s))FarmerLogistics.release(v);
            IndustrialIdle.interrupt(v);
            if(s.profession==Profession.BEEKEEPER)ApiaryWork.blocked(l,s,v,"residential_or_safety_route");
            return;
        }
        if(returnsToPost&&v.getPersistentData().getBoolean("KCIndustrialReturnToPost")){
            boolean canResumeInArea=s.profession==Profession.LUMBERJACK
                    &&area(l,s).contains(v.position())
                    &&(LumberjackWork.startedTree(s)||LumberjackWork.hasPlantingStock(s));
            if(!canResumeInArea&&resumeAtPost(l,s,v))return;
            v.getPersistentData().remove("KCIndustrialReturnToPost");
        }
        if(s.profession==Profession.WOLF_TRAINER&&s.industry.getBoolean("trainer_return_with_bones")){
            if(resumeAtPost(l,s,v))return;
            s.industry.remove("trainer_return_with_bones");
            s.setChanged();
        }
        replenish(s);showTool(v,s);
        boolean mobGriefing=ForgeEventFactory.getMobGriefingEvent(l,v);
        if(!mobGriefing&&s.profession!=Profession.BEEKEEPER){
            if(s.profession==Profession.LUMBERJACK){
                LumberjackWork.trace(v,"blocked: mob griefing disabled");
                LumberjackWork.pause(v);
            }
            alert(l,s,"protection","Trabalho bloqueado pela proteção/mobGriefing.");
            IndustrialIdle.tick(l,s,v);
            return;
        }
        boolean busy;
        boolean livestockProducts=s.profession==Profession.BREEDER;
        if(s.profession!=Profession.BUTCHER&&!livestockProducts&&FarmerLogistics.relieveStockPressure(l,s,v))busy=true;
        else if(!v.isNoAi()&&!FarmerLogistics.fieldWorker(s)&&s.profession!=Profession.LUMBERJACK&&s.profession!=Profession.BUTCHER&&!livestockProducts&&mobGriefing
                &&(FarmerLogistics.collect(l,s,v)||FarmerLogistics.deliverCollected(l,s,v)
                    ||s.profession==Profession.COLLECTOR&&CollectorFreight.tick(l,s,v)))busy=true;
        else busy=switch(s.profession){
            case FARMER->{
                if(FarmerLogistics.isJumping(v)||FarmerLogistics.leaveWater(l,v)||FarmerLogistics.collect(l,s,v))yield true;
                if(!FarmerWork.usableHoe(s.getItem(EmploymentData.TOOL))&&FarmerWork.obtainHoe(l,s,v))yield true;
                if(v.distanceToSqr(area(l,s).getCenter())<=400)yield FarmerWork.tick(l,s,v);
                FarmerLogistics.stayInField(l,s,v);
                yield true;
            }
            case BUTCHER->ButcherDeferredDrops.release(l,s,v)||ButcherWork.resizeHerd(l,s,v)||ButcherWork.tick(l,s,v);
            case BREEDER->ButcherWork.resizeHerd(l,s,v)||animals(l,s,v,s.profession)||ButcherFence.tick(l,s,v);
            case SHEPHERD->ButcherWork.resizeHerd(l,s,v)||animals(l,s,v,s.profession)||ButcherFence.tick(l,s,v)||supplyHusbandry(l,s,v);
            case WOLF_TRAINER->animals(l,s,v,s.profession)||supplyWolfMeat(l,s,v);
            case FISHERMAN->fish(l,s,v);
            case BEEKEEPER->ApiaryWork.tick(l,s,v,mobGriefing);
            case LUMBERJACK->LumberjackWork.tick(l,s,v);
            default->false;
        };
        if(busy)IndustrialIdle.interrupt(v);
        else IndustrialIdle.tick(l,s,v);
    }
    static boolean resumeAtPost(ServerLevel level,EmploymentData.Station station,Villager worker){
        if(worker.isNoAi())return true;
        if(worker.distanceToSqr(Vec3.atCenterOf(station.pos))<=9){
            POST_ROUTE_RETRY.remove(worker);
            return false;
        }
        var navigation=worker.getNavigation();
        var active=navigation.getPath();
        if(active!=null&&!navigation.isDone()&&active.getTarget().distSqr(station.pos)<=9)return true;
        // Station updates and entity ages have independent phases. A modulo check
        // can miss every scheduled update when the station interval is divisible by ten.
        long now=level.getGameTime();
        if(now<POST_ROUTE_RETRY.getOrDefault(worker,Long.MIN_VALUE))return true;
        POST_ROUTE_RETRY.put(worker,now+10);
        navigation.setMaxVisitedNodesMultiplier(5);
        try{
            var targets=new java.util.HashSet<BlockPos>();
            for(var direction:Direction.Plane.HORIZONTAL)
                for(int y=-1;y<=1;y++) {
                    var feet=station.pos.relative(direction).above(y);
                    if(level.hasChunkAt(feet)&&level.getBlockState(feet).getCollisionShape(level,feet).isEmpty()
                            &&level.getBlockState(feet.below()).isFaceSturdy(level,feet.below(),Direction.UP))targets.add(feet);
                }
            for(var target:targets.stream().sorted(java.util.Comparator.comparingDouble(worker.blockPosition()::distSqr)).toList()){
                var path=navigation.createPath(target,0,112);
                if(path!=null&&path.canReach()&&navigation.moveTo(path,professionalSpeed(level,worker)))return true;
            }
            FarmerLogistics.stayInField(level,station,worker);
        }finally{
            navigation.resetMaxVisitedNodesMultiplier();
        }
        return true;
    }

    public static void alert(ServerLevel l,EmploymentData.Station s,String cause,String message){
        CompoundTag alerts=s.industry.getCompound("alerts");long now=l.getGameTime();
        if(alerts.contains(cause)&&now>=alerts.getLong(cause)&&now-alerts.getLong(cause)<300)return;
        alerts.putLong(cause,now);s.industry.put("alerts",alerts);s.setChanged();
        for(ServerPlayer p:l.players())if(p.distanceToSqr(Vec3.atCenterOf(s.pos))<=4096)
            p.sendSystemMessage(Component.literal("[KraftCity · "+s.profession.label+" · "+s.worker.toString().substring(0,6)+"] "+message));
    }
    public static FakePlayer actor(ServerLevel l,EmploymentData.Station s,Villager v){
        var p=FakePlayerFactory.get(l,new GameProfile(v.getUUID(),"KCWorker"));p.setPos(v.getX(),v.getY(),v.getZ());p.setItemInHand(InteractionHand.MAIN_HAND,s.getItem(27).copy());return p;
    }
    public static boolean allowed(ServerLevel l,EmploymentData.Station s,Villager v,BlockPos pos,Entity target,String action){
        if(!l.hasChunkAt(pos)||!l.getWorldBorder().isWithinBounds(pos))return false;
        var p=actor(l,s,v);
        if(action.equals("apiary_tame"))p.setItemInHand(InteractionHand.MAIN_HAND,v.getMainHandItem().copy());
        boolean denied=!br.com.kraftcity.logistics.DiscardChests.canOpen(l,pos,p);
        denied|=MinecraftForge.EVENT_BUS.post(new WorkActionEvent(l,s,v,pos,target,action));
        if(target!=null)denied|=MinecraftForge.EVENT_BUS.post(new PlayerInteractEvent.EntityInteract(p,InteractionHand.MAIN_HAND,target));
        if(denied)alert(l,s,"protection","A proteção recusou esta ação de trabalho.");
        return !denied;
    }
    private static boolean reach(Villager v,BlockPos p){
        if(v.distanceToSqr(Vec3.atCenterOf(p))<=9){v.getNavigation().stop();v.lookAt(EntityAnchorArgument.Anchor.EYES,Vec3.atCenterOf(p));return true;}
        v.getNavigation().moveTo(p.getX()+.5,p.getY(),p.getZ()+.5,professionalSpeed((ServerLevel)v.level,v));return false;
    }
    private static void showTool(Villager v,EmploymentData.Station s){
        if(!v.getPersistentData().contains("KCOriginalHand"))v.getPersistentData().put("KCOriginalHand",v.getMainHandItem().save(new CompoundTag()));
        if(!v.getPersistentData().contains("KCFarmerOriginalPickup")){
            v.getPersistentData().putBoolean("KCFarmerOriginalPickup",v.canPickUpLoot());
            v.setCanPickUpLoot(false);
        }
        if(s.profession==Profession.BEEKEEPER||s.profession==Profession.LUMBERJACK)return;
        ItemStack view=s.getItem(27).copy();if(s.profession==Profession.FARMER&&view.getItem() instanceof HoeItem)view.getOrCreateTag().putBoolean("KCFarmerDisplay",true);if(!ItemStack.matches(v.getMainHandItem(),view)){
            // A visual mirror, never a second inventory; empty drop chance, restored on release.
            v.setItemSlot(EquipmentSlot.MAINHAND,view);v.setDropChance(EquipmentSlot.MAINHAND,0);
        }
    }
    static void displayTool(Villager worker,ItemStack stack){
        if(!ItemStack.matches(worker.getMainHandItem(),stack)){
            worker.setItemSlot(EquipmentSlot.MAINHAND,stack.copy());
            worker.setDropChance(EquipmentSlot.MAINHAND,0);
        }
    }
    public static void restoreHand(Villager v){
        if(v.getPersistentData().contains("KCFarmerOriginalPickup")){
            v.setCanPickUpLoot(v.getPersistentData().getBoolean("KCFarmerOriginalPickup"));
            v.getPersistentData().remove("KCFarmerOriginalPickup");
        }
        if(v.getPersistentData().contains("KCOriginalHand")){v.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.of(v.getPersistentData().getCompound("KCOriginalHand")));v.setDropChance(EquipmentSlot.MAINHAND,.085F);v.getPersistentData().remove("KCOriginalHand");}
    }
    private static void move(EmploymentData.Station s,int slot,Predicate<ItemStack> match){
        if(!s.getItem(slot).isEmpty())return;
        for(int i=0;i<27;i++)if(match.test(s.getItem(i))){s.setItem(slot,s.removeItemNoUpdate(i));s.setChanged();return;}
    }
    public static void restoreFarmerInput(EmploymentData.Station station){
        var legacy=station.getItem(EmploymentData.INPUT_B);
        if(!legacy.isEmpty()&&insert(station,legacy.copy(),true))station.setItem(EmploymentData.INPUT_B,ItemStack.EMPTY);
    }

    public static void replenish(EmploymentData.Station s){
        switch(s.profession){
            case FARMER->{restoreFarmerInput(s);move(s,27,FarmerWork::usableHoe);move(s,28,x->x.is(Items.BONE_MEAL));move(s,30,x->x.is(Items.WATER_BUCKET));}
            case BUTCHER, BREEDER, WOLF_TRAINER->normalizeHusbandryInputs(s);
            case SHEPHERD->{for(int i=29;i<=30;i++){var legacy=s.getItem(i); if(!legacy.isEmpty()&&insert(s,legacy.copy(),true))s.setItem(i,ItemStack.EMPTY);}move(s,27,x->x.getItem() instanceof ShearsItem);move(s,28,x->x.is(Items.WHEAT));}
            case LUMBERJACK->{move(s,27,x->LumberjackWork.cutTicks(x)>0);move(s,28,LumberjackWork::sapling);}
            case FISHERMAN->move(s,27,x->x.getItem() instanceof FishingRodItem);
            case BEEKEEPER->{
                ApiaryWork.migrateInputs(s);
                for(int i=0;i<3;i++){
                    int input=i;
                    move(s,27+i,stack->ApiaryWork.validInput(input,stack));
                }
            }
            default->{}
        }
    }
    public static int[] husbandrySlots(Profession profession){
        return switch(profession){
            case BUTCHER->new int[]{EmploymentData.TOOL,EmploymentData.INPUT_A,EmploymentData.INPUT_B,EmploymentData.EQUIPMENT};
            case SHEPHERD->new int[]{EmploymentData.TOOL,EmploymentData.INPUT_A};
            case BREEDER->new int[]{EmploymentData.INPUT_B,EmploymentData.INPUT_A};
            case WOLF_TRAINER->new int[]{EmploymentData.INPUT_A};
            default->new int[0];
        };
    }

    private static boolean seeds(ItemStack stack){
        return stack.is(Items.WHEAT_SEEDS)||stack.is(Items.BEETROOT_SEEDS)
                ||stack.is(Items.MELON_SEEDS)||stack.is(Items.PUMPKIN_SEEDS);
    }

    public static boolean husbandryInput(Profession profession,int slot,ItemStack stack){
        return switch(profession){
            case BUTCHER->switch(slot){
                case EmploymentData.TOOL->stack.getItem() instanceof AxeItem;
                case EmploymentData.INPUT_A->seeds(stack);
                case EmploymentData.INPUT_B->stack.is(Items.WHEAT);
                case EmploymentData.EQUIPMENT->stack.is(Items.CARROT);
                default->false;
            };
            case BREEDER->slot==EmploymentData.INPUT_B&&seeds(stack)||slot==EmploymentData.INPUT_A&&stack.is(Items.WHEAT);
            case WOLF_TRAINER->slot==EmploymentData.INPUT_A&&stack.is(Items.BONE);
            case SHEPHERD->slot==EmploymentData.TOOL&&stack.getItem() instanceof ShearsItem
                    ||slot==EmploymentData.INPUT_A&&stack.is(Items.WHEAT);
            default->false;
        };
    }

    public static void normalizeHusbandryInputs(EmploymentData.Station station){
        var profession=station.profession;
        if(profession!=Profession.BUTCHER&&profession!=Profession.BREEDER&&profession!=Profession.WOLF_TRAINER)return;
        for(int slot=EmploymentData.TOOL;slot<EmploymentData.PAYMENT;slot++){
            var existing=station.getItem(slot);
            if(!existing.isEmpty()&&!husbandryInput(profession,slot,existing)&&insert(station,existing,true))
                station.setItem(slot,ItemStack.EMPTY);
        }
        for(int slot:husbandrySlots(profession))move(station,slot,stack->husbandryInput(profession,slot,stack));
    }

    public static int find(EmploymentData.Station s,Predicate<ItemStack> p,int min,int max){for(int i=min;i<max;i++)if(!s.getItem(i).isEmpty()&&p.test(s.getItem(i)))return i;return -1;}
    public static boolean food(ItemStack s){return s.is(Items.WHEAT)||s.is(Items.CARROT)||s.is(Items.POTATO)||s.is(Items.BEETROOT)||s.is(Items.WHEAT_SEEDS)||s.is(Items.BEETROOT_SEEDS)||s.is(Items.MELON_SEEDS)||s.is(Items.PUMPKIN_SEEDS);}
    static boolean butcherFood(ItemStack stack){
        return food(stack)||stack.is(Items.DANDELION)||stack.is(Items.GOLDEN_CARROT);
    }
    static boolean breederFood(ItemStack stack) {
        return stack.is(Items.WHEAT)||stack.is(Items.WHEAT_SEEDS)||stack.is(Items.BEETROOT_SEEDS)
            ||stack.is(Items.MELON_SEEDS)||stack.is(Items.PUMPKIN_SEEDS);
    }
    static boolean wolfFood(ItemStack stack) {
        var properties=stack.getFoodProperties(null);
        return properties!=null&&properties.isMeat();
    }
    /** Simulate all outputs first, then commit exactly once to the shared 3x9. */
    public static boolean outputs(EmploymentData.Station s,List<ItemStack> outputs,boolean commit){
        int capacity=s.sector==Profession.Sector.COMMERCIAL?br.com.kraftcity.commerce.BakerWork.STORAGE:27;
        var copy=new SimpleContainer(capacity);for(int i=0;i<capacity;i++)EmploymentData.restoreStack(copy,i,s.getItem(i).copy());
        for(ItemStack out:outputs)if(!copy.addItem(out.copy()).isEmpty())return false;
        if(commit){for(int i=0;i<capacity;i++)EmploymentData.restoreStack(s,i,copy.getItem(i));s.setChanged();}return true;
    }
    public static boolean exchange(EmploymentData.Station s,int consumed,int amount,List<ItemStack> outputs,boolean commit){
        var copy=new SimpleContainer(27);for(int i=0;i<27;i++)EmploymentData.restoreStack(copy,i,s.getItem(i).copy());
        if(consumed>=0&&consumed<27){if(copy.getItem(consumed).getCount()<amount)return false;copy.removeItem(consumed,amount);}
        for(var out:outputs)if(!copy.addItem(out.copy()).isEmpty())return false;
        if(commit){for(int i=0;i<27;i++)EmploymentData.restoreStack(s,i,copy.getItem(i));s.setChanged();}return true;
    }
    public static boolean insert(EmploymentData.Station s,ItemStack out,boolean commit){return outputs(s,List.of(out),commit);}
    public static void deposit(ServerLevel l,EmploymentData.Station s,Villager v){
        if(s.profession==Profession.LUMBERJACK||eveningOnly(s.profession))return;
        if(FarmerLogistics.fieldWorker(s)){FarmerLogistics.depositDirect(l,s,v);return;}
        var offers=FarmerLogistics.offers(s);
        var destinations=br.com.kraftcity.logistics.DiscardBinding.destinations(l,s,area(l,s));
        for(var pos:destinations){
            if(!DiscardChests.hasOffers(offers))break;
            DiscardChests.deposit(l,s,v,pos,offers,"deposit");
        }
        if(destinations.isEmpty()&&DiscardChests.hasOffers(offers))
            alert(l,s,"discard","Falta baú de descarte a até cinco blocos do limite; itens continuam no posto.");
    }
    public static ItemStack transfer(Container target,ItemStack source){
        ItemStack rest=source.copy();for(int i=0;i<target.getContainerSize()&&!rest.isEmpty();i++){
            ItemStack old=target.getItem(i);if(!target.canPlaceItem(i,rest))continue;
            int capacity=Math.min(target.getMaxStackSize(),rest.getMaxStackSize());
            if(old.isEmpty()){ItemStack n=rest.split(Math.min(rest.getCount(),capacity));target.setItem(i,n);}
            else if(ItemStack.isSameItemSameTags(old,rest)){int n=Math.min(rest.getCount(),capacity-old.getCount());if(n>0){old.grow(n);rest.shrink(n);target.setChanged();}}
        }return rest;
    }
    static boolean breakAllowed(ServerLevel l,EmploymentData.Station s,Villager v,BlockPos p){
        if(!allowed(l,s,v,p,null,"harvest"))return false;
        var actor=actor(l,s,v);
        if(s.profession!=Profession.FARMER&&s.profession!=Profession.LUMBERJACK){
            return !MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(l,p,l.getBlockState(p),actor));
        }
        // This event is a permission probe. Exposing the hoe makes player-tool
        // listeners perform their own harvest before KraftCity commits its target.
        var tool=actor.getMainHandItem();
        actor.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
        try{
            return !MinecraftForge.EVENT_BUS.post(new BlockEvent.BreakEvent(l,p,l.getBlockState(p),actor));
        }finally{
            actor.setItemInHand(InteractionHand.MAIN_HAND,tool);
        }
    }
    static boolean placeAllowed(ServerLevel l,EmploymentData.Station s,Villager v,BlockPos p,BlockState next){
        return placeAllowed(l,s,v,p,next,"plant");
    }
    static boolean placeAllowed(ServerLevel l,EmploymentData.Station s,Villager v,BlockPos p,BlockState next,String action){
        if(!allowed(l,s,v,p,null,action))return false;
        var snapshot=BlockSnapshot.create(l.dimension(),l,p);
        // Event listeners can inspect the proposed state without observing a
        // premature replacement in the world or running its block callbacks.
        return !MinecraftForge.EVENT_BUS.post(new ProposedPlacement(snapshot,l.getBlockState(p.below()),actor(l,s,v),next));
    }

    @net.minecraftforge.eventbus.api.Cancelable
    private static final class ProposedPlacement extends BlockEvent.EntityPlaceEvent {
        private final BlockState proposed;

        ProposedPlacement(BlockSnapshot snapshot,BlockState support,Player actor,BlockState proposed){
            super(snapshot,support,actor);
            this.proposed=proposed;
        }

        @Override public BlockState getState(){return proposed==null?super.getState():proposed;}
        @Override public BlockState getPlacedBlock(){return proposed==null?super.getPlacedBlock():proposed;}
    }

    private static boolean supplyHusbandry(ServerLevel level,EmploymentData.Station station,Villager worker){
        if(worker.isNoAi())return false;
        var herd=station.industry.getList("butcher_herd",net.minecraft.nbt.Tag.TAG_COMPOUND);
        if(herd.isEmpty())return false;
        return herd.size()>=2&&find(station,stack->stack.is(Items.WHEAT),0,31)<0
            &&br.com.kraftcity.commerce.SpecialtyWork.supplyFromProfession(level,station,worker,Profession.FARMER,
                stack->stack.is(Items.WHEAT),2);
    }

    private static boolean supplyWolfMeat(ServerLevel level,EmploymentData.Station station,Villager worker){
        return !worker.isNoAi()&&station.industry.getList("butcher_herd",net.minecraft.nbt.Tag.TAG_COMPOUND).size()>=2
            &&find(station,IndustrialWork::wolfFood,0,31)<0
            &&br.com.kraftcity.commerce.SpecialtyWork.supplyFromProfession(level,station,worker,Profession.BUTCHER,
                IndustrialWork::wolfFood,2);
    }

    private static boolean supplyBones(ServerLevel level,EmploymentData.Station station,Villager worker){
        if(worker.isNoAi())return false;
        boolean working=br.com.kraftcity.commerce.SpecialtyWork.supplyFromProfessions(level,station,worker,
            java.util.EnumSet.allOf(Profession.class),stack->stack.is(Items.BONE),1,"trainer_bone_supply");
        if(working&&find(station,stack->stack.is(Items.BONE),0,EmploymentData.PAYMENT)>=0){
            station.industry.putBoolean("trainer_return_with_bones",true);
            station.setChanged();
        }
        return working;
    }

    private static boolean wolfCare(ServerLevel level,EmploymentData.Station station,Villager worker,Wolf wolf){
        if(!wolf.isTame()||wolf.getOwnerUUID()!=null||!wolf.getPersistentData().hasUUID("KraftCityCaretaker")
                ||!station.worker.equals(wolf.getPersistentData().getUUID("KraftCityCaretaker"))
                ||wolf.getHealth()>=wolf.getMaxHealth())return false;
        var state=wolf.getPersistentData();
        long now=level.getGameTime();
        if(state.contains("KCCareAt")&&now-state.getLong("KCCareAt")<EmploymentConfig.CARE_TICKS.get())return false;
        int slot=find(station,IndustrialWork::wolfFood,0,EmploymentData.PAYMENT);
        if(slot<0){
            if(wolf.getHealth()>=wolf.getMaxHealth()*.5F)return false;
            slot=find(station,stack->stack.is(Items.BONE),0,EmploymentData.PAYMENT);
            if(slot<0)return supplyBones(level,station,worker);
        }
        if(!reach(worker,wolf.blockPosition()))return true;
        if(!worker.hasLineOfSight(wolf)||!allowed(level,station,worker,wolf.blockPosition(),wolf,"care")||!wolf.isAlive())return false;
        var item=station.getItem(slot);
        var food=item.getFoodProperties(wolf);
        boolean bone=item.is(Items.BONE);
        if(!bone&&(food==null||!food.isMeat())||bone&&wolf.getHealth()>=wolf.getMaxHealth()*.5F)return false;
        float before=wolf.getHealth();
        state.putLong("KCCareAt",now);
        wolf.heal(bone?4:food.getNutrition());
        if(wolf.getHealth()<=before)return false;
        station.removeItem(slot,1);
        IndustrialRules.progress(level,station);
        return true;
    }

    private static boolean animals(ServerLevel l,EmploymentData.Station s,Villager v,Profession profession){
        List<Animal> animals=ButcherWork.regularAnimals(l,s);
        if(profession==Profession.BREEDER&&!v.isNoAi()){
            if(FarmerLogistics.collect(l,s,v)||ButcherWork.milk(l,s,v,animals)
                    ||ButcherWork.manageConfigured(l,s,v)||FarmerLogistics.relieveStockPressure(l,s,v)
                    ||br.com.kraftcity.commerce.SpecialtyWork.reclaimBreederBuckets(l,s,v)
                    ||FarmerLogistics.deliverCollected(l,s,v))return true;
        }
        for(var a:animals)if(!a.getPersistentData().contains("KCIndustryBorn"))a.getPersistentData().putLong("KCIndustryBorn",l.getGameTime()-a.tickCount-(a.isBaby()?24000+a.getAge():24000));
        int capacity=IndustrialRules.husbandryCapacity(l,s);
        if(animals.isEmpty()&&(profession!=Profession.WOLF_TRAINER||ButcherWork.linkedWolfCount(l,s)==0)
                &&(profession!=Profession.BREEDER||HerdQuotas.total(s)>0))
            alert(l,s,"animals","Faltam animais elegíveis dentro da área de trabalho.");
        if(profession==Profession.WOLF_TRAINER){
            long cared=ButcherWork.linkedWolfCount(l,s);
            for(var a:animals)if(cared<capacity&&a instanceof Wolf wolf&&!wolf.isTame()&&!wolf.isAngry()&&!wolf.getPersistentData().hasUUID("KraftCityCaretaker")){
                int bone=find(s,stack->stack.is(Items.BONE),0,EmploymentData.PAYMENT);
                if(bone<0){
                    if(supplyBones(l,s,v))return true;
                    alert(l,s,"bones","Faltam ossos para domesticar os lobos sem dono.");
                    break;
                }
                if(l.getGameTime()<wolf.getPersistentData().getLong("KCNextTame"))continue;
                if(!reach(v,wolf.blockPosition()))return true;
                if(!v.hasLineOfSight(wolf)||!allowed(l,s,v,wolf.blockPosition(),wolf,"tame")
                        ||!wolf.isAlive()||wolf.isTame()||wolf.getOwnerUUID()!=null||wolf.isAngry())continue;
                if(!s.getItem(bone).is(Items.BONE)||ButcherWork.linkedWolfCount(l,s)>=capacity)continue;
                s.removeItem(bone,1);
                wolf.getPersistentData().putLong("KCNextTame",l.getGameTime()+20);
                if(l.random.nextInt(3)==0){wolf.getPersistentData().putUUID("KraftCityCaretaker",s.worker);wolf.setTame(true);wolf.setPersistenceRequired();ButcherWork.recordLinkedWolf(l,s,wolf);IndustrialRules.progress(l,s);}
                return true;
            }
            for(var animal:animals)
                if(animal instanceof Wolf wolf&&wolfCare(l,s,v,wolf))return true;
        }
        if(profession==Profession.SHEPHERD){
            var tool=s.getItem(27);if(!(tool.getItem() instanceof ShearsItem)){alert(l,s,"tool","Faltam tesouras utilizáveis.");return false;}
            for(var animal:animals)if(animal instanceof Sheep sheep&&sheep.readyForShearing()){
                if(!reach(v,sheep.blockPosition()))return true;if(!allowed(l,s,v,sheep.blockPosition(),sheep,"shear"))continue;
                Item wool=net.minecraft.core.Registry.BLOCK.get(new net.minecraft.resources.ResourceLocation(sheep.getColor().getName()+"_wool")).asItem();
                var result=new ItemStack(wool,1+l.random.nextInt(3));
                var reserved = result.copy();
                reserved.setCount(result.getCount() * ProfessionalToolOutput.capacityMultiplier(tool));
                if(!insert(s,reserved,false)){FarmerLogistics.blockedOutput(s,-1,0,List.of(reserved));alert(l,s,"space","Sem espaço para lã.");return false;}
                sheep.setSheared(true);
                result.setCount(result.getCount() * ProfessionalToolOutput.goldMultiplier(tool, l.random));
                insert(s,result,true);IndustrialRules.wear(l,s,tool);IndustrialRules.progress(l,s);return true;
            }
        }
        boolean breedingRoom=switch(profession){
            case BREEDER->!ButcherWork.hasUnadmittedOffspring(l,s);
            case WOLF_TRAINER->ButcherWork.linkedWolfCount(l,s)<capacity;
            default->animals.size()<capacity;
        };
        if(breedingRoom&&breed(l,s,v,animals,profession))return true;
        return false;
    }
    private static boolean breed(ServerLevel l,EmploymentData.Station s,Villager v,List<Animal> animals,Profession profession){
        if(s.industry.contains("bred")&&l.getGameTime()-s.industry.getLong("bred")<EmploymentConfig.BREED_TICKS.get())return false;
        for(Animal a:animals){
            if(a.isBaby()||a.getAge()!=0||a.isInLove())continue;
            if(profession==Profession.BREEDER){
                var species=HerdQuotas.identify(a);
                if(species==null||ButcherWork.configuredOccupancy(s,species)>=HerdQuotas.configured(s,species))continue;
            }
            if(a instanceof Wolf w&&(w.isOrderedToSit()||w.getOwnerUUID()!=null||!w.getPersistentData().hasUUID("KraftCityCaretaker")||!s.worker.equals(w.getPersistentData().getUUID("KraftCityCaretaker"))))continue;
            for(Animal b:animals){
                if(b==a||b.getType()!=a.getType()||b.isBaby()||b.getAge()!=0||b.isInLove()||a.distanceToSqr(b)>64)continue;
                if(b instanceof Wolf w&&(w.isOrderedToSit()||w.getOwnerUUID()!=null||!w.getPersistentData().hasUUID("KraftCityCaretaker")||!s.worker.equals(w.getPersistentData().getUUID("KraftCityCaretaker"))))continue;
                int available=0;for(int slot=0;slot<31;slot++)if(slot!=27&&a.isFood(s.getItem(slot))&&b.isFood(s.getItem(slot)))available+=s.getItem(slot).getCount();
                if(available<2){
                    var supplier=profession==Profession.WOLF_TRAINER?Profession.BUTCHER:Profession.FARMER;
                    if(!v.isNoAi()&&br.com.kraftcity.commerce.SpecialtyWork.supplyFromProfessions(l,s,v,
                            java.util.Set.of(supplier),item->a.isFood(item)&&b.isFood(item),2-available,"herd_feed"))return true;
                    alert(l,s,"food","Faltam dois alimentos adequados à mesma espécie para reprodução.");
                    continue;
                }
                if(!reach(v,a.blockPosition()))return true;
                if(!allowed(l,s,v,a.blockPosition(),a,"breed")||!allowed(l,s,v,b.blockPosition(),b,"breed"))return true;
                AgeableMob baby=a.getBreedOffspring(l,b);if(baby==null)return true;
                var event=new net.minecraftforge.event.entity.living.BabyEntitySpawnEvent(a,b,baby);
                if(MinecraftForge.EVENT_BUS.post(event)||event.getChild()==null)return true;baby=event.getChild();
                baby.setBaby(true);baby.moveTo(a.getX(),a.getY(),a.getZ(),0,0);
                baby.getPersistentData().putLong("KCIndustryBorn",l.getGameTime());baby.getPersistentData().putUUID("KCIndustryStation",s.id);
                if(profession==Profession.WOLF_TRAINER){
                    if(!(baby instanceof Wolf pup)||ButcherWork.linkedWolfCount(l,s)>=IndustrialRules.husbandryCapacity(l,s)
                            ||!(a instanceof Wolf first)||!(b instanceof Wolf second)||first.isOrderedToSit()||second.isOrderedToSit()
                            ||!WolfTrainerWork.managed(l,first)||!WolfTrainerWork.managed(l,second))return true;
                    pup.getPersistentData().putUUID("KraftCityCaretaker",s.worker);
                    pup.setTame(true);
                    pup.setPersistenceRequired();
                }
                if(!l.addFreshEntity(baby))return true;
                if(profession==Profession.WOLF_TRAINER&&baby instanceof Wolf pup)ButcherWork.recordLinkedWolf(l,s,pup);
                if(profession==Profession.BREEDER&&baby instanceof Animal offspring)ButcherWork.admit(s,offspring,l.getGameTime());
                a.setAge(6000);b.setAge(6000);a.resetLove();b.resetLove();
                int needed=2;for(int pass=0;pass<2&&needed>0;pass++)for(int slot=pass==0?28:0;slot<(pass==0?31:27)&&needed>0;slot++)if(a.isFood(s.getItem(slot))&&b.isFood(s.getItem(slot))){int n=Math.min(needed,s.getItem(slot).getCount());s.removeItem(slot,n);needed-=n;}
                s.industry.putLong("bred",l.getGameTime());s.setChanged();
                if(profession==Profession.BREEDER||profession==Profession.WOLF_TRAINER)IndustrialRules.progress(l,s);
                return true;
            }
        }
        return false;
    }
    public static boolean validWater(ServerLevel l,BlockPos center){
        for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++)for(int z=-1;z<=1;z++){
            BlockPos p=center.offset(x,y,z);if(!l.hasChunkAt(p)||!l.getFluidState(p).is(net.minecraft.tags.FluidTags.WATER)||!l.getBlockState(p).getCollisionShape(l,p).isEmpty())return false;
        }return true;
    }
    private static BlockPos water(ServerLevel l,EmploymentData.Station s){
        if(s.industry.contains("water")){var p=BlockPos.of(s.industry.getLong("water"));int r=IndustrialRules.size(l,s)/2;
            if(Math.abs(p.getX()-s.pos.getX())+1<=r&&Math.abs(p.getZ()-s.pos.getZ())+1<=r&&p.getY()+1<=s.pos.getY()&&p.getY()-1>=s.pos.getY()-10&&validWater(l,p))return p;
            s.industry.remove("water");s.industry.remove("fish_elapsed");}
        int size=IndustrialRules.size(l,s),width=Math.max(1,size-2),total=width*width*12,c=s.industry.getInt("water_cursor");
        for(int i=0;i<16;i++){
            int n=Math.floorMod(c+i,total),column=n/12;
            BlockPos p=s.pos.offset(column%width-width/2,n%12-9,column/width-width/2);
            if(p.getY()+1>s.pos.getY())continue;
            if(validWater(l,p)){s.industry.putLong("water",p.asLong());s.industry.putInt("fish_elapsed",0);s.setChanged();return p;}
        }
        s.industry.putInt("water_cursor",(c+16)%total);s.setChanged();return null;
    }
    private static boolean fish(ServerLevel l,EmploymentData.Station s,Villager v){
        ItemStack rod=s.getItem(27);if(!(rod.getItem() instanceof FishingRodItem)){alert(l,s,"tool","Falta vara de pesca utilizável.");s.industry.remove("fish_elapsed");return false;}
        BlockPos water=water(l,s);if(water==null){alert(l,s,"water","Falta volume de água livre de pelo menos 3×3×3, abaixo ou na altura do posto.");return false;}
        if(!reach(v,s.pos)){s.industry.remove("fish_elapsed");return true;}
        if(!allowed(l,s,v,water,null,"fish")){s.industry.remove("fish_elapsed");return true;}
        int elapsed=s.industry.getInt("fish_elapsed")+Math.max(1,EmploymentConfig.ACTION_TICKS.get());s.industry.putInt("fish_elapsed",elapsed);s.setChanged();
        if(elapsed<IndustrialRules.fishingTicks(EmploymentConfig.FISH_TICKS.get(),IndustrialRules.level(l,s)))return true;
        // Real vanilla fish table, no treasure or pretend bobber/open-water loot.
        var ctx=new LootContext.Builder(l).withParameter(LootContextParams.ORIGIN,Vec3.atCenterOf(water)).withParameter(LootContextParams.TOOL,rod).withParameter(LootContextParams.THIS_ENTITY,v);
        var drops=l.getServer().getLootTables().get(new net.minecraft.resources.ResourceLocation("gameplay/fishing/fish")).getRandomItems(ctx.create(LootContextParamSets.FISHING));
        var capacity = ProfessionalToolOutput.multiplied(drops, stack -> true, ProfessionalToolOutput.capacityMultiplier(rod));
        if(!outputs(s,capacity,false)){FarmerLogistics.blockedOutput(s,-1,0,capacity);alert(l,s,"space","Sem espaço para pescado.");return false;}
        int multiplier = drops.isEmpty() ? 1 : ProfessionalToolOutput.goldMultiplier(rod, l.random);
        outputs(s,ProfessionalToolOutput.multiplied(drops, stack -> true, multiplier),true);
        IndustrialRules.wear(l,s,rod);IndustrialRules.progress(l,s);s.industry.putInt("fish_elapsed",0);s.setChanged();
        return true;
    }
    private IndustrialWork(){}
}
