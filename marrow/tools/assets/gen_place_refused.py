#!/usr/bin/env python3
"""Writes tools/live/scenarios/place_refused.json: what a player sets down without room is refused by the game. The grass that
stood there comes back, the hand keeps exactly what it had, and nothing lies on the ground. With room it stands and one is gone.
Vault doors and roulette tables are in realm_proof."""
import json
import os

OUT = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "live", "scenarios", "place_refused.json")
# x, item, how many in the hand (a machine does not stack), game mode, is there room, how many are left
CASES = [(0, "manual_lathe", 1, "survival", False, 1), (20, "fridge_case", 5, "survival", False, 5), (40, "manual_lathe", 1, "creative", False, 1),
         (60, "fridge_case", 1, "survival", False, 1), (80, "manual_lathe", 1, "survival", True, 0), (100, "fridge_case", 5, "survival", True, 4)]


def cmd(text):
    return {"type": "cmd", "text": text}


def wait(**what):
    return {"method": "POST", "path": "/wait", "body": {**what, "timeout_ms": 120000}}


steps = [wait(splash_done=True), wait(state_eq={"field": "in_world", "value": True}), wait(frames=5), cmd("/gamerule spawn_mobs false"),
         wait(ticks=80), cmd("/clear @p")]
marks = []
for n, (x, item, count, mode, room, left) in enumerate(CASES, 1):
    tag, at = f"{n}_{item}", f"{x} -60 2"
    steps += [cmd(f"/gamemode {mode} @p"),
              {"type": "act", "action": {"type": "teleport", "x": x + 0.5, "y": -60.0, "z": 0.5, "yaw": 0.0, "pitch": 45.0}}, wait(idle=True)]
    if not room:
        steps += [cmd(f"/fill {x - 2} -60 1 {x + 2} -58 4 minecraft:stone"), cmd(f"/fill {x} -60 1 {x} -58 1 minecraft:air")]
    steps += [cmd(f"/setblock {at} minecraft:short_grass"), cmd(f"/item replace entity @p weapon.mainhand with indcomplex:{item} {count}"),
              wait(ticks=10), wait(frames=5),
              {"type": "act", "action": {"type": "click", "x": 320, "y": 180, "button": 1, "action": "tap", "space": "gui"}},
              wait(ticks=40), wait(frames=5)]
    hand = f"if items entity @s weapon.mainhand indcomplex:{item}[count={left}]" if left else "unless items entity @s weapon.mainhand *"
    there = f"if block {at} " + (f"indcomplex:{item}" if room else "minecraft:short_grass")
    steps += [cmd(f"/execute {there} run say PLACE:{tag}"),
              cmd(f"/execute as @p at @s {hand} unless entity @e[type=item,distance=..12] run say HAND:{tag}"), wait(frames=4),
              {"type": "screenshot", "stage": "final", "save": f"0{n}_{item}.png", "non_blank": True},
              cmd("/clear @p"), cmd("/kill @e[type=item]")]
    marks += [f"PLACE:{tag}", f"HAND:{tag}"]
steps += [wait(ticks=200), {"type": "logs", "since": 0}]

with open(OUT, "w", encoding="utf-8", newline="\n") as f:
    json.dump({"version": 1, "id": "place_refused", "title": "What a refused placement leaves behind", "java_version": 25, "mods": [],
               "mc_versions": ["26.4.1"], "viewport": [1280, 720], "gui_scale": 2, "timeout_ms": 240000,
               "world": {"name": "place_refused", "preset": "superflat", "time": 6000, "weather": "clear", "difficulty": "peaceful"},
               "env": {"ALSOFT_DRIVERS": "null"}, "markers_steps": marks, "steps": steps,
               "assertions": [{"type": "state_eq", "field": "in_world", "value": True}, {"type": "state_eq", "field": "trap_count", "value": 0}]}, f)
    f.write("\n")
print(len(steps), "steps,", len(marks), "marks")
