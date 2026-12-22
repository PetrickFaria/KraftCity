package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.builder.BuilderSafety;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Entity.class)
abstract class ConstructionCollisionMixin {
    @Redirect(method = "collide", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/Level;getEntityCollisions(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
    private List<VoxelShape> kraftcity$constructionBarriers(Level level, Entity entity, AABB sweep) {
        var normal = level.getEntityCollisions(entity,sweep);
        if (!(entity instanceof Villager villager) || !(level instanceof ServerLevel server)) return normal;
        var barriers = BuilderSafety.movementBarriers(server,villager,sweep);
        if (barriers.isEmpty()) return normal;
        var collisions = new ArrayList<>(normal);
        collisions.addAll(barriers);
        return collisions;
    }
}
