package br.com.kraftcity.test;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;

import br.com.kraftcity.KraftCity;
import br.com.kraftcity.equipment.MaterialEquipment;
import br.com.kraftcity.builder.client.BuilderArmsLayer;
import br.com.kraftcity.employment.Profession;
import br.com.residenciasaldeoes.client.ResidentAppearanceModels;
import br.com.residenciasaldeoes.data.ResidentModelType;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.phys.Vec3;
import br.com.kraftcity.industry.IndustrialTools;
import br.com.kraftcity.employment.client.WorkerPose;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.villager.Villager;
import com.mojang.blaze3d.vertex.PoseStack;
import java.io.File;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.npc.VillagerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.entity.VillagerRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.item.TrackingItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.gui.render.state.GuiItemRenderState;
import net.minecraft.client.gui.render.state.GuiRenderState;
import net.minecraft.client.renderer.state.CameraRenderState;
import net.minecraft.client.renderer.block.model.ItemTransform;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.world.item.ItemDisplayContext;
import br.com.residenciasaldeoes.client.SteveVillagerModel;
import br.com.residenciasaldeoes.client.render.ResidentVillagerRenderState;
import br.com.residenciasaldeoes.mixin.ItemRenderStateAccessor;
import br.com.residenciasaldeoes.mixin.ItemLayerTransformAccessor;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import org.joml.Matrix3x2f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class ToolVisualCheck extends Screen {
    private static final String[] CAPTURES={"materials","first-person","third-person","worker-hand","worker-animation",
        "worker-back","worker-back-side","worker-back-running","worker-back-front","commerce-pose-a","commerce-pose-b",
        "bow-draw-stages","armor-wood-stone"};
    private static final Item[] IRON={Items.IRON_SWORD,Items.IRON_AXE,Items.IRON_HOE};
    private static final Profession[] COMMERCIAL={Profession.BAKER,Profession.CONFECTIONER,Profession.GRILL_COOK};
    private static Item[] emerald(){
        return new Item[]{IndustrialTools.SWORD.get(),IndustrialTools.AXE.get(),IndustrialTools.HOE.get()};
    }

    private final Villager[] workers=new Villager[6];
    private int phase;
    private int renderedPhase=-1;

    private ToolVisualCheck(){super(Component.literal("Ferramentas"));}
    @Override public boolean isPauseScreen(){return false;}

    public static void verify(Minecraft mc){
        Item[] emerald=emerald();
        for(int i=0;i<IRON.length;i++){
            for (var hand : List.of(ItemDisplayContext.FIRST_PERSON_LEFT_HAND, ItemDisplayContext.FIRST_PERSON_RIGHT_HAND,
                    ItemDisplayContext.THIRD_PERSON_LEFT_HAND, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND)) {
                var iron = transform(resolve(mc, mc.player, new ItemStack(IRON[i]), hand));
                var green = transform(resolve(mc, mc.player, new ItemStack(emerald[i]), hand));
                check(iron.equals(green), "Iron vs emerald transform: " + hand);
            }
        }
        for(String tool:new String[]{"sword","axe","hoe"})compare(mc,"iron_"+tool,"emerald_"+tool,true);
        compare(mc,"iron_pickaxe","emerald_pickaxe",true);
        compare(mc,"iron_spear","emerald_spear",true);
        compare(mc,"iron_spear_in_hand","emerald_spear_in_hand",true);
        for(var entry:IndustrialTools.RODS.entrySet()){
            String material=IndustrialTools.NAMES[entry.getKey()];
            var rod=entry.getValue().get();
            compare(mc,"fishing_rod",material+"_fishing_rod",false);
            compare(mc,"fishing_rod_cast",material+"_fishing_rod_cast",false);
            verifyCastModel(mc,rod,material);
        }
        net.minecraft.world.item.CreativeModeTabs.tryRebuildTabContents(
                mc.level.enabledFeatures(), false, mc.level.registryAccess());
        var creative=IndustrialTools.TAB.get().getDisplayItems();
        var expected=new ArrayList<>(IndustrialTools.matrix().stream().flatMap(List::stream).toList());
        expected.add(IndustrialTools.PICKAXE.get());
        expected.add(IndustrialTools.SPEAR.get());
        expected.addAll(MaterialEquipment.bows());
        MaterialEquipment.WOOD_ARMOR.forEach(item -> expected.add(item.get()));
        MaterialEquipment.STONE_ARMOR.forEach(item -> expected.add(item.get()));
        MaterialEquipment.EMERALD_ARMOR.forEach(item -> expected.add(item.get()));
        check(creative.stream().map(ItemStack::getItem).toList().equals(expected),"Professional creative tab matrix order");
        var spear = new ItemStack(IndustrialTools.SPEAR.get());
        var spearIcon = Identifier.fromNamespaceAndPath(KraftCity.MOD_ID, "item/emerald_spear");
        check(particle(mc, mc.player, spear).contents().name().equals(spearIcon), "Emerald spear inventory model");
        for (var context : List.of(ItemDisplayContext.FIRST_PERSON_LEFT_HAND, ItemDisplayContext.FIRST_PERSON_RIGHT_HAND,
                ItemDisplayContext.THIRD_PERSON_LEFT_HAND, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND)) {
            var standard = transform(resolve(mc, mc.player, new ItemStack(Items.IRON_SPEAR), context));
            var emeraldSpear = transform(resolve(mc, mc.player, spear, context));
            check(standard.equals(emeraldSpear), "Emerald spear hand transform: " + context);
        }
        verifyMaterialBowModels(mc);
        System.out.println("TOOL_TEXTURES_AND_HAND_TRANSFORMS_PASSED");
        var screen=new ToolVisualCheck();
        for(int i=0;i<screen.workers.length;i++){
            var worker=net.minecraft.world.entity.EntityType.VILLAGER.create(mc.level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            worker.setNoAi(true);
            worker.snapTo(mc.player.getX(),mc.player.getY()-25,mc.player.getZ(),0,0);
            worker.setId(-900-i);
            mc.level.addEntity(worker);
            screen.workers[i]=worker;
        }
        screen.verifyMountedGeometry();
        screen.verifySteveToolLayer();
        screen.verifySharedRenderer();
        screen.verifyCommercialArms();
        screen.verifyVillagerShoulderTransform();
        screen.verifySleepRenderOrigin();
        screen.verifyProfessionNameTag();
        screen.verifyConstructionLabel();
        mc.setScreen(screen);
    }

    private void verifyVillagerShoulderTransform() {
        var worker = workers[0];
        var renderer = renderer(worker);
        var model = renderer.getModel();
        var expected = new PoseStack();
        model.root().translateAndRotate(expected);
        check(!expected.last().pose().equals(new org.joml.Matrix4f()), "Fixture did not use the baked villager root");
        for (var profession : List.of(Profession.FARMER, Profession.LUMBERJACK, Profession.SOLDIER,
                Profession.FISHERMAN, Profession.BAKER, Profession.CONFECTIONER, Profession.GRILL_COOK,
                Profession.AQUARIST, Profession.BUILDER)) {
            WorkerPose.receive(worker.getId(), worker.getUUID(), profession, true, true, ItemStack.EMPTY);
            var state = renderState(worker);
            state.workArms = true;
            state.building = profession == Profession.BUILDER;
            var geometry = new Geometry();
            new BuilderArmsLayer(renderer).submit(new PoseStack(), geometry, LightTexture.FULL_BRIGHT, state, 0, 0);
            check(geometry.customTransforms.size() == 2, "Worker sleeves were not submitted for " + profession);
            for (var transform : geometry.customTransforms) {
                check(transform.equals(expected.last().pose(), .0001F),
                        "Worker shoulders bypassed the villager root for " + profession);
            }
        }
        WorkerPose.receive(worker.getId(), worker.getUUID(), Profession.FARMER, false, ItemStack.EMPTY);
        var geometry = new Geometry();
        new BuilderArmsLayer(renderer).submit(new PoseStack(), geometry, LightTexture.FULL_BRIGHT, renderState(worker), 0, 0);
        check(geometry.customTransforms.isEmpty(), "Idle resident retained the extended sleeves");
        System.out.println("VILLAGER_WORK_ARMS_USE_MODEL_ROOT_PASSED");
    }

    private void verifyProfessionNameTag() {
        var worker = workers[0];
        var renderer = renderer(worker);
        var state = renderState(worker);
        state.nameTag = Component.literal("Aldeão");
        state.nameTagAttachment = new Vec3(0, 2.3, 0);
        var camera = new CameraRenderState();
        var geometry = new Geometry();
        WorkerPose.receive(worker.getId(), worker.getUUID(), Profession.FARMER, true, false, ItemStack.EMPTY);
        renderer.submit(state, new PoseStack(), geometry, camera);
        check(geometry.nameTags.equals(List.of("Aldeão", "(Fazendeiro)"))
                && geometry.nameTagRows.equals(List.of(0, 10)), "Missing or displaced resident profession subtitle");

        geometry.nameTags.clear();
        geometry.nameTagRows.clear();
        WorkerPose.receive(worker.getId(), worker.getUUID(), Profession.LUMBERJACK, true, false, ItemStack.EMPTY);
        renderer.submit(state, new PoseStack(), geometry, camera);
        check(geometry.nameTags.equals(List.of("Aldeão", "(Lenhador)")), "Profession subtitle did not update");
        geometry.nameTags.clear();
        WorkerPose.receive(worker.getId(), worker.getUUID(), null, false, false, ItemStack.EMPTY);
        renderer.submit(state, new PoseStack(), geometry, camera);
        check(geometry.nameTags.equals(List.of("Aldeão")), "Unemployed villager retained a profession subtitle");
        System.out.println("RESIDENT_PROFESSION_NAME_TAG_PASSED");
    }

    private void verifyConstructionLabel() {
        var mc = Minecraft.getInstance();
        var scene = new net.minecraft.client.renderer.state.LevelRenderState();
        var camera = scene.cameraRenderState;
        camera.pos = mc.player.position();
        camera.orientation = new org.joml.Quaternionf();
        var label = new net.minecraft.nbt.CompoundTag();
        label.putString("name", "Obra de teste");
        label.putInt("done", 3);
        label.putInt("total", 8);
        label.putDouble("labelX", camera.pos.x);
        label.putDouble("labelY", camera.pos.y + 1);
        label.putDouble("labelZ", camera.pos.z + 3);
        var message = new net.minecraft.nbt.CompoundTag();
        message.putString("type", "works");
        message.putString("dimension", mc.level.dimension().identifier().toString());
        var jobs = new net.minecraft.nbt.ListTag();
        jobs.add(label);
        message.put("jobs", jobs);
        var geometry = new Geometry();
        try {
            br.com.kraftcity.builder.client.BuilderClient.receive(message);
            br.com.kraftcity.builder.client.BuilderClient.extract(scene, geometry, null);
            check(geometry.labels.equals(List.of("Obra de teste", "37%")), "Construction title or progress was not submitted");
            check(geometry.customTransforms.size() == 1 && geometry.customTransforms.getFirst().m00() > 0,
                    "Construction label used a mirrored billboard");
            check(geometry.vertices.size() == 24, "Progress bar contains unexpected geometry");
            for (int i = 0; i < 24; i += 4) {
                var a = geometry.vertices.get(i);
                var b = geometry.vertices.get(i + 2);
                for (int j = 0; j < i; j += 4) {
                    var c = geometry.vertices.get(j);
                    var d = geometry.vertices.get(j + 2);
                    double width = Math.min(Math.max(a.x,b.x), Math.max(c.x,d.x)) - Math.max(Math.min(a.x,b.x), Math.min(c.x,d.x));
                    double height = Math.min(Math.max(a.y,b.y), Math.max(c.y,d.y)) - Math.max(Math.min(a.y,b.y), Math.min(c.y,d.y));
                    check(width < 1e-6 || height < 1e-6, "Progress bar has overlapping coplanar faces");
                }
            }
        } finally {
            message.put("jobs", new net.minecraft.nbt.ListTag());
            br.com.kraftcity.builder.client.BuilderClient.receive(message);
        }
        System.out.println("BUILDER_WORLD_LABEL_AND_BAR_PASSED");
    }

    private void verifySleepRenderOrigin() {
        var worker = workers[5];
        var level = worker.level();
        var bed = Minecraft.getInstance().player.blockPosition().above(5);
        var original = level.getBlockState(bed);
        var head = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.PART, BedPart.HEAD)
                .setValue(BedBlock.FACING, Direction.NORTH);
        var renderer = renderer(worker);
        var state = (ResidentVillagerRenderState) renderer.createRenderState();
        try {
            level.setBlock(bed, head, 3);
            worker.startSleeping(bed);
            worker.xo = bed.getX() + 1.5;
            worker.yo = bed.getY() + .125;
            worker.zo = bed.getZ() + 1.5;
            for (float partialTick : new float[]{0F, .25F, .75F, 1F}) {
                renderer.extractRenderState(worker, state, partialTick);
                check(state.hasPose(Pose.SLEEPING) && state.bedOrientation == Direction.NORTH,
                        "Sleep render lost the synchronized bed orientation");
                check(state.x == bed.getX() + .5 && state.y == bed.getY() + .6875 && state.z == bed.getZ() + .5,
                        "Sleeping model still used the previous walking position");
            }
            worker.stopSleeping();
            renderer.extractRenderState(worker, state, 1F);
            check(!state.hasPose(Pose.SLEEPING), "Reused render state retained sleeping pose after waking");
        } finally {
            level.setBlock(bed, original, 3);
        }
        System.out.println("RESIDENT_SLEEP_RENDER_ON_BED_FIRST_FRAME_PASSED");
    }

    private void verifyCommercialArms(){
        var worker=workers[0];
        var right=new ModelPart(List.of(),Map.of());
        var left=new ModelPart(List.of(),Map.of());
        var steve=ResidentAppearanceModels.steveModel();
        for(var profession:COMMERCIAL){
            WorkerPose.receive(worker.getId(),worker.getUUID(),profession,true,true,ItemStack.EMPTY);
            BuilderArmsLayer.poseArms(worker,right,left,0,0,0,false);
            float rightFirst=right.xRot,leftFirst=left.xRot;
            var state0 = renderState(worker);
            state0.ageInTicks = 0;
            steve.setupAnim(state0);
            check(Math.abs(steve.playerModel().rightArm.xRot-rightFirst)<.001F&&Math.abs(steve.playerModel().leftArm.xRot-leftFirst)<.001F,
                "First production pose differs between models: "+profession);
            BuilderArmsLayer.poseArms(worker,right,left,0,0,5,false);
            var state5 = renderState(worker);
            state5.ageInTicks = 5;
            steve.setupAnim(state5);
            check(Math.abs(steve.playerModel().rightArm.xRot-right.xRot)<.001F&&Math.abs(steve.playerModel().leftArm.xRot-left.xRot)<.001F,
                "Second production pose differs between models: "+profession);
            check(Math.abs(rightFirst-right.xRot)>.2F,"Production right arm stayed still: "+profession);
            check(profession==Profession.GRILL_COOK?leftFirst==0&&left.xRot==0:Math.abs(leftFirst-left.xRot)>.1F,
                "Incorrect production left arm movement: "+profession);
        }
        WorkerPose.receive(worker.getId(),worker.getUUID(),Profession.GRILL_COOK,true,false,ItemStack.EMPTY);
        BuilderArmsLayer.poseArms(worker,right,left,0,0,5,false);
        var idle = renderState(worker);
        idle.ageInTicks = 5;
        steve.setupAnim(idle);
        check(right.xRot==0&&left.xRot==0&&steve.playerModel().rightArm.xRot==0&&steve.playerModel().leftArm.xRot==0,
            "Commercial production pose lingered while idle");
        System.out.println("COMMERCIAL_VILLAGER_AND_STEVE_PRODUCTION_ARMS_PASSED");
    }

    private void verifyMountedGeometry(){
        Villager worker=workers[0];
        ModelPart origin=new ModelPart(List.of(),Map.of());
        for(Item item:new Item[]{Items.IRON_HOE,IndustrialTools.HOE.get(),Items.IRON_AXE,Items.IRON_SWORD,
            Items.SHEARS,Items.FISHING_ROD,IndustrialTools.RODS.get(3).get(),
            IndustrialTools.RODS.get(IndustrialTools.STONE).get(),Items.IRON_PICKAXE,Items.BOW,Items.CROSSBOW,Items.TRIDENT}){
            var stack=new ItemStack(item);
            worker.setItemSlot(EquipmentSlot.MAINHAND,stack);
            var held=new Geometry();
            BuilderArmsLayer.renderTool(new PoseStack(), held, LightTexture.FULL_BRIGHT, renderState(worker), origin);
            WorkerPose.receive(worker.getId(),worker.getUUID(),true,true,stack);
            var inactive=new Geometry();
            BuilderArmsLayer.renderBack(new PoseStack(), inactive, LightTexture.FULL_BRIGHT, renderState(worker), origin,3.5F);
            check(inactive.vertices.isEmpty(),"Working tool rendered on the back");
            worker.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
            WorkerPose.receive(worker.getId(),worker.getUUID(),true,false,stack);
            for(float rear:new float[]{2F,2.25F,3.5F}){
                var stowed=new Geometry();
                BuilderArmsLayer.renderBack(new PoseStack(), stowed, LightTexture.FULL_BRIGHT, renderState(worker), origin,rear);
                check(!held.vertices.isEmpty()&&held.vertices.size()==stowed.vertices.size(),"Tool vertex count differs: "+item);
                for(int i=0;i<held.vertices.size();i++){
                    int next=i%4==3?i-3:i+1;
                    var vertex=stowed.vertices.get(i);
                    check(Math.abs(held.vertices.get(i).distanceToSqr(held.vertices.get(next))
                        -vertex.distanceToSqr(stowed.vertices.get(next)))<1e-6,"Mounted tool scale differs: "+item);
                    check(vertex.z>=rear/16D && vertex.z<(rear+2)/16D,"Mounted tool clips or floats: "+item);
                }
            }
        }
        System.out.println("WORKER_BACK_TOOL_GEOMETRY_PASSED");
    }

    private void verifySteveToolLayer(){
        var worker=workers[1];
        var renderer = renderer(worker);
        var vanilla = renderer.getModel();
        var steve = ResidentAppearanceModels.steveModel();
        var selected = new net.minecraft.client.model.EntityModel<?>[]{vanilla};
        var layer = new br.com.residenciasaldeoes.client.SteveWorkerToolLayer(() -> {
            @SuppressWarnings("unchecked")
            var model = (net.minecraft.client.model.EntityModel<net.minecraft.client.renderer.entity.state.VillagerRenderState>) selected[0];
            return model;
        });
        var traditional = new BuilderArmsLayer(renderer);
        var beekeeper=br.com.kraftcity.employment.Profession.BEEKEEPER;
        WorkerPose.receive(worker.getId(),worker.getUUID(),beekeeper,true,ItemStack.EMPTY);
        var emptyHand=new Geometry();
        traditional.submit(new PoseStack(), emptyHand, LightTexture.FULL_BRIGHT, renderState(worker), 0, 0);
        check(!emptyHand.vertices.isEmpty(),"Traditional beekeeper arms missing");
        selected[0] = steve;
        var emptySteveHand=new Geometry();
        layer.submit(new PoseStack(), emptySteveHand, LightTexture.FULL_BRIGHT, renderState(worker), 0, 0);
        check(emptySteveHand.vertices.isEmpty(),"Steve beekeeper drew equipment with an empty hand");
        for(Item item:new Item[]{Items.SHEARS,Items.GLASS_BOTTLE,Items.POPPY}){
            var stack=new ItemStack(item);
            worker.setItemSlot(EquipmentSlot.MAINHAND,stack);
            WorkerPose.receive(worker.getId(),worker.getUUID(),beekeeper,true,ItemStack.EMPTY);
            var wrongModel=new Geometry();
            selected[0] = vanilla;
            layer.submit(new PoseStack(), wrongModel, LightTexture.FULL_BRIGHT, renderState(worker), 0, 0);
            check(wrongModel.vertices.isEmpty(),"Steve layer drew on VillagerModel");
            var held=new Geometry();
            selected[0] = steve;
            layer.submit(new PoseStack(), held, LightTexture.FULL_BRIGHT, renderState(worker), 0, 0);
            check(!held.vertices.isEmpty(),"Steve held item missing: "+item);
            var traditionalHeld=new Geometry();
            traditional.submit(new PoseStack(), traditionalHeld, LightTexture.FULL_BRIGHT, renderState(worker), 0, 0);
            check(traditionalHeld.vertices.size()>emptyHand.vertices.size(),"Traditional held item missing: "+item);
        }
        worker.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
        WorkerPose.receive(worker.getId(),worker.getUUID(),true,false,new ItemStack(Items.SHEARS));
        var stowed=new Geometry();
        layer.submit(new PoseStack(), stowed, LightTexture.FULL_BRIGHT, renderState(worker), 0, 0);
        check(!stowed.vertices.isEmpty(),"Steve back-mounted shears missing");
        WorkerPose.receive(worker.getId(),worker.getUUID(),true,false,ItemStack.EMPTY);
        System.out.println("STEVE_TOOL_LAYER_MODEL_SWAP_PASSED");
    }

    private void verifySharedRenderer(){
        var steve=workers[2];
        var traditional=workers[3];
        var renderer = renderer(steve);
        net.minecraft.client.renderer.entity.LivingEntityRenderer<?, ?, ?> shared = renderer;
        var initial = shared.getModel();
        var seen = new boolean[2];
        var camera = new CameraRenderState();
        var geometry = new Geometry();
        var bus = net.neoforged.neoforge.common.NeoForge.EVENT_BUS;
        java.util.function.Consumer<RenderLivingEvent.Pre> listener = event -> {
            if (!(event.getRenderState() instanceof ResidentVillagerRenderState resident)) return;
            if (resident.villager == steve) {
                check(shared.getModel() instanceof SteveVillagerModel,
                    "Selected Steve resident received the traditional model");
                renderer.submit(renderState(traditional), new PoseStack(), geometry, camera);
                check(seen[1] && shared.getModel() instanceof SteveVillagerModel,
                    "Nested traditional render did not restore the outer Steve model");
                ResidentAppearanceModels.set(steve.getUUID(), ResidentModelType.VILLAGER);
                seen[0] = true;
                event.setCanceled(true);
                return;
            }
            if (resident.villager == traditional) {
                check(shared.getModel() == initial, "Traditional villager inherited a Steve model");
                seen[1] = true;
                event.setCanceled(true);
                return;
            }
        };
        bus.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, false, RenderLivingEvent.Pre.class, listener);
        ResidentAppearanceModels.set(steve.getUUID(), ResidentModelType.STEVE);
        try {
            renderer.submit(renderState(steve), new PoseStack(), geometry, camera);
            check(seen[0] && shared.getModel() == initial, "Canceled render retained a Steve model after profile changed");
        } finally {
            bus.unregister(listener);
            ResidentAppearanceModels.clear(steve.getUUID());
        }
        System.out.println("VILLAGER_SHARED_RENDERER_STATE_PASSED");
    }

    private static VillagerRenderer renderer(Villager worker) {
        return (VillagerRenderer) Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(worker);
    }

    private static ResidentVillagerRenderState renderState(Villager worker) {
        var renderer = renderer(worker);
        var state = (ResidentVillagerRenderState) renderer.createRenderState();
        renderer.extractRenderState(worker, state, 1);
        return state;
    }

    private static final class Geometry extends SubmitNodeStorage implements VertexConsumer {
        private final List<Vec3> vertices = new ArrayList<>();
        private final List<String> nameTags = new ArrayList<>();
        private final List<Integer> nameTagRows = new ArrayList<>();
        private final List<String> labels = new ArrayList<>();

        @Override public void submitText(PoseStack poses, float x, float y, net.minecraft.util.FormattedCharSequence text,
                boolean shadow, Font.DisplayMode mode, int light, int color, int background, int outline) {
            StringBuilder value = new StringBuilder();
            text.accept((index, style, codepoint) -> { value.appendCodePoint(codepoint); return true; });
            labels.add(value.toString());
        }


        @Override public void submitNameTag(PoseStack poses, Vec3 attachment, int row, Component name,
                boolean throughWalls, int light, double distance, CameraRenderState camera) {
            nameTags.add(name.getString());
            nameTagRows.add(row);
        }

        private final List<org.joml.Matrix4f> customTransforms = new ArrayList<>();

        @Override public void submitItem(PoseStack poses, ItemDisplayContext display, int light, int overlay, int outline,
                int[] tints, List<BakedQuad> quads, RenderType type, ItemStackRenderState.FoilType foil) {
            for (var quad : quads) {
                for (int index = 0; index < 4; index++) {
                    var position = poses.last().pose().transformPosition(quad.position(index), new Vector3f());
                    addVertex(position.x, position.y, position.z);
                }
            }
        }

        @Override public <S> void submitModel(Model<? super S> model, S state, PoseStack poses, RenderType type,
                int light, int overlay, int tint, TextureAtlasSprite sprite, int outline,
                net.minecraft.client.renderer.feature.ModelFeatureRenderer.CrumblingOverlay crumbling) {
            model.setupAnim(state);
            model.renderToBuffer(poses, this, light, overlay, tint);
        }

        @Override public void submitModelPart(ModelPart part, PoseStack poses, RenderType type, int light, int overlay,
                TextureAtlasSprite sprite, boolean sheeted, boolean foil, int tint,
                net.minecraft.client.renderer.feature.ModelFeatureRenderer.CrumblingOverlay crumbling, int outline) {
            part.render(poses, this, light, overlay, tint);
        }

        @Override public void submitCustomGeometry(PoseStack poses, RenderType type, SubmitNodeCollector.CustomGeometryRenderer geometry) {
            customTransforms.add(new org.joml.Matrix4f(poses.last().pose()));
            geometry.render(poses.last(), this);
        }

        @Override public VertexConsumer addVertex(float x, float y, float z) {
            vertices.add(new Vec3(x, y, z));
            return this;
        }

        @Override public VertexConsumer setColor(int r, int g, int b, int a) { return this; }
        @Override public VertexConsumer setColor(int color) { return this; }
        @Override public VertexConsumer setUv(float u, float v) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
        @Override public VertexConsumer setLineWidth(float width) { return this; }
    }

    private static ItemStackRenderState resolve(Minecraft mc, net.minecraft.world.entity.LivingEntity owner,
            ItemStack stack, ItemDisplayContext context) {
        var state = new ItemStackRenderState();
        mc.getItemModelResolver().updateForLiving(state, stack, context, owner);
        return state;
    }

    private static ItemTransform transform(ItemStackRenderState state) {
        return ((ItemLayerTransformAccessor)(Object)((ItemRenderStateAccessor) state).kraftcity$firstLayer()).kraftcity$itemTransform();
    }

    static TextureAtlasSprite particle(Minecraft mc, net.minecraft.world.entity.LivingEntity owner, ItemStack stack) {
        var state = resolve(mc, owner, stack, ItemDisplayContext.GUI);
        return java.util.Objects.requireNonNull(state.pickParticleIcon(net.minecraft.util.RandomSource.create(0)));
    }

    private static void verifyCastModel(Minecraft mc,Item rod,String material){
        var player=mc.player;
        int slot=player.getInventory().getSelectedSlot();
        var prior=player.getInventory().getItem(slot);
        var priorHook=player.fishing;
        var stack=new ItemStack(rod);
        try{
            player.getInventory().setItem(slot,stack);
            player.fishing=new net.minecraft.world.entity.projectile.FishingHook(player,mc.level,0,0);
            var sprite=particle(mc, player, stack);
            check(sprite.contents().name().equals(Identifier.fromNamespaceAndPath(KraftCity.MOD_ID,"item/"+material+"_fishing_rod_cast")),
                "Cast did not select the loaded rod model: "+material);
        }finally{
            player.fishing=priorHook;
            player.getInventory().setItem(slot,prior);
        }
    }

    private static void compare(Minecraft mc,String source,String variant,boolean preserveBrown){
        var atlas=mc.getAtlasManager().getAtlasOrThrow(net.minecraft.data.AtlasIds.ITEMS);
        TextureAtlasSprite a=atlas.getSprite(Identifier.fromNamespaceAndPath("minecraft","item/"+source));
        TextureAtlasSprite b=atlas.getSprite(Identifier.fromNamespaceAndPath(KraftCity.MOD_ID,"item/"+variant));
        TextureAtlasSprite mask=source.startsWith("iron_")
            ?atlas.getSprite(Identifier.fromNamespaceAndPath("minecraft","item/diamond_"+source.substring("iron_".length()))):a;
        check(a.contents().width()==b.contents().width()&&a.contents().height()==b.contents().height(),"Sprite dimensions "+variant);
        boolean changed=false;
        for(int y=0;y<a.contents().height();y++)for(int x=0;x<a.contents().width();x++){
            int original=br.com.kraftcity.client.GeneratedTextures.pixelAbgr(a.contents().getOriginalImage(), x, y),pixel=br.com.kraftcity.client.GeneratedTextures.pixelAbgr(b.contents().getOriginalImage(), x, y);
            check((original>>>24)==(pixel>>>24),"Sprite silhouette "+variant+" at "+x+","+y);
            if((original>>>24)==0)continue;
            int red=original&255,green=(original>>>8)&255,blue=(original>>>16)&255;
            int region=br.com.kraftcity.client.GeneratedTextures.pixelAbgr(mask.contents().getOriginalImage(), x, y);
            int regionRed=region&255,regionGreen=(region>>>8)&255,regionBlue=(region>>>16)&255;
            if(preserveBrown&&regionRed>regionGreen&&regionGreen>regionBlue)
                check(original==pixel,"Handle color "+variant+" at "+x+","+y);
            if(!preserveBrown&&!(red>green&&green>blue))check(original==pixel,"Rod line or hook "+variant);
            if(source.equals("shears")&&red==66&&green==66&&blue==66)check(original==pixel,"Shears outline "+variant);
            changed|=original!=pixel;
        }
        check(changed,"Sprite has no material color: "+variant);
    }

    private static void check(boolean condition,String message){
        if(!condition)throw new IllegalStateException(message);
    }

    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        if(phase>=9){
            if(phase==11)renderMaterialBows(graphics);
            else if(phase==12)renderMaterialArmor(graphics);
            else renderCommercialPoses(graphics);
            renderedPhase=phase;
            return;
        }
        if(phase!=0){
            renderComparison(graphics);
            renderedPhase=phase;
            return;
        }
        graphics.drawCenteredString(font,title,width/2,height/2-60,0xFFFFFFFF);
        Item[] emerald=emerald();
        graphics.drawCenteredString(font,Component.literal("Ferro"),width/2-54,height/2-42,0xFFFFFFFF);
        graphics.drawCenteredString(font,Component.literal("Esmeralda"),width/2+54,height/2-42,0xFFFFFFFF);
        for(int i=0;i<IRON.length;i++){
            graphics.renderItem(new ItemStack(IRON[i]),width/2-62,height/2-27+i*23);
            graphics.renderItem(new ItemStack(emerald[i]),width/2+46,height/2-27+i*23);
        }
        drawRow(graphics, IndustrialTools.matrix().get(3),height/2+52);
        drawRow(graphics, IndustrialTools.matrix().get(4),height/2+76);
        renderedPhase=phase;
    }

    private static final int[] DRAW_TICKS={0,3,14,20};
    private static final String[] BOW_LABELS={"Madeira","Pedra","Ferro","Ouro","Esmeralda","Diamante","Netherita"};
    private static final List<EquipmentSlot> ARMOR_SLOTS=
        List.of(EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET);

    // A real client-side LivingEntity supplies each draw state without waiting for a network packet.
    private static final class DrawingVillager extends Villager {
        private ItemStack bow=ItemStack.EMPTY;
        private int ticks;
        DrawingVillager(Minecraft mc){
            super(net.minecraft.world.entity.EntityType.VILLAGER,mc.level);
            setId(-950);
        }
        @Override public ItemStack getUseItem(){return ticks==0?ItemStack.EMPTY:bow;}
        @Override public boolean isUsingItem(){return ticks!=0;}
        @Override public int getUseItemRemainingTicks(){return bow.getUseDuration(this)-ticks;}
    }

    private static void verifyMaterialBowModels(Minecraft mc){
        var holder=new DrawingVillager(mc);
        for(var item:MaterialEquipment.bows()){
            var id=net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item);
            var bow=new ItemStack(item);
            holder.bow=bow;
            for(int i=0;i<DRAW_TICKS.length;i++){
                holder.ticks=DRAW_TICKS[i];
                var sprite = particle(mc, holder, bow);
                String frame=i==0?"":"_pulling_"+(i-1);
                check(sprite.contents().name().equals(Identifier.fromNamespaceAndPath(id.getNamespace(),"item/"+id.getPath()+frame)),
                    "Wrong sprite for "+id+" at pull tick "+holder.ticks+": "+sprite.contents().name());
                check(sprite.contents().width()==16&&sprite.contents().height()==16,"Wrong bow texture dimensions");
            }
            holder.ticks=0;
            check(particle(mc, holder, bow).contents().name().getPath()
                .equals("item/"+id.getPath()),"Released bow kept its draw state");
        }
        System.out.println("SEVEN_BOWS_CLIENT_DRAW_AND_RELEASE_PASSED");
    }

    private void renderMaterialBows(GuiGraphics graphics){
        var holder=new DrawingVillager(minecraft);
        var bows=MaterialEquipment.bows();
        graphics.drawCenteredString(font,Component.literal("Arcos por material"),width/2,height/2-108,0xFFFFFFFF);
        for(int i=0;i<bows.size();i++){
            int x=width/2-174+i*57;
            var bow=new ItemStack(bows.get(i));
            holder.bow=bow;
            graphics.drawCenteredString(font,Component.literal(BOW_LABELS[i]),x,height/2-87,0xFFFFFFFF);
            for(int stage=0;stage<DRAW_TICKS.length;stage++){
                holder.ticks=DRAW_TICKS[stage];
                graphics.pose().pushMatrix().translate(x, height/2-60+stage*43).scale(2);
                graphics.renderItem(holder, bow, -8, -8, 0);
                graphics.pose().popMatrix();
            }
        }
    }

    private void renderMaterialArmor(GuiGraphics graphics){
        var sets=List.of(MaterialEquipment.WOOD_ARMOR,MaterialEquipment.STONE_ARMOR,MaterialEquipment.EMERALD_ARMOR);
        var names=List.of("Madeira","Pedra","Esmeralda");
        graphics.drawCenteredString(font,Component.literal("Armaduras do Soldado"),width/2,height/2-100,0xFFFFFFFF);
        for(int material=0;material<sets.size();material++){
            for(int model=0;model<2;model++){
                int column=material*2+model;
                var worker=workers[column];
                ResidentAppearanceModels.set(worker.getUUID(),model==0?ResidentModelType.VILLAGER:ResidentModelType.STEVE);
                WorkerPose.receive(worker.getId(),worker.getUUID(),Profession.SOLDIER,true,false,ItemStack.EMPTY);
                for(int slot=0;slot<ARMOR_SLOTS.size();slot++)
                    worker.setItemSlot(ARMOR_SLOTS.get(slot),new ItemStack(sets.get(material).get(slot).get()));
                worker.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
                worker.setItemSlot(EquipmentSlot.OFFHAND,ItemStack.EMPTY);
                int x=width/2-200+column*80;
                graphics.drawCenteredString(font,Component.literal(names.get(material)),x,height/2-78,0xFFFFFFFF);
                graphics.drawCenteredString(font,Component.literal(model==0?"Villager":"Steve"),x,height/2-66,0xFFE0E0E0);
                renderMountedWorker(graphics, worker,x,height/2+37,205F);
                for(int slot=0;slot<ARMOR_SLOTS.size();slot++)
                    graphics.renderItem(new ItemStack(sets.get(material).get(slot).get()),x-34+slot*17,height/2+56);
            }
        }
    }

    private void renderCommercialPoses(GuiGraphics graphics){
        for(int i=0;i<COMMERCIAL.length;i++){
            int x=width/2+(i-1)*145;
            var profession=COMMERCIAL[i];
            graphics.drawCenteredString(font,Component.literal(profession.label),x,height/2-95,0xFFFFFFFF);
            for(int j=0;j<2;j++){
                var worker=workers[i*2+j];
                ResidentAppearanceModels.set(worker.getUUID(),j==0?ResidentModelType.VILLAGER:ResidentModelType.STEVE);
                worker.tickCount=phase==9?0:5;
                worker.walkAnimation.stop();
                worker.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
                WorkerPose.receive(worker.getId(),worker.getUUID(),profession,true,true,ItemStack.EMPTY);
                renderMountedWorker(graphics, worker,x+(j==0?-32:32),height/2+55,220F);
            }
        }
    }

    private void drawRow(GuiGraphics graphics, List<Item> items,int y){
        int x=width/2-77;
        for(var item:items){
            graphics.renderItem(new ItemStack(item),x,y);
            x+=23;
        }
    }

    private void renderComparison(GuiGraphics graphics){
        String label=switch(phase){
            case 1->"Primeira pessoa";
            case 2->"Terceira pessoa";
            case 3->"Trabalhador com a ferramenta na mão";
            case 4->"Animação de trabalho";
            case 5->"Ferramentas nas costas";
            case 6->"Vista lateral durante a caminhada";
            case 7->"Vista traseira durante a corrida";
            default->"Vista frontal";
        };
        graphics.drawCenteredString(font,Component.literal(label),width/2,height/2-105,0xFFFFFFFF);
        var green=emerald();
        Item[] stowed={IndustrialTools.HOE.get(),IndustrialTools.AXE.get(),IndustrialTools.SWORD.get(),
            Items.SHEARS,IndustrialTools.RODS.get(3).get(),Items.IRON_PICKAXE};
        if(phase<3){
            var view=phase==1?ItemDisplayContext.FIRST_PERSON_RIGHT_HAND:ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
            var shears=new ItemStack(Items.SHEARS);
            var stoneRod=new ItemStack(IndustrialTools.RODS.get(IndustrialTools.STONE).get());
            renderTool(graphics, shears, view, width/2-35,height/2+77);
            renderTool(graphics, stoneRod, view, width/2+35,height/2+77);
        }
        for(int i=0;i<IRON.length;i++){
            int x=width/2-150+i*108,y=height/2;
            var ironStack=new ItemStack(IRON[i]);
            var emeraldStack=new ItemStack(green[i]);
            if(phase<3){
                var view=phase==1?ItemDisplayContext.FIRST_PERSON_RIGHT_HAND:ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
                renderTool(graphics, ironStack, view, x,y);
                renderTool(graphics, emeraldStack, view, x+54,y);
            }else if(phase<=5){
                renderWorker(graphics, workers[i*2],ironStack,x,y+42);
                renderWorker(graphics, workers[i*2+1],emeraldStack,x+54,y+42);
            }else{
                renderWorker(graphics, workers[i*2],new ItemStack(stowed[i*2]),x,y+42);
                renderWorker(graphics, workers[i*2+1],new ItemStack(stowed[i*2+1]),x+54,y+42);
            }
        }
    }

    private void renderTool(GuiGraphics graphics, ItemStack stack, ItemDisplayContext view, int x, int y) {
        var state = new TrackingItemStackRenderState();
        minecraft.getItemModelResolver().updateForLiving(state, stack, view, minecraft.player);
        var placement = new Matrix3x2f(graphics.pose()).translate(x, y).scale(3.5F);
        try {
            var field = GuiGraphics.class.getDeclaredField("guiRenderState");
            field.setAccessible(true);
            ((GuiRenderState) field.get(graphics)).submitItem(new GuiItemRenderState(stack.getHoverName().getString(), placement, state, -8, -8, null));
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Could not submit the resolved hand model", error);
        }
    }

    private void renderWorker(GuiGraphics graphics, Villager worker, ItemStack item, int x, int y) {
        boolean held = phase < 5;
        ResidentAppearanceModels.set(worker.getUUID(), phase >= 6 && worker.getId() % 2 != 0
            ? ResidentModelType.STEVE : ResidentModelType.VILLAGER);
        float stride = phase == 6 ? .45F : phase == 7 ? .95F : 0;
        worker.walkAnimation.stop();
        worker.walkAnimation.update(stride, 1, 1);
        worker.setItemSlot(EquipmentSlot.MAINHAND, held ? item : ItemStack.EMPTY);
        WorkerPose.receive(worker.getId(), worker.getUUID(), true, held, held ? ItemStack.EMPTY : item);
        if (phase == 4 && !worker.swinging) {
            worker.swing(net.minecraft.world.InteractionHand.MAIN_HAND, false);
            for (int tick = 0; tick < 3; tick++) worker.baseTick();
        }
        float facing = held ? 200 : switch (phase) { case 6 -> 270; case 8 -> 180; default -> 12; };
        renderMountedWorker(graphics, worker, x, y, facing);
    }

    private void renderMountedWorker(GuiGraphics graphics, Villager worker, int x, int y, float facing) {
        worker.setYRot(facing);
        worker.yBodyRot = worker.yBodyRotO = facing;
        worker.yHeadRot = worker.yHeadRotO = facing;
        var state = renderState(worker);
        var rotation = new Quaternionf().rotateZ((float) Math.PI);
        graphics.submitEntityRenderState(state, 34, new Vector3f(0, state.boundingBoxHeight / 2, 0), rotation, null,
            x-42, y-86, x+42, y+6);
    }

    public static void captureRenderedPhase(Minecraft mc){
        if(!(mc.screen instanceof ToolVisualCheck screen)||screen.renderedPhase!=screen.phase)return;
        String name=CAPTURES[screen.phase];
        Screenshot.grab(new File("../build"),"visual-tool-"+name+".png",mc.getMainRenderTarget(), 1, message->{});
        if(screen.phase==12)System.out.println("SOLDIER_WOOD_STONE_ARMOR_BOTH_MODELS_CAPTURED");
        if(++screen.phase==CAPTURES.length){
            for(var worker:screen.workers){
                ResidentAppearanceModels.set(worker.getUUID(),ResidentModelType.VILLAGER);
                mc.level.removeEntity(worker.getId(),Entity.RemovalReason.DISCARDED);
            }
            mc.setScreen(null);
        }
    }
}
