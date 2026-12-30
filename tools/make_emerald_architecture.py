"""Generate the two emerald-and-gold block meshes and their 32 px texture tiles.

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
    'channel_green': ((4, 104, 52), (15, 220, 108), (89, 250, 146)),
}
CUT_TEXTURES = {'cut_light': 'gem_light', 'cut_mid': 'gem_mid', 'cut_dark': 'gem_dark'}
MATERIAL_TEXTURES = {**{name: name for name in MATERIALS}, **CUT_TEXTURES}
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
CRYSTAL_AMBIENT = {'gem_light': .99, 'gem_mid': .89, 'gem_dark': .76, 'gem_deep': .60,
                   'cut_light': .80, 'cut_mid': .68, 'cut_dark': .48, 'channel_green': .46}


def texture(material, colors, seed):
    dark, mid, bright = colors
    random = Random(seed)
    tile = Image.new('RGB', (32, 32), mid)
    draw = ImageDraw.Draw(tile)
    for y in range(0, 32, 2):
        for x in range(0, 32, 2):
            if material == 'enamel':
                sheen = .17 - .28 * ((x - 14)**2 + (y - 11)**2) / 288
                variation = random.choice((-.12, -.05, 0, .04, .09))
            elif material.startswith('gem') or material == 'channel_green':
                sheen = .30 - .55 * (x * .38 + y * .62) / 31
                variation = random.choice((-.12, -.06, 0, .04, .10, .19))
            else:
                # Two broad gold bands and a dark lower edge survive the inventory scale.
                sheen = .25 if y < 7 else .09 if y < 22 else -.13
                variation = random.choice((-.10, -.06, 0, .04, .08))
            mix = max(-.8, min(.8, sheen + variation))
            stop = bright if mix >= 0 else dark
            color = tuple(round(a + (b - a) * abs(mix)) for a, b in zip(mid, stop))
            draw.rectangle((x, y, x + 1, y + 1), fill=color)
    if material == 'enamel':
        draw.line((0, 0, 31, 0), fill=(17, 114, 66))
        draw.line((1, 1, 30, 1), fill=(10, 95, 57))
        draw.line((0, 1, 0, 30), fill=(9, 87, 55))
        draw.line((31, 1, 31, 30), fill=(4, 58, 38))
        draw.line((0, 31, 31, 31), fill=(3, 45, 29))
    elif material == 'gem_light':
        draw.polygon([(5, 7), (15, 7), (12, 9), (7, 10), (5, 12)], fill=(124, 253, 189))
        draw.line((6, 8, 10, 8), fill=(212, 255, 225))
    elif material == 'gem_mid':
        draw.polygon([(4, 5), (16, 5), (12, 7), (6, 8), (4, 10)], fill=(26, 215, 140))
        draw.line((5, 6, 12, 6), fill=(46, 230, 157))
    elif material in ('gold', 'gold_light'):
        draw.line((0, 1, 31, 1), fill=bright)
        draw.line((3, 2, 29, 2), fill=tuple(round((a+b)/2) for a,b in zip(mid,bright)))
        draw.line((1, 30, 30, 30), fill=tuple(round((a+b)/2) for a,b in zip(mid,dark)))
        draw.line((0, 31, 31, 31), fill=dark)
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
        for material in MATERIAL_TEXTURES:
            faces = [face for key, face in self.faces if key == material]
            if faces:
                lines.append('usemtl ' + material)
                lines.extend(faces)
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
    if center is None:
        center = tuple(sum(axis) / len(outline) for axis in zip(*outline))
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


def clipped_rectangle(u, v, half_width, half_height):
    x, y = half_width, half_height
    cut_x, cut_y = x * .37, y * .27
    return [(u-x+cut_x,v-y),(u+x-cut_x,v-y),(u+x,v-y+cut_y),(u+x,v+y-cut_y),
            (u+x-cut_x,v+y),(u-x+cut_x,v+y),(u-x,v+y-cut_y),(u-x,v-y+cut_y)]


def emerald_cut(mesh, frame, width, height, base_depth, shoulder_depth, table_depth):
    base = clipped_rectangle(8, 8, width, height)
    shoulder = clipped_rectangle(8, 8, width * .93, height * .94)
    table = clipped_rectangle(8, 8, width * .57, height * .52)
    facets = ('cut_dark', 'cut_dark', 'cut_mid', 'cut_light',
              'cut_light', 'cut_light', 'cut_mid', 'cut_dark')
    ring(mesh, frame, base, base_depth, shoulder, shoulder_depth, facets)
    crown(mesh, frame, shoulder, shoulder_depth, table, table_depth, facets, 'cut_mid')


def converter_top(mesh):
    # The square gold frame is the same as on the residential block.
    bezel(mesh, 'up', [square(8, 8, r) for r in (4.51, 4.30, 3.56, 3.23)], (1.47, .73, 1.04))
    emerald_cut(mesh, 'up', 2.67, 3.03, 1.02, .645, -.05)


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

    bezel(mesh, frame, [clipped_rectangle(8, 8, w, h) for w, h in
                        ((2.18, 2.60), (2.05, 2.46), (1.83, 2.23), (1.69, 2.08))],
          (.49, .19, .44))
    emerald_cut(mesh, frame, 1.65, 2.04, .43, .26, .012)

    # Rotate one insert design to frame the central stone on all four sides.
    for u, v, vertical in ((8, 4.64, False), (8, 11.36, False), (4.64, 8, True), (11.36, 8, True)):
        def insert(w, h):
            points = rectangle(0, 0, w, h)
            return [(u-y, v+x) if vertical else (u+x, v+y) for x, y in points]

        outline = [insert(w, h) for w, h in ((1.17, .39), (1.10, .32), (.98, .21), (.92, .16))]
        bezel(mesh, frame, outline, (.49, .22, .34))
        flat(mesh, frame, insert(.91, .145), .32, 'channel_green')


def write_assets():
    textures = ASSETS / 'textures/block/emerald_architecture'
    textures.mkdir(exist_ok=True)
    for seed, (material, colors) in enumerate(MATERIALS.items()):
        texture(material, colors, seed).save(textures / f'{material}.png')
    models = ASSETS / 'models/block'
    materials = []
    for name, texture_name in MATERIAL_TEXTURES.items():
        ambient = CRYSTAL_AMBIENT.get(name, 0)
        materials.append(f'newmtl {name}\nKa {ambient} {ambient} {ambient}\nKd 1 1 1\nmap_Kd #{texture_name}\n')
    (models / 'emerald_architecture.mtl').write_text('\n'.join(materials))
    for block, converter in [('ancora_residencial', False), ('emerald_chest', True)]:
        mesh = Mesh()
        block_frame(mesh)
        (converter_top if converter else top_gem)(mesh)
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
                **{name: f'residenciasaldeoes:block/emerald_architecture/{name}' for name in MATERIALS
                   if converter or name != 'channel_green'},
            },
        }
        (models / f'{block}.json').write_text(json.dumps(model, indent=2) + '\n')


if __name__ == '__main__':
    write_assets()
