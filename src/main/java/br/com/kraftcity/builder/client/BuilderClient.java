package br.com.kraftcity.builder.client;

import net.neoforged.fml.common.EventBusSubscriber;

import br.com.kraftcity.builder.*;
import java.util.*;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.block.model.BlockModelPart;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.LevelRenderState;
import net.minecraft.util.ARGB;
import br.com.kraftcity.client.WorldPreviews;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.core.*;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.nbt.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.*;
import net.neoforged.bus.api.SubscribeEvent;

@EventBusSubscriber(modid="residenciasaldeoes",value=Dist.CLIENT)
public final class BuilderClient {
    static final KeyMapping EDIT_PLACEMENT = new KeyMapping("key.residenciasaldeoes.builder_placement",
        net.neoforged.neoforge.client.settings.KeyConflictContext.IN_GAME,net.neoforged.neoforge.client.settings.KeyModifier.NONE,com.mojang.blaze3d.platform.InputConstants.Type.KEYSYM,
        InputConstants.KEY_O,KeyMapping.Category.MISC);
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
    private record Mesh(List<RenderCell> cells,AABB bounds){}
    private record RenderCell(BlockPos pos,List<BakedQuad> quads,int[] colors,BlockState fluid){}
    private static final List<Mesh> MESHES=new ArrayList<>();private static final Deque<List<ProjectionCell>> BAKE=new ArrayDeque<>();
    private static List<RenderCell> building;
    private static List<ProjectionCell> group;
    private static int groupCursor;
    private static AABB groupBounds;
    private static final float PROJECTION_OPACITY = .50F;
    private static final RenderPipeline PROGRESS_PIPELINE = RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
            .withLocation(net.minecraft.resources.Identifier.fromNamespaceAndPath("residenciasaldeoes", "pipeline/builder_progress")).withCull(false).build();
    private static final RenderType PROGRESS_LAYER = RenderType.create("kraftcity_builder_progress",
            RenderSetup.builder(PROGRESS_PIPELINE)
                    .setLayeringTransform(net.minecraft.client.renderer.rendertype.LayeringTransform.VIEW_OFFSET_Z_LAYERING)
                    .createRenderSetup());

    @SubscribeEvent
    public static void registerProgressPipeline(RegisterRenderPipelinesEvent event) {
        event.registerPipeline(PROGRESS_PIPELINE);
        br.com.kraftcity.client.ShaderPasses.registerPositionColorPipeline(PROGRESS_PIPELINE);
    }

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
            } else {
                if (mc.player != null && mc.screen instanceof BuilderScreen)
                    mc.player.containerMenu = mc.player.inventoryMenu;
                mc.setScreen(new BlueprintEditorScreen());
            }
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
        GEOMETRY.clear();
        clearBaker();
    }

    private static void clearBaker(){
        MESHES.clear();
        BAKE.clear();
        building=null;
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

    @SubscribeEvent public static void tick(net.neoforged.neoforge.client.event.ClientTickEvent.Post event){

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

    static void overlay(GuiGraphics graphics){
        if(!observing||draft==null||preview.getBooleanOr("hasPaper", false))return;
        var mc=Minecraft.getInstance();
        if(mc.screen!=null)return;
        var text=Component.translatable("gui.residenciasaldeoes.builder_placement_hint",EDIT_PLACEMENT.getTranslatedKeyMessage());
        int x=(graphics.guiWidth()-mc.font.width(text))/2;
        int y=12;
        graphics.fill(x-4,y-3,x+mc.font.width(text)+4,y+10,0xA0292118);
        graphics.drawString(mc.font,text,x,y,0xFFF6E2B8);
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
        GEOMETRY.keySet().retainAll(required);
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
                if(neighbor==null||!(neighbor.isSolidRender()||cell.state().skipRendering(neighbor,dir)))continue;
                var transformed=turn.rotate(reflect.mirror(dir));
                hidden|=1<<transformed.ordinal();
            }
            if(hidden==0x3f&&cell.state().isSolidRender())continue;
            var at=Blueprint.transform(cell.pos(),size,meshRotation,meshMirror);
            BlockState state;
            try {
                state=Blueprint.transform(cell.state(),meshRotation,meshMirror);
            } catch(RuntimeException incompatible) {
                state=null;
            }
            if(state==null){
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
                building=new ArrayList<>(group.size());
                groupBounds=null;
            }
            var cell=group.get(groupCursor++);
            var rendered=prepareCell(mc,cell);
            if(rendered!=null){
                building.add(rendered);
                var box=unit(cell.pos());
                groupBounds=groupBounds==null?box:groupBounds.minmax(box);
            }
            if(groupCursor>=group.size()){
                if(groupBounds!=null)MESHES.add(new Mesh(List.copyOf(building),groupBounds));
                building=null;
                group=null;
            }
        }
    }

    private static RenderCell prepareCell(Minecraft mc,ProjectionCell cell){
        var state=cell.state();
        if(state.getBlock() instanceof LiquidBlock)return new RenderCell(cell.pos(),List.of(),new int[0],state);
        if(state.getRenderShape()!=RenderShape.MODEL)return null;
        var parts=new ArrayList<BlockModelPart>();
        var model=mc.getModelManager().getBlockModelShaper().getBlockModel(state);
        model.collectParts(RandomSource.create(42),parts);
        var quads=new ArrayList<BakedQuad>();
        for(var part:parts){
            quads.addAll(part.getQuads(null));
            for(var side:Direction.values()){
                if((cell.hiddenFaces() & (1<<side.ordinal()))==0)quads.addAll(part.getQuads(side));
            }
        }
        if(quads.isEmpty()){
            if(state.hasBlockEntity()&&SPECIAL.size()<BuilderPlanning.MARK_LIMIT)SPECIAL.add(cell.pos());
            return null;
        }
        int[] colors=new int[quads.size()];
        for(int index=0;index<quads.size();index++){
            int tintIndex=quads.get(index).tintIndex();
            int color=tintIndex<0?0xFFFFFFFF:mc.getBlockColors().getColor(state,null,null,tintIndex);
            colors[index]=ARGB.color(PROJECTION_OPACITY,color);
        }
        return new RenderCell(cell.pos(),List.copyOf(quads),colors,null);
    }

    private static final float[][][] FLUID_FACES={
        {{0,1,0},{0,1,1},{1,1,1},{1,1,0}},{{0,0,1},{0,0,0},{1,0,0},{1,0,1}},
        {{0,0,0},{0,1,0},{1,1,0},{1,0,0}},{{1,0,1},{1,1,1},{0,1,1},{0,0,1}},
        {{0,0,1},{0,1,1},{0,1,0},{0,0,0}},{{1,0,0},{1,1,0},{1,1,1},{1,0,1}}
    };
    private static final int[][] FLUID_NORMALS={{0,1,0},{0,-1,0},{0,0,-1},{0,0,1},{-1,0,0},{1,0,0}};

    private static void fluid(BlockState state,PoseStack.Pose pose,VertexConsumer out){
        boolean water=state.is(Blocks.WATER);
        var key=net.minecraft.resources.Identifier.withDefaultNamespace(water?"block/water_still":"block/lava_still");
        var sprite=Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(TextureAtlas.LOCATION_BLOCKS).getSprite(key);
        int color=ARGB.color(PROJECTION_OPACITY,water?0x3F76E4:0xFFFFFF);
        for(int f=0;f<FLUID_FACES.length;f++)for(int i=0;i<4;i++){
            var vertex=FLUID_FACES[f][i];
            var normal=FLUID_NORMALS[f];
            out.addVertex(pose,vertex[0],vertex[1],vertex[2]).setColor(color)
                    .setUv(i<=1?sprite.getU0():sprite.getU1(),i==0||i==3?sprite.getV1():sprite.getV0())
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(15728880)
                    .setNormal(pose,normal[0],normal[1],normal[2]);
        }
    }

    private static AABB unit(BlockPos pos){return AABB.unitCubeFromLowerCorner(Vec3.atLowerCornerOf(pos));}

    public static void extract(LevelRenderState level,SubmitNodeCollector collector, Frustum frustum){
        if(br.com.kraftcity.client.ShaderPasses.isShadowPass())return;
        var mc=Minecraft.getInstance();
        if(mc.level==null||mc.player==null)return;
        var camera=level.cameraRenderState;
        var pose=new PoseStack();
        renderedProjections=0;
        if(schema!=null&&showProjection&&mc.level.dimension().identifier().toString().equals(previewDimension)
                &&(!preview.getBooleanOr("allConfirmed", false)||observing||mc.screen instanceof BlueprintEditorScreen
                    ||mc.screen instanceof BlueprintCoordinatesScreen)){
            var display=preview.getBooleanOr("hasPaper", false)?PaperProjectionClient.displayed(mc):placement();
            updateGeometry(display);
            for(var planned:plannedProjections)
                drawProjection(collector,pose,frustum,camera.pos,planned.placement,true,planned.conflicts);
            if(display!=null)drawProjection(collector,pose,frustum,camera.pos,display,false,false);
        }else if(!GEOMETRY.isEmpty()||bakingKey!=-1)clearMeshes();
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        EngineerPaperClient.extract(mc,frustum,partial);
        renderFlights(mc,pose,collector,camera.pos,partial);
        if(!mc.level.dimension().identifier().toString().equals(jobsDimension))return;
        for(var j:jobs){
            for(long post:j.getLongArray("posts").orElseGet(() -> new long[0])){
                if(br.com.kraftcity.employment.client.LimitRenderer.mode(BlockPos.of(post))!=br.com.kraftcity.logistics.LimitViews.Mode.AREA)continue;
                var site=BlockPos.of(j.getLongOr("site",0L));
                bounds(new AABB(Vec3.atLowerCornerOf(site),Vec3.atLowerCornerOf(site.offset(BlockPos.of(j.getLongOr("extent",0L))))),.3F,.65F,1F);
                break;
            }
            if(j.getBooleanOr("complete",false))continue;
            var center=new Vec3(j.getDoubleOr("labelX",0D),j.getDoubleOr("labelY",0D),j.getDoubleOr("labelZ",0D));
            if(camera.pos.distanceToSqr(center)>4096)continue;
            int percent=SchematicPlacement.percent(j.getIntOr("done",0),j.getIntOr("total",0),false);
            pose.pushPose();
            pose.translate(center.x-camera.pos.x,center.y-camera.pos.y,center.z-camera.pos.z);
            pose.mulPose(camera.orientation);
            // The modern camera orientation already faces labels towards the viewer.
            pose.scale(.025F, -.025F, .025F);
            var name=Component.literal(j.getStringOr("name","")).getVisualOrderText();
            var progress=Component.literal(percent+"%").getVisualOrderText();
            int progressWidth=mc.font.width(progress);
            int barWidth=54;
            float left=-(progressWidth+4+barWidth)/2F;
            collector.submitText(pose,-mc.font.width(name)/2F,-12,name,false,Font.DisplayMode.NORMAL,15728880,0xFFFFFFFF,0x70203040,0);
            collector.submitText(pose,left,0,progress,false,Font.DisplayMode.NORMAL,15728880,0xFFA0EEA0,0x70203040,0);
            float barLeft=left+progressWidth+4;
            collector.submitCustomGeometry(pose,PROGRESS_LAYER,(at,out)->{
                float right = barLeft + barWidth;
                progressRect(at, out, barLeft, 1, right, 2, 0xFF385A40);
                progressRect(at, out, barLeft, 7, right, 8, 0xFF385A40);
                progressRect(at, out, barLeft, 2, barLeft + 1, 7, 0xFF385A40);
                progressRect(at, out, right - 1, 2, right, 7, 0xFF385A40);
                float filled = barLeft + 1 + (barWidth - 2) * percent / 100F;
                if (percent > 0) progressRect(at, out, barLeft + 1, 2, filled, 7, 0xFF53DC68);
                if (percent < 100) progressRect(at, out, filled, 2, right - 1, 7, 0xFF212820);
            });
            var status=Component.literal(j.getStringOr("status","")).getVisualOrderText();
            if(mc.font.width(status)>0)
                collector.submitText(pose,-mc.font.width(status)/2F,11,status,false,Font.DisplayMode.NORMAL,15728880,0xFFFFDD99,0x70203040,0);
            pose.popPose();
        }
    }

    private static void renderFlights(Minecraft mc,PoseStack pose,SubmitNodeCollector collector,Vec3 camera,float partialTick){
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
            if(flight.state.getBlock() instanceof LiquidBlock){
                collector.submitCustomGeometry(pose,RenderTypes.entityTranslucent(TextureAtlas.LOCATION_BLOCKS),
                        (matrix,out)->fluid(flight.state,matrix,out));
            }else{
                collector.submitBlock(pose,flight.state,15728880,OverlayTexture.NO_OVERLAY,0);
            }
            pose.popPose();
        }
    }

    private static void progressRect(PoseStack.Pose pose,VertexConsumer out,float x,float y,float right,float bottom,int color){
        out.addVertex(pose,x,bottom,0).setColor(color);
        out.addVertex(pose,right,bottom,0).setColor(color);
        out.addVertex(pose,right,y,0).setColor(color);
        out.addVertex(pose,x,y,0).setColor(color);
    }

    private static void bounds(AABB box,float red,float green,float blue){
        WorldPreviews.box(box,red,green,blue,.8F,0F,1F);
    }

    private static void drawProjection(SubmitNodeCollector collector,PoseStack pose,Frustum frustum,Vec3 camera,
                                       BuilderPlanning.Placement display,boolean confirmed,boolean conflicts){
        var at=display.origin();
        var bounds=new AABB(Vec3.atLowerCornerOf(at),Vec3.atLowerCornerOf(at.offset(SchematicPlacement.extent(size,display.rotation()))));
        if(!frustum.isVisible(bounds))return;
        var meshes=projectionMeshes(display);
        if(!meshes.isEmpty())renderedProjections++;
        pose.pushPose();
        pose.translate(at.getX()-camera.x,at.getY()-camera.y,at.getZ()-camera.z);
        var renderType=RenderTypes.entityTranslucent(TextureAtlas.LOCATION_BLOCKS);
        for(var mesh:meshes){
            if(frustum.isVisible(mesh.bounds.move(at)))collector.submitCustomGeometry(pose,renderType,
                    (matrix,out)->submitCells(mesh.cells,matrix,out));
        }
        pose.popPose();
        if(confirmed){
            bounds(bounds,conflicts?.85F:.42F,conflicts?.58F:.76F,conflicts?.27F:.58F);
            return;
        }
        bounds(bounds,.3F,.65F,1F);
        var face=PaperProjectionClient.highlight(Minecraft.getInstance());
        if(face!=null){
            var outline=switch(face){
                case WEST->bounds.setMaxX(bounds.minX);case EAST->bounds.setMinX(bounds.maxX);
                case DOWN->bounds.setMaxY(bounds.minY);case UP->bounds.setMinY(bounds.maxY);
                case NORTH->bounds.setMaxZ(bounds.minZ);case SOUTH->bounds.setMinZ(bounds.maxZ);
            };
            bounds(outline.inflate(.008),.98F,.72F,.29F);
        }
        renderMarks(frustum,display,display.rotation()==rotation&&display.mirror()==mirror);
    }

    private static void submitCells(List<RenderCell> cells,PoseStack.Pose base,VertexConsumer out){
        var local=base.copy();
        var last=BlockPos.ZERO;
        for(var cell:cells){
            var current=cell.pos;
            local.pose().translate(current.getX()-last.getX(),current.getY()-last.getY(),current.getZ()-last.getZ());
            last=current;
            if(cell.fluid!=null){
                fluid(cell.fluid,local,out);
                continue;
            }
            for(int index=0;index<cell.quads.size();index++){
                int color=cell.colors[index];
                out.putBulkData(local,cell.quads.get(index),ARGB.red(color)/255F,ARGB.green(color)/255F,
                        ARGB.blue(color)/255F,ARGB.alpha(color)/255F,15728880,OverlayTexture.NO_OVERLAY);
            }
        }
    }

    private static void renderMarks(Frustum frustum,BuilderPlanning.Placement display,boolean settled){
        var origin=display.origin();
        var geometry=GEOMETRY.get(geometryKey(display));
        var special=geometry==null?SPECIAL:geometry.special;
        var marks=settled&&planning.contains("origin")&&planning.getLongOr("origin",0L)==origin.asLong()
            ?planning.getListOrEmpty("marks"):new ListTag();
        for(var block:special){
            var bounds=unit(origin.offset(block));
            if(frustum.isVisible(bounds))WorldPreviews.box(bounds,.45F,.65F,.9F,.65F,0F,1F);
        }
        var statuses=BuilderPlanning.Status.values();
        for(var raw:marks){
            var mark=(CompoundTag)raw;
            int status=mark.getIntOr("status",0);
            if(status<0||status>=statuses.length)continue;
            var box=unit(BlockPos.of(mark.getLongOr("pos",0L))).inflate(.005);
            if(!frustum.isVisible(box))continue;
            switch(statuses[status]){
                case SATISFIED -> WorldPreviews.box(box,.35F,.88F,.45F,.75F,0F,1F);
                case UNLOADED, OUTSIDE -> WorldPreviews.box(box,.68F,.48F,1F,.85F,0F,1F);
                default -> WorldPreviews.box(box,1F,.3F,.18F,.85F,0F,1F);
            }
        }
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event){
        clearPreview();FLIGHTS.clear();WORKING.clear();MISSING.clear();jobs=List.of();EngineerPaperClient.clear();PaperProjectionClient.logout();
    }
}
