"""Finds in a second what a merge doubles without a conflict, so that no job waits in line only to fail on it.
check_names.py [ROOT [TEXT...]]: names, fields and enum members declared twice in a package, block ends without a start, conflict marks, chains of calls doubled by a merge, names
that only a test file has but the game uses, hooks and caps the manifest lacks, blocks left open, files marrow pack refuses, items asked for by a wrong name, files that are not there, functions of our Python tools defined twice, and each
TEXT that no test's name holds; blocks without a shape that nothing in the game draws. Ends in 1 if it finds any."""
import collections, json, os, re, sys

root = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 else os.path.join(os.path.dirname(os.path.abspath(__file__)), '..'))
TOP = re.compile(r'^(?:pub |priv )?(?:fn|struct|enum|const|type|trait|union|error|effect) ([A-Za-z_][\w.]*)(?=[\s(<:={])')
BLOCK = re.compile(r'^(?:pub |priv )?(struct|enum) (\w+)[^{\n]*\{(.*?)(?:^\}|\}$)', re.M | re.S)
FIELD = re.compile(r'(?:^|[,\n])\s*(?:pub\s+)?([A-Za-z_]\w*)\s*(?=:)')
MEMBER = re.compile(r'(?:^|[,\n])\s*([A-Z]\w*)')
TEST = re.compile(r'^test "((?:[^"\\]|\\.)*)"', re.M)
found, tests, code = [], [], []

for package in sorted(os.listdir(root)) + ['mesh/demo']:
    folder = os.path.join(root, package)
    if not os.path.exists(os.path.join(folder, 'package.blood')): continue
    names, plain = collections.defaultdict(list), []
    for file in sorted(os.listdir(folder)):
        if not file.endswith('.blood') or file == 'package.blood': continue
        text = open(os.path.join(folder, file), encoding='utf-8').read().replace('\r\n', '\n')
        if not file.endswith('_tests.blood'): plain.append((file, re.sub(r'"(?:[^"\\\n]|\\.)*"|//[^\n]*', '""', text)))
        tests += ['ic_{0}:ic_{0}.{1}'.format(package.replace('/', '_'), name) for name in TEST.findall(text)]
        if not file.endswith(('_tests.blood', '_table.blood', '_tables.blood')) and not package.startswith('mesh'): code.append(text)
        closed, opened, before = False, 0, [] # whether the last line without indent ended a block; what the line above asks, one after the other
        for number, line in enumerate(text.split('\n'), 1):
            where = f'{package}\\{file}:{number}'
            if line.startswith(('<<<<<<< ', '>>>>>>> ')): found.append(f'{where} conflict mark')
            if m := TOP.match(line): names[m[1]].append(where)
            if line == '}' and closed: found.append(f'{where} ends a block that never began')
            if re.match(r'\s+let \w+ = \{ ?[\w, ]+ =>', line): found.append(f'{where} keeps a closure in a variable, which Blood refuses: make it a function')
            if re.search(r'\[[\w.]+; [A-Z][A-Z_0-9]+\]', line.split('//')[0]): found.append(f'{where} sizes an array by a name, which Blood refuses: write the number')
            if len(before) > 1 and all(re.match(r'[\w.]+\(', call) for call in before) and line.strip() and not line.lstrip().startswith(('}', '||', '//')): found.append(f'{package}\\{file}:{number - 1} asks in turn and drops the answer: both sides of a merge')
            asked = [] if line.lstrip().startswith(('//', '||', 'let ', 'if ', 'assert ')) or not line.endswith(')') or '{' in line else line.strip().split(' || ')
            if any(call.count('(') != call.count(')') for call in asked): asked = [] # the || stands inside a call
            if len(asked) > 1 and len(before) > 1 and asked[-1] == before[-1]: found.append(f'{where} asks {asked[-1]} again, as the line above: both sides of a merge')
            before = asked
            if TOP.match(line) or line.startswith('test "'):
                if opened: found.append(f'{package}\\{file}:{opened} is not closed before line {number}')
                opened = number if line.endswith('{') else 0
            elif line.startswith('}'): opened = 0
            if line and not line[0].isspace() and not line.startswith('//'): closed = line == '}'
        if file in ('build.blood', 'workspace.blood'): found.append(f'{package}\\{file}: marrow pack refuses this file name')
        if m := re.search(r'const AREAS: \[Area; \d+\] = \[([^\]]*)\]', text):
            areas, arms = set(re.findall(r'\.(\w+)', m[1])), set()
            for number, line in enumerate(text.split('\n'), 1):
                if line.endswith('{') and line.lstrip().startswith('match '): arms = set()
                elif line.startswith('        .') and ' if ' not in (left := line.split(' => ')[0]):
                    if again := arms & (own := set(re.findall(r'\.(\w+)', left)) & areas): found.append(f'{package}\\{file}:{number} has an arm for {", ".join(again)} a second time')
                    arms |= own
                elif line.startswith('        _ =>') and areas <= arms: found.append(f'{package}\\{file}:{number} is refused: every area has an arm already')
        for m in BLOCK.finditer(text):
            body = re.sub(r'//[^\n]*', '', m[3])
            while (flat := re.sub(r'\([^()]*\)|\[[^\[\]]*\]|<[^<>]*>|\{[^{}]*\}', '', body)) != body: body = flat
            for name, n in collections.Counter((FIELD if m[1] == 'struct' else MEMBER).findall(body)).items():
                if n > 1: found.append(f'{package}\\{file}:{text.count(chr(10), 0, m.start()) + 1} {m[2]} has {name} {n} times')
    # The game is built without *_tests.blood, so a check and the tests pass where the pack then fails.
    lent = [name for name, at in names.items() if '.' not in name and all('_tests.blood:' in where for where in at)]
    if lent:
        used = re.compile(r'(?<![\w.])(' + '|'.join(lent) + r')(?=\()|(?<![\w.])(' + '|'.join([n for n in lent if n.isupper()] or ['(?!)']) + r')\b')
        for file, text in plain:
            for m in used.finditer(text):
                name = m[1] or m[2]
                if not re.search(rf'\b(?:let|fn) (?:mut )?{name}\b', text): found.append(f'{package}\\{file}:{text.count(chr(10), 0, m.start()) + 1} uses {name}, which only a test file has')
    # The market answers all its screens in one place: a button number used twice does the wrong thing.
    if package == 'market':
        verbs = collections.defaultdict(list)
        for _, text in plain:
            for name, number in re.findall(r'^pub const (DO_\w+): u32 = (\d+)', text, re.M): verbs[number].append(name)
        found += [f'button number {number} is used by {" and ".join(them)}' for number, them in verbs.items() if len(them) > 1]
    # The numbers below 10 belong to every screen: 1 closes it, 2 is a click on a slot. A button with one of them never reaches its area.
    low = {name for _, text in plain for name, number in re.findall(r'^(?:pub )?const (\w+): u32 = (\d+)', text, re.M) if int(number) < 10 and not name.startswith('VERB_')}
    for file, text in plain:
        for m in re.finditer(r'\.(?:button|button_if|button_ask|field)\((\w+),|\bverb: ([A-Z]\w+)', text):
            name = m[1] or m[2]
            if name in low or name.isdigit() and 0 < int(name) < 10: found.append(f'{package}\\{file}:{text.count(chr(10), 0, m.start()) + 1} has a button with number {name}, which every screen keeps for itself: from 10 on')
    # Two groups of people with one number take each other away.
    casts = collections.defaultdict(list)
    for _, text in plain:
        for name, number in re.findall(r'^(?:pub )?const (\w+_CAST): u8 = (\d+)', text, re.M): casts[number].append(name)
    found += [f'cast number {number} is used by {" and ".join(them)}' for number, them in casts.items() if len(them) > 1]
    found += [f'{name} declared {len(at)} times in {package}: {", ".join(at)}' for name, at in names.items() if len(at) > 1]

# A block whose model ends without a shape is invisible unless something draws it. What has a row in the machine tables is shown by its model
# (mod\\area_work.blood, show_one), so it needs one in the list; any other names the file that draws it, and there the word it is drawn by.
DATA, SHAPES = os.path.join(root, 'data'), os.path.join(root, 'mod', 'assets', 'indcomplex')
WAR_SHOWS = 'aa_gun engine_test_stand radar_dish range_console range_hulk range_radar range_target sam_launcher'
SHOWN_BY = {**{name: ('mod/war_proving.blood', name) for name in WAR_SHOWS.split()},
    'company_flag': ('mod/site_look.blood', 'company_flag'), 'vault_door': ('mod/area_realm_vault.blood', 'vault_door'), 'vault_frame': ('mod/area_realm_vault.blood', 'vault_door'),
    'oil_unit_core': ('mod/oil_site.blood', 'oil_unit_core'), 'oil_unit_part': ('mod/oil_site.blood', 'oil_unit_core'), 'fuel_pump': ('mod/pumps.blood', 'fuel_pump'),
    **{name: ('mod/site_look.blood', name) for name in 'flame_deflector flight_console landing_pad launch_mount propellant_tank tracking_dish'.split()},
    **{name: ('mod/casino_look.blood', model) for name, model in {'slot_machine': 'casino_slot', 'roulette_table': 'casino_roulette', 'blackjack_table': 'casino_blackjack',
        'craps_table': 'casino_craps', 'backroom_card_table': 'casino_poker', 'cashier_window': 'casino_cashier',
        # Both names stand in other lists of that file too: this is their place in the list of models.
        'casino_sign': 'casino_cashier", "casino_sign', 'jackpot_display': 'casino_cashier", "casino_sign", "jackpot_display'}.items()}}
EMPTY = {'block/vip_gate_open'} # the original shows nothing there either: an open gate
FILLERS = {'machine_part', 'display_filler', 'casino_filler', 'moon_ship_shell'} # they only stand where a bigger thing is, which shows itself
OWED = {} # {area: 'block block'} for those still to be drawn
code, owed = '\n'.join(code), []
def shapeless(name, models={}):
    """Follows the parents of a model. An empty list of elements means it: an open door."""
    if name not in models:
        path = os.path.join(SHAPES, 'models', name + '.json')
        model = json.load(open(path, encoding='utf-8')) if os.path.exists(path) else {}
        up = model.get('parent') or ''
        models[name] = name not in EMPTY and 'elements' not in model and (up in ('', 'block/block', 'minecraft:block/block') or up.startswith('indcomplex:') and shapeless(up[11:]))
    return models[name]
if os.path.exists(os.path.join(SHAPES, 'blockstates')):
    listed = {line.split(' ')[0] for line in re.sub(r'.*?r#+"', '', open(os.path.join(root, 'mesh', 'models.blood'), encoding='utf-8').read(), count=1, flags=re.S).split('\n')}
    rows = {line.split('\t')[0] for table in ('machines/machines.tsv', 'machines/devices.tsv', 'fight/sentry_kinds.tsv') for line in open(os.path.join(DATA, table), encoding='utf-8')}
    rows |= {line.split('\t')[1] for line in open(os.path.join(DATA, 'energy', 'displays.tsv'), encoding='utf-8')} # mod\\energy_seen.blood shows each by its own model
    for file in sorted(os.listdir(os.path.join(SHAPES, 'blockstates'))):
        name = file[:-5]
        used = re.findall(r'"model":\s*"indcomplex:([^"]+)"', open(os.path.join(SHAPES, 'blockstates', file), encoding='utf-8').read())
        if name in FILLERS or name in rows and name in listed or not any(map(shapeless, used)): continue
        if name in SHOWN_BY:
            path, word = SHOWN_BY[name]
            text = open(os.path.join(root, path), encoding='utf-8').read() if os.path.exists(os.path.join(root, path)) else ''
            if f'"{word}"' not in text or 'scene.put(' not in text and 'stage.put_own(' not in text: found.append(f'block {name} has no shape, and {path} no longer draws it')
        elif owner := next((who for who, names in OWED.items() if name in names.split()), None): owed.append(f'{name} ({owner})')
        else: found.append(f'block {name} is invisible: its model has no shape and nothing is said to draw it (SHOWN_BY in tools\\check_names.py)')
if owed: print('still invisible in the game: ' + ', '.join(owed))
# What the manifest must name: only packing the game asks for a missing cap, and a hook left out is never called, without a word.
CAPS = {'Input': 'Input', 'Assets': 'Assets', 'Net': 'Net', 'Admin': 'Host', 'Ui': 'Hud', 'Gpu': 'Render', 'WorldRead': 'WorldRead', 'WorldWrite': 'WorldWrite',
    'Save': 'Save', 'InputWrite': 'InputWrite', 'Files': 'Files'}
if os.path.exists(os.path.join(root, 'mod', 'marrow.blood')):
    manifest, hooks = (open(os.path.join(root, 'mod', file), encoding='utf-8').read() for file in ('marrow.blood', 'hooks.blood'))
    named = {key: set(re.findall(r'\.(\w+)', re.search(key + r': \[(.*?)\]', manifest, re.S)[1])) for key in ('caps', 'hooks')}
    for hook, needs in re.findall(r'^pub fn on_(\w+)\([^\n]*?needs \{([^}]*)\}', hooks, re.M):
        if (kind := ''.join(part.capitalize() for part in hook.split('_'))) not in named['hooks']: found.append(f'mod\\marrow.blood lists no hook .{kind}, so on_{hook} is never called')
        found += [f'mod\\marrow.blood grants no .{CAPS[s]}, which on_{hook} uses as marrow.{s}' for s in re.findall(r'marrow\.(\w+)', needs) if s in CAPS and CAPS[s] not in named['caps']]
# marrow pack refuses plain data outside data and any other kind of file; live runs only warn.
for folder, _, files in os.walk(os.path.join(root, 'mod', 'assets')):
    at = os.path.relpath(folder, root)
    good = ('.png', '.mcmeta', '.json', '.ogg', '.md', '.txt') + (('.bin', '.dat', '.csv', '.tsv') if 'data' in at.split(os.sep) else ())
    found += [f'{at}\\{file} is refused by marrow pack: plain data belongs below assets\\indcomplex\\data' for file in files if not file.endswith(good)]
# An item asked for by a name that nothing has is simply item 0, so tills stay empty without a word.
REGISTRY = os.path.join(root, 'data', 'registry')
if os.path.exists(REGISTRY):
    things, others = ({line.split('\t')[0] for table in tables for line in open(os.path.join(REGISTRY, table + '.tsv'), encoding='utf-8')} for tables in (('items', 'blocks'), ('sounds', 'entities')))
    found += [f'{call}("{name}"): nothing has this name' for call, name in re.findall(r'\b(item_hash|hash_of|t\.item)\("(?:indcomplex:)?([a-z_0-9]+)"\)', code) if name not in things and not (call == 'hash_of' and name in others)]
# "$$" is one dollar sign, so a name or braces after it are written as they stand instead of their value.
found += [f'"{text}" writes the code, not its value: it takes three dollar signs' for text in re.findall(r'(?<!\$)\$\$(?:{[^}\n]{0,40}|[A-Za-z_]\w*)', code)]
# A file read by a wrong path is an empty list without a word. The map of the towns comes with its cut.
for path in sorted(set(re.findall(r'"(?:ic/mod/)?(assets/indcomplex/[\w./-]+)[$"]', code))):
    if '/site/map/' not in path and not os.path.exists(os.path.join(root, 'mod', *path.split('/'))): found.append(f'the code reads {path}, which is not there')
# The game's runner refuses longer waits, but only once the run's turn has come.
SCENES = os.path.join(root, 'tools', 'live', 'scenarios')
# The restart test sees an empty list in what is written as text only: what bind.Pack writes has no brackets to look for.
FILLED = os.path.join(root, 'mod', 'saved_tests.blood')
if os.path.exists(FILLED):
    filled = re.sub(r'(?<=\n    )c\.', 'g.combat.', open(FILLED, encoding='utf-8').read())  # `sv_fight` calls it c
    # How the file calls it, and what it is in the game.
    # Which variable stands for which part of the game in the file that writes it.
    saves = [('work/work.blood', 'w', 'g.work'), ('market/save.blood', 'market', 'g.trade.market'), ('people/state.blood', 'people', 'g.folk.people'), ('sea/company_save.blood', 'c', 'g.waters.company'),
        ('sea/sea.blood', 's', 'g.waters.sea'), ('site/land.blood', 'land', 'g.realty.land'), ('energy/energy.blood', 'e', 'g.grid.energy'), ('energy/mill.blood', 'm', 'g.grid.mill'), ('energy/mines.blood', 'm', 'g.grid.mines'),
        ('energy/regrow.blood', 'r', 'g.grid.regrow'), ('move/state.blood', 'moves', 'g.garage.m'), ('fight/state.blood', 'fight', 'g.combat.rules'), ('mod/fight_blocks.blood', 'f', 'g.combat.fixtures'),
        ('mod/fight_drones.blood', 's', 'g.combat.drones'), ('mod/fight_hired.blood', 'gs', 'g.combat.guards')]
    saves += [('mod/' + file, 'g', 'g') for file in sorted(os.listdir(os.path.join(root, 'mod'))) if file.endswith('.blood') and not file.endswith('_tests.blood')]
    fills = re.sub(r'\bc\.(?=(?:rules|posts|drones|fixtures|launchers|police|guards)\b)', 'g.combat.', filled[filled.index('fn sv_fight('):filled.index('fn sv_parts(')])
    parts = set(re.findall(r'\bg(?:\.\w+\b(?!\())+', filled[filled.index('fn sv_parts('):filled.index('\n}', filled.index('fn sv_parts('))]))
    given = set(re.findall(r'\n\s+(g(?:\.\w+)+)(?:\[\w+\])?(?:\.\w+)* = ', fills)) | set(re.findall(r'\b(g(?:\.\w+)+)\.(?:insert|push|load|add)\(', fills)) | set(re.findall(r'for \w+ in mut (g(?:\.\w+)+)', fills))
    # compared with what it was filled from on the spot
    parts |= set(re.findall(r'\b(g(?:\.\w+)+)\.save\(', fills))
    def over(a, all_of): return any(a == b or a.startswith(b + '.') for b in all_of)
    packed = set()
    for file, name, whole in saves:
        if not os.path.exists(os.path.join(root, *file.split('/'))): continue
        written = re.findall(rf'bind\.Pack\.pack\((?:ic_\w+\.\w+\()?{name}\.([\w.]+?)(?:\.filter\([^\n]*\)|\))?, mut (?:out|data)(?:\.items)?\)', open(os.path.join(root, *file.split('/')), encoding='utf-8').read())
        if not written and name != 'g': found.append(f'{file} writes its save in a way this check cannot read')
        packed |= {f'{whole}.{field}' for field in written}
        found += [f'mod\\saved_tests.blood gives {whole}.{field} nothing, which {file} writes: add a line to sv_game' for field in written if not over(f'{whole}.{field}', given)]
    # And the other way round: what is filled must be written whole, or looked for in the loaded game.
    found += [f'mod\\saved_tests.blood fills {a}, which no save writes whole: write it, or add a line to sv_parts' for a in sorted(given) if not over(a, packed | parts) and not any(p.startswith(a + '.') for p in packed | parts)]

REAL_SPEED = {'people_town': 'measures what a tick costs', 'rail_rides': 'the player rides along',
    'crime_live': 'fast travel loads the land it arrives in', 'wild_towns': 'the land around the player is made and loaded',
    **dict.fromkeys(('crime_town', 'energy_mine', 'energy_refinery', 'fight_all', 'lab_live', 'lab_nations', 'labs', 'market_proof', 'move_army', 'nations_places', 'office_day', 'office_truck', 'people_day',
        'rail_build', 'rail_first', 'realm_jail', 'regions_live', 'sea_live', 'space_proof', 'war_first'), 'not tried faster yet')}
for file in sorted(os.listdir(SCENES)) if os.path.exists(SCENES) else []:
    if not file.endswith('.json'): continue
    text = open(os.path.join(SCENES, file), encoding='utf-8').read()
    waits = [int(ms) for ms in re.findall(r'"timeout_ms": ?(\d+)', text)]
    if max(waits, default=0) > 600000: found.append(f'{file} waits {max(waits) // 1000} seconds, and 600 is the most a run may')
    rate, slow, arrived = 20, 0, False
    for step in json.loads(text).get('steps', [])[:-1]: # a wait at the very end lets the game quit by itself
        if m := re.match(r'/tick rate (\d+)', step.get('text') or ''): rate = int(m[1])
        if step.get('path') != '/wait': arrived = (step.get('action') or {}).get('type') == 'teleport'; continue
        ticks = step['body'].get('ticks', 0)
        if ticks >= 100 and rate <= 20 and not arrived: slow += ticks # after a teleport the land loads in real time
    if slow >= 400 and file[:-5] not in REAL_SPEED: found.append(f'{file} waits {slow // 20} seconds for the server at normal speed: put /tick rate 250 before each long wait and /tick rate 20 after it (spec\\live_rig.md), or say in REAL_SPEED why not')
# In Python the second of two functions silently replaces the first.
for folder, _, files in os.walk(os.path.join(root, 'tools')):
    for file in files:
        if not file.endswith('.py'): continue
        times = collections.Counter(re.findall(r'^def (\w+)', open(os.path.join(folder, file), encoding='utf-8').read(), re.M))
        found += [f'{os.path.relpath(os.path.join(folder, file), root)} defines {name} {n} times' for name, n in times.items() if n > 1]
found += [f'no test is called "{text}" (-k takes a part of the name, not a file)' for text in sys.argv[2:] if not any(text.lower() in t.lower() for t in tests)]
print('\n'.join(found) or 'ok: names')
sys.exit(bool(found))
