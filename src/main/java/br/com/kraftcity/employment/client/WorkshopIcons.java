package br.com.kraftcity.employment.client;

import br.com.residenciasaldeoes.ResidenciasDosAldeoes;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import javax.imageio.ImageIO;
import net.minecraft.client.resources.ClientPackSource;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.VanillaPackResources;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = ResidenciasDosAldeoes.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class WorkshopIcons implements PackResources {
    private static final String ID = "kraftcity:workshop_icons";
    private static final String DIRECTORY = "textures/block/workshops/";
    private record Icon(String panel, String sprite) {}
    private static final Map<String, Icon> ICONS = Map.ofEntries(
        Map.entry("industrial", new Icon("industrial", "block/piston_top")),
        Map.entry("commercial", new Icon("commercial", "item/emerald")),
        Map.entry("military", new Icon("military", "equipment")),
        Map.entry("builder", new Icon("builder", "block/bricks")),
        Map.entry("work_farmer", new Icon("industrial", "item/wheat")),
        Map.entry("work_lumberjack", new Icon("industrial", "item/iron_axe")),
        Map.entry("work_beekeeper", new Icon("industrial", "item/honeycomb")),
        Map.entry("work_collector", new Icon("industrial", "item/bundle")),
        Map.entry("work_butcher", new Icon("industrial", "item/beef")),
        Map.entry("work_shepherd", new Icon("industrial", "sheep")),
        Map.entry("work_breeder", new Icon("industrial", "chicken")),
        Map.entry("work_wolf_trainer", new Icon("industrial", "wolf")),
        Map.entry("work_fisherman", new Icon("industrial", "item/cod")),
        Map.entry("work_miner", new Icon("industrial", "item/diamond_pickaxe")),
        Map.entry("work_baker", new Icon("commercial", "item/bread")),
        Map.entry("work_confectioner", new Icon("commercial", "item/cake")),
        Map.entry("work_soldier", new Icon("military", "equipment")),
        Map.entry("work_builder", new Icon("builder", "tools"))
    );
    private static final Map<ResourceLocation, Icon> TEXTURES = new HashMap<>();
    static {
        ICONS.forEach((name, icon) -> TEXTURES.put(
            new ResourceLocation(ResidenciasDosAldeoes.MODID, DIRECTORY + name + "_top.png"), icon));
    }

    private final Map<ResourceLocation, byte[]> baked = new HashMap<>();
    private final VanillaPackResources vanilla = new VanillaPackResources(ClientPackSource.BUILT_IN, "minecraft");

    @SubscribeEvent
    public static void install(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) return;
        event.addRepositorySource((packs, factory) -> {
            var pack = Pack.create(ID, true, WorkshopIcons::new, factory, Pack.Position.TOP, PackSource.BUILT_IN);
            if (pack != null) packs.accept(pack);
        });
    }

    @Override public String getName() { return ID; }
    @Override public void close() { baked.clear(); }
    @Override public InputStream getRootResource(String name) throws IOException { throw new FileNotFoundException(name); }
    @Override public Set<String> getNamespaces(PackType type) {
        return type == PackType.CLIENT_RESOURCES ? Set.of(ResidenciasDosAldeoes.MODID) : Set.of();
    }
    @Override public boolean hasResource(PackType type, ResourceLocation id) {
        return type == PackType.CLIENT_RESOURCES && TEXTURES.containsKey(id);
    }
    @Override public Collection<ResourceLocation> getResources(PackType type, String namespace, String path,
                                                                Predicate<ResourceLocation> filter) {
        if (type != PackType.CLIENT_RESOURCES || !namespace.equals(ResidenciasDosAldeoes.MODID)) return Set.of();
        return TEXTURES.keySet().stream().filter(id -> id.getPath().startsWith(path + "/")).filter(filter).toList();
    }

    @Override @SuppressWarnings("unchecked")
    public <T> T getMetadataSection(MetadataSectionSerializer<T> serializer) {
        if (serializer != PackMetadataSection.SERIALIZER) return null;
        return (T) new PackMetadataSection(Component.literal("KraftCity · Ícones profissionais"),
                ClientPackSource.BUILT_IN.getPackFormat(PackType.CLIENT_RESOURCES));
    }

    @Override public synchronized InputStream getResource(PackType type, ResourceLocation id) throws IOException {
        if (!hasResource(type,id)) throw new FileNotFoundException(id.toString());
        byte[] png = baked.get(id);
        if (png == null) {
            png = bake(TEXTURES.get(id));
            baked.put(id, png);
        }
        return new ByteArrayInputStream(png);
    }

    private byte[] bake(Icon icon) throws IOException {
        String panel = "/assets/" + ResidenciasDosAldeoes.MODID + "/" + DIRECTORY + icon.panel() + "_carved_base.png";
        BufferedImage tile;
        try (var stream = WorkshopIcons.class.getResourceAsStream(panel)) {
            if (stream == null) throw new FileNotFoundException(panel);
            tile = ImageIO.read(stream);
        }
        var pixels = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        Graphics2D canvas = pixels.createGraphics();
        try {
            canvas.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            // The cube's upper UV points away from its front in the overhead view.
            canvas.translate(64,64);
            canvas.rotate(Math.PI);
            canvas.drawImage(tile,0,0,null);
            switch (icon.sprite()) {
                case "sheep" -> {
                    draw(canvas, crop("entity/sheep/sheep_fur",6,6,6,6),14,14,6,0);
                    draw(canvas, crop("entity/sheep/sheep",8,8,6,6),17,17,5,0);
                }
                case "wolf" -> {
                    draw(canvas, crop("entity/wolf/wolf_tame",4,4,6,6),14,12,6,0);
                    draw(canvas, crop("entity/wolf/wolf_tame",4,14,3,3),23,31,6,0);
                }
                case "chicken" -> {
                    var image = texture("entity/chicken");
                    draw(canvas,image.getSubimage(3,3,4,6),20,12,6,0);
                    draw(canvas,image.getSubimage(16,2,4,2),20,30,6,0);
                    draw(canvas,image.getSubimage(16,6,2,2),26,42,6,0);
                }
                case "equipment" -> {
                    draw(canvas,crop("entity/shield_base_nopattern",1,1,12,22),20,10,2,0);
                    draw(canvas,texture("item/bow_pulling_2"),9,9,3,0);
                    draw(canvas,texture("item/iron_sword"),14,16,2,0);
                }
                case "tools" -> {
                    draw(canvas,texture("item/iron_pickaxe"),17,14,2,1);
                    draw(canvas,texture("item/iron_axe"),14,17,2,0);
                }
                default -> draw(canvas,texture(icon.sprite()),8,8,3,0);
            }
        } finally {
            canvas.dispose();
        }
        try (var output = new ByteArrayOutputStream()) {
            ImageIO.write(pixels,"png",output);
            return output.toByteArray();
        }
    }

    private BufferedImage texture(String path) throws IOException {
        var id = new ResourceLocation("minecraft","textures/" + path + ".png");
        try (var stream = vanilla.getResource(PackType.CLIENT_RESOURCES,id)) {
            var image = ImageIO.read(stream);
            if (image == null) throw new IOException(id.toString());
            return image;
        }
    }

    private BufferedImage crop(String path, int x, int y, int width, int height) throws IOException {
        return texture(path).getSubimage(x,y,width,height);
    }

    private static void draw(Graphics2D canvas, BufferedImage sprite, int x, int y, int scale, int turns) {
        var layer = (Graphics2D) canvas.create();
        try {
            int width = sprite.getWidth() * scale;
            int height = sprite.getHeight() * scale;
            layer.rotate(turns * Math.PI / 2, x + width / 2.0, y + height / 2.0);
            layer.drawImage(sprite, x, y, width, height, null);
        } finally {
            layer.dispose();
        }
    }
}
