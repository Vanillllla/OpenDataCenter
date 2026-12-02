#!/usr/bin/env python3
"""Read-only ODC asset audit. Potential overlaps are not proof of occlusion."""
import argparse
import collections
import itertools
import json
from pathlib import Path
import struct
import zlib

AXIS = {"west": (0, 0), "east": (0, 1), "down": (1, 0),
        "up": (1, 1), "north": (2, 0), "south": (2, 1)}


def load(p):
    return json.loads(p.read_text(encoding="utf-8"))


def resource(name):
    return name if ":" in name else "minecraft:" + name


def rgba_opaque(data, width, height):
    """Prove alpha=255 for supported 8-bit non-interlaced RGBA PNGs."""
    try:
        if data[24:29] != bytes((8, 6, 0, 0, 0)) or width * height > 1048576:
            return False
        chunks = []
        offset = 8
        while offset + 12 <= len(data):
            length = struct.unpack_from(">I", data, offset)[0]
            if data[offset+4:offset+8] == b"IDAT":
                chunks.append(data[offset+8:offset+8+length])
            offset += length + 12
        raw = zlib.decompress(b"".join(chunks))
        stride = width * 4
        if len(raw) != height * (stride+1):
            return False
        previous = bytearray(stride)
        for y in range(height):
            start = y*(stride+1)
            mode = raw[start]
            row = bytearray(raw[start+1:start+1+stride])
            if mode > 4:
                return False
            for i in range(stride):
                a = row[i-4] if i >= 4 else 0
                b = previous[i]
                c = previous[i-4] if i >= 4 else 0
                if mode == 1:
                    predictor = a
                elif mode == 2:
                    predictor = b
                elif mode == 3:
                    predictor = (a+b)//2
                elif mode == 4:
                    p = a+b-c
                    pa,pb,pc = abs(p-a),abs(p-b),abs(p-c)
                    predictor = a if pa <= pb and pa <= pc else b if pb <= pc else c
                else:
                    predictor = 0
                row[i] = (row[i]+predictor)&255
            if any(alpha != 255 for alpha in row[3::4]):
                return False
            previous = row
        return True
    except (ValueError, IndexError, struct.error, zlib.error):
        return False


def audit(root):
    models = { "odc:" + p.relative_to(root / "models").with_suffix("").as_posix(): load(p)
               for p in (root / "models").rglob("*.json")}
    world_refs = set()

    def refs(obj):
        if isinstance(obj, dict):
            if isinstance(obj.get("model"), str):
                name = resource(obj["model"])
                namespace, path = name.split(":", 1)
                if name not in models and namespace == "odc":
                    name = namespace + ":block/" + path
                world_refs.add(name)
            for value in obj.values():
                refs(value)
        elif isinstance(obj, list):
            for value in obj:
                refs(value)

    for p in (root / "blockstates").rglob("*.json"):
        refs(load(p))

    def resolve(name, seen=()):
        if name in seen:
            raise ValueError("model parent cycle: " + name)
        m = models.get(name, {})
        parent = resource(m["parent"]) if "parent" in m else None
        elements, textures = resolve(parent, seen + (name,)) if parent in models else ([], {})
        return m.get("elements", elements), dict(textures, **m.get("textures", {}))

    def texture(name, textures):
        seen = set()
        while name.startswith("#") and name not in seen:
            seen.add(name)
            name = textures.get(name[1:], name)
        return name

    def chain(names):
        out = set(names)
        for name in list(names):
            while name in models and "parent" in models[name]:
                name = resource(models[name]["parent"])
                if name in out:
                    break
                out.add(name)
        return out

    world = chain(world_refs)
    inventory = chain({n for n in models if n.startswith("odc:item/")})
    opacity = {}

    def png_alpha(name):
        # Conservative classification: RGB/grayscale with no tRNS are opaque.
        # Alpha-bearing PNGs are UNKNOWN unless all pixels can be proven opaque.
        name = resource(name)
        if name not in opacity:
            path = root / "textures" / (name.split(":", 1)[1] + ".png")
            result = "unknown"
            if name.startswith("odc:") and path.is_file():
                data = path.read_bytes()
                if data[:8] == b"\x89PNG\r\n\x1a\n" and len(data) >= 33:
                    color = data[25]
                    offset = 8
                    trns = False
                    while offset + 12 <= len(data):
                        length = struct.unpack_from(">I", data, offset)[0]
                        kind = data[offset+4:offset+8]
                        trns |= kind == b"tRNS"
                        offset += length + 12
                    width,height = struct.unpack_from(">II",data,16)
                    opaque = color in (0, 2, 3) and not trns or color == 6 and rgba_opaque(data,width,height)
                    result = "opaque" if opaque else "alpha_or_unknown"
            opacity[name] = result
        return opacity[name]

    rows = []
    for name in sorted(models):
        if not name.startswith("odc:block/"):
            continue
        elements, textures = resolve(name)
        used, signatures, planes = set(), collections.Counter(), []
        overlap = hidden = zfight = cull = rotated = faces = 0
        boxes = []
        for i, el in enumerate(elements):
            lo, hi = el.get("from", []), el.get("to", [])
            rotation = el.get("rotation", {}).get("angle", 0)
            if rotation:
                rotated += 1
            if len(lo) == len(hi) == 3 and not rotation:
                boxes.append((i, lo, hi, el))
            for side, face in el.get("faces", {}).items():
                faces += 1
                cull += "cullface" in face
                tex = texture(face.get("texture", ""), textures)
                used.add(tex)
                signatures[json.dumps([lo, hi, el.get("rotation"), el.get("shade", True), side, face], sort_keys=True)] += 1
                if side not in AXIS or len(lo) != 3 or len(hi) != 3 or rotation:
                    continue
                axis, direction = AXIS[side]
                axes = [a for a in range(3) if a != axis]
                planes.append((i, axis, direction, (hi if direction else lo)[axis],
                               tuple(lo[a] for a in axes), tuple(hi[a] for a in axes)))
        for (_, a, b, _), (_, c, d, _) in itertools.combinations(boxes, 2):
            overlap += all(min(b[k], d[k]) > max(a[k], c[k]) for k in range(3))
        for i, ax, direction, pos, lo, hi in planes:
            axes = [a for a in range(3) if a != ax]
            # Strictly inside a different axis-aligned, fully faced opaque box.
            for j, a, b, el in boxes:
                if i == j or not a[ax] < pos < b[ax] or not all(a[k] < lo[n] and hi[n] < b[k] for n, k in enumerate(axes)):
                    continue
                if set(el.get("faces", {})) == set(AXIS) and all(
                    png_alpha(texture(v.get("texture", ""), textures)) == "opaque" for v in el["faces"].values()):
                    hidden += 1
                    break
        for a,b in itertools.combinations(planes,2):
            if a[0]!=b[0] and a[1]==b[1] and abs(a[3]-b[3])<1e-6 and all(min(a[5][k],b[5][k])>max(a[4][k],b[4][k]) for k in range(2)):
                zfight += 1
        rows.append(dict(model=name, world=name in world, inventory=name in inventory,
                         elements=len(elements), faces=faces, vertices=4*faces, cullfaces=cull,
                         rotated_elements=rotated, textures=sorted(used),
                         alpha_or_unknown=sorted(t for t in used if png_alpha(t)!="opaque"),
                         exact_duplicate_faces=sum(n-1 for n in signatures.values()),
                         hidden_inside_opaque_box_candidates=hidden, overlapping_box_pairs=overlap,
                         coplanar_overlap_candidates=zfight))
    return dict(block_model_count=len(rows), world_reference_count=len(world_refs),
                caveats=["Counts are source quads, not runtime GPU work.",
                         "External parents/textures and rotated overlaps are not resolved.",
                         "Unsupported alpha-bearing PNGs are conservative unknown; no automatic deletion.",
                         "Coplanar candidates include intentional contacts. Multipart counts are per model, not sums of active variants."],
                models=sorted(rows,key=lambda r:(-r["faces"],r["model"])))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path("src/main/resources/assets/odc"))
    parser.add_argument("--out", type=Path, default=Path("build/render-model-report.json"))
    args = parser.parse_args()
    report = audit(args.root)
    args.out.parent.mkdir(parents=True,exist_ok=True)
    args.out.write_text(json.dumps(report, indent=2, ensure_ascii=False)+"\n", encoding="utf-8")
    print("Analyzed",report["block_model_count"],"block models:",args.out)


if __name__ == "__main__":
    main()
