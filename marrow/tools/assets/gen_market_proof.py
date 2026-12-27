#!/usr/bin/env python3
"""Writes tools/live/scenarios/market_proof.json: money in the real game. A new player gets a tablet, buys
steel, sells some of it, turns money into a banknote and back, runs a shop counter, and finds it all after a restart."""
import json
import pathlib
import re

OUT = pathlib.Path(__file__).resolve().parents[1] / "live/scenarios/market_proof.json"
ID = "mod:indcomplex/"
marks = {"steps": [], "reload": []}
# Marrow keeps what a mod writes on an item in its custom data; a plain lathe has none.
LATHE = 'manual_lathe[minecraft:custom_data,minecraft:item_name="Grindlow Manual Lathe"]'
# What the four stages of a Power Grid ask for (market/projects.blood).
RULES = (pathlib.Path(__file__).resolve().parents[2] / "market/projects.blood").read_text(encoding="utf-8")
GRID = [[need.split(" ") for need in stage.split(",")] for stage in re.findall(r'"([^"]*)"', RULES[RULES.index("const STAGE_NEEDS"):])[:4]]


def wait(**what):
    return {"method": "POST", "path": "/wait", "body": {**what, "timeout_ms": 120000}}


def cmd(text):
    return [{"type": "cmd", "text": text}, wait(frames=4)]


def act(**action):
    return {"type": "act", "action": action}


def check(where, name, condition):
    """A condition of /execute that has to hold, seen in the log by its name."""
    marks[where].append(name)
    return cmd(f"/execute if {condition} run say {name}")


def has(where, name, item, count=None):
    return check(where, name, f"items entity @p container.* indcomplex:{item}" + (f"[count={count}]" if count else ""))


def click(node):
    return [{"type": "click_node", "id": ID + node, "button": 0}, wait(frames=12)]


def shows(node, label):
    return [{"type": "tree_has", "id": ID + node, "label": label}]


def shot(name):
    return [{"type": "screenshot", "stage": "final", "save": name + ".png", "non_blank": True}]


def use():
    """A real right click in the middle of the view."""
    return [act(type="click", x=320, y=180, button=1, action="tap", space="gui"), wait(ticks=6), wait(frames=20)]


def stand(x, z, pitch):
    return [act(type="teleport", x=x, y=-60.0, z=z, yaw=0.0, pitch=pitch), wait(idle=True), wait(frames=3), wait(ticks=4)]


def type_in(field, text):
    return click(field) + [act(type="type_text", text=text), wait(frames=4), act(type="key", key="enter", action="tap"), wait(frames=14)]


boot = [
    {"method": "GET", "path": "/state"},
    wait(splash_done=True),
    wait(state_eq={"field": "in_world", "value": True}),
    wait(frames=5),
]
steps = boot + cmd("/gamemode survival @p") + [wait(ticks=60)]
steps += has("steps", "NEW:tablet", "tablet")
steps += cmd("/clear @p") + cmd("/item replace entity @p weapon.mainhand with indcomplex:tablet 1")
steps += stand(0.5, 1.5, -70.0) + use() + click("tile.Market")
steps += shows("title", "Industrial Exchange") + shows("row.Your money", "$1,000") + shot("01_buy")
steps += type_in("f.10.0", "steel ingot") + shot("02_search") + click("b.13.0.16") + shot("03_sixteen")
steps += click("b.15.0.246") + shows("row.Your money", "$754") + has("steps", "BOUGHT:steel", "steel_ingot", 16)
steps += click("tab.1") + shot("04_sell") + click("l.16.1") + shot("05_sell_one") + click("b.17.1.1")
steps += has("steps", "SOLD:one", "steel_ingot", 15)
steps += click("tab.2") + shot("06_trades") + click("tab.3") + shot("07_shares")
steps += click("tab.5") + shot("14_orders") + click("b.37.1.1") + shot("15_orders_parts") + click("tab.6") + shot("16_news")
steps += click("tab.5") + click("b.37.0.3") + shot("18_customers") + click("tab.8") + shot("19_shipping") + click("tab.7") + shot("20_new_company")
steps += type_in("f.107.0", "Bolt Works") + click("b.61.0.0") + shows("tab.7", "Companies") + shot("21_company") + click("b.43.3.0") + shot("22_settings")
steps += click("b.43.9.0") + shot("23_sell_it") + click("b.43.1.0") + shot("24_people")
steps += click("tab.8") + click("b.78.1.0") + shot("25_hauling") + click("tab.9") + shot("26_progress")
steps += click("b.82.10.0") + has("steps", "TROPHY:silver", "trophy_silver", 1) + shot("27_trophy")
steps += click("tab.4") + click("b.24.100.0") + has("steps", "NOTE:out", "banknote_100", 1) + shot("08_bank") + click("close")
steps += cmd("/item replace entity @p weapon.mainhand with indcomplex:banknote_100 1") + cmd("/clear @p indcomplex:banknote_100 0")
steps += use() + check("steps", "NOTE:in", "entity @p[nbt={SelectedItemSlot:0}] unless items entity @p weapon.mainhand indcomplex:banknote_100")
steps += cmd("/setblock 0 -60 4 indcomplex:market_terminal") + cmd("/setblock 4 -60 4 indcomplex:shop_counter")
steps += stand(0.5, 1.5, 20.0) + use() + shows("title", "Industrial Exchange") + shot("09_terminal") + click("close")
steps += stand(4.5, 1.5, 20.0) + use() + shows("row.The shop is", "open") + click("l.29.1") + shot("10_counter")
steps += check("steps", "STOCKED:steel", "entity @p unless items entity @p container.* indcomplex:steel_ingot") + click("close")
steps += cmd("/setblock 8 -60 4 indcomplex:export_dock") + stand(8.5, 1.5, 20.0) + use() + shot("17_dock")
# The catalogue, licences and every sheet of the Progress page; the last one opens at a project's board too.
steps += cmd("/clear @p") + cmd("/item replace entity @p weapon.mainhand with indcomplex:banknote_1000 1") + stand(0.5, 1.5, -70.0) + use()
steps += cmd("/item replace entity @p weapon.mainhand with indcomplex:tablet 1") + use() + click("tile.Market")
# A lathe of the cheap brand, which the item has to say as long as it exists.
steps += click("b.95.1.0") + click("b.96.0.1") + click("b.96.2.1") + click("l.97.0") + shot("28_catalogue") + click("b.99.0.600") + click("b.99.0.600")
steps += has("steps", "BOUGHT:lathe", LATHE) + click("tab.10") + shot("29_licences") + click("tab.9")
for sheet, name in enumerate(["30_customers", "31_marks", "32_research", "33_skills", "34_rivals", "35_projects"], 1):
    steps += click(f"b.85.{sheet}.0") + shot(name)
steps += click("close") + cmd("/setblock 16 -60 4 indcomplex:project_board") + stand(16.5, 1.5, 20.0) + use() + shot("36_board") + click("close")
# The name and the two lines of its brand, in the game's own inventory: the second slot of the hotbar.
steps += [act(type="key", key="e", action="tap"), wait(frames=20), act(type="mouse_move", x=266, y=247, space="gui"), wait(frames=10)] + shot("44_tooltip")
steps += [act(type="key", key="escape", action="tap"), wait(frames=10)]
# The lathe is put down by hand and broken again, and its item still has its name and what was written on it.
steps += cmd("/item replace entity @p weapon.mainhand from entity @p hotbar.1") + cmd("/item replace entity @p hotbar.1 with minecraft:air")
steps += check("steps", "HELD:lathe", f"items entity @p weapon.mainhand indcomplex:{LATHE}") + stand(12.5, 1.5, 45.0) + use()
steps += check("steps", "PLACED:lathe", "entity @p unless items entity @p container.* indcomplex:manual_lathe") + shot("37_lathe")
steps += cmd("/item replace entity @p weapon.mainhand with minecraft:diamond_pickaxe 1")
steps += [act(type="click", x=320, y=180, button=0, action="down", space="gui"), wait(ticks=80), act(type="click", x=320, y=180, button=0, action="up", space="gui")]
steps += stand(12.5, 3.5, 45.0) + [wait(ticks=40)] + has("steps", "BROKEN:lathe", LATHE)

# Skills: a lathe of one's own makes a shaft, which teaches turning and reaches the first goal.
steps += cmd("/clear @p") + cmd("/item replace entity @p weapon.mainhand with indcomplex:manual_lathe 1") + stand(24.5, 1.5, 45.0) + use()
steps += cmd("/item replace entity @p container.0 with indcomplex:steel_ingot 1") + cmd("/item replace entity @p container.1 with indcomplex:carbide_insert 1")
steps += use() + shows("title", "Manual Lathe") + click("s.1000") + click("s.0")
steps += [{"type": "click_node", "id": ID + "s.1001", "button": 0, "mods": ["shift"]}, wait(frames=12)] + click("l.12.0") + click("b.10.0.0")
steps += [wait(ticks=300), wait(frames=12)] + shows("row.Parts made", "1") + shot("38_made") + click("close") + [wait(ticks=200)]
steps += cmd("/item replace entity @p weapon.mainhand with indcomplex:tablet 1") + stand(24.5, 1.5, -70.0) + use() + click("tile.Progress")
steps += click("b.85.0.0") + click("b.82.0.0") + has("steps", "TROPHY:bronze", "trophy_bronze", 1) + click("b.85.4.0") + shot("39_skills") + click("close")

# A big project: level 2 with a CNC lathe of one's own, the permit, the goods of its four stages, the trophy.
steps += cmd("/item replace entity @p weapon.mainhand with indcomplex:cnc_lathe 1") + stand(32.5, 1.5, 45.0) + use() + [wait(ticks=200)]
steps += cmd("/indc level @p 2") + cmd("/indc money set @p 20000") + cmd("/clear @p") + shot("40_level")
marks["steps"].append("has company level 2 (Workshop)")
steps += cmd("/item replace entity @p weapon.mainhand with indcomplex:tablet 1") + stand(200.5, 60.5, -70.0) + [wait(ticks=200)]
steps += use() + click("tile.Progress") + click("b.85.6.0") + click("b.102.0.0") + click("b.102.0.0") + shot("41_project") + click("close")
steps += check("steps", "BOARD:placed", "block 200 -60 60 indcomplex:project_board")
for number, goods in enumerate(GRID, 1):
    for item, count in goods:
        steps += cmd(f"/give @p {item if ':' in item else 'indcomplex:' + item} {count}")
    steps += use() + click("tile.Progress") + click("b.85.6.0") + click("b.103.1.0") + shot(f"42_stage_{number}")
    steps += (click("b.100.8.0") if number == len(GRID) else []) + click("close") + [wait(ticks=200)]
steps += has("steps", "TROPHY:grid", "trophy_gold", 1)
steps += stand(200.5, 40.5, 0.0) + shot("43_grid") + cmd("/clear @p")

steps += shot("11_world") + [act(type="save_world", flush=True), wait(frames=60), {"type": "logs", "since": 0}]

again = boot + [wait(ticks=30)] + stand(4.5, 1.5, 20.0) + use() + shows("row.The shop is", "open") + shot("12_counter_again")
again += click("b.32.1.64") + has("reload", "BACK:steel", "steel_ingot") + shot("13_taken_back") + click("close")
again += [{"type": "logs", "since": 0}]

OUT.write_text(json.dumps({
    "version": 1, "id": "market_proof", "title": "Industrial Complex money in the real game", "java_version": 25, "mods": [],
    "mc_versions": ["26.4.1"], "viewport": [1280, 720], "gui_scale": 2, "timeout_ms": 480000,
    "world": {"name": "market_proof", "preset": "superflat", "time": 6000, "weather": "clear", "difficulty": "peaceful"},
    "env": {"ALSOFT_DRIVERS": "null"}, "steps": steps,
    "assertions": [{"type": "state_eq", "field": "mc_version", "value": "26.4.1"}, {"type": "state_eq", "field": "in_world", "value": True},
                   {"type": "state_eq", "field": "trap_count", "value": 0}, {"type": "pixel_bounds_nonzero", "region": "full"}],
    "relaunch": {"reuse_game_dir": True}, "reload_steps": again,
    "markers_steps": marks["steps"], "markers_reload": marks["reload"],
}, separators=(",", ":")) + "\n", encoding="utf-8", newline="\n")
print(f"{OUT.name}: {len(steps)} steps, then {len(again)} after a restart")