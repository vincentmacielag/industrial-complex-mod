#!/usr/bin/env python3
"""Writes the models of the casino into data/mesh: python tools/mesh/casino.py, then build.py.

Measures are the original's (client/casino/GameRenderer.java and SignRenderer.java), in pixels, from the middle of the controller's
block; +z looks at the player. What moves is a model of its own, which the game turns and carries: reel, lever, wheel, ball, die,
card and chip. Words are written by the game. Bulbs go round in four groups: switch 4, 8, 16 or 32 lights one of them.
"""
import os

DATA = os.path.join(os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__)))), 'data', 'mesh')
RED = {1, 3, 5, 7, 9, 12, 14, 16, 18, 19, 21, 23, 25, 27, 30, 32, 34, 36}
WHEEL = [0, 32, 15, 19, 4, 21, 2, 25, 17, 34, 6, 27, 13, 36, 11, 30, 8, 23, 10, 5, 24, 16, 33, 1, 20, 14, 31, 9, 22, 18, 29, 7, 28, 12, 35, 3, 26]
GROUPS = (4, 8, 16, 32)


class Model:
    def __init__(self, name, note, size='1 1 1', far=48, ground='', dx=8, dz=8):
        self.name, self.dx, self.dz, self.parts = name, dx, dz, {}
        self.head = ['mesh 1', '# ' + note, f'model {name} {size} thing far={far}{ground}', 'joint root - 0 0 0']

    def put(self, line, part='body'):
        self.parts.setdefault(part, []).append('  ' + line)

    def box(self, mat, x0, y0, z0, x1, y1, z1, part='body', more=''):
        self.put('box %s %s%s' % (mat, ' '.join(f'{v:g}' for v in (x0 - self.dx, y0, z0 - self.dz, x1 - self.dx, y1, z1 - self.dz)), more and ' ' + more), part)

    def cyl(self, mat, axis, x, y, z, r, length, sides, part='body', more=''):
        self.put(f'cyl {mat} {axis} {x - self.dx:g} {y:g} {z - self.dz:g} {r:g} {length:g} sides={sides}{more and " " + more}', part)

    def bulb(self, group, x0, y0, z0, x1, y1, z1, on='bulb_on', off='bulb_dim'):
        bit = GROUPS[group % 4]
        self.box(on, x0, y0, z0, x1, y1, z1, f'lit{bit} root glow dmg{bit}', 'lo=0')
        self.box(off, x0, y0, z0, x1, y1, z1, f'dim{bit} root nodmg{bit}')

    def chips(self, x, y, z, value, n):
        for i in range(n):
            self.cyl(f'chip_{value}', 'y', x, y + 0.45 + i * 0.9, z, 1.7, 0.8, 14)

    def write(self):
        lines = list(self.head)
        for part, prims in self.parts.items():
            lines += ['part ' + (part if ' ' in part else part + ' root'), *prims]
        with open(os.path.join(DATA, self.name + '.mesh'), 'w', encoding='utf-8', newline='\n') as f:
            f.write('\n'.join(lines) + '\n')


GLOW = 'glow root glow'


def slot():
    m = Model('casino_slot', 'A slot machine without reels and lever. `reverse` is the light on top after a win.', '1 1 2', 80)
    m.box('gloss', 1, 0, 1, 15, 4, 15, more='bevel=0.4')
    m.box('gold', 0.5, 4, 0.5, 15.5, 5, 15.5, more='bevel=0.3')
    m.box('lacquer', 2, 5, 3, 14, 13, 14, more='bevel=0.3')
    for x in (1.5, 14):
        m.box('gold', x, 5, 2.5, x + 0.5, 13, 14.5)
    m.box('gloss', 1.5, 11, 11, 14.5, 13.5, 16, more='bevel=0.4')
    m.box('gold', 1.5, 13.5, 11, 14.5, 14, 16)
    for i in range(4):
        m.box('led_red' if i == 3 else 'led_amber', 3 + i * 3, 11.8, 14.4, 5 + i * 3, 14.3, 15.6, GLOW)
    m.box('mirror', 4, 5.5, 12, 12, 7.5, 16, more='bevel=0.4')
    m.box('gloss', 5, 6.5, 12.5, 11, 7.7, 15.5)
    for b in ((2, 14, 3, 14, 15.5, 14), (2, 25.5, 3, 14, 27, 14), (2, 14, 3, 3, 27, 14), (13, 14, 3, 14, 27, 14)):
        m.box('gold', *b)
    m.box('gloss', 3, 15.5, 3, 13, 25.5, 5.2)
    for i in range(3):
        m.cyl('gloss', 'x', 4.8 + i * 3.2, 20.5, 8.5, 0.6, 3.3, 8)
    for x in (6.4, 9.6):
        m.box('gold', x - 0.12, 15.5, 5.2, x + 0.12, 25.5, 12.6)
    m.box('led_red', 2.6, 20.4, 13.5, 13.4, 20.7, 13.7, GLOW)
    m.box('gloss', 3, 15.5, 12.4, 13, 16.9, 13.4)
    m.box('gloss', 3, 24.1, 12.4, 13, 25.5, 13.4)
    m.box('gold', 1, 27, 2, 15, 32, 13.6, more='bevel=0.5')
    m.box('gloss', 2, 27.8, 11.8, 14, 31, 14)
    for i in range(6):
        m.bulb(i, 2.1 + i * 2.2, 31.2, 13.4, 2.9 + i * 2.2, 32, 14.3)
    for k, y in enumerate(range(16, 26, 3)):
        for x in (1.6, 13.6):
            m.bulb(k, x, y, 13.4, x + 0.8, y + 1, 14.3)
    m.box('mirror', 14.5, 12.5, 7, 16, 15, 9, more='bevel=0.3')
    m.cyl('bulb_white', 'y', 8, 32.8, 8, 4, 1.6, 20, 'won root reverse')
    m.write()

    # Turns around its own middle; symbol n looks at the player at -60 n degrees.
    m = Model('casino_reel', 'One reel of a slot machine, six symbols around the x axis.', far=16, ground=' ground=none', dx=0, dz=0)
    for i, s in enumerate('cherry lemon bell bar seven diamond'.split()):
        turn = f'rot=x:{i * 60}:0:0:0'
        m.put(f'box card_front -1.55 -1.7 2.7 1.55 1.7 2.95 {turn}', GLOW)
        # Clear of the card: the builder pushes boxes that overlap outwards, by up to 0.05.
        m.put(f'quad sym_{s} +z -1.45 -1.45 3.08 1.45 1.45 3.08 {turn}', GLOW)
    m.write()

    m = Model('casino_lever', 'The lever of a slot machine, turning around its foot.', far=24, ground=' ground=none', dx=0, dz=0)
    m.cyl('mirror', 'y', 0, 5.5, 0, 0.35, 11, 10)
    m.put('lathe led_red y 0 12 0 14 -1.7 0 -1.2 1.2 0 1.7 1.2 1.2 1.7 0', GLOW)
    m.write()


def table(m, w, d, high, edge, foot=1.0):
    """Cabinet, gold line and the lamps under the edge."""
    m.box('mahogany', foot, 0, 1, w - foot, high, d - 1, more='bevel=0.4')
    m.box('gold', foot - 0.5, high - 3, 0.5, w - foot + 0.5, high - 2, d - 0.5)
    m.box('led_amber', foot, edge, d - 1.05, w - foot, edge + 0.6, d - 0.8, GLOW)


def roulette():
    m = Model('casino_roulette', 'A roulette table; wheel and ball are models of their own.', '4 2 1', 80)
    table(m, 64, 32, 11, 6)
    for b in ((0, 11, 0, 64, 13, 3), (0, 11, 29, 64, 13, 32), (0, 11, 3, 3, 13, 29), (61, 11, 3, 64, 13, 29)):
        m.box('leather', *b, more='bevel=0.5')
    m.box('gold', 0.8, 13, 0.8, 63.2, 13.3, 1.4)
    m.box('gold', 0.8, 13, 30.6, 63.2, 13.3, 31.2)
    m.box('felt', 3, 11, 3, 61, 12, 29)
    m.box('mahogany', 27.6, 11.5, 3, 28.4, 12.3, 29)
    m.put('lathe mahogany y 6.5 12 8 36 -0.2 12.9 1.2 13.4 2 13 1.8 12.4 1 11.4 0 11.4 -0.2 12.9 open=1', 'body')
    m.put('lathe gold y 6.5 12 8 36 1.85 12.5 2.2 12.7 2.2 12.3 1.7 12.1 1.85 12.5 open=1', 'body')
    gx, gz, cw, ch, y = 30, 7, 2.7, 5.2, 12.05
    m.box('pocket_green', gx - 2.7, y, gz, gx - 0.1, y + 0.13, gz + 3 * ch - 0.1)
    for col in range(12):
        for row in range(3):
            n = col * 3 + 3 - row
            m.box('pocket_red' if n in RED else 'pocket_black', gx + col * cw + 0.1, y, gz + row * ch + 0.1, gx + (col + 1) * cw - 0.1, y + 0.13, gz + (row + 1) * ch - 0.1)
    for x in (gx, gx + 12 * cw):
        m.box('gold', x - 0.08, 12, gz, x + 0.08, 12.12, gz + 3 * ch)
    for i in range(3):
        m.box('gold', gx + i * 4 * cw, 12, gz + 3 * ch + 3.5, gx + (i + 1) * 4 * cw - 0.3, 12.1, gz + 3 * ch + 3.65)
    for i, mat in ((2, 'pocket_red'), (3, 'pocket_black')):
        m.box(mat, gx + i * 2 * cw, 12, gz + 3 * ch + 4, gx + (i + 1) * 2 * cw - 0.2, y + 0.1, gz + 3 * ch + 6.2)
    m.chips(gx + 5 * cw, 12.15, gz + 1.5 * ch, 25, 3)
    m.chips(gx + 9 * cw, 12.15, gz + 2.5 * ch, 5, 2)
    m.box('gloss', 48.5, 12, 3.6, 61, 12.9, 6.3, more='bevel=0.2')
    m.box('brass', 34, 12.1, 4.2, 40, 12.5, 4.6)
    m.write()

    m = Model('casino_wheel', 'The wheel of a roulette table, turning around its middle; pocket n of the order on the wheel is n / 37 around.', far=48, ground=' ground=none', dx=0, dz=0)
    m.put('cyl gloss y 0 0.3 0 11.3 0.6 sides=37')
    for i, n in enumerate(WHEEL):
        turn = f'rot=y:{i * 360 / 37:.3f}:0:0:0'
        m.put(f'box {"pocket_green" if n == 0 else "pocket_red" if n in RED else "pocket_black"} -0.82 0.4 6.2 0.82 0.9 10.9 {turn}')
        m.put(f'box gold -0.12 0.4 6.2 0.12 1.1 11.1 rot=y:{(i + 0.5) * 360 / 37:.3f}:0:0:0 lo=0')
    m.put('lathe mahogany y 0 0 0 30 0.4 6.1 1.1 6 1.9 3.4 2 0')
    m.put('lathe gold y 0 0 0 20 1.8 3 2.4 1.5 4 0.7 4.8 1.1 5.6 0.6 5.7 0')
    for a in (0, 90):
        m.put(f'cyl brass x 0 3.2 0 0.35 9.6 sides=8 rot=y:{a}:0:0:0')
        for s in (-4.8, 4.8):
            m.put(f'cyl brass y {s} 3.2 0 0.6 1.1 sides=8 rot=y:{a}:0:0:0')
    m.write()

    m = Model('casino_ball', 'The ball of a roulette table.', far=24, ground=' ground=none', dx=0, dz=0)
    m.put('lathe card_front y 0 0 0 10 -0.6 0 -0.42 0.42 0 0.6 0.42 0.42 0.6 0', GLOW)
    m.write()


def blackjack():
    m = Model('casino_blackjack', 'A blackjack table. Cards and the bet are models of their own.', '3 2 1', 80)
    table(m, 48, 32, 11, 6, 2)
    for b in ((0, 11, 0, 48, 13, 2.5), (0, 11, 29.5, 48, 13, 32), (0, 11, 2.5, 3, 13, 29.5), (45, 11, 2.5, 48, 13, 29.5)):
        m.box('leather', *b, more='bevel=0.5')
    m.box('gold', 0.8, 13, 30.6, 47.2, 13.3, 31.2)
    m.box('felt', 3, 11, 2.5, 45, 12, 29.5)
    # The bet lies beside the cards, where neither hides the other.
    m.put('lathe gold y 30 12 16 28 0 3.5 0.12 3.5 0.12 3.9 0 3.9 0 3.5 open=1')
    m.box('gloss', 38, 12, 3.5, 45, 15, 8.5, more='bevel=0.4')
    m.box('card_front', 39, 14.8, 4.5, 44, 15.15, 7.5)
    m.box('mirror', 5, 12, 4, 10, 12.8, 11, more='bevel=0.2')
    m.write()


def craps():
    m = Model('casino_craps', 'A craps table; the dice are models of their own.', '3 2 1', 80)
    table(m, 48, 32, 10, 4)
    for b in ((0, 10, 0, 48, 16, 3), (0, 10, 29, 48, 12.5, 32), (0, 10, 3, 3, 16, 29), (45, 10, 3, 48, 16, 29)):
        m.box('leather', *b, more='bevel=0.5')
    m.box('gold', 0.8, 16, 1.2, 47.2, 16.3, 1.8)
    for x in (1.2, 46.2):
        m.box('gold', x, 16, 1.8, x + 0.6, 16.3, 28.4)
    m.box('felt', 3, 10, 3, 45, 11, 29)
    for i in range(12):
        x = 4.2 + i * 3.4
        m.put(f'solid gloss {x - 8:g} 11 -5 {x - 5.8:g} 11 -5 {x - 8:g} 14.5 -5 {x - 5.8:g} 14.5 -5 {x - 6.9:g} 12.8 -3.6')
    m.box('felt_red', 6, 11, 8, 42, 11.12, 13)
    for z in (16.2, 26.8):
        m.box('gold', 6, 11, z, 42, 11.12, z + 0.4)
    m.chips(8, 11, 24, 5, 3)
    m.write()

    # One is up; two looks at +z, three at +x, opposite sides make seven.
    m = Model('casino_die', 'A die: one up, two ahead, three to the side.', far=24, ground=' ground=none', dx=0, dz=0)
    m.put('box ivory -1.75 -1.75 -1.75 1.75 1.75 1.75 bevel=0.3')
    spots = {1: [4], 2: [0, 8], 3: [0, 4, 8], 4: [0, 2, 6, 8], 5: [0, 2, 4, 6, 8], 6: [0, 2, 3, 5, 6, 8]}
    for n, axis, sign in ((1, 1, 1), (6, 1, -1), (2, 2, 1), (5, 2, -1), (3, 0, 1), (4, 0, -1)):
        for p in spots[n]:
            at = [0.0, 0.0, 0.0]
            at[axis] = sign * 1.74
            at[(axis + 1) % 3], at[(axis + 2) % 3] = (p % 3 - 1) * 0.95, (p // 3 - 1) * 0.95
            m.put(f'cyl pip {"xyz"[axis]} {at[0]:g} {at[1]:g} {at[2]:g} 0.36 0.06 sides=10 lo=0')
    m.write()

    m = Model('casino_puck', 'The puck of a craps table: white side up at a point (switch 4), else black.', far=24, ground=' ground=none', dx=0, dz=0)
    m.put('cyl card_front y 0 0.35 0 1.9 0.7 sides=16', 'on root dmg4')
    m.put('cyl gloss y 0 0.35 0 1.9 0.7 sides=16', 'off root nodmg4')
    m.write()


def poker():
    m = Model('casino_poker', 'A round card table; the cards are models of their own.', '2 2 1', 80)
    m.put('lathe mahogany y 8 0 8 24 0 9 0.8 9 1.8 6 3.4 4.6 8 4.6 10 6')
    m.cyl('gold', 'y', 16, 9.4, 16, 14.8, 0.8, 32)
    m.put('lathe leather y 8 0 8 32 9.8 14.6 10.6 15.6 12 15.6 12.7 14.9 12.7 13.6 12.2 13.2 9.8 14.6 open=1')
    m.cyl('felt_red', 'y', 16, 11.9, 16, 13.4, 1.2, 32)
    m.put('lathe gold y 8 12.5 8 28 0 6.9 0.1 6.9 0.1 7.2 0 7.2 0 6.9 open=1')
    m.put('lathe led_amber y 8 8.5 8 32 0 12.6 0.5 12.6 0.5 12.2 0 12.6 open=1', GLOW)
    m.chips(25.5, 12.5, 8, 25, 3)
    m.chips(6.5, 12.5, 9, 5, 2)
    m.write()


def cashier():
    m = Model('casino_cashier', 'The window of the cashier.', '1 1 2', 80)
    m.box('gloss', 0, 0, 4, 16, 11, 15.8, more='bevel=0.3')
    m.box('gold', 0, 10, 3, 16, 12, 16, more='bevel=0.4')
    m.box('gold', 0, 3, 15.7, 16, 4, 16.1)
    m.box('mirror', 2, 12, 9, 14, 12.4, 14, more='bevel=0.15')
    m.chips(5, 12.4, 11, 100, 4)
    m.chips(8.8, 12.4, 11.5, 25, 3)
    m.chips(12.2, 12.4, 10.8, 1000, 2)
    for i in range(9):
        m.cyl('gold', 'y', 0.8 + i * 1.8, 20.2, 4.8, 0.32, 15.6, 8)
    m.box('gold', 0, 26, 4, 16, 28, 6.5, more='bevel=0.3')
    m.box('gloss', 0, 28, 3, 16, 32, 8, more='bevel=0.3')
    for i in range(8):
        m.bulb(i, 0.5 + i * 2, 30.95, 7.7, 1.5 + i * 2, 31.9, 8.7)
    m.box('led_red', 13, 8.6, 15.5, 14.8, 9.4, 16.1, GLOW)
    m.write()


def suits(m):
    """The font has no signs for the suits: switch 4 spades, 8 hearts, 16 diamonds, 32 clubs, in front of the rank."""
    def disc(mat, x, z, r, part):
        m.put(f'cyl {mat} y {x:g} 0.32 {z:g} {r:g} 0.06 sides=14 lo=0', part)
    def flat(mat, points, part):
        m.put('solid %s %s lo=0' % (mat, ' '.join(f'{x:g} {y:g} {z:g}' for x, z in points for y in (0.29, 0.35))), part)
    stem = [(0, 1.1), (-0.65, 2.6), (0.65, 2.6)]
    spade, heart, diamond, club = (f'{n} root dmg{b}' for n, b in zip(('spade', 'heart', 'diamond', 'club'), GROUPS))
    for x in (-0.62, 0.62):
        disc('carbon', x, 1.35, 0.68, spade)
        disc('crimson', x, 0.35, 0.7, heart)
        disc('carbon', x * 1.15, 1.35, 0.66, club)
    flat('carbon', [(0, -0.7), (-1.22, 1.05), (1.22, 1.05)], spade)
    flat('carbon', stem, spade)
    flat('crimson', [(0, 2.4), (-1.24, 0.66), (1.24, 0.66), (0, 0.2)], heart)
    flat('crimson', [(0, -0.7), (-1.1, 0.9), (0, 2.5), (1.1, 0.9)], diamond)
    disc('carbon', 0, 0.2, 0.68, club)
    flat('carbon', stem, club)


def small():
    for name, note, mat in (('casino_card', 'A card face up; its rank and suit are written on it.', 'card_front'), ('casino_card_down', 'A card face down.', 'card_back')):
        m = Model(name, note, far=24, ground=' ground=none', dx=0, dz=0)
        m.put('box card_front -2.6 0 -3.6 2.6 0.3 3.6 bevel=0.1')
        if mat == 'card_back':
            m.put('quad card_back +y -2.45 0.31 -3.45 2.45 0.31 3.45')
        else:
            suits(m)
        m.write()
    m = Model('casino_chip', 'A chip of $1; switch 4, 8, 16 or 32 makes it one of $5, $25, $100 or $1,000.', far=24, ground=' ground=none', dx=0, dz=0)
    for mat, flags in (('chip_1', 'nodmg4 nodmg8 nodmg16 nodmg32'), ('chip_5', 'dmg4'), ('chip_25', 'dmg8'), ('chip_100', 'dmg16'), ('chip_1000', 'dmg32')):
        m.put(f'cyl {mat} y 0 0.4 0 1.7 0.8 sides=14', f'{mat} root {flags}')
    m.write()


def signs():
    m = Model('casino_sign', 'The sign on the roof of a casino; its letters and the turning chips are the game\'s.', '1 1 1', 120, ' ground=none')
    B, hw, y0, y1 = 16, 18 * 16, 32, 168
    for u in (-17, -9, 0, 9, 17):
        m.box('gold', 8 + u * B - 4, -B, 28, 8 + u * B + 4, y0, 36)
    m.box('gloss', 8 - hw - 4, -B, 26, 8 + hw + 4, 32, 38)
    m.box('gloss', 8 - hw, y0, 24, 8 + hw, y1, 40)
    m.box('sign_red', 8 - hw + 6, y0 + 6, 39, 8 + hw - 6, y1 - 6, 41)
    for b in ((-hw - 6, y0 - 6, hw + 6, y0 + 3), (-hw - 6, y1 - 3, hw + 6, y1 + 6), (-hw - 6, y0 - 6, -hw + 3, y1 + 6), (hw - 3, y0 - 6, hw + 6, y1 + 6)):
        m.box('gold', 8 + b[0], b[1], 22, 8 + b[2], b[3], 46)
    def lamp(x, y, i):
        m.bulb(i, x - 2.2, y - 2.2, 44.5, x + 2.2, y + 2.2, 48.9, 'bulb_white' if i % 2 == 0 else 'bulb_on')
    for i in range(73):
        x = 8 - hw + 2 * hw * i / 72
        lamp(x, y0 - 1.5, i)
        lamp(x, y1 + 1.5, 112 - i)
    for j in range(1, 17):
        y = y0 + (y1 - y0) * j / 17
        lamp(8 - hw - 1.5, y, 72 + j)
        lamp(8 + hw + 1.5, y, 149 - j)
    for part, high in ((0.42, 0), (0.78, 18)):
        y = y0 + (y1 - y0) * part + high
        m.box('gold', 8 - 220, y, 40.5, 8 + 220, y + 3, 42.2, GLOW)
    for i in range(-6, 7):
        h, x = (2.5 if i % 2 == 0 else 1.4) * B * (1 - abs(i) * 0.06), 8 + i * 2.6 * B
        m.box('gold', x - 3, y1 + 6, 29, x + 3, y1 + 6 + h, 35)
        m.bulb(-abs(i), x - 5, y1 + 6 + h, 27, x + 5, y1 + 16 + h, 37, 'bulb_white')
    for i in range(24):
        x = 8 - hw + 20 + i * (2 * hw - 40) / 23
        m.bulb(-i, x - 6, y0 + 12, 40.5, x + 6, y0 + 20, 43, 'led_amber', 'led_dim')
    m.write()

    m = Model('casino_emblem', 'The chip that turns at each end of the sign.', far=120, ground=' ground=none', dx=0, dz=0)
    m.put('cyl gold z 0 0 0 25.6 8 sides=28', GLOW)
    m.put('cyl chip_100 z 0 0 0 21.6 9 sides=28', GLOW)
    m.put('cyl gold z 0 0 0 10.4 10 sides=20', GLOW)
    m.write()

    m = Model('jackpot_display', 'The hanging display of the jackpot, for both sides; its words are the game\'s.', '1 1 1', 80, ' ground=none')
    m.box('gold', -35, 4, 5, 51, 42, 11, more='bevel=0.6')
    m.box('gloss', -32, 7, 4.5, 48, 39, 11.5)
    for x in (-24, 40):
        m.cyl('gold', 'y', x, 45, 8, 0.6, 6, 8)
    for i in range(15):
        x = -33 + 82 * i / 14
        for z in (4.1, 11.2):
            for y in (39.4, 4.6):
                m.bulb(i, x - 1.2, y, z, x + 1.2, y + 2.4, z + 0.7, 'bulb_white')
    m.write()


for make in (slot, roulette, blackjack, craps, poker, cashier, small, signs):
    make()
