package br.com.kraftcity.military.client;

import br.com.kraftcity.equipment.BasicArmorMaterial;
import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.villager.Villager;

/** Identifies the model geometry covered by the native equipment layers. */
public final class SoldierLegPoseCapture {
    private record CoveredParts(ModelPart.Cube coat, ModelPart.Cube left, ModelPart.Cube right) {}
    private static final ThreadLocal<Deque<CoveredParts>> FRAMES = new ThreadLocal<>();

    private SoldierLegPoseCapture() {}

    private static boolean usesStandardArmorModel(Villager villager, EquipmentSlot slot) {
        var data = villager.getItemBySlot(slot).get(DataComponents.EQUIPPABLE);
        return data != null && data.slot() == slot && data.assetId().filter(key ->
                key.identifier().getNamespace().equals("minecraft") || (key.equals(BasicArmorMaterial.WOOD.assetId()) || key.equals(BasicArmorMaterial.STONE.assetId()) || key.equals(BasicArmorMaterial.EMERALD.assetId()))).isPresent();
    }

    public static void begin(Villager villager, ModelPart root) {
        var frames = FRAMES.get();
        if (frames == null) {
            frames = new ArrayDeque<>();
            FRAMES.set(frames);
        }
        boolean leggings = usesStandardArmorModel(villager, EquipmentSlot.LEGS);
        boolean fullyArmored = leggings && usesStandardArmorModel(villager, EquipmentSlot.FEET);
        frames.push(new CoveredParts(leggings ? geometry(FreshVillagerParts.coat(root)) : null,
                fullyArmored ? geometry(FreshVillagerParts.leg(root, "left_leg")) : null,
                fullyArmored ? geometry(FreshVillagerParts.leg(root, "right_leg")) : null));
    }

    private static ModelPart.Cube geometry(FreshVillagerParts.Anchor anchor) {
        return anchor == null ? null : anchor.geometry();
    }

    public static void end() {
        var frames = FRAMES.get();
        if (frames == null) return;
        frames.pop();
        if (frames.isEmpty()) FRAMES.remove();
    }

    public static boolean covered(ModelPart.Cube cube) {
        var frames = FRAMES.get();
        if (frames == null) return false;
        var parts = frames.peek();
        return cube == parts.coat || cube == parts.left || cube == parts.right;
    }
}
