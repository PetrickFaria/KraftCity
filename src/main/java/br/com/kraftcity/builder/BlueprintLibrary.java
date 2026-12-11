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
    private static final Map<UUID,Capture> CAPTURES = new LinkedHashMap<>();

    private static final class Capture {
        final UUID player, token;
        final ServerLevel level;
        final EngineerSelection.Bounds bounds;
        final BlockPos size;
        final String name;
        final List<Blueprint.Cell> cells = new ArrayList<>();
        long cursor;

        Capture(ServerPlayer player, EngineerSelection.Bounds bounds, String name, UUID token) {
            this.player = player.getUUID();
            this.token = token;
            this.level = player.getLevel();
            this.bounds = bounds;
            this.size = bounds.size();
            this.name = name;
        }
    }

    public static boolean validCaptureName(String name) {
        return !name.isBlank() && name.length() <= 80 && !name.equals(".") && !name.equals("..")
            && name.codePoints().noneMatch(c -> Character.isISOControl(c) || Character.getType(c) == Character.FORMAT
                || "<>:\"/\\|?*".indexOf(c) >= 0);
    }

    static String capture(ServerPlayer player, EngineerSelection.Bounds bounds, String name, UUID token) {
        if (CAPTURES.containsKey(player.getUUID())) return "Captura já em andamento.";
        String error = EngineerPaper.validate(player, bounds);
        if (!error.isEmpty()) return error;
        if (nameInUse(BuilderData.get(player.getLevel()), name)) return "Já existe um esquema com esse nome.";
        CAPTURES.put(player.getUUID(), new Capture(player, bounds, name, token));
        return "";
    }

    private static boolean nameInUse(BuilderData data, String name) {
        return data.library.values().stream().anyMatch(schema -> schema.name.equalsIgnoreCase(name));
    }

    public static void tickCaptures(net.minecraft.server.MinecraftServer server) {
        if (CAPTURES.isEmpty()) return;
        var captures = List.copyOf(CAPTURES.values());
        int budget = BuilderModule.SCAN_BUDGET.get();
        int start = Math.floorMod(server.getTickCount(), captures.size());
        for (int offset = 0; offset < captures.size() && budget > 0; offset++) {
            var capture = captures.get((start + offset) % captures.size());
            var player = server.getPlayerList().getPlayer(capture.player);
            if (player == null || player.level != capture.level || !EngineerPaper.validCapture(player, capture.token)) {
                CAPTURES.remove(capture.player);
                if (player != null) EngineerPaper.result(player, capture.token, "A captura foi interrompida.", false);
                continue;
            }
            int count = (int) Math.min(budget, capture.bounds.volume() - capture.cursor);
            String error = EngineerSelection.geometryError(capture.level, capture.bounds, player.position());
            if (error.isEmpty()) error = scan(player, capture, count);
            budget -= count;
            if (error.isEmpty() && capture.cursor < capture.bounds.volume()) continue;
            CAPTURES.remove(capture.player);
            if (error.isEmpty()) error = save(player, capture);
            if (!error.isEmpty()) EngineerPaper.result(player, capture.token, error, false);
        }
    }

    private static String scan(ServerPlayer player, Capture capture, int count) {
        for (int n = 0; n < count; n++) {
            long index = capture.cursor++;
            int x = (int) (index % capture.size.getX());
            int z = (int) (index / capture.size.getX() % capture.size.getZ());
            int y = (int) (index / (capture.size.getX() * capture.size.getZ()));
            var at = capture.bounds.min().offset(x, y, z);
            if (!capture.level.hasChunkAt(at)) return "Chunk descarregado em " + at.toShortString() + ".";
            if (!BuilderPlanning.mayInspect(capture.level, player, at, BuilderPlanning.Access.CAPTURE))
                return "Sem permissão para capturar o bloco em " + at.toShortString() + ".";
            var state = capture.level.getBlockState(at);
            if (state.isAir() || state.is(Blocks.STRUCTURE_VOID)) continue;
            if (Blueprint.unsafe(state)) return "Bloco não autorizado: " + Blueprint.key(state) + ".";
            capture.cells.add(new Blueprint.Cell(new BlockPos(x, y, z), state));
        }
        return "";
    }

    private static String save(ServerPlayer player, Capture capture) {
        if (capture.cells.isEmpty()) return "Seleção sem blocos.";
        var schema = new Blueprint(UUID.randomUUID(), capture.name, capture.size, capture.cells, "");
        if (!schema.problems.isEmpty()) return schema.problems.get(0);
        var data = BuilderData.get(capture.level);
        if (nameInUse(data, capture.name)) return "Já existe um esquema com esse nome.";
        if (!data.addBlueprint(schema))
            return data.library.values().stream().anyMatch(b -> b.digest.equals(schema.digest))
                ? "Este projeto já está na biblioteca." : "Biblioteca no limite.";
        EngineerPaper.complete(player, capture.token, schema);
        export(player, schema);
        return "";
    }

    private static void export(ServerPlayer player, Blueprint schema) {
        var server = player.getServer();
        UUID owner = player.getUUID();
        int limit = BuilderModule.MAX_FILE.get();
        IO.submit(() -> {
            String notice;
            Path temp = null;
            try {
                var dir = root();
                var file = dir.resolve("kc-" + schema.id + ".nbt");
                temp = Files.createTempFile(dir, "capture-", ".tmp");
                NbtIo.writeCompressed(schema.save(), temp.toFile());
                if (Files.size(temp) > limit) throw new IOException("Arquivo comprimido acima do limite.");
                Files.move(temp, file);
                notice = "NBT exportado na instância do servidor: config/kraftcity/schematics/" + file.getFileName();
            } catch (IOException error) {
                notice = "O esquema está na biblioteca. Exportação NBT indisponível: " + error.getMessage();
            } finally {
                if (temp != null) try { Files.deleteIfExists(temp); } catch (IOException ignored) {}
            }
            String message = notice;
            if (!server.isStopped()) server.execute(() -> {
                var online = server.getPlayerList().getPlayer(owner);
                if (online != null) BuilderNetwork.notice(online, message);
            });
        });
    }

    public static void cancel(UUID player) { CAPTURES.remove(player); }
    public static void stop() { CAPTURES.clear(); REFRESHING.clear(); }
}
