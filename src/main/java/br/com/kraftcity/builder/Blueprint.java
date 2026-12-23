package br.com.kraftcity.builder;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.core.registries.BuiltInRegistries;

/** A structure template with support for both legacy and current palette entries. */
public final class Blueprint {
    public record Cell(BlockPos pos,BlockState state){}
    public final UUID id;public final String name;public final BlockPos size;public final List<Cell> cells;public final String digest;
    public final Map<BlockPos,Integer> indices;public final Map<Item,Integer> materials;public final List<String> problems;
    private final Map<BlockPos,CompoundTag> unresolved;
    public final int heightOfContent;
    final Map<String,Integer> unknownBlocks;
    final List<String> hardProblems;
    private final BlockPos contentMin, contentMax;
    private static final List<Block> VANILLA_PLANKS=List.of(Blocks.OAK_PLANKS,Blocks.SPRUCE_PLANKS,
        Blocks.BIRCH_PLANKS,Blocks.JUNGLE_PLANKS,Blocks.ACACIA_PLANKS,Blocks.DARK_OAK_PLANKS,
        Blocks.MANGROVE_PLANKS,Blocks.CRIMSON_PLANKS,Blocks.WARPED_PLANKS);
    public Blueprint(UUID id,String name,BlockPos size,List<Cell> cells,String digest){
        this(id,name,size,cells,Map.of());
    }
    private Blueprint(UUID id,String name,BlockPos size,List<Cell> cells,Map<BlockPos,CompoundTag> unresolved){
        this.unresolved=Map.copyOf(unresolved);
        this.id=id;this.name=name;this.size=size;this.cells=cells.stream().map(c->c.state().getBlock() instanceof BedBlock?new Cell(c.pos(),c.state().setValue(BedBlock.OCCUPIED,false)):c).toList();cells=this.cells;heightOfContent=cells.stream().mapToInt(cell->cell.pos.getY()+1).max().orElse(0);this.digest=fingerprint(size,this.cells,this.unresolved);
        var byPos=new HashMap<BlockPos,Integer>();for(int i=0;i<cells.size();i++)byPos.put(cells.get(i).pos,i);indices=Map.copyOf(byPos);
        var unknown=new TreeMap<String,Integer>();
        int minX=size.getX(),minY=size.getY(),minZ=size.getZ(),maxX=0,maxY=0,maxZ=0;
        var counts=new LinkedHashMap<Item,Integer>();var errors=new LinkedHashSet<String>();for(int i=0;i<cells.size();i++){
            var c=cells.get(i);
            minX=Math.min(minX,c.pos.getX()); minY=Math.min(minY,c.pos.getY()); minZ=Math.min(minZ,c.pos.getZ());
            maxX=Math.max(maxX,c.pos.getX()); maxY=Math.max(maxY,c.pos.getY()); maxZ=Math.max(maxZ,c.pos.getZ());
            var missing=unresolved.get(c.pos);
            if(missing!=null){unknown.merge(missing.getStringOr("Name", ""),1,Integer::sum);continue;}
            if(unsafe(c.state))errors.add("Bloco não autorizado: "+key(c.state));
            Item item=material(c.state);if(item==Items.AIR)errors.add("Sem procedimento seguro: "+key(c.state));else if(primary(i))counts.merge(item,materialAmount(c.state),Integer::sum);if(waterlogged(c.state))counts.merge(Items.WATER_BUCKET,1,Integer::sum);
            if(c.state.getBlock() instanceof CropBlock&&((CropBlock)c.state.getBlock()).getAge(c.state)>0)errors.add("Cultivo maduro exige crescimento: "+key(c.state));
            if(pairOffset(c.state)!=null){Integer peer=indices.get(c.pos.offset(pairOffset(c.state)));if(peer==null||cells.get(peer).state.getBlock()!=c.state.getBlock()||pairOffset(cells.get(peer).state)==null||!cells.get(peer).pos.offset(pairOffset(cells.get(peer).state)).equals(c.pos))errors.add("Par incompleto: "+key(c.state));}
        }
        contentMin=cells.isEmpty()?BlockPos.ZERO:new BlockPos(minX,minY,minZ);
        contentMax=cells.isEmpty()?size.offset(-1,-1,-1):new BlockPos(maxX,maxY,maxZ);
        unknownBlocks=Collections.unmodifiableMap(unknown);
        hardProblems=List.copyOf(errors);
        for(var idUnknown:unknown.keySet())errors.add("Bloco desconhecido: "+idUnknown);
        materials=Collections.unmodifiableMap(counts);
        problems=List.copyOf(errors);
    }
    boolean hasUnknownBlocks(){return !unknownBlocks.isEmpty();}

    static Block replacementFor(BuilderData data){
        Block selected=Blocks.OAK_PLANKS;
        int best=0;
        for(var plank:VANILLA_PLANKS){
            int count=BuilderWork.stockCount(data.stock,plank.asItem());
            if(count>best){selected=plank;best=count;}
        }
        return selected;
    }

    static boolean canReplaceWith(Block block){return block!=null&&VANILLA_PLANKS.contains(block);}

    Map<Item,Integer> plannedMaterials(Block plank){
        if(!hasUnknownBlocks()||!canReplaceWith(plank)||!hardProblems.isEmpty())return materials;
        var planned=new LinkedHashMap<>(materials);
        planned.merge(plank.asItem(),unresolved.size(),Integer::sum);
        return planned;
    }

    Set<BlockPos> unknownPositions(){return unresolved.keySet();}

    Blueprint withReplacement(Block plank,Set<BlockPos> approved){
        if(approved.isEmpty()||!canReplaceWith(plank)||!hardProblems.isEmpty())return this;
        var adapted=cells.stream().map(cell->approved.contains(cell.pos)
            ?new Cell(cell.pos,plank.defaultBlockState()):cell).toList();
        var remaining=new HashMap<>(unresolved);
        approved.forEach(remaining::remove);
        return new Blueprint(id,name,size,adapted,remaining);
    }

    public net.minecraft.world.phys.Vec3 labelCenter(BlockPos origin,int rotation,int mirror){
        var a=transform(contentMin,size,rotation,mirror);
        var b=transform(contentMax,size,rotation,mirror);
        var min=new BlockPos(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()));
        var extent=new BlockPos(Math.abs(a.getX()-b.getX())+1,Math.abs(a.getY()-b.getY())+1,Math.abs(a.getZ()-b.getZ())+1);
        return SchematicPlacement.labelCenter(origin.offset(min),extent);
    }

    net.minecraft.world.phys.AABB contentArea(BlockPos origin,int rotation,int mirror){
        var a=origin.offset(transform(contentMin,size,rotation,mirror));
        var b=origin.offset(transform(contentMax,size,rotation,mirror));
        return new net.minecraft.world.phys.AABB(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()),
            Math.max(a.getX(),b.getX())+1,Math.max(a.getY(),b.getY())+1,Math.max(a.getZ(),b.getZ())+1);
    }

    private static String fingerprint(BlockPos size,List<Cell> cells,Map<BlockPos,CompoundTag> unresolved){try{var sha=java.security.MessageDigest.getInstance("SHA-256");sha.update((size.getX()+","+size.getY()+","+size.getZ()+";").getBytes(java.nio.charset.StandardCharsets.UTF_8));var ordered=new ArrayList<>(cells);ordered.sort(java.util.Comparator.comparing(Cell::pos));for(var c:ordered)sha.update((c.pos.asLong()+":"+(unresolved.containsKey(c.pos)?unresolved.get(c.pos).toString():c.state.toString())+";").getBytes(java.nio.charset.StandardCharsets.UTF_8));return java.util.HexFormat.of().formatHex(sha.digest());}catch(java.security.NoSuchAlgorithmException e){throw new IllegalStateException(e);}}
    public static String key(BlockState s){return BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString();}
    public static boolean unsafe(BlockState s){String id=key(s);return id.startsWith("residenciasaldeoes:")&&!id.equals("residenciasaldeoes:reinforced_door")||s.getBlock() instanceof CommandBlock||s.is(Blocks.STRUCTURE_BLOCK)||s.is(Blocks.JIGSAW)||s.is(Blocks.SPAWNER)||s.is(Blocks.BEDROCK)||s.is(Blocks.BARRIER)||s.is(Blocks.END_PORTAL)||s.is(Blocks.NETHER_PORTAL)||s.is(Blocks.END_GATEWAY)||s.is(Blocks.MOVING_PISTON);}
    public static Item material(BlockState s){if(s.is(Blocks.WATER))return s.getValue(LiquidBlock.LEVEL)==0?Items.WATER_BUCKET:Items.AIR;if(s.is(Blocks.LAVA))return s.getValue(LiquidBlock.LEVEL)==0?Items.LAVA_BUCKET:Items.AIR;return s.getBlock().asItem();}
    static int materialAmount(BlockState state){
        return state.hasProperty(BlockStateProperties.SLAB_TYPE)&&state.getValue(BlockStateProperties.SLAB_TYPE)==SlabType.DOUBLE?2:1;
    }
    static boolean waterlogged(BlockState state){
        return state.hasProperty(BlockStateProperties.WATERLOGGED)&&state.getValue(BlockStateProperties.WATERLOGGED);
    }
    public static BlockPos pairOffset(BlockState s){if(s.hasProperty(BedBlock.PART)&&s.getBlock() instanceof BedBlock)return BlockPos.ZERO.relative(s.getValue(BedBlock.FACING),s.getValue(BedBlock.PART)==BedPart.FOOT?1:-1);if(s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF))return new BlockPos(0,s.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF)==DoubleBlockHalf.LOWER?1:-1,0);return null;}
    public boolean primary(int i){var s=cells.get(i).state;return !(s.getBlock() instanceof BedBlock&&s.getValue(BedBlock.PART)==BedPart.HEAD)&&(!s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)||s.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF)==DoubleBlockHalf.LOWER);}
    public int peer(int i){var c=cells.get(i);var offset=pairOffset(c.state);return offset==null?-1:indices.getOrDefault(c.pos.offset(offset),-1);}
    public boolean unresolved(BlockPos pos){return unresolved.containsKey(pos);}

    public CompoundTag save(){
        var t=new CompoundTag();
        t.store("id", net.minecraft.core.UUIDUtil.CODEC,id);
        t.putString("name",name);
        t.putString("digest",digest);
        t.put("size",coordinates(size));
        var palette=new ListTag();
        var stateIds=new HashMap<Object,Integer>();
        var blocks=new ListTag();
        for(var c:cells){
            var unknown=unresolved.get(c.pos);
            Object key=unknown==null?c.state:unknown;
            Integer index=stateIds.get(key);
            if(index==null){
                index=palette.size();
                stateIds.put(key,index);
                palette.add(unknown==null?NbtUtils.writeBlockState(c.state):unknown.copy());
            }
            var block=new CompoundTag();
            block.put("pos",coordinates(c.pos));
            block.putInt("state",index);
            blocks.add(block);
        }
        t.put("palette",palette);
        t.put("blocks",blocks);
        t.put("entities",new ListTag());
        t.putInt("DataVersion",net.minecraft.SharedConstants.getCurrentVersion().dataVersion().version());
        return t;
    }

    private static ListTag coordinates(BlockPos pos){
        var result=new ListTag();
        result.add(IntTag.valueOf(pos.getX()));
        result.add(IntTag.valueOf(pos.getY()));
        result.add(IntTag.valueOf(pos.getZ()));
        return result;
    }

    public static Blueprint read(CompoundTag t,String name,String digest){
        return read(t,name,false,true,t.read("id", net.minecraft.core.UUIDUtil.CODEC).isPresent()?t.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow():UUID.randomUUID());
    }

    static Blueprint readStored(CompoundTag tag){
        return read(tag,tag.getStringOr("name", ""),true,false,tag.read("id", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
    }

    static Blueprint readImport(CompoundTag tag,String name,UUID exportedId){
        return read(tag,name,true,true,exportedId);
    }

    private static Blueprint read(CompoundTag tag,String name,boolean allowUnresolved,boolean sort,UUID id){
        var size=position(tag,"size");
        long volume=(long)size.getX()*size.getY()*size.getZ();
        int edge=BuilderModule.MAX_EDGE.get();
        if(size.getX()<1||size.getY()<1||size.getZ()<1||size.getX()>edge||size.getY()>edge||size.getZ()>edge||volume>BuilderModule.MAX_VOLUME.get())
            throw new IllegalArgumentException("Limite de dimensão/volume excedido");
        if(tag.contains("palettes"))throw new IllegalArgumentException("Paletas alternativas não suportadas; exporte uma paleta única");
        var palette=list(tag,"palette",Tag.TAG_COMPOUND);
        if(palette.isEmpty()||palette.size()>BuilderModule.MAX_VOLUME.get())throw new IllegalArgumentException("Paleta inválida");
        var states=new ArrayList<BlockState>(palette.size());
        var missing=new HashMap<Integer,CompoundTag>();
        for(var raw:palette){
            var p=(CompoundTag)raw;
            String nameKey = p.contains("Name") ? "Name" : "id";
            String propertiesKey = p.contains("Properties") ? "Properties" : "properties";
            var key=Identifier.tryParse(p.getStringOr(nameKey, ""));
            if(!br.com.kraftcity.persistence.NbtTypes.contains(p, nameKey, Tag.TAG_STRING)||key==null||key.getPath().isEmpty()||key.toString().length()>256)
                throw new IllegalArgumentException("Identificador de bloco inválido");
            if(p.contains(propertiesKey)&&!br.com.kraftcity.persistence.NbtTypes.contains(p, propertiesKey, Tag.TAG_COMPOUND))
                throw new IllegalArgumentException("Properties inválido: "+key);
            var props=p.getCompoundOrEmpty(propertiesKey);
            for(String property:props.keySet())if(!br.com.kraftcity.persistence.NbtTypes.contains(props, property, Tag.TAG_STRING))
                throw new IllegalArgumentException("Valor de propriedade inválido: "+key+" "+property);
            if(!BuiltInRegistries.BLOCK.containsKey(key)){
                if(!allowUnresolved)throw new IllegalArgumentException("Bloco desconhecido: "+key);
                var clean=new CompoundTag();
                clean.putString("Name",key.toString());
                if(!props.isEmpty())clean.put("Properties",props.copy());
                missing.put(states.size(),clean);
                states.add(Blocks.STRUCTURE_VOID.defaultBlockState());
                continue;
            }
            var block=BuiltInRegistries.BLOCK.getOptional(key).orElse(null);
            var state=block.defaultBlockState();
            for(String prop:props.keySet()){
                var property=block.getStateDefinition().getProperty(prop);
                if(property==null)throw new IllegalArgumentException("Estado inválido: "+key+" "+prop);
                state=applyProperty(state,property,props.getStringOr(prop, ""));
            }
            states.add(state);
        }
        var rawBlocks=list(tag,"blocks",Tag.TAG_COMPOUND);
        if(rawBlocks.size()>volume)throw new IllegalArgumentException("Lista de blocos excede o volume");
        var cells=new ArrayList<Cell>();
        var seen=new HashSet<BlockPos>();
        var unresolved=new HashMap<BlockPos,CompoundTag>();
        for(var raw:rawBlocks){
            var b=(CompoundTag)raw;
            var at=position(b,"pos");
            int index=b.getIntOr("state", 0);
            if(!br.com.kraftcity.persistence.NbtTypes.contains(b, "state", Tag.TAG_INT)||index<0||index>=states.size())throw new IllegalArgumentException("Índice de paleta inválido em "+at.toShortString());
            if(at.getX()<0||at.getY()<0||at.getZ()<0||at.getX()>=size.getX()||at.getY()>=size.getY()||at.getZ()>=size.getZ()){
                throw new IllegalArgumentException("Posição fora da região: "+at.toShortString());
            }
            if(!seen.add(at))throw new IllegalArgumentException("Posição duplicada: "+at.toShortString());
            var state=states.get(index);
            if(missing.containsKey(index))unresolved.put(at,missing.get(index));
            else if(state.isAir()||state.is(Blocks.STRUCTURE_VOID))continue;
            cells.add(new Cell(at,state));
        }
        if(sort)cells.sort(Comparator.<Cell>comparingInt(c->c.pos.getY()).thenComparingInt(c->c.state.isSolid()?0:1).thenComparingInt(c->c.pos.getZ()).thenComparingInt(c->c.pos.getX()));
        if(cells.isEmpty())throw new IllegalArgumentException("Esquema sem blocos efetivos");
        if(id==null){
            String digest=fingerprint(size,cells,unresolved);
            id=UUID.nameUUIDFromBytes(("kraftcity:blueprint:"+digest).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        return new Blueprint(id,name,size,cells,unresolved);
    }

    private static <T extends Comparable<T>> BlockState applyProperty(BlockState state,Property<T> property,String value){
        return state.setValue(property,property.getValue(value).orElseThrow(
            ()->new IllegalArgumentException("Estado inválido: "+key(state)+" "+property.getName()+"="+value)));
    }

    private static ListTag list(CompoundTag tag,String name,int type){
        if(!(tag.get(name) instanceof ListTag value)||value.stream().anyMatch(entry->entry.getId()!=type))
            throw new IllegalArgumentException("Lista inválida: "+name);
        return value;
    }

    private static BlockPos position(CompoundTag tag,String name){
        var values=list(tag,name,Tag.TAG_INT);
        if(values.size()!=3)throw new IllegalArgumentException("Coordenadas inválidas: "+name);
        return new BlockPos(values.getIntOr(0, 0),values.getIntOr(1, 0),values.getIntOr(2, 0));
    }

    public static BlockPos transform(BlockPos p,BlockPos size,int turns,int mirror){int x=mirror==1?size.getX()-1-p.getX():p.getX(),z=mirror==2?size.getZ()-1-p.getZ():p.getZ();return switch(Math.floorMod(turns,4)){case 1->new BlockPos(size.getZ()-1-z,p.getY(),x);case 2->new BlockPos(size.getX()-1-x,p.getY(),size.getZ()-1-z);case 3->new BlockPos(z,p.getY(),size.getX()-1-x);default->new BlockPos(x,p.getY(),z);};}
    public static BlockState transform(BlockState state,int turns,int mirror){
        var reflected=state;
        if(mirror==1||mirror==2){
            var axis=mirror==1?Direction.Axis.X:Direction.Axis.Z;
            reflected=state.mirror(mirror==1?Mirror.FRONT_BACK:Mirror.LEFT_RIGHT);
            if(state.getBlock() instanceof StairBlock){
                var direction=state.getValue(StairBlock.FACING);
                var shape=state.getValue(StairBlock.SHAPE);
                reflected=state.setValue(StairBlock.FACING,direction.getAxis()==axis?direction.getOpposite():direction)
                    .setValue(StairBlock.SHAPE,switch(shape){
                        case INNER_LEFT -> StairsShape.INNER_RIGHT;
                        case INNER_RIGHT -> StairsShape.INNER_LEFT;
                        case OUTER_LEFT -> StairsShape.OUTER_RIGHT;
                        case OUTER_RIGHT -> StairsShape.OUTER_LEFT;
                        case STRAIGHT -> StairsShape.STRAIGHT;
                    });
            }
            if(state.getBlock() instanceof ChestBlock){
                reflected=reflected.setValue(ChestBlock.TYPE,switch(state.getValue(ChestBlock.TYPE)){
                    case LEFT -> ChestType.RIGHT;
                    case RIGHT -> ChestType.LEFT;
                    case SINGLE -> ChestType.SINGLE;
                });
            }
        }
        return reflected.rotate(Rotation.values()[Math.floorMod(turns,4)]);
    }
    public BlockPos untransform(BlockPos pos,int turns,int mirror){
        var rotated=transform(pos,transformedSize(turns),-turns,0);
        return transform(rotated,size,0,mirror);
    }
    public BlockPos transformedSize(int turns){return turns%2==0?size:new BlockPos(size.getZ(),size.getY(),size.getX());}
}
