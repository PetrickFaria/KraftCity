package br.com.kraftcity.test;

import br.com.kraftcity.employment.*;
import br.com.kraftcity.employment.client.WorkScreen;
import br.com.kraftcity.workforce.WorkforceData;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.io.File;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Actual client packets, menu opening from both actors, placement and process restart. */
public final class EmploymentVisualCheck {
    private static final BlockPos HOME=new BlockPos(60,-58,8),POST=new BlockPos(64,-57,10),COMMERCIAL=new BlockPos(68,-57,10),BED=new BlockPos(59,-57,7);
    private static volatile UUID worker;
    private static boolean commercialWasEnabled;
    private static volatile boolean hired,shared,portable,pending,rehired;
    private static volatile boolean commercialMenuClosed;
    private static int syncDelay, recruitmentMenu=-1;
    private static void check(boolean value,String message){if(!value)throw new IllegalStateException(message);}
    private static EmploymentData.Station station(ServerLevel level,BlockPos pos){return ((WorkBlockEntity)level.getBlockEntity(pos)).station();}
    private static void open(ServerPlayer player,BlockPos pos){player.teleportTo(player.level(),pos.getX()+.5,pos.getY(),pos.getZ()+1.5, java.util.Set.of(),180F,20F, true);WorkBlock.open(player,station(player.level(),pos));}
    private static WorkScreen screen(Minecraft mc){check(mc.screen instanceof WorkScreen,"Employment screen did not open");return (WorkScreen)mc.screen;}
    private static Button button(WorkScreen screen,String text){return screen.children().stream().filter(c->c instanceof Button).map(c->(Button)c).filter(b->b.getMessage().getString().contains(text)).findFirst().orElse(null);}
    private static void click(WorkScreen screen,String text){Button b=button(screen,text);check(b!=null&&b.active,"Missing/inactive button: "+text);b.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);}
    private static void selectWorker(Minecraft mc){
        WorkScreen screen=screen(mc);GuiRefinementCheck.hiring(screen);String suffix=worker.toString().substring(0,6);
        for(int page=0;page<20&&button(screen,suffix)==null;page++){
            Button next=screen.children().stream().filter(c->c instanceof Button).map(c->(Button)c).filter(b->b.getMessage().getString().equals(">")).findFirst().orElse(null);
            check(next!=null&&next.active,"Eligible resident is missing from the UI");next.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
        }
        click(screen,suffix);
    }
    private static void checkCompactFarmer(Minecraft mc,WorkScreen screen,WorkMenu menu){
        screen.init(320,240);
        int left=(320-WorkMenu.FARM_WIDTH)/2,top=(240-WorkMenu.FARM_HEIGHT)/2;
        for(var slot:menu.slots)check(left+slot.x>=0&&left+slot.x+16<=320&&top+slot.y>=0&&top+slot.y+16<=240,
            "Farmer slot outside compact GUI");
        int spacing=WorkMenu.farmAuxX(2)-WorkMenu.farmAuxX(1);
        check(spacing>(mc.font.width("Farinha de Osso")+mc.font.width("Balde de Água"))/2+3,
            "Farmer auxiliary labels overlap");
        check(button(screen,"Demitir")==null&&button(screen,"Vincular Baú")==null&&button(screen,"Limites")==null,
            "Settings leaked onto the main page");
        var area=screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
            .filter(b->b.getMessage().getString().contains("×")).toList();
        check(area.size()==5&&area.get(0).getX()+area.get(4).getX()+area.get(4).getWidth()==screen.width,
            "Area controls are not centered");
        check(WorkMenu.farmAuxX(0)+WorkMenu.farmAuxX(2)+16==WorkMenu.FARM_WIDTH,"Input slots are not centered");
        click(screen,"›");
        check(menu.slots.stream().noneMatch(net.minecraft.world.inventory.Slot::isActive)
            &&button(screen,"Demitir")!=null&&PaletteVisualCheck.limits(screen)!=null,"Compact settings missing");
        click(screen,"‹");
        check(menu.slots.stream().allMatch(net.minecraft.world.inventory.Slot::isActive),"Slots did not return");
        screen.init(mc.getWindow().getGuiScaledWidth(),mc.getWindow().getGuiScaledHeight());
    }
    private static void checkFarmerHeader(WorkScreen screen,String ending,int expectedWidth){
        try{
            var title=WorkScreen.class.getDeclaredMethod("farmerTitle",int.class);title.setAccessible(true);
            var bar=WorkScreen.class.getDeclaredMethod("farmerXpWidth");bar.setAccessible(true);
            check(((String)title.invoke(screen,172)).endsWith(ending),"Farmer title mismatch: "+title.invoke(screen,172));
            check((int)bar.invoke(screen)==expectedWidth,"Farmer XP texture width");
        }catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
    }
    private static void checkWorkerTextures(Minecraft mc){
        var gui = new net.minecraft.client.gui.render.state.GuiRenderState();
        var graphics = new net.minecraft.client.gui.GuiGraphics(mc, gui, 0, 0);
        br.com.kraftcity.employment.client.WorkerTextures.drawExperience(graphics, 12, 10, 174);
        var layers = new java.util.ArrayList<net.minecraft.client.gui.render.state.BlitRenderState>();
        gui.forEachElement(element -> {
            if (element instanceof net.minecraft.client.gui.render.state.BlitRenderState blit) layers.add(blit);
        }, net.minecraft.client.gui.render.state.GuiRenderState.TraverseRange.ALL);
        check(layers.size() == 2, "The experience bar must draw its frame and fill");
        var frame = layers.get(0);
        var fill = layers.get(1);
        check(frame.color() == -1 && frame.scissorArea() == null && frame.x1() - frame.x0() == 182
            && frame.y1() - frame.y0() == 5, "The experience bar frame changed");
        check(fill.color() == br.com.kraftcity.client.gui.KraftGui.ACCENT && fill.scissorArea().width() == 174
            && fill.y1() - fill.y0() == 5, "Experience shading, tint or fill width changed");
        var skin=net.minecraft.resources.Identifier.parse("textures/entity/villager/villager.png");
        var arms=br.com.kraftcity.employment.client.WorkerTextures.arms(skin,br.com.kraftcity.employment.client.WorkerTextures.DEFAULT_ROBE);
        var pixels=br.com.kraftcity.client.GeneratedTextures.pixels(arms);
        for(int y=22;y<38;y++)for(int x=44;x<60;x++)
            check(br.com.kraftcity.client.GeneratedTextures.pixelAbgr(pixels, x,y)>>>24==255,"An arm UV pixel is translucent");
        try(var input=mc.getResourceManager().open(br.com.kraftcity.employment.client.WorkerTextures.DEFAULT_ROBE);
            var robe=com.mojang.blaze3d.platform.NativeImage.read(input)){
            check(br.com.kraftcity.client.GeneratedTextures.pixelAbgr(pixels, 44,30)==br.com.kraftcity.client.GeneratedTextures.pixelAbgr(robe, 24,29),"Default sleeve did not use the brown robe");
        }catch(java.io.IOException ex){throw new IllegalStateException(ex);}
        check(br.com.kraftcity.client.GeneratedTextures.pixelAbgr(pixels, 44,30)!=br.com.kraftcity.client.GeneratedTextures.pixelAbgr(pixels, 44,35),"Sleeve and hand did not use distinct texels");
        var custom=net.minecraft.resources.Identifier.fromNamespaceAndPath("residenciasaldeoes","test_custom_sleeve_uv");
        var customPixels=new com.mojang.blaze3d.platform.NativeImage(64,64,true);
        customPixels.setPixelABGR(48,22,0xFF102030);
        customPixels.setPixelABGR(44,26,0x7D552211);
        customPixels.setPixelABGR(48,26,0xFF337799);
        customPixels.setPixelABGR(56,33,0xFFEE6644);
        br.com.kraftcity.client.GeneratedTextures.register(custom, customPixels);
        try{
            var mapped=br.com.kraftcity.employment.client.WorkerTextures.arms(custom,br.com.kraftcity.employment.client.WorkerTextures.DEFAULT_ROBE);
            var result=br.com.kraftcity.client.GeneratedTextures.pixels(mapped);
            check(br.com.kraftcity.client.GeneratedTextures.pixelAbgr(result, 48,22)==0xFF102030&&br.com.kraftcity.client.GeneratedTextures.pixelAbgr(result, 44,27)==0x7D552211
                &&br.com.kraftcity.client.GeneratedTextures.pixelAbgr(result, 48,27)==0xFF337799&&br.com.kraftcity.client.GeneratedTextures.pixelAbgr(result, 56,37)==0xFFEE6644
                &&br.com.kraftcity.client.GeneratedTextures.pixelAbgr(result, 45,27)==0,"Custom sleeve faces or alpha were altered");
        }finally{
            br.com.kraftcity.client.GeneratedTextures.release(custom);
        }
        System.out.println("PROFESSIONAL_XP_SHADING_AND_OPAQUE_SLEEVES_PASSED");
    }

    private static void capture(Minecraft mc,String name){Screenshot.grab(new File("../build"),name,mc.getMainRenderTarget(), 1, message->{});}
    public static void tick(Minecraft mc,int ticks){
        ticks-=syncDelay;
        if ((ticks==800 || ticks==985) && mc.screen instanceof WorkScreen work
                && !work.getMenu().hiring && work.getMenu().snapshot!=null && work.getMenu().containerId!=recruitmentMenu) {
            recruitmentMenu=work.getMenu().containerId;
            GuiRefinementCheck.recruitment(work);
            capture(mc,ticks==800?"visual-industrial-vacancy.png":"visual-commercial-vacancy.png");
            click(work,"Contratar residente");
        }
        boolean ready=switch(ticks){
            case 800,985,1040->mc.screen instanceof WorkScreen
                &&mc.player.containerMenu instanceof WorkMenu menu&&menu.snapshot!=null
                &&menu.snapshot.candidates().stream().anyMatch(candidate->candidate.id().equals(worker));
            case 1020->mc.screen instanceof WorkScreen work && work.getMenu().pos.equals(POST)
                && !work.getMenu().hiring && work.getMenu().snapshot != null && !work.getMenu().snapshot.employed()
                && button(work,"Contratar") != null;
            case 815->PaymentVisualCheck.ready(mc,1);
            case 825->PaymentVisualCheck.synchronizedFunds(mc,10,1);
            case 850,1060->PaymentVisualCheck.employed(mc);
            case 854->hired;
            case 861->PaymentVisualCheck.ready(mc,9);
            case 866->PaymentVisualCheck.synchronizedFunds(mc,10,1);
            case 868->mc.player.containerMenu instanceof LevelPaymentMenu payment&&payment.current()==2;
            case 870->mc.player.containerMenu instanceof WorkMenu m&&m.snapshot!=null&&m.snapshot.level()==3&&m.snapshot.xp()==57;
            case 914->mc.player.containerMenu instanceof WorkMenu menu && menu.snapshot != null
                && menu.snapshot.level()==3 && menu.snapshot.xp()==57;
            case 873->mc.screen instanceof br.com.residenciasaldeoes.client.AnchorScreen gallery
                &&gallery.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                  .anyMatch(widget->widget.getMessage().getString().equals("Completa"));
            case 874->PaymentVisualCheck.employed(mc);
            default->true;
        };
        if(!ready){check(++syncDelay<240,"Employment menu synchronization timed out at step "+ticks);return;}
        var server=mc.getSingleplayerServer();UUID playerId=mc.player.getUUID();
        if(ticks==770)server.execute(()->{
            var level=server.overworld();
            // The approved residential routine releases reservations during daytime.
            // Use a night fixture to test preservation of an existing bed claim.
            br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 13_001L);
            level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class,new AABB(54,-64,3,74,-42,17)).forEach(Entity::discard);
            for(int x=55;x<=72;x++)for(int z=4;z<=15;z++){
                level.setBlock(new BlockPos(x,-58,z),Blocks.STONE.defaultBlockState(),3);
                for(int y=-57;y<=-51;y++)level.setBlock(new BlockPos(x,y,z),Blocks.AIR.defaultBlockState(),3);
            }
            ResidenceData.get(level).unlinkAll(level,level.dimension(),HOME);
            level.setBlock(HOME,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState(),3);
            ((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)level.getBlockEntity(HOME)).setDimensions(11, 11);
            var head=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.WHITE).defaultBlockState().setValue(BedBlock.FACING,Direction.NORTH).setValue(BedBlock.PART,BedPart.HEAD);
            level.setBlock(BED.south(),head.setValue(BedBlock.PART,BedPart.FOOT),3);level.setBlock(BED,head,3);
            Villager resident=net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);resident.setNoAi(true);resident.setInvulnerable(true);resident.setAge(0);
            resident.snapTo(61.5,-57,8.5,0F,0F);level.addFreshEntity(resident);worker=resident.getUUID();
            var homes=ResidenceData.get(level);check(homes.link(level,HOME,resident).equals("ok"),"Visual resident link failed");homes.renameResident(worker,"Morador Contratável");homes.reserveBed(worker,level.dimension(),HOME,BED);
            resident.startSleeping(BED);
            level.setBlock(POST,WorkModule.INDUSTRIAL.get().defaultBlockState(),3);level.setBlock(COMMERCIAL,WorkModule.COMMERCIAL.get().defaultBlockState(),3);
            station(level,POST).setItem(31,ItemStack.EMPTY);
            var player=server.getPlayerList().getPlayer(playerId);
            player.getInventory().setItem(1,new ItemStack(Items.EMERALD,25));
            open(player,POST);
        });
        if(ticks==800){selectWorker(mc);click(screen(mc),"Fazendeiro");}
        if(ticks==801)GuiRefinementCheck.professionArrow(screen(mc),">").onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
        if(ticks==803)capture(mc,"visual-industrial-hiring-page-2.png");
        if(ticks==804)GuiRefinementCheck.professionArrow(screen(mc),"<").onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
        if(ticks==806)capture(mc,"visual-industrial-hiring.png");
        if(ticks==810)click(screen(mc),"Contratar");
        if(ticks==815)PaymentVisualCheck.fund(mc,1);
        if(ticks==825){
            capture(mc,"visual-industrial-payment.png");
            PaymentVisualCheck.confirm(mc,10,1);
        }
        if(ticks==850)server.execute(()->{
            var level=server.overworld();var s=station(level,POST);
            check(server.getPlayerList().getPlayer(playerId).getInventory().countItem(Items.EMERALD)==15,"First hire charged more than ten emeralds");
            ResidenceData.get(level).renameResident(worker,"Steve");
            ResidenceData.get(level).applyResidentName((Villager)level.getEntity(worker));
            check(s.worker.equals(worker)&&s.getItem(31).isEmpty()&&level.getBlockState(POST).is(WorkModule.PROFESSIONAL.get(Profession.FARMER).get()),"Real industrial transaction/double-click failed");
            check(ResidenceData.get(level).bedClaim(worker).bed().equals(BED)&&Employment.indicator(level,worker,false),"Hiring lost bed or work indicator");
            check(WorkforceData.get(level).progress(worker,Profession.FARMER.id()).level()==1,"Initial hire did not start at Lv1");
            s.setItem(0,new ItemStack(Items.APPLE,13));s.setItem(27,new ItemStack(Items.IRON_HOE));s.setItem(28,new ItemStack(Items.BONE_MEAL,3));s.setItem(29,new ItemStack(Items.PUMPKIN_SEEDS,2));s.setItem(30,new ItemStack(Items.WATER_BUCKET));
            WorkforceData.get(level).setProgress(worker,Profession.FARMER.id(),1,7);
            server.getPlayerList().getPlayer(playerId).getInventory().setItem(9,new ItemStack(Items.EMERALD,10));hired=true;
            System.out.println("EMPLOYMENT_GRAPHICAL_CONTRACT_PASSED");
        });
        if(ticks==854)click(screen(mc),"›");
        if(ticks==857)click(screen(mc),"Aumentar Nível");
        if(ticks==861)PaymentVisualCheck.fund(mc,9);
        if(ticks==866)PaymentVisualCheck.confirm(mc,10,1);
        if(ticks==868)server.execute(()->{
            var level=server.overworld();
            var progress=WorkforceData.get(level).progress(worker,Profession.FARMER.id());
            check(progress.level()==2&&progress.xp()==7,"Purchased level did not preserve partial XP");
            var player=server.getPlayerList().getPlayer(playerId);
            player.getInventory().setItem(9,new ItemStack(Items.EMERALD,30));
            System.out.println("EMPLOYMENT_PURCHASED_LEVEL_AND_XP_PASSED");
        });
        if(ticks==869&&!verifyUpgradeChain(mc,server,playerId)){
            check(++syncDelay<240,"Level-by-level payments did not complete");
            return;
        }
        if(ticks==870){check(hired&&mc.player.containerMenu instanceof WorkMenu m&&!m.hiring&&m.inventory.countItem(Items.APPLE)==13,"Professional menu inventory did not sync");checkFarmerHeader(screen(mc),"Steve (Fazendeiro) - Lv. 3",50);
            checkCompactFarmer(mc,screen(mc),(WorkMenu)mc.player.containerMenu);
            check(button(screen(mc),"5×5").active&&button(screen(mc),"7×7").active&&button(screen(mc),"9×9").active&&!button(screen(mc),"13×13").active,"Farmer area level lock");
            capture(mc,"visual-farmer-inventory.png");}
        if(ticks==871)click(screen(mc),"›");
        if(ticks==872)click(screen(mc),"Aparência");
        if(ticks==873){
            var gallery=(br.com.residenciasaldeoes.client.AnchorScreen)mc.screen;
            var menu=(br.com.residenciasaldeoes.menu.AnchorMenu)mc.player.containerMenu;
            check(worker.equals(menu.workResident())&&menu.slots.isEmpty(),"Professional gallery opened for another resident or exposed output slots");
            capture(mc,"visual-professional-appearance.png");
            gallery.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(widget->widget.getMessage().getString().equals("Cancelar")).findFirst().orElseThrow().onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
            System.out.println("PROFESSIONAL_GALLERY_TARGET_PASSED");
        }
        if(ticks==875)server.execute(()->{
            var player=server.getPlayerList().getPlayer(playerId);var resident=(Villager)player.level().getEntity(worker);
            var level=player.level();
            ResidenceData.get(level).renameResident(worker,"Alexandria de Campo Verde e Vale do Sol");
            ResidenceData.get(level).applyResidentName(resident);
            WorkforceData.get(level).setProgress(worker,Profession.FARMER.id(),4,99);
            var event=new PlayerInteractEvent.EntityInteractSpecific(player,InteractionHand.MAIN_HAND,resident, net.minecraft.world.phys.Vec3.ZERO);
            check(net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(event).isCanceled()&&player.containerMenu instanceof WorkMenu menu&&menu.inventory==station(player.level(),POST),"Worker did not open the block's exact inventory");shared=true;
            System.out.println("EMPLOYMENT_INVENTORY_SHARED_PASSED");
        });
        if(ticks==887){
            checkWorkerTextures(mc);
            checkFarmerHeader(screen(mc),"… (Fazendeiro) - Lv. 4",174);
            capture(mc,"visual-farmer-long-name.png");
            server.execute(()->br.com.kraftcity.industry.IndustrialRules.progress(server.overworld(),station(server.overworld(),POST)));
        }
        if(ticks==894)server.execute(()->{
            var level=server.overworld();var player=server.getPlayerList().getPlayer(playerId);
            player.teleportTo(level,POST.getX()+23.5,POST.getY()+1,POST.getZ()+2.5, java.util.Set.of(),180F,15F, true);
            check(player.containerMenu instanceof WorkMenu m&&m.stillValid(player),"Worker menu invalidated by player distance");
        });
        if(ticks==905){check(shared&&mc.player.containerMenu instanceof WorkMenu menu&&menu.inventory.countItem(Items.APPLE)==13,"Worker inventory did not sync");checkFarmerHeader(screen(mc),"… (Fazendeiro) - Lv. 5",182);
            for(int size=5;size<=13;size+=2)check(button(screen(mc),size+"×"+size).active,"Max-level area stayed locked");
            click(screen(mc),"11×11");
            capture(mc,"visual-worker-inventory.png");
            capture(mc,"visual-worker-inventory-distance.png");
            System.out.println("WORKER_MENU_DISTANCE_AND_SYNC_PASSED");}
        if(ticks==912)server.execute(()->{
            var level=server.overworld();var player=server.getPlayerList().getPlayer(playerId);
            player.teleportTo(level,POST.getX()+.5,POST.getY()+1,POST.getZ()+1.5, java.util.Set.of(),180F,15F, true);
            check(br.com.kraftcity.industry.IndustrialRules.size(level,station(level,POST))==11,"Area change missing on server");
            WorkforceData.get(level).setProgress(worker,Profession.FARMER.id(),3,57);
        });
        if(ticks==914){
            var screen=screen(mc);
            var menu=(WorkMenu)mc.player.containerMenu;
            click(screen,"›");
            var dismiss=button(screen,"Demitir");
            check(dismiss!=null&&dismiss.active&&button(screen,"Vincular Baú")!=null,"Dismissal or discard binding control missing");
            check(dismiss.getX()+dismiss.getWidth()/2==screen.width/2,"Dismiss button is not centered");
            capture(mc,"visual-worker-dismiss.png");
            dismiss.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
            var confirm=mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b->b.getMessage().getString().equals("Demitir")).findFirst().orElseThrow();
            confirm.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
            net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(new WorkNetwork.Dismiss(menu.containerId,menu.stationId,menu.snapshot.epoch()));
        }
        if(ticks==925){
            check(button(screen(mc),"Demitir")==null&&button(screen(mc),"Contratar")!=null,"Dismiss UI remained available at vacant post");
            capture(mc,"visual-worker-dismissed.png");
            server.execute(()->{
                var level=server.overworld();var s=station(level,POST);
                check(s.worker==null&&s.countItem(Items.APPLE)==13&&ResidenceData.get(level).owner(worker)!=null,"Dismissal lost housing or inventory");
                s.setItem(31,new ItemStack(Items.EMERALD,1));
                check(Employment.hire(server.getPlayerList().getPlayer(playerId),s,worker,Profession.FARMER).equals("ok"),"Free rehire failed");
                System.out.println("EMPLOYMENT_DISMISS_GRAPHICAL_PASSED");
            });
        }
        if(ticks==930)mc.player.closeContainer();
        if(ticks==935)server.execute(()->{
            var level=server.overworld();var player=server.getPlayerList().getPlayer(playerId);var s=station(level,POST);
            level.destroyBlock(POST,true);check(!s.active&&s.worker==null,"Broken workstation still employed worker");
            var drops=level.getEntitiesOfClass(ItemEntity.class,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(POST)).inflate(2));
            var recovery=drops.stream().filter(e->e.getItem().is(WorkModule.INDUSTRIAL.get().asItem())).toList();
            check(recovery.size()==1&&EmploymentData.get(level).station(s.id)==null
                &&ItemStack.isSameItemSameComponents(recovery.get(0).getItem(),new ItemStack(WorkModule.INDUSTRIAL.get())),
                "Missing stackable generic recovery or stale identity");
            var token=recovery.get(0).getItem().copy();
            recovery.get(0).discard();
            player.setItemInHand(InteractionHand.MAIN_HAND,token);
            var context=new BlockPlaceContext(player,InteractionHand.MAIN_HAND,token,new BlockHitResult(Vec3.atCenterOf(POST.below()),Direction.UP,POST.below(),false));
            check(((BlockItem)token.getItem()).place(context).consumesAction(),"Generic recovery placement failed");
            var replacement=station(level,POST);
            check(!replacement.industry.contains("size"),"A stackable generic block inherited a previous workstation's settings");
            int restored=0;
            for(var drop:drops){
                var item=drop.getItem();
                int slot=item.is(Items.IRON_HOE)?27:item.is(Items.BONE_MEAL)?28:item.is(Items.PUMPKIN_SEEDS)?29:item.is(Items.WATER_BUCKET)?30:-1;
                if(slot>=0){replacement.setItem(slot,item.copy());drop.discard();}
            }
            for(var drop:drops){
                if(!drop.isAlive()||!drop.getItem().is(Items.APPLE))continue;
                restored+=drop.getItem().getCount();drop.discard();
            }
            check(restored==13&&replacement.getItem(27).is(Items.IRON_HOE),"Recovery lost or copied inventory");
            replacement.setItem(0,new ItemStack(Items.APPLE,restored));
            replacement.setItem(31,new ItemStack(Items.EMERALD));
            var helper=br.com.kraftcity.compat.WorkerActor.get(level,
                new com.mojang.authlib.GameProfile(UUID.randomUUID(),"RecoveryTest"));
            helper.setPos(POST.getX()+.5,POST.getY()+1,POST.getZ()+1.5);
            check(Employment.hire(helper,replacement,worker,Profession.FARMER).equals("ok"),"Generic post could not rehire worker");
            Employment.release(level,worker);
            open(player,POST);portable=true;System.out.println("EMPLOYMENT_FARMER_RECOVERY_DROPS_PASSED");
        });
        if(ticks==945){check(portable&&mc.player.containerMenu instanceof WorkMenu menu&&menu.inventory.countItem(Items.APPLE)==13,"Recovered inventory did not sync");capture(mc,"visual-replaced-workstation.png");}
        if(ticks==950)mc.player.closeContainer();
        if(ticks==955)server.execute(()->{
            commercialWasEnabled=EmploymentConfig.COMMERCIAL_ENABLED.get();
            EmploymentConfig.COMMERCIAL_ENABLED.set(false);var player=server.getPlayerList().getPlayer(playerId);station(player.level(),COMMERCIAL).setItem(31,new ItemStack(Items.EMERALD,20));open(player,COMMERCIAL);});
        if(ticks==985){
            selectWorker(mc);click(screen(mc),"Padeiro");check(!button(screen(mc),"Contratar").active,"Commercial hire was enabled without a decided price");capture(mc,"visual-commercial-pending.png");
            var menu=(WorkMenu)mc.player.containerMenu;net.neoforged.neoforge.client.network.ClientPacketDistributor.sendToServer(new WorkNetwork.Hire(menu.containerId,menu.stationId,worker,Profession.BAKER.ordinal()));
        }
        if(ticks==995)mc.player.closeContainer();
        if(ticks==1000&&!commercialMenuClosed){
            server.execute(()->{
                var player=server.getPlayerList().getPlayer(playerId);
                commercialMenuClosed=player.containerMenu==player.inventoryMenu;
            });
            check(++syncDelay<240,"Commercial menu did not close before the rehire scenario");
            return;
        }
        if(ticks==1000)server.execute(()->{
            var level=server.overworld();var s=station(level,COMMERCIAL);check(s.worker==null&&s.getItem(31).getCount()==20,"Forged commercial request charged emeralds");
            EmploymentConfig.COMMERCIAL_ENABLED.set(commercialWasEnabled);
            pending=true;System.out.println("COMMERCIAL_PENDING_NO_CHARGE_PASSED");station(level,POST).setItem(31,ItemStack.EMPTY);server.getPlayerList().getPlayer(playerId).getInventory().setItem(1,new ItemStack(Items.EMERALD,10));open(server.getPlayerList().getPlayer(playerId),POST);
        });
        if(ticks==1020)click(screen(mc),"Contratar");
        if(ticks==1040){
            selectWorker(mc);
            check(button(screen(mc),worker.toString().substring(0,6)).getMessage().getString().contains("Lv. 3"),
                    "Rehire list did not expose the saved professional level");
            capture(mc,"visual-free-rehire.png");
            click(screen(mc),"Recontratar grátis");
        }
        if(ticks==1053)check(!(mc.player.containerMenu instanceof LevelPaymentMenu),"Rehire opened payment");
        if(ticks==1060)server.execute(()->{
            var level=server.overworld();var s=station(level,POST);var progress=WorkforceData.get(level).progress(worker,Profession.FARMER.id());
            check(server.getPlayerList().getPlayer(playerId).getInventory().getItem(1).getCount()==10,"Rehire charged emeralds");
            check(worker.equals(s.worker)&&progress.level()==3&&progress.xp()==57&&s.countItem(Items.APPLE)==13&&s.getItem(31).isEmpty(),"Rehire lost progression/items or charged incorrectly");
            check(ResidenceData.get(level).bedClaim(worker)!=null&&ResidenceData.get(level).bedClaim(worker).bed().equals(BED),"Bed claim changed during employment lifecycle");
            rehired=true;System.out.println("EMPLOYMENT_REHIRE_PROGRESS_PASSED");
        });
        if(ticks==1070){check(hired&&shared&&portable&&pending&&rehired,"Employment graphical sequence incomplete");capture(mc,"visual-rehired-progress.png");}
        if(ticks==1080)server.execute(()->{
            var player=server.getPlayerList().getPlayer(playerId);var level=player.level();
            var former=net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);former.setNoAi(true);former.setAge(0);
            former.snapTo(65.5,-57,8.5,0,0);level.addFreshEntity(former);
            var formerId=former.getUUID();
            check(ResidenceData.get(level).link(level,HOME,former).equals("ok"),"Second resident link failed");
            var vacant=station(level,COMMERCIAL);
            player.teleportTo(level,COMMERCIAL.getX()+.5,COMMERCIAL.getY(),COMMERCIAL.getZ()+1.5, java.util.Set.of(),180F,20F, true);
            check(Employment.hire(player,vacant,formerId,Profession.BAKER).equals("ok"),"Second resident hire failed");
            WorkforceData.get(level).setProgress(formerId,Profession.BAKER.id(),2,31);
            check(Employment.dismiss(player,vacant,Employment.epoch(vacant)),"Could not save an independently dismissed worker");
            vacant.setItem(31,new ItemStack(Items.EMERALD,20));
            vacant.commerce.store("visual_dismissed_worker", net.minecraft.core.UUIDUtil.CODEC,formerId);
            vacant.setChanged();
            player.teleportTo(level,60.5,-57,10.5, java.util.Set.of(),180F,20F, true);
            br.com.kraftcity.test.ForgeFixtures.useBlock(level.getBlockState(HOME), level, HOME, player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(HOME),Direction.UP,HOME,false));
        });
        if(ticks==1110){
            check(mc.screen instanceof br.com.residenciasaldeoes.client.AnchorScreen,"Residential screen did not open");
            try {
                var field=br.com.residenciasaldeoes.client.AnchorScreen.class.getDeclaredField("residents");field.setAccessible(true);
                @SuppressWarnings("unchecked") var entries=(java.util.List<br.com.residenciasaldeoes.network.ModNetwork.ResidentEntry>)field.get(mc.screen);
                check(entries.stream().anyMatch(e->e.id().equals(worker)&&e.work()),"Client residential work indicator is not green");
            }catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
            capture(mc,"visual-residential-employed.png");System.out.println("EMPLOYMENT_RESIDENTIAL_INDICATOR_PASSED");
        }
        if(ticks>=1120)IndustryVisualCheck.tick(mc,ticks);
    }
    private static int fundedLevel,confirmedLevel;
    private static boolean maxLevelVerified;
    private static boolean verifyUpgradeChain(Minecraft mc,net.minecraft.server.MinecraftServer server,UUID playerId){
        if(mc.player.containerMenu instanceof LevelPaymentMenu payment){
            int level=payment.current();
            check(level>=2&&level<=4,"Checkout skipped a level");
            if(PaymentVisualCheck.synchronizedFunds(mc,10,1)&&confirmedLevel<level){
                check(level==Math.max(2,confirmedLevel+1),"Checkout skipped a payment");
                confirmedLevel=level;
                PaymentVisualCheck.confirm(mc,10,1);
            }else if(PaymentVisualCheck.ready(mc,9)&&payment.deposited()==0&&fundedLevel<level){
                fundedLevel=level;
                PaymentVisualCheck.fund(mc,9);
            }
            return false;
        }
        if(!(mc.player.containerMenu instanceof WorkMenu menu)||menu.snapshot==null)return false;
        if(!maxLevelVerified&&menu.snapshot.level()==5){
            check(confirmedLevel==4&&menu.snapshot.xp()==7,"Lv5 payment sequence or XP changed");
            maxLevelVerified=true;
            server.execute(()->{
                var player=server.getPlayerList().getPlayer(playerId);
                check(player.getInventory().getItem(9).isEmpty(),"Unexpected emerald cost for levels 3–5");
                WorkforceData.get(server.overworld()).setProgress(worker,Profession.FARMER.id(),3,57);
                System.out.println("EMPLOYMENT_FIVE_LEVELS_SEQUENTIAL_PASSED");
            });
        }
        return maxLevelVerified&&menu.snapshot.level()==3&&menu.snapshot.xp()==57;
    }

    public static void restoreNightFixture(ServerLevel level){
        var s=station(level,POST);var resident=(Villager)level.getEntity(s.worker);
        ResidenceData.get(level).reserveBed(s.worker,level.dimension(),HOME,BED);resident.startSleeping(BED);
    }
    public static void verifyRestore(ServerLevel level){
        var s=station(level,POST);check(s!=null&&s.active&&s.worker!=null&&s.profession==Profession.FARMER,"Employment lost after process restart");
        var progress=WorkforceData.get(level).progress(s.worker,Profession.FARMER.id());
        check(s.countItem(Items.APPLE)==13&&s.getItem(27).is(Items.IRON_HOE)&&s.getItem(28).getCount()==3&&s.getItem(29).isEmpty()&&s.countItem(Items.PUMPKIN_SEEDS)==2&&s.getItem(30).is(Items.WATER_BUCKET)&&s.getItem(31).isEmpty()&&progress.level()==3&&progress.xp()==57,"Professional inventory/history lost after restart");
        check(ResidenceData.get(level).owner(s.worker).pos.equals(HOME)&&ResidenceData.get(level).bedClaim(s.worker).bed().equals(BED),"Housing/bed link lost after restart");
        var vacant=station(level,COMMERCIAL);
        check(vacant.worker==null&&vacant.getItem(31).getCount()==20,"Dismissed workstation did not stay vacant");
        var dismissed=vacant.commerce.read("visual_dismissed_worker", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
        check(ResidenceData.get(level).owner(dismissed).pos.equals(HOME)
            &&WorkforceData.get(level).worker(dismissed).orElseThrow().workstation().isEmpty()
            &&WorkforceData.get(level).progress(dismissed,Profession.BAKER.id()).equals(new WorkforceData.Progress(2,31))
            &&Employment.cost(level,Profession.BAKER,dismissed)==0
            &&Employment.cost(level,Profession.FARMER,dismissed)==EmploymentConfig.cost(Profession.Sector.INDUSTRIAL),
            "Dismissed resident history or profession-specific fee changed after reload");
        System.out.println("EMPLOYMENT_DISMISS_WORLD_RESTART_PASSED");
        System.out.println("EMPLOYMENT_WORLD_RESTART_PASSED");
    }
}
