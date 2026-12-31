package br.com.kraftcity.test;

import br.com.kraftcity.compat.WorkerActor;
import br.com.kraftcity.commerce.*;
import br.com.kraftcity.employment.*;
import br.com.kraftcity.employment.client.WorkScreen;
import br.com.kraftcity.industry.*;
import br.com.kraftcity.logistics.DiscardChests;
import br.com.kraftcity.workforce.WorkforceData;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.data.ResidenceData;
import com.mojang.authlib.GameProfile;
import java.io.File;
import java.util.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.cow.Cow;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.phys.*;

/** Real commercial hire packets, navigation, whole-duration timers and process restart. */
@net.neoforged.fml.common.EventBusSubscriber(modid="residenciasaldeoes",value=net.neoforged.api.distmarker.Dist.CLIENT)
public final class CommerceVisualCheck {
    private static final Profession[] JOBS={Profession.BAKER,Profession.CONFECTIONER,Profession.GRILL_COOK};
    private static volatile UUID worker;
    private static volatile boolean done,nightReady,restoreComplete;
    private static volatile String problem="";
    private static volatile int stage=-1;
    private static boolean preloaded;
    private static volatile boolean setupInFlight, setupComplete;
    private static int ticks,readyTicks,paymentWait,setupWait;private static boolean builderReturned, bakerNightStarted, bakerDawnStarted, bakerPartialStarted;
    private static int discardSyncWait;
    private static boolean bakerProgressCaptured, bakerPreviewBefore;
    private static long bakerVisualXp;
    private static final long[] began=new long[3];
    private static final long[] producingAt={-1,-1,-1};
    private static final boolean[] visited=new boolean[3];
    // The imported GameTest world can contain other bound suppliers near spawn.
    // Keep the three commerce scenes within range of their own staged supplies.
    private static BlockPos post(int i){return new BlockPos(-620+18*i,-60,40);}
    private static EmploymentData.Station station(ServerLevel l,int i){return ((WorkBlockEntity)l.getBlockEntity(post(i))).station();}
    private static int count(EmploymentData.Station s,Item item){return CommercialWork.count(s,item);}
    private static void check(boolean value,String message){if(!value)throw new IllegalStateException(message);}
    private static boolean discardViewReady(Minecraft mc,boolean linked,String failure){
        if(mc.screen instanceof WorkScreen screen&&screen.getMenu().snapshot!=null
                &&screen.getMenu().snapshot.discardLinked()==linked){
            discardSyncWait=0;
            return true;
        }
        check(++discardSyncWait<120,failure);
        readyTicks--;
        return false;
    }
    private static boolean discardSelectionReady(Minecraft mc){
        if(mc.screen==null){
            discardSyncWait=0;
            return true;
        }
        check(++discardSyncWait<120,"Selecting a new chest did not close the bakery menu");
        readyTicks--;
        return false;
    }
    private static void bind(EmploymentData.Station station, BarrelBlockEntity barrel){
        var id=UUID.randomUUID();
        br.com.kraftcity.persistence.KraftBlockMetadata.get(barrel).store("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC, id);
        station.industry.store("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC,id);
        station.industry.putLong("discard_binding_pos",barrel.getBlockPos().asLong());
        barrel.setChanged();
        station.setChanged();
    }
    private static void setup(ServerPlayer player,int i){
        var l=player.level();var p=post(i);br.com.kraftcity.test.ForgeFixtures.setDayTime(l, 1000);l.setWeatherParameters(10000,0,false,false);l.setRainLevel(0F);
        l.getEntitiesOfClass(net.minecraft.world.entity.Mob.class,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(p)).inflate(7)).forEach(Entity::discard);
        // Solid terrain throughout the residential influence area; no walkable cavity beneath the test platform.
        for(int x=-10;x<=18;x++)for(int z=-10;z<=10;z++)for(int y=-3;y<=-1;y++)l.setBlock(p.offset(x,y,z),Blocks.STONE.defaultBlockState(),3);
        for(int x=-5;x<=13;x++)for(int z=-5;z<=5;z++){l.setBlock(p.offset(x,-1,z),Blocks.STONE.defaultBlockState(),3);for(int y=0;y<5;y++)l.setBlock(p.offset(x,y,z),Blocks.AIR.defaultBlockState(),3);}
        l.setBlock(p.offset(-2,0,-2),ResidenciasDosAldeoes.EMERALD_CHEST.get().defaultBlockState().setValue(ChestBlock.FACING,Direction.SOUTH),3);
        var home=p.offset(-3,-1,0);l.setBlock(home.below(),Blocks.STONE.defaultBlockState(),3);ResidenceData.get(l).unlinkAll(l,l.dimension(),home);l.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState(),3);((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)l.getBlockEntity(home)).setDimensions(11, 11);
        Villager v=net.minecraft.world.entity.EntityType.VILLAGER.create(l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);v.setAge(0);v.setNoAi(true);v.setInvulnerable(true);v.setPos(Vec3.atBottomCenterOf(p.south()));l.addFreshEntity(v);
        check(ResidenceData.get(l).link(l,home,v).equals("ok"),"Commercial visual residence");ResidenceData.get(l).renameResident(v.getUUID(),"Comerciante "+JOBS[i].label);worker=v.getUUID();v.setPos(p.getX()+.5,p.getY(),p.getZ()+1.5);
        l.setBlock(p,WorkModule.COMMERCIAL.get().defaultBlockState(),3);var s=station(l,i);player.getInventory().setItem(9,new ItemStack(Items.EMERALD,10));
        // Upstream materials come from real mature crop / adult animal operations.
        var sourcePos=p.east(8);l.setBlock(sourcePos,WorkModule.INDUSTRIAL.get().defaultBlockState(),3);var src=((WorkBlockEntity)l.getBlockEntity(sourcePos)).station();
        var supplier=net.minecraft.world.entity.EntityType.VILLAGER.create(l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);supplier.setAge(0);supplier.setNoAi(true);supplier.setInvulnerable(true);supplier.setPos(Vec3.atBottomCenterOf(sourcePos.south()));l.addFreshEntity(supplier);
        check(ResidenceData.get(l).link(l,home,supplier).equals("ok"),"Supplier home");supplier.setPos(sourcePos.getX()+.5,p.getY(),p.getZ()+1.5);
        var employer=WorkerActor.get(l,new GameProfile(UUID.randomUUID(),"SupplyEmployer"));employer.setPos(sourcePos.getX()+.5,p.getY(),p.getZ()+1.5);src.setItem(31,new ItemStack(Items.EMERALD,10));
        var sourceJob=i==2?Profession.BUTCHER:Profession.FARMER;check(Employment.hire(employer,src,supplier.getUUID(),sourceJob).equals("ok"),"Supplier hire");
        var chestPos=p.east(6);l.setBlock(chestPos,Blocks.BARREL.defaultBlockState(),3);((BarrelBlockEntity)l.getBlockEntity(chestPos)).clearContent();DiscardChests.invalidate(l);
        if(i==0){
            src.setItem(27,new ItemStack(Items.WOODEN_HOE));src.setItem(0,new ItemStack(Items.WHEAT_SEEDS,25));
            int[][] plots={{-2,1},{-1,1},{0,1},{1,1},{2,1},{2,0}};
            for(var plot:plots){var crop=sourcePos.offset(plot[0],1,plot[1]);l.setBlock(crop.below(),Blocks.FARMLAND.defaultBlockState(),3);l.setBlock(crop,Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE,7),3);supplier.setPos(crop.getX()+.5,crop.getY(),crop.getZ()+.5);for(int action=0;action<3;action++)IndustrialWork.tick(l,src);}
            check(count(src,Items.WHEAT)==6,"Real wheat harvest for baker");
        }else if(i==1){
            src.setItem(27,new ItemStack(Items.WOODEN_HOE));src.setItem(0,new ItemStack(Items.SUGAR_CANE,10));
            var root=sourcePos.east().above();
            for(var at:BlockPos.betweenClosed(root.offset(-1,-1,-1),root.offset(1,-1,1))){
                if(!at.equals(sourcePos))l.setBlock(at,Blocks.STONE.defaultBlockState(),3);
            }
            supplier.setPos(root.getX()+.5,root.getY(),root.getZ()+.5);
            l.setBlock(root.below(2),Blocks.STONE.defaultBlockState(),3);
            l.setBlock(root.below(),Blocks.SAND.defaultBlockState(),3);
            l.setBlock(root.below().south(),Blocks.WATER.defaultBlockState(),3);
            for(int n=0;n<3;n++)l.setBlock(root.above(n),Blocks.SUGAR_CANE.defaultBlockState(),3);
            IndustrialWork.tick(l,src);
            check(count(src,Items.SUGAR_CANE)==10&&l.getBlockState(root.above()).isAir(),"Cane harvest must leave drops in the world");
            s.commerce.store("visual_cane_post", net.minecraft.core.UUIDUtil.CODEC,src.id);
            supplier.setNoAi(false);
        }else{
            // Stock the supplier for the graphical merchant scenario. The live herd
            // and the supplier-to-grill production chain run in the Forge GameTests.
            src.setItem(0,new ItemStack(Items.BEEF));
            s.setItem(30,new ItemStack(Items.COAL));
        }
        bind(src,(BarrelBlockEntity)l.getBlockEntity(chestPos));
        if(i==1) {
            var box=(BarrelBlockEntity)l.getBlockEntity(chestPos);
            box.setItem(1,new ItemStack(Items.WHEAT));
            var butcherPos=p.west(7);
            l.setBlock(butcherPos,WorkModule.PROFESSIONAL.get(Profession.BREEDER).get().defaultBlockState(),3);
            var butcher=((WorkBlockEntity)l.getBlockEntity(butcherPos)).station();
            var returns=butcherPos.south(2);
            l.setBlock(returns,Blocks.BARREL.defaultBlockState(),3);
            var butcherBox=(BarrelBlockEntity)l.getBlockEntity(returns);
            butcherBox.setItem(0,new ItemStack(Items.MILK_BUCKET));
            butcherBox.setItem(1,new ItemStack(Items.EGG));
            bind(butcher,butcherBox);
            s.commerce.putLong("visual_milk_source",returns.asLong());
        }
        if(i!=0) {
            var output=p.west(2).south(2);
            l.setBlock(output,Blocks.BARREL.defaultBlockState(),3);
            bind(s,(BarrelBlockEntity)l.getBlockEntity(output));
        }
        if(i==2){
            supplier.setPos(chestPos.getX()+.5,chestPos.getY(),chestPos.getZ()+1.5);
            supplier.setNoAi(false);
            br.com.kraftcity.test.ForgeFixtures.setDayTime(l, 12000);
            br.com.kraftcity.industry.FarmerLogistics.beforeHome(l,supplier);
            supplier.setNoAi(true);
            br.com.kraftcity.test.ForgeFixtures.setDayTime(l, 1000);
            check(((BarrelBlockEntity)l.getBlockEntity(chestPos)).countItem(Items.BEEF)==1,"Sunset butcher delivery missing");
        }else if(i==0){
            supplier.setPos(Vec3.atBottomCenterOf(chestPos.south()));
            IndustrialWork.deposit(l,src,supplier);
        }
        if(i==0){
            var source=(BarrelBlockEntity)l.getBlockEntity(chestPos);
            check(source.hasAnyOf(java.util.Set.of(Items.WHEAT)),"Farmer discard did not receive harvested wheat");
            for(int slot=0;slot<source.getContainerSize();slot++)
                if(source.getItem(slot).is(Items.WHEAT))source.setItem(slot,ItemStack.EMPTY);
            check(IndustrialWork.transfer(source,new ItemStack(Items.WHEAT,9)).isEmpty(),"Could not provision the first bakery round");
            var drop=p.west(2).south(2);
            l.setBlock(drop,Blocks.BARREL.defaultBlockState(),3);
            bind(s,(BarrelBlockEntity)l.getBlockEntity(drop));
        }
        s.commerce.putLong("visual_source",chestPos.asLong());s.commerce.putInt("visual_stage",i);WorkBlock.open(player,s);
    }
    private static boolean bakeryLimitsInitiallyVisible;
    private static Button button(WorkScreen screen,String text){return screen.children().stream().filter(w->w instanceof Button).map(w->(Button)w).filter(b->b.getMessage().getString().contains(text)).findFirst().orElse(null);}
    private static void click(WorkScreen screen,String text){var b=button(screen,text);check(b!=null&&b.active,"Commercial button missing: "+text);b.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);}
    private static void select(Minecraft mc){
        var screen=(WorkScreen)mc.screen;String suffix=worker.toString().substring(0,6);
        for(int page=0;page<100&&button(screen,suffix)==null;page++){
            var next=screen.children().stream().filter(w->w instanceof Button).map(w->(Button)w).filter(b->b.getMessage().getString().equals(">")).findFirst().orElseThrow();check(next.active,"Commercial resident not eligible");next.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
        }click(screen,suffix);click(screen,JOBS[stage].label);
    }
    private static Button exactButton(net.minecraft.client.gui.screens.Screen screen,String label){
        return screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b->b.getMessage().getString().equals(label)).findFirst().orElseThrow(
                        ()->new IllegalStateException("Missing exact button "+label));
    }

    private static void verifyBakerGuiScales(Minecraft mc, WorkScreen screen) {
        var menu=screen.getMenu();
        int oldWidth=screen.width, oldHeight=screen.height;
        check(menu.bakerLayout&&menu.slots.stream().filter(net.minecraft.world.inventory.Slot::isActive).count()==47,"Unexpected bakery menu slots");
        for(int[] resolution:new int[][]{{960,720},{1280,720},{1600,900},{1920,1080}}) {
            for(int scale:new int[]{1,2,3,0}) {
                int effective=1;
                while((scale==0||effective<scale)&&resolution[0]/(effective+1)>=320&&resolution[1]/(effective+1)>=240)effective++;
                screen.resize(resolution[0]/effective,resolution[1]/effective);
                int left=screen.getGuiLeft(),top=screen.getGuiTop();
                check(left>=0&&top>=0&&left+screen.getXSize()<=screen.width&&top+screen.getYSize()<=screen.height,
                        "Bakery panel overflows the scaled viewport");
                for(var slot:menu.slots)if(slot.isActive())
                    check(left+slot.x+16<=screen.width&&top+slot.y+16<=screen.height,"Bakery inventory is clipped");
                var next=button(screen,"›");
                check(next!=null&&next.getX()==left+screen.getXSize()-28&&next.getY()==top+5,"Bakery page switch alignment");
                for(var label:List.of("Cancelar operação","Limites","Vincular Baú","Desvincular","Demitir"))
                    check(button(screen,label)==null,"Administrative action in production: "+label);
                check(screen.children().stream().noneMatch(br.com.kraftcity.employment.client.LimitsButton.class::isInstance),
                        "Limits control in production view");
                next.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
                check(menu.settingsPage,"Bakery settings did not open");
                int row=0;
                for(var label:List.of("Aumentar Nível","Aparência","Mostrar Limites","Desvincular Baú","Demitir")){
                    var admin=label.equals("Mostrar Limites")?PaletteVisualCheck.limits(screen):exactButton(screen,label);
                    check(admin.getWidth()==152&&admin.getHeight()==18&&admin.getX()*2+admin.getWidth()==left*2+screen.getXSize()
                            &&admin.getY()==top+42+26*row++&&mc.font.width(admin.getMessage())+8<=admin.getWidth()
                            &&admin.getY()+admin.getHeight()<top+screen.getYSize(),"Invalid bakery column geometry: "+label);
                }
                var back=button(screen,"‹");
                check(back!=null&&back.getX()==next.getX()&&back.getY()==next.getY()&&back.getWidth()==next.getWidth(),"Bakery reverse navigation alignment");
                click(screen,"‹");
                check(!menu.settingsPage&&!menu.recoveryPage,"Could not return to bakery production");
            }
        }
        screen.resize(oldWidth,oldHeight);
        System.out.println("BAKER_GUI_SCALE_MATRIX_PASSED");
    }

    private static void capture(Minecraft mc,String name){Screenshot.grab(new File("../build"),name,mc.getMainRenderTarget(), 1, message->{});}
    @net.neoforged.bus.api.SubscribeEvent(priority=net.neoforged.bus.api.EventPriority.LOWEST)
    public static void actualSupply(WorkActionEvent event) {
        if(!event.station.commerce.contains("visual_stage"))return;
        int i=event.station.commerce.getIntOr("visual_stage", 0);
        if(i<0||i>=3||!event.station.pos.equals(post(i)))return;
        if(event.action.equals("commercial_supply")){
            check(event.worker.distanceToSqr(Vec3.atCenterOf(event.position))<=9,"Commercial supply occurred without physical arrival");
            check(DiscardChests.at(event.level,event.position)!=null,"Commercial supply accessed absent container");
            visited[i]=true;
        }
        if(event.action.equals("commercial_produce")&&i>0) {
            var facing=event.level.getBlockState(post(i)).getValue(WorkBlock.FACING);
            var feet=i==1?post(i).above():post(i).relative(facing);
            var direction=i==1?facing:facing.getOpposite();
            check(event.worker.position().distanceToSqr(Vec3.atBottomCenterOf(feet))<.02
                    &&Math.abs(net.minecraft.util.Mth.wrapDegrees(event.worker.getYRot()-direction.toYRot()))<1,
                    "Worker did not produce at the exact work point facing "+direction);
            if(producingAt[i]<0)producingAt[i]=event.level.getGameTime();
        }
    }
    private static void poll(ServerPlayer player,int i){
        if(stage!=i||done)return;
        var l=player.level();var s=station(l,i);
        if(i==1&&s.commerce.read("visual_cane_post", net.minecraft.core.UUIDUtil.CODEC).isPresent()){
            var source=EmploymentData.get(l).station(s.commerce.read("visual_cane_post", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
            if(count(source,Items.SUGAR_CANE)>=12&&l.getEntity(source.worker) instanceof Villager supplier){
                var sourceChest=BlockPos.of(s.commerce.getLongOr("visual_source", 0L));
                if(br.com.kraftcity.industry.FarmerLogistics.approachDiscard(l,supplier,sourceChest)!=1)return;
                IndustrialWork.deposit(l,source,supplier);
                if(count(source,Items.SUGAR_CANE)>10)return;
                supplier.setNoAi(true);
                s.commerce.remove("visual_cane_post");
                s.setChanged();
            }
        }
        var v=(Villager)l.getEntity(s.worker);var chest=BlockPos.of(s.commerce.getLongOr("visual_source", 0L));
        if(v!=null&&v.distanceToSqr(Vec3.atCenterOf(chest))<=9)visited[i]=true;
        if(!done&&l.getGameTime()%200==0)System.out.println("COMMERCE_DEBUG "+JOBS[i]+" elapsed="+s.commerce.getIntOr("elapsed", 0)+" pos="+(v==null?"unloaded":v.position())+" status="+s.commerce.getStringOr("status", ""));
        Item product=i==0?Items.BREAD:i==1?Items.CAKE:Items.COOKED_BEEF;
        int produced=count(s,product);
        if(i==0&&!done){
            var target=(BarrelBlockEntity)l.getBlockEntity(post(0).west(2).south(2));
            int stored=0;
            for(int slot=0;slot<target.getContainerSize();slot++)if(target.getItem(slot).is(Items.BREAD))stored+=target.getItem(slot).getCount();
            if(stored>=3&&v!=null&&v.blockPosition().equals(s.pos.above())&&!s.commerce.getBooleanOr("visual_second_delivery", false)){
                check(stored==3&&br.com.kraftcity.commerce.BakerWork.collected(l,v)==9,"First bakery batch");
                ((BarrelBlockEntity)l.getBlockEntity(chest)).setItem(0,new ItemStack(Items.WHEAT,6));
                s.commerce.putBoolean("visual_second_delivery",true);
            }
            if(stored!=5||v==null||!v.blockPosition().equals(s.pos.above()))return;
            check(br.com.kraftcity.commerce.BakerWork.collected(l,v)==15
                    &&CommercialWork.count(s,Items.WHEAT)==0&&count(s,Items.BREAD)==0,"Bakery daily conservation");
            produced=stored;
            System.out.println("BAKER_VISUAL_NINE_PLUS_SIX_PASSED");
        }
        if(i!=0) {
            var target=(BarrelBlockEntity)l.getBlockEntity(post(i).west(2).south(2));
            produced=target.countItem(product);
            if(i==1) {
                var origin=(BarrelBlockEntity)l.getBlockEntity(BlockPos.of(s.commerce.getLongOr("visual_milk_source", 0L)));
                if(origin.countItem(Items.BUCKET)!=1)return;
                check(origin.countItem(Items.MILK_BUCKET)==0,"Milk bucket duplicated during return");
                if(produced>0)System.out.println("CONFECTIONER_BUCKET_RETURN_PASSED");
            }
        }
        if(produced>0&&!done){
            check(visited[i],"Merchant did not physically reach upstream chest");
            check(l.getGameTime()-began[i]>=1200,"Commercial product completed before real operation duration");
            if(i>0)check(producingAt[i]>=0&&l.getGameTime()-producingAt[i]>=1199,"Commercial worker rushed the production timer");
            check(s.getItem(31).isEmpty()&&s.profession==JOBS[i]&&ResidenceData.get(l).owner(s.worker)!=null,"Contract/home conservation");
            var data=WorkforceData.get(l).progress(s.worker,JOBS[i].id());check(data.xp()>=(i==0?1:101),"Commercial XP missing");
            s.commerce.putBoolean("visual_chain_passed",true);s.setChanged();done=true;System.out.println("COMMERCE_"+JOBS[i].name()+"_CHAIN_AND_TIMER_PASSED");
        }
    }
    private static int recruitmentMenu=-1;
    private static boolean sceneReady(Minecraft mc,int i){
        if(setupComplete){
            if (ticks>0) return true;
            if (mc.screen instanceof WorkScreen screen && screen.getMenu().pos.equals(post(i))
                    && screen.getMenu().snapshot!=null) {
                if (screen.getMenu().hiring) return true;
                if (screen.getMenu().containerId!=recruitmentMenu) {
                    recruitmentMenu=screen.getMenu().containerId;
                    GuiRefinementCheck.recruitment(screen);
                    click(screen,"Contratar residente");
                }
            }
            return false;
        }
        if(setupInFlight)return false;
        setupInFlight=true;
        var server=mc.getSingleplayerServer();
        var id=mc.player.getUUID();
        boolean movePlayer=!preloaded;
        preloaded=true;
        server.execute(()->{
            try{
                var player=server.getPlayerList().getPlayer(id);
                var level=player.level();
                var pos=post(i);
                if(movePlayer){
                    player.teleportTo(level,pos.getX()+.5,pos.getY(),pos.getZ()+2.5, java.util.Set.of(),180,20, true);
                    level.getChunkAt(pos.east(8).south());
                }else if(level.isPositionEntityTicking(pos.south())
                        &&level.isPositionEntityTicking(pos.east(8).south())){
                    setup(player,i);
                    setupComplete=true;
                }
            }catch(RuntimeException failure){
                problem="Commercial scene "+JOBS[i]+": "+failure.getMessage();
            }finally{
                setupInFlight=false;
            }
        });
        return false;
    }

    public static void tick(Minecraft mc,int global){
        if(stage<0)stage=0;
        check(problem.isEmpty(),problem);
        if(stage<3&&!sceneReady(mc,stage)){
            check(++setupWait<240,"Commercial setup did not synchronize: "+JOBS[stage]);
            return;
        }
        if(stage==3&&!BuilderVisualCheck.done()){BuilderVisualCheck.tick(mc,0);return;}if(stage==3&&!builderReturned){builderReturned=true;mc.getSingleplayerServer().execute(()->{var p=mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());var post=post(0);p.teleportTo(p.level(),post.getX()+2.5,post.getY()+3,post.getZ()+3.5, java.util.Set.of(),180,20, true);});return;}ticks++;
        if(stage<3){
            int i=stage;
            if(ticks==25){check(mc.screen instanceof WorkScreen,"Commercial hiring screen missing");select(mc);}
            if(ticks==30&&i==0){var m=(WorkMenu)mc.player.containerMenu;check(m.snapshot!=null&&m.snapshot.cost()==10,"Commercial price is not ten");capture(mc,"visual-commerce-hiring.png");}
            if(ticks==35)click((WorkScreen)mc.screen,"Contratar");
            if(ticks==41&&!PaymentVisualCheck.ready(mc,9)
                    ||ticks==48&&!PaymentVisualCheck.synchronizedFunds(mc,10,1)
                    ||ticks==55&&!PaymentVisualCheck.employed(mc)){
                check(++paymentWait<240,"Commercial payment synchronization timed out at step "+ticks);
                ticks--;
                return;
            }
            if(ticks==41)PaymentVisualCheck.fund(mc,9);
            if(ticks==48)PaymentVisualCheck.confirm(mc,10,1);
            if(ticks==55)mc.getSingleplayerServer().execute(()->{
                var l=mc.getSingleplayerServer().overworld();var s=station(l,i);check(s.worker!=null&&s.worker.equals(worker)&&s.profession==JOBS[i]&&s.getItem(31).isEmpty(),"Commercial hire packet failed");
                if(i>0)WorkforceData.get(l).setProgress(s.worker,JOBS[i].id(),5,100);
                ((Villager)l.getEntity(s.worker)).setNoAi(false);began[i]=l.getGameTime();
            });
            if(ticks>60&&ticks%10==0)mc.getSingleplayerServer().execute(()->poll(mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID()),i));
            if(i==0&&!bakerProgressCaptured&&mc.screen instanceof WorkScreen screen
                    &&screen.getMenu().snapshot!=null&&screen.getMenu().snapshot.elapsed()>=300
                    &&screen.getMenu().snapshot.elapsed()<900
                    &&screen.getMenu().inventory.getItem(EmploymentData.BAKER_INPUT).getCount()==3){
                check(screen.getMenu().snapshot.duration()==1200,"Bakery progress has the wrong duration");
                capture(mc,"visual-commerce-baker-progress.png");
                int progress=screen.getMenu().bakerProgress();
                click(screen,"›");
                click(screen,"‹");
                check(screen.getMenu().bakerProgress()==progress
                        &&screen.getMenu().inventory.getItem(EmploymentData.BAKER_INPUT).getCount()==3,
                        "Page changes modified the active recipe");
                bakerProgressCaptured=true;
            }
            if(done){
                readyTicks++;
                if(readyTicks==15){
                    check(mc.screen instanceof WorkScreen&&mc.player.containerMenu instanceof WorkMenu m&&m.snapshot!=null&&!m.hiring,"Commercial inventory screen not synchronized");
                    if(i==0)verifyBakerGuiScales(mc,(WorkScreen)mc.screen);
                    else {
                        var screen=(WorkScreen)mc.screen;
                        var menu=screen.getMenu();
                        check(menu.bakerLayout&&menu.snapshot.duration()==1200
                                &&menu.slots.stream().filter(net.minecraft.world.inventory.Slot::isActive).count()==(i==1?50:47),
                                "Production layout slots or duration for "+JOBS[i]);
                        var quotas=menu.snapshot.quotas();
                        if(i==1){
                            check(quotas.size()==4&&quotas.stream().allMatch(quota->quota.limit()==7&&quota.used()>0),
                                "Pastry ingredient counters did not synchronize");
                        }else{
                            check(quotas.isEmpty()&&menu.snapshot.grillMeatToday()==1
                                    &&SpecialtyWork.grillMeatLimit(menu.snapshot.level())==35,
                                "Shared grill meat quota did not synchronize after processing");
                        }
                        System.out.println("COMMERCE_"+JOBS[i].name()+"_QUOTAS_VISIBLE_PASSED");
                        click(screen,"›");
                        exactButton(screen,"Desvincular Baú");
                        click(screen,"‹");
                    }
                    capture(mc,"visual-commerce-"+JOBS[i].path+".png");
                    if(i==0)click((WorkScreen)mc.screen,"›");
                }
                if(i==0&&readyTicks==16&&!bakeryLimitsInitiallyVisible){
                    if(!((WorkScreen)mc.screen).getMenu().snapshot.preview()){
                        check(++setupWait<240,"New bakery did not show its limits");
                        readyTicks--;
                        return;
                    }
                    bakeryLimitsInitiallyVisible=true;
                    mc.getSingleplayerServer().execute(()->{
                        var player=mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        br.com.kraftcity.logistics.LimitViews.set(station(player.level(),0),br.com.kraftcity.logistics.LimitViews.Mode.OFF);
                        br.com.residenciasaldeoes.VillagerResidenceEvents.syncPreviews(player);
                    });
                }
                if(i==0&&readyTicks==16){
                    if(br.com.kraftcity.employment.client.LimitRenderer.mode(post(0)) != br.com.kraftcity.logistics.LimitViews.Mode.OFF
                            || !PaletteVisualCheck.captureReady(mc,"commercial-off",0x174C2E)
                            ||!IndustryVisualCheck.captureReady("visual-commerce-baker-settings.png")) {
                        readyTicks--;
                        return;
                    }
                    click((WorkScreen)mc.screen,"‹");
                }
                if(i==0&&readyTicks==17)mc.getSingleplayerServer().execute(()->{
                    var l=mc.getSingleplayerServer().overworld();var s=station(l,0);var data=WorkforceData.get(l);
                    bakerVisualXp=data.progress(s.worker,Profession.BAKER.id()).xp();
                    data.setProgress(s.worker,Profession.BAKER.id(),5,100);
                });
                if(i==0&&readyTicks==35){
                    check(mc.screen instanceof WorkScreen&&((WorkScreen)mc.screen).getMenu().snapshot.level()==5,
                            "Level 5 bakery menu did not synchronize");
                    capture(mc,"visual-commerce-baker-level5.png");
                    mc.getSingleplayerServer().execute(()->{
                        var l=mc.getSingleplayerServer().overworld();var s=station(l,0);
                        WorkforceData.get(l).setProgress(s.worker,Profession.BAKER.id(),1,bakerVisualXp);
                    });
                }
                if(i==0&&readyTicks==37){
                    var screen=(WorkScreen)mc.screen;
                    bakerPreviewBefore=screen.getMenu().snapshot.preview();
                    click(screen,"›");
                    PaletteVisualCheck.limits(screen).onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
                }
                if(i==0&&readyTicks==53){
                    var screen=(WorkScreen)mc.screen;
                    if(!screen.getMenu().snapshot.preview()||!PaletteVisualCheck.captureReady(mc,"commercial-on",0xEAC652)){
                        readyTicks--;
                        return;
                    }
                }
                if(i==0&&readyTicks==54){
                    var screen=(WorkScreen)mc.screen;
                    check(screen.getMenu().snapshot.preview()!=bakerPreviewBefore,"Bakery limits did not change");
                    check(screen.getMenu().snapshot.discardLinked(),"Changing pages or bounds lost the bakery binding");
                    PaletteVisualCheck.limits(screen).onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
                }
                if(i==0&&readyTicks==55){
                    var screen=(WorkScreen)mc.screen;
                    if(br.com.kraftcity.employment.client.LimitRenderer.mode(screen.getMenu().pos)
                            !=br.com.kraftcity.logistics.LimitViews.Mode.DETECTION
                            || !PaletteVisualCheck.captureReady(mc,"commercial-detection",0xC8CCD2)){
                        readyTicks--;
                        return;
                    }
                    PaletteVisualCheck.limits(screen).onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
                }
                if(i==0&&readyTicks==58){
                    var screen=(WorkScreen)mc.screen;
                    if(br.com.kraftcity.employment.client.LimitRenderer.mode(screen.getMenu().pos)
                            !=br.com.kraftcity.logistics.LimitViews.Mode.OFF){
                        readyTicks--;
                        return;
                    }
                    exactButton(screen,"Desvincular Baú").onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
                    exactButton(mc.screen,"Desvincular").onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
                }
                if(i==0&&readyTicks==66){
                    if(!discardViewReady(mc,false,"Unlink did not synchronize in the open menu"))return;
                    var screen=(WorkScreen)mc.screen;
                    exactButton(screen,"Vincular Baú").onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
                }
                if(i==0&&readyTicks==79){
                    if(!discardSelectionReady(mc))return;
                    mc.getSingleplayerServer().execute(()->{
                        var server=mc.getSingleplayerServer();
                        var player=server.getPlayerList().getPlayer(mc.player.getUUID());
                        var l=server.overworld();
                        var s=station(l,0);
                        var previous=post(0).west(2).south(2);
                        var replacement=previous.west();
                        l.setBlock(replacement,Blocks.BARREL.defaultBlockState(),3);
                        check(useDiscard(player,previous.above(3)),"The click outside a chest was not consumed");
                        check(!useDiscard(player,replacement),"The click after cancellation was still intercepted");
                        check(br.com.kraftcity.logistics.DiscardBinding.boundPosition(l,s)==null
                                &&((BarrelBlockEntity)l.getBlockEntity(previous)).countItem(Items.BREAD)==5,
                                "Unlink or invalid selection modified the old chest");
                        WorkBlock.open(player,s);
                    });
                }
                if(i==0&&readyTicks==85){
                    if(!discardViewReady(mc,false,"Cancelled selection changed the bakery menu"))return;
                    var screen=(WorkScreen)mc.screen;
                    if(!screen.getMenu().settingsPage)click(screen,"›");
                    exactButton(screen,"Vincular Baú").onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
                }
                if(i==0&&readyTicks==92){
                    if(!discardSelectionReady(mc))return;
                    mc.getSingleplayerServer().execute(()->{
                        var server=mc.getSingleplayerServer();
                        var player=server.getPlayerList().getPlayer(mc.player.getUUID());
                        var l=server.overworld();
                        var s=station(l,0);
                        var replacement=post(0).west(3).south(2);
                        check(useDiscard(player,replacement)&&replacement.equals(br.com.kraftcity.logistics.DiscardBinding.boundPosition(l,s)),
                                "A fresh selection did not bind the barrel");
                        WorkBlock.open(player,s);
                    });
                }
                if(i==0&&readyTicks==106){
                    if(!discardViewReady(mc,true,"Rebind did not synchronize in the open menu"))return;
                    var screen=(WorkScreen)mc.screen;
                    if(!screen.getMenu().settingsPage)click(screen,"›");
                    exactButton(screen,"Desvincular Baú");
                    mc.getSingleplayerServer().execute(()->{
                        var l=mc.getSingleplayerServer().overworld();
                        check(l.removeBlock(post(0).west(3).south(2),false),"Replacement barrel was not removed");
                    });
                }
                if(i==0&&readyTicks==120){
                    if(!discardViewReady(mc,false,"Destroyed barrel left a stale snapshot"))return;
                    var screen=(WorkScreen)mc.screen;
                    exactButton(screen,"Vincular Baú");
                    System.out.println("BAKER_DYNAMIC_DISCARD_GUI_PASSED");
                }
                if(readyTicks==(i==0?125:25)){mc.player.closeContainer();stage++;ticks=0;readyTicks=0;paymentWait=0;done=false;
                    preloaded=false;
                    setupComplete=false;
                    setupWait=0;
                }
            }
            check(ticks<(i==0?7900:2200),"Commercial production/navigation timed out: "+JOBS[i]);
        }else{
            if(ticks%10==0&&!nightReady)mc.getSingleplayerServer().execute(()->{
                var l=mc.getSingleplayerServer().overworld();var s=station(l,0);
                if(!bakerNightStarted){
                    if (!(l.getEntity(s.worker) instanceof Villager baker)) return;
                    check(BakerWork.collected(l,baker)==15,"Expected both initial withdrawals to count toward the quota");
                    timeCommand(l,"night");
                    check(!IndustrialWork.day(l),"Night command did not end the work shift");
                    bakerNightStarted=true;
                    return;
                }
                if(!bakerDawnStarted){
                    timeCommand(l,"day");
                    bakerDawnStarted=true;
                    return;
                }
                if(!bakerPartialStarted){
                    var sourcePosition=BlockPos.of(s.commerce.getLongOr("visual_source", 0L));
                    if (!(l.getEntity(s.worker) instanceof Villager baker)
                            || !(l.getBlockEntity(sourcePosition) instanceof BarrelBlockEntity source)) return;
                    check(BakerWork.collected(l,baker)==0,"Night-to-day command did not restore the quota");
                    // Keep the next day's bread in stock for the existing restore assertion.
                    check(!br.com.kraftcity.logistics.DiscardBinding.linked(l,s),"The removed bakery binding returned");
                    check(IndustrialWork.transfer(source,new ItemStack(Items.WHEAT,15)).isEmpty(),"Could not provision the restart round");
                    bakerPartialStarted=true;
                    System.out.println("BAKER_VISUAL_RESTART_ROUND_STOCKED");
                }
                if(s.commerce.getIntOr("elapsed", 0)>=1100){
                    var baker=(Villager)l.getEntity(s.worker);
                    check(baker!=null&&BakerWork.collected(l,baker)==15,"Baker did not physically retrieve the next batch of wheat");
                    timeCommand(l,"day");
                    check(BakerWork.collected(l,baker)==15,"Day-to-day command restored the quota");
                    System.out.println("BAKER_VISUAL_COMMAND_TRANSITION_PASSED");
                    s.commerce.putInt("visual_partial",s.commerce.getIntOr("elapsed", 0));s.commerce.putInt("visual_bread_before",count(s,Items.BREAD));s.commerce.putLong("visual_xp_before",WorkforceData.get(l).progress(s.worker,Profession.BAKER.id()).xp());s.setChanged();
                    br.com.kraftcity.test.ForgeFixtures.setDayTime(l, 37001);var p=mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());p.teleportTo(l,60.5,-57,10.5, java.util.Set.of(),180,20, true);nightReady=true;System.out.println("COMMERCE_PARTIAL_OPERATION_SAVED_FOR_RESTART");
                }
            });
            if(nightReady){readyTicks++;if(readyTicks==30)mc.getSingleplayerServer().execute(()->EmploymentVisualCheck.restoreNightFixture(mc.getSingleplayerServer().overworld()));if(readyTicks>=80)MilitaryVisualCheck.tick(mc,readyTicks-80);}
            if (!nightReady) check(ticks<2400,"Partial commercial operation did not reach checkpoint");
        }
    }
    public static void verifyRestore(ServerLevel l){
        for(int i=0;i<3;i++){
            var s=station(l,i);check(s.active&&s.worker!=null&&s.profession==JOBS[i]&&s.commerce.getBooleanOr("visual_chain_passed", false)&&s.getItem(31).isEmpty(),"Commercial reload contract "+i);
            check(ResidenceData.get(l).owner(s.worker)!=null&&WorkforceData.get(l).progress(s.worker,JOBS[i].id()).xp()>=(i==0?1:101),"Commercial history/home reload "+i);
        }
        var baker=station(l,0);
        check(!br.com.kraftcity.logistics.DiscardBinding.linked(l,baker)
                &&((BarrelBlockEntity)l.getBlockEntity(post(0).west(2).south(2))).countItem(Items.BREAD)==5,
                "Removed bakery binding or the old barrel changed at restart");
        System.out.println("BAKER_DISCARD_UNLINK_RESTART_PASSED");
        check(baker.commerce.getIntOr("elapsed", 0)==baker.commerce.getIntOr("visual_partial", 0)&&CommercialWork.count(baker,Items.WHEAT)>=3&&count(baker,Items.BREAD)==baker.commerce.getIntOr("visual_bread_before", 0),"Partial recipe changed during offline/night pause");
        if(l.getEntity(baker.worker) instanceof Villager worker)
            check(br.com.kraftcity.commerce.BakerWork.collected(l,worker)==15,"Baker quota reset after reopening");
        check(station(l,2).countItem(Items.COAL)==1,"Unused fuel not persistent");
        for(int i=1;i<3;i++){
            var output=(BarrelBlockEntity)l.getBlockEntity(post(i).west(2).south(2));
            check(output.countItem(i==1?Items.CAKE:Items.COOKED_BEEF)==1,"Commercial output lost on restart");
        }
        var returns=(BarrelBlockEntity)l.getBlockEntity(BlockPos.of(station(l,1).commerce.getLongOr("visual_milk_source", 0L)));
        check(returns.countItem(Items.BUCKET)==1&&returns.countItem(Items.MILK_BUCKET)==0,"Returned bucket lost on restart");
        System.out.println("COMMERCE_THREE_CHAINS_WORLD_RESTART_PASSED");
    }
    public static boolean restoreComplete(){return restoreComplete;}

    public static void restoredTick(Minecraft mc,int tick){
        if(tick==160){
            mc.player.closeContainer();
            var server=mc.getSingleplayerServer();
            var playerId=mc.player.getUUID();
            server.execute(()->{
                var l=server.overworld();
                var p=post(0);
                server.getPlayerList().getPlayer(playerId).teleportTo(l,p.getX()+.5,p.getY(),p.getZ()+3.5, java.util.Set.of(),180,20, true);
                br.com.kraftcity.test.ForgeFixtures.setDayTime(l, 25000);
                // The previous capture deliberately ended in a storm while the guard slept.
                l.setWeatherParameters(12000,0,false,false);
                l.setRainLevel(0F);
                l.setThunderLevel(0F);
            });
        }
        if(tick<=160||tick%20!=0||restoreComplete)return;
        mc.getSingleplayerServer().execute(()->{
            var l=mc.getSingleplayerServer().overworld();var s=station(l,0);
            int bread=count(s,Items.BREAD),before=s.commerce.getIntOr("visual_bread_before", 0);
            int wheat=CommercialWork.count(s,Items.WHEAT);
            long xp=WorkforceData.get(l).progress(s.worker,Profession.BAKER.id()).xp();
            long beforeXp=s.commerce.getLongOr("visual_xp_before", 0L);
            if(bread==before&&!restoreComplete){
                check(xp==beforeXp&&wheat>=3,"Partial recipe consumed materials or granted XP early");
                check(tick<800,"Reloaded baker did not finish: "+s.commerce.getStringOr("status", ""));
                return;
            }
            check(bread==before+1&&wheat==12,"Resumed recipe duplicated/lost output after JVM restart");
            check(l.getEntity(s.worker) instanceof Villager worker && br.com.kraftcity.commerce.BakerWork.collected(l,worker)==0,
                "Dawn after restart did not advance the professional shift");
            System.out.println("BAKER_VISUAL_QUOTA_RESTART_PASSED");
            check(xp==beforeXp+1,"Reloaded recipe XP duplicated");
            check(station(l,2).countItem(Items.COAL)==1,"Unused fuel changed during baker recovery");
            if(!restoreComplete){
                System.out.println("COMMERCE_PARTIAL_RECIPE_RESUMED_ONCE_PASSED");
                restoreComplete=true;
            }
        });
    }
    private static boolean useDiscard(ServerPlayer player,BlockPos pos){
        return br.com.kraftcity.test.ForgeFixtures.rightClickBlock(player, net.minecraft.world.InteractionHand.MAIN_HAND, pos, new BlockHitResult(Vec3.atCenterOf(pos),Direction.UP,pos,false));
    }

    private static void timeCommand(ServerLevel level, String value) {
        var server=level.getServer();
        check(br.com.kraftcity.test.ForgeFixtures.runCommand(server.createCommandSourceStack().withSuppressedOutput(),
                "time set "+value)>0,"Could not set time to "+value);
    }
    private CommerceVisualCheck(){}
}
