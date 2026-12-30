package br.com.kraftcity.test;

import br.com.kraftcity.employment.Employment;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.employment.WorkBlockEntity;
import br.com.kraftcity.employment.WorkModule;
import br.com.kraftcity.employment.client.WorkerPose;
import br.com.kraftcity.military.Military;
import br.com.kraftcity.military.MilitaryRole;
import br.com.kraftcity.logistics.LimitViews;
import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import br.com.residenciasaldeoes.block.ResidentialAnchorBlockEntity;
import br.com.residenciasaldeoes.client.AnchorScreen;
import br.com.residenciasaldeoes.client.SkinFiles;
import br.com.residenciasaldeoes.client.VillagerSkinTextures;
import br.com.residenciasaldeoes.data.ProfessionalSkins;
import br.com.residenciasaldeoes.data.ResidenceData;
import br.com.residenciasaldeoes.network.ModNetwork;
import br.com.residenciasaldeoes.VillagerResidenceEvents;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;

@EventBusSubscriber(modid="residenciasaldeoes", value=Dist.CLIENT)
public final class ProfessionalSkinsVisualCheck {
    private record Worker(UUID id, String key, Profession profession, MilitaryRole role) {}
    private static final BlockPos STAGE = new BlockPos(8, -59, 8);
    private static final String[] VIEWS = {"frente", "costas", "esquerda", "direita", "andando", "trabalho", "refeicao", "sono"};
    private static final String[] MILITARY_VIEWS = {"correndo", "guarnicao", "patrulha", "espada", "arco", "besta", "lanca", "escudo", "montaria", "cavalo"};
    private static final String[] ARMOR_MATERIALS = {"leather", "chainmail", "copper", "iron", "golden", "diamond",
            "netherite", "wood", "stone", "emerald", "turtle"};
    private static final boolean ARMOR_ONLY = Boolean.getBoolean("kraftcity.armorGalleryOnly");
    private static final VisualFrameProbe FRAME = new VisualFrameProbe();
    private static volatile List<Worker> workers;
    private static java.util.Map<String, byte[]> gallery;
    private static final Vec3 CENTER = Vec3.atBottomCenterOf(STAGE.above());
    private static final int START_PREVIEW = Integer.getInteger("kraftcity.professionalPreviewStart", -1);
    private static int frame;
    private static int ticks;
    private static boolean requested;
    private static int settle;
    private static int preview = Math.max(0, START_PREVIEW);
    private static int previewStep;
    private static boolean finished;
    private static String requestedFrame;
    private static boolean frameCaptured;
    private static int poseFrames;
    private static volatile int sceneReady = -1;

    private ProfessionalSkinsVisualCheck() {}

    public static void tick(Minecraft client) {
        if (client.getOverlay() != null || finished) return;
        if (++ticks > 2000) throw new IllegalStateException("Professional skins gallery timed out at frame " + frame + ", preview " + preview + ", preview step " + previewStep);
        if (!requested) {
            requested = true;
            MilitaryCombatVisualCheck.verifyGraphicsStack(client);
            client.options.hideGui = true;
            client.options.fov().set(53);
            server(client, ProfessionalSkinsVisualCheck::setup);
        }
        if (workers == null) return;
        int regularFrames = workers.size() / 3 * VIEWS.length;
        if (frame == 0 && ARMOR_ONLY) frame = regularFrames - VIEWS.length;
        if (START_PREVIEW >= 0 && frame == 0) {
            check(START_PREVIEW < workers.size(), "Unknown preview index " + START_PREVIEW);
            frame = regularFrames + MILITARY_VIEWS.length;
        }
        if (gallery == null) {
            gallery = new java.util.HashMap<>();
            for (var entry : SkinFiles.list()) {
                if (!entry.id().startsWith("A-")) continue;
                try { gallery.put(entry.id(), SkinFiles.read(entry)); }
                catch (IOException e) { throw new java.io.UncheckedIOException(e); }
            }
        }
        if (frame >= regularFrames + MILITARY_VIEWS.length) {
            if (ARMOR_ONLY) {
                finished = true;
                System.out.println("MILITARY_ARMOR_GALLERY_CAPTURED " + profile());
                client.stop();
            } else preview(client);
            return;
        }
        if (client.screen != null) return;
        boolean militaryScene = frame >= regularFrames;
        int first = militaryScene ? workers.size() - 3 : frame / VIEWS.length * 3;
        int view = militaryScene ? VIEWS.length + frame - regularFrames : frame % VIEWS.length;
        int yaw = switch (view) {
            case 1 -> 0;
            case 2 -> -90;
            case 3 -> 90;
            default -> 180;
        };
        if (settle == 0) {
            settle = 8;
            int scene = frame;
            server(client, player -> {
                camera(player, first, yaw, view);
                sceneReady = scene;
            });
            return;
        }
        if (sceneReady != frame) return;
        if (settle > 1) {
            settle--;
            return;
        }
        if (client.player.distanceToSqr(cameraPosition(yaw)) > .6
                || Math.abs(net.minecraft.util.Mth.wrapDegrees(client.player.getYRot() - yaw)) > 2
                || client.player.isUnderWater()) return;
        var group = workers.subList(first, first + 3);
        for (var worker : group) {
            var actors = client.level.getEntitiesOfClass(Villager.class, client.player.getBoundingBox().inflate(25),
                    entity -> entity.getUUID().equals(worker.id()));
            byte[] png = VillagerSkinTextures.getPng(worker.id());
            if (actors.isEmpty() || png == null) return;
            var actor = actors.getFirst();
            if (view == 4 || view == 8 || view == 10) actor.walkAnimation.update(view == 8 ? .95F : .65F, 1F, 1F);
            if (view == 5 || view >= 11) {
                if (worker.role() == MilitaryRole.KNIGHT && (view == 5 || view >= 16) && !actor.isPassenger()) return;
                WorkerPose.receive(actor.getId(), worker.id(), worker.profession(), true, true, false,
                        ItemStack.EMPTY, worker.role() == null ? "" : worker.role().label);
            }
            if (view == 6) {
                if (!actor.isUsingItem()) {
                    actor.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BREAD));
                    actor.startUsingItem(InteractionHand.MAIN_HAND);
                }
                WorkerPose.receive(actor.getId(), worker.id(), worker.profession(), true, false, false,
                        ItemStack.EMPTY, worker.role() == null ? "" : worker.role().label);
            }
            if (view == 7 && !actor.isSleeping()) {
                actor.setSleepingPos(actor.blockPosition());
                actor.setPose(Pose.SLEEPING);
            }
            if (actor.distanceToSqr(CENTER) > 16) return;
            check(Arrays.equals(png, gallery.get(worker.key())), "Server and gallery outfits differ: " + worker.key());
        }
        String scene = militaryScene ? MILITARY_VIEWS[view - VIEWS.length] : VIEWS[view];
        var filename = "profissoes-" + profile() + "-" + (1 + first / 3) + "-" + scene + ".png";
        if (capture(filename)) {
            frame++;
            settle = 0;
        }
    }

    private static void preview(Minecraft client) {
        if (preview == workers.size()) {
            finished = true;
            System.out.println(START_PREVIEW < 0
                    ? "Professional skins gallery verified 18 outfits, four angles, four poses and previews on " + profile()
                    : "Professional skins gallery verified previews " + (START_PREVIEW+1) + " through " + workers.size() + " on " + profile());
            client.stop();
            return;
        }
        if (previewStep == 0 && client.screen == null) {
            client.options.hideGui = false;
            var home = home(preview);
            server(client, player -> {
                var level = player.level();
                var position = Vec3.atBottomCenterOf(home.south(3).above());
                player.teleportTo(level, position.x, position.y, position.z, Set.of(), 180, 15, true);
                ForgeFixtures.useBlock(level.getBlockState(home), level, home, player, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(home), Direction.UP, home, false));
            });
            previewStep++;
            return;
        }
        if (!(client.screen instanceof AnchorScreen screen) || !home(preview).equals(screen.getMenu().getPos())) return;
        if (previewStep == 1) {
            if (++settle < 12) return;
            var entries = previewEntries(screen);
            int row = -1;
            for (int i = 0; i < entries.size(); i++) {
                if (entries.get(i).id().equals(workers.get(preview).id())) {
                    row = i;
                    break;
                }
            }
            if (row < 0) return;
            double scale = screen.getYSize() / 232.0;
            double x = screen.getGuiLeft() + 15 * scale;
            double y = screen.getGuiTop() + 80 * scale;
            if (row == 5) {
                check(screen.mouseScrolled(x, y, 0, -1), "Could not scroll to sixth resident");
                row--;
            }
            var event = VisualTestInput.mouse(x, y + row * 12 * scale, 0);
            check(screen.mouseClicked(event, false), "Could not select preview row " + preview);
            screen.mouseReleased(event);
            GuiRefinementCheck.click(screen, "Personalização");
            GuiRefinementCheck.click(screen, "Alterar Skin");
            previewStep++;
            settle = 0;
        } else {
            var worker = workers.get(preview);
            byte[] expected = VillagerSkinTextures.getPng(worker.id());
            if (expected == null || !Arrays.equals(expected, previewPng(screen))) return;
            if (++settle < 6) return;
            var filename = "profissoes-" + profile() + "-previa-" + worker.key() + ".png";
            if (capture(filename)) {
                preview++;
                previewStep = 0;
                settle = 0;
                client.player.closeContainer();
            }
        }
    }

    private static boolean capture(String name) {
        if (frameCaptured) {
            frameCaptured = false;
            return true;
        }
        requestedFrame = name;
        return false;
    }

    @SubscribeEvent
    public static void rendered(RenderFrameEvent.Post event) {
        String filename = requestedFrame;
        if (filename != null && ++poseFrames >= 3 && FRAME.check(Minecraft.getInstance(), image -> {
            VisualFrameProbe.save(image, filename);
            return true;
        })) {
            requestedFrame = null;
            frameCaptured = true;
            poseFrames = 0;
        }
    }

    @SuppressWarnings("unchecked")
    private static List<ModNetwork.ResidentEntry> previewEntries(AnchorScreen screen) {
        return (List<ModNetwork.ResidentEntry>) screenField(screen, "residents");
    }

    private static byte[] previewPng(AnchorScreen screen) {
        return screenField(screen, "skinPreviewVillager") instanceof Villager entity
                ? VillagerSkinTextures.getPng(entity.getUUID()) : null;
    }

    private static Object screenField(AnchorScreen screen, String name) {
        try {
            var field = AnchorScreen.class.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(screen);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static BlockPos home(int index) {
        return STAGE.offset(index / 6 - 1, -1, -2);
    }

    private static String profile() {
        return Boolean.getBoolean("kraftcity.militaryWithGraphics") ? "graficos" : "base";
    }

    private static void server(Minecraft client, java.util.function.Consumer<ServerPlayer> action) {
        var server = client.getSingleplayerServer();
        var id = client.player.getUUID();
        server.execute(() -> action.accept(server.getPlayerList().getPlayer(id)));
    }

    private static void setup(ServerPlayer player) {
        var level = player.level();
        level.getGameRules().set(GameRules.SPAWN_MOBS, false, level.getServer());
        ForgeFixtures.setDayTime(level, 2000);
        player.setGameMode(GameType.CREATIVE);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        for (var position : BlockPos.betweenClosed(STAGE.offset(-8, 0, -5), STAGE.offset(29, 0, 22)))
            level.setBlockAndUpdate(position, Blocks.SMOOTH_STONE.defaultBlockState());
        var hired = new ArrayList<Worker>();
        for (var profession : Profession.values()) {
            if (profession == Profession.SOLDIER) continue;
            hired.add(hire(player, profession, null, hired.size()));
        }
        for (var role : MilitaryRole.values()) hired.add(hire(player, Profession.SOLDIER, role, hired.size()));
        VillagerResidenceEvents.syncPreviews(player);
        br.com.kraftcity.industry.IndustryNetwork.sendBounds(player);
        workers = List.copyOf(hired);
    }

    private static Worker hire(ServerPlayer player, Profession profession, MilitaryRole role, int index) {
        var level = player.level();
        var display = STAGE.offset(15 + (index % 3) * 5, 1, index / 3 * 3);
        var post = STAGE.offset(12 + index % 3 * 5, 0, index / 3 * 3);
        var home = home(index);
        if (index % 6 == 0) {
            level.setBlockAndUpdate(home, ResidenciasDosAldeoes.ANCHOR.get().defaultBlockState());
            ((ResidentialAnchorBlockEntity) level.getBlockEntity(home)).setDimensions(15, 11);
            ModNetwork.setPreviewMode(player, level.dimension().identifier(), home, LimitViews.Mode.OFF);
        }
        level.setBlockAndUpdate(post, WorkModule.PROFESSIONAL.get(profession).get().defaultBlockState());
        var resident = EntityType.VILLAGER.create(level, EntitySpawnReason.COMMAND);
        resident.setAge(0);
        resident.setNoAi(true);
        resident.setPos(Vec3.atBottomCenterOf(post.above()));
        level.addFreshEntity(resident);
        var data = ResidenceData.get(level);
        check("ok".equals(data.link(level, home, resident)), "Residence: " + profession);
        var station = ((WorkBlockEntity) level.getBlockEntity(post)).station();
        station.setItem(31, new ItemStack(Items.EMERALD, 40));
        player.setPos(resident.position());
        String key = ProfessionalSkins.automaticKey(profession, role);
        var file = SkinFiles.directory().resolve(key + ".png");
        if (!java.nio.file.Files.exists(file)) {
            String bundled = ProfessionalSkins.key(profession, role);
            try (var source = ProfessionalSkinsVisualCheck.class.getResourceAsStream("/assets/residenciasaldeoes/skins/" + bundled + ".png")) {
                if (source == null) throw new IOException("No gallery sample for " + bundled);
                java.nio.file.Files.copy(source, file);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }
        var result = role == null ? Employment.hire(player, station, resident.getUUID(), profession)
                : Employment.hireMilitary(player, station, resident.getUUID(), role);
        check("ok".equals(result), "Contract: " + profession + " " + role + " " + result);
        LimitViews.set(station, LimitViews.Mode.OFF);
        var outfit = data.residentSkin(resident.getUUID());
        check(outfit != null && outfit.key().equals(key), "Wrong file-based outfit for " + profession + " " + role);
        var center = Vec3.atBottomCenterOf(display);
        if (role == MilitaryRole.WARRIOR) station.equipment.setItem(0, new ItemStack(Items.IRON_SWORD));
        if (role == MilitaryRole.ARCHER) station.equipment.setItem(0, new ItemStack(Items.BOW));
        if (role == MilitaryRole.KNIGHT) station.equipment.setItem(0,
                new ItemStack(br.com.kraftcity.industry.IndustrialTools.SPEAR.get()));
        if (role != null) Military.bind(station, resident);
        resident.snapTo(center, 0, 0);
        return new Worker(resident.getUUID(), key, profession, role);
    }

    private static Item tool(Worker worker) {
        return switch (worker.profession()) {
            case FARMER -> Items.IRON_HOE;
            case BUTCHER, LUMBERJACK -> Items.IRON_AXE;
            case SHEPHERD, BEEKEEPER -> Items.SHEARS;
            case FISHERMAN -> Items.FISHING_ROD;
            case BREEDER, BAKER -> Items.WHEAT;
            case CONFECTIONER -> Items.SUGAR;
            case GRILL_COOK -> Items.BEEF;
            case BUILDER -> Items.OAK_PLANKS;
            case COLLECTOR -> Items.OAK_LOG;
            case WOLF_TRAINER -> Items.BONE;
            case MINER -> Items.IRON_PICKAXE;
            case AQUARIST -> Items.WATER_BUCKET;
            case SOLDIER -> switch (worker.role()) {
                case WARRIOR -> Items.IRON_SWORD;
                case ARCHER -> Items.BOW;
                case KNIGHT -> br.com.kraftcity.industry.IndustrialTools.SPEAR.get();
            };
        };
    }

    private static void camera(ServerPlayer player, int index, int yaw, int view) {
        var level = player.level();
        ForgeFixtures.setDayTime(level, view == 7 ? 16000 : 2000);
        var center = CENTER;
        if (view == 0) {
            for (int x = -2; x <= 2; x += 2) {
                for (int z = 0; z <= 1; z++)
                    level.setBlockAndUpdate(STAGE.above().offset(x, 0, z), Blocks.AIR.defaultBlockState());
            }
        }
        for (int i = 0; i < workers.size(); i++) {
            var worker = (Villager) level.getEntity(workers.get(i).id());
            if (worker == null) continue;
            int offset = (i % 3 - 1) * 2;
            boolean visible = i >= index && i < index + 3;
            var position = visible ? center.add(yaw % 180 == 0 ? offset : 0, 0, yaw % 180 == 0 ? 0 : offset)
                    : Vec3.atBottomCenterOf(STAGE.offset(15 + (i % 3) * 5, 1, i / 3 * 3));
            if (worker.isSleeping()) worker.stopSleeping();
            worker.stopUsingItem();
            if (worker.isPassenger()) {
                var horse = worker.getVehicle();
                worker.stopRiding();
                if (horse != null) horse.discard();
            }
            worker.setDeltaMovement(Vec3.ZERO);
            worker.snapTo(position, 0, 0);
            var detail = workers.get(i);
            if (visible && detail.role() != null) {
                var station = br.com.kraftcity.employment.EmploymentData.get(level).assigned(worker.getUUID());
                var key = ARMOR_MATERIALS[(view * 3 + i % 3) % ARMOR_MATERIALS.length];
                equipArmor(station, key);
                station.military.putString("mode", view == 10 ? "FREE" : "GUARD");
                worker.setSprinting(view == 8);
                if (detail.role() == MilitaryRole.ARCHER) {
                    station.equipment.setItem(0, new ItemStack(view == 13 ? Items.CROSSBOW : Items.BOW));
                }
                if (view == 15) station.equipment.setItem(1, new ItemStack(Items.SHIELD));
                else station.equipment.setItem(1, ItemStack.EMPTY);
                Military.bind(station, worker);
                if (view == 15) worker.startUsingItem(InteractionHand.OFF_HAND);
            }
            if (visible && (view == 5 || view >= 11 && view <= 14 || view >= 16)) {
                if (detail.role() == null) worker.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(tool(detail)));
                if (detail.role() == MilitaryRole.KNIGHT && (view == 5 || view >= 16)) {
                    var horse = EntityType.HORSE.create(level, EntitySpawnReason.COMMAND);
                    horse.setNoAi(true);
                    horse.setTamed(true);
                    horse.snapTo(position, 0, 0);
                    level.addFreshEntity(horse);
                    check(worker.startRiding(horse, true, false), "Knight could not mount in gallery");
                    if (view == 17) horse.makeMad();
                    worker.swing(InteractionHand.MAIN_HAND, true);
                } else if (detail.role() == MilitaryRole.ARCHER) worker.startUsingItem(InteractionHand.MAIN_HAND);
                else worker.swing(InteractionHand.MAIN_HAND, true);
            }
            if (visible && view == 6) {
                worker.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BREAD));
                worker.startUsingItem(InteractionHand.MAIN_HAND);
            }
            if (visible && view == 7) {
                var bed = BlockPos.containing(position);
                var state = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
                level.setBlockAndUpdate(bed, state.setValue(BedBlock.PART, BedPart.HEAD));
                level.setBlockAndUpdate(bed.south(), state.setValue(BedBlock.PART, BedPart.FOOT));
                worker.startSleeping(bed);
            }
            worker.setYHeadRot(0);
            worker.setYBodyRot(0);
        }
        var camera = cameraPosition(yaw);
        player.setDeltaMovement(Vec3.ZERO);
        player.teleportTo(level, camera.x, camera.y, camera.z, Set.of(), yaw, 0, true);
    }

    private static void equipArmor(br.com.kraftcity.employment.EmploymentData.Station station, String material) {
        var names = new String[]{"helmet", "chestplate", "leggings", "boots"};
        String namespace = switch (material) {
            case "wood", "stone", "emerald" -> "residenciasaldeoes";
            default -> "minecraft";
        };
        for (int index = 0; index < names.length; index++) {
            var id = net.minecraft.resources.Identifier.fromNamespaceAndPath(namespace, material + "_" + names[index]);
            var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(id);
            if (!material.equals("turtle") || index == 0) check(item != Items.AIR, "Missing armor " + id);
            station.equipment.setItem(2 + index, item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item));
        }
    }

    private static Vec3 cameraPosition(int yaw) {
        var angle = Math.toRadians(yaw);
        return CENTER.add(Math.sin(angle) * 6.3, .35, -Math.cos(angle) * 6.3);
    }

    private static void check(boolean value, String failure) {
        if (!value) throw new IllegalStateException(failure);
    }
}
