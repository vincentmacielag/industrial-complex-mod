#!/usr/bin/env python3
"""Writes tools/live/scenarios/campus_*.json, played in the nation map world (LIVE_WORLD=nations): a launch site is
bought on the tablet with its land and machines, surveyed, confirmed and paid, goes up step by step with crew and crane,
and installers set its machines down. The test "the live run's land" in mod/campus_tests.blood keeps SPOT and LAND true."""
import gen_mod_proof as mod

# the middle of a free 192 x 192 square, its price and its ground
SPOT = (-1440, 1440)
LAND = 31000
GROUND = 68
ANIMALS = ("chicken", "cow", "pig", "sheep", "horse", "donkey", "rabbit", "armadillo", "wolf", "goat", "camel", "llama")

CONFIRM, PAY, OPEN_ORDER, SHOW_GONE = 51, 52, 41, 49
PICK_SLOT, SKIP, DROP = 53, 54, 55
PICK_TARGET, PICK_SPOT, BUY_SPOT, REFUND, EQUIP = 56, 58, 60, 61, 62
LAUNCH_GEAR, LAUNCH_LIST, LAUNCH_ORDER, LAUNCH_ADD = 67, 70, 71, 73
# steps of the launch site's plan: two of ground, four roads, then a foundation and a building each
CONTROL, TEST, YARD = 7, 9, 15
# where the builders put their crane
CRANE = (-1524, 1504)


def drive_off(t):
    """The crew waits for an animal until somebody moves it, and new land brings new ones."""
    for kind in ANIMALS:
        t.cmd(f"/kill @e[type=minecraft:{kind},x={SPOT[0] - 100},y=0,z={SPOT[1] - 100},dx=200,dy=250,dz=200]")


def look(t, name, x, y, z, yaw=0.0, pitch=35.0, load=600):
    """A picture from the air at noon. The game draws 128 blocks far, and new land needs a while."""
    t.cmd("/gamemode spectator @p")
    t.cmd("/time set 6000")
    t.cmd("/weather clear")
    t.act(type="teleport", x=x + 0.5, y=y, z=z + 0.5, yaw=yaw, pitch=pitch)
    t.ticks(load)
    t.wait(60)
    t.shot(name)


def arrive():
    """A rich player on the land that is bought, with the Launch Site app open."""
    x, z = SPOT
    t = mod.Steps()
    t.boot()
    t.cmd("/gamemode creative @p")
    t.cmd("/tick rate 100")
    t.cmd("/indc money give @p 90000000")
    t.stand(x + 0.5, GROUND + 2, z + 0.5)
    t.ticks(100)
    t.cmd("/indc open Launch Site")
    t.wait(20)
    t.see("title", "Launch Site")
    t.see(f"b.{LAUNCH_ORDER}.{LAND}.0")
    t.shot("01_launch_site.png")
    return t


def campus_pages():
    """A failed step does not stop a run, so this short one goes first: are the pages there, and is the land what it should be?"""
    t = arrive()
    t.close()
    t.cmd("/indc open Sites")
    t.wait(20)
    t.see("title", "Sites")
    t.see("b.62.0.0")
    t.shot("02_sites.png")
    t.close()
    look(t, "03_the_land.png", SPOT[0], GROUND + 45, SPOT[1] - 80)
    t.logs()
    return mod.scenario("campus_pages", "The pages of the campus area open", t)


def campus_proof():
    x, z = SPOT
    t = arrive()
    t.click(f"b.{LAUNCH_LIST}.0.0")
    t.shot("02_equipment_list.png")
    t.click(f"b.{LAUNCH_LIST}.0.0")
    t.click(f"b.{LAUNCH_ORDER}.{LAND}.0")
    t.click(f"b.{LAUNCH_ORDER}.{LAND}.0")  # the second press says yes
    t.shot("03_ordered.png")
    t.close()

    # the survey takes a few ticks for each chunk
    t.ticks(600)
    t.cmd("/indc open Sites")
    t.wait(20)
    t.see(f"b.{OPEN_ORDER}.1.0")
    t.shot("04_sites.png")
    t.click(f"b.{OPEN_ORDER}.1.0")
    t.see(f"b.{CONFIRM}.1.0")
    t.shot("05_what_gets_removed.png")
    t.click(f"b.{SHOW_GONE}.0.0")
    t.shot("06_plan_of_work.png")
    t.click(f"b.{CONFIRM}.1.0")
    t.click(f"b.{PAY}.1.-1")
    t.shot("07_paid.png")
    t.close()

    # clearing and levelling with the men, then the crane, from north and south in turn
    north, south = (x, GROUND + 45, z - 80), (x, GROUND + 45, z + 80, 180.0)
    look(t, "08_clearing_north.png", *north)
    look(t, "09_clearing_south.png", *south)
    for i in range(10, 16):
        drive_off(t)
        t.ticks(3000)
        look(t, f"{i}_going_up.png", *(north if i % 2 else south))
        if i == 10:  # the crane and its men, in the corner that both other cameras miss
            look(t, "10b_crane.png", x - 40, GROUND + 25, z + 12, yaw=41.0, pitch=0.0)
    t.cmd("/gamemode creative @p")
    t.cmd("/indc open Sites")
    t.wait(20)
    t.click(f"b.{OPEN_ORDER}.1.0")
    t.shot("16_order_later.png")
    t.close()
    t.cmd("/gamemode spectator @p")
    for _ in range(5):
        drive_off(t)
        t.ticks(3000)
    t.said.append("[Builders] The whole order is finished.")
    t.said.append(" is installed at ")
    # the crane's arm hung over this part of the fence
    t.expect(f"if block {x - 88} {GROUND} {z + 64} minecraft:iron_bars", "FENCE_CLOSED")
    look(t, "17_finished_north.png", *north)
    look(t, "18_finished_south.png", *south)
    # every quarter with its machines from close by
    for i, (dx, dz) in enumerate([(-48, -48), (48, -48), (-48, 48), (48, 48)]):
        look(t, f"{19 + i}_quarter.png", x + dx, GROUND + 26, z + dz - 34, load=200)
    t.cmd("/gamemode creative @p")
    t.cmd("/indc open Sites")
    t.wait(20)
    t.click("b.62.0.0")
    t.see("title", "Equipment: bought and installed for you")
    t.shot("23_equipment.png")
    t.close()
    t.act(type="save_world", flush=True)
    t.wait(60)
    t.logs()

    r = mod.Steps()
    r.boot()
    r.ticks(60)
    r.cmd("/indc open Sites")
    r.wait(20)
    r.shot("24_after_a_restart.png")
    r.logs()
    return mod.scenario("campus_proof", "A launch site, bought, built and equipped", t, r)


def twice(t, node):
    """The second press says yes."""
    t.click(node)
    t.click(node)


def buy(t, target):
    """The rest of the button's name is the price."""
    for _ in range(2):
        t.s.append({"type": "click_node", "id_prefix": f"{mod.PREFIX}b.{BUY_SPOT}.{target}.", "button": 0})
        t.wait()


def sites(t, order):
    t.cmd("/gamemode creative @p")
    t.cmd("/indc open Sites")
    t.wait(20)
    t.click(f"b.{OPEN_ORDER}.{order}.0")


def confirm(t, order):
    t.ticks(600)
    sites(t, order)
    t.click(f"b.{CONFIRM}.{order}.0")
    t.click(f"b.{PAY}.{order}.-1")


def order_empty(t):
    """The launch site without machines, confirmed and paid."""
    t.click(f"b.{LAUNCH_GEAR}.0.0")
    twice(t, f"b.{LAUNCH_ORDER}.{LAND}.0")
    t.close()
    confirm(t, 1)


def mast(t, stands, marker):
    """Whether the crane's mast stands: nobody sees the blocks that make it solid."""
    x, z = CRANE
    for up in (0, 5, 20):
        t.expect(f"{'if' if stands else 'unless'} block {x} {GROUND + up} {z} minecraft:barrier", f"{marker}:{up}")


def crane_up():
    """A site with its crane at work, seen from the ground and twice from further away."""
    t = arrive()
    order_empty(t)
    t.close()
    for _ in range(2):
        drive_off(t)
        t.ticks(2000)
    mast(t, True, "CRANE_STANDS")
    x, z = CRANE
    look(t, "02_from_the_ground.png", x + 22, GROUND + 1, z - 22, yaw=45.0, pitch=-35.0)
    look(t, "03_it_turns.png", x + 50, GROUND + 25, z - 50, yaw=45.0, pitch=0.0)
    t.ticks(900)
    t.wait(20)
    t.shot("04_it_has_turned.png")
    return t


def campus_crane_cancel():
    t = crane_up()
    sites(t, 1)
    twice(t, f"b.{DROP}.1.0")
    t.shot("05_cancelled.png")
    t.close()
    t.ticks(200)
    mast(t, False, "CRANE_GONE")
    look(t, "06_no_crane.png", CRANE[0] + 50, GROUND + 25, CRANE[1] - 50, yaw=45.0, pitch=0.0)
    t.act(type="save_world", flush=True)
    t.wait(60)
    t.logs()
    return mod.scenario("campus_crane_cancel", "The builders' crane goes with a cancelled order", t)


def campus_crane():
    t = crane_up()
    t.act(type="save_world", flush=True)
    t.wait(60)
    t.logs()

    r = mod.Steps()
    r.boot()
    r.cmd("/tick rate 100")
    r.ticks(200)
    mast(r, True, "CRANE_STILL")
    look(r, "05_after_a_restart.png", CRANE[0] + 50, GROUND + 25, CRANE[1] - 50, yaw=45.0, pitch=0.0)
    for _ in range(9):
        drive_off(r)
        r.ticks(3000)
    r.said.append("[Builders] The whole order is finished.")
    mast(r, False, "CRANE_DONE")
    # the fence went up below the arm while the crane stood
    r.expect(f"if block {CRANE[0] - 4} {GROUND} {CRANE[1]} minecraft:iron_bars", "FENCE_CLOSED")
    look(r, "06_finished.png", CRANE[0] + 50, GROUND + 25, CRANE[1] - 50, yaw=45.0, pitch=0.0)
    r.act(type="save_world", flush=True)
    r.wait(60)
    r.logs()
    return mod.scenario("campus_crane", "The builders' crane through a restart to the end of the job", t, r)


def campus_rest():
    """What the big run leaves out: a building skipped, single machines bought and given back, and the Anvil pad added later,
    cancelled once and ordered again."""
    x, z = SPOT
    t = arrive()

    def add_pad():
        t.cmd("/indc open Launch Site")
        t.wait(20)
        for _ in range(2):
            t.s.append({"type": "click_node", "id_prefix": f"{mod.PREFIX}b.{LAUNCH_ADD}.", "button": 0})
            t.wait()

    order_empty(t)
    t.click(f"l.{PICK_SLOT}.{CONTROL}")
    twice(t, f"b.{SKIP}.1.{CONTROL}")
    t.shot("02_skipped.png")
    t.close()

    # a tank for the test facility, given back while it waits for its building, and a turbine that stays
    test, yard = 1000 + TEST + 1, 1000 + YARD + 1
    t.cmd("/indc open Sites")
    t.wait(20)
    t.click(f"b.{EQUIP}.0.0")
    t.click(f"l.{PICK_TARGET}.{test}")
    t.click(f"l.{PICK_SPOT}.2")
    buy(t, test)
    t.shot("03_one_tank_paid.png")
    t.click(f"b.{REFUND}.1.0")
    t.shot("04_tank_given_back.png")
    t.click(f"l.{PICK_TARGET}.{yard}")
    t.click(f"l.{PICK_SPOT}.0")
    buy(t, yard)
    t.shot("05_one_turbine_paid.png")
    t.close()
    t.cmd("/gamemode spectator @p")
    for _ in range(9):
        drive_off(t)
        t.ticks(3000)
    t.said += ["[Builders] The whole order is finished.", "The Steam Turbine is installed at "]
    look(t, "06_without_control.png", x, GROUND + 45, z + 80, 180.0)

    # with the equipment this time
    t.cmd("/gamemode creative @p")
    t.cmd("/indc open Launch Site")
    t.wait(20)
    t.click(f"b.{LAUNCH_GEAR}.0.0")
    t.shot("07_anvil_offered.png")
    t.close()
    add_pad()
    t.shot("08_anvil_ordered.png")
    t.close()
    confirm(t, 2)
    twice(t, f"b.{DROP}.2.0")
    t.shot("09_anvil_cancelled.png")
    t.close()
    t.ticks(100)
    add_pad()
    t.close()
    confirm(t, 3)
    t.shot("10_anvil_again.png")
    t.close()
    t.cmd("/gamemode spectator @p")
    for _ in range(5):
        drive_off(t)
        t.ticks(3000)
    t.said.append("The Catch Arm is installed at ")
    look(t, "11_anvil_pad.png", x + 46, GROUND + 45, z - 110)
    look(t, "12_anvil_near.png", x + 46, GROUND + 30, z + 10, 180.0)
    t.cmd("/gamemode creative @p")
    t.cmd("/indc open Sites")
    t.wait(20)
    t.shot("13_orders.png")
    t.logs()
    return mod.scenario("campus_rest", "A launch site in parts: skipped, by the piece, cancelled, added later", t)


if __name__ == "__main__":
    mod.write(campus_pages())
    mod.write(campus_proof())
    mod.write(campus_rest())
    mod.write(campus_crane_cancel())
    mod.write(campus_crane())
