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
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackMetadataResources;
import net.minecraft.server.packs.metadata.MetadataSectionType;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.util.InclusiveRange;
import javax.imageio.ImageIO;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.VanillaPackResources;
import net.minecraft.server.packs.metadata.pack.PackMetadataSection;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = ResidenciasDosAldeoes.MODID, value = Dist.CLIENT)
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
    private static final Map<Identifier, Icon> TEXTURES = new HashMap<>();
    static {
        ICONS.forEach((name, icon) -> TEXTURES.put(
            Identifier.fromNamespaceAndPath(ResidenciasDosAldeoes.MODID, DIRECTORY + name + "_top.png"), icon));
    }

    private static final Component DESCRIPTION = Component.literal("KraftCity · Ícones profissionais");
    private static final PackLocationInfo LOCATION = new PackLocationInfo(ID, DESCRIPTION, PackSource.BUILT_IN, Optional.empty());
    private final Map<Identifier, byte[]> baked = new HashMap<>();

    @SubscribeEvent
    public static void install(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) return;
        event.addRepositorySource(packs -> {
            var factory = new Pack.ResourcesSupplier() {
                @Override public PackMetadataResources openMetadata(PackLocationInfo location) {
                    return new WorkshopIcons();
                }

                @Override public Stream<PackResources> openResources(PackLocationInfo location, Pack.Metadata metadata) {
                    return Stream.of(new WorkshopIcons());
                }
            };
            var pack = Pack.readMetaAndCreate(LOCATION, factory, PackType.CLIENT_RESOURCES,
                    new PackSelectionConfig(true, Pack.Position.TOP, false));
            if (pack != null) packs.accept(pack);
        });
    }

    @Override public PackLocationInfo location() { return LOCATION; }
    @Override public synchronized void close() { baked.clear(); }
    @Override public IoSupplier<InputStream> getRootResource(String... name) { return null; }

    @Override public Set<String> getNamespaces(PackType type) {
        return type == PackType.CLIENT_RESOURCES ? Set.of(ResidenciasDosAldeoes.MODID) : Set.of();
    }

    @Override public void listResources(PackType type, String namespace, String path, ResourceOutput output) {
        if (type != PackType.CLIENT_RESOURCES || !namespace.equals(ResidenciasDosAldeoes.MODID)) return;
        TEXTURES.keySet().stream().filter(id -> id.getPath().startsWith(path + "/"))
                .forEach(id -> output.accept(id, () -> openTexture(id)));
    }

    @Override @SuppressWarnings("unchecked")
    public <T> T getMetadataSection(MetadataSectionType<T> type) {
        if (type != PackMetadataSection.CLIENT_TYPE) return null;
        var format = SharedConstants.getCurrentVersion().packVersion(PackType.CLIENT_RESOURCES);
        return (T) new PackMetadataSection(DESCRIPTION, new InclusiveRange<>(format, format));
    }

    @Override public IoSupplier<InputStream> getResource(PackType type, Identifier id) {
        return type == PackType.CLIENT_RESOURCES && TEXTURES.containsKey(id) ? () -> openTexture(id) : null;
    }

    private synchronized InputStream openTexture(Identifier id) throws IOException {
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
                    draw(canvas, crop("entity/sheep/sheep_wool",6,6,6,6),14,14,6,0);
                    draw(canvas, crop("entity/sheep/sheep",8,8,6,6),17,17,5,0);
                }
                case "wolf" -> {
                    draw(canvas, crop("entity/wolf/wolf_tame",4,4,6,6),14,12,6,0);
                    draw(canvas, crop("entity/wolf/wolf_tame",4,14,3,3),23,31,6,0);
                }
                case "chicken" -> {
                    var image = texture("entity/chicken/chicken_temperate");
                    draw(canvas,image.getSubimage(3,3,4,6),20,12,6,0);
                    draw(canvas,image.getSubimage(16,2,4,2),20,30,6,0);
                    draw(canvas,image.getSubimage(16,6,2,2),26,42,6,0);
                }
                case "equipment" -> {
                    draw(canvas,crop("entity/shield/shield_base_nopattern",1,1,12,22),20,10,2,0);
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
        var id = Identifier.fromNamespaceAndPath("minecraft","textures/" + path + ".png");
        var resource = Minecraft.getInstance().getVanillaPackResources().fullResources().getResource(PackType.CLIENT_RESOURCES, id);
        if (resource == null) throw new FileNotFoundException(id.toString());
        try (var stream = resource.get()) {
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
