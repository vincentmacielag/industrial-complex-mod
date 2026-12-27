#!/usr/bin/env python3
"""Writes the live scenarios move_drive (a car), move_rides (every ride), move_cabins (every driver's seat),
move_army (guns and crews), move_loads (forks, a helicopter's cable, a tank's own turret), move_pilots (jet, plane, boat, submarine, tank)
move_dealer (a showroom) and move_rules (rows V4 V6 V11 V12 V16 F9 F10 F11 K1 of spec/parity.md): a player puts them down with
real clicks, drives them and gets out, in the real game."""
import csv, json, math, os

HERE = os.path.dirname(os.path.abspath(__file__))
steps, marks = [], []
with open(os.path.join(HERE, "..", "..", "data", "move", "vehicles.tsv"), encoding="utf-8") as f:
    WIDTH = {r["id"]: float(r["width"]) for r in csv.DictReader(f, delimiter="\t", quoting=csv.QUOTE_NONE)}


def wait(ticks):
    steps.append({"method": "POST", "path": "/wait", "body": {"ticks": ticks, "timeout_ms": 90000}})


def cmd(text):
    steps.append({"type": "cmd", "text": "/" + text})


def act(**a):
    steps.append({"type": "act", "action": a})


def key(k, action):
    act(type="key", key=k, action=action)


def hold(ticks, *keys):
    for k in keys:
        key(k, "down")
    wait(ticks)
    for k in keys:
        key(k, "up")


def shot(name):
    steps.append({"type": "screenshot", "save": name + ".png", "non_blank": True})


def expect(name, condition):
    """The game itself says MOVE:name when the condition holds; a run without it fails."""
    cmd("execute %s run say MOVE:%s" % (condition, name))
    marks.append("MOVE:" + name)


def go(x, z, yaw, pitch):
    act(type="teleport", x=x, y=-60.0, z=z, yaw=yaw, pitch=pitch)
    wait(10)


def right_click():
    act(type="click", x=320, y=180, button=1, action="tap", space="gui")
    wait(12)


def beside(vehicle, x, z):
    """Stands at its side, near enough for the narrowest; from behind a click would open the trunk."""
    go(x + WIDTH[vehicle] / 2 + 1.4, z, 90.0, 30.0)


def turned(when):
    """Notes which way the player looks and the car points."""
    cmd("execute store result score view_%s turn run data get entity @p Rotation[0] 10" % when)
    cmd("execute store result score car_%s turn run data get entity %s Rotation[0] 10" % (when, CAR))


CAR = "@e[type=indcomplex:car_sedan,limit=1,sort=nearest]"

def begin():
    steps.clear()
    marks.clear()
    steps.append({"method": "POST", "path": "/wait", "body": {"splash_done": True, "timeout_ms": 45000}})
    steps.append({"method": "POST", "path": "/wait", "body": {"state_eq": {"field": "in_world", "value": True}, "timeout_ms": 45000}})
    wait(10)
    # Whatever ran before may have left another speed.
    cmd("tick rate 20")
    cmd("gamemode survival @p")


def write(name, title, **more):
    doc = {"version": 1, "id": name, "title": title, "java_version": 25, "mods": [],
           "mc_versions": ["26.4.1"], "viewport": [1280, 720], "gui_scale": 2, "timeout_ms": 300000,
           "world": {"name": name, "preset": "superflat", "time": 6000, "weather": "clear", "difficulty": "peaceful"},
           "env": {"ALSOFT_DRIVERS": "null"}, "steps": steps, "assertions": [{"type": "state_eq", "field": "trap_count", "value": 0}],
           "markers_steps": marks, **more}
    open(os.path.join(HERE, "..", "live", "scenarios", name + ".json"), "w", encoding="utf-8", newline="\n").write(json.dumps(doc) + "\n")


begin()
cmd("item replace entity @p weapon.mainhand with indcomplex:car_sedan")
# The crosshair meets the ground 3.5 blocks ahead.
go(0.5, 0.5, 0.0, 25.0)
right_click()
wait(15)
expect("placed", "positioned 0.5 -60 4 if entity @e[type=indcomplex:car_sedan,distance=..1]")
expect("item_used", "unless items entity @p weapon.mainhand indcomplex:car_sedan")
go(3.2, 4.0, 90.0, 20.0)
shot("move_1_parked")
right_click()
expect("aboard", "as @p on vehicle if entity @s[type=indcomplex:car_sedan]")
shot("move_2_aboard")
hold(60, "w")
expect("drove", "as @p on vehicle at @s positioned 0.5 -60 4.5 if entity @s[distance=12..80]")
expect("car_with_driver", "as @p at @s if entity @e[type=indcomplex:car_sedan,distance=..2]")
shot("move_3_driving")
hold(4, "f5")
hold(20, "w")
shot("move_3_from_the_seat")
hold(4, "f5")
wait(4)
hold(4, "f5")
hold(30, "space")
cmd("scoreboard objectives add turn dummy")
turned("a")
hold(40, "w", "d")
hold(30, "space")
turned("b")
for who in ("view", "car"):
    # How far it turned, in tenths of a degree.
    cmd("scoreboard players operation %s_b turn -= %s_a turn" % (who, who))
cmd("scoreboard players operation view_b turn -= car_b turn")
cmd("scoreboard players add view_b turn 1800")
cmd("scoreboard players set full turn 3600")
cmd("scoreboard players operation view_b turn %= full turn")
cmd("scoreboard players operation car_b turn %= full turn")
expect("car_turned", "if score car_b turn matches 300..3300")
expect("view_turned_with_car", "if score view_b turn matches 1780..1820")
expect("turned_right", "if entity @e[type=indcomplex:car_sedan,y_rotation=8..179]")
shot("move_4_turned")
hold(5, "h")
hold(40, "space")
cmd("data get entity @p Pos")
# Into a wall: the car stops at it.
cmd("execute as %s at @s run fill ^-4 ^ ^6 ^4 ^3 ^8 minecraft:stone" % CAR)
cmd("execute as %s at @s run summon minecraft:marker ^ ^ ^6 {Tags:[\"wall\"]}" % CAR)
wait(4)
hold(80, "w")
expect("stopped_by_wall", "as %s at @s if entity @e[type=minecraft:marker,tag=wall,distance=..3.5]" % CAR)
shot("move_5_wall")
hold(6, "shiftleft")
wait(20)
expect("got_out", "as @p at @s unless entity @e[type=indcomplex:car_sedan,distance=..1.2] if entity @e[type=indcomplex:car_sedan,distance=..4]")
cmd("execute as @p on vehicle run say MOVE_BAD:still_riding")
cmd("data get entity @p Pos")
cmd("data get entity %s Pos" % CAR)
shot("move_6_out")
# At a pump: the bar says how much went in and what it cost.
cmd("execute as %s at @s run setblock ^3 ^ ^ indcomplex:fuel_pump" % CAR)
cmd("execute as %s at @s run tp @p ^5 ^ ^ facing ^3 ^-1 ^" % CAR)
wait(10)
right_click()
shot("move_7_fuel")

write("move_drive", "a car is placed, driven, steered, stopped by a wall and left")

begin()
cmd("item replace entity @p weapon.mainhand with indcomplex:motorcycle")
go(0.5, 0.5, 0.0, 25.0)
right_click()
wait(15)
expect("bike_placed", "positioned 0.5 -60 4 if entity @e[type=indcomplex:motorcycle,distance=..1]")
cmd("item replace entity @p weapon.mainhand with minecraft:red_dye")
go(2.4, 4.0, 90.0, 30.0)
right_click()
expect("bike_painted", "unless items entity @p weapon.mainhand minecraft:red_dye")
shot("rides_1_bike")
right_click()
expect("bike_aboard", "as @p on vehicle if entity @s[type=indcomplex:motorcycle]")
hold(60, "w")
expect("bike_drove", "as @p on vehicle at @s positioned 0.5 -60 4.5 if entity @s[distance=12..80]")
shot("rides_2_riding")
hold(6, "shiftleft")
wait(20)
# A pool, and a jet ski set on it by looking at the water.
cmd("fill 80 -63 -20 110 -61 60 minecraft:water")
wait(10)
cmd("fill 94 -61 -1 96 -61 1 minecraft:stone")
cmd("item replace entity @p weapon.mainhand with indcomplex:jet_ski")
go(95.5, 0.5, 0.0, 25.0)
right_click()
wait(15)
expect("ski_placed", "positioned 95.5 -61 4 if entity @e[type=indcomplex:jet_ski,distance=..2]")
shot("rides_3_ski")
go(95.5, 1.6, 0.0, 35.0)
right_click()
expect("ski_aboard", "as @p on vehicle if entity @s[type=indcomplex:jet_ski]")
hold(40, "w")
expect("ski_drove", "as @p on vehicle at @s positioned 95.5 -61 4 if entity @s[distance=12..80]")
shot("rides_4_afloat")
hold(6, "shiftleft")
wait(20)
cmd("fill 103 -61 -1 105 -61 1 minecraft:stone")


def ride(name, vehicle, x, floor):
    """Puts one down, looks at it, gets in and drives off."""
    here = "[type=indcomplex:%s,distance=..2.5]" % vehicle
    cmd("item replace entity @p weapon.mainhand with indcomplex:" + vehicle)
    go(x, 0.5, 0.0, 25.0)
    right_click()
    wait(15)
    expect(name + "_placed", "positioned %s %s 4 if entity @e%s" % (x, floor, here))
    shot("rides_%s_1" % name)
    if floor == -60:
        beside(vehicle, x, 4.0)
    right_click()
    expect(name + "_aboard", "as @p on vehicle if entity @s[type=indcomplex:%s]" % vehicle)
    hold(60, "w")
    expect(name + "_drove", "as @p on vehicle at @s positioned %s %s 4 if entity @s[distance=12..90]" % (x, floor))
    shot("rides_%s_2" % name)
    hold(6, "shiftleft")
    wait(20)


ride("submarine", "salvage_submarine", 104.5, -61)
ride("dirtbike", "dirt_bike", -39.5, -60)
ride("racecar", "race_car", -59.5, -60)
ride("kart", "go_kart", -79.5, -60)
write("move_rides", "a motorcycle is painted and ridden, a jet ski, submarine, dirt bike, race car and kart are put down and driven")

# The view ahead from every driver's seat, each vehicle 40 blocks from the next.
begin()
LAND = ["car_sedan", "car_hatchback", "car_sports", "car_police", "car_pickup", "car_van", "car_box_truck", "pickup_truck", "forklift", "apc", "tank",
        "go_kart", "race_car", "motorcycle", "dirt_bike", "helicopter", "attack_helicopter", "transport_helicopter", "heavy_lift_helicopter",
        "fighter_jet", "stealth_jet", "civil_plane", "private_jet", "passenger_airliner"]
WATER = ["jet_ski", "salvage_submarine", "patrol_boat", "gunboat", "cargo_freighter"]
for n, vehicle in enumerate(LAND + WATER):
    x, z, floor = 0.5 + 40 * (n % 6), 0.5 + 80 * (n // 6), -60
    if vehicle in WATER:
        floor = -61
        go(x, z, 0.0, 25.0)
        cmd("fill %d -63 %d %d -61 %d minecraft:water" % (x - 14, z + 1, x + 14, z + 34))
    cmd("item replace entity @p weapon.mainhand with indcomplex:" + vehicle)
    go(x, z, 0.0, 25.0)
    wait(30)
    right_click()
    wait(15)
    expect("cabin_%s_placed" % vehicle, "positioned %s %s %s if entity @e[type=indcomplex:%s,distance=..9]" % (x, floor, z + 3.5, vehicle))
    if floor == -60:
        beside(vehicle, x, z + 3.5)
    elif WIDTH[vehicle] < 2 or vehicle == "cargo_freighter":
        cmd("setblock %d -61 %d minecraft:stone" % (x, z + 1))
        go(x, z + 1.1, 0.0, 40.0)
    right_click()
    expect("cabin_%s_aboard" % vehicle, "as @p on vehicle if entity @s[type=indcomplex:%s]" % vehicle)
    act(type="look", at=[x, floor + 2.0, z + 70], max_deg=0.0)
    wait(6)
    shot("cabin_%02d_%s" % (n + 1, vehicle))
    hold(4, "f5")
    shot("outside_%02d_%s" % (n + 1, vehicle))
    hold(4, "f5")
    hold(4, "f5")
    hold(6, "shiftleft")
    wait(12)
write("move_cabins", "the view ahead from every driver's seat")

# Guns: a tank's shell and machine gun, a jet's cannon and missile, an army's vehicles against each other and against the player.
begin()


def trigger(ticks, button):
    act(type="click", x=320, y=180, button=button, action="down", space="gui")
    wait(ticks)
    act(type="click", x=320, y=180, button=button, action="up", space="gui")
    wait(4)


def target(name, x, z):
    cmd('summon minecraft:iron_golem %s -60 %s {NoAI:1b,Tags:["%s"]}' % (x, z, name))


def hurt(name):
    """Notes whether it lost health, or is gone."""
    cmd("scoreboard players set %s life 0" % name)
    cmd("execute store result score %s life run data get entity @e[tag=%s,limit=1] Health" % (name, name))
    expect(name + "_hit", "if score %s life matches ..99" % name)


cmd("scoreboard objectives add life dummy")
for n, (vehicle, button) in enumerate((("tank", 0), ("tank", 1), ("fighter_jet", 1))):
    x, name = 0.5 + 60 * n, "%s_%d" % (vehicle, button)
    cmd("item replace entity @p weapon.mainhand with indcomplex:" + vehicle)
    go(x, 0.5, 0.0, 25.0)
    wait(20)
    right_click()
    wait(15)
    cmd("item replace entity @p weapon.mainhand with minecraft:air")
    beside(vehicle, x, 4.0)
    right_click()
    expect(name + "_aboard", "as @p on vehicle if entity @s[type=indcomplex:%s]" % vehicle)
    cmd("execute as @p on vehicle at @s run rotate @s 0 0")
    target(name, x, 40.5)
    act(type="look", at=[x, -58.5, 40.5], max_deg=0.0)
    wait(80)
    shot("army_%d_%s_aims" % (n + 1, name))
    trigger(6 if button == 0 else 60, button)
    shot("army_%d_%s_fires" % (n + 1, name))
    wait(40)
    hurt(name)
    if vehicle == "fighter_jet":
        hold(4, "v")
        wait(6)
        shot("army_4_missile")
    hold(6, "shiftleft")
    wait(20)

# Two crews of nations at war, seen from the side.
# The rig moves each further scenario of a run to a place of its own, but not our own commands: move_army has to run first.
cmd("indc army tank ostrand 240 -60 0 ironhaven")
cmd("indc army apc ironhaven 240 -60 50")
go(205.5, 25.5, -90.0, 5.0)
wait(60)
expect("army_there", "positioned 240 -60 0 if entity @e[type=indcomplex:tank,distance=..70]")
expect("apc_there", "positioned 240 -60 50 if entity @e[type=indcomplex:apc,distance=..70]")
shot("army_5_crews")
wait(200)
shot("army_6_fight")
wait(600)
shot("army_7_after")
expect("apc_beaten", "positioned 240 -60 50 unless entity @e[type=indcomplex:apc,distance=..90]")

# One that the player shoots at shoots back.
cmd("effect give @p minecraft:regeneration 1 5")
go(500.5, 0.5, 0.0, 5.0)
cmd("indc army apc ostrand 500 -60 30")
wait(60)
# A health score stays empty until the health changes, so it is asked for.
cmd("scoreboard objectives add hearts dummy")
cmd("execute store result score @p hearts run data get entity @p Health")
expect("left_alone", "if score @p hearts matches 20 positioned 500 -60 30 if entity @e[type=indcomplex:apc,distance=..60]")
cmd("execute as @e[type=indcomplex:apc,limit=1,sort=nearest,x=500,y=-60,z=30] run damage @s 5 minecraft:player_attack by @p")
wait(60)
shot("army_8_shot_at")
cmd("execute store result score @p hearts run data get entity @p Health")
expect("shot_back", "if score @p hearts matches ..19")
cmd("kill @e[type=indcomplex:apc]")
wait(20)

# A freighter's hull is boarded with a plain click.
cmd("effect give @p minecraft:instant_health 1 5")
cmd("item replace entity @p weapon.mainhand with indcomplex:cargo_freighter")
go(714.5, 0.5, 0.0, 25.0)
wait(30)
cmd("fill 700 -63 1 728 -61 40 minecraft:water")
wait(10)
right_click()
wait(15)
cmd("setblock 714 -61 1 minecraft:stone")
go(714.5, 1.6, 0.0, 40.0)
right_click()
expect("freighter_aboard", "as @p on vehicle if entity @s[type=indcomplex:cargo_freighter]")
act(type="look", at=[714.5, -47.0, 120.0], max_deg=0.0)
wait(10)
shot("army_9_freighter")
write("move_army", "a tank and a jet fire, crews of two nations fight, one shoots back at a player, and a freighter is boarded")

# What vehicles carry: a full chest on the forks and a van on the cable; and the driver's own turret from the seat.
begin()
# F5 on foot first: it did nothing in a vehicle on Christmas Day, and this tells whether that is the vehicle's fault.
hold(4, "f5")
wait(6)
shot("loads_0_f5_on_foot")
hold(4, "f5")
hold(4, "f5")


def settle(vehicle, x):
    """Puts one down with real clicks and gets in, facing south."""
    cmd("item replace entity @p weapon.mainhand with indcomplex:" + vehicle)
    go(x, 0.5, 0.0, 25.0)
    wait(20)
    right_click()
    wait(15)
    cmd("item replace entity @p weapon.mainhand with minecraft:air")
    beside(vehicle, x, 4.0)
    right_click()
    expect(vehicle + "_aboard", "as @p on vehicle if entity @s[type=indcomplex:%s]" % vehicle)


settle("forklift", 0.5)
# The forks reach 2.4 blocks ahead of its middle.
cmd("execute as @e[type=indcomplex:forklift,limit=1,sort=nearest] at @s run setblock ^ ^ ^2.4 minecraft:chest")
cmd("execute as @e[type=indcomplex:forklift,limit=1,sort=nearest] at @s run item replace block ^ ^ ^2.4 container.0 with minecraft:diamond 7")
wait(10)
shot("loads_1_chest")
hold(4, "g")
wait(10)
expect("chest_taken", "as @e[type=indcomplex:forklift,limit=1,sort=nearest] at @s unless block ^ ^ ^2.4 minecraft:chest")
shot("loads_2_on_the_forks")
hold(30, "r")
shot("loads_3_forks_up")
hold(4, "f5")
wait(10)
shot("loads_4_forks_from_the_seat")
hold(4, "f5")
hold(4, "f5")
hold(40, "f")
hold(25, "w")
hold(30, "space")
hold(4, "g")
wait(20)
expect("chest_down_full", "as @e[type=indcomplex:forklift,limit=1,sort=nearest] at @s if items block ^ ^ ^2.4 container.* minecraft:diamond[count=7]")
shot("loads_5_set_down")
hold(6, "shiftleft")
wait(20)

# The van stands where the helicopter rises from beside it, inside the reach of the hook.
cmd("item replace entity @p weapon.mainhand with indcomplex:car_van")
go(57.1, 0.5, 0.0, 25.0)
wait(20)
right_click()
wait(15)
settle("heavy_lift_helicopter", 60.5)
# Keys are let go long before the hook's reach of 18 blocks ends: it still drifts up some way.
hold(35, "r")
wait(40)
expect("took_off", "positioned 60 -60 4 unless entity @p[distance=..9]")
shot("loads_6_above")
hold(4, "g")
wait(10)
expect("van_hooked", "as @p on vehicle at @s if entity @e[type=indcomplex:car_van,distance=..9] positioned 57 -60 4 unless entity @e[type=indcomplex:car_van,distance=..4]")
shot("loads_6_hooked")
hold(20, "r")
wait(40)
expect("van_in_the_air", "positioned 57 -60 4 if entity @e[type=indcomplex:car_van,distance=..40] unless entity @e[type=indcomplex:car_van,distance=..10]")
shot("loads_7_flying")
# The nose follows the look, but not at once: for a moment the camera has the helicopter and its load from the side.
act(type="look", at=[160.5, -44.0, 4.0], max_deg=0.0)
wait(40)
act(type="look", at=[60.5, -44.0, 104.0], max_deg=0.0)
wait(2)
shot("loads_7_from_the_side")
wait(30)
hold(25, "f")
wait(40)
hold(4, "g")
wait(60)
expect("van_let_go", "as @p on vehicle at @s if entity @e[type=indcomplex:car_van,distance=..40] unless entity @e[type=indcomplex:car_van,distance=..8]")
shot("loads_8_let_go")
hold(6, "shiftleft")
cmd("effect give @p minecraft:slow_falling 30")
wait(40)

# From the seat: the turret comes round to the look, and the muzzle flashes.
settle("tank", 120.5)
cmd("execute as @p on vehicle at @s run rotate @s 0 0")
act(type="look", at=[160.5, -58.5, 4.0], max_deg=0.0)
wait(100)
shot("loads_9_turret_outside")
hold(4, "f5")
wait(10)
shot("loads_10_turret_seat")
act(type="click", x=320, y=180, button=0, action="down", space="gui")
wait(3)
shot("loads_11_flash")
act(type="click", x=320, y=180, button=0, action="up", space="gui")
hold(4, "f5")
hold(4, "f5")
hold(6, "shiftleft")
write("move_loads", "a forklift carries a full chest, a helicopter a van on its cable, and a tank's turret follows its driver's look")

# A capital's showroom; needs the nations map (LIVE_WORLD=nations). The salesman stands at 545 68 -172.
begin()
cmd("time set 6000")
act(type="teleport", x=545.5, y=69.0, z=-161.5, yaw=180.0, pitch=8.0)
wait(200)
shot("dealer_1_from_the_bay")
for kind, x, z in (("hatchback", 533, -169), ("sedan", 539, -169), ("pickup", 551, -169), ("van", 557, -169), ("sports", 534, -160), ("sedan", 556, -160)):
    expect("shown_%s_%d" % (kind, x), "positioned %s 68 %s if entity @e[type=indcomplex:car_%s,distance=..2.5]" % (x + 0.5, z + 0.5, kind))
# From its side, near enough to reach its middle; the Tablet every player starts with is still in the hand.
act(type="teleport", x=541.9, y=68.0, z=-168.5, yaw=90.0, pitch=25.0)
wait(20)
shot("dealer_2_sedan")
right_click()
shot("dealer_3_price")
act(type="teleport", x=545.5, y=68.0, z=-169.6, yaw=180.0, pitch=8.0)
wait(20)
shot("dealer_4_salesman")
right_click()
wait(10)
shot("dealer_5_page")
write("move_dealer", "the six cars of a capital's showroom, a price and the salesman's page")

# What only a player's own hands prove: take off, steer, dive, drive. Every marker measures how far it got from its place.
begin()
VEHICLE = "as @p on vehicle at @s "


def straight(x, pitch):
    """Looks along +z, by so many degrees up, at a point so far off that flying there changes nothing."""
    act(type="look", at=[x, -58.0 + 4000.0 * math.tan(math.radians(pitch)), 4000.0], max_deg=0.0)


for vehicle, x, run, high in (("fighter_jet", 0.5, 160, 20), ("civil_plane", 60.5, 260, 12)):
    settle(vehicle, x)
    cmd("execute as @p on vehicle at @s run rotate @s 0 0")
    straight(x, 0)
    key("w", "down")
    if vehicle == "fighter_jet":
        key("leftcontrol", "down")
    wait(run // 2)
    straight(x, 25)
    wait(run // 2)
    expect(vehicle + "_up", VEHICLE + "if entity @s[y=%d,dy=300]" % (-60 + high))
    hold(4, "f5")
    wait(6)
    shot("pilots_" + vehicle)
    key("w", "up")
    if vehicle == "fighter_jet":
        key("leftcontrol", "up")
    hold(4, "f5")
    hold(4, "f5")
    hold(6, "shiftleft")
    cmd("effect give @p minecraft:slow_falling 60")
    go(x, 0.5, 0.0, 25.0)
    wait(20)

# A lake, 30 deep would cost too many blocks at once: 8 are enough to go under.
# Only what lies near a player is loaded.
go(170.5, 60.5, -90.0, 0.0)
wait(60)
for z in (0, 40, 80):
    cmd("fill 180 -60 %d 239 -50 %d minecraft:water" % (z, z + 39))
cmd("fill 178 -60 -2 179 -49 121 minecraft:stone")
cmd("fill 240 -60 -2 241 -49 121 minecraft:stone")
cmd("fill 178 -60 -3 241 -49 -1 minecraft:stone")
cmd("fill 178 -60 120 241 -49 122 minecraft:stone")
for vehicle, x in (("patrol_boat", 200.5), ("salvage_submarine", 225.5)):
    cmd("item replace entity @p weapon.mainhand with indcomplex:" + vehicle)
    act(type="teleport", x=x, y=-48.0, z=-0.5, yaw=0.0, pitch=35.0)
    wait(20)
    right_click()
    wait(15)
    cmd("item replace entity @p weapon.mainhand with minecraft:air")
    cmd("execute at @e[type=indcomplex:%s,limit=1,sort=nearest] run tp @p ~ ~2.5 ~-1 0 60" % vehicle)
    wait(4)
    right_click()
    expect(vehicle + "_aboard", "as @p on vehicle if entity @s[type=indcomplex:%s]" % vehicle)
    if vehicle == "patrol_boat":
        hold(80, "w")
        hold(40, "w", "a")
        expect("boat_far", VEHICLE + "positioned %s -50 4 if entity @s[distance=12..200]" % x)
        expect("boat_steered", VEHICLE + "unless entity @s[y_rotation=-10..10]")
        hold(4, "f5")
        shot("pilots_boat")
    else:
        # By night its lamp shows.
        cmd("time set midnight")
        hold(50, "f")
        expect("sub_under", VEHICLE + "if entity @s[y=-60,dy=6]")
        hold(4, "f5")
        key("leftcontrol", "down")
        hold(120, "w")
        shot("pilots_submarine_lamp")
        key("leftcontrol", "up")
        expect("sub_far", VEHICLE + "positioned %s -55 4 if entity @s[distance=8..200]" % x)
        cmd("time set noon")
    hold(4, "f5")
    hold(4, "f5")
    hold(6, "shiftleft")
    wait(20)

settle("tank", 120.5)
cmd("execute as @p on vehicle at @s run rotate @s 0 0")
hold(4, "f5")
hold(80, "w")
expect("tank_far", VEHICLE + "positioned 120 -60 4 if entity @s[distance=12..200]")
shot("pilots_tank")
hold(30, "w", "d")
expect("tank_turned", VEHICLE + "unless entity @s[y_rotation=-10..10]")
hold(4, "f5")
hold(4, "f5")
hold(6, "shiftleft")
write("move_pilots", "a jet and a plane take off, a patrol boat is steered, a submarine dives with its lamp on, a tank drives and turns")

# The rules of spec/parity.md in one run. It has to run first or alone: the town, its truck and the armies are where they are.
# The keys are other ones than ours from the start of the game: action on O, up on L, reload on P.
begin()
cmd("scoreboard objectives add chk dummy")
NEAREST = "@e[type=indcomplex:%s,limit=1,sort=nearest]"


def note(name, condition):
    """Remembers that it was so once."""
    cmd("execute %s run scoreboard players set %s chk 1" % (condition, name))


def never(name):
    cmd("scoreboard players set %s chk 0" % name)


def aboard_now(name, vehicle):
    never(name)
    note(name, "as @p on vehicle if entity @s[type=indcomplex:%s]" % vehicle)


# V11, V12: no truck while switched off; then one, to the port and not just anywhere.
go(24.5, 60.5, 0.0, 10.0)
wait(20)
cmd("setblock 24 -60 120 indcomplex:harbor_master")
act(type="teleport", x=24.5, y=-60.0, z=117.6, yaw=0.0, pitch=25.0)
wait(15)
cmd("item replace entity @p weapon.mainhand with minecraft:air")
right_click()
shot("rules_01_port")
key("escape", "tap")
wait(5)
cmd("indc set vehicles.convoyIntervalSeconds 30")
cmd("indc set vehicles.convoysEnabled off")
go(40.5, 40.5, 90.0, 5.0)
never("truck_off")
# Faster while there is nothing to see; the whole run has 400 seconds.
cmd("tick rate 60")
for _ in range(8):
    wait(80)
    note("truck_off", "if entity @e[type=indcomplex:armored_truck]")
expect("V11_none_while_off", "if score truck_off chk matches 0")
cmd("indc set vehicles.convoysEnabled on")
for name in ("truck_on", "truck_there"):
    never(name)
for n in range(16):
    wait(80)
    note("truck_on", "if entity @e[type=indcomplex:armored_truck]")
    note("truck_there", "if entity @e[type=indcomplex:armored_truck,x=12,y=-64,z=95,dx=24,dy=20,dz=40]")
    if n == 4:
        cmd("tick rate 20")
        shot("rules_02_truck")
    if n > 5:
        # V16: at the port it waits; its back doors say what is missing.
        cmd("execute as @e[type=indcomplex:armored_truck,x=12,y=-64,z=95,dx=24,dy=20,dz=40] at @s run tp @p ^ ^ ^-3.6 facing ^ ^1 ^")
        wait(4)
        right_click()
        shot("rules_03_doors_%02d" % n)
expect("V11_drives_when_on", "if score truck_on chk matches 1")
expect("V12_reached_the_port", "if score truck_there chk matches 1")
cmd("indc set vehicles.convoysEnabled off")
cmd("kill @e[type=indcomplex:armored_truck]")

# K1: G and R do nothing any more, O and L do.
FORK = "as " + NEAREST % "forklift" + " at @s "
settle("forklift", 600.5)
cmd("execute as " + NEAREST % "forklift" + " at @s run setblock ^ ^ ^2.4 minecraft:chest")
wait(10)
hold(4, "g")
wait(10)
expect("K1_old_key_does_nothing", FORK + "if block ^ ^ ^2.4 minecraft:chest")
hold(4, "o")
wait(10)
expect("K1_new_key_takes_the_chest", FORK + "unless block ^ ^ ^2.4 minecraft:chest")
shot("rules_04_forklift")
hold(6, "shiftleft")
wait(20)
settle("helicopter", 660.5)
hold(40, "r")
wait(10)
expect("K1_old_climb_does_nothing", "positioned 660.5 -60 4 if entity @e[type=indcomplex:helicopter,distance=..1.5]")
hold(40, "l")
expect("K1_new_climb_lifts", "positioned 660.5 -60 4 if entity @e[type=indcomplex:helicopter,distance=4..60]")
shot("rules_05_helicopter")
hold(6, "shiftleft")
cmd("effect give @p minecraft:slow_falling 30")
wait(60)
# The hints: a gun's tooltip and the guide say P, O and L.
go(680.5, 0.5, 0.0, 10.0)
cmd("item replace entity @p hotbar.0 with indcomplex:smg")
wait(5)
key("e", "tap")
wait(10)
act(type="mouse_move", x=248, y=247, space="gui")
wait(10)
shot("rules_06_tooltip_names_p")
key("escape", "tap")
wait(5)
cmd("indc open Guide")
wait(15)
shot("rules_07_guide")
key("escape", "tap")
wait(5)
cmd("clear @p")

# V4: the alarm at the start of a hotwire, and a hit that ends it. A click afterwards starts anew: nobody is aboard.
cmd("effect give @p minecraft:resistance 120 4")
go(900.5, 12.5, 180.0, 10.0)
cmd("indc army apc ostrand 900.5 -60 4 ironhaven")
wait(60)
cmd("execute as " + NEAREST % "apc" + " at @s run tp @p ^2.9 ^ ^ facing ^ ^1 ^")
wait(4)
right_click()
shot("rules_08_hotwiring")
wait(15)
cmd("execute as " + NEAREST % "apc" + " run damage @s 5 minecraft:player_attack by @p")
wait(4)
shot("rules_09_interrupted_two_stars")
never("reinforced")
for _ in range(6):
    wait(20)
    note("reinforced", "at @p if entity @e[type=indcomplex:security_guard,distance=..80]")
right_click()
aboard_now("stolen", "apc")
expect("V4_a_hit_ends_it", "if score stolen chk matches 0 if entity @e[type=indcomplex:apc]")
expect("V4_reinforcements", "if score reinforced chk matches 1")
shot("rules_10_alarm")
cmd("kill @e[type=indcomplex:apc]")
cmd("kill @e[type=indcomplex:security_guard]")
cmd("indc wanted 0")
wait(20)

# V6: two cows in the way of a car end up beside it, alive.
settle("car_sedan", 1100.5)
cmd("execute as @p on vehicle at @s run rotate @s 0 0")
for tag, dx in (("left", 0.5), ("right", -0.5)):
    cmd('summon minecraft:cow %s -60 12.5 {PersistenceRequired:1b,Tags:["%s"],attributes:[{id:"minecraft:movement_speed",base:0.0d}]}' % (1100.5 + dx, tag))
wait(20)
expect("V6_cows_stand", "positioned 1100.5 -60 12.5 if entity @e[tag=left,distance=..1.5] if entity @e[tag=right,distance=..1.5]")
act(type="look", at=[1100.5, -58.5, 200.0], max_deg=0.0)
key("w", "down")
wait(18)
shot("rules_11_cows")
wait(22)
key("w", "up")
expect("V6_pushed_aside", "positioned 1100.5 -60 12.5 unless entity @e[tag=left,distance=..1] unless entity @e[tag=right,distance=..1] if entity @e[tag=left] if entity @e[tag=right]")
expect("V6_car_got_through", "as @p on vehicle at @s positioned 1100.5 -60 4 if entity @s[distance=12..90]")
hold(30, "space")
hold(6, "shiftleft")
wait(20)

# F11: leaves and flowers across the way; the tank goes through, what is beside it stays.
settle("tank", 1300.5)
cmd("execute as @p on vehicle at @s run rotate @s 0 0")
cmd("fill 1294 -60 12 1306 -57 13 minecraft:oak_leaves[persistent=true]")
cmd("fill 1294 -60 10 1306 -60 10 minecraft:poppy")
cmd("setblock 1294 -60 11 minecraft:stone")
act(type="look", at=[1300.5, -58.5, 200.0], max_deg=0.0)
shot("rules_12_leaves")
hold(80, "w")
hold(30, "space")
expect("F11_leaves_gone", "if block 1300 -59 12 minecraft:air if block 1300 -59 13 minecraft:air if block 1300 -60 10 minecraft:air")
expect("F11_the_rest_stays", "if block 1294 -59 12 minecraft:oak_leaves if block 1294 -60 10 minecraft:poppy if block 1294 -60 11 minecraft:stone")
expect("F11_tank_came_through", "as @p on vehicle at @s if entity @s[x=1290,y=-64,z=16,dx=20,dy=20,dz=120]")
shot("rules_13_behind")

# F10: its own shell against a wall close by spares it and who sits in it. The blast reaches 7.2 blocks, the muzzle is 6.25 ahead.
cmd("effect clear @p")
cmd("execute store result score before chk run data get entity @p Health 10")
cmd("execute as " + NEAREST % "tank" + " at @s run fill ^-4 ^ ^7 ^4 ^6 ^7 minecraft:obsidian")
cmd("execute as " + NEAREST % "tank" + " at @s run summon minecraft:cow ^3 ^ ^5 {NoAI:1b,Tags:[\"by_the_wall\"]}")
wait(40)
trigger(4, 0)
wait(20)
shot("rules_14_own_shell")
cmd("execute store result score after chk run data get entity @p Health 10")
expect("F10_the_shell_went_off", "unless entity @e[tag=by_the_wall,nbt={Health:10.0f}]")
expect("F10_the_gunner_is_whole", "if score after chk = before chk")
hold(6, "shiftleft")
wait(20)

# F9: blown up it leaves scrap; a plate mends nothing, and after five minutes it is gone without a tank to pick up.
cmd("execute as " + NEAREST % "tank" + " run damage @s 100000 minecraft:explosion")
wait(10)
expect("F9_scrap", "as " + NEAREST % "tank" + ' at @s if entity @e[type=minecraft:item,distance=..8,nbt={Item:{id:"indcomplex:steel_ingot"}}]')
cmd("execute as " + NEAREST % "tank" + " at @s run tp @p ^4 ^ ^ facing ^ ^1 ^")
cmd("item replace entity @p weapon.mainhand with indcomplex:titanium_plate 3")
wait(5)
right_click()
expect("F9_no_plate_used", "if items entity @p weapon.mainhand indcomplex:titanium_plate[count=3]")
expect("F9_hulk_stands", "if entity @e[type=indcomplex:tank]")
shot("rules_15_hulk")
cmd("tick rate 100")
for _ in range(4):
    wait(1550)
cmd("tick rate 20")
wait(20)
expect("F9_gone", "unless entity @e[type=indcomplex:tank]")
expect("F9_no_tank_left", 'unless entity @e[type=minecraft:item,nbt={Item:{id:"indcomplex:tank"}}]')

# F10 again: an army's shells and somebody standing by, five blocks beside what they are fired at.
cmd("indc army tank ostrand 1600 -60 0 ironhaven")
cmd("indc army apc ironhaven 1600 -60 45 ironhaven")
go(1605.5, 45.5, 90.0, 10.0)
never("harmed")
never("fight_over")
for n in range(20):
    wait(50)
    cmd("execute store result score now chk run data get entity @p Health 10")
    note("harmed", "if score now chk < before chk")
    if n in (3, 6):
        shot("rules_16_bystander_%d" % n)
note("fight_over", "unless entity @e[type=indcomplex:apc]")
expect("F10_the_army_fought", "if score fight_over chk matches 1")
expect("F10_the_bystander_is_whole", "if score harmed chk matches 0")
shot("rules_17_after")
write("move_rules", "the rules V4 V6 V11 V12 V16 F9 F10 F11 and changed keys (K1) in one run",
      options={"key_key.indcomplex.vehicle_action": "key.keyboard.o", "key_key.indcomplex.vehicle_up": "key.keyboard.l", "key_key.indcomplex.reload": "key.keyboard.p",
               "key_key.advancements": "key.keyboard.unknown", "key_key.socialInteractions": "key.keyboard.unknown"}, timeout_ms=390000)
