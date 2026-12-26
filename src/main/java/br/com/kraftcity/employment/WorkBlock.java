package br.com.kraftcity.employment;

import br.com.kraftcity.persistence.ItemMetadata;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.world.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.network.chat.Component;

public class WorkBlock extends BaseEntityBlock {
    public static final EnumProperty<net.minecraft.core.Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b){b.add(FACING);}
    @Override public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext c){return defaultBlockState().setValue(FACING,c.getHorizontalDirection().getOpposite());}
    public final Profession.Sector sector;
    public final Profession profession;
    private static final com.mojang.serialization.MapCodec<WorkBlock> CODEC =
            com.mojang.serialization.codecs.RecordCodecBuilder.mapCodec(instance -> instance.group(
                    propertiesCodec(),
                    com.mojang.serialization.Codec.STRING.xmap(Profession.Sector::valueOf, Enum::name)
                            .fieldOf("sector").forGetter(block -> block.sector),
                    com.mojang.serialization.Codec.STRING.xmap(Profession::valueOf, Enum::name)
                            .optionalFieldOf("profession").forGetter(block -> java.util.Optional.ofNullable(block.profession))
            ).apply(instance, (properties, sector, profession) -> new WorkBlock(properties, sector, profession.orElse(null))));

    public WorkBlock(ResourceKey<Block> id, Profession.Sector sector, Profession profession) {
        this(workProperties(id), sector, profession);
    }

    protected static BlockBehaviour.Properties workProperties(ResourceKey<Block> id) {
        return BlockBehaviour.Properties.of().setId(id).mapColor(MapColor.WOOD)
                .strength(2.5F).sound(SoundType.WOOD).pushReaction(PushReaction.BLOCK);
    }

    protected WorkBlock(BlockBehaviour.Properties properties, Profession.Sector sector, Profession profession) {
        super(properties);
        this.sector = sector;
        this.profession = profession;
        registerDefaultState(stateDefinition.any().setValue(FACING, net.minecraft.core.Direction.NORTH));
    }

    @Override protected com.mojang.serialization.MapCodec<? extends WorkBlock> codec() {
        return CODEC;
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state){return new WorkBlockEntity(pos,state);}
    @Override public RenderShape getRenderShape(BlockState state){return RenderShape.MODEL;}
    @Override public InteractionResult useItemOn(ItemStack used, BlockState state,Level level,BlockPos pos,Player player,InteractionHand hand,BlockHitResult hit){
        if(player instanceof ServerPlayer server&&level.getBlockEntity(pos) instanceof WorkBlockEntity be){
            var s=be.station();
            if(server.isShiftKeyDown()){
                server.getPersistentData().remove("KCRegisterAnimal");
                server.sendSystemMessage(Component.literal("Modo de associação encerrado."));
            }else if(s!=null)open(server,s);
        }
        return (level.isClientSide() ? InteractionResult.SUCCESS : InteractionResult.CONSUME);
    }
    public static void open(ServerPlayer player,EmploymentData.Station s){
        open(player,s,null);
    }
    public static void open(ServerPlayer player,EmploymentData.Station s,java.util.UUID viaWorker){
        open(player,s,viaWorker,s.profession==null&&s.sector!=Profession.Sector.BUILDER);
    }
    public static void open(ServerPlayer player,EmploymentData.Station s,java.util.UUID viaWorker,boolean hiring){
        open(player,s,viaWorker,hiring,false);
    }
    static void open(ServerPlayer player,EmploymentData.Station s,java.util.UUID viaWorker,boolean hiring,boolean settings){
        if(s.sector==Profession.Sector.BUILDER&&!hiring){br.com.kraftcity.builder.BuilderMenu.open(player,s,viaWorker);return;}
        if(s.sector==Profession.Sector.MILITARY&&s.profession!=null&&!hiring){br.com.kraftcity.military.SoldierMenu.open(player,s,viaWorker);return;}
        if (s.sector == Profession.Sector.BUILDER && player.containerMenu != player.inventoryMenu)
            player.doCloseContainer();
        var provider=new SimpleMenuProvider((id,inventory,p)->{
            var menu=new WorkMenu(id,inventory,s,hiring,viaWorker);
            if(settings&&menu.bakerLayout)menu.setBakerPage(1);
            return menu;
        },Component.literal(s.profession==null?s.sector==Profession.Sector.INDUSTRIAL?"Bloco Industrial":s.sector==Profession.Sector.MILITARY?"Bloco Militar":s.sector==Profession.Sector.BUILDER?"Bloco do Construtor":"Bloco Comercial":s.profession.label));
        player.openMenu(provider,buffer->{buffer.writeBlockPos(s.pos);buffer.writeUUID(s.id);buffer.writeBoolean(hiring);buffer.writeEnum(s.sector);buffer.writeInt(s.profession==null?-1:s.profession.ordinal());buffer.writeBoolean(viaWorker!=null);if(viaWorker!=null)buffer.writeUUID(viaWorker);buffer.writeBoolean(settings);});
    }
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity placer,ItemStack stack){
        super.setPlacedBy(level,pos,state,placer,stack);
        if(level instanceof ServerLevel server&&level.getBlockEntity(pos) instanceof WorkBlockEntity be){
            if(ItemMetadata.hasData(stack)&&ItemMetadata.copy(stack).read("KraftCityStation", net.minecraft.core.UUIDUtil.CODEC).isPresent()){
                var s=EmploymentData.get(server).station(ItemMetadata.copy(stack).read("KraftCityStation", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
                if(s==null||s.active)throw new IllegalStateException("Invalid portable station placement");
                s.setActive(true);s.dimension=server.dimension();s.pos=pos.immutable();s.setChanged();be.bind(s.id);
            }else{
                var station=be.station();
                if(sector==Profession.Sector.INDUSTRIAL&&profession==null&&ItemMetadata.hasData(stack)){
                    int area=ItemMetadata.copy(stack).getIntOr("KraftCityFarmerArea", 0);
                    if(area>=7&&area<=13&&area%2==1){
                        station.industry.putInt("size",area);
                        if(ItemMetadata.copy(stack).read("KraftCityFarmerAreaOwner", net.minecraft.core.UUIDUtil.CODEC).isPresent())
                            station.industry.store("farmer_area_owner", net.minecraft.core.UUIDUtil.CODEC,ItemMetadata.copy(stack).read("KraftCityFarmerAreaOwner", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
                        station.setChanged();
                    }
                }
            }
        }
    }
    @Override public BlockState playerWillDestroy(Level level,BlockPos pos,BlockState state,Player player){
        var destroyed = super.playerWillDestroy(level,pos,state,player);
        if(player.isCreative()&&level instanceof ServerLevel server&&level.getBlockEntity(pos) instanceof WorkBlockEntity be){
            var station=be.station();
            if(station!=null&&Employment.pristineIndustrial(station)){
                station.setActive(false);
                EmploymentData.get(server).remove(station.id);
            }
        }
        return destroyed;
    }
}
