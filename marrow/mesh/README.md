# ic_mesh

Models for everything that moves, and the code that draws them. It knows nothing of rules: props come in through `ic_scene.Stage`,
draws go out through Marrow.

| Where | What |
|---|---|
| `data/mesh/NAME.mesh` | a model as text: joints, parts made of simple shapes or of parts of the original's `.icm` files, and its movements |
| `data/mesh/materials.tsv` | material names: original sprite and tint |
| `data/mesh/aliases.tsv` | machines that use another one's model at another size |
| `tools/mesh/build.py` | turns those into `mod/assets/indcomplex/data/mesh/*.bin` (`atlas.bin` holds the pictures) and `mesh/models.blood` (about 2 minutes, needs `..\ref`) |
| `tools/mesh/audit.py` | finds pieces that hang in the air, flicker, or move through walls (1 minute) |
| `tools/mesh/preview.py` | pictures of the packed models without the game: `preview.py OUT.png cnc_mill@running tank` |
| `tools/mesh/show.ps1` | the showroom (`mesh/demo`) in the real game: `smoke` is one picture of each kind of thing, `vehicles` every vehicle and two that drive, `space` rockets, `people` everybody, `crowd` and `people` measure frame time. Several names run in one game start. It runs a copy of the last commit, so commit first |
| `tools/dump/VehicleShapes.java` | runs the original's vehicle renderers, which are code and not files, and writes down every shape they draw (`tools\oracle.ps1 render VehicleShapes -Get`); most vehicles in `data/mesh` began as that |
| `tools/mesh/people.py` | packs skins, outfits, armor and guns of the original into `people.bin` and `mesh/people_names.blood` |
| `mesh/load.blood` | reads the packed files |
| `mesh/anim.blood` | where each joint is, from state and time alone |
| `mesh/scene.blood` | from props to things to draw |
| `mesh/draw.blood` | what is in sight and how detailed; allocates nothing |
| `mesh/person.blood` | how people stand, walk, work and hold things: from a stance to bones |
| `mesh/flame.blood` | fire and smoke of rockets |
| `mesh/arm.blood` | the robot arm: its prop says from where to where, `arm_pose` bends it, `arm_grip` tells where the thing in its fingers is |
| `mesh/people.blood` | draws people: what a person's prop means is at its top, `person_look` makes a look |
| `mesh/gpu.blood` | uploads models as they come into sight, reads their light, submits |

## A new model

1. Write `data/mesh/NAME.mesh`. A name that is not in `machines.tsv` becomes a vehicle or thing and gets the next number.
2. Run `build.py`, `audit.py NAME` and look at `preview.py out\NAME.png NAME NAME@running`.
3. Put a prop with `ic_scene.model_key("NAME")` on the scene. What its fields mean is at the top of `mesh/scene.blood`.
4. Look at it in the game.

## The text format

Sizes are in 1/16 block, x to the right, y up, z to the front.

```
model <id> <w> <d> <h> [scale=] [far=blocks until the far version] [made: what `flown=1` and up show gets a far version each, drawn beside the machine's] [grain=N, coarser pictures for ships] [ground=pixels the floor lies above the origin, or none for no shade] [thing|rocket|lander|arms|piece|reach|rig]   no word: a machine; else what its prop means
joint <name> <parent|-> <px> <py> <pz> axis=x|y|z|none
part <name> <joint> [class and condition words]
  box <mat> x0 y0 z0 x1 y1 z1 [bevel=] [rot=x:deg:px:py:pz] [lo=0]      lo=0: left out from middle distance on
  cyl|cone <mat> <axis> <cx> <cy> <cz> <r> [<r1>] <len> [sides=]
  gear, lathe, tube, plate, loft, quad                                  see emit_prim in geo.py; a lathe with inside=1 is seen from within, like a bowl, with open=1 it has no ends
  hull <mat> <axis> (<place> <from> <to> <half width> <middle>)...      a smooth body through these cross sections [sides= pow= arc= mirror=1]
  solid <mat> x y z x y z ...                                           the convex body around these points [both=1|mirror=1]
  band <mat> (<place> <bottom> <top> <half width below> <half width above>)... [thick=]   a hull with flat sides, for ships; with thick= only its walls
  arch <mat> <x0> <x1> <y> <z> <r> <foot>                               a wheel arch: half round above, straight down to foot
  wheel <hub mat> x y z r width <out>                                   tyre and rim; out is the side its face is on, 0 for both
      every shape: [mirror=1] the same on the other side, [copies=n:dx,dy,dz], [flat=1] one colour without the picture's lines, several rot=
  icm <file> <part>[,<part>...]                                         parts of an original .icm file
  own <model> <part>                                                    a part of another .mesh file
      both: [scale=] [turn=axis:deg] [at=x,y,z] [copies=n:dx,dy,dz] [ring=] [tint=] [mat=] [brand]
fx flame <x> <y> <z> <exit radius> 0 0                                   an engine; the first one is bit 0 of what burns
fx spark|chip|steam|coolant <x> <y> <z> <dx> <dy> <dz> [when=engine|moving|wreck]
spin osc step travel path door press ik2 drive                          see channel() in build.py
link <joint> <other> <x> <y> <z> <long> [from] [to]                     its +z points at that spot of another joint and stretches to it
belt <joint> <tx|ty|tz|rx|ry|rz> <speed> <length> <phase> [wheel]       slides one length and starts over, with work or with the wheels
build <joint> <dx> <dy> <dz> <from> <to>                                the piece comes from there while progress goes from..to
```

A vehicle's `brand_body` takes the paint its prop asks for (`paint_of` in `mesh/scene.blood`), so those parts use the materials `paint`, `paint_86` ... `paint_45`.

Classes say when and how a part is drawn: `glow translucent brand_body brand_accent inside active hot lamp_green lamp_amber lamp_red`, and for
vehicles `driver brake reverse head tail_off tail_on blur blade cargo1..4 dmg4..32 nodmg4..32 engine ab gunfire`, for rockets
`soot=percent flown=flights worn=flights frost landed` (a machine's `flown=` is what it makes, or how far it is: `show_made` in `mesh/screens.blood`; with `glow` it shines), `blink` for red lights on tall things, and `red_light` and `blue_light` for the two sides of a police light bar (`MF_SIREN`). `far` replaces the generated far version.

## How a packed mesh is stored

The file's head (joints, movements, parts, puffs, shade) is plain. Each part then has two meshes, near and middle. The release packs files with
deflate, which finds little in whole vertices one after another, so `columns()` in `tools/mesh/build.py` orders the same numbers differently.
All models together: 17.97 MiB packed before, 7.53 MiB after, no triangle changed. For `n` vertices and `i` indices:

1. Vertices stand in the order in which the triangles first use them.
2. Every number is told as what it is more than the same number of the vertex before, wrapping around: x, y, z (16 bits), the normal's two (8 bits), u, v (16 bits).
3. Then come the bytes in 12 columns of `n`: the low byte of every x, the high byte of every x, the same for y and z, the normal's two, then u and v.
4. An index is told as how far it lies below the first vertex not used yet, 0 being that one; two columns of `i`, low bytes first.

Positions go in steps of 1/64 pixel (vehicles 1/128, far versions of machines 1/32) and pictures in eighths of a pixel. Finer steps cannot be seen and
made the folder 0.9 MiB bigger. `people.bin` is stored by columns too, see `tools/mesh/people.py`.

`unpack` in `mesh/load.blood` puts it back, and `rows_of()` in `build.py` does so for the tools. Both must change together with `columns()`, and the
four letters at the file's start (`ICP3`) with them. A model is read and unpacked when it first comes into sight, at most one a frame, not at the start.

The shade under a model is a picture of 64 by 64 whose first row is always clear, so its first four bytes say how high the ground lies.

## Cost

Marrow draws all instances of a mesh in one go and has room for about 8000 parts a frame. The nearest are drawn whole, then come far versions, and what still does not fit is left out, farthest first. Parts that share a joint and a class become one
mesh, far models are one mesh of plain colours, and models load one a frame when first seen.
A person is one draw, and one more each for armor, held things and the shade under the feet. The 23 nearest have bones of their own; others use
copies that were bent beforehand, eight for each way to move.
