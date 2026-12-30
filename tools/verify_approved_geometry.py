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
    if rel.endswith('/models/item/reinforced_door.json'):
        assert json.loads(p.read_text()) == {'parent':'minecraft:item/generated',
            'textures':{'layer0':'residenciasaldeoes:item/reinforced_door'}}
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
material_rows = (models/'emerald_architecture.mtl').read_text().splitlines()
material_textures = {}
for row in material_rows:
    if row.startswith('newmtl '):
        name = row.split()[1]
    if row.startswith('map_Kd '):
        material_textures[name] = row.split()[1].removeprefix('#')
for block in redesigned:
    variants=json.loads((assets/'blockstates'/f'{block}.json').read_text())['variants']
    assert {name: state.get('y',0) for name,state in variants.items()} == {
        'facing=north':0,'facing=east':90,'facing=south':180,'facing=west':270}
    assert all(entry['model']==f'residenciasaldeoes:block/{block}' for entry in variants.values())
    model=json.loads((models/f'{block}.json').read_text())
    assert model['loader']=='neoforge:obj' and model['model']==f'residenciasaldeoes:models/block/{block}_architecture.obj'
    assert model['shade_quads'] and not model['automatic_culling'], block
    for texture in set(model['textures'].values()):
        pixel_tile(texture.split(':',1)[1],32)

    obj=assets/model['model'].split(':',1)[1]
    vertices=[]
    gems=[]
    cut_faces=[]
    channels=[]
    used_textures=set()
    face_count=0
    material=''
    for row in obj.read_text().splitlines():
        op,*data=row.split()
        if op=='v':
            point=tuple(map(float,data))
            x,y,z=point
            assert 0<=x<=1 and 0<=z<=1 and 0<=y<=1.075, (block,point)
            if y>1:
                assert .40<=x<=.60 and .40<=z<=.60, (block,point)
            vertices.append(point)
        elif op=='usemtl':
            material,=data
            used_textures.add(material_textures[material])
        elif op=='f':
            assert len(data) in (3,4)
            face_count+=1
            points = [vertices[int(index.split('/')[0])-1] for index in data]
            if material.startswith(('gem_', 'cut_')):
                gems.extend(points)
            if material.startswith('cut_'):
                cut_faces.append(points)
            if material == 'channel_green':
                channels.append(points)
    assert used_textures == set(model['textures']) - {'particle'}, block
    assert 220<=face_count<=520, (block,face_count)
    if block == 'ancora_residencial':
        assert not cut_faces and not channels
        assert hashlib.sha256(obj.read_bytes()).hexdigest() == 'caa26e77b52f8ef80713d4b6f3eaa822a522f71090f6fd440d8a1d307b8110eb'
    else:
        up = [face for face in cut_faces if all(y > .9 for x, y, z in face)]
        front = [face for face in cut_faces if all(z < .04 for x, y, z in face)]
        assert len(up) == len(front) == 24 and len(cut_faces) == 48
        assert {y for face in up for x, y, z in face} == {.93625, .9596875, 1.003125}
        assert len({z for face in front for x, y, z in face}) == 3
        assert len(channels) == 4 and all(len(face) == 4 for face in channels)
        centers = set()
        relative_faces = set()
        for face in channels:
            dx, dy = (sum(point[axis] for point in face) / 4 for axis in (0, 1))
            centers.add((round(dx, 4), round(dy, 4)))
            relative_faces.add(tuple((round(dy-y, 4), round(x-dx, 4), z)
                                     if abs(dx-.5) > .01 else (round(x-dx, 4), round(y-dy, 4), z)
                                     for x, y, z in face))
        assert len(relative_faces) == 1
        assert centers == {(.29, .5), (.71, .5), (.5, .29), (.5, .71)}
    if block == 'ancora_residencial':
        assert len({p[1] for p in gems if p[1]>.93})>=3 and max(p[1] for p in gems)>1.05, block
    assert all(any(p[axis]<.003 for p in gems) and any(p[axis]>.997 for p in gems) for axis in (0,2)), block

    top=[p for p in gems if p[1]>.93]
    directions=((2,0,False,False),(0,2,True,False),(2,0,True,True),(0,2,False,True))
    lateral_profiles=[]
    for depth_axis,width_axis,reverse_depth,reverse_width in directions:
        profile={(round(1-p[width_axis] if reverse_width else p[width_axis],5),p[1]) for p in gems
                 if p[1]<.9 and (1-p[depth_axis] if reverse_depth else p[depth_axis])<.0625}
        lateral_profiles.append(profile)
    models_by_block[block]=(set(top),lateral_profiles)
residential_top, residential_sides=models_by_block['ancora_residencial']
converter_top, converter_sides=models_by_block['emerald_chest']
assert residential_top and converter_top and residential_top != converter_top and residential_sides[0]
assert residential_sides==[residential_sides[0]]*4
assert converter_sides[1:]==residential_sides[1:]
assert converter_sides[0] and converter_sides[0]!=residential_sides[0]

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
