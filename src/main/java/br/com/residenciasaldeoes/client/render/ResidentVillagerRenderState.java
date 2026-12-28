package br.com.residenciasaldeoes.client.render;

import br.com.kraftcity.builder.client.BuilderClient;
import br.com.kraftcity.employment.client.WorkerPose;
import br.com.residenciasaldeoes.client.ResidentAppearanceModels;
import br.com.residenciasaldeoes.client.ResidentOpacity;
import br.com.residenciasaldeoes.client.VillagerSkinTextures;
import net.minecraft.client.renderer.entity.state.VillagerRenderState;
import net.minecraft.world.entity.Pose;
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
    public float mountedRear;
    public int opacity;

    public void extractResident(Villager villager, float partialTick) {
        this.villager = villager;
        alignSleepingRender(villager);
        var id = villager.getUUID();
        steve = ResidentAppearanceModels.usesSteve(villager);
        skin = VillagerSkinTextures.get(id, !steve);
        completeSkin = skin != null && VillagerSkinTextures.isComplete(id);
        building = BuilderClient.working(villager);
        workArms = WorkerPose.usesWorkArms(villager);
        soldier = WorkerPose.soldier(villager);
        swimTilt = WorkerPose.aquaristTilt(villager, partialTick);
        mountedRear = WorkerPose.mountedKnight(villager)
                ? ((net.minecraft.world.entity.animal.equine.Horse) villager.getVehicle()).getStandAnim(partialTick) : 0;
        opacity = ResidentOpacity.get(id);
    }

    private void alignSleepingRender(Villager villager) {
        if (!hasPose(Pose.SLEEPING)) return;
        var bed = villager.getSleepingPos().orElse(null);
        if (bed == null || bedOrientation == null) {
            pose = Pose.STANDING;
            return;
        }
        // Sleep data can arrive while ordinary movement is still interpolating.
        x = bed.getX() + .5;
        y = bed.getY() + .6875;
        z = bed.getZ() + .5;
    }

    public int tint() {
        return ARGB.color(Math.round(opacity * 2.55F), 255, 255, 255);
    }
}
