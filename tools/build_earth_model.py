#!/usr/bin/env python3
"""Build assets/models/earth.glb — a REAL multi-layer earth model (glTF 2.0):

  * "earth"       : UV sphere + NASA Blue Marble surface (4K, land detail
                    merged from an 8K satellite map) + emissive night lights
                    (NASA Black Marble) -> dynamic day/night city lights
  * "clouds"      : slightly larger shell, real NASA cloud-fraction data
                    reprojected Mollweide -> equirectangular, alpha blended
  * "atmosphere"  : translucent blue halo shell
  * "sat1..sat3"  : satellites (metal body + solar panels)

Textures are real NASA data (public domain). Run:
  .venv-jdk/bin/python tools/build_earth_model.py
"""
import json
import math
import os
import struct
import sys

import numpy as np
from PIL import Image, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
IMG = os.path.join(ROOT, "image-search")
OUT = os.path.join(ROOT, "assets/models/earth.glb")

W, H = 4096, 2048          # surface size
TW, TH = 2048, 1024        # night / clouds size


def load(p):
    return Image.open(os.path.join(IMG, p)).convert("RGB")


def build_surface():
    """8K land detail + blue-marble oceans (the 8K map has black oceans)."""
    hi = np.asarray(load("earth-diffuse-texture-map-jpg-equirectan-4.jpg").resize((W, H), Image.LANCZOS), np.float32) / 255.0
    bm = np.asarray(load("blue-marble-world-map-2048x1024-equirect-3.png").resize((W, H), Image.LANCZOS), np.float32) / 255.0
    lum = hi.mean(axis=2)
    # soft ocean mask from the dark 8K oceans
    m = np.clip((0.085 - lum) / 0.055, 0.0, 1.0)[..., None]
    out = hi * (1.0 - m) + bm * m
    im = Image.fromarray((np.clip(out, 0, 1) * 255).astype(np.uint8))
    im.save("/tmp/surface-preview.jpg", quality=80)
    return im


def build_night():
    """NASA Black Marble night lights; erase the four '2023' watermarks."""
    im = load("earth-night-lights-texture-map-equirecta-2.png").resize((TW, TH), Image.LANCZOS)
    a = np.asarray(im, np.uint8).copy()
    for fx0, fx1 in ((0.163, 0.227), (0.432, 0.502), (0.682, 0.752), (0.932, 1.0)):
        x0, x1 = int(fx0 * TW), int(fx1 * TW)
        y0, y1 = int(0.468 * TH), int(0.538 * TH)
        a[y0:y1, x0:x1] = 0  # ocean-level black (invisible against dark sea)
    out = Image.fromarray(a)
    out.save("/tmp/night-preview.jpg", quality=85)
    return out


def build_clouds():
    """Reproject the NASA cloud-fraction Mollweide map to equirectangular."""
    src = np.asarray(load("earth-cloud-cover-texture-map-equirectan-4.jpg"), np.float32) / 255.0
    sh, sw = src.shape[:2]

    lon = (np.arange(TW) + 0.5) / TW * 2.0 * math.pi - math.pi     # [-pi, pi]
    lat = math.pi / 2.0 - (np.arange(TH) + 0.5) / TH * math.pi      # [pi/2, -pi/2]
    sinphi = np.sin(lat)

    # solve 2θ + sin(2θ) = π·sinφ  (Newton)
    theta = (math.pi / 2.0) * sinphi.copy()
    for _ in range(6):
        f = 2.0 * theta + np.sin(2.0 * theta) - math.pi * sinphi
        df = 2.0 + 2.0 * np.cos(2.0 * theta)
        theta -= f / np.maximum(df, 1e-6)

    cost = np.cos(theta)
    cost[np.abs(cost) < 1e-6] = 1e-6
    # exact: Xn = λ·cosθ / π   (normalized to [-1,1])
    Xn = (lon[None, :] / math.pi) * cost[:, None]
    Yn = np.sin(theta)[:, None] * np.ones((1, TW))

    sx = ((Xn + 1.0) * 0.5 * (sw - 1)).astype(np.int32)
    sy = ((1.0 - Yn) * 0.5 * (sh - 1)).astype(np.int32)
    sx = np.clip(sx, 0, sw - 1)
    sy = np.clip(sy, 0, sh - 1)

    sampled = src[sy, sx]
    # whiteness: clouds are white (high red channel), the map's blue is dark in red
    frac = sampled[..., 0]
    lo, hi = np.percentile(frac, 35), np.percentile(frac, 98)
    alpha = np.clip((frac - lo) / max(hi - lo, 1e-6), 0.0, 1.0) ** 1.25
    # fade to zero near the poles: the source projection degenerates there and
    # polar caps are ice anyway
    pole_fade = np.clip((0.88 - np.abs(sinphi)) / 0.12, 0.0, 1.0)[:, None]
    alpha = alpha * pole_fade

    rgba = np.zeros((TH, TW, 4), np.uint8)
    rgba[..., 0:3] = 255
    rgba[..., 3] = (alpha * 235).astype(np.uint8)
    out = Image.fromarray(rgba, "RGBA")
    out.convert("RGB").save("/tmp/clouds-preview.png")
    return out


# ---------------- geometry ----------------
def build_sphere(stacks, sectors, radius):
    pos, nor, uv, idx = [], [], [], []
    for i in range(stacks + 1):
        phi = math.pi * i / stacks
        y = math.cos(phi) * radius
        r = math.sin(phi) * radius
        for j in range(sectors + 1):
            th = 2.0 * math.pi * j / sectors
            x, z = r * math.cos(th), r * math.sin(th)
            pos.extend((x, y, z))
            nx, ny, nz = x / radius, y / radius, z / radius
            nor.extend((nx, ny, nz))
            uv.extend((j / sectors, i / stacks))
    for i in range(stacks):
        for j in range(sectors):
            a = i * (sectors + 1) + j
            b = a + sectors + 1
            idx.extend((a, b, a + 1, b, b + 1, a + 1))
    return pos, nor, uv, idx


def build_box(cx, cy, cz, sx, sy, sz):
    hx, hy, hz = sx / 2, sy / 2, sz / 2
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
    body = build_box(0, 0, 0, 0.055, 0.05, 0.05)
    p1 = build_box(0.105, 0, 0, 0.15, 0.008, 0.055)
    p2 = build_box(-0.105, 0, 0, 0.15, 0.008, 0.055)
    panels = [[], [], [], []]
    for part in (p1, p2):
        base = len(panels[0]) // 3
        panels[0].extend(part[0]); panels[1].extend(part[1]); panels[2].extend(part[2]); panels[3].extend([i + base for i in part[3]])
    return [body, tuple(panels)]


class Bin:
    def __init__(self):
        self.data = bytearray(); self.views = []; self.accessors = []

    def add_view(self, blob, target=None):
        while len(self.data) % 4:
            self.data.append(0)
        off = len(self.data)
        self.data.extend(blob)
        v = {"buffer": 0, "byteOffset": off, "byteLength": len(blob)}
        if target: v["target"] = target
        self.views.append(v)
        return len(self.views) - 1

    def add_accessor(self, view, comp, count, typ, minmax=None):
        a = {"bufferView": view, "componentType": comp, "count": count, "type": typ}
        if minmax: a["min"], a["max"] = minmax
        self.accessors.append(a)
        return len(self.accessors) - 1

    def add_geometry(self, pos, nor, uv, idx):
        mins = [min(pos[0::3]), min(pos[1::3]), min(pos[2::3])]
        maxs = [max(pos[0::3]), max(pos[1::3]), max(pos[2::3])]
        a_pos = self.add_accessor(self.add_view(struct.pack("<%df" % len(pos), *pos), 34962), 5126, len(pos) // 3, "VEC3", (mins, maxs))
        a_nor = self.add_accessor(self.add_view(struct.pack("<%df" % len(nor), *nor), 34962), 5126, len(nor) // 3, "VEC3")
        a_uv = self.add_accessor(self.add_view(struct.pack("<%df" % len(uv), *uv), 34962), 5126, len(uv) // 2, "VEC2")
        a_idx = self.add_accessor(self.add_view(struct.pack("<%dH" % len(idx), *idx), 34963), 5123, len(idx), "SCALAR")
        return {"attributes": {"POSITION": a_pos, "NORMAL": a_nor, "TEXCOORD_0": a_uv}, "indices": a_idx}


def jpeg(im, q):
    import io
    b = io.BytesIO()
    im.save(b, "JPEG", quality=q)
    return b.getvalue()


def png(im):
    import io
    b = io.BytesIO()
    im.save(b, "PNG", optimize=True)
    return b.getvalue()


def main():
    print("building textures...")
    surface = build_surface()
    night = build_night()
    clouds = build_clouds()

    tex_surface = jpeg(surface, 88)
    tex_night = jpeg(night, 86)
    tex_clouds = png(clouds)
    print(f"  surface {len(tex_surface)//1024}KB | night {len(tex_night)//1024}KB | clouds {len(tex_clouds)//1024}KB")

    b = Bin()
    earth_prim = b.add_geometry(*build_sphere(128, 256, 1.0))
    earth_prim["material"] = 0
    clouds_prim = b.add_geometry(*build_sphere(64, 128, 1.012))
    clouds_prim["material"] = 1
    atmo_prim = b.add_geometry(*build_sphere(48, 96, 1.052))
    atmo_prim["material"] = 2
    sats = []
    for _ in range(3):
        body, panels = build_satellite()
        bp = b.add_geometry(*body); bp["material"] = 3
        pp = b.add_geometry(*panels); pp["material"] = 4
        sats.append([bp, pp])

    v_surf = b.add_view(tex_surface)
    v_night = b.add_view(tex_night)
    v_clouds = b.add_view(tex_clouds)

    meshes = [
        {"name": "earthMesh", "primitives": [earth_prim]},
        {"name": "cloudsMesh", "primitives": [clouds_prim]},
        {"name": "atmosphereMesh", "primitives": [atmo_prim]},
    ]
    for i, sp in enumerate(sats):
        meshes.append({"name": "satMesh%d" % (i + 1), "primitives": sp})

    nodes = [
        {"name": "earth", "mesh": 0},
        {"name": "clouds", "mesh": 1},
        {"name": "atmosphere", "mesh": 2},
        {"name": "sat1", "mesh": 3},
        {"name": "sat2", "mesh": 4},
        {"name": "sat3", "mesh": 5},
    ]

    gltf = {
        "asset": {"version": "2.0", "generator": "abk2-earth-model-builder"},
        "scene": 0,
        "scenes": [{"nodes": list(range(6))}],
        "nodes": nodes,
        "meshes": meshes,
        "materials": [
            {"name": "earthSurface",
             "pbrMetallicRoughness": {
                 "baseColorTexture": {"index": 0}, "metallicFactor": 0.0, "roughnessFactor": 0.88},
             "emissiveTexture": {"index": 1}, "emissiveFactor": [1.0, 0.92, 0.78]},
            {"name": "clouds",
             "pbrMetallicRoughness": {
                 "baseColorTexture": {"index": 2}, "baseColorFactor": [1.0, 1.0, 1.0, 0.92],
                 "metallicFactor": 0.0, "roughnessFactor": 1.0},
             "alphaMode": "BLEND"},
            {"name": "atmosphere",
             "pbrMetallicRoughness": {
                 "baseColorFactor": [0.22, 0.42, 1.0, 0.10], "metallicFactor": 0.0, "roughnessFactor": 1.0},
             "emissiveFactor": [0.16, 0.34, 0.9], "alphaMode": "BLEND"},
            {"name": "satBody",
             "pbrMetallicRoughness": {
                 "baseColorFactor": [0.82, 0.84, 0.88, 1.0], "metallicFactor": 0.25, "roughnessFactor": 0.55}},
            {"name": "solarPanel",
             "pbrMetallicRoughness": {
                 "baseColorFactor": [0.10, 0.22, 0.60, 1.0], "metallicFactor": 0.10, "roughnessFactor": 0.35}},
        ],
        "textures": [
            {"sampler": 0, "source": 0},
            {"sampler": 0, "source": 1},
            {"sampler": 1, "source": 2},
        ],
        "samplers": [
            {"magFilter": 9729, "minFilter": 9987, "wrapS": 10497, "wrapT": 10497},
            {"magFilter": 9729, "minFilter": 9987, "wrapS": 33071, "wrapT": 33071},  # clouds clamp at poles
        ],
        "images": [
            {"bufferView": v_surf, "mimeType": "image/jpeg"},
            {"bufferView": v_night, "mimeType": "image/jpeg"},
            {"bufferView": v_clouds, "mimeType": "image/png"},
        ],
        "accessors": b.accessors,
        "bufferViews": b.views,
        "buffers": [{"byteLength": len(b.data)}],
    }

    jb = json.dumps(gltf, separators=(",", ":")).encode()
    jb += b" " * (-len(jb) % 4)
    bb = bytes(b.data) + b"\x00" * (-len(b.data) % 4)
    total = 12 + 8 + len(jb) + 8 + len(bb)
    with open(OUT, "wb") as f:
        f.write(b"glTF" + struct.pack("<II", 2, total))
        f.write(struct.pack("<I", len(jb)) + b"JSON" + jb)
        f.write(struct.pack("<I", len(bb)) + b"BIN\x00" + bb)
    print(f"wrote {OUT}: {total/1e6:.2f} MB")


if __name__ == "__main__":
    main()
