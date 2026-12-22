#!/usr/bin/env python3
"""Guard the current skin-dialog layout and its live mouse/render paths."""
from pathlib import Path
import math

screen=Path("src/main/java/br/com/residenciasaldeoes/client/AnchorScreen.java").read_text(encoding="utf-8")
state=Path("src/main/java/br/com/residenciasaldeoes/client/render/ResidentVillagerRenderState.java").read_text(encoding="utf-8")
renderer=Path("src/main/java/br/com/residenciasaldeoes/mixin/VillagerRendererMixin.java").read_text(encoding="utf-8")
alpha=Path("src/main/java/br/com/residenciasaldeoes/mixin/LivingEntityRendererOpacityMixin.java").read_text(encoding="utf-8")

assert "skinDialogLeft=leftPos+(imageWidth-220)/2;skinDialogTop=topPos+(imageHeight-190)/2;" in screen
assert "skinOpacitySlider=new OpacitySlider(skinDialogLeft+25,skinDialogTop+134);" in screen
assert "super(x,y,170,20,Component.empty(),pendingOpacity/100.0D)" in screen
assert "skinDialogLeft+16,skinDialogTop+164,86,20" in screen
assert "skinDialogLeft+118,skinDialogTop+164,86,20" in screen
assert "PREVIEW_CENTER_X=(SKIN_PREVIEW_LEFT+SKIN_PREVIEW_RIGHT-PREVIEW_CENTER_WIDTH)/2" in screen
assert "skinDialogLeft+PREVIEW_CENTER_X,skinDialogTop+112,PREVIEW_CENTER_WIDTH,14" in screen
assert screen.count("addPreviewCenterButton();") == 2

click=screen[screen.index("@Override protected boolean panelClicked"):screen.index("private boolean dispatchSkinDialogClick")]
drag=screen[screen.index("@Override protected boolean panelDragged"):screen.index("@Override protected boolean panelReleased")]
assert click.index("draggingSkinPreview=true") < click.index("skinOpacitySlider.mouseClicked")
assert "draggingOpacitySlider=true" in click
assert "if(draggingSkinPreview&&event.buttonInfo().isLeftMouse())" in drag
assert drag.index("draggingSkinPreview&&event.buttonInfo().isLeftMouse()") < drag.index("draggingOpacitySlider")
assert "skinPreviewYaw=(skinPreviewYaw+" in drag
assert "skinPreviewPitch=Math.max(-90.0F,Math.min(90.0F" in drag
assert "skinOpacitySlider.mouseDragged(event,dx,dy)" in drag

assert "ResidentOpacity.set(skinPreviewVillager.getUUID(),pendingOpacity)" in screen
assert "renderer.createRenderState(skinPreviewVillager,1F)" in screen
assert "graphics.entity(state,scale*factor,translation,rotation,pitch" in screen
assert "extractResident(villager, partialTick)" in renderer
assert "opacity = ResidentOpacity.get(id)" in state
assert "ARGB.color(Math.round(opacity * 2.55F), 255, 255, 255)" in state
assert "callback.setReturnValue(resident.tint())" in alpha
assert "skinDialogLeft+SKIN_PREVIEW_LEFT" in click

# The preview viewport still uses one fixed scale and clips the rotated mesh.
assert "float scale=Math.min(35F,Math.min((viewportWidth-8F)/modelWidth,(viewportHeight-12F)/modelHeight))" in screen
assert "graphics.enableScissor(x1,y1,x2,y2);" in screen
assert "fitPreviewScale" not in screen
image_w,image_h,dialog_w,dialog_h=272,232,220,190
assert (image_w-dialog_w)//2==26 and (image_h-dialog_h)//2==21
assert (image_w-dialog_w)//2+dialog_w/2==image_w/2
assert (image_h-dialog_h)//2+dialog_h/2==image_h/2

print("Skin dialog placement, slider drag capture, preview rotation, and live alpha render path verified.")
