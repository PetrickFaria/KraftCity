package br.com.kraftcity.test;

import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.WorkBlock;
import br.com.kraftcity.employment.WorkBlockEntity;
import br.com.kraftcity.employment.WorkMenu;
import br.com.kraftcity.employment.WorkModule;
import br.com.kraftcity.employment.client.WorkScreen;
import br.com.kraftcity.industry.IndustrialRules;
import br.com.kraftcity.industry.IndustrialWork;
import br.com.kraftcity.logistics.DiscardBinding;
import br.com.kraftcity.logistics.DiscardChests;
import br.com.kraftcity.military.SoldierMenu;
import br.com.kraftcity.military.client.SoldierScreen;
import br.com.kraftcity.military.client.CreatureBlacklistScreen;
import br.com.kraftcity.industry.WolfTrainerWork;
import br.com.kraftcity.military.Military;
import br.com.kraftcity.workforce.WorkforceData;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class DiscardBindingVisualCheck {
    private static final List<Profession> JOBS = List.of(Profession.BUTCHER, Profession.SHEPHERD,
            Profession.FISHERMAN, Profession.BREEDER, Profession.BEEKEEPER, Profession.LUMBERJACK,
            Profession.COLLECTOR, Profession.WOLF_TRAINER, Profession.MINER, Profession.SOLDIER);
    private static int job;
    private static int phase;
    private static int waited;
    private static int areaStep, blacklistStep, lidStep, openingSounds, closingSounds;
    private static boolean observedOpen;
    private static boolean soldierRebinding, setupPreloaded;
    private static final int CANCEL_CASES=6;
    private static int cancelTarget;
    private static BlockPos alternateBox(int index) { return post(index).north().east(); }
    private static volatile boolean serverReady, trackingWorkerChunk;
    private static volatile BlockPos selectedChest;
    private static volatile RuntimeException failure;

    private static BlockPos post(int job) {
        return new BlockPos(480+8*(job%4), -58, 80+12*(job/4));
    }

    private static EmploymentData.Station station(ServerLevel level, int index) {
        return ((WorkBlockEntity)level.getBlockEntity(post(index))).station();
    }

    private static BlockPos box(int index) {
        return post(index).south().east();
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    private static void setup(ServerPlayer player,int index) {
        var level=player.level();
        var pos=post(index);
        var profession=JOBS.get(index);
        br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 13001);
        for(var floor:BlockPos.betweenClosed(pos.offset(-4,-1,-4),pos.offset(4,-1,4)))
            level.setBlock(floor,Blocks.STONE.defaultBlockState(),3);
        player.teleportTo(level,pos.getX()+.5,pos.getY(),pos.getZ()+2.5, java.util.Set.of(),180,20, true);
        var home=pos.west(3).below();
        level.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState(),3);
        ((ResidentialAnchorBlockEntity)level.getBlockEntity(home)).setDimensions(9, 9);
        var worker=net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        worker.setAge(0);
        worker.setNoAi(true);
        worker.setPos(Vec3.atBottomCenterOf(pos.south()));
        level.addFreshEntity(worker);
        check(ResidenceData.get(level).link(level,home,worker).equals("ok"),"Discard test residence "+profession);
        var block=profession==Profession.SOLDIER ? WorkModule.MILITARY.get() : WorkModule.INDUSTRIAL.get();
        level.setBlock(pos,block.defaultBlockState(),3);
        var station=station(level,index);
        station.setItem(EmploymentData.PAYMENT,new ItemStack(Items.EMERALD,64));
        String result=Employment.hire(player,station,worker.getUUID(),profession);
        check(result.equals("ok"),"Discard test hiring "+profession+" result="+result
                +" tracked="+(level.getEntity(worker.getUUID())==worker));
        if(checkArea(profession))WorkforceData.get(level).setProgress(worker.getUUID(),profession.id(),5,0);
        station.setItem(0,new ItemStack(Items.BRICKS,7));
        level.setBlock(alternateBox(index),Blocks.BARREL.defaultBlockState(),3);
        if(index==1)level.setBlock(pos.south(2).west(),Blocks.STONE.defaultBlockState(),3);
        var target=box(index);
        if(profession==Profession.LUMBERJACK) {
            var chest=Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING,Direction.NORTH);
            level.setBlock(target,chest.setValue(ChestBlock.TYPE,ChestType.LEFT),3);
            level.setBlock(target.east(),chest.setValue(ChestBlock.TYPE,ChestType.RIGHT),3);
        } else level.setBlock(target,Blocks.BARREL.defaultBlockState(),3);
        var container=DiscardChests.at(level,target);
        check(container!=null,"Missing discard test container");
        if(full(index)) {
            for(int slot=0;slot<container.getContainerSize();slot++)container.setItem(slot,new ItemStack(Items.DIAMOND,64));
        } else if(index!=1)container.setItem(0,new ItemStack(Items.DIAMOND,13));
        WorkBlock.open(player,station);
    }

    private static Button button(Minecraft mc,String label) {
        if(mc.screen==null)return null;
        for(var child:mc.screen.children())
            if(child instanceof Button button&&button.getMessage().getString().equals(label))return button;
        return null;
    }

    private static Button discardButton(Minecraft mc,String label) {
        if(mc.screen instanceof WorkScreen work) {
            var menu=work.getMenu();
            if(menu!=mc.player.containerMenu||!menu.pos.equals(post(job))||menu.snapshot==null)return null;
        } else if(mc.screen instanceof SoldierScreen screen) {
            var menu=screen.getMenu();
            if(menu!=mc.player.containerMenu||!menu.pos.equals(post(job))||menu.state==null)return null;
        } else return null;
        var navigation=button(mc,"›");
        boolean settingsNeeded=mc.screen instanceof SoldierScreen
                ||mc.player.containerMenu instanceof WorkMenu menu
                    &&((menu.fieldLayout&&!menu.herdLayout)||menu.profession==Profession.MINER||menu.profession==Profession.FISHERMAN)
                    &&!menu.settingsPage;
        if(settingsNeeded&&navigation!=null)navigation.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
        return button(mc,label);
    }

    private static boolean checkArea(Profession profession) {
        return profession==Profession.LUMBERJACK||profession==Profession.WOLF_TRAINER;
    }

    private static int expectedWidth(Profession profession) {
        return profession==Profession.LUMBERJACK?35:7;
    }

    private static boolean verifyAreaControls(Minecraft mc,Profession profession) {
        if(!(mc.screen instanceof WorkScreen work))return false;
        var menu=work.getMenu();
        if(menu!=mc.player.containerMenu||!menu.pos.equals(post(job))||menu.snapshot==null)return false;
        boolean lumberjack=profession==Profession.LUMBERJACK;
        int width=expectedWidth(profession);
        if(areaStep==0){
            check(menu.snapshot.level()==5&&menu.snapshot.size()==(lumberjack?15:7),
                    "Level progression automatically changed the area for "+profession);
            if(lumberjack){
                var sizes=List.of("15×15×21","25×25×21","35×35×21","45×45×21","55×55×21");
                for(var size:sizes){
                    var option=button(mc,size);
                    check(option!=null&&option.active,"Missing area option "+size+" for "+profession);
                }
                button(mc,"35×35×21").onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
            }else{
                var fixed=button(mc,"7×7×5");
                check(fixed!=null&&!fixed.active,"Trainer's fixed area must be displayed and read-only");
                for(var size:List.of("9×9×5","11×11×5","13×13×5","15×15×5"))
                    check(button(mc,size)==null,"Trainer displayed an unsupported size "+size);
                check(!fixed.mouseClicked(br.com.kraftcity.test.VisualTestInput.mouse(fixed.getX()+1, fixed.getY()+1, 0), false),"Trainer's fixed area accepted a click");
            }
        }else if(areaStep==1){
            if(menu.snapshot.size()!=width||!IndustryVisualCheck.captureReady("visual-area-"+profession.path+".png"))return false;
            if (!menu.snapshot.preview() || !areaVisible(menu, width, lumberjack)) return false;
            button(mc,"›").onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
            PaletteVisualCheck.limits(mc.screen).onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
        }else if(areaStep==2){
            if (br.com.kraftcity.employment.client.LimitRenderer.mode(menu.pos)
                    != br.com.kraftcity.logistics.LimitViews.Mode.DETECTION) return false;
            PaletteVisualCheck.limits(mc.screen).onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
        }else if(areaStep==3){
            if (br.com.kraftcity.employment.client.LimitRenderer.mode(menu.pos) != br.com.kraftcity.logistics.LimitViews.Mode.OFF
                    || areaVisible(menu, width, lumberjack)) return false;
            PaletteVisualCheck.limits(mc.screen).onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
        }else{
            if(!areaVisible(menu, width, lumberjack))return false;
            System.out.println("PROFESSIONAL_AREA_CLIENT_PASSED "+profession);
            return true;
        }
        areaStep++;
        return false;
    }

    private static boolean areaVisible(WorkMenu menu, int width, boolean lumberjack) {
        return IndustryVisualCheck.bounds().stream().anyMatch(bound -> bound.pos().equals(menu.pos)
                && bound.size() == width && (lumberjack ? bound.lumberjack() : bound.butcher()));
    }

    private static boolean verifyDoubleChest(Minecraft mc,int index){
        var pos=box(index);
        if(lidStep==0){
            br.com.kraftcity.test.ForgeFixtures.observe(net.neoforged.neoforge.client.event.sound.PlaySoundEvent.class, DiscardBindingVisualCheck::recordChestSound);
            onServer(mc,player->{
                var level=player.level();
                var station=station(level,index);
                var worker=(net.minecraft.world.entity.npc.villager.Villager)level.getEntity(station.worker);
                check(worker!=null,"Chest interaction worker missing");
                worker.setPos(Vec3.atBottomCenterOf(pos.north()));
                player.closeContainer();
                player.teleportTo(level,pos.getX()+.7,pos.getY()+.15,pos.getZ()+2.3, java.util.Set.of(),180F,28F, true);
                station.setItem(1,new ItemStack(Items.OAK_LOG));
                var offers=new int[EmploymentData.COMMON];
                offers[1]=1;
                DiscardChests.deposit(level,station,worker,pos,offers,"deposit");
                check(station.getItem(1).isEmpty()&&DiscardChests.at(level,pos).countItem(Items.OAK_LOG)==1,
                    "A valid chest interaction did not transfer the log");
            });
            lidStep=1;
            return false;
        }
        if(lidStep==1){
            if(!serverReady||mc.screen!=null)return false;
            if(!(mc.level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity a)
                    ||!(mc.level.getBlockEntity(pos.east()) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity b))return false;
            if(a.getOpenNess(1)>.05F&&b.getOpenNess(1)>.05F){
                observedOpen=true;
                IndustryVisualCheck.captureReady("visual-worker-double-chest-open.png");
            }
            if(!observedOpen||a.getOpenNess(1)>.01F||b.getOpenNess(1)>.01F)return false;
            check(openingSounds==1&&closingSounds==1,"Unexpected double chest sounds: "+openingSounds+"/"+closingSounds);
            if(!IndustryVisualCheck.captureReady("visual-worker-double-chest-closed.png"))return false;
            System.out.println("WORKER_DOUBLE_CHEST_LIDS_AND_SOUNDS_PASSED");
            onServer(mc,player->WorkBlock.open(player,station(player.level(),index)));
            lidStep=2;
            return false;
        }
        return serverReady&&mc.screen instanceof WorkScreen;
    }

    private static void recordChestSound(net.neoforged.neoforge.client.event.sound.PlaySoundEvent event){
        if(job>=JOBS.size()||JOBS.get(job)!=Profession.LUMBERJACK||lidStep!=1)return;
        var sound=event.getOriginalSound();
        var target=Vec3.atCenterOf(box(job));
        if(target.distanceToSqr(sound.getX(),sound.getY(),sound.getZ())>4)return;
        switch(sound.getIdentifier().getPath()){
            case "block.chest.open"->openingSounds++;
            case "block.chest.close"->closingSounds++;
            default->{}
        }
    }

    private static Button creature(Minecraft mc,String id,boolean selected){
        for(var element:mc.screen.children())
            if(element instanceof Button row&&row.getMessage().getString().startsWith(selected?"[✓] ":"[ ] ")
                    &&row.getMessage().getString().contains(id))return row;
        return null;
    }

    private static boolean verifyBlacklist(Minecraft mc,Profession profession){
        boolean trainer=profession==Profession.WOLF_TRAINER;
        String id=trainer?"minecraft:cow":"minecraft:creeper";
        if(blacklistStep==0){
            if(trainer){
                var wolves=button(mc,"Lobos");
                if(wolves==null)return false;
                wolves.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
            }
            var open=button(mc,"Blacklist");
            if(open==null)return false;
            open.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
            check(mc.screen instanceof CreatureBlacklistScreen,"Profession did not open the shared Blacklist");
        }else if(blacklistStep==1){
            if(trainer){
                var neutral=button(mc,"Neutros");
                check(button(mc,"> Pacíficos")!=null&&neutral!=null
                        &&button(mc,"Hostis")==null&&button(mc,"> Hostis")==null,
                    "Trainer blacklist must open on Pacíficos and offer only Pacíficos and Neutros");
                neutral.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
                var peaceful=button(mc,"Pacíficos");
                check(button(mc,"> Neutros")!=null&&peaceful!=null,"Trainer blacklist did not switch to Neutros");
                peaceful.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
            }
            var search=mc.screen.children().stream().filter(net.minecraft.client.gui.components.EditBox.class::isInstance)
                .map(net.minecraft.client.gui.components.EditBox.class::cast).findFirst().orElseThrow();
            search.setValue(id);
        }else if(blacklistStep==2){
            var item=creature(mc,id,false);
            if(item==null)return false;
            item.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
        }else if(blacklistStep==3){
            var item=creature(mc,id,true);
            if(item==null)return false;
            if(!IndustryVisualCheck.captureReady("visual-blacklist-"+profession.path+".png"))return false;
            item.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
        }else if(blacklistStep==4){
            var item=creature(mc,id,false);
            if(item==null)return false;
            item.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
        }else{
            if(creature(mc,id,true)==null)return false;
            mc.screen.onClose();
            if(trainer)mc.screen.onClose();
            System.out.println("PROFESSIONAL_BLACKLIST_CLIENT_PASSED "+profession);
            return true;
        }
        blacklistStep++;
        return false;
    }

    private static void onServer(Minecraft mc,java.util.function.Consumer<ServerPlayer> operation) {
        serverReady=false;
        var id=mc.player.getUUID();
        var server=mc.getSingleplayerServer();
        server.execute(()->{
            try { operation.accept(server.getPlayerList().getPlayer(id)); }
            catch(RuntimeException error) { failure=error; }
            finally { serverReady=true; }
        });
    }

    private static boolean full(int index) {
        return index==0||index==JOBS.size()-1;
    }

    private static void expectContents(ServerLevel level,int index) {
        var station=station(level,index);
        var items=DiscardChests.at(level,box(index));
        int expected=full(index)?items.getContainerSize()*64:index==1?0:13;
        check(items.countItem(Items.DIAMOND)==expected&&station.getItem(0).is(Items.BRICKS)
                &&station.getItem(0).getCount()==7,"Discard modified container or worker items "+JOBS.get(index));
    }

    private static boolean selectionActive() {
        try {
            var active=br.com.kraftcity.employment.client.ChestSelectionInput.class.getDeclaredField("active");
            active.setAccessible(true);
            return active.get(null)!=null;
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
    }

    private static void click(Minecraft mc, String methodName, HitResult target) {
        var original=mc.hitResult;
        try {
            mc.hitResult=target;
            var method=Minecraft.class.getDeclaredMethod(methodName);
            method.setAccessible(true);
            method.invoke(mc);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Could not exercise Minecraft's "+methodName,error);
        } finally {
            mc.hitResult=original;
        }
    }

    private static void mouseClick(Minecraft mc,int button,HitResult target) {
        var original=mc.hitResult;
        try {
            mc.hitResult=target;
            var info = new net.minecraft.client.input.MouseButtonInfo(button, 0);
            var onButton = net.minecraft.client.MouseHandler.class.getDeclaredMethod("onButton", long.class,
                net.minecraft.client.input.MouseButtonInfo.class, int.class);
            onButton.setAccessible(true);
            onButton.invoke(mc.mouseHandler, mc.getWindow().handle(), info, com.mojang.blaze3d.platform.InputConstants.PRESS);
            onButton.invoke(mc.mouseHandler, mc.getWindow().handle(), info, com.mojang.blaze3d.platform.InputConstants.RELEASE);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Could not exercise the native mouse handler", error);
        } finally {
            mc.hitResult=original;
        }
    }

    private static BlockHitResult hit(BlockPos pos,Direction face) {
        return new BlockHitResult(Vec3.atCenterOf(pos).add(Vec3.atLowerCornerOf(face.getUnitVec3i()).scale(.5)),face,pos,false);
    }

    private static void selectChest(Minecraft mc,BlockPos chest){
        var cast=new net.minecraft.world.level.ClipContext(mc.player.getEyePosition(),Vec3.atCenterOf(chest),
                net.minecraft.world.level.ClipContext.Block.OUTLINE,net.minecraft.world.level.ClipContext.Fluid.NONE,mc.player);
        var target=mc.level.clip(cast);
        check(target.getType()==HitResult.Type.BLOCK&&target.getBlockPos().equals(chest),"Chest not visible: "+chest);
        click(mc,"startUseItem",target);
    }

    private static void cancelThroughInput(Minecraft mc,int index) {
        var pos=post(index);
        var wall=pos.south(2).west();
        var floor=pos.south(2).east().below();
        var air=BlockHitResult.miss(mc.player.getEyePosition().add(0,3,0),Direction.UP,pos);
        switch(cancelTarget){
            case 0 -> mouseClick(mc,com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT,air);
            case 1 -> click(mc,"startUseItem",hit(floor,Direction.UP));
            case 2 -> mouseClick(mc,com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT,hit(wall,Direction.EAST));
            case 3 -> {
                var entity=mc.level.getEntitiesOfClass(net.minecraft.world.entity.npc.villager.Villager.class,
                    AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(pos)).inflate(4)).stream().findFirst().orElseThrow();
                click(mc,"startAttack",new EntityHitResult(entity));
            }
            case 4 -> mouseClick(mc,com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_MIDDLE,air);
            default -> click(mc,"startUseItem",hit(pos,Direction.SOUTH));
        }
        check(!selectionActive(),"The first "+cancelTarget+" click did not clear the client selection");
    }

    static boolean tick(Minecraft mc) {
        if(failure!=null)throw failure;
        if(job==JOBS.size())return true;
        int index=job;
        check(++waited<180,"Discard screen/packet timeout "+JOBS.get(index)+" phase "+phase);
        boolean collector=JOBS.get(index)==Profession.COLLECTOR;
        String bindLabel="Vincular Baú";
        String unlinkLabel="Desvincular Baú";
        switch(phase) {
            case 0 -> {
                if(!setupPreloaded){
                    setupPreloaded=true;
                    onServer(mc,p->{
                        var pos=post(index);
                        p.teleportTo(p.level(),pos.getX()+.5,pos.getY()+1,pos.getZ()+2.5, java.util.Set.of(),180,20, true);
                        p.level().getChunkAt(pos.south());
                    });
                    return false;
                }
                if(!serverReady)return false;
                if(!trackingWorkerChunk){
                    onServer(mc,p->trackingWorkerChunk=p.level().isPositionEntityTicking(post(index).south()));
                    return false;
                }
                onServer(mc,p->setup(p,index));
            }
            case 1 -> {
                if(!serverReady)return false;
                if(checkArea(JOBS.get(index))&&!verifyAreaControls(mc,JOBS.get(index)))return false;
                var bind=discardButton(mc,bindLabel);
                if(bind==null)return false;
                GuiRefinementCheck.discardControls(mc.screen,bindLabel);
                if(collector)check(button(mc,"Baú de Coleta")!=null,"Independent collector source button missing");
                if(JOBS.get(index)==Profession.WOLF_TRAINER)check(button(mc,"Lobos")!=null,"Trainer policy button missing");
                bind.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
            }
            case 2 -> {
                if(mc.screen!=null)return false;
                if(!selectionActive())return false;
                if(index==1&&cancelTarget<CANCEL_CASES) {
                    cancelThroughInput(mc,index);
                    phase=7;
                    waited=0;
                    return false;
                }
                var pos=box(index);
                selectedChest=null;
                selectChest(mc,pos);
            }
            case 3 -> {
                if(!serverReady)return false;
                if(selectedChest==null){
                    onServer(mc,p->selectedChest=DiscardBinding.boundPosition(p.level(),station(p.level(),index)));
                    return false;
                }
                check(box(index).equals(selectedChest),"Bound the wrong chest for "+JOBS.get(index));
                onServer(mc,p->{
                    var level=p.level();
                    var station=station(level,index);
                    expectContents(level,index);
                    WorkBlock.open(p,station);
                });
            }
            case 4 -> {
                if(!serverReady)return false;
                if(JOBS.get(index)==Profession.LUMBERJACK&&!verifyDoubleChest(mc,index))return false;
                var unlink=discardButton(mc,unlinkLabel);
                if(unlink==null)return false;
                if(index==1&&cancelTarget==CANCEL_CASES){
                    unlink.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
                    var replace=button(mc,"Trocar Baú");
                    check(replace!=null,"Replacement action missing");
                    replace.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
                    phase=8;
                    waited=0;
                    return false;
                }
                if(!soldierRebinding) {
                    unlink.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
                    var confirm=button(mc,"Desvincular");
                    check(confirm!=null,"No confirmation "+JOBS.get(index));
                    confirm.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
                }
            }
            case 5 -> {
                boolean keep=soldierRebinding;
                if(!keep&&discardButton(mc,bindLabel)==null)return false;
                onServer(mc,p->{
                    var level=p.level();
                    var station=station(level,index);
                    check(DiscardBinding.linked(level,station)==keep,"Unexpected discard state "+JOBS.get(index));
                    if(!keep)check(DiscardBinding.destinations(level,station,IndustrialWork.area(level,station)).isEmpty(),
                            "Unlink enabled automatic destinations "+JOBS.get(index));
                    expectContents(level,index);
                });
            }
            case 6 -> {
                if(!serverReady)return false;
                if(index==JOBS.size()-1&&!soldierRebinding) {
                    soldierRebinding=true;
                    phase=1;
                    waited=0;
                    return false;
                }
                var profession=JOBS.get(index);
                if((profession==Profession.WOLF_TRAINER||profession==Profession.SOLDIER)
                        &&!verifyBlacklist(mc,profession))return false;
                System.out.println("DISCARD_BUTTON_GUI_PASSED "+profession);
                job++;
                areaStep=0;
                blacklistStep=0;
                setupPreloaded=false;
                trackingWorkerChunk=false;
                phase=0;
                waited=0;
                return job==JOBS.size();
            }
            case 7 -> {
                if(waited<4)return false;
                var target=box(index);
                // A normal use on the next click must recover the normal chest menu.
                click(mc,"startUseItem",hit(target,Direction.SOUTH));
                phase=9;
                waited=0;
                return false;
            }
            case 8 -> {
                if(mc.screen!=null||!selectionActive())return false;
                click(mc,"startUseItem",BlockHitResult.miss(mc.player.getEyePosition().add(0,3,0),Direction.UP,post(index)));
                phase=10;
                waited=0;
                return false;
            }
            case 9 -> {
                if(!(mc.screen instanceof net.minecraft.client.gui.screens.inventory.ContainerScreen))return false;
                onServer(mc,p->{
                    var level=p.level();
                    var station=station(level,index);
                    check(!DiscardBinding.linked(level,station),"A cancelled selection accepted a later click");
                    check(level.getBlockState(post(index).south(2).west()).is(Blocks.STONE),"The cancellation broke the wall");
                    p.closeContainer();
                    WorkBlock.open(p,station);
                });
                cancelTarget++;
                phase=1;
                waited=0;
                return false;
            }
            case 10 -> {
                if(waited<4)return false;
                onServer(mc,p->{
                    var level=p.level();
                    var station=station(level,index);
                    check(box(index).equals(DiscardBinding.boundPosition(level,station)),
                            "Cancelling the replacement lost the old binding");
                    WorkBlock.open(p,station);
                });
                cancelTarget++;
                phase=11;
                waited=0;
                return false;
            }
            case 11 -> {
                if(!serverReady)return false;
                var unlink=discardButton(mc,unlinkLabel);
                if(unlink==null)return false;
                unlink.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
                button(mc,"Trocar Baú").onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
                phase=12;
                waited=0;
                return false;
            }
            case 12 -> {
                if(mc.screen!=null||!selectionActive())return false;
                var target=alternateBox(index);
                // The post stands between the old position and the new chest.
                onServer(mc,p->p.teleportTo(p.level(),target.getX()+.5,target.getY()+1,target.getZ()-1.5, java.util.Set.of(),0,20, true));
                phase=13;
                waited=0;
                return false;
            }
            case 13 -> {
                var target=alternateBox(index);
                if(!serverReady||Math.abs(mc.player.getX()-target.getX()-.5)>.3
                        ||Math.abs(mc.player.getZ()-target.getZ()+1.5)>.3)return false;
                selectedChest=null;
                selectChest(mc,target);
                phase=14;
                waited=0;
                return false;
            }
            case 14 -> {
                if(!serverReady)return false;
                var target=alternateBox(index);
                if(!target.equals(selectedChest)){
                    check(selectedChest==null||box(index).equals(selectedChest),"Replacement bound an unrelated chest");
                    onServer(mc,p->selectedChest=DiscardBinding.boundPosition(p.level(),station(p.level(),index)));
                    return false;
                }
                onServer(mc,p->{
                    var level=p.level();
                    var station=station(level,index);
                    WorkBlock.open(p,station);
                    System.out.println("DISCARD_SINGLE_CLICK_CANCELLATION_AND_REPLACEMENT_PASSED");
                });
                phase=4;
                waited=0;
                return false;
            }
            default -> throw new IllegalStateException("Unexpected discard phase");
        }
        phase++;
        waited=0;
        return false;
    }

    static void verifyRestore(ServerLevel level) {
        for(int i=0;i<JOBS.size();i++) {
            level.getChunkAt(post(i));
            var station=station(level,i);
            boolean keep=i==JOBS.size()-1;
            check(DiscardBinding.linked(level,station)==keep,"Incorrect link after restart "+JOBS.get(i));
            if(!keep)check(DiscardBinding.destinations(level,station,IndustrialWork.area(level,station)).isEmpty(),
                    "Automatic destinations returned after restart "+JOBS.get(i));
            expectContents(level,i);
            if(JOBS.get(i)==Profession.WOLF_TRAINER){
                check(WolfTrainerWork.selected(station,net.minecraft.world.entity.EntityType.COW)&&!WolfTrainerWork.selected(station,net.minecraft.world.entity.EntityType.CREEPER),
                    "trainer Blacklist lost or inherited Soldier choices on restart");
            }
            if(JOBS.get(i)==Profession.SOLDIER)
                check(Military.selected(station,net.minecraft.world.entity.EntityType.CREEPER),"Soldier Blacklist was not restored");
            var profession=JOBS.get(i);
            if(checkArea(profession)){
                boolean lumberjack=profession==Profession.LUMBERJACK;
                var area=IndustrialWork.area(level,station);
                int width=expectedWidth(profession);
                check(IndustrialRules.size(level,station)==width&&station.industry.getBooleanOr("preview", false)
                        &&area.getXsize()==width&&area.getZsize()==width
                        &&area.minY==station.pos.getY()+(lumberjack?-5:1)
                        &&area.maxY==station.pos.getY()+(lumberjack?16:6),"Area selection or bounds lost for "+profession);
                System.out.println("PROFESSIONAL_AREA_WORLD_RESTART_PASSED "+profession);
            }
        }
        System.out.println("PROFESSIONAL_DISCARD_RESTART_PASSED");
    }

    private DiscardBindingVisualCheck() {}
}
