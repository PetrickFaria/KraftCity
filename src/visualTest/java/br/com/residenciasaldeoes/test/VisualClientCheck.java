package br.com.residenciasaldeoes.test;

import net.neoforged.fml.common.EventBusSubscriber;

import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.kraftcity.test.GuiRefinementCheck;
import net.minecraft.client.Minecraft;
import br.com.kraftcity.test.VisualTestInput;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import java.io.File;

/** Development-only scene; excluded from the installable main JAR. */
@EventBusSubscriber(modid="residenciasaldeoes",value=Dist.CLIENT)
public final class VisualClientCheck {
    private static final int[] OPACITY_PERCENTAGES={0,10,25,50,75,90,100};
    private static boolean requested,scene,depositCaptured,converterMenuChecked,closedCaptured,courierStarted,opacityScenePrepared,opacitySceneCaptured,multiOpacityCaptured;
    private static volatile boolean graphicalDeliveryVerified;
    private static volatile boolean fencePassageRestored;
    private static volatile String courierState="";
    private static int lastCourierIntegrityCheckTick;
    private static int converterMenuTicks;
    private static volatile int opacityVillagerEntityId=-1;
    private static volatile int[] multiOpacityVillagerIds=new int[0];
    private static final int[] MULTI_OPACITY_PERCENTAGES={0,25,75,100};
    private static int ticks,clientTicks,courierWaitTicks,builderRestoreTicks;

    private static void courierApproaches(net.minecraft.server.level.ServerLevel level,boolean constrained){
        // Keep one open approach per container. Both trips use the same walkable
        // lane, regardless of which way the villager happened to look on spawn.
        var boundary=constrained?Blocks.GLASS:Blocks.AIR;
        for(var pos:BlockPos.betweenClosed(new BlockPos(-1,-58,6),new BlockPos(7,-57,13))){
            if(pos.getX()==-1||pos.getX()==7||pos.getZ()==6||pos.getZ()==13)
                level.setBlockAndUpdate(pos,boundary.defaultBlockState());
        }
        for(var container:java.util.List.of(new BlockPos(1,-58,8),new BlockPos(4,-58,8))){
            for(var side:Direction.Plane.HORIZONTAL){
                if(side==Direction.SOUTH)continue;
                var at=container.relative(side);
                var block=constrained?Blocks.GLASS:Blocks.AIR;
                level.setBlockAndUpdate(at,block.defaultBlockState());
                level.setBlockAndUpdate(at.above(),block.defaultBlockState());
            }
        }
    }
    private static void restoreOperations(Minecraft mc){
        if(!br.com.kraftcity.test.CommerceVisualCheck.restoreComplete()){
            br.com.kraftcity.test.CommerceVisualCheck.restoredTick(mc,ticks);
            return;
        }
        br.com.kraftcity.test.BuilderVisualCheck.restoredTick(mc,++builderRestoreTicks);
        if(builderRestoreTicks>=1160&&(Boolean.getBoolean("kraftcity.commerceVisualOnly")
            ||fencePassageRestored&&br.com.kraftcity.aquarium.AquaristVisualCheck.restored()
                &&br.com.kraftcity.test.FarmerVisualCheck.verifyWorkersSleepAgain(mc)))mc.stop();
    }

    private static void skinOnly(Minecraft mc) {
        if (!scene) {
            scene = true;
            ticks = 480;
            var server = mc.getSingleplayerServer();
            var id = mc.player.getUUID();
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(id);
                var level = player.level();
                var home = new BlockPos(1,-58,8);
                player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
                player.teleportTo(level,1.5,-58,10.5,java.util.Set.of(),180F,20F,true);
                level.setBlockAndUpdate(home, ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
                var anchor = (br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity) level.getBlockEntity(home);
                anchor.setDimensions(11, 11);
                var villager = net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                villager.snapTo(2.5,-58,8.5,0F,0F);
                villager.setAge(0);
                level.addFreshEntity(villager);
                var data = br.com.residenciasaldeoes.data.ResidenceData.get(level);
                if (!"ok".equals(data.link(level,home,villager))) throw new IllegalStateException("Skin test resident could not be linked");
                br.com.kraftcity.test.ForgeFixtures.useBlock(level.getBlockState(home),level,home,player,
                    net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.phys.BlockHitResult(
                        net.minecraft.world.phys.Vec3.atCenterOf(home),Direction.UP,home,false));
            });
        }
        if (!(mc.screen instanceof br.com.residenciasaldeoes.client.AnchorScreen) || GuiRefinementCheck.waitingForFrame()) {
            if (++clientTicks > 500) throw new IllegalStateException("Skin test did not obtain the expected screen");
            return;
        }
        if (++ticks >= 500 && ticks <= 529) GuiRefinementCheck.appearance(mc, ticks);
        if (ticks == 530) mc.stop();
    }

    @SubscribeEvent public static void tick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event){
        if(!Boolean.getBoolean("residencias.visualCheck"))return;
        Minecraft mc=Minecraft.getInstance();
        if (br.com.kraftcity.test.FinalCityVisualAudit.enabled()) {
            br.com.kraftcity.test.FinalCityVisualAudit.tick(mc);
            return;
        }
        if (!requested && mc.screen instanceof TitleScreen title) {
            requested = true;
            openFixture(mc, title);
        }
        if(mc.player==null||mc.getSingleplayerServer()==null)return;
        if (Boolean.getBoolean("kraftcity.jadeFullness")) {
            ResidentJadeVisualCheck.tick(mc);
            return;
        }
        if (!System.getProperty("kraftcity.emeraldArchitecture", "").isEmpty()) {
            EmeraldArchitectureVisualCheck.tick(mc);
            return;
        }
        if (Boolean.getBoolean("kraftcity.workerLocatorVisual")) {
            br.com.kraftcity.test.WorkerLocatorVisualCheck.tick(mc);
            return;
        }
        if (Boolean.getBoolean("kraftcity.militaryCombatPoses")) {
            if (Boolean.getBoolean("residencias.visualRestore")) br.com.kraftcity.test.MilitaryCombatVisualCheck.restore(mc);
            else br.com.kraftcity.test.MilitaryCombatVisualCheck.tick(mc);
            return;
        }
        if (Boolean.getBoolean("kraftcity.professionalSkinsVisual")) {
            br.com.kraftcity.test.ProfessionalSkinsVisualCheck.tick(mc);
            return;
        }
        if (Boolean.getBoolean("kraftcity.herdPagesOnly")) {
            br.com.kraftcity.test.IndustryVisualCheck.herdPagesOnly(mc, Boolean.getBoolean("residencias.visualRestore"));
            return;
        }
        if (Boolean.getBoolean("kraftcity.skinVisualOnly")) { skinOnly(mc); return; }
        if (Boolean.getBoolean("kraftcity.progressHudVisualOnly")) {
            br.com.kraftcity.test.ProgressHudVisualCheck.tick(mc);
            return;
        }
        if(Boolean.getBoolean("kraftcity.aquaristVisualOnly")&&Boolean.getBoolean("residencias.visualRestore")){
            if(br.com.kraftcity.aquarium.AquaristVisualCheck.restored())mc.stop();
            else if(++ticks%20==0){
                var server=mc.getSingleplayerServer();
                server.execute(()->br.com.kraftcity.aquarium.AquaristVisualCheck.verifyRestore(server.overworld()));
            }
            return;
        }
        if(!scene&&!Boolean.getBoolean("residencias.visualRestore")
                &&!Boolean.getBoolean("kraftcity.commerceVisualOnly")
                &&!Boolean.getBoolean("kraftcity.builderVisualOnly")
                &&!Boolean.getBoolean("kraftcity.militaryVisualOnly")){
            if(!br.com.kraftcity.aquarium.AquaristVisualCheck.tick(mc))return;
            if(Boolean.getBoolean("kraftcity.aquaristVisualOnly")){mc.stop();return;}
        }
        if(!scene&&mc.screen!=null)return;
        if(Boolean.getBoolean("kraftcity.commerceVisualOnly")){
            if(Boolean.getBoolean("residencias.visualRestore")){
                if(!scene){scene=true;mc.getSingleplayerServer().execute(()->{var l=mc.getSingleplayerServer().overworld();br.com.kraftcity.test.CommerceVisualCheck.verifyRestore(l);br.com.kraftcity.test.MilitaryVisualCheck.verifyRestore(l);br.com.kraftcity.test.BuilderVisualCheck.verifyRestore(l);});}
                ticks++;
                restoreOperations(mc);
            }else{if(!scene){scene=true;mc.getSingleplayerServer().execute(()->{var l=mc.getSingleplayerServer().overworld();l.getGameRules().set(net.minecraft.world.level.gamerules.GameRules.SPAWN_MOBS,false,l.getServer());mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID()).setGameMode(net.minecraft.world.level.GameType.CREATIVE);});}br.com.kraftcity.test.CommerceVisualCheck.tick(mc,0);}return;
        }
        if(Boolean.getBoolean("kraftcity.builderVisualOnly")){if(Boolean.getBoolean("residencias.visualRestore")){if(!scene){scene=true;mc.getSingleplayerServer().execute(()->br.com.kraftcity.test.BuilderVisualCheck.verifyRestore(mc.getSingleplayerServer().overworld()));}ticks++;br.com.kraftcity.test.BuilderVisualCheck.restoredTick(mc,ticks);if(ticks==1160)mc.stop();}else{if(!scene){scene=true;}br.com.kraftcity.test.BuilderVisualCheck.tick(mc,0);if(br.com.kraftcity.test.BuilderVisualCheck.done())mc.stop();}return;}
        if(Boolean.getBoolean("kraftcity.militaryVisualOnly")&&!Boolean.getBoolean("residencias.visualRestore")){
            if(!scene){scene=true;ticks=-2;mc.getSingleplayerServer().execute(()->br.com.kraftcity.test.ForgeFixtures.setDayTime(mc.getSingleplayerServer().overworld(), 13001));}
            ticks++;if(ticks>=0)br.com.kraftcity.test.MilitaryVisualCheck.tick(mc,ticks);return;
        }
        if(Boolean.getBoolean("residencias.visualRestore")){
            if(!scene){
                scene=true;var server=mc.getSingleplayerServer();var uuid=mc.player.getUUID();
                server.execute(()->{
                    var level=server.overworld();BlockPos pos=new BlockPos(1,-58,8);
                    var blockEntity=level.getBlockEntity(pos);
                    if(!(blockEntity instanceof br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity anchor))
                        throw new IllegalStateException("Saved anchor missing after process restart");
                    var binding=br.com.residenciasaldeoes.block.ResidenceChestBinding.target(level,anchor);
                    if(binding==null||!binding.pos().equals(new BlockPos(4,-58,8)))
                        throw new IllegalStateException("Residential destination missing after process restart");
                    if(anchor.getContainerSize()!=10)throw new IllegalStateException("Saved inventory size changed");
                    for(int i=0;i<10;i++)if(!anchor.getItem(i).is(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get())||anchor.getItem(i).getCount()!=i+1)
                        throw new IllegalStateException("Saved output slot lost or duplicated: "+i);
                    var player=server.getPlayerList().getPlayer(uuid);
                    // The added limits scene finishes away from the original
                    // anchor. Reopen its GUI within the normal interaction range.
                    player.teleportTo(level,1.5,-58,10.5, java.util.Set.of(),180F,20F, true);
                    br.com.kraftcity.test.ForgeFixtures.useBlock(level.getBlockState(pos), level, pos, player, net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos),Direction.UP,pos,false));
                    System.out.println("TEN_SLOTS_WORLD_RESTART_PASSED");
                    br.com.kraftcity.test.FoundationVisualCheck.verifyRestore(level);
                    br.com.kraftcity.test.EmploymentVisualCheck.verifyRestore(level);
                    br.com.kraftcity.test.IndustryVisualCheck.verifyRestore(level);
                    br.com.kraftcity.test.CommerceVisualCheck.verifyRestore(level);
                    br.com.kraftcity.test.MilitaryVisualCheck.verifyRestore(level);
                    br.com.kraftcity.test.WorkerConversionVisualCheck.verifyRestore(level);
                    br.com.kraftcity.test.BuilderVisualCheck.verifyRestore(level);
                });
            }
            ticks++;
            if(!fencePassageRestored&&ticks%10==0){
                var server=mc.getSingleplayerServer();
                server.execute(()->{
                    if(!fencePassageRestored)fencePassageRestored=br.com.kraftcity.test.GateRestartVisualCheck.restore(server.overworld());
                });
            }
            if(ticks%20==0&&!br.com.kraftcity.aquarium.AquaristVisualCheck.restored()){
                var server=mc.getSingleplayerServer();
                server.execute(()->br.com.kraftcity.aquarium.AquaristVisualCheck.verifyRestore(server.overworld()));
            }
            if(ticks==120){
                if(!(mc.screen instanceof br.com.residenciasaldeoes.client.AnchorScreen))throw new IllegalStateException("Restored anchor GUI did not open");
                Screenshot.grab(new File("../build"),"visual-anchor-restored.png",mc.getMainRenderTarget(), 1, message->{});
            }
            restoreOperations(mc);
            return;
        }
        if(!scene&&!br.com.residenciasaldeoes.ResidentRegenerationVisualCheck.tick(mc))return;
        if(!scene){
            scene=true;
            VisualTestInput.setHudHidden(mc, false);
            var server=mc.getSingleplayerServer();
            var uuid=mc.player.getUUID();
            server.execute(()->{
                var level=server.overworld();br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 6000);
                // The saved GameTest world can end with an active storm.
                level.setWeatherParameters(12000,0,false,false);
                level.setRainLevel(0F);
                level.setThunderLevel(0F);
                level.getGameRules().set(net.minecraft.world.level.gamerules.GameRules.SPAWN_MOBS,false,server);
                level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class,new net.minecraft.world.phys.AABB(-5,-64,0,24,-44,31)).forEach(net.minecraft.world.entity.Entity::discard);
                for(int x=-5;x<=23;x++)for(int z=0;z<=30;z++){
                    level.setBlock(new BlockPos(x,-59,z),Blocks.SMOOTH_STONE.defaultBlockState(),3);
                    for(int y=-58;y<=-45;y++)level.setBlock(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState(),3);
                }
                // The copied GameTest world may contain saved residence data at
                // this same coordinate. Remove that fixture entry before creating
                // the visual scene, so previous residents/output cannot affect the
                // courier conservation check.
                br.com.residenciasaldeoes.data.ResidenceData.get(level).unlinkAll(
                        level,level.dimension(),new BlockPos(1,-58,8));
                level.setBlock(new BlockPos(1,-58,8),ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState(),3);
                level.setBlock(new BlockPos(4,-58,8),ResidenciasDosAldeoes.EMERALD_CHEST.get().defaultBlockState().setValue(ChestBlock.FACING,Direction.SOUTH),3);
                BlockPos opened=new BlockPos(7,-58,8);
                level.setBlock(opened,ResidenciasDosAldeoes.EMERALD_CHEST.get().defaultBlockState().setValue(ChestBlock.FACING,Direction.SOUTH),3);

                int x=10;
                for(Direction facing:Direction.Plane.HORIZONTAL){
                    for(boolean open:new boolean[]{false,true}){
                        BlockPos pos=new BlockPos(x,-58,open?12:8);
                        var state=ResidenciasDosAldeoes.REINFORCED_DOOR.get().defaultBlockState().setValue(DoorBlock.FACING,facing).setValue(DoorBlock.OPEN,open);
                        level.setBlock(pos,state,3);level.setBlock(pos.above(),state.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER),3);
                    }
                    x+=2;
                }
                var player=server.getPlayerList().getPlayer(uuid);
                player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
                player.getAbilities().flying=true;player.onUpdateAbilities();
                player.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NIGHT_VISION,6000,0,false,false));
                player.getInventory().setItem(0,new net.minecraft.world.item.ItemStack(ResidenciasDosAldeoes.EMERALD_CHEST_ITEM.get()));
                player.inventoryMenu.broadcastChanges();
                player.teleportTo(level,5.5,-56,14.5, java.util.Set.of(),180F,24F, true);
                // Discard items inherited from GameTests or dropped while clearing
                // their containers. Do this once, before spawning the courier;
                // every item dropped during the actual delivery is still counted.
                level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                        net.minecraft.world.phys.AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(new BlockPos(1,-58,8))).inflate(48.0D))
                        .forEach(net.minecraft.world.entity.Entity::discard);
            });
        }
        ticks++;clientTicks++;
        if(ticks==10)br.com.kraftcity.test.ToolVisualCheck.verify(mc);
        br.com.kraftcity.test.ToolVisualCheck.captureRenderedPhase(mc);
        if(!courierStarted&&ticks>=60&&mc.screen==null){
            courierStarted=true;var server=mc.getSingleplayerServer();var uuid=mc.player.getUUID();
            server.execute(()->{
                var level=server.overworld();BlockPos home=new BlockPos(1,-58,8);
                var anchor=(br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)level.getBlockEntity(home);anchor.setDimensions(11, 11);
                var player=server.getPlayerList().getPlayer(uuid);
                var destination=new BlockPos(4,-58,8);
                br.com.residenciasaldeoes.block.ResidenceChestBinding.begin(player,anchor);
                br.com.kraftcity.test.ForgeFixtures.rightClickBlock(player, net.minecraft.world.InteractionHand.MAIN_HAND, destination, new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(destination),Direction.UP,destination,false));
                var bound=br.com.residenciasaldeoes.block.ResidenceChestBinding.target(level,anchor);
                if(bound==null||!bound.pos().equals(destination))throw new IllegalStateException("Client courier destination was not manually bound");
                System.out.println("RESIDENCE_BOUND_CHEST_CLIENT_PASSED");
                courierApproaches(level,true);
                var courier=net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                courier.snapTo(1.5,-58,10.5,0F,0F);courier.setAge(0);level.addFreshEntity(courier);
                var data=br.com.residenciasaldeoes.data.ResidenceData.get(level);
                var linked=data.link(level,home,courier);
                if(!"ok".equals(linked))throw new IllegalStateException("Could not register the visual courier: "+linked);
                long payment=data.nextProductionDawnEventId();anchor.recordDailyProduction(payment,17);
                data.queueCollection(data.home(level,home),payment,level.getGameTime());
            });
        }
        if(mc.level.getBlockEntity(new BlockPos(4,-58,8)) instanceof br.com.residenciasaldeoes.block.EmeraldChestBlockEntity delivery){
            // The configured trip limit is 15, so a 17-fragment collection is
            // intentionally delivered in two physical trips. Validate total
            // conservation only after the anchor and courier have both finished.
            if(courierStarted&&!graphicalDeliveryVerified&&clientTicks-lastCourierIntegrityCheckTick>=10){
                lastCourierIntegrityCheckTick=clientTicks;
                var server=mc.getSingleplayerServer();
                server.execute(()->{
                    var level=server.overworld();BlockPos anchorPos=new BlockPos(1,-58,8),chestPos=new BlockPos(4,-58,8);
                    if(!(level.getBlockEntity(anchorPos) instanceof br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity anchor)
                            ||!(level.getBlockEntity(chestPos) instanceof br.com.residenciasaldeoes.block.EmeraldChestBlockEntity chest))return;
                    int deposited=chest.accumulated()+chest.getItem(0).getCount();
                    var home=br.com.residenciasaldeoes.data.ResidenceData.get(level).home(level,anchorPos);
                    boolean courierInFlight=false;
                    String route="";
                    for(var id:home.residents)if(level.getEntity(id) instanceof net.minecraft.world.entity.npc.villager.Villager resident){
                        var data=resident.getPersistentData();
                        courierInFlight|=data.contains("residenciasaldeoes_emerald_transfer");
                        var job=data.getCompoundOrEmpty("residenciasaldeoes_emerald_transfer");
                        route+=" resident="+resident.position()+" stage="+(job.isEmpty()?"idle":job.getIntOr("stage", 0))
                            +" destination="+resident.getNavigation().getTargetPos();
                    }
                    courierState="chest="+deposited+" anchor="+anchor.countItem(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get())
                        +" pending="+anchor.getPendingFragments()+route;
                    if(!courierInFlight&&anchor.isEmpty()&&anchor.getPendingFragments()==0){
                        long loose=level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                                net.minecraft.world.phys.AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(anchorPos)).inflate(48.0D),item->item.getItem().is(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get()))
                                .stream().mapToLong(item->item.getItem().getCount()).sum();
                        if(deposited!=17||loose!=0L)throw new IllegalStateException(
                                "Graphical courier delivery lost/duplicated fragments: expected chest=17 loose=0, got chest="+deposited+" loose="+loose);
                        graphicalDeliveryVerified=true;
                        System.out.println("COURIER_GRAPHICAL_DEPOSIT_PASSED fragments="+deposited);
                    }
                });
            }
            if(graphicalDeliveryVerified&&!depositCaptured&&mc.screen==null){
                depositCaptured=true;
                Screenshot.grab(new File("../build"),"visual-courier-deposit.png",mc.getMainRenderTarget(), 1, message->{});
                var server=mc.getSingleplayerServer();var uuid=mc.player.getUUID();
                server.execute(()->{
                    var level=server.overworld();var pos=new BlockPos(4,-58,8);
                    var player=server.getPlayerList().getPlayer(uuid);
                    player.teleportTo(level,4.5,-58,11.5, java.util.Set.of(),180F,18F, true);
                    br.com.kraftcity.test.ForgeFixtures.useBlock(level.getBlockState(pos),level,pos,player,
                            net.minecraft.world.InteractionHand.MAIN_HAND,new net.minecraft.world.phys.BlockHitResult(
                                    net.minecraft.world.phys.Vec3.atCenterOf(pos),Direction.UP,pos,false));
                });
            }
            if(depositCaptured&&!converterMenuChecked&&mc.screen instanceof br.com.residenciasaldeoes.client.EmeraldConverterScreen screen
                    &&screen.getMenu().accumulated()==17&&++converterMenuTicks>=4){
                converterMenuChecked=true;
                Screenshot.grab(new File("../build"),"visual-emerald-converter-menu.png",mc.getMainRenderTarget(),1,message->{});
                System.out.println("CONVERTER_GUI_PROGRESS_PASSED");
                var server=mc.getSingleplayerServer();var uuid=mc.player.getUUID();
                server.execute(()->server.getPlayerList().getPlayer(uuid).closeContainer());
            }
            if(converterMenuChecked&&!closedCaptured&&mc.screen==null){
                closedCaptured=true;
                Screenshot.grab(new File("../build"),"visual-courier-closed.png",mc.getMainRenderTarget(), 1, message->{});
                var server=mc.getSingleplayerServer();
                server.execute(()->courierApproaches(server.overworld(),false));
            }
        }
        // Keep the scene in view until both physical trips and the menu synchronization complete.
        if(ticks==250&&!closedCaptured){
            ticks--;if(++courierWaitTicks>1200)throw new IllegalStateException("Courier scene timed out: deposit="+depositCaptured+" conserved="+graphicalDeliveryVerified+" menu="+converterMenuChecked+" closed="+closedCaptured+" "+courierState);
            return;
        }
        if(ticks==250){
            Screenshot.grab(new File("../build"),"visual-chests.png",mc.getMainRenderTarget(),1,message->{});
            var server=mc.getSingleplayerServer();var uuid=mc.player.getUUID();
            server.execute(()->server.getPlayerList().getPlayer(uuid).teleportTo(server.overworld(),2.6,-57.5,11.3,
                    java.util.Set.of(),158F,43F,true));
        }
        if(ticks==265)Screenshot.grab(new File("../build"),"visual-residential-block.png",mc.getMainRenderTarget(),1,message->{});
        if(ticks==270){
            var server=mc.getSingleplayerServer();var uuid=mc.player.getUUID();
            server.execute(()->server.getPlayerList().getPlayer(uuid).teleportTo(server.overworld(),14,-56,18.5, java.util.Set.of(),180F,22F, true));
        }
        if(ticks==340)Screenshot.grab(new File("../build"),"visual-doors.png",mc.getMainRenderTarget(), 1, message->{});
        if(ticks==345){
            VisualTestInput.setHudHidden(mc, true);
            var server=mc.getSingleplayerServer();var uuid=mc.player.getUUID();
            server.execute(()->{
                var level=server.overworld();BlockPos pos=new BlockPos(10,-58,8);
                var state=ResidenciasDosAldeoes.REINFORCED_DOOR.get().defaultBlockState().setValue(DoorBlock.FACING,Direction.SOUTH);
                level.setBlock(pos,state,3);level.setBlock(pos.above(),state.setValue(DoorBlock.HALF,DoubleBlockHalf.UPPER),3);
                server.getPlayerList().getPlayer(uuid).teleportTo(level,10.5,-58,12, java.util.Set.of(),180F,9F, true);
            });
        }
        if(ticks==395)Screenshot.grab(new File("../build"),"visual-reference-door.png",mc.getMainRenderTarget(), 1, message->{});
        if(ticks==400){
            var server=mc.getSingleplayerServer();var uuid=mc.player.getUUID();
            server.execute(()->server.getPlayerList().getPlayer(uuid).teleportTo(server.overworld(),6.8,-56.3,11.2, java.util.Set.of(),140F,46F, true));
        }
        if(ticks==450)Screenshot.grab(new File("../build"),"visual-emerald-converter-block.png",mc.getMainRenderTarget(), 1, message->{});
        if(ticks==460){
            VisualTestInput.setHudHidden(mc, false);
            var server=mc.getSingleplayerServer();var uuid=mc.player.getUUID();
            server.execute(()->{
                var level=server.overworld();var player=server.getPlayerList().getPlayer(uuid);
                // Isolate alpha captures from mobs left by earlier visual checks.
                level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class,
                        new net.minecraft.world.phys.AABB(-2,-64,0,13,-44,14))
                        .forEach(net.minecraft.world.entity.Entity::discard);
                level.setWeatherParameters(6000,0,false,false);
                BlockPos pos=new BlockPos(1,-58,8);
                player.teleportTo(level,1.5,-58,10.5, java.util.Set.of(),180F,20F, true);
                var anchor=(br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)level.getBlockEntity(pos);
                for(int i=0;i<anchor.getContainerSize();i++)anchor.setOutputItem(i,new net.minecraft.world.item.ItemStack(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get(),i+1));
                anchor.setDimensions(11, 11);
                var villager=net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                villager.snapTo(2.5,-58,8.5,0F,0F);villager.setAge(0);level.addFreshEntity(villager);
                var data=br.com.residenciasaldeoes.data.ResidenceData.get(level);
                data.link(level,pos,villager);
                // These ten stacks belong to a future collection. The earlier scene
                // already verifies physical delivery while this scene verifies persistence.
                data.queueCollection(data.home(level,pos),data.nextProductionDawnEventId(),level.getGameTime()+24_000L);
                br.com.kraftcity.test.ForgeFixtures.useBlock(level.getBlockState(pos), level, pos, player, net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos),Direction.UP,pos,false));
            });
        }
        if(ticks==493){
            if(!(mc.screen instanceof br.com.residenciasaldeoes.client.AnchorScreen)||mc.player.containerMenu.slots.size()!=10)
                throw new IllegalStateException("Anchor screen with ten slots did not open");
            Screenshot.grab(new File("../build"),"visual-anchor-slots.png",mc.getMainRenderTarget(), 1, message->{});
        }
        if(ticks>=500&&ticks<=529){
            if(GuiRefinementCheck.waitingForFrame()){
                ticks--;
                return;
            }
            GuiRefinementCheck.appearance(mc,ticks);
        }
        if(ticks==530){
            mc.player.closeContainer();
            var server=mc.getSingleplayerServer();var uuid=mc.player.getUUID();
            server.execute(()->{
                var level=server.overworld();var player=server.getPlayerList().getPlayer(uuid);
                // High-contrast wall behind the resident makes partial alpha visible in the capture.
                for(int x=0;x<=10;x++)for(int y=-58;y<=-53;y++){
                    var block=((x+y)&1)==0?br.com.kraftcity.test.ForgeFixtures.concrete(net.minecraft.world.item.DyeColor.RED):br.com.kraftcity.test.ForgeFixtures.concrete(net.minecraft.world.item.DyeColor.BLUE);
                    level.setBlock(new BlockPos(x,y,3),block.defaultBlockState(),3);
                }
                var resident=net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                if(resident==null)throw new IllegalStateException("Could not create Steve opacity visual test resident");
                resident.setNoAi(true);resident.setInvulnerable(true);resident.snapTo(5.5,-58,5.5,0F,0F);level.addFreshEntity(resident);
                var data=br.com.residenciasaldeoes.data.ResidenceData.get(level);BlockPos home=new BlockPos(1,-58,8);
                if(!"ok".equals(data.link(level,home,resident)))throw new IllegalStateException("Could not register Steve opacity visual test resident");
                data.setResidentOpacity(resident.getUUID(),50);
                data.setResidentModel(resident.getUUID(),br.com.residenciasaldeoes.data.ResidentModelType.STEVE);
                opacityVillagerEntityId=resident.getId();
                br.com.residenciasaldeoes.network.ModNetwork.sendOpacity(player,resident.getUUID(),50);
                br.com.residenciasaldeoes.network.ModNetwork.sendResidentModel(player,resident.getUUID(),br.com.residenciasaldeoes.data.ResidentModelType.STEVE);
                player.teleportTo(level,5.5,-57,10.5, java.util.Set.of(),180F,15F, true);
            });
        }
        if(ticks==545){
            var server=mc.getSingleplayerServer();var uuid=mc.player.getUUID();
            server.execute(()->{
                var level=server.overworld();BlockPos home=new BlockPos(1,-58,8);
                var data=br.com.residenciasaldeoes.data.ResidenceData.get(level);
                var anchor=(br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)level.getBlockEntity(home);
                if(!anchor.setSize(15))throw new IllegalStateException("Could not size the multi-resident opacity scene");
                int[] positions={2,4,7,9};int[] ids=new int[MULTI_OPACITY_PERCENTAGES.length];
                for(int i=0;i<MULTI_OPACITY_PERCENTAGES.length;i++){
                    var resident=net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                    if(resident==null)throw new IllegalStateException("Could not create multi-resident Steve opacity fixture "+i);
                    resident.setNoAi(true);resident.setInvulnerable(true);resident.snapTo(positions[i]+.5,-58,5.5,0F,0F);level.addFreshEntity(resident);
                    if(!"ok".equals(data.link(level,home,resident)))throw new IllegalStateException("Could not register multi-resident opacity fixture "+i);
                    int opacity=MULTI_OPACITY_PERCENTAGES[i];data.setResidentOpacity(resident.getUUID(),opacity);
                    data.setResidentModel(resident.getUUID(),br.com.residenciasaldeoes.data.ResidentModelType.STEVE);ids[i]=resident.getId();
                    br.com.residenciasaldeoes.network.ModNetwork.sendOpacity(server.getPlayerList().getPlayer(uuid),resident.getUUID(),opacity);
                    br.com.residenciasaldeoes.network.ModNetwork.sendResidentModel(server.getPlayerList().getPlayer(uuid),resident.getUUID(),br.com.residenciasaldeoes.data.ResidentModelType.STEVE);
                }
                multiOpacityVillagerIds=ids;
            });
        }
        if(ticks==555&&multiOpacityVillagerIds.length==MULTI_OPACITY_PERCENTAGES.length){
            for(int i=0;i<multiOpacityVillagerIds.length;i++){
                var entity=mc.level.getEntity(multiOpacityVillagerIds[i]);
                if(!(entity instanceof net.minecraft.world.entity.npc.villager.Villager resident)
                        ||!br.com.residenciasaldeoes.client.ResidentAppearanceModels.usesSteve(resident)
                        ||br.com.residenciasaldeoes.client.ResidentOpacity.get(resident.getUUID())!=MULTI_OPACITY_PERCENTAGES[i])
                    throw new IllegalStateException("Per-resident Steve opacity was not synchronized for slot "+i);
            }
            System.out.println("STEVE_MULTI_RESIDENT_OPACITY_SYNC_PASSED values=0,25,75,100");
        }
        if(ticks==560&&opacityVillagerEntityId>=0){
            var entity=mc.level.getEntity(opacityVillagerEntityId);
            if(!(entity instanceof net.minecraft.world.entity.npc.villager.Villager resident)
                    ||!br.com.residenciasaldeoes.client.ResidentAppearanceModels.usesSteve(resident)
                    ||br.com.residenciasaldeoes.client.ResidentOpacity.get(resident.getUUID())!=50)
                throw new IllegalStateException("Steve 50% opacity/model data was not synchronized to the client renderer");
            opacityScenePrepared=true;
        }
        if(opacityScenePrepared){
            var resident=(net.minecraft.world.entity.npc.villager.Villager)mc.level.getEntity(opacityVillagerEntityId);
            for(int i=0;i<OPACITY_PERCENTAGES.length;i++){
                int setTick=560+i*3,captureTick=setTick+2;
                if(ticks==setTick)br.com.residenciasaldeoes.client.ResidentOpacity.set(resident.getUUID(),OPACITY_PERCENTAGES[i]);
                if(ticks==captureTick){
                    String name="visual-steve-opacity-"+OPACITY_PERCENTAGES[i]+".png";
                    Screenshot.grab(new File("../build"),name,mc.getMainRenderTarget(), 1, message->{});
                    if(i==3)System.out.println("STEVE_WORLD_OPACITY_50_PASSED");
                    if(i==OPACITY_PERCENTAGES.length-1){System.out.println("STEVE_WORLD_OPACITY_PERCENTAGES_PASSED");opacitySceneCaptured=true;}
                }
            }
        }
        if(ticks==585){
            if(multiOpacityVillagerIds.length!=MULTI_OPACITY_PERCENTAGES.length)throw new IllegalStateException("Multi-resident opacity scene was not created");
            Screenshot.grab(new File("../build"),"visual-steve-opacity-multiple.png",mc.getMainRenderTarget(), 1, message->{});
            multiOpacityCaptured=true;System.out.println("STEVE_MULTI_RESIDENT_OPACITY_CAPTURED");
        }
        if(ticks==590){if(!depositCaptured||!converterMenuChecked||!closedCaptured||!opacitySceneCaptured||!multiOpacityCaptured)throw new IllegalStateException("Courier/client opening or Steve opacity checks incomplete");}
        if(ticks>=590)br.com.kraftcity.test.FoundationVisualCheck.tick(mc,ticks);
    }

    private static void openFixture(Minecraft mc, TitleScreen title) {
        var worlds = mc.createWorldOpenFlows();
        String fixture = Boolean.getBoolean("kraftcity.militaryCombatPoses") ? "military-combat-visual"
                : Boolean.getBoolean("kraftcity.workerLocatorVisual") ? "worker-locator-visual" : "visual-check";
        if (Boolean.getBoolean("kraftcity.professionalSkinsVisual")) fixture = "professional-outfits-visual";
        if (Boolean.getBoolean("kraftcity.jadeFullness")) fixture = "jade-fullness-visual";
        if (!System.getProperty("kraftcity.emeraldArchitecture", "").isEmpty()) fixture = "emerald-architecture-visual";
        if (Boolean.getBoolean("residencias.visualRestore")) {
            worlds.openWorld(fixture, () -> mc.setScreen(title));
            return;
        }
        var settings = new net.minecraft.world.level.LevelSettings("KraftCity Visual Test",
            net.minecraft.world.level.GameType.CREATIVE, false, net.minecraft.world.Difficulty.NORMAL,
            true, new net.minecraft.world.level.gamerules.GameRules(net.minecraft.world.flag.FeatureFlags.DEFAULT_FLAGS),
            net.minecraft.world.level.WorldDataConfiguration.DEFAULT);
        var options = new net.minecraft.world.level.levelgen.WorldOptions(0, false, false);
        // Visual scenes use coordinates relative to the standard flat grass layer at Y=-61.
        worlds.createFreshLevel(fixture, settings, options, registries -> registries
            .lookupOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET)
            .getOrThrow(net.minecraft.world.level.levelgen.presets.WorldPresets.FLAT)
            .value().createWorldDimensions(), title);
    }
}
