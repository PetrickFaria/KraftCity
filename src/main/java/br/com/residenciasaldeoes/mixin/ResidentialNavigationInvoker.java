package br.com.residenciasaldeoes.mixin;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.pathfinder.Path;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(PathNavigation.class)
public interface ResidentialNavigationInvoker {
    @Invoker("createPath")
    Path kraftcity$residentialPath(Set<BlockPos> targets, int padding, boolean startsAbove, int accuracy, float range);
}
