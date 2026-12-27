#!/usr/bin/env python3
"""Writes the live scenarios mod_proof.json (six machines, their screens and jobs, a power line, save,
relaunch, reload), mod_perf.json (200 machines) and content_proof.json (every block and item, armor, weapons,
creative tabs) and tablet_proof.json (home, guide, news, shop floor, reports, typed commands) into tools/live/scenarios.

Everything on a screen is found by its widget id (see widget_id in ui/page.blood), never by pixels, so a
change of layout does not break the proof. Steps is meant for the other areas' scenarios too.
"""
import csv
import json
import os

TOOLS = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SCEN = os.path.join(TOOLS, "live", "scenarios")


def table(name):
    with open(os.path.join(os.path.dirname(TOOLS), "data", "registry", name + ".tsv"), encoding="utf-8", newline="") as f:
        return {r["id"]: r for r in csv.DictReader(f, delimiter="\t")}


BLOCKS, ITEMS = table("blocks"), table("items")
MC = "26.4.1"
PREFIX = "mod:indcomplex/"

RUN, REPEAT, JOB0, SWITCH = "b.10.0.0", "b.11.0.0", "l.12.0", "b.13.0.0"


def slot(i):
    return f"s.{i}"


def own(i):
    """A slot of the player's; 0 to 8 is the hotbar."""
    return f"s.{1000 + i}"


class Steps:
    def __init__(self):
        self.s = []
        self.said = []

    def wait(self, frames=10):
        self.s.append({"method": "POST", "path": "/wait", "body": {"frames": frames, "timeout_ms": 120000}})

    def ticks(self, n):
        self.s.append({"method": "POST", "path": "/wait", "body": {"ticks": n, "timeout_ms": 120000}})

    def cmd(self, text):
        self.s.append({"type": "cmd", "text": text})

    def expect(self, test, marker):
        """The log must show the marker, which is said only when the /execute test holds."""
        self.cmd(f"/execute {test} run say {marker}")
        if marker not in self.said:
            self.said.append(marker)

    def act(self, **action):
        self.s.append({"type": "act", "action": action})

    def stand(self, x, y, z, pitch=20.0):
        self.act(type="teleport", x=x, y=y, z=z, yaw=0.0, pitch=pitch)
        self.s.append({"method": "POST", "path": "/wait", "body": {"idle": True, "timeout_ms": 120000}})
        self.wait(3)
        self.ticks(4)

    def use(self, x, pitch=20.0):
        """Stands in front of the machine at x and right-clicks it."""
        self.stand(x + 0.5, -60.0, 1.5, pitch)
        self.act(type="click", x=320, y=180, button=1, action="tap", space="gui")
        self.ticks(6)
        self.wait(20)

    def click(self, node, button=0, mods=None):
        step = {"type": "click_node", "id": PREFIX + node, "button": button}
        if mods:
            step["mods"] = mods
        self.s.append(step)
        self.wait()

    def shift(self, node):
        self.click(node, mods=["shift"])

    def hover(self, node):
        """Takes the stack and puts it back, which leaves the mouse on it with an empty cursor."""
        self.click(node)
        self.click(node)

    def see(self, node, label=None):
        step = {"type": "tree_has", "id": PREFIX + node}
        if label is not None:
            step["label"] = label
        else:
            step["nonzero_bounds"] = True
        self.s.append(step)

    def tip(self, name, count=1, grade=None):
        self.see("tip.name", name)
        self.see("tip.count", f"Count: {count}")
        if grade is not None:
            self.see("tip.grade", f"Grade: {grade}" if grade else None)

    def shot(self, name):
        self.s.append({"type": "screenshot", "stage": "final", "save": name, "non_blank": True})

    def logs(self):
        self.s.append({"type": "logs", "since": 0})

    def close(self):
        self.click("close")

    def boot(self):
        self.s.append({"method": "GET", "path": "/state"})
        self.s.append({"method": "POST", "path": "/wait", "body": {"splash_done": True, "timeout_ms": 45000}})
        self.s.append({"method": "POST", "path": "/wait",
                       "body": {"state_eq": {"field": "in_world", "value": True}, "timeout_ms": 45000}})
        self.wait(5)


def scenario(sid, title, first, again=None):
    out = {
        "version": 1, "id": sid, "title": title, "java_version": 25, "mods": [], "mc_versions": [MC],
        "viewport": [1280, 720], "gui_scale": 2, "timeout_ms": 180000,
        "world": {"name": sid, "preset": "superflat", "time": 6000, "weather": "clear", "difficulty": "peaceful"},
        "env": {"ALSOFT_DRIVERS": "null"},
        "steps": first.s,
        "assertions": [
            {"type": "state_eq", "field": "mc_version", "value": MC},
            {"type": "state_eq", "field": "in_world", "value": True},
            {"type": "state_eq", "field": "trap_count", "value": 0},
            {"type": "pixel_bounds_nonzero", "region": "full"},
        ],
        "markers_steps": first.said,
    }
    if again:
        out.update(relaunch={"reuse_game_dir": True}, reload_steps=again.s, markers_reload=again.said)
    return out


MACHINES = [(mid, ITEMS[mid]["name"], x) for mid, x in (
    ("manual_lathe", 0), ("cnc_lathe", 4), ("manual_mill", 9), ("crucible_furnace", 13), ("gen_diesel", 18), ("wafer_line", 24))]


def blocks(t, marker):
    for mid, _, x in MACHINES:
        t.expect(f"if block {x} -60 4 indcomplex:{mid}", f"{marker}:{mid}")


def overview(t, name):
    t.stand(12.5, -53.5, -8.5, 27.0)
    t.wait(20)
    t.shot(name)


def build_proof():
    t = Steps()
    t.boot()
    for c in ("/gamemode survival @p", "/tick rate 250", "/forceload add -16 0 48 48", "/clear @p"):
        t.cmd(c)
    t.stand(12.5, -60.0, -8.5)
    for i, item in enumerate(["indcomplex:steel_ingot", "indcomplex:carbide_insert", "minecraft:iron_ingot", "minecraft:coal",
                              "indcomplex:fuel_barrel", "indcomplex:silicon_ingot", "indcomplex:fab_chemicals", "minecraft:bedrock"]):
        t.cmd(f"/item replace entity @p container.{i} with {item} 1")
        t.expect(f"if items entity @p container.{i} {item}", f"SLOT:{item.split(':')[1]}")
    t.wait(4)

    # Controllers from /setblock are taken over by the first use, which puts the other blocks down.
    for mid, _, x in MACHINES:
        t.cmd(f"/setblock {x} -60 4 indcomplex:{mid}")
    t.wait(8)
    blocks(t, "SET_BLOCK")
    for mid, title, x in MACHINES:
        t.use(x)
        t.see("title", title)
        t.expect(f"if block {x} -60 4 indcomplex:{mid}", f"ADOPT:{mid}")
        t.expect(f"if block {x} -59 4 indcomplex:machine_part", f"PART_TOP:{mid}")
        for nx, nz in [(x - 1, 4), (x + 1, 4), (x, 3), (x, 5)]:
            t.expect(f"if block {nx} -60 {nz} indcomplex:machine_part", f"PART_SIDE:{mid}")
        t.close()
    blocks(t, "MACHINE_BLOCK")
    # The upper part opens the same screen.
    t.use(0, 0.0)
    t.see("title", "Manual Lathe")
    t.close()
    overview(t, "02_six_machines.png")
    t.logs()

    # Manual lathe: a steel ingot becomes a shaft with a grade, and the insert wears.
    t.use(0)
    t.shot("03_lathe_before.png")
    t.see("row.Status", "Idle")
    t.see("row.Parts made", "0")
    t.click(own(0))
    t.click(slot(0))
    t.shift(own(1))
    # Bedrock is no business of a lathe, and must not be lost to it.
    t.shift(own(7))
    t.expect("if items entity @p container.7 minecraft:bedrock", "KEPT:bedrock")
    t.click(JOB0)
    t.click(RUN)
    t.shot("04_lathe_during.png")
    # An output slot takes nothing back, so the mouse has to wait on it for the shaft.
    t.click(slot(10))
    t.ticks(300)
    t.wait()
    t.see("row.Parts made", "1")
    t.see("row.Status", "Waiting for stock")
    t.see("row.Part", "Shaft")
    t.shot("06_lathe_output_tooltip.png")
    t.tip("Shaft", grade="")
    t.hover(slot(6))
    t.shot("07_lathe_insert_tooltip.png")
    t.see("tip.wear", "Wear: 1/40")
    t.click(slot(10))
    t.click(own(8))
    t.expect("if items entity @p container.8 indcomplex:shaft", "ITEM:shaft")
    t.hover(own(8))
    t.tip("Shaft", grade="")
    t.shot("07b_lathe_inventory_shaft.png")
    t.close()

    # Crucible furnace: iron and coal become steel.
    t.use(13)
    t.shot("08_smelter_before.png")
    t.see("row.Status", "Waiting for inputs")
    t.shift(own(2))
    t.shift(own(3))
    t.shot("09_smelter_during.png")
    t.ticks(700)
    t.wait()
    t.shot("10_smelter_after.png")
    t.click(slot(4))
    t.click(own(0))
    t.expect("if items entity @p container.0 indcomplex:steel_ingot", "ITEM:steel_ingot")
    t.hover(own(0))
    t.shot("11_smelter_readback.png")
    t.tip("Steel Ingot")
    t.close()

    # Diesel generator: empty, then fuelled and running.
    t.use(18)
    t.shot("12_generator_before.png")
    t.see("bar.Fuel", "0/48000")
    t.see("row.Fuel left", "0:00 min")
    t.see("row.State", "Out of fuel")
    t.click(own(4))
    t.click(slot(0))
    t.wait(15)
    t.see("row.State", "Running")
    t.shot("13_generator_running.png")
    t.close()

    # The wafer line runs on that generator's power.
    t.use(24)
    t.shot("14_wafer_before.png")
    t.shift(own(5))
    t.shift(own(6))
    t.click(JOB0)
    t.click(RUN)
    t.shot("15_wafer_during.png")
    t.ticks(700)
    t.wait()
    t.shot("16_wafer_after.png")
    t.see("row.Power", "On: 10% faster")
    t.see("row.Parts made", "8")
    t.see("row.Status", "Waiting for stock")
    t.close()

    # Graded parts: three of grade B split over slots 2, 3 and 4 and one of grade A in slot 6.
    t.cmd("/item replace entity @p container.1 with indcomplex:carbide_insert 1")
    t.cmd("/item replace entity @p container.2 with indcomplex:steel_ingot 3")
    t.use(4)
    t.shift(own(1))
    t.shift(own(2))
    t.click(JOB0)
    t.click(RUN)
    t.ticks(700)
    t.wait()
    t.click(slot(10))
    t.click(own(2), button=1)
    t.click(own(3), button=1)
    t.click(own(4))
    t.cmd("/item replace entity @p container.5 with indcomplex:precision_kit 1")
    t.cmd("/item replace entity @p container.6 with indcomplex:steel_ingot 1")
    t.wait()
    t.shift(own(5))
    t.click(own(6))
    t.click(slot(0))
    t.ticks(300)
    t.wait()
    t.click(slot(10))
    t.click(own(6))
    t.shot("21_grades.png")
    t.close()
    # One goes through a chest, one through the world.
    t.cmd("/setblock 10 -60 10 minecraft:chest")
    t.wait(6)
    t.cmd("/item replace block 10 -60 10 container.0 from entity @p container.2")
    t.wait(6)
    t.expect("if items block 10 -60 10 container.0 indcomplex:shaft", "CHEST:shaft")
    t.act(type="key", key="4", action="tap")
    t.wait(6)
    t.act(type="key", key="q", action="tap")
    t.ticks(45)
    t.stand(4.5, -60.0, 2.9)
    t.ticks(10)
    t.expect("if items entity @p container.2 indcomplex:shaft[count=2]", "MERGED:same_grade")
    t.shot("22_grade_before_save.png")
    blocks(t, "PRE_SAVE_BLOCK")
    overview(t, "17_saved_world.png")
    t.act(type="save_world", flush=True)
    t.wait(60)
    t.logs()

    # The same world in a new game.
    r = Steps()
    r.boot()
    # The machines of the save are on the player's stage with the first word from the server.
    r.said.append("scene started with 6 things in sight")
    r.use(0)
    r.shot("18_reload_lathe.png")
    r.see("title", "Manual Lathe")
    r.see("row.Status", "Waiting for stock")
    r.see("row.Part", "Shaft")
    r.see("row.Parts made", "1")
    r.hover(slot(6))
    r.see("tip.wear", "Wear: 1/40")
    r.shot("19_reload_insert_tooltip.png")
    r.cmd("/item replace entity @p container.2 from block 10 -60 10 container.0")
    r.wait(6)
    r.expect("if items entity @p container.2 indcomplex:shaft", "CHEST_BACK:shaft")
    r.wait()
    for i, grade in [(8, ""), (2, "B"), (4, "B"), (6, "A")]:
        r.hover(own(i))
        r.tip("Shaft", grade=grade)
    r.shot("23_reload_grades_player_chest_drop.png")
    # Grade A onto grade B: they change places and never become one stack.
    r.click(own(6))
    r.click(own(4))
    r.click(own(6))
    for i, grade in [(4, "A"), (6, "B")]:
        r.hover(own(i))
        r.tip("Shaft", grade=grade)
    r.shot("24_reload_diff_grade_not_stacked.png")
    r.close()
    blocks(r, "RELOAD_BLOCK")
    for item in ("shaft", "steel_ingot"):
        r.expect(f"if items entity @p container.* indcomplex:{item}", f"RELOAD_ITEM:{item}")
    r.use(13)
    r.shot("20_reload_smelter.png")
    r.see("title", "Crucible Furnace")
    r.close()
    r.cmd("/setblock 9 -60 4 air")
    r.wait()
    gone = ["9 -60 4 indcomplex:manual_mill"] + [f"{p} indcomplex:machine_part" for p in ("8 -60 4", "9 -59 4", "10 -60 4", "9 -60 5")]
    r.expect(" ".join(f"unless block {b}" for b in gone), "GONE:manual_mill")
    r.shot("21_reload_after_break.png")
    r.logs()
    return scenario("mod_proof", "Industrial Complex live machines, UI, save and reload proof", t, r)


def build_perf():
    t = Steps()
    t.boot()
    for c in ("/gamemode survival @p", "/tick rate 200", "/forceload add -16 0 64 48"):
        t.cmd(c)
    t.wait(5)
    for i in range(200):
        t.cmd(f"/setblock {i % 20 * 3} -60 {4 + i // 20 * 3} indcomplex:manual_lathe")
        if i % 12 == 11:
            t.wait(4)
    t.wait(10)
    t.expect("if block 0 -60 4 indcomplex:manual_lathe", "PERF_BLOCK:0")
    t.expect("if block 57 -60 31 indcomplex:manual_lathe", "PERF_BLOCK:last")
    t.use(0)
    t.wait(120)
    t.shot("01_200_machines_screen.png")
    t.wait(40)
    t.logs()
    return scenario("mod_perf", "Industrial Complex 200 machine tick/frame timing", t)


def attribute(items, name):
    """What these items add up to in an attribute, from the table."""
    parts = [p.split("=") for i in items for p in ITEMS[i]["attributes"].split("|")]
    return sum(float(v.split(":")[0]) for k, v in parts if k == "generic." + name)


def build_content():
    t = Steps()
    t.boot()
    for c in ("/gamemode creative @p", "/tick rate 100", "/forceload add -32 0 48 64", "/scoreboard objectives add ic dummy"):
        t.cmd(c)
    # The game refuses to read a list with an id it does not know, so the marker means that all are there.
    for kind, ids, check in (
            ("BLOCKS", list(BLOCKS), lambda some: {"condition": "location_check", "predicate": {"block": {"blocks": some}}}),
            ("ITEMS", list(ITEMS), lambda some: {"condition": "match_tool", "predicate": {"items": some}})):
        for i in range(0, len(ids), 100):  # a command may be 4096 bytes long
            some = ["indcomplex:" + x for x in ids[i:i + 100]]
            test = {"condition": "inverted", "term": check(some)}
            t.expect("if predicate " + json.dumps(test, separators=(",", ":")), f"{kind}:{i + len(some)}")
    for mat in ("aluminum", "steel", "exo"):
        worn = [f"{mat}_{p}" for p in ("helmet", "chestplate", "leggings", "boots")]
        for part, item in zip(("head", "chest", "legs", "feet"), worn):
            t.cmd(f"/item replace entity @p armor.{part} with indcomplex:{item}")
        t.cmd(f"/item replace entity @p weapon.mainhand with indcomplex:{'inconel' if mat == 'exo' else mat}_sword")
        t.ticks(8)
        sword = [f"{'inconel' if mat == 'exo' else mat}_sword"]
        for name, have in (("armor", attribute(worn, "armor")), ("armor_toughness", attribute(worn, "armor_toughness")),
                           ("knockback_resistance", attribute(worn, "knockback_resistance")), ("attack_damage", 1 + attribute(sword, "attack_damage"))):
            t.cmd(f"/execute store result score @p ic run attribute @p minecraft:{name} get 10")
            t.expect(f"if score @p ic matches {int(have * 10 + 0.01)}", f"WORN:{mat}:{name}")
        # Out of the player's own eyes, round the back, then from the front; a third press goes back.
        t.stand(0.5, -60.0, 1.5, 0.0)
        for name in ("back", "front", None):
            t.act(type="key", key="F5", action="tap")
            t.wait(20)
            if name:
                t.shot(f"01_{mat}_worn_{name}.png")
    plain = [b for b in BLOCKS if "facing" not in BLOCKS[b]["default"] or BLOCKS[b]["shape"] == "full"]
    plain += [b for b in BLOCKS if b not in plain]
    for i, b in enumerate(plain):
        t.cmd(f"/setblock {i % 40 - 20} {-60 + i // 240 * 6} {2 + i % 240 // 40 * 3 + i // 240 * 18} indcomplex:{b}")
        if i % 100 == 99:
            t.wait(4)
    t.wait(20)
    t.cmd("/gamemode spectator @p")
    for n, z, y in ((1, 0, -55), (2, 18, -49), (3, 36, -43)):
        t.act(type="teleport", x=-10.0, y=y, z=z - 4.5, yaw=0.0, pitch=32.0)
        t.wait(30)
        t.shot(f"02_blocks_{n}_left.png")
        t.act(type="teleport", x=10.0, y=y, z=z - 4.5, yaw=0.0, pitch=32.0)
        t.wait(30)
        t.shot(f"02_blocks_{n}_right.png")
    t.logs()
    return scenario("content_proof", "Every block and item, armor, weapons and creative tabs", t)


def build_tablet():
    def typed(t, text):
        """A command as a player types it, in the chat."""
        t.act(type="key", key="T", action="tap")
        t.wait(10)
        t.act(type="type_text", text=text)
        t.wait(4)
        t.act(type="key", key="enter", action="tap")
        t.ticks(6)
        t.wait(20)

    def fill(t, field, text):
        t.click(field)
        t.act(type="type_text", text=text)
        t.wait(4)
        t.act(type="key", key="enter", action="tap")
        t.wait(14)

    def tap(t):
        t.act(type="click", x=320, y=180, button=1, action="tap", space="gui")
        t.ticks(6)
        t.wait(20)

    t = Steps()
    t.boot()
    t.cmd("/gamemode survival @p")
    t.ticks(60)
    t.expect("if items entity @p container.* indcomplex:tablet", "KIT:tablet")
    t.cmd("/clear @p")
    t.cmd("/item replace entity @p weapon.mainhand with indcomplex:tablet 1")
    t.stand(0.5, -60.0, 1.5, -70.0)
    tap(t)
    t.see("title", "Tablet")
    for app in ("Guide", "Market", "Bank", "Shares", "News", "Shop floor", "Report"):
        t.see("tile." + app)
    t.shot("01_home.png")
    for app, title in (("Market", "Industrial Exchange"), ("News", "The Industrial Times"), ("Shop floor", "Shop floor"), ("Guide", "Guide")):
        t.click("tile." + app)
        t.see("title", title)
        t.shot(f"02_{app.replace(' ', '_').lower()}.png")
        t.click("back")
        t.see("title", "Tablet")
    t.click("tile.Guide")
    t.click("tab.1")
    t.shot("03_book.png")
    fill(t, "f.11.0", "manual lathe")
    t.see("title", "Guide: Manual Lathe")
    t.shot("04_page.png")
    t.click("back")
    t.click("tile.Report")
    fill(t, "f.15.0", "the lathe makes no sound")
    t.shot("05_reported.png")
    t.close()
    # Placed by hand, so the guide's step pays: $1,000 becomes $1,100.
    t.cmd("/item replace entity @p weapon.mainhand with indcomplex:manual_lathe 1")
    t.stand(0.5, -60.0, 1.5, 35.0)
    tap(t)
    t.expect("unless items entity @p weapon.mainhand indcomplex:manual_lathe", "PLACED:manual_lathe")
    t.wait(10)
    t.shot("06_step_paid.png")
    t.cmd("/setblock 6 -60 4 indcomplex:shop_computer")
    t.stand(6.5, -60.0, 1.5, 20.0)
    tap(t)
    t.see("title", "Shop computer")
    t.see("row.Working", "0 of 1")
    t.shot("07_computer.png")
    t.close()
    typed(t, "/guide steel ingot")
    t.see("title", "Guide: Steel Ingot")
    t.shot("08_typed_guide.png")
    t.close()
    typed(t, "/bug typed in the chat")
    t.shot("09_typed_bug.png")
    typed(t, "/time set noon")
    t.shot("10_command_of_the_game.png")
    t.act(type="save_world", flush=True)
    t.wait(60)
    t.logs()

    r = Steps()
    r.boot()
    r.ticks(30)
    r.cmd("/item replace entity @p weapon.mainhand with indcomplex:tablet 1")
    r.stand(0.5, -60.0, 1.5, -70.0)
    tap(r)
    r.click("tile.Market")
    r.see("row.Your money", "$1,100")
    r.click("back")
    r.click("tile.Guide")
    r.shot("11_steps_kept.png")
    r.click("back")
    r.click("tile.Report")
    r.shot("12_reports_kept.png")
    r.close()
    r.logs()
    return scenario("tablet_proof", "The tablet, its apps, paid steps and typed commands", t, r)


def write(sc):
    with open(os.path.join(SCEN, sc["id"] + ".json"), "w", encoding="utf-8", newline="\n") as f:
        json.dump(sc, f, ensure_ascii=False, separators=(",", ":"))
        f.write("\n")
    print(f"{sc['id']}: {len(sc['steps'])} steps, {len(sc.get('reload_steps', []))} after the relaunch")


if __name__ == "__main__":
    write(build_proof())
    write(build_perf())
    write(build_content())
    write(build_tablet())
