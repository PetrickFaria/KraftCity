package br.com.kraftcity.test.mixin;

import net.minecraft.gametest.framework.StructureGridSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(StructureGridSpawner.class)
abstract class GameTestGridMixin {
    // Routes, supplies and yards extend beyond the test template. Separate
    // neighboring scenes by four chunks so one fixture cannot overwrite another.
    private static final int WORKSITE_GAP = 64;

    @ModifyConstant(method = "spawnStructure", constant = @Constant(intValue = 5))
    private int kraftcity$spaceColumns(int vanillaGap) {
        return WORKSITE_GAP;
    }

    @ModifyConstant(method = "spawnStructure", constant = @Constant(intValue = 6))
    private int kraftcity$spaceRows(int vanillaGap) {
        return WORKSITE_GAP;
    }
}
