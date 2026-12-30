package br.com.residenciasaldeoes.mixin;

import br.com.kraftcity.military.Military;
import net.minecraft.world.entity.*;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlocksAttacks;
import net.minecraft.world.level.Level;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.DamageTypeTags;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** LivingEntity's defaults do not wear villager armor/shields. Apply the vanilla player costs only to soldiers. */
@Mixin(LivingEntity.class)
public abstract class MilitaryEquipmentMixin {
    @Inject(method="hurtArmor",at=@At("HEAD")) private void kraftcity$armor(DamageSource source,float damage,CallbackInfo ci){
        var v=(LivingEntity)(Object)this;if(v.level().isClientSide()||!Military.isSoldier(v)||source.is(DamageTypeTags.BYPASSES_ARMOR))return;
        int amount=Math.max(1,(int)(damage/4));for(var slot:new EquipmentSlot[]{EquipmentSlot.HEAD,EquipmentSlot.CHEST,EquipmentSlot.LEGS,EquipmentSlot.FEET}){
            var stack=v.getItemBySlot(slot);if(wears(stack,slot,source))stack.hurtAndBreak(amount,v, slot);
        }var s=Military.station(v);if(s!=null)s.setChanged();
    }
    @Inject(method="hurtHelmet",at=@At("HEAD")) private void kraftcity$helmet(DamageSource source,float damage,CallbackInfo ci){
        var v=(LivingEntity)(Object)this;if(v.level().isClientSide()||!Military.isSoldier(v))return;var stack=v.getItemBySlot(EquipmentSlot.HEAD);
        if(wears(stack,EquipmentSlot.HEAD,source))stack.hurtAndBreak(Math.max(1,(int)(damage/4)),v, EquipmentSlot.HEAD);var s=Military.station(v);if(s!=null)s.setChanged();
    }
    @ModifyArg(method="applyItemBlocking", at=@At(value="INVOKE", target="Ljava/lang/Math;acos(D)D"))
    private double kraftcity$shieldAngle(double cosine) {
        // The vanilla float look vector can put a directly rearward attack just below -1.
        // Keep acos finite so the shield's damage reduction can enforce its blocking angle.
        return Military.isSoldier((LivingEntity) (Object) this) ? Math.clamp(cosine, -1.0, 1.0) : cosine;
    }

    @Redirect(method="applyItemBlocking",at=@At(value="INVOKE",target=
            "Lnet/minecraft/world/item/component/BlocksAttacks;hurtBlockingItem(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/InteractionHand;FI)V"))
    private void kraftcity$shieldWear(BlocksAttacks shield,Level level,ItemStack stack,LivingEntity user,
            net.minecraft.world.InteractionHand hand,float blockedDamage,int fixedDamage){
        shield.hurtBlockingItem(level,stack,user,hand,blockedDamage,fixedDamage);
        // Vanilla charges only players. NeoForge has already approved shield wear at this call site.
        if(level.isClientSide()||!Military.isSoldier(user))return;
        var station=Military.station(user);
        int wear=fixedDamage<0?shield.itemDamage().apply(blockedDamage):fixedDamage;
        if(wear<=0)return;
        stack.hurtAndBreak(wear,user,hand.asEquipmentSlot());
        if (stack.isEmpty()) user.stopUsingItem();
        if(station!=null)station.setChanged();
    }
    private static boolean wears(ItemStack stack, EquipmentSlot slot, DamageSource source) {
        var equippable=stack.get(DataComponents.EQUIPPABLE);
        var resistance=stack.get(DataComponents.DAMAGE_RESISTANT);
        return equippable!=null&&equippable.slot()==slot&&stack.isDamageableItem()
                &&(resistance==null||!resistance.isResistantTo(source));
    }
}
