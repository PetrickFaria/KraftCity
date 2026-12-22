package br.com.kraftcity.test;

import br.com.kraftcity.KraftCity;
import br.com.kraftcity.equipment.MaterialEquipment;
import br.com.kraftcity.builder.client.BuilderArmsLayer;
import br.com.kraftcity.employment.Profession;
import br.com.residenciasaldeoes.client.ResidentAppearanceModels;
import br.com.residenciasaldeoes.data.ResidentModelType;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.phys.Vec3;
import br.com.kraftcity.industry.IndustrialTools;
import br.com.kraftcity.employment.client.WorkerPose;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.villager.Villager;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Vector3f;
import java.io.File;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.model.cuboid.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.InventoryMenu;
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
            var iron=mc.getItemRenderer().getModel(new ItemStack(IRON[i]),mc.level,mc.player,0).getTransforms();
            var green=mc.getItemRenderer().getModel(new ItemStack(emerald[i]),mc.level,mc.player,0).getTransforms();
            for(var hand:new ItemTransforms.TransformType[]{ItemTransforms.TransformType.FIRST_PERSON_LEFT_HAND,
                ItemTransforms.TransformType.FIRST_PERSON_RIGHT_HAND,ItemTransforms.TransformType.THIRD_PERSON_LEFT_HAND,
                ItemTransforms.TransformType.THIRD_PERSON_RIGHT_HAND}){
                var a=iron.getTransform(hand);
                var b=green.getTransform(hand);
                check(a.rotation.equals(b.rotation)&&a.translation.equals(b.translation)&&a.scale.equals(b.scale),"Iron vs emerald transform: "+hand);
            }
        }
        for(String tool:new String[]{"sword","axe","hoe"})compare(mc,"iron_"+tool,"emerald_"+tool,true);
        compare(mc,"iron_pickaxe","emerald_pickaxe",true);
        for(var entry:IndustrialTools.SHEARS.entrySet())
            compare(mc,"shears",IndustrialTools.NAMES[entry.getKey()]+"_shears",true);
        for(var entry:IndustrialTools.RODS.entrySet()){
            String material=IndustrialTools.NAMES[entry.getKey()];
            var cast=Identifier.parse("cast");
            var rod=entry.getValue().get();
            check(net.minecraft.client.renderer.item.ItemProperties.getProperty(rod,cast)!=null,"Missing cast predicate: "+material);
            compare(mc,"fishing_rod",material+"_fishing_rod",false);
            compare(mc,"fishing_rod_cast",material+"_fishing_rod_cast",false);
            verifyCastModel(mc,rod,material);
        }
        var creative=IndustrialTools.TAB.get().getDisplayItems();
        var expected=new ArrayList<>(IndustrialTools.matrix().stream().flatMap(List::stream).toList());
        expected.add(IndustrialTools.PICKAXE.get());
        expected.addAll(MaterialEquipment.bows());
        MaterialEquipment.WOOD_ARMOR.forEach(item -> expected.add(item.get()));
        MaterialEquipment.STONE_ARMOR.forEach(item -> expected.add(item.get()));
        MaterialEquipment.EMERALD_ARMOR.forEach(item -> expected.add(item.get()));
        check(creative.stream().map(ItemStack::getItem).toList().equals(expected),"Professional creative tab matrix order");
        verifyMaterialBowModels(mc);
        System.out.println("TOOL_TEXTURES_AND_HAND_TRANSFORMS_PASSED");
        var screen=new ToolVisualCheck();
        for(int i=0;i<screen.workers.length;i++){
            var worker=net.minecraft.world.entity.EntityTypes.VILLAGER.create(mc.level, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
            worker.setNoAi(true);
            worker.moveTo(mc.player.getX(),mc.player.getY()-25,mc.player.getZ(),0,0);
            mc.level.putNonPlayerEntity(-900-i,worker);
            screen.workers[i]=worker;
        }
        screen.verifyMountedGeometry();
        screen.verifySteveToolLayer();
        screen.verifySharedRenderer();
        screen.verifyCommercialArms();
        mc.gui.setScreen(screen);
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
            steve.setupAnim(worker,0,0,0,0,0);
            check(Math.abs(steve.rightArm.xRot-rightFirst)<.001F&&Math.abs(steve.leftArm.xRot-leftFirst)<.001F,
                "First production pose differs between models: "+profession);
            BuilderArmsLayer.poseArms(worker,right,left,0,0,5,false);
            steve.setupAnim(worker,0,0,5,0,0);
            check(Math.abs(steve.rightArm.xRot-right.xRot)<.001F&&Math.abs(steve.leftArm.xRot-left.xRot)<.001F,
                "Second production pose differs between models: "+profession);
            check(Math.abs(rightFirst-right.xRot)>.2F,"Production right arm stayed still: "+profession);
            check(profession==Profession.GRILL_COOK?leftFirst==0&&left.xRot==0:Math.abs(leftFirst-left.xRot)>.1F,
                "Incorrect production left arm movement: "+profession);
        }
        WorkerPose.receive(worker.getId(),worker.getUUID(),Profession.GRILL_COOK,true,false,ItemStack.EMPTY);
        BuilderArmsLayer.poseArms(worker,right,left,0,0,5,false);
        steve.setupAnim(worker,0,0,5,0,0);
        check(right.xRot==0&&left.xRot==0&&steve.rightArm.xRot==0&&steve.leftArm.xRot==0,
            "Commercial production pose lingered while idle");
        System.out.println("COMMERCIAL_VILLAGER_AND_STEVE_PRODUCTION_ARMS_PASSED");
    }

    private void verifyMountedGeometry(){
        Villager worker=workers[0];
        ModelPart origin=new ModelPart(List.of(),Map.of());
        for(Item item:new Item[]{Items.IRON_HOE,IndustrialTools.HOE.get(),Items.IRON_AXE,Items.IRON_SWORD,
            Items.SHEARS,IndustrialTools.SHEARS.get(3).get(),Items.FISHING_ROD,IndustrialTools.RODS.get(3).get(),
            IndustrialTools.SHEARS.get(IndustrialTools.STONE).get(),IndustrialTools.RODS.get(IndustrialTools.STONE).get(),Items.IRON_PICKAXE,Items.BOW,Items.CROSSBOW,Items.TRIDENT}){
            var stack=new ItemStack(item);
            worker.setItemSlot(EquipmentSlot.MAINHAND,stack);
            var held=new Geometry();
            BuilderArmsLayer.renderTool(new PoseStack(),type->held,LightTexture.FULL_BRIGHT,worker,origin);
            WorkerPose.receive(worker.getId(),worker.getUUID(),true,true,stack);
            var inactive=new Geometry();
            BuilderArmsLayer.renderBack(new PoseStack(),type->inactive,LightTexture.FULL_BRIGHT,worker,origin,3.5F);
            check(inactive.vertices.isEmpty(),"Working tool rendered on the back");
            worker.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
            WorkerPose.receive(worker.getId(),worker.getUUID(),true,false,stack);
            for(float rear:new float[]{2F,2.25F,3.5F}){
                var stowed=new Geometry();
                BuilderArmsLayer.renderBack(new PoseStack(),type->stowed,LightTexture.FULL_BRIGHT,worker,origin,rear);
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
        var minecraft=Minecraft.getInstance();
        var vanilla=new net.minecraft.client.model.npc.VillagerModel<Villager>(
            minecraft.getEntityModels().bakeLayer(net.minecraft.client.model.geom.ModelLayers.VILLAGER));
        var steve=ResidentAppearanceModels.steveModel();
        class Parent implements net.minecraft.client.renderer.entity.RenderLayerParent<Villager,
                net.minecraft.client.model.EntityModel<Villager>> {
            net.minecraft.client.model.EntityModel<Villager> model=vanilla;
            @Override public net.minecraft.client.model.EntityModel<Villager> getModel(){return model;}
            @Override public Identifier getTextureLocation(Villager entity){
                return Identifier.parse("textures/entity/villager/villager.png");
            }
        }
        var parent=new Parent();
        var layer=new br.com.residenciasaldeoes.client.SteveWorkerToolLayer(parent);
        var traditional=new BuilderArmsLayer(new net.minecraft.client.renderer.entity.RenderLayerParent<>() {
            @Override public net.minecraft.client.model.npc.VillagerModel<Villager> getModel(){return vanilla;}
            @Override public Identifier getTextureLocation(Villager entity){return parent.getTextureLocation(entity);}
        });
        var beekeeper=br.com.kraftcity.employment.Profession.BEEKEEPER;
        WorkerPose.receive(worker.getId(),worker.getUUID(),beekeeper,true,ItemStack.EMPTY);
        var emptyHand=new Geometry();
        traditional.render(new PoseStack(),type->emptyHand,LightTexture.FULL_BRIGHT,worker,0,0,0,0,0,0);
        check(!emptyHand.vertices.isEmpty(),"Traditional beekeeper arms missing");
        parent.model=steve;
        var emptySteveHand=new Geometry();
        layer.render(new PoseStack(),type->emptySteveHand,LightTexture.FULL_BRIGHT,worker,0,0,0,0,0,0);
        check(emptySteveHand.vertices.isEmpty(),"Steve beekeeper drew equipment with an empty hand");
        for(Item item:new Item[]{Items.SHEARS,Items.GLASS_BOTTLE,Items.POPPY}){
            var stack=new ItemStack(item);
            worker.setItemSlot(EquipmentSlot.MAINHAND,stack);
            WorkerPose.receive(worker.getId(),worker.getUUID(),beekeeper,true,ItemStack.EMPTY);
            var wrongModel=new Geometry();
            parent.model=vanilla;
            layer.render(new PoseStack(),type->wrongModel,LightTexture.FULL_BRIGHT,worker,0,0,0,0,0,0);
            check(wrongModel.vertices.isEmpty(),"Steve layer drew on VillagerModel");
            var held=new Geometry();
            parent.model=steve;
            layer.render(new PoseStack(),type->held,LightTexture.FULL_BRIGHT,worker,0,0,0,0,0,0);
            check(!held.vertices.isEmpty(),"Steve held item missing: "+item);
            var traditionalHeld=new Geometry();
            traditional.render(new PoseStack(),type->traditionalHeld,LightTexture.FULL_BRIGHT,worker,0,0,0,0,0,0);
            check(traditionalHeld.vertices.size()>emptyHand.vertices.size(),"Traditional held item missing: "+item);
        }
        worker.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
        WorkerPose.receive(worker.getId(),worker.getUUID(),true,false,new ItemStack(Items.SHEARS));
        var stowed=new Geometry();
        layer.render(new PoseStack(),type->stowed,LightTexture.FULL_BRIGHT,worker,0,0,0,0,0,0);
        check(!stowed.vertices.isEmpty(),"Steve back-mounted shears missing");
        WorkerPose.receive(worker.getId(),worker.getUUID(),true,false,ItemStack.EMPTY);
        System.out.println("STEVE_TOOL_LAYER_MODEL_SWAP_PASSED");
    }

    private void verifySharedRenderer(){
        var steve=workers[2];
        var traditional=workers[3];
        var renderer=(net.minecraft.client.renderer.entity.VillagerRenderer)
            Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(steve);
        net.minecraft.client.renderer.entity.LivingEntityRenderer<?,?> shared=renderer;
        var initial=shared.getModel();
        var seen=new boolean[2];
        var geometry=new Geometry();
        java.util.function.Consumer<net.minecraftforge.client.event.RenderLivingEvent.Pre> listener=event->{
            if(event.getEntity()==steve){
                check(shared.getModel() instanceof br.com.residenciasaldeoes.client.SteveVillagerModel,
                    "Selected Steve resident received the traditional model");
                renderer.render(traditional,0,0,new PoseStack(),type->geometry,LightTexture.FULL_BRIGHT);
                check(seen[1]&&shared.getModel() instanceof br.com.residenciasaldeoes.client.SteveVillagerModel,
                    "Nested traditional render did not restore the outer Steve model");
                ResidentAppearanceModels.set(steve.getUUID(),ResidentModelType.VILLAGER);
                seen[0]=true;
                event.setCanceled(true);
            }else if(event.getEntity()==traditional){
                check(shared.getModel()==initial,"Traditional villager inherited a Steve model");
                seen[1]=true;
                event.setCanceled(true);
            }
        };
        var bus=net.minecraftforge.common.MinecraftForge.EVENT_BUS;
        ResidentAppearanceModels.set(steve.getUUID(),ResidentModelType.STEVE);
        bus.addListener(net.minecraftforge.eventbus.api.listener.Priority.HIGHEST,false,
            net.minecraftforge.client.event.RenderLivingEvent.Pre.class,listener);
        try{
            renderer.render(steve,0,0,new PoseStack(),type->geometry,LightTexture.FULL_BRIGHT);
            check(seen[0]&&shared.getModel()==initial,"Canceled render retained a Steve model after profile changed");
        }finally{
            bus.unregister(listener);
            ResidentAppearanceModels.clear(steve.getUUID());
        }
        System.out.println("VILLAGER_SHARED_RENDERER_STATE_PASSED");
    }

    private static final class Geometry implements VertexConsumer {
        private final List<Vec3> vertices=new ArrayList<>();
        @Override public VertexConsumer vertex(double x,double y,double z){vertices.add(new Vec3(x,y,z));return this;}
        @Override public VertexConsumer color(int r,int g,int b,int a){return this;}
        @Override public VertexConsumer uv(float u,float v){return this;}
        @Override public VertexConsumer overlayCoords(int u,int v){return this;}
        @Override public VertexConsumer uv2(int u,int v){return this;}
        @Override public VertexConsumer normal(float x,float y,float z){return this;}
        @Override public void endVertex(){}
        @Override public void defaultColor(int r,int g,int b,int a){}
        @Override public void unsetDefaultColor(){}
    }

    private static void verifyCastModel(Minecraft mc,Item rod,String material){
        var player=mc.player;
        int slot=player.getInventory().selected;
        var prior=player.getInventory().getItem(slot);
        var priorHook=player.fishing;
        var stack=new ItemStack(rod);
        try{
            player.getInventory().setItem(slot,stack);
            player.fishing=new net.minecraft.world.entity.projectile.FishingHook(player,mc.level,0,0);
            var sprite=mc.getItemRenderer().getModel(stack,mc.level,player,0).getParticleIcon();
            check(sprite.getName().equals(Identifier.fromNamespaceAndPath(KraftCity.MOD_ID,"item/"+material+"_fishing_rod_cast")),
                "Cast did not select the loaded rod model: "+material);
        }finally{
            player.fishing=priorHook;
            player.getInventory().setItem(slot,prior);
        }
    }

    private static void compare(Minecraft mc,String source,String variant,boolean preserveBrown){
        var atlas=mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS);
        TextureAtlasSprite a=atlas.apply(Identifier.fromNamespaceAndPath("minecraft","item/"+source));
        TextureAtlasSprite b=atlas.apply(Identifier.fromNamespaceAndPath(KraftCity.MOD_ID,"item/"+variant));
        TextureAtlasSprite mask=source.startsWith("iron_")
            ?atlas.apply(Identifier.fromNamespaceAndPath("minecraft","item/diamond_"+source.substring("iron_".length()))):a;
        check(a.getWidth()==b.getWidth()&&a.getHeight()==b.getHeight(),"Sprite dimensions "+variant);
        boolean changed=false;
        for(int y=0;y<a.getHeight();y++)for(int x=0;x<a.getWidth();x++){
            int original=a.getPixelRGBA(0,x,y),pixel=b.getPixelRGBA(0,x,y);
            check((original>>>24)==(pixel>>>24),"Sprite silhouette "+variant+" at "+x+","+y);
            if((original>>>24)==0)continue;
            int red=original&255,green=(original>>>8)&255,blue=(original>>>16)&255;
            int region=mask.getPixelRGBA(0,x,y);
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

    @Override public void render(PoseStack pose,int mouseX,int mouseY,float tick){
        renderBackground(pose);
        if(phase>=9){
            if(phase==11)renderMaterialBows(pose);
            else if(phase==12)renderMaterialArmor(pose);
            else renderCommercialPoses(pose);
            renderedPhase=phase;
            return;
        }
        if(phase!=0){
            renderComparison(pose);
            renderedPhase=phase;
            return;
        }
        drawCenteredString(pose,font,title,width/2,height/2-60,0xFFFFFF);
        Item[] emerald=emerald();
        drawCenteredString(pose,font,Component.literal("Ferro"),width/2-54,height/2-42,0xFFFFFF);
        drawCenteredString(pose,font,Component.literal("Esmeralda"),width/2+54,height/2-42,0xFFFFFF);
        for(int i=0;i<IRON.length;i++){
            itemRenderer.renderGuiItem(new ItemStack(IRON[i]),width/2-62,height/2-27+i*23);
            itemRenderer.renderGuiItem(new ItemStack(emerald[i]),width/2+46,height/2-27+i*23);
        }
        drawRow(IndustrialTools.matrix().get(3),height/2+52);
        drawRow(IndustrialTools.matrix().get(4),height/2+76);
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
        DrawingVillager(Minecraft mc){super(net.minecraft.world.entity.EntityTypes.VILLAGER,mc.level);}
        @Override public ItemStack getUseItem(){return ticks==0?ItemStack.EMPTY:bow;}
        @Override public boolean isUsingItem(){return ticks!=0;}
        @Override public int getUseItemRemainingTicks(){return bow.getUseDuration()-ticks;}
    }

    private static void verifyMaterialBowModels(Minecraft mc){
        var holder=new DrawingVillager(mc);
        for(var item:MaterialEquipment.bows()){
            var id=net.minecraftforge.registries.ForgeRegistries.ITEMS.getKey(item);
            var bow=new ItemStack(item);
            holder.bow=bow;
            for(int i=0;i<DRAW_TICKS.length;i++){
                holder.ticks=DRAW_TICKS[i];
                var model=mc.getItemRenderer().getModel(bow,mc.level,holder,0);
                var sprite=model.getParticleIcon();
                String frame=i==0?"":"_pulling_"+(i-1);
                check(sprite.getName().equals(Identifier.fromNamespaceAndPath(id.getNamespace(),"item/"+id.getPath()+frame)),
                    "Wrong sprite for "+id+" at pull tick "+holder.ticks+": "+sprite.getName());
                check(sprite.getWidth()==16&&sprite.getHeight()==16,"Wrong bow texture dimensions");
            }
            holder.ticks=0;
            check(mc.getItemRenderer().getModel(bow,mc.level,holder,0).getParticleIcon().getName().getPath()
                .equals("item/"+id.getPath()),"Released bow kept its draw state");
        }
        System.out.println("SEVEN_BOWS_CLIENT_DRAW_AND_RELEASE_PASSED");
    }

    private void renderMaterialBows(PoseStack pose){
        var holder=new DrawingVillager(minecraft);
        var bows=MaterialEquipment.bows();
        var buffers=minecraft.renderBuffers().bufferSource();
        drawCenteredString(pose,font,Component.literal("Arcos por material"),width/2,height/2-108,0xFFFFFF);
        for(int i=0;i<bows.size();i++){
            int x=width/2-174+i*57;
            var bow=new ItemStack(bows.get(i));
            holder.bow=bow;
            drawCenteredString(pose,font,Component.literal(BOW_LABELS[i]),x,height/2-87,0xFFFFFF);
            for(int stage=0;stage<DRAW_TICKS.length;stage++){
                holder.ticks=DRAW_TICKS[stage];
                pose.pushPose();
                pose.translate(x,height/2-60+stage*43,100);
                pose.scale(32,-32,32);
                itemRenderer.renderStatic(holder,bow,ItemTransforms.TransformType.GUI,false,pose,buffers,minecraft.level,
                    LightTexture.FULL_BRIGHT,0,0);
                buffers.endBatch();
                pose.popPose();
            }
        }
    }

    private void renderMaterialArmor(PoseStack pose){
        var sets=List.of(MaterialEquipment.WOOD_ARMOR,MaterialEquipment.STONE_ARMOR,MaterialEquipment.EMERALD_ARMOR);
        var names=List.of("Madeira","Pedra","Esmeralda");
        drawCenteredString(pose,font,Component.literal("Armaduras do Soldado"),width/2,height/2-100,0xFFFFFF);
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
                drawCenteredString(pose,font,Component.literal(names.get(material)),x,height/2-78,0xFFFFFF);
                drawCenteredString(pose,font,Component.literal(model==0?"Villager":"Steve"),x,height/2-66,0xFFE0E0E0);
                renderMountedWorker(worker,x,height/2+37,205F);
                for(int slot=0;slot<ARMOR_SLOTS.size();slot++)
                    itemRenderer.renderGuiItem(new ItemStack(sets.get(material).get(slot).get()),x-34+slot*17,height/2+56);
            }
        }
    }

    private void renderCommercialPoses(PoseStack pose){
        for(int i=0;i<COMMERCIAL.length;i++){
            int x=width/2+(i-1)*145;
            var profession=COMMERCIAL[i];
            drawCenteredString(pose,font,Component.literal(profession.label),x,height/2-95,0xFFFFFF);
            for(int j=0;j<2;j++){
                var worker=workers[i*2+j];
                ResidentAppearanceModels.set(worker.getUUID(),j==0?ResidentModelType.VILLAGER:ResidentModelType.STEVE);
                worker.tickCount=phase==9?0:5;
                worker.animationSpeed=worker.animationSpeedOld=0;
                worker.attackAnim=worker.oAttackAnim=0;
                worker.setItemSlot(EquipmentSlot.MAINHAND,ItemStack.EMPTY);
                WorkerPose.receive(worker.getId(),worker.getUUID(),profession,true,true,ItemStack.EMPTY);
                renderMountedWorker(worker,x+(j==0?-32:32),height/2+55,220F);
            }
        }
    }

    private void drawRow(List<Item> items,int y){
        int x=width/2-77;
        for(var item:items){
            itemRenderer.renderGuiItem(new ItemStack(item),x,y);
            x+=23;
        }
    }

    private void renderComparison(PoseStack pose){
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
        drawCenteredString(pose,font,Component.literal(label),width/2,height/2-105,0xFFFFFF);
        var green=emerald();
        Item[] stowed={IndustrialTools.HOE.get(),IndustrialTools.AXE.get(),IndustrialTools.SWORD.get(),
            IndustrialTools.SHEARS.get(3).get(),IndustrialTools.RODS.get(3).get(),Items.IRON_PICKAXE};
        var buffers=minecraft.renderBuffers().bufferSource();
        if(phase<3){
            var view=phase==1?ItemTransforms.TransformType.FIRST_PERSON_RIGHT_HAND:ItemTransforms.TransformType.THIRD_PERSON_RIGHT_HAND;
            var stoneShears=new ItemStack(IndustrialTools.SHEARS.get(IndustrialTools.STONE).get());
            var stoneRod=new ItemStack(IndustrialTools.RODS.get(IndustrialTools.STONE).get());
            renderTool(pose,stoneShears,view,width/2-35,height/2+77,buffers);
            renderTool(pose,stoneRod,view,width/2+35,height/2+77,buffers);
        }
        for(int i=0;i<IRON.length;i++){
            int x=width/2-150+i*108,y=height/2;
            var ironStack=new ItemStack(IRON[i]);
            var emeraldStack=new ItemStack(green[i]);
            if(phase<3){
                var view=phase==1?ItemTransforms.TransformType.FIRST_PERSON_RIGHT_HAND:ItemTransforms.TransformType.THIRD_PERSON_RIGHT_HAND;
                renderTool(pose,ironStack,view,x,y,buffers);
                renderTool(pose,emeraldStack,view,x+54,y,buffers);
            }else if(phase<=5){
                renderWorker(workers[i*2],ironStack,x,y+42);
                renderWorker(workers[i*2+1],emeraldStack,x+54,y+42);
            }else{
                renderWorker(workers[i*2],new ItemStack(stowed[i*2]),x,y+42);
                renderWorker(workers[i*2+1],new ItemStack(stowed[i*2+1]),x+54,y+42);
            }
        }
    }

    private void renderTool(PoseStack pose,ItemStack stack,ItemTransforms.TransformType view,int x,int y,
        net.minecraft.client.renderer.MultiBufferSource.BufferSource buffers){
        pose.pushPose();
        pose.translate(x,y,100);
        pose.scale(58,-58,58);
        pose.mulPose(Vector3f.YP.rotationDegrees(30));
        pose.mulPose(Vector3f.XP.rotationDegrees(-12));
        itemRenderer.renderStatic(stack,view,LightTexture.FULL_BRIGHT,0,pose,buffers,0);
        buffers.endBatch();
        pose.popPose();
    }

    private void renderWorker(Villager worker,ItemStack item,int x,int y){
        boolean held=phase<5;
        ResidentAppearanceModels.set(worker.getUUID(),phase>=6&&worker.getId()%2!=0?ResidentModelType.STEVE:ResidentModelType.VILLAGER);
        float stride=phase==6?.45F:phase==7?.95F:0;
        worker.animationSpeed=worker.animationSpeedOld=stride;
        worker.animationPosition=4F;
        worker.setItemSlot(EquipmentSlot.MAINHAND,held?item:ItemStack.EMPTY);
        WorkerPose.receive(worker.getId(),worker.getUUID(),true,held,held?ItemStack.EMPTY:item);
        worker.attackAnim=phase==4?.5F:0;
        worker.oAttackAnim=worker.attackAnim;
        if(held)InventoryScreen.renderEntityInInventoryRaw(x,y,34,.9F,0F,worker);
        else renderMountedWorker(worker,x,y,switch(phase){case 6->270F;case 8->180F;default->12F;});
    }

    private void renderMountedWorker(Villager worker,int x,int y,float facing){
        worker.setYRot(facing);
        worker.yBodyRot=worker.yBodyRotO=facing;
        worker.yHeadRot=worker.yHeadRotO=facing;
        var view=RenderSystem.getModelViewStack();
        view.pushPose();
        view.translate(x,y,1050);
        view.scale(1,1,-1);
        RenderSystem.applyModelViewMatrix();
        var pose=new PoseStack();
        pose.translate(0,0,1000);
        pose.scale(34,34,34);
        pose.mulPose(Vector3f.ZP.rotationDegrees(180));
        var dispatcher=minecraft.getEntityRenderDispatcher();
        var buffers=minecraft.renderBuffers().bufferSource();
        Lighting.setupForEntityInInventory();
        dispatcher.setRenderShadow(false);
        try{
            dispatcher.render(worker,0,0,0,0,1,pose,buffers,LightTexture.FULL_BRIGHT);
            buffers.endBatch();
        }finally{
            dispatcher.setRenderShadow(true);
            view.popPose();
            RenderSystem.applyModelViewMatrix();
            Lighting.setupFor3DItems();
        }
    }

    public static void captureRenderedPhase(Minecraft mc){
        if(!(mc.gui.screen() instanceof ToolVisualCheck screen)||screen.renderedPhase!=screen.phase)return;
        String name=CAPTURES[screen.phase];
        Screenshot.grab(new File("../build"),"visual-tool-"+name+".png",mc.gameRenderer.mainRenderTarget(), 1, message->{});
        if(screen.phase==12)System.out.println("SOLDIER_WOOD_STONE_ARMOR_BOTH_MODELS_CAPTURED");
        if(++screen.phase==CAPTURES.length){
            for(var worker:screen.workers){
                ResidentAppearanceModels.set(worker.getUUID(),ResidentModelType.VILLAGER);
                mc.level.removeEntity(worker.getId(),Entity.RemovalReason.DISCARDED);
            }
            mc.gui.setScreen(null);
        }
    }
}
