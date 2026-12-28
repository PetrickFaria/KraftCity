package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.military.HorseStrike;
import net.minecraft.client.renderer.entity.state.EquineRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(EquineRenderState.class)
public abstract class EquineStrikeStateMixin implements HorseStrike.RenderState {
    @Unique private float kraftcity$strikeAge = -1;

    @Override public void kraftcity$setStrikeAge(float age) { kraftcity$strikeAge = age; }
    @Override public float kraftcity$strikeAge() { return kraftcity$strikeAge; }
}
