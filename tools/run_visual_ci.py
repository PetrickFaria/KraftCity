"""Start a real graphical Minecraft client and require its captured inspection scenes."""
from pathlib import Path
import subprocess
import shutil
import sys
import struct
import time
import os

# Exercise the client audio path on runners without a hardware sound card.
os.environ.setdefault("ALSOFT_DRIVERS", "null")
import signal

def annotate_error(message):
    if 'GITHUB_ACTIONS' in os.environ:
        print('::error title=Minecraft graphical validation::'+str(message).replace('%','%25').replace('\n','%0A')[:500])

def fail(message):
    annotate_error(message)
    raise SystemExit(message)

def annotate_failure(error_type, error, tb):
    annotate_error(error)
    sys.__excepthook__(error_type,error,tb)

def report_client_crash(started):
    reports = [path for path in Path('run/crash-reports').glob('*-client.txt')
               if path.stat().st_mtime >= started]
    if reports:
        latest = max(reports, key=lambda path: path.stat().st_mtime)
        details = latest.read_text(errors='replace').splitlines()
        print(f'Current Minecraft crash report: {latest}', flush=True)
        print('\n'.join(details[:55]), flush=True)

sys.excepthook=annotate_failure

if not shutil.which('xvfb-run'):
    fail('Xvfb is unavailable.')
# The client creates its own flat terrain and saves it for the restart pass.
visual_world=Path('run/saves/visual-check')
if visual_world.exists():shutil.rmtree(visual_world)
# Use Portuguese labels and keep vanilla tutorial overlays out of UI captures.
Path('run').mkdir(exist_ok=True)
Path('run/options.txt').write_text('lang:pt_br\nguiScale:3\nsimulationDistance:8\ntutorialStep:none\n')
log=Path('client-console.log')
started=time.time()
with log.open('w') as out:
    result=subprocess.run(['xvfb-run','-a','-s','-screen 0 1920x1080x24','bash','gradlew','--no-daemon','-Pvisual_check=true','runClient'],stdout=out,stderr=subprocess.STDOUT)
text=log.read_text(errors='replace')
print('\n'.join(text.splitlines()[-35:]))
if result.returncode:
    report_client_crash(started)
if ('Failed to load blockstate definition residenciasaldeoes:iron_plate' in text
        or "Missing model for variant: 'Block{residenciasaldeoes:iron_plate}" in text):
    fail('The Minecraft client failed to load one or more iron plate models.')
for aquarium_state in ('idle', 'queued'):
    capture = Path(f'build/screenshots/visual-aquarist-breeding-{aquarium_state}.png')
    if not capture.is_file() or capture.stat().st_mtime < started or 'AQUARIST_REAL_CLIENT_SPECIES_QUEUE_PASSED' not in text:
        fail('Aquarist breeding queue did not synchronize after real left and right clicks.')
for aquarium_pose in ('bottom', 'horizontal', 'swimming', 'floating', 'floating-stroke', 'diving'):
    capture = Path(f'build/screenshots/visual-aquarist-{aquarium_pose}.png')
    if not capture.is_file() or capture.stat().st_mtime < started:
        fail(f'The Forge client did not capture the aquarist {aquarium_pose} pose.')
if 'AQUARIST_REAL_CLIENT_FLOATING_STROKE_PASSED' not in text:
    fail('The Forge client did not synchronize floating arms and vertical motion.')
if 'AQUARIST_REAL_CLIENT_BUCKET_ROUND_TRIP_PASSED' not in text:
    fail('Normal clicks did not collect and reinsert the same aquarium animal.')
regeneration_shot=Path('build/screenshots/visual-resident-regeneration.png')
if not regeneration_shot.is_file() or regeneration_shot.stat().st_mtime < started or 'RESIDENT_GREEN_REGENERATION_REAL_CLIENT_PASSED' not in text:
    fail('Resident and vanilla regeneration particles did not render in the real Forge client.')
for name in ["visual-short-stumps-and-cake.png", "visual-worker-inventory-distance.png", "visual-iron-plate-foods.png", "visual-iron-plate-serving-progression.png", "visual-palette-residential-detection.png",
             "visual-palette-industrial-detection.png", "visual-palette-military-detection.png",
             "visual-palette-commercial-detection.png"]:
    result_path=Path("build/screenshots")/name
    if not result_path.is_file() or result_path.stat().st_mtime < started:
        fail("Missing current graphical evidence "+name)
recipe_shot=Path('build/screenshots/visual-builder-recipe-book.png')
if not recipe_shot.is_file() or recipe_shot.stat().st_mtime<started or 'FIVE_MAIN_RECIPES_REAL_CLIENT_BOOK_PASSED' not in text:
    fail('The five new crafts did not reach the real crafting recipe book.')
for marker in ("RESIDENT_PROFESSION_NAME_TAG_PASSED", "BUILDER_WORLD_LABEL_AND_BAR_PASSED"):
    if marker not in text:
        fail("Missing real-client regression evidence: "+marker)
for marker in ("RESIDENT_CUSTOM_SKIN_NEUTRAL_PREVIEW_PASSED", "MILITARY_INTEGRAL_SHIFT_CLIENT_SYNC_PASSED",
               "BUILDER_CURSOR_RETAINED library-to-editor", "BUILDER_CURSOR_RETAINED builder-to-payment",
               "BUILDER_CURSOR_RETAINED payment-to-builder"):
    if marker not in text:
        fail("Missing current visual evidence: " + marker)
if "IRON_PLATE_MODELS_PASSED" not in text:
    fail("Iron plate states did not reach the first Forge client.")
if "IRON_PLATE_SERVING_PROGRESSION_PASSED" not in text:
    fail("Bread and roast progression did not reach the first Forge client.")
if "COLLECTOR_GRAPHICAL_AREA_SELECTION_PASSED" not in text:
    fail("Collector selection did not synchronize and render all five widths.")
for width in (25, 55, 75, 100, 125):
    name = f"visual-collector-area-{width}.png"
    path = Path("build/screenshots")/name
    if not path.is_file() or path.stat().st_mtime < started:
        fail("Missing current graphical evidence " + name)
for name in ['visual-professional-appearance.png','visual-tool-materials.png','visual-tool-first-person.png','visual-tool-third-person.png','visual-tool-worker-hand.png','visual-tool-worker-animation.png','visual-tool-worker-back.png','visual-tool-worker-back-side.png','visual-tool-worker-back-running.png','visual-tool-worker-back-front.png','visual-tool-bow-draw-stages.png','visual-tool-armor-wood-stone.png','visual-chests.png','visual-doors.png','visual-anchor-slots.png','visual-industry-miner.png','visual-miner-tunnel.png','visual-fisherman-line.png','visual-fisherman-progress.png','visual-fisherman-bite.png','visual-reference-door.png','visual-residential-block.png','visual-emerald-converter-block.png','visual-emerald-converter-menu.png','visual-courier-deposit.png','visual-courier-closed.png','visual-steve-opacity-multiple.png','visual-kraftcity-limits-two.png','visual-kraftcity-limits-removed.png','visual-kraftcity-limits-off.png','visual-industrial-hiring.png','visual-industrial-payment.png','visual-farmer-inventory.png','visual-farmer-long-name.png','visual-worker-inventory.png','visual-worker-dismiss.png','visual-worker-dismissed.png','visual-replaced-workstation.png','visual-commercial-pending.png','visual-free-rehire.png','visual-rehired-progress.png','visual-residential-employed.png','visual-industry-blue-limits.png','visual-apiary-settings.png','visual-farmer-discard-unbound.png','visual-farmer-discard-linked.png','visual-farmer-discard-confirm.png','visual-farmer-discard-full.png','visual-farmer-hoe.png','visual-farmer-field-2.png','visual-farmer-field-3.png','visual-farmer-field-4.png','visual-military-hiring.png','visual-military-soldier.png','visual-military-settings.png','visual-military-follow.png','visual-military-night.png','visual-military-limits.png','visual-military-blacklist.png','visual-military-guard.png','visual-military-attack.png','visual-military-bow.png','visual-military-crossbow.png','visual-military-helmet-head-turn.png','visual-military-armor-sleep.png','visual-military-zombie.png','visual-builder-hiring.png','visual-builder-global.png','visual-builder-global-fifty.png','visual-builder-capture.png','visual-builder-engineer-first-corner.png','visual-builder-engineer-box.png','visual-builder-engineer-face.png','visual-builder-engineer-naming-scale-2.png','visual-builder-engineer-naming-scale-4.png','visual-builder-materials.png','visual-builder-print.png','visual-builder-paper-following.png','visual-builder-paper-fixed.png','visual-builder-hologram.png','visual-builder-cooperative.png','visual-builder-flight.png','visual-commerce-hiring.png','visual-commerce-baker.png','visual-commerce-baker-progress.png','visual-commerce-baker-settings.png','visual-commerce-baker-level5.png','visual-commerce-confectioner.png','visual-commerce-grill_cook.png','visual-collector.png','visual-wolf-rest-four-blue-squares.png']+[f'visual-industry-{name}.png' for name in ('farmer','butcher','shepherd','fisherman','breeder','beekeeper')]+[f'visual-steve-opacity-{percent}.png' for percent in (0,10,25,50,75,90,100)]:
    path=Path('build/screenshots')/name
    if not path.exists() or path.stat().st_mtime < started:
        errors=[line.strip() for line in text.splitlines() if 'Exception:' in line and any(
            scope in line for scope in ('Farmer visual:', 'IllegalStateException:', 'MixinApplyError', 'AssertionError')
        )]
        if errors:
            annotate_error(errors[-1])
        fail('Minecraft did not capture a fresh '+name)
    data=path.read_bytes()
    size = (1600, 1000) if name == 'visual-builder-engineer-naming-scale-4.png' else (1600, 900)
    if data[:8]!=bytes.fromhex('89504e470d0a1a0a') or struct.unpack('>II',data[16:24])!=size:
        fail('Invalid Minecraft screenshot: '+name)
for state in ("below-goal","ready","next-goal"):
    name=f"visual-builder-payment-{state}.png"
    path=Path("build/screenshots")/name
    if not path.exists() or path.stat().st_mtime<started:
        fail("Minecraft did not capture the current Builder payment state "+name)
nine_uses=Path('build/screenshots/visual-builder-nine-uses.png')
if not nine_uses.is_file() or nine_uses.stat().st_mtime<started or 'BUILDER_REAL_CLIENT_QUANTITY_ONE_TO_NINE_AND_BACK_PASSED' not in text:
    fail('Minecraft did not verify and capture the Builder quantity control from one to nine and back.')
for scene in ("conflicts","materials","scale-0","scale-2","scale-4","world"):
    name=f"visual-builder-planning-{scene}.png"
    path=Path("build/screenshots")/name
    if not path.exists() or path.stat().st_mtime<started:
        fail("Minecraft did not capture a fresh "+name)
for marker in ("BUILDER_PLANNING_PREVIEW_CONFLICTS_SCALES_CANCEL_PASSED","BUILDER_PLANNING_ACTIVATION_RECHECK_PASSED"):
    if marker not in text:
        fail("Builder planning check missing "+marker)
for marker in ("VILLAGER_WORK_ARMS_USE_MODEL_ROOT_PASSED", "RESIDENT_SLEEP_RENDER_ON_BED_FIRST_FRAME_PASSED"):
    if marker not in text:
        fail("Resident render regression check missing " + marker)
tools=('materials','first-person','third-person','worker-hand','worker-animation','worker-back','worker-back-side','worker-back-running','worker-back-front')
if len({(Path('build/screenshots')/f'visual-tool-{name}.png').read_bytes() for name in tools})!=len(tools):
    fail('Tool comparisons must capture a distinct rendered frame for each phase.')
production_frames=[Path('build/screenshots')/f'visual-tool-commerce-pose-{phase}.png' for phase in ('a','b')]
for path in production_frames:
    if not path.exists() or path.stat().st_mtime < started:
        fail('Minecraft did not capture a fresh '+path.name)
    data=path.read_bytes()
    if data[:8]!=bytes.fromhex('89504e470d0a1a0a') or struct.unpack('>II',data[16:24])!=(1600,900):
        fail('Invalid Minecraft screenshot: '+path.name)
if production_frames[0].read_bytes()==production_frames[1].read_bytes():
    fail('Commercial arm poses must produce distinct rendered frames.')
if 'COMMERCIAL_VILLAGER_AND_STEVE_PRODUCTION_ARMS_PASSED' not in text:
    fail('Commercial arm movement did not pass on both models.')
if result.returncode and 'Gradle build daemon disappeared unexpectedly' not in text:
    fail(result.returncode)
for marker in ['SEVEN_BOWS_CLIENT_DRAW_AND_RELEASE_PASSED','SOLDIER_WOOD_STONE_ARMOR_BOTH_MODELS_CAPTURED','STEVE_TOOL_LAYER_MODEL_SWAP_PASSED','VILLAGER_SHARED_RENDERER_STATE_PASSED','WORKER_BACK_TOOL_GEOMETRY_PASSED','TOOL_TEXTURES_AND_HAND_TRANSFORMS_PASSED','FARMER_INFECTION_PREPARED_FOR_RESTART','CONVERTER_GUI_PROGRESS_PASSED','COURIER_GRAPHICAL_DEPOSIT_PASSED','STEVE_WORLD_OPACITY_50_PASSED','STEVE_WORLD_OPACITY_PERCENTAGES_PASSED','STEVE_MULTI_RESIDENT_OPACITY_SYNC_PASSED','STEVE_MULTI_RESIDENT_OPACITY_CAPTURED']:
    if marker not in text:fail('Minecraft client check missing '+marker)
for marker in ['SHORT_STUMPS_AND_REDUCED_CAKE_RENDERED','WORKER_MENU_DISTANCE_AND_SYNC_PASSED','PROFESSIONAL_GALLERY_TARGET_PASSED','EMPLOYMENT_GRAPHICAL_CONTRACT_PASSED','EMPLOYMENT_PURCHASED_LEVEL_AND_XP_PASSED','EMPLOYMENT_FIVE_LEVELS_SEQUENTIAL_PASSED','EMPLOYMENT_INVENTORY_SHARED_PASSED','EMPLOYMENT_DISMISS_GRAPHICAL_PASSED','EMPLOYMENT_FARMER_RECOVERY_DROPS_PASSED','COMMERCIAL_PENDING_NO_CHARGE_PASSED','EMPLOYMENT_REHIRE_PROGRESS_PASSED','EMPLOYMENT_RESIDENTIAL_INDICATOR_PASSED']:
    if marker not in text:fail('Employment client check missing '+marker)
for marker in ('GUI_REFINEMENT_HIRING_NO_OVERLAP', 'GUI_REFINEMENT_BUILDER_SCALE_AND_INPUT_PASSED',
               'GUI_REFINEMENT_BUILDER_REAL_SCALES_PASSED', 'GUI_REFINEMENT_GALLERY_MODELS_AND_SLIDER_PASSED'):
    if marker not in text:fail('GUI refinement check missing '+marker)
for marker in ('INDUSTRIAL_HIRING_SEVEN_PER_PAGE_AND_COMPACT_INPUT_PASSED',
               'CONTINUOUS_RESIDENT_REGISTRATION_REAL_INPUT_PASSED',
               'DISCARD_SINGLE_CLICK_CANCELLATION_AND_REPLACEMENT_PASSED',
               'RESIDENTIAL_DIMENSION_CONTROLS_PASSED',
               'FISHERMAN_CAST_MODEL_WITHOUT_STOWED_HOOK_PASSED'):
    if marker not in text:fail('New client evidence missing '+marker)
for name in ('visual-industrial-hiring-page-2.png','visual-resident-registration-button.png',
             'visual-resident-registration-continuous.png','visual-residential-dimensions-15x15x25.png',
             'visual-residential-width-rejected.png'):
    path=Path('build/screenshots')/name
    if not path.is_file() or path.stat().st_mtime < started:fail('Missing fresh PNG '+name)
for view in ('personalization','rename','skin','model'):
    path=Path('build/screenshots')/f'visual-gui-refinement-{view}.png'
    if not path.is_file() or path.stat().st_mtime<started:
        fail('GUI refinement capture missing '+view)
    data=path.read_bytes()
    if data[:8]!=bytes.fromhex('89504e470d0a1a0a') or struct.unpack('>II',data[16:24])!=(1600,900):
        fail('Invalid GUI refinement capture '+view)
scale_frames=[]
for scale in (1,2,3,0):
    path=Path('build/screenshots')/f'visual-gui-refinement-builder-scale-{scale}.png'
    if not path.is_file() or path.stat().st_mtime<started:
        fail('Builder GUI scale capture missing '+str(scale))
    data=path.read_bytes()
    if data[:8]!=bytes.fromhex('89504e470d0a1a0a') or struct.unpack('>II',data[16:24])!=(960,720):
        fail('Invalid Builder GUI scale capture '+str(scale))
    if scale!=0:
        scale_frames.append(data)
if len(set(scale_frames))!=len(scale_frames):
    fail('Different GUI scale settings must capture distinct rendered frames.')
if 'COLLECTOR_GRAPHICAL_DELIVERY_PASSED' not in text:fail('Collector graphical delivery was not validated.')
if 'FARMER_DISCARD_BINDING_GUI_PASSED' not in text:fail('Discard binding UI was not validated.')
if 'APIARY_TWO_PAGES_PASSED' not in text:fail('Apiary pages did not pass.')
for job in ('BUTCHER', 'BREEDER'):
    if f'HERD_{job}_MOUSE_BUTTONS_PASSED' not in text:
        fail('Herd control left/right click was not verified for ' + job)
if 'WOLF_BLUE_SQUARES_AND_REST_POSE_PASSED' not in text:fail('The wolf rest scene was not validated.')
if 'WOLF_GROUND_REST_ROTATION_PASSED' not in text:fail('The wolf rest scene used the bed rotation.')
if 'WOLF_VANILLA_SIT_CLOSED_EYES_AND_VANILLA_RESET_PASSED' not in text:
    fail('The Forge client did not verify the prone model and closed-eye texture.')
if 'INDUSTRY_BLUE_LIMITS_PASSED' not in text:fail('Blue work area toggle was not validated.')
for marker in ('PROFESSIONAL_XP_SHADING_AND_OPAQUE_SLEEVES_PASSED','WORKER_STOWED_TOOL_RENDERED','FARMER_HELD_HOE_RENDERED_AT_NORMAL_SCALE','FARMER_ZIGZAG_HARVEST_JUMP_DISCARD_AND_SLEEP_PASSED',
               'FARMER_VISITOR_EXIT_AND_BLOCKED_ROUTE_RECOVERY_PASSED','FARMER_THREE_DISTINCT_BEDS_PASSED',
               'FARMER_BLOCKED_BARREL_DEPARTURE_PASSED','FARMER_FLOWING_CHANNEL_EXIT_PASSED','FARMER_MIXED_SOIL_ZIGZAG_PASSED','FARMER_MANUAL_AREA_SELECTION_PASSED','FARMER_FORGE_INVENTORY_PARTIAL_PASSED',
               'FARMER_NIGHT_PURSUIT_HOME_RETURN_PASSED','FARMER_THREE_DISCARDS_AND_SHARED_FORGE_PASSED','FARMER_AUTHORIZED_ENDER_DISCARD_PASSED'):
    if marker not in text:fail('Farmer client check missing '+marker)
for job in ('FARMER','BUTCHER','SHEPHERD','FISHERMAN','BREEDER','BEEKEEPER'):
    if f'INDUSTRY_{job}_FUNCTIONAL_PASSED' not in text:fail('Industry client check missing '+job)
for job in ('BAKER','CONFECTIONER','GRILL_COOK'):
    if f'COMMERCE_{job}_CHAIN_AND_TIMER_PASSED' not in text:fail('Commercial client chain missing '+job)
for marker in ('MILITARY_RANGED_GRAPHICS_AND_AMMO_PASSED','MILITARY_GRAPHICAL_COMBAT_AND_XP_PASSED','MILITARY_GUARD_RETURN_PASSED','MILITARY_TRANSFORMATION_CHAT_PASSED','MILITARY_DEATH_CHAT_PASSED','MILITARY_GUI_SCALE_MATRIX_PASSED','MILITARY_INTEGRATED_DISCARD_AND_HEALTH_PASSED','MILITARY_FREE_FOLLOW_AND_TRANSFORM_PASSED','MILITARY_VANILLA_CURE_PASSED','MILITARY_HEAD_AND_SLEEP_ARMOR_PASSED'):
    if marker not in text:fail('Military client check missing '+marker)
for marker in ('BUILDER_PAYMENT_OPENS_BELOW_GOAL_AND_CONFIRMS_ONE_LEVEL_PASSED','BUILDER_ENGINEER_WORLD_SELECTION_AND_SAVE_PASSED','BUILDER_ENGINEER_BACK_CANCEL_ESCAPE_AND_ENTITY_FREE_NBT_PASSED','BUILDER_CAPTURE_AND_GLOBAL_STOCK_PASSED','BUILDER_PRINT_AND_POSITION_PASSED','BUILDER_PAPER_FOLLOW_AND_FIX_PASSED','BUILDER_REPLACEMENT_DIALOG_PASSED','BUILDER_FOUR_WORKERS_AND_FLIGHT_PASSED','BUILDER_STATIONARY_FOUR_DISTINCT_STANDS_PASSED','BUILDER_STATIONARY_ARM_AND_FLIGHT_PASSED','BUILDER_PARTIAL_PROJECT_SAVED'):
    if marker not in text:fail('Builder client check missing '+marker)
for scene in ("three-buttons", "selection-cleared"):
    picture=Path(f"build/screenshots/visual-builder-engineer-{scene}.png")
    if not picture.is_file() or picture.stat().st_mtime<started:fail("Fresh Engineer screen evidence missing "+scene)
if 'BUILDER_ENGINEER_FIRST_CORNER_TRACKS_CAMERA_PASSED' not in text:
    fail('The first Engineer selection corner did not stay fixed while the camera moved.')
warning=Path('build/screenshots/visual-builder-replacement-warning.png')
if not warning.is_file() or warning.stat().st_mtime<started:fail('Fresh builder replacement warning screenshot missing.')
if "BAKER_DYNAMIC_DISCARD_GUI_PASSED" not in text:fail("Bakery binding state did not update after unlink, rebind and destruction.")
for job in ('BUTCHER','SHEPHERD','FISHERMAN','BREEDER','BEEKEEPER','LUMBERJACK','COLLECTOR','MINER','SOLDIER'):
    if f'DISCARD_BUTTON_GUI_PASSED {job}' not in text:fail('Discard button did not pass for '+job)
if "BAKER_VISUAL_COMMAND_TRANSITION_PASSED" not in text:fail("Bakery quota did not follow the real day/night commands.")
if "BAKER_VISUAL_NINE_PLUS_SIX_PASSED" not in text:fail("Bakery did not finish the two-wave scenario.")
for job in ('LUMBERJACK','WOLF_TRAINER'):
    path=Path('build/screenshots')/f'visual-area-{job.lower()}.png'
    if not path.is_file() or path.stat().st_mtime<started or f'PROFESSIONAL_AREA_CLIENT_PASSED {job}' not in text:
        fail('Professional area selection and preview missing for '+job)
for system in ('residential', 'industrial', 'commercial', 'military'):
    for state in ('off', 'on'):
        scene=f'{system}-{state}'
        path=Path('build/screenshots')/f'visual-palette-{scene}.png'
        if f'RESIDENTIAL_PALETTE_RENDERED {scene}' not in text or not path.is_file() or path.stat().st_mtime<started:
            fail('Residential palette was not captured in '+scene)
print('Real Minecraft client captured all required scenes; image inspection is still required.')
if 'KRAFTCITY_LIMITS_TOGGLE_AND_REMOVAL_PASSED' not in text:
    fail('Residence limit toggle/removal check did not complete.')

# Reopen the same saved world in a fresh Minecraft JVM, without copying/resetting it.
restore_log=Path('client-restore-console.log')
restore_started=time.time()
with restore_log.open('w') as out:
    with subprocess.Popen(['xvfb-run','-a','-s','-screen 0 1920x1080x24','bash','gradlew','--no-daemon','-Pvisual_check=true','-Pvisual_restore=true','runClient'],
                          stdout=out,stderr=subprocess.STDOUT,start_new_session=True) as restored:
        try:
            # The measured restart exceeded three minutes while restoring the
            # saved bakery, construction project and night-time bed claims.
            restore_status=restored.wait(timeout=240)
        except subprocess.TimeoutExpired:
            os.killpg(restored.pid,signal.SIGTERM)
            fail('Minecraft did not complete graphical persistence within four minutes.')
for marker in ('WORKER_DOUBLE_CHEST_LIDS_AND_SOUNDS_PASSED',
               'PROFESSIONAL_BLACKLIST_CLIENT_PASSED WOLF_TRAINER',
               'PROFESSIONAL_BLACKLIST_CLIENT_PASSED SOLDIER'):
    if marker not in text:fail(f'Client evidence missing: {marker}')
restored_text=restore_log.read_text(errors='replace')
if restore_status:
    report_client_crash(restore_started)
if 'AQUARIST_LINKS_QUEUE_WORLD_RESTART_PASSED' not in restored_text:
    fail('Aquarist bonds and breeding queue did not survive the Forge restart.')
print('\n'.join(restored_text.splitlines()[-25:]))
if 'PROFESSIONAL_DISCARD_RESTART_PASSED' not in restored_text or 'BAKER_DISCARD_UNLINK_RESTART_PASSED' not in restored_text:
    fail('Professional discard links or inventories did not survive restart.')
if 'COLLECTOR_WORLD_RESTART_PASSED' not in restored_text:fail('Collector did not survive restart.')
for job in ('LUMBERJACK','WOLF_TRAINER'):
    if f'PROFESSIONAL_AREA_WORLD_RESTART_PASSED {job}' not in restored_text:
        fail('Professional area selection did not survive restart for '+job)
if 'TEN_SLOTS_WORLD_RESTART_PASSED' not in restored_text:
    fail('Ten stored output stacks did not survive a complete Minecraft process restart.')
if 'EMPLOYMENT_DISMISS_WORLD_RESTART_PASSED' not in restored_text:fail('Dismissed resident history or fee did not survive process restart.')
if 'EMPLOYMENT_WORLD_RESTART_PASSED' not in restored_text:
    fail('Employment inventory/progression did not survive process restart.')
if 'CONTINUOUS_RESIDENT_REGISTRATION_RESTART_PASSED' not in restored_text:
    fail('Continuous registrations did not survive process restart.')
if 'FENCE_PASSAGE_OPEN_WITH_OCCUPANT_BEFORE_RESTART' not in text or 'FENCE_PASSAGE_CLOSED_AFTER_WORLD_RESTART' not in restored_text:
    fail('The pending fence passage did not close after the saved occupant cleared it in a new JVM.')
if 'SHORT_STUMPS_AND_CAKE_WORLD_RESTART_PASSED' not in restored_text:
    fail('Short stumps and cake tables did not persist in the second Forge process.')
if 'FRACTIONAL_ROAST_WORLD_RESTART_PASSED' not in restored_text:
    fail('Fractional roast credit did not survive the Forge restart.')
if 'IRON_PLATES_WORLD_RESTART_PASSED' not in restored_text:
    fail('Iron plate portions or placement changed after reopening.')
if 'WORKFORCE_WORLD_RESTART_PASSED' not in restored_text:
    fail('Workforce state did not survive a complete Minecraft process restart.')
if 'FARMER_SAME_WORLD_RESTART_PASSED' not in restored_text:fail('Farmer persistence did not survive process restart.')
if 'FARMER_ARCANE_OWNER_CHANNEL_TRANSFER_PASSED' in text and 'FARMER_ARCANE_RESTART_PASSED' not in restored_text:
    fail('Arcane owner/channel did not survive reopening.')
if 'FARMER_AUTHORIZED_ENDER_RESTART_PASSED' not in restored_text:fail('The authorized Ender chest did not survive reopening.')
if 'FARMER_THREE_SLEEP_AFTER_RESTART_PASSED' not in restored_text:fail('The three saved farmers did not sleep again after reopening.')
if 'WOLF_REST_LINKS_WORLD_RESTART_PASSED' not in restored_text:fail('Four linked wolves did not survive the second JVM.')
if 'MINER_FISHERMAN_GRAPHICAL_PASSED' not in text or 'MINER_FISHERMAN_WORLD_RESTART_PASSED' not in restored_text:
    fail('Miner/Fisherman gameplay or persistence scene was incomplete.')
if 'MINER_CONTINUOUS_CUT_WITHOUT_TORCHES_PASSED' not in text or 'MINER_PENDING_LIGHTS_WORLD_RESTART_PASSED' not in restored_text:
    fail('The miner did not continue through the dark section or preserve its pending lights on restart.')
if 'MINER_BLOCK_COUNT_WORLD_RESTART_PASSED' not in restored_text:
    fail('Completed mining count did not survive restarting the world.')
if 'INDUSTRY_SIX_JOBS_WORLD_RESTART_PASSED' not in restored_text:
    fail('Six industrial jobs did not survive process restart.')
if 'APIARY_STORED_WILD_HARVEST_BLOCKED' not in text or 'APIARY_STORED_WILD_RESTART_PASSED' not in restored_text:
    fail('Apiary did not preserve the wild occupant and unharvested honey.')
for profession in ('butcher', 'breeder'):
    if f'HERD_{profession.upper()}_PAGES_PASSED' not in text:
        fail(f'{profession} animal administration pages were not exercised.')
    if f'HERD_{profession.upper()}_PAGES_WORLD_RESTART_PASSED' not in restored_text:
        fail(f'{profession} animal administration settings were not restored.')
    for page in ('workplace', 'animals', 'worker'):
        if not (Path('build/screenshots')/f'visual-herd-{profession}-{page}.png').is_file():
            fail(f'Missing {profession} {page} screenshot.')
if 'BUTCHER_HERD_WORLD_RESTART_PASSED' not in restored_text:fail('Butcher herd did not survive JVM restart.')
if 'APIARY_WORLD_RESTART_PASSED' not in restored_text:fail('Apiary bonds did not survive JVM restart.')
if 'MILITARY_WORLD_RESTART_PASSED' not in restored_text:fail('Military did not survive JVM restart.')
if 'FARMER_CURE_AFTER_JVM_RESTART_PASSED' not in restored_text:fail('Infected farmer did not retain identity and progress after JVM restart.')
for marker in ('COMMERCE_THREE_CHAINS_WORLD_RESTART_PASSED','COMMERCE_PARTIAL_RECIPE_RESUMED_ONCE_PASSED'):
    if marker not in restored_text:fail('Commercial restart missing '+marker)
for marker in ('BUILDER_WORLD_RESTART_PASSED','BUILDER_STATIONARY_STANDS_RESTORED','BUILDER_SEQUENTIAL_RESERVE_RESUPPLY_PASSED','BUILDER_RESUMED_ONCE_PASSED','BUILDER_MISSING_MATERIAL_CLIENT_PASSED',
               'BUILDER_PAUSED_VISIBLE_AND_ARCHIVED_HIDDEN_AFTER_REOPEN_PASSED','BUILDER_VERIFIED_PROGRESS_REMOVED_FROM_WORLD_PASSED'):
    if marker not in restored_text:fail('Builder restart missing '+marker)
if "BAKER_VISUAL_QUOTA_RESTART_PASSED" not in restored_text:fail("Bakery quota did not survive reopening.")
if restore_status and 'Gradle build daemon disappeared unexpectedly' not in restored_text:
    fail(restore_status)
p=Path('build/screenshots/visual-anchor-restored.png')
if not p.exists() or p.stat().st_mtime < restore_started:fail('Fresh restored anchor screenshot missing.')
print('Fresh Minecraft process verified all ten stored stacks after reopening the saved world.')

p=Path('build/screenshots/visual-builder-progress-restored.png')
if not p.exists() or p.stat().st_mtime < restore_started:fail('Fresh builder progress screenshot missing.')
data=p.read_bytes()
if data[:8]!=bytes.fromhex('89504e470d0a1a0a') or struct.unpack('>II',data[16:24])!=(1600,900):fail('Invalid restored builder screenshot.')
if 'BUILDER_PROGRESS_SCREEN_PASSED' not in restored_text:fail('Builder progress selection did not pass.')
if 'BUILDER_PAPER_RECYCLED_IN_REOPENED_CLIENT_PASSED' not in restored_text:
    fail('The reopened project did not recycle its original paper after completion.')
missing=Path('build/screenshots/visual-builder-missing.png')
if not missing.is_file() or missing.stat().st_mtime<restore_started:fail('Fresh builder material shortage screenshot missing.')
complete=Path('build/screenshots/visual-builder-complete-world.png')
if not complete.is_file() or complete.stat().st_mtime<restore_started:fail('Fresh completed builder world screenshot missing.')

# Use an independent save with a mounted Knight and a parked horse.
military_world = Path('run/saves/military-combat-visual')
if military_world.exists():
    shutil.rmtree(military_world)
for stage, flags, marker in (
    ('combat', [], 'MILITARY_NATIVE_SHIELD_SPRITES_AND_BOTH_HORSE_INTERACTIONS_PASSED'),
    ('restore', ['-Pvisual_restore=true'], 'MILITARY_MOUNTED_AND_PARKED_KNIGHTS_REOPENED_AND_RESUMED_DUTY'),
):
    military_log = Path(f'military-client-{stage}.log')
    started = time.time()
    with military_log.open('w') as out:
        status = subprocess.run(['xvfb-run', '-a', '-s', '-screen 0 1920x1080x24', 'bash', 'gradlew',
                                 '--no-daemon', '-Pvisual_check=true', '-Pmilitary_combat_poses=true', *flags, 'runClient'],
                                stdout=out, stderr=subprocess.STDOUT)
    military_output = military_log.read_text(errors='replace')
    print('\n'.join(military_output.splitlines()[-20:]))
    if status.returncode:
        report_client_crash(started)
    if status.returncode or marker not in military_output:
        fail(f'Military real-client {stage} scenario did not complete.')
    if stage == 'combat':
        shield_capture = Path('build/screenshots/military-combat-base-mounted-active-shield.png')
        if ('MILITARY_MOUNTED_ACTIVE_SHIELD_CLIENT_PASSED' not in military_output
                or not shield_capture.is_file() or shield_capture.stat().st_mtime < started):
            fail('The mounted Knight did not render an actively raised shield.')

locator_world = Path('run/saves/worker-locator-visual')
if locator_world.exists():
    shutil.rmtree(locator_world)
locator_log = Path('worker-locator-client.log')
locator_started = time.time()
with locator_log.open('w') as out:
    status = subprocess.run(['xvfb-run', '-a', '-s', '-screen 0 1920x1080x24', 'bash', 'gradlew',
                             '--no-daemon', '-Pvisual_check=true', '-Pworker_locator_visual=true', 'runClient'],
                            stdout=out, stderr=subprocess.STDOUT)
output = locator_log.read_text(errors='replace')
print('\n'.join(output.splitlines()[-20:]))
if status.returncode:
    report_client_crash(locator_started)
marker = 'WORKER_LOCATOR_ALL_PROFESSIONS_REFRESH_MOVEMENT_EXPIRY_PASSED'
capture = Path('build/screenshots/worker-locator-behind-wall.png')
if status.returncode or marker not in output or not capture.is_file() or capture.stat().st_mtime < locator_started:
    fail('Worker locators, movement or refreshed expiration were not verified in the real client.')
