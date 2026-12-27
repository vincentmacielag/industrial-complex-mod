#!/usr/bin/env python3
"""Writes tools/live/scenarios/heron_flight.json: a satellite job flown on a Heron with nobody aboard, filmed from the
ground 60 blocks away from liftoff until the booster stands on the landing pad again."""
import csv

from gen_mod_proof import Steps, scenario, write
from gen_space_proof import DELIVER, FUEL, GO, ROOT, TEST, aim, give, gallery, sprint, sure

SITE = [("launch_mount", 0), ("flight_console", 8), ("tracking_dish", 12), ("propellant_tank", 16), ("propellant_tank", 20), ("landing_pad", 40)]
BUILD = "b.13.0.0"
# (ticks after ignition, picture, where from, pitch). Separation is near 900, the entry burn at 1800, the landing burn at 2400.
FILM = [(45, "03_liftoff", 0, -10), (110, "04_climb", 0, -25), (200, "05_climb_higher", 0, -45), (915, "06_separation", 0, -80),
        (2420, "07_landing_burn", 40, -45), (2470, "08_landing_burn_low", 40, -20)]


def typed(t, text):
    """A command as a player types it, in the chat."""
    t.act(type="key", key="T", action="tap")
    t.wait(10)
    t.act(type="type_text", text=text)
    t.wait(4)
    t.act(type="key", key="enter", action="tap")
    t.ticks(6)
    t.wait(20)


def build():
    with open(ROOT / "data/space/kits.tsv", encoding="utf-8", newline="") as f:
        parts = [p.rsplit(":", 1) for r in csv.DictReader(f, delimiter="\t") if r["rocket"] == "heron" for p in r["items"].split(" ")]
    t = Steps()
    t.boot()
    for c in ("/gamemode survival @p", "/clear @p", "/forceload add -48 -64 63 63"):
        t.cmd(c)
    for item, x in SITE:
        t.cmd(f"/setblock {x} -60 4 indcomplex:{item}")
    t.wait(10)
    for item, x in SITE:
        t.use(x, aim(item))
        if item in ("launch_mount", "flight_console"):
            t.close()
    for x in range(28, 32):
        for row, pitch in enumerate((18.7, 2.0, -15.0)):
            t.cmd(f"/setblock {x} {row - 60} 4 indcomplex:mission_screen[facing=north]")
            t.wait(4)
            t.use(x, pitch)
    t.use(8)
    t.click("tab.1")
    t.click("l.24.1")
    t.shot("01_job.png")
    t.close()
    give(t, parts)
    t.use(0)
    t.click("tab.1")
    t.click(DELIVER)
    t.click(BUILD)
    t.close()
    sprint(t, 8500)
    t.cmd("/clear @p")
    give(t, [("liquid_oxygen", 64), ("jet_fuel_barrel", 16)])
    t.use(0)
    t.click(FUEL)
    t.ticks(10)
    t.wait(20)
    t.click(TEST)
    t.close()
    sprint(t, 1300)
    t.cmd("/clear @p")
    give(t, [("liquid_oxygen", 64), ("jet_fuel_barrel", 16)])
    t.use(0)
    t.click(FUEL)
    t.ticks(10)
    t.wait(20)
    t.shot("02_ready.png")
    sure(t, GO)
    t.close()
    # The countdown takes 200 ticks. Slow enough that a picture is taken in the tick it is meant for.
    t.stand(30.0, -60.0, 0.5, 0.0)
    t.shot("02b_mission_screen.png")
    # The link in the chat, as a player clicks it: does the game ask first?
    t.act(type="key", key="T", action="tap")
    t.wait(10)
    t.shot("02c_link_in_the_chat.png")
    t.act(type="click", x=235, y=315, button=0, action="tap", space="gui")
    t.wait(15)
    t.shot("02d_after_the_click.png")
    for _ in range(2):
        t.act(type="key", key="escape", action="tap")
        t.wait(5)
    now = -130
    for at, name, x, pitch in FILM:
        t.stand(x + 0.5, -60.0, -56.0, pitch)
        now += 4
        t.ticks(at - now)
        t.shot(f"{name}.png")
        now = at + 2
    t.ticks(200)
    t.stand(40.5, -60.0, -36.0, -14.0)
    gallery(t, "09_booster_on_the_pad.png")
    sprint(t, 1200)
    t.use(8)
    t.shot("10_console_after.png")
    t.close()
    t.stand(30.0, -60.0, 0.5, 0.0)
    gallery(t, "11_mission_screen_after.png")
    # The same flight again as a replay: from the start, then in steps of five seconds.
    typed(t, "/webcast replay")
    t.see("ic.cast.tag", "REPLAY")
    t.see("ic.cast.title", "HERON LAUNCH")
    t.shot("12_webcast_countdown.png")
    for steps, name in ((2, "13_webcast_liftoff"), (4, "14_webcast_climb"), (5, "15_webcast_staging"), (9, "16_webcast_coming_down"), (6, "17_webcast_landing"), (3, "18_webcast_pad")):
        for _ in range(steps):
            t.act(type="key", key="right", action="tap")
            t.wait(2)
        t.wait(8)
        t.shot(f"{name}.png")
    t.act(type="key", key="escape", action="tap")
    t.wait(20)
    t.shot("19_own_eyes_again.png")
    # The same from where the game has no chunks of the site.
    t.act(type="teleport", x=3000.5, y=-60.0, z=3000.5, yaw=0.0, pitch=0.0)
    t.s.append({"method": "POST", "path": "/wait", "body": {"idle": True, "timeout_ms": 120000}})
    typed(t, "/webcast replay")
    t.see("ic.cast.tag", "REPLAY")
    t.act(type="key", key="3", action="tap")
    t.wait(20)
    t.shot("20_from_afar_pad.png")
    t.act(type="key", key="4", action="tap")
    t.wait(20)
    t.shot("21_from_afar_tracking.png")
    t.act(type="key", key="0", action="tap")
    for steps, name in ((3, "22_from_afar_climb"), (17, "23_from_afar_high"), (6, "24_from_afar_landing")):
        for _ in range(steps):
            t.act(type="key", key="right", action="tap")
            t.wait(2)
        t.wait(8)
        t.shot(f"{name}.png")
    t.act(type="key", key="escape", action="tap")
    t.wait(10)
    t.logs()
    return scenario("heron_flight", "A satellite for a customer", t)


if __name__ == "__main__":
    write(build())
