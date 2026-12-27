#!/usr/bin/env python3
"""Writes tools/live/scenarios/estate_proof.json, played in the nation map world (LIVE_WORLD=nations): a lot of the home
park is bought, gets its building and its name and is sold back; then land is bought, grown and built on, and an outline is
placed by looking at the ground. The test "the live run's land" in build/estate_tests.blood keeps SPOT, LAND and GROUND true."""
import csv
import pathlib

import gen_mod_proof as mod

# the middle of a free 192 x 192 square, its price and its ground
SPOT = (-1440, 1440)
LAND = 31000
GROUND = 68

NATION, LOT, BUY, SIZE, PARCEL, DEED, SELL, SITE, LEAVE = 10, 12, 13, 16, 21, 22, 26, 29, 31
SITE_EDGES, SITE_BUILD, SITE_HIRE, SITE_ADD, SITE_BESIDE = 20, 21, 22, 15, 16
FACILITY, FACILITY_ORDER = 30, 34
CONFIRM, PAY = 51, 52
PICK, AIM = 20, 39

IC = pathlib.Path(__file__).resolve().parents[2]


def rows(path):
    with open(IC / "data" / path, encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f, delimiter="\t", quoting=csv.QUOTE_NONE))


def home_park(t):
    lots = rows("property/lots.tsv")
    at = next(i for i, l in enumerate(lots) if l["kind"] == "shop" and l["tier"] == "1")
    lot = lots[at]
    x0, z0, x1, z1, y, price = (int(lot[k]) for k in ("x0", "z0", "x1", "z1", "y", "price"))
    south = int(lot["sz"]) > (z0 + z1) // 2
    mid = (x0 + x1 + 1) / 2

    def look(name, away=20, up=9, pitch=22.0):
        # yaw 180 looks north, at a front that looks south
        t.act(type="teleport", x=mid, y=y + up, z=(z1 + away) if south else (z0 - away), yaw=180.0 if south else 0.0, pitch=pitch)
        t.ticks(40)
        t.wait(40)
        t.shot(name)

    # the map's own ground and boards are not in this tree yet: a level lawn around the lot, and its board
    look("00_as_it_is.png")
    west, east, north, far = x0 - 12, x1 + 12, z0 - 12, z1 + 50
    step = 32000 // ((east - west + 1) * (far - north + 1))
    for low in range(y + 1, y + 34, step):
        t.cmd(f"/fill {west} {low} {north} {east} {low + step - 1} {far} minecraft:air")
    t.cmd(f"/fill {west} {y} {north} {east} {y} {far} minecraft:grass_block")
    t.cmd(f"/setblock {lot['sx']} {lot['sy']} {lot['sz']} indcomplex:for_sale_sign[facing={'south' if south else 'north'}]")
    look("01_empty_lot.png")
    look("02_for_sale_board.png", 3, 1, 12.0)
    t.cmd("/indc open Buy land")
    t.wait(20)
    t.shot("03_buy_land.png")
    t.click(f"l.{LOT}.{at}")
    t.shot("04_the_lot.png")
    t.click(f"b.{BUY}.{at}.{price}")  # the second press says yes
    t.click(f"b.{BUY}.{at}.{price}")
    t.shot("05_bought.png")
    t.close()
    t.ticks(200)
    look("06_shop_with_its_name.png")
    look("07_name_from_near.png", 7, 4, 0.0)
    t.act(type="teleport", x=mid, y=y + 30, z=z1 + 45, yaw=180.0, pitch=35.0)
    t.ticks(40)
    t.wait(40)
    t.shot("08_park_from_above.png")
    t.cmd("/indc open Buy land")
    t.wait(20)
    t.click("tab.2")
    t.shot("09_my_land.png")
    t.click(f"l.{DEED}.1")
    t.click(f"b.{LEAVE}.1.1")
    t.ticks(100)
    t.wait(20)
    t.shot("10_before_a_sale.png")
    t.click(f"b.{SELL}.1.{round(price * 0.85)}")
    t.shot("11_sold.png")
    t.close()
    t.ticks(200)
    look("12_yard_again.png")


def own_site(t):
    x, z = SPOT
    t.stand(x + 0.5, GROUND + 2, z + 0.5)
    t.ticks(100)
    t.cmd("/indc open Buy land")
    t.wait(20)
    t.click("tab.1")
    t.click("b.19.0.0")
    t.click(f"b.{SIZE}.1.0")
    t.shot("20_free_land.png")
    t.click(f"b.{PARCEL}.{LAND}.0")  # the second press says yes
    t.click(f"b.{PARCEL}.{LAND}.0")
    t.shot("21_land_bought.png")
    t.close()
    t.cmd("/indc open Your site")
    t.wait(20)
    t.shot("22_your_site.png")
    t.click(f"b.{SITE_ADD}.0.0")
    t.shot("23_add_land.png")
    t.click(f"b.{SITE_BESIDE}.0.0")
    t.shot("24_a_strip.png")
    t.click(f"b.{SITE_ADD}.0.0")
    t.click(f"b.{SITE_EDGES}.0.0")
    t.click(f"b.{SITE_BUILD}.0.0")
    t.shot("25_what_to_build.png")
    t.click(f"l.{FACILITY}.0")
    t.shot("26_small_headquarters.png")
    t.click(f"b.{FACILITY_ORDER}.0.0")
    t.shot("27_surveying.png")
    t.close()
    t.ticks(600)
    t.cmd("/indc open Sites")
    t.wait(20)
    t.click("b.41.1.0")
    t.shot("28_the_order.png")
    t.click(f"b.{CONFIRM}.1.0")
    t.click(f"b.{PAY}.1.-1")
    t.shot("29_paid.png")
    t.close()


def fly(t, name, x, up, z, yaw=0.0, pitch=35.0):
    """A picture from the air. The hour and the sky are set, for thousands of ticks go by here."""
    t.cmd("/time set noon")
    t.cmd("/weather clear")
    t.cmd("/gamemode spectator @p")
    t.act(type="teleport", x=x + 0.5, y=GROUND + up, z=z + 0.5, yaw=yaw, pitch=pitch)
    t.wait(60)
    t.shot(name)
    t.cmd("/gamemode creative @p")


def road(t):
    """The road leaves the north edge at x -1355, towards the road 370 blocks north."""
    t.stand(-1355.5, GROUND + 6, 1330.5)
    t.ticks(1500)
    fly(t, "29c_road_from_the_plot.png", -1356, 28, 1365, 180.0, 30.0)
    fly(t, "29d_road_and_plot.png", -1356, 30, 1290, 0.0, 30.0)


def sorter(t):
    """Two chests in the headquarters: the sorter hired on the site puts the iron together."""
    west, east = "-1520 68 1359", "-1515 68 1359"
    t.stand(-1516.5, GROUND, 1360.5)
    t.cmd(f"/setblock {west} minecraft:chest")
    t.cmd(f"/setblock {east} minecraft:chest")
    t.cmd(f"/item replace block {west} container.0 with minecraft:iron_ingot 40")
    t.cmd(f"/item replace block {east} container.0 with minecraft:iron_ingot 5")
    t.cmd(f"/item replace block {east} container.1 with minecraft:cobblestone 9")
    t.cmd("/indc open Your site")
    t.wait(20)
    t.click(f"b.{SITE_HIRE}.0.0")
    t.click(f"b.{SITE_HIRE}.0.0")
    t.shot("40_sorter_hired.png")
    # the page grows when the sorter begins: closed only once it stands still
    t.ticks(200)
    t.wait(20)
    t.shot("40b_sorter_on_the_page.png")
    t.close()
    t.ticks(600)
    t.expect(f"unless items block {east} container.* minecraft:iron_ingot if items block {east} container.* minecraft:cobblestone", "IRON_TOGETHER")
    t.act(type="teleport", x=-1516.5, y=GROUND, z=1362.5, yaw=180.0, pitch=10.0)
    t.wait(40)
    t.shot("41_sorter_at_work.png")


def oil_gear(t):
    """A refinery is refused on one's own site: no block stays, and the item comes back."""
    x, z = SPOT
    t.cmd("/gamemode survival @p")
    t.cmd("/clear @p")
    t.stand(x + 20.5, GROUND + 2, z + 20.5, 60.0)
    t.cmd("/item replace entity @p weapon.mainhand with indcomplex:refinery 1")
    t.wait(4)
    t.act(type="click", x=320, y=180, button=1, action="tap", space="gui")
    t.ticks(60)
    t.wait(20)
    t.expect("if items entity @p container.* indcomplex:refinery", "REFINERY_BACK")
    t.shot("29b_refinery_refused.png")
    t.cmd("/clear @p")
    t.cmd("/gamemode creative @p")


def outline(t):
    x, z = SPOT
    pieces = [p for p in rows("building/catalogue.tsv") if p["kind"] == "piece"]
    at = next(i for i, p in enumerate(pieces) if p["id"] == "garage")  # in sight without scrolling
    t.stand(x - 60.5, GROUND + 3, z - 60.5, 25.0)
    t.cmd("/indc open Builders")
    t.wait(20)
    t.click(f"l.{PICK}.{at}")
    t.shot("30_builders.png")
    t.click(f"b.{AIM}.0.0")
    t.wait(20)
    t.shot("31_outline.png")
    t.act(type="click", x=320, y=180, button=0, action="tap", space="gui")
    t.ticks(6)
    t.wait(20)
    t.shot("32_outline_turned.png")
    t.act(type="click", x=320, y=180, button=1, action="tap", space="gui")
    t.ticks(6)
    t.wait(20)
    t.shot("33_outline_placed.png")


def later(t):
    """The garage goes up beside the headquarters; the front of both looks south."""
    for i in range(34, 37):
        fly(t, f"{i}_going_up.png", -1500, 16, 1408, 180.0, 28.0)
        t.ticks(350)
    t.ticks(1500)
    fly(t, "37_both_done.png", -1510, 24, 1412, 180.0, 32.0)
    fly(t, "38_name_over_the_door.png", -1517, 5, 1384, 180.0, 5.0)


def estate_proof():
    t = mod.Steps()
    t.boot()
    t.cmd("/gamemode creative @p")
    t.cmd("/tick rate 100")
    t.cmd("/indc money give @p 90000000")
    home_park(t)
    own_site(t)
    road(t)
    oil_gear(t)
    outline(t)
    later(t)
    sorter(t)
    t.logs()
    return mod.scenario("estate_proof", "A lot of the home park, land of one's own and a building ordered on it", t)


if __name__ == "__main__":
    mod.write(estate_proof())