#!/usr/bin/env python3
"""Writes tools/live/scenarios/build_proof.json: a garage door is put up, opened and driven by redstone; a gatehouse and a
fence are ordered on the tablet, go up block by block, and the fence's gate opens for its owner, also after a restart.
And build_land.json, for LIVE_WORLD=nations: a courier sells stolen goods out of a chest on the player's own land."""
import base64
import csv
import os
import struct
import zlib

import gen_mod_proof as mod

DATA = os.path.join(os.path.dirname(mod.TOOLS), "data", "building")
PICK, OUTLINE, ORDER = 20, 24, 28
# work\staff.blood and realm\underworld_pages.blood
STAFF, HIRE, COURIER, ALL, SEND = 80, 72, 2, 62, 63
FLOOR = -61
csv.field_size_limit(10 ** 9)


def rows(name):
    with open(os.path.join(DATA, name), encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f, delimiter="\t"))


def plan_blocks(kind, id, tier, style, cx, cz, every):
    """Some of the solid blocks of a plan that is not turned, as "x y z block"."""
    r = next(r for r in rows("plans.tsv") if (r["kind"], r["id"], r["tier"], r["style"]) == (kind, id, str(tier), str(style)))
    w, h, d, y0 = (int(r[k]) for k in ("w", "h", "d", "y0"))
    names = [s.split("[")[0] for s in r["palette"].split("|")]
    raw = zlib.decompress(base64.b64decode(r["cells"]))
    out = []
    for i, c in enumerate(struct.unpack(">%dH" % (len(raw) // 2), raw)):
        if c != 0xFFFF and names[c] != "minecraft:air":
            x, z, y = i % w, i // w % d, i // (w * d)
            out.append(f"{cx - w // 2 + x} {FLOOR + y0 + y} {cz - d // 2 + z} {names[c]}")
    return out[::every]


def right_click(t):
    t.act(type="click", x=320, y=180, button=1, action="tap", space="gui")
    t.ticks(6)
    t.wait(10)


def sneak_click(t, x, z, pitch):
    """Sneaking with an empty hand."""
    t.cmd("/clear @p")
    t.stand(x, -60.0, z, pitch)
    t.act(type="key", key="shiftleft", action="down")
    t.ticks(6)
    right_click(t)
    t.act(type="key", key="shiftleft", action="up")
    t.ticks(6)


def pass_time(t, n):
    """Long waits run fast. Clicks need the usual 20 ticks a second: a held button is used again every 4 ticks."""
    t.cmd("/tick rate 100")
    while n > 0:
        t.ticks(min(n, 1000))
        n -= 1000
    t.cmd("/tick rate 20")
    t.wait(20)


def hold(t, item):
    t.cmd(f"/item replace entity @p weapon.mainhand with {item} 1")
    t.wait(4)


def door(t, lifts, marker):
    """The middle column of the door, from below."""
    for y, lift in enumerate(lifts):
        t.expect(f"if block 0 {-60 + y} 3 indcomplex:garage_door_steel[lift={lift}]", f"{marker}:{y}")


def app(t, z):
    hold(t, "indcomplex:tablet")
    t.stand(30.5, -60.0, z, -70.0)
    right_click(t)
    t.see("title", "Tablet")
    t.click("tile.Builders")
    t.see("title", "Builders")


def gate(t, marker):
    """The fence's gate is shut, opens when its owner comes near, and shuts behind them. Its leaf is a wall with bars in it."""
    t.stand(37.5, -60.0, -60.5, 10.0)
    t.ticks(40)
    t.expect("if block 37 -60 -41 indcomplex:fort_andesite_wall", marker + ":shut")
    t.shot(marker.lower() + "_shut.png")
    t.stand(37.5, -60.0, -43.5, 10.0)
    t.ticks(40)
    t.expect("if block 37 -60 -41 minecraft:air", marker + ":open")
    t.shot(marker.lower() + "_open.png")
    t.stand(37.5, -60.0, -60.5, 10.0)
    t.ticks(40)
    t.expect("if block 37 -60 -41 indcomplex:fort_andesite_wall", marker + ":shut_again")


def hire_courier(t, x, y, z, shot):
    t.cmd("/clear @p")
    hold(t, "indcomplex:task_tablet")
    t.stand(x, y, z, -70.0)
    right_click(t)
    t.see("title", "Robots and orders")
    t.click(f"b.{STAFF}.0.0")
    t.see("title", "Your staff")
    t.click(f"b.{HIRE}.{COURIER}.0")
    t.shot(shot)
    t.close()


def send_courier(t, shot):
    """Everything that can be sold goes along; one gold bar of $5,600 brings $4,480."""
    hold(t, "indcomplex:tablet")
    right_click(t)
    t.see("title", "Tablet")
    t.click("tile.Crime")
    t.click("tab.2")
    t.click(f"b.{ALL}.0.0")
    t.shot(shot + "_goods.png")
    t.click(f"b.{SEND}.4480.0")
    t.shot(shot + "_left.png")
    t.close()


def courier(t):
    """A courier is hired, takes a stolen gold bar away and comes back with the money."""
    hire_courier(t, 30.5, -60.0, -70.5, "14_courier_hired.png")
    t.cmd("/item replace entity @p container.9 with indcomplex:gold_bar 1")
    send_courier(t, "15_courier")
    t.expect("unless items entity @p container.* indcomplex:gold_bar", "COURIER:took_it")
    pass_time(t, 5000)
    t.shot("17_courier_paid.png")


def vip(t, state, marker):
    for y in (-60, -59, -58):
        t.expect(f"if block 24 {y} 3 indcomplex:vip_gate[open={state}]", f"VIP:{marker}:{y}")


def vip_put(t):
    for y in (-60, -59, -58):
        t.cmd(f"/setblock 24 {y} 3 indcomplex:vip_gate[open=false]")


def vip_click(t):
    t.stand(24.5, -60.0, 0.5, 10.0)
    right_click(t)


def vip_gate(t):
    """Shut for a stranger; one hand of blackjack at the table's limit is all the VIP room asks. A new one in the place of an
    open one opens too, and whoever stands in it keeps it open."""
    t.cmd("/clear @p")
    for y in (-60, -59, -58):
        for x in (23, 25):
            t.cmd(f"/setblock {x} {y} 3 minecraft:gold_block")
    vip_put(t)
    vip_click(t)
    vip(t, "false", "turned_away")
    t.shot("20_vip_shut.png")
    t.cmd("/setblock 12 -60 4 indcomplex:cashier_window")
    t.stand(12.5, -60.0, 1.8, 25.0)
    right_click(t)
    t.see("title", "Golden Spindle: cashier cage")
    t.click("b.22.25000.0")
    t.close()
    t.cmd("/setblock 17 -60 4 indcomplex:blackjack_table")
    t.stand(17.5, -60.0, 1.8, 25.0)
    right_click(t)
    t.see("title", "Golden Spindle: blackjack")
    t.click("b.12.1000.0")
    for _ in range(10):
        t.click("b.13.0.0")
    t.click("b.16.0.0")
    t.ticks(8)
    t.shot("21_vip_wagered.png")
    t.close()
    vip_click(t)
    vip(t, "true", "opens")
    t.shot("22_vip_open.png")
    t.ticks(130)
    vip(t, "false", "shuts")
    vip_click(t)
    vip(t, "true", "opens_again")
    vip_put(t)
    vip(t, "false", "replaced")
    vip_click(t)
    vip(t, "true", "new_one_opens")
    t.stand(24.5, -60.0, 3.5, 10.0)
    t.ticks(160)
    vip(t, "true", "waits_for_whom_it_holds")
    t.stand(24.5, -60.0, 0.5, 10.0)
    t.ticks(40)
    vip(t, "false", "shuts_behind_them")


def counter_corner(t):
    """Put between a counter at its left and one behind it, the corner turns to them and not to whoever puts it down."""
    for at, side in (("34 -60 3", "north"), ("35 -60 3", "north"), ("33 -60 4", "west"), ("33 -60 5", "west")):
        t.cmd(f"/setblock {at} indcomplex:checkout_counter[facing={side}]")
    hold(t, "indcomplex:checkout_counter_corner")
    t.stand(33.5, -60.0, 0.5, 32.0)
    right_click(t)
    t.ticks(4)
    t.expect("if block 33 -60 3 indcomplex:checkout_counter_corner[facing=west]", "CORNER:turned")
    t.cmd("/clear @p")
    t.stand(33.5, -58.5, 0.0, 35.0)
    t.shot("23_counter_corner.png")


def build_land():
    """High in the air, where no ground is in the way: a deed for the chunk from 2992 to 3007, a chest on it and one beside it."""
    t = mod.Steps()
    t.boot()
    for c in ("/gamemode creative @p", "/forceload add 2992 2992 3023 3007", "/clear @p"):
        t.cmd(c)
    t.act(type="teleport", x=3000.5, y=210.0, z=3000.5, yaw=0.0, pitch=50.0)
    t.ticks(300)
    t.cmd("/fill 2994 199 2994 3014 199 3005 minecraft:stone")
    t.expect("if block 3000 199 3000 minecraft:stone", "LAND:floor")
    t.stand(3000.5, 200.0, 3000.5, 50.0)
    t.cmd("/gamemode survival @p")
    t.cmd("/indc money give @p 5000")
    hold(t, "indcomplex:land_deed")
    t.stand(3000.5, 200.0, 3000.5, -70.0)
    right_click(t)
    t.shot("01_deed.png")
    t.expect("unless items entity @p weapon.mainhand indcomplex:land_deed", "LAND:claimed")
    hold(t, "minecraft:chest")
    t.stand(3000.5, 200.0, 3000.5, 50.0)
    right_click(t)
    t.expect("if block 3000 200 3001 minecraft:chest", "LAND:chest")
    t.cmd("/setblock 3010 200 3001 minecraft:chest")
    for x in (3000, 3010):
        t.cmd(f"/item replace block {x} 200 3001 container.4 with indcomplex:gold_bar 1")
        t.expect(f"if items block {x} 200 3001 container.4 indcomplex:gold_bar", f"LAND:bar_{x}")
    t.shot("02_chests.png")
    hire_courier(t, 3000.5, 200.0, 3000.5, "03_hired.png")
    send_courier(t, "04")
    t.expect("unless items block 3000 200 3001 container.* indcomplex:gold_bar", "LAND:sold_from_own")
    t.expect("if items block 3010 200 3001 container.4 indcomplex:gold_bar", "LAND:other_untouched")
    pass_time(t, 5000)
    t.shot("05_paid.png")
    t.logs()
    out = mod.scenario("build_land", "Stolen goods out of a chest on own land", t)
    out["world"] = {"name": "nations", "time": 6000, "weather": "clear", "difficulty": "peaceful"}
    out["timeout_ms"] = 300000
    return out


def build_proof():
    pieces = [r for r in rows("catalogue.tsv") if r["kind"] == "piece"]
    walls = [r for r in rows("catalogue.tsv") if r["kind"] == "wall"]
    gatehouse = next(i for i, r in enumerate(pieces) if r["id"] == "gatehouse")
    fence = next(i for i, r in enumerate(walls) if r["id"] == "fence")
    t = mod.Steps()
    t.boot()
    # the gatehouse goes deeper than a flat world, and nobody builds through bedrock
    for c in ("/gamemode survival @p", "/forceload add -48 -48 79 79", "/clear @p", "/scoreboard objectives add drops dummy", "/fill 20 -64 -34 42 -62 -10 minecraft:dirt"):
        t.cmd(c)
    t.ticks(60)
    t.cmd("/indc money give @p 200000")

    # a garage door, by hand: put up, opened, shut, and opened by redstone
    hold(t, "indcomplex:garage_door_steel_3x3")
    t.stand(0.5, -60.0, 0.5, 32.0)
    right_click(t)
    door(t, (0, 0, 0), "DOOR_UP")
    t.shot("01_door_shut.png")
    t.cmd("/clear @p")
    t.stand(0.5, -60.0, 0.5, 10.0)
    right_click(t)
    t.shot("02_door_moving.png")
    t.ticks(40)
    door(t, (4, 4, 8), "DOOR_OPEN")
    t.shot("03_door_open.png")
    # it does not come down on whoever stands in it
    hold(t, "indcomplex:garage_remote")
    t.stand(0.5, -60.0, 3.5, 10.0)
    right_click(t)
    t.ticks(40)
    door(t, (4, 4, 8), "DOOR_KEEPS_OFF")
    t.cmd("/clear @p")
    t.stand(0.5, -60.0, 0.5, -20.0)
    right_click(t)
    t.ticks(40)
    door(t, (0, 0, 0), "DOOR_SHUT")
    t.cmd("/setblock 2 -60 3 minecraft:redstone_block")
    t.ticks(60)
    door(t, (4, 4, 8), "DOOR_POWER")
    t.cmd("/setblock 2 -60 3 minecraft:air")
    t.ticks(60)
    door(t, (0, 0, 0), "DOOR_NO_POWER")

    # a panel put on top of an open door is up at once, and comes down with it
    t.cmd("/setblock 6 -60 3 indcomplex:garage_door_steel[facing=north,lift=0]")
    t.stand(6.5, -60.0, 0.5, 20.0)
    right_click(t)
    t.ticks(40)
    t.expect("unless block 6 -60 3 indcomplex:garage_door_steel[lift=0]", "PANEL:one_open")
    t.shot("04_panel_open.png")
    t.cmd("/setblock 6 -58 3 minecraft:stone")
    hold(t, "indcomplex:garage_door_steel")
    t.stand(6.5, -60.0, 1.5, -10.8)  # the underside of the stone
    right_click(t)
    t.ticks(4)
    t.expect("if block 6 -59 3 indcomplex:garage_door_steel", "PANEL:added")
    t.expect("unless block 6 -59 3 indcomplex:garage_door_steel[lift=0]", "PANEL:added_open")
    t.shot("04_panel_added.png")
    t.cmd("/clear @p")

    # some fixtures are two blocks high
    for i, id in enumerate(("store_shelf", "wall_display", "fridge_case", "clothes_rail", "market_directory")):
        x = -11 - 3 * i
        hold(t, "indcomplex:" + id)
        t.stand(x + 0.5, -60.0, 0.5, 32.0)
        right_click(t)
        t.ticks(4)
        t.expect(f"if block {x} -60 3 indcomplex:{id}[half=lower]", f"FIXTURE:{id}:lower")
        t.expect(f"if block {x} -59 3 indcomplex:{id}[half=upper]", f"FIXTURE:{id}:upper")
        t.expect(f"if block {x} -58 3 minecraft:air", f"FIXTURE:{id}:no_third")
    # what can be built over gives way above it; under a ceiling the shelf comes back, and the grass it was put into stays
    t.cmd("/clear @p")
    for x, above in ((-32, "light"), (-35, "stone")):
        t.cmd(f"/setblock {x} -60 3 minecraft:short_grass")
        t.cmd(f"/setblock {x} -59 3 minecraft:{above}")
        hold(t, "indcomplex:store_shelf")
        t.stand(x + 0.5, -60.0, 0.5, 26.0)
        right_click(t)
        t.ticks(6)
    t.expect("if block -32 -59 3 indcomplex:store_shelf[half=upper]", "ROOM:gives_way")
    t.expect("if block -35 -60 3 minecraft:short_grass", "ROOM:grass_stays")
    t.expect("if block -35 -59 3 minecraft:stone", "ROOM:ceiling_stays")
    t.ticks(40)
    t.shot("04_no_room.png")
    # it falls at the player's feet, who picks it up
    t.cmd("/execute store result score @p drops if items entity @p container.* indcomplex:store_shelf")
    t.expect("if score @p drops matches 1", "ROOM:item_back_once")
    # and two sign boards make one
    for x in (-28, -29):
        hold(t, "indcomplex:sign_board")
        t.stand(x + 0.5, -60.0, 0.5, 32.0)
        right_click(t)
        t.ticks(4)
        t.expect(f"if block {x} -60 3 indcomplex:sign_board", f"BOARD:{x}")
    for x in (-28, -29):
        t.expect(f"unless block {x} -60 3 indcomplex:sign_board[part_left=single]", f"BOARD:{x}:joined")
    t.cmd("/clear @p")
    t.stand(-20.0, -58.0, -7.5, 10.0)
    t.shot("04_fixtures.png")
    # sneaking changes what a fridge shows, in both halves, and the colour of the whole board
    sneak_click(t, -16.5, 0.5, 20.0)
    for y in (-60, -59):
        t.expect(f"if block -17 {y} 3 indcomplex:fridge_case[goods_drinks=food]", f"GOODS:{y}")
    sneak_click(t, -27.5, 0.5, 20.0)
    for x in (-28, -29):
        t.expect(f"if block {x} -60 3 indcomplex:sign_board[color=red]", f"COLOUR:{x}")
    t.stand(-20.0, -58.0, -7.5, 10.0)
    t.shot("04_fixtures_changed.png")
    # and one half takes the other with it: the shelf from above, the wall display from below
    for x, id, pitch in ((-11, "store_shelf", 5.0), (-14, "wall_display", 25.0)):
        hold(t, "minecraft:netherite_pickaxe")
        t.stand(x + 0.5, -60.0, 0.5, pitch)
        t.act(type="click", x=320, y=180, button=0, action="down", space="gui")
        t.ticks(60)
        t.act(type="click", x=320, y=180, button=0, action="up", space="gui")
        for y in (-60, -59):
            t.expect(f"if block {x} {y} 3 minecraft:air", f"BROKEN:{id}:{y}")
        drop = f'@e[type=item,nbt={{Item:{{id:"indcomplex:{id}"}}}}'
        t.expect(f"if entity {drop}]", f"BROKEN:{id}:dropped")
        t.cmd(f"/execute store result score @p drops if entity {drop}]")
        t.expect("if score @p drops matches 1", f"BROKEN:{id}:once")
        t.shot(f"04_broken_{id}.png")
    t.cmd("/clear @p")
    counter_corner(t)
    vip_gate(t)

    # a gatehouse on the tablet
    app(t, -20.5)
    t.shot("05_builders.png")
    t.click(f"l.{PICK}.{gatehouse}")
    t.see("h.Gatehouse")
    t.click(f"b.{OUTLINE}.0.0")
    t.see("title", "Place the outline")
    t.shot("06_outline.png")
    price = round(int(pieces[gatehouse]["base"].split("|")[0]) * 1.4)
    t.click(f"b.{ORDER}.{price}.0")
    t.shot("07_ordered.png")
    t.close()
    t.stand(30.5, -60.0, -36.5, 5.0)
    pass_time(t, 500)
    t.shot("08_going_up.png")
    pass_time(t, 1500)
    t.shot("09_gatehouse.png")
    for i, b in enumerate(plan_blocks("piece", "gatehouse", 0, 0, 30, -21, 23)):
        t.expect(f"if block {b}", f"GATEHOUSE:{i}")

    # a fence with a gate
    app(t, -40.5)
    t.click("tab.1")
    t.click(f"l.{PICK}.{fence}")
    t.click(f"b.{OUTLINE}.0.0")
    t.see("title", "Draw the wall")
    t.see("row.Length", "16 blocks")
    t.shot("10_draw_the_wall.png")
    # 45 and 800 dollars, times 1.4, to tens: 16 blocks at $60 and a gate for $1,120
    t.click(f"b.{ORDER}.2080.0")
    t.close()
    t.stand(20.5, -60.0, -55.5, 5.0)
    pass_time(t, 1400)
    gate(t, "FENCE")
    # its bars and posts reach out to each other
    t.expect("if block 36 -60 -41 indcomplex:fort_iron_bars[east=true,west=true]", "FENCE:joined")
    app(t, -40.5 - 30)
    t.click("tab.2")
    t.see("row.At 30, -21", "Done")
    t.shot("13_my_jobs.png")
    t.close()
    courier(t)
    # the world is saved with the VIP gate open and the player in it
    t.cmd("/clear @p")
    vip_click(t)
    t.stand(24.5, -60.0, 3.5, 10.0)
    vip(t, "true", "open_when_saved")
    t.act(type="save_world", flush=True)
    t.wait(60)
    t.logs()

    r = mod.Steps()
    r.boot()
    r.ticks(60)
    vip(r, "true", "still_open")
    r.stand(24.5, -60.0, 0.5, 10.0)
    r.ticks(40)
    vip(r, "false", "shut_after_restart")
    r.shot("24_vip_after_restart.png")
    gate(r, "AGAIN")
    door(r, (0, 0, 0), "AGAIN_DOOR")
    r.logs()
    return mod.scenario("build_proof", "Garage doors, builders and fixtures", t, r)


if __name__ == "__main__":
    mod.write(build_proof())
    mod.write(build_land())
