package br.com.kraftcity.client;

import com.google.gson.JsonParseException;
import java.util.List;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.geometry.UnbakedGeometry;
import net.minecraft.resources.Identifier;
import net.minecraftforge.client.event.ModelEvent;

final class WorkshopCompositeGeometry {
    private WorkshopCompositeGeometry() {}

    static void register(ModelEvent.RegisterGeometryLoaders event) {
        event.register(Identifier.fromNamespaceAndPath("residenciasaldeoes", "composite"), (json, context) -> {
            var children = json.getAsJsonObject("children");
            if (children == null || children.isEmpty()) throw new JsonParseException("Composite model has no children");
            List<Identifier> parts = children.entrySet().stream()
                    .map(child -> Identifier.parse(child.getValue().getAsJsonObject().get("parent").getAsString()))
                    .toList();
            return combine(parts);
        });
    }

    private static UnbakedGeometry combine(List<Identifier> parts) {
        return (textures, baker, state, name) -> {
            var geometry = new QuadCollection.Builder();
            // The anchor and chest blockstates list these models as multipart children,
            // so the game resolves their parents and materials before baking the item.
            for (Identifier part : parts) {
                var model = baker.getModel(part);
                geometry.addAll(model.bakeTopGeometry(model.getTopTextureSlots(), baker, state));
            }
            return geometry.build();
        };
    }
}
