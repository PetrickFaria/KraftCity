#!/usr/bin/env python3
"""Paint KraftCity uniforms on the VillagerModel 64×64 atlas."""
from pathlib import Path

from PIL import Image, ImageColor, ImageDraw

OUT = Path(__file__).resolve().parents[1] / "src/main/resources/assets/residenciasaldeoes/skins"

# Coat, accent, leather, tailoring, chest badge, headwear.
UNIFORMS = {
    "farmer":       ("536b38", "d4ac58", "684b32", "overalls", ("..x", ".xx", "xx.", "x.."), "straw"),
    "lumberjack":   ("8a4038", "d48161", "513a2e", "plaid",    ("xxx", ".x.", ".x.", ".x."), "beard"),
    "miner":        ("414d5c", "ffc85b", "423b33", "overalls", ("xxx", "x.x", "xxx", ".x."), "lamp"),
    "baker":        ("9b7754", "f4e1c7", "604633", "apron",    (".xx.", "xxx.", "xxx.", "xx.."), "cap"),
    "confectioner": ("805269", "f1c6ce", "683a50", "apron",    ("x.x", "xxx", ".x.", ".x."), "cap"),
    "grill_cook":   ("543639", "dc995b", "3e302e", "apron",    (".x.", "xx.", "xxx", ".x."), "band"),
    "butcher":      ("6b4e45", "dddad0", "453432", "apron",    ("xxx", "xxx", "..x", "..x"), "band"),
    "breeder":      ("705c44", "a4ae69", "4e4135", "overalls", ("x.x", "xxx", "x.x", ".x."), "felt"),
    "shepherd":     ("737a87", "ded1ac", "554835", "cape",     ("xxx", "x.x", "xxx", ".x."), "felt"),
    "aquarist":     ("205b64", "62c4ad", "284650", "overalls", (".x.", "x.x", "x.x", ".x."), "goggles"),
    "fisherman":    ("3e637a", "e2b98a", "473f35", "vest",     (".x.", "..x", "x.x", ".xx"), "straw"),
    "beekeeper":    ("ba955a", "edd499", "695334", "coverall", (".x.", "xxx", "xxx", ".x."), "veil"),
    "collector":    ("55634d", "c99d67", "5a412e", "satchel",  ("xxx", "x.x", "xxx", "xxx"), "band"),
    "wolf_trainer": ("75624b", "c8b493", "483a33", "vest",     ("x.x", ".x.", "xxx", "xxx"), "band"),
    "builder":      ("406067", "e3a54a", "564939", "overalls", ("xxx", "x.x", "x.x", "xxx"), "hardhat"),
    "warrior":      ("713f42", "c4a995", "3d3235", "mail",     ("xxx", "xxx", "xxx", ".x."), "helm"),
    "archer":       ("455641", "adbb84", "503b31", "sash",     ("x..", "xx.", "x.x", "x.."), "hood"),
    "knight":       ("3a5266", "d5bb77", "423836", "tabard",   (".x.", "xxx", ".x.", "xxx"), "helm"),
}


def rgb(value):
    return ImageColor.getrgb("#" + value)


def shade(color, amount):
    return tuple(max(0, min(255, channel + amount)) for channel in color)


def box_faces(u, v, width, height, depth):
    """Texture rectangles for the six faces in ModelPart.Cube."""
    return {
        "top": (u + depth, v, width, depth),
        "bottom": (u + depth + width, v, width, depth),
        "left": (u, v + depth, depth, height),
        "front": (u + depth, v + depth, width, height),
        "right": (u + depth + width, v + depth, depth, height),
        "back": (u + 2 * depth + width, v + depth, width, height),
    }


def rect(draw, x, y, width, height, color):
    draw.rectangle((x, y, x + width - 1, y + height - 1), fill=color)


def stamp(draw, x, y, lines, palette):
    for dy, line in enumerate(lines):
        for dx, pixel in enumerate(line):
            if pixel in palette:
                draw.point((x + dx, y + dy), palette[pixel])


def cloth(draw, faces, color):
    for index, (x, y, w, h) in enumerate(faces.values()):
        primary = shade(color, (12, -17, -8, 4, -3, -12)[index])
        rect(draw, x, y, w, h, primary)
        for row in range(1, h):
            column = (row * 5 + index * 3) % w
            draw.point((x + column, y + row), shade(primary, 9 if row % 3 else -8))
        if h > 5:
            rect(draw, x, y + h - 1, w, 1, shade(primary, -13))


def paint(spec):
    coat, trim, leather = map(rgb, spec[:3])
    cut, badge, hat = spec[3:]
    skin, skin_light, skin_dark = rgb("ae7958"), rgb("c38d66"), rgb("87563e")
    image = Image.new("RGBA", (64, 64))
    d = ImageDraw.Draw(image)
    head = box_faces(0, 0, 8, 10, 8)
    cloth(d, head, skin)
    cloth(d, box_faces(24, 0, 2, 4, 2), skin)
    stamp(d, 8, 8, (
        "sSSSSSSs", "sSSSSSSs", "sSSSSSSs", "sSSSSSSs", "sSSSSSSs",
        "bBbbbbBb", "sWgSSgWs", "sSSSSSSs", "ssSsSsSs", "ssssssss",
    ), {"s": skin_dark, "S": skin_light, "b": rgb("684737"), "B": rgb("422f27"),
        "W": rgb("ebe2c8"), "g": rgb("46643c")})
    if hat == "beard":
        stamp(d, 8, 14, ("b......b", "bb....bb", "bbbbbbbb", ".bbbbbb."),
              {"b": shade(leather, -9)})
    if hat in ("straw", "cap", "felt", "hardhat", "lamp", "hood", "helm", "veil"):
        crown = trim if hat not in ("hood", "helm", "felt") else coat
        for face, (x, y, w, h) in box_faces(32, 0, 8, 10, 8).items():
            if face == "bottom":
                continue
            rows = h if face == "top" else (3 if face == "front" else 6)
            cloth(d, {face: (x, y, w, rows)}, crown)
            if face != "top":
                rect(d, x, y + rows - 1, w, 1, shade(leather, 12))
        if hat in ("straw", "felt", "hardhat", "veil"):
            cloth(d, box_faces(30, 47, 16, 1, 16), shade(crown, -10))
        if hat == "lamp":
            stamp(d, 42, 8, ("xxxx", "x@@x", "xxxx"), {"x": leather, "@": rgb("fff5b2")})
        if hat == "veil":
            stamp(d, 40, 11, (".x.x.x..", "x.x.x.x.", ".x.x.x..", "x.x.x.x.",
                                   ".x.x.x..", "x.x.x.x.", ".x.x.x.."),
                  {"x": (*shade(leather, -12), 160)})
        if hat == "helm":
            rect(d, 40, 11, 1, 6, shade(coat, -12))
            rect(d, 47, 11, 1, 6, shade(coat, -12))
    if hat in ("band", "goggles"):
        for face in ("left", "right", "back"):
            x, y, w, _ = head[face]
            rect(d, x, y + 2, w, 2, trim)
        stroke = ("xxxxxxxx", "x......x") if hat == "band" else ("xxx..xxx", "x@xxxx@x")
        stamp(d, 8, 10, stroke, {"x": leather, "@": rgb("a1e4dc")})

    cloth(d, box_faces(16, 20, 8, 12, 6), coat)
    legs = box_faces(0, 22, 4, 12, 4)
    cloth(d, legs, shade(coat, -17))
    for x, y, w, h in list(legs.values())[1:]:
        rect(d, x, y + h - (1 if h == 4 else 4), w, 1, shade(leather, 13))
        rect(d, x, y + h - (1 if h == 4 else 3), w, 1 if h == 4 else 3, leather)

    for origin, width, height in (((44, 22), 4, 12), ((40, 38), 8, 4)):
        faces = box_faces(*origin, width, height, 4)
        cloth(d, faces, coat)
        if width == 4:
            for face, (x, y, w, h) in faces.items():
                if face in ("top", "bottom"):
                    if face == "bottom":
                        rect(d, x, y, w, h, skin_dark)
                    continue
                rect(d, x, y + 6, w, 1, trim)
                rect(d, x, y + 7, w, 5, skin)
                d.point((x + 1, y + 10), skin_light)
        else:
            for x, y, _, h in faces.values():
                rect(d, x, y, 2, h, skin)
                rect(d, x + 2, y, 1, h, shade(trim, -8))

    jacket = box_faces(0, 38, 8, 20, 6)
    cloth(d, jacket, coat)
    for face in ("front", "back", "left", "right"):
        x, y, w, _ = jacket[face]
        rect(d, x, y + 18, w, 1, shade(trim, -30))
        rect(d, x, y + 19, w, 1, shade(coat, -25))
        if cut == "plaid":
            for row in (1, 6, 11, 16):
                rect(d, x, y + row, w, 1, shade(trim, -18))
            for column in range(1, w, 4):
                rect(d, x + column, y, 1, 18, shade(coat, -24))
                for row in (1, 6, 11, 16):
                    d.point((x + column, y + row), trim)
        if cut in ("mail", "coverall"):
            for row in range(2, 16, 2):
                for column in range(row % 3, w, 3):
                    d.point((x + column, y + row), shade(coat, 19))
        if cut in ("overalls", "cape", "vest", "tabard", "satchel", "mail"):
            rect(d, x, y + 11, w, 2, leather)
    x, y, _, _ = jacket["front"]
    if cut == "apron":
        rect(d, x + 2, y + 1, 4, 5, shade(trim, -10))
        rect(d, x + 1, y + 5, 6, 12, trim)
        rect(d, x + 1, y + 16, 6, 1, shade(trim, -23))
        rect(d, x + 4, y + 11, 2, 3, shade(trim, -24))
    elif cut in ("overalls", "vest"):
        rect(d, x + 1, y, 1, 10, trim)
        rect(d, x + 6, y, 1, 10, trim)
        rect(d, x + 1, y + 10, 6, 1, shade(trim, -30))
    elif cut in ("tabard", "cape"):
        rect(d, x + 2, y + 2, 4, 15, shade(trim, -19))
        rect(d, x + 2, y + 16, 4, 1, trim)
    elif cut in ("sash", "satchel"):
        for step in range(8):
            rect(d, x + step, y + 2 + step, 1, 2, leather)
        rect(d, x + 5, y + 9, 3, 4, shade(leather, 12))
    stamp(d, x + 2, y + 6, badge, {"x": shade(leather, -12) if cut in ("apron", "tabard", "cape") else trim})
    back_x, back_y, _, _ = jacket["back"]
    if cut in ("cape", "tabard", "mail"):
        rect(d, back_x + 1, back_y + 2, 6, 15, shade(coat, -21))
    if cut in ("overalls", "vest"):
        for i in range(5):
            d.point((back_x + 1 + i, back_y + i), trim)
            d.point((back_x + 6 - i, back_y + i), trim)
    stamp(d, back_x + 2, back_y + 6, badge, {"x": shade(trim, -11)})
    return image


if __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    for profession, uniform in UNIFORMS.items():
        paint(uniform).save(OUT / f"professional_{profession}.png", optimize=True)
