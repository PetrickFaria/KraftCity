package br.com.kraftcity.commerce;

import br.com.kraftcity.employment.Profession;
import java.util.*;
import net.minecraft.resources.Identifier;
import net.minecraft.core.NonNullList;
import net.minecraft.tags.ItemTags;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.*;

/** Resolve real game/datapack recipes; this module registers no food recipe. */
public final class CommercialRecipes {
    public record Plan(Identifier id,Item input,int count,ItemStack output,int heat){
        public Plan{output=output.copy();}
        @Override public ItemStack output(){return output.copy();}
    }
    public static final List<Item> RAW=List.of(Items.BEEF,Items.PORKCHOP,Items.CHICKEN,Items.MUTTON,Items.RABBIT);
    private static final List<Item> COOKED=List.of(Items.COOKED_BEEF,Items.COOKED_PORKCHOP,Items.COOKED_CHICKEN,Items.COOKED_MUTTON,Items.COOKED_RABBIT);
    private static final Map<ServerLevel,Map<Profession,List<Plan>>> CACHE=new WeakHashMap<>();
    public static List<Plan> plans(ServerLevel l,Profession profession){return CACHE.computeIfAbsent(l,k->new EnumMap<>(Profession.class)).computeIfAbsent(profession,k->resolve(l,profession));}
    public static void invalidate(){CACHE.clear();}
    private static List<Plan> resolve(ServerLevel l,Profession profession){
        var out=new ArrayList<Plan>();
        var recipes=l.getServer().getRecipeManager().getRecipes();
        if(profession==Profession.BAKER){
            var wheat=new ItemStack(Items.WHEAT);
            for(var holder:recipes){
                if(!(holder.value() instanceof CraftingRecipe recipe))continue;
                var cells=NonNullList.withSize(9,ItemStack.EMPTY);
                if(recipe instanceof ShapedRecipe shaped){
                    var ingredients=shaped.getIngredients();
                    if(shaped.getWidth()>3||shaped.getHeight()>3
                            ||ingredients.stream().flatMap(Optional::stream).count()!=3
                            ||ingredients.stream().flatMap(Optional::stream).anyMatch(in->!in.test(wheat)))continue;
                    for(int y=0;y<shaped.getHeight();y++)for(int x=0;x<shaped.getWidth();x++){
                        if(ingredients.get(y*shaped.getWidth()+x).isPresent())cells.set(y*3+x,wheat.copy());
                    }
                }else{
                    var ingredients=recipe.placementInfo().ingredients();
                    if(ingredients.size()!=3||ingredients.stream().anyMatch(in->!in.test(wheat)))continue;
                    for(int i=0;i<3;i++)cells.set(i,wheat.copy());
                }
                var grid=CraftingInput.ofPositioned(3,3,cells).input();
                if(!recipe.matches(grid,l))continue;
                var result=recipe.assemble(grid,l.registryAccess());
                if(!result.is(Items.BREAD)||result.getCount()!=1)continue;
                if(recipe.getRemainingItems(grid).stream().anyMatch(stack->!stack.isEmpty()))continue;
                out.add(new Plan(holder.id().identifier(),Items.WHEAT,3,result,0));
            }
        }else if(profession==Profession.GRILL_COOK){
            var cooking=recipes.stream().filter(holder->holder.value() instanceof AbstractCookingRecipe recipe
                    &&(recipe.getType()==RecipeType.SMOKING||recipe.getType()==RecipeType.SMELTING))
                    .sorted(Comparator.comparingInt((RecipeHolder<?> holder)->holder.value().getType()==RecipeType.SMOKING?0:1)
                            .thenComparing(holder->holder.id().identifier().toString())).toList();
            var found=new HashSet<Item>();
            for(var holder:cooking){
                var recipe=(AbstractCookingRecipe)holder.value();
                for(var item:recipe.input().items().toList()){
                    var entry=new ItemStack(item.value());
                    var input=entry.getItem();
                    if(!rawMeat(entry)||found.contains(input))continue;
                    var grid=new SingleRecipeInput(entry);
                    var result=recipe.assemble(grid,l.registryAccess());
                    int vanilla=RAW.indexOf(input);
                    if(result.getCount()!=1||!product(profession,result)||input==result.getItem()
                            ||vanilla>=0&&!result.is(COOKED.get(vanilla)))continue;
                    int heat=cooking.stream().map(candidate->(AbstractCookingRecipe)candidate.value())
                            .filter(candidate->candidate.getType()==RecipeType.SMELTING&&candidate.input().test(entry)
                                    &&candidate.assemble(grid,l.registryAccess()).is(result.getItem()))
                            .mapToInt(AbstractCookingRecipe::cookingTime).findFirst().orElse(recipe.cookingTime());
                    out.add(new Plan(holder.id().identifier(),input,1,result,heat));
                    found.add(input);
                }
            }
        }
        out.sort(Comparator.comparing(p->p.id().toString()));return List.copyOf(out);
    }
    public static Plan byId(ServerLevel l,Profession profession,String id){return plans(l,profession).stream().filter(p->p.id().toString().equals(id)).findFirst().orElse(null);}
    public static boolean product(Profession profession,ItemStack s){return switch(profession){case BAKER->s.is(Items.BREAD);case CONFECTIONER->s.is(Items.CAKE);case GRILL_COOK->s.has(DataComponents.FOOD)&&s.is(ItemTags.MEAT)&&!rawMeat(s);default->false;};}
    private static final net.minecraft.tags.TagKey<Item> RAW_MEATS=net.minecraft.tags.TagKey.create(
            net.minecraft.core.registries.Registries.ITEM,Identifier.fromNamespaceAndPath("forge","raw_meats"));
    public static boolean rawMeat(ItemStack stack) { return RAW.contains(stack.getItem())||stack.is(RAW_MEATS); }
    private CommercialRecipes(){}
}
