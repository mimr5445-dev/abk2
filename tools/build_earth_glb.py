#!/usr/bin/env python3
"""Build assets/models/earth.glb — a self-contained glTF 2.0 binary:

  * "earth" node: UV-textured sphere (real NASA Blue Marble map)
  * "sat1..sat3" nodes: satellites (metallic body + solar panels)

Used by the app at runtime (downloaded from the internet as one GLB file).
Run: python3 tools/build_earth_glb.py [texture.jpg] [out.glb]
"""
import json
import math
import struct
import sys
import os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
TEX_PATH = sys.argv[1] if len(sys.argv) > 1 else os.path.join(ROOT, "assets/models/earth-texture.jpg")
OUT_PATH = sys.argv[2] if len(sys.argv) > 2 else os.path.join(ROOT, "assets/models/earth.glb")


def build_sphere(stacks=48, sectors=96):
    """UV sphere, radius 1. glTF UVs: v=0 = top of image (north pole)."""
    pos, nor, uv, idx = [], [], [], []
    for i in range(stacks + 1):
        phi = math.pi * i / stacks            # 0 = north pole
        y = math.cos(phi)
        r = math.sin(phi)
        for j in range(sectors + 1):
            theta = 2.0 * math.pi * j / sectors
            x = r * math.cos(theta)
            z = r * math.sin(theta)
            pos.extend((x, y, z))
            nor.extend((x, y, z))
            uv.extend((j / sectors, i / stacks))
    for i in range(stacks):
        for j in range(sectors):
            a = i * (sectors + 1) + j
            b = a + sectors + 1
            idx.extend((a, b, a + 1, b, b + 1, a + 1))
    return pos, nor, uv, idx


def build_box(cx, cy, cz, sx, sy, sz):
    """Axis-aligned box with per-face normals. Returns pos,nor,uv,idx lists."""
    hx, hy, hz = sx / 2.0, sy / 2.0, sz / 2.0
    faces = [
        ((1, 0, 0), (1, -1, -1), (1, 1, -1), (1, 1, 1), (1, -1, 1)),
        ((-1, 0, 0), (-1, -1, 1), (-1, 1, 1), (-1, 1, -1), (-1, -1, -1)),
        ((0, 1, 0), (-1, 1, -1), (-1, 1, 1), (1, 1, 1), (1, 1, -1)),
        ((0, -1, 0), (-1, -1, 1), (-1, -1, -1), (1, -1, -1), (1, -1, 1)),
        ((0, 0, 1), (-1, -1, 1), (1, -1, 1), (1, 1, 1), (-1, 1, 1)),
        ((0, 0, -1), (1, -1, -1), (-1, -1, -1), (-1, 1, -1), (1, 1, -1)),
    ]
    pos, nor, uv, idx = [], [], [], []
    for n, v0, v1, v2, v3 in faces:
        base = len(pos) // 3
        for v in (v0, v1, v2, v3):
            pos.extend((cx + v[0] * hx, cy + v[1] * hy, cz + v[2] * hz))
            nor.extend(n)
        uv.extend((0, 0, 1, 0, 1, 1, 0, 1))
        idx.extend((base, base + 1, base + 2, base, base + 2, base + 3))
    return pos, nor, uv, idx


def build_satellite():
    """One satellite = metal body + 2 solar panels (2 primitives)."""
    body = build_box(0, 0, 0, 0.055, 0.05, 0.05)
    p1 = build_box(0.105, 0, 0, 0.15, 0.008, 0.055)
    p2 = build_box(-0.105, 0, 0, 0.15, 0.008, 0.055)
    # merge panels
    panels = [[], [], [], []]
    for part in (p1, p2):
        base = len(panels[0]) // 3
        panels[0].extend(part[0]); panels[1].extend(part[1]); panels[2].extend(part[2])
        panels[3].extend([i + base for i in part[3]])
    return [body, tuple(panels)]


class Bin:
    def __init__(self):
        self.data = bytearray()
        self.views = []
        self.accessors = []

    def add_view(self, blob, target=None):
        while len(self.data) % 4:
            self.data.append(0)
        off = len(self.data)
        self.data.extend(blob)
        view = {"buffer": 0, "byteOffset": off, "byteLength": len(blob)}
        if target:
            view["target"] = target
        self.views.append(view)
        return len(self.views) - 1

    def add_accessor(self, view, comp_type, count, acc_type, minmax=None):
        acc = {"bufferView": view, "componentType": comp_type, "count": count, "type": acc_type}
        if minmax:
            acc["min"] = minmax[0]
            acc["max"] = minmax[1]
        self.accessors.append(acc)
        return len(self.accessors) - 1

    def add_geometry(self, pos, nor, uv, idx):
        pos_b = struct.pack("<%df" % len(pos), *pos)
        nor_b = struct.pack("<%df" % len(nor), *nor)
        uv_b = struct.pack("<%df" % len(uv), *uv)
        idx_b = struct.pack("<%dH" % len(idx), *idx)
        mins = [min(pos[0::3]), min(pos[1::3]), min(pos[2::3])]
        maxs = [max(pos[0::3]), max(pos[1::3]), max(pos[2::3])]
        a_pos = self.add_accessor(self.add_view(pos_b, 34962), 5126, len(pos) // 3, "VEC3", (mins, maxs))
        a_nor = self.add_accessor(self.add_view(nor_b, 34962), 5126, len(nor) // 3, "VEC3")
        a_uv = self.add_accessor(self.add_view(uv_b, 34962), 5126, len(uv) // 2, "VEC2")
        a_idx = self.add_accessor(self.add_view(idx_b, 34963), 5123, len(idx), "SCALAR")
        return {"attributes": {"POSITION": a_pos, "NORMAL": a_nor, "TEXCOORD_0": a_uv}, "indices": a_idx}


def main():
    with open(TEX_PATH, "rb") as f:
        tex = f.read()

    b = Bin()
    earth = build_sphere()
    earth_prim = b.add_geometry(*earth)
    earth_prim["material"] = 0

    sat_prims = []  # [body_prim, panels_prim] per satellite
    for _ in range(3):
        body, panels = build_satellite()
        bp = b.add_geometry(*body); bp["material"] = 1
        pp = b.add_geometry(*panels); pp["material"] = 2
        sat_prims.append([bp, pp])

    tex_view = b.add_view(tex)
    image_index = 0

    meshes = [{"name": "earthMesh", "primitives": [earth_prim]}]
    for i, sp in enumerate(sat_prims):
        meshes.append({"name": "satMesh%d" % (i + 1), "primitives": sp})

    nodes = [{"name": "earth", "mesh": 0}]
    for i in range(3):
        nodes.append({"name": "sat%d" % (i + 1), "mesh": i + 1})

    gltf = {
        "asset": {"version": "2.0", "generator": "abk2-earth-builder"},
        "scene": 0,
        "scenes": [{"nodes": [0, 1, 2, 3]}],
        "nodes": nodes,
        "meshes": meshes,
        "materials": [
            {"name": "earth",
             "pbrMetallicRoughness": {"baseColorTexture": {"index": 0}, "metallicFactor": 0.0, "roughnessFactor": 1.0}},
            {"name": "satBody",
             "pbrMetallicRoughness": {"baseColorFactor": [0.82, 0.84, 0.88, 1.0], "metallicFactor": 0.25, "roughnessFactor": 0.55}},
            {"name": "solarPanel",
             "pbrMetallicRoughness": {"baseColorFactor": [0.10, 0.22, 0.60, 1.0], "metallicFactor": 0.10, "roughnessFactor": 0.35}},
        ],
        "textures": [{"sampler": 0, "source": image_index}],
        "samplers": [{"magFilter": 9729, "minFilter": 9987, "wrapS": 10497, "wrapT": 10497}],
        "images": [{"bufferView": tex_view, "mimeType": "image/jpeg"}],
        "accessors": b.accessors,
        "bufferViews": b.views,
        "buffers": [{"byteLength": len(b.data)}],
    }

    json_bytes = json.dumps(gltf, separators=(",", ":")).encode("utf-8")
    while len(json_bytes) % 4:
        json_bytes += b" "
    bin_bytes = bytes(b.data)
    while len(bin_bytes) % 4:
        bin_bytes += b"\x00"

    total = 12 + 8 + len(json_bytes) + 8 + len(bin_bytes)
    with open(OUT_PATH, "wb") as f:
        f.write(b"glTF")
        f.write(struct.pack("<II", 2, total))
        f.write(struct.pack("<I", len(json_bytes)) + b"JSON" + json_bytes)
        f.write(struct.pack("<I", len(bin_bytes)) + b"BIN\x00" + bin_bytes)

    print("wrote %s: %d bytes (json %d, bin %d)" % (OUT_PATH, total, len(json_bytes), len(bin_bytes)))


if __name__ == "__main__":
    main()
