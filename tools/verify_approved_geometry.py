from pathlib import Path
import hashlib
import json
import struct
root=Path('src/main/resources');expected=json.loads(Path('tools/approved_geometry_1_0_46.json').read_text())
for rel,entry in expected.items():
    p=root/rel
    if 'json' in entry:
        data=json.loads(p.read_text());data.pop('textures',None)
        if rel.endswith('/models/block/ancora_residencial.json'):
            assert data['children'].pop('plinth') == {'parent':'residenciasaldeoes:block/ancora_residencial_plinth'}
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

def pixel_tile(texture):
    pixels=(textures/f'{texture}.png').read_bytes()
    assert pixels[:8]==bytes.fromhex('89504e470d0a1a0a') and struct.unpack('>II',pixels[16:24])==(16,16), texture
    return pixels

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
    side=f'block/workshops/{category}_side'
    pixels=pixel_tile(side)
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
        assert model['parent']=='residenciasaldeoes:block/workstation_shell' and 'elements' not in model, name
        expected_top=f'block/workshops/{name}_top'
        assert model['textures']=={'side':f'residenciasaldeoes:{side}','top':f'residenciasaldeoes:{expected_top}',
                                   'base':'residenciasaldeoes:block/workshops/material_slate'}, name
        pixels=pixel_tile(expected_top)
        assert pixels not in tops, name
        tops.add(pixels)

print('Preserved residential and storage geometry, cubical workplace family, category palettes, distinct tops and rotations verified.')
