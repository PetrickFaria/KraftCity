"""Generate the two emerald-and-gold block meshes and their 64 px texture tiles.

Coordinates are in block pixels. The final OBJ uses Minecraft's one-block unit.
Run with Pillow installed to reproduce the checked-in resources.
"""
import json
from math import sqrt
from pathlib import Path
from random import Random

from PIL import Image, ImageDraw


ASSETS = Path(__file__).resolve().parents[1] / 'src/main/resources/assets/residenciasaldeoes'
MATERIALS = {
    'enamel': ((3, 38, 27), (5, 88, 54), (25, 151, 86)),
    'gold': ((112, 55, 12), (226, 147, 34), (255, 199, 82)),
    'gold_light': ((171, 100, 20), (246, 178, 60), (255, 223, 139)),
    'gold_edge': ((77, 36, 11), (142, 75, 15), (223, 143, 39)),
    'bronze': ((49, 25, 13), (118, 65, 26), (167, 100, 38)),
    'gem_light': ((4, 161, 95), (26, 236, 150), (180, 255, 218)),
    'gem_mid': ((4, 120, 70), (7, 190, 113), (66, 244, 164)),
    'gem_dark': ((1, 64, 36), (4, 131, 68), (23, 189, 112)),
    'gem_deep': ((1, 35, 22), (4, 91, 52), (10, 144, 82)),
}
FACE_COORDINATES = {
    'north': lambda u, v, d: (16 - u, v, d),
    'east': lambda u, v, d: (16 - d, v, 16 - u),
    'south': lambda u, v, d: (u, v, 16 - d),
    'west': lambda u, v, d: (d, v, u),
    'up': lambda u, v, d: (u, 16 - d, 16 - v),
    'down': lambda u, v, d: (u, d, v),
}
SIDES = ('north', 'east', 'south', 'west')
# Use only baked crystal light. The block and its block entity emit no light.
CRYSTAL_AMBIENT = {'gem_light': .99, 'gem_mid': .89, 'gem_dark': .76, 'gem_deep': .60}


def texture(material, colors, seed):
    dark, mid, bright = colors
    random = Random(seed)
    tile = Image.new('RGB', (64, 64), mid)
    draw = ImageDraw.Draw(tile)
    for y in range(0, 64, 4):
        for x in range(0, 64, 4):
            if material == 'enamel':
                sheen = .17 - .28 * ((x - 27)**2 + (y - 23)**2) / 1150
                variation = random.choice((-.14, -.05, 0, .04, .10))
            elif material.startswith('gem'):
                sheen = .30 - .55 * (x * .38 + y * .62) / 63
                variation = random.choice((-.14, -.07, 0, .04, .12, .22))
            else:
                # Broad polished bands and a dark lower edge that read at item scale.
                sheen = (.25 if y < 14 else .09 if y < 44 else -.13)
                variation = random.choice((-.11, -.07, 0, .04, .09))
            mix = max(-.8, min(.8, sheen + variation))
            stop = bright if mix >= 0 else dark
            color = tuple(round(a + (b - a) * abs(mix)) for a, b in zip(mid, stop))
            draw.rectangle((x, y, x + 3, y + 3), fill=color)
    if material == 'enamel':
        draw.line((1, 1, 62, 1), fill=(17, 114, 66), width=2)
        draw.line((3, 3, 60, 3), fill=(10, 95, 57))
        draw.line((1, 3, 1, 60), fill=(9, 87, 55))
        draw.line((62, 3, 62, 60), fill=(4, 58, 38))
        draw.line((1, 62, 62, 62), fill=(3, 45, 29), width=2)
    elif material == 'gem_light':
        draw.polygon([(10, 15), (31, 15), (25, 19), (14, 20), (10, 24)], fill=(124, 253, 189))
        draw.rectangle((12, 16, 21, 17), fill=(212, 255, 225))
    elif material == 'gem_mid':
        draw.polygon([(8, 11), (33, 11), (24, 15), (13, 16), (8, 20)], fill=(26, 215, 140))
        draw.line((11, 12, 25, 12), fill=(46, 230, 157))
    elif material in ('gold', 'gold_light'):
        draw.line((1, 3, 62, 3), fill=bright, width=2)
        draw.line((6, 5, 58, 5), fill=tuple(round((a+b)/2) for a,b in zip(mid,bright)))
        draw.line((3, 60, 60, 60), fill=tuple(round((a+b)/2) for a,b in zip(mid,dark)))
        draw.line((1, 61, 62, 61), fill=dark)
    return tile


class Mesh:
    def __init__(self):
        self.vertices = {}
        self.uvs = {}
        self.normals = {}
        self.faces = []

    def face(self, points, material, uv=None):
        if uv is None:
            uv = [(0, 0), (1, 0), (1, 1), (0, 1)] if len(points) == 4 else [(0, 0), (1, 0), (.5, 1)]
        origin, first, second = points[:3]
        a = tuple(q - p for p, q in zip(origin, first))
        b = tuple(q - p for p, q in zip(origin, second))
        normal = (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])
        length = sqrt(sum(v * v for v in normal))
        assert length > 0, points
        unit = tuple(round(v / length, 6) for v in normal)
        ni = self.normals.setdefault(unit, len(self.normals) + 1)
        refs = []
        for xyz, pair in zip(points, uv, strict=True):
            key = tuple(round(v / 16, 7) for v in xyz)
            vi = self.vertices.setdefault(key, len(self.vertices) + 1)
            ti = self.uvs.setdefault(tuple(round(v, 6) for v in pair), len(self.uvs) + 1)
            refs.append(f'{vi}/{ti}/{ni}')
        self.faces.append((material, 'f ' + ' '.join(refs)))

    def save(self, file):
        lines = ['mtllib emerald_architecture.mtl', f'o {file.stem}']
        for prefix, values in [('v', self.vertices), ('vt', self.uvs), ('vn', self.normals)]:
            lines.extend(prefix + ' ' + ' '.join(map(str, row)) for row in values)
        # Material sorting avoids an OBJ group for every alternating bevel colour.
        for material in MATERIALS:
            lines.append('usemtl ' + material)
            lines.extend(face for key, face in self.faces if key == material)
        file.write_text('\n'.join(lines) + '\n')


def quad_box(mesh, lo, hi, top, side, bottom):
    x, y, z = lo
    X, Y, Z = hi
    mesh.face([(x, y, z), (x, y, Z), (X, y, Z), (X, y, z)][::-1], bottom)
    mesh.face([(x, Y, Z), (X, Y, Z), (X, Y, z), (x, Y, z)], top)
    mesh.face([(X, y, z), (x, y, z), (x, Y, z), (X, Y, z)], side)
    mesh.face([(x, y, Z), (X, y, Z), (X, Y, Z), (x, Y, Z)], side)
    mesh.face([(x, y, z), (x, y, Z), (x, Y, Z), (x, Y, z)], side)
    mesh.face([(X, y, Z), (X, y, z), (X, Y, z), (X, Y, Z)], side)


def square(u, v, span):
    return [(u - span, v - span), (u + span, v - span), (u + span, v + span), (u - span, v + span)]


def diamond(u, v, span):
    return [(u, v - span), (u + span, v), (u, v + span), (u - span, v)]


def flat(mesh, frame, outline, depth, material, center=None):
    at = FACE_COORDINATES[frame]
    if len(outline) == 4:
        mesh.face([at(u, v, depth) for u, v in outline], material)
        return
    u0 = min(u for u, _ in outline)
    v0 = min(v for _, v in outline)
    sx = max(u for u, _ in outline) - u0
    sy = max(v for _, v in outline) - v0
    for p, q in zip(outline, outline[1:] + outline[:1]):
        tri = [p, q, center]
        mesh.face([at(u, v, depth) for u, v in tri], material,
                  [((u - u0) / sx, (v - v0) / sy) for u, v in tri])


def ring(mesh, frame, outer, depth, inner, inner_depth, materials):
    at = FACE_COORDINATES[frame]
    for i, (p, q) in enumerate(zip(outer, inner, strict=True)):
        n = (i + 1) % len(outer)
        mesh.face([at(*p, depth), at(*outer[n], depth), at(*inner[n], inner_depth),
                   at(*q, inner_depth)], materials[i % len(materials)])


def bezel(mesh, frame, contour, depths):
    outer, lip, inner, lining = contour
    back, rim, foot = depths
    ring(mesh, frame, outer, back, lip, rim, ('gold_edge', 'gold', 'gold_light', 'gold'))
    ring(mesh, frame, lip, rim, inner, rim, ('gold', 'gold_light', 'gold_light', 'gold'))
    ring(mesh, frame, inner, rim, lining, foot, ('gold_edge', 'bronze'))
    flat(mesh, frame, lining, foot, 'bronze')


def crown(mesh, frame, base, depth, table, table_depth, face_colors, table_color):
    ring(mesh, frame, base, depth, table, table_depth, face_colors)
    if len(table) > 4:
        center = tuple(sum(axis) / len(table) for axis in zip(*table))
        flat(mesh, frame, table, table_depth, table_color, center)
    else:
        at = FACE_COORDINATES[frame]
        points = [at(u, v, table_depth) for u, v in table]
        mesh.face([points[0], points[1], points[2]], table_color, [(0, 0), (1, 0), (1, 1)])
        mesh.face([points[0], points[2], points[3]], 'gem_light', [(0, 0), (1, 1), (0, 1)])


def block_frame(mesh):
    # Enamel is recessed behind the brace and the gold trim.
    quad_box(mesh, (.75, .30, .75), (15.25, 14.55, 15.25), 'enamel', 'enamel', 'enamel')
    for x in (.13, 13.22):
        for y in (.12, 13.27):
            for z in (.13, 13.22):
                quad_box(mesh, (x, y, z), (x + 2.65, y + 2.61, z + 2.65), 'gold_light', 'gold', 'gold_edge')
    for x in (.41, 13.81):
        for z in (.41, 13.81):
            quad_box(mesh, (x, 2.73, z), (x + 1.78, 13.27, z + 1.78), 'gold_light', 'gold', 'gold_edge')
    for y in (.40, 13.77):
        for edge in (.33, 13.85):
            quad_box(mesh, (2.78, y, edge), (13.22, y + 1.8, edge + 1.82), 'gold_light', 'gold', 'gold_edge')
            quad_box(mesh, (edge, y, 2.78), (edge + 1.82, y + 1.8, 13.22), 'gold_light', 'gold', 'gold_edge')
    for frame in FACE_COORDINATES:
        plane = .13 if frame in SIDES else .12
        for u in (1.455, 14.545):
            for v in (1.425, 14.575) if frame in SIDES else (1.455, 14.545):
                edge, face = square(u, v, .53), square(u, v, .34)
                ring(mesh, frame, edge, plane + .025, face, .015, ('gold_edge', 'gold_light', 'gold_light', 'gold_edge'))
                flat(mesh, frame, face, .015, 'gold')


def side_gem(mesh, frame):
    bezel(mesh, frame, [diamond(8, 8, r) for r in (4.85, 4.62, 3.99, 3.67)], (.78, .24, .65))
    crown(mesh, frame, diamond(8, 8, 3.43), .64, diamond(7.82, 8.20, 1.61), .025,
          ('gem_dark', 'gem_mid', 'gem_light', 'gem_deep'), 'gem_mid')


def top_gem(mesh):
    bezel(mesh, 'up', [square(8, 8, r) for r in (4.51, 4.30, 3.56, 3.23)], (1.47, .73, 1.04))
    ring(mesh, 'up', square(8, 8, 3.14), 1.025, square(8, 8, 2.88), .91,
         ('gem_dark', 'gem_mid', 'gem_light', 'gem_deep'))
    crown(mesh, 'up', square(8, 8, 2.88), .91, square(7.94, 8.06, .20), -1.15,
          ('gem_dark', 'gem_mid', 'gem_light', 'gem_mid'), 'gem_mid')


def rectangle(u, v, half_width, half_height):
    return [(u-half_width,v-half_height),(u+half_width,v-half_height),
            (u+half_width,v+half_height),(u-half_width,v+half_height)]


def converter_panel(mesh):
    frame = 'north'
    center = (8, 8)
    outer = [(4.55,2.93),(11.45,2.93),(13.00,4.48),(13.00,11.52),
             (11.45,13.07),(4.55,13.07),(3.00,11.52),(3.00,4.48)]
    middle = [(8 + (u-8)*.91, 8 + (v-8)*.91) for u,v in outer]
    inside = [(8 + (u-8)*.79, 8 + (v-8)*.79) for u,v in outer]
    ring(mesh, frame, outer, .78, middle, .30, ('gold_edge','gold','gold_light','gold'))
    ring(mesh, frame, middle, .30, inside, .48, ('gold_light','gold','gold_edge','gold'))
    flat(mesh, frame, inside, .48, 'bronze', center)

    # A narrow feed opening connects to the refinery's gem through two etched channels.
    inlet = [rectangle(8, 11.35, w, h) for w,h in ((2.80,.67),(2.60,.52),(2.23,.26),(2.10,.20))]
    bezel(mesh, frame, inlet, (.49,.21,.43))
    flat(mesh, frame, rectangle(8,11.35,1.94,.16), .415, 'gem_deep')
    for x in (4.95,11.05):
        flat(mesh, frame, rectangle(x,8.10,.23,1.99), .455, 'gold_edge')
        flat(mesh, frame, rectangle(x,8.10,.105,1.89), .423, 'gem_mid')

    bezel(mesh, frame, [diamond(8,8,r) for r in (2.86,2.67,2.36,2.17)], (.49,.19,.40))
    crown(mesh, frame, diamond(8,8,2.12), .39, diamond(7.86,8.10,.82), .01,
          ('gem_dark','gem_mid','gem_light','gem_deep'),'gem_mid')

    outlet = [rectangle(8, 4.58, w, h) for w,h in ((2.31,.60),(2.14,.46),(1.86,.25),(1.66,.18))]
    bezel(mesh, frame, outlet, (.49,.20,.42))
    flat(mesh, frame, rectangle(8,4.58,1.57,.11), .40, 'gem_dark')


def write_assets():
    textures = ASSETS / 'textures/block/emerald_architecture'
    textures.mkdir(exist_ok=True)
    for seed, (material, colors) in enumerate(MATERIALS.items()):
        texture(material, colors, seed).save(textures / f'{material}.png')
    models = ASSETS / 'models/block'
    materials = []
    for name in MATERIALS:
        ambient = CRYSTAL_AMBIENT.get(name, 0)
        materials.append(f'newmtl {name}\nKa {ambient} {ambient} {ambient}\nKd 1 1 1\nmap_Kd #{name}\n')
    (models / 'emerald_architecture.mtl').write_text('\n'.join(materials))
    for block, converter in [('ancora_residencial', False), ('emerald_chest', True)]:
        mesh = Mesh()
        block_frame(mesh)
        top_gem(mesh)
        for frame in SIDES:
            if converter and frame == 'north':
                converter_panel(mesh)
            else:
                side_gem(mesh, frame)
        mesh.save(models / f'{block}_architecture.obj')
        model = {
            'parent': 'minecraft:block/block',
            'loader': 'neoforge:obj',
            'model': f'residenciasaldeoes:models/block/{block}_architecture.obj',
            'flip_v': False, 'automatic_culling': False, 'shade_quads': True, 'ambientocclusion': False,
            'textures': {
                'particle': 'residenciasaldeoes:block/emerald_architecture/enamel',
                **{name: f'residenciasaldeoes:block/emerald_architecture/{name}' for name in MATERIALS},
            },
        }
        (models / f'{block}.json').write_text(json.dumps(model, indent=2) + '\n')


if __name__ == '__main__':
    write_assets()
