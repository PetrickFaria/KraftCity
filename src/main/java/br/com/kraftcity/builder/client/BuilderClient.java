package br.com.kraftcity.builder.client;

import br.com.kraftcity.builder.*;
import java.util.*;
import com.mojang.blaze3d.vertex.*;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import org.lwjgl.glfw.GLFW;
import net.minecraft.nbt.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid="residenciasaldeoes",value=Dist.CLIENT)
public final class BuilderClient {
    static final KeyMapping EDIT_PLACEMENT = new KeyMapping("key.residenciasaldeoes.builder_placement",
        net.minecraftforge.client.settings.KeyConflictContext.IN_GAME,com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM,
        GLFW.GLFW_KEY_O,KeyMapping.CATEGORY_MISC);
    private static UUID draft;
    private static boolean observing;
    static CompoundTag preview = new CompoundTag();
    static CompoundTag planning = new CompoundTag();
    static boolean showProjection = true;
    private static final int PREPARE_BUDGET=2048;
    private static final Map<BlockPos,BlockState> SURROUNDINGS=new HashMap<>();
    private static final Map<BlockPos,List<ProjectionCell>> SECTIONS=new LinkedHashMap<>();
    private static final List<BlockPos> SPECIAL=new ArrayList<>();
    private static int mapped,sectioned;
    private static boolean preparing;

    private static int revision;
    private static final BlockPos WORLD_ZERO=BlockPos.ZERO;
    private static UUID schema;private static BlockPos size=BlockPos.ZERO,origin=BlockPos.ZERO;private static int rotation,mirror,total;private static String previewDimension="";
    private static int meshRotation, meshMirror;
    private static final List<Blueprint.Cell> CELLS=new ArrayList<>();
    private record ProjectionCell(BlockPos pos,BlockState state,int hiddenFaces){}
    private record Geometry(List<Mesh> meshes,List<BlockPos> special){}
    private record PlannedProjection(UUID id,BuilderPlanning.Placement placement,boolean conflicts){}
    private static final Map<Integer,Geometry> GEOMETRY=new HashMap<>();
    private static List<PlannedProjection> plannedProjections=List.of();
    private static int bakingKey=-1;
    private static int renderedProjections;
    private record Mesh(VertexBuffer vbo,AABB bounds){}
    private static final List<Mesh> MESHES=new ArrayList<>();private static final Deque<List<ProjectionCell>> BAKE=new ArrayDeque<>();
    private static BufferBuilder building;private static List<ProjectionCell> group;private static int groupCursor;private static AABB groupBounds;
    private static final RenderType HOLOGRAM=RenderType.entityTranslucent(TextureAtlas.LOCATION_BLOCKS);
    private static final RenderType PROJECTION=RenderType.entityTranslucentCull(TextureAtlas.LOCATION_BLOCKS);
    private static final RenderType PROGRESS=RenderType.create("residenciasaldeoes:builder_progress",
        DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.QUADS,256,false,false,ProgressState.create());
    private static final class ProgressState extends RenderStateShard {
        private ProgressState(){super("builder_progress",()->{},()->{});}
        private static RenderType.CompositeState create(){
            return RenderType.CompositeState.builder().setShaderState(POSITION_COLOR_SHADER)
                .setDepthTestState(LEQUAL_DEPTH_TEST).setCullState(NO_CULL)
                .setWriteMaskState(COLOR_WRITE).createCompositeState(false);
        }
    }
    private static final MultiBufferSource.BufferSource OUTLINES=MultiBufferSource.immediate(new BufferBuilder(4096));
    private static final MultiBufferSource.BufferSource OVERLAYS=MultiBufferSource.immediate(new BufferBuilder(4096));
    private static List<CompoundTag> jobs=List.of();private static final Map<Integer,Long> WORKING=new HashMap<>();
    private static String jobsDimension="";
    private static final Map<Integer,Component> MISSING=new HashMap<>();
    private record Flight(Vec3 from,Vec3 to,BlockState state,long start,int duration){}
    private static final List<Flight> FLIGHTS=new ArrayList<>();
    public static void receive(CompoundTag t){var mc=Minecraft.getInstance();switch(t.getStringOr("type", "")){
        case "menu"->{if(mc.player!=null&&mc.player.containerMenu instanceof BuilderMenu m&&m.containerId==t.getIntOr("menu", 0)&&m.stationId.equals(t.read("station", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())){m.snapshot=t;m.page=t.getIntOr("page", 0);if(t.read("selectedSchema", net.minecraft.core.UUIDUtil.CODEC).isPresent())m.selectedSchema=t.read("selectedSchema", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();m.selectedJob=t.read("selectedJob", net.minecraft.core.UUIDUtil.CODEC).isPresent()?t.read("selectedJob", net.minecraft.core.UUIDUtil.CODEC).orElseThrow():null;if(t.contains("library"))m.library=t.getListOrEmpty("library").stream().map(x->(CompoundTag)x).toList();if(mc.screen instanceof BuilderScreen s)s.refreshWidgets();}}
        case "materials"->{if(mc.player!=null&&mc.player.containerMenu instanceof BuilderMenu m&&m.containerId==t.getIntOr("menu", 0)&&m.stationId.equals(t.read("station", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())&&mc.screen instanceof BuilderScreen s)s.materials(t);}
        case "unknown_blocks"->{
            if(mc.player!=null&&mc.player.containerMenu instanceof BuilderMenu m&&m.containerId==t.getIntOr("menu", 0)
                    &&m.stationId.equals(t.read("station", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())&&mc.screen instanceof BuilderScreen screen)screen.unknownBlocks(t);
        }
        case "editor"->{
            if(t.getStringOr("mode", "").equals("close_placement")){
                observing=false;
                if(mc.screen instanceof BlueprintEditorScreen)mc.setScreen(null);
            }else mc.setScreen(new BlueprintEditorScreen());
        }
        case "engineer_selection","engineer_name","engineer_result"->EngineerPaperClient.receive(mc,t);
        case "paper_unavailable"->PaperProjectionClient.unavailable(mc,t);
        case "preview"->{
            if(t.getBooleanOr("hasPaper", false)&&!PaperProjectionClient.matchesHeld(mc,t))break;
            UUID next=t.read("draft", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
            boolean different=!next.equals(draft);
            boolean samePaper=t.getBooleanOr("hasPaper", false)&&preview.getBooleanOr("hasPaper", false)
                &&t.read("paper", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(preview.read("paper", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())&&t.read("schema", net.minecraft.core.UUIDUtil.CODEC).orElseThrow().equals(schema);
            if(different&&!samePaper){CELLS.clear();clearMeshes();}
            draft=next;
            preview=t;
            planning=new CompoundTag();
            revision=t.getIntOr("revision", 0);
            schema=t.read("schema", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
            previewDimension=t.getStringOr("dimension", "");
            size=BlockPos.of(t.getLongOr("size", 0L));
            origin=BlockPos.of(t.getLongOr("origin", 0L));
            rotation=t.getIntOr("rotation", 0);
            mirror=t.getIntOr("mirror", 0);
            total=t.getIntOr("total", 0);
            plannedProjections=t.getListOrEmpty("positions").stream().limit(8).map(row->{
                var position=(CompoundTag)row;
                return new PlannedProjection(position.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(),new BuilderPlanning.Placement(
                    BlockPos.of(position.getLongOr("origin", 0L)),position.getIntOr("rotation", 0),position.getIntOr("mirror", 0)),
                    position.getBooleanOr("conflicts", false));
            }).toList();
            if(different){showProjection=true;observing=false;}
            PaperProjectionClient.preview(mc,t);
        }
        case "cells"->{
            if(draft==null||!draft.equals(t.read("draft", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())||t.getIntOr("start", 0)!=CELLS.size())break;
            var positions=t.getLongArray("positions").orElseGet(() -> new long[0]);
            var states=t.getIntArray("states").orElseGet(() -> new int[0]);
            if(positions.length!=states.length||positions.length>512||CELLS.size()+positions.length>total||total>1048576)break;
            for(int i=0;i<positions.length;i++)CELLS.add(new Blueprint.Cell(BlockPos.of(positions[i]),Block.stateById(states[i])));
        }
        case "paper_checking"->{
            if(draft!=null&&draft.equals(t.read("draft", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())){revision=t.getIntOr("revision", 0);planning=new CompoundTag();}
        }
        case "paper_deployed"->{
            if(draft!=null&&draft.equals(t.read("draft", net.minecraft.core.UUIDUtil.CODEC).orElseThrow()))PaperProjectionClient.deployed();
        }
        case "paper_coordinates"->{
            if(draft!=null&&draft.equals(t.read("draft", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())&&PaperProjectionClient.active(mc))
                mc.setScreen(new BlueprintCoordinatesScreen(t));
        }
        case "paper_coordinates_applied"->{
            if(draft!=null&&draft.equals(t.read("draft", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())&&mc.screen instanceof BlueprintCoordinatesScreen coordinates)
                coordinates.result(t.getStringOr("error", ""));
        }
        case "replace_warning"->{
            if(draft!=null&&draft.equals(t.read("draft", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())&&revision==t.getIntOr("revision", 0)
                    &&mc.screen instanceof BlueprintEditorScreen editor)editor.confirmReplacement(t);
        }
        case "planning"->{
            if(draft!=null&&draft.equals(t.read("draft", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())&&revision==t.getIntOr("revision", 0)){planning=t;preview.putBoolean("confirming",false);}
        }
        case "clear_preview"->{
            if(draft!=null&&draft.equals(t.read("draft", net.minecraft.core.UUIDUtil.CODEC).orElseThrow())){
                clearPreview();
                PaperProjectionClient.logout();
                if(mc.screen instanceof BlueprintEditorScreen||mc.screen instanceof BlueprintCoordinatesScreen)mc.setScreen(null);
            }
        }
        case "flight"->{if(mc.level!=null){FLIGHTS.add(new Flight(new Vec3(t.getDoubleOr("x", 0D),t.getDoubleOr("y", 0D),t.getDoubleOr("z", 0D)),Vec3.atCenterOf(BlockPos.of(t.getLongOr("target", 0L))),Block.stateById(t.getIntOr("state", 0)),t.getLongOr("time", 0L),Math.max(1,t.getIntOr("duration", 0))));WORKING.put(t.getIntOr("entity", 0),mc.level.getGameTime()+25);}}
        case "works"->{
            if(mc.level==null||!mc.level.dimension().identifier().toString().equals(t.getStringOr("dimension", "")))break;
            jobsDimension=t.getStringOr("dimension", "");
            jobs=t.getListOrEmpty("jobs").stream().map(x->(CompoundTag)x).toList();
            WORKING.clear();
            MISSING.clear();
            if(mc.level!=null)for(var j:jobs)for(var raw:j.getListOrEmpty("workers")){
                var worker=(CompoundTag)raw;
                int entity=worker.getIntOr("entity", 0);
                if(worker.getBooleanOr("working", false))WORKING.put(entity,mc.level.getGameTime()+15);
                if(br.com.kraftcity.persistence.NbtTypes.contains(worker, "missing", Tag.TAG_STRING))
                    MISSING.put(entity,Component.translatable("gui.kraftcity.builder_missing",Component.translatable(worker.getStringOr("missing", ""))));
                else if(br.com.kraftcity.persistence.NbtTypes.contains(worker, "impediment", Tag.TAG_STRING))
                    MISSING.put(entity,Component.literal(worker.getStringOr("impediment", "")));
            }
        }
    }}
    public static Component missing(net.minecraft.world.entity.Entity entity){
        if(!entity.level().dimension().identifier().toString().equals(jobsDimension))return null;
        return MISSING.get(entity.getId());
    }

    public static boolean working(net.minecraft.world.entity.Entity e){return e!=null&&e.level().isClientSide()
        &&e.level().dimension().identifier().toString().equals(jobsDimension)
        &&!(e instanceof net.minecraft.world.entity.LivingEntity v&&v.isSleeping())&&WORKING.getOrDefault(e.getId(),-1L)>=e.level().getGameTime();}
    public static int previewCells(){return CELLS.size();}
    public static BlockPos previewOrigin(){var display=PaperProjectionClient.displayed(Minecraft.getInstance());return display==null?origin:display.origin();}
    public static boolean paperFixed(){return preview.getBooleanOr("fixed", false);}
    static BlockPos previewSize(){return size;}
    static BuilderPlanning.Placement placement(){return new BuilderPlanning.Placement(origin,rotation,mirror);}
    public static CompoundTag planningReport(){return planning.copy();}
    public static boolean hasProjectionMesh(){return !MESHES.isEmpty()||GEOMETRY.values().stream().anyMatch(value->!value.meshes.isEmpty());}
    public static int renderedProjections(){return renderedProjections;}
    public static int flyingBlocks(){return FLIGHTS.size();}
    private static void clearMeshes(){
        for(var geometry:GEOMETRY.values())geometry.meshes.forEach(mesh->mesh.vbo.close());
        GEOMETRY.clear();
        clearBaker();
    }

    private static void clearBaker(){
        for(var mesh:MESHES)mesh.vbo.close();
        MESHES.clear();
        BAKE.clear();
        if(building!=null){building.discard();building=null;}
        group=null;
        SURROUNDINGS.clear();
        SECTIONS.clear();
        SPECIAL.clear();
        preparing=false;
        bakingKey=-1;
    }

    static void clearPreview(){
        draft=null;
        observing=false;
        schema=null;
        preview=new CompoundTag();
        plannedProjections=List.of();
        renderedProjections=0;
        planning=new CompoundTag();
        CELLS.clear();
        clearMeshes();
    }
    static void observe(){
        observing=true;
        showProjection=true;
        Minecraft.getInstance().setScreen(null);
    }

    static void openPaperPlanning(){
        var mc=Minecraft.getInstance();
        if(!PaperProjectionClient.active(mc))return;
        if(PaperProjectionClient.editable(mc)){
            PaperProjectionClient.deployed();
            PaperProjectionClient.send(BuilderNetwork.PAPER_PROBE,"-1");
        }
        observing=false;
        showProjection=true;
        mc.setScreen(new BlueprintEditorScreen());
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent.Post event){

        EngineerPaperClient.tick(Minecraft.getInstance());
        PaperProjectionClient.tick(Minecraft.getInstance());
        while(EDIT_PLACEMENT.consumeClick()){
            var mc=Minecraft.getInstance();
            if(PaperProjectionClient.active(mc)&&mc.screen==null){openPaperPlanning();continue;}
            if(observing&&draft!=null&&mc.screen==null){
                observing=false;
                mc.setScreen(new BlueprintEditorScreen());
            }
        }
    }

    @SubscribeEvent public static void overlay(RenderGuiOverlayEvent.Post event){
        if(!observing||draft==null||preview.getBooleanOr("hasPaper", false)||!event.getOverlay().id().equals(VanillaGuiOverlay.HOTBAR.id()))return;
        var mc=Minecraft.getInstance();
        if(mc.screen!=null||mc.options.hideGui)return;
        var text=Component.translatable("gui.residenciasaldeoes.builder_placement_hint",EDIT_PLACEMENT.getTranslatedKeyMessage());
        var pose=event.getPoseStack();
        int x=(event.getWindow().getGuiScaledWidth()-mc.font.width(text))/2;
        int y=12;
        net.minecraft.client.gui.GuiComponent.fill(pose,x-4,y-3,x+mc.font.width(text)+4,y+10,0xA0292118);
        mc.font.drawShadow(pose,text,x,y,0xFFF6E2B8);
    }

    private static int geometryKey(BuilderPlanning.Placement placement){
        return placement.rotation()*3+placement.mirror();
    }

    private static void prepareMeshes(int key){
        clearBaker();
        meshRotation=key/3;
        meshMirror=key%3;
        bakingKey=key;
        mapped=sectioned=0;
        preparing=true;
    }

    private static void updateGeometry(BuilderPlanning.Placement current){
        var required=new LinkedHashSet<Integer>();
        if(current!=null)required.add(geometryKey(current));
        for(var projection:plannedProjections)required.add(geometryKey(projection.placement));
        GEOMETRY.entrySet().removeIf(entry->{
            if(required.contains(entry.getKey()))return false;
            entry.getValue().meshes.forEach(mesh->mesh.vbo.close());
            return true;
        });
        if(bakingKey!=-1&&!required.contains(bakingKey))clearBaker();
        if(CELLS.size()!=total)return;
        if(bakingKey==-1)for(int key:required){
            if(!GEOMETRY.containsKey(key)){prepareMeshes(key);break;}
        }
        if(bakingKey==-1)return;
        bake();
        if(!preparing&&group==null&&BAKE.isEmpty()){
            GEOMETRY.put(bakingKey,new Geometry(List.copyOf(MESHES),List.copyOf(SPECIAL)));
            MESHES.clear();
            clearBaker();
        }
    }

    private static List<Mesh> projectionMeshes(BuilderPlanning.Placement placement){
        int key=geometryKey(placement);
        if(key==bakingKey)return MESHES;
        var geometry=GEOMETRY.get(key);
        return geometry==null?List.of():geometry.meshes;
    }

    private static void prepareSections(){
        int budget=PREPARE_BUDGET;
        while(mapped<CELLS.size()&&budget>0){
            var cell=CELLS.get(mapped++);
            SURROUNDINGS.put(cell.pos(),cell.state());
            budget--;
        }
        var empty=net.minecraft.world.level.EmptyBlockGetter.INSTANCE;
        var sides=Direction.values();
        var reflect=switch(meshMirror){case 1->Mirror.FRONT_BACK;case 2->Mirror.LEFT_RIGHT;default->Mirror.NONE;};
        var turn=Rotation.values()[meshRotation];
        while(sectioned<CELLS.size()&&budget>0){
            var cell=CELLS.get(sectioned++);
            budget--;
            if(cell.state().is(Blocks.STRUCTURE_VOID))continue;
            int hidden=0;
            for(var dir:sides){
                var neighbor=SURROUNDINGS.get(cell.pos().relative(dir));
                if(neighbor==null||!(neighbor.isSolidRender(empty,WORLD_ZERO)||cell.state().skipRendering(neighbor,dir)))continue;
                var transformed=turn.rotate(reflect.mirror(dir));
                hidden|=1<<transformed.ordinal();
            }
            if(hidden==0x3f&&cell.state().isSolidRender(empty,WORLD_ZERO))continue;
            var at=Blueprint.transform(cell.pos(),size,meshRotation,meshMirror);
            BlockState state;
            try {
                state=Blueprint.transform(cell.state(),meshRotation,meshMirror);
            } catch(RuntimeException incompatible) {
                state=null;
            }
            if(state==null||state.getRenderShape()==RenderShape.ENTITYBLOCK_ANIMATED){
                if(SPECIAL.size()<BuilderPlanning.MARK_LIMIT)SPECIAL.add(at);
                continue;
            }
            var transformed=new ProjectionCell(at,state,hidden);
            SECTIONS.computeIfAbsent(new BlockPos(at.getX()>>4,at.getY()>>4,at.getZ()>>4),key->new ArrayList<>()).add(transformed);
        }
        if(sectioned==CELLS.size()){
            BAKE.addAll(SECTIONS.values());
            SECTIONS.clear();
            SURROUNDINGS.clear();
            preparing=false;
        }
    }

    private static void bake(){
        if(preparing)prepareSections();
        var mc=Minecraft.getInstance();
        int budget=256;
        while(budget-->0){
            if(group==null){
                group=BAKE.poll();
                if(group==null)return;
                groupCursor=0;
                building=new BufferBuilder(65536);
                building.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.NEW_ENTITY);
                groupBounds=null;
            }
            var c=group.get(groupCursor++);
            var pose=new PoseStack();
            pose.translate(c.pos().getX(),c.pos().getY(),c.pos().getZ());
            var out=new Alpha(building,.50F);
            var state=c.state();
            if(state.getBlock() instanceof LiquidBlock)fluid(state,pose,out);
            else if(state.getRenderShape()==RenderShape.MODEL)
                renderProjectionCell(mc,c,pose,out);
            var box=AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(c.pos()));
            groupBounds=groupBounds==null?box:groupBounds.minmax(box);
            if(groupCursor>=group.size()){
                var buffer=new VertexBuffer();
                buffer.bind();
                buffer.upload(building.end());
                VertexBuffer.unbind();
                MESHES.add(new Mesh(buffer,groupBounds));
                building=null;
                group=null;
            }
        }
    }

    private static void renderProjectionCell(Minecraft mc,ProjectionCell cell,PoseStack pose,VertexConsumer out){
        var dispatcher=mc.getBlockRenderer();
        if(cell.hiddenFaces()==0){
            dispatcher.renderSingleBlock(cell.state(),pose,type->out,15728880,OverlayTexture.NO_OVERLAY);
            return;
        }
        var state=cell.state();
        var model=new BakedModelWrapper<BakedModel>(dispatcher.getBlockModel(state)){
            @Override public List<BakedQuad> getQuads(BlockState block,Direction side,RandomSource random,ModelData data,RenderType layer){
                return side!=null&&(cell.hiddenFaces()&(1<<side.ordinal()))!=0
                    ?List.of():super.getQuads(block,side,random,data,layer);
            }
        };
        int color=mc.getBlockColors().getColor(state,null,null,0);
        float red=((color>>16)&255)/255f,green=((color>>8)&255)/255f,blue=(color&255)/255f;
        for(var layer:model.getRenderTypes(state,RandomSource.create(42),ModelData.EMPTY))
            dispatcher.getModelRenderer().renderModel(pose.last(),out,state,model,red,green,blue,
                15728880,OverlayTexture.NO_OVERLAY,ModelData.EMPTY,layer);
    }
    private static void fluid(BlockState state,PoseStack pose,VertexConsumer out){boolean water=state.is(Blocks.WATER);var sprite=Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(net.minecraft.resources.Identifier.fromNamespaceAndPath("minecraft",water?"block/water_still":"block/lava_still"));int color=water?0x3F76E4:0xFFFFFF;float[][][] faces={{{0,1,0},{0,1,1},{1,1,1},{1,1,0}},{{0,0,1},{0,0,0},{1,0,0},{1,0,1}},{{0,0,0},{0,1,0},{1,1,0},{1,0,0}},{{1,0,1},{1,1,1},{0,1,1},{0,0,1}},{{0,0,1},{0,1,1},{0,1,0},{0,0,0}},{{1,0,0},{1,1,0},{1,1,1},{1,0,1}}};int[][] normals={{0,1,0},{0,-1,0},{0,0,-1},{0,0,1},{-1,0,0},{1,0,0}};for(int f=0;f<6;f++)for(int i=0;i<4;i++){var v=faces[f][i];out.vertex(pose.last().pose(),v[0],v[1],v[2]).color((color>>16)&255,(color>>8)&255,color&255,255).uv(i==0||i==1?sprite.getU0():sprite.getU1(),i==0||i==3?sprite.getV1():sprite.getV0()).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(15728880).normal(pose.last().normal(),normals[f][0],normals[f][1],normals[f][2]).endVertex();}}
    private static final class OculusShadows {
        private static final boolean INSTALLED=net.minecraftforge.fml.ModList.isLoaded("oculus");
        private static final java.lang.reflect.Method ACTIVE=find();

        private static java.lang.reflect.Method find(){
            if(!INSTALLED)return null;
            try {
                return Class.forName("net.coderbot.iris.shadows.ShadowRenderingState").getMethod("areShadowsCurrentlyBeingRendered");
            } catch (ReflectiveOperationException | LinkageError unavailable) {
                return null;
            }
        }
    }

    private static boolean shadows(){
        if(!OculusShadows.INSTALLED)return false;
        if(OculusShadows.ACTIVE==null)return true;
        try {
            return (Boolean)OculusShadows.ACTIVE.invoke(null);
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return true;
        }
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent event){if(event.getStage()!=RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS||shadows())return;var mc=Minecraft.getInstance();if(mc.level==null||mc.player==null)return;var pose=event.getPoseStack();var cam=event.getCamera().getPosition();
        renderedProjections=0;
        if(schema!=null&&showProjection&&mc.level.dimension().identifier().toString().equals(previewDimension)
                &&(!preview.getBooleanOr("allConfirmed", false)||observing||mc.screen instanceof BlueprintEditorScreen
                    ||mc.screen instanceof BlueprintCoordinatesScreen)){
            var display=preview.getBooleanOr("hasPaper", false)?PaperProjectionClient.displayed(mc):placement();
            updateGeometry(display);
            for(var planned:plannedProjections)
                drawProjection(event,pose,cam,planned.placement,true,planned.conflicts);
            if(display!=null)drawProjection(event,pose,cam,display,false,false);
        }else if(!GEOMETRY.isEmpty()||bakingKey!=-1)clearMeshes();
        EngineerPaperClient.render(mc,event);
        renderFlights(mc,pose,cam,event.getPartialTick());
        if(!mc.level.dimension().identifier().toString().equals(jobsDimension))return;
        var buffers=OVERLAYS;
        for(var j:jobs){
            for(long post:j.getLongArray("posts").orElseGet(() -> new long[0])){
                if(br.com.kraftcity.employment.client.LimitRenderer.mode(BlockPos.of(post))!=br.com.kraftcity.logistics.LimitViews.Mode.AREA)continue;
                var site=BlockPos.of(j.getLongOr("site", 0L));
                box(event,new AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(site),net.minecraft.world.phys.Vec3.atLowerCornerOf(site.offset(BlockPos.of(j.getLongOr("extent", 0L))))),.3F,.65F,1F);
                break;
            }
            if(j.getBooleanOr("complete", false))continue;
            var center=new Vec3(j.getDoubleOr("labelX", 0D),j.getDoubleOr("labelY", 0D),j.getDoubleOr("labelZ", 0D));
            if(cam.distanceToSqr(center)>4096)continue;
            int percent=SchematicPlacement.percent(j.getIntOr("done", 0),j.getIntOr("total", 0),false);
            pose.pushPose();
            pose.translate(center.x-cam.x,center.y-cam.y,center.z-cam.z);
            pose.mulPose(event.getCamera().rotation());
            pose.scale(-.025F,-.025F,.025F);
            var name=Component.literal(j.getStringOr("name", ""));
            var progress=Component.literal(percent+"%");
            int progressWidth=mc.font.width(progress);
            int barWidth=54;
            float left=-(progressWidth+4+barWidth)/2F;
            mc.font.drawInBatch(name,-mc.font.width(name)/2F,-12,0xFFFFFFFF,false,pose.last().pose(),buffers,false,0x70203040,15728880);
            mc.font.drawInBatch(progress,left,0,0xFFA0EEA0,false,pose.last().pose(),buffers,false,0x70203040,15728880);
            float barLeft=left+progressWidth+4;
            var bar=buffers.getBuffer(PROGRESS);
            progressRect(pose,bar,barLeft,1,barLeft+barWidth,8,0xFF385A40);
            progressRect(pose,bar,barLeft+1,2,barLeft+barWidth-1,7,0xFF212820);
            if(percent>0)progressRect(pose,bar,barLeft+1,2,barLeft+1+(barWidth-2)*percent/100F,7,0xFF53DC68);
            var status=Component.literal(j.getStringOr("status", ""));
            if(mc.font.width(status)>0)
                mc.font.drawInBatch(status,-mc.font.width(status)/2F,11,0xFFFFDD99,false,pose.last().pose(),buffers,false,0x70203040,15728880);
            pose.popPose();
        }
        buffers.endBatch();
    }

    private static void renderFlights(Minecraft mc,PoseStack pose,Vec3 camera,float partialTick){
        if(FLIGHTS.isEmpty())return;
        long now=mc.level.getGameTime();
        FLIGHTS.removeIf(flight->now-flight.start>flight.duration+2);
        if(FLIGHTS.isEmpty())return;
        for(var flight:FLIGHTS){
            float progress=Math.max(0,Math.min(1,(now+partialTick-flight.start)/flight.duration));
            var at=flight.from.lerp(flight.to,progress)
                .add(0,Math.sin(progress*Math.PI)*Math.min(4,flight.from.distanceTo(flight.to)/4),0);
            pose.pushPose();
            pose.translate(at.x-camera.x,at.y-camera.y,at.z-camera.z);
            pose.scale(.3F,.3F,.3F);
            pose.translate(-.5,-.5,-.5);
            if(flight.state.getBlock() instanceof LiquidBlock)fluid(flight.state,pose,OVERLAYS.getBuffer(HOLOGRAM));
            else mc.getBlockRenderer().renderSingleBlock(flight.state,pose,OVERLAYS,15728880,OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        OVERLAYS.endBatch();
    }
    private static void progressRect(PoseStack pose,VertexConsumer out,float x,float y,float right,float bottom,int color){
        var matrix=pose.last().pose();
        out.vertex(matrix,x,bottom,0).color(color).endVertex();
        out.vertex(matrix,right,bottom,0).color(color).endVertex();
        out.vertex(matrix,right,y,0).color(color).endVertex();
        out.vertex(matrix,x,y,0).color(color).endVertex();
    }
    private static void box(RenderLevelStageEvent e,AABB bounds,float r,float g,float b){var pose=e.getPoseStack();var cam=e.getCamera().getPosition();pose.pushPose();pose.translate(-cam.x,-cam.y,-cam.z);LevelRenderer.renderLineBox(pose,OUTLINES.getBuffer(RenderType.lines()),bounds,r,g,b,.8F);pose.popPose();OUTLINES.endBatch();}
    private static void drawProjection(RenderLevelStageEvent event,PoseStack pose,Vec3 cam,
                                       BuilderPlanning.Placement display,boolean confirmed,boolean conflicts){
        var at=display.origin();
        var bounds=new AABB(net.minecraft.world.phys.Vec3.atLowerCornerOf(at),net.minecraft.world.phys.Vec3.atLowerCornerOf(at.offset(SchematicPlacement.extent(size,display.rotation()))));
        if(!event.getFrustum().isVisible(bounds))return;
        var meshes=projectionMeshes(display);
        if(!meshes.isEmpty())renderedProjections++;
        PROJECTION.setupRenderState();
        RenderSystem.depthMask(false);
        // Keep coincident faces behind the terrain so existing and conflicting blocks stay legible.
        RenderSystem.enablePolygonOffset();
        RenderSystem.polygonOffset(1F,4F);
        pose.pushPose();
        try{
            pose.translate(at.getX()-cam.x,at.getY()-cam.y,at.getZ()-cam.z);
            for(var mesh:meshes)if(event.getFrustum().isVisible(mesh.bounds.move(at))){
                mesh.vbo.bind();
                mesh.vbo.drawWithShader(pose.last().pose(),RenderSystem.getProjectionMatrix(),GameRenderer.getRendertypeEntityTranslucentCullShader());
            }
        }finally{
            VertexBuffer.unbind();
            pose.popPose();
            RenderSystem.polygonOffset(0F,0F);
            RenderSystem.disablePolygonOffset();
            PROJECTION.clearRenderState();
            RenderSystem.depthMask(true);
        }
        if(confirmed){
            box(event,bounds,conflicts?.85F:.42F,conflicts?.58F:.76F,conflicts?.27F:.58F);
            return;
        }
        box(event,bounds,.3F,.65F,1F);
        var face=PaperProjectionClient.highlight(Minecraft.getInstance());
        if(face!=null){
            var outline=switch(face){
                case WEST->bounds.setMaxX(bounds.minX);case EAST->bounds.setMinX(bounds.maxX);
                case DOWN->bounds.setMaxY(bounds.minY);case UP->bounds.setMinY(bounds.maxY);
                case NORTH->bounds.setMaxZ(bounds.minZ);case SOUTH->bounds.setMinZ(bounds.maxZ);
            };
            box(event,outline.inflate(.008),.98F,.72F,.29F);
        }
        renderMarks(event,display,display.rotation()==rotation&&display.mirror()==mirror);
    }

    private static void renderMarks(RenderLevelStageEvent event,BuilderPlanning.Placement display,boolean settled){
        var origin=display.origin();
        var geometry=GEOMETRY.get(geometryKey(display));
        var special=geometry==null?SPECIAL:geometry.special;
        var marks=settled&&planning.contains("origin")&&planning.getLongOr("origin", 0L)==origin.asLong()
            ?planning.getListOrEmpty("marks"):new ListTag();
        if(marks.isEmpty()&&special.isEmpty())return;
        var buffers=MultiBufferSource.immediate(new BufferBuilder(4096));
        var lines=buffers.getBuffer(RenderType.lines());
        var pose=event.getPoseStack();
        var cam=event.getCamera().getPosition();
        pose.pushPose();
        pose.translate(-cam.x,-cam.y,-cam.z);
        for(var block:special){
            var bounds=AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(origin.offset(block)));
            if(event.getFrustum().isVisible(bounds))
                LevelRenderer.renderLineBox(pose,lines,bounds,.45F,.65F,.9F,.65F);
        }
        var statuses=BuilderPlanning.Status.values();
        for(var raw:marks){
            var mark=(CompoundTag)raw;
            int status=mark.getIntOr("status", 0);
            if(status<0||status>=statuses.length)continue;
            var box=AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(BlockPos.of(mark.getLongOr("pos", 0L)))).inflate(.005);
            if(!event.getFrustum().isVisible(box))continue;
            switch(statuses[status]){
                case SATISFIED -> LevelRenderer.renderLineBox(pose,lines,box,.35F,.88F,.45F,.75F);
                case UNLOADED, OUTSIDE -> LevelRenderer.renderLineBox(pose,lines,box,.68F,.48F,1F,.85F);
                default -> LevelRenderer.renderLineBox(pose,lines,box,1F,.3F,.18F,.85F);
            }
        }
        pose.popPose();
        buffers.endBatch();
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e){clearPreview();FLIGHTS.clear();WORKING.clear();MISSING.clear();jobs=List.of();EngineerPaperClient.clear();PaperProjectionClient.logout();}
    private static final class Alpha implements VertexConsumer {
        private final VertexConsumer out;private final float alpha;Alpha(VertexConsumer out,float alpha){this.out=out;this.alpha=alpha;}
        public VertexConsumer vertex(double x,double y,double z){out.vertex(x,y,z);return this;}public VertexConsumer color(int r,int g,int b,int a){out.color(r,g,b,(int)(a*alpha));return this;}public VertexConsumer uv(float u,float v){out.uv(u,v);return this;}public VertexConsumer overlayCoords(int u,int v){out.overlayCoords(u,v);return this;}public VertexConsumer uv2(int u,int v){out.uv2(u,v);return this;}public VertexConsumer normal(float x,float y,float z){out.normal(x,y,z);return this;}public void endVertex(){out.endVertex();}public void defaultColor(int r,int g,int b,int a){out.defaultColor(r,g,b,(int)(a*alpha));}public void unsetDefaultColor(){out.unsetDefaultColor();}
    }
}
