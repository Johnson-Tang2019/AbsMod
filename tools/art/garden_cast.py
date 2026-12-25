"""Bake the two original court characters using local, per-face material swatches."""
import json
from math import cos, sin, pi
from pathlib import Path
import struct
import zlib

ASSETS = Path(__file__).resolve().parents[2] / "1.21.1NeoForge/src/main/resources/assets/absmod"
SIZE = 160


def color(value, shade=0):
    return bytes(max(0, min(255, c + shade)) for c in bytes.fromhex(value))


def atlas(guard):
    inks = dict(skin='ffdfd3', ivory='fff6ef', silk='ffdbdf', wine='a63758', rose='ee7b9b',
                hair='42354f' if guard else 'f5bec9', trim='f6c279', shadow='372740', jade='78d9da',
                white='fffafa', metal='635373', plate='3c304f', mask='fff4e8', face='ffe3d4',
                bloom='e95576' if guard else 'ff99af', lamp='ffde92', edge='dbfaff', cord='763550',
                petal='ca4865' if guard else 'f5adc4', satin='7a3557' if guard else 'f9e3eb')
    dots = [bytearray(SIZE * 3) for _ in range(SIZE)]
    regions = {}
    for i, (key, base) in enumerate(inks.items()):
        left, top = i % 5 * 32, i // 5 * 32
        regions[key] = {'uv': [left, top], 'uv_size': [32, 32]}

        def mark(x, y, ink, shade=0):
            if 0 <= x < 32 and 0 <= y < 32:
                j = 3 * (x + left)
                dots[y + top][j:j+3] = color(ink, shade)

        for y in range(32):
            for x in range(32):
                d = abs(x - 15.5)
                shade = 6 - y // 5 * 2 - int(d // 6) * 3
                if key == "hair":
                    shade += ((x * 71) % 13 - 5) * 2 + (22 if 7 <= y + x % 3 <= 10 else 0) - (15 if y > 26 else 0)
                if key in ("rose", "wine", "satin", "silk", "petal"):
                    shade += (x // 3 * 19 % 13 - 6) - (13 if y > 24 else 0)
                if key in ("trim", "edge", "jade"):
                    shade += 21 if (x+y) % 24 < 8 else -12 if y > 22 else 0
                mark(x, y, base, shade)
                if key in ("silk", "satin", "petal"):
                    if y in (25, 28, 29):
                        mark(x, y, "ffcc87" if y == 25 else "c85776")
                    if y in (23, 24) and x % 8 == 3:
                        mark(x, y, "f19484")
                if key == "lamp":
                    mark(x, y, "fff1ae" if d < 10 else "f9ae60", -25 if y % 6 == 0 else 0)
                    if x in (1, 30):
                        mark(x, y, "995052")
                if key == "plate":
                    yy = (y + abs(x-16)//5) % 11
                    mark(x, y, ("241e34", "db986d", "824058", "534064", "43334f")[min(4, yy)])
                    if 4 <= yy <= 8 and x % 8 in (2, 3):
                        mark(x, y, "ed8a92")
        if key in ("satin", "petal", "lamp", "silk"):
            for cx, cy in ([(16, 16)] if key == "lamp" else [(8, 17), (24, 8), (19, 21)]):
                radius = 5 if key == "lamp" else 2
                for p in range(5):
                    a = 2*pi*p/5
                    for dx in range(-radius, radius+1):
                        for dy in range(-radius, radius+1):
                            if dx*dx + dy*dy <= radius*radius*.68:
                                mark(cx+round(radius*sin(a))+dx, cy-round(radius*cos(a))+dy,
                                     "e46375" if key in ("silk", "lamp") else "fff2ec")
                mark(cx, cy, "f8b757")
        if key == "face":
            for x in range(16):
                for u in (x, 31-x):
                    if 5 <= x <= 10:
                        mark(u, 13 + (x-5)//4, "b85b75")
                    if 3 <= x <= 12:
                        for y in range(17, 23):
                            mark(u, y, "fffafa")
                    if 5 <= x <= 10:
                        for y, ink in enumerate(["461c3d","632345","992957","bf4773","ef6991","ff9ba2","ffc7be"], 16):
                            mark(u, y, ink)
                        mark(u, 23, "c9828b")
                    if 2 <= x <= 12:
                        y = 15 + (1 if x >= 10 else 0) + (1 if x >= 12 else 0)
                        mark(u, y, "51243c")
                        mark(u, y+1,"341d32")
                    if x in (2, 3, 4):
                        mark(u,14,"51243c")
                    if x in (6, 7):
                        mark(u,17,"ffffff")
                        mark(u,18,"ffffff")
                    if 2 <= x <= 7:
                        mark(u, 24, "ffadab")
                        mark(u, 25, "ffccc0" if x%2 else "ffa7ab")
                    if x in (14, 15):
                        mark(u, 26 if x == 15 else 25, "d47781")
        if key == "mask":
            for x in range(16):
                for u in (x, 31-x):
                    if 2 <= x <= 13:
                        y = 12 + (x-2)//2
                        for step in range(4):
                            mark(u,y+step,["a52345","481f39","271d39","4a2838"][step])
                        if 5 <= x <= 10:
                            mark(u, y+2, "ffb23a")
                            mark(u, y+1, "ffed89")
                    if x <= 9:
                        for y in (20+x//2, 23+x//2):
                            mark(u,y,"b42e4c")
                            mark(u,y+1,"ee6172")
                    if 3 <= x <= 10:
                        mark(u,8+x//2,"dc4763")
                        mark(u,7+x//2,"ba284c")
                    for y in range(2, 13):
                        if abs(x-15.5)*2+abs(y-7) <= 6:
                            mark(u,y,"f5b554" if x==15 else "ba314c")
    def chunk(tag, body):
        return struct.pack(">I",len(body))+tag+body+struct.pack(">I",zlib.crc32(tag+body))
    data = b"".join(b"\0"+row for row in dots)
    png = b"\x89PNG\r\n\x1a\n"+chunk(b"IHDR",struct.pack(">IIBBBBB",SIZE,SIZE,8,2,0,0,0))
    return regions, png+chunk(b"IDAT",zlib.compress(data,9))+chunk(b"IEND",b"")


def character(guard):
    name = "trial_guard" if guard else "garden_guide"
    tiles, texture = atlas(guard)
    bones = {}

    def bone(key, pivot, parent="body"):
        bones[key] = dict(name=key, pivot=pivot, cubes=[])
        if parent:
            bones[key]["parent"] = parent

    def box(part, material, x,y,z, w,h,d, roll=0, pitch=0, yaw=0, front=None):
        cube = dict(origin=[round(a-b/2,3) for a,b in zip((x,y,z),(w,h,d))], size=[w,h,d])
        if roll or pitch or yaw:
            cube.update(pivot=[x,y,z], rotation=[pitch,yaw,roll])
        cube["uv"] = {side: tiles[front if front and side == "north" else material]
                      for side in ("north","east","south","west","up","down")}
        bones[part]["cubes"].append(cube)

    def blossom(part,x,y,z,r):
        for k in range(5):
            a = k * 2*pi/5
            box(part,"bloom",round(x+sin(a)*r,3),round(y+cos(a)*r,3),z,.99*r,1.4*r,.36,72*k)
        box(part,"trim",x,y,z-.24,.91*r,.91*r,.43,45)

    bone("body", [0,12,0],None)
    bone("head", [0,20,0])
    bone("locks", [0,24,3.1],"head")
    bone("sash", [0,13,2])
    for side in (-1,1):
        stem = "left" if side > 0 else "right"
        x = side * 1.76
        leg = stem+"_leg"
        bone(leg,[x,12,0],None)
        box(leg,"shadow" if guard else "ivory",x,7.4,0,3.1,9,3.1)
        box(leg,"metal" if guard else "wine",x,1.8,-.48,3.26,2.8,4.25)
        box(leg,"shadow",x,.36,-.5,3.36,.72,4.4)
        box(leg,"trim",x,2.55,-2.62,1.08,.94,.25,45)
        box(leg,"plate" if guard else "rose",x,4.2,0,3.36,3 if guard else .8,3.42)
        arm=stem+"_arm"
        a=side*(5 if guard else 4.24)
        bone(arm,[a,18.9,0])
        box(arm,"shadow" if guard else "silk",a,15.9,0,3,7.7,3.3)
        box(arm,"metal" if guard else "skin",a,11.3,-.25,2.49,2.63,2.65)
        if guard:
            for k in range(3):
                box(arm,"plate",a+side*(.41+k*.38),19.65-k*1.19,0,4.3,1.52,5.2,side*-13)
            box(arm,"trim",a+side*.9,19.45,-2.7,1.01,1.01,.46,45)
            box(arm,"wine",a,13.5,0,3.46,3.4,3.67)
            box(arm,"trim",a,12.2,0,3.5,.53,3.8)
        else:
            box(arm,"silk",a,16.7,0,3.48,5.6,4.17)
            box(arm,"petal",a,12.9,.48,4.4,4.8,5.44)
            box(arm,"ivory",a,10.72,.35,4.5,.47,5.55)
            box(arm,"satin",a,10.9,2.3,4.3,6.5,2.38,side*-4,9)
            blossom(arm,a,13.6,-2.3,.64)
        box("body","plate" if guard else "petal",side*3.5,9.9,0,2.32,5.9,5.24,-side*15)
        box("sash","wine" if guard else "rose",side*1.5,8.26,3.37,1.7,9.76,.59,-side*10,12)
        box("sash","trim",side*2.3,3.74,4.42,1.74,.55,.64,-side*10,12)
    box("body","shadow" if guard else "skin",0,20,0,3.48,2.75,3.56)
    box("body","plate" if guard else "ivory",0,16.67,0,7.22 if guard else 6,6.5,4.45)
    for s in (-1,1):
        box("body","trim" if guard else "rose",s*1.43,17.63,-2.39,1.15,5.49,.41,s*35)
        box("body","ivory",s*1.16,17.71,-2.58,.46,4.6,.14,s*35)
    box("body","wine",0,13.84,0,7.36,2.61,5)
    box("body","trim",0,13.8,0,7.48,.49,5.1)
    box("body","trim",0,13.85,-2.7,1.99,1.99,.47,45)
    box("body","jade",0,13.85,-3,1.28,1.28,.42,45)
    box("body","satin",0,10,0,6.8,5.2,5.16)
    if guard:
        box("body","plate",0,10.1,-2.78,4.2,5.47,.68,0,-6)
        box("body","wine",0,19.8,0,8.45,2.35,6.25,-5)
        box("body","rose",0,19.21,-3.19,7.3,.54,.38,7)
        box("head","hair",0,24.35,.52,7.58,7.82,6.8)
        box("head","mask",0,24.51,-2.75,7.24,6.83,1.93,front="mask")
        box("head","ivory",0,21.63,-3.4,3.52,1.49,1.36)
        box("head","shadow",0,22.08,-4.1,1.15,.63,.56)
        box("head","metal",0,28.47,.7,8.16,1.64,7.3)
        box("head","trim",0,28.15,-3.21,6.97,.56,.65)
        for s in (-1,1):
            # A swept triangular ear with an inset vermilion inner rim.
            for i in range(5):
                x = s * (3 + i * .32)
                y = 27.75 + i * .82
                box("head","ivory",x,y,-2.47,round(3.42-i*.67,2),1.05,1.23,s*8)
                if i < 4:
                    box("head","bloom",x,y,-3.13,round(2.13-i*.56,2),.92,.33,s*8)
            box("head","plate",s*4,23.98,.4,1.42,5.8,5.88,s*-6)
            box("head","trim",s*4.12,25.76,-2.66,1.37,1.37,.54,45)
            box("head","wine",s*4.25,22.6,-2.86,.46,4.25,.44)
            box("head","trim",s*4.25,20.6,-2.89,.74,.78,.59)
        blossom("head",0,28.33,-3.94,.81)
        box("locks","wine",0,27.5,4.6,3.5,2.83,2.84)
        box("locks","hair",0,25.56,6.65,3.53,7.88,3.23,0,32)
        box("locks","hair",0,19.45,8.98,2.98,6.46,2.38,0,11)
        box("locks","rose",0,18.27,9.13,3.02,.68,2.46,0,11)
        bone("crest",[0,20,2])
        for s in (-1,1):
            # At the second trial the warden takes up a pair of long pennants.
            box("crest","petal",s*5.87,20.7,3.96,2.04,9.25,.66,s*51,17)
            box("crest","trim",s*9.27,23.41,2.97,2.14,.55,.75,s*51,17)
            box("crest","jade",s*8.9,22.95,2.57,.87,.87,.49,45)
            box("crest","rose",s*9.54,21.1,2.99,.4,4.31,.4)
            box("crest","trim",s*9.54,18.93,2.99,.76,.81,.75,45)
            blossom("crest",s*6.63,19.31,-2.96,.77)
        bone("sword",[-5,11.48,0],"right_arm")
        box("sword","cord",-5,11.47,0,1,1.03,6.9)
        box("sword","trim",-5,11.47,3.6,1.25,1.28,.85)
        box("sword","trim",-5,11.47,-3.42,3.22,3.27,.69,45)
        box("sword","wine",-5,11.47,-3.83,2.39,2.39,.39,45)
        for i in range(4):
            z=-5.99-3.95*i
            y=11.46+.10*i*i
            for k,ink in enumerate(("edge","metal","rose")):
                box("sword",ink,-5,y+k*.51,z,.45,.56,4.14,0,-i*3.16)
        box("sword","edge",-5,12.77,-19.53,.42,.75,2.34,0,-15)
    else:
        box("body","satin",0,7.68,0,8.73,6,6)
        box("body","petal",0,5.16,.05,10.17,3.21,6.85)
        box("body","ivory",0,3.34,.1,10.21,.61,6.94)
        for s in (-1,1):
            box("body","silk",s*3.16,8.47,-3.11,2.14,8.74,.74,-s*16,-7)
            box("body","rose",s*3.9,6.82,0,2.96,7.51,6.23,-s*12)
            box("body","petal",s*1.83,14.6,3.22,3.67,2.78,1.6,s*25)
            box("body","trim",s*2.71,11.41,-3.14,.29,2.77,.35)
            box("body","jade",s*2.71,9.91,-3.3,.81,.81,.51,45)
        box("head","skin",0,23.69,-.42,7.7,7.02,6.35,front="face")
        box("head","hair",0,27.14,0,8.68,1.91,7.53)
        box("head","hair",0,28.05,.51,7.54,1.08,6.21)
        box("head","hair",0,24.71,2.74,8.46,5.33,2.67)
        box("locks","hair",0,19.47,3.57,7.68,10.69,2.45,0,7)
        for s in (-1,1):
            box("head","hair",s*3.86,24.8,-.57,1.42,6.43,5.82)
            box("head","hair",s*3.69,26.06,-3.49,1.22,3.87,1.59,s*15)
            box("head","hair",s*3.66,21.22,-3.36,1.25,7.3,1.31,-s*4)
            box("head","rose",s*3.87,18.84,-3.43,1.44,.74,1.34)
            box("head","hair",s*3.98,16.93,-3.36,.92,3.18,1.06,-s*9)
            box("head","hair",s*3.46,27.44,1.65,3.81,3.78,3.56,s*24)
            box("head","wine",s*3.82,27.92,.41,3.08,.69,2.96,s*26)
            box("locks","hair",s*2.56,14.54,4.71,3.13,7.5,1.98,-s*6,8)
            box("locks","rose",s*2.79,12.68,5.1,3.12,.69,2.22)
            box("head","trim",s*4.71,23.6,-2.73,.32,4.5,.41)
            box("head","jade",s*4.71,21.23,-2.73,.95,.99,.76,45)
            blossom("head",s*4.39,25.79,-3.48,1.03)
        for i,(x,y,w,h,roll) in enumerate([(-2.83,26.09,2.11,3.55,18),(-1.2,26.18,1.74,3.28,22),
                                           (.29,25.99,1.82,3.98,-11),(1.96,26.25,1.91,3.28,-25),(3.03,26.36,1.37,2.97,-29)]):
            box("head","hair",x,y,-3.89-i*.031,w,h,1.08,roll)
        box("head","trim",3.31,28.84,1.34,6.66,.27,.33,18)
        blossom("head",6.11,29.77,1.18,.71)
        box("body","rose",0,19.39,-2.35,4.12,.54,.39)
        box("body","trim",0,18.68,-2.46,.26,1.37,.4)
        box("body","jade",0,18.09,-2.58,.65,.72,.44,45)
        blossom("body",0,16.14,-2.91,.64)
        bone("light",[-5.29,11,-1.23],"right_arm")
        box("light","trim",-5.29,10.27,-1.23,.38,2.54,.38)
        box("light","lamp",-5.29,7.18,-1.23,3.28,4.04,3.28)
        for y in (5.06,9.3):
            box("light","cord",-5.29,y,-1.23,3.84,.61,3.84)
            box("light","trim",-5.29,y+.14,-1.23,3.89,.21,3.89)
        box("light","trim",-5.29,4.1,-1.23,.76,1.45,.76)
        box("light","rose",-5.29,2.65,-1.23,.82,2,.82)
    description = dict(identifier="geometry.absmod."+name,texture_width=SIZE,texture_height=SIZE,
                       visible_bounds_width=4,visible_bounds_height=3,visible_bounds_offset=[0,1.2,0])
    data = {"format_version":"1.12.0","minecraft:geometry":[dict(description=description,bones=list(bones.values()))]}
    geometry = ASSETS / "models/entity" / (name+".geo.json")
    png = ASSETS / "textures/entity" / (name+".png")
    geometry.parent.mkdir(exist_ok=True,parents=True)
    png.parent.mkdir(exist_ok=True,parents=True)
    geometry.write_text(json.dumps(data,separators=(",",":")).replace('},{"origin"', '},\n{"origin"')+"\n", encoding="utf8", newline="\n")
    png.write_bytes(texture)
    print(name, len(bones), sum(len(part['cubes']) for part in bones.values()))


if __name__ == "__main__":
    character(False)
    character(True)
