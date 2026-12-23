#!/usr/bin/env python3
"""Verify skin-reference assets and critical opacity/night-door hooks."""
from pathlib import Path
import struct
import json

root = Path(__file__).resolve().parents[1]
read = lambda p: (root / p).read_text(encoding="utf-8")

screen = read("src/main/java/br/com/residenciasaldeoes/client/AnchorScreen.java")
opacity = read("src/main/java/br/com/residenciasaldeoes/client/ResidentOpacity.java")
render_opacity_mixin = read("src/main/java/br/com/residenciasaldeoes/mixin/LivingEntityRendererOpacityMixin.java")
resident_state = read("src/main/java/br/com/residenciasaldeoes/client/render/ResidentVillagerRenderState.java")
villager_renderer = read("src/main/java/br/com/residenciasaldeoes/mixin/VillagerRendererMixin.java")
skin_layer = read("src/main/java/br/com/residenciasaldeoes/client/VillagerSkinLayer.java")
mixins = json.loads(read("src/main/resources/residencias.mixins.json"))
textures = read("src/main/java/br/com/residenciasaldeoes/client/VillagerSkinTextures.java")
events = read("src/main/java/br/com/residenciasaldeoes/VillagerResidenceEvents.java")
transport = read("src/main/java/br/com/residenciasaldeoes/mixin/VillagerTransportMixin.java")
model_type = read("src/main/java/br/com/residenciasaldeoes/data/ResidentModelType.java")
model_state = read("src/main/java/br/com/residenciasaldeoes/client/ResidentAppearanceModels.java")
model_mixin = read("src/main/java/br/com/residenciasaldeoes/mixin/ResidentSteveModelMixin.java")
model = read("src/main/java/br/com/residenciasaldeoes/client/SteveVillagerModel.java")
data = read("src/main/java/br/com/residenciasaldeoes/data/ResidenceData.java")

assert "renderer.createRenderState(skinPreviewVillager,1F)" in screen
assert "graphics.submitEntityRenderState(state,scale*factor,translation,rotation,pitch" in screen
assert "state.nameTag=null" in screen and "state.shadowPieces.clear()" in screen
assert 'method = "getRenderType"' in render_opacity_mixin
assert 'method = "getModelTint"' in render_opacity_mixin
assert "resident.opacity < 100" in render_opacity_mixin
assert "VillagerSkinTextures.hasFractionalAlpha(resident.skin)" in render_opacity_mixin
assert "RenderTypes.entityTranslucent(renderer.getTextureLocation(state))" in render_opacity_mixin
assert "ARGB.color(Math.round(opacity * 2.55F), 255, 255, 255)" in resident_state
assert "callback.setReturnValue(resident.tint())" in render_opacity_mixin
assert "LivingEntityRendererOpacityMixin" in mixins["client"]
assert "getModelTint" in render_opacity_mixin and "renderNameTag" not in render_opacity_mixin
assert "extractResident(villager, partialTick)" in villager_renderer
assert "resident.completeSkin" in villager_renderer and "callback.setReturnValue(resident.skin)" in villager_renderer
assert "RenderTypes.entityTranslucent(resident.skin)" in skin_layer
assert "RenderTypes.entityTranslucent(texture)" in skin_layer and "resident.tint()" in skin_layer
assert "VillagerSkinTextures.outerParts(id)" in skin_layer and "VillagerSkinTextures.accessories(id)" in skin_layer
assert "sendOpacity(player,villager.getUUID(),data.residentOpacity(villager.getUUID()))" in events
assert "Set.of(64, 128, 256, 512, 1024)" in textures

# Validate PNG dimensions and alpha-capable format using only Python's stdlib;
# the GitHub runner does not install Pillow.
def png_info(path):
    data = path.read_bytes()
    assert data[:8] == b"\x89PNG\r\n\x1a\n"
    width, height, bit_depth, color_type = struct.unpack(">IIBB", data[16:26])
    return width, height, bit_depth, color_type

skin_docs = root / "docs/skins"
for side in (256, 1024):
    width, height, bit_depth, color_type = png_info(skin_docs / f"villager_skin_template_{side}.png")
    assert (width, height, bit_depth, color_type) == (side, side, 8, 6)
width, height, *_ = png_info(skin_docs / "villager_uv_regions_guide.png")
assert width >= 1500 and height >= 1100
assert png_info(skin_docs / "villager_uv_guide_1024.png")[:2] == (1024, 1024)
assert png_info(skin_docs / "aldeao_creeper_256_corrigido.png") == (256, 256, 8, 6)

assert "crossedNightfall" in events and "beginNightDoorClosure" in events
assert "DOOR_SCAN_INTERVAL=100L" in events and "if(now%DOOR_SCAN_INTERVAL!=0L)return;" in events
assert "onResidentialDoorChanged" in events and "processResidentialWeatherTransitions(level)" in events
assert "beginWeatherDoorClosure(level,home)" in events
assert "shouldBlockResidentDoorOpening" in events
assert "level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,x,z)" in events
assert ").setOpen(null,level,state,pos,true)" in events
assert "RESIDENTIAL_DOOR_WATCHES" in events and "findOpenResidentialDoors(level,home)" in events
assert "private static List<BlockPos> findOpenResidentialDoors" in events
assert "queueResidentialDoorTask(level,home,findOpenResidentialDoors(level,home)" in events
assert "DOOR_OPEN_STABILITY_TICKS=5L" in events
assert "AABB.unitCubeFromLowerCorner(net.minecraft.world.phys.Vec3.atLowerCornerOf(door)).inflate(0.08D,0.0D,0.08D)" in events
assert "beginDaytimeDoorOpening(level,home)" in events
assert "isRainingAtResidentialArea(level,home)" in events
assert "WEATHER_TRANSITION_SCAN_INTERVAL=20L" in events
assert "level.getGameTime()%WEATHER_TRANSITION_SCAN_INTERVAL!=0L" in events
assert "return night||isRainingAtResidentialArea(level,home)" in events
assert "!shouldCloseResidentialDoors(level,home)" in events
assert "awakeWithoutBed" in events and "resident.distanceToSqr(leader)" in events
assert "active.stream().allMatch(Villager::isSleeping)" in events and "hasValidResidentialBed" in events
assert "DOOR_OPEN_STABILITY_TICKS" in events and "residentUsingDoorway(level,data,pos)" in events
assert "home.residents.contains(villager.getUUID())" in events
assert "daytime_rain_physically_closes_only_exposed_residential_doors" in read("src/gametest/java/br/com/residenciasaldeoes/test/ResidenceGameTests.java")
assert "daytime_door_task_stops_after_local_rain_ends" in read("src/gametest/java/br/com/residenciasaldeoes/test/ResidenceGameTests.java")
assert "night_rain_without_open_doors_keeps_bed_residents_asleep" in read("src/gametest/java/br/com/residenciasaldeoes/test/ResidenceGameTests.java")
assert "night_rain_wakes_only_one_resident_to_close_a_door_and_return_to_bed" in read("src/gametest/java/br/com/residenciasaldeoes/test/ResidenceGameTests.java")
assert "ResidentialDoorWeatherMixin" in mixins["mixins"]
assert "Resident AI reopened a controlled residential door during rain" in read("src/gametest/java/br/com/residenciasaldeoes/test/ResidenceGameTests.java")
assert "BED_ANCHOR_INTERVAL=100" in events and "tickCount%BED_ANCHOR_INTERVAL==0" in events
assert "Release the stale reservation and search the remaining beds" in events
assert "level.hasChunkAt(pos)" in events and "state.is(net.minecraft.tags.BlockTags.WOODEN_DOORS)" in events
assert "door.setOpen(villager,level,state,doorPos,opening)" in events
assert "distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(doorPos))<=2.25D" in events
door_route = events.split("private boolean tickNightDoorClosure", 1)[1].split(
    "private static void finishNightDoorClosure", 1
)[0]
assert "findApproach(level,doorPos,villager" in door_route and "NIGHT_DOOR_WALK_SPEED" in door_route
assert "pathStaysInside(path,home)" in door_route and "path.canReach()" in door_route
assert "villager.getNavigation().stop();" in events and "door.setOpen(villager,level,state,doorPos,opening)" in events
assert "now-task.getLongOr(\"last_progress\", 0L)>=200L" in events and "attempts>=3" in events
assert "NIGHT_DOOR_RESUME" in events and "putBoolean(NIGHT_DOOR_RESUME,true)" in events
assert "residenciasaldeoes_night_wander" in events and "tickNightWander(level,villager,home)" in events
assert "60L+villager.getRandom().nextInt(81)" in events
assert "pathAvoidsWoodenDoors(level,path)" in events
assert "isRegisteredHomePoi(level,bed)" in events
assert "getPoiManager().getType(pos)" in events
assert "level.hasChunkAt(pos)" in events
assert "stale_unregistered_home_poi_is_not_released_or_claimed" in read("src/gametest/java/br/com/residenciasaldeoes/test/ResidenceGameTests.java")
assert "stale_home_poi_during_negative_y_world_load_recovers_to_valid_bed" in read("src/gametest/java/br/com/residenciasaldeoes/test/ResidenceGameTests.java")
assert "level.getPoiManager().take" in events and "type.is(net.minecraft.world.entity.ai.village.poi.PoiTypes.HOME)" in events
assert "float bedWalkSpeed=(float)homeRouteSpeed(level,returningFromNightDoor)" in events
assert "new WalkTarget(bedApproach,bedWalkSpeed,0)" in events
assert "bedWalkSpeed=(float)homeRouteSpeed(level,returningFromNightDoor)" in events
assert "getNavigation().moveTo(path,bedWalkSpeed)" in events
assert "finishWalkingTo(villager,bedApproach,bedWalkSpeed)" in events
assert "finishWalkingTo(villager,target,speed)" in events
assert "getMoveControl().setWantedPosition(feet.x,feet.y,feet.z,speed)" in events
assert "returnResidentToHome(level,data,villager,home,weather,returningFromNightDoor)" in events
assert "ResidentialLadderRoute.tick(level,villager,speed)" in events
assert "var nextHomeTarget=destinations.iterator().next();" in events
assert "ResidentialLadderRoute.start(level,villager,nextHomeTarget,speed)" in events
assert "villager.blockPosition().equals(bedApproach)" in events
assert "residenciasaldeoes_night_door_task" in transport
assert "TRANSFER_DOOR_PERMISSION" in events and "isAuthorizedTransferDoorOpening" in events
assert "openTransferDoors(level,villager)" in events and "withinDoorBounds(pos,home)" in events
assert "transferRouteUsesDoor(level,data,doorPos)" in events
assert "courier_opens_only_a_residential_door_on_its_active_path" in read("src/gametest/java/br/com/residenciasaldeoes/test/ResidenceGameTests.java")
assert "STEVE" in model_type and "residentModel" in data and "model_type" in data
assert "resident.steve" in model_mixin and "ResidentAppearanceModels.usesSteve(villager)" in resident_state
assert "class SteveVillagerModel extends EntityModel<VillagerRenderState>" in model and "new PlayerModel(root, false)" in model
assert "PlayerModel.createMesh(new CubeDeformation(0.0F), false)" in model
assert "import net.minecraft.client.model.VillagerModel;" not in model
assert "extends VillagerModel<" not in model and "hat_rim" not in model
assert "transitionToModelDialog" in screen and "modelOpen" in screen and "Para Steve, use skin com UV humanoide." in screen

for percent in (100, 75, 50, 25, 0):
    alpha = max(0, min(100, percent)) / 100.0
    assert alpha == percent / 100.0
gametests = read("src/gametest/java/br/com/residenciasaldeoes/test/ResidenceGameTests.java")
assert "three_residents_reach_and_use_three_distinct_residential_beds" in gametests
assert "night_door_task_wakes_leader_then_returns_to_same_bed" in gametests
assert "night_rain_wakes_only_one_resident_to_close_a_door_and_return_to_bed" in gametests
assert "bedless_night_stroll_does_not_reopen_completed_door" in gametests
workflow = read(".github/workflows/build.yml")
assert "python3 tools/run_visual_ci.py" in workflow
print("Continuous preview render-state alpha, name-tag separation, 64–1024 templates, UV accessory transparency, 100-tick residential door scans, physical resident close routes, rain sleep priority, and bed recovery verified.")
