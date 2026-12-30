package br.com.kraftcity.test;

import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.WorkBlockEntity;
import br.com.kraftcity.employment.WorkModule;
import br.com.kraftcity.employment.client.WorkerPose;
import br.com.kraftcity.military.HorseStrike;
import br.com.kraftcity.military.Military;
import br.com.kraftcity.military.MilitaryRole;
import br.com.kraftcity.military.MilitaryShields;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.data.ResidenceData;
import java.io.File;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.equine.Horse;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.fml.ModList;

public final class MilitaryCombatVisualCheck {
    private static final BlockPos POST = new BlockPos(8,-59,8);
    private static final BlockPos INTEGRAL_POST = POST.east(12);
    private static final String ARCHER = "Arqueiro da prova";
    private static final ModelPart RIGHT = new ModelPart(List.of(), Map.of());
    private static final ModelPart LEFT = new ModelPart(List.of(), Map.of());
    private static volatile UUID riderId, warriorId, archerId, opponentId;
    private static volatile int restoredMounts;
    private static int mountEntityId;
    private static volatile boolean damaged;
    private static boolean capturedGuard;
    private static int stage, elapsed, stable, notices;
    private static String pendingCapture;
    private static Runnable afterCapture;

    private MilitaryCombatVisualCheck() {}

    public static void chat(ClientChatReceivedEvent.System event) {
        if (event.getMessage().getContents() instanceof TranslatableContents text
                && text.getKey().equals("message.kraftcity.archer.no_arrows")
                && event.getMessage().getString().contains(ARCHER)) notices++;
    }

    public static void tick(Minecraft client) {
        if (client.getOverlay() != null || pendingCapture != null || stage < 12 && client.screen != null) return;
        if (++elapsed > 1000) throw new IllegalStateException("Military combat visual stage " + stage + " timed out");
        if (stage == 0) {
            verifyGraphicsStack(client);
            verifyShieldAtlas(client);
            server(client, MilitaryCombatVisualCheck::setup);
            stage++;
            return;
        }
        var actor = resident(client, stage >= 7 && stage <= 8 ? warriorId : riderId);
        if (actor == null) return;
        if (stage <= 6 && !WorkerPose.mountedKnight(actor)) return;
        if (stage >= 5 && stage <= 8 && elapsed % 100 == 0) {
            var mob = client.level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class,
                    actor.getBoundingBox().inflate(18), candidate -> candidate.getUUID().equals(opponentId));
            System.out.println("Military combat visual stage " + stage + " actor=" + actor.position()
                    + " swing=" + WorkerPose.strikeAge(actor,.5F) + " damage=" + damaged + " target="
                    + (mob.isEmpty() ? "untracked" : mob.getFirst().position()));
        }
        if (stage <= 4) {
            boolean spear = stage >= 3;
            boolean shield = (stage & 1) == 0;
            if (actor.getMainHandItem().is(ItemTags.SPEARS) != spear
                    || actor.getOffhandItem().has(DataComponents.BLOCKS_ATTACKS) != shield) return;
            if (++stable < 14) return;
            WorkerPose.militaryArms(actor, RIGHT, LEFT, actor.tickCount + .5F);
            check(Math.abs(RIGHT.xRot - (spear ? -1.43F : -.73F)) < .01F, "Unexpected right riding arm");
            check(Math.abs(LEFT.xRot - (shield ? -.98F : -.73F)) < .01F, "Unexpected left riding arm");
            capture( "pose-" + stage);
            stable = 0;
            if (++stage <= 4) {
                int next = stage;
                server(client, player -> equip(player, next));
            } else server(client, player -> {
                military(player,riderId).military.putLong("attackAt", player.level().getGameTime() + 40);
                opponent(player, riderId, true);
                var focus = player.level().getEntity(riderId).getVehicle().position();
                player.teleportTo(player.level(), focus.x + 3.7, focus.y + .55, focus.z - 4.4,
                        java.util.Set.of(), 40, 4, true);
            });
            return;
        }
        if (stage == 5) {
            if (!capturedGuard) {
                if (!actor.isUsingItem() || actor.getUsedItemHand() != net.minecraft.world.InteractionHand.OFF_HAND
                        || actor.getTicksUsingItem() < 5) return;
                WorkerPose.militaryArms(actor, RIGHT, LEFT, actor.tickCount + .5F);
                check(LEFT.xRot < -1.25F, "The mounted model did not raise the active shield");
                capture("mounted-active-shield");
                capturedGuard = true;
                System.out.println("MILITARY_MOUNTED_ACTIVE_SHIELD_CLIENT_PASSED");
                return;
            }
            float age=WorkerPose.strikeAge(actor,.5F);
            if (age<3.5F || age>5.5F || !actor.getMainHandItem().is(ItemTags.SPEARS) || !damaged) return;
            float pitch=((br.com.kraftcity.military.MilitaryStrike.Visual)actor).kraftcity$militaryStrikePitch();
            check(pitch>.25F,"The real client did not receive a downward spear strike against the lower zombie");
            WorkerPose.militaryArms(actor,RIGHT,LEFT,actor.tickCount+.5F);
            check(RIGHT.xRot>-1.2F,"The mounted model did not use the server's downward strike");
            float shaft=WorkerPose.mountedSpearWrist(actor,RIGHT.xRot,actor.tickCount+.5F)
                    +RIGHT.xRot;
            if (shaft<.35F) return;
            System.out.println("MILITARY_MOUNTED_SPEAR_AIM_PASSED pitch="+pitch+" shaft="+shaft+" age="+age);
            capture("spear-strike");
            stage++;
            server(client, player -> {
                equip(player, 1);
                military(player, riderId).military.putLong("attackAt", 0);
                opponent(player, riderId, true);
            });
            return;
        }
        if (stage == 6) {
            var horse = (Horse) actor.getVehicle();
            float impact = ((HorseStrike.Visual) horse).kraftcity$strikeAge(.5F);
            if (impact < HorseStrike.IMPACT - 2 || impact > HorseStrike.IMPACT + 5 || horse.getStandAnim(.5F) < .2F) return;
            if (!damaged) return;
            capture("horse-impact");
            stage++;
            server(client, player -> {
                var soldier = (Villager)player.level().getEntity(warriorId);
                view(player, soldier.position());
                opponent(player, warriorId, false);
            });
            return;
        }
        if (stage <= 8) {
            boolean sword = stage == 7;
            if (actor.getMainHandItem().is(ItemTags.SWORDS) != sword || WorkerPose.strikeAge(actor,.5F) < 0 || !damaged) return;
            WorkerPose.militaryArms(actor, RIGHT, LEFT, actor.tickCount + .5F);
            if (Math.abs(RIGHT.xRot) < .45F) return;
            capture(sword ? "sword-strike" : "unarmed-strike");
            stage++;
            if (sword) server(client, player -> {
                var post = military(player, warriorId);
                post.equipment.setItem(0, ItemStack.EMPTY);
                post.military.putLong("attackAt", 0);
                opponent(player, warriorId, false);
            });
            else server(client, player -> {
                clearOpponent(player);
                var post = military(player, archerId);
                post.equipment.setItem(0,new ItemStack(Items.BOW));
            });
            return;
        }
        if (stage == 9 && notices == 1 && ++stable == 55) {
            stage++;
            stable = 0;
            server(client, player -> military(player, archerId).setItem(0, new ItemStack(Items.ARROW, 12)));
        } else if (stage == 10 && ++stable == 45) {
            check(notices == 1, "Duplicate ammunition notice");
            stage++;
            stable = 0;
            server(client, player -> military(player, archerId).setItem(0, ItemStack.EMPTY));
        } else if (stage == 11 && notices == 2 && ++stable == 50) {
            stage++;
            stable=0;
            server(client, player -> {
                var shields = List.of(Items.SHIELD, MilitaryShields.STONE.get(), MilitaryShields.IRON.get(),
                        MilitaryShields.GOLD.get(), MilitaryShields.EMERALD.get(), MilitaryShields.DIAMOND.get(),
                        MilitaryShields.NETHERITE.get());
                for (int slot=0;slot<shields.size();slot++) player.getInventory().setItem(slot,new ItemStack(shields.get(slot)));
                player.getInventory().setItem(7,new ItemStack(br.com.kraftcity.industry.IndustrialTools.SPEAR.get()));
                player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
                var knight=(Villager)player.level().getEntity(riderId);
                var horse=knight.getVehicle();
                check(horse instanceof Horse,"The knight failed to return mounted after the last fight");
                player.teleportTo(player.level(),horse.getX()+2,horse.getY(),horse.getZ()+2,java.util.Set.of(),135,0,true);
            });
        } else if (stage == 12 && ++stable == 16) {
            client.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(client.player));
            stage++;
        } else if (stage == 13 && client.screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen) {
            capture("shield-inventory");
            stage++;
        } else if (stage == 14 && actor.getVehicle() instanceof Horse horse) {
            client.setScreen(null);
            mountEntityId=horse.getId();
            client.gameMode.interact(client.player,horse,net.minecraft.world.InteractionHand.MAIN_HAND);
            stage++;
        } else if (stage == 15 && client.screen instanceof br.com.kraftcity.military.client.SoldierScreen) {
            capture("horse-menu-mounted");
            stage++;
        } else if (stage == 16) {
            client.player.closeContainer();
            server(client, player -> {
                var knight=(Villager)player.level().getEntity(riderId);
                var home=ResidenceData.get(player.level()).owner(riderId);
                var bed=home.pos.east().above();
                var foot=ForgeFixtures.bed(net.minecraft.world.item.DyeColor.RED).defaultBlockState()
                        .setValue(net.minecraft.world.level.block.BedBlock.FACING,net.minecraft.core.Direction.NORTH);
                player.level().setBlockAndUpdate(bed.south(),foot);
                player.level().setBlockAndUpdate(bed,foot.setValue(net.minecraft.world.level.block.BedBlock.PART,
                        net.minecraft.world.level.block.state.properties.BedPart.HEAD));
                equip(player,4);
                recruit(player,INTEGRAL_POST,MilitaryRole.KNIGHT);
                clearFixtureHostiles(player);
                var station=military(player,riderId);
                station.military.putString("shift","DAY");
                station.military.remove("target");
                Military.select(station,EntityType.ZOMBIE,false);
                station.setChanged();
                ForgeFixtures.setDayTime(player.level(),15500);
                player.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                        net.minecraft.world.effect.MobEffects.NIGHT_VISION,2400,0,false,false));
                view(player,knight.getVehicle().position());
            });
            stage++;
        } else if (stage == 17 && !actor.isPassenger() && client.level.getEntity(mountEntityId) instanceof Horse horse) {
            if (!actor.isSleeping() || horse.distanceToSqr(Vec3.atBottomCenterOf(POST.above())) >= .14) return;
            capture("knight-and-parked-horse");
            server(client, player -> {
                var knight=(Villager) player.level().getEntity(riderId);
                var post=military(player,riderId);
                var mount=post.military.read("horse",net.minecraft.core.UUIDUtil.CODEC).map(player.level()::getEntity).orElseThrow();
                player.teleportTo(player.level(),mount.getX()+2,mount.getY(),mount.getZ()+2,java.util.Set.of(),135,0,true);
            });
            stable=0;
            stage++;
        } else if (stage == 18 && ++stable == 18 && client.level.getEntity(mountEntityId) instanceof Horse horse) {
            client.gameMode.interact(client.player,horse,net.minecraft.world.InteractionHand.MAIN_HAND);
            stage++;
        } else if (stage == 19 && client.screen instanceof br.com.kraftcity.military.client.SoldierScreen) {
            capture("horse-menu-parked");
            stage++;
        } else if (stage == 20) {
            client.player.closeContainer();
            client.options.keyUse.setDown(true);
            server(client, player -> holdShield(player, net.minecraft.world.InteractionHand.MAIN_HAND,
                    new ItemStack(MilitaryShields.EMERALD.get())));
            stage++;
        } else if (stage == 21 && client.player.isUsingItem()
                && client.player.getUseItem().is(MilitaryShields.EMERALD.get())) {
            capture("shield-first-person-main-blocking");
            server(client, player -> holdShield(player, net.minecraft.world.InteractionHand.OFF_HAND,
                    new ItemStack(MilitaryShields.GOLD.get())));
            stable=0;
            stage++;
        } else if (stage == 22 && client.player.isUsingItem()
                && client.player.getUseItem().is(MilitaryShields.GOLD.get()) && ++stable >= 10) {
            client.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
            capture("shield-third-person-off-blocking");
            stage++;
        } else if (stage == 23) {
            client.options.keyUse.setDown(false);
            client.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            System.out.println("MILITARY_REAL_COMBAT_POSES_AND_TWO_SHORTAGE_EPISODES_PASSED");
            System.out.println("MILITARY_NATIVE_SHIELD_SPRITES_AND_BOTH_HORSE_INTERACTIONS_PASSED");
            client.stop();
            stage++;
        }
    }

    private static void holdShield(ServerPlayer player, net.minecraft.world.InteractionHand hand, ItemStack shield) {
        if (hand == net.minecraft.world.InteractionHand.MAIN_HAND) {
            var camera = Vec3.atBottomCenterOf(POST.offset(6,1,7));
            player.teleportTo(player.level(),camera.x,camera.y,camera.z,java.util.Set.of(),180,0,true);
        }
        player.stopUsingItem();
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,ItemStack.EMPTY);
        player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND,ItemStack.EMPTY);
        player.setItemInHand(hand,shield);
        player.startUsingItem(hand);
    }

    public static void restore(Minecraft client) {
        if (client.getOverlay() != null) return;
        if (++elapsed > 550) throw new IllegalStateException("Saved Knights did not resume their shifts");
        if (restoredMounts == 2) {
            System.out.println("MILITARY_MOUNTED_AND_PARKED_KNIGHTS_REOPENED_AND_RESUMED_DUTY");
            client.stop();
            return;
        }
        if (elapsed % 10 != 0) return;
        server(client, player -> {
            if (restoredMounts == 2) return;
            var level = player.level();
            var night = ((WorkBlockEntity) level.getBlockEntity(POST)).station();
            var integral = ((WorkBlockEntity) level.getBlockEntity(INTEGRAL_POST)).station();
            if (!(level.getEntity(night.worker) instanceof Villager dayRider)
                    || !(level.getEntity(integral.worker) instanceof Villager integralRider)) return;
            var dayMount = linkedHorse(player,night);
            var integralMount = linkedHorse(player,integral);
            if (dayMount == null || integralMount == null) return;
            if (restoredMounts == 0) {
                check(!dayRider.isPassenger() && !dayMount.isVehicle(), "Day knight's mount was not parked after reopening");
                check(dayMount.distanceToSqr(Vec3.atBottomCenterOf(POST.above())) < .14, "Parked mount left its saved post");
                check(integralRider.getVehicle() == integralMount, "Continuous knight lost its saved mount");
                check(dayMount.getMaxHealth() == dayRider.getMaxHealth()
                        && integralMount.getMaxHealth() == integralRider.getMaxHealth(), "Shared Knight health was lost on load");
                restoredMounts = 1;
                ForgeFixtures.setDayTime(level,1000);
            } else if (dayRider.getVehicle() == dayMount && integralRider.getVehicle() == integralMount
                    && dayMount.distanceToSqr(Vec3.atBottomCenterOf(POST.above())) < .14) {
                restoredMounts = 2;
            }
        });
    }

    private static Horse linkedHorse(ServerPlayer player, br.com.kraftcity.employment.EmploymentData.Station station) {
        return station.military.read("horse",net.minecraft.core.UUIDUtil.CODEC).map(player.level()::getEntity)
                .filter(Horse.class::isInstance).map(Horse.class::cast).orElse(null);
    }

    private static void verifyShieldAtlas(Minecraft client) {
        for (var name:List.of("stone","iron","gold","emerald","diamond","netherite")) {
            var sprite=net.minecraft.resources.Identifier.withDefaultNamespace("entity/shield_base_nopattern_kraftcity_"+name);
            var material=new net.minecraft.client.resources.model.Material(net.minecraft.client.renderer.Sheets.SHIELD_SHEET,sprite);
            check(client.getAtlasManager().get(material).contents().name().equals(sprite),"Missing native shield sprite "+sprite);
        }
    }

    private static void verifyGraphicsStack(Minecraft client) {
        if (!Boolean.getBoolean("kraftcity.militaryWithGraphics")) return;
        for (var mod : List.of("sodium", "iris", "entity_model_features", "entity_texture_features"))
            check(ModList.get().isLoaded(mod), "Missing graphics mod " + mod);
        check(client.getResourcePackRepository().getSelectedIds().stream()
                .anyMatch(id -> id.contains("FreshAnimations")), "Fresh Animations pack inactive");
        try {
            var api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            var instance = api.getMethod("getInstance").invoke(null);
            check(Boolean.TRUE.equals(api.getMethod("isShaderPackInUse").invoke(instance)), "Complementary shaders inactive");
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Failed to check loaded shader pack", e);
        }
    }

    private static void capture(String name) { pendingCapture = name; }

    public static void frame(Minecraft client) {
        if (pendingCapture == null || client.getOverlay() != null) return;
        var name = pendingCapture;
        pendingCapture = null;
        String stack = Boolean.getBoolean("kraftcity.militaryWithGraphics") ? "graphics" : "base";
        Screenshot.grab(new File("../build"), "military-combat-" + stack + "-" + name + ".png",
                client.getMainRenderTarget(), 1, message -> {});
        if (afterCapture != null) {
            var action = afterCapture;
            afterCapture = null;
            action.run();
        }
    }

    private static Villager resident(Minecraft client,UUID id) {
        if (id == null) return null;
        var actor = client.level.getEntitiesOfClass(Villager.class, client.player.getBoundingBox().inflate(40),
                villager -> villager.getUUID().equals(id));
        return actor.isEmpty() ? null : actor.getFirst();
    }

    private static void setup(ServerPlayer player) {
        var level = player.level();
        player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        level.getGameRules().set(GameRules.SPAWN_MOBS,false,level.getServer());
        ForgeFixtures.setDayTime(level, 2000);
        for (var pos : BlockPos.betweenClosed(POST.offset(-24,1,-17), POST.offset(24,4,17)))
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        for (var pos : BlockPos.betweenClosed(POST.offset(-24,0,-17), POST.offset(24,0,17)))
            level.setBlockAndUpdate(pos, Blocks.SMOOTH_STONE.defaultBlockState());
        clearFixtureHostiles(player);
        riderId = recruit(player,POST,MilitaryRole.KNIGHT);
        warriorId = recruit(player,POST.east(6),MilitaryRole.WARRIOR);
        archerId = recruit(player,POST.west(9),MilitaryRole.ARCHER);
        ResidenceData.get(level).renameResident(archerId, ARCHER);
        var knight = military(player,riderId);
        knight.equipment.setItem(3, ItemStack.EMPTY);
        military(player,warriorId).equipment.setItem(0, new ItemStack(Items.IRON_SWORD));
        view(player,Vec3.atBottomCenterOf(POST.above()));
    }

    private static UUID recruit(ServerPlayer player,BlockPos post,MilitaryRole role) {
        var level = player.level();
        var home = post.north(8);
        level.setBlockAndUpdate(home, ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
        ((ResidentialAnchorBlockEntity) level.getBlockEntity(home)).setDimensions(3, 3);
        level.setBlockAndUpdate(post, WorkModule.MILITARY.get().defaultBlockState());
        var resident = EntityType.VILLAGER.create(level,EntitySpawnReason.COMMAND);
        resident.setAge(0);
        resident.setPos(Vec3.atBottomCenterOf(post.above()));
        resident.setNoAi(true);
        level.addFreshEntity(resident);
        check(ResidenceData.get(level).link(level,home,resident).equals("ok"), "Military pose test residence");
        var station = ((WorkBlockEntity) level.getBlockEntity(post)).station();
        player.setPos(resident.position());
        station.setItem(31,new ItemStack(Items.EMERALD,30));
        check(Employment.hireMilitary(player,station,resident.getUUID(),role).equals("ok"), "Military pose test contract "+role);
        Military.select(station,EntityType.ZOMBIE,false);
        station.military.putString("mode","GUARD");
        station.military.putString("shift","INTEGRAL");
        resident.setNoAi(false);
        station.setChanged();
        return resident.getUUID();
    }

    private static br.com.kraftcity.employment.EmploymentData.Station military(ServerPlayer player, UUID worker) {
        return Military.station((Villager) player.level().getEntity(worker));
    }

    private static void equip(ServerPlayer player,int pose) {
        var post = military(player,riderId);
        post.equipment.setItem(0, pose >= 3 ? new ItemStack(br.com.kraftcity.industry.IndustrialTools.SPEAR.get()) : ItemStack.EMPTY);
        post.equipment.setItem(1, (pose & 1) == 0 ? new ItemStack(MilitaryShields.DIAMOND.get()) : ItemStack.EMPTY);
        post.equipment.setItem(3, pose == 1 ? ItemStack.EMPTY : new ItemStack(Items.DIAMOND_CHESTPLATE));
        post.setChanged();
        var rider = (Villager) player.level().getEntity(riderId);
        view(player,rider.getVehicle().position());
    }

    private static void view(ServerPlayer player, Vec3 point) {
        player.teleportTo(player.level(),point.x+2.9,point.y+.5,point.z+4.3,java.util.Set.of(),146,2,true);
    }

    private static void clearFixtureHostiles(ServerPlayer player) {
        var bounds = new net.minecraft.world.phys.AABB(POST).inflate(42,10,42);
        player.level().getEntitiesOfClass(net.minecraft.world.entity.Mob.class,bounds,
                mob -> mob instanceof net.minecraft.world.entity.monster.Enemy).forEach(net.minecraft.world.entity.Entity::discard);
    }

    private static void clearOpponent(ServerPlayer player) {
        if (opponentId != null && player.level().getEntity(opponentId) instanceof net.minecraft.world.entity.LivingEntity foe)
            foe.discard();
        damaged = false;
    }

    private static void opponent(ServerPlayer player,UUID worker,boolean mounted) {
        clearOpponent(player);
        var level = player.level();
        var soldier = (Villager) level.getEntity(worker);
        var center = mounted ? soldier.getVehicle().position() : soldier.position();
        var mob = EntityType.ZOMBIE.create(level, EntitySpawnReason.COMMAND);
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD,new ItemStack(Items.IRON_HELMET));
        mob.setPos(center.add(1.9,0,0));
        level.addFreshEntity(mob);
        var station = military(player,worker);
        Military.select(station,EntityType.ZOMBIE,true);
        opponentId = mob.getUUID();
        soldier.setLastHurtByMob(mob);
        station.military.store("target",net.minecraft.core.UUIDUtil.CODEC,mob.getUUID());
    }

    public static void updateDamage(net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post event) {
        if (event.getEntity().getUUID().equals(opponentId)
                && event.getSource().getEntity() instanceof Villager) damaged = true;
    }

    private static void server(Minecraft client, java.util.function.Consumer<ServerPlayer> action) {
        var server = client.getSingleplayerServer();
        var uuid = client.player.getUUID();
        Runnable schedule = () -> server.execute(() -> action.accept(server.getPlayerList().getPlayer(uuid)));
        if (pendingCapture == null) schedule.run();
        else afterCapture = schedule;
    }

    private static void check(boolean condition,String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
