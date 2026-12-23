package br.com.kraftcity.test.mixin;

import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.world.level.block.entity.TestInstanceBlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameTestInfo.class)
abstract class GameTestFixtureChunksMixin {
    // Autonomous workers travel beyond the template. Wait for the adjoining
    // chunks before advancing the native test clock, even across a chunk seam.
    private static final int ROUTE_MARGIN = 16;

    @Inject(method = "prepareTestStructure", at = @At("RETURN"))
    private void kraftcity$loadRouteChunks(CallbackInfoReturnable<GameTestInfo> callback) {
        var test = callback.getReturnValue();
        if (test == null || !test.id().getNamespace().equals("residenciasaldeoes")) return;

        var level = test.getLevel();
        kraftcity$routeBounds(test.getTestInstanceBlockEntity()).intersectingChunks()
            .forEach(chunk -> level.setChunkForced(chunk.x(), chunk.z(), true));
    }

    @Redirect(
        method = "tick",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/entity/TestInstanceBlockEntity;getStructureBoundingBox()Lnet/minecraft/world/level/levelgen/structure/BoundingBox;")
    )
    private BoundingBox kraftcity$waitForRouteChunks(TestInstanceBlockEntity structure) {
        var test = (GameTestInfo) (Object) this;
        return test.id().getNamespace().equals("residenciasaldeoes")
            ? kraftcity$routeBounds(structure)
            : structure.getStructureBoundingBox();
    }

    private static BoundingBox kraftcity$routeBounds(TestInstanceBlockEntity structure) {
        return structure.getStructureBoundingBox().inflatedBy(ROUTE_MARGIN, 0, ROUTE_MARGIN);
    }
}
