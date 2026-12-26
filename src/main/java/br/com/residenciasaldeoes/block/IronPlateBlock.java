package br.com.residenciasaldeoes.block;

import br.com.kraftcity.commerce.CommercialRecipes;
import br.com.kraftcity.employment.Profession;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class IronPlateBlock extends Block {
    public static final int CAPACITY = 7;
    private static final int ROAST_PER_PLATE = 5;
    // Each meat supplies seven credits, and each bite costs five credits.
    private static final int ROAST_PLATE_UNITS = CAPACITY * ROAST_PER_PLATE;
    public static final BooleanProperty LOWER_SLAB = BooleanProperty.create("lower_slab");
    public static final EnumProperty<Food> FOOD = EnumProperty.create("food", Food.class);
    public static final IntegerProperty PORTIONS = IntegerProperty.create("portions", 0, CAPACITY);
    // Zero identifies old saves. Positive values encode the units beyond the visible bites, plus one.
    // A plate from an old save may have up to two extra pieces of meat above the current capacity.
    private static final IntegerProperty ROAST_CREDIT = IntegerProperty.create("roast_credit", 0, 2 * CAPACITY + 1);
    private static final VoxelShape EMPTY_SHAPE = box(1, 0, 1, 15, 1, 15);
    private static final VoxelShape FOOD_SHAPE = box(1, 0, 1, 15, 8, 15);

    private static final VoxelShape LOWER_EMPTY_SHAPE = EMPTY_SHAPE.move(0, -.5, 0);
    private static final VoxelShape LOWER_FOOD_SHAPE = FOOD_SHAPE.move(0, -.5, 0);

    public enum Food implements StringRepresentable {
        EMPTY(0, null, Items.AIR),
        BREAD(1, Profession.BAKER, Items.BREAD),
        ROAST(2, Profession.GRILL_COOK, Items.COOKED_BEEF),
        CAKE(3, Profession.CONFECTIONER, Items.CAKE);

        public final int nutrition;
        public final Profession supplier;
        public final Item particle;

        Food(int nutrition, Profession supplier, Item particle) {
            this.nutrition = nutrition;
            this.supplier = supplier;
            this.particle = particle;
        }

        @Override public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }

        public int residentNutrition() {
            return nutrition * 2;
        }

        public int itemsPerPlate() {
            return switch (this) {
                case EMPTY -> 0;
                case BREAD -> CAPACITY;
                case ROAST -> ROAST_PER_PLATE;
                case CAKE -> 1;
            };
        }

        public boolean accepts(ServerLevel level, ItemStack stack) {
            if (this != ROAST) return this != EMPTY && stack.is(particle);
            return CommercialRecipes.product(supplier, stack)
                    && CommercialRecipes.plans(level, supplier).stream().anyMatch(plan -> stack.is(plan.output().getItem()));
        }
    }

    public IronPlateBlock(net.minecraft.resources.ResourceKey<Block> id) {
        super(Properties.of().setId(id).mapColor(MapColor.METAL).strength(.5F).sound(SoundType.METAL).noOcclusion().noCollision());
        registerDefaultState(stateDefinition.any().setValue(FOOD, Food.EMPTY).setValue(PORTIONS, 0).setValue(LOWER_SLAB, false));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FOOD, PORTIONS, ROAST_CREDIT, LOWER_SLAB);
    }

    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        boolean empty = food(state) == Food.EMPTY;
        if (state.getValue(LOWER_SLAB)) return empty ? LOWER_EMPTY_SHAPE : LOWER_FOOD_SHAPE;
        return empty ? EMPTY_SHAPE : FOOD_SHAPE;
    }

    private static boolean lowerSlab(BlockState support) {
        return support.getBlock() instanceof SlabBlock && support.getValue(SlabBlock.TYPE) == SlabType.BOTTOM;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(LOWER_SLAB, lowerSlab(context.getLevel().getBlockState(context.getClickedPos().below())));
    }

    @Override public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return lowerSlab(level.getBlockState(pos.below())) || canSupportCenter(level, pos.below(), Direction.UP);
    }

    @Override public BlockState updateShape(BlockState state, LevelReader level, net.minecraft.world.level.ScheduledTickAccess ticks,
                                  BlockPos pos, Direction face, BlockPos neighborPos, BlockState neighbor,
                                  net.minecraft.util.RandomSource random) {
        // Neighbor updates drop the actual state once, including any servings.
        if (face != Direction.DOWN) return state;
        if (!canSurvive(state, level, pos)) return Blocks.AIR.defaultBlockState();
        return state.setValue(LOWER_SLAB, lowerSlab(neighbor));
    }

    public static Food food(BlockState state) {
        return state.getBlock() instanceof IronPlateBlock && state.getValue(PORTIONS) > 0
                ? state.getValue(FOOD) : Food.EMPTY;
    }

    public static int bites(BlockState state) {
        if (!(state.getBlock() instanceof IronPlateBlock)) return 0;
        return state.getValue(FOOD) == Food.ROAST
                ? Math.min(CAPACITY, roastUnits(state) / ROAST_PER_PLATE) : state.getValue(PORTIONS);
    }

    private static int roastUnits(BlockState state) {
        if (state.getValue(FOOD) != Food.ROAST) return 0;
        int encoded = state.getValue(ROAST_CREDIT);
        int portions = state.getValue(PORTIONS);
        return encoded == 0 ? portions * CAPACITY : portions * ROAST_PER_PLATE + encoded - 1;
    }

    private static BlockState roastState(BlockState state, int units) {
        int bites = Math.min(CAPACITY, units / ROAST_PER_PLATE);
        int credit = units - bites * ROAST_PER_PLATE;
        return state.setValue(FOOD, units == 0 ? Food.EMPTY : Food.ROAST)
                .setValue(PORTIONS, bites).setValue(ROAST_CREDIT, units == 0 ? 0 : credit + 1);
    }

    public static int needed(BlockState state, Food food) {
        if (!(state.getBlock() instanceof IronPlateBlock) || food == Food.EMPTY) return 0;
        int roastUnits = roastUnits(state);
        var existing = roastUnits > 0 ? Food.ROAST : food(state);
        if (existing == Food.EMPTY) return food.itemsPerPlate();
        if (existing != food) return 0;
        return switch (food) {
            case ROAST -> Math.max(0, ROAST_PLATE_UNITS - roastUnits) / CAPACITY;
            case BREAD -> CAPACITY - bites(state);
            default -> 0;
        };
    }

    /** Only commit servings against the current block state on the server thread. */
    public static int add(Level level, BlockPos pos, Food food, int supplied) {
        var state = level.getBlockState(pos);
        int moved = Math.min(supplied, needed(state, food));
        if (moved <= 0) return 0;
        var next = food == Food.ROAST ? roastState(state, roastUnits(state) + moved * CAPACITY)
                : state.setValue(FOOD, food).setValue(PORTIONS, food == Food.CAKE ? CAPACITY : bites(state) + moved)
                        .setValue(ROAST_CREDIT, 0);
        return level.setBlock(pos, next, UPDATE_ALL) ? moved : 0;
    }

    public static Food take(Level level, BlockPos pos) {
        var state = level.getBlockState(pos);
        var food = food(state);
        if (food == Food.EMPTY) return food;
        int portions = bites(state) - 1;
        var next = food == Food.ROAST ? roastState(state, roastUnits(state) - ROAST_PER_PLATE)
                : state.setValue(PORTIONS, portions).setValue(FOOD, portions == 0 ? Food.EMPTY : food);
        return level.setBlock(pos, next, UPDATE_ALL) ? food : Food.EMPTY;
    }

    @Override public InteractionResult useItemOn(net.minecraft.world.item.ItemStack used, BlockState state, Level level, BlockPos pos,
                                       Player player, InteractionHand hand, BlockHitResult hit) {
        var held = player.getItemInHand(hand);
        if (!held.isEmpty()) {
            if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
            for (var food : Food.values()) {
                if (!food.accepts(server, held)) continue;
                if (add(server, pos, food, 1) > 0) {
                    if (!player.getAbilities().instabuild) held.shrink(1);
                    level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
                } else {
                    player.displayClientMessage(Component.translatable("block.residenciasaldeoes.iron_plate.unavailable"), true);
                }
                return InteractionResult.CONSUME;
            }
            return InteractionResult.PASS;
        }
        if (food(state) == Food.EMPTY || !player.canEat(false)) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        var eaten = take(level, pos);
        if (eaten == Food.EMPTY) return InteractionResult.PASS;
        player.getFoodData().eat(eaten.nutrition, .3F);
        level.playSound(null, pos, SoundEvents.GENERIC_EAT.value(), SoundSource.PLAYERS, .8F, 1F);
        level.gameEvent(player, GameEvent.EAT, pos);
        return InteractionResult.CONSUME;
    }
}
