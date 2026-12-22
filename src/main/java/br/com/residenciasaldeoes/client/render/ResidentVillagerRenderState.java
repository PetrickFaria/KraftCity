package br.com.residenciasaldeoes.client.render;

import br.com.kraftcity.builder.client.BuilderClient;
import br.com.kraftcity.employment.client.WorkerPose;
import br.com.residenciasaldeoes.client.ResidentAppearanceModels;
import br.com.residenciasaldeoes.client.ResidentOpacity;
import br.com.residenciasaldeoes.client.VillagerSkinTextures;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.npc.villager.Villager;

public final class ResidentVillagerRenderState extends VillagerRenderState {
    public Villager villager;
    public Identifier skin;
    public boolean completeSkin;
    public boolean steve;
    public boolean building;
    public boolean workArms;
    public boolean soldier;
    public float swimTilt;
    public int opacity;

    public void extractResident(Villager villager, float partialTick) {
        this.villager = villager;
        var id = villager.getUUID();
        skin = VillagerSkinTextures.get(id);
        completeSkin = skin != null && VillagerSkinTextures.isComplete(id);
        steve = ResidentAppearanceModels.usesSteve(villager);
        building = BuilderClient.working(villager);
        workArms = WorkerPose.usesWorkArms(villager);
        soldier = WorkerPose.soldier(villager);
        swimTilt = WorkerPose.aquaristTilt(villager, partialTick);
        opacity = ResidentOpacity.get(id);
    }

    public int tint() {
        return ARGB.color(Math.round(opacity * 2.55F), 255, 255, 255);
    }
}
