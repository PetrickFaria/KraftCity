package br.com.kraftcity.builder;

import java.util.*;
import java.util.concurrent.*;
import java.nio.file.*;
import java.io.*;
import com.google.common.io.ByteStreams;
import java.util.zip.GZIPInputStream;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.server.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.fml.loading.FMLPaths;

public final class BlueprintLibrary {
    private static final ExecutorService IO=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"KraftCity-schematics");t.setDaemon(true);return t;});
    private static final Set<net.minecraft.server.MinecraftServer> REFRESHING=Collections.newSetFromMap(new WeakHashMap<>());
    public static Path root() throws IOException{var path=FMLPaths.CONFIGDIR.get().resolve("kraftcity/schematics");if(Files.isSymbolicLink(path.getParent()))throw new IOException("Pasta kraftcity não pode ser link simbólico");Files.createDirectories(path);if(Files.isSymbolicLink(path))throw new IOException("Pasta de esquemas não pode ser link simbólico");return path.toRealPath();}
    public static Blueprint readFile(Path root,Path path) throws IOException{
        int limit=BuilderModule.MAX_FILE.get();
        if(Files.isSymbolicLink(path)||!path.toRealPath().startsWith(root.toRealPath())||!Files.isRegularFile(path,LinkOption.NOFOLLOW_LINKS)||Files.size(path)>limit)
            throw new IOException("Arquivo fora da pasta/limite");
        int rawLimit=BuilderModule.MAX_RAW.get();
        CompoundTag data;
        try(var file=Files.newInputStream(path,LinkOption.NOFOLLOW_LINKS);
            var compressed=ByteStreams.limit(file,limit+1L);
            var gzip=new GZIPInputStream(compressed);
            var in=new DataInputStream(ByteStreams.limit(gzip,rawLimit+1L))){
            data=NbtIo.read(in,new NbtAccounter(rawLimit));
            if(in.read()!=-1||file.read()!=-1||Files.size(path)>limit)throw new IOException("Dados adicionais ou limite do NBT excedido");
        }
        String name=path.getFileName().toString().replaceFirst("\\.nbt$","");
        UUID id=null;
        if(data.hasUUID("id")&&name.equals("kc-"+data.getUUID("id"))){
            id=data.getUUID("id");
            if(data.contains("name",Tag.TAG_STRING))name=data.getString("name");
        }
        if(name.isBlank())name="Esquema";
        return Blueprint.readImport(data,name.substring(0,Math.min(80,name.length())),id);
    }

    public static void refresh(ServerLevel level){
        var server=level.getServer();
        if(!REFRESHING.add(server))return;
        var store=BuilderData.get(level);
        store.libraryStatus="Lendo esquemas em segundo plano...";
        int files=BuilderModule.MAX_FILES.get(),blocks=BuilderModule.LIBRARY_BLOCKS.get();
        var existing=store.library.values().stream().map(b->b.digest).collect(java.util.stream.Collectors.toSet());
        IO.submit(()->{
            var found=new ArrayList<Blueprint>();
            var errors=new ArrayList<String>();
            int remaining=blocks;
            try{
                var dir=root();
                var selected=new TreeSet<Path>();
                boolean overflow=false;
                try(var paths=Files.newDirectoryStream(dir,"*.nbt")){
                    for(var path:paths){
                        selected.add(path);
                        if(selected.size()>files){
                            selected.pollLast();
                            overflow=true;
                        }
                    }
                }
                for(var path:selected){
                    try{
                        var blueprint=readFile(dir,path);
                        if(existing.contains(blueprint.digest))continue;
                        if(blueprint.cells.size()>remaining){
                            if(errors.isEmpty())errors.add(path.getFileName()+": limite total da biblioteca");
                            continue;
                        }
                        existing.add(blueprint.digest);
                        remaining-=blueprint.cells.size();
                        found.add(blueprint);
                    }catch(Exception e){
                        if(errors.isEmpty())errors.add(path.getFileName()+": "+e.getMessage());
                    }
                }
                if(overflow&&errors.isEmpty())errors.add("limite de arquivos na pasta de esquemas");
            }catch(IOException|DirectoryIteratorException e){errors.add(e.getMessage());}
            server.execute(()->{
                REFRESHING.remove(server);
                if(server.isStopped())return;
                var library=BuilderData.get(server.overworld());
                int added=0,incompatible=0;
                for(var blueprint:found){
                    if(!library.addBlueprint(blueprint))continue;
                    added++;
                    if(!blueprint.problems.isEmpty())incompatible++;
                }
                library.libraryStatus=added+" novos, "+incompatible+" com impedimentos."
                    +(errors.isEmpty()?"":" Aviso: "+errors.get(0));
            });
        });
    }
    private static final Map<UUID,Capture> CAPTURES=new LinkedHashMap<>();
    private static final class Capture {final UUID player;final ServerLevel level;final BlockPos min,max,size;final String name;final List<Blueprint.Cell> cells=new ArrayList<>();long cursor;Capture(ServerPlayer p,BlockPos a,BlockPos b,String name){player=p.getUUID();level=p.getLevel();min=new BlockPos(Math.min(a.getX(),b.getX()),Math.min(a.getY(),b.getY()),Math.min(a.getZ(),b.getZ()));max=new BlockPos(Math.max(a.getX(),b.getX()),Math.max(a.getY(),b.getY()),Math.max(a.getZ(),b.getZ()));size=max.subtract(min).offset(1,1,1);this.name=name;}}
    public static String capture(ServerPlayer p,BlockPos a,BlockPos b,String name){if(CAPTURES.containsKey(p.getUUID()))return "Captura já em andamento.";var c=new Capture(p,a,b,name.strip());long volume=(long)c.size.getX()*c.size.getY()*c.size.getZ();if(c.name.isEmpty()||c.name.length()>80||volume>BuilderModule.MAX_VOLUME.get()||c.size.getX()>BuilderModule.MAX_EDGE.get()||c.size.getY()>BuilderModule.MAX_EDGE.get()||c.size.getZ()>BuilderModule.MAX_EDGE.get())return "Nome/dimensões fora dos limites.";
        for(int x=c.min.getX()>>4;x<=c.max.getX()>>4;x++)for(int z=c.min.getZ()>>4;z<=c.max.getZ()>>4;z++)if(c.level.getChunkSource().getChunkNow(x,z)==null)return "Seleção contém chunks descarregados.";
        CAPTURES.put(p.getUUID(),c);return "Capturando blocos; NBT privado e entidades serão omitidos.";
    }
    public static void tickCaptures(net.minecraft.server.MinecraftServer server){int budget=BuilderModule.SCAN_BUDGET.get();for(var c:List.copyOf(CAPTURES.values())){if(budget<=0)break;var p=server.getPlayerList().getPlayer(c.player);if(p==null||p.level!=c.level){CAPTURES.remove(c.player);continue;}long volume=(long)c.size.getX()*c.size.getY()*c.size.getZ();boolean rejected=false;
            while(c.cursor<volume&&budget-->0){long i=c.cursor++;int x=(int)(i%c.size.getX()),z=(int)(i/c.size.getX()%c.size.getZ()),y=(int)(i/(c.size.getX()*c.size.getZ()));var at=c.min.offset(x,y,z);if(!c.level.hasChunkAt(at)||!BuilderPlanning.mayInspect(c.level,p,at,BuilderPlanning.Access.CAPTURE)){BuilderNetwork.notice(p,"Captura recusada por chunk/permissão.");rejected=true;break;}var state=c.level.getBlockState(at);if(!state.isAir()&&!state.is(Blocks.STRUCTURE_VOID))c.cells.add(new Blueprint.Cell(new BlockPos(x,y,z),state));}
            if(rejected){CAPTURES.remove(c.player);continue;}if(c.cursor<volume)continue;CAPTURES.remove(c.player);if(c.cells.isEmpty()){BuilderNetwork.notice(p,"Seleção sem blocos.");continue;}
            p.getPersistentData().remove("KCEngineerA");p.getPersistentData().remove("KCEngineerB");var clear=new CompoundTag();clear.putString("type","selection_clear");BuilderNetwork.message(p,clear);var captured=List.copyOf(c.cells);
            var schema=new Blueprint(UUID.randomUUID(),c.name,c.size,captured,"");
            var store=BuilderData.get(c.level);
            if(!store.addBlueprint(schema)){
                BuilderNetwork.notice(p,store.library.values().stream().anyMatch(b->b.digest.equals(schema.digest))
                    ?"Este projeto já está na biblioteca.":"Biblioteca no limite.");
                continue;
            }
            IO.submit(()->{
                String error="";
                Path temp=null;
                try{
                    var dir=root();
                    var file=dir.resolve("kc-"+schema.id+".nbt");
                    temp=Files.createTempFile(dir,"capture-",".tmp");
                    NbtIo.writeCompressed(schema.save(),temp.toFile());
                    Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE);
                }catch(IOException e){
                    error=e.getMessage();
                    if(temp!=null)try{Files.deleteIfExists(temp);}catch(IOException ignored){}
                }
                String exportError=error;
                server.execute(()->{
                    var player=server.getPlayerList().getPlayer(c.player);
                    if(player!=null)BuilderNetwork.notice(player,exportError.isEmpty()
                        ?"Esquema salvo: "+c.name+" ("+schema.cells.size()+" blocos). NBT privado removido."
                        :"Esquema salvo no mundo. Exportação: "+exportError);
                });
            });
        }}
    public static void cancel(UUID player){CAPTURES.remove(player);}
    public static void stop(){CAPTURES.clear();REFRESHING.clear();}
}
