#!/usr/bin/env python3
"""Writes tools/live/scenarios/build_raid.json: a player's gate while raiders stand in front of it. The road for trials ends
twelve blocks before the gate; on a way of fifty blocks a convoy is always ambushed at its very end."""
import gen_mod_proof as mod
from gen_build_proof import ORDER, OUTLINE, PICK, hold, pass_time, right_click

FENCE = 0
RAIDER = "@e[type=indcomplex:industrial_npc,distance=..14]"


def leaf(t, block, marker):
    t.expect(f"if block 0 -60 12 {block}", marker)


def raiders(t, word, marker):
    t.expect(f"positioned 0 -60 2 {word} entity {RAIDER}", marker)


def build_raid():
    t = mod.Steps()
    t.boot()
    for c in ("/gamemode survival @p", "/forceload add -112 -96 111 31", "/clear @p", "/time set 2000", "/indc money give @p 200000"):
        t.cmd(c)
    t.ticks(60)

    hold(t, "indcomplex:tablet")
    t.stand(-6.5, -60.0, 12.5, -70.0)
    right_click(t)
    t.see("title", "Tablet")
    t.click("tile.Builders")
    t.click("tab.1")
    t.click(f"l.{PICK}.{FENCE}")
    t.click(f"b.{OUTLINE}.0.0")
    t.see("title", "Draw the wall")
    t.click(f"b.{ORDER}.2080.0")
    t.close()
    t.cmd("/clear @p")
    t.stand(0.5, -60.0, -6.5, 5.0)
    pass_time(t, 1400)
    leaf(t, "indcomplex:fort_andesite_wall", "GATE:shut")

    # the street of the trial road runs along x 0 up to z 0
    t.stand(-91.5, -60.0, 0.5, 10.0)
    t.cmd("/indc traffic buildroad")
    t.ticks(20)
    t.expect("if block 0 -61 -20 minecraft:gray_concrete", "ROAD:built")
    t.stand(0.5, -60.0, 9.5, 5.0)
    t.ticks(40)
    raiders(t, "unless", "BEFORE:nobody_near")
    leaf(t, "minecraft:air", "BEFORE:opens_for_its_owner")
    t.shot("60_open_for_its_owner.png")

    t.stand(0.5, -60.0, -49.5, 5.0)
    t.cmd("/indc convoy test")
    t.stand(14.5, -60.0, -14.5, 5.0)
    t.ticks(80)
    t.shot("61_raiders.png")
    t.stand(0.5, -60.0, 9.5, 5.0)
    t.ticks(40)
    raiders(t, "if", "RAID:raiders_near")
    leaf(t, "indcomplex:fort_andesite_wall", "RAID:shut_for_its_owner")
    raiders(t, "if", "RAID:raiders_still_near")
    t.shot("62_shut_for_its_owner.png")
    # the convoy waits for 500 ticks and drives on; the raiders leave with it
    pass_time(t, 1600)
    raiders(t, "unless", "AFTER:raiders_gone")
    leaf(t, "minecraft:air", "AFTER:opens_again")
    t.shot("63_open_again.png")
    t.logs()
    return mod.scenario("build_raid", "A gate stays shut for its owner while raiders are near", t)


if __name__ == "__main__":
    mod.write(build_raid())
