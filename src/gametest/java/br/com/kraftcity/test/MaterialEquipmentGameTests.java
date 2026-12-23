package br.com.kraftcity.test;

import br.com.kraftcity.compat.WorkerActor;
import br.com.kraftcity.KraftCity;
import br.com.kraftcity.equipment.MaterialEquipment;
import br.com.kraftcity.industry.IndustrialTools;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraftforge.gametest.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraftforge.gametest.GameTestNamespace;
import net.minecraftforge.gametest.GameTestDontPrefix;

@GameTestNamespace(KraftCity.MOD_ID)
@GameTestDontPrefix
public final class MaterialEquipmentGameTests {
    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/kraftcity_material_equipment")
    public static void seven_player_bows_shoot_real_arrows_with_wear_and_enchantments(GameTestHelper test) {
        var level = test.getLevel();
        var player = ForgeFixtures.survivalPlayer(level, new GameProfile(UUID.randomUUID(), "EquipmentArcher"));
        player.snapTo(test.absolutePos(new net.minecraft.core.BlockPos(1, 2, 1)), 0, 0);
        var materials = List.of(Items.OAK_PLANKS, Items.COBBLESTONE, Items.IRON_INGOT, Items.GOLD_INGOT,
            Items.EMERALD, Items.DIAMOND, Items.NETHERITE_INGOT);
        var bows = MaterialEquipment.bows();
        var target = net.minecraft.world.entity.EntityTypes.ARMOR_STAND.create(level,
                net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        double previous = 0;
        for (int i = 0; i < bows.size(); i++) {
            var bow = (BowItem)bows.get(i);
            var stack = new ItemStack(bow);
            var ammo = new ItemStack(Items.ARROW, 2);
            player.getInventory().setItem(0, stack);
            player.getInventory().setItem(1, ammo);
            check(br.com.kraftcity.test.ForgeFixtures.enchantment(level, Enchantments.POWER).value().canEnchant(stack), "Power rejected: " + stack);
            stack.enchant(br.com.kraftcity.test.ForgeFixtures.enchantment(level, Enchantments.POWER), 1);
            if (i > 0) check(stack.isValidRepairItem(new ItemStack(materials.get(i))), "Repair rejected: " + stack);
            bow.releaseUsing(stack, level, player, stack.getUseDuration(player) - 20);
            var shots = level.getEntitiesOfClass(AbstractArrow.class, player.getBoundingBox().inflate(4),
                arrow -> arrow.getOwner() == player);
            check(ammo.getCount() == 1 && stack.getDamageValue() == 1 && shots.size() == 1,
                "Expected one regular projectile, arrow consumed and bow wear: " + stack
                    + " ammo=" + ammo.getCount() + " wear=" + stack.getDamageValue() + " shots=" + shots.size());
            var arrow = shots.get(0);
            float baseDamage = (float) ((br.com.residenciasaldeoes.mixin.ArrowBaseDamageAccessor) arrow).kraftcity$baseDamage();
            var weapon = java.util.Objects.requireNonNull(arrow.getWeaponItem(), "Arrow lost its weapon snapshot");
            var damage = EnchantmentHelper.modifyDamage(level, weapon, target,
                    arrow.damageSources().arrow(arrow, player), baseDamage);
            check(damage > previous && (i != 0 || damage == 3),
                "Unexpected player bow damage: " + damage + " for " + stack);
            previous = damage;
            arrow.discard();
            var restored = br.com.kraftcity.persistence.ItemStackNbt.read(br.com.kraftcity.persistence.ItemStackNbt.write(stack));
            check(restored.is(bow) && restored.getDamageValue() == 1
                && EnchantmentHelper.getItemEnchantmentLevel(br.com.kraftcity.test.ForgeFixtures.enchantment(level, Enchantments.POWER), restored) == 1,
                "Bow NBT changed: " + stack);
            player.getInventory().setItem(1, ItemStack.EMPTY);
            bow.releaseUsing(stack, level, player, stack.getUseDuration(player) - 20);
            check(stack.getDamageValue() == 1, "Unloaded bow consumed durability");
        }
        check(bows.get(0) == Items.BOW && Items.BOW.getDefaultInstance().getMaxDamage() == 384, "Vanilla bow changed");
        check(MaterialEquipment.STONE_BOW.get().getDefaultInstance().getMaxDamage() == MaterialEquipment.GOLD_BOW.get().getDefaultInstance().getMaxDamage(),
            "Gold and stone bow durability differ");
        test.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/kraftcity_material_equipment")
    public static void gold_uses_stone_durability_and_preserves_existing_item_data(GameTestHelper test) {
        var gold = List.of(Items.GOLDEN_AXE, Items.GOLDEN_PICKAXE, Items.GOLDEN_HOE, Items.GOLDEN_SHOVEL,
            Items.GOLDEN_SWORD, IndustrialTools.SHEARS.get(2).get(), IndustrialTools.RODS.get(2).get(),
            Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE, Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS);
        var stone = List.of(Items.STONE_AXE, Items.STONE_PICKAXE, Items.STONE_HOE, Items.STONE_SHOVEL,
            Items.STONE_SWORD, IndustrialTools.SHEARS.get(IndustrialTools.STONE).get(),
            IndustrialTools.RODS.get(IndustrialTools.STONE).get(), MaterialEquipment.STONE_ARMOR.get(0).get(),
            MaterialEquipment.STONE_ARMOR.get(1).get(), MaterialEquipment.STONE_ARMOR.get(2).get(),
            MaterialEquipment.STONE_ARMOR.get(3).get());
        for (int i = 0; i < gold.size(); i++) {
            var worn = new ItemStack(gold.get(i));
            worn.setDamageValue(28);
            br.com.kraftcity.persistence.ItemMetadata.update(worn, data -> data.putString("legacy", "preserved"));
            var restored = br.com.kraftcity.persistence.ItemStackNbt.read(br.com.kraftcity.persistence.ItemStackNbt.write(worn));
            var reference = new ItemStack(stone.get(i));
            reference.setDamageValue(28);
            int durability = reference.getMaxDamage();
            check(restored.getMaxDamage() == durability && restored.getItem().getDefaultInstance().getMaxDamage() == durability,
                "Durability does not match stone: " + worn);
            check(restored.getBarWidth() == reference.getBarWidth() && restored.getBarColor() == reference.getBarColor(),
                "Durability bar still uses the old maximum");
            check(restored.getDamageValue() == 28 && br.com.kraftcity.persistence.ItemMetadata.copyOrEmpty(restored).getStringOr("legacy", "").equals("preserved"),
                "An existing item lost its stored wear or NBT");
            restored.hurtAndBreak(durability - 29, test.getLevel(), null, item -> {});
            check(!restored.isEmpty() && restored.getDamageValue() == durability - 1, "Broken before the new threshold");
            restored.hurtAndBreak(1, test.getLevel(), null, item -> {});
            check(restored.isEmpty(), "New break threshold was not applied");
        }
        check(Items.SHEARS.getDefaultInstance().getMaxDamage()==238 && Items.DIAMOND_AXE.getDefaultInstance().getMaxDamage()==1561
            && Items.IRON_CHESTPLATE.getDefaultInstance().getMaxDamage()==240, "Unrelated item durability changed");
        test.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/kraftcity_material_equipment")
    public static void fourteen_new_equipment_recipes_and_the_vanilla_bow_are_available(GameTestHelper test) {
        var recipes = test.getLevel().getServer().getRecipeManager();
        var registered = java.util.stream.Stream.of(MaterialEquipment.BOWS, MaterialEquipment.WOOD_ARMOR,
            MaterialEquipment.STONE_ARMOR).flatMap(List::stream).toList();
        check(registered.size()==14, "Unexpected number of registrations");
        for (var entry : registered) {
            var result = ForgeFixtures.recipeResult(recipes.byKey(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, entry.getId())).orElseThrow());
            check(result.is(entry.get()) && result.getCount()==1, "Wrong recipe result: " + entry.getId());
        }
        check(ForgeFixtures.recipeResult(recipes.byKey(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, Identifier.fromNamespaceAndPath("minecraft", "bow"))).orElseThrow()).is(Items.BOW),
            "Original bow recipe missing");
        test.succeed();
    }

    @GameTest(structure="residenciasaldeoes:empty",maxTicks=40,environment="residenciasaldeoes:batch/kraftcity_emerald_armor")
    public static void emerald_armor_has_distinct_recipes_and_durable_enchantable_pieces(GameTestHelper h) {
        var results=new java.util.HashSet<net.minecraft.world.entity.EquipmentSlot>();
        var player=WorkerActor.get(h.getLevel(),new GameProfile(UUID.randomUUID(),"EmeraldArmor"));
        for(var entry:MaterialEquipment.EMERALD_ARMOR){
            var armor=entry.get();
            var recipe=(net.minecraft.world.item.crafting.ShapedRecipe)h.getLevel().getServer().getRecipeManager().byKey(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, entry.getId())).orElseThrow().value();
            var grid = new net.minecraft.world.inventory.TransientCraftingContainer(player.inventoryMenu,recipe.getWidth(),recipe.getHeight());
            for(int i=0;i<recipe.getIngredients().size();i++){
                var ingredient=recipe.getIngredients().get(i);
                if(!ingredient.isEmpty()){
                    check(ingredient.orElseThrow().test(new ItemStack(Items.EMERALD))&&!ingredient.orElseThrow().test(new ItemStack(Items.DIAMOND)),"Wrong recipe input");
                    grid.setItem(i,new ItemStack(Items.EMERALD));
                }
            }
            var stack=recipe.assemble(grid.asCraftInput());
            var slot = stack.get(net.minecraft.core.component.DataComponents.EQUIPPABLE).slot();
            var type = java.util.Arrays.stream(net.minecraft.world.item.equipment.ArmorType.values())
                .filter(candidate -> candidate.getSlot() == slot).findFirst().orElseThrow();
            var attributes = stack.get(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS).modifiers();
            double defense = attributes.stream().filter(entryModifier -> entryModifier.attribute().equals(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR))
                .mapToDouble(entryModifier -> entryModifier.modifier().amount()).sum();
            double toughness = attributes.stream().filter(entryModifier -> entryModifier.attribute().equals(net.minecraft.world.entity.ai.attributes.Attributes.ARMOR_TOUGHNESS))
                .mapToDouble(entryModifier -> entryModifier.modifier().amount()).sum();
            var diamond = net.minecraft.world.item.equipment.ArmorMaterials.DIAMOND;
            var iron = net.minecraft.world.item.equipment.ArmorMaterials.IRON;
            check(recipe.matches(grid.asCraftInput(), h.getLevel()) && stack.is(armor) && stack.getCount()==1 && results.add(slot),
                "Invalid armor output or slot");
            check(defense <= diamond.defense().get(type) && defense >= iron.defense().get(type)
                && stack.getMaxDamage() < type.getDurability(diamond.durability()), "Invalid armor tier");
            check(toughness == 1 && stack.isValidRepairItem(new ItemStack(Items.EMERALD))
                && ForgeFixtures.enchantment(h.getLevel(), Enchantments.PROTECTION).value().canEnchant(stack),
                "Armor attributes, repair or enchanting");
            stack.setDamageValue(19);
            stack.enchant(br.com.kraftcity.test.ForgeFixtures.enchantment(h.getLevel(), Enchantments.PROTECTION),2);
            check(ItemStack.matches(stack,br.com.kraftcity.persistence.ItemStackNbt.read(br.com.kraftcity.persistence.ItemStackNbt.write(stack))),"Armor stack changed after saving");
        }
        check(results.size()==4,"Incomplete emerald set");
        h.succeed();
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new GameTestAssertException(net.minecraft.network.chat.Component.literal(message), 0);
    }
}
