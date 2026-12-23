package br.com.kraftcity.test;

import br.com.kraftcity.compat.WorkerActor;
import br.com.kraftcity.KraftCity;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraftforge.gametest.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraftforge.gametest.GameTestNamespace;
import net.minecraftforge.gametest.GameTestDontPrefix;
import net.minecraftforge.registries.ForgeRegistries;

@GameTestNamespace(KraftCity.MOD_ID)
@GameTestDontPrefix
public final class MainBlockRecipeGameTests {
    private record Craft(String name,List<Item> centers) {}
    private static final List<Craft> CRAFTS=List.of(
        new Craft("ancora_residencial",List.of(Items.BED.pick(net.minecraft.world.item.DyeColor.WHITE),Items.BED.pick(net.minecraft.world.item.DyeColor.RED),Items.BED.pick(net.minecraft.world.item.DyeColor.CYAN),Items.BED.pick(net.minecraft.world.item.DyeColor.BLACK))),
        new Craft("industrial",List.of(Items.CHEST)),
        new Craft("commercial",List.of(Items.CRAFTING_TABLE)),
        new Craft("military",List.of(Items.WOODEN_SWORD)),
        new Craft("builder",List.of(Items.OAK_SIGN,Items.SPRUCE_SIGN,Items.BIRCH_SIGN,Items.WARPED_SIGN,Items.MANGROVE_SIGN))
    );
    private static final Item[] MIXED={Items.SPRUCE_PLANKS,Items.BIRCH_PLANKS,Items.MANGROVE_PLANKS,
        Items.WARPED_PLANKS,Items.CRIMSON_PLANKS,Items.ACACIA_PLANKS,Items.OAK_PLANKS,Items.DARK_OAK_PLANKS};

    @GameTest(structure="residenciasaldeoes:empty",environment="residenciasaldeoes:batch/main_block_recipes",maxTicks=40)
    public static void five_main_blocks_unlock_and_craft_with_vanilla_ingredients(GameTestHelper h) {
        var level=h.getLevel();
        var connection = WorkerActor.get(level, new GameProfile(UUID.randomUUID(), "KCRecipesNet")).connection;
        var previous=level.getGameRules().get(GameRules.LIMITED_CRAFTING);
        level.getGameRules().set(GameRules.LIMITED_CRAFTING,true,level.getServer());
        try {
            var manager=level.getServer().getRecipeManager();
            for(var craft:CRAFTS){
                // A fresh recipe book isolates each lock. Forge disables advancement awards on WorkerActor.
                var player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "KCRecipes"),
                    net.minecraft.server.level.ClientInformation.createDefault());
                player.connection = connection;
                var id=Identifier.fromNamespaceAndPath(KraftCity.MOD_ID,craft.name());
                var expected=ForgeRegistries.ITEMS.getValue(id);
                check(expected!=null&&expected!=Items.AIR,"Unregistered block item "+id);
                var recipes=manager.getRecipes().stream()
                    .filter(recipe -> recipe.value().getType() == RecipeType.CRAFTING)
                    .filter(recipe -> ForgeFixtures.recipeResult(recipe).is(expected)).toList();
                check(recipes.size()==1&&recipes.get(0).id().identifier().equals(id)&&!recipes.get(0).value().isSpecial(),
                    "Expected exactly one recipe-book recipe for "+id);
                var recipe=recipes.get(0);
                var advancement=level.getServer().getAdvancements()
                    .get(Identifier.fromNamespaceAndPath(KraftCity.MOD_ID,"recipes/decorations/"+craft.name()));
                check(advancement!=null&&advancement.value().rewards().recipes().contains(recipe.id()),
                    "Recipe has no inventory-based recipe-book reward "+id);
                Item center=craft.centers().get(0);
                var menu=new CraftingMenu(1,player.getInventory(),ContainerLevelAccess.create(level,h.absolutePos(net.minecraft.core.BlockPos.ZERO)));
                fill(menu,center,Items.OAK_PLANKS);
                check(menu.getSlot(0).getItem().isEmpty(), "Limited crafting returned " + menu.getSlot(0).getItem()
                    + " before unlocking " + id);
                player.getInventory().setItem(0,new ItemStack(center));
                CriteriaTriggers.INVENTORY_CHANGED.trigger(player,player.getInventory(),player.getInventory().getItem(0));
                check(player.getRecipeBook().contains(recipe.id()),"Inventory criteria did not unlock "+id);
                for(var planks:List.of(Items.OAK_PLANKS,Items.SPRUCE_PLANKS,Items.BIRCH_PLANKS))
                    take(menu,player,expected,center,planks);
                for(Item variant:craft.centers())take(menu,player,expected,variant,null);
                fill(menu,Items.STICK,null);
                check(menu.getSlot(0).getItem().isEmpty(),"Wrong center was accepted for "+id);
                fill(menu,center,null);
                menu.getSlot(9).set(ItemStack.EMPTY);
                check(menu.getSlot(0).getItem().isEmpty(),"Seven planks were accepted for "+id);
            }
        } finally {
            level.getGameRules().set(GameRules.LIMITED_CRAFTING,previous,level.getServer());
        }
        System.out.println("FIVE_MAIN_RECIPES_MIXED_WOOD_RECIPE_BOOK_EXACT_CONSUMPTION_PASSED");
        h.succeed();
    }

    private static void fill(CraftingMenu menu,Item center,Item planks) {
        int wood=0;
        for(int slot=1;slot<=9;slot++){
            Item ingredient=slot==5?center:planks==null?MIXED[wood++]:planks;
            menu.getSlot(slot).set(new ItemStack(ingredient));
        }
    }

    private static void take(CraftingMenu menu,ServerPlayer player,Item expected,Item center,Item planks) {
        fill(menu,center,planks);
        var output=menu.getSlot(0).getItem();
        check(output.is(expected)&&output.getCount()==1,"Wrong crafted output for "+expected+" with "+center);
        menu.clicked(0,0,ContainerInput.PICKUP,player);
        var receipt=menu.getCarried();
        check(receipt.is(expected)&&receipt.getCount()==1,"Wrong amount received for "+expected);
        for(int slot=0;slot<=9;slot++)check(menu.getSlot(slot).getItem().isEmpty(),"Craft left an extra ingredient/output in slot "+slot);
        menu.clicked(0,0,ContainerInput.PICKUP,player);
        check(menu.getCarried().getCount()==1,"A second click crafted without ingredients");
        menu.setCarried(ItemStack.EMPTY);
    }

    private static void check(boolean condition,String reason) {
        if(!condition)throw new GameTestAssertException(net.minecraft.network.chat.Component.literal(reason), 0);
    }
}
