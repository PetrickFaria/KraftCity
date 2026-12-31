package br.com.kraftcity.test;

import net.minecraft.core.registries.BuiltInRegistries;

import br.com.kraftcity.compat.WorkerActor;
import br.com.kraftcity.military.*;
import br.com.kraftcity.equipment.MaterialEquipment;
import br.com.kraftcity.employment.*;
import br.com.kraftcity.workforce.WorkforceData;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.data.ResidenceData;
import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.monster.*;
import net.minecraft.world.entity.projectile.*;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.entity.monster.skeleton.Skeleton;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.effect.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.*;
import net.minecraft.world.damagesource.DamageSource;
import br.com.kraftcity.test.GameTest;

public final class MilitaryGameTests {
    private record F(ServerLevel l,EmploymentData.Station s,Villager v,ServerPlayer player,BlockPos home,BlockPos p){}
    private static void check(boolean v,String m){if(!v)throw new GameTestAssertException(net.minecraft.network.chat.Component.literal(m), 0);}
    @GameTest(structure="residenciasaldeoes:empty", maxTicks=65, environment="residenciasaldeoes:batch/military_revision_specialties")
    public static void military_revision_specialization_payments_gear_and_migration(GameTestHelper h) {
        var f=fixture(h,24,BlockPos.ZERO,MilitaryRole.ARCHER);
        check(f.s.getItem(31).getCount()==15&&MilitaryRole.of(f.s)==MilitaryRole.ARCHER,"Archer price or assignment");
        var sword=new ItemStack(Items.IRON_SWORD);
        f.s.equipment.setItem(0,sword);
        Military.bind(f.s,f.v);
        check(f.v.getMainHandItem().isEmpty()&&f.s.equipment.getItem(0)==sword,"Archer used or lost an incompatible sword");
        var crossbow=new ItemStack(Items.CROSSBOW);
        f.s.equipment.setItem(0,crossbow);
        Military.bind(f.s,f.v);
        check(f.v.getMainHandItem().is(Items.CROSSBOW),"Archer rejected a crossbow");
        f.s.military.remove("role");
        WorkforceData.get(f.l).setProgress(f.v.getUUID(),Profession.SOLDIER.id(),3,750);
        var saved=EmploymentData.load(EmploymentData.get(f.l).save(new CompoundTag())).station(f.s.id);
        check(saved.worker.equals(f.v.getUUID())&&MilitaryRole.of(saved)==MilitaryRole.ARCHER
                &&saved.equipment.getItem(0).is(Items.CROSSBOW)&&Military.level(f.l,f.v.getUUID())==3,"Archer migration lost assignment, gear or level");
        MilitaryRole.assign(f.s,MilitaryRole.WARRIOR);
        Military.bind(f.s,f.v);
        check(f.v.getMainHandItem().isEmpty(),"Warrior used a crossbow");
        f.v.discard();
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=65, environment="residenciasaldeoes:batch/military_revision_specialties")
    public static void military_role_rehire_restores_exact_independent_careers(GameTestHelper h) {
        var f = fixture(h,25,BlockPos.ZERO,MilitaryRole.WARRIOR);
        var id = f.v.getUUID();
        var data = WorkforceData.get(f.l);
        data.setProgress(id,MilitaryRole.WARRIOR.historyKey(),4,175283);
        data.recordMilitaryWork(id,MilitaryRole.WARRIOR.historyKey(),13,true);
        check(Employment.dismiss(f.player,f.s,Employment.epoch(f.s)),"Warrior dismissal");
        f.s.setItem(31,ItemStack.EMPTY);
        check(Employment.hireMilitary(f.player,f.s,id,MilitaryRole.ARCHER).equals("payment"),"First Archer contract was free");
        f.s.setItem(31,new ItemStack(Items.EMERALD,15));
        check(Employment.hireMilitary(f.player,f.s,id,MilitaryRole.ARCHER).equals("ok") && f.s.getItem(31).isEmpty()
                && Military.level(f.l,id)==1,"Archer did not start at level one for normal cost");
        data.setProgress(id,MilitaryRole.ARCHER.historyKey(),3,9317);
        check(Employment.dismiss(f.player,f.s,Employment.epoch(f.s)),"Archer dismissal");
        f.s.setItem(31,new ItemStack(Items.EMERALD,25));
        check(Employment.hireMilitary(f.player,f.s,id,MilitaryRole.KNIGHT).equals("ok") && f.s.getItem(31).isEmpty()
                && Military.level(f.l,id)==1,"Knight did not start at level one for normal cost");
        data.setProgress(id,MilitaryRole.KNIGHT.historyKey(),2,157);
        check(Employment.dismiss(f.player,f.s,Employment.epoch(f.s)),"Knight dismissal");
        var other=f.p.east(3);
        f.l.setBlock(other,WorkModule.MILITARY.get().defaultBlockState(),3);
        var separate=((WorkBlockEntity)f.l.getBlockEntity(other)).station();
        check(Employment.hireMilitary(f.player,separate,id,MilitaryRole.WARRIOR).equals("ok")
                && Military.level(f.l,id)==4,"Warrior could not resume freely at a different post");
        check(Employment.dismiss(f.player,separate,Employment.epoch(separate))
                && Employment.hireMilitary(f.player,separate,id,MilitaryRole.ARCHER).equals("ok")
                && Military.level(f.l,id)==3,"Archer could not resume freely at a different post");
        var restored=WorkforceData.load(data.save(new CompoundTag()));
        check(restored.progress(id,MilitaryRole.WARRIOR.historyKey()).equals(new WorkforceData.Progress(4,175296,0,1))
                && restored.progress(id,MilitaryRole.ARCHER.historyKey()).equals(new WorkforceData.Progress(3,9317))
                && restored.progress(id,MilitaryRole.KNIGHT.historyKey()).equals(new WorkforceData.Progress(2,157)),
                "Specialty histories changed on save or rehire");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=65, environment="residenciasaldeoes:batch/military_revision_specialties")
    public static void legacy_military_progress_adopts_only_the_active_specialty(GameTestHelper h) {
        var f=fixture(h,25,BlockPos.ZERO,MilitaryRole.ARCHER);
        var id=UUID.randomUUID();
        var data=new WorkforceData();
        var job=Profession.SOLDIER.id();
        var post=new br.com.kraftcity.workforce.Workstation(job,f.l.dimension(),f.p);
        data.put(new br.com.kraftcity.workforce.WorkerRecord(id,java.util.Optional.of(job),4,
                java.util.Optional.of(post),java.util.Optional.empty(),List.of()));
        data.setProgress(id,job,4,156789);
        data.recordSoldierKill(id);
        var loaded=WorkforceData.load(data.save(new CompoundTag()));
        loaded.migrateMilitary(id,MilitaryRole.ARCHER);
        loaded.migrateMilitary(id,MilitaryRole.WARRIOR);
        check(loaded.progress(id,MilitaryRole.ARCHER.historyKey()).equals(new WorkforceData.Progress(4,156789,0,1))
                && loaded.progress(id,MilitaryRole.WARRIOR.historyKey()).level()==0
                && loaded.progress(id,MilitaryRole.KNIGHT.historyKey()).level()==0,"Legacy experience leaked across roles");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=500, environment="residenciasaldeoes:batch/military_revision_shared_health")
    public static void military_revision_knight_and_horse_share_damage_healing_and_death(GameTestHelper h) {
        var f=fixture(h,25,BlockPos.ZERO,MilitaryRole.KNIGHT);
        check(f.s.getItem(31).getCount()==5,"Knight was not charged 25 emeralds");
        mode(f, Military.Mode.GUARD);
        f.s.military.putString("shift","INTEGRAL");
        f.v.setHealth(21);
        f.v.setNoAi(false);
        var horse = new net.minecraft.world.entity.animal.equine.Horse[1];
        h.startSequence().thenWaitUntil(()-> {
            check(f.v.getVehicle() instanceof net.minecraft.world.entity.animal.equine.Horse,
                "Knight did not mount: "+f.v.position()+" "+f.s.military);
            horse[0]=(net.minecraft.world.entity.animal.equine.Horse)f.v.getVehicle();
        }).thenExecute(()->{
            check(f.v.getMaxHealth()==21&&horse[0].getMaxHealth()==21&&horse[0].getHealth()==21,
                "The health reserves do not agree");
            var source=f.l.damageSources().generic();
            horse[0].hurtServer(f.l,source,3);
            f.v.invulnerableTime=0;
            f.v.hurtServer(f.l,source,3);
            check(f.v.getHealth()==18&&horse[0].getHealth()==18,"One attack damaged both halves twice");
            horse[0].heal(2);
            check(f.v.getHealth()==20&&horse[0].getHealth()==20,"Mount healing did not restore the shared reserve");
        }).thenIdle(21).thenExecute(()->{
            f.v.hurtServer(f.l,f.l.damageSources().generic(),4);
            check(f.v.getHealth()==16,"Rider damage did not reduce the shared reserve");
        }).thenIdle(1).thenExecute(()->{
            check(horse[0].getHealth()==f.v.getHealth(),"Rider injury did not propagate to horse");
            var saved=EmploymentData.load(EmploymentData.get(f.l).save(new CompoundTag())).station(f.s.id);
            check(MilitaryRole.of(saved)==MilitaryRole.KNIGHT
                &&saved.military.read("horse",UUIDUtil.CODEC).orElseThrow().equals(horse[0].getUUID()),"Mounted association did not survive serialization");
            f.v.invulnerableTime=0;
            horse[0].hurtServer(f.l,f.l.damageSources().generic(),1000);
        }).thenWaitUntil(()->check(!f.v.isAlive()&&!horse[0].isAlive(),"Mount and rider did not die together")).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=500, environment="residenciasaldeoes:batch/military_revision_lance")
    public static void military_revision_knight_attacks_with_lance_then_with_horse(GameTestHelper h) {
        var workshop = h.absolutePos(new BlockPos(8, 25, 8));
        for (var tile : BlockPos.betweenClosed(workshop.offset(-12, 0, -12), workshop.offset(12, 0, 12)))
            h.getLevel().setBlockAndUpdate(tile, Blocks.STONE.defaultBlockState());
        var f=fixture(h,25,BlockPos.ZERO,MilitaryRole.KNIGHT);
        clearTestHostiles(f);
        var lance=new ItemStack(Items.IRON_SPEAR);
        f.s.equipment.setItem(0,lance);
        f.v.setNoAi(false);
        var targets=new LivingEntity[2];
        var wall=new ArrayList<BlockPos>();
        h.startSequence().thenWaitUntil(()->check(f.v.getVehicle() instanceof net.minecraft.world.entity.animal.equine.Horse,
                "Knight did not mount for combat")).thenExecute(()->{
            var mount = f.v.getVehicle();
            var obstruction = mount.blockPosition().east(3);
            for (var pos : BlockPos.betweenClosed(obstruction.north(), obstruction.south().above(2))) {
                wall.add(pos.immutable());
                f.l.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            }
            var target=mob(f,EntityType.ZOMBIE,2);
            target.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.IRON_HELMET));
            target.setPos(mount.position().add(7,0,0));
            check(mount instanceof LivingEntity horse && !horse.hasLineOfSight(target), "Mounted obstacle did not block the direct attack");
            targets[0]=target;
            f.v.hurtServer(f.l,f.l.damageSources().mobAttack(target),1);
        }).thenWaitUntil(()->check(targets[0].getHealth()<targets[0].getMaxHealth()&&lance.getDamageValue()>0,
                "Knight's lance did not cause damage and wear: rider=" + f.v.position() + " vehicle=" + f.v.getVehicle()
                    + " target=" + targets[0].position() + " hp=" + targets[0].getHealth()
                    + " orders=" + f.s.military)).thenExecute(()->{
            targets[0].discard();
            for (var pos : wall) f.l.removeBlock(pos,false);
            f.s.equipment.setItem(0,ItemStack.EMPTY);
            var target=mob(f,EntityType.ZOMBIE,2);
            target.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.IRON_HELMET));
            target.setPos(f.v.getVehicle().position().add(1.9,0,0));
            targets[1]=target;
            check(f.v.hasLineOfSight(target), "Open approach was blocked by the spear fixture");
        }).thenWaitUntil(()->check(f.v.getVehicle() instanceof net.minecraft.world.entity.animal.equine.Horse horse
                && horse.isStanding() && targets[1].getHealth()==targets[1].getMaxHealth(),
                "Mount did not rear before the impact: target=" + targets[1].getHealth()
                    + " rider=" + f.v.position() + " mount=" + f.v.getVehicle()
                    + " attackAt=" + f.s.military.getLongOr("attackAt", 0L))).thenWaitUntil(()->check(targets[1].getHealth()<targets[1].getMaxHealth()&&f.v.getMainHandItem().isEmpty(),
                "Unarmed mount did not damage its target")).thenExecute(()->{
            targets[1].discard();
            var mount = f.v.getVehicle();
            check(mount != null, "Knight dismounted while routing around an obstacle");
            mount.kill(f.l);
            check(!mount.isAlive() && !f.v.isAlive(), "Forced death left an independent horse or rider");
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=1200,
            environment="residenciasaldeoes:batch/knight_charge_kick_retarget")
    public static void knight_charges_kicks_with_a_shield_loots_and_centers(GameTestHelper h) {
        var island=new IsolatedGameTestArea(h,new BlockPos(526336,0,155648));
        var origin=h.absolutePos(new BlockPos(8,34,8)).offset(island.offset);
        island.include(origin.offset(-16,0,-16),origin.offset(16,2,16));
        island.whenReady(h,()->{
            for (var tile:BlockPos.betweenClosed(origin.offset(-13,0,-13),origin.offset(13,0,13)))
                h.getLevel().setBlockAndUpdate(tile,Blocks.STONE.defaultBlockState());
            var f=fixture(h,34,island.offset,MilitaryRole.KNIGHT);
            clearTestHostiles(f);
            mode(f,Military.Mode.GUARD);
            f.s.military.putString("shift","INTEGRAL");
            f.s.equipment.setItem(1,new ItemStack(Items.SHIELD));
            f.v.setNoAi(false);
            var center=Vec3.atBottomCenterOf(f.p.above());
            var mount=new net.minecraft.world.entity.animal.equine.Horse[1];
            var foes=new LivingEntity[2];
            var loot=new net.minecraft.world.entity.item.ItemEntity[1];
            var sprinting=new boolean[2];
            h.startSequence().thenWaitUntil(()->{
                if (f.v.getVehicle() instanceof net.minecraft.world.entity.animal.equine.Horse horse)
                    mount[0]=horse;
                check(mount[0]!=null && mount[0].position().distanceTo(center)<.075,"The mounted guard never centered");
            }).thenExecute(()->{
                var horse=mount[0];
                horse.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED).setBaseValue(.16);
                foes[0]=mob(f,EntityType.ZOMBIE,3);
                foes[0].setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.IRON_HELMET));
                foes[0].setPos(center.add(7.5,0,0));
                f.v.setLastHurtByMob(foes[0]);
                f.s.military.store("target",UUIDUtil.CODEC,foes[0].getUUID());
            }).thenWaitUntil(()->{
                var horse=mount[0];
                // An ordinary Warrior's 0.75 navigation multiplier gives 0.375 at the villager's base speed.
                sprinting[0]|=horse.isSprinting() && horse.distanceToSqr(foes[0])>8
                        && horse.getSpeed()>.40F;
                check(horse.isStanding() && foes[0].getHealth()==foes[0].getMaxHealth(),"The horse did not rear before damage: hp="+foes[0].getHealth()+" horse="+horse.position()
                                +" target="+foes[0].position()+" orders="+f.s.military);
            }).thenExecute(()->{
                check(sprinting[0],"The horse failed to charge at mounted sprint speed");
                check(f.v.getMainHandItem().isEmpty() && f.v.getOffhandItem().is(Items.SHIELD),"Shield-only fixture missing");
                foes[1]=mob(f,EntityType.ZOMBIE,4);
                foes[1].setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.IRON_HELMET));
                foes[1].setPos(mount[0].position().add(-1.8,0,0));
                f.v.setLastHurtByMob(foes[1]);
                f.s.military.store("target",UUIDUtil.CODEC,foes[1].getUUID());
            }).thenWaitUntil(()->{
                check(f.v.getVehicle()==mount[0],"The attacker dismounted");
                check(foes[0].getHealth()<foes[0].getMaxHealth(),"The committed kick was lost when threat priority changed");
            }).thenWaitUntil(()->{
                check(f.v.getVehicle()==mount[0],"The attacker dismounted after the first blow");
                check(foes[1].getHealth()<foes[1].getMaxHealth(),"The horse did not continue attacking the next threat");
            }).thenExecute(()->{
                foes[0].discard();
                foes[1].discard();
                var place=center.add(-6,0,0);
                loot[0]=new net.minecraft.world.entity.item.ItemEntity(f.l,place.x,place.y,place.z,new ItemStack(Items.SLIME_BALL,4));
                loot[0].getPersistentData().putBoolean("KraftCityCombatLoot",true);
                loot[0].setNoPickUpDelay();
                f.l.addFreshEntity(loot[0]);
            }).thenWaitUntil(()->{
                var horse=mount[0];
                sprinting[1]|=horse.isSprinting() && horse.distanceToSqr(loot[0])>5 && horse.getSpeed()>.40F;
                check(!loot[0].isAlive() && f.s.getItem(0).is(Items.SLIME_BALL) && f.s.getItem(0).getCount()==4,
                        "The horse did not reach the drop and transfer it exactly once");
            }).thenWaitUntil(()->{
                check(f.v.getVehicle()==mount[0] && mount[0].position().distanceTo(center)<.075,
                        "The horse did not return to the center with the rider");
            }).thenIdle(35).thenExecute(()->{
                check(sprinting[1],"The horse walked to the drops");
                check(!mount[0].isSprinting() && mount[0].position().distanceTo(center)<.075,
                        "Idle guard drifted or kept sprinting");
                f.v.discard();
                island.release();
            }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=1800,
            environment="residenciasaldeoes:batch/knight_logistics_sequence")
    public static void knight_collects_blacklist_drops_after_interrupting_combat_then_deposits_and_centers(GameTestHelper h) {
        var island = new IsolatedGameTestArea(h,new BlockPos(532480,0,155648));
        var origin = h.absolutePos(new BlockPos(8,34,8)).offset(island.offset);
        island.include(origin.offset(-18,0,-18),origin.offset(18,3,18));
        island.whenReady(h, () -> {
            for (var tile : BlockPos.betweenClosed(origin.offset(-17,0,-17),origin.offset(17,0,17)))
                h.getLevel().setBlockAndUpdate(tile, Blocks.STONE.defaultBlockState());
            var f = fixture(h,34,island.offset,MilitaryRole.KNIGHT);
            clearTestHostiles(f);
            var center = Vec3.atBottomCenterOf(f.p.above());
            var chestPos = f.p.east(4).south(4).above();
            f.l.setBlockAndUpdate(chestPos, Blocks.BARREL.defaultBlockState());
            linkMilitaryBarrel(f,f.s,chestPos);
            var chest = (net.minecraft.world.Container) f.l.getBlockEntity(chestPos);
            mode(f,Military.Mode.GUARD);
            f.s.military.putString("shift","INTEGRAL");
            f.s.equipment.setItem(1,new ItemStack(Items.SHIELD));
            f.v.setNoAi(false);
            var mount = new net.minecraft.world.entity.animal.equine.Horse[1];
            var enemy = new LivingEntity[1];
            var stock = new net.minecraft.world.entity.item.ItemEntity[2];
            var pursuing = new boolean[1];
            var departed = new boolean[1];
            var prematureReturn = new boolean[1];
            h.onEachTick(() -> {
                if (mount[0] == null || stock[0] == null) return;
                double fromPost = mount[0].distanceToSqr(center);
                departed[0] |= fromPost > 4;
                if (departed[0] && fromPost < .007 && (stock[0].isAlive() || stock[1].isAlive()
                        || chest.countItem(Items.SLIME_BALL) < 7)) prematureReturn[0] = true;
            });
            h.startSequence().thenWaitUntil(() -> {
                check(f.v.getVehicle() instanceof net.minecraft.world.entity.animal.equine.Horse horse
                        && horse.distanceToSqr(center)<.006, "Knight did not center before duty");
                mount[0]=(net.minecraft.world.entity.animal.equine.Horse)f.v.getVehicle();
            }).thenExecute(() -> {
                stock[0] = cityLoot(f.l, f.p.west(12).above(), Items.SLIME_BALL, 3);
                stock[1] = cityLoot(f.l, f.p.west(8).south(7).above(), Items.SLIME_BALL, 4);
            }).thenWaitUntil(() -> {
                pursuing[0] |= mount[0].isSprinting();
                check(pursuing[0] && mount[0].distanceToSqr(center)>4 && stock[0].isAlive() && stock[1].isAlive(),
                        "Knight did not sprint toward the loose, unmarked table drops");
            }).thenExecute(() -> {
                enemy[0] = mob(f,EntityType.ZOMBIE,3);
                enemy[0].setPos(mount[0].position().add(4,0,0));
                enemy[0].setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.IRON_HELMET));
                enemy[0].setHealth(2);
                f.v.setLastHurtByMob(enemy[0]);
            }).thenWaitUntil(() -> check(!enemy[0].isAlive(), "A threat did not preempt collection"))
                    .thenWaitUntil(() -> check(chest.countItem(Items.SLIME_BALL)==7 && !stock[0].isAlive() && !stock[1].isAlive(),
                            "After combat the mounted guard did not collect and deposit both piles: deposited="+chest.countItem(Items.SLIME_BALL)
                                    +" first="+stock[0].isAlive()+" second="+stock[1].isAlive()+" horse="+mount[0].position()))
                    .thenWaitUntil(() -> {
                        float facing = f.l.getBlockState(f.p).getValue(WorkBlock.FACING).toYRot();
                        check(!mount[0].isSprinting() && mount[0].distanceToSqr(center)<.000001
                                && f.v.getVehicle()==mount[0]
                                && Math.abs(net.minecraft.util.Mth.wrapDegrees(mount[0].getYRot()-facing))<.01F
                                && Math.abs(net.minecraft.util.Mth.wrapDegrees(f.v.getYRot()-facing))<.01F,
                                "Mounted guard did not settle at the center facing the post orientation");
                    }).thenIdle(8).thenExecute(() -> {
                        check(mount[0].distanceToSqr(center)<.000001 && f.v.getVehicle()==mount[0]
                                && !prematureReturn[0] && f.s.countItem(Items.SLIME_BALL)==0
                                && f.v.getOffhandItem().is(Items.SHIELD), "Guard drifted, returned between tasks or lost equipped gear");
                        f.v.discard();
                        island.release();
                    }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=650,
            environment="residenciasaldeoes:batch/knight_guard_approach_reopened")
    public static void knight_stays_mounted_when_the_guard_approach_reopens(GameTestHelper h) {
        var island=new IsolatedGameTestArea(h,new BlockPos(529408,0,155648));
        var origin=h.absolutePos(new BlockPos(8,34,8)).offset(island.offset);
        island.include(origin.offset(-14,0,-14),origin.offset(14,2,14));
        island.whenReady(h,()->{
            for (var tile:BlockPos.betweenClosed(origin.offset(-12,0,-12),origin.offset(12,0,12)))
                h.getLevel().setBlockAndUpdate(tile,Blocks.STONE.defaultBlockState());
            var f=fixture(h,34,island.offset,MilitaryRole.KNIGHT);
            clearTestHostiles(f);
            mode(f,Military.Mode.GUARD);
            f.s.military.putString("shift","INTEGRAL");
            f.v.setNoAi(false);
            var post=f.p.above();
            var center=Vec3.atBottomCenterOf(post);
            var horse=new net.minecraft.world.entity.animal.equine.Horse[1];
            var dismounted=new boolean[1];
            h.startSequence().thenWaitUntil(()->{
                if (f.v.getVehicle() instanceof net.minecraft.world.entity.animal.equine.Horse mount) horse[0]=mount;
                check(horse[0]!=null && horse[0].distanceToSqr(center)<.0056,"Mounted guard not centered initially");
            }).thenExecute(()->{
                horse[0].setPos(center.add(7,0,0));
                horse[0].setOnGround(true);
                f.l.setBlockAndUpdate(post,Blocks.OAK_FENCE.defaultBlockState());
            }).thenIdle(5).thenExecute(()->{
                check(f.v.getVehicle()==horse[0],"The horse parked before reaching the post");
                f.l.removeBlock(post,false);
            }).thenWaitUntil(()->{
                dismounted[0]|=f.v.getVehicle()!=horse[0];
                check(horse[0].distanceToSqr(center)<.0056,"The guard failed to reach the reopened post");
            }).thenIdle(16).thenExecute(()->{
                check(!dismounted[0]&&f.v.getVehicle()==horse[0],"The guard dismounted even though the post reopened");
                check(horse[0].distanceToSqr(center)<.0056,"The mounted guard left the post center");
                f.v.discard();
                island.release();
            }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=650,
            environment="residenciasaldeoes:batch/knight_leaves_chest_corner")
    public static void existing_mounted_guard_recovers_from_the_edge_of_a_chest_cell(GameTestHelper h) {
        var island = new IsolatedGameTestArea(h, new BlockPos(532480, 0, 155648));
        var post = h.absolutePos(new BlockPos(8, 34, 8)).offset(island.offset);
        island.include(post.offset(-8,0,-8), post.offset(20,4,27));
        island.whenReady(h, () -> {
            for (var tile : BlockPos.betweenClosed(post.offset(-7,0,-7), post.offset(19,0,26)))
                h.getLevel().setBlockAndUpdate(tile, Blocks.STONE.defaultBlockState());
            var f = fixture(h, 34, island.offset, MilitaryRole.KNIGHT);
            clearTestHostiles(f);
            mode(f, Military.Mode.GUARD);
            f.s.military.putString("shift", "INTEGRAL");
            f.l.setBlockAndUpdate(post.offset(14,1,22), Blocks.BARREL.defaultBlockState());
            f.l.setBlockAndUpdate(post.offset(14,1,21), Blocks.OAK_PLANKS.defaultBlockState());
            f.v.setNoAi(false);
            var mount = new net.minecraft.world.entity.animal.equine.Horse[1];
            var center = Vec3.atBottomCenterOf(post.above());
            var origin = new Vec3(post.getX()+13.258, center.y, post.getZ()+22.872);
            h.startSequence().thenWaitUntil(() -> {
                if (f.v.getVehicle() instanceof net.minecraft.world.entity.animal.equine.Horse horse) mount[0] = horse;
                check(mount[0] != null && mount[0].distanceToSqr(center) < .0056, "Mounted guard was not at its post");
            }).thenExecute(() -> {
                var horse = mount[0];
                var feet = BlockPos.containing(origin);
                var body = horse.getBoundingBox();
                check(f.l.noBlockCollision(horse, body.move(origin.subtract(horse.position()))),
                        "The saved offset must leave space for the horse");
                check(!f.l.noBlockCollision(horse, body.move(Vec3.atBottomCenterOf(feet).subtract(horse.position()))),
                        "The chest must obstruct a horse at the center of that cell");
                horse.setPos(origin);
                horse.setOnGround(true);
                var safeExit = post.offset(12,1,21);
                try {
                    var approach = br.com.kraftcity.military.MilitaryMount.class.getDeclaredMethod(
                            "clearShortApproach", net.minecraft.server.level.ServerLevel.class,
                            net.minecraft.world.entity.animal.equine.Horse.class, BlockPos.class);
                    approach.setAccessible(true);
                    check((Boolean) approach.invoke(null, f.l, horse, safeExit),
                            "A collision-free exit was rejected because the starting cell's center is obstructed");
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException("Unable to exercise the mounted recovery step", e);
                }
            }).thenWaitUntil(() -> check(mount[0].distanceToSqr(center)<.0056 && f.v.getVehicle()==mount[0],
                    "Mounted guard failed to recover from the chest edge: " + mount[0].position()))
              .thenIdle(12).thenExecute(() -> {
                  check(mount[0].distanceToSqr(center)<.0056 && f.v.getVehicle()==mount[0],
                          "The guard failed to remain at its post with the same mount");
                  f.v.discard();
                  island.release();
              }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=600, environment="residenciasaldeoes:batch/military_revision_patrol_ladder")
    public static void military_revision_archer_leaves_a_guard_tower_to_patrol_and_returns(GameTestHelper h) {
        var f=fixture(h,35,BlockPos.ZERO,MilitaryRole.ARCHER);
        clearTestHostiles(f);
        var shaft=f.p.north();
        var entry=shaft.below(5).north();
        for (var at:BlockPos.betweenClosed(entry.offset(-7,-1,-10),entry.offset(7,-1,6)))
            f.l.setBlockAndUpdate(at,Blocks.STONE.defaultBlockState());
        for (var at:BlockPos.betweenClosed(f.p.offset(-2,0,-2),f.p.offset(2,0,2)))
            if (!at.equals(f.p) && !at.equals(shaft)) f.l.setBlockAndUpdate(at,Blocks.STONE.defaultBlockState());
        f.l.removeBlock(shaft,false);
        var ladder=Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING,Direction.NORTH);
        for (int y=1;y<=5;y++) {
            var rung=shaft.below(y);
            f.l.setBlockAndUpdate(rung.south(),Blocks.STONE.defaultBlockState());
            f.l.setBlockAndUpdate(rung,ladder);
        }
        var door=Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING,Direction.SOUTH);
        f.l.setBlockAndUpdate(entry,door);
        f.l.setBlockAndUpdate(entry.above(),door.setValue(DoorBlock.HALF,net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        mode(f,Military.Mode.GUARD);
        f.s.equipment.setItem(0,new ItemStack(Items.BOW));
        f.s.setItem(0,new ItemStack(Items.ARROW,12));
        f.s.military.putBoolean("meal_return",true);
        f.s.military.putBoolean("guard_order",true);
        f.v.setNoAi(false);
        var menu=new SoldierMenu(17,f.player.getInventory(),f.s,null);
        h.startSequence().thenIdle(5).thenExecute(()->MilitaryNetwork.apply(f.player,menu,0,"FREE"))
            .thenWaitUntil(()->check(f.v.getY()<f.p.getY()-3&&f.v.blockPosition().getZ()<entry.getZ(),
                "Archer did not descend and patrol on the ground: "+f.v.position()+" "+f.s.military))
            .thenExecute(()->MilitaryNetwork.apply(f.player,menu,0,"GUARD"))
            .thenWaitUntil(()->check(f.v.distanceToSqr(Vec3.atBottomCenterOf(f.p.above()))<.01,
                "Archer did not climb back to its original post: "+f.v.position()+" "+f.s.military))
            .thenExecute(()->f.v.discard()).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=1300, environment="residenciasaldeoes:batch/military_logistics_slime")
    public static void military_logistics_guard_collects_real_slime_drops_outside_old_radius(GameTestHelper h) {
        var area = new IsolatedGameTestArea(h, new BlockPos(450560, 0, 155648));
        var origin = h.absolutePos(new BlockPos(8, 32, 8)).offset(area.offset);
        area.include(origin.offset(-6, 0, -6), origin.offset(34, 0, 6));
        area.whenReady(h, () -> {
            var f = fixture(h, 32, area.offset, MilitaryRole.WARRIOR);
            for (var tile : BlockPos.betweenClosed(f.p.offset(-4,-1,-4), f.p.offset(33,-1,4)))
                f.l.setBlockAndUpdate(tile, Blocks.STONE.defaultBlockState());
            clearTestHostiles(f);
            mode(f, Military.Mode.GUARD);
            f.s.military.putString("shift", "INTEGRAL");
            f.s.equipment.setItem(0, new ItemStack(Items.IRON_SWORD));
            var dropSite = Vec3.atBottomCenterOf(f.p.east(29));
            for (int i = 0; i < 8; i++) {
                var slime = EntityType.SLIME.create(f.l, EntitySpawnReason.COMMAND);
                slime.setSize(1, true);
                slime.setNoAi(true);
                var state = ForgeFixtures.saveEntity(slime);
                state.putString("DeathLootTable", "residenciasaldeoes:military_test_slime");
                ForgeFixtures.loadEntity(slime, state);
                slime.setPos(dropSite);
                f.l.addFreshEntity(slime);
                slime.hurtServer(f.l, f.player.damageSources().playerAttack(f.player), 50);
            }
            f.v.setNoAi(false);
            h.startSequence().thenWaitUntil(() -> check(f.s.countItem(Items.SLIME_BALL) == 8,
                    "Guard did not collect all real slime drops beyond 25 blocks: " + f.v.position()))
                .thenWaitUntil(() -> check(f.v.distanceToSqr(Vec3.atBottomCenterOf(f.p.above())) < .005,
                    "Warrior did not return to the original post after slime loot"))
                .thenExecute(() -> { f.v.discard(); area.release(); }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=1100, environment="residenciasaldeoes:batch/military_logistics_ammo")
    public static void military_logistics_reuses_surplus_and_stops_at_fifty(GameTestHelper h) {
        var area = new IsolatedGameTestArea(h, new BlockPos(454656, 0, 155648));
        var origin = h.absolutePos(new BlockPos(8, 35, 8)).offset(area.offset);
        area.include(origin.offset(-5,0,-6), origin.offset(28,0,8));
        area.whenReady(h, () -> {
            var f = fixture(h,35,area.offset,MilitaryRole.ARCHER);
            clearTestHostiles(f);
            for (var tile : BlockPos.betweenClosed(f.p.offset(-4,-1,-6), f.p.offset(26,-1,6)))
                f.l.setBlockAndUpdate(tile, Blocks.STONE.defaultBlockState());
            mode(f,Military.Mode.GUARD);
            f.s.military.putString("shift", "INTEGRAL");
            f.s.equipment.setItem(0,new ItemStack(Items.BOW));
            var own = f.p.east(4).south(2);
            var guest = f.p.east(17).north(2);
            var supplier = f.p.east(19);
            f.l.setBlockAndUpdate(own, Blocks.BARREL.defaultBlockState());
            f.l.setBlockAndUpdate(guest, Blocks.BARREL.defaultBlockState());
            f.l.setBlockAndUpdate(supplier, WorkModule.MILITARY.get().defaultBlockState());
            var peer = ((WorkBlockEntity) f.l.getBlockEntity(supplier)).station();
            linkMilitaryBarrel(f, f.s, own);
            peer.profession = Profession.SOLDIER;
            linkMilitaryBarrel(f, peer, guest);
            var privateStock = (net.minecraft.world.level.block.entity.BarrelBlockEntity) f.l.getBlockEntity(own);
            var sharedStock = (net.minecraft.world.level.block.entity.BarrelBlockEntity) f.l.getBlockEntity(guest);
            sharedStock.setItem(0,new ItemStack(Items.ARROW,64));
            f.s.setItem(0,new ItemStack(Items.ARROW,64));
            f.s.setItem(1,new ItemStack(Items.ARROW,36));
            f.v.setNoAi(false);
            h.startSequence().thenWaitUntil(() -> check(f.s.countItem(Items.ARROW) == 50
                        && privateStock.countItem(Items.ARROW) == 50 && sharedStock.countItem(Items.ARROW) == 64,
                    "Archer did not deposit its fifty surplus arrows"))
                .thenWaitUntil(() -> check(f.v.distanceToSqr(Vec3.atBottomCenterOf(f.p.above())) < .005,
                    "Archer did not return from the deposit"))
                .thenExecute(() -> {
                    f.s.setItem(0, new ItemStack(Items.ARROW,16));
                    f.s.setItem(1, ItemStack.EMPTY);
                    privateStock.clearContent();
                    privateStock.setItem(0,new ItemStack(Items.ARROW,12));
                })
                .thenIdle(115)
                .thenExecute(() -> {
                    check(f.s.countItem(Items.ARROW)==16 && privateStock.countItem(Items.ARROW)==12,
                            "Archer restocked above the threshold");
                    f.s.getItem(0).shrink(1);
                })
                .thenWaitUntil(() -> check(f.s.countItem(Items.ARROW) == 50 && privateStock.isEmpty()
                        && sharedStock.countItem(Items.ARROW) == 41, "A partial withdrawal ended the refill too early"))
                .thenWaitUntil(() -> check(f.v.distanceToSqr(Vec3.atBottomCenterOf(f.p.above())) < .005,
                    "Archer did not return after restocking"))
                .thenExecute(() -> {
                    f.s.setItem(0, new ItemStack(Items.ARROW,27));
                    f.s.setItem(1, ItemStack.EMPTY);
                    sharedStock.clearContent();
                })
                .thenExecute(() -> {
                    var infinite = new ItemStack(Items.BOW);
                    infinite.enchant(ForgeFixtures.enchantment(f.l, Enchantments.INFINITY), 1);
                    f.s.equipment.setItem(0, infinite);
                })
                .thenWaitUntil(() -> check(f.s.countItem(Items.ARROW)==0 && privateStock.countItem(Items.ARROW)==27
                        && sharedStock.isEmpty(), "Infinity did not deposit all physical arrows"))
                .thenWaitUntil(() -> check(f.v.distanceToSqr(Vec3.atBottomCenterOf(f.p.above())) < .005,
                        "Infinity archer did not return from deposit"))
                .thenIdle(80)
                .thenExecute(() -> {
                    check(f.s.countItem(Items.ARROW)==0 && privateStock.countItem(Items.ARROW)==27,
                            "Infinity archer collected ammunition again");
                    f.s.equipment.setItem(0, new ItemStack(Items.BOW));
                })
                .thenWaitUntil(() -> check(f.s.countItem(Items.ARROW)==27 && privateStock.isEmpty(),
                        "Ordinary bow did not restore normal restocking"))
                .thenExecute(() -> { f.v.discard(); area.release(); }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=700, environment="residenciasaldeoes:batch/warrior_wood_priority")
    public static void warrior_leaves_wood_inside_the_lumberjack_area_and_deposits_its_own(GameTestHelper h) {
        var island = new IsolatedGameTestArea(h, new BlockPos(537600,0,155648));
        var origin = h.absolutePos(new BlockPos(8,34,8)).offset(island.offset);
        island.include(origin.offset(-13,0,-13),origin.offset(13,2,13));
        island.whenReady(h, () -> {
            var f = fixture(h,34,island.offset,MilitaryRole.WARRIOR);
            clearTestHostiles(f);
            protectionFloor(f,-12,12);
            mode(f,Military.Mode.GUARD);
            f.s.military.putString("shift","INTEGRAL");
            f.s.equipment.setItem(0,new ItemStack(Items.IRON_SWORD));
            var chestPos = f.p.south(5).above();
            f.l.setBlockAndUpdate(chestPos,Blocks.BARREL.defaultBlockState());
            linkMilitaryBarrel(f,f.s,chestPos);
            var chest = (net.minecraft.world.Container) f.l.getBlockEntity(chestPos);

            var forestPos = f.p.east(8);
            var lumberjack = EntityType.VILLAGER.create(f.l,net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            lumberjack.setAge(0);
            lumberjack.setNoAi(true);
            lumberjack.setPos(Vec3.atBottomCenterOf(forestPos.above()));
            f.l.addFreshEntity(lumberjack);
            check("ok".equals(ResidenceData.get(f.l).link(f.l,f.home,lumberjack)),"Lumberjack residence");
            f.l.setBlockAndUpdate(forestPos,WorkModule.INDUSTRIAL.get().defaultBlockState());
            var forest = ((WorkBlockEntity)f.l.getBlockEntity(forestPos)).station();
            forest.setItem(31,new ItemStack(Items.EMERALD,32));
            f.player.setPos(lumberjack.position());
            check("ok".equals(Employment.hire(f.player,forest,lumberjack.getUUID(),Profession.LUMBERJACK)),"Lumberjack hire");

            var protectedWood = cityLoot(f.l,forestPos.west().above(),Items.OAK_LOG,2);
            var unclaimedWood = cityLoot(f.l,f.p.west(6).above(),Items.OAK_LOG,3);
            recordMobDrops(f.v,protectedWood,unclaimedWood);
            f.v.setNoAi(false);
            h.startSequence().thenWaitUntil(() -> check(chest.countItem(Items.OAK_LOG)==3 && !unclaimedWood.isAlive(),
                    "Warrior did not collect and deposit the wood outside the forest"))
                .thenWaitUntil(() -> check(f.v.distanceToSqr(Vec3.atBottomCenterOf(f.p.above())) < .005,
                        "Warrior did not return after the deposit"))
                .thenExecute(() -> {
                    check(protectedWood.isAlive() && protectedWood.getItem().getCount()==2
                            && f.s.countItem(Items.OAK_LOG)==0 && f.v.getMainHandItem().is(Items.IRON_SWORD),
                            "Warrior took protected wood, retained surplus, or lost its weapon");
                    lumberjack.discard();
                    f.v.discard();
                    island.release();
                }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=100, environment="residenciasaldeoes:batch/military_logistics_infinity")
    public static void military_logistics_infinity_prefers_ordinary_arrows(GameTestHelper h) {
        var f = fixture(h, 33, BlockPos.ZERO, MilitaryRole.ARCHER);
        mode(f, Military.Mode.GUARD);
        var bow = new ItemStack(Items.BOW);
        bow.enchant(ForgeFixtures.enchantment(f.l, Enchantments.INFINITY), 1);
        f.s.equipment.setItem(0, bow);
        f.s.setItem(0, new ItemStack(Items.SPECTRAL_ARROW, 8));
        f.s.setItem(1, new ItemStack(Items.ARROW));
        var enemy = mob(f, EntityType.ZOMBIE, 5);
        enemy.setPos(Vec3.atBottomCenterOf(f.p.east(5).above()));
        for (int n=1;n<=6;n++) f.l.setBlockAndUpdate(f.p.east(n),Blocks.STONE.defaultBlockState());
        Military.bind(f.s,f.v);
        f.s.military.putLong("drawAt", f.l.getGameTime()-30);
        Military.combat(f.l,f.s,f.v,enemy);
        check(f.s.countItem(Items.SPECTRAL_ARROW)==8 && f.s.countItem(Items.ARROW)==1 && bow.getDamageValue()==1,
            "Infinity selected the spectral stack or consumed the ordinary arrow");
        f.s.setItem(0, ItemStack.EMPTY);
        f.s.setItem(1, ItemStack.EMPTY);
        f.s.military.remove("bowReadyAt");
        f.v.getPersistentData().remove("KraftCityBowReadyAt");
        f.s.military.putLong("drawAt", f.l.getGameTime()-30);
        Military.combat(f.l,f.s,f.v,enemy);
        check(bow.getDamageValue()==2 && f.s.countItem(Items.ARROW)==0, "Infinity could not shoot from zero arrows");
        f.s.setItem(0, new ItemStack(Items.SPECTRAL_ARROW,8));
        f.s.military.remove("bowReadyAt");
        f.v.getPersistentData().remove("KraftCityBowReadyAt");
        var crossbow = new ItemStack(Items.CROSSBOW);
        crossbow.enchant(ForgeFixtures.enchantment(f.l, Enchantments.INFINITY), 1);
        f.s.equipment.setItem(0, crossbow);
        Military.bind(f.s,f.v);
        f.s.military.putLong("drawAt", f.l.getGameTime()-30);
        Military.combat(f.l,f.s,f.v,enemy);
        check(f.s.countItem(Items.SPECTRAL_ARROW)==7 && crossbow.getDamageValue()==1, "Infinity applied to a crossbow");
        enemy.discard();
        f.v.discard();
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=200, environment="residenciasaldeoes:batch/creeper_archer")
    public static void charged_creeper_retaliates_against_its_actual_archer(GameTestHelper h) {
        var f = fixture(h, 33, BlockPos.ZERO, MilitaryRole.ARCHER);
        clearTestHostiles(f);
        protectionFloor(f,-10,10);
        mode(f, Military.Mode.GUARD);
        var bow = new ItemStack(Items.BOW);
        bow.enchant(ForgeFixtures.enchantment(f.l, Enchantments.INFINITY), 1);
        f.s.equipment.setItem(0,bow);
        Military.bind(f.s,f.v);
        var creeper = mob(f,EntityType.CREEPER,5);
        creeper.thunderHit(f.l, EntityType.LIGHTNING_BOLT.create(f.l,net.minecraft.world.entity.EntitySpawnReason.COMMAND));
        check(creeper.isPowered(), "The test Creeper was not charged");
        creeper.clearFire();
        creeper.invulnerableTime = 0;
        creeper.setHealth(creeper.getMaxHealth());
        float health = creeper.getHealth();
        double distance = creeper.distanceToSqr(f.v);
        f.s.military.putLong("drawAt", f.l.getGameTime()-30);
        Military.combat(f.l,f.s,f.v,creeper);
        check(bow.getDamageValue()==1 && Military.authorized(f.l,f.s,f.v,creeper),
                "The test archer did not fire an authorized arrow");
        h.startSequence().thenWaitUntil(() ->
            check(creeper.getHealth()<health, "The arrow missed the charged Creeper"))
          .thenExecute(() -> creeper.setNoAi(false))
          .thenWaitUntil(() -> {
            check(creeper.getTarget()==f.v, "The Creeper did not retaliate against the arrow owner");
            check(creeper.distanceToSqr(f.v)<distance-5, "The Creeper did not use its navigation to approach");
        }).thenExecute(() -> {
            MilitaryRole.assign(f.s, MilitaryRole.WARRIOR);
        }).thenWaitUntil(() -> check(creeper.getTarget()!=f.v, "The Creeper retained an invalid retaliation target"))
          .thenExecute(() -> { creeper.discard(); f.v.discard(); }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=100, environment="residenciasaldeoes:batch/military_logistics_mending")
    public static void military_logistics_mending_spends_earned_xp_once_in_every_specialty(GameTestHelper h) {
        var f = fixture(h, 32);
        var weapons = List.of(Items.IRON_SWORD, Items.BOW, Items.CROSSBOW, Items.IRON_SPEAR, MilitaryShields.IRON.get(), Items.IRON_CHESTPLATE);
        for (int index=0;index<weapons.size();index++) {
            MilitaryRole.assign(f.s,switch(index) {
                case 1,2 -> MilitaryRole.ARCHER;
                case 3 -> MilitaryRole.KNIGHT;
                default -> MilitaryRole.WARRIOR;
            });
            int slot = index<4 ? 0 : index==4 ? 1 : 3;
            var gear = new ItemStack(weapons.get(index));
            gear.enchant(ForgeFixtures.enchantment(f.l, Enchantments.MENDING),1);
            gear.setDamageValue(25);
            f.s.equipment.setItem(slot, gear);
            var target = mob(f, EntityType.ZOMBIE, 3);
            var ledger = WorkforceData.get(f.l);
            long before = ledger.progress(f.v.getUUID(), Profession.SOLDIER.id()).xp();
            int reward = target.getExperienceReward(f.l, f.v);
            check(reward > 0, "Mending fixture spawned a mob without XP");
            Military.contribute(f.l, target, f.v.getUUID());
            Military.award(f.l, target, f.v);
            Military.award(f.l, target, f.v);
            int repaired = 25 - gear.getDamageValue();
            long earned = ledger.progress(f.v.getUUID(), Profession.SOLDIER.id()).xp() - before;
            check(repaired == reward*2 && earned == 0 && f.s.equipment.getItem(slot).getDamageValue() == 25-repaired,
                "Mending did not spend the XP once on " + gear.getItem());
            f.s.equipment.setItem(slot, ItemStack.EMPTY);
            target.discard();
        }
        f.v.discard();
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=100, environment="residenciasaldeoes:batch/military_logistics_shields")
    public static void military_logistics_seven_shields_use_equipment_slots_and_six_new_recipes(GameTestHelper h) {
        var f = fixture(h, 22);
        var menu = new SoldierMenu(1, f.player.getInventory(), f.s, null);
        var shields = List.of(Items.SHIELD,MilitaryShields.STONE.get(),MilitaryShields.IRON.get(),MilitaryShields.GOLD.get(),
                MilitaryShields.EMERALD.get(),MilitaryShields.DIAMOND.get(),MilitaryShields.NETHERITE.get());
        boolean standalone = !net.neoforged.fml.ModList.get().isLoaded(MilitaryShields.PASSIVE_SHIELD);
        for (var shield : shields) {
            var stack = new ItemStack(shield);
            check(menu.getSlot(SoldierMenu.GEAR_START+1).mayPlace(stack) && stack.isDamageableItem(), "Shield rejected " + shield);
            var id = BuiltInRegistries.ITEM.getKey(shield);
            var recipe = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, id);
            if (shield != Items.SHIELD)
                check(f.l.getServer().getRecipeManager().byKey(recipe).isPresent() == standalone,
                        "Incorrect shield recipe availability with Passive Shield: " + id);
        }
        f.v.discard();
        h.succeed();
    }


    @GameTest(structure="residenciasaldeoes:empty", maxTicks=1000, environment="residenciasaldeoes:batch/military_logistics_emergency")
    public static void military_logistics_defends_worker_behind_closed_gate_and_door(GameTestHelper h) {
        defendNarrowFarm(h, MilitaryRole.WARRIOR, new BlockPos(458752, 0, 155648));
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=1500, environment="residenciasaldeoes:batch/knight_narrow_farm")
    public static void knight_parks_at_post_to_defend_an_inaccessible_farm(GameTestHelper h) {
        defendNarrowFarm(h, MilitaryRole.KNIGHT, new BlockPos(480256, 0, 155648));
    }

    private static void defendNarrowFarm(GameTestHelper h, MilitaryRole role, BlockPos offset) {
        var area = new IsolatedGameTestArea(h, offset);
        var origin = h.absolutePos(new BlockPos(8, 34, 8)).offset(area.offset);
        area.include(origin.offset(-8,0,-8), origin.offset(24,0,8));
        area.whenReady(h, () -> {
            var f = fixture(h, 34, area.offset, role);
            clearTestHostiles(f);
            mode(f, Military.Mode.GUARD);
            f.s.military.putString("shift","INTEGRAL");
            f.s.equipment.setItem(0,new ItemStack(Items.DIAMOND_SWORD));
            boolean knight = role == MilitaryRole.KNIGHT;
            for (var pos : BlockPos.betweenClosed(f.p.offset(-4,-1,-7),f.p.offset(19,-1,7)))
                f.l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
            for (var pos : BlockPos.betweenClosed(f.p.offset(3,0,-1),f.p.offset(17,2,1)))
                if (pos.getZ()!=f.p.getZ() || pos.getX()==f.p.getX()+17)
                    f.l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
            var gate = f.p.east(6);
            var door = f.p.east(9);
            f.l.setBlockAndUpdate(gate,Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(FenceGateBlock.FACING,Direction.EAST));
            var closed = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING,Direction.EAST);
            f.l.setBlockAndUpdate(door,closed);
            f.l.setBlockAndUpdate(door.above(),closed.setValue(DoorBlock.HALF,
                    net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
            var farmerPost = f.p.east(15);
            f.l.setBlockAndUpdate(farmerPost, WorkModule.PROFESSIONAL.get(Profession.FARMER).get().defaultBlockState());
            var farmer = IsolatedGameTestArea.spawnVillager(h, new BlockPos(24,34,8), area.offset);
            farmer.setNoAi(true);
            farmer.setPos(Vec3.atBottomCenterOf(farmerPost.east()));
            check(ResidenceData.get(f.l).link(f.l,f.home,farmer).equals("ok"), "Farmer could not be housed");
            var farm = ((WorkBlockEntity)f.l.getBlockEntity(farmerPost)).station();
            farm.setItem(31,new ItemStack(Items.EMERALD,20));
            f.player.setPos(Vec3.atBottomCenterOf(farmerPost));
            check(Employment.hire(f.player,farm,farmer.getUUID(),Profession.FARMER).equals("ok"), "Farmer could not be hired");
            var zombie = mob(f,EntityType.ZOMBIE,13);
            zombie.setPos(Vec3.atBottomCenterOf(f.p.east(13)));
            zombie.setNoAi(true);
            zombie.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.IRON_HELMET));
            var mount = new net.minecraft.world.entity.animal.equine.Horse[1];
            if (knight) {
                // Keep the threat outside detection until the horse and rider have started their shift.
                zombie.setPos(Vec3.atBottomCenterOf(f.p.east(13).above(25)));
            }
            f.v.setNoAi(false);
            h.startSequence().thenWaitUntil(() -> {
                if (!knight) return;
                check(f.v.getVehicle() instanceof net.minecraft.world.entity.animal.equine.Horse,
                        "Knight started the emergency off its mount");
                mount[0] = (net.minecraft.world.entity.animal.equine.Horse) f.v.getVehicle();
            }).thenExecute(() -> {
                if (knight) zombie.setPos(Vec3.atBottomCenterOf(f.p.east(13)));
            }).thenWaitUntil(() -> {
                check(f.l.getBlockState(gate).getValue(FenceGateBlock.OPEN), "Emergency did not open gate");
                if (knight) check(!mount[0].isVehicle() && mount[0].distanceToSqr(Vec3.atBottomCenterOf(f.p.above())) < .14,
                        "The Knight left its horse outside the post instead of parking it there");
            }).thenWaitUntil(() -> check(f.l.getBlockState(door).getValue(DoorBlock.OPEN), "Emergency did not open door"))
                .thenWaitUntil(() -> check(!zombie.isAlive(), "Emergency did not defeat the hostile inside the farm"))
                .thenWaitUntil(() -> check((knight
                        ? f.v.getVehicle() == mount[0] && mount[0].distanceToSqr(Vec3.atBottomCenterOf(f.p.above())) < .14
                        : f.v.distanceToSqr(Vec3.atBottomCenterOf(f.p.above())) < .006)
                    && !f.l.getBlockState(gate).getValue(FenceGateBlock.OPEN)
                    && !f.l.getBlockState(door).getValue(DoorBlock.OPEN), "Soldier did not return or did not restore both entrances"))
                .thenExecute(() -> { farmer.discard(); f.v.discard(); area.release(); }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=950,environment="residenciasaldeoes:batch/archer_unarmed_recovery")
    public static void archer_walks_to_safety_and_returns_after_fetching_a_crossbow(GameTestHelper h) {
        var f=fixture(h,24,BlockPos.ZERO,MilitaryRole.ARCHER);
        clearTestHostiles(f);
        mode(f,Military.Mode.GUARD);
        for(var cell:BlockPos.betweenClosed(f.p.offset(-8,0,-7),f.p.offset(13,0,3)))
            if(!cell.equals(f.p)&&!cell.equals(f.home))f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
        var bed=protectionBed(f);
        f.s.military.putString("shift","DAY");
        var chest=f.p.east(5).above();
        f.l.setBlockAndUpdate(chest,Blocks.BARREL.defaultBlockState());
        linkMilitaryBarrel(f,f.s,chest);
        var barrel=(net.minecraft.world.level.block.entity.BarrelBlockEntity)f.l.getBlockEntity(chest);
        f.s.setItem(0,new ItemStack(Items.ARROW,2));
        f.v.setNoAi(false);
        var home=ResidenceData.get(f.l).owner(f.v.getUUID());
        h.startSequence().thenWaitUntil(()->check(home.contains(f.v.blockPosition()) && Military.seekingArcherShelter(f.v),
                    "Archer stayed at the post while unarmed: "+f.v.position()))
                .thenExecute(()->ForgeFixtures.setDayTime(f.l,14500))
                .thenWaitUntil(()->check(f.v.getSleepingPos().filter(bed::equals).isPresent(),
                        "Weapon shortage prevented normal sleep"))
                .thenExecute(()-> {
                    barrel.setItem(0,new ItemStack(Items.CROSSBOW));
                    ForgeFixtures.setDayTime(f.l,1000);
                })
                .thenWaitUntil(()->check(f.s.equipment.getItem(0).is(Items.CROSSBOW) && barrel.getItem(0).isEmpty(),
                        "Archer did not retrieve its weapon from the physical chest"))
                .thenWaitUntil(()->check(f.v.distanceToSqr(Vec3.atBottomCenterOf(f.p.above()))<.005,
                        "Supplied Archer did not return to the guard post"))
                .thenExecute(f.v::discard).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=1800, environment="residenciasaldeoes:batch/archer_raised_guard_discard")
    public static void raised_guard_uses_the_ladder_to_discard_and_waits_if_it_is_blocked(GameTestHelper h) {
        var island = new IsolatedGameTestArea(h, new BlockPos(563200, 0, 163840));
        var origin = h.absolutePos(new BlockPos(8, 34, 8)).offset(island.offset);
        island.include(origin.offset(-9, -3, -9), origin.offset(9, 3, 9));
        island.whenReady(h, () -> {
            var f = fixture(h, 34, island.offset, MilitaryRole.ARCHER);
            for (var pos : BlockPos.betweenClosed(f.p.offset(-5,-3,-5), f.p.offset(5,-3,5))) {
                f.l.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
                f.l.setBlockAndUpdate(pos.above(2), Blocks.AIR.defaultBlockState());
            }
            for (int down = 1; down <= 2; down++) f.l.setBlockAndUpdate(f.p.below(down), Blocks.STONE.defaultBlockState());
            var ladder = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.NORTH);
            for (int down = 0; down <= 2; down++) f.l.setBlockAndUpdate(f.p.north().below(down), ladder);
            var chest = f.p.south().below(2);
            f.l.setBlockAndUpdate(chest, Blocks.BARREL.defaultBlockState());
            linkMilitaryBarrel(f, f.s, chest);
            var barrel = (net.minecraft.world.level.block.entity.BarrelBlockEntity) f.l.getBlockEntity(chest);
            var facing = Direction.SOUTH;
            f.l.setBlockAndUpdate(f.p, f.l.getBlockState(f.p).setValue(WorkBlock.FACING, facing));
            mode(f, Military.Mode.GUARD);
            f.s.military.putString("shift", "INTEGRAL");
            f.s.equipment.setItem(0, new ItemStack(Items.BOW));
            f.s.setItem(0, new ItemStack(Items.ARROW, 48));
            f.s.setItem(1, new ItemStack(Items.SLIME_BALL, 5));
            f.v.setNoAi(false);
            var center = Vec3.atBottomCenterOf(f.p.above());
            java.util.function.Consumer<String> steady = phase -> {
                check(f.v.distanceToSqr(center) < 1e-8, phase + ": guard left the post: " + f.v.position());
                check(f.v.getNavigation().isDone(), phase + ": guard accepted a walking path while idle");
                float yaw = facing.toYRot();
                check(Math.abs(net.minecraft.util.Mth.wrapDegrees(f.v.yBodyRot - yaw)) < .1F
                        && Math.abs(net.minecraft.util.Mth.wrapDegrees(f.v.getYHeadRot() - yaw)) < .1F,
                        phase + ": guard turned while idle: body=" + f.v.yBodyRot + " head=" + f.v.getYHeadRot());
            };
            h.startSequence().thenWaitUntil(() -> check(f.s.getItem(1).isEmpty()
                    && barrel.getItem(0).is(Items.SLIME_BALL) && barrel.getItem(0).getCount() == 5,
                    "Guard did not carry the five slimeballs down the ladder: " + f.v.position()))
                    .thenWaitUntil(() -> check(f.v.distanceToSqr(center) < 1e-8, "Guard did not return from the barrel"))
                    .thenIdle(3).thenExecuteFor(220, () -> steady.accept("after deposit"))
                    .thenExecute(() -> {
                        for (int down = 0; down <= 2; down++) f.l.removeBlock(f.p.north().below(down), false);
                        f.s.setItem(1, new ItemStack(Items.SLIME_BALL, 2));
                    }).thenExecuteFor(440, () -> steady.accept("with the ladder removed"))
                    .thenExecute(() -> {
                        check(f.s.getItem(1).getCount() == 2 && barrel.getItem(0).getCount() == 5,
                                "An unreachable barrel changed inventories");
                        for (int down = 0; down <= 2; down++) f.l.setBlockAndUpdate(f.p.north().below(down), ladder);
                    }).thenWaitUntil(() -> check(f.s.getItem(1).isEmpty() && barrel.getItem(0).getCount() == 7,
                            "Restoring the ladder did not resume the deposit"))
                    .thenWaitUntil(() -> check(f.v.distanceToSqr(center) < 1e-8, "Guard did not return after the restored route"))
                    .thenIdle(3).thenExecuteFor(220, () -> steady.accept("after deposit"))
                    .thenExecute(() -> {
                        f.v.discard();
                        island.release();
                    }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=1050,
        environment="residenciasaldeoes:batch/archer_supplied_below_home")
    public static void archer_descends_from_its_apartment_after_weapons_arrive(GameTestHelper h) {
        var area=new IsolatedGameTestArea(h,new BlockPos(694272,0,276480));
        var origin=h.absolutePos(new BlockPos(8,36,8)).offset(area.offset);
        area.include(origin.offset(-12,0,-12),origin.offset(12,10,10));
        area.whenReady(h,()->{
            var f=fixture(h,36,area.offset,MilitaryRole.ARCHER);
            protectionFloor(f,-11,11);
            mode(f,Military.Mode.GUARD);
            f.s.military.putString("shift","INTEGRAL");
            var bottom=f.home.east(2).above();
            var ladder=Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING,Direction.NORTH);
            for(int rise=0;rise<=7;rise++){
                f.l.setBlockAndUpdate(bottom.south().above(rise),Blocks.STONE.defaultBlockState());
                f.l.setBlockAndUpdate(bottom.above(rise),ladder);
            }
            var platform=bottom.north().above(6);
            for(var block:BlockPos.betweenClosed(platform.west().north(2),platform.east()))
                f.l.setBlockAndUpdate(block,Blocks.STONE.defaultBlockState());
            var barrel=f.p.east(3).above();
            f.l.setBlockAndUpdate(barrel,Blocks.BARREL.defaultBlockState());
            linkMilitaryBarrel(f,f.s,barrel);
            var supplies=(net.minecraft.world.level.block.entity.BarrelBlockEntity) f.l.getBlockEntity(barrel);
            f.v.setPos(Vec3.atBottomCenterOf(platform.above()));
            f.v.setOnGround(true);
            f.v.setNoAi(false);
            h.startSequence().thenIdle(35).thenExecute(()->{
                check(Military.seekingArcherShelter(f.v),"An archer without a bow did not stay sheltered");
                supplies.setItem(0,new ItemStack(Items.BOW));
                supplies.setItem(1,new ItemStack(Items.ARROW,50));
                f.v.tickCount-=Math.floorMod(f.v.tickCount,5);
            }).thenWaitUntil(()->check(f.s.equipment.getItem(0).is(Items.BOW)
                    &&supplies.getItem(0).isEmpty(),
                "Archer did not reach the stocked barrel below its apartment: "+f.v.position()))
              .thenWaitUntil(()->check(f.s.countItem(Items.ARROW)==50 && !Military.seekingArcherShelter(f.v)
                    &&f.v.distanceToSqr(Vec3.atBottomCenterOf(f.p.above()))<.01,
                "Supplied archer did not take up the original post: "+f.v.position()))
              .thenExecute(()->{f.v.discard();area.release();}).thenSucceed();
        });
    }

    private static void linkMilitaryBarrel(F f, EmploymentData.Station post, BlockPos pos) {
        var id = UUID.randomUUID();
        br.com.kraftcity.persistence.KraftBlockMetadata.get(f.l.getBlockEntity(pos))
                .store("KraftCityDiscardIdentity", UUIDUtil.CODEC, id);
        post.industry.store("discard_binding_id", UUIDUtil.CODEC, id);
        post.industry.putLong("discard_binding_pos", pos.asLong());
        post.setChanged();
        check(pos.equals(br.com.kraftcity.logistics.DiscardBinding.boundPosition(f.l, post)), "Barrel not linked");
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=1550, environment="residenciasaldeoes:batch/knight_roundtrip")
    public static void knight_roundtrip_guards_patrols_parks_sleeps_and_returns(GameTestHelper h) {
        var area = new IsolatedGameTestArea(h,new BlockPos(463872,0,155648));
        var origin=h.absolutePos(new BlockPos(8,34,8)).offset(area.offset);
        area.include(origin.offset(-17,0,-17),origin.offset(17,1,17));
        area.whenReady(h,() -> {
            for (var floor:BlockPos.betweenClosed(origin.offset(-12,0,-12),origin.offset(12,0,12)))
                h.getLevel().setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
            var f=fixture(h,34,area.offset,MilitaryRole.KNIGHT);
            clearTestHostiles(f);
            mode(f,Military.Mode.GUARD);
            f.s.military.putString("shift","DAY");
            var bed=f.home.east().above();
            var foot=ForgeFixtures.bed(DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING,Direction.NORTH);
            f.l.setBlockAndUpdate(bed.south(),foot);
            f.l.setBlockAndUpdate(bed,foot.setValue(BedBlock.PART,BedPart.HEAD));
            var postCenter=Vec3.atBottomCenterOf(f.p.above());
            var mounted=new net.minecraft.world.entity.animal.equine.Horse[1];
            f.v.setNoAi(false);
            h.startSequence().thenWaitUntil(()->{
                check(f.v.getVehicle() instanceof net.minecraft.world.entity.animal.equine.Horse, "Knight did not mount");
                mounted[0]=(net.minecraft.world.entity.animal.equine.Horse)f.v.getVehicle();
                check(mounted[0].distanceToSqr(postCenter)<.14, "Horse did not reach the actual guard post: "+mounted[0].position());
            }).thenIdle(15).thenExecute(()->{
                check(mounted[0].distanceToSqr(postCenter)<.14,"Mounted guard left a valid post");
                clickKnightHorse(f,mounted[0]);
                mode(f,Military.Mode.FREE);
            }).thenWaitUntil(()->check(mounted[0].distanceToSqr(postCenter)>5 && f.v.getVehicle()==mounted[0],
                    "Switching to patrol did not execute a mounted route: post="+postCenter+" horse="+mounted[0].position()
                        +" rider="+f.v.position()+" vehicle="+f.v.getVehicle()+" nav="+mounted[0].getNavigation().getTargetPos()
                        +" sleeping="+f.v.isSleeping()+" mode="+Military.mode(f.s)+" phase="+f.l.getDayTime()+" data="+f.s.military))
            .thenExecute(()->ForgeFixtures.setDayTime(f.l,15500))
            .thenWaitUntil(()->check(f.v.isSleeping() && !mounted[0].isVehicle() && mounted[0].distanceToSqr(postCenter)<.14,
                    "The rider did not sleep after parking at its post: rider="+f.v.position()+" sleeping="+f.v.isSleeping()
                        +" horse="+mounted[0].position()+" post="+postCenter+" state="+f.s.military))
            .thenExecute(()->{
                clickKnightHorse(f,mounted[0]);
                var threat=mob(f,EntityType.ZOMBIE,3);
                threat.setPos(postCenter.add(3,0,0));
                threat.setTarget(mounted[0]);
                check(threat.getTarget()!=mounted[0],"An enemy selected the parked mount");
                threat.discard();
                check(EmploymentData.load(EmploymentData.get(f.l).save(new CompoundTag())).station(f.s.id)
                        .military.read("horse",UUIDUtil.CODEC).orElseThrow().equals(mounted[0].getUUID()),
                        "Mount association was lost while the rider slept");
                var oldParking=f.p.west().above();
                mounted[0].setPos(Vec3.atBottomCenterOf(oldParking));
                mounted[0].setOnGround(true);
                f.s.military.putLong("mount_parking_position",oldParking.asLong());
            }).thenIdle(35).thenExecute(()->{
                check(mounted[0].distanceToSqr(postCenter)<.0056 && !mounted[0].isVehicle(),"Unattended horse did not reclaim its open post");
                mode(f,Military.Mode.GUARD);
                ForgeFixtures.setDayTime(f.l,1000);
            }).thenWaitUntil(()->check(f.v.getVehicle()==mounted[0] && mounted[0].distanceToSqr(postCenter)<.14,
                    "Rider did not remount and resume guard duty: rider="+f.v.position()+" horse="+mounted[0].position()))
            .thenExecute(()->{f.v.discard();area.release();}).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=900, environment="residenciasaldeoes:batch/knight_mounted_meal")
    public static void knight_eats_an_accessible_meal_without_dismounting(GameTestHelper h) {
        var area=new IsolatedGameTestArea(h,new BlockPos(496640,0,155648));
        var origin=h.absolutePos(new BlockPos(8,35,8)).offset(area.offset);
        area.include(origin.offset(-15,0,-15),origin.offset(15,0,15));
        area.whenReady(h,() -> {
            for (var floor:BlockPos.betweenClosed(origin.offset(-13,0,-13),origin.offset(13,0,13)))
                h.getLevel().setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
            var f=fixture(h,35,area.offset,MilitaryRole.KNIGHT);
            clearTestHostiles(f);
            mode(f,Military.Mode.GUARD);
            f.s.military.putString("shift","INTEGRAL");
            var data=ResidenceData.get(f.l);
            var plate=f.home.east(2).above();
            f.l.setBlockAndUpdate(plate,ResidenciasDosAldeoes.BREAD_PLATE.get().defaultBlockState());
            f.v.setNoAi(false);
            var mounted=new net.minecraft.world.entity.animal.equine.Horse[1];
            h.startSequence().thenWaitUntil(()->{
                check(f.v.getVehicle() instanceof net.minecraft.world.entity.animal.equine.Horse,
                        "The Knight did not mount before becoming hungry");
                mounted[0]=(net.minecraft.world.entity.animal.equine.Horse) f.v.getVehicle();
            }).thenExecute(()->data.setResidentHunger(f.v.getUUID(),6))
                .thenWaitUntil(()->{
                    check(f.v.getVehicle()==mounted[0],"Knight dismounted to eat in an accessible place");
                    check(data.residentHunger(f.v.getUUID())==16,
                            "Mounted resident did not eat all five portions: hunger="+data.residentHunger(f.v.getUUID())
                                +", horse="+mounted[0].position()+", plate="+plate);
                }).thenWaitUntil(()->check(f.v.getVehicle()==mounted[0]
                        && mounted[0].distanceToSqr(Vec3.atBottomCenterOf(f.p.above()))<.14,
                        "Mounted resident did not return to its guard post after eating"))
                .thenExecute(()->{
                    check(f.l.getBlockState(plate).getValue(br.com.residenciasaldeoes.block.SharedPlateBlock.BITES)==5,
                            "Mounted resident consumed the wrong number of portions");
                    f.v.discard();
                    area.release();
                }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=1200,
            environment="residenciasaldeoes:batch/knight_existing_tower_commute")
    public static void knight_existing_rider_leaves_tower_and_remounts_on_shift_change(GameTestHelper h) {
        var area=new IsolatedGameTestArea(h,new BlockPos(530432,0,155648));
        var post=h.absolutePos(new BlockPos(8,34,8)).offset(area.offset);
        area.include(post.offset(-16,0,-28),post.offset(21,16,16));
        area.whenReady(h,()->{
            var f=fixture(h,34,area.offset,MilitaryRole.KNIGHT);
            var shaft=towerForKnight(f);
            var center=Vec3.atBottomCenterOf(f.p.above());
            var horse=new net.minecraft.world.entity.animal.equine.Horse[1];
            var usedLadder=new boolean[1];
            var previous=new Vec3[1];
            clearTestHostiles(f);
            mode(f,Military.Mode.GUARD);
            f.s.military.putString("shift","DAY");
            f.v.setNoAi(false);
            h.onEachTick(()->{
                if(previous[0]==null||f.v.isPassenger())return;
                check(previous[0].distanceToSqr(f.v.position())<1.5,"Knight jumped across the tower");
                previous[0]=f.v.position();
                usedLadder[0]|=f.v.blockPosition().getX()==shaft.getX()
                        &&f.v.blockPosition().getZ()==shaft.getZ()&&f.v.getY()>shaft.getY()+1&&f.v.getY()<shaft.getY()+9;
            });
            h.startSequence().thenWaitUntil(()->{
                check(f.v.getVehicle() instanceof net.minecraft.world.entity.animal.equine.Horse,
                        "Knight never mounted after hiring");
                horse[0]=(net.minecraft.world.entity.animal.equine.Horse)f.v.getVehicle();
                check(horse[0].distanceToSqr(center)<.0056,"New Knight failed to center at his post");
            }).thenExecute(()->{
                f.v.stopRiding();
                var upper=shaft.above(10).south(5);
                f.l.setBlockAndUpdate(upper,Blocks.STONE.defaultBlockState());
                f.v.setPos(Vec3.atBottomCenterOf(upper.above()));
                f.v.setOnGround(true);
                f.s.military.putBoolean("offDuty",true);
                f.s.military.putBoolean("resting",true);
                f.s.military.putBoolean("meal_return",true);
                f.s.military.putString("shift","NIGHT");
                previous[0]=f.v.position();
            }).thenIdle(8).thenExecute(()->{
                check(!f.v.isPassenger()&&!Military.onDuty(f.l,f.s),"Knight ignored the night shift");
                f.s.military.putString("shift","INTEGRAL");
            }).thenWaitUntil(()->{
                check(usedLadder[0]&&f.v.getVehicle()==horse[0]&&horse[0].distanceToSqr(center)<.0056,
                        "Existing Knight stranded after the shift change: "+f.v.position()+" horse="+horse[0].position());
                check(f.s.worker.equals(f.v.getUUID())&&!f.s.military.getBooleanOr("offDuty",false),
                        "Return lost the original worker or retained obsolete rest");
            }).thenExecute(()->{f.v.discard();area.release();}).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=4100,
            environment="residenciasaldeoes:batch/knight_existing_hunger_recovery")
    public static void knight_existing_rider_leaves_foreign_tower_to_eat_rest_and_replace_absent_mount(GameTestHelper h) {
        var area=new IsolatedGameTestArea(h,new BlockPos(531456,0,155648));
        var post=h.absolutePos(new BlockPos(8,34,8)).offset(area.offset);
        area.include(post.offset(-16,0,-28),post.offset(21,16,16));
        area.whenReady(h,()->{
            var f=fixture(h,34,area.offset,MilitaryRole.KNIGHT);
            var shaft=towerForKnight(f);
            clearTestHostiles(f);
            mode(f,Military.Mode.GUARD);
            f.s.military.putString("shift","INTEGRAL");
            var bed=f.home.east().above();
            var foot=ForgeFixtures.bed(DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING,Direction.NORTH);
            f.l.setBlockAndUpdate(bed.south(),foot);
            f.l.setBlockAndUpdate(bed,foot.setValue(BedBlock.PART,BedPart.HEAD));
            f.l.setBlockAndUpdate(f.home.west().above(),ResidenciasDosAldeoes.ROAST_PLATE.get().defaultBlockState());
            f.l.setBlockAndUpdate(f.home.south(2).above(),ResidenciasDosAldeoes.BREAD_PLATE.get().defaultBlockState());
            var upper=shaft.above(10).south(5);
            f.v.setPos(Vec3.atBottomCenterOf(upper));
            f.v.setOnGround(true);
            f.v.setHealth(1);
            f.v.getPersistentData().putBoolean("KCIntegralRecovery",true);
            var data=ResidenceData.get(f.l);
            data.setResidentHunger(f.v.getUUID(),0);
            f.v.setNoAi(false);
            var slept=new boolean[1];
            var usedLadder=new boolean[1];
            h.onEachTick(()->{
                slept[0]|=f.v.getSleepingPos().filter(bed::equals).isPresent();
                usedLadder[0]|=f.v.blockPosition().getX()==shaft.getX()
                        &&f.v.blockPosition().getZ()==shaft.getZ()&&f.v.getY()>shaft.getY()+1&&f.v.getY()<shaft.getY()+9;
            });
            h.startSequence().thenWaitUntil(()->check(usedLadder[0]&&data.residentHunger(f.v.getUUID())>0,
                    "Starving Knight did not descend to real food: "+f.v.position()))
                .thenWaitUntil(()->check(slept[0],"Knight did not use his residential bed"))
                .thenWaitUntil(()->{
                    check(f.v.getHealth()>=f.v.getMaxHealth()&&data.residentHunger(f.v.getUUID())>=8,
                            "Knight never recovered enough to resume duty");
                    var center=Vec3.atBottomCenterOf(f.p.above());
                    check(f.v.getVehicle() instanceof net.minecraft.world.entity.animal.equine.Horse horse
                            &&horse.distanceToSqr(center)<.0056,"Recovered Knight never rode to post: "+f.v.position());
                    check(f.s.worker.equals(f.v.getUUID()),"Workplace replaced the recovered resident");
                }).thenExecute(()->{f.v.discard();area.release();}).thenSucceed();
        });
    }

    private static BlockPos towerForKnight(F f) {
        for(var position:BlockPos.betweenClosed(f.p.offset(-14,0,-24),f.p.offset(17,0,12)))
            if(!position.equals(f.p)&&!position.equals(f.home))
                f.l.setBlockAndUpdate(position,Blocks.STONE.defaultBlockState());
        var shaft=f.p.north(20).east(11).above();
        var ladder=Blocks.LADDER.defaultBlockState().setValue(net.minecraft.world.level.block.LadderBlock.FACING,Direction.SOUTH);
        for(int y=0;y<=11;y++){
            f.l.setBlockAndUpdate(shaft.north().above(y),Blocks.STONE.defaultBlockState());
            f.l.setBlockAndUpdate(shaft.above(y),ladder);
        }
        for(var position:BlockPos.betweenClosed(shaft.offset(-3,9,1),shaft.offset(3,9,7)))
            f.l.setBlockAndUpdate(position,Blocks.STONE.defaultBlockState());
        return shaft;
    }

    private static void clickKnightHorse(F f,net.minecraft.world.entity.animal.equine.Horse horse) {
        f.player.setPos(horse.position().add(0,0,2));
        var click=new net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract(
                f.player,InteractionHand.MAIN_HAND,horse);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(click);
        check(click.isCanceled() && f.player.containerMenu instanceof SoldierMenu screen
                && screen.stationId.equals(f.s.id) && screen.stillValid(f.player),
                "Clicking the linked horse did not open the knight's existing menu");
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=1500, environment="residenciasaldeoes:batch/knight_slimed_guard")
    public static void knight_slime_guard_holds_through_native_splits(GameTestHelper h) {
        fightNativeSlimes(h,MilitaryRole.KNIGHT,Military.Mode.GUARD,new BlockPos(467968,0,155648));
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=1500, environment="residenciasaldeoes:batch/knight_slimed_archer")
    public static void knight_slime_archer_guard_holds_through_native_splits(GameTestHelper h) {
        fightNativeSlimes(h,MilitaryRole.ARCHER,Military.Mode.GUARD,new BlockPos(472064,0,155648));
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=1500, environment="residenciasaldeoes:batch/knight_slimed_patrol")
    public static void knight_slime_warrior_patrol_holds_through_native_splits(GameTestHelper h) {
        fightNativeSlimes(h,MilitaryRole.WARRIOR,Military.Mode.FREE,new BlockPos(476160,0,155648));
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=1500, environment="residenciasaldeoes:batch/knight_split_patrol")
    public static void knight_slime_knight_patrol_holds_through_native_splits(GameTestHelper h) {
        fightNativeSlimes(h,MilitaryRole.KNIGHT,Military.Mode.FREE,new BlockPos(484352,0,155648));
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=1500, environment="residenciasaldeoes:batch/archer_split_patrol")
    public static void knight_slime_archer_patrol_holds_through_native_splits(GameTestHelper h) {
        fightNativeSlimes(h,MilitaryRole.ARCHER,Military.Mode.FREE,new BlockPos(488448,0,155648));
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=1500, environment="residenciasaldeoes:batch/warrior_split_guard")
    public static void knight_slime_warrior_guard_holds_through_native_splits(GameTestHelper h) {
        fightNativeSlimes(h,MilitaryRole.WARRIOR,Military.Mode.GUARD,new BlockPos(492544,0,155648));
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=500,
            environment="residenciasaldeoes:batch/knight_native_slime_contact")
    public static void knight_shared_slime_contact_respects_size_and_resident_damage(GameTestHelper h) {
        var knight=fixture(h,25,BlockPos.ZERO,MilitaryRole.KNIGHT);
        var warrior=fixture(h,25,new BlockPos(22,0,0),MilitaryRole.WARRIOR);
        var archer=fixture(h,25,new BlockPos(44,0,0),MilitaryRole.ARCHER);
        for (var f:List.of(knight,warrior,archer)) mode(f,Military.Mode.GUARD);
        knight.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->check(knight.v.getVehicle()
                instanceof net.minecraft.world.entity.animal.equine.Horse,"Knight never mounted")).thenExecute(()->{
            var horse=(net.minecraft.world.entity.animal.equine.Horse) knight.v.getVehicle();
            var tiny=EntityType.SLIME.create(knight.l,EntitySpawnReason.COMMAND);
            tiny.setSize(1,true);
            var medium=EntityType.SLIME.create(knight.l,EntitySpawnReason.COMMAND);
            medium.setSize(2,true);
            for (var f:List.of(knight,warrior,archer)) {
                float health=f.v.getHealth();
                tiny.setPos(f.v.position());
                tiny.push(f.v);
                check(f.v.getHealth()==health,"Tiny Slime inflicted contact damage on "+MilitaryRole.of(f.s));
                medium.setPos(f.v.position());
                f.v.invulnerableTime=0;
                medium.push(f.v);
                check(f.v.getHealth()==health-2,"Medium Slime did not apply exactly its vanilla contact damage");
                if (f==knight) {
                    medium.setPos(horse.position());
                    f.v.invulnerableTime=0;
                    medium.push(horse);
                    check(f.v.getHealth()==health-2 && horse.getHealth()==f.v.getHealth(),
                            "Contact did not match the shared health of both bodies: rider="+f.v.getHealth()
                                    +", horse="+horse.getHealth());
                }
            }
            knight.v.discard();
            warrior.v.discard();
            archer.v.discard();
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=500,
            environment="residenciasaldeoes:batch/knight_injured_integral")
    public static void knight_integral_defends_while_injured_and_mounted_at_night(GameTestHelper h) {
        var f=fixture(h,25,BlockPos.ZERO,MilitaryRole.KNIGHT);
        clearTestHostiles(f);
        mode(f,Military.Mode.GUARD);
        f.s.military.putString("shift","INTEGRAL");
        var lance=new ItemStack(Items.DIAMOND_SPEAR);
        f.s.equipment.setItem(0,lance);
        f.v.setNoAi(false);
        var threats=new LivingEntity[1];
        h.startSequence().thenWaitUntil(()->check(f.v.getVehicle()
                instanceof net.minecraft.world.entity.animal.equine.Horse,"Knight never mounted")).thenExecute(()->{
            ForgeFixtures.setDayTime(f.l,15594);
            f.v.setHealth(5);
            var target=mob(f,EntityType.ZOMBIE,2);
            target.setPos(f.v.getVehicle().position().add(2,0,0));
            check(f.v.hasLineOfSight(target),"The threat must be physically reachable while mounted");
            f.v.setLastHurtByMob(target);
            threats[0]=target;
        }).thenWaitUntil(()->{
            check(f.v.isPassenger() && f.v.isAlive(),"Injured Integral knight dismounted under a reachable threat");
            check(lance.getDamageValue()==1 && threats[0].getHealth()<threats[0].getMaxHealth(),
                    "An injured mounted knight did not defend itself at night");
        }).thenExecute(()->{
            threats[0].discard();
            f.v.discard();
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=500,
            environment="residenciasaldeoes:batch/knight_live_defense")
    public static void update1244_knight_blocks_shared_damage_and_resumes_defense(GameTestHelper h) {
        var f = fixture(h, 29, BlockPos.ZERO, MilitaryRole.KNIGHT);
        protectionFloor(f, -5, 12);
        clearTestHostiles(f);
        mode(f, Military.Mode.GUARD);
        f.s.military.putString("shift", "INTEGRAL");
        var spear = new ItemStack(br.com.kraftcity.industry.IndustrialTools.SPEAR.get());
        var shield = new ItemStack(Items.SHIELD);
        f.s.equipment.setItem(0, spear);
        f.s.equipment.setItem(1, shield);
        f.v.setNoAi(false);
        var opponent = mob(f, EntityType.SKELETON, 10);
        opponent.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        Military.select(f.s, EntityType.SKELETON, true);
        var mount = new net.minecraft.world.entity.animal.equine.Horse[1];
        var start = new Vec3[1];
        var protectedHealth = new float[1];
        h.startSequence().thenWaitUntil(() -> check(f.v.getVehicle() != null, "Knight did not mount"))
          .thenExecute(() -> {
            mount[0] = (net.minecraft.world.entity.animal.equine.Horse) f.v.getVehicle();
            start[0] = mount[0].position();
            opponent.setPos(start[0].add(8, 0, 0));
            f.v.setLastHurtByMob(opponent);
            f.s.military.store("target", UUIDUtil.CODEC, opponent.getUUID());
            f.s.military.putLong("attackAt", f.l.getGameTime() + 30);
          }).thenWaitUntil(() -> check(f.v.isBlocking() && spear.getDamageValue() == 0
                  && mount[0].getX() > start[0].x + .3, "Knight approached without blocking: horse="
                  + mount[0].position() + ", shield ticks=" + f.v.getTicksUsingItem() + ", target=" + opponent.position()))
          .thenExecute(() -> {
            float health = f.v.getHealth();
            var arrow = new Arrow(f.l, opponent, new ItemStack(Items.ARROW), null);
            arrow.setPos(opponent.position().add(0, 1, 0));
            check(arrow.getX() > f.v.getX(), "Projectile must approach from the front");
            var source = f.l.damageSources().arrow(arrow, opponent);
            mount[0].hurtServer(f.l, source, 4);
            check(f.v.getHealth() == health && mount[0].getHealth() == health && shield.getDamageValue() == 5,
                    "Mounted projectile damage/wear: hp=" + f.v.getHealth() + ", wear=" + shield.getDamageValue());
            protectedHealth[0] = health;
            var hitPoint = mount[0].getBoundingBox().getCenter();
            arrow.setPos(hitPoint.add(3, 0, 0));
            arrow.setNoGravity(true);
            arrow.shoot(-1, 0, 0, 1.85F, 0F);
            check(f.l.addFreshEntity(arrow), "The test could not fire the skeleton's arrow");
        }).thenWaitUntil(() -> check(shield.getDamageValue() == 10 && f.v.getHealth() == protectedHealth[0]
                && mount[0].getHealth() == protectedHealth[0], "Flying arrow did not block with wear: hp="
                + f.v.getHealth() + ", shield=" + shield.getDamageValue()))
          .thenWaitUntil(() -> check(spear.getDamageValue() > 0, "Shield prevented the mounted lance strike"))
          .thenWaitUntil(() -> check(f.v.isBlocking(), "Knight did not raise the shield between strikes"))
          .thenExecute(() -> {
            float health = f.v.getHealth();
            int wear = shield.getDamageValue();
            f.v.invulnerableTime = 0;
            mount[0].hurtServer(f.l, f.l.damageSources().mobAttack(opponent), 4);
            check(f.v.getHealth() == health && mount[0].getHealth() == health && shield.getDamageValue() == wear + 5,
                    "Mounted shield did not block frontal melee damage");
        }).thenIdle(12)
          .thenWaitUntil(() -> check(f.v.isBlocking(), "Knight did not resume guarding after the melee test"))
          .thenExecute(() -> {
            var rear = mob(f, EntityType.ZOMBIE, 0);
            f.v.setYHeadRot(-100);
            var front = f.v.calculateViewVector(0, f.v.getYHeadRot());
            rear.setPos(f.v.position().subtract(front.scale(2)));
            var offset = rear.position().subtract(f.v.position()).multiply(1, 0, 1).normalize();
            check(front.dot(offset) < -1, "Rear angle fixture missed the floating-point boundary");
            float health = f.v.getHealth();
            int wear = shield.getDamageValue();
            f.v.invulnerableTime = 0;
            mount[0].invulnerableTime = 0;
            mount[0].hurtServer(f.l, f.l.damageSources().mobAttack(rear), 4);
            check(f.v.getHealth() < health && mount[0].getHealth() == f.v.getHealth()
                    && shield.getDamageValue() == wear, "Rear hit: rider " + health + " -> " + f.v.getHealth()
                    + ", mount " + mount[0].getHealth() + ", wear " + wear + " -> " + shield.getDamageValue());
            rear.discard();
            opponent.discard();
            f.v.discard();
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=40,
            environment="residenciasaldeoes:batch/native_emerald_spear")
    public static void update1244_emerald_spear_crafts_and_accepts_native_enchantments(GameTestHelper h) {
        var level = h.getLevel();
        var empty = ItemStack.EMPTY;
        var grid = net.minecraft.world.item.crafting.CraftingInput.of(3, 3, List.of(
                empty, empty, new ItemStack(Items.EMERALD),
                empty, new ItemStack(Items.STICK), empty,
                new ItemStack(Items.STICK), empty, empty));
        var crafted = level.getServer().getRecipeManager()
                .getRecipeFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, grid, level)
                .orElseThrow().value().assemble(grid, level.registryAccess());
        check(crafted.is(br.com.kraftcity.industry.IndustrialTools.SPEAR.get()) && crafted.getCount() == 1
                && crafted.getMaxDamage() == 1024
                && crafted.has(net.minecraft.core.component.DataComponents.KINETIC_WEAPON)
                && crafted.is(net.minecraft.tags.ItemTags.SPEARS), "The recipe did not craft a native emerald spear");
        for (var enchantment : List.of(Enchantments.LUNGE, Enchantments.SHARPNESS, Enchantments.UNBREAKING,
                Enchantments.MENDING))
            check(crafted.supportsEnchantment(ForgeFixtures.enchantment(level, enchantment)),
                    "Native spear rejected " + enchantment);
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=500,
            environment="residenciasaldeoes:batch/knight_mounted_reach")
    public static void update1244_knight_lance_respects_five_block_hitbox_reach_and_walls(GameTestHelper h) {
        var f = fixture(h, 29, BlockPos.ZERO, MilitaryRole.KNIGHT);
        protectionFloor(f, -5, 12);
        clearTestHostiles(f);
        mode(f, Military.Mode.GUARD);
        f.s.military.putString("shift", "INTEGRAL");
        var spear = new ItemStack(br.com.kraftcity.industry.IndustrialTools.SPEAR.get());
        f.s.equipment.setItem(0, spear);
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(() -> check(f.v.getVehicle() != null, "Knight did not mount"))
            .thenExecute(() -> {
                var horse = f.v.getVehicle();
                var target = mob(f, EntityType.ZOMBIE, 6);
                double halfWidths = (horse.getBbWidth() + target.getBbWidth()) / 2;
                target.setPos(horse.position().add(halfWidths + 5.01, 0, 0));
                Military.select(f.s, EntityType.ZOMBIE, true);
                f.v.setLastHurtByMob(target);
                check(Military.authorized(f.l, f.s, f.v, target), "Invalid reach fixture");
                var initialHealth = target.getHealth();
                Military.combat(f.l,f.s,f.v,target);
                check(target.getHealth() == initialHealth && spear.getDamageValue() == 0, "Spear extended beyond five blocks");
                target.setPos(horse.position().add(halfWidths + 4.99, 0, 0));
                var barrier = BlockPos.betweenClosedStream(horse.blockPosition().offset(3, 0, -1),
                        horse.blockPosition().offset(3, 4, 1)).map(BlockPos::immutable).toList();
                barrier.forEach(pos -> f.l.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState()));
                Military.combat(f.l,f.s,f.v,target);
                check(target.getHealth() == initialHealth && spear.getDamageValue() == 0, "Spear crossed a solid wall");
                barrier.forEach(pos -> f.l.removeBlock(pos, false));
                Military.combat(f.l,f.s,f.v,target);
                check(target.getHealth() < initialHealth && spear.getDamageValue() == 1,
                        "Spear could not strike at a clear 4.99-block gap between hitboxes");
                target.discard();
                f.v.discard();
            }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=650,
            environment="residenciasaldeoes:batch/knight_unarmed_all_shields")
    public static void update1244_knight_kicks_while_blocking_and_uses_all_shield_materials(GameTestHelper h) {
        var f = fixture(h, 29, BlockPos.ZERO, MilitaryRole.KNIGHT);
        protectionFloor(f, -5, 12);
        clearTestHostiles(f);
        mode(f, Military.Mode.GUARD);
        f.s.military.putString("shift", "INTEGRAL");
        f.v.setNoAi(false);
        var shield = new ItemStack(Items.SHIELD);
        f.s.equipment.setItem(1, shield);
        var foe = new LivingEntity[1];
        var sequence = h.startSequence().thenWaitUntil(() -> check(f.v.getVehicle() != null, "Knight did not mount"))
            .thenExecute(() -> {
                var target = mob(f, EntityType.ZOMBIE, 2);
                target.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
                target.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(100);
                target.setHealth(100);
                target.setPos(f.v.getVehicle().position().add(2.25, 0, 0));
                Military.select(f.s, EntityType.ZOMBIE, true);
                f.v.setLastHurtByMob(target);
                f.s.military.store("target", UUIDUtil.CODEC, target.getUUID());
                foe[0] = target;
            }).thenWaitUntil(() -> check(foe[0].getHealth() < foe[0].getMaxHealth() && f.v.isBlocking()
                    && f.v.getMainHandItem().isEmpty(), "A shield-only Knight did not kick while blocking"));
        for (Item material : List.of(Items.SHIELD, MilitaryShields.STONE.get(), MilitaryShields.IRON.get(),
                MilitaryShields.GOLD.get(), MilitaryShields.EMERALD.get(), MilitaryShields.DIAMOND.get(),
                MilitaryShields.NETHERITE.get())) {
            var current = new ItemStack(material);
            sequence.thenExecute(() -> {
                f.v.stopUsingItem();
                f.s.equipment.setItem(1, current);
                Military.bind(f.s, f.v);
            }).thenWaitUntil(() -> check(f.v.isBlocking(), "Knight did not use " + current))
                .thenExecute(() -> {
                    var mount = (LivingEntity) f.v.getVehicle();
                    float before = f.v.getHealth();
                    f.v.invulnerableTime = 0;
                    mount.hurtServer(f.l, f.l.damageSources().mobAttack(foe[0]), 4);
                    check(f.v.getHealth() == before && mount.getHealth() == before && current.getDamageValue() == 5,
                            "Wrong defense or durability for " + current);
                });
        }
        sequence.thenExecute(() -> {
            var enchanted = new ItemStack(MilitaryShields.NETHERITE.get());
            enchanted.enchant(ForgeFixtures.enchantment(f.l, Enchantments.UNBREAKING), 3);
            f.v.stopUsingItem();
            f.s.equipment.setItem(1, enchanted);
            Military.bind(f.s, f.v);
        }).thenWaitUntil(() -> check(f.v.isBlocking(), "Enchanted shield did not block"))
            .thenExecute(() -> {
                var mount = (LivingEntity) f.v.getVehicle();
                float before = f.v.getHealth();
                var shieldStack = f.s.equipment.getItem(1);
                for (int hit = 0; hit < 32; hit++) {
                    f.v.invulnerableTime = 0;
                    mount.hurtServer(f.l, f.l.damageSources().mobAttack(foe[0]), 4);
                }
                check(f.v.getHealth() == before && mount.getHealth() == before && shieldStack.getDamageValue() < 160,
                        "Unbreaking did not reduce mounted shield wear");
                foe[0].discard();
                f.v.discard();
            }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=650,
            environment="residenciasaldeoes:batch/live_warrior_supply")
    public static void update1244_warrior_equips_from_an_industrial_chest(GameTestHelper h) {
        var sword = supplyFixtureItem("amethystequipment:amethyst_sword", Items.IRON_SWORD);
        equipmentSupply(h, MilitaryRole.WARRIOR, sword);
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=650,
            environment="residenciasaldeoes:batch/live_archer_supply")
    public static void update1244_archer_equips_from_an_industrial_chest(GameTestHelper h) {
        equipmentSupply(h, MilitaryRole.ARCHER, Items.CROSSBOW);
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=650,
            environment="residenciasaldeoes:batch/live_knight_supply")
    public static void update1244_knight_equips_from_an_industrial_chest(GameTestHelper h) {
        equipmentSupply(h, MilitaryRole.KNIGHT, br.com.kraftcity.industry.IndustrialTools.SPEAR.get());
    }

    private static Item supplyFixtureItem(String id, Item fallback) {
        return BuiltInRegistries.ITEM.getOptional(net.minecraft.resources.Identifier.parse(id)).orElse(fallback);
    }

    private static void equipmentSupply(GameTestHelper h, MilitaryRole role, Item weaponItem) {
        var f = fixture(h, 29, BlockPos.ZERO, role);
        protectionFloor(f, -6, 20);
        clearTestHostiles(f);
        mode(f, Military.Mode.GUARD);
        f.s.military.putString("shift", "INTEGRAL");
        var provider = f.p.east(14);
        f.l.setBlockAndUpdate(provider, WorkModule.INDUSTRIAL.get().defaultBlockState());
        var station = ((WorkBlockEntity) f.l.getBlockEntity(provider)).station();
        station.profession = Profession.FARMER;
        station.setChanged();
        var pos = provider.west(2);
        f.l.setBlockAndUpdate(pos, Blocks.BARREL.defaultBlockState());
        linkMilitaryBarrel(f, station, pos);
        var barrel = (net.minecraft.world.level.block.entity.BarrelBlockEntity) f.l.getBlockEntity(pos);
        var weapon = new ItemStack(weaponItem);
        weapon.setDamageValue(12);
        weapon.enchant(ForgeFixtures.enchantment(f.l, Enchantments.UNBREAKING), 2);
        var helmet = new ItemStack(Items.GOLDEN_HELMET);
        var expectedWeapon = weapon.copy();
        barrel.setItem(0, weapon);
        barrel.setItem(1, new ItemStack(Items.SHIELD));
        barrel.setItem(2, new ItemStack(Items.DIAMOND_HELMET));
        var chestplate = supplyFixtureItem("amethystequipment:amethyst_chestplate", Items.IRON_CHESTPLATE);
        barrel.setItem(3, new ItemStack(chestplate));
        barrel.setItem(4, new ItemStack(Items.ARROW, 64));
        f.s.equipment.setItem(2, helmet);
        if (role == MilitaryRole.KNIGHT) {
            f.s.equipment.setItem(0, new ItemStack(Items.IRON_SPEAR));
        }
        f.v.setNoAi(false);
        var sequence = h.startSequence();
        if (role == MilitaryRole.KNIGHT) {
            sequence.thenWaitUntil(() -> check(f.v.getVehicle() != null, "Knight did not mount before restocking"))
                    .thenExecute(() -> f.s.equipment.setItem(0, ItemStack.EMPTY));
        }
        sequence.thenWaitUntil(() -> check(!f.s.equipment.getItem(3).isEmpty()
                && f.s.equipment.getItem(0).is(weaponItem)
                && (role != MilitaryRole.ARCHER || barrel.getItem(4).getCount() == 14),
                "Supplies not collected: " + role + " location=" + f.v.position() + " post=" + f.p))
            .thenExecute(() -> {
                check(barrel.getItem(0).isEmpty() && barrel.getItem(1).isEmpty() && barrel.getItem(3).isEmpty()
                        && f.v.getItemBySlot(EquipmentSlot.CHEST).is(chestplate),
                        "Equipment was duplicated or not transferred");
                System.out.println("KRAFTCITY_SUPPLY role=" + role + " weapon=" + BuiltInRegistries.ITEM.getKey(weaponItem)
                        + " chestplate=" + BuiltInRegistries.ITEM.getKey(chestplate));
                check(ItemStack.matches(expectedWeapon, f.v.getMainHandItem())
                        && f.s.equipment.getItem(2) == helmet && barrel.getItem(2).is(Items.DIAMOND_HELMET),
                        "Durability, enchantments or manually equipped helmet changed");
                check(barrel.getItem(4).getCount() == (role == MilitaryRole.ARCHER ? 14 : 64),
                        "Wrong projectile allocation");
            }).thenWaitUntil(() -> check(f.v.distanceToSqr(Vec3.atBottomCenterOf(f.p.above())) < 6
                    && (role != MilitaryRole.KNIGHT || f.v.getVehicle() != null),
                    "Equipped resident did not return to duty"))
            .thenExecute(f.v::discard).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=650,
            environment="residenciasaldeoes:batch/warrior_arena_reference")
    public static void update1244_warrior_arena_reference(GameTestHelper h) {
        arenaReference(h, MilitaryRole.WARRIOR);
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=650,
            environment="residenciasaldeoes:batch/archer_arena_reference")
    public static void update1244_archer_arena_reference(GameTestHelper h) {
        arenaReference(h, MilitaryRole.ARCHER);
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=650,
            environment="residenciasaldeoes:batch/knight_arena_reference")
    public static void update1244_knight_arena_reference(GameTestHelper h) {
        arenaReference(h, MilitaryRole.KNIGHT);
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=650,
            environment="residenciasaldeoes:batch/ravager_arena_reference")
    public static void update1244_ravager_arena_reference(GameTestHelper h) {
        arenaReference(h, null);
    }

    private static void arenaReference(GameTestHelper h, MilitaryRole role) {
        var f = fixture(h, 29, BlockPos.ZERO, role == null ? MilitaryRole.WARRIOR : role);
        protectionFloor(f, -5, 17);
        clearTestHostiles(f);
        mode(f, Military.Mode.GUARD);
        f.s.military.putString("shift", "INTEGRAL");
        var shield = new ItemStack(Items.SHIELD);
        if (role == MilitaryRole.WARRIOR || role == MilitaryRole.KNIGHT)
            f.s.equipment.setItem(1, shield);
        if (role == MilitaryRole.ARCHER) {
            f.s.equipment.setItem(0, new ItemStack(Items.BOW));
            f.s.setItem(0, new ItemStack(Items.ARROW, 50));
        } else if (role == MilitaryRole.WARRIOR) {
            f.s.equipment.setItem(0, new ItemStack(br.com.kraftcity.industry.IndustrialTools.SWORD.get()));
        } else if (role == MilitaryRole.KNIGHT) {
            f.s.equipment.setItem(0, new ItemStack(br.com.kraftcity.industry.IndustrialTools.SPEAR.get()));
        }
        var unit = role == null ? mob(f, EntityType.RAVAGER, 0) : f.v;
        if (role == null) f.v.discard();
        else f.v.setNoAi(false);
        var sequence = h.startSequence();
        if (role == MilitaryRole.KNIGHT) sequence.thenWaitUntil(() -> check(f.v.getVehicle() != null, "Knight did not mount"));
        var target = new Mob[1];
        var previousPosition = new Vec3[1];
        var started = new long[1];
        var hit = new long[]{-1};
        var maximumMove = new double[1];
        var distanceAtHit = new double[1];
        sequence.thenExecute(() -> {
            var position = role == MilitaryRole.KNIGHT ? unit.getVehicle().position() : unit.position();
            var zombie = mob(f, EntityType.ZOMBIE, 9);
            zombie.setPos(position.add(9, 0, 0));
            zombie.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR).setBaseValue(0);
            zombie.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(40);
            zombie.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE).setBaseValue(4);
            zombie.setHealth(40);
            zombie.setNoGravity(true);
            zombie.setRemainingFireTicks(0);
            zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.CARVED_PUMPKIN));
            target[0] = zombie;
            if (role == null) {
                unit.setNoAi(false);
                unit.setTarget(zombie);
            } else {
                Military.select(f.s, EntityType.ZOMBIE, true);
                unit.setLastHurtByMob(zombie);
                f.s.military.store("target", UUIDUtil.CODEC, zombie.getUUID());
            }
            previousPosition[0] = position;
            started[0] = f.l.getGameTime();
        }).thenWaitUntil(() -> {
            var opponent = target[0];
            var actor = role == MilitaryRole.KNIGHT && unit.getVehicle() instanceof LivingEntity horse ? horse : unit;
            var pos = actor.position();
            long ticks = f.l.getGameTime() - started[0];
            if (hit[0] < 0) {
                maximumMove[0] = Math.max(maximumMove[0], pos.subtract(previousPosition[0]).horizontalDistance());
                previousPosition[0] = pos;
                if (opponent.getHealth() < 40) {
                    hit[0] = ticks;
                    distanceAtHit[0] = pos.distanceTo(opponent.position());
                }
            }
            // Give the same stationary opponent the same melee attack when its target comes within reach.
            if (opponent.isAlive() && ticks > 0 && ticks % 20 == 0
                    && actor.distanceToSqr(opponent) < 6.25 && opponent.hasLineOfSight(actor))
                opponent.doHurtTarget(f.l, actor);
            check(!opponent.isAlive() || !unit.isAlive() || ticks >= 280, "Running the arena");
            check(hit[0] >= 0, "No authentic combat damage in the arena for " + role);
            System.out.printf(Locale.ROOT,
                    "KRAFTCITY_ARENA role=%s first_hit_ticks=%d first_hit_distance=%.3f max_travel_blocks_tick=%.3f"
                    + " end_ticks=%d opponent_hp=%.1f unit_hp=%.1f unit_max=%.1f shield_wear=%d%n",
                    role == null ? "RAVAGER" : role, hit[0], distanceAtHit[0], maximumMove[0], ticks,
                    opponent.getHealth(), unit.getHealth(), unit.getMaxHealth(), shield.getDamageValue());
            opponent.discard();
            unit.discard();
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=500,
            environment="residenciasaldeoes:batch/knight_equivalent_lance_damage")
    public static void knight_stationary_lances_match_same_material_swords(GameTestHelper h) {
        var f=fixture(h,27,BlockPos.ZERO,MilitaryRole.KNIGHT);
        clearTestHostiles(f);
        mode(f,Military.Mode.GUARD);
        f.s.military.putString("shift","INTEGRAL");
        var warrior=fixture(h,27,new BlockPos(6,0,0),MilitaryRole.WARRIOR);
        warrior.s.military.putString("shift","INTEGRAL");
        warrior.v.setPos(Vec3.atBottomCenterOf(f.p.west(2).above()));
        f.v.setNoAi(false);
        var sequence=h.startSequence().thenWaitUntil(()->check(f.v.getVehicle()
                instanceof net.minecraft.world.entity.animal.equine.Horse,"Knight never mounted"));
        for (var tier:List.of("wooden","stone","copper","iron","golden","diamond","emerald","netherite")) {
            var sword=new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(
                    net.minecraft.resources.Identifier.fromNamespaceAndPath(tier.equals("emerald") ? "residenciasaldeoes" : "minecraft", tier+"_sword")));
            var spear=new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(
                    net.minecraft.resources.Identifier.fromNamespaceAndPath(tier.equals("emerald") ? "residenciasaldeoes" : "minecraft", tier+"_spear")));
            var target=new LivingEntity[1];
            sequence.thenExecute(()->{
                check(!sword.isEmpty() && spear.is(net.minecraft.tags.ItemTags.SPEARS),"Missing native "+tier+" gear");
                f.v.setNoAi(true);
                warrior.s.equipment.setItem(0,sword);
                f.s.equipment.setItem(0,spear);
                Military.bind(warrior.s,warrior.v);
                Military.bind(f.s,f.v);
                target[0]=mob(warrior,EntityType.ZOMBIE,2);
                target[0].setPos(warrior.v.position().add(2,0,0));
                target[0].getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR).setBaseValue(0);
            }).thenIdle(2).thenExecute(()->{
                var opponent=target[0];
                // These two residents may straddle the active template's chunk border.
                // Run the normal equipment tick on both before measuring either weapon.
                warrior.v.tick();
                f.v.tick();
                warrior.v.setLastHurtByMob(opponent);
                check(Military.authorized(f.l,warrior.s,warrior.v,opponent),"Sword reference lacks a legal target: "+tier);
                check(warrior.v.doHurtTarget(f.l,opponent),"Sword reference failed: "+tier);
                float swordDamage=opponent.getMaxHealth()-opponent.getHealth();

                opponent.setHealth(opponent.getMaxHealth());
                opponent.invulnerableTime=0;
                opponent.setDeltaMovement(Vec3.ZERO);
                opponent.setPos(f.v.getVehicle().position().add(2,0,0));
                f.s.military.remove("attackAt");
                Military.combat(f.l,f.s,f.v,opponent);

                float spearDamage=opponent.getMaxHealth()-opponent.getHealth();
                check(swordDamage>0 && Math.abs(swordDamage-spearDamage)<.01F && spear.getDamageValue()==1,
                        tier+" unarmored base damage: sword="+swordDamage+", spear="+spearDamage+", wear="+spear.getDamageValue());

                opponent.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR).setBaseValue(8);
                opponent.setHealth(opponent.getMaxHealth());
                opponent.invulnerableTime=0;
                f.s.military.remove("attackAt");
                Military.combat(f.l,f.s,f.v,opponent);
                float armored=opponent.getMaxHealth()-opponent.getHealth();
                check(armored>0 && armored<spearDamage && spear.getDamageValue()==2,
                        tier+" armor must mitigate a single strike");
                opponent.setHealth(opponent.getMaxHealth());
                opponent.invulnerableTime=0;
                spear.enchant(ForgeFixtures.enchantment(f.l,Enchantments.SHARPNESS),2);
                f.s.military.remove("attackAt");
                Military.combat(f.l,f.s,f.v,opponent);
                float enchanted=opponent.getMaxHealth()-opponent.getHealth();
                check(enchanted>armored && spear.getDamageValue()==3,
                        tier+" Sharpness must increase damage without a second wear event");
                opponent.discard();
            });
        }
        sequence.thenExecute(()->{
            f.v.discard();
            warrior.v.discard();
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=500,
            environment="residenciasaldeoes:batch/knight_following_combat_drops")
    public static void knight_follow_collects_local_drops_without_dismounting(GameTestHelper h) {
        var f=fixture(h,26,BlockPos.ZERO,MilitaryRole.KNIGHT);
        var floor=f.p.offset(-2,-1,-2);
        for (var pos:BlockPos.betweenClosed(floor,floor.offset(8,0,8)))
            f.l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        clearTestHostiles(f);
        mode(f,Military.Mode.FOLLOW);
        f.s.military.putString("shift","INTEGRAL");
        f.l.addNewPlayer(f.player);
        f.v.setNoAi(false);
        var drops=new net.minecraft.world.entity.item.ItemEntity[2];
        h.startSequence().thenWaitUntil(()->check(f.v.getVehicle()
                instanceof net.minecraft.world.entity.animal.equine.Horse,"Following knight must mount")).thenExecute(()->{
            var mine=f.v.getVehicle().position().add(.7,0,0);
            var distant=f.v.getVehicle().position().add(5,0,0);
            drops[0]=new net.minecraft.world.entity.item.ItemEntity(f.l,mine.x,mine.y,mine.z,new ItemStack(Items.SLIME_BALL,3));
            drops[1]=new net.minecraft.world.entity.item.ItemEntity(f.l,distant.x,distant.y,distant.z,new ItemStack(Items.SLIME_BALL,2));
            for (var drop:drops) {
                drop.getPersistentData().putBoolean("KraftCityCombatLoot",true);
                drop.setNoPickUpDelay();
                f.l.addFreshEntity(drop);
            }
        }).thenWaitUntil(()->{
            check(!drops[0].isAlive() && f.s.getItem(0).is(Items.SLIME_BALL) && f.s.getItem(0).getCount()==3,
                    "Nearby combat drops were not transferred to the soldier inventory");
        }).thenIdle(15).thenExecute(()->{
            check(f.v.isPassenger() && drops[1].isAlive() && drops[1].getItem().getCount()==2,
                    "Following detoured, dismounted, or touched a distant drop");
            drops[1].discard();
            f.v.discard();
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=700,
            environment="residenciasaldeoes:batch/knight_follow_rough_route")
    public static void knight_follows_owner_around_a_wall_while_mounted(GameTestHelper h) {
        var area=new IsolatedGameTestArea(h,new BlockPos(495616,0,155648));
        var center=h.absolutePos(new BlockPos(8,35,8)).offset(area.offset);
        area.include(center.offset(-14,0,-14),center.offset(16,0,14));
        area.whenReady(h,()->{
            for (var cell:BlockPos.betweenClosed(center.offset(-12,0,-12),center.offset(15,0,12)))
                h.getLevel().setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
            var f=fixture(h,35,area.offset,MilitaryRole.KNIGHT);
            clearTestHostiles(f);
            mode(f,Military.Mode.FOLLOW);
            f.s.military.putString("shift","INTEGRAL");
            for (var block:BlockPos.betweenClosed(f.p.offset(4,1,-5),f.p.offset(4,3,5)))
                f.l.setBlockAndUpdate(block,Blocks.COBBLESTONE.defaultBlockState());
            f.l.addNewPlayer(f.player);
            f.v.setNoAi(false);
            var first=new net.minecraft.world.entity.animal.equine.Horse[1];
            h.startSequence().thenWaitUntil(()->{
                check(f.v.getVehicle() instanceof net.minecraft.world.entity.animal.equine.Horse,
                        "The following knight did not mount");
                first[0]=(net.minecraft.world.entity.animal.equine.Horse)f.v.getVehicle();
            }).thenExecute(()->f.player.setPos(Vec3.atBottomCenterOf(f.p.east(11).above())))
            .thenWaitUntil(()->check(f.v.getVehicle()==first[0] && first[0].getX()>f.p.getX()+5
                    && first[0].distanceToSqr(f.player)<=49,
                    "The horse did not follow around the wall at "+first[0].position()
                            +" for owner "+f.player.position()))
            .thenExecute(()->{f.v.discard();area.release();}).thenSucceed();
        });
    }

    private static void fightNativeSlimes(GameTestHelper h,MilitaryRole role,Military.Mode mode,BlockPos offset) {
        var area=new IsolatedGameTestArea(h,offset);
        var origin=h.absolutePos(new BlockPos(8,35,8)).offset(area.offset);
        area.include(origin.offset(-14,0,-14),origin.offset(15,0,14));
        area.whenReady(h,() -> {
            for (var floor:BlockPos.betweenClosed(origin.offset(-12,0,-12),origin.offset(12,0,12)))
                h.getLevel().setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
            var f=fixture(h,35,area.offset,role);
            clearTestHostiles(f);
            mode(f,mode);
            f.s.military.putString("shift","INTEGRAL");
            var weapon=new ItemStack(switch(role) {
                case ARCHER -> Items.BOW;
                case KNIGHT -> Items.NETHERITE_SPEAR;
                case WARRIOR -> Items.NETHERITE_SWORD;
            });
            if(role==MilitaryRole.ARCHER) {
                f.s.setItem(0,new ItemStack(Items.ARROW,50));
                weapon.enchant(ForgeFixtures.enchantment(f.l,Enchantments.POWER),5);
            } else {
                weapon.enchant(ForgeFixtures.enchantment(f.l,Enchantments.SHARPNESS),5);
            }
            f.s.equipment.setItem(0,weapon);
            var enemy=EntityType.SLIME.create(f.l,EntitySpawnReason.COMMAND);
            enemy.setSize(4,true);
            enemy.setNoAi(true);
            enemy.setPersistenceRequired();
            enemy.setPos(Vec3.atBottomCenterOf(f.p.east(7).above()));
            f.l.addFreshEntity(enemy);
            var seen=new boolean[2];
            var lastThreat=new long[]{f.l.getGameTime()};
            f.v.setNoAi(false);
            h.startSequence().thenWaitUntil(()->{
                var all=f.l.getEntitiesOfClass(net.minecraft.world.entity.monster.Slime.class,
                    f.v.getBoundingBox().inflate(27),Entity::isAlive);
                for (var slime:all) {
                    if (slime.getSize()==2) seen[0]=true;
                    if (slime.getSize()==1) seen[1]=true;
                }
                if (!all.isEmpty()) lastThreat[0]=f.l.getGameTime();
                if (mode==Military.Mode.GUARD && seen[0] && !seen[1] && role==MilitaryRole.KNIGHT)
                    check(f.v.isPassenger(),"Knight got off while chasing reachable split Slimes");
                check(seen[0] && seen[1] && all.isEmpty() && f.l.getGameTime()-lastThreat[0]>32,
                        "Native split cycle unfinished: "+role+", visible sizes="+all.stream().map(s->s.getSize()).toList()
                            +", medium="+seen[0]+", small="+seen[1]+", soldier="+f.v.position()
                            +", horse="+f.v.getVehicle()+", post="+f.p+", mob data="+all.stream().map(a->a.position()+" hp="+a.getHealth()).toList()
                            +", station="+f.s.military);
            }).thenExecute(()->{f.v.discard();area.release();}).thenSucceed();
        });
    }


    private static F fixture(GameTestHelper h){
        return fixture(h,2);
    }
    private static F fixture(GameTestHelper h,int y){
        return fixture(h,y,BlockPos.ZERO);
    }
    private static F fixture(GameTestHelper h,int y,BlockPos offset){
        return fixture(h, y, offset, null);
    }

    private static F fixture(GameTestHelper h,int y,BlockPos offset,MilitaryRole role){
        var l=h.getLevel();br.com.kraftcity.test.ForgeFixtures.setDayTime(l, 1000);l.setWeatherParameters(10000,0,false,false);l.setRainLevel(0);
        var home=h.absolutePos(new BlockPos(2,y,2)).offset(offset);
        var p=h.absolutePos(new BlockPos(8,y,8)).offset(offset);
        for(var at:BlockPos.betweenClosed(p.offset(-4,-1,-4),p.offset(4,-1,4)))l.setBlock(at,Blocks.STONE.defaultBlockState(),3);
        l.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState(),3);((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)l.getBlockEntity(home)).setDimensions(11, 11);
        var v=IsolatedGameTestArea.spawnVillager(h,new BlockPos(8,y+1,8),offset);v.setAge(0);v.setNoAi(true);check(ResidenceData.get(l).link(l,home,v).equals("ok"),"Soldier home");v.setPos(p.getX()+.5,p.getY()+1,p.getZ()+.5);
        l.setBlock(p,WorkModule.MILITARY.get().defaultBlockState(),3);var s=((WorkBlockEntity)l.getBlockEntity(p)).station();var player=ForgeFixtures.survivalPlayer(l,new GameProfile(UUID.randomUUID(),"MilitaryTest"));player.setPos(v.position());s.setItem(31,new ItemStack(Items.EMERALD,30));
        String result=role==null?Employment.hire(player,s,v.getUUID(),Profession.SOLDIER)
                :Employment.hireMilitary(player,s,v.getUUID(),role);
        check(result.equals("ok"),"Military hire "+result+" tracked="+(l.getEntity(v.getUUID())==v));
        return new F(l,s,v,player,home,p);
    }
    @GameTest(structure="residenciasaldeoes:empty", maxTicks=750, environment="residenciasaldeoes:batch/kc129_direct_archer")
    public static void travelling_archer_reacts_to_a_target_at_nine_before_any_hit(GameTestHelper h) {
        var isolated = new IsolatedGameTestArea(h, new BlockPos(320512, 0, 263168));
        var origin = h.absolutePos(new BlockPos(8, 38, 8)).offset(isolated.offset);
        isolated.include(origin.offset(-8, 0, -8), origin.offset(48, 0, 8));
        isolated.whenReady(h, () -> {
            var f = fixture(h, 38, isolated.offset);
            protectionFloor(f, -8, 48);
            clearTestHostiles(f);
            mode(f, Military.Mode.GUARD);
            f.s.equipment.setItem(0, new ItemStack(Items.BOW));
            f.s.setItem(0, new ItemStack(Items.ARROW, 12));
            f.s.military.putBoolean("guard_order", true);
            f.v.setPos(Vec3.atBottomCenterOf(f.p.east(29).above()));
            f.v.setOnGround(true);
            f.v.setNoAi(false);
            check(f.v.getNavigation().moveTo(f.p.getX()+.5, f.p.getY()+1, f.p.getZ()+.5, .5), "Archer has no route to its post");
            var attacker = mob(f, EntityType.SKELETON, 38);
            attacker.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
            attacker.setTarget(f.v);
            f.v.tickCount -= Math.floorMod(f.v.tickCount, 5);
            attacker.setPos(f.v.position().add(9.05, 0, 0));
            Military.tick(f.l, f.s, f.v);
            check(!Military.defendingDuringTravel(f.v), "An aggressor beyond nine blocks stopped the commute");
            attacker.setPos(f.v.position().add(9, 0, 0));
            float health = attacker.getHealth();
            Military.tick(f.l, f.s, f.v);
            check(Military.defendingDuringTravel(f.v) && f.v.getLastHurtByMob() == null,
                "An aggressor at exactly nine blocks was ignored until it struck");
            ForgeFixtures.setDayTime(f.l, 12800);
            h.startSequence().thenWaitUntil(() -> check(attacker.getHealth() < health && f.s.countItem(Items.ARROW) < 12,
                    "The equipped archer stopped shooting after the shift boundary"))
                .thenExecute(() -> {
                    attacker.discard();
                    ForgeFixtures.setDayTime(f.l, 1000);
                })
                .thenWaitUntil(() -> check(!Military.defendingDuringTravel(f.v)
                    && f.v.distanceToSqr(Vec3.atBottomCenterOf(f.p.above())) < .04, "Archer did not resume guard duty"))
                .thenExecute(() -> { f.v.discard(); isolated.release(); }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=700, environment="residenciasaldeoes:batch/kc129_direct_sword")
    public static void swordsman_reacts_to_a_pursuer_on_the_way_to_bed(GameTestHelper h) {
        var isolated = new IsolatedGameTestArea(h, new BlockPos(321536, 0, 263168));
        isolated.whenReady(h, () -> {
            var f = fixture(h, 38, isolated.offset);
            protectionFloor(f, -9, 12);
            clearTestHostiles(f);
            var bed = protectionBed(f);
            f.s.equipment.setItem(0, new ItemStack(Items.IRON_SWORD));
            f.v.setPos(Vec3.atBottomCenterOf(f.p.east(6).above()));
            f.v.setOnGround(true);
            f.v.setNoAi(false);
            ForgeFixtures.setDayTime(f.l, 14500);
            var pursuer = mob(f, EntityType.ZOMBIE, 10);
            float initialHealth = pursuer.getHealth();
            h.startSequence().thenWaitUntil(() -> check(br.com.residenciasaldeoes.VillagerResidenceEvents.returningFromWork(f.v), "Soldier did not start walking home"))
                .thenExecute(() -> pursuer.setTarget(f.v))
                .thenWaitUntil(() -> check(pursuer.getHealth() < initialHealth && f.s.equipment.getItem(0).getDamageValue() > 0,
                    "Returning soldier did not use the equipped sword before the pursuer struck"))
                .thenExecute(pursuer::discard)
                .thenWaitUntil(() -> check(f.v.getSleepingPos().filter(bed::equals).isPresent()
                    && ResidenceData.get(f.l).owner(f.v.getUUID()).pos.equals(f.home) && f.s.worker.equals(f.v.getUUID()),
                    "Soldier lost its route to the bed or a persistent link"))
                .thenExecute(() -> { f.v.discard(); isolated.release(); }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=2000, environment="residenciasaldeoes:batch/kc129_integral_recovery")
    public static void integral_soldier_works_across_shifts_and_sleeps_until_full_health(GameTestHelper h) {
        var isolated = new IsolatedGameTestArea(h, new BlockPos(322560, 0, 263168));
        isolated.whenReady(h, () -> {
            var f = fixture(h, 38, isolated.offset);
            protectionFloor(f, -9, 10);
            clearTestHostiles(f);
            mode(f, Military.Mode.GUARD);
            f.s.equipment.setItem(0, new ItemStack(Items.IRON_SWORD));
            var menu = new SoldierMenu(1, f.player.getInventory(), f.s, null);
            f.player.containerMenu = menu;
            MilitaryNetwork.apply(f.player, menu, 1, "INTEGRAL");
            var restored = EmploymentData.load(EmploymentData.get(f.l).save(new CompoundTag())).station(f.s.id);
            check(restored.military.getStringOr("shift", "").equals("INTEGRAL"), "Integral selection did not survive station serialization");
            var bed = protectionBed(f);
            long[] sleepingAt = {0};
            final int awakeInterval = MilitaryModule.HEAL_TICKS.get();
            f.v.setHealth(f.v.getMaxHealth()/2);
            f.v.setNoAi(false);
            ForgeFixtures.setDayTime(f.l, 14000);
            h.startSequence().thenExecuteFor(25, () -> check(Military.onDuty(f.l, f.s) && !f.v.isSleeping()
                && !Military.recovering(f.s, f.v) && f.v.distanceToSqr(Vec3.atBottomCenterOf(f.p.above())) < .04,
                "At exactly half health, the Integral guard should stay on duty at night"))
                .thenExecute(() -> {
                    ForgeFixtures.setDayTime(f.l, 1100);
                    f.v.setHealth(f.v.getMaxHealth()/2 - 1);
                })
                .thenWaitUntil(() -> check(f.v.getSleepingPos().filter(bed::equals).isPresent(), "Guard did not walk to bed in daylight"))
                .thenExecute(() -> sleepingAt[0] = f.l.getGameTime())
                .thenWaitUntil(() -> check(f.v.getHealth() >= f.v.getMaxHealth()/2, "Bed did not heal the first health point"))
                .thenExecute(() -> check(f.l.getGameTime() - sleepingAt[0] < awakeInterval,
                    "Sleeping Integral recovery was not faster than an awake soldier"))
                .thenWaitUntil(() -> check(f.v.getHealth() > f.v.getMaxHealth()/2, "Bed did not heal past half health"))
                .thenExecute(() -> check(Military.recovering(f.s, f.v) && f.v.isSleeping(), "Guard abandoned recovery above half health"))
                .thenWaitUntil(() -> check(f.v.getHealth() == f.v.getMaxHealth() && !f.v.isSleeping()
                    && !Military.recovering(f.s, f.v) && f.v.distanceToSqr(Vec3.atBottomCenterOf(f.p.above())) < .04,
                    "Guard did not heal fully and return to its post; health="+f.v.getHealth()+" position="+f.v.position()))
                .thenExecute(() -> { f.v.discard(); isolated.release(); }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=1400, environment="residenciasaldeoes:batch/kc129_residential_invasion")
    public static void residential_invasion_mobilizes_three_shifts_and_recovery_resumes(GameTestHelper h) {
        var isolated = new IsolatedGameTestArea(h, new BlockPos(323584, 0, 263168));
        var origin = h.absolutePos(new BlockPos(8, 38, 8)).offset(isolated.offset);
        isolated.include(origin.offset(-12, 0, -12), origin.offset(97, 0, 8));
        isolated.whenReady(h, () -> {
            var day = fixture(h, 38, isolated.offset);
            var night = fixture(h, 38, isolated.offset.east(18));
            var integral = fixture(h, 38, isolated.offset.east(35));
            var outside = fixture(h, 38, isolated.offset.east(85));
            protectionFloor(day, -9, 96);
            clearTestHostiles(day);
            var dayBed = protectionBed(day);
            var integralBed = protectionBed(integral);
            for (var f : List.of(day, night, integral, outside)) {
                mode(f, Military.Mode.GUARD);
                f.s.equipment.setItem(0, new ItemStack(Items.IRON_SWORD));
                f.v.setNoAi(false);
            }
            night.s.military.putString("shift", "NIGHT");
            night.s.equipment.setItem(0, new ItemStack(Items.BOW));
            night.s.setItem(0, new ItemStack(Items.ARROW, 12));
            integral.s.military.putString("shift", "INTEGRAL");
            integral.v.setHealth(integral.v.getMaxHealth()/2 - 1);
            ForgeFixtures.setDayTime(day.l, 14200);
            var invader = new Mob[1];
            h.startSequence().thenWaitUntil(() -> check(day.v.getSleepingPos().filter(dayBed::equals).isPresent()
                && integral.v.getSleepingPos().filter(integralBed::equals).isPresent(), "Sleeping and recovering guards did not reach their beds"))
                .thenExecute(() -> {
                    var zombie = mob(day, EntityType.ZOMBIE, 0);
                    zombie.setPos(Vec3.atBottomCenterOf(day.home.east(3).above()));
                    zombie.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(80);
                    zombie.setHealth(80);
                    invader[0] = zombie;
                    check(ResidenceData.get(day.l).owner(day.v.getUUID()).bounds().contains(zombie.position()), "Invader missed the residential boundary");
                }).thenWaitUntil(() -> check(Military.defendingResidence(day.v) && Military.defendingResidence(night.v)
                    && Military.defendingResidence(integral.v) && !day.v.isSleeping() && !integral.v.isSleeping(),
                    "An intersecting soldier ignored the invasion or stayed asleep"))
                .thenWaitUntil(() -> check(night.s.countItem(Items.ARROW) < 12 && day.s.equipment.getItem(0).getDamageValue()>0,
                    "Mobilized guards did not use their bow and sword"))
                .thenExecute(() -> {
                    check(!Military.defendingResidence(outside.v) && !Military.authorized(day.l, outside.s, outside.v, invader[0]), "A distant soldier joined an unrelated invasion");
                    invader[0].discard();
                })
                .thenWaitUntil(() -> check(day.v.getSleepingPos().filter(dayBed::equals).isPresent()
                    && integral.v.getSleepingPos().filter(integralBed::equals).isPresent() && Military.recovering(integral.s, integral.v)
                    && night.v.distanceToSqr(Vec3.atBottomCenterOf(night.p.above())) < .04,
                    "After the invasion, sleep, recovery or the original guard post failed to resume"))
                .thenExecute(() -> {
                    for (var f : List.of(day, night, integral, outside)) f.v.discard();
                    isolated.release();
                }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=850, environment="residenciasaldeoes:batch/kc129_interrupted_meal")
    public static void residential_invasion_pauses_a_meal_and_resumes_it_above_the_hunger_threshold(GameTestHelper h) {
        var isolated = new IsolatedGameTestArea(h, new BlockPos(324608, 0, 263168));
        isolated.whenReady(h, () -> {
            var f = fixture(h, 38, isolated.offset);
            protectionFloor(f, -9, 10);
            clearTestHostiles(f);
            mode(f, Military.Mode.GUARD);
            f.s.military.putString("shift", "INTEGRAL");
            f.s.equipment.setItem(0, new ItemStack(Items.IRON_SWORD));
            var data = ResidenceData.get(f.l);
            data.setResidentHunger(f.v.getUUID(), 6);
            var plate = f.home.east(2).above();
            f.l.setBlockAndUpdate(plate, ResidenciasDosAldeoes.BREAD_PLATE.get().defaultBlockState());
            f.v.setPos(Vec3.atBottomCenterOf(plate.west()));
            f.v.setOnGround(true);
            f.v.setNoAi(false);
            var invader = new Mob[1];
            h.startSequence().thenWaitUntil(() -> check(data.residentHunger(f.v.getUUID()) == 8
                && br.com.residenciasaldeoes.ResidentialMeals.seated(f.v), "Guard did not eat the first portion"))
                .thenExecute(() -> {
                    var zombie = mob(f, EntityType.ZOMBIE, 0);
                    zombie.setPos(Vec3.atBottomCenterOf(f.home.east(4).above()));
                    zombie.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(200);
                    zombie.setHealth(200);
                    invader[0] = zombie;
                })
                .thenWaitUntil(() -> check(Military.defendingResidence(f.v)
                    && !br.com.residenciasaldeoes.ResidentialMeals.ownsNavigation(f.v), "Invasion did not release the meal navigation"))
                .thenIdle(240)
                .thenExecute(() -> {
                    var state = f.l.getBlockState(plate);
                    check(invader[0].isAlive() && invader[0].getHealth() < 200 && data.residentHunger(f.v.getUUID()) == 8
                        && state.is(ResidenciasDosAldeoes.BREAD_PLATE.get())
                        && state.getValue(br.com.residenciasaldeoes.block.SharedPlateBlock.BITES) == 1,
                        "Combat did not preempt consumption or preserve its remaining portions");
                    invader[0].discard();
                })
                .thenWaitUntil(() -> check(data.residentHunger(f.v.getUUID()) == 16
                    && !br.com.residenciasaldeoes.ResidentialMeals.ownsNavigation(f.v)
                    && f.v.distanceToSqr(Vec3.atBottomCenterOf(f.p.above())) < .04,
                    "Interrupted meal did not finish above the normal threshold or the soldier did not return to the post"))
                .thenExecute(() -> { f.v.discard(); isolated.release(); }).thenSucceed();
        });
    }

    private static void protectionFloor(F fixture, int firstX, int lastX) {
        for (var floor : BlockPos.betweenClosed(fixture.p.offset(firstX, 0, -9), fixture.p.offset(lastX, 0, 6))) {
            if (fixture.l.getBlockEntity(floor) == null) fixture.l.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        }
    }

    private static BlockPos protectionBed(F fixture) {
        var bed = fixture.home.east().above();
        var state = ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
        fixture.l.setBlockAndUpdate(bed, state.setValue(BedBlock.PART, BedPart.HEAD));
        fixture.l.setBlockAndUpdate(bed.south(), state.setValue(BedBlock.PART, BedPart.FOOT));
        return bed;
    }

    private static <T extends Mob>T mob(F f,EntityType<T> type,int dx){
        var mob=type.create(f.l,net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        mob.setNoAi(true);
        // Match GameTestHelper.spawn and prevent distant test players from despawning the opponent.
        mob.setPersistenceRequired();
        mob.setPos(f.p.getX()+dx+.5,f.p.getY()+1,f.p.getZ()+.5);
        check(f.l.addFreshEntity(mob),"Military fixture could not register "+type);
        return mob;
    }
    private static void clearTestHostiles(F f){
        f.l.getEntitiesOfClass(Monster.class,f.v.getBoundingBox().inflate(40)).forEach(Entity::discard);
    }
    private static void mode(F f,Military.Mode mode){f.s.military.putString("mode",mode.name());}

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1350,environment="residenciasaldeoes:batch/military_travel_defense")
    public static void guard_archer_defends_outside_post_range_and_resumes_the_commute(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(245760,0,196608));
        var post=h.absolutePos(new BlockPos(8,38,8)).offset(area.offset);
        area.include(post.offset(-6,0,-6),post.offset(48,0,4));
        area.whenReady(h,()->{
            var f=fixture(h,38,area.offset);
            clearTestHostiles(f);
            for(var pos:BlockPos.betweenClosed(f.p.offset(-2,0,-4),f.p.offset(48,0,4)))
                if(!pos.equals(f.p))f.l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
            mode(f,Military.Mode.GUARD);
            f.s.equipment.setItem(0,new ItemStack(Items.BOW));
            f.s.setItem(0,new ItemStack(Items.ARROW,8));
            f.s.military.putBoolean("guard_order",true);
            f.v.setPos(Vec3.atBottomCenterOf(f.p.east(29).above()));
            f.v.setOnGround(true);
            f.v.setNoAi(false);
            var attacker=mob(f,net.minecraft.world.entity.EntityType.SKELETON,35);
            check(f.l.getEntity(attacker.getUUID())==attacker,"Transit attacker was not registered");
            attacker.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.IRON_HELMET));
            check(f.v.hurtServer((net.minecraft.server.level.ServerLevel) f.v.level(), attacker.damageSources().mobAttack(attacker),1),"Archer did not receive the attack in transit");
            float health=attacker.getHealth();
            h.startSequence().thenWaitUntil(()->check(Military.defendingDuringTravel(f.v),"Hit did not start transit defence"))
                .thenWaitUntil(()->check(attacker.getHealth()<health&&f.s.countItem(Items.ARROW)<8,
                    "Archer failed to hit the attacker outside the post's firing range: "+f.v.position()
                    +" / "+attacker.position()+" / "+f.s.military+" / "+f.s.countItem(Items.ARROW)
                    +" alive="+attacker.isAlive()+" visible="+f.v.hasLineOfSight(attacker)
                    +" duty="+Military.onDuty(f.l,f.s)))
                .thenExecute(attacker::discard)
                .thenWaitUntil(()->check(f.v.distanceToSqr(Vec3.atBottomCenterOf(f.p.above()))<.04
                    &&!Military.defendingDuringTravel(f.v)&&Military.mode(f.s)==Military.Mode.GUARD,
                    "Archer did not resume the interrupted route: "+f.v.position()))
                .thenExecute(()->{f.v.discard();area.release();}).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=550,environment="residenciasaldeoes:batch/military_travel_home_defense")
    public static void off_duty_soldier_replies_to_damage_before_continuing_home(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(246784,0,196608));
        area.whenReady(h,()->{
            var f=fixture(h,38,area.offset);
            for(var pos:BlockPos.betweenClosed(f.p.offset(-8,0,-8),f.p.offset(8,0,8)))
                if(!pos.equals(f.p)&&!pos.equals(f.home))f.l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
            var bed=f.home.east().above();
            f.l.setBlockAndUpdate(bed,br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(BedBlock.PART,
                net.minecraft.world.level.block.state.properties.BedPart.HEAD).setValue(BedBlock.FACING,Direction.NORTH));
            f.l.setBlockAndUpdate(bed.south(),br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING,Direction.NORTH));
            mode(f,Military.Mode.FREE);
            f.s.equipment.setItem(0,new ItemStack(Items.IRON_SWORD));
            br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 14500);
            f.v.setNoAi(false);
            var attacker=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,1);
            check(f.v.hurtServer((net.minecraft.server.level.ServerLevel) f.v.level(), attacker.damageSources().mobAttack(attacker),1),"Soldier was not hit on the way home");
            float health=attacker.getHealth();
            h.startSequence().thenWaitUntil(()->check(attacker.getHealth()<health
                    &&f.v.getMainHandItem()==f.s.equipment.getItem(0)&&f.v.getMainHandItem().getDamageValue()>0,
                    "Off-duty travel defense did not hit with the equipped sword and debit its durability"))
                .thenExecute(attacker::discard)
                .thenWaitUntil(()->check(f.v.isSleeping()&&f.v.getSleepingPos().filter(bed::equals).isPresent(),
                    "Soldier did not finish the return trip after combat: "+f.v.position()))
                .thenExecute(()->{f.v.discard();br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000);area.release();}).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=500,environment="residenciasaldeoes:batch/military_unshielded_skeleton_retreat")
    public static void soldier_without_shield_runs_toward_shelter_with_sword(GameTestHelper h){
        exerciseSkeletonRetreat(h,false,new BlockPos(269312,0,196608));
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=550,environment="residenciasaldeoes:batch/military_shielded_skeleton_retreat")
    public static void soldier_recedes_with_shield_blocks_a_real_arrow_and_continues_after_breakage(GameTestHelper h){
        exerciseSkeletonRetreat(h,true,new BlockPos(270336,0,196608));
    }

    private static void exerciseSkeletonRetreat(GameTestHelper h,boolean shielded,BlockPos offset){
        var isolated=new IsolatedGameTestArea(h,offset);
        var post=h.absolutePos(new BlockPos(8,38,8)).offset(offset);
        isolated.include(post.offset(-12,0,-12),post.offset(15,0,5));
        isolated.whenReady(h,()->{
            var f=fixture(h,38,isolated.offset);
            for(var cell:BlockPos.betweenClosed(f.p.offset(-12,0,-12),f.p.offset(15,0,5)))
                if(!cell.equals(f.p)&&!cell.equals(f.home))f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
            for(var roof:BlockPos.betweenClosed(f.home.offset(-4,4,-4),f.home.offset(3,4,4)))
                f.l.setBlockAndUpdate(roof,Blocks.STONE.defaultBlockState());
            for(var wall:BlockPos.betweenClosed(f.home.offset(3,1,-4),f.home.offset(3,3,4)))
                f.l.setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState());
            var door=f.home.offset(3,1,2);
            var oak=Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING,Direction.EAST);
            f.l.setBlockAndUpdate(door,oak);
            f.l.setBlockAndUpdate(door.above(),oak.setValue(DoorBlock.HALF,net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
            br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 14500);
            mode(f,Military.Mode.FREE);
            var sword=new ItemStack(Items.IRON_SWORD);
            var shield=new ItemStack(Items.SHIELD);
            f.s.equipment.setItem(0,sword);
            if(shielded)f.s.equipment.setItem(1,shield);
            Military.bind(f.s,f.v);
            var origin=Vec3.atBottomCenterOf(f.p.offset(4,1,2));
            f.v.setPos(origin);
            f.v.setOnGround(true);
            f.v.setNoAi(false);
            var attacker=mob(f,net.minecraft.world.entity.EntityType.SKELETON,11);
            attacker.setPos(attacker.getX(),attacker.getY(),origin.z);
            var initial=new Arrow(f.l,attacker,new ItemStack(Items.ARROW),null);
            initial.setPos(attacker.position());
            initial.setDeltaMovement(f.v.position().subtract(attacker.position()).normalize());
            check(f.v.hurtServer((net.minecraft.server.level.ServerLevel) f.v.level(), initial.damageSources().arrow(initial,attacker),1),"Opening projectile did not register");
            var sequence=h.startSequence().thenWaitUntil(()->{
                check(Military.defendingDuringTravel(f.v)&&f.v.getX()<origin.x-.45,"The soldier did not retreat toward the home");
                check(f.v.getMainHandItem()==sword&&sword.getDamageValue()==0,"Retreat stowed or used the equipped sword");
                if(shielded)check(f.v.isBlocking()&&f.v.getLookAngle().x>.6,"Soldier advanced backward without facing the attacker with the shield");
                else check(!f.v.isBlocking(),"Unshielded soldier claimed to be blocking");
            });
            if(shielded){
                var health=new float[1];
                sequence.thenExecute(()->{
                    health[0]=f.v.getHealth();
                    fireSkeletonArrow(f,attacker);
                }).thenWaitUntil(()->check(shield.getDamageValue()>0&&f.v.getHealth()>=health[0],
                    "A real arrow did not block and wear the shield while retreating"))
                    .thenExecute(()->{
                        // Leave only the final two durability points for a second real impact.
                        shield.setDamageValue(shield.getMaxDamage()-2);
                        fireSkeletonArrow(f,attacker);
                    }).thenWaitUntil(()->check(shield.isEmpty()&&!f.v.isBlocking()&&f.v.getMainHandItem()==sword,
                        "Broken shield did not fall back to unshielded retreat"));
            }
            sequence.thenWaitUntil(()->check(ResidenceData.get(f.l).owner(f.v.getUUID()).contains(f.v.blockPosition())
                    &&f.v.getX()<door.getX()+.05&&!Military.defendingDuringTravel(f.v),
                    "The soldier did not pass the entrance and finish sheltering: "+f.v.position()))
                .thenExecute(()->{
                    var saved=EmploymentData.load(EmploymentData.get(f.l).save(new CompoundTag())).station(f.s.id);
                    check(saved.equipment.getItem(0).is(Items.IRON_SWORD)&&saved.equipment.getItem(1).isEmpty(),
                        "Retreat lost the sword or restored a broken shield");
                    attacker.discard();f.v.discard();isolated.release();
                }).thenSucceed();
        });
    }

    private static void fireSkeletonArrow(F fixture,Skeleton skeleton){
        var arrow=new Arrow(fixture.l,skeleton,new ItemStack(Items.ARROW),null);
        // Reproduce the last segment of the shot so the real projectile tests
        // the shield while the soldier is still moving and facing the attacker.
        var direction=fixture.v.position().subtract(skeleton.position()).multiply(1,0,1).normalize();
        var target=fixture.v.position().add(fixture.v.getDeltaMovement().multiply(1,0,1)).add(0,1.1,0);
        arrow.setPos(target.subtract(direction.scale(1.75)));
        arrow.setBaseDamage(3);
        arrow.shoot(direction.x,0,direction.z,2.4F,0);
        check(fixture.l.addFreshEntity(arrow),"Could not launch the skeleton's arrow");
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=800,environment="residenciasaldeoes:batch/military_unreachable_travel_attacker")
    public static void travelling_swordsman_leaves_an_unreachable_archer_instead_of_stalling(GameTestHelper h){
        var island=new IsolatedGameTestArea(h,new BlockPos(248832,0,196608));
        for(int x=8;x<=48;x+=8)island.include(h.absolutePos(new BlockPos(x,38,8)).offset(island.offset));
        island.whenReady(h,()->{
            var f=fixture(h,38,island.offset);
            for(var cell:BlockPos.betweenClosed(f.p.offset(-10,0,-8),f.p.offset(31,0,3)))
                if(!cell.equals(f.p)&&!cell.equals(f.home))f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
            // Provide a reachable place to take cover on the elevated commute.
            for(var cell:BlockPos.betweenClosed(f.home.offset(-2,3,-2),f.home.offset(2,3,2)))
                f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
            mode(f,Military.Mode.GUARD);
            f.s.equipment.setItem(0,new ItemStack(Items.IRON_SWORD));
            f.s.military.putBoolean("guard_order",true);
            f.v.setPos(Vec3.atBottomCenterOf(f.p.east(21).above()));
            f.v.setOnGround(true);
            f.v.setNoAi(false);
            var attacker=mob(f,net.minecraft.world.entity.EntityType.SKELETON,27);
            attacker.setNoGravity(true);
            attacker.setItemSlot(EquipmentSlot.HEAD,new ItemStack(Items.IRON_HELMET));
            attacker.setPos(attacker.position().add(0,9,0));
            var projectile=new Arrow(f.l,attacker,new ItemStack(Items.ARROW),null);
            // This test applies the damage directly, so give the arrow the same incoming
            // direction it would have on impact. Vanilla randomizes knockback for a stationary arrow.
            projectile.setDeltaMovement(f.v.position().subtract(projectile.position()).normalize().scale(2.4));
            var shot=projectile.damageSources().arrow(projectile,attacker);
            check(f.v.hurtServer((net.minecraft.server.level.ServerLevel) f.v.level(), shot,.2F),"The skeleton's hit did not register");
            h.startSequence().thenWaitUntil(()->check(Military.defendingDuringTravel(f.v),"Initial attack was ignored"))
                .thenExecuteFor(220,()->{
                    if(f.l.getGameTime()%15==0&&f.v.hasLineOfSight(attacker)&&f.v.distanceToSqr(attacker)<24*24)
                        f.v.hurtServer(f.l,shot,.2F);
                })
                .thenWaitUntil(()->check(!Military.defendingDuringTravel(f.v)&&f.v.getX()<f.p.getX()+20&&f.v.getY()>=f.p.getY()+1,
                    "The swordsman did not resume the route past the inaccessible attacker: "+f.v.position()))
                .thenExecute(()->{attacker.discard();f.v.discard();island.release();}).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1000,environment="residenciasaldeoes:batch/military_elevated_partial_commute")
    public static void awakened_guard_descends_before_the_entire_route_to_the_post_is_available(GameTestHelper h){
        var island=new IsolatedGameTestArea(h,new BlockPos(247808,0,196608));
        island.whenReady(h,()->{
            var level=h.getLevel();
            var base=h.absolutePos(new BlockPos(8,34,8)).offset(island.offset);
            var home=base.offset(-9,8,0);
            var post=base.east(8);
            for(var block:BlockPos.betweenClosed(base.offset(-3,0,-4),base.offset(11,0,4)))
                level.setBlockAndUpdate(block,Blocks.STONE.defaultBlockState());
            for(int step=1;step<=8;step++)for(int side=-1;side<=1;side++)
                level.setBlockAndUpdate(base.offset(-step,step,side),Blocks.STONE.defaultBlockState());
            for(var block:BlockPos.betweenClosed(home.offset(-3,0,-3),home.offset(1,0,3)))
                level.setBlockAndUpdate(block,Blocks.OAK_PLANKS.defaultBlockState());
            level.setBlockAndUpdate(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
            var bed=home.west().above();
            var bedState=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING,Direction.NORTH);
            level.setBlockAndUpdate(bed,bedState.setValue(BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.HEAD));
            level.setBlockAndUpdate(bed.south(),bedState);
            var worker=net.minecraft.world.entity.EntityType.VILLAGER.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            worker.setNoAi(true);
            worker.setPos(Vec3.atBottomCenterOf(bed.west()));
            check(level.addFreshEntity(worker)&&ResidenceData.get(level).link(level,home,worker).equals("ok"),"Upper residence fixture");
            level.setBlockAndUpdate(post,WorkModule.MILITARY.get().defaultBlockState());
            var station=((WorkBlockEntity)level.getBlockEntity(post)).station();
            var player=WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"UpperGuard"));
            player.setPos(Vec3.atBottomCenterOf(post.above()));
            station.setItem(31,new ItemStack(Items.EMERALD,30));
            check(Employment.hire(player,station,worker.getUUID(),Profession.SOLDIER).equals("ok"),"Upper guard contract");
            station.military.putString("mode","GUARD");
            station.military.putBoolean("offDuty",true);
            station.equipment.setItem(0,new ItemStack(Items.BOW));
            station.setItem(0,new ItemStack(Items.ARROW,12));
            level.setBlockAndUpdate(post.above(),Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(post.above(2),Blocks.STONE.defaultBlockState());
            br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 14500);
            worker.startSleeping(bed);
            worker.setNoAi(false);
            h.startSequence().thenIdle(4).thenExecute(()->{
                check(worker.isSleeping(),"Guard did not begin asleep next to the raised route");
                br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 1000);
            }).thenWaitUntil(()->check(!worker.isSleeping()&&worker.getY()<=base.getY()+2,
                "The guard waited in the bedroom for a complete route instead of descending: "+worker.position()))
            .thenExecute(()->{level.removeBlock(post.above(2),false);level.removeBlock(post.above(),false);})
            .thenWaitUntil(()->check(worker.distanceToSqr(Vec3.atBottomCenterOf(post.above()))<.04,
                "Guard failed to complete the trip after the obstruction cleared: "+worker.position()))
            .thenExecute(()->{worker.discard();island.release();}).thenSucceed();
        });
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void contract_cost_fifteen_one_worker_physical_soldier_and_home(GameTestHelper h){var f=fixture(h);check(f.s.getItem(31).getCount()==15&&f.l.getBlockState(f.p).is(WorkModule.PROFESSIONAL.get(Profession.SOLDIER).get()),"Physical post/payment");check(!Employment.hire(f.player,f.s,f.v.getUUID(),Profession.SOLDIER).equals("ok")&&f.s.getItem(31).getCount()==15,"Double hire");check(ResidenceData.get(f.l).owner(f.v.getUUID())!=null&&f.v.getMaxHealth()==14,"Home and initial health");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military")
    public static void dismissed_zombie_soldier_keeps_identity_cure_and_discount(GameTestHelper h){
        var f=fixture(h);
        var id=f.v.getUUID();
        var data=WorkforceData.get(f.l);
        data.setProgress(id,Profession.SOLDIER.id(),3,160000);
        f.s.equipment.setItem(0,new ItemStack(Items.IRON_SWORD));
        var zombie=Military.zombify(f.l,f.v);
        check(zombie!=null,"soldier did not transform");
        check(Employment.dismiss(f.player,f.s,Employment.epoch(f.s)),"cannot dismiss zombie soldier");
        check(f.l.getEntity(id)==zombie&&f.s.worker==null&&f.s.equipment.getItem(0).is(Items.IRON_SWORD)
            &&zombie.getMainHandItem().isEmpty()&&!f.s.military.getBooleanOr("zombie", false),"dismissal replaced entity or retained assignment/gear");
        var persisted=EmploymentData.load(EmploymentData.get(f.l).save(new CompoundTag()));
        check(!persisted.detachedSoldier(id).isEmpty(),"detached soldier cure data was not saved");
        var villager=Military.cure(f.l,zombie);
        check(villager!=null&&villager.getUUID().equals(id)&&f.s.worker==null
            &&ResidenceData.get(f.l).owner(id)!=null&&data.progress(id,Profession.SOLDIER.id()).xp()==160000,"cure lost resident data");
        f.s.setItem(31,new ItemStack(Items.EMERALD,1));
        check(Employment.hire(f.player,f.s,id,Profession.SOLDIER).equals("ok")&&f.s.getItem(31).getCount()==1,"soldier rehire charged an emerald");
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void blacklist_hostile_defaults_and_explicit_creeper_policy(GameTestHelper h){var f=fixture(h);check(Military.selected(f.s,net.minecraft.world.entity.EntityType.ZOMBIE)&&Military.selected(f.s,net.minecraft.world.entity.EntityType.SKELETON)
        &&Military.selected(f.s,net.minecraft.world.entity.EntityType.PILLAGER)&&!Military.selected(f.s,net.minecraft.world.entity.EntityType.CREEPER),"Hostile defaults");
        var creeper=mob(f,net.minecraft.world.entity.EntityType.CREEPER,2);
        check(!Military.authorized(f.l,f.s,f.v,creeper)&&Military.target(f.l,f.s,f.v)!=creeper,"Default Creeper pursuit");
        Military.select(f.s,net.minecraft.world.entity.EntityType.CREEPER,true);
        for(var mode:Military.Mode.values()){
            mode(f,mode);
            f.s.equipment.setItem(0,new ItemStack(Items.IRON_SWORD));
            check(!Military.authorized(f.l,f.s,f.v,creeper)&&Military.target(f.l,f.s,f.v)!=creeper,"Creeper authorized for melee in "+mode);
            float health=creeper.getHealth();
            Military.combat(f.l,f.s,f.v,creeper);
            f.s.equipment.setItem(0,ItemStack.EMPTY);
            Military.combat(f.l,f.s,f.v,creeper);
            check(creeper.getHealth()==health&&f.v.getNavigation().isDone(),"Short-range Creeper attack in "+mode);
        }
        mode(f,Military.Mode.GUARD);
        f.s.equipment.setItem(0,new ItemStack(Items.BOW));
        check(Military.authorized(f.l,f.s,f.v,creeper),"Creeper denied to an equipped archer");
        Military.select(f.s,net.minecraft.world.entity.EntityType.CREEPER,false);
        check(!Military.authorized(f.l,f.s,f.v,creeper),"Explicit Creeper exclusion ignored");
        f.s.equipment.setItem(0,ItemStack.EMPTY);creeper.discard();
        var cow=mob(f,net.minecraft.world.entity.EntityType.COW,2);check(!Military.authorized(f.l,f.s,f.v,cow),"Cow before selection");Military.select(f.s,net.minecraft.world.entity.EntityType.COW,true);check(Military.authorized(f.l,f.s,f.v,cow),"Selected peaceful cow");Military.select(f.s,net.minecraft.world.entity.EntityType.COW,false);check(!Military.authorized(f.l,f.s,f.v,cow),"Cow disabled");check(MilitaryNetwork.category(net.minecraft.world.entity.EntityType.WOLF,null)==1&&MilitaryNetwork.category(net.minecraft.world.entity.EntityType.COW,null)==0&&MilitaryNetwork.category(net.minecraft.world.entity.EntityType.ZOMBIE,null)==2,"Categories");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void follow_defends_player_locally_without_needing_blacklist(GameTestHelper h){var f=fixture(h);mode(f,Military.Mode.FOLLOW);f.l.addNewPlayer(f.player);var z=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,2);check(Military.authorized(f.l,f.s,f.v,z),"Natural hostile near player");Military.select(f.s,net.minecraft.world.entity.EntityType.ZOMBIE,false);check(!Military.authorized(f.l,f.s,f.v,z),"Deselection ignored");Military.select(f.s,net.minecraft.world.entity.EntityType.ZOMBIE,true);z.setPos(f.p.getX()+14.5,f.p.getY()+1,f.p.getZ()+.5);check(!Military.authorized(f.l,f.s,f.v,z),"Hostile outside player proximity");f.player.setLastHurtByMob(z);check(Military.authorized(f.l,f.s,f.v,z),"Direct attack on owner lost priority");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void free_and_guard_require_protected_city_or_self_defense(GameTestHelper h){var f=fixture(h);var z=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,2);for(var m:List.of(Military.Mode.FREE,Military.Mode.GUARD)){mode(f,m);check(Military.authorized(f.l,f.s,f.v,z),"City target "+m);}z.setPos(f.p.getX()+35,f.p.getY(),f.p.getZ()+35);check(!Military.authorized(f.l,f.s,f.v,z),"Nearby soldier alone authorizes nothing");f.v.setLastHurtByMob(z);check(Military.authorized(f.l,f.s,f.v,z),"Self-defense inside new bounds");z.setPos(f.p.getX()+51.5,f.p.getY()+1,f.p.getZ()+.5);check(!Military.authorized(f.l,f.s,f.v,z),"Chase exceeded area");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military_guard_idle") public static void guard_faces_post_and_legacy_keep_maps_to_guard(GameTestHelper h){var f=fixture(h);clearTestHostiles(f);for(var type:net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE)Military.select(f.s,type,false);f.s.military.putString("mode","KEEP");check(Military.mode(f.s)==Military.Mode.GUARD,"Keep migration");f.l.setBlock(f.p,f.l.getBlockState(f.p).setValue(WorkBlock.FACING,Direction.EAST),3);Military.tick(f.l,f.s,f.v);check(f.v.getNavigation().isDone()&&f.v.getYRot()==Direction.EAST.toYRot(),"Guard stationary/front");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void follow_damage_event_creates_order_only_after_actual_player_hit(GameTestHelper h){var f=fixture(h);mode(f,Military.Mode.FOLLOW);f.l.addNewPlayer(f.player);var z=mob(f,net.minecraft.world.entity.EntityType.COW,2);check(!Military.authorized(f.l,f.s,f.v,z),"Pre-hit follow");z.hurtServer((net.minecraft.server.level.ServerLevel) z.level(), f.player.damageSources().playerAttack(f.player),1);check(!Military.authorized(f.l,f.s,f.v,z),"Unselected mob became eligible");Military.select(f.s,net.minecraft.world.entity.EntityType.COW,true);check(Military.authorized(f.l,f.s,f.v,z),"Selected target was not eligible");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void melee_weapon_break_then_punch_and_new_sword(GameTestHelper h){var f=fixture(h);var cow=mob(f,net.minecraft.world.entity.EntityType.COW,1);Military.select(f.s,net.minecraft.world.entity.EntityType.COW,true);var sword=new ItemStack(Items.WOODEN_SWORD);sword.setDamageValue(sword.getMaxDamage()-1);f.s.equipment.setItem(0,sword);Military.bind(f.s,f.v);f.s.military.putLong("attackAt",0);Military.combat(f.l,f.s,f.v,cow);check(sword.isEmpty(),"Sword did not break");check(cow.getHealth()<cow.getMaxHealth(),"Sword hit failed");f.s.military.putLong("attackAt",0);f.s.military.putLong("retreatUntil",0);cow.invulnerableTime=0;Military.bind(f.s,f.v);Military.combat(f.l,f.s,f.v,cow);check(f.v.getMainHandItem().isEmpty(),"No punch fallback");f.s.equipment.setItem(0,new ItemStack(Items.IRON_SWORD));Military.bind(f.s,f.v);check(f.v.getMainHandItem().is(Items.IRON_SWORD),"Replacement weapon");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void bow_ammo_durability_and_no_free_shot(GameTestHelper h){var f=fixture(h);var z=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,5);var bow=new ItemStack(Items.BOW);f.s.equipment.setItem(0,bow);f.s.setItem(0,new ItemStack(Items.ARROW,2));Military.bind(f.s,f.v);f.s.military.putLong("drawAt",f.l.getGameTime()-21);Military.combat(f.l,f.s,f.v,z);check(f.s.getItem(0).getCount()==1&&bow.getDamageValue()==1,"Bow ammo/wear");check(!f.l.getEntitiesOfClass(AbstractArrow.class,f.v.getBoundingBox().inflate(3)).isEmpty(),"No projectile");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/kraftcity_material_equipment")
    public static void soldier_uses_all_material_bows_and_keeps_normal_munition_and_wear(GameTestHelper h){
        var f=fixture(h);
        var target=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,5);
        var bows=MaterialEquipment.bows();
        double[] expectedBonus={0,.05,.12,.17,.23,.29,.36};
        double normal=2 + f.l.getDifficulty().getId()*.11;
        for(int tier=0;tier<bows.size();tier++){
            var item=bows.get(tier);
            var bow=new ItemStack(item);
            check(SoldierMenu.validGear(0,bow),"Soldier slot rejected "+item);
            f.s.equipment.setItem(0,bow);
            var arrows=new ItemStack(Items.ARROW,2);
            f.s.setItem(0,arrows);
            f.s.military.remove("bowReadyAt");
            f.v.getPersistentData().remove("KraftCityBowReadyAt");
            Military.bind(f.s,f.v);
            f.s.military.putLong("drawAt",f.l.getGameTime()-21);
            Military.combat(f.l,f.s,f.v,target);
            var shots=f.l.getEntitiesOfClass(AbstractArrow.class,f.v.getBoundingBox().inflate(3),
                arrow->arrow.getOwner()==f.v);
            check(shots.size()==1&&arrows.getCount()==1&&bow.getDamageValue()==1,
                "No legal shot, wear or ammunition for "+item);
            var shot=shots.get(0);
            check(Math.abs(((br.com.residenciasaldeoes.mixin.ArrowBaseDamageAccessor) shot).kraftcity$baseDamage()-normal-expectedBonus[tier])<=.57425,
                "Material shot fell outside the inherited difficulty spread");
            if(item instanceof br.com.kraftcity.equipment.MaterialBow materialBow){
                double damage=((br.com.residenciasaldeoes.mixin.ArrowBaseDamageAccessor) shot).kraftcity$baseDamage();
                check(Math.abs(((br.com.residenciasaldeoes.mixin.ArrowBaseDamageAccessor) materialBow.customArrow(shot, arrows, bow)).kraftcity$baseDamage()-damage-expectedBonus[tier])<1.0E-8,
                    "Material bow did not add its declared projectile bonus");
            }
            shots.get(0).discard();
            f.s.setItem(0,ItemStack.EMPTY);
            Military.combat(f.l,f.s,f.v,target);
            check(bow.getDamageValue()==1,"Shot without ammunition changed wear");
        }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/kraftcity_material_equipment")
    public static void soldier_wears_wood_and_stone_in_the_right_slots_and_preserves_equipment(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,BlockPos.ZERO);
        area.whenReady(h,()->{
            try {
                var f=fixture(h);
                for(var materials : List.of(MaterialEquipment.WOOD_ARMOR,MaterialEquipment.STONE_ARMOR)){
                    var hostile=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,2);
                    for(int i=0;i<4;i++){
                        var armor=new ItemStack(materials.get(i).get());
                        check(SoldierMenu.validGear(i+2,armor),"Armor slot rejected "+armor);
                        armor.enchant(br.com.kraftcity.test.ForgeFixtures.enchantment(f.l, Enchantments.PROTECTION),1);
                        f.s.equipment.setItem(i+2,armor);
                    }
                    Military.bind(f.s,f.v);
                    f.v.invulnerableTime=0;
                    check(f.v.hurtServer((net.minecraft.server.level.ServerLevel) f.v.level(), hostile.damageSources().mobAttack(hostile),4),"Armored soldier did not take a hit");
                    var restored=EmploymentData.load(EmploymentData.get(f.l).save(new CompoundTag())).station(f.s.id);
                    for(int i=0;i<4;i++){
                        var armor=restored.equipment.getItem(i+2);
                        check(f.v.getItemBySlot(Military.GEAR[i+2]).is(materials.get(i).get())
                            &&armor.is(materials.get(i).get())&&armor.getDamageValue()==1
                            &&EnchantmentHelper.getItemEnchantmentLevel(br.com.kraftcity.test.ForgeFixtures.enchantment(f.l, Enchantments.PROTECTION),armor)==1,
                            "Equipped armor failed to wear or serialize: "+armor);
                    }
                    check(restored.equipment.getItem(2).isValidRepairItem(
                        new ItemStack(materials==MaterialEquipment.WOOD_ARMOR?Items.OAK_PLANKS:Items.COBBLESTONE)),
                        "Armor repair ingredient missing");
                    hostile.discard();
                }
                h.succeed();
            } finally {
                area.release();
            }
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void crossbow_quick_charge_multishot_consumes_one_arrow(GameTestHelper h){var f=fixture(h);var z=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,5);var bow=new ItemStack(Items.CROSSBOW);bow.enchant(br.com.kraftcity.test.ForgeFixtures.enchantment(f.l, Enchantments.MULTISHOT),1);bow.enchant(br.com.kraftcity.test.ForgeFixtures.enchantment(f.l, Enchantments.QUICK_CHARGE),3);f.s.equipment.setItem(0,bow);f.s.setItem(0,new ItemStack(Items.ARROW,2));Military.bind(f.s,f.v);f.s.military.putLong("drawAt",f.l.getGameTime()-11);Military.combat(f.l,f.s,f.v,z);check(f.s.getItem(0).getCount()==1&&bow.getDamageValue()==3,"Crossbow ammo/wear");check(f.l.getEntitiesOfClass(AbstractArrow.class,f.v.getBoundingBox().inflate(3)).size()==3,"Multishot projectiles");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void armor_loses_vanilla_durability_and_enchantments_remain(GameTestHelper h){var f=fixture(h);var armor=new ItemStack(Items.IRON_CHESTPLATE);armor.enchant(br.com.kraftcity.test.ForgeFixtures.enchantment(f.l, Enchantments.PROTECTION),2);f.s.equipment.setItem(3,armor);Military.bind(f.s,f.v);f.v.hurtServer((net.minecraft.server.level.ServerLevel) f.v.level(), f.l.damageSources().mobAttack(mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,2)),4);check(armor.getDamageValue()==1&&EnchantmentHelper.getItemEnchantmentLevel(br.com.kraftcity.test.ForgeFixtures.enchantment(f.l, Enchantments.PROTECTION),armor)==2,"Armor wear/enchantment damage="+armor.getDamageValue());h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void cumulative_five_levels_health_and_fractional_xp(GameTestHelper h){var f=fixture(h);f.v.setHealth(10);for(int i=0;i<5;i++){long xp=i*75000L;WorkforceData.get(f.l).setProgress(f.v.getUUID(),Profession.SOLDIER.id(),Military.level(xp),xp);Military.stats(f.l,f.v);check(Military.level(xp)==i+1&&f.v.getMaxHealth()==14+4*i&&f.v.getHealth()==10,"Level health "+i);}check(Military.level(74999)==1&&Military.level(299999)==4&&Military.level(300000)==5,"Cumulative thresholds");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void xp_final_soldier_full_other_ten_percent_player_final_half(GameTestHelper h){var f=fixture(h);var z=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,2);var other=UUID.randomUUID();Military.contribute(f.l,z,f.v.getUUID());Military.contribute(f.l,z,other);int reward=z.getExperienceReward(f.l, null);Military.award(f.l,z,f.v);Military.award(f.l,z,f.v);check(WorkforceData.get(f.l).soldierKills(f.v.getUUID())==1,"Duplicate kill award");check(WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.SOLDIER.id()).xp()==reward*1000L,"Final soldier XP");check(WorkforceData.get(f.l).progress(other,Profession.SOLDIER.id()).xp()==reward*100L,"Other participant XP");Military.contribute(f.l,z,f.v.getUUID());Military.award(f.l,z,f.player);check(WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.SOLDIER.id()).xp()==reward*1500L,"Player final half");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void expired_contribution_and_environmental_kill_give_no_xp(GameTestHelper h){var f=fixture(h);var z=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,2);Military.contribute(f.l,z,f.v.getUUID());var c=z.getPersistentData().getCompoundOrEmpty("KCMilitaryContributors");c.putLong(f.v.getUUID().toString(),f.l.getGameTime()-MilitaryModule.CONTRIBUTION_TICKS.get()-1);Military.award(f.l,z,f.player);check(WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.SOLDIER.id()).xp()==0,"Expired XP");Military.contribute(f.l,z,f.v.getUUID());Military.award(f.l,z,null);check(WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.SOLDIER.id()).xp()==0,"Environmental invented XP");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void zombie_death_intercept_preserves_uuid_gear_home_and_progress(GameTestHelper h){var f=fixture(h);var zombie=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,1);f.s.equipment.setItem(0,new ItemStack(Items.DIAMOND_SWORD));WorkforceData.get(f.l).setProgress(f.v.getUUID(),Profession.SOLDIER.id(),3,150000);Military.bind(f.s,f.v);f.v.hurtServer((net.minecraft.server.level.ServerLevel) f.v.level(), zombie.damageSources().mobAttack(zombie),1000);var z=f.l.getEntity(f.v.getUUID());check(z instanceof SoldierZombie&&f.s.worker.equals(f.v.getUUID())&&f.s.military.getBooleanOr("zombie", false),"Transformation identity/job");check(f.s.equipment.getItem(0).is(Items.DIAMOND_SWORD)&&ResidenceData.get(f.l).owner(f.v.getUUID())!=null&&((SoldierZombie)z).getMaxHealth()==22,"Transformation data");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void vanilla_weakness_apple_countdown_and_cure_restore_same_soldier(GameTestHelper h){var f=fixture(h);f.s.equipment.setItem(0,new ItemStack(Items.IRON_SWORD));var z=Military.zombify(f.l,f.v);z.addEffect(new MobEffectInstance(MobEffects.WEAKNESS,200));f.player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.GOLDEN_APPLE,2));z.mobInteract(f.player,InteractionHand.MAIN_HAND);check(z.isConverting()&&f.player.getMainHandItem().getCount()==1,"Vanilla cure start/payment");var tag=br.com.kraftcity.test.ForgeFixtures.saveEntity(z);tag.putInt("ConversionTime",1);ForgeFixtures.loadEntity(z, tag);z.tick();check(f.l.getEntity(f.v.getUUID()) instanceof Villager&&f.s.worker.equals(f.v.getUUID())&&!f.s.military.getBooleanOr("zombie", false),"Vanilla cure completion");check(f.s.equipment.getItem(0).is(Items.IRON_SWORD),"Cure lost equipment");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void zombie_final_death_drops_once_and_releases_home(GameTestHelper h){var f=fixture(h);f.s.equipment.setItem(0,new ItemStack(Items.IRON_SWORD));var z=Military.zombify(f.l,f.v);z.hurtServer((net.minecraft.server.level.ServerLevel) z.level(), net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().overworld().damageSources().generic(),1000);check(f.s.worker==null&&f.s.equipment.isEmpty()&&ResidenceData.get(f.l).owner(f.v.getUUID())==null,"Final death links/items");long n=f.l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,z.getBoundingBox().inflate(3),e->e.getItem().is(Items.IRON_SWORD)).stream().mapToLong(e->e.getItem().getCount()).sum();check(n==1,"Final drop duplicate/loss "+n);h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void station_schema_one_preserves_gear_military_modes_xp_and_old_slots(GameTestHelper h){var f=fixture(h);f.s.equipment.setItem(2,new ItemStack(Items.DIAMOND_HELMET));f.s.setItem(0,new ItemStack(Items.BREAD,7));f.s.military.putString("mode","GUARD");Military.select(f.s,net.minecraft.world.entity.EntityType.COW,true);var tag=EmploymentData.get(f.l).save(new CompoundTag());var restored=EmploymentData.load(tag).station(f.s.id);check(tag.getIntOr("schema", 0)==1&&restored.getContainerSize()==32&&restored.getItem(0).getCount()==7&&restored.equipment.getItem(2).is(Items.DIAMOND_HELMET)&&Military.mode(restored)==Military.Mode.GUARD&&Military.selected(restored,net.minecraft.world.entity.EntityType.COW),"Military additive save");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void break_recoverable_token_retains_one_inventory_and_progress(GameTestHelper h){var f=fixture(h);f.s.equipment.setItem(0,new ItemStack(Items.IRON_SWORD));f.s.setItem(0,new ItemStack(Items.ARROW,12));WorkforceData.get(f.l).setProgress(f.v.getUUID(),Profession.SOLDIER.id(),2,75000);f.l.removeBlock(f.p,false);check(!f.s.active&&f.s.worker==null&&f.v.getMainHandItem().isEmpty()&&f.s.equipment.getItem(0).is(Items.IRON_SWORD)&&f.s.getItem(0).getCount()==12,"Break authority");check(WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.SOLDIER.id()).xp()==75000,"Break XP");var tokens=f.l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(f.p)).inflate(2),e->br.com.kraftcity.persistence.ItemMetadata.hasData(e.getItem())&&br.com.kraftcity.persistence.ItemMetadata.copy(e.getItem()).read("KraftCityStation", net.minecraft.core.UUIDUtil.CODEC).isPresent());check(tokens.size()==1,"One recovery token");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void shifts_sleeping_soldier_never_fights(GameTestHelper h){var f=fixture(h);var z=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,1);br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 14000);check(!Military.onDuty(f.l,f.s)&&!Military.authorized(f.l,f.s,f.v,z),"Day soldier at night");f.s.military.putString("shift","NIGHT");check(Military.onDuty(f.l,f.s),"Night duty");br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000);check(!Military.onDuty(f.l,f.s)&&!Military.authorized(f.l,f.s,f.v,z),"Night soldier daytime");h.succeed();}

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/military_shield")
    public static void shield_blocks_and_wears_vanilla_amount(GameTestHelper h){
        var f=fixture(h);
        var zombie=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,5);
        var shield=new ItemStack(Items.SHIELD);
        f.s.equipment.setItem(1,shield);
        Military.bind(f.s,f.v);
        f.s.military.store("target", net.minecraft.core.UUIDUtil.CODEC,zombie.getUUID());
        float east=Direction.EAST.toYRot();
        f.v.setYRot(east);
        f.v.startUsingItem(InteractionHand.OFF_HAND);
        for(int i=0;i<6;i++)f.v.tick();
        float before=f.v.getHealth();
        // A directional block uses the villager's look vector.
        f.v.setYRot(east);
        f.v.setYHeadRot(east);
        f.v.setXRot(0);
        f.v.hurtServer((net.minecraft.server.level.ServerLevel) f.v.level(), zombie.damageSources().mobAttack(zombie),4);
        check(f.v.getHealth()==before&&shield.getDamageValue()==5,
            "Shield block/wear hp="+f.v.getHealth()+" damage="+shield.getDamageValue()
            +" blocking="+f.v.isBlocking()+" usingTicks="+f.v.getTicksUsingItem());
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty", maxTicks=100, environment="residenciasaldeoes:batch/military_sleep")
    public static void residential_bed_day_sleep_night_shift_no_threat_wake_and_double_healing(GameTestHelper h) {
        var f = fixture(h);
        f.s.military.putString("shift", "NIGHT");
        var bed = f.home.east(2).above();
        for (var pos : BlockPos.betweenClosed(f.home.offset(1, 0, -2), f.home.offset(3, 0, 2))) {
            f.l.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        var state = ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState()
                .setValue(BedBlock.FACING, Direction.EAST);
        f.l.setBlockAndUpdate(bed.west(), state.setValue(BedBlock.PART, BedPart.FOOT));
        f.l.setBlockAndUpdate(bed, state.setValue(BedBlock.PART, BedPart.HEAD));
        f.v.setPos(Vec3.atBottomCenterOf(bed.north()));
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(() ->
                check(f.v.getSleepingPos().filter(bed::equals).isPresent(),
                        "Night-shift soldier did not walk onto the residential bed by day"))
                .thenExecute(() -> {
                    f.v.setHealth(5);
                    f.v.tickCount = 100;
                    Military.tick(f.l, f.s, f.v);
                    check(f.v.isSleeping() && f.v.getHealth() == 5, "Daytime bed sleep added premature healing");
                    var attacker = mob(f, EntityType.ZOMBIE, 1);
                    check(!Military.authorized(f.l, f.s, f.v, attacker), "Sleeping soldier woke for target");
                    check(ResidenceData.get(f.l).bedClaim(f.v.getUUID()) != null, "Bed claim lost");
                    ForgeFixtures.setDayTime(f.l, 14000);
                    Military.tick(f.l, f.s, f.v);
                    check(!f.v.isSleeping(), "Night shift did not wake for duty");
                    ForgeFixtures.setDayTime(f.l, 1000);
                }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void zombie_block_break_cannot_duplicate_or_rehire_until_cured(GameTestHelper h){var f=fixture(h);f.s.equipment.setItem(0,new ItemStack(Items.IRON_SWORD));var z=Military.zombify(f.l,f.v);f.l.removeBlock(f.p,false);check(f.s.worker==null&&!f.s.active&&f.s.equipment.getItem(0).is(Items.IRON_SWORD)&&z.getMainHandItem().isEmpty(),"Detached zombie retained equipment clone");check(Military.station(z)==f.s,"Suspended transformation lost identity");var cured=Military.cure(f.l,z);check(cured!=null&&cured.getMainHandItem().isEmpty()&&!f.s.military.getBooleanOr("zombie", false)&&f.s.worker==null,"Cure auto-employed detached soldier");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void final_zombie_death_respects_vanishing(GameTestHelper h){var f=fixture(h);var sword=new ItemStack(Items.IRON_SWORD);sword.enchant(br.com.kraftcity.test.ForgeFixtures.enchantment(f.l, Enchantments.VANISHING_CURSE),1);f.s.equipment.setItem(0,sword);var z=Military.zombify(f.l,f.v);z.hurtServer((net.minecraft.server.level.ServerLevel) z.level(), net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().overworld().damageSources().generic(),1000);check(f.s.equipment.isEmpty()&&f.l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,z.getBoundingBox().inflate(2),e->e.getItem().is(Items.IRON_SWORD)).isEmpty(),"Vanishing curse duplicated drop");h.succeed();}

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void block_worker_and_reconnected_menus_share_one_gear_inventory(GameTestHelper h){var f=fixture(h);var a=new SoldierMenu(1,f.player.getInventory(),f.s,null);var b=new SoldierMenu(2,f.player.getInventory(),f.s,f.v.getUUID());a.equipment.setItem(0,new ItemStack(Items.IRON_SWORD));a.inventory.setItem(1,new ItemStack(Items.ARROW,9));var c=new SoldierMenu(3,f.player.getInventory(),f.s,null);check(a.inventory==b.inventory&&b.inventory==c.inventory&&a.equipment==b.equipment&&b.equipment==c.equipment&&c.equipment.getItem(0).is(Items.IRON_SWORD)&&c.inventory.getItem(1).getCount()==9,"Military menu duplication");check(a.slots.size()==74&&!a.slots.get(31).isActive()&&!a.slots.get(31).mayPlace(new ItemStack(Items.EMERALD))&&!a.slots.get(31).mayPlace(new ItemStack(Items.DIAMOND)),"Military slots/payment");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void housing_loss_rehire_retains_soldier_level_and_block_equipment(GameTestHelper h){var f=fixture(h);WorkforceData.get(f.l).setProgress(f.v.getUUID(),Profession.SOLDIER.id(),3,150000);f.s.equipment.setItem(0,new ItemStack(Items.IRON_SWORD));Military.bind(f.s,f.v);ResidenceData.get(f.l).unlink(f.l,f.v.getUUID());check(f.s.worker==null&&f.v.getMainHandItem().isEmpty()&&f.s.equipment.getItem(0).is(Items.IRON_SWORD),"Housing loss gear authority");check(ResidenceData.get(f.l).link(f.l,f.home,f.v).equals("ok")&&f.s.worker==null,"Automatic employment after rehouse");check(Employment.hire(f.player,f.s,f.v.getUUID(),Profession.SOLDIER).equals("ok")&&f.s.getItem(31).getCount()==15&&f.v.getMaxHealth()==22&&WorkforceData.get(f.l).progress(f.v.getUUID(),Profession.SOLDIER.id()).xp()==150000,"Rehire progression/payment");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void follow_remembers_multiple_player_hits_but_ignores_unselected_peaceful_mobs(GameTestHelper h){var f=fixture(h);mode(f,Military.Mode.FOLLOW);f.l.addNewPlayer(f.player);Military.select(f.s,net.minecraft.world.entity.EntityType.COW,true);var a=mob(f,net.minecraft.world.entity.EntityType.COW,2);var b=mob(f,net.minecraft.world.entity.EntityType.COW,3);var c=mob(f,net.minecraft.world.entity.EntityType.PIG,4);a.hurtServer((net.minecraft.server.level.ServerLevel) a.level(), f.player.damageSources().playerAttack(f.player),1);b.hurtServer((net.minecraft.server.level.ServerLevel) b.level(), f.player.damageSources().playerAttack(f.player),1);check(Military.authorized(f.l,f.s,f.v,a)&&Military.authorized(f.l,f.s,f.v,b)&&!Military.authorized(f.l,f.s,f.v,c),"Follow target memory");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void final_death_obeys_disabled_mob_loot_without_items_or_xp(GameTestHelper h){var f=fixture(h);boolean previous=f.l.getGameRules().get(GameRules.MOB_DROPS);try{f.l.getGameRules().set(GameRules.MOB_DROPS,false,f.l.getServer());f.s.equipment.setItem(0,new ItemStack(Items.IRON_SWORD));var z=Military.zombify(f.l,f.v);z.hurtServer((net.minecraft.server.level.ServerLevel) z.level(), net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().overworld().damageSources().generic(),1000);check(f.s.equipment.isEmpty()&&f.l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,z.getBoundingBox().inflate(2),e->e.getItem().is(Items.IRON_SWORD)).isEmpty(),"Mob loot rule ignored");}finally{f.l.getGameRules().set(GameRules.MOB_DROPS,previous,f.l.getServer());}h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void bow_cannot_shoot_through_wall_or_consume_ammo_without_los(GameTestHelper h){var f=fixture(h);var z=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,5);f.s.equipment.setItem(0,new ItemStack(Items.BOW));f.s.setItem(0,new ItemStack(Items.ARROW,2));Military.bind(f.s,f.v);for(int y=0;y<4;y++)for(int dz=-1;dz<=1;dz++)f.l.setBlock(f.p.offset(2,y,dz),Blocks.STONE.defaultBlockState(),3);check(!f.v.hasLineOfSight(z),"Wall fixture did not block LOS");f.s.military.putLong("drawAt",f.l.getGameTime()-21);Military.combat(f.l,f.s,f.v,z);check(f.s.getItem(0).getCount()==2&&f.s.equipment.getItem(0).getDamageValue()==0&&!f.s.military.contains("drawAt"),"Arrow crossed wall or consumed ammo");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void zombie_reload_rebinds_ledger_and_preserves_curing_countdown(GameTestHelper h){var f=fixture(h);f.s.equipment.setItem(0,new ItemStack(Items.IRON_SWORD));var z=Military.zombify(f.l,f.v);z.addEffect(new MobEffectInstance(MobEffects.WEAKNESS,200));f.player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.GOLDEN_APPLE));z.mobInteract(f.player,InteractionHand.MAIN_HAND);var saved=br.com.kraftcity.test.ForgeFixtures.saveEntity(z);z.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);var loaded=MilitaryModule.ZOMBIE.get().create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);ForgeFixtures.loadEntity(loaded, saved);f.l.addFreshEntity(loaded);check(loaded.isConverting()&&loaded.getUUID().equals(f.v.getUUID())&&loaded.getMainHandItem()==f.s.equipment.getItem(0)&&f.s.worker.equals(loaded.getUUID()),"Reloaded zombie lost cure/ledger/identity");loaded.setNoAi(true);h.succeed();}

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void charged_crossbow_fires_saved_projectile_once_without_new_ammo(GameTestHelper h){var f=fixture(h);var target=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,5);var crossbow=new ItemStack(Items.CROSSBOW);crossbow.set(net.minecraft.core.component.DataComponents.CHARGED_PROJECTILES,net.minecraft.world.item.component.ChargedProjectiles.of(new net.minecraft.world.item.ItemStack(Items.ARROW)));f.s.equipment.setItem(0,crossbow);Military.bind(f.s,f.v);Military.combat(f.l,f.s,f.v,target);check(!CrossbowItem.isCharged(crossbow)&&crossbow.getOrDefault(net.minecraft.core.component.DataComponents.CHARGED_PROJECTILES,net.minecraft.world.item.component.ChargedProjectiles.EMPTY).isEmpty()&&crossbow.getDamageValue()==1,"Loaded projectile was retained or not shot");long shots=f.l.getEntitiesOfClass(AbstractArrow.class,f.v.getBoundingBox().inflate(3),a->a.getOwner()==f.v).size();Military.combat(f.l,f.s,f.v,target);check(shots==1&&f.l.getEntitiesOfClass(AbstractArrow.class,f.v.getBoundingBox().inflate(3),a->a.getOwner()==f.v).size()==1,"Saved projectile fired twice");h.succeed();}
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void exhausted_zombie_helmet_cannot_be_rebound_from_ledger(GameTestHelper h){var f=fixture(h);var helmet=new ItemStack(Items.IRON_HELMET);f.s.equipment.setItem(2,helmet);var z=Military.zombify(f.l,f.v);helmet.setDamageValue(helmet.getMaxDamage());z.setItemSlot(EquipmentSlot.HEAD,ItemStack.EMPTY);Military.bind(f.s,z);check(f.s.equipment.getItem(2).isEmpty()&&z.getItemBySlot(EquipmentSlot.HEAD).isEmpty(),"Broken helmet resurrected");h.succeed();}

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/military") public static void isolated_soldier_does_not_create_civilian_protection_radius(GameTestHelper h){var f=fixture(h);var remote=new BlockPos(-4096,-50,-4096);f.l.getChunkAt(remote);f.l.setBlock(remote,WorkModule.PROFESSIONAL.get(Profession.SOLDIER).get().defaultBlockState(),3);((WorkBlockEntity)f.l.getBlockEntity(remote)).bind(f.s.id);f.s.pos=remote;f.s.setChanged();f.v.setPos(remote.getX()+.5,remote.getY()+1,remote.getZ()+.5);var z=net.minecraft.world.entity.EntityType.ZOMBIE.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);z.setNoAi(true);z.setPos(remote.getX()+2.5,remote.getY()+1,remote.getZ()+.5);f.l.addFreshEntity(z);check(!Military.protectedArea(f.l,z)&&Military.authorized(f.l,f.s,f.v,z),"Nearby hostile not authorized independently of residential protection");f.v.setLastHurtByMob(z);check(Military.authorized(f.l,f.s,f.v,z),"Selected immediate self-defense blocked");mode(f,Military.Mode.FOLLOW);check(Military.authorized(f.l,f.s,f.v,z),"Follow blocked self-defense");Military.select(f.s,net.minecraft.world.entity.EntityType.ZOMBIE,false);h.succeed();}

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void military_revision_mod_hostile_is_automatic_and_explicit_override_survives(GameTestHelper h){var f=fixture(h);var other=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);other.setNoAi(true);other.setAge(0);other.setPos(f.p.getX()-2,f.p.getY()+1,f.p.getZ()+.5);f.l.addFreshEntity(other);check(ResidenceData.get(f.l).link(f.l,f.home,other).equals("ok"),"Second military resident");var post=f.p.west(3);f.l.setBlock(post,WorkModule.MILITARY.get().defaultBlockState(),3);var s=((WorkBlockEntity)f.l.getBlockEntity(post)).station();s.setItem(31,new ItemStack(Items.EMERALD,15));check(Employment.hire(f.player,s,other.getUUID(),Profession.SOLDIER).equals("ok"),"Second military hire");var z=Military.zombify(f.l,other);check(Military.selected(f.s,z.getType())&&Military.authorized(f.l,f.s,f.v,z),"Naturally hostile mod creature required explicit selection");Military.select(f.s,MilitaryModule.ZOMBIE.get(),false);check(!Military.authorized(f.l,f.s,f.v,z),"Explicit override lost");Military.select(f.s,MilitaryModule.ZOMBIE.get(),true);check(Military.authorized(f.l,f.s,f.v,z),"Selected hostile mod creature remained immune");z.setNoAi(true);h.succeed();}

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=80,environment="residenciasaldeoes:batch/military") public static void follow_and_worker_menu_do_not_force_load_distant_post_chunk(GameTestHelper h){var f=fixture(h);var cold=new BlockPos(16000000,60,16000000);check(!f.l.hasChunkAt(cold),"Cold chunk fixture already loaded");f.s.pos=cold;mode(f,Military.Mode.FOLLOW);f.l.addNewPlayer(f.player);f.player.setPos(f.v.getX()+4,f.v.getY(),f.v.getZ());var viaWorker=new SoldierMenu(1,f.player.getInventory(),f.s,f.v.getUUID());var viaBlock=new SoldierMenu(2,f.player.getInventory(),f.s,null);check(viaWorker.stillValid(f.player)&&!viaBlock.stillValid(f.player)&&!f.l.hasChunkAt(cold),"Remote menu forced chunk or denied worker");f.v.setOnGround(true);Military.tick(f.l,f.s,f.v);check(!f.l.hasChunkAt(cold)&&f.s.worker.equals(f.v.getUUID())&&f.v.getNavigation().isDone(),"Follow ignored distant post bounds or forced its chunk");h.succeed();}

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/military") public static void removed_zombie_without_death_clears_ghost_contract_and_keeps_post_items(GameTestHelper h){var f=fixture(h);f.s.equipment.setItem(0,new ItemStack(Items.IRON_SWORD));var z=Military.zombify(f.l,f.v);z.discard();check(f.s.worker==null&&!f.s.military.getBooleanOr("zombie", false)&&f.s.equipment.getItem(0).is(Items.IRON_SWORD)&&ResidenceData.get(f.l).owner(f.v.getUUID())==null,"Discard left ghost or lost items");h.succeed();}

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=260,environment="residenciasaldeoes:batch/military_inventory")
    public static void right_click_equips_by_slot_and_retains_item_data(GameTestHelper h){
        var f=fixture(h);
        var menu=new SoldierMenu(1,f.player.getInventory(),f.s,null);
        Item[] gear={br.com.kraftcity.industry.IndustrialTools.SWORD.get(),Items.SHIELD,Items.IRON_HELMET,
            Items.IRON_CHESTPLATE,Items.IRON_LEGGINGS,Items.IRON_BOOTS};
        for(int i=0;i<gear.length;i++){
            var item=new ItemStack(gear[i]);
            item.setDamageValue(3);
            int marker = i;
            br.com.kraftcity.persistence.ItemMetadata.update(item, data -> data.putInt("MilitaryTest", marker));
            menu.getSlot(SoldierMenu.PLAYER_START).set(item);
            menu.clicked(SoldierMenu.PLAYER_START,1,net.minecraft.world.inventory.ClickType.PICKUP,f.player);
            check(!menu.getSlot(SoldierMenu.PLAYER_START).hasItem()&&f.s.equipment.getItem(i).is(gear[i])
                &&f.s.equipment.getItem(i).getDamageValue()==3&&br.com.kraftcity.persistence.ItemMetadata.copyOrEmpty(f.s.equipment.getItem(i)).getIntOr("MilitaryTest", 0)==i,
                "Invalid quick equip or changed equipment data at "+i);
        }
        menu.getSlot(SoldierMenu.PLAYER_START).set(new ItemStack(Items.DIAMOND_SWORD));
        menu.clicked(SoldierMenu.PLAYER_START,1,net.minecraft.world.inventory.ClickType.PICKUP,f.player);
        check(menu.getSlot(SoldierMenu.PLAYER_START).getItem().is(Items.DIAMOND_SWORD)&&f.s.equipment.getItem(0).is(gear[0]),"Occupied destination overwritten");
        check(menu.slots.stream().filter(slot->slot.container==f.s&&slot.getContainerSlot()<31&&slot.isActive()).count()==9,
            "Military inventory must show nine storage slots");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=260,environment="residenciasaldeoes:batch/military_inventory")
    public static void manual_and_shift_gear_preserve_data_and_avoid_storage(GameTestHelper h){
        var f=fixture(h);
        var menu=new SoldierMenu(1,f.player.getInventory(),f.s,null);
        var kinds=List.of(Items.IRON_SWORD,br.com.kraftcity.industry.IndustrialTools.SWORD.get(),
            Items.BOW,Items.CROSSBOW,Items.SHIELD,Items.IRON_HELMET,Items.IRON_CHESTPLATE,Items.IRON_LEGGINGS,Items.IRON_BOOTS);
        for(int i=0;i<9;i++)f.s.setItem(i,new ItemStack(Items.COBBLESTONE,64));
        for(int i=0;i<kinds.size();i++){
            int gear=Math.max(0,i-3);
            if (i == 2) MilitaryRole.assign(f.s, MilitaryRole.ARCHER);
            var stack=new ItemStack(kinds.get(i));
            stack.setDamageValue(3);
            stack.enchant(br.com.kraftcity.test.ForgeFixtures.enchantment(f.l, Enchantments.UNBREAKING),1);
            br.com.kraftcity.persistence.ItemMetadata.update(stack, data -> data.putString("test", "preserve"));
            var manual=stack.copy();
            menu.setCarried(manual);
            menu.clicked(SoldierMenu.GEAR_START+gear,0,net.minecraft.world.inventory.ClickType.PICKUP,f.player);
            check(menu.getCarried().isEmpty()&&ItemStack.matches(stack,f.s.equipment.getItem(gear)),"Manual slot "+gear);

            int source=SoldierMenu.PLAYER_START;
            menu.getSlot(source).set(stack.copy());
            f.s.setItem(8,ItemStack.EMPTY);
            menu.quickMoveStack(f.player,source);
            check(ItemStack.matches(stack,menu.getSlot(source).getItem())&&f.s.getItem(8).isEmpty(),"Occupied slot fell back to storage");
            f.s.setItem(8,new ItemStack(Items.COBBLESTONE,64));
            f.s.equipment.setItem(gear,ItemStack.EMPTY);
            menu.quickMoveStack(f.player,source);
            check(!menu.getSlot(source).hasItem()&&ItemStack.matches(stack,f.s.equipment.getItem(gear)),"Shift slot "+gear);
            f.s.equipment.setItem(gear,ItemStack.EMPTY);
        }
        var incompatible = new ItemStack(Items.IRON_SWORD);
        menu.getSlot(SoldierMenu.PLAYER_START).set(incompatible);
        f.s.setItem(8, ItemStack.EMPTY);
        menu.clicked(SoldierMenu.PLAYER_START, 1, net.minecraft.world.inventory.ClickType.PICKUP, f.player);
        check(menu.quickMoveStack(f.player, SoldierMenu.PLAYER_START).isEmpty()
                && menu.getCarried().isEmpty()
                && menu.getSlot(SoldierMenu.PLAYER_START).getItem() == incompatible
                && f.s.equipment.getItem(0).isEmpty() && f.s.getItem(8).isEmpty(),
                "An archer equipped or stored a sword through an equipment shortcut");
        menu.legacyStorage=true;
        check(menu.getSlot(31).isActive()&&menu.getSlot(31).hasItem()&&!menu.getSlot(31).mayPlace(new ItemStack(Items.EMERALD)),
            "Legacy payment recovery");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=260,environment="residenciasaldeoes:batch/military_inventory")
    public static void soldier_hiring_selection_keeps_emeralds_in_player_inventory(GameTestHelper h){
        var f=fixture(h);
        Employment.release(f.l,f.v.getUUID());
        f.s.setItem(31,ItemStack.EMPTY);
        var menu=new WorkMenu(1,f.player.getInventory(),f.s,true,null);
        var source=menu.getSlot(1);
        source.set(new ItemStack(Items.EMERALD,32));
        menu.quickMoveStack(f.player,1);
        check(!menu.getSlot(0).isActive()&&f.s.getItem(31).isEmpty()&&source.getItem().getCount()==32,
                "Military resident selection must leave funds in the player's inventory");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=260,environment="residenciasaldeoes:batch/military_inventory")
    public static void military_discard_respects_capacity_gear_and_threat(GameTestHelper h){
        var f=fixture(h,20);
        mode(f,Military.Mode.GUARD);
        clearTestHostiles(f);
        var chestPos=f.p.east(2);
        f.l.setBlock(chestPos,Blocks.BARREL.defaultBlockState(),3);
        var chest=(net.minecraft.world.level.block.entity.BarrelBlockEntity)f.l.getBlockEntity(chestPos);
        var binding=UUID.randomUUID();
        br.com.kraftcity.persistence.KraftBlockMetadata.get(chest).store("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC, binding);
        f.s.industry.store("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC,binding);
        f.s.industry.putLong("discard_binding_pos",chestPos.asLong());
        var sword=new ItemStack(Items.IRON_SWORD);
        f.s.equipment.setItem(0,sword);
        f.s.setItem(0,new ItemStack(Items.COBBLESTONE,8));
        for(int slot=0;slot<chest.getContainerSize();slot++)chest.setItem(slot,new ItemStack(Items.COBBLESTONE,64));
        f.v.setPos(Vec3.atBottomCenterOf(chestPos.north()));
        Military.tick(f.l,f.s,f.v);
        check(f.s.getItem(0).getCount()==8,"Full barrel lost items");
        chest.setItem(0,new ItemStack(Items.COBBLESTONE,62));
        var threat=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,3);
        f.v.setLastHurtByMob(threat);
        f.s.military.store("target", net.minecraft.core.UUIDUtil.CODEC,threat.getUUID());
        Military.tick(f.l,f.s,f.v);
        check(f.s.getItem(0).getCount()==8,"Soldier unloaded during a threat");
        threat.discard();
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(() ->
            check(f.s.getItem(0).getCount()==6 && chest.getItem(0).getCount()==64
                && f.s.equipment.getItem(0)==sword && f.v.getMainHandItem().is(Items.IRON_SWORD),
                "Idle soldier did not deposit its partial inventory without losing stock or equipment"))
            .thenExecute(() -> {
                var restored=EmploymentData.load(EmploymentData.get(f.l).save(new CompoundTag())).station(f.s.id);
                check(chestPos.equals(br.com.kraftcity.logistics.DiscardBinding.boundPosition(f.l,restored)),"Soldier chest link lost");
                for (int height : new int[]{-5,5,6})
                    check(br.com.kraftcity.logistics.DiscardBinding.inRange(f.l,f.s,f.p.offset(5,height,5))==(Math.abs(height)<=5),
                            "Discard limit "+height);
                f.v.discard();
            }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=200,environment="residenciasaldeoes:batch/military_resident_escape")
    public static void residents_walk_away_from_transformed_soldier_and_accept_the_cure(GameTestHelper h){
        var f=fixture(h);
        var difficulty=f.l.getDifficulty();
        f.l.getServer().setDifficulty(net.minecraft.world.Difficulty.NORMAL,true);
        for(var at:BlockPos.betweenClosed(f.home.offset(-5,0,-5),f.home.offset(5,0,5)))
            if(!at.equals(f.home))f.l.setBlock(at,Blocks.STONE.defaultBlockState(),3);
        var villagers=new ArrayList<Villager>();
        for(int i=0;i<3;i++){
            var resident=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            resident.setAge(0);
            resident.setNoAi(true);
            resident.setInvulnerable(true);
            resident.setPos(Vec3.atBottomCenterOf(f.home.offset(i-1,1,-1)));
            f.l.addFreshEntity(resident);
            check(ResidenceData.get(f.l).link(f.l,f.home,resident).equals("ok"),"Escape residence");
            villagers.add(resident);
            if(i==0)continue;
            var profession=i==1?Profession.FARMER:Profession.BAKER;
            var post=f.home.offset(2+i,1,3);
            f.l.setBlock(post,WorkModule.generic(profession.sector).defaultBlockState(),3);
            var station=((WorkBlockEntity)f.l.getBlockEntity(post)).station();
            station.setItem(31,new ItemStack(Items.EMERALD,32));
            f.player.setPos(Vec3.atBottomCenterOf(post.south()));
            check(Employment.hire(f.player,station,resident.getUUID(),profession).equals("ok"),"Escape worker hire "+profession);
        }
        f.v.setPos(Vec3.atBottomCenterOf(f.home.offset(0,1,1)));
        villagers.forEach(v->v.setNoAi(false));
        var initial=new double[3];
        var escaped=new boolean[3];
        h.startSequence().thenExecuteAfter(8,()->{
            check(villagers.stream().noneMatch(Employment::fleeing),"Healthy soldier triggered escape");
            var z=Military.zombify(f.l,f.v);
            check(z!=null&&f.s.worker.equals(z.getUUID()),"Transformation lost assignment");
            z.setNoAi(true);
            for(int i=0;i<3;i++)initial[i]=villagers.get(i).distanceToSqr(z);
        }).thenExecuteFor(45,()->{
            var z=f.l.getEntity(f.v.getUUID());
            for(int i=0;i<3;i++){
                var resident=villagers.get(i);
                escaped[i]|=Employment.fleeing(resident)&&resident.distanceToSqr(z)>initial[i]+1;
                check(Math.abs(resident.getX()-f.home.getX()-.5)<5.6
                    &&Math.abs(resident.getZ()-f.home.getZ()-.5)<5.6,"Escape left the residence");
            }
        }).thenExecute(()->{
            for(int i=0;i<3;i++)check(escaped[i],"Resident did not physically flee: "+i);
            var cured=Military.cure(f.l,(SoldierZombie)f.l.getEntity(f.v.getUUID()));
            check(cured!=null&&cured.getUUID().equals(f.s.worker),"Cure lost professional identity");
            cured.setNoAi(true);
        }).thenExecuteAfter(55,()->{
            check(villagers.stream().noneMatch(Employment::fleeing),"Escape persisted after cure");
            f.l.getServer().setDifficulty(difficulty,true);
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=180,environment="residenciasaldeoes:batch/military_ranged")
    public static void bow_spacing_survives_target_changes_and_station_save(GameTestHelper h){
        var f=fixture(h);
        for(var pos:BlockPos.betweenClosed(f.p.offset(-7,0,-1),f.p.offset(7,0,1)))
            if(!pos.equals(f.p))f.l.setBlock(pos,Blocks.STONE.defaultBlockState(),3);
        var bow=new ItemStack(Items.BOW);
        f.s.equipment.setItem(0,bow);
        f.s.setItem(0,new ItemStack(Items.ARROW,8));
        Military.bind(f.s,f.v);
        var first=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,6);
        f.s.military.putLong("drawAt",f.l.getGameTime()-20);
        Military.combat(f.l,f.s,f.v,first);
        long firstShot=f.l.getGameTime();
        check(bow.getDamageValue()==1&&f.s.military.getLongOr("bowReadyAt", 0L)==firstShot+60,"Bow cooldown was not armed");
        first.discard();
        Military.clearTask(f.v,f.s);
        var second=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,-5);
        var loaded=EmploymentData.load(EmploymentData.get(f.l).save(new CompoundTag())).station(f.s.id);
        check(loaded.military.getLongOr("bowReadyAt", 0L)==firstShot+60&&loaded.military.getIntOr("bowInterval", 0)==60,
                "Cooldown lost on save");
        h.startSequence().thenExecuteFor(59,()->{
            Military.combat(f.l,f.s,f.v,second);
            check(bow.getDamageValue()==1&&f.s.getItem(0).getCount()==7,"Bow fired before 60 ticks");
        }).thenWaitUntil(()->{
            Military.combat(f.l,f.s,f.v,second);
            check(bow.getDamageValue()==2&&f.l.getGameTime()-firstShot==60,"Second shot did not honor cooldown");
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=260,environment="residenciasaldeoes:batch/military_inventory")
    public static void enlisted_kill_thresholds_preserve_legacy_level_and_xp(GameTestHelper h){
        var f=fixture(h);
        long[] counts={49,50,74,75,99,100,124,125};
        int[] levels={1,2,2,3,3,4,4,5};
        var data=WorkforceData.get(f.l);
        long counter=0;
        for(int i=0;i<counts.length;i++){
            while(counter<counts[i]){data.recordSoldierKill(f.v.getUUID());counter++;}
            check(Military.level(f.l,f.v.getUUID())==levels[i],"Wrong cumulative threshold "+counter);
        }
        var loaded=WorkforceData.load(data.save(new CompoundTag()));
        check(loaded.soldierKills(f.v.getUUID())==125,"Kill ledger was not persisted");
        UUID legacy=UUID.randomUUID();
        data.setProgress(legacy,Profession.SOLDIER.id(),4,225000);
        check(Military.level(f.l,legacy)==4&&data.soldierKills(legacy)==0,"Legacy level or exact history changed");
        check(data.progress(legacy,Profession.SOLDIER.id()).xp()==225000,"Legacy XP changed");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=260,environment="residenciasaldeoes:batch/military_inventory")
    public static void automatic_discard_excludes_unbound_ender_and_out_of_range(GameTestHelper h){
        var f=fixture(h,20);
        var barrel=f.p.offset(5,-5,5);
        var ender=f.p.east();
        var outside=f.p.east(6);
        f.l.setBlock(barrel,Blocks.BARREL.defaultBlockState(),3);
        f.l.setBlock(ender,Blocks.ENDER_CHEST.defaultBlockState(),3);
        f.l.setBlock(outside,Blocks.CHEST.defaultBlockState(),3);
        check(br.com.kraftcity.logistics.DiscardChests.automaticMilitaryDestinations(f.l,f.s).equals(List.of(barrel)),
            "Military auto-discovery range or private-storage policy");
        f.s.setItem(0,new ItemStack(Items.COBBLESTONE,5));
        f.v.setPos(Vec3.atBottomCenterOf(barrel.north()));
        Military.tick(f.l,f.s,f.v);
        var destination=(net.minecraft.world.level.block.entity.BarrelBlockEntity)f.l.getBlockEntity(barrel);
        check(destination.isEmpty()&&f.s.getItem(0).getCount()==5,"A soldier used an unbound barrel.");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/military_nightly_discard",maxTicks=180)
    public static void partial_military_stock_is_delivered_to_bound_chest_at_rest(GameTestHelper h){
        var f=fixture(h,20);
        clearTestHostiles(f);
        var chestPos=f.p.east(4).south();
        f.l.setBlock(chestPos,Blocks.BARREL.defaultBlockState(),3);
        var chest=(net.minecraft.world.level.block.entity.BarrelBlockEntity)f.l.getBlockEntity(chestPos);
        UUID binding=UUID.randomUUID();
        br.com.kraftcity.persistence.KraftBlockMetadata.get(chest).store("KraftCityDiscardIdentity", net.minecraft.core.UUIDUtil.CODEC, binding);
        f.s.industry.store("discard_binding_id", net.minecraft.core.UUIDUtil.CODEC,binding);
        f.s.industry.putLong("discard_binding_pos",chestPos.asLong());
        f.s.setItem(0,new ItemStack(Items.BONE,3));
        f.s.equipment.setItem(0,new ItemStack(Items.IRON_SWORD));
        var start=Vec3.atBottomCenterOf(f.p.above());
        f.v.setPos(start);
        mode(f,Military.Mode.GUARD);
        Military.tick(f.l,f.s,f.v);
        check(chest.isEmpty()&&f.s.countItem(Items.BONE)==3,"A soldier delivered partial stock during the day");
        f.v.setNoAi(false);
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 12000);
        h.succeedWhen(()->{
            check(chest.countItem(Items.BONE)==3&&f.s.countItem(Items.BONE)==0,
                "waiting for delivery at the bound chest");
            check(f.v.distanceToSqr(start)>4&&f.s.equipment.getItem(0).is(Items.IRON_SWORD),
                "Night delivery did not walk or consumed equipped items");
            f.v.setNoAi(true);
            br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 6000);
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/military_loot_range")
    public static void warrior_guard_and_patrol_collect_across_the_red_area_and_skip_residences(GameTestHelper h){
        var isolated=new IsolatedGameTestArea(h,new BlockPos(28672,0,24576));
        var post=h.absolutePos(new BlockPos(8,80,8)).offset(isolated.offset);
        isolated.include(post.east(30));
        isolated.include(post.east(30).south(2));
        isolated.include(post.east(30).north(2));
        isolated.whenReady(h,()->{
            var f=fixture(h,80,isolated.offset);
            clearTestHostiles(f);
            for(var pos:BlockPos.betweenClosed(f.p.offset(0,-1,-2),f.p.offset(30,-1,2)))
                f.l.setBlock(pos,Blocks.STONE.defaultBlockState(),3);
            f.v.setPos(Vec3.atBottomCenterOf(f.p.east()));
            f.v.setOnGround(true);
            f.s.equipment.setItem(0,new ItemStack(Items.IRON_SWORD));
            mode(f,Military.Mode.GUARD);
            var protectedItem=new net.minecraft.world.entity.item.ItemEntity(f.l,f.home.getX()+1.5,
                f.home.getY()+1,f.home.getZ()+.5,new ItemStack(Items.BREAD));
            var boundaryItem=new net.minecraft.world.entity.item.ItemEntity(f.l,f.p.getX()+25.5,
                f.p.getY()+.5,f.p.getZ()+.5,new ItemStack(Items.IRON_NUGGET));
            var patrolItem=new net.minecraft.world.entity.item.ItemEntity(f.l,f.p.getX()+28.5,
                f.p.getY()+.5,f.p.getZ()+.5,new ItemStack(Items.GOLD_NUGGET));
            recordMobDrops(f.v, protectedItem, boundaryItem, patrolItem);
            check(f.l.addFreshEntity(protectedItem)&&f.l.addFreshEntity(boundaryItem)&&f.l.addFreshEntity(patrolItem),
                "Could not register the three loot entities");
            f.v.setPos(f.p.getX()+24.8,f.p.getY(),f.p.getZ()+.5);
            Military.tick(f.l,f.s,f.v);
            check(!boundaryItem.isAlive()&&f.s.countItem(Items.IRON_NUGGET)==1&&protectedItem.isAlive(),
                "Guard did not collect at 25 blocks or touched protected loot");
            f.v.setPos(f.p.getX()+27.8,f.p.getY(),f.p.getZ()+.5);
            Military.tick(f.l,f.s,f.v);
            check(!patrolItem.isAlive() && f.s.countItem(Items.GOLD_NUGGET)==1,
                "Warrior guard did not collect an eligible drop beyond 25 blocks");
            var extra=new net.minecraft.world.entity.item.ItemEntity(f.l,f.p.getX()+28.5,
                f.p.getY()+.5,f.p.getZ()+.5,new ItemStack(Items.GOLD_NUGGET));
            recordMobDrops(f.v, extra);
            check(f.l.addFreshEntity(extra),"Could not register the second distant loot entity");
            mode(f,Military.Mode.FREE);
            Military.tick(f.l,f.s,f.v);
            check(!extra.isAlive()&&f.s.countItem(Items.GOLD_NUGGET)==2&&protectedItem.isAlive(),
                "Patrol did not collect distant loot or touched a residence");
            f.v.discard();
            isolated.release();
            h.succeed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/military_ranged_threats")
    public static void ranged_soldier_prefers_nearest_and_retreats_from_both_sides(GameTestHelper h){
        var f=fixture(h,20);
        clearTestHostiles(f);
        for(var pos:BlockPos.betweenClosed(f.p.offset(-8,0,-8),f.p.offset(8,0,8)))
            if(!pos.equals(f.p))f.l.setBlock(pos,Blocks.STONE.defaultBlockState(),3);
        var extraHome=f.p.south(9);
        f.l.setBlock(extraHome,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState(),3);
        ((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)f.l.getBlockEntity(extraHome)).setDimensions(11, 11);
        f.v.setOnGround(true);
        f.s.equipment.setItem(0,new ItemStack(Items.BOW));
        f.s.setItem(0,new ItemStack(Items.ARROW,8));
        Military.bind(f.s,f.v);
        var front=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,3);
        var rear=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,-2);
        var excluded=mob(f,net.minecraft.world.entity.EntityType.CREEPER,1);
        front.setTarget(f.v);rear.setTarget(f.v);
        Military.select(f.s,net.minecraft.world.entity.EntityType.CREEPER,false);
        check(Military.target(f.l,f.s,f.v)==rear&&!Military.authorized(f.l,f.s,f.v,excluded),
            "A closer enemy lost priority or an excluded Creeper became a target");
        Military.combat(f.l,f.s,f.v,rear);
        var path=f.v.getNavigation().getPath();
        check(path!=null&&path.canReach(),"No retreat path with two threats");
        var destination=Vec3.atBottomCenterOf(path.getTarget());
        check(destination.z<f.p.getZ()+4,"The retreat path entered the southern residential area");
        check(front.distanceToSqr(destination)>front.distanceToSqr(f.v)
            &&rear.distanceToSqr(destination)>rear.distanceToSqr(f.v)&&Military.insideArea(f.s,destination),
            "Retreat moved toward one of the threats");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=260,environment="residenciasaldeoes:batch/military_inventory")
    public static void military_boundary_is_inclusive_and_stops_boundary_movement(GameTestHelper h){
        var f=fixture(h);
        var edge=Vec3.atBottomCenterOf(f.p.offset(50,15,50));
        check(Military.insideArea(f.s,edge)&&!Military.insideArea(f.s,edge.add(1,0,0))
            &&!Military.insideArea(f.s,edge.add(0,1,0))&&!Military.insideArea(f.s,edge.add(0,0,1)),"Military area bounds");
        var lower=Vec3.atBottomCenterOf(f.p.offset(-50,-15,-50));
        check(Military.insideArea(f.s,lower)&&!Military.insideArea(f.s,lower.add(-1,0,0))
            &&!Military.insideArea(f.s,lower.add(0,-1,0))&&!Military.insideArea(f.s,lower.add(0,0,-1)),"Negative military area bounds");
        f.v.setPos(edge);
        f.v.move(MoverType.SELF,new Vec3(1,1,1));
        check(Military.insideArea(f.s,f.v.position()),"Movement escaped military area");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=260,environment="residenciasaldeoes:batch/military_inventory")
    public static void vertical_boundary_limits_targets_combat_and_motion(GameTestHelper h){
        var f=fixture(h,20);
        var zombie=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,0);
        // Keep the vertical test space clear below the native GameTest ground.
        for(var cell:BlockPos.betweenClosed(f.p.below(16),f.p.east().above(17))){
            if(!cell.equals(f.p))f.l.setBlockAndUpdate(cell,Blocks.AIR.defaultBlockState());
        }
        f.s.equipment.setItem(0,new ItemStack(Items.IRON_SWORD));
        Military.bind(f.s,f.v);
        f.v.setLastHurtByMob(zombie);
        for(int dy:new int[]{-16,-15,-10,10,15,16}){
            var point=Vec3.atBottomCenterOf(f.p.offset(0,dy,0));
            boolean inside=Math.abs(dy)<=15;
            zombie.setPos(point);
            check(Military.insideArea(f.s,point)==inside,"Wrong area at Y"+dy);
            for(var selection:Military.Mode.values()){
                mode(f,selection);
                check(Military.authorized(f.l,f.s,f.v,zombie)==inside,"Threat boundary "+selection+" at Y"+dy);
            }
            f.v.setPos(Vec3.atBottomCenterOf(f.p.offset(1,Math.max(-15,Math.min(15,dy)),0)));
            f.s.military.remove("attackAt");
            f.s.military.remove("retreatUntil");
            zombie.invulnerableTime=0;
            float before=zombie.getHealth();
            Military.combat(f.l,f.s,f.v,zombie);
            check((zombie.getHealth()<before)==inside,"Combat boundary at Y"+dy);
        }
        zombie.discard();
        for(int sign:new int[]{-1,1}){
            f.v.setPos(Vec3.atBottomCenterOf(f.p.offset(0,sign*15,0)));
            f.v.move(MoverType.SELF,new Vec3(0,sign*4,0));
            check(Military.insideArea(f.s,f.v.position()),"Vertical movement escaped at "+sign);
        }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=260,environment="residenciasaldeoes:batch/military_inventory")
    public static void patrol_collects_partially_and_never_uses_other_slots(GameTestHelper h){
        var f=fixture(h);
        f.l.getEntitiesOfClass(Monster.class,Military.areaBounds(f.p)).forEach(Entity::discard);
        for(int i=0;i<9;i++)f.s.setItem(i,new ItemStack(Items.STONE,64));
        f.s.setItem(0,new ItemStack(Items.BREAD,63));
        var item=new net.minecraft.world.entity.item.ItemEntity(f.l,f.v.getX()+.5,f.v.getY(),f.v.getZ(),new ItemStack(Items.BREAD,5));
        item.setDeltaMovement(Vec3.ZERO);
        recordMobDrops(f.v, item);
        f.l.addFreshEntity(item);
        Military.tick(f.l,f.s,f.v);
        check(f.s.getItem(0).getCount()==64&&item.isAlive()&&item.getItem().getCount()==4&&f.s.getItem(9).isEmpty(),
            "Pickup did not preserve the remainder in a full inventory");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=900,environment="residenciasaldeoes:batch/military_live")
    public static void patrol_collects_walks_and_returns_to_guard_in_thunder(GameTestHelper h){
        var f=fixture(h);
        for(var pos:BlockPos.betweenClosed(f.p.offset(-8,0,-8),f.p.offset(12,0,8))){
            if(!pos.equals(f.p)&&!pos.equals(f.home))f.l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
            f.l.setBlockAndUpdate(pos.above(7),Blocks.STONE.defaultBlockState());
        }
        // Earlier fixtures share this generated GameTest world. Clear the soldier's
        // entire search volume now that patrol can acquire threats far from the post.
        var territory=Military.areaBounds(f.p);
        f.l.getEntitiesOfClass(Monster.class,territory).forEach(Entity::discard);
        f.l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,territory).forEach(Entity::discard);
        var nearbySoldiers=f.l.getEntitiesOfClass(Villager.class,f.v.getBoundingBox().inflate(80),
            villager->villager!=f.v&&!villager.isNoAi()&&Military.isSoldier(villager));
        nearbySoldiers.forEach(villager->villager.setNoAi(true));
        var previousDifficulty=f.l.getDifficulty();
        f.l.getServer().setDifficulty(Difficulty.NORMAL,true);
        var resident=mob(f,net.minecraft.world.entity.EntityType.VILLAGER,-5);
        check("ok".equals(ResidenceData.get(f.l).link(f.l,f.home,resident)),"Resident for patrol scenario");
        var farmer=mob(f,net.minecraft.world.entity.EntityType.VILLAGER,4);
        farmer.setPos(Vec3.atBottomCenterOf(f.p.offset(4,1,2)));
        check("ok".equals(ResidenceData.get(f.l).link(f.l,f.home,farmer)),"Farmer residence for patrol scenario");
        var farmerPos=f.p.offset(6,0,3);
        f.l.setBlockAndUpdate(farmerPos,WorkModule.INDUSTRIAL.get().defaultBlockState());
        var farmerStation=((WorkBlockEntity)f.l.getBlockEntity(farmerPos)).station();
        farmerStation.setItem(31,new ItemStack(Items.EMERALD,32));
        check("ok".equals(Employment.hire(f.player,farmerStation,farmer.getUUID(),Profession.FARMER)),"Hire nearby farmer");
        // The item in this scene belongs to the patrol pickup phase.
        for(int slot=0;slot<27;slot++)farmerStation.setItem(slot,new ItemStack(Items.DIRT,64));
        boolean naturalSpawns=f.l.getGameRules().get(GameRules.SPAWN_MOBS);
        f.l.getGameRules().set(GameRules.SPAWN_MOBS,false,f.l.getServer());
        f.l.setWeatherParameters(0,10000,true,true);
        f.l.setRainLevel(1);
        f.l.setThunderLevel(1);
        f.s.equipment.setItem(0,new ItemStack(Items.DIAMOND_SWORD));
        f.v.setNoAi(false);
        var item=new net.minecraft.world.entity.item.ItemEntity(f.l,f.v.getX()+4,f.v.getY(),f.v.getZ(),new ItemStack(Items.BREAD,3));
        item.setDeltaMovement(Vec3.ZERO);
        recordMobDrops(f.v, item);
        f.l.addFreshEntity(item);
        h.startSequence().thenWaitUntil(()->check(!item.isAlive()&&f.s.getItem(0).getCount()==3,
            "Patrol did not physically reach the item under thunder, soldier="+f.v.position()+" alive="+f.v.isAlive()
                +" path="+f.v.getNavigation().getTargetPos()+" item="+item.position()+" stored="+f.s.getItem(0)))
            .thenExecute(()->{
                mode(f,Military.Mode.GUARD);
                Military.clearTask(f.v,f.s);
            })
            .thenWaitUntil(()->check(f.v.position().distanceToSqr(Vec3.atBottomCenterOf(f.p.above()))<1e-8,
                "Returned soldier did not center on post"))
            .thenExecute(()->{
                var threat=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,4);
                threat.setPersistenceRequired();
                threat.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE,1000));
                threat.setHealth(2);
                check(threat.doHurtTarget((net.minecraft.server.level.ServerLevel)threat.level(), farmer),"Zombie did not actually attack the farmer");
                f.s.military.store("visual_test_threat", net.minecraft.core.UUIDUtil.CODEC,threat.getUUID());
            })
            .thenWaitUntil(()->{
                var threat=f.l.getEntity(f.s.military.read("visual_test_threat", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
                check((threat==null||!threat.isAlive())&&f.s.equipment.getItem(0).getDamageValue()>0,
                    "Guard did not kill the hostile during thunder: soldier="+f.v.position()+" path="+f.v.getNavigation().getTargetPos()
                        +" target="+threat+" selected="+f.s.military.getStringOr("target", "")+" durability="+f.s.equipment.getItem(0).getDamageValue()
                        +" onGround="+f.v.onGround()+" duty="+Military.onDuty(f.l,f.s)
                        +" authorized="+(threat instanceof LivingEntity living&&Military.authorized(f.l,f.s,f.v,living))
                        +" visible="+(threat!=null&&f.v.hasLineOfSight(threat)));
            })
            .thenWaitUntil(()->check(f.v.position().distanceToSqr(Vec3.atBottomCenterOf(f.p.above()))<1e-8,
                "Guard did not return after combat"))
            .thenExecute(()->{
                mode(f,Military.Mode.FOLLOW);
                Military.clearTask(f.v,f.s);
                f.player.setPos(Vec3.atBottomCenterOf(f.p.east(11).above()));
                f.l.addNewPlayer(f.player);
            })
            .thenWaitUntil(()->check(f.v.distanceToSqr(f.player)<=49,"Follow did not close to seven blocks"))
            .thenExecute(()->{
                var target=mob(f,net.minecraft.world.entity.EntityType.COW,8);
                target.setHealth(2);
                Military.select(f.s,net.minecraft.world.entity.EntityType.COW,true);
                f.s.military.store("visual_test_threat", net.minecraft.core.UUIDUtil.CODEC,target.getUUID());
            })
            .thenWaitUntil(()->{
                var target=f.l.getEntity(f.s.military.read("visual_test_threat", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
                check(target==null||!target.isAlive(),"Follow did not defend player against an additional enemy");
            })
            .thenExecute(()->f.player.setPos(Vec3.atBottomCenterOf(f.p.east(51).above())))
            .thenExecuteFor(20,()->check(Military.insideArea(f.s,f.v.position()),"Follow left area for player"))
            .thenExecute(()->{
                f.l.setWeatherParameters(10000,0,false,false);
                f.l.setRainLevel(0);
                f.l.setThunderLevel(0);
                f.s.military.remove("visual_test_threat");
                f.l.getGameRules().set(GameRules.SPAWN_MOBS,naturalSpawns,f.l.getServer());
                f.l.getServer().setDifficulty(previousDifficulty,true);
                nearbySoldiers.forEach(villager->villager.setNoAi(false));
                farmer.discard();
                resident.discard();
            })
            .thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/military_guard_idle")
    public static void patrol_prioritizes_a_resident_attacker_over_self_defense(GameTestHelper h){
        var f=fixture(h);
        var resident=mob(f,net.minecraft.world.entity.EntityType.VILLAGER,4);
        resident.setPos(Vec3.atBottomCenterOf(f.home.east()));
        check(ResidenceData.get(f.l).link(f.l,f.home,resident).equals("ok"),"Link victim");
        resident.setPos(Vec3.atBottomCenterOf(f.p.east(4).above()));
        Military.select(f.s,net.minecraft.world.entity.EntityType.COW,true);
        var soldierAttacker=mob(f,net.minecraft.world.entity.EntityType.COW,2);
        var residentAttacker=mob(f,net.minecraft.world.entity.EntityType.COW,4);
        f.l.setBlockAndUpdate(f.p.east(4),Blocks.STONE.defaultBlockState());
        f.v.setOnGround(true);
        f.v.setLastHurtByMob(soldierAttacker);
        resident.setLastHurtByMob(residentAttacker);
        check(Military.target(f.l,f.s,f.v)==residentAttacker,"Resident defense priority");
        mode(f,Military.Mode.FOLLOW);
        f.l.addNewPlayer(f.player);
        f.player.setPos(Vec3.atBottomCenterOf(f.p.west(8)));
        check(!Military.authorized(f.l,f.s,f.v,residentAttacker)&&Military.authorized(f.l,f.s,f.v,soldierAttacker),
            "Follow protected a resident or ignored self-defense");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=260,environment="residenciasaldeoes:batch/military_inventory")
    public static void ranged_equipment_uses_main_hand_and_respects_charge_time(GameTestHelper h){
        var f=fixture(h);
        var target=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,4);
        for(var item:new Item[]{Items.BOW,Items.CROSSBOW}){
            f.s.equipment.setItem(0,new ItemStack(item));
            f.s.setItem(0,new ItemStack(Items.ARROW,3));
            Military.bind(f.s,f.v);
            Military.combat(f.l,f.s,f.v,target);
            check(f.v.isUsingItem()&&f.v.getUsedItemHand()==InteractionHand.MAIN_HAND,
                "Ranged soldier did not raise the main-hand weapon");
            for(int tick=0;tick<4;tick++)Military.combat(f.l,f.s,f.v,target);
            check(Math.abs(net.minecraft.util.Mth.wrapDegrees(f.v.yBodyRot+90))<1,"Ranged stance did not face its target");
            check(f.s.getItem(0).getCount()==3,"Ranged weapon fired before charging");
            Military.clearTask(f.v,f.s);
        }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/military_stationary_projectiles",maxTicks=120)
    public static void guard_waits_for_range_and_fires_bow_and_crossbow_from_post(GameTestHelper h){
        var f=fixture(h,18);
        mode(f,Military.Mode.GUARD);
        clearTestHostiles(f);
        for(int x=1;x<=20;x++)f.l.setBlockAndUpdate(f.p.east(x),Blocks.STONE.defaultBlockState());
        var enemy=mob(f,net.minecraft.world.entity.EntityType.COW,20);
        Military.select(f.s,net.minecraft.world.entity.EntityType.COW,true);
        f.v.setLastHurtByMob(enemy);
        var post=f.v.position();
        f.s.equipment.setItem(0,new ItemStack(Items.BOW));
        f.s.setItem(0,new ItemStack(Items.ARROW,3));
        Military.bind(f.s,f.v);
        f.s.military.putLong("drawAt",f.l.getGameTime()-25);
        Military.combat(f.l,f.s,f.v,enemy);
        check(Military.target(f.l,f.s,f.v)==null&&f.v.getNavigation().isDone()&&f.s.getItem(0).getCount()==3,
                "Bow initiated a pursuit or a shot outside its range");
        enemy.setPos(Vec3.atBottomCenterOf(f.p.east(15).above()));
        for(int y=1;y<=3;y++)f.l.setBlockAndUpdate(f.p.east(2).above(y),Blocks.STONE.defaultBlockState());
        Military.combat(f.l,f.s,f.v,enemy);
        check(Military.target(f.l,f.s,f.v)==null&&f.v.getNavigation().isDone()&&!f.v.isUsingItem(),"Bow pursued an enemy behind a wall");
        for(int y=1;y<=3;y++)f.l.removeBlock(f.p.east(2).above(y),false);
        h.startSequence().thenIdle(1).thenExecute(()->{
            check(Military.target(f.l,f.s,f.v)==enemy,"Visible target at 15 blocks did not enter bow range");
            Military.combat(f.l,f.s,f.v,enemy);
            check(f.v.isUsingItem()&&f.s.getItem(0).getCount()==3,"The bow skipped its draw");
        }).thenIdle(21).thenExecute(()->{
            Military.combat(f.l,f.s,f.v,enemy);
            check(f.s.getItem(0).getCount()==2&&f.v.position().distanceToSqr(post)<.01,"Guard bow fired incorrectly or abandoned the post");
            f.s.equipment.setItem(0,new ItemStack(Items.CROSSBOW));
            Military.bind(f.s,f.v);
            enemy.setPos(Vec3.atBottomCenterOf(f.p.east(16).above()));
            Military.combat(f.l,f.s,f.v,enemy);
            check(Military.target(f.l,f.s,f.v)==null&&f.v.getNavigation().isDone(),"Crossbow chased a target beyond 15 blocks");
            enemy.setPos(Vec3.atBottomCenterOf(f.p.east(15).above()));
            check(Military.target(f.l,f.s,f.v)==enemy,"Visible target at 15 blocks did not enter crossbow range");
            Military.combat(f.l,f.s,f.v,enemy);
            check(f.v.isUsingItem()&&f.s.getItem(0).getCount()==2,"The crossbow skipped its load");
        }).thenIdle(26).thenExecute(()->{
            Military.combat(f.l,f.s,f.v,enemy);
            Military.combat(f.l,f.s,f.v,enemy);
            check(f.s.getItem(0).getCount()==1&&f.v.position().distanceToSqr(post)<.01,"Crossbow failed to fire once and stay put");
            f.s.setItem(0,ItemStack.EMPTY);
            enemy.setPos(Vec3.atBottomCenterOf(f.p.east().above()));
            float health=enemy.getHealth();
            Military.combat(f.l,f.s,f.v,enemy);
            check(enemy.getHealth()==health&&f.v.getNavigation().isDone(),"An unloaded ranged guard switched to melee");
            f.s.equipment.setItem(0,new ItemStack(Items.IRON_SWORD));
            Military.bind(f.s,f.v);
            enemy.invulnerableTime=0;
            Military.combat(f.l,f.s,f.v,enemy);
            check(enemy.getHealth()<health,"Sword switch did not restore guard melee");
            f.s.equipment.setItem(0,new ItemStack(Items.BOW));
            Military.bind(f.s,f.v);
            enemy.setPos(Vec3.atBottomCenterOf(f.p.east(20).above()));
            Military.combat(f.l,f.s,f.v,enemy);
            check(f.v.getNavigation().isDone()&&!f.v.isUsingItem(),"Sword-to-bow switch did not restore stationary guard rules");
            enemy.discard();
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/military_creeper_range", maxTicks=350)
    public static void archer_hits_a_creeper_at_fifteen_blocks_without_leaving_guard(GameTestHelper h) {
        var area = new IsolatedGameTestArea(h, new BlockPos(166912, 0, 135168));
        var post = h.absolutePos(new BlockPos(8, 46, 8)).offset(area.offset);
        area.include(post.offset(-6,0,-6),post.offset(21,0,4));
        area.whenReady(h, () -> {
            var f = fixture(h, 46, area.offset);
            clearTestHostiles(f);
            for (int x = 1; x <= 21; x++) f.l.setBlockAndUpdate(f.p.east(x), Blocks.STONE.defaultBlockState());
            mode(f, Military.Mode.GUARD);
            f.s.equipment.setItem(0, new ItemStack(Items.BOW));
            f.s.setItem(0, new ItemStack(Items.ARROW, 5));
            Military.bind(f.s, f.v);
            var creeper = mob(f, net.minecraft.world.entity.EntityType.CREEPER, 16);
            check(f.l.getEntity(creeper.getUUID())==creeper,"Guard target was not registered");
            var center = f.v.position();
            float health = creeper.getHealth();
            h.startSequence().thenExecuteFor(25, () -> {
                check(Military.target(f.l, f.s, f.v) == null, "Guard acquired a Creeper at 16 blocks");
                Military.combat(f.l, f.s, f.v, creeper);
                check(f.s.getItem(0).getCount() == 5, "Guard fired outside the bow radius");
            }).thenExecute(() -> creeper.setPos(center.add(15, 0, 0)))
                .thenWaitUntil(() -> {
                    var selected=Military.target(f.l,f.s,f.v);
                    check(selected==creeper,"Creeper at 15 blocks was not acquired: selected="+selected
                        +" distance="+Math.sqrt(f.v.distanceToSqr(creeper))+" alive="+creeper.isAlive()
                        +" visible="+f.v.hasLineOfSight(creeper)+" duty="+Military.onDuty(f.l,f.s));
                    Military.combat(f.l, f.s, f.v, creeper);
                    check(creeper.getHealth() < health, "Arrow has not hit the Creeper at 15 blocks");
                }).thenExecute(() -> {
                    check(f.s.getItem(0).getCount() == 4, "The guard did not use exactly one arrow");
                    check(f.v.position().distanceToSqr(center) < .01 && f.v.getNavigation().isDone(), "Archer left the guard post");
                    creeper.discard();
                    f.v.discard();
                    area.release();
                }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/military_guard_bow_volume",maxTicks=170)
    public static void military_revision_guard_archer_shoots_in_all_directions_without_collecting(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(151552,0,157696));
        var anticipated=h.absolutePos(new BlockPos(8,48,8)).offset(area.offset);
        for(int x=-16;x<=16;x+=16)for(int z=-16;z<=16;z+=16)area.include(anticipated.offset(x,0,z));
        area.whenReady(h,()->{
            var f=fixture(h,48,area.offset);
            clearTestHostiles(f);
            for(var tile:BlockPos.betweenClosed(f.p.offset(-16,0,-16),f.p.offset(16,0,16)))
                if(!tile.equals(f.p)&&!tile.equals(f.home))f.l.setBlockAndUpdate(tile,Blocks.STONE.defaultBlockState());
            mode(f,Military.Mode.GUARD);
            f.s.equipment.setItem(0,new ItemStack(Items.BOW));
            f.s.setItem(0,new ItemStack(Items.ARROW,8));
            Military.bind(f.s,f.v);
            var center=Vec3.atBottomCenterOf(f.p.above());
            var enemy=mob(f,net.minecraft.world.entity.EntityType.COW,4);
            enemy.setNoGravity(true);
            Military.select(f.s,net.minecraft.world.entity.EntityType.COW,true);
            for(var delta:List.of(new Vec3(15,0,0),new Vec3(-15,0,0),new Vec3(0,0,15),
                    new Vec3(0,0,-15),new Vec3(10,0,-10),new Vec3(5,14,0),new Vec3(5,-14,0))){
                enemy.setPos(center.add(delta));
                check(Military.authorized(f.l,f.s,f.v,enemy),"Enemy inside the guard volume was excluded: "+delta);
            }
            for(var delta:List.of(new Vec3(15.05,0,0),new Vec3(0,0,-16),new Vec3(0,16,0),new Vec3(0,-16,0),new Vec3(11,0,11))){
                enemy.setPos(center.add(delta));
                check(!Military.authorized(f.l,f.s,f.v,enemy),"Enemy outside the guard volume was authorized: "+delta);
            }
            enemy.setPos(center.add(10,0,10));
            var loot=new net.minecraft.world.entity.item.ItemEntity(f.l,center.x+4,center.y,center.z,new ItemStack(Items.BONE,3));
            loot.setNoPickUpDelay();
            recordMobDrops(f.v,loot);
            check(f.l.addFreshEntity(loot),"Could not register enemy loot");
            h.startSequence().thenIdle(1).thenExecute(()->{
                check(Military.target(f.l,f.s,f.v)==enemy,"Visible diagonal target inside the 15-block radius was dropped");
                Military.combat(f.l,f.s,f.v,enemy);
            }).thenIdle(22).thenExecute(()->{
                Military.combat(f.l,f.s,f.v,enemy);
                check(f.s.getItem(0).getCount()==7&&f.v.position().distanceToSqr(center)<.01,"Bow failed to fire from the post at a diagonal");
                enemy.discard();
                Military.clearTask(f.v,f.s);
                f.v.setNoAi(false);
            }).thenIdle(60).thenExecute(()->{
                check(loot.isAlive() && f.s.countItem(Items.BONE)==0 && f.v.distanceToSqr(center)<.01
                    && f.v.getNavigation().isDone(),"Guard Archer abandoned its post for a kill drop");
                loot.discard();
                f.v.discard();
                area.release();
            }).thenSucceed();
        });
    }
    @GameTest(structure="residenciasaldeoes:empty", maxTicks=630, environment="residenciasaldeoes:batch/guard_room_ladder_departure")
    public static void integral_archer_uses_ground_landing_when_the_door_leads_to_a_ladder(GameTestHelper h) {
        var f = fixture(h, 36);
        clearTestHostiles(f);
        var upper = f.home.above(3);
        var doorway = upper.north(2);
        var shaft = doorway.north(2);
        var landing = shaft.below(5);
        for (var floor : BlockPos.betweenClosed(f.home.offset(-6, -3, -7), f.p.offset(7, -3, 5)))
            f.l.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        for (var floor : BlockPos.betweenClosed(upper.offset(-3, -1, -3), upper.offset(3, -1, 2)))
            f.l.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        for (var cell : BlockPos.betweenClosed(upper.offset(-3, 0, -2), upper.offset(3, 2, 2))) {
            boolean wall = Math.abs(cell.getX() - upper.getX()) == 3 || Math.abs(cell.getZ() - upper.getZ()) == 2;
            if ((wall || cell.getY() == upper.getY() + 2) && !cell.equals(doorway) && !cell.equals(doorway.above()))
                f.l.setBlockAndUpdate(cell, Blocks.STONE.defaultBlockState());
        }
        var door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
        f.l.setBlockAndUpdate(doorway, door);
        f.l.setBlockAndUpdate(doorway.above(), door.setValue(DoorBlock.HALF,
            net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        var ladder = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.WEST);
        for (var cell : BlockPos.betweenClosed(landing, shaft)) {
            f.l.setBlockAndUpdate(cell.east(), Blocks.STONE.defaultBlockState());
            f.l.setBlockAndUpdate(cell, ladder);
        }
        f.l.setBlockAndUpdate(f.p.east(5).below(2), Blocks.STONE.defaultBlockState());
        var post = Vec3.atBottomCenterOf(f.p.above());
        mode(f, Military.Mode.GUARD);
        f.s.equipment.setItem(0, new ItemStack(Items.BOW));
        f.s.setItem(0,new ItemStack(Items.ARROW,12));
        f.s.military.putString("shift", "INTEGRAL");
        f.s.military.putBoolean("guard_order", true);
        f.v.setPos(Vec3.atBottomCenterOf(upper.north()));
        f.v.setOnGround(true);
        ForgeFixtures.setDayTime(f.l, 14000);
        f.v.setNoAi(false);
        var descended = new boolean[1];
        h.onEachTick(() -> {
            var feet = f.v.blockPosition();
            descended[0] |= feet.getX() == shaft.getX() && feet.getZ() == shaft.getZ()
                && feet.getY() > landing.getY() && feet.getY() < shaft.getY();
        });
        h.startSequence().thenWaitUntil(() -> check(f.v.distanceToSqr(post) < .01 && descended[0],
            "Integral archer did not descend through the home ladder and reach its post: "
                + f.v.position() + " -> " + f.v.getNavigation().getTargetPos() + " post=" + post
                + " doorway=" + doorway + " " + f.l.getBlockState(doorway) + " shaft=" + shaft
                + " descended=" + descended[0] + " active=" + ResidentialLadderRoute.active(f.v)
                + " navigation=" + f.v.getNavigation().getPath() + " state=" + f.s.military))
            .thenIdle(12).thenExecute(() -> {
                check(f.v.distanceToSqr(post) < .01 && f.v.getUUID().equals(f.s.worker),
                    "Archer did not maintain guard with its original station");
                f.v.discard();
            }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=650,environment="residenciasaldeoes:batch/military_elevated_archer")
    public static void archer_opens_door_climbs_and_only_fires_from_the_guard_post(GameTestHelper h){
        verifyRaisedArcher(h,3,false,true);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=850,environment="residenciasaldeoes:batch/military_tall_archer")
    public static void archer_retries_a_temporarily_blocked_five_floor_ladder(GameTestHelper h){
        verifyRaisedArcher(h,15,true,false);
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=950,
        environment="residenciasaldeoes:batch/soldier_residential_ladder_detour")
    public static void night_archer_goes_around_the_house_to_reach_the_ladder_and_bed(GameTestHelper h) {
        var isolated = new IsolatedGameTestArea(h, new BlockPos(325632, 0, 263168));
        var home = h.absolutePos(new BlockPos(2, 56, 2)).offset(isolated.offset);
        isolated.include(home.offset(-28, 0, -10), home.offset(9, 0, 33));
        isolated.whenReady(h, () -> {
            var f = fixture(h, 56, isolated.offset);
            clearTestHostiles(f);
            var base = home.below(4);
            for (var pos : BlockPos.betweenClosed(base.offset(-28, 0, -10), base.offset(9, 0, 33))) {
                f.l.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            }
            for (int height : new int[]{0, 4}) {
                var floor = base.above(height);
                for (var pos : BlockPos.betweenClosed(floor.offset(-4, 0, -3), floor.offset(4, 0, 3))) {
                    if (!pos.equals(home)) f.l.setBlockAndUpdate(pos, Blocks.SPRUCE_PLANKS.defaultBlockState());
                }
                for (var pos : BlockPos.betweenClosed(floor.offset(-4, 1, -3), floor.offset(4, 3, 3))) {
                    if (Math.abs(pos.getX() - floor.getX()) == 4 || Math.abs(pos.getZ() - floor.getZ()) == 3)
                        f.l.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
                }
            }
            var door = base.north(3).above();
            var closed = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
            f.l.setBlock(door, closed, 3);
            f.l.setBlock(door.above(), closed.setValue(DoorBlock.HALF,
                    net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER), 3);
            var shaft = base.offset(-3, 0, 2);
            for (int height = 1; height <= 4; height++) {
                f.l.setBlockAndUpdate(shaft.above(height),
                    Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.EAST));
            }
            var head = home.east().above();
            var bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.WEST);
            f.l.setBlock(head.east(), bed, 3);
            f.l.setBlock(head, bed.setValue(BedBlock.PART, BedPart.HEAD), 3);
            mode(f, Military.Mode.FOLLOW);
            f.s.military.putString("shift", Military.Shift.NIGHT.name());
            f.s.equipment.setItem(0, new ItemStack(Items.BOW));
            f.s.setItem(0, new ItemStack(Items.ARROW, 12));
            ForgeFixtures.setDayTime(f.l, 4000);
            f.v.setPos(Vec3.atBottomCenterOf(base.offset(-23, 1, 28)));
            f.v.setOnGround(true);
            f.v.setNoAi(false);

            var enteredAtStreetLevel = new java.util.concurrent.atomic.AtomicBoolean();
            h.onEachTick(() -> {
                var feet = f.v.blockPosition();
                if (feet.getY() == door.getY() && feet.equals(door.south())) enteredAtStreetLevel.set(true);
            });
            h.startSequence().thenWaitUntil(() -> {
                check(f.v.getSleepingPos().filter(head::equals).isPresent(),
                    "Night archer never reached the upstairs bed, position=" + f.v.position());
                check(enteredAtStreetLevel.get(), "Archer did not use the ground-floor entrance");
                check(f.s.getItem(0).getCount() == 12, "The return consumed arrows");
            }).thenExecute(() -> { f.v.discard(); isolated.release(); }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=850,
        environment="residenciasaldeoes:batch/soldier_foreign_ladder_top")
    public static void resting_soldier_descends_a_foreign_ladder_and_sleeps_at_home(GameTestHelper h) {
        var area = new IsolatedGameTestArea(h, new BlockPos(327680, 0, 263168));
        var home = h.absolutePos(new BlockPos(2, 38, 2)).offset(area.offset);
        area.include(home.offset(-5, 0, -5), home.offset(30, 0, 9));
        area.whenReady(h, () -> {
            var f = fixture(h, 38, area.offset);
            clearTestHostiles(f);
            var shaft = home.east(24).south(2);
            var top = shaft.above(5);
            for (var cell : BlockPos.betweenClosed(home.offset(-5, 0, -5), home.offset(30, 0, 9))) {
                if (!cell.equals(home) && !cell.equals(f.p)) f.l.setBlockAndUpdate(cell, Blocks.STONE.defaultBlockState());
            }
            for (var cell : BlockPos.betweenClosed(top.offset(-1, -1, -2), top.offset(4, -1, 2))) {
                if (!cell.equals(top.below())) f.l.setBlockAndUpdate(cell, Blocks.OAK_PLANKS.defaultBlockState());
                if (cell.getX() == top.getX() - 1 || cell.getX() == top.getX() + 4
                        || Math.abs(cell.getZ() - top.getZ()) == 2) {
                    f.l.setBlockAndUpdate(cell.above(), Blocks.STONE.defaultBlockState());
                    f.l.setBlockAndUpdate(cell.above(2), Blocks.STONE.defaultBlockState());
                }
            }
            var ladder = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.EAST);
            for (int y = 1; y <= 4; y++) {
                var rung = shaft.above(y);
                f.l.setBlockAndUpdate(rung.west(), Blocks.STONE.defaultBlockState());
                f.l.setBlockAndUpdate(rung, ladder);
            }

            var bed = protectionBed(f);
            mode(f, Military.Mode.FREE);
            f.s.military.putString("shift", Military.Shift.NIGHT.name());
            f.s.equipment.setItem(0, new ItemStack(Items.IRON_SWORD));
            ForgeFixtures.setDayTime(f.l, 4000);
            f.v.setPos(top.getX() + .31, top.getY(), top.getZ() + .5);
            f.v.setOnGround(true);
            f.v.setNoAi(false);

            var descended = new java.util.concurrent.atomic.AtomicBoolean();
            h.onEachTick(() -> {
                var feet = f.v.blockPosition();
                if (feet.getX() == shaft.getX() && feet.getZ() == shaft.getZ()
                        && feet.getY() > shaft.getY() && feet.getY() < top.getY()) descended.set(true);
            });
            h.startSequence().thenWaitUntil(() -> {
                check(f.v.getSleepingPos().filter(bed::equals).isPresent(),
                        "Soldier did not reach its bed after starting above a foreign ladder: " + f.v.position());
                check(descended.get(), "The soldier did not descend the connected ladder");
                check(f.v.getUUID().equals(f.s.worker), "The soldier lost the original station");
            }).thenExecute(() -> { f.v.discard(); area.release(); }).thenSucceed();
        });
    }

    private static void verifyRaisedArcher(GameTestHelper h,int height,boolean temporaryObstruction,boolean shareEntrance){
        var f=fixture(h,56);
        var shaft=f.p.north();
        var entry=shaft.below(height).north();
        var start=entry.north(5);
        for(var at:BlockPos.betweenClosed(entry.offset(-3,-1,-8),entry.offset(3,-1,5)))
            f.l.setBlockAndUpdate(at,Blocks.STONE.defaultBlockState());
        for(var at:BlockPos.betweenClosed(f.p.offset(-2,0,-2),f.p.offset(2,0,2)))
            if(!at.equals(f.p)&&!at.equals(shaft))f.l.setBlockAndUpdate(at,Blocks.STONE.defaultBlockState());
        f.l.removeBlock(shaft,false);
        var ladder=Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING,Direction.NORTH);
        for(int y=1;y<=height;y++){
            f.l.setBlockAndUpdate(shaft.below(y).south(),Blocks.STONE.defaultBlockState());
            f.l.setBlockAndUpdate(shaft.below(y),ladder);
            f.l.setBlockAndUpdate(shaft.below(y).west(),Blocks.STONE.defaultBlockState());
            f.l.setBlockAndUpdate(shaft.below(y).east(),Blocks.STONE.defaultBlockState());
            f.l.setBlockAndUpdate(shaft.below(y).north().east(),Blocks.STONE.defaultBlockState());
            f.l.setBlockAndUpdate(shaft.below(y).north().west(),Blocks.STONE.defaultBlockState());
        }
        var door=Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING,Direction.SOUTH);
        f.l.setBlock(entry,door,3);
        f.l.setBlock(entry.above(),door.setValue(DoorBlock.HALF,
                net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER),3);
        mode(f,Military.Mode.GUARD);
        clearTestHostiles(f);
        f.s.equipment.setItem(0,new ItemStack(Items.BOW));
        f.s.setItem(0,new ItemStack(Items.ARROW,8));
        f.s.military.putBoolean("guard_order",true);
        f.s.military.putBoolean("wooden_weapon_trip",true);
        br.com.kraftcity.industry.ProfessionalReturn.request(f.l,f.s,f.v,"soldier_craft_sword_wood");
        f.v.setPos(Vec3.atBottomCenterOf(start));
        var enemy=mob(f,net.minecraft.world.entity.EntityType.COW,5);
        enemy.setPos(Vec3.atBottomCenterOf(f.p.south(5).above()));
        enemy.setNoGravity(true);
        Military.select(f.s,net.minecraft.world.entity.EntityType.COW,true);
        f.v.setLastHurtByMob(enemy);
        f.v.setNoAi(false);
        var goal=Vec3.atBottomCenterOf(f.p.above());
        var swordPost=f.p.east();
        var second=shareEntrance?secondTowerGuard(f,swordPost,start.east()):null;
        var doorOpened=new java.util.concurrent.atomic.AtomicBoolean();
        var shaftUsed=new java.util.concurrent.atomic.AtomicBoolean();
        if(temporaryObstruction){
            var barrier=shaft.below(height/2);
            f.l.setBlockAndUpdate(barrier,Blocks.STONE.defaultBlockState());
            h.runAfterDelay(85,()->{
                check(f.v.getY()<barrier.getY()&&f.s.getItem(0).getCount()==8,"Archer passed a solid obstruction");
                f.l.setBlockAndUpdate(barrier,ladder);
            });
        }
        h.onEachTick(()->{
            if(f.l.getBlockState(entry).getValue(DoorBlock.OPEN))doorOpened.set(true);
            var feet=f.v.blockPosition();
            if(feet.getX()==shaft.getX()&&feet.getZ()==shaft.getZ()
                    &&feet.getY()>entry.getY()&&feet.getY()<shaft.getY())shaftUsed.set(true);
            if(f.v.distanceToSqr(goal)>.0025)
                check(f.s.getItem(0).getCount()==8,"Archer fired before reaching the raised guard post");
        });
        h.startSequence().thenWaitUntil(()->{
            check(f.v.distanceToSqr(goal)<=.0025,"Waiting for guard at "+f.v.position()
                    +" with destination "+f.v.getNavigation().getTargetPos());
            check(doorOpened.get()&&shaftUsed.get(),"Archer did not cross the door and ladder");
            check(!br.com.kraftcity.industry.ProfessionalReturn.pending(f.s,f.v),"Old sword supply trip survived equipping a bow");
        }).thenWaitUntil(()->check(f.s.getItem(0).getCount()<8&&f.v.distanceToSqr(goal)<=.0025,
                "Archer did not fire from the guard post"))
            .thenWaitUntil(()->check(second==null||second.distanceToSqr(Vec3.atBottomCenterOf(swordPost.above()))<=.0025,
                    "The other guard could not share the entrance"))
            .thenExecute(()->{enemy.discard();f.v.setNoAi(true);if(second!=null)second.discard();}).thenSucceed();
    }

    private static Villager secondTowerGuard(F f,BlockPos post,BlockPos start){
        f.l.setBlockAndUpdate(post,WorkModule.MILITARY.get().defaultBlockState());
        var station=((WorkBlockEntity)f.l.getBlockEntity(post)).station();
        var soldier=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        soldier.setPos(Vec3.atBottomCenterOf(post.above()));
        soldier.setNoAi(true);
        check(f.l.addFreshEntity(soldier)&&ResidenceData.get(f.l).link(f.l,f.home,soldier).equals("ok"),"Second guard's residence");
        station.setItem(31,new ItemStack(Items.EMERALD,EmploymentConfig.cost(Profession.SOLDIER.sector)));
        check(Employment.hire(f.player,station,soldier.getUUID(),Profession.SOLDIER).equals("ok"),"Second guard hire");
        station.equipment.setItem(0,new ItemStack(Items.IRON_SWORD));
        station.military.putString("mode","GUARD");
        station.military.putBoolean("guard_order",true);
        soldier.setPos(Vec3.atBottomCenterOf(start));
        soldier.setNoAi(false);
        return soldier;
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=480,environment="residenciasaldeoes:batch/military_ordinary_stairs")
    public static void archer_reaches_an_elevated_post_using_ordinary_stairs(GameTestHelper h){
        var f=fixture(h,42);
        var bottom=f.p.north(5).below(4);
        for(var floor:BlockPos.betweenClosed(bottom.offset(-1,-1,-5),bottom.offset(1,-1,3)))
            f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
        var stair=Blocks.STONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING,Direction.SOUTH);
        for(int step=0;step<5;step++){
            var at=bottom.south(step).above(step);
            f.l.removeBlock(at.above(),false);
            f.l.removeBlock(at.above(2),false);
            f.l.setBlockAndUpdate(at,stair);
            f.l.setBlockAndUpdate(at.east(),Blocks.STONE.defaultBlockState());
            f.l.setBlockAndUpdate(at.west(),Blocks.STONE.defaultBlockState());
        }
        mode(f,Military.Mode.GUARD);
        clearTestHostiles(f);
        f.s.equipment.setItem(0,new ItemStack(Items.BOW));
        f.s.setItem(0,new ItemStack(Items.ARROW,3));
        f.s.military.putBoolean("guard_order",true);
        f.v.setPos(Vec3.atBottomCenterOf(bottom.north(3)));
        f.v.setNoAi(false);
        var goal=Vec3.atBottomCenterOf(f.p.above());
        h.startSequence().thenWaitUntil(()->check(f.v.distanceToSqr(goal)<=.0025,
                "Archer stalled on the ordinary stairs at "+f.v.position()))
            .thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1100,environment="residenciasaldeoes:batch/military_live_loot")
    public static void warrior_guard_walks_to_loot_beyond_25_and_returns(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,BlockPos.ZERO);
        area.include(h.absolutePos(new BlockPos(0,0,0)),h.absolutePos(new BlockPos(40,0,16)));
        area.whenReady(h,()->exerciseGuardLoot(h));
    }

    private static void exerciseGuardLoot(GameTestHelper h){
        var f=fixture(h,20);
        clearTestHostiles(f);
        var floor=f.p.below();
        for(var p:BlockPos.betweenClosed(floor.offset(-3,0,-4),floor.offset(29,0,4)))
            f.l.setBlock(p,Blocks.STONE.defaultBlockState(),3);
        var chest=f.p.east(2).south();
        f.l.setBlock(chest,Blocks.BARREL.defaultBlockState(),3);
        mode(f,Military.Mode.GUARD);
        var item10=new net.minecraft.world.entity.item.ItemEntity(f.l,f.p.getX()+10.5,f.p.getY()+.05,f.p.getZ()+.5,new ItemStack(Items.COBBLESTONE,2));
        var item27=new net.minecraft.world.entity.item.ItemEntity(f.l,f.p.getX()+27.4,f.p.getY()+.05,f.p.getZ()+.5,new ItemStack(Items.IRON_NUGGET,3));
        var outside=new net.minecraft.world.entity.item.ItemEntity(f.l,f.p.getX()+52.5,f.p.getY()+.05,f.p.getZ()+.5,new ItemStack(Items.GOLD_NUGGET));
        recordMobDrops(f.v, item10, item27, outside);
        for(var item:List.of(item10,item27,outside)){
            item.setDeltaMovement(Vec3.ZERO);f.l.addFreshEntity(item);
        }
        f.v.setOnGround(true);
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->{
            var barrel=(net.minecraft.world.level.block.entity.BarrelBlockEntity)f.l.getBlockEntity(chest);
            check(!item10.isAlive()&&!item27.isAlive()&&outside.isAlive()&&barrel.isEmpty()
                    &&f.s.countItem(Items.COBBLESTONE)==2&&f.s.countItem(Items.IRON_NUGGET)==3,
              "Guard did not physically collect and retain the items in range: "+f.v.position()+" / "+f.v.getNavigation().getTargetPos());
        }).thenWaitUntil(()->check(f.v.distanceToSqr(Vec3.atBottomCenterOf(f.p.above()))<1e-8,"Guard did not return to its post"))
          .thenExecute(()->f.v.setNoAi(true)).thenSucceed();
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1800,environment="residenciasaldeoes:batch/military_city_workflow")
    public static void guard_archer_leaves_loot_while_patrol_respects_the_active_workplace(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(40960,0,32768));
        area.include(h.absolutePos(new BlockPos(-4,0,-2)).offset(area.offset),
                h.absolutePos(new BlockPos(47,0,30)).offset(area.offset));
        area.whenReady(h,()->exerciseMilitaryCity(h,area));
    }

    private static void exerciseMilitaryCity(GameTestHelper h,IsolatedGameTestArea area){
        var f=fixture(h,20,area.offset);
        clearTestHostiles(f);
        var neighbors=f.l.getEntitiesOfClass(Villager.class,f.v.getBoundingBox().inflate(100),
            villager->villager!=f.v&&!villager.isNoAi()&&Military.isSoldier(villager));
        neighbors.forEach(villager->villager.setNoAi(true));
        var floor=f.p.below();
        for(var point:BlockPos.betweenClosed(floor.offset(-12,0,-10),floor.offset(38,0,21)))
            f.l.setBlock(point,Blocks.STONE.defaultBlockState(),3);
        var city=ResidenceData.get(f.l);
        var patrolPos=f.p.south(14);
        var patrol=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        patrol.setAge(0);
        patrol.setNoAi(true);
        patrol.setPos(Vec3.atBottomCenterOf(patrolPos.above()));
        f.l.addFreshEntity(patrol);
        check("ok".equals(city.link(f.l,f.home,patrol)),"Patrol residence");
        f.l.setBlock(patrolPos,WorkModule.MILITARY.get().defaultBlockState(),3);
        var patrolStation=((WorkBlockEntity)f.l.getBlockEntity(patrolPos)).station();
        patrolStation.setItem(31,new ItemStack(Items.EMERALD,30));
        f.player.setPos(patrol.position());
        var patrolContract=Employment.hire(f.player,patrolStation,patrol.getUUID(),Profession.SOLDIER);
        check("ok".equals(patrolContract),"Patrol hire: "+patrolContract);
        patrolStation.military.putString("mode","FREE");
        mode(f,Military.Mode.GUARD);
        var farmer=net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        farmer.setAge(0);
        farmer.setNoAi(true);
        var farmPos=f.p.offset(10,-1,14);
        farmer.setPos(Vec3.atBottomCenterOf(farmPos.above()));
        f.l.addFreshEntity(farmer);
        check("ok".equals(city.link(f.l,f.home,farmer)),"Farmer residence");
        f.l.setBlock(farmPos,WorkModule.INDUSTRIAL.get().defaultBlockState(),3);
        var farm=((WorkBlockEntity)f.l.getBlockEntity(farmPos)).station();
        farm.setItem(31,new ItemStack(Items.EMERALD,32));
        f.player.setPos(farmer.position());
        var farmContract=Employment.hire(f.player,farm,farmer.getUUID(),Profession.FARMER);
        check("ok".equals(farmContract),"Farmer hire: "+farmContract);
        // Keep the farmer's own logistics from consuming the protected test item.
        for(int slot=0;slot<27;slot++)farm.setItem(slot,new ItemStack(Items.DIRT,64));
        var guardChest=f.p.offset(2,0,-2);
        var patrolChest=patrolPos.offset(3,0,-2);
        var ender=patrolPos.east(2);
        f.l.setBlock(guardChest,Blocks.BARREL.defaultBlockState(),3);
        f.l.setBlock(patrolChest,Blocks.BARREL.defaultBlockState(),3);
        f.l.setBlock(ender,Blocks.ENDER_CHEST.defaultBlockState(),3);
        var guardBarrel=(net.minecraft.world.level.block.entity.BarrelBlockEntity)f.l.getBlockEntity(guardChest);
        var patrolBarrel=(net.minecraft.world.level.block.entity.BarrelBlockEntity)f.l.getBlockEntity(patrolChest);
        for(var station:List.of(f.s,patrolStation)){
            station.equipment.setItem(0,new ItemStack(Items.CROSSBOW));
            station.equipment.setItem(2,new ItemStack(Items.IRON_HELMET));
            station.equipment.setItem(3,new ItemStack(Items.IRON_CHESTPLATE));
            station.equipment.setItem(4,new ItemStack(Items.IRON_LEGGINGS));
            station.equipment.setItem(5,new ItemStack(Items.IRON_BOOTS));
            station.setItem(0,new ItemStack(Items.ARROW,16));
        }
        var front=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,5);
        var rear=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,-3);
        var creeper=mob(f,net.minecraft.world.entity.EntityType.CREEPER,2);
        front.setTarget(f.v);
        rear.setTarget(f.v);
        check(Military.authorized(f.l,f.s,f.v,creeper),"The city guard's crossbow could not target a nearby Creeper");
        Military.select(f.s,net.minecraft.world.entity.EntityType.CREEPER,false);
        check(Military.target(f.l,f.s,f.v)==rear&&!Military.authorized(f.l,f.s,f.v,creeper),
            "The city guard ignored its explicit Creeper exclusion or ranked the two attackers incorrectly");
        var residential=f.home.north();
        f.l.setBlock(residential,Blocks.STONE.defaultBlockState(),3);
        var protectedHouse=cityLoot(f.l,residential.above(),Items.QUARTZ,2);
        var nonFarmResource=cityLoot(f.l,farmPos.east().above(),Items.LAPIS_LAZULI,3);
        var farmResource=cityLoot(f.l,farmPos.east(2).above(),Items.WHEAT,2);
        var guardLoot=cityLoot(f.l,f.p.east(10),Items.COBBLESTONE,4);
        var patrolLoot=cityLoot(f.l,patrolPos.offset(29,0,4),Items.IRON_NUGGET,5);
        recordMobDrops(f.v, guardLoot, protectedHouse, nonFarmResource, farmResource);
        recordMobDrops(patrol, patrolLoot);
        front.discard();
        rear.discard();
        creeper.discard();
        f.v.setNoAi(false);
        h.startSequence().thenIdle(220).thenExecute(()->{
                check(guardLoot.isAlive() && guardBarrel.isEmpty() && f.s.countItem(Items.COBBLESTONE)==0
                        && f.v.distanceToSqr(Vec3.atBottomCenterOf(f.p.above()))<.0025,
                        "Guard Archer collected a drop or left its post: "+f.v.position());
                patrol.setNoAi(false);
            })
            .thenWaitUntil(()->check(!patrolLoot.isAlive()&&patrolBarrel.isEmpty()&&patrolStation.countItem(Items.IRON_NUGGET)==5,
                "City patrol did not collect at 29 blocks and retain stock: "+patrol.position()+" path="+patrol.getNavigation().getTargetPos()))
            .thenWaitUntil(()->check(!nonFarmResource.isAlive(),"Military pickup did not reach the overlapping farm"))
            .thenWaitUntil(()->check(patrol.getNavigation().getTargetPos()!=null
                &&patrol.getNavigation().getTargetPos().distSqr(patrolChest)>4,"City patrol did not resume"))
            .thenExecute(()->{
                check(protectedHouse.isAlive() && !nonFarmResource.isAlive() && farmResource.isAlive(),
                    "Military pickup must defer only eligible resources inside the active farm");
                check(br.com.kraftcity.logistics.DiscardChests.automaticMilitaryDestinations(f.l,patrolStation).equals(List.of(patrolChest)),
                    "The unbound Ender chest became a candidate");
                f.v.discard();
                patrol.discard();
                farmer.discard();
                neighbors.forEach(villager->villager.setNoAi(false));
                area.release();
            }).thenSucceed();
    }

    private static void recordMobDrops(Villager soldier, net.minecraft.world.entity.item.ItemEntity... items) {
        var zombie = net.minecraft.world.entity.EntityType.ZOMBIE.create(soldier.level(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        zombie.setPos(soldier.position());
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.living.LivingDropsEvent(zombie, soldier.damageSources().mobAttack(soldier), List.of(items), false));
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/military_drop_origin")
    public static void soldier_uses_forge_mob_drop_provenance_even_for_an_unexpected_stack(GameTestHelper h) {
        // Keep a provenance check independent of military activity in previous batches.
        var area=new IsolatedGameTestArea(h,new BlockPos(24576,0,-16384));
        area.whenReady(h,()->{
            try {
                var f=fixture(h,2,area.offset);
                clearTestHostiles(f);
                var point=f.v.blockPosition();
                var unknown=cityLoot(f.l,point,Items.DIAMOND,1);
                var verified=cityLoot(f.l,point.east(),Items.DIAMOND,2);
                br.com.kraftcity.persistence.ItemMetadata.update(verified.getItem(), data -> data.putString("fixture", "custom loot"));
                recordMobDrops(f.v,verified);
                Military.tick(f.l,f.s,f.v);
                var metadata=br.com.kraftcity.persistence.ItemMetadata.copyOrEmpty(f.s.getItem(0));
                check(unknown.isAlive()&&!verified.isAlive()&&f.s.countItem(Items.DIAMOND)==2
                        &&metadata!=null&&metadata.getStringOr("fixture", "").equals("custom loot"),
                        "provenance or metadata lost: unknown="+unknown.isAlive()+", verified="+verified.isAlive()
                                +", inventory="+f.s.getItem(0)+", military="+f.s.military);
            } finally {
                area.release();
            }
            h.succeed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=180,environment="residenciasaldeoes:batch/military_vanilla_mob_drop")
    public static void soldier_collects_ground_drops_from_its_actual_mob_kill(GameTestHelper h) {
        var area=new IsolatedGameTestArea(h,new BlockPos(40960,0,24576));
        area.whenReady(h,()->exerciseSoldierMobLoot(h,area));
    }

    private static void exerciseSoldierMobLoot(GameTestHelper h,IsolatedGameTestArea area){
        var f = fixture(h,2,area.offset);
        clearTestHostiles(f);
        var cow = mob(f, net.minecraft.world.entity.EntityType.COW, 2);
        cow.setPos(Vec3.atBottomCenterOf(f.p.east(3)));
        f.v.setPos(Vec3.atBottomCenterOf(f.p.east()));
        f.v.setNoAi(false);
        cow.setHealth(1);
        Military.select(f.s, net.minecraft.world.entity.EntityType.COW, true);
        check(cow.hurtServer((net.minecraft.server.level.ServerLevel) cow.level(), f.v.damageSources().mobAttack(f.v), 8), "soldier did not deal the killing blow");
        h.startSequence().thenWaitUntil(() -> {
            var drops = f.l.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, f.v.getBoundingBox().inflate(12));
            check(f.s.countItem(Items.BEEF) > 0, "waiting for actual cow loot at " + f.v.position()
                    + "; cow alive=" + cow.isAlive() + "; loot rule=" + f.l.getGameRules().get(GameRules.MOB_DROPS)
                    + "; items=" + drops.stream().map(item -> item.getItem() + "@" + item.position()
                    + " delayed=" + item.hasPickUpDelay() + " data=" + item.getPersistentData()).toList());
        }).thenExecute(()->{f.v.setNoAi(true);area.release();}).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/military_public_drops")
    public static void soldier_collects_common_loot_and_player_tosses(GameTestHelper h) {
        var f=fixture(h);
        clearTestHostiles(f);
        var where=f.v.blockPosition();
        var common=cityLoot(f.l,where,Items.ROTTEN_FLESH,3);
        var personal=cityLoot(f.l,where,Items.BONE,2);
        var equipment=cityLoot(f.l,where,Items.IRON_SWORD,1);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(
                new net.neoforged.neoforge.event.entity.item.ItemTossEvent(personal,f.player));
        Military.tick(f.l,f.s,f.v);
        Military.tick(f.l,f.s,f.v);
        check(!common.isAlive()&&f.s.countItem(Items.ROTTEN_FLESH)==3,"ordinary military loot stayed on the ground");
        check(!personal.isAlive()&&f.s.countItem(Items.BONE)==2&&equipment.isAlive(),"player-tossed bones were skipped or an unclassified sword was taken");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=200,environment="residenciasaldeoes:batch/military_third_party_hostile_loot")
    public static void patrol_walks_to_verified_equipment_from_a_hostile_mob(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(40960,0,28672));
        area.whenReady(h,()->{
            var f=fixture(h,20,area.offset);
            clearTestHostiles(f);
            var origin=f.p.east();
            var destination=f.p.east(4);
            for(var cell:BlockPos.betweenClosed(origin.north(),destination.south().above(2)))
                f.l.setBlockAndUpdate(cell,Blocks.AIR.defaultBlockState());
            mode(f,Military.Mode.FREE);
            // Keep weapon provisioning from equipping the drop immediately after collection.
            f.s.equipment.setItem(0,new ItemStack(Items.STONE_SWORD));
            f.v.setPos(Vec3.atBottomCenterOf(origin));
            var drop=cityLoot(f.l,destination,Items.IRON_SWORD,1);
            drop.getItem().setDamageValue(123);
            var skeleton=net.minecraft.world.entity.EntityType.SKELETON.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            skeleton.setPos(Vec3.atBottomCenterOf(destination));
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.living.LivingDropsEvent(skeleton, net.neoforged.neoforge.server.ServerLifecycleHooks.getCurrentServer().overworld().damageSources().onFire(), List.of(drop), false));
            f.v.setNoAi(false);
            h.succeedWhen(()->{
                check(!drop.isAlive()&&f.s.countItem(Items.IRON_SWORD)==1,"waiting for legitimate equipment from a hostile mob: soldier="
                    +f.v.position()+" item="+drop.position()+" alive="+drop.isAlive()+" stock="+f.s.countItem(Items.IRON_SWORD));
                check(f.s.getItem(0).getDamageValue()==123&&f.v.distanceToSqr(Vec3.atBottomCenterOf(origin))>4,
                        "equipment metadata lost or pickup was remote");
                f.v.discard();
                area.release();
            });
        });
    }

    private static net.minecraft.world.entity.item.ItemEntity cityLoot(ServerLevel level,BlockPos pos,Item item,int count){
        var center=Vec3.atBottomCenterOf(pos);
        var loot=new net.minecraft.world.entity.item.ItemEntity(level,center.x,center.y+.05,center.z,new ItemStack(item,count));
        loot.setDeltaMovement(Vec3.ZERO);
        level.addFreshEntity(loot);
        return loot;
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/military_blacklist_brightness")
    public static void selected_registry_mobs_follow_the_same_attack_permission_in_daylight(GameTestHelper h){
        var f=fixture(h,20);
        clearTestHostiles(f);
        var selected=List.of(net.minecraft.world.entity.EntityType.ZOMBIE,net.minecraft.world.entity.EntityType.SKELETON,net.minecraft.world.entity.EntityType.PILLAGER,
            net.minecraft.world.entity.EntityType.SPIDER,net.minecraft.world.entity.EntityType.ENDERMAN,net.minecraft.world.entity.EntityType.CREEPER,net.minecraft.world.entity.EntityType.WOLF,net.minecraft.world.entity.EntityType.COW);
        for(var type:selected){
            var candidate=mob(f,type,2);
            if(type==net.minecraft.world.entity.EntityType.CREEPER)f.s.equipment.setItem(0,new ItemStack(Items.BOW));
            Military.select(f.s,type,true);
            check(Military.selected(f.s,type)&&Military.authorized(f.l,f.s,f.v,candidate),
                "Selected registry mob denied "+type.getDescriptionId());
            Military.select(f.s,type,false);
            check(!Military.authorized(f.l,f.s,f.v,candidate),"Excluded registry mob acquired "+type.getDescriptionId());
            candidate.discard();
        }
        check(!Military.selected(f.s,net.minecraft.world.entity.EntityType.CREEPER),"Unselected Creeper stayed authorized");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=180,environment="residenciasaldeoes:batch/military_remote_defense")
    public static void patrol_acquires_loaded_threats_far_from_the_soldier(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(49152,0,24576));
        var center=h.absolutePos(new BlockPos(8,20,8)).offset(area.offset);
        for(int offset=-32;offset<=64;offset+=16)area.include(center.east(offset));
        area.whenReady(h,()->exerciseLoadedRemoteThreats(h,area));
    }

    private static void exerciseLoadedRemoteThreats(GameTestHelper h,IsolatedGameTestArea area){
        var f=fixture(h,20,area.offset);
        clearTestHostiles(f);
        for(var point:BlockPos.betweenClosed(f.p.offset(-20,0,-4),f.p.offset(53,0,4)))
            if(!point.equals(f.p))f.l.setBlock(point,Blocks.STONE.defaultBlockState(),3);
        var resident=mob(f,net.minecraft.world.entity.EntityType.VILLAGER,35);
        check("ok".equals(ResidenceData.get(f.l).link(f.l,f.home,resident)),"Remote resident");
        var zombie=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,44);
        for(var defenseMode:List.of(Military.Mode.FREE,Military.Mode.GUARD))for(int distance:new int[]{5,20,35,45,50}){
            mode(f,defenseMode);
            f.v.setPos(Vec3.atBottomCenterOf(f.p.east(44-distance).above()));
            f.v.setOnGround(true);
            check(Military.target(f.l,f.s,f.v)==zombie,"Missing reachable remote enemy in "+defenseMode+" at "+distance);
        }
        f.v.setPos(Vec3.atBottomCenterOf(f.p.above()));
        zombie.setPos(Vec3.atBottomCenterOf(f.p.east(45).above()));
        check(Military.authorized(f.l,f.s,f.v,zombie),"Resident radius must include ten blocks");
        zombie.setPos(Vec3.atBottomCenterOf(f.p.east(46).above()));
        check(!Military.authorized(f.l,f.s,f.v,zombie),"Resident radius included eleven blocks");
        resident.discard();
        var home=f.p.east(30);
        f.l.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState(),3);
        ((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)f.l.getBlockEntity(home)).setDimensions(11, 11);
        for(int distance:new int[]{4,5,6}){
            zombie.setPos(f.p.getX()+36+distance,f.p.getY()+1,f.p.getZ()+.5);
            check(Military.authorized(f.l,f.s,f.v,zombie)==(distance<=5),"Protection from the physical edge at "+distance);
        }
        zombie.discard();
        f.v.discard();
        area.release();
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=1200,environment="residenciasaldeoes:batch/military_distant_modes")
    public static void distant_follow_and_guard_use_physical_paths_after_switching(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,BlockPos.ZERO);
        area.include(h.absolutePos(new BlockPos(0,0,0)),h.absolutePos(new BlockPos(62,0,16)));
        area.whenReady(h,()->exerciseDistantFollowAndGuard(h));
    }

    private static void exerciseDistantFollowAndGuard(GameTestHelper h){
        var f=fixture(h,20);
        clearTestHostiles(f);
        for(var point:BlockPos.betweenClosed(f.p.offset(-2,0,-5),f.p.offset(50,0,5)))
            if(!point.equals(f.p))f.l.setBlock(point,Blocks.STONE.defaultBlockState(),3);
        for(var point:BlockPos.betweenClosed(f.p.offset(20,1,-2),f.p.offset(20,3,2)))
            f.l.setBlock(point,Blocks.STONE.defaultBlockState(),3);
        f.player.setPos(Vec3.atBottomCenterOf(f.p.east(48).above()));
        f.l.addNewPlayer(f.player);
        f.v.setNoAi(false);
        mode(f,Military.Mode.FOLLOW);
        Military.clearTask(f.v,f.s);
        h.startSequence().thenWaitUntil(()->check(f.v.getX()>f.p.getX()+8,"Distant follow never started"))
            .thenWaitUntil(()->check(f.v.distanceToSqr(f.player)<=49,"Follow stalled before the seven-block radius"))
            .thenExecute(()->{
                mode(f,Military.Mode.FREE);Military.clearTask(f.v,f.s);
                mode(f,Military.Mode.GUARD);Military.clearTask(f.v,f.s);
            }).thenWaitUntil(()->check(f.v.position().distanceToSqr(Vec3.atBottomCenterOf(f.p.above()))<1e-8,
                "Distant guard never returned: "+f.v.position()+" / "+f.v.getNavigation().getTargetPos()))
            .thenExecute(()->{f.l.removePlayerImmediately(f.player,Entity.RemovalReason.DISCARDED);f.v.discard();})
            .thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=210,environment="residenciasaldeoes:batch/military_guard_dawn")
    public static void guard_leaves_the_bed_at_dawn_and_runs_back_to_the_same_post(GameTestHelper h){
        var f=fixture(h,22);
        clearTestHostiles(f);
        for(var cell:BlockPos.betweenClosed(f.home.offset(-3,0,-3),f.p.offset(3,0,3)))
            if(!cell.equals(f.home)&&!cell.equals(f.p))f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
        var bed=f.home.east(2).above();
        var head=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING,Direction.EAST);
        f.l.setBlockAndUpdate(bed.west(),head);
        f.l.setBlockAndUpdate(bed,head.setValue(BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.HEAD));
        mode(f,Military.Mode.GUARD);
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 14000);
        f.v.startSleeping(bed);
        f.v.setNoAi(false);
        h.startSequence().thenIdle(5).thenExecute(()->{
            check(f.v.isSleeping(),"guard was not in bed before dawn");
            br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 23000);
        }).thenWaitUntil(()->{
            check(!f.v.isSleeping()&&f.s.military.getBooleanOr("guard_order", false)&&f.v.getMoveControl().getSpeedModifier()>=.75,
                "guard did not start a running route after getting up");
        }).thenWaitUntil(()->check(f.v.distanceToSqr(Vec3.atBottomCenterOf(f.p.above()))<.01,
            "daylight guard did not reach its saved post")).thenExecute(f.v::discard).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=520,environment="residenciasaldeoes:batch/kc178_guard_sunset")
    public static void daytime_guard_leaves_at_sunset_sleeps_and_returns_without_losing_mode(GameTestHelper h){
        exerciseGuardShift(h,Military.Shift.DAY,11990,12000,22999);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=550,environment="residenciasaldeoes:batch/military_guard_daytime_sleep")
    public static void night_guard_stays_asleep_during_daylight_and_leaves_at_shift_start(GameTestHelper h){
        exerciseGuardShift(h,Military.Shift.NIGHT,22990,23000,11999);
    }

    private static void exerciseGuardShift(GameTestHelper h,Military.Shift shift,long dutyEnd,
                                          long restStart,long nextDuty){
        var f=fixture(h,22);
        clearTestHostiles(f);
        for(var cell:BlockPos.betweenClosed(f.home.offset(-3,0,-3),f.p.offset(3,0,3)))
            if(!cell.equals(f.home)&&!cell.equals(f.p))f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
        var bed=f.home.east(2).above();
        var head=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING,Direction.EAST);
        f.l.setBlockAndUpdate(bed.west(),head);
        f.l.setBlockAndUpdate(bed,head.setValue(BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.HEAD));
        mode(f,Military.Mode.GUARD);
        f.s.military.putString("shift",shift.name());
        f.v.setPos(Vec3.atBottomCenterOf(f.p.above()));
        br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, dutyEnd);
        f.v.setNoAi(false);
        check(Military.onDuty(f.l,f.s),"Guard ended before shift change");
        h.startSequence().thenWaitUntil(()->{
            check(f.l.getDayTime()>=restStart&&!Military.onDuty(f.l,f.s),"Guard did not go off duty");
            check(f.v.distanceToSqr(Vec3.atBottomCenterOf(f.p.above()))>1,"Guard remained at the station "
                    +f.v.position()+" grounded="+f.v.onGround()+" target="+f.v.getNavigation().getTargetPos()
                    +" path="+f.v.getNavigation().getPath()+" state="+f.v.getPersistentData()+" station="+f.s.military);
        }).thenExecute(()->{
            check(!f.v.isSleeping(),"Guard slept during the shift transition");
            br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, shift==Military.Shift.NIGHT?25000:13000);
        }).thenWaitUntil(()->check(f.v.isSleeping(),"Guard never reached a residential bed: "+f.v.position()))
            .thenIdle(25)
            .thenExecute(()->{
                check(f.v.isSleeping()&&Military.mode(f.s)==Military.Mode.GUARD,"Guard lost sleep or assignment before the shift");
                br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, nextDuty);
            }).thenWaitUntil(()->check(!f.v.isSleeping()&&f.v.distanceToSqr(Vec3.atBottomCenterOf(f.p.above()))<.01,
                    "Guard did not wake and return to the saved post"))
            .thenExecute(f.v::discard).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=420,environment="residenciasaldeoes:batch/military_guard_rainy_dawn")
    public static void guard_leaves_a_rain_closed_residence_and_reaches_post_on_two_shifts(GameTestHelper h) {
        exerciseGuardDoorTransitions(h, false);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=500,environment="residenciasaldeoes:batch/integral_guard_rest_shift_switch")
    public static void integral_archer_wakes_after_either_rest_shift_and_returns_to_guard(GameTestHelper h) {
        exerciseGuardDoorTransitions(h, true);
    }

    private static void exerciseGuardDoorTransitions(GameTestHelper h, boolean integralArcher) {
        var f=fixture(h,24);
        clearTestHostiles(f);
        for(var cell:BlockPos.betweenClosed(f.home.offset(-2,0,-2),f.p.offset(3,0,3)))
            if(!cell.equals(f.home)&&!cell.equals(f.p))f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
        var bed=f.home.east().south(2).above();
        var head=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING,Direction.WEST);
        f.l.setBlockAndUpdate(bed.east(),head);
        f.l.setBlockAndUpdate(bed,head.setValue(BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.HEAD));
        var door=f.home.east(3).south().above();
        for(var cell:BlockPos.betweenClosed(f.home.offset(-1,1,-1),f.home.offset(3,3,3))){
            if(cell.getX()!=f.home.getX()-1&&cell.getX()!=f.home.getX()+3
                    &&cell.getZ()!=f.home.getZ()-1&&cell.getZ()!=f.home.getZ()+3&&cell.getY()!=f.home.getY()+3)continue;
            if(!cell.equals(door)&&!cell.equals(door.above()))f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
        }
        var closed=Blocks.OAK_DOOR.defaultBlockState().setValue(net.minecraft.world.level.block.DoorBlock.FACING,Direction.EAST);
        f.l.setBlockAndUpdate(door,closed);
        f.l.setBlockAndUpdate(door.above(),closed.setValue(net.minecraft.world.level.block.DoorBlock.HALF,
            net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER));
        f.l.setWeatherParameters(0,12000,true,false);
        mode(f,Military.Mode.GUARD);
        if (integralArcher) {
            f.s.equipment.setItem(0,new ItemStack(Items.BOW));
            f.s.setItem(0,new ItemStack(Items.ARROW,12));
        }
        f.v.setNoAi(false);
        var sequence=h.startSequence();
        for(int day=0;day<2;day++){
            long start=24000L*day;
            boolean daytimeRest = integralArcher && day == 1;
            sequence.thenExecute(()->{
                if (integralArcher) f.s.military.putString("shift", daytimeRest ? "NIGHT" : "DAY");
                br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, start+(daytimeRest ? 1000 : 14000));
                f.v.startSleeping(bed);
            }).thenIdle(5).thenExecute(()->{
                check(f.v.isSleeping(),"Guard was awake before dawn");
                if (integralArcher) {
                    check(!Military.onDuty(f.l, f.s), "The old shift did not enter rest");
                    f.s.military.putString("shift", "INTEGRAL");
                } else br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, start+22999);
            }).thenWaitUntil(()->check(!f.v.isSleeping()&&f.v.getX()>door.getX()+1,
                "Guard did not cross the closed residential door: position="+f.v.position()+" path="+f.v.getNavigation().getTargetPos()))
              .thenWaitUntil(()->check(f.v.distanceToSqr(Vec3.atBottomCenterOf(f.p.above()))<.01,
                "Guard did not reach the post after crossing the door"));
            if (integralArcher) sequence.thenExecute(() ->
                check(Military.mode(f.s) == Military.Mode.GUARD && Military.shift(f.s) == Military.Shift.INTEGRAL
                    && f.v.getUUID().equals(f.s.worker), "Archer lost the saved order or worker identity"));
        }
        sequence.thenExecute(()->{f.l.setWeatherParameters(10000,0,false,false);f.v.discard();}).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=400,environment="residenciasaldeoes:batch/military_guard_far_side_gate")
    public static void guard_leaves_the_bed_through_the_far_side_gate_and_returns_to_post(GameTestHelper h){
        var level=h.getLevel();
        var offset=new BlockPos(4096,0,24576);
        var home=h.absolutePos(new BlockPos(20,22,20)).offset(offset);
        var post=home.offset(-16,0,-20);
        // The fenced yard extends beyond the template and can overlap neighbouring fixtures.
        var yard=new IsolatedGameTestArea(h,offset);
        var minChunk=new net.minecraft.world.level.ChunkPos(home.offset(-20,0,-23));
        var maxChunk=new net.minecraft.world.level.ChunkPos(home.offset(9,0,10));
        for(int x=minChunk.x;x<=maxChunk.x;x++)
            for(int z=minChunk.z;z<=maxChunk.z;z++)
                yard.include(new net.minecraft.world.level.ChunkPos(x,z).getWorldPosition());
        yard.whenReady(h,()->{
            br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 14000);
            level.setWeatherParameters(10000,0,false,false);
            for(var cell:BlockPos.betweenClosed(home.offset(-20,0,-23),home.offset(9,0,10)))
                level.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
            ((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)level.getBlockEntity(home)).setDimensions(11, 11);
            for(var cell:BlockPos.betweenClosed(home.offset(-6,1,-6),home.offset(6,1,6))){
                if(Math.max(Math.abs(cell.getX()-home.getX()),Math.abs(cell.getZ()-home.getZ()))!=6)continue;
                level.setBlockAndUpdate(cell,Blocks.OAK_FENCE.defaultBlockState());
                level.setBlockAndUpdate(cell.above(),Blocks.OAK_FENCE.defaultBlockState());
            }
            var gate=home.offset(-4,1,6);
            level.removeBlock(gate.above(),false);
            level.setBlockAndUpdate(gate,Blocks.OAK_FENCE_GATE.defaultBlockState()
                .setValue(net.minecraft.world.level.block.FenceGateBlock.FACING,Direction.SOUTH));
            var bed=home.offset(-3,1,-5);
            var head=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING,Direction.NORTH);
            for(int x=-5;x<=5;x+=2){
                var at=home.offset(x,1,-5);
                level.setBlockAndUpdate(at.south(),head);
                level.setBlockAndUpdate(at,head.setValue(BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.HEAD));
            }
            level.setBlockAndUpdate(post,WorkModule.MILITARY.get().defaultBlockState());
            var station=((WorkBlockEntity)level.getBlockEntity(post)).station();
            var soldier=IsolatedGameTestArea.spawnVillager(h,new BlockPos(4,23,0),offset);
            soldier.setAge(0);
            soldier.setNoAi(true);
            check("ok".equals(ResidenceData.get(level).link(level,home,soldier)),"Fenced-yard residence");
            var player=WorkerActor.get(level,new GameProfile(UUID.randomUUID(),"MilitaryGateTest"));
            player.setPos(soldier.position());
            station.setItem(31,new ItemStack(Items.EMERALD,30));
            check("ok".equals(Employment.hire(player,station,soldier.getUUID(),Profession.SOLDIER)),"Fenced-yard contract");
            station.military.putString("mode",Military.Mode.GUARD.name());
            soldier.startSleeping(bed);
            soldier.setNoAi(false);
            boolean[] usedGate={false};
            for(int tick=4;tick<390;tick+=3)h.runAtTickTime(tick,()->{
                if(soldier.distanceToSqr(Vec3.atCenterOf(gate))<2&&level.getBlockState(gate)
                        .getValue(net.minecraft.world.level.block.FenceGateBlock.OPEN))usedGate[0]=true;
            });
            h.startSequence().thenIdle(6).thenExecute(()->{
                check(soldier.isSleeping(),"Fenced-yard guard did not start asleep");
                br.com.kraftcity.test.ForgeFixtures.setDayTime(level, 23000);
            }).thenWaitUntil(()->check(usedGate[0]&&soldier.getZ()>=gate.getZ()+1,"Guard did not cross the far-side gate: "
                +soldier.position()+", sleeping="+soldier.isSleeping()+", day="+level.getDayTime()
                +", path="+soldier.getNavigation().getTargetPos()+", entityTicks="+soldier.tickCount))
              .thenWaitUntil(()->check(soldier.distanceToSqr(Vec3.atBottomCenterOf(post.above()))<.01,
                  "Guard did not reach the post beyond the opposite fence: "+soldier.position()))
              .thenExecute(()->{soldier.discard();yard.release();}).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/military_combat_look")
    public static void head_tracks_elevated_and_lower_targets_with_each_weapon(GameTestHelper h){
        var f=fixture(h,20);
        var target=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,5);
        var aim=target.position();
        f.s.setItem(0,new ItemStack(Items.ARROW,16));
        for(var weapon:List.of(Items.IRON_SWORD,Items.BOW,Items.CROSSBOW)){
            f.s.equipment.setItem(0,new ItemStack(weapon));
            Military.bind(f.s,f.v);
            target.setPos(aim.add(0,3,0));
            for(int tick=0;tick<7;tick++)Military.combat(f.l,f.s,f.v,target);
            check(Math.abs(net.minecraft.util.Mth.wrapDegrees(f.v.getYHeadRot()+90))<1&&f.v.getXRot()<-12,
                "Head missed elevated target with "+weapon);
            target.setPos(f.v.getX(),f.v.getY()-3,f.v.getZ()+5);
            for(int tick=0;tick<7;tick++)Military.combat(f.l,f.s,f.v,target);
            check(Math.abs(net.minecraft.util.Mth.wrapDegrees(f.v.getYHeadRot()))<1&&f.v.getXRot()>20,
                "Head missed new lower target with "+weapon);
        }
        target.discard();
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=160,environment="residenciasaldeoes:batch/military_projectile_gateway")
    public static void projectile_insertion_enforces_bow_tick_for_all_shot_callers(GameTestHelper h){
        var f=fixture(h,20);
        f.s.equipment.setItem(0,new ItemStack(Items.BOW));
        Military.bind(f.s,f.v);
        long first=f.l.getGameTime();
        var original=new Arrow(f.l,f.v,new ItemStack(Items.ARROW),null);
        check(f.l.addFreshEntity(original)&&original.getPersistentData().getLongOr("KCSoldierBowTick", Long.MIN_VALUE)==first,
            "First projectile did not record its server tick");
        check(!f.l.addFreshEntity(new Arrow(f.l,f.v,new ItemStack(Items.ARROW),null)),"Second producer bypassed the same-tick gate");
        var other=mob(f,net.minecraft.world.entity.EntityType.VILLAGER,3);
        other.setAge(0);
        check("ok".equals(ResidenceData.get(f.l).link(f.l,f.home,other)),"Second archer residence");
        var post=f.p.east(3);
        f.l.setBlock(post,WorkModule.MILITARY.get().defaultBlockState(),3);
        var secondStation=((WorkBlockEntity)f.l.getBlockEntity(post)).station();
        secondStation.setItem(31,new ItemStack(Items.EMERALD,30));
        check("ok".equals(Employment.hire(f.player,secondStation,other.getUUID(),Profession.SOLDIER)),"Second archer hire");
        secondStation.equipment.setItem(0,new ItemStack(Items.BOW));
        Military.bind(secondStation,other);
        var simultaneous=new Arrow(f.l,other,new ItemStack(Items.ARROW),null);
        check(f.l.addFreshEntity(simultaneous)&&simultaneous.getPersistentData().getLongOr("KCSoldierBowTick", Long.MIN_VALUE)==first
            &&!f.l.addFreshEntity(new Arrow(f.l,other,new ItemStack(Items.ARROW),null)),"Cooldown was shared across archers or bypassed on the second post");
        var bolt = new Arrow(f.l, f.v, new ItemStack(Items.ARROW), new ItemStack(Items.CROSSBOW));
        check(f.l.addFreshEntity(bolt),"Crossbow inherited the bow cooldown");
        Military.clearTask(f.v,f.s);
        h.runAfterDelay(59,()->check(!f.l.addFreshEntity(new Arrow(f.l,f.v,new ItemStack(Items.ARROW),null)),"Arrow entered before 60 ticks"));
        h.runAfterDelay(60,()->{
            var next=new Arrow(f.l,f.v,new ItemStack(Items.ARROW),null);
            check(f.l.addFreshEntity(next)&&next.getPersistentData().getLongOr("KCSoldierBowTick", Long.MIN_VALUE)-first==60,
                "Second projectile timestamp violated the server interval");
            System.out.println("KRAFTCITY_BOW_SERVER_TICKS "+first+" "+next.getPersistentData().getLongOr("KCSoldierBowTick", Long.MIN_VALUE));
            h.succeed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=100,environment="residenciasaldeoes:batch/military_projectile_migration")
    public static void saved_bow_deadline_uses_the_new_interval_from_the_original_shot(GameTestHelper h){
        var f=fixture(h);
        f.s.equipment.setItem(0,new ItemStack(Items.BOW));
        Military.bind(f.s,f.v);
        long shot=f.l.getGameTime();
        f.v.getPersistentData().putLong("KraftCityBowReadyAt",shot+120);
        f.s.military.putLong("bowReadyAt",shot+120);
        f.s.military.store("bowWorker", net.minecraft.core.UUIDUtil.CODEC,f.v.getUUID());
        check(!f.l.addFreshEntity(new Arrow(f.l,f.v,new ItemStack(Items.ARROW),null)),"Loading reset the cooldown after the last shot");
        h.runAfterDelay(59,()->check(!f.l.addFreshEntity(new Arrow(f.l,f.v,new ItemStack(Items.ARROW),null)),"Legacy archer fired before 60 ticks"));
        h.runAfterDelay(60,()->{
            var next=new Arrow(f.l,f.v,new ItemStack(Items.ARROW),null);
            check(f.l.addFreshEntity(next)&&next.getPersistentData().getLongOr("KCSoldierBowTick", Long.MIN_VALUE)==shot+60,
                    "Legacy archer retained the old interval");
            h.succeed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/military_hidden_detection")
    public static void patrol_detects_a_territorial_threat_before_sight_or_route(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(24576,0,24576));
        var post=h.absolutePos(new BlockPos(8,20,8)).offset(area.offset);
        area.include(post.east(39));
        area.include(post.east(42));
        area.whenReady(h,()->verifyTerritorialDetection(h,area));
    }

    private static void verifyTerritorialDetection(GameTestHelper h,IsolatedGameTestArea area){
        var f=fixture(h,20,area.offset);
        clearTestHostiles(f);
        var home=f.p.east(30);
        f.l.setBlock(home,ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState(),3);
        ((br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity)f.l.getBlockEntity(home)).setDimensions(11, 11);
        var zombie=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,39);
        for(var pos:BlockPos.betweenClosed(f.p.offset(4,0,-5),f.p.offset(6,5,5)))
            f.l.setBlock(pos,Blocks.STONE.defaultBlockState(),3);
        check(!f.v.hasLineOfSight(zombie),"Wall fixture did not block sight");
        for(var defenseMode:List.of(Military.Mode.FREE,Military.Mode.GUARD)){
            mode(f,defenseMode);
            check(Military.target(f.l,f.s,f.v)==zombie,"Unseen territorial mob skipped in "+defenseMode);
        }
        f.s.equipment.setItem(0,new ItemStack(Items.BOW));
        f.s.setItem(0,new ItemStack(Items.ARROW,8));
        Military.bind(f.s,f.v);
        f.s.military.putLong("drawAt",f.l.getGameTime()-30);
        Military.combat(f.l,f.s,f.v,zombie);
        check(f.s.getItem(0).getCount()==8,"The detected enemy was shot through a wall");
        zombie.setPos(f.p.getX()+42,f.p.getY()+1,f.p.getZ()+.5);
        check(Military.target(f.l,f.s,f.v)!=zombie,"Territorial detection exceeded the five-block border");
        zombie.discard();
        area.release();
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/military_reverse_input")
    public static void ranged_retreat_converts_navigation_to_reverse_input_without_turning_away(GameTestHelper h){
        var f=fixture(h,20);
        clearTestHostiles(f);
        for(var pos:BlockPos.betweenClosed(f.p.offset(-7,0,-7),f.p.offset(7,0,7)))
            if(!pos.equals(f.p))f.l.setBlock(pos,Blocks.STONE.defaultBlockState(),3);
        f.v.setYRot(-90);
        f.v.setYBodyRot(-90);
        f.v.setYHeadRot(-90);
        f.v.setOnGround(true);
        f.s.equipment.setItem(0,new ItemStack(Items.BOW));
        f.s.setItem(0,new ItemStack(Items.ARROW,8));
        Military.bind(f.s,f.v);
        var enemy=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,3);
        enemy.setTarget(f.v);
        Military.combat(f.l,f.s,f.v,enemy);
        check(f.v.getNavigation().getPath()!=null,"No retreat was planned");
        f.v.getMoveControl().setWantedPosition(f.v.getX()-3,f.v.getY(),f.v.getZ(),.75);
        f.v.getMoveControl().tick();
        check(f.v.zza<0&&Math.abs(net.minecraft.util.Mth.wrapDegrees(f.v.getYRot()+90))<1,
            "The path navigator turned the archer away instead of applying reverse input");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=160,environment="residenciasaldeoes:batch/military_search_sighting")
    public static void patrol_searches_last_sighting_for_five_seconds(GameTestHelper h){
        searchesLastSighting(h,Military.Mode.FREE);
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=160,environment="residenciasaldeoes:batch/military_guard_search_sighting")
    public static void guard_searches_last_sighting_for_five_seconds(GameTestHelper h){
        searchesLastSighting(h,Military.Mode.GUARD);
    }

    private static void searchesLastSighting(GameTestHelper h,Military.Mode defenseMode){
        var f=fixture(h,20);
        mode(f,defenseMode);
        f.l.getEntitiesOfClass(Monster.class,Military.areaBounds(f.p)).forEach(Entity::discard);
        for(var pos:BlockPos.betweenClosed(f.p.offset(0,0,-3),f.p.offset(9,0,3)))
            if(!pos.equals(f.p))f.l.setBlock(pos,Blocks.STONE.defaultBlockState(),3);
        var resident=mob(f,net.minecraft.world.entity.EntityType.VILLAGER,8);
        check("ok".equals(ResidenceData.get(f.l).link(f.l,f.home,resident)),"Search fixture resident");
        var target=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,7);
        // Players from other test batches must not despawn the target during the sighting check.
        target.setPersistenceRequired();
        target.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE,400));
        f.v.tickCount=10;
        Military.tick(f.l,f.s,f.v);
        check(f.s.military.read("target", net.minecraft.core.UUIDUtil.CODEC).isPresent()&&f.s.military.read("target", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(target.getUUID()),"Visible hostile was not acquired");
        var last=BlockPos.containing(target.position());
        for(var pos:BlockPos.betweenClosed(f.p.offset(4,1,-3),f.p.offset(4,4,3)))
            f.l.setBlock(pos,Blocks.STONE.defaultBlockState(),3);
        target.setPos(target.getX(),target.getY(),target.getZ()+1);
        h.startSequence().thenExecuteFor(99,()->{
            check(!f.v.hasLineOfSight(target),"Obstacle no longer occluded the target");
            Military.tick(f.l,f.s,f.v);
            check(f.s.military.read("target", net.minecraft.core.UUIDUtil.CODEC).isPresent()&&f.s.military.read("target", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(target.getUUID()),"Hidden target abandoned early");
            var destination=f.v.getNavigation().getTargetPos();
            check(destination==null||!destination.equals(BlockPos.containing(target.position()))||destination.equals(last),
                "Search followed an unseen position instead of the sighting");
        }).thenWaitUntil(()->{
            Military.tick(f.l,f.s,f.v);
            check(!f.s.military.read("target", net.minecraft.core.UUIDUtil.CODEC).isPresent(),"Expired target was retained or reacquired through a solid wall");
        }).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=85,environment="residenciasaldeoes:batch/military_vertical_impact")
    public static void bow_and_crossbow_projectiles_hit_low_spiders(GameTestHelper h){
        var area=new IsolatedGameTestArea(h,new BlockPos(6144,0,2048));
        area.whenReady(h,()->exerciseDownhillProjectiles(h,area));
    }

    private static void exerciseDownhillProjectiles(GameTestHelper h,IsolatedGameTestArea area){
        var f=fixture(h,20,area.offset);
        f.l.getEntitiesOfClass(Monster.class,Military.areaBounds(f.p)).forEach(Entity::discard);
        Military.select(f.s, net.minecraft.world.entity.EntityType.SPIDER, true);
        Military.select(f.s, net.minecraft.world.entity.EntityType.CAVE_SPIDER, true);
        var spider=mob(f,net.minecraft.world.entity.EntityType.SPIDER,5);
        // Other batches can leave players far from this fixture, triggering vanilla despawn.
        spider.setPersistenceRequired();
        spider.setPos(spider.getX(),f.v.getY()-3,spider.getZ());
        // Put the shooter on the edge of the raised platform with an open descending lane.
        for(var pos:BlockPos.betweenClosed(f.p.offset(1,-2,-2),f.p.offset(4,0,2)))
            f.l.setBlock(pos,Blocks.AIR.defaultBlockState(),3);
        check(f.v.hasLineOfSight(spider),"Raised fixture blocked the test's downhill firing lane");
        var floor=BlockPos.containing(spider.position()).below();
        for(var pos:BlockPos.betweenClosed(floor.offset(-1,0,-1),floor.offset(1,0,1)))
            f.l.setBlock(pos,Blocks.STONE.defaultBlockState(),3);
        f.s.equipment.setItem(0,new ItemStack(Items.BOW));
        f.s.setItem(0,new ItemStack(Items.ARROW,8));
        Military.bind(f.s,f.v);
        f.s.military.putLong("drawAt",f.l.getGameTime()-30);
        float initial=spider.getHealth();
        Military.combat(f.l,f.s,f.v,spider);
        check(f.s.getItem(0).getCount()==7,"Bow found no trajectory to the lower spider");
        h.startSequence().thenWaitUntil(()->check(spider.getHealth()<initial,"Bow flew past the lower spider"))
            .thenExecute(()->{
                spider.invulnerableTime=0;
                var cave=mob(f,net.minecraft.world.entity.EntityType.CAVE_SPIDER,5);
                cave.setPersistenceRequired();
                cave.setPos(spider.position().add(0,0,1));
                spider.discard();
                f.s.military.store("aimFixture", net.minecraft.core.UUIDUtil.CODEC,cave.getUUID());
                f.s.equipment.setItem(0,new ItemStack(Items.CROSSBOW));
                Military.bind(f.s,f.v);
                f.s.military.putLong("drawAt",f.l.getGameTime()-30);
                Military.combat(f.l,f.s,f.v,cave);
                check(f.l.getEntitiesOfClass(AbstractArrow.class,f.v.getBoundingBox().inflate(7),
                    a->a.getOwner()==f.v&&a.getWeaponItem().is(Items.CROSSBOW)).stream().anyMatch(a->a.getDeltaMovement().y<0),
                    "Crossbow missed downward direction");
            }).thenWaitUntil(()->{
                var cave=f.l.getEntity(f.s.military.read("aimFixture", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
                check(cave==null||cave instanceof LivingEntity living&&living.getHealth()<living.getMaxHealth(),
                    "Crossbow flew past the cave spider");
            }).thenExecute(area::release).thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=170,environment="residenciasaldeoes:batch/military_sleep_weather")
    public static void both_soldier_shifts_keep_the_bed_during_thunder(GameTestHelper h){
        var f=fixture(h,20);
        var bed=f.home.east(2).above();
        var head=br.com.kraftcity.test.ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState().setValue(BedBlock.FACING,Direction.EAST);
        f.l.setBlock(bed.west().below(),Blocks.STONE.defaultBlockState(),3);
        f.l.setBlock(bed.below(),Blocks.STONE.defaultBlockState(),3);
        f.l.setBlock(bed.west(),head,3);
        f.l.setBlock(bed,head.setValue(BedBlock.PART,net.minecraft.world.level.block.state.properties.BedPart.HEAD),3);
        f.s.military.putString("shift","NIGHT");
        f.v.setPos(Vec3.atBottomCenterOf(bed));
        f.v.setNoAi(false);
        f.v.startSleeping(bed);
        h.runAfterDelay(5,()->f.l.setWeatherParameters(0,1500,true,false));
        h.runAfterDelay(15,()->{
            f.l.setWeatherParameters(0,1500,true,true);
            f.l.setRainLevel(1);
            f.l.setThunderLevel(1);
        });
        h.runAfterDelay(30,()->{
            check(f.l.isThundering(),"Storm did not become active");
            check(f.v.isSleeping()&&f.v.getSleepingPos().orElseThrow().equals(bed),"Thunder woke the night-shift soldier during daytime rest");
            f.l.setWeatherParameters(1500,0,false,false);
        });
        h.runAfterDelay(40,()->{
            check(f.v.isSleeping(),"Clearing a storm ended daytime rest");
            br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 14000);
        });
        h.runAfterDelay(50,()->{
            check(!f.v.isSleeping(),"Night-shift worker did not get up on duty");
            f.s.military.putString("shift","DAY");
            f.v.startSleeping(bed);
            f.l.setWeatherParameters(0,1500,true,true);
        });
        h.runAfterDelay(75,()->{
            check(f.v.isSleeping()&&f.v.getSleepingPos().orElseThrow().equals(bed),"Thunder woke the day-shift soldier at night");
            br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 1000);
        });
        h.runAfterDelay(88,()->{
            check(!f.v.isSleeping(),"Day-shift worker stayed asleep through the start of duty");
            f.l.setWeatherParameters(1500,0,false,false);
            f.l.setRainLevel(0);
            f.l.setThunderLevel(0);
            f.v.discard();
            h.succeed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=520,environment="residenciasaldeoes:batch/military_residential_defense")
    public static void patrol_and_guard_defend_a_residence_around_a_fence(GameTestHelper h){
        var f=fixture(h,20);
        clearTestHostiles(f);
        for(var pos:BlockPos.betweenClosed(f.p.offset(-9,0,-10),f.p.offset(15,0,7)))
            if(!pos.equals(f.p)&&!pos.equals(f.home))f.l.setBlock(pos,Blocks.STONE.defaultBlockState(),3);
        for(var pos:BlockPos.betweenClosed(f.p.offset(4,1,-2),f.p.offset(4,2,2)))
            f.l.setBlock(pos,Blocks.OAK_FENCE.defaultBlockState(),3);
        var resident=mob(f,net.minecraft.world.entity.EntityType.VILLAGER,10);
        check("ok".equals(ResidenceData.get(f.l).link(f.l,f.home,resident)),"Civilian registration");
        var second=mob(f,net.minecraft.world.entity.EntityType.VILLAGER,0);
        var secondPost=f.p.south(2);
        second.setPos(Vec3.atBottomCenterOf(secondPost.above()));
        check("ok".equals(ResidenceData.get(f.l).link(f.l,f.home,second)),"Crossbow soldier residence");
        f.l.setBlock(secondPost,WorkModule.MILITARY.get().defaultBlockState(),3);
        var station=((WorkBlockEntity)f.l.getBlockEntity(secondPost)).station();
        station.setItem(31,new ItemStack(Items.EMERALD,15));
        check("ok".equals(Employment.hire(f.player,station,second.getUUID(),Profession.SOLDIER)),"Crossbow soldier contract");
        f.s.equipment.setItem(0,new ItemStack(Items.BOW));
        station.equipment.setItem(0,new ItemStack(Items.CROSSBOW));
        f.s.setItem(0,new ItemStack(Items.ARROW,8));
        station.setItem(0,new ItemStack(Items.ARROW,8));
        var zombie=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,9);
        zombie.setPersistenceRequired();
        zombie.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE,600));
        zombie.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(60);
        zombie.setHealth(60);
        station.military.putString("mode",Military.Mode.GUARD.name());
        final var center=Vec3.atBottomCenterOf(secondPost.above());
        check(!f.v.hasLineOfSight(zombie)&&!second.hasLineOfSight(zombie),"Fence did not hide the hostile from both posts");
        check(Military.target(f.l,f.s,f.v)==zombie,"Free patrol ignored the blocked threat near the resident");
        check(Military.target(f.l,station,second)==null,"Ranged guard selected a threat behind the fence");
        f.v.setNoAi(false);
        second.setNoAi(false);
        h.startSequence().thenWaitUntil(()->{
                check(f.s.getItem(0).getCount()<8&&zombie.getHealth()<60,"Free patrol did not navigate and hit the threat");
                check(Military.insideArea(f.s,f.v.position()),"Free patrol pursued outside the military area");
            }).thenExecute(()->{
                check(station.getItem(0).getCount()==8&&second.position().distanceToSqr(center)<.01&&second.getNavigation().isDone(),
                    "Ranged guard left the post or fired at the blocked threat");
                zombie.setPos(Vec3.atBottomCenterOf(secondPost.offset(3,1,4)));
            }).thenWaitUntil(()->{
                check(station.getItem(0).getCount()<8,"Ranged guard failed to fire after the threat came into view and range");
                check(second.position().distanceToSqr(center)<.01&&second.getNavigation().isDone(),"Ranged guard moved during its shot");
            }).thenExecute(()->zombie.discard())
            .thenWaitUntil(()->{
                check(!f.s.military.read("target", net.minecraft.core.UUIDUtil.CODEC).isPresent()&&!station.military.read("target", net.minecraft.core.UUIDUtil.CODEC).isPresent(),"Defense target was retained");
                var facing=f.l.getBlockState(secondPost).getValue(WorkBlock.FACING);
                check(second.position().distanceToSqr(center)<1e-8&&second.getNavigation().isDone()
                    &&second.getYRot()==facing.toYRot(),"Guard did not return centered and face the post's front");
            }).thenExecute(()->{f.v.discard();second.discard();resident.discard();})
            .thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=110,environment="residenciasaldeoes:batch/military_attack_cadence")
    public static void sword_recovery_and_crossbow_recovery_are_separate_from_bow(GameTestHelper h){
        var f=fixture(h,20);
        var melee=mob(f,net.minecraft.world.entity.EntityType.COW,1);
        Military.select(f.s,net.minecraft.world.entity.EntityType.COW,true);
        var sword=new ItemStack(Items.WOODEN_SWORD);
        f.s.equipment.setItem(0,sword);
        Military.bind(f.s,f.v);
        long first=f.l.getGameTime();
        Military.combat(f.l,f.s,f.v,melee);
        check(sword.getDamageValue()==1&&f.s.military.getLongOr("lastMeleeHitAt", 0L)==first,"First sword hit not recorded");
        var aim=melee.position();
        var enemy=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,6);
        f.l.setBlock(enemy.blockPosition().below(),Blocks.STONE.defaultBlockState(),3);
        enemy.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE,200));
        h.runAfterDelay(27,()->{
            melee.setPos(aim);
            melee.invulnerableTime=0;
            Military.combat(f.l,f.s,f.v,melee);
            check(sword.getDamageValue()==1,"Sword attacked before recovery");
        });
        h.runAfterDelay(28,()->{
            melee.setPos(aim);
            melee.invulnerableTime=0;
            Military.combat(f.l,f.s,f.v,melee);
            check(sword.getDamageValue()==2&&f.s.military.getLongOr("lastMeleeHitAt", 0L)==first+28,"Sword interval was not 28 ticks");
            System.out.println("KRAFTCITY_SWORD_SERVER_TICKS "+first+" "+f.s.military.getLongOr("lastMeleeHitAt", 0L));
            melee.discard();
            f.s.equipment.setItem(0,new ItemStack(Items.CROSSBOW));
            f.s.setItem(0,new ItemStack(Items.ARROW,4));
            Military.bind(f.s,f.v);
            f.s.military.putLong("drawAt",f.l.getGameTime()-30);
            Military.combat(f.l,f.s,f.v,enemy);
            check(f.s.getItem(0).getCount()==3,"First crossbow shot not recorded");
        });
        h.runAfterDelay(87,()->{
            f.s.military.putLong("drawAt",f.l.getGameTime()-30);
            Military.combat(f.l,f.s,f.v,enemy);
            check(f.s.getItem(0).getCount()==3,"Crossbow attacked before recovery");
        });
        h.runAfterDelay(88,()->{
            f.s.military.putLong("drawAt",f.l.getGameTime()-30);
            Military.combat(f.l,f.s,f.v,enemy);
            check(f.s.getItem(0).getCount()==2&&f.s.military.getLongOr("crossbowReadyAt", 0L)==first+148,"Crossbow interval was not 60 ticks");
            var shots=f.l.getEntitiesOfClass(AbstractArrow.class,f.v.getBoundingBox().inflate(5),a->a.getOwner()==f.v&&a.getWeaponItem().is(Items.CROSSBOW));
            check(shots.stream().anyMatch(a->a.getPersistentData().getLongOr("KraftCityCrossbowTick", Long.MIN_VALUE)==first+88),"Volley lacked server timestamp");
            System.out.println("KRAFTCITY_CROSSBOW_SERVER_TICKS "+(first+28)+" "+(first+88));
            h.succeed();
        });
    }
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=300,environment="residenciasaldeoes:batch/military_water_escape")
    public static void guard_pushed_into_three_block_pool_returns_to_post(GameTestHelper h) {
        var f=fixture(h,32);
        mode(f,Military.Mode.GUARD);
        var pool=f.p.east(5);
        for (var pos : BlockPos.betweenClosed(pool.offset(-3,-4,-3),pool.offset(3,-1,3)))
            f.l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
        for (var pos : BlockPos.betweenClosed(pool.offset(-2,-3,-2),pool.offset(2,-1,2)))
            f.l.setBlockAndUpdate(pos,Blocks.WATER.defaultBlockState());
        var at=Vec3.atBottomCenterOf(pool.west(2));
        f.v.setPos(at.x,at.y+.1,at.z);
        f.v.setDeltaMovement(.15,-.35,0);
        f.v.setNoAi(false);
        h.startSequence().thenWaitUntil(()->check(f.v.isInWater(),"Soldier never entered the pool"))
            .thenWaitUntil(()->check(!f.v.isInWater()&&f.v.onGround(),"Soldier remained in water: "+f.v.position()))
            .thenWaitUntil(()->check(f.v.position().distanceToSqr(Vec3.atBottomCenterOf(f.p.above()))<.01,
                    "Soldier did not return to guard post: "+f.v.position()))
            .thenExecute(()->check(f.s.worker.equals(f.v.getUUID())&&Military.mode(f.s)==Military.Mode.GUARD,"Guard lost duties"))
            .thenSucceed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=380,environment="residenciasaldeoes:batch/soldier_sword_spacing")
    public static void sword_guard_retracts_after_a_hit_and_resumes_guarding(GameTestHelper h){
        var isolated=new IsolatedGameTestArea(h,new BlockPos(32256,0,-24576));
        isolated.whenReady(h,()->{
            var f=fixture(h,16,isolated.offset);
            var guard=Vec3.atBottomCenterOf(f.p.above());
            for(var cell:BlockPos.betweenClosed(f.p.offset(-8,0,-5),f.p.offset(8,0,5))){
                if(!cell.equals(f.p))f.l.setBlockAndUpdate(cell,Blocks.STONE.defaultBlockState());
                f.l.setBlockAndUpdate(cell.above(5),Blocks.STONE.defaultBlockState());
            }
            mode(f,Military.Mode.GUARD);
            var sword=new ItemStack(Items.IRON_SWORD);
            f.s.equipment.setItem(0,sword);
            Military.bind(f.s,f.v);
            f.v.setHealth(f.v.getMaxHealth());
            var zombie=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,2);
            // This arena does not have a real player nearby. The opponent must
            // survive ordinary mob despawning while the guard backs away.
            zombie.setPersistenceRequired();
            zombie.setPos(guard.add(1.9,0,0));
            zombie.setTarget(f.v);
            f.v.setLastHurtByMob(zombie);
            var strikes=new ArrayList<Long>();
            var withdrawal=new Vec3[]{null};
            var measured=new double[]{f.v.getHealth(),0,0,0,0};
            long start=f.l.getGameTime();
            f.v.setNoAi(false);
            zombie.setNoAi(false);
            h.onEachTick(()->{
                if(!zombie.isAlive())return;
                if(sword.getDamageValue()>strikes.size()){
                    long hit=f.s.military.getLongOr("lastMeleeHitAt", 0L);
                    if(!strikes.isEmpty())check(hit-strikes.get(strikes.size()-1)>=28,"Melee bypassed the 28-tick cooldown");
                    else withdrawal[0]=f.v.position();
                    strikes.add(hit);
                }
                if(withdrawal[0]!=null&&strikes.size()==1)
                    measured[1]=Math.max(measured[1],withdrawal[0].x-f.v.getX());
                if(f.v.getHealth()<measured[0]){
                    measured[2]+=measured[0]-f.v.getHealth();
                    measured[4]++;
                }
                measured[0]=f.v.getHealth();
                measured[3]+=f.v.distanceTo(zombie);
            });
            float initial=f.v.getHealth();
            h.startSequence().thenWaitUntil(()->check(!zombie.isAlive()&&f.v.isAlive(),"Sword duel did not finish: "+f.v.getHealth()+" / "+zombie.getHealth()))
                .thenExecute(()->{
                    long duration=f.l.getGameTime()-start;
                    System.out.printf(java.util.Locale.ROOT,
                        "KRAFTCITY_SWORD_DUEL initial=%.1f final=%.1f damageTaken=%.1f hitsDealt=%d hitsTaken=%.0f ticks=%d meanDistance=%.3f withdrawal=%.3f%n",
                        initial,f.v.getHealth(),measured[2],sword.getDamageValue(),measured[4],duration,measured[3]/duration,measured[1]);
                    check(sword.getDamageValue()>=2&&measured[1]>.3,"The sword guard did not physically step back after the first attack");
                }).thenWaitUntil(()->check(f.v.distanceToSqr(guard)<.01,"The guard stopped away from its post: "+f.v.position()))
                .thenExecute(()->{
                    check(Military.mode(f.s)==Military.Mode.GUARD,"Combat changed the guard mode");
                    f.v.discard();
                    isolated.release();
                }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=380,environment="residenciasaldeoes:batch/military_storm_duty")
    public static void storm_keeps_soldiers_on_duty_and_displaced_guard_recovers(GameTestHelper h){
        var isolated=new IsolatedGameTestArea(h,new BlockPos(33792,0,-24576));
        isolated.whenReady(h,()->{
            var f=fixture(h,18,isolated.offset);
            for(var floor:BlockPos.betweenClosed(f.p.offset(-8,0,-8),f.p.offset(9,0,8)))
                if(!floor.equals(f.p)&&!floor.equals(f.home))f.l.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
            var guard=Vec3.atBottomCenterOf(f.p.above());
            f.s.equipment.setItem(0,new ItemStack(Items.BOW));
            f.s.setItem(0,new ItemStack(Items.ARROW,8));
            f.v.setPos(guard.add(6,0,0));
            f.v.setNoAi(false);
            mode(f,Military.Mode.GUARD);
            f.l.setWeatherParameters(0,12000,true,true);
            f.l.setRainLevel(1);
            f.l.setThunderLevel(1);
            h.startSequence().thenWaitUntil(()->check(f.v.distanceToSqr(guard)<.01,
                    "The displaced soldier did not walk back to its guard post during thunder: "+f.v.position()))
                .thenExecuteFor(15,()->check(Military.onDuty(f.l,f.s)&&f.v.distanceToSqr(guard)<.01,
                    "Thunder interrupted stationarity"))
                .thenExecute(()->mode(f,Military.Mode.FREE))
                .thenExecuteFor(12,()->check(Military.onDuty(f.l,f.s)&&!br.com.residenciasaldeoes.VillagerResidenceEvents.ownsWorkerRest(f.v),
                    "A free soldier sought shelter simply because of thunder"))
                .thenExecute(()->mode(f,Military.Mode.FOLLOW))
                .thenExecuteFor(12,()->check(Military.onDuty(f.l,f.s)&&!br.com.residenciasaldeoes.VillagerResidenceEvents.ownsWorkerRest(f.v),
                    "A following soldier sought shelter simply because of thunder"))
                .thenExecute(()->{
                    br.com.kraftcity.test.ForgeFixtures.setDayTime(f.l, 14000);
                    check(!Military.onDuty(f.l,f.s),"Thunder bypassed the military shift");
                    f.v.discard();
                    f.l.setWeatherParameters(12000,0,false,false);
                    f.l.setRainLevel(0);
                    f.l.setThunderLevel(0);
                    isolated.release();
                }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=120,environment="residenciasaldeoes:batch/soldier_sword_spacing")
    public static void sword_soldier_holds_position_when_retreat_has_lava_and_fences(GameTestHelper h){
        var isolated=new IsolatedGameTestArea(h,new BlockPos(32768,0,-24576));
        isolated.whenReady(h,()->{
            var f=fixture(h,16,isolated.offset);
            var guard=Vec3.atBottomCenterOf(f.p.above());
            f.l.setBlockAndUpdate(f.p.west(),Blocks.LAVA.defaultBlockState());
            for(var cell:List.of(f.p.north().above(),f.p.south().above(),f.p.west().north().above(),f.p.west().south().above()))
                f.l.setBlockAndUpdate(cell,Blocks.OAK_FENCE.defaultBlockState());
            f.l.setBlockAndUpdate(f.p.east(),Blocks.STONE.defaultBlockState());
            var target=mob(f,net.minecraft.world.entity.EntityType.ZOMBIE,1);
            target.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE,120));
            var sword=new ItemStack(Items.IRON_SWORD);
            f.s.equipment.setItem(0,sword);
            f.v.setLastHurtByMob(target);
            Military.bind(f.s,f.v);
            f.v.setNoAi(false);
            Military.combat(f.l,f.s,f.v,target);
            h.startSequence().thenExecuteFor(12,()->{
                check(sword.getDamageValue()==1,"Blocked retreat changed the sword cooldown or wear");
                check(f.v.distanceToSqr(guard)<.09&&!f.v.isInLava(),"The soldier tried to withdraw through a hazard: "+f.v.position());
            }).thenExecute(()->{
                target.discard();
                f.v.discard();
                isolated.release();
            }).thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=480, environment="residenciasaldeoes:batch/parity_workplace_defense")
    public static void parity_soldier_intercepts_slime_beyond_farm_bounds(GameTestHelper h) {
        var area = new IsolatedGameTestArea(h, new BlockPos(341248, 0, 196608));
        var guardPost = h.absolutePos(new BlockPos(8, 38, 8)).offset(area.offset);
        area.include(guardPost.offset(-8, 0, -7), guardPost.offset(38, 0, 5));
        area.whenReady(h, () -> {
            var f = fixture(h, 38, area.offset);
            for (var pos : BlockPos.betweenClosed(f.p.offset(-8, 0, -7), f.p.offset(38, 0, 5)))
                if (!pos.equals(f.p) && !pos.equals(f.home)) f.l.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            var farm = f.p.east(18);
            f.l.setBlockAndUpdate(farm, WorkModule.PROFESSIONAL.get(Profession.FARMER).get().defaultBlockState());
            var post = ((WorkBlockEntity) f.l.getBlockEntity(farm)).station();
            var villager = net.minecraft.world.entity.EntityType.VILLAGER.create(f.l, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            villager.setAge(0);
            villager.setNoAi(true);
            villager.setPos(Vec3.atBottomCenterOf(farm.west(3).above()));
            f.l.addFreshEntity(villager);
            var home = farm.west(5).north(5);
            f.l.setBlockAndUpdate(home, ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
            check(ResidenceData.get(f.l).link(f.l, home, villager).equals("ok"), "Farmer could not link to the home");
            post.setItem(EmploymentData.PAYMENT, new ItemStack(Items.EMERALD, 32));
            f.player.setPos(Vec3.atBottomCenterOf(farm.above()));
            check(Employment.hire(f.player, post, villager.getUUID(), Profession.FARMER).equals("ok"), "Farm hire failed");
            var bounds = br.com.kraftcity.industry.IndustrialWork.area(f.l, post);
            mode(f, Military.Mode.FREE);
            f.s.equipment.setItem(0, new ItemStack(Items.IRON_SWORD));
            var slime = mob(f, net.minecraft.world.entity.EntityType.SLIME, 29);
            slime.setSize(4, true);
            slime.setPos(bounds.maxX + 9.05, f.p.getY() + 1, f.p.getZ() + .5);
            check(!Military.authorized(f.l, f.s, f.v, slime), "Melee soldier exceeded the work-area protection radius");
            slime.setPos(bounds.maxX + 8.75, f.p.getY() + 1, f.p.getZ() + .5);
            check(Military.authorized(f.l, f.s, f.v, slime), "Slime within 9 blocks of the farm bounds was ignored");
            float initialHealth = slime.getHealth();
            f.v.setNoAi(false);
            h.startSequence().thenWaitUntil(() -> check(slime.getHealth() < initialHealth
                    && f.s.equipment.getItem(0).getDamageValue() > 0,
                    "Soldier did not walk and strike the slime within 9 blocks of the farm bounds"))
                    .thenExecute(() -> { slime.discard(); villager.discard(); f.v.discard(); area.release(); })
                    .thenSucceed();
        });
    }

    @GameTest(structure="residenciasaldeoes:empty", maxTicks=60, environment="residenciasaldeoes:batch/parity_limit_defaults")
    public static void parity_colored_limits_are_on_by_default_and_saved_choices_win(GameTestHelper h) {
        var f = fixture(h);
        var mode = br.com.kraftcity.logistics.LimitViews.Mode.AREA;
        var dimension = f.l.dimension().identifier();
        check(br.com.residenciasaldeoes.network.ModNetwork.previewMode(f.player, dimension, f.home) == mode,
                "New residence did not show its area");
        br.com.residenciasaldeoes.network.ModNetwork.setPreviewMode(f.player, dimension, f.home,
                br.com.kraftcity.logistics.LimitViews.Mode.OFF);
        check(!br.com.residenciasaldeoes.network.ModNetwork.previewEnabled(f.player, dimension, f.home),
                "Explicit residential choice was overridden");
        for (var sector : Profession.Sector.values()) {
            var post = f.p.south(2 + sector.ordinal());
            f.l.setBlockAndUpdate(post, WorkModule.generic(sector).defaultBlockState());
            var station = ((WorkBlockEntity) f.l.getBlockEntity(post)).station();
            check(br.com.kraftcity.logistics.LimitViews.mode(station) == mode, "New "+sector+" post did not show its area");
            station.industry.putBoolean("preview", false);
            check(br.com.kraftcity.logistics.LimitViews.mode(station) == br.com.kraftcity.logistics.LimitViews.Mode.OFF,
                    "Saved legacy choice was overridden for "+sector);
            br.com.kraftcity.logistics.LimitViews.set(station, br.com.kraftcity.logistics.LimitViews.Mode.DETECTION);
            check(br.com.kraftcity.logistics.LimitViews.mode(station) == br.com.kraftcity.logistics.LimitViews.Mode.DETECTION,
                    "Explicit detection preference was overridden for "+sector);
        }
        h.succeed();
    }
    @GameTest(structure="residenciasaldeoes:empty", maxTicks=450,
        environment="residenciasaldeoes:batch/archer_meal_above_basement")
    public static void archer_stays_on_the_ground_floor_after_eating_above_a_basement(GameTestHelper h) {
        var f=fixture(h,47);
        var street=f.home;
        var shaft=street.offset(2,0,2);
        for (var pos : BlockPos.betweenClosed(street.offset(-4,0,-4), street.offset(14,0,14))) {
            if (!pos.equals(f.home) && !pos.equals(f.p) && !pos.equals(shaft))
                f.l.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        for (var pos : BlockPos.betweenClosed(street.offset(-4,-4,-4), street.offset(4,-4,5))) {
            f.l.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        for (int depth=0; depth<4; depth++) {
            var rung=shaft.below(depth);
            f.l.setBlockAndUpdate(rung.east(),Blocks.STONE.defaultBlockState());
            f.l.setBlockAndUpdate(rung,Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING,Direction.WEST));
        }
        mode(f,Military.Mode.GUARD);
        clearTestHostiles(f);
        f.s.military.putString("shift",Military.Shift.INTEGRAL.name());
        f.s.equipment.setItem(0,new ItemStack(Items.BOW));
        f.s.setItem(0,new ItemStack(Items.ARROW,12));
        f.v.setPos(Vec3.atBottomCenterOf(shaft.west(2).above()));
        f.v.setOnGround(true);
        f.v.setNoAi(false);
        Military.returnFromMeal(f.l,f.v);
        check(f.s.military.getBooleanOr("meal_return",false),"meal return was not armed");
        h.onEachTick(()->check(f.v.getY()>=street.getY()+.5,"return to guard detoured into the basement: "+f.v.position()));
        h.startSequence().thenWaitUntil(()->check(f.v.distanceToSqr(Vec3.atBottomCenterOf(f.p.above()))<.05,
            "the archer never returned from the meal to its ground-floor post: "+f.v.position()))
            .thenExecute(f.v::discard).thenSucceed();
    }
}
