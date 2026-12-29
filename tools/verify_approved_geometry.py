from pathlib import Path
import hashlib
import json
import struct
root=Path('src/main/resources');expected=json.loads(Path('tools/approved_geometry_1_0_46.json').read_text())
redesigned = {'ancora_residencial', 'emerald_chest'}
for rel,entry in expected.items():
    p=root/rel
    if p.stem in redesigned and '/models/item/' not in rel:
        # The current models are intentionally different. Check their new geometry below.
        continue
    if rel == 'assets/residenciasaldeoes/blockstates/emerald_chest_body.json':
        parts = []
        layouts = {'false': 'emerald_chest_model', 'true': 'emerald_chest_lid_model'}
        if p.stem == 'ancora_residencial':
            layouts = {None: p.stem}
        for facing, rotation in {'north': 0, 'east': 90, 'south': 180, 'west': 270}.items():
            for lid, model in layouts.items():
                when = {'facing': facing}
                if lid is not None:
                    when['lid'] = lid
                component = json.loads((p.parent.parent/'models/block'/f'{model}.json').read_text())
                for part in component['children'].values():
                    apply = {'model': part['parent']}
                    if rotation:
                        apply['y'] = rotation
                    parts.append({'when': when, 'apply': apply})
        actual = json.loads(p.read_text())
        assert sorted(map(repr, actual['multipart'])) == sorted(map(repr, parts)), rel
        continue
    if 'json' in entry:
        data=json.loads(p.read_text());data.pop('textures',None)
        if data.get('loader') in ('neoforge:composite', 'neoforge:obj'):
            data['loader'] = data['loader'].replace('neoforge:', 'forge:', 1)
        if rel.endswith('/models/item/emerald_chest.json'):
            assert data == {'parent':'residenciasaldeoes:block/emerald_chest', 'display':entry['json']['display']}, rel
            continue
        for child in data.get('children',{}).values():
            if 'parent' in child:child['parent']=child['parent'].replace('emerald_chest_finished_emerald_top_','emerald_top_')
        assert data==entry['json'],rel
    else:assert hashlib.sha256(p.read_bytes()).hexdigest()==entry['sha256'],rel
for name in ['emerald_top_crystal','emerald_top_trim']:
    a=json.loads((root/'assets/residenciasaldeoes/models/block'/('emerald_chest_finished_'+name+'.json')).read_text());a.pop('textures',None)
    b=json.loads((root/'assets/residenciasaldeoes/models/block'/(name+'.json')).read_text());b.pop('textures',None)
    assert a==b,name

assets=root/'assets/residenciasaldeoes'
models=assets/'models/block'
textures=assets/'textures'

def pixel_tile(texture, size):
    pixels=(textures/f'{texture}.png').read_bytes()
    assert pixels[:8]==bytes.fromhex('89504e470d0a1a0a') and struct.unpack('>II',pixels[16:24])==(size,size), texture
    return pixels

models_by_block = {}
for block in redesigned:
    variants=json.loads((assets/'blockstates'/f'{block}.json').read_text())['variants']
    assert {name: state.get('y',0) for name,state in variants.items()} == {
        'facing=north':0,'facing=east':90,'facing=south':180,'facing=west':270}
    assert all(entry['model']==f'residenciasaldeoes:block/{block}' for entry in variants.values())
    model=json.loads((models/f'{block}.json').read_text())
    models_by_block[block]=model['elements']
    assert len(model['elements']) >= 20
    gems=[element for element in model['elements'] if element['faces']['up']['texture']=='#gem']
    assert any(piece['from'][1]>=16 and piece['to'][1]>17 for piece in gems)
    assert any(piece['from'][2]<1 and piece['to'][1]<13 for piece in gems)
    for texture in model['textures'].values():
        pixel_tile(texture.split(':',1)[1],16)
    for element in model['elements']:
        assert all(-1 <= lo < hi <= 21 for lo,hi in zip(element['from'],element['to'])), element
        assert all(face['texture'][1:] in model['textures'] for face in element['faces'].values()), element
assert models_by_block['ancora_residencial']!=models_by_block['emerald_chest']

categories={
    'industrial': ('farmer','lumberjack','beekeeper','collector','butcher','shepherd','breeder','wolf_trainer',
                   'fisherman','miner','aquarist'),
    'commercial': ('baker','confectioner','grill_cook','grill_cook_lit'),
    'military': ('soldier',),
    'builder': ('builder',),
}
assert set(path.stem for path in (assets/'blockstates').glob('work_*.json')) == {
    f'work_{role}' for roles in categories.values() for role in roles if not role.endswith('_lit')
}
shell=json.loads((models/'workstation_shell.json').read_text())
assert shell['parent']=='minecraft:block/cube' and 'elements' not in shell
assert shell['textures']=={'particle':'#side','north':'#side','east':'#side','south':'#side',
                           'west':'#side','down':'#base','up':'#top'}

sides=set()
tops=set()
for category,roles in categories.items():
    side=f'block/workshops/{category}_carved_side'
    base=f'block/workshops/{category}_carved_base'
    pixels=pixel_tile(side,64)
    pixel_tile(base,64)
    assert pixels not in sides, category
    sides.add(pixels)
    expected_models={category,*(f'work_{role}' for role in roles)}
    for name in expected_models:
        state_file=assets/'blockstates'/f'{name}.json'
        if name.endswith('_lit'):
            state_file=assets/'blockstates'/f'{name.removesuffix("_lit")}.json'
        variants=json.loads(state_file.read_text())['variants']
        rotations={(key.split(',')[0].split('=')[-1], variant.get('y',0))
                   for key,variant in variants.items() if variant['model']==f'residenciasaldeoes:block/{name}'}
        expected_rotations={('',0)} if name=='work_aquarist' else {('north',0),('east',90),('south',180),('west',270)}
        assert rotations==expected_rotations, state_file
        model=json.loads((models/f'{name}.json').read_text())

        if name=='work_grill_cook':
            assert model=={'parent':'minecraft:block/orientable','textures':{
                'front':'minecraft:block/smoker_front','side':'minecraft:block/smoker_side',
                'top':'minecraft:block/smoker_top'}}
            continue
        if name=='work_grill_cook_lit':
            assert model=={'parent':'residenciasaldeoes:block/work_grill_cook',
                           'textures':{'front':'minecraft:block/smoker_front_on'}}
            continue
        assert model['parent']=='residenciasaldeoes:block/workstation_shell' and 'elements' not in model, name
        expected_top=f'block/workshops/{name}_top'
        if name=='work_aquarist':
            assert model['textures']=={'side':'residenciasaldeoes:block/workshops/industrial_side',
                                       'top':f'residenciasaldeoes:{expected_top}',
                                       'base':'residenciasaldeoes:block/workshops/material_slate'}, name
            protected={'industrial_side':'9208f1830a44899a93c5fd71c02fdac03d6c49208b854f9934af870c06510734','work_aquarist_top':'83fd9a1f9904b06b2ee6c76a9b09e821bdd86b7ceff1164724cd6660a3c941cc','material_slate':'2d382587f53c2911118bf7216edd0991bae26960095395a86dda205e6eec5ddc'}
            for asset,digest in protected.items():
                assert hashlib.sha256(pixel_tile(f'block/workshops/{asset}',16)).hexdigest()==digest, asset
            continue
        assert model['textures']=={'side':f'residenciasaldeoes:{side}','top':f'residenciasaldeoes:{expected_top}',
                                   'base':f'residenciasaldeoes:{base}'},name
        pixels=pixel_tile(expected_top,64)
        assert pixels not in tops, name
        tops.add(pixels)

print('Residential and converter geometry, cubical workplace family, category palettes, distinct tops and rotations verified.')
