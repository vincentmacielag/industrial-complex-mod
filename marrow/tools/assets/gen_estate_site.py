#!/usr/bin/env python3
"""Writes tools/live/scenarios/estate_site.json, played in the nation map world (LIVE_WORLD=nations): a site is named, grows,
takes in the plot beside it and gets a factory with a generator, which lights it when the free days of town power are over; between
them a Land Grant, movers, and land beside the dock. Three days pass in it: give tools/live.ps1 -Minutes 40.
What it clicks on is PLAYED in mod/estate_live_tests.blood, where a test plays the same clicks without a game."""
import pathlib
import re

import gen_mod_proof as mod

IC = pathlib.Path(__file__).resolve().parents[2]
TEST = (IC / "mod" / "estate_live_tests.blood").read_text(encoding="utf-8")
PLAYED = dict(p.split("=", 1) for p in re.search(r'const PLAYED: str = "([^"]*)"', TEST)[1].split())

SPOT, EAST, WILD = (-1440, 1440), (-1296, 1440), (-2392, 2408)
GROUND = 68
LAMP = tuple(int(n) for n in re.search(r"const EL_LAMP: \(i64, i64\) = \((-?\d+), (-?\d+)\)", TEST).groups())
FREE_DAYS = int(re.search(r"const EL_FREE_DAYS: i64 = (\d+)", TEST)[1])
GARAGE, NEXT_GARAGE = PLAYED["garages"].split(",")

LOT, BUY, SIZE, HERE, PARCEL, DEED, DOCK, MOVERS = 12, 13, 16, 19, 21, 22, 32, 33
RENAME, ADD, BUY_MORE, JOIN, BUILD = 11, 15, 18, 19, 21
FACILITY, FACILITY_ORDER, FACTORY = 30, 34, 3
OPEN_ORDER, CONFIRM, PAY = 41, 51, 52
PICK_TARGET, PICK_SPOT, BUY_SPOT, EQUIP = 56, 58, 60, 62
HIRE_MOVERS = 52


def twice(t, node):
    """The second press says yes."""
    t.click(node)
    t.click(node)


def app(t, name):
    t.cmd(f"/indc open {name}")
    t.wait(20)


def stand(t, at, up=2):
    t.stand(at[0] + 0.5, GROUND + up, at[1] + 0.5)
    t.ticks(100)


def fly(t, name, x, y, z, yaw=180.0, pitch=35.0):
    """A picture from the air at noon."""
    t.cmd("/gamemode spectator @p")
    t.cmd("/time set noon")
    t.cmd("/weather clear")
    t.act(type="teleport", x=x + 0.5, y=y, z=z + 0.5, yaw=yaw, pitch=pitch)
    t.ticks(300)
    t.wait(60)
    t.shot(name)
    t.cmd("/gamemode creative @p")


def parcel(t, size, price):
    app(t, "Buy land")
    t.click("tab.1")
    t.click(f"b.{HERE}.0.0")
    t.click(f"b.{SIZE}.{size}.0")
    twice(t, f"b.{PARCEL}.{price}.0")


def site(t):
    stand(t, SPOT)
    parcel(t, 1, PLAYED["parcel"])
    t.close()
    app(t, "Your site")
    t.click(f"f.{RENAME}.0")
    t.act(type="type_text", text="North Works")
    t.wait(4)
    t.act(type="key", key="enter", action="tap")
    t.wait(14)
    t.see("title", "North Works")
    t.shot("01_named.png")
    t.click(f"b.{ADD}.0.0")
    t.shot("02_strip_on_offer.png")
    twice(t, f"b.{BUY_MORE}.{PLAYED['strip']}.0")
    t.shot("03_strip_bought.png")
    t.close()
    stand(t, EAST)
    parcel(t, 0, PLAYED["small"])
    t.shot("04_plot_beside_it.png")
    t.close()
    app(t, "Your site")
    t.click(f"b.{JOIN}.0.0")
    t.see("title", "North Works")
    t.shot("05_joined.png")


def factory(t):
    """Ordered with the generator for its spot; both are there when the crew has gone."""
    t.click(f"b.{BUILD}.0.0")
    t.click(f"l.{FACILITY}.{FACTORY}")
    t.shot("06_factory.png")
    t.click(f"b.{FACILITY_ORDER}.0.0")
    t.close()
    t.ticks(600)
    app(t, "Sites")
    t.click(f"b.{OPEN_ORDER}.1.0")
    t.click(f"b.{CONFIRM}.1.0")
    t.click(f"b.{PAY}.1.-1")
    t.shot("07_paid.png")
    t.close()
    app(t, "Sites")
    t.click(f"b.{EQUIP}.0.0")
    target, berth = PLAYED["target"], PLAYED["berth"]
    t.click(f"l.{PICK_TARGET}.{target}")
    t.click(f"l.{PICK_SPOT}.{berth}")
    # the rest of its name is the price
    for _ in range(2):
        t.s.append({"type": "click_node", "id_prefix": f"{mod.PREFIX}b.{BUY_SPOT}.{target}.", "button": 0})
        t.wait()
    t.shot("08_generator_ordered.png")
    t.close()


def grant(t):
    stand(t, WILD, 30)
    t.cmd("/gamemode survival @p")
    t.cmd("/item replace entity @p weapon.mainhand with indcomplex:land_grant 1")
    t.wait(4)
    t.act(type="click", x=320, y=180, button=1, action="tap", space="gui")
    t.ticks(20)
    t.wait(10)
    t.said.append(PLAYED["grant"].replace("_", " "))
    t.expect("unless items entity @p container.* indcomplex:land_grant", "GRANT_USED")
    t.shot("10_land_grant.png")
    t.cmd("/gamemode creative @p")


def lot(t, number, price):
    app(t, "Buy land")
    t.click(f"l.{LOT}.{number}")
    twice(t, f"b.{BUY}.{number}.{price}")
    t.close()


def movers(t):
    """A lathe goes from one garage of the home park into the next."""
    t.stand(103.5, 73, -40.5)
    lot(t, 0, 2500)
    lot(t, 1, 2500)
    t.ticks(1200)
    t.cmd("/setblock 103 72 -55 indcomplex:manual_lathe")
    # the first use takes a lathe from /setblock over
    t.act(type="teleport", x=103.5, y=72, z=-57.5, yaw=0.0, pitch=20.0)
    t.ticks(40)
    t.wait(20)
    t.act(type="click", x=320, y=180, button=1, action="tap", space="gui")
    t.ticks(6)
    t.wait(20)
    t.see("title", "Manual Lathe")
    t.close()
    app(t, "Buy land")
    t.click("tab.2")
    t.click(f"l.{DEED}.{GARAGE}")
    t.click(f"b.{MOVERS}.{GARAGE}.0")
    t.ticks(40)
    t.wait(10)
    t.see("title", "Hire movers")
    t.shot("20_movers.png")
    twice(t, f"b.{HIRE_MOVERS}.{PLAYED['movers']}.0")
    t.shot("21_movers_booked.png")
    t.close()
    t.ticks(1400)
    t.expect("if block 103 72 -55 minecraft:air", "LATHE_GONE")
    t.said.append("Movers delivered ")
    fly(t, "22_both_garages.png", 113, 82, -34, 180.0, 30.0)


def dock(t):
    t.stand(-3140.5, 90, -8950.5)
    t.ticks(200)
    lot(t, PLAYED["dock"], 12600000)
    app(t, "Buy land")
    t.click("tab.1")
    t.click(f"b.{DOCK}.0.0")
    t.shot("30_next_to_my_dock.png")
    t.click("b.20.0.0")
    t.shot("31_first_square.png")
    t.close()


def later(t):
    """The factory is up, with its generator in place, and the free days of town power are over."""
    stand(t, SPOT, 40)
    t.cmd("/tick rate 250")
    for _ in range(FREE_DAYS // 1500):
        t.ticks(1500)
    t.cmd("/tick rate 100")
    t.said.append("the free days are over")
    fly(t, "40_the_site.png", SPOT[0], GROUND + 60, SPOT[1] + 130)
    t.said.append("The Steam Turbine is installed at ")
    app(t, "Your site")
    t.shot("41_site_with_factory.png")
    t.close()


def put(t, item, at):
    """Sets it on the ground by hand: from here a look 60 degrees down meets the block south of the player."""
    x, z = at
    t.cmd(f"/fill {x - 1} {GROUND - 1} {z - 2} {x + 1} {GROUND - 1} {z + 1} minecraft:stone")
    t.cmd(f"/fill {x - 1} {GROUND} {z - 2} {x + 1} {GROUND + 3} {z + 1} minecraft:air")
    t.stand(x + 0.5, GROUND, z - 0.5, 60.0)
    use(t, item)
    t.expect(f"if block {x} {GROUND} {z} {item}", f"STANDS:{item.split(':')[1]}")


def use(t, item, count=1):
    t.cmd(f"/item replace entity @p weapon.mainhand with {item} {count}")
    t.wait(4)
    t.act(type="click", x=320, y=180, button=1, action="tap", space="gui")
    t.ticks(20)
    t.wait(10)


def lamp(t, lit, marker):
    t.ticks(100)
    t.expect(f"if block {LAMP[0]} {GROUND} {LAMP[1]} indcomplex:light_highbay[lit={lit}]", marker)


def night(t, name):
    t.cmd("/time set midnight")
    t.act(type="teleport", x=LAMP[0] + 0.5, y=GROUND + 3, z=LAMP[1] - 9.5, yaw=0.0, pitch=15.0)
    t.ticks(40)
    t.wait(40)
    t.shot(name)


def town_power(t):
    put(t, "indcomplex:light_highbay", LAMP)
    lamp(t, "true", "LAMP_FROM_THE_TOWN")
    night(t, "43_lamp_from_the_town.png")
    t.cmd("/time set noon")


def own_power(t):
    """Nobody ordered town power, so the lamp is out; it burns again on the site's own."""
    x, y, z, yaw = (int(n) for n in PLAYED["front"].split(","))
    stand(t, (LAMP[0], LAMP[1] - 10))
    lamp(t, "false", "LAMP_OUT")
    night(t, "44_free_days_over.png")
    t.act(type="teleport", x=x + 0.5, y=y, z=z + 0.5, yaw=float(yaw), pitch=0.0)
    t.ticks(40)
    t.wait(20)
    use(t, "minecraft:coal", 16)
    use(t, "minecraft:water_bucket")
    t.cmd("/item replace entity @p weapon.mainhand with minecraft:air")
    t.shot("45_generator_fuelled.png")
    t.said += ["Added 15 to the Steam Turbine", "Filled the boiler"]
    lamp(t, "true", "LAMP_FROM_THE_SITE")
    night(t, "46_lit_by_its_own_power.png")
    app(t, "Town power")
    t.shot("47_town_power.png")
    t.close()


def estate_site():
    t = mod.Steps()
    t.boot()
    t.cmd("/gamemode creative @p")
    t.cmd("/tick rate 100")
    t.cmd("/indc money give @p 90000000")
    site(t)
    factory(t)
    town_power(t)
    grant(t)
    movers(t)
    dock(t)
    later(t)
    own_power(t)
    t.logs()
    return mod.scenario("estate_site", "A site is named, grows and joins a plot; Land Grant, movers, land beside the dock", t)


if __name__ == "__main__":
    mod.write(estate_site())
