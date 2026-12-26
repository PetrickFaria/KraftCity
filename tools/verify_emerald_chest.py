from pathlib import Path
import json
import struct
root=Path('src/main');java=root/'java/br/com/residenciasaldeoes';resources=root/'resources'
main=(java/'ResidenciasDosAldeoes.java').read_text();block=(java/'block/EmeraldChestBlock.java').read_text();be=(java/'block/EmeraldChestBlockEntity.java').read_text();anchor=(java/'block/ResidentialAnchorBlockEntity.java').read_text();events=(java/'VillagerResidenceEvents.java').read_text();renderer=(java/'client/EmeraldChestRenderer.java').read_text()
assert 'BLOCKS.register("emerald_chest", () -> new EmeraldChestBlock(br.com.kraftcity.core.RegistryKeys.key(BLOCKS, "emerald_chest")))' in main
assert 'ITEMS.register("emerald_chest"' in main and 'BLOCK_ENTITIES.register("emerald_chest"' in main
assert 'extends ChestBlock' in block and 'ChestType.SINGLE' in block
assert 'extends ChestBlockEntity' in be and 'ResidenciasDosAldeoes.EMERALD_FRAGMENT.get()' in be
assert 'ItemStack.isSameItemSameComponents' in be and 'stack.shrink(moved)' in be and 'Capabilities.Item.BLOCK' in main
assert 'VanillaContainerWrapper.of(chest)' in main and '&& stack.is(ResidenciasDosAldeoes.EMERALD_FRAGMENT.get())' in be
assert 'return LazyOptional.empty()' not in be
assert 'if (!stack.isEmpty() && !canPlaceItem(slot, stack)) return;' in be
assert 'takeAvailableFragments(int maxFragments)' in anchor and 'remaining>0' in anchor and 'restoreFragments(' in anchor
assert 'pending_emerald_collections' in (java/'data/ResidenceData.java').read_text()
assert 'villager.getNavigation().moveTo' in events and 'insertFragments(stack)' in events
assert 'super.render(' not in renderer and 'implements BlockEntityRenderer' in renderer
assert 'EMERALD_CHEST_BODY' in renderer and 'collector.submitBlock(pose,state.body,state.lightCoords,OverlayTexture.NO_OVERLAY,0)' in renderer
model=json.loads((resources/'assets/residenciasaldeoes/models/item/emerald_chest.json').read_text())
assert model['loader']=='neoforge:composite'
assert model['textures']['particle']=='residenciasaldeoes:block/emerald_panel'
assert set(model['children'])=={'body_body','body_side_crystals','body_side_trim',
    'lid_panel','lid_top_crystal','lid_top_trim','lid_clasp'}
assert model['display']['gui']['scale']==[0.7,0.7,0.7]
body_model=json.loads((resources/'assets/residenciasaldeoes/models/block/emerald_chest_body.json').read_text())
anchor_model=json.loads((resources/'assets/residenciasaldeoes/models/block/ancora_residencial_body.json').read_text())
assert all(body_model['textures'][k].replace('chest_finish_','')==v for k,v in anchor_model['textures'].items() if k not in ('particle','front','side','top'))
assert body_model['textures']['particle']=='residenciasaldeoes:block/chest_finish_emerald_panel'
assert body_model['textures']['side']=='residenciasaldeoes:block/chest_finish_emerald_panel'
for face in ('front','side','top'):
    assert anchor_model['textures'][face]==f'residenciasaldeoes:block/workshops/ancora_residencial_{face}'
assert anchor_model['textures']['particle']==anchor_model['textures']['side']
assert not any(e['from'][0]<8<e['to'][0] and e['from'][2]<8<e['to'][2] and e['from'][1]<8<e['to'][1] for e in body_model['elements']), 'The chest cavity must be geometrically empty'
assert any(e['faces'].get('north',{}).get('texture')=='#frontwood' for e in body_model['elements'])
assert body_model['elements'][0]['to'][1]==3.5
assert max(e['to'][1] for e in body_model['elements'])<=13
assert 'entity.getOpenNess(partial)' in renderer
assert 'collector.submitBlock(pose,state.lid,state.lightCoords,OverlayTexture.NO_OVERLAY,0)' in renderer
menu=(java/'menu/EmeraldChestMenu.java').read_text()
assert 'boolean mayPlace(ItemStack stack)' in menu and 'i<27' in menu
assert body_model['textures']['side']!=anchor_model['textures']['side']
assert body_model['textures']['wood'].replace('chest_finish_','')==anchor_model['textures']['wood']
assert body_model['textures']['corner'].replace('chest_finish_','')==anchor_model['textures']['corner']
states=json.loads((resources/'assets/residenciasaldeoes/blockstates/emerald_chest.json').read_text())['variants'];assert len(states)==24
for name in ('emerald_chest.png','emerald_chest_left.png','emerald_chest_right.png'):
 data=(resources/f'assets/residenciasaldeoes/textures/entity/chest/{name}').read_bytes()
 assert data[:8]==bytes.fromhex('89504e470d0a1a0a') and struct.unpack('>II',data[16:24])==(64,64)
for name in ('emerald_chest_front.png','emerald_chest_side.png','emerald_chest_top.png','emerald_chest_bottom.png','emerald_gem_front.png','emerald_gem_side.png','emerald_gem_top.png'):
 assert (resources/f'assets/residenciasaldeoes/textures/item/{name}').exists()
assert 'pending' in be.lower() or 'canPlaceItem' in be
assert 'emerald_chest_body' in main
parts = json.loads((resources/'assets/residenciasaldeoes/blockstates/emerald_chest_body.json').read_text())['multipart']
for lid, prefix in (('false', 'body_'), ('true', 'lid_')):
    assert {part['apply']['model'] for part in parts if part['when']['lid'] == lid} == {
        child['parent'] for name, child in model['children'].items() if name.startswith(prefix)}
print('Emerald chest fragment filter and anchor-matched block/item model checks passed; runtime rendering still requires Minecraft.')
