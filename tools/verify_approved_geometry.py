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
aquarist={
    'blockstates/work_aquarist.json': '83c8435864e7df9bfa078f8b7a22ca172229f340d800453e4769fa87e33d8a37',
    'models/block/work_aquarist.json': 'edc3d7d16ba2a11876b65f1fd9304831d252b3452c7842f43f94b9f2ff9514cf',
    'models/item/work_aquarist.json': '772230a25cb32280a7553ebf438054d59843743252c0836478d56f585a2a8e82',
    'textures/block/aquarist_side.png': '944c4f6f40a9cd63f5ceaea9de97024543cb2ad9339186659f81ac578abc72c4',
    'textures/block/aquarist_top.png': '82beed5149c09f54f4e9e254a8ee891c187161aa627623e09969679ed2540155',
}
for path, digest in aquarist.items():
    assert hashlib.sha256((assets/path).read_bytes()).hexdigest()==digest, path

# These two models came from fdb074517403e837d43cbfe7e6a03209e58d3091.
grill_models={
    'block/work_grill_cook':'041b8c24e311c972abe283a1a5a84d5d7b79dcc734734e0111b1fc2c999d7678',
    'block/work_grill_cook_lit':'fca124ad8112fc261e95d045a01edcc358f38e9654367edd4f9db0db918429b8',
}
for model, digest in grill_models.items():
    assert hashlib.sha256((assets/f'models/{model}.json').read_bytes()).hexdigest()==digest, model

def geometry(model):
    elements=model['elements']
    assert len(elements)>=5
    for element in elements:
        assert all(0<=lower<upper<=16 for lower,upper in zip(element['from'],element['to'])), element
    return tuple(sorted((tuple(e['from']),tuple(e['to'])) for e in elements))

states=assets/'blockstates'
specs=[states/f'{name}.json' for name in ('ancora_residencial','industrial','commercial','military','builder')]
specs.extend(path for path in states.glob('work_*.json') if path.stem!='work_aquarist')
fronts=set()
shapes={geometry(json.loads((assets/'models/block/ancora_residencial_plinth.json').read_text()))}
for path in specs:
    variants=json.loads(path.read_text())['variants']
    assert {(key.split(',')[0].split('=')[-1],value.get('y',0)) for key,value in variants.items()}=={
        ('north',0),('east',90),('south',180),('west',270)
    }, path
    for model in {variant['model'].split(':')[1] for variant in variants.values()}:
        if model in grill_models:
            continue
        if model=='block/ancora_residencial':
            model='block/ancora_residencial_body'
        block_model=json.loads((assets/f'models/{model}.json').read_text())
        shape=geometry(block_model)
        assert shape not in shapes, model
        shapes.add(shape)
        textures=block_model['textures']
        for face in ('front','side','top'):
            texture=textures[face].split(':')[1]
            assert texture.startswith('block/workshops/'), (model,face)
            pixels=(assets/f'textures/{texture}.png').read_bytes()
            assert pixels[:8]==bytes.fromhex('89504e470d0a1a0a') and struct.unpack('>II',pixels[16:24])==(16,16), texture
            if face=='front':
                assert pixels not in fronts, model
                fronts.add(pixels)

print('Directional geometry, unique workshops, historical Grill Cook and unchanged Aquarist assets verified.')
