#!/usr/bin/env python3
"""Builds ic/mod/scenarios/proof.json from the registry tables: showcase rows of blocks
and items, creative inventory, and a 24x25 grid with every registered block."""
import csv
import json
import math
import os

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(os.path.dirname(os.path.dirname(HERE)))
IC = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
REG = os.path.join(IC, "data", "registry")
OUTDIR = os.path.join(IC, "tools", "assets", "scenarios")


def rows(name):
    with open(os.path.join(REG, name), encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f, delimiter="\t"))


def yaw_pitch(x, y, z, tx, ty, tz):
    dx, dy, dz = tx - x, ty - y, tz - z
    yaw = math.degrees(math.atan2(-dx, dz))
    pitch = math.degrees(math.atan2(-dy, math.hypot(dx, dz)))
    return round(yaw, 1), round(pitch, 1)


blocks = rows("blocks.tsv")
items = rows("items.tsv")
bids = {b["id"] for b in blocks}
iids = {i["id"] for i in items}

showcase = [
    ["steel_block", "aluminum_block", "raw_bauxite_block", "titanium_block", "nickel_block", "bauxite_ore",
     "deepslate_bauxite_ore", "titanium_ore", "deepslate_titanium_ore", "nickel_ore", "red_bauxite", "steel_panel"],
    ["brick_red", "brick_red_stairs", "brick_red_slab", "adobe_brick", "adobe_brick_stairs", "adobe_brick_slab",
     "adobe_brick_wall", "roof_corrugated", "roof_corrugated_stairs", "roof_corrugated_slab", "concrete_panel", "ribbed_concrete"],
    ["glass_front", "lit_window", "lit_window_pane", "glass_roof_panel", "store_shelf", "wall_display",
     "fridge_case", "display_case", "goods_table", "goods_bin", "checkout_counter", "cashier_window"],
    ["cash_register", "bank_till", "vault_door", "vault_frame", "secured_crate", "ammo_crate", "stash_crate",
     "security_camera", "alarm_siren", "chain_link_fence", "barbed_wire", "sign_board"],
    ["manual_lathe", "cnc_lathe", "manual_mill", "cnc_mill", "laser_cutter", "metal_3d_printer",
     "conveyor_belt", "robot_arm", "street_lamp", "street_light", "light_panel", "light_tube"],
]
missing = [b for row in showcase for b in row if b not in bids]
if missing:
    raise SystemExit("unknown showcase blocks: %s" % missing)
flat_show = [b for row in showcase for b in row]
if len(set(flat_show)) != len(flat_show):
    raise SystemExit("duplicate showcase blocks")

item_batches = [
    ["steel_ingot", "aluminum_ingot", "titanium_ingot", "nickel_ingot", "inconel_ingot", "steel_plate",
     "aluminum_plate", "circuit_board", "gear"],
    ["shaft", "bearing_ring", "battery_pack", "servo_pack", "motor_casing", "processor_chip", "ai_chip",
     "logic_chip", "memory_chip"],
    ["steel_sword", "aluminum_sword", "titanium_pickaxe", "steel_axe", "aluminum_shovel", "steel_hoe",
     "aluminum_helmet", "steel_chestplate", "aluminum_boots"],
    ["pizza_slice", "coffee", "sandwich", "soda_can", "baguette", "pistol_ammo", "rifle_ammo",
     "banknote_100", "cash_bundle"],
]
missing = [i for row in item_batches for i in row if i not in iids]
if missing:
    raise SystemExit("unknown showcase items: %s" % missing)
flat_items = [i for row in item_batches for i in row]
if len(set(flat_items)) != len(flat_items):
    raise SystemExit("duplicate showcase items")

steps = []


def wait(n):
    steps.append({"method": "POST", "path": "/wait", "body": {"frames": n}})


def cmd(text):
    steps.append({"type": "cmd", "text": text})


def shot(name):
    steps.append({"type": "screenshot", "stage": "final", "save": name, "non_blank": True})


def look(x, y, z, tx, ty, tz):
    yaw, pitch = yaw_pitch(x, y, z, tx, ty, tz)
    steps.append({"type": "act", "action": {"type": "teleport", "x": x, "y": y, "z": z, "yaw": yaw, "pitch": pitch}})


def key(k):
    steps.append({"type": "act", "action": {"type": "key", "key": k}})


steps.append({"method": "GET", "path": "/state"})
wait(30)
cmd("/gamemode survival @p")
look(0.5, -60.0, 0.5, 0.5, -59.0, 11.0)
wait(20)

# Showcase rows: 60 different blocks in 5 rows at z = 6, 9, 12, 15, 18.
for ri, row in enumerate(showcase):
    z = 6 + ri * 3
    for ci, bid in enumerate(row):
        x = ci - 5
        cmd("/setblock %d -60 %d indcomplex:%s" % (x, z, bid))
wait(40)
shot("01_showcase_front.png")
look(-9.5, -59.0, 3.0, 0.5, -59.5, 12.0)
wait(20)
shot("02_showcase_left.png")
look(10.5, -59.0, 3.0, 0.5, -59.5, 12.0)
wait(20)
shot("03_showcase_right.png")
look(0.5, -53.0, -6.0, 0.5, -60.0, 12.0)
wait(20)
shot("04_showcase_high.png")

# 36 different items: hotbar, survival inventory screen, name popups on give.
look(0.5, -60.0, 0.5, 0.5, -59.0, 11.0)
cmd("/clear @p")
for row in item_batches[:2]:
    for iid in row:
        cmd("/give @p indcomplex:%s" % iid)
wait(10)
shot("05_items_hotbar_a.png")
for row in item_batches[2:]:
    for iid in row:
        cmd("/give @p indcomplex:%s" % iid)
wait(10)
shot("06_items_hotbar_b.png")
key("E")
wait(20)
shot("07_items_inventory.png")
key("E")
wait(10)

# Creative inventory screen (items are appended to vanilla tabs on base Marrow).
cmd("/gamemode creative @p")
wait(5)
key("E")
wait(25)
shot("08_creative_inventory.png")
key("E")
wait(10)

# Every block id: 24 columns x 25 rows placed once by the game itself.
gx0, gz0, cols = 0, 40, 24
grid_positions = []
for i, b in enumerate(blocks):
    x = gx0 + i % cols
    z = gz0 + i // cols
    grid_positions.append((x, z, b["id"]))
    cmd("/setblock %d -60 %d indcomplex:%s" % (x, z, b["id"]))
look(12.5, -60.0, 52.5, 12.5, -60.0, 52.5)
wait(100)
wait(30)
cmd("/gamemode spectator @p")
wait(5)
for name, cx, cz, h in [("09_grid_all.png", 12, 52, 30),
                        ("10_grid_q1.png", 6, 46, 21),
                        ("11_grid_q2.png", 18, 46, 21),
                        ("12_grid_q3.png", 6, 58, 21),
                        ("13_grid_q4.png", 18, 58, 21)]:
    look(cx + 0.5, -60.0 + h, cz + 0.5, cx + 0.5, -60.0, cz + 0.51)
    wait(25)
    shot(name)
steps.append({"type": "logs", "since": 0})

base_assertions = [
    {"type": "state_eq", "field": "mc_version", "value": "26.1.2"},
    {"type": "state_eq", "field": "in_world", "value": True},
    {"type": "state_eq", "field": "trap_count", "value": 0},
    {"type": "pixel_bounds_nonzero", "region": "full"},
]
assertions = base_assertions + [
    {"type": "logs_absent", "patterns": ["IC_MISSING", "Couldn't parse data file", "Unable to bake",
                                         "Missing model", "Unknown registry key", "Failed to load"]},
]
rest_assertions = []


def write_scenario(name, sc_steps, sc_assertions, timeout_ms):
    sc = {
        "version": 1,
        "id": "ic_mod_" + name,
        "title": "Industrial Complex full content proof (" + name + ")",
        "java_version": 25,
        "mods": [],
        "mc_versions": ["26.1.2"],
        "viewport": [1280, 720],
        "gui_scale": 2,
        "timeout_ms": timeout_ms,
        "world": {"name": "ic_mod_" + name, "preset": "superflat", "time": 6000, "weather": "clear", "difficulty": "peaceful"},
        "env": {"ALSOFT_DRIVERS": "null"},
        "steps": sc_steps,
        "assertions": sc_assertions,
    }
    os.makedirs(OUTDIR, exist_ok=True)
    with open(os.path.join(OUTDIR, name + ".json"), "w", encoding="utf-8", newline="\n") as f:
        json.dump(sc, f, ensure_ascii=False, separators=(",", ":"))
        f.write("\n")


write_scenario("proof", steps, assertions, 300000)

print("proof.json: steps=%d assertions=%d showcase_blocks=%d items=%d grid=%d checks=%d" % (
    len(steps), len(assertions), len(flat_show), len(flat_items), len(grid_positions), 0))
