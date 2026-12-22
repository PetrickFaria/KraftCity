package br.com.kraftcity.military.client;

import br.com.kraftcity.equipment.BasicArmorMaterial;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Matrix3f;
import com.mojang.math.Matrix4f;
import java.util.ArrayDeque;
import java.util.Deque;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.equipment.ArmorMaterials;

/** Records the matrices that emitted the visible leg geometry in the current render. */
public final class SoldierLegPoseCapture {
    private static final ThreadLocal<Deque<SoldierLegPoseCapture>> FRAMES = new ThreadLocal<>();

    private final Villager villager;
    private final ModelPart root;
    private final boolean fullyArmored;
    private boolean resolved;
    private FreshVillagerParts.Anchor left, right, coat;
    private Matrices leftPose, rightPose;

    private record Matrices(Matrix4f pose, Matrix3f normal) {
        Matrices(PoseStack.Pose source) {
            this(source.pose().copy(), source.normal().copy());
        }
    }

    private SoldierLegPoseCapture(Villager villager, ModelPart root) {
        this.villager = villager;
        this.root = root;
        fullyArmored = usesStandardArmorModel(villager, EquipmentSlot.LEGS) && usesStandardArmorModel(villager, EquipmentSlot.FEET);
    }

    private static boolean usesStandardArmorModel(Villager villager, EquipmentSlot slot) {
        return villager.getItemBySlot(slot).getItem() instanceof ArmorItem armor
                && armor.getSlot() == slot && (armor.getMaterial() instanceof ArmorMaterials
                    || armor.getMaterial() instanceof BasicArmorMaterial);
    }

    public static void begin(Villager villager, ModelPart root) {
        var frames = FRAMES.get();
        if (frames == null) {
            frames = new ArrayDeque<>();
            FRAMES.set(frames);
        }
        frames.push(new SoldierLegPoseCapture(villager, root));
    }

    public static void end(Villager villager) {
        var frames = FRAMES.get();
        if (frames == null || frames.peek().villager != villager) return;
        frames.pop();
        if (frames.isEmpty()) FRAMES.remove();
    }

    public static boolean record(ModelPart.Cube cube, PoseStack.Pose pose) {
        var frames = FRAMES.get();
        if (frames == null) return false;
        var frame = frames.peek();
        // Resolve after model providers have selected and prepared this frame's geometry.
        if (!frame.resolved) {
            frame.resolved = true;
            frame.left = FreshVillagerParts.leg(frame.root, "left_leg");
            frame.right = FreshVillagerParts.leg(frame.root, "right_leg");
            if (!frame.villager.getItemBySlot(EquipmentSlot.LEGS).isEmpty())
                frame.coat = FreshVillagerParts.coat(frame.root);
        }
        // The long robe is attached to the breathing torso. Its hem can cover both independently animated leggings.
        if (frame.coat != null && frame.coat.geometry() == cube) return true;
        if (frame.left != null && frame.left.geometry() == cube) {
            if (frame.leftPose == null) frame.leftPose = new Matrices(pose);
            return frame.fullyArmored;
        }
        if (frame.right != null && frame.right.geometry() == cube) {
            if (frame.rightPose == null) frame.rightPose = new Matrices(pose);
            return frame.fullyArmored;
        }
        return false;
    }

    static boolean apply(Villager villager, boolean left, PoseStack poses) {
        var frames = FRAMES.get();
        if (frames == null || frames.peek().villager != villager) return false;
        var frame = frames.peek();
        var matrix = left ? frame.leftPose : frame.rightPose;
        if (matrix == null) return false;
        poses.last().pose().load(matrix.pose());
        poses.last().normal().load(matrix.normal());
        (left ? frame.left : frame.right).alignGeometry(poses, false);
        return true;
    }
}
