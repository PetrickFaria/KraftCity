package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.employment.EmploymentData;
import br.com.kraftcity.employment.Profession;
import br.com.kraftcity.persistence.ItemStackNbt;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.DropChances;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.storage.ValueOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mob.class)
abstract class ApiaryHandSaveMixin {
    @Inject(method = "addAdditionalSaveData", at = @At("RETURN"))
    private void kraftcity$saveRealHandOnly(ValueOutput output, CallbackInfo callback) {
        if (!((Object)this instanceof Villager worker) || !(worker.level() instanceof ServerLevel level)) return;
        var original = worker.getPersistentData().getCompound("KCOriginalHand");
        if (original.isEmpty()) return;
        var station = EmploymentData.get(level).assigned(worker.getUUID());
        if (station == null || station.profession != Profession.BEEKEEPER && station.profession != Profession.LUMBERJACK) return;
        var equipment = new EntityEquipment();
        for (var slot : EquipmentSlot.values()) equipment.set(slot, worker.getItemBySlot(slot));
        equipment.set(EquipmentSlot.MAINHAND, ItemStackNbt.read(original.orElseThrow()));
        if (equipment.isEmpty()) output.discard("equipment");
        else output.store("equipment", EntityEquipment.CODEC, equipment);
        output.store("drop_chances", DropChances.CODEC, worker.getDropChances().withEquipmentChance(EquipmentSlot.MAINHAND, .085F));
    }
}
