#!/usr/bin/env python3
"""Writes tools/live/scenarios/build_more.json: what build_proof leaves out. A door worked by button and keypad and taken down
in one piece, both planners, firms compared, a building refused over a chest, a headquarters going up, a fence made better,
a launch site cancelled, and a whole door made at a crafting table."""
import gen_mod_proof as mod
from gen_build_proof import ORDER, OUTLINE, PICK, door, hold, pass_time, plan_blocks, right_click, sneak_click

FIRM, LOOK, TURN, CANCEL, UPGRADE = 22, 23, 25, 29, 30
# places on the price list
GARAGE, HEADQUARTERS, HOP_SITE = 8, 2, 16
FENCE, T_WALL = 0, 1


def look(t, x, z, yaw, pitch):
    t.act(type="teleport", x=x, y=-60.0, z=z, yaw=yaw, pitch=pitch)
    t.ticks(10)
    t.wait(20)


def builders(t, x, z, tab=0):
    """The app, opened on the spot where the outline is to go."""
    hold(t, "indcomplex:tablet")
    t.stand(x + 0.5, -60.0, z + 0.5, -70.0)
    right_click(t)
    t.see("title", "Tablet")
    t.click("tile.Builders")
    t.see("title", "Builders")
    t.click(f"tab.{tab}")


def order(t, price, note=None):
    t.click(f"b.{ORDER}.{price}.0")
    if note:
        t.see("note", note)


def dig(t, x, pitch):
    hold(t, "minecraft:netherite_pickaxe")
    t.stand(x + 0.5, -60.0, 0.5, pitch)
    t.act(type="click", x=320, y=180, button=0, action="down", space="gui")
    t.ticks(20)
    t.act(type="click", x=320, y=180, button=0, action="up", space="gui")
    t.ticks(4)


def dropped(t, item, count, marker):
    t.expect(f'if entity @e[type=item,nbt={{Item:{{id:"indcomplex:{item}",count:{count}}}}}]', marker)


def doors(t):
    hold(t, "indcomplex:garage_door_steel_3x3")
    t.stand(0.5, -60.0, 0.5, 32.0)
    right_click(t)
    door(t, (0, 0, 0), "DOOR")
    for x0, x1 in ((2, 4), (-4, -2)):
        t.cmd(f"/fill {x0} -60 3 {x1} -58 3 minecraft:smooth_stone")
    for x, item in ((2, "garage_door_button"), (-2, "garage_door_keypad")):
        hold(t, "indcomplex:" + item)
        t.stand(x + 0.5, -60.0, 0.5, 3.0)
        right_click(t)
        t.expect(f"if block {x} -59 2 indcomplex:{item}[facing=north]", f"PUT:{item}")
    t.cmd("/clear @p")
    for lifts, marker in (((4, 4, 8), "BUTTON:opens"), ((0, 0, 0), "BUTTON:shuts")):
        t.stand(2.5, -60.0, 0.5, 3.0)
        right_click(t)
        t.ticks(40)
        door(t, lifts, marker)
    # without a code the keypad asks its owner for one; with one a click works the door, and sneaking changes the code
    t.stand(-1.5, -60.0, 0.5, 3.0)
    right_click(t)
    t.see("title", "Set the door code")
    t.click("f.11.0")
    t.act(type="type_text", text="4711")
    t.wait(4)
    t.act(type="key", key="enter", action="tap")
    t.ticks(6)
    t.wait(14)
    t.shot("40_keypad_code.png")
    t.close()
    t.stand(-1.5, -60.0, 0.5, 3.0)
    right_click(t)
    t.ticks(40)
    door(t, (4, 4, 8), "KEYPAD:opens")
    t.stand(0.5, -60.0, -2.5, 5.0)
    t.shot("41_button_and_keypad.png")
    sneak_click(t, -1.5, 0.5, 3.0)
    t.see("title", "Set the door code")
    t.close()
    t.stand(-1.5, -60.0, 0.5, 3.0)
    right_click(t)
    t.ticks(40)
    door(t, (0, 0, 0), "KEYPAD:shuts")
    # one broken panel takes the whole door with it
    dig(t, 0, 10.0)
    for x in (-1, 0, 1):
        for y in (-60, -59, -58):
            t.expect(f"if block {x} {y} 3 minecraft:air", f"DOWN:{x}:{y}")
    dropped(t, "garage_door_steel_3x3", 1, "DOWN:one_door")
    # a size nobody sells comes back as its panels
    for x in (12, 13):
        t.cmd(f"/setblock {x} -60 3 indcomplex:garage_door_red[facing=north,lift=0]")
    dig(t, 12, 25.0)
    t.expect("if block 13 -60 3 minecraft:air", "DOWN:odd_size")
    dropped(t, "garage_door_red", 2, "DOWN:its_panels")
    t.cmd("/clear @p")


def planners(t):
    """The two planners open the price list at buildings and at walls, where three firms name their price."""
    for item, shows in (("site_planner", f"b.{OUTLINE}.0.0"), ("wall_planner", "row.Gate")):
        hold(t, "indcomplex:" + item)
        t.stand(0.5, -60.0, -8.5, -70.0)
        right_click(t)
        t.see("title", "Builders")
        t.see(shows)
        if item == "site_planner":
            t.close()
    t.click(f"l.{PICK}.{T_WALL}")
    t.see("row.Firm", "Ironbridge Construction")
    t.see("row.Price", "$130 per block")
    t.click(f"b.{FIRM}.0.0")
    t.see("row.Firm", "Bastion Works")
    t.see("row.Price", "$120 per block")
    t.shot("42_firms.png")
    t.click("tab.0")
    t.see("row.Firm", "Summit Heavy Industrial")
    t.close()


def garage(t):
    """Not over a chest, and not over another building."""
    t.cmd("/setblock -34 -60 -24 minecraft:chest")
    builders(t, -30, -20)
    t.click(f"l.{PICK}.{GARAGE}")
    t.click(f"b.{OUTLINE}.0.0")
    order(t, 3500)
    t.shot("43_chest_in_the_way.png")
    t.close()
    t.expect("if block -34 -60 -24 minecraft:chest", "GARAGE:chest_stays")
    t.cmd("/setblock -34 -60 -24 minecraft:air")
    builders(t, -30, -20)
    t.click(f"b.{OUTLINE}.0.0")
    order(t, 3500, "Work has started: $3,500.")
    t.close()
    t.stand(-29.5, -60.0, -40.5, 5.0)
    pass_time(t, 1400)
    for i, b in enumerate(plan_blocks("piece", "garage", 0, 0, -30, -20, 41)):
        t.expect(f"if block {b}", f"GARAGE:{i}")
    builders(t, -30, -34)
    t.click(f"b.{OUTLINE}.0.0")
    order(t, 3500)
    t.shot("44_another_building.png")
    t.close()


def headquarters(t):
    """In its third look and turned round, so that its front faces north. The pictures are taken once the chat has faded."""
    builders(t, 40, 45)
    t.click(f"l.{PICK}.{HEADQUARTERS}")
    for _ in range(2):
        t.click(f"b.{LOOK}.0.0")
    t.see("row.Look", "Timber and Black Steel")
    t.see("row.Price", "$249,200")
    t.shot("45_look.png")
    t.click(f"b.{OUTLINE}.0.0")
    for _ in range(2):
        t.click(f"b.{TURN}.0.0")
    t.shot("46_turned.png")
    order(t, 249200, "Work has started: $249,200.")
    t.close()
    t.cmd("/clear @p")
    t.cmd("/time set 2000")
    for i, ticks in enumerate((450, 300, 250)):
        look(t, 40.5, 11.5, 0.0, -8.0)
        pass_time(t, ticks)
        t.shot(f"47_headquarters_{i}_front.png")
        look(t, 19.5, 15.5, -42.0, -8.0)
        t.ticks(20)
        t.shot(f"47_headquarters_{i}_side.png")
    look(t, 40.5, 11.5, 0.0, -8.0)
    pass_time(t, 1600)
    t.shot("48_headquarters_done.png")


def fence(t):
    """A finished wall gets its next tier for 1.15 times the difference."""
    builders(t, -40, 20, tab=1)
    t.click(f"l.{PICK}.{FENCE}")
    t.click(f"b.{FIRM}.0.0")
    t.see("row.Firm", "Ironbridge Construction")
    t.click(f"b.{OUTLINE}.0.0")
    order(t, 2080, "Work has started: $2,080.")
    t.close()
    t.cmd("/clear @p")
    look(t, -32.5, 8.5, 0.0, 5.0)
    pass_time(t, 1400)
    t.shot("49_fence_tier_1.png")
    builders(t, -33, 10, tab=2)
    t.click(f"b.{UPGRADE}.3.2570")
    t.shot("50_upgrade.png")
    t.close()
    t.cmd("/clear @p")
    look(t, -32.5, 8.5, 0.0, 5.0)
    pass_time(t, 1400)
    t.shot("51_fence_tier_2.png")
    builders(t, -33, 10, tab=2)
    t.see(f"b.{UPGRADE}.3.5947")
    t.close()


def hop_site(t):
    """Cancelled halfway: what is built stays."""
    builders(t, -20, 60)
    t.act(type="scroll", x=190, y=180, dy=-5, space="gui")
    t.wait(10)
    t.click(f"l.{PICK}.{HOP_SITE}")
    t.see("h.Hop Test Site")
    t.click(f"b.{OUTLINE}.0.0")
    order(t, 217000, "Work has started: $217,000.")
    t.close()
    look(t, -19.5, 42.5, 0.0, 10.0)
    pass_time(t, 700)
    builders(t, -20, 45, tab=2)
    t.shot("52_my_jobs.png")
    for _ in range(2):
        t.click(f"b.{CANCEL}.4.0")
    t.shot("53_cancelled.png")
    t.close()
    look(t, -19.5, 42.5, 0.0, 10.0)
    t.shot("54_what_stays.png")


def craft(t):
    """Nine panels make a door, by hand at a crafting table."""
    t.cmd("/clear @p")
    t.cmd("/setblock 20 -60 3 minecraft:crafting_table")
    t.cmd("/item replace entity @p hotbar.1 with indcomplex:garage_door_steel 9")
    t.stand(20.5, -60.0, 0.5, 32.0)
    right_click(t)

    def slot(x, y, button):
        # a window of 176 by 166 in the middle of 640 by 360
        t.act(type="click", x=232 + x + 8, y=97 + y + 8, button=button, action="tap", space="gui")
        t.wait(6)

    slot(26, 142, 0)
    for i in range(9):
        slot(30 + i % 3 * 18, 17 + i // 3 * 18, 1)
    t.ticks(4)
    t.shot("55_craft_a_door.png")
    slot(124, 35, 0)
    slot(44, 142, 0)
    t.expect("if items entity @p hotbar.2 indcomplex:garage_door_steel_3x3", "CRAFTED:door")
    t.expect("unless items entity @p container.* indcomplex:garage_door_steel", "CRAFTED:panels_gone")
    t.act(type="key", key="escape", action="tap")
    t.wait(10)


def build_more():
    t = mod.Steps()
    t.boot()
    for c in ("/gamemode survival @p", "/forceload add -48 -48 79 79", "/clear @p"):
        t.cmd(c)
    t.ticks(60)
    # a flat world has bedrock three blocks down, and nobody digs through that
    for box in ("-42 -64 -32 -18 -62 -8", "22 -64 31 58 -62 59", "-39 -64 52 -1 -62 68"):
        x0, y0, z0, x1, y1, z1 = box.split()
        t.cmd(f"/fill {x0} {y0} {z0} {x1} {y1} {z1} minecraft:dirt")
    t.cmd("/indc money give @p 1000000")
    doors(t)
    planners(t)
    garage(t)
    headquarters(t)
    fence(t)
    hop_site(t)
    craft(t)
    t.logs()
    return mod.scenario("build_more", "Doors by button and keypad, and what builders do besides", t)


if __name__ == "__main__":
    mod.write(build_more())
