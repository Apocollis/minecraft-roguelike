"""Regenerate cult_boss_layout.json from an .rcst (Dark Hall-sized origin 7,1,7).

Blocks are stored by theme role, not by block, so the room can use the level theme:
stone -> PILLAR, stonebrick -> WALL, stone_brick_stairs -> STAIR, wooden_slab -> FLOOR_SLAB,
glowstone -> LIGHT, everything else (chisel gold) -> BLOCK (placed as named). Air and planks are
skipped: the Roguelike shell already provides the floor and the open interior.
"""
import argparse
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from rcst_dump import load_world_data, unpack_iv_bytes

ROLES = {
    "minecraft:stone": "PILLAR",
    "minecraft:stonebrick": "WALL",
    "minecraft:stone_brick_stairs": "STAIR",
    "minecraft:wooden_slab": "FLOOR_SLAB",
    "minecraft:glowstone": "LIGHT",
}
SKIP = {"minecraft:air", "minecraft:planks"}
# 1.12 stair metadata: low two bits = the side the stair ascends toward, bit 2 = upside down.
STAIR_FACING = {0: "EAST", 1: "WEST", 2: "SOUTH", 3: "NORTH"}
DEFAULT_OUT = os.path.join(
    os.path.dirname(os.path.abspath(__file__)), "..", "roguelike-core", "src", "main", "resources",
    "com", "github", "fnar", "roguelike", "dungeon", "rooms", "cult_boss_layout.json")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("rcst")
    parser.add_argument("--origin", default="7,1,7")
    parser.add_argument("--out", default=DEFAULT_OUT)
    args = parser.parse_args()
    ox, oy, oz = [int(p) for p in args.origin.split(",")]
    root = load_world_data(args.rcst)
    bc = root["blockCollection"]
    width, height, length = bc["width"], bc["height"], bc["length"]
    mapping, meta = bc["mapping"], bc["metadata"]
    packed = bc["blocks"]["blocksCompressed"]
    idxs = unpack_iv_bytes(bytes(packed["data_bytes"]), packed["data_bitLength"], width * height * length)

    blocks = []
    for y in range(height):
        for z in range(length):
            for x in range(width):
                i = x + width * (y + height * z)
                name = mapping[idxs[i]]
                if name in SKIP:
                    continue
                entry = {"role": ROLES.get(name, "BLOCK"), "dx": x - ox, "dy": y - oy, "dz": z - oz}
                m = int(meta[i])
                if entry["role"] == "STAIR":
                    entry["facing"] = STAIR_FACING[m & 3]
                    entry["upsideDown"] = bool(m & 4)
                elif entry["role"] == "BLOCK":
                    entry["name"] = name
                    entry["meta"] = m
                blocks.append(entry)
    with open(args.out, "w", encoding="utf-8") as f:
        json.dump({"blocks": blocks}, f, indent=1)
    counts = {}
    for b in blocks:
        counts[b["role"]] = counts.get(b["role"], 0) + 1
    print(args.out, counts)


if __name__ == "__main__":
    main()
