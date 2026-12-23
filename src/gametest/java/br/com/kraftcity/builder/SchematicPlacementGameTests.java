package br.com.kraftcity.builder;

import br.com.kraftcity.builder.BuilderPlanning.Placement;
import br.com.kraftcity.builder.SchematicPlacement.Mode;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraftforge.gametest.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestNamespace;
import net.minecraftforge.gametest.GameTestDontPrefix;

@GameTestNamespace("residenciasaldeoes")
@GameTestDontPrefix
public final class SchematicPlacementGameTests {
    private static void check(boolean condition, String message) {
        if (!condition) throw new GameTestAssertException(net.minecraft.network.chat.Component.literal(message), 0);
    }

    @GameTest(structure="residenciasaldeoes:empty", environment="residenciasaldeoes:batch/builder_schematic")
    public static void legacy_blueprint_survives_persistence_with_current_block_palette(GameTestHelper h) {
        var oak = Blocks.OAK_LOG.defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X);
        var scheme = new Blueprint(UUID.randomUUID(), "Paleta antiga", new BlockPos(2, 1, 1), List.of(
            new Blueprint.Cell(BlockPos.ZERO, oak), new Blueprint.Cell(BlockPos.ZERO.east(), Blocks.STONE.defaultBlockState())), "");
        var legacy = scheme.save();
        var palette = legacy.getListOrEmpty("palette");
        var oldLog = new CompoundTag();
        oldLog.putString("Name", "minecraft:oak_log");
        var oldProperties = new CompoundTag();
        oldProperties.putString("axis", "x");
        oldLog.put("Properties", oldProperties);
        palette.set(0, oldLog);
        var missing = new CompoundTag();
        missing.putString("Name", "legacy_fixture:ornament");
        palette.set(1, missing);

        var migrated = Blueprint.readStored(legacy);
        var reloaded = Blueprint.readStored(migrated.save());
        check(reloaded.id.equals(scheme.id) && reloaded.cells.getFirst().state() == oak
            && reloaded.unknownBlocks.equals(Map.of("legacy_fixture:ornament", 1)), "Palette or project identity changed on reload");
        var plan = new CompoundTag();
        var replacements = new net.minecraft.nbt.ListTag();
        replacements.add(oldLog);
        plan.put("replacementPalette", replacements);
        plan.putLongArray("replacements", new long[]{BlockPos.ZERO.asLong(), 0});
        check(BuilderPlanning.approved(plan).equals(Map.of(BlockPos.ZERO, oak)), "Legacy terrain approval was lost");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/builder_schematic")
    public static void unknown_native_blocks_require_consent_and_preserve_the_original(GameTestHelper h) {
        var imported=new Blueprint(UUID.randomUUID(),"Integração",new BlockPos(6,4,3),List.of(
            new Blueprint.Cell(new BlockPos(1,1,1),Blocks.STONE.defaultBlockState()),
            new Blueprint.Cell(new BlockPos(2,1,1),Blocks.DIRT.defaultBlockState()),
            new Blueprint.Cell(new BlockPos(3,2,1),Blocks.DIRT.defaultBlockState()),
            new Blueprint.Cell(new BlockPos(4,2,1),Blocks.COBBLESTONE.defaultBlockState())),"").save();
        var palette=imported.getListOrEmpty("palette");
        palette.getCompoundOrEmpty(1).putString("Name","unknown_fixture:limestone");
        palette.getCompoundOrEmpty(2).putString("Name","unknown_fixture:roofing");
        var original=imported.copy();
        var blueprint=Blueprint.readImport(imported,"Integração",null);
        var unknown=Set.of(new BlockPos(2,1,1),new BlockPos(3,2,1),new BlockPos(4,2,1));
        check(blueprint.unknownBlocks.equals(Map.of("unknown_fixture:limestone",2,"unknown_fixture:roofing",1))
            &&blueprint.unknownPositions().equals(unknown)&&blueprint.hardProblems.isEmpty(),"Import lost unknown IDs or positions");
        var data=new BuilderData();
        data.library.put(blueprint.id,blueprint);
        data.stock.setItem(BuilderData.BLANK,new ItemStack(BuilderModule.BLANK.get(),2));
        data.stock.setItem(26,new ItemStack(Items.SPRUCE_PLANKS,5));
        data.ink=100;
        var owner=UUID.randomUUID();
        check(!data.print(blueprint.id,owner)&&data.stock.getItem(BuilderData.BLANK).getCount()==2,
            "Undecided replacement consumed a blank paper");
        var replacement=Blueprint.replacementFor(data);
        check(replacement==Blocks.SPRUCE_PLANKS&&data.print(blueprint.id,owner,replacement),
            "Approved printable scheme did not use the selected stock");
        for(int tick=0;tick<100;tick++)data.printTick();
        var printed=data.stock.getItem(BuilderData.OUTPUT);
        check(printed.is(BuilderModule.PAPER.get())&&data.ink==96&&data.stock.getItem(26).getCount()==5,
            "Printing cost or material reservation changed");
        var restored=BuilderData.load(data.save(new CompoundTag()));
        var paper=restored.papers.get(br.com.kraftcity.persistence.ItemMetadata.copyOrEmpty(printed).read("KraftCityPaper", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
        var adapted=restored.blueprint(paper);
        check(paper.issued&&paper.replacementPositions.equals(unknown)&&adapted.problems.isEmpty()
            &&adapted.materials.equals(Map.of(Items.STONE,1,Items.SPRUCE_PLANKS,3)),"Saved project lost its replacement receipt");
        check(blueprint.cells.stream().map(Blueprint.Cell::pos).toList().equals(adapted.cells.stream().map(Blueprint.Cell::pos).toList())
            &&restored.library.get(blueprint.id).unknownPositions().equals(unknown)&&imported.equals(original),
            "Replacement shifted active indices or modified the original");
        palette.getCompoundOrEmpty(0).putString("Name","minecraft:command_block");
        var forbidden=Blueprint.readImport(imported,"Protegido",null);
        data.library.put(forbidden.id,forbidden);
        check(!forbidden.hardProblems.isEmpty()&&!data.print(forbidden.id,owner,replacement),
            "Consent bypassed a forbidden block");
        imported.getListOrEmpty("blocks").getCompoundOrEmpty(0).putInt("state",99);
        try {
            Blueprint.readImport(imported,"Malformado",null);
            throw new GameTestAssertException(net.minecraft.network.chat.Component.literal("Malformed indices were accepted"), 0);
        }catch(IllegalArgumentException expected){
            check(expected.getMessage().contains("paleta"),"Malformed scheme rejected for the wrong reason");
        }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/builder_schematic")
    public static void brokered_materials_exclude_task_reservations_and_keep_real_blockers(GameTestHelper h) {
        var data=new BuilderData();
        data.stock.setItem(26,new ItemStack(Items.STONE,20));
        var row=BuilderNetwork.materialRows(data,Map.of(Items.STONE,100),Map.of(Items.STONE,90),
            Map.of(Items.STONE,60),Map.of(Items.STONE,9)).getCompoundOrEmpty(0);
        check(row.getIntOr("stock", 0)==20&&row.getIntOr("linked", 0)==60&&row.getIntOr("reserved", 0)==9
            &&row.getIntOr("satisfied", 0)==10&&row.getIntOr("missing", 0)==19,"The ledger double counted stock or a reservation");
        var paper=new BuilderData.Paper(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID());
        var job=new BuilderData.Job(UUID.randomUUID(),paper,false);
        for(var status:Map.of("Aguardando esmeraldas.","Precisa de Esmeraldas",
                "Aguardando suporte em 5, 4, 3.","Aguardando suporte",
                "Suporte inválido em 5, 4, 3.","Aguardando suporte",
                "Aguardando chunk do suporte em 5, 4, 3.","Área da obra indisponível",
                "Conflito preservado no suporte em 5, 4, 3.","Bloco existente em conflito",
                "Acesso bloqueado.","Acesso bloqueado","Expediente interrompido.","Aguardando expediente",
                "Caminhando até a posição fixa.","","Verificando suporte do esquema.","").entrySet()){
            job.status=status.getKey();
            check(BuilderWork.impediment(data,job).equals(status.getValue()),"Wrong blocker for "+job.status);
        }
        job.paused=true;
        check(BuilderWork.impediment(data,job).equals("Obra pausada"),"Pause did not replace the stale blocker");
        job.cancelled=true;
        check(BuilderWork.impediment(data,job).isEmpty(),"Cancelled job retained its text");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/builder_schematic")
    public static void progress_only_reaches_one_hundred_after_verification(GameTestHelper h) {
        for (int progress : new int[]{0,25,50,75,99})
            check(SchematicPlacement.percent(progress,100,false)==progress,"Incorrect displayed percentage "+progress);
        check(SchematicPlacement.percent(100,100,false)==99,"Last placement skipped the final audit");
        check(SchematicPlacement.percent(100,100,true)==100,"Verified project history did not reach 100%");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/builder_schematic")
    public static void odd_even_and_large_holograms_share_the_ground_anchor(GameTestHelper h) {
        var top = h.absolutePos(new BlockPos(2,1,2));
        for (var size : new BlockPos[]{new BlockPos(5,4,5),new BlockPos(15,10,15),
                new BlockPos(8,7,4),new BlockPos(64,16,48)}) {
            var at = SchematicPlacement.centered(top,size,0,0);
            check(at.origin().equals(top.offset(-(size.getX()-1)/2,0,-(size.getZ()-1)/2)),
                "Foundation or center disagreed with the targeted block");
            for (int i=0;i<4;i++) {
                at=SchematicPlacement.adjust(at,size,Mode.ROTATE,Direction.WEST,Direction.EAST,(i%2==0?1:-1));
                check(at.equals(SchematicPlacement.centered(top,size,(i+1)%4,0)),
                    "Rotating the rectangular footprint drifted from its anchor");
            }
            check(SchematicPlacement.positionError(h.getLevel(),at,size,top).isEmpty(),"Valid projected volume refused");
        }
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/builder_schematic")
    public static void relative_inputs_scroll_and_select_the_expected_axes(GameTestHelper h) {
        var size = new BlockPos(8,7,4);
        var original = new Placement(h.absolutePos(new BlockPos(2,1,2)),0,0);
        for (var facing : Direction.Plane.HORIZONTAL) {
            var facade=facing.getOpposite();
            var next=SchematicPlacement.adjust(original,size,Mode.FORWARD,facing,facade,1);
            check(next.origin().equals(original.origin().relative(facing)),"One step forward did not follow the saved axis");
            next=SchematicPlacement.adjust(original,size,Mode.SIDEWAYS,facing,facade,-4);
            check(next.origin().equals(original.origin().relative(facing.getClockWise(),-4)),"Quick sideways step did not retain the reference");
            int mirror=facing.getAxis()==Direction.Axis.X?2:1;
            var mirrored=SchematicPlacement.adjust(original,size,Mode.MIRROR,facing,facade,1);
            check(mirrored.mirror()==mirror&&mirrored.origin().equals(original.origin()),"Wrong lateral mirror");
            check(SchematicPlacement.adjust(mirrored,size,Mode.MIRROR,facing,facade,-1).equals(original),"Mirror did not toggle back");
            for(int turn=0;turn<4;turn++){
                var angled=new Placement(original.origin(),turn,mirror);
                var stored=SchematicPlacement.localFront(facing,angled);
                check(SchematicPlacement.orient(stored,turn,mirror)==facade,"Captured front changed under transform");
            }
        }
        check(SchematicPlacement.adjust(original,size,Mode.VERTICAL,Direction.SOUTH,Direction.NORTH,3)
            .origin().equals(original.origin().above(3)),"Three notches did not move three levels");
        check(java.util.Arrays.equals(Mode.values(),new Mode[]{Mode.VERTICAL,Mode.FORWARD,Mode.SIDEWAYS,Mode.ROTATE,Mode.MIRROR})
            &&Mode.VERTICAL.cycle(-1)==Mode.MIRROR&&Mode.MIRROR.cycle(1)==Mode.VERTICAL,"The five modes are not ordered and cyclic");
        var modes=Mode.values();
        for(int i=0;i<modes.length;i++){
            check(modes[i].wheel(-1)==modes[(i+1)%modes.length],"Scrolling down did not advance the mode");
            check(modes[i].wheel(1)==modes[(i+modes.length-1)%modes.length],"Scrolling up did not reverse the mode");
        }
        check(Mode.VERTICAL.wheel(-5)==Mode.VERTICAL&&Mode.VERTICAL.wheel(.5)==Mode.MIRROR,
            "Wheel wraparound or high-resolution input changed");
        check(SchematicPlacement.wheelSteps(1)==1&&SchematicPlacement.wheelSteps(-1)==-1,
            "The direct Ctrl adjustment direction changed");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/builder_schematic")
    public static void clipping_and_directional_models_match_construction(GameTestHelper h) {
        var size = new BlockPos(8,7,4);
        var level = h.getLevel();
        var origin = h.absolutePos(new BlockPos(2,1,2)).atY((level.getMaxY() + 1)-size.getY());
        var upper = new Placement(origin,1,1);
        check(SchematicPlacement.positionError(level,upper,size,origin).isEmpty(),"Last valid layer was rejected");
        check(!SchematicPlacement.positionError(level,SchematicPlacement.adjust(upper,size,Mode.VERTICAL,Direction.SOUTH,Direction.NORTH,1),size,origin).isEmpty(),
            "Part of the projected volume crosses the world's ceiling");
        var stair = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING,Direction.EAST);
        var door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING,Direction.EAST)
            .setValue(DoorBlock.HINGE,DoorHingeSide.LEFT);
        var turnedStair = Blueprint.transform(stair,upper.rotation(),upper.mirror());
        var turnedDoor = Blueprint.transform(door,upper.rotation(),upper.mirror());
        check(turnedStair.getValue(StairBlock.FACING)==Direction.NORTH&&turnedDoor.getValue(DoorBlock.FACING)==Direction.NORTH
            &&turnedDoor.getValue(DoorBlock.HINGE)==DoorHingeSide.RIGHT,"Rotated and mirrored directional state was lost");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/builder_schematic")
    public static void unconfirmed_projection_survives_storage_without_starting_an_order(GameTestHelper h) {
        var data=new BuilderData();
        var draft=new BuilderData.Paper(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID());
        draft.issued=draft.positioned=true;
        draft.origin=new BlockPos(42,-54,12);
        draft.rotation=3;
        draft.mirror=2;
        draft.reference=Direction.EAST;
        draft.front=Direction.WEST;
        data.papers.put(draft.id,draft);
        var saved=data.save(new CompoundTag());
        var restored=BuilderData.load(saved).papers.get(draft.id);
        check(restored.origin.equals(draft.origin)&&restored.positioned&&restored.rotation==3&&restored.mirror==2
            &&restored.reference==Direction.EAST&&restored.front==Direction.WEST&&!restored.confirmed&&restored.job==null&&restored.schema.equals(draft.schema),"Draft persistence approved or lost the paper");
        var old=saved.getListOrEmpty("papers").getCompoundOrEmpty(0);
        old.remove("positioned");
        old.remove("reference");
        old.remove("front");
        old.putBoolean("confirmed",true);
        restored=BuilderData.load(saved).papers.get(draft.id);
        check(restored.positioned&&restored.confirmed&&restored.front==Direction.NORTH&&restored.reference==Direction.SOUTH,"Already confirmed papers were not migrated");
        h.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/builder_schematic")
    public static void ranks_start_at_the_left_corner_and_labels_use_the_transformed_dimensions(GameTestHelper h) {
        var origin=h.absolutePos(new BlockPos(7,2,3));
        var sizes=List.of(new BlockPos(3,2,3),new BlockPos(5,2,5),new BlockPos(10,2,10),new BlockPos(4,7,3),new BlockPos(1,1,1),new BlockPos(17,4,6),
            new BlockPos(6,18,29),new BlockPos(11,11,12),new BlockPos(7,5,9));
        for(var size:sizes)for(int rotation=0;rotation<4;rotation++)for(int mirror=0;mirror<3;mirror++){
            var extent=SchematicPlacement.extent(size,rotation);
            var center=SchematicPlacement.labelCenter(origin,extent);
            double x=origin.getX()+extent.getX()*.5;
            var expected=new Vec3(x,origin.getY()+extent.getY()/2.0,origin.getZ()+extent.getZ()+1.0);
            check(center.distanceToSqr(expected)<1e-10,"Progress label did not center outside the geographical south face");
            var blocks=new BlockPos[extent.getX()*extent.getZ()*2];
            for(var at:BlockPos.betweenClosed(BlockPos.ZERO,new BlockPos(extent.getX()-1,1,extent.getZ()-1))){
                int rank=SchematicPlacement.rowOrder(at,extent);
                check(blocks[rank]==null,"Two cells share the same priority");
                blocks[rank]=at.immutable();
            }
            int width=extent.getX(),depth=extent.getZ();
            for(int layer=0;layer<2;layer++)for(int row=0;row<depth;row++){
                var first=blocks[(layer*depth+row)*width];
                check(first.equals(new BlockPos(row%2==0?0:width-1,layer,row)),
                    "A row started at the wrong geographic corner or height");
            }
            for(int i=1;i<blocks.length;i++){
                if(blocks[i].getY()!=blocks[i-1].getY())continue;
                check(blocks[i].distSqr(blocks[i-1])==1,"The order jumped within a layer");
            }
        }
        h.succeed();
    }

    private SchematicPlacementGameTests() {}
}
