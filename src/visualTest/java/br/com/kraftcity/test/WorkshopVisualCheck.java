package br.com.kraftcity.test;

import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.WorkBlock;
import br.com.kraftcity.employment.WorkBlockEntity;
import br.com.kraftcity.employment.WorkMenu;
import br.com.kraftcity.employment.WorkModule;
import br.com.kraftcity.industry.FishermanWork;
import br.com.kraftcity.workforce.WorkforceData;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;

public final class WorkshopVisualCheck {
    private static final BlockPos MINER=new BlockPos(201,-55,-120);
    private static final BlockPos FISHER=MINER.east(26);
    private static final BlockPos FACE=MINER.east(4).above(2);
    private static final BlockPos HOME=MINER.west(3);
    private static UUID fisher;
    private static int phase,age;
    private static volatile boolean cut,biting,caught,milestoneCaught;

    static boolean tick(Minecraft mc) {
        age++;
        switch(phase){
            case 0 -> {
                server(mc,WorkshopVisualCheck::setupMiner);
                next();
            }
            case 1 -> {
                if(!(mc.player.containerMenu instanceof WorkMenu menu)||menu.snapshot==null)break;
                require(menu.profession==Profession.MINER&&menu.slots.size()==59,"Miner menu layout");
                var sizes=mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .filter(button->button.getMessage().getString().contains("×")).toList();
                require(sizes.stream().map(button->button.getMessage().getString().replace("› ","")).toList()
                        .equals(List.of("3×3×3","5×5×5","7×7×7","9×9×9","11×11×11")),"Five mine sizes");
                require(sizes.get(0).active&&sizes.stream().skip(1).noneMatch(button->button.active),"Lv1 section locks");
                if(IndustryVisualCheck.captureReady("visual-industry-miner.png")){
                    mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                            .filter(button->button.getMessage().getString().equals("Iniciar Mineração")).findFirst().orElseThrow().onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
                    next();
                }
            }
            case 2 -> {
                if(mc.screen!=null)break;
                server(mc,player->{
                    var level=player.level();
                    var hit=new BlockHitResult(Vec3.atCenterOf(FACE).add(-.5,0,0),Direction.WEST,FACE,false);
                    require(br.com.kraftcity.test.ForgeFixtures.rightClickBlock(player, InteractionHand.MAIN_HAND, FACE, hit)
                            &&station(level,MINER).industry.getCompoundOrEmpty("mining_task").getStringOr("direction", "").equals("east"),
                            "World click does not create the correct direction");
                });
                next();
            }
            case 3 -> {
                if(age%10==0)server(mc,player->{
                    var level=player.level();
                    var mine=station(level,MINER);
                    if(!level.isEmptyBlock(FACE)||!level.isEmptyBlock(FACE.east())||mine.countItem(Items.COBBLESTONE)!=18
                            ||mine.industry.getListOrEmpty("mining_light_pending").size()!=2)return;
                    mine.industry.putBoolean("visual_miner_face",true);
                    mine.setChanged();
                    if(!cut)System.out.println("MINER_CONTINUOUS_CUT_WITHOUT_TORCHES_PASSED");
                    cut=true;
                });
                if(cut&&IndustryVisualCheck.captureReady("visual-miner-tunnel.png")){
                    server(mc,WorkshopVisualCheck::setupFisher);
                    next();
                }
            }
            case 4 -> {
                if(age<60)break;
                var worker=mc.level.getEntitiesOfClass(Villager.class,net.minecraft.world.phys.AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(FISHER)).inflate(6),
                        villager->villager.getUUID().equals(fisher)).stream().findAny().orElse(null);
                if(worker==null||!br.com.kraftcity.industry.client.FishingLines.casting(worker))break;
                var sprite = ToolVisualCheck.particle(mc, worker, worker.getMainHandItem());
                require(sprite.contents().name().getPath().equals("item/fishing_rod_cast"),
                    "The cast displayed the stowed line and hook sprite");
                if(IndustryVisualCheck.captureReady("visual-fisherman-line.png")){
                    System.out.println("FISHERMAN_CAST_MODEL_WITHOUT_STOWED_HOOK_PASSED");
                    server(mc,player->{
                        require(player.distanceToSqr(Vec3.atCenterOf(FISHER))<64,
                                "Fishing visual camera is outside menu range: "+player.position());
                        WorkBlock.open(player,station(player.level(),FISHER));
                        require(player.containerMenu instanceof WorkMenu, "Fishing menu did not open on server");
                    });
                    next();
                }
            }
            case 5 -> {
                if(!(mc.player.containerMenu instanceof WorkMenu menu)||menu.snapshot==null)break;
                require(menu.profession==Profession.FISHERMAN&&menu.snapshot.duration()==6000
                        &&menu.snapshot.elapsed()>0&&menu.snapshot.elapsed()<menu.snapshot.duration(),"Synchronized fishing bar");
                if(IndustryVisualCheck.captureReady("visual-fisherman-progress.png")){
                    mc.player.closeContainer();
                    server(mc,player->{
                        var station=station(player.level(),FISHER);
                        station.industry.putInt("fish_elapsed",FishermanWork.biteStart(FishermanWork.duration(1))-20);
                        station.setChanged();
                    });
                    next();
                }
            }
            case 6 -> {
                if(age%4==0)server(mc,player->{
                    var level=player.level();
                    var station=station(level,FISHER);
                    int elapsed=station.industry.getIntOr("fish_elapsed", 0);
                    int duration=FishermanWork.duration(1);
                    biting|=FishermanWork.biting(elapsed,duration);
                    var progress=WorkforceData.get(level).progress(fisher,Profession.FISHERMAN.id());
                    int fish=station.countItem(Items.COD)+station.countItem(Items.SALMON)
                            +station.countItem(Items.TROPICAL_FISH)+station.countItem(Items.PUFFERFISH);
                    caught=progress.xp()==1&&fish==1&&station.getItem(EmploymentData.TOOL).getDamageValue()==1
                            &&elapsed<duration-60;
                });
                if(biting&&IndustryVisualCheck.captureReady("visual-fisherman-bite.png")&&caught){
                    server(mc,player->WorkBlock.open(player,station(player.level(),FISHER)));
                    next();
                }
            }
            case 7 -> {
                if(!(mc.player.containerMenu instanceof WorkMenu menu)||menu.snapshot==null||mc.screen==null)break;
                require(menu.snapshot.xp()==1&&menu.snapshot.level()==1,"The real catch did not sync to the fishermen's panel");
                if(IndustryVisualCheck.captureReady("visual-fisherman-capture-progress.png")){
                    button(mc,"›").onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
                    require(button(mc,"Aumentar Nível").active,"Manual payment is unavailable before the fishing goal");
                    server(mc,player->{
                        var level=player.level();
                        WorkforceData.get(level).setProgress(fisher,Profession.FISHERMAN.id(),1,24);
                        var post=station(level,FISHER);
                        post.industry.putInt("fish_elapsed",FishermanWork.duration(1)-25);
                        post.setChanged();
                    });
                    next();
                }
            }
            case 8 -> {
                if(!milestoneCaught&&age%4==0)server(mc,player->{
                    var level=player.level();
                    var progress=WorkforceData.get(level).progress(fisher,Profession.FISHERMAN.id());
                    if(progress.xp()<25)return;
                    var post=station(level,FISHER);
                    int fish=post.countItem(Items.COD)+post.countItem(Items.SALMON)
                            +post.countItem(Items.TROPICAL_FISH)+post.countItem(Items.PUFFERFISH);
                    int wear=post.getItem(EmploymentData.TOOL).getDamageValue();
                    // Both catches are charged at Lv1, where each consumes six quarter-units.
                    require(progress.xp()==25&&progress.level()==2&&fish==2
                            &&wear==3,"Unexpected milestone catch: "+progress+", fish="+fish+", rod wear="+wear);
                    milestoneCaught=true;
                });
                if(!milestoneCaught||!(mc.player.containerMenu instanceof WorkMenu menu)
                        ||menu.snapshot==null||menu.snapshot.xp()!=25||menu.snapshot.level()!=2)break;
                require(button(mc,"Aumentar Nível").active,"Manual payment became unavailable after an earned level");
                if(IndustryVisualCheck.captureReady("visual-fisherman-automatic-promotion.png")){
                    mc.player.closeContainer();
                    System.out.println("FISHERMAN_25TH_CATCH_AND_INDEPENDENT_PAYMENT_GRAPHICAL_PASSED");
                    System.out.println("MINER_FISHERMAN_GRAPHICAL_PASSED");
                    next();
                }
            }
            case 9 -> {
                // Registration supervises each acknowledged UI step with its own stall limit.
                return RegistrationVisualCheck.tick(mc);
            }
            default -> {return true;}
        }
        require(age<430,"Workshop visual phase "+phase+" timed out");
        return false;
    }

    private static void next(){phase++;age=0;}

    private static Button button(Minecraft mc,String label){
        return mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(button->button.getMessage().getString().equals(label)).findFirst().orElseThrow();
    }

    private static EmploymentData.Station station(ServerLevel level,BlockPos pos){
        return ((WorkBlockEntity)level.getBlockEntity(pos)).station();
    }

    private static void setupMiner(ServerPlayer player){
        var level=player.level();
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1200);
        level.setWeatherParameters(10000,0,false,false);
        player.teleportTo(level,MINER.getX()+.5,MINER.getY()+1,MINER.getZ()+2.5, java.util.Set.of(),225,18, true);
        for(var pos:BlockPos.betweenClosed(MINER.offset(-4,0,-3),MINER.offset(16,0,4)))
            level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(HOME,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        ((ResidentialAnchorBlockEntity)level.getBlockEntity(HOME)).setDimensions(9, 9);
        hire(player,Profession.MINER,MINER,MINER.south().above());
        var station=station(level,MINER);
        station.setItem(EmploymentData.TOOL,new ItemStack(Items.IRON_PICKAXE));
        for(var pos:BlockPos.betweenClosed(FACE.offset(0,-1,-1),FACE.offset(1,1,1)))
            level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(FACE.east(9).north(2),Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(FACE.east(9).south(2),Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(FACE.east(10).below().north(),Blocks.BEDROCK.defaultBlockState());
        WorkBlock.open(player,station);
    }

    private static void setupFisher(ServerPlayer player){
        var level=player.level();
        var water=FISHER.below(2);
        for(var pos:BlockPos.betweenClosed(water.offset(-2,-1,-2),water.offset(2,1,2)))
            level.setBlockAndUpdate(pos,Blocks.WATER.defaultBlockState());
        // Keep the camera on solid ground within reach of the menu across render and server ticks.
        var cameraFloor=FISHER.offset(3,1,-4);
        level.setBlockAndUpdate(cameraFloor,Blocks.STONE.defaultBlockState());
        player.teleportTo(level,cameraFloor.getX()+.5,cameraFloor.getY()+1,cameraFloor.getZ()+.5, java.util.Set.of(),42,25, true);
        var worker=hire(player,Profession.FISHERMAN,FISHER,FISHER.above());
        fisher=worker.getUUID();
        var station=station(level,FISHER);
        station.setItem(EmploymentData.TOOL,new ItemStack(Items.FISHING_ROD));
        station.industry.putInt("fish_elapsed",1500);
        station.setChanged();
    }

    private static Villager hire(ServerPlayer player,Profession job,BlockPos station,BlockPos feet){
        var level=player.level();
        level.setBlockAndUpdate(station,WorkModule.PROFESSIONAL.get(job).get().defaultBlockState());
        var worker=net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        worker.setPos(Vec3.atBottomCenterOf(feet));
        worker.setAge(0);
        worker.setInvulnerable(true);
        level.addFreshEntity(worker);
        require(ResidenceData.get(level).link(level,HOME,worker).equals("ok"),"Workshop visual residence");
        var post=station(level,station);
        post.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,64));
        require(Employment.hire(player,post,worker.getUUID(),job).equals("ok"),"Workshop visual hire "+job);
        WorkforceData.get(level).setProgress(worker.getUUID(),job.id(),1,0);
        return worker;
    }

    static void verifyRestore(ServerLevel level){
        var mine=station(level,MINER);
        var fish=station(level,FISHER);
        require(mine.industry.getBooleanOr("visual_miner_face", false)&&mine.countItem(Items.COBBLESTONE)==18
                &&mine.getItem(EmploymentData.TOOL).is(Items.IRON_PICKAXE),"Mined stock was not saved");
        var mineProgress=WorkforceData.get(level).progress(mine.worker,Profession.MINER.id());
        require(mineProgress.level()==1&&mineProgress.xp()==18,"Completed mining count or paid level changed on restart");
        System.out.println("MINER_BLOCK_COUNT_WORLD_RESTART_PASSED");
        var pending=mine.industry.getListOrEmpty("mining_light_pending");
        var actual=new java.util.HashSet<BlockPos>();
        for(int index=0;index<pending.size();index++)actual.add(BlockPos.of(pending.getCompoundOrEmpty(index).getLongOr("position", 0L)));
        require(pending.size()==2&&actual.equals(java.util.Set.of(FACE.east(9).north(),FACE.east(9).south())),
                "The unlit pair did not survive the client restart");
        System.out.println("MINER_PENDING_LIGHTS_WORLD_RESTART_PASSED");
        var fishingProgress=WorkforceData.get(level).progress(fish.worker,Profession.FISHERMAN.id());
        require(fish.getItem(EmploymentData.TOOL).is(Items.FISHING_ROD)
                &&fishingProgress.level()>=2&&fishingProgress.xp()>=25,
                "Fishing experience or the earned level was not saved");
        System.out.println("MINER_FISHERMAN_WORLD_RESTART_PASSED");
        RegistrationVisualCheck.restore(level);
    }

    private static void server(Minecraft mc,java.util.function.Consumer<ServerPlayer> action){
        var server=mc.getSingleplayerServer();
        var id=mc.player.getUUID();
        server.execute(()->action.accept(server.getPlayerList().getPlayer(id)));
    }

    private static void require(boolean condition,String message){
        if(!condition)throw new IllegalStateException(message);
    }

    private WorkshopVisualCheck(){}
}
