package br.com.kraftcity.builder;

import br.com.kraftcity.builder.BuilderPlanning.Placement;
import br.com.kraftcity.builder.SchematicPlacement.Mode;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("residenciasaldeoes")
@PrefixGameTestTemplate(false)
public final class SchematicPlacementGameTests {
    private static void check(boolean condition, String message) {
        if (!condition) throw new GameTestAssertException(message);
    }

    @GameTest(template="empty",batch="builder_schematic")
    public static void odd_even_and_large_holograms_share_the_ground_anchor(GameTestHelper h) {
        var top = h.absolutePos(new BlockPos(2,1,2));
        for (var size : new BlockPos[]{new BlockPos(5,4,5),new BlockPos(15,10,15),
                new BlockPos(8,7,4),new BlockPos(64,16,48)}) {
            var at = SchematicPlacement.centered(top,size,0,0);
            check(at.origin().equals(top.offset(-(size.getX()-1)/2,0,-(size.getZ()-1)/2)),
                "Foundation or center disagreed with the targeted block");
            for (int i=0;i<4;i++) {
                at=SchematicPlacement.adjust(at,size,Mode.ROTATE,Direction.WEST,1);
                check(at.equals(SchematicPlacement.centered(top,size,(i+1)%4,0)),
                    "Rotating the rectangular footprint drifted from its anchor");
            }
            check(SchematicPlacement.positionError(h.getLevel(),at,size,top).isEmpty(),"Valid projected volume refused");
        }
        h.succeed();
    }

    @GameTest(template="empty",batch="builder_schematic")
    public static void relative_inputs_scroll_and_select_the_expected_axes(GameTestHelper h) {
        var size = new BlockPos(8,7,4);
        var original = new Placement(h.absolutePos(new BlockPos(2,1,2)),0,0);
        var center = Vec3.atLowerCornerOf(original.origin()).add(4,3.5,2);
        for (var direction : Direction.Plane.HORIZONTAL) {
            var normal = Vec3.atLowerCornerOf(direction.getNormal());
            var face = SchematicPlacement.aimedFace(original,size,center.add(normal.scale(15)),normal.reverse());
            check(face==direction,"Wrong selected face");
            check(SchematicPlacement.adjust(original,size,Mode.HORIZONTAL,face,1).origin().equals(original.origin().relative(face)),
                "Normal horizontal scroll was not a one-block translation");
            check(SchematicPlacement.adjust(original,size,Mode.HORIZONTAL,face,-4).origin().equals(original.origin().relative(face,-4)),
                "Quick movement did not stay on the selected axis");
            int mirror = face.getAxis()==Direction.Axis.X?1:2;
            var mirrored = SchematicPlacement.adjust(original,size,Mode.MIRROR,face,1);
            check(mirrored.mirror()==mirror&&mirrored.origin().equals(original.origin()),"Wrong mirror axis");
            check(SchematicPlacement.adjust(mirrored,size,Mode.MIRROR,face,-1).equals(original),"Mirror did not toggle back");
        }
        check(SchematicPlacement.adjust(original,size,Mode.VERTICAL,null,3).origin().equals(original.origin().above(3)),
            "Three input steps did not raise the hologram three blocks");
        check(Mode.DEPLOY.cycle(-1)==Mode.MIRROR&&Mode.MIRROR.cycle(1)==Mode.DEPLOY,"Mode selection did not wrap");
        h.succeed();
    }

    @GameTest(template="empty",batch="builder_schematic")
    public static void clipping_and_directional_models_match_construction(GameTestHelper h) {
        var size = new BlockPos(8,7,4);
        var level = h.getLevel();
        var origin = h.absolutePos(new BlockPos(2,1,2)).atY(level.getMaxBuildHeight()-size.getY());
        var upper = new Placement(origin,1,1);
        check(SchematicPlacement.positionError(level,upper,size,origin).isEmpty(),"Last valid layer was rejected");
        check(!SchematicPlacement.positionError(level,SchematicPlacement.adjust(upper,size,Mode.VERTICAL,null,1),size,origin).isEmpty(),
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

    @GameTest(template="empty",batch="builder_schematic")
    public static void unconfirmed_projection_survives_storage_without_starting_an_order(GameTestHelper h) {
        var data=new BuilderData();
        var draft=new BuilderData.Paper(UUID.randomUUID(),UUID.randomUUID(),UUID.randomUUID());
        draft.issued=draft.positioned=true;
        draft.origin=new BlockPos(42,-54,12);
        draft.rotation=3;
        draft.mirror=2;
        data.papers.put(draft.id,draft);
        var saved=data.save(new CompoundTag());
        var restored=BuilderData.load(saved).papers.get(draft.id);
        check(restored.origin.equals(draft.origin)&&restored.positioned&&restored.rotation==3&&restored.mirror==2
            &&!restored.confirmed&&restored.job==null&&restored.schema.equals(draft.schema),"Draft persistence approved or lost the paper");
        var old=saved.getList("papers",Tag.TAG_COMPOUND).getCompound(0);
        old.remove("positioned");
        old.putBoolean("confirmed",true);
        restored=BuilderData.load(saved).papers.get(draft.id);
        check(restored.positioned&&restored.confirmed,"Already confirmed papers were not migrated");
        h.succeed();
    }

    private SchematicPlacementGameTests() {}
}
