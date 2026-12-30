package br.com.kraftcity.military.client;

import br.com.kraftcity.equipment.BasicArmorMaterial;
import br.com.residenciasaldeoes.mixin.SoldierModelPartAccessor;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.equipment.EquipmentAssets;

/** Suppresses cloth beneath armor during the resident model pass. */
public final class SoldierArmorCoverage implements AutoCloseable {
    private final List<ModelPart> hidden = new ArrayList<>(3);

    public SoldierArmorCoverage(Villager villager, ModelPart root) {
        if (standardArmor(villager, EquipmentSlot.LEGS)) {
            hide(FreshVillagerParts.coat(root));
            // Chainmail is perforated and needs the resident's legs behind it.
            if (standardArmor(villager, EquipmentSlot.FEET)
                    && !chainmail(villager, EquipmentSlot.LEGS) && !chainmail(villager, EquipmentSlot.FEET)) {
                hide(FreshVillagerParts.leg(root, "left_leg"));
                hide(FreshVillagerParts.leg(root, "right_leg"));
            }
        }
    }

    private void hide(FreshVillagerParts.Anchor anchor) {
        if (anchor == null) return;
        ModelPart part = anchor.chain().getLast();
        // CEM and vanilla both honor skipDraw and continue traversing children.
        // Restrict this to a lone covered cuboid so attachments remain visible.
        if (((SoldierModelPartAccessor) (Object) part).kraftcity$cubes().size() != 1) return;
        part.skipDraw = true;
        hidden.add(part);
    }

    private static boolean chainmail(Villager villager, EquipmentSlot slot) {
        var equipment = villager.getItemBySlot(slot).get(DataComponents.EQUIPPABLE);
        return equipment != null && equipment.assetId().filter(EquipmentAssets.CHAINMAIL::equals).isPresent();
    }

    private static boolean standardArmor(Villager villager, EquipmentSlot slot) {
        var equipment = villager.getItemBySlot(slot).get(DataComponents.EQUIPPABLE);
        return equipment != null && equipment.slot() == slot && equipment.assetId().filter(key ->
                key.identifier().getNamespace().equals("minecraft") || key.equals(BasicArmorMaterial.WOOD.assetId())
                        || key.equals(BasicArmorMaterial.STONE.assetId()) || key.equals(BasicArmorMaterial.EMERALD.assetId()))
                .isPresent();
    }

    @Override
    public void close() {
        for (var part : hidden) part.skipDraw = false;
    }
}
