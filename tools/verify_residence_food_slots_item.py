from pathlib import Path
import json, struct
root=Path(".")
menu=(root/"src/main/java/br/com/residenciasaldeoes/menu/AnchorMenu.java").read_text()
be=(root/"src/main/java/br/com/residenciasaldeoes/block/ResidentialAnchorBlockEntity.java").read_text()
events=(root/"src/main/java/br/com/residenciasaldeoes/VillagerResidenceEvents.java").read_text()
screen=(root/"src/main/java/br/com/residenciasaldeoes/client/AnchorScreen.java").read_text()
network=(root/"src/main/java/br/com/residenciasaldeoes/network/ModNetwork.java").read_text()
main=(root/"src/main/java/br/com/residenciasaldeoes/ResidenciasDosAldeoes.java").read_text()
lang=json.loads((root/"src/main/resources/assets/residenciasaldeoes/lang/pt_br.json").read_text())
assert "if (block == Blocks.CAKE ||" in menu and "IronPlateBlock.Food.EMPTY) food++" in menu
assert "int chests=Math.max(0,resources[2]),food=Math.max(0,resources[3])*2" in events
assert "boolean hasFood=food>0" in events and "benefits.food()" in menu
assert "idx<resources[3]*2" not in menu, "Food indicators now use the shared age-aware allocation"
hunger=(root/"src/main/java/br/com/residenciasaldeoes/ResidentHunger.java").read_text()
assert 'drawStatus(p,"Com.",br.com.residenciasaldeoes.ResidentHunger.showsFed(e.hunger())' in screen
assert 'MEAL_THRESHOLD = MAX / 2' in hunger and 'return hunger >= MEAL_THRESHOLD;' in hunger
assert "boolean food" in network
assert "for(int slot=0;slot<ResidentialAnchorBlockEntity.OUTPUT_SLOTS;slot++)" in menu and "mayPlace(ItemStack stack){return false;}" in menu
assert "implements Container" in be and "ContainerHelper.saveAllItems(output, outputItems)" in be and "ContainerHelper.loadAllItems(input, outputItems)" in be
assert "setOutputItem(int slot,ItemStack stack)" in be
home_return = events.split("private void returnResidentToHome(",1)[1].split("private static boolean finishWalkingTo",1)[0]
assert "teleport" not in home_return and "moveTo(destinationPath,speed)" in home_return
assert "ResidentThreats.safePath(resident,threats,path)" in events
assert 'ResidentThreats.along(level,resident,path)' in events
threats=(root/"src/main/java/br/com/kraftcity/employment/ResidentThreats.java").read_text()
assert "MilitaryHostility.creeper(threat) ? 5" in threats and "threat.distanceToSqr(Vec3.atBottomCenterOf(node))" in threats
assert "if(night||dusk||forced||weather)" in events, "Sunset, night and rain must use the same home-return path"
assert "boolean dusk=military?militaryRest&&!night:employed&&sunsetHours(time);" in events
assert "if(!night&&!dusk&&!weather&&!forced)" in events, "Sunset must reach the shared return rather than clearing it"
assert "LivingConversionEvent.Post" in events and "unlinkConverted(level,villager,event.getOutcome())" in events
register_start=events.index("public boolean onRegister(PlayerInteractEvent.EntityInteractSpecific event)")
register_end=events.index("private static void broadcastResidentNotice",register_start)
register_handler=events[register_start:register_end]
assert register_handler.index("event.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS)") < register_handler.index("ResidenceData.get(level).link(level,pos,villager)")
assert "if (onRegister(event)) event.setCanceled(true);" in events
assert "return true;" in register_handler.split("ResidenceData.get(level).link(level,pos,villager)",1)[1]
assert "super(m,i,t,AnchorMenu.WIDTH,232)" in screen, "Refined panel must remain compact while fitting four resource indicators"
assert "listClipRight()" in screen
assert "int outputRowLeft=(WIDTH-(ResidentialAnchorBlockEntity.OUTPUT_SLOTS*18+(ResidentialAnchorBlockEntity.OUTPUT_SLOTS-1)*3))/2;" in menu
assert "KraftGui.slot(p,sx+1,sy+1)" in screen
theme=(root/"src/main/java/br/com/kraftcity/client/gui/KraftGui.java").read_text()
assert "x - 1, y - 1, x + 17, y + 17" in theme and "x, y, x + 16, y + 16" in theme
assert "mayPlace(ItemStack stack){return false;}" in menu, "The ten output slots remain output only"
assert lang["gui.residenciasaldeoes.anchor_title"]=="Bloco Residencial"
assert lang["item.residenciasaldeoes.emerald_fragment"]=="Fragmento de Esmeralda"
assert 'EMERALD_FRAGMENT = ITEMS.register("emerald_fragment"' in main
model=json.loads((root/"src/main/resources/assets/residenciasaldeoes/models/item/emerald_fragment.json").read_text())
assert model["textures"]["layer0"]=="residenciasaldeoes:item/emerald_fragment"
recipe=json.loads((root/"src/main/resources/data/residenciasaldeoes/recipe/emerald_from_fragment.json").read_text())
assert recipe["pattern"]==["###","###","###"] and recipe["result"]=={"id":"minecraft:emerald","count":1}
tex=root/"src/main/resources/assets/residenciasaldeoes/textures/item/emerald_fragment.png"
data=tex.read_bytes()
assert data[:8]==bytes.fromhex("89504e470d0a1a0a")
assert struct.unpack(">II",data[16:24])==(16,16)
assert data[24]==8 and data[25]==6, "Texture must be 8-bit RGBA so alpha transparency is supported"
recipe_files=list((root/"src/main/resources/data/residenciasaldeoes/recipe").glob("*.json"))
fragment_recipes=[p for p in recipe_files if "emerald_fragment" in p.read_text()]
assert fragment_recipes==[root/"src/main/resources/data/residenciasaldeoes/recipe/emerald_from_fragment.json"]
network=(root/"src/main/java/br/com/residenciasaldeoes/network/ModNetwork.java").read_text()
assert 'event.registrar("18")' in network and 'b.writeByte(e.hunger())' in network
assert 'b.writeVarInt(e.size());b.writeVarInt(e.height());' in network
assert 'b.writeUtf(e.profession(),64)' in network and 'drawHunger(p,' in screen
assert 'gui.residenciasaldeoes.hunger' in screen and lang["gui.residenciasaldeoes.hunger"]=="Fartura: %s/16"
assert 'IronPlateBlock.food(state)' in menu
assert 'ResidentHunger.MAX/2-1' in screen
plate_recipe=json.loads((root/"src/main/resources/data/residenciasaldeoes/recipe/iron_plate.json").read_text())
assert plate_recipe["pattern"]==["III"] and plate_recipe["key"]["I"]=="minecraft:iron_ingot"
assert plate_recipe["result"]=={"id":"residenciasaldeoes:iron_plate"}
print("Residence food, output slots, item, recipe, localization, and physical return checks passed.")
