"""Where every joint of a model is at a moment: the same rules as mesh/anim.blood, for the previewer and the audit."""
import math
import sys

from geo import AXIS, vadd, vsub

STATE_IDLE, STATE_STARTING, STATE_RUNNING, STATE_CHANGING, STATE_FINISHED, STATE_BROKEN, STATE_NO_POWER = range(7)
ACTIVE = (STATE_STARTING, STATE_RUNNING, STATE_CHANGING)


def clamp(v, a, b):
    return a if v < a else (b if v > b else v)


def smooth(u):
    u = clamp(u, 0.0, 1.0)
    return u * u * (3.0 - 2.0 * u)


class Pose:
    def __init__(self, model):
        self.model = model
        self.joints = model['joints']
        self.order = []
        names = list(self.joints.keys())
        while names:
            progressed = False
            for n in list(names):
                par = self.joints[n]['parent']
                if par is None or par in self.order:
                    self.order.append(n)
                    names.remove(n)
                    progressed = True
            if not progressed:
                self.order.extend(names)
                break
        self.mats = {}

    def eval(self, t, state, age, run, progress, motion=None):
        if motion is None:
            motion = {}
        def mval(field):
            key = {'speed': 'speed', 'wheel': 'wheel_deg', 'steer': 'steer_deg', 'throttle': 'throttle',
                   'rotor': 'rotor_deg', 'tail': 'rotor_deg', 'turret': 'turret_yaw', 'gun_pitch': 'gun_pitch',
                   'gun_fire': 'gun_fire', 'cargo': 'cargo', 'spool': 'rotor_spool', 'gear': 'gear', 'recoil': 'recoil'}.get(field, field)
            return float(motion.get(key, 0.0))
        # local rotation per joint (quat as 3x3 matrix), translation offset
        R = {n: [[1.0, 0.0, 0.0], [0.0, 1.0, 0.0], [0.0, 0.0, 1.0]] for n in self.joints}
        T = {n: [0.0, 0.0, 0.0] for n in self.joints}

        def mul3(a, b):
            return [[sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]

        def rotm(axis, deg):
            a = math.radians(deg)
            c, s = math.cos(a), math.sin(a)
            if axis == 0:
                return [[1, 0, 0], [0, c, -s], [0, s, c]]
            if axis == 1:
                return [[c, 0, s], [0, 1, 0], [-s, 0, c]]
            return [[c, -s, 0], [s, c, 0], [0, 0, 1]]

        def axis_of(j, default=1):
            ax = self.joints[j]['axis']
            if ax in AXIS:
                return AXIS[ax]
            return AXIS.get(ax, default) if ax != 'none' else default

        def env(gate):
            if gate == 'always':
                return 1.0
            if gate == 'idle':
                return 1.0 if state in (STATE_IDLE, STATE_FINISHED, STATE_BROKEN, STATE_NO_POWER) else 0.0
            if state in (STATE_RUNNING, STATE_CHANGING):
                return 1.0
            if state == STATE_STARTING:
                return smooth(age / 0.8)
            if state == STATE_FINISHED:
                return 1.0 - smooth(age / 0.5)
            return 0.0

        def spin_angle(speed, ramp, mode, idle_frac):
            if mode == 'always':
                st_frac = 0.0 if state in (STATE_BROKEN, STATE_NO_POWER) else (1.0 if state in (STATE_STARTING, STATE_RUNNING, STATE_CHANGING) else idle_frac)
                return speed * t * st_frac
            # work mode: use run/age
            if state == STATE_STARTING:
                return speed * (run - ramp * (1.0 - math.exp(-max(0.0, age) / max(0.05, ramp))))
            if state in (STATE_RUNNING, STATE_CHANGING):
                return speed * (run - ramp)
            return speed * (run - ramp + ramp * (1.0 - math.exp(-max(0.0, age) / max(0.05, ramp))))

        for line in self.model['anims']:
            kind = line[0]
            try:
                if kind == 'spin':
                    j, speed, ramp, mode, idle_frac = line[1], float(line[2]), float(line[3]), line[4], float(line[5])
                    ang = spin_angle(speed, ramp, mode, idle_frac)
                    ax = axis_of(j, 0)
                    R[j] = mul3(R[j], rotm(ax, ang))
                elif kind == 'osc':
                    j, what, base, amp, period, phase, gate = line[1], line[2], float(line[3]), float(line[4]), float(line[5]), float(line[6]), line[7]
                    val = base + amp * math.sin(2 * math.pi * t / max(0.05, period) + math.radians(phase)) * env(gate)
                    if what.startswith('r'):
                        R[j] = mul3(R[j], rotm(AXIS[what[1]], val))
                    else:
                        T[j][AXIS[what[1]]] += val / 16.0
                elif kind == 'step':
                    j, ax_s, count, period, mode, phase = line[1], line[2], int(float(line[3])), float(line[4]), line[5], float(line[6])
                    ax = AXIS[ax_s]
                    if mode == 'progress':
                        fc = clamp(progress, 0.0, 0.9999) * count
                        idx = int(fc)
                        u = fc - idx
                        frac = smooth(clamp((u - 0.72) / 0.28, 0.0, 1.0))
                        ang = (idx + frac) * 360.0 / count
                    else:
                        act = state in (STATE_STARTING, STATE_RUNNING, STATE_CHANGING)
                        if act:
                            fc = t / max(0.1, period)
                            idx = int(fc)
                            u = fc - idx
                            frac = smooth(clamp(u / 0.28, 0.0, 1.0))
                            ang = (idx + frac) * 360.0 / count
                        else:
                            ang = 0.0
                    R[j] = mul3(R[j], rotm(ax, ang))
                elif kind == 'travel':
                    j = line[1]
                    p = clamp(progress, 0.0, 1.0)
                    T[j][0] += float(line[2]) * p / 16.0
                    T[j][1] += float(line[3]) * p / 16.0
                    T[j][2] += float(line[4]) * p / 16.0
                elif kind == 'belt':
                    length = float(line[4])
                    along = ((mval('wheel') if line[-1] == 'wheel' else run) * float(line[3]) / length + float(line[5])) % 1.0 * length
                    if line[2][0] == 'r':
                        R[line[1]] = rotm(AXIS[line[2][1]], along)
                    else:
                        T[line[1]][AXIS[line[2][1]]] += along / 16.0
                elif kind == 'build':
                    first, last = float(line[5]), float(line[6])
                    left = 1 - smooth((progress - first) / max(0.001, last - first))
                    for i in range(3):
                        T[line[1]][i] += float(line[2 + i]) * left / 16.0
                    if progress <= first:
                        T[line[1]][1] -= 4000.0
                elif kind == 'path':
                    j, mode = line[1], line[2]
                    if mode == 'lathe':
                        x0, x1, r0, r1, passes, raxis, rsign = float(line[3]), float(line[4]), float(line[5]), float(line[6]), int(float(line[7])), AXIS[line[8]], float(line[9])
                        p = clamp(progress, 0.0, 0.9999) * passes
                        k = int(p)
                        w = p - k
                        if w < 0.85:
                            cutu = w / 0.85
                            ret = 0.0
                        else:
                            cutu = 1.0
                            ret = (w - 0.85) / 0.15
                        x = x0 + (x1 - x0) * cutu
                        rad = r0 + (r1 - r0) * ((k + cutu) / passes) + ret * 0.6
                        T[j][0] += (x - x0) / 16.0
                        T[j][raxis] += ((rad - r0) * rsign) / 16.0
                    elif mode == 'pocket':
                        layers, rows = int(float(line[3])), int(float(line[4]))
                        hx, hz, depth = float(line[5]), float(line[6]), float(line[7])
                        p = clamp(progress, 0.0, 0.9999) * layers
                        L = int(p)
                        w = p - L
                        g = w * rows
                        row = min(rows - 1, int(g))
                        u = g - row
                        if row % 2 == 1:
                            u = 1.0 - u
                        v = 0.5 if rows == 1 else row / (rows - 1)
                        df = (L + 1) / layers
                        T[j][0] += (u - 0.5) * 2.0 * hx / 16.0
                        T[j][2] += (v - 0.5) * 2.0 * hz / 16.0
                        T[j][1] += (-depth * df) / 16.0
                elif kind == 'door':
                    j, ax_s, closed, opened, states_s = line[1], line[2], float(line[3]), float(line[4]), line[5]
                    open_states = set()
                    for s in states_s.split('|'):
                        m = {'idle': STATE_IDLE, 'starting': STATE_STARTING, 'running': STATE_RUNNING, 'changing': STATE_CHANGING,
                             'finished': STATE_FINISHED, 'broken': STATE_BROKEN, 'no_power': STATE_NO_POWER}
                        if s in m:
                            open_states.add(m[s])
                    want = state in open_states
                    f = smooth(age / 0.8)
                    fac = f if want else 1.0 - f
                    ang = closed + (opened - closed) * fac
                    R[j] = mul3(R[j], rotm(AXIS[ax_s], ang))
                elif kind == 'press':
                    j, what, stroke, period, duty, phase = line[1], line[2], float(line[3]), float(line[4]), float(line[5]), float(line[6])
                    active = state in (STATE_STARTING, STATE_RUNNING, STATE_CHANGING)
                    if active:
                        cyc = (t / max(0.1, period) + phase) % 1.0
                        if cyc < duty:
                            u = cyc / duty
                            prof = u * u * (0.82 + 0.18 * u)
                        else:
                            u = (cyc - duty) / max(1e-4, 1.0 - duty)
                            prof = 1.0 - smooth(u)
                    else:
                        prof = 0.0
                    val = stroke * prof
                    if what.startswith('r'):
                        R[j] = mul3(R[j], rotm(AXIS[what[1]], val))
                    else:
                        T[j][AXIS[what[1]]] += val / 16.0
                elif kind == 'drive':
                    j, field, ax_s, sc, off = line[1], line[2], line[3], float(line[4]), float(line[5])
                    val = off + sc * mval(field)
                    if ax_s in AXIS:
                        R[j] = mul3(R[j], rotm(AXIS[ax_s], val))
                    elif ax_s == 'tx':
                        T[j][0] += val / 16.0
                    elif ax_s == 'ty':
                        T[j][1] += val / 16.0
                    else:
                        T[j][2] += val / 16.0
                elif kind == 'link':
                    pass
                elif kind == 'ik2':
                    jy, js, je = line[1], line[2], line[3]
                    l1, l2 = float(line[4]), float(line[5])
                    tx, ty, tz = float(line[6]), float(line[7]), float(line[8])
                    axx, ayy, azz = float(line[9]), float(line[10]), float(line[11])
                    period, phase = float(line[12]), float(line[13])
                    envl = env('run') if state in (STATE_STARTING, STATE_RUNNING, STATE_CHANGING) else 0.0
                    w = 2 * math.pi * t / max(0.1, period) + phase
                    tx2 = tx + axx * math.sin(w) * envl
                    ty2 = ty + ayy * math.sin(w * 1.3) * envl
                    tz2 = tz + azz * math.cos(w * 0.9) * envl
                    # target in joint-yaw local frame relative to shoulder pivot
                    h = math.hypot(tx2, tz2)
                    yaw = math.degrees(math.atan2(-tz2, tx2))
                    D = clamp(math.hypot(h, ty2), abs(l1 - l2) + 0.05, l1 + l2 - 0.05)
                    cos_a = clamp((l1 * l1 + D * D - l2 * l2) / (2 * l1 * D), -1.0, 1.0)
                    alpha = math.acos(cos_a)
                    phi = math.atan2(ty2, h)
                    sh = math.degrees(phi + alpha)
                    cos_e = clamp((l1 * l1 + l2 * l2 - D * D) / (2 * l1 * l2), -1.0, 1.0)
                    el = math.degrees(math.acos(cos_e)) - 180.0
                    R[jy] = mul3(R[jy], rotm(1, yaw))
                    R[js] = mul3(R[js], rotm(2, sh))
                    R[je] = mul3(R[je], rotm(2, el))
            except Exception as e:
                print("anim warn", self.model['id'], line, e, file=sys.stderr)

        # Compose world transforms: R_world, T_world for each joint (block units)
        Rw, Tw = {}, {}
        for n in self.order:
            jd = self.joints[n]
            piv = jd['pivot']
            Rn = R[n]
            Tn = T[n]
            # local transform: p' = Rn*(p - piv) + piv + Tn
            tn = vsub(vadd(piv, Tn), mat_vec(Rn, piv))
            par = jd['parent']
            if par is None:
                Rw[n], Tw[n] = Rn, tn
            else:
                Rp, Tp = Rw[par], Tw[par]
                Rw[n] = mul3(Rp, Rn)
                Tw[n] = vadd(mat_vec(Rp, tn), Tp)
        for line in self.model['anims']:
            if line[0] == 'link':
                # As place_links in mesh/anim.blood: +z points at a spot on another joint and stretches to it.
                j, to = line[1], line[2]
                x, y, z, long = (float(v) / 16 for v in line[3:7])
                first, last = (float(v) for v in (line[7:9] + ['0', '1'][len(line[7:9]):]))
                piv, up = self.joints[j]['pivot'], self.joints[j]['parent']
                a = piv if up is None else vadd(mat_vec(Rw[up], piv), Tw[up])
                d = vsub(vadd(mat_vec(Rw[to], (x, y, z)), Tw[to]), a)
                far = max(1e-6, math.sqrt(sum(v * v for v in d)))
                w = 1 + d[2] / far
                k = 1 / math.sqrt(2 * w) if w > 1e-4 else 0
                qx, qy, qw = (-d[1] / far * k, d[0] / far * k, w * k) if k else (0, 1, 0)
                turn = [[1 - 2 * qy * qy, 2 * qx * qy, 2 * qw * qy], [2 * qx * qy, 1 - 2 * qx * qx, -2 * qw * qx],
                        [-2 * qw * qy, 2 * qw * qx, 1 - 2 * (qx * qx + qy * qy)]]
                s = far * (last - first) / long
                Rw[j] = [[row[0], row[1], row[2] * s] for row in turn]
                Tw[j] = vsub(vadd(a, [v * first for v in d]), mat_vec(Rw[j], piv))
        self.mats = (Rw, Tw)


def mat_vec(m, v):
    return (m[0][0] * v[0] + m[0][1] * v[1] + m[0][2] * v[2],
            m[1][0] * v[0] + m[1][1] * v[1] + m[1][2] * v[2],
            m[2][0] * v[0] + m[2][1] * v[1] + m[2][2] * v[2])
