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
    private static final String ARCHER = "Arqueiro da prova";
    private static final ModelPart RIGHT = new ModelPart(List.of(), Map.of());
    private static final ModelPart LEFT = new ModelPart(List.of(), Map.of());
    private static volatile UUID riderId, warriorId, archerId, opponentId;
    private static volatile boolean damaged;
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
        if (client.screen != null || client.getOverlay() != null || pendingCapture != null) return;
        if (++elapsed > 1000) throw new IllegalStateException("Military combat visual stage " + stage + " timed out");
        if (stage == 0) {
            verifyGraphicsStack(client);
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
            } else server(client, player -> opponent(player, riderId, true));
            return;
        }
        if (stage == 5) {
            if (WorkerPose.strikeAge(actor,.5F) < 0 || !actor.getMainHandItem().is(ItemTags.SPEARS)) return;
            WorkerPose.militaryArms(actor, RIGHT, LEFT, actor.tickCount + .5F);
            if (Math.abs(RIGHT.xRot + 1.43F) < .12F || !damaged) return;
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
            System.out.println("MILITARY_REAL_COMBAT_POSES_AND_TWO_SHORTAGE_EPISODES_PASSED");
            client.stop();
            stage++;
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
        if (pendingCapture == null || client.screen != null || client.getOverlay() != null) return;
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
        for (var pos : BlockPos.betweenClosed(POST.offset(-14,-1,-11), POST.offset(15,-1,11)))
            level.setBlockAndUpdate(pos, Blocks.SMOOTH_STONE.defaultBlockState());
        for (var pos : BlockPos.betweenClosed(POST.offset(-14,0,-11), POST.offset(15,4,11)))
            level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        riderId = recruit(player,POST,MilitaryRole.KNIGHT);
        warriorId = recruit(player,POST.east(6),MilitaryRole.WARRIOR);
        archerId = recruit(player,POST.west(9),MilitaryRole.ARCHER);
        ResidenceData.get(level).renameResident(archerId, ARCHER);
        var knight = military(player,riderId);
        knight.equipment.setItem(3, new ItemStack(Items.DIAMOND_CHESTPLATE));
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
        post.equipment.setItem(0, pose >= 3 ? new ItemStack(Items.IRON_SPEAR) : ItemStack.EMPTY);
        post.equipment.setItem(1, (pose & 1) == 0 ? new ItemStack(MilitaryShields.DIAMOND.get()) : ItemStack.EMPTY);
        post.setChanged();
        var rider = (Villager) player.level().getEntity(riderId);
        view(player,rider.getVehicle().position());
    }

    private static void view(ServerPlayer player, Vec3 point) {
        player.teleportTo(player.level(),point.x+2.9,point.y+.5,point.z+4.3,java.util.Set.of(),146,2,true);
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
        mob.setPos(center.add(1.9,mounted ? 0 : -1,0));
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
