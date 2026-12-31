package br.com.kraftcity.test;

import br.com.kraftcity.military.*;
import br.com.kraftcity.military.client.SoldierScreen;
import br.com.kraftcity.employment.*;
import br.com.kraftcity.employment.client.WorkScreen;
import br.com.kraftcity.employment.client.WorkerPose;
import br.com.kraftcity.workforce.WorkforceData;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.util.*;
import java.io.File;
import net.minecraft.client.*;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.*;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;

/** Real menus/packets, guard return, physical combat, vanilla cure and independent JVM restoration. */
@net.neoforged.fml.common.EventBusSubscriber(modid="residenciasaldeoes",value=net.neoforged.api.distmarker.Dist.CLIENT)
public final class MilitaryVisualCheck {
    private static int transformedNotices,cureNotices,fallNotices,creeperNotices,incorrectDeathNotices;
    @net.neoforged.bus.api.SubscribeEvent
    public static void chat(net.neoforged.neoforge.client.event.ClientChatReceivedEvent.System event){
        if (Boolean.getBoolean("kraftcity.militaryCombatPoses")) MilitaryCombatVisualCheck.chat(event);
        if(!(event.getMessage().getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text))return;
        String rendered=event.getMessage().getString();
        switch(text.getKey()){
            case "message.kraftcity.soldier.zombified"->{if(rendered.contains("Soldado de validação"))transformedNotices++;}
            case "message.kraftcity.soldier.cured"->{if(rendered.contains("Soldado de validação"))cureNotices++;}
            case "message.kraftcity.soldier.died"->{
                if(rendered.contains("Soldado de validação"))incorrectDeathNotices++;
                if(rendered.contains("Validação de queda"))fallNotices++;
                if(rendered.contains("Validação de Creeper"))creeperNotices++;
            }
            default->{}
        }
    }
    @net.neoforged.bus.api.SubscribeEvent
    public static void damage(net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post event) {
        if (Boolean.getBoolean("kraftcity.militaryCombatPoses")) MilitaryCombatVisualCheck.updateDamage(event);
    }

    @net.neoforged.bus.api.SubscribeEvent
    public static void frame(net.neoforged.neoforge.client.event.RenderFrameEvent.Post event) {
        if (Boolean.getBoolean("kraftcity.militaryCombatPoses")) MilitaryCombatVisualCheck.frame(Minecraft.getInstance());
    }

    private static final BlockPos POST=new BlockPos(174,-57,40), HOME=POST.offset(-3,-1,0);
    private static volatile UUID worker,enemy;
    private static volatile boolean won,guardReturned,finished;
    private static final int GUARD_RETURN_TICKS=135;
    private static long checkGuardAt;
    private static volatile ItemStack savedWeapon,savedAmmo;
    private static boolean bowPose,crossbowPose;
    private static volatile boolean bowFired,crossbowFired;
    private static volatile String rangedState="waiting for the first shot";
    private static int rangedClock=-1;
    private static int wonAt=-1,openedAt=-1,trainedAt=-1,paymentDelay;
    private static boolean recruitmentPressed;
    private static boolean militaryLimitsInitiallyVisible;
    private static EmploymentData.Station station(ServerLevel l){return ((WorkBlockEntity)l.getBlockEntity(POST)).station();}
    private static void check(boolean b,String m){if(!b)throw new IllegalStateException(m);}
    private static void capture(Minecraft mc,String name){Screenshot.grab(new File("../build"),name,mc.getMainRenderTarget(), 1, message->{});}
    private static Button button(Minecraft mc,String text){return mc.screen.children().stream().filter(x->x instanceof Button).map(x->(Button)x).filter(x->x.getMessage().getString().contains(text)).min(Comparator.comparingInt(x->x.getMessage().getString().equals(text)?0:1)).orElseThrow(()->new IllegalStateException("Military button missing: "+text));}
    private static void click(Minecraft mc,String text){var b=button(mc,text);check(b.active,"Disabled military button "+text);b.onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);}
    private static ServerPlayer player(Minecraft mc){return mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());}
    private static void setup(ServerPlayer p){var l=p.level();p.setGameMode(net.minecraft.world.level.GameType.CREATIVE);l.getGameRules().set(net.minecraft.world.level.gamerules.GameRules.SPAWN_MOBS,false,l.getServer());p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.NIGHT_VISION,6000,0,false,false));check(Math.floorMod(l.getDayTime(),24000)>=13000,"Commercial pause must remain night");
        p.teleportTo(l,POST.getX()+.5,POST.getY(),POST.getZ()+3.5, java.util.Set.of(),180,20, true);
        for(int x=-17;x<=17;x++)for(int z=-17;z<=17;z++){l.setBlock(POST.offset(x,-1,z),Blocks.STONE.defaultBlockState(),3);for(int y=0;y<=5;y++)l.setBlock(POST.offset(x,y,z),Blocks.AIR.defaultBlockState(),3);}
        l.setBlock(HOME.below(),Blocks.STONE.defaultBlockState(),3);ResidenceData.get(l).unlinkAll(l,l.dimension(),HOME);l.setBlock(HOME,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState(),3);((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)l.getBlockEntity(HOME)).setDimensions(11, 11);
        var v=net.minecraft.world.entity.EntityType.VILLAGER.create(l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);v.setAge(0);v.setNoAi(true);v.snapTo(POST.getX()+.5,POST.getY(),POST.getZ()+1.5,0,0);l.addFreshEntity(v);check(ResidenceData.get(l).link(l,HOME,v).equals("ok"),"Military visual residence");ResidenceData.get(l).renameResident(v.getUUID(),"Soldado de validação");worker=v.getUUID();
        l.setBlock(POST,WorkModule.MILITARY.get().defaultBlockState().setValue(WorkBlock.FACING,Direction.SOUTH),3);
        var s=station(l);
        // The copied GameTest world can contain hostiles from earlier fixtures in this post's range.
        var bounds=Military.areaBounds(POST);
        l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(POST)).inflate(25)).forEach(Entity::discard);
        l.getEntitiesOfClass(net.minecraft.world.entity.Mob.class,bounds,
            mob->mob instanceof net.minecraft.world.entity.monster.Enemy&&Military.insideArea(s,mob.position()))
            .forEach(net.minecraft.world.entity.Entity::discard);
        p.getInventory().setItem(9,new ItemStack(Items.EMERALD,15));
        WorkBlock.open(p,s);
    }
    public static void tick(Minecraft mc,int elapsedTicks){
        if(elapsedTicks==0)mc.getSingleplayerServer().execute(()->setup(player(mc)));
        if(openedAt<0){
            if (mc.screen instanceof WorkScreen work && work.getMenu().hiring) openedAt=elapsedTicks;
            else {
                if (!recruitmentPressed && mc.screen instanceof WorkScreen work && work.getMenu().snapshot!=null) {
                    GuiRefinementCheck.recruitment(work);
                    capture(mc,"visual-military-vacancy.png");
                    click(mc,"Contratar residente");
                    recruitmentPressed=true;
                }
                check(elapsedTicks<200,"Military hiring screen did not open");
                return;
            }
        }
        int t=elapsedTicks-openedAt-paymentDelay;
        if(t==25){check(mc.screen instanceof WorkScreen,"Military hiring screen");String id=worker.toString().substring(0,6);for(int i=0;i<100&&mc.screen.children().stream().noneMatch(x->x instanceof Button b&&b.getMessage().getString().contains(id));i++)click(mc,">");click(mc,id);button(mc,"Guerreiro — 15");button(mc,"Arqueiro — 15");button(mc,"Cavaleiro — 25");}
        if(t==30)capture(mc,"visual-military-hiring.png");
        if(t==35){click(mc,"Guerreiro — 15");click(mc,"Contratar");}
        if(t==41&&!PaymentVisualCheck.ready(mc,9)||t==49&&!PaymentVisualCheck.synchronizedFunds(mc,15,1)){
            check(++paymentDelay<240,"Military payment synchronization timed out at step "+t);
            return;
        }
        if(t==41)PaymentVisualCheck.fund(mc,9);
        if(t==49)PaymentVisualCheck.confirm(mc,15,1);
        if(t>=36&&trainedAt<0){
            if(mc.screen instanceof SoldierScreen&&mc.player.containerMenu instanceof SoldierMenu m
                    &&m.slots.size()==74&&m.state!=null&&m.state.employed())trainedAt=t;
            else{
                check(t<160,"Soldier menu not synchronized after training");
                return;
            }
        }
        if(trainedAt>=0)t-=trainedAt-36;
        if(t==60)mc.getSingleplayerServer().execute(()->{var p=player(mc);var s=station(p.level());check(s.worker.equals(worker)&&s.getItem(31).isEmpty(),"Military contract/payment");p.getInventory().setItem(9,new ItemStack(Items.IRON_SWORD));p.getInventory().setItem(10,new ItemStack(Items.SHIELD));p.getInventory().setItem(11,new ItemStack(Items.IRON_CHESTPLATE));p.getInventory().setItem(12,new ItemStack(Items.IRON_HELMET));p.getInventory().setItem(13,new ItemStack(Items.CHAINMAIL_LEGGINGS));p.getInventory().setItem(14,new ItemStack(Items.DIAMOND_BOOTS));s.setItem(0,new ItemStack(Items.ARROW,16));WorkforceData.get(p.level()).setProgress(worker,Profession.SOLDIER.id(),1,15000);});
        if(t==70)mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId,
            SoldierMenu.PLAYER_START,0,net.minecraft.world.inventory.ClickType.PICKUP,mc.player);
        if(t==72)mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId,
            SoldierMenu.GEAR_START,0,net.minecraft.world.inventory.ClickType.PICKUP,mc.player);
        if(t==74)for(int i=1;i<6;i++)mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId,
            SoldierMenu.PLAYER_START+i,0,net.minecraft.world.inventory.ClickType.QUICK_MOVE,mc.player);
        if(t==78)verifyScreenFits(mc);
        if(t==80){
            var equipped=((SoldierMenu)mc.player.containerMenu).equipment;
            check(equipped.getItem(0).is(Items.IRON_SWORD)&&equipped.getItem(1).is(Items.SHIELD)
                &&equipped.getItem(3).is(Items.IRON_CHESTPLATE)
                &&equipped.getItem(2).is(Items.IRON_HELMET)&&equipped.getItem(4).is(Items.CHAINMAIL_LEGGINGS)
                &&equipped.getItem(5).is(Items.DIAMOND_BOOTS),"Manual or shift equip did not synchronize through the game client");
            check(!((SoldierMenu)mc.player.containerMenu).getSlot(31).isActive(),"Permanent payment slot visible");
            capture(mc,"visual-military-soldier.png");
        }
        if(t==81){
            click(mc,"›");
            verifyScreenFits(mc);
            check(mc.screen.children().stream().anyMatch(widget->widget instanceof Button button&&button.getMessage().getString().equals("Demitir")),
                "Soldier dismissal button missing");
            capture(mc,"visual-military-settings.png");
        }
        if(t==82 && !militaryLimitsInitiallyVisible){
            if(!br.com.kraftcity.military.client.MilitaryPreview.enabled(POST)){
                check(++paymentDelay<300,"New military post did not show its limits");
                return;
            }
            militaryLimitsInitiallyVisible=true;
            mc.getSingleplayerServer().execute(()->{
                var player=player(mc);
                br.com.kraftcity.logistics.LimitViews.set(station(player.level()),br.com.kraftcity.logistics.LimitViews.Mode.OFF);
                br.com.residenciasaldeoes.VillagerResidenceEvents.syncPreviews(player);
            });
        }
        if(t==82){
            if(br.com.kraftcity.employment.client.LimitRenderer.mode(POST) != br.com.kraftcity.logistics.LimitViews.Mode.OFF
                    || !PaletteVisualCheck.captureReady(mc,"military-off",0x174C2E)){
                paymentDelay++;
                return;
            }
            PaletteVisualCheck.limits(mc.screen).onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
        }
        if(t==83){
            if(!br.com.kraftcity.military.client.MilitaryPreview.enabled(POST)){paymentDelay++;return;}
            capture(mc,"visual-military-limits.png");
        }
        if(t==84){
            if(!PaletteVisualCheck.captureReady(mc,"military-on",0xAA5148)){
                paymentDelay++;
                return;
            }
            PaletteVisualCheck.limits(mc.screen).onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
        }
        if(t==85){
            if(br.com.kraftcity.employment.client.LimitRenderer.mode(POST)
                    != br.com.kraftcity.logistics.LimitViews.Mode.DETECTION
                    || !PaletteVisualCheck.captureReady(mc,"military-detection",0xC8CCD2)){
                paymentDelay++;
                return;
            }
            PaletteVisualCheck.limits(mc.screen).onPress(br.com.kraftcity.test.VisualTestInput.CONFIRM);
            click(mc,"Blacklist");
        }
        if(t==110){var m=(SoldierMenu)mc.player.containerMenu;check(m.catalog.stream().anyMatch(e->e.id().equals("minecraft:creeper")&&!e.selected())&&m.catalog.stream().anyMatch(e->e.id().equals("minecraft:zombie")&&e.selected()),"Hostile checkboxes disagreed with defaults");click(mc,"Pacíficos");click(mc,"Origem:");}
        if(t==116)((net.minecraft.client.gui.components.EditBox)mc.screen.children().stream()
            .filter(net.minecraft.client.gui.components.EditBox.class::isInstance).findFirst().orElseThrow()).setValue("minecraft:cow");
        if(t==120)click(mc,"minecraft:cow");
        if(t==140){capture(mc,"visual-military-blacklist.png");mc.getSingleplayerServer().execute(()->{var s=station(player(mc).level());check(Military.selected(s,net.minecraft.world.entity.EntityType.COW),"Cow selection packet failed");Military.select(s,net.minecraft.world.entity.EntityType.COW,false);});}
        if(t==145)click(mc,"Voltar ao soldado");
        if(t==145)click(mc,"‹");
        if(t==146)click(mc,"Seguir");
        if(t==149)capture(mc,"visual-military-follow.png");
        if(t==150){click(mc,"Guarnecer");click(mc,"Integral");}
        if(t==155){
            if (!(mc.player.containerMenu instanceof SoldierMenu menu) || menu.state == null
                || menu.state.shift() != Military.Shift.INTEGRAL) { paymentDelay++; return; }
            check(button(mc,"Integral").getMessage().getString().startsWith("> "), "Integral selection not highlighted");
            capture(mc,"visual-military-integral.png");
            System.out.println("MILITARY_INTEGRAL_SHIFT_CLIENT_SYNC_PASSED");
            click(mc,"Noturno");
        }
        if(t==160)capture(mc,"visual-military-night.png");
        if(t==170)mc.getSingleplayerServer().execute(()->{var l=player(mc).level();var s=station(l);var v=(Villager)l.getEntity(worker);check(Military.mode(s)==Military.Mode.GUARD&&Military.shift(s)==Military.Shift.NIGHT,"Guard/night packets");v.setNoAi(false);v.setPos(POST.getX()+.5,POST.getY()+1,POST.getZ()+.5);});
        if(t==190){capture(mc,"visual-military-guard.png");mc.getSingleplayerServer().execute(()->{var l=player(mc).level();var v=(Villager)l.getEntity(worker);check(v.distanceToSqr(Vec3.atBottomCenterOf(POST.above()))<.3&&v.getNavigation().isDone(),"Guard left post without target");});}
        if(t==174)mc.getSingleplayerServer().execute(()->{
            var player=player(mc);
            var level=player.level();
            var guard=(Villager)level.getEntity(worker);
            check(guard.getMaxHealth()==14,"Integrated guard LV1");
            var home=ResidenceData.get(level);
            for(int actor=0;actor<3;actor++){
                var villager=net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                villager.setAge(0);villager.setNoAi(true);
                villager.setPos(HOME.getX()+.5,POST.getY(),HOME.getZ()+1.5);
                level.addFreshEntity(villager);
                check(home.link(level,HOME,villager).equals("ok"),"Integrated citizen link");
                check(villager.getMaxHealth()==14,"Integrated citizen health");
                if(actor==2)continue;
                var profession=actor==0?Profession.SOLDIER:Profession.FARMER;
                var post=POST.north(7+actor*3);
                level.setBlock(post,WorkModule.generic(profession.sector).defaultBlockState(),3);
                var station=((WorkBlockEntity)level.getBlockEntity(post)).station();
                station.setItem(31,new ItemStack(Items.EMERALD,32));
                var employer=br.com.kraftcity.compat.WorkerActor.get(level,new com.mojang.authlib.GameProfile(UUID.randomUUID(),"MilitaryIntegration"));
                employer.setPos(Vec3.atBottomCenterOf(post.above()));
                villager.setPos(Vec3.atBottomCenterOf(post.above()));
                check(Employment.hire(employer,station,villager.getUUID(),profession).equals("ok"),"Integrated hire "+profession);
                WorkforceData.get(level).setProgress(villager.getUUID(),profession.id(),5,300000);
                Military.residentHealth(level,villager);
                check(villager.getMaxHealth()==(actor==0?30:14)&&villager.getHealth()==14,"Integrated LV5 HP");
            }
        });
        if(t==195){
            var actors=mc.level.getEntitiesOfClass(Villager.class,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(POST)).inflate(16));
            check(actors.stream().anyMatch(v->v.getUUID().equals(worker)&&WorkerPose.profession(v)==Profession.SOLDIER)
                &&actors.stream().anyMatch(v->WorkerPose.profession(v)==Profession.FARMER),
                "Worker professions did not synchronize for the nameplate");
            mc.player.closeContainer();
        }
        if(t==202)mc.getSingleplayerServer().execute(()->{
            var level=player(mc).level();
            level.setBlock(POST.west(2).south(2),Blocks.BARREL.defaultBlockState(),3);
            level.setBlock(POST.west().south(2),Blocks.ENDER_CHEST.defaultBlockState(),3);
        });
        if(t==215)mc.getSingleplayerServer().execute(()->{
            var l=player(mc).level();var s=station(l);
            check(br.com.kraftcity.logistics.DiscardBinding.boundPosition(l,s)==null,"An unbound chest was selected");
            check(s.getItem(0).getCount()==16,"Integrated combat discarded ammo before safety");
        });
        if(t==200)mc.getSingleplayerServer().execute(()->{var l=player(mc).level();
            l.setWeatherParameters(0,12000,true,true);
            l.setRainLevel(1);
            l.setThunderLevel(1);
            var creeper=net.minecraft.world.entity.EntityType.CREEPER.create(l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);creeper.setNoAi(true);creeper.setPos(Vec3.atBottomCenterOf(POST.west(3)));l.addFreshEntity(creeper);
            var guard=(Villager)l.getEntity(worker);var station=station(l);
            check(!Military.authorized(l,station,guard,creeper)&&Military.selected(station,net.minecraft.world.entity.EntityType.ZOMBIE),"Integrated hostile policy");creeper.discard();
            Military.select(station(l),net.minecraft.world.entity.EntityType.COW,true);var cow=net.minecraft.world.entity.EntityType.COW.create(l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);cow.setNoAi(true);cow.setPos(POST.getX()+5.5,POST.getY(),POST.getZ()+.5);l.addFreshEntity(cow);enemy=cow.getUUID();});
        if(t==230)capture(mc,"visual-military-attack.png");
        if(t>210&&t%10==0&&!won)mc.getSingleplayerServer().execute(()->{var l=player(mc).level();var cow=l.getEntity(enemy);if(cow==null||!cow.isAlive()){var s=station(l);check(s.equipment.getItem(0).getDamageValue()>0&&WorkforceData.get(l).progress(worker,Profession.SOLDIER.id()).xp()>0,"No real military hit/XP");Military.select(s,net.minecraft.world.entity.EntityType.COW,false);checkGuardAt=l.getGameTime()+GUARD_RETURN_TICKS;won=true;System.out.println("MILITARY_GRAPHICAL_COMBAT_AND_XP_PASSED");}});
        // The render client can advance while a busy integrated server falls behind.
        if(won&&!guardReturned&&t%5==0)mc.getSingleplayerServer().execute(()->checkGuardReturn(mc));
        if(guardReturned&&wonAt<0)wonAt=t-GUARD_RETURN_TICKS;
        if(wonAt>=0){int elapsed=t-wonAt;
            if(elapsed==160)mc.getSingleplayerServer().execute(()->{var l=player(mc).level();var v=(Villager)l.getEntity(worker);check(Military.insideArea(station(l),v.position()),"Patrol left the military area");var s=station(l);s.military.putString("mode","FOLLOW");s.military.remove("orderedTarget");var cow=net.minecraft.world.entity.EntityType.COW.create(l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);cow.setNoAi(true);cow.setPos(v.getX()+3,v.getY(),v.getZ());l.addFreshEntity(cow);enemy=cow.getUUID();Military.select(s,net.minecraft.world.entity.EntityType.COW,false);});
            if(elapsed==180)mc.getSingleplayerServer().execute(()->{var l=player(mc).level();var s=station(l);check(!s.military.read("target", net.minecraft.core.UUIDUtil.CODEC).isPresent(),"Follow attacked unprovoked");var cow=(LivingEntity)l.getEntity(enemy);cow.hurtServer((net.minecraft.server.level.ServerLevel) cow.level(), player(mc).damageSources().playerAttack(player(mc)),1);check(s.military.read("orderedTarget", net.minecraft.core.UUIDUtil.CODEC).isPresent(),"Player hit did not authorize follow");Military.select(s,net.minecraft.world.entity.EntityType.COW,false);s.military.putString("mode","GUARD");cow.discard();var attacker=net.minecraft.world.entity.EntityType.ZOMBIE.create(l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
                var living=(Villager)l.getEntity(worker);
                attacker.setPos(living.position());
                living.hurtServer((net.minecraft.server.level.ServerLevel) living.level(), attacker.damageSources().mobAttack(attacker),1000);
                check(l.getEntity(worker) instanceof SoldierZombie,"Zombie transformation after lethal hit");
                var z=(SoldierZombie)l.getEntity(worker);z.setNoAi(true);player(mc).teleportTo(l,z.getX()+.5,z.getY(),z.getZ()+4, java.util.Set.of(),180,15, true);System.out.println("MILITARY_FREE_FOLLOW_AND_TRANSFORM_PASSED");});
            if(elapsed==200)capture(mc,"visual-military-zombie.png");
            if(elapsed==205)mc.getSingleplayerServer().execute(()->{var l=player(mc).level();var z=(SoldierZombie)l.getEntity(worker);z.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.WEAKNESS,200));player(mc).setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.GOLDEN_APPLE,2));player(mc).setGameMode(net.minecraft.world.level.GameType.SURVIVAL);z.mobInteract(player(mc),InteractionHand.MAIN_HAND);player(mc).setGameMode(net.minecraft.world.level.GameType.CREATIVE);check(z.isConverting()&&player(mc).getMainHandItem().getCount()==1,"Vanilla weakness/apple cure");var tag=br.com.kraftcity.test.ForgeFixtures.saveEntity(z);tag.putInt("ConversionTime",1);ForgeFixtures.loadEntity(z, tag);z.setNoAi(false);});
            if(elapsed==225)mc.getSingleplayerServer().execute(()->{var l=player(mc).level();var s=station(l);check(l.getEntity(worker) instanceof Villager&&s.worker.equals(worker)&&!s.military.getBooleanOr("zombie", false),"Military cure recovery");s.military.putBoolean("visual_passed",true);s.military.putLong("visual_xp",WorkforceData.get(l).progress(worker,Profession.SOLDIER.id()).xp());s.military.putInt("visual_wear",s.equipment.getItem(0).getDamageValue());s.setChanged();if(!Boolean.getBoolean("kraftcity.militaryVisualOnly")&&!Boolean.getBoolean("kraftcity.commerceVisualOnly"))WorkerConversionVisualCheck.prepare(l);finished=true;System.out.println("MILITARY_VANILLA_CURE_PASSED");});
            if(elapsed==240){
                check(transformedNotices==1&&cureNotices==1&&incorrectDeathNotices==0,
                    "Expected conversion and cure without definitive death: converted="+transformedNotices
                    +" cured="+cureNotices+" definitive deaths="+incorrectDeathNotices);
                System.out.println("MILITARY_TRANSFORMATION_CHAT_PASSED");
            }
            if(elapsed>=245)advanceRangedClock(mc,t);
        }
        check(t<1500,"Military visual combat/return timed out at ranged step "+rangedClock+" ("+rangedState+")");
    }
    private static void checkGuardReturn(Minecraft client){
        var level=player(client).level();
        if(guardReturned||level.getGameTime()<checkGuardAt)return;
        var station=station(level);
        var workerEntity=(Villager)level.getEntity(worker);
        var chest=(net.minecraft.world.level.block.entity.BarrelBlockEntity)level.getBlockEntity(POST.west(2).south(2));
        check(chest.isEmpty()&&station.countItem(Items.ARROW)==16,"Daytime patrol lost or prematurely unloaded partial stock");
        check(level.isThundering()&&workerEntity.distanceToSqr(Vec3.atBottomCenterOf(POST.above()))<.4,
            "Guard did not physically return during thunder: position="+workerEntity.position()
                +" path="+workerEntity.getNavigation().getTargetPos()+" weather="+level.isThundering());
        level.setWeatherParameters(12000,0,false,false);
        level.setRainLevel(0);
        level.setThunderLevel(0);
        Military.select(station,net.minecraft.world.entity.EntityType.COW,false);
        station.military.putString("mode","FREE");
        guardReturned=true;
        System.out.println("MILITARY_INTEGRATED_DISCARD_AND_HEALTH_PASSED");
        System.out.println("MILITARY_GUARD_RETURN_PASSED");
        System.out.println("MILITARY_GUARD_RETURN_IN_THUNDER_RENDERED");
    }

    private static void verifyScreenFits(Minecraft mc){
        var screen=(SoldierScreen)mc.screen;
        int oldWidth=screen.width,oldHeight=screen.height;
        for(int[] resolution:new int[][]{{960,720},{1280,720},{1600,900},{1920,1080}})for(int scale:new int[]{1,2,3,0}){
            int effective=1;
            while((scale==0||effective<scale)&&resolution[0]/(effective+1)>=320&&resolution[1]/(effective+1)>=240)effective++;
            screen.resize(resolution[0]/effective,resolution[1]/effective);
            var left=screen.getGuiLeft();
            if(screen.children().stream().anyMatch(w->w instanceof Button b&&b.getMessage().getString().contains("Noturno"))){
                var night=button(mc,"Noturno");
                var day=button(mc,"Diurno");
                var integral=button(mc,"Integral");
                check(day.getX()+day.getWidth()<night.getX()&&night.getX()+night.getWidth()<integral.getX(),"Shift buttons overlap");
                if (screen.children().stream().noneMatch(w->w instanceof Button b&&b.getMessage().getString().equals("Recuperar")))
                    check(Math.abs(day.getX()+integral.getX()+integral.getWidth()-(left*2+screen.getXSize()))<=1,"Shift buttons not centered");
            }
            var top=screen.getGuiTop();
            check(left>=0&&top>=0&&left+screen.getXSize()<=screen.width&&top+screen.getYSize()<=screen.height,
                "Military GUI overflows "+scale);
            for(var slot:screen.getMenu().slots)if(slot.isActive())
                check(top+slot.y+16<=screen.height&&left+slot.x+16<=screen.width,"Military slot overflows "+scale);
        }
        screen.resize(oldWidth,oldHeight);
        System.out.println("MILITARY_GUI_SCALE_MATRIX_PASSED");
    }

    private static void advanceRangedClock(Minecraft mc,int clientTick){
        int next=rangedClock+1;
        // A rendered draw can arrive before the integrated server commits its shot.
        boolean waitingForBow=next==240&&(!bowPose||!bowFired);
        boolean waitingForCrossbow=next==375&&(!crossbowPose||!crossbowFired);
        if(!waitingForBow&&!waitingForCrossbow)rangedClock=next;
        verifyRanged(mc,rangedClock);
        if(clientTick%4!=0||next<2||next>375)return;
        boolean bow=next<=240;
        if(bow?bowFired:crossbowFired)return;
        mc.getSingleplayerServer().execute(()->{
            var post=station(player(mc).level());
            var weapon=post.equipment.getItem(0);
            rangedState="weapon="+weapon+", wear="+weapon.getDamageValue()+", arrows="+post.countItem(Items.ARROW);
            if(!weapon.is(bow?Items.BOW:Items.CROSSBOW)||weapon.getDamageValue()==0)return;
            if(bow)bowFired=true;
            else crossbowFired=true;
        });
    }

    private static UUID spawnRangedTarget(ServerLevel level){
        var target=net.minecraft.world.entity.EntityType.COW.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        target.setNoAi(true);
        target.setPos(POST.getX()+5.5,POST.getY(),POST.getZ()+.5);
        target.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(80);
        target.setHealth(80);
        check(level.addFreshEntity(target),"Ranged target did not spawn");
        return target.getUUID();
    }

    private static void verifyRanged(Minecraft mc,int tick){
        var server=mc.getSingleplayerServer();
        if(tick==0){
            check(finished,"Military finish marker missing");
            server.execute(()->{
                var player=player(mc);
                var level=player.level();
                var station=station(level);
                if(!(level.getEntity(worker) instanceof Villager soldier))throw new IllegalStateException("Cured soldier missing");
                savedWeapon=station.equipment.getItem(0);
                br.com.kraftcity.military.MilitaryRole.assign(station,br.com.kraftcity.military.MilitaryRole.ARCHER);
                // Stock sorting can move the original arrows to another slot.
                savedAmmo=station.removeItemType(Items.ARROW,Integer.MAX_VALUE);
                check(savedAmmo.getCount()==16,"Original military ammo was not preserved for the ranged scene");
                soldier.setPos(Vec3.atBottomCenterOf(POST.above()));
                player.teleportTo(level,POST.getX()+3.5,POST.getY()+1,POST.getZ()+6.5, java.util.Set.of(),180,15, true);
                enemy=spawnRangedTarget(level);
                Military.select(station,net.minecraft.world.entity.EntityType.COW,true);
                station.equipment.setItem(0,new ItemStack(Items.BOW));
                check(station.addItem(new ItemStack(Items.ARROW,16)).isEmpty(),"Could not stock the bow fixture");
                Military.clearTask(soldier,station);
            });
        }
        // The client may miss a short active-use packet while catching up after
        // curing the villager. Observe multiple draw windows before switching weapons.
        if(tick>=2&&tick<240&&!bowPose&&watchAim(mc,Items.BOW)){
            capture(mc,"visual-military-bow.png");
            bowPose=true;
        }
        if(tick==240){
            check(bowPose,"Bow aiming pose did not synchronize");
            server.execute(()->{
                var player=player(mc);
                var level=player.level();
                var station=station(level);
                var soldier=(Villager)level.getEntity(worker);
                int shots=station.equipment.getItem(0).getDamageValue();
                check(shots>0&&station.countItem(Items.ARROW)==16-shots,"Physical bow shot, ammo and wear did not agree");
                check(station.military.getLongOr("bowReadyAt", 0L)>0,"Bow did not record a cooldown after shooting");
                station.military.putLong("visual_bow_ready",station.military.getLongOr("bowReadyAt", 0L));
                var oldTarget=level.getEntity(enemy);
                if(oldTarget!=null)oldTarget.discard();
                enemy=spawnRangedTarget(level);
                soldier.setPos(Vec3.atBottomCenterOf(POST.above()));
                station.equipment.setItem(0,new ItemStack(Items.CROSSBOW));
                station.removeItemType(Items.ARROW,Integer.MAX_VALUE);
                check(station.addItem(new ItemStack(Items.ARROW,16)).isEmpty(),"Could not stock the crossbow fixture");
                Military.clearTask(soldier,station);
            });
        }
        if(tick>=242&&tick<375&&!crossbowPose&&watchAim(mc,Items.CROSSBOW)){
            capture(mc,"visual-military-crossbow.png");
            crossbowPose=true;
        }
        if(tick==375){
            check(crossbowPose,"Crossbow loading pose did not synchronize");
            server.execute(()->{
                var player=player(mc);
                var level=player.level();
                var station=station(level);
                var target=level.getEntity(enemy);
                int shots=station.equipment.getItem(0).getDamageValue();
                check(shots>0&&station.countItem(Items.ARROW)==16-shots,"Physical crossbow shot, ammo and wear did not agree");
                if(target!=null)target.discard();
                Military.select(station,net.minecraft.world.entity.EntityType.COW,false);
                station.equipment.setItem(0,savedWeapon);
                br.com.kraftcity.military.MilitaryRole.assign(station,br.com.kraftcity.military.MilitaryRole.WARRIOR);
                station.removeItemType(Items.ARROW,Integer.MAX_VALUE);
                check(station.addItem(savedAmmo).isEmpty(),"Could not restore the original military ammunition");
                Military.clearTask((Villager)level.getEntity(worker),station);
                var warrior=WorkforceData.get(level).progress(worker,br.com.kraftcity.military.MilitaryRole.WARRIOR.historyKey());
                long kills=warrior.kills();
                check(kills==1 && warrior.xp()==station.military.getLongOr("visual_xp", 0L),
                    "The Warrior ledger lost its melee kill or absorbed the Archer's experience");
                station.military.putLong("visual_kills",kills);
                station.military.putInt("visual_level",Military.level(level,worker));
                station.setChanged();
                verifyDeathNotices(level,player);
                System.out.println("MILITARY_RANGED_GRAPHICS_AND_AMMO_PASSED");
            });
        }
        if(tick==390){
            check(fallNotices==1&&creeperNotices==1,"Expected a single definitive notice for fall and Creeper");
            System.out.println("MILITARY_DEATH_CHAT_PASSED");
        }
        if(tick>=390)verifyAppearance(mc,tick-390);
    }

    private static void verifyAppearance(Minecraft mc,int tick){
        var bed=HOME.east().south(3).above();
        if(tick==0)mc.getSingleplayerServer().execute(()->{
            var p=player(mc);
            var level=p.level();
            var v=(Villager)level.getEntity(worker);
            v.setNoAi(true);
            // The lethal-zombie fixture legitimately wore out the initial iron armor.
            var station=station(level);
            station.equipment.setItem(2,new ItemStack(Items.IRON_HELMET));
            station.equipment.setItem(3,new ItemStack(Items.IRON_CHESTPLATE));
            station.equipment.setItem(4,new ItemStack(Items.CHAINMAIL_LEGGINGS));
            station.equipment.setItem(5,new ItemStack(Items.DIAMOND_BOOTS));
            Military.bind(station,v);
            v.snapTo(POST.getX()+.5,POST.getY()+1,POST.getZ()+.5,0,0);
            v.setYBodyRot(0);v.setYHeadRot(45);v.setXRot(-25);
            p.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
            p.teleportTo(level,POST.getX()+.5,POST.getY()+1,POST.getZ()+4.5, java.util.Set.of(),180,0, true);
        });
        if(tick==18){
            var actors=mc.level.getEntitiesOfClass(Villager.class,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(POST)).inflate(12),v->v.getUUID().equals(worker));
            check(actors.size()==1&&WorkerPose.profession(actors.get(0))==Profession.SOLDIER,"Cured profession label did not recover");
            capture(mc,"visual-military-helmet-head-turn.png");
        }
        if(tick==24)mc.getSingleplayerServer().execute(()->{
            var p=player(mc);
            var level=p.level();
            var v=(Villager)level.getEntity(worker);
            var head=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING,Direction.NORTH);
            level.setBlockAndUpdate(bed.south(),head);
            level.setBlockAndUpdate(bed,head.setValue(BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.HEAD));
            var station=station(level);
            station.military.putString("shift","DAY");
            station.setChanged();
            v.startSleeping(bed);
            v.setNoAi(false);
            level.setWeatherParameters(0,2400,true,true);
            p.teleportTo(level,bed.getX()+3.25,bed.getY()+.75,bed.getZ()+1.25, java.util.Set.of(),106,26, true);
        });
        if(tick==45){
            var actors=mc.level.getEntitiesOfClass(Villager.class,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(bed)).inflate(4),v->v.getUUID().equals(worker));
            check(actors.size()==1&&actors.get(0).isSleeping(),"Armor screenshot was not taken in sleeping pose");
            var soldier=actors.get(0);
            for(var slot:List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET))
                check(!soldier.getItemBySlot(slot).isEmpty(),"Sleeping equipment missing "+slot);
            capture(mc,"visual-military-armor-sleep.png");
        }
        if(tick==48&&!Boolean.getBoolean("kraftcity.militaryVisualOnly"))
            mc.getSingleplayerServer().execute(()->GateRestartVisualCheck.prepare(mc.getSingleplayerServer().overworld()));
        if(tick==56){
            System.out.println("MILITARY_HEAD_AND_SLEEP_ARMOR_PASSED");
            mc.stop();
        }
    }

    private static void verifyDeathNotices(ServerLevel level,ServerPlayer player){
        var data=ResidenceData.get(level);
        var anchor=(br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)level.getBlockEntity(HOME);
        check(anchor.setSize(13),"Notice fixture housing capacity");
        for(int i=0;i<2;i++){
            var resident=net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            resident.setAge(0);resident.setNoAi(true);
            resident.setPos(Vec3.atBottomCenterOf(HOME.south().above()));
            level.addFreshEntity(resident);
            check(data.link(level,HOME,resident).equals("ok"),"Notice fixture home");
            data.renameResident(resident.getUUID(),i==0?"Validação de queda":"Validação de Creeper");
            var post=POST.north(13+2*i);
            level.setBlock(post,WorkModule.MILITARY.get().defaultBlockState(),3);
            var station=((WorkBlockEntity)level.getBlockEntity(post)).station();
            station.setItem(31,new ItemStack(Items.EMERALD,15));
            var employer=br.com.kraftcity.compat.WorkerActor.get(level,new com.mojang.authlib.GameProfile(UUID.randomUUID(),"DeathNotice"));
            employer.setPos(Vec3.atBottomCenterOf(post.above()));
            resident.setPos(employer.position());
            check(Employment.hire(employer,station,resident.getUUID(),Profession.SOLDIER).equals("ok"),"Notice fixture hire");
            var source=i==0?net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().overworld().damageSources().fall()
                :level.damageSources().explosion(net.minecraft.world.entity.EntityType.CREEPER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND), null);
            resident.hurtServer((net.minecraft.server.level.ServerLevel) resident.level(), source,1000);
            check(!resident.isAlive()&&station.worker==null,"Definitive death retained employee");
        }
    }

    private static boolean watchAim(Minecraft mc,Item weapon){
        return mc.level.getEntitiesOfClass(Villager.class,mc.player.getBoundingBox().inflate(24),villager->
            villager.getUUID().equals(worker)&&villager.getMainHandItem().is(weapon)&&villager.isUsingItem()
            &&villager.getUsedItemHand()==InteractionHand.MAIN_HAND
            &&br.com.kraftcity.employment.client.WorkerPose.soldier(villager)).stream().anyMatch(villager->{
                var right=new net.minecraft.client.model.geom.ModelPart(List.of(),Map.of());
                var left=new net.minecraft.client.model.geom.ModelPart(List.of(),Map.of());
                br.com.kraftcity.employment.client.WorkerPose.aim(villager,right,left);
                return right.xRot<-.3F&&left.xRot<-.3F;
            });
    }

    public static void verifyRestore(ServerLevel l){var s=station(l);check(s.active&&s.worker!=null&&s.profession==Profession.SOLDIER&&s.getItem(31).isEmpty()&&s.military.getBooleanOr("visual_passed", false),"Military saved contract");check(l.getEntity(s.worker) instanceof Villager&&ResidenceData.get(l).owner(s.worker)!=null,"Military saved identity/home");check(s.equipment.getItem(0).is(Items.IRON_SWORD)&&s.equipment.getItem(0).getDamageValue()==s.military.getIntOr("visual_wear", 0)&&s.equipment.getItem(1).is(Items.SHIELD)&&s.countItem(Items.ARROW)==16,"Military gear or retained daytime stock did not survive restart");check(WorkforceData.get(l).progress(s.worker,br.com.kraftcity.military.MilitaryRole.WARRIOR.historyKey()).xp()==s.military.getLongOr("visual_xp", 0L)&&Military.mode(s)==Military.Mode.GUARD&&Military.shift(s)==Military.Shift.DAY&&!Military.selected(s,net.minecraft.world.entity.EntityType.CREEPER),"Military progression/mode/shift save");var chestPos=POST.west(2).south(2);
        check(br.com.kraftcity.logistics.DiscardBinding.boundPosition(l,s)==null
            &&l.getBlockEntity(chestPos) instanceof net.minecraft.world.level.block.entity.BarrelBlockEntity barrel
            &&barrel.isEmpty(),"Unbound barrel received stock before or after reopening");
        check(s.military.getLongOr("visual_kills", 0L)>0
            &&WorkforceData.get(l).progress(s.worker,br.com.kraftcity.military.MilitaryRole.WARRIOR.historyKey()).kills()==s.military.getLongOr("visual_kills", 0L)
            &&Military.level(l,s.worker)==s.military.getIntOr("visual_level", 0),"Soldier kill ledger or level lost on restart");
        check(s.military.getLongOr("visual_bow_ready", 0L)>0
            &&s.military.getLongOr("bowReadyAt", 0L)==s.military.getLongOr("visual_bow_ready", 0L),"Bow cooldown lost on restart");
        check(l.getEntity(s.worker) instanceof Villager resting&&resting.isSleeping()
            &&resting.getSleepingPos().filter(HOME.east().south(3).above()::equals).isPresent(),
            "Sleeping military pose or bed did not survive reopening");
        check(l.isThundering(),"Storm did not survive reopening");
        System.out.println("MILITARY_WORLD_RESTART_PASSED");
        // Resume the clear-weather commerce and builder phases after the storm checkpoint.
        l.setWeatherParameters(12000,0,false,false);
        l.setRainLevel(0);
        l.setThunderLevel(0);
    }
}
