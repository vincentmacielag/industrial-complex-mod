#!/usr/bin/env python3
"""Writes tools/live/scenarios/space_proof.json: a new player builds a Heron from its parts, tests it, rides it to
orbit, lands on the Moon, walks there with little weight, and comes home. Then the same world after a restart."""
import csv
import pathlib

from gen_mod_proof import Steps, scenario, write

ROOT = pathlib.Path(__file__).resolve().parents[2]
DELIVER, FUEL, TEST, GO, GANTRY, MOON, HOME, DROP = "b.11.0.0", "b.14.0.0", "b.17.0.0", "b.18.0.0", "b.26", "b.28.0.0", "b.23.0.0", "b.25.0.0"
SUIT = [("feet", "space_suit_boots"), ("legs", "space_suit_legs"), ("chest", "space_suit_torso"), ("head", "space_helmet")]
SITE = [("launch_mount", 0), ("crew_gantry", 4), ("flight_console", 8), ("tracking_dish", 12), ("propellant_tank", 16),
        ("propellant_tank", 20), ("landing_pad", 40)]


def aim(item):
    """A pad is two pixels high: the usual look goes over it."""
    return 27.0 if item == "landing_pad" else 20.0


def give(t, items):
    for item, count in items:
        t.cmd(f"/give @p indcomplex:{item} {count}")
    t.wait(6)


def sprint(t, ticks):
    """A long wait at up to 250 ticks a second, in pieces that stay under the rig's time limit."""
    t.cmd("/tick rate 250")
    while ticks > 0:
        t.ticks(min(ticks, 1500))
        ticks -= 1500
    t.cmd("/tick rate 20")
    t.wait(10)


def gallery(t, name):
    """A picture without the chat: its lines are gone ten seconds after the last one."""
    t.ticks(230)
    t.wait(20)
    t.shot(name)


def hop(t, parts):
    """A Cricket flies with nobody aboard, seen from 60 blocks away: who rides a Heron is in orbit from liftoff on."""
    for item, x in (("launch_mount", -20), ("landing_pad", -46)):
        t.cmd(f"/setblock {x} -60 4 indcomplex:{item}")
        t.wait(10)
        t.use(x, aim(item))
        if item == "launch_mount":
            t.close()
    t.cmd("/clear @p")
    give(t, parts + [("liquid_oxygen", 2), ("jet_fuel_barrel", 1)])
    t.use(-20)
    t.click(DELIVER)
    t.click("b.13.0.0")
    t.close()
    sprint(t, 500)
    t.use(-20)
    t.click(FUEL)
    t.ticks(10)
    t.wait(20)
    sure(t, GO)
    t.close()
    t.stand(-19.5, -60.0, -56.0, -18.0)
    t.ticks(210)
    for i in range(4):
        t.ticks(55)
        t.shot(f"18_climb_{i}.png")
    sprint(t, 900)
    t.shot("19_landed.png")


def sure(t, node):
    """A button that asks first."""
    t.click(node)
    t.click(node)


def in_hand(t, item):
    """Uses an item in the air."""
    t.cmd(f"/item replace entity @p weapon.mainhand with indcomplex:{item} 1")
    t.stand(0.5, -60.0, 1.5, -70.0)
    t.act(type="click", x=320, y=180, button=1, action="tap", space="gui")
    t.ticks(6)
    t.wait(20)


def standings(t, shot):
    """What the nations think of the player, for the eye: the number is in no label. Tarnfell has to stay at -2."""
    in_hand(t, "tablet")
    t.click("tile.Nations")
    t.see("title", "Nations")
    t.shot(shot)
    t.close()


def pad_crew(t, upper):
    """Two hired pad hands take the upper stage's parts out of a chest, fit them for a job, and start the assembly."""
    chest = "24 -60 4"
    t.cmd(f"/setblock {chest} minecraft:chest")
    for i, (item, count) in enumerate(upper):
        t.cmd(f"/item replace block {chest} container.{i} with indcomplex:{item} {count}")
    t.expect(f"if items block {chest} container.* indcomplex:rocket_engine", "CREW:chest_full")
    t.use(24)
    t.shot("01b_chest.png")
    t.act(type="key", key="escape", action="tap")
    t.wait(20)
    t.use(8)
    t.click("tab.1")
    t.click("l.24.1")
    t.close()
    in_hand(t, "task_tablet")
    t.click("b.80.0.0")
    t.act(type="scroll", x=320, y=200, dy=-60, space="gui")
    t.wait(20)
    t.click("b.72.6.0")
    t.click("b.72.6.0")
    t.shot("01c_staff.png")
    t.close()
    t.ticks(450)
    t.expect(f"unless items block {chest} container.* *", "CREW:chest_empty")
    t.use(8)
    t.click("tab.5")
    t.shot("01d_crew.png")
    # Without a job the crew leaves the rest of the site to the player.
    t.click("tab.1")
    sure(t, DROP)
    t.ticks(10)
    t.close()


def base_cargo(t):
    """From the console on the Earth: a cargo ship with a habitat, a solar array and two robots."""
    t.cmd("/setblock 28 -60 4 indcomplex:moon_console")
    t.cmd("/indc money give @p 100000")
    t.cmd("/clear @p")
    give(t, [("hab_kit", 1), ("power_kit", 1), ("lunar_builder_robot", 2)])
    t.use(28)
    t.see("title", "Moon base of MarrowE2E")
    t.click("b.30.0.0")
    sure(t, "b.32.0.0")
    t.shot("01e_cargo.png")
    t.close()


def base_build(t):
    """The ship is down: both modules are ordered and two technicians hired."""
    t.use(28)
    t.click("b.35.0.0")
    t.click("b.38.0.0")
    t.click("b.38.0.0")
    t.shot("03b_base_ordered.png")
    t.close()


def base_seen(t):
    """The finished base from outside, its two technicians, and its inside with bunks, lockers and the table."""
    moon = "in indcomplex:moon if block"
    spot = "/execute in indcomplex:moon run tp @p"
    t.cmd(f"{spot} 99985.5 65 99994.5 -130 -5")
    gallery(t, "20_base.png")
    t.expect(f"{moon} 100000 65 99986 indcomplex:moon_airlock", "BASE:door")
    t.expect(f"{moon} 100002 68 99984 indcomplex:moon_lamp", "BASE:roof")
    t.expect(f"{moon} 100002 65 99983 indcomplex:moon_fitting", "BASE:table")
    t.expect(f"{moon} 100000 66 99962 indcomplex:moon_solar", "BASE:power")
    t.cmd(f"{spot} 100000.5 65 99980.6 0 12")
    gallery(t, "21_technicians.png")
    t.cmd(f"{spot} 100002.5 65 99985.4 135 12")
    gallery(t, "22_base_inside.png")


# What the game works out for a player: (attribute, times, in each world)
WEIGHT = [("gravity", 10000, {"overworld": 800, "orbit": 120, "moon": 136}), ("safe_fall_distance", 10, {"overworld": 30, "orbit": 30, "moon": 176}),
          ("fall_damage_multiplier", 100, {"overworld": 100, "orbit": 100, "moon": 17})]


def rover(t):
    """On the Moon: set down, boarded from its side, driven, left again."""
    car = "@e[type=indcomplex:planetary_rover,distance=..3]"
    spot = "/execute in indcomplex:moon run tp @p"
    t.cmd("/item replace entity @p weapon.mainhand with indcomplex:planetary_rover")
    t.cmd(f"{spot} 99985.5 65 99980.5 0 25")
    t.wait(20)
    t.act(type="click", x=320, y=180, button=1, action="tap", space="gui")
    t.ticks(20)
    t.expect(f"in indcomplex:moon positioned 99985.5 65 99984 if entity {car}", "MOON:rover")
    t.cmd(f"{spot} 99989.5 65 99981.0 50 12")
    gallery(t, "10b_rover.png")
    t.cmd(f"{spot} 99988.2 65 99984.0 90 20")
    t.wait(20)
    t.act(type="click", x=320, y=180, button=1, action="tap", space="gui")
    t.ticks(10)
    t.expect("as @p on vehicle if entity @s[type=indcomplex:planetary_rover]", "MOON:aboard")
    t.act(type="key", key="w", action="down")
    t.ticks(50)
    t.shot("10c_rover_drives.png")
    t.act(type="key", key="w", action="up")
    t.expect("in indcomplex:moon positioned 99985.5 65 99984 if entity @p[distance=6..60]", "MOON:drove")
    # It rolls to a stop first, or it would roll on without its driver.
    t.ticks(80)
    t.act(type="key", key="shiftleft", action="down")
    t.ticks(6)
    t.act(type="key", key="shiftleft", action="up")
    t.ticks(10)
    t.cmd("/scoreboard players set aboard ic 0")
    t.cmd("/execute as @p on vehicle run scoreboard players set aboard ic 1")
    t.expect("as @p at @s if score aboard ic matches 0 if entity @e[type=indcomplex:planetary_rover,distance=..5]", "MOON:got_out")


def weight(t, marker, dim):
    """The player is in that world, and falls as one does there."""
    t.expect(f"as @p at @s if dimension {dim}", f"{marker}:there")
    for name, times, worth in WEIGHT:
        n = worth[dim.split(":")[1]]
        t.cmd("/scoreboard players set w ic -1")
        t.cmd(f"/execute store result score w ic run attribute @p minecraft:{name} get {times}")
        t.expect(f"if score w ic matches {n - 1}..{n}", f"{marker}:{name}")


def build():
    with open(ROOT / "data/space/kits.tsv", encoding="utf-8", newline="") as f:
        rows = list(csv.DictReader(f, delimiter="\t"))
    kits, small = ([r for r in rows if r["rocket"] == name] for name in ("heron", "cricket"))
    t = Steps()
    t.boot()
    for c in ("/gamemode survival @p", "/clear @p", "/scoreboard objectives add ic dummy", "/forceload add -48 -48 63 63"):
        t.cmd(c)
    for item, x in SITE:
        t.cmd(f"/setblock {x} -60 4 indcomplex:{item}")
    t.wait(10)
    for item, x in SITE:
        t.use(x, aim(item))
        if item in ("launch_mount", "flight_console", "crew_gantry"):
            t.close()
    t.use(0)
    t.click("tab.1")
    body, upper = ([p.rsplit(":", 1) for p in kit["items"].split(" ")] for kit in kits)
    give(t, body)
    t.click(DELIVER)
    t.shot("01_parts.png")
    t.close()
    pad_crew(t, upper)
    base_cargo(t)
    sprint(t, 8500)
    t.stand(6.5, -60.0, -26.5, -14.0)
    gallery(t, "02_heron_on_mount.png")
    give(t, [("liquid_oxygen", 64), ("jet_fuel_barrel", 16)])
    t.use(0)
    t.click(FUEL)
    t.ticks(10)
    t.wait(20)
    t.click(TEST)
    t.ticks(20)
    t.wait(20)
    t.shot("03_static_fire.png")
    t.close()
    sprint(t, 1300)
    base_build(t)

    t.cmd("/clear @p")
    give(t, [("crew_capsule", 1), ("moon_lander", 1), ("liquid_oxygen", 180), ("liquid_methane", 50)])
    t.use(4)
    for button in (1, 2, 3, 4):
        t.click(f"{GANTRY}.{button}.0")
    t.shot("04_gantry.png")
    t.close()
    t.use(0)
    t.shot("05_ready.png")
    sure(t, GO)
    t.close()
    t.stand(4.5, -60.0, -26.5, -14.0)
    t.shot("06_countdown.png")
    t.ticks(210)
    for i in range(3):
        t.shot(f"07_liftoff_{i}.png")
        t.ticks(25)
    sprint(t, 900)
    weight(t, "ORBIT", "indcomplex:orbit")
    t.expect("in indcomplex:orbit if block 3 129 0 indcomplex:cabin_panel", "ORBIT:cabin")
    gallery(t, "08_orbit.png")
    # Long enough for the base, also when a robot jams half way.
    sprint(t, 12000)
    for slot, item in SUIT:
        t.cmd(f"/item replace entity @p armor.{slot} with indcomplex:{item} 1")
    t.cmd("/execute in indcomplex:orbit run tp @p 1.5 129 0.5 -90 36")
    t.ticks(6)
    t.wait(20)
    t.act(type="click", x=320, y=180, button=1, action="tap", space="gui")
    t.ticks(6)
    t.wait(20)
    t.shot("09_panel.png")
    sure(t, MOON)
    t.close()
    sprint(t, 900)

    weight(t, "MOON", "indcomplex:moon")
    moon = "in indcomplex:moon if block"
    t.expect(f"{moon} 100000 64 100010 indcomplex:moon_regolith", "MOON:ground")
    t.expect(f"{moon} 100000 40 100010 indcomplex:moon_rock", "MOON:rock")
    t.expect(f"{moon} 100000 0 100010 minecraft:bedrock", "MOON:bedrock")
    t.expect(f"{moon} 100000 65 100010 minecraft:air", "MOON:sky")
    t.expect(f"{moon} 100004 65 100000 indcomplex:lander_descent", "MOON:lander")
    gallery(t, "10_moon.png")
    t.cmd("/execute in indcomplex:moon run tp @p 99985.5 65 99980.5 -45 -5")
    t.wait(40)
    gallery(t, "11_lander_from_afar.png")
    # Held up, or they would fall while the chat goes away. The two pictures, five seconds apart, show whether ground that
    # is missing was only late.
    t.cmd("/execute in indcomplex:moon run setblock 100090 89 100090 minecraft:barrier")
    t.cmd("/execute in indcomplex:moon run tp @p 100090.5 90 100090.5 135 15")
    t.s.append({"method": "POST", "path": "/wait", "body": {"idle": True, "timeout_ms": 120000}})
    gallery(t, "12_hills.png")
    for x, z in ((100090, 100090), (100074, 100074), (100058, 100090), (100090, 100058), (100026, 100090), (100090, 100026)):
        t.expect(f"in indcomplex:moon if loaded {x} 64 {z}", f"MOON:loaded_{x}_{z}")
        t.expect(f"in indcomplex:moon unless block {x} 40 {z} minecraft:air", f"MOON:filled_{x}_{z}")
    gallery(t, "12_hills_later.png")
    rover(t)
    base_seen(t)
    # Nobody dies on the Moon: whoever would, wakes in their own habitat with everything they carry.
    t.cmd("/scoreboard objectives add died deathCount")
    t.cmd("/give @p indcomplex:lunar_ice 3")
    t.cmd("/kill @p")
    t.ticks(40)
    t.wait(40)
    weight(t, "SAVED", "indcomplex:moon")
    t.expect("in indcomplex:moon positioned 100000 65 99982 if entity @p[distance=..4]", "SAVED:habitat")
    t.expect("unless score @p died matches 1..", "SAVED:alive")
    t.expect("if items entity @p container.* indcomplex:lunar_ice", "SAVED:things")
    t.shot("13_saved.png")
    # Home through the lander's hatch.
    t.cmd("/execute in indcomplex:moon run tp @p 100002.0 65 100000.5 -90 28")
    t.wait(20)
    t.act(type="click", x=320, y=180, button=1, action="tap", space="gui")
    t.ticks(6)
    t.wait(20)
    t.see("title", "Moon Lander")
    t.shot("13b_lander_page.png")
    sure(t, HOME)
    t.ticks(40)
    t.wait(40)
    weight(t, "HOME", "minecraft:overworld")
    t.expect("unless score @p died matches 1..", "HOME:alive")
    standings(t, "16_standings.png")
    hop(t, [p.rsplit(":", 1) for p in small[0]["items"].split(" ")])
    # Up there again, where only staff may be without a flight, and out of the game.
    t.cmd("/gamemode creative @p")
    t.cmd("/execute in indcomplex:moon run tp @p 99995.5 65 99995.5")
    t.ticks(3)
    weight(t, "AGAIN", "indcomplex:moon")
    # A server setting changed by command is still there after the restart, out of its file.
    t.cmd("/indc set space.offersPerDay 5")
    t.said.append("space.offersPerDay is now 5.")
    t.act(type="save_world", flush=True)
    t.wait(60)
    t.logs()

    a = Steps()
    a.boot()
    a.ticks(60)
    a.wait(20)
    weight(a, "BACK", "minecraft:overworld")
    a.cmd("/indc set space.offersPerDay")
    a.said.append("space.offersPerDay = 5 (default 3")
    a.wait(20)
    a.shot("14_back_on_the_ground.png")
    a.use(0)
    a.see("title", "Launch Mount of MarrowE2E")
    a.shot("15_mount_after.png")
    a.close()
    standings(a, "17_standings_after.png")
    a.logs()
    return scenario("space_proof", "To orbit, the Moon and home", t, a)


if __name__ == "__main__":
    write(build())
