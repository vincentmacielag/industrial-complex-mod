# ic_war: wars, threats, garrisons, forts

Original packages: `war`, `garrison`, `compound`, `fort`, `fortify`, `defense`, `command`, `military`, `arms` (the trade side).
Rules and pages are here, `mod\area_war.blood` joins them to land, money, machines, people and blocks.

"done" means that it is written and connected. What still has to be seen in the real game has a row in `spec\open.md`.

| What a player can do in the original | Here |
|---|---|
| War Room app (45): every nation and crime group, standing, who may raid, truces, history | done |
| A nation or group asks for war; accept, decline, declare, buy peace, accept a surrender and its crate | done |
| War in waves on own land, 90 s between them, the objective held for 45 s loses it | done, with the trucks, helicopters, jets and tanks of each stage |
| Threats to a site worth $500,000 or more: 10 min warning, pay them off, go there or let the defence decide | done |
| `/indcthreat`, and buttons in the chat: pay the attackers off, repair the machines, buy the goods back | done |
| A lost attack damages machines and carries goods off: repair, buy back, or wait | done |
| An attack on land in another country starts a war between the two | done |
| Loot from raiders | done, salvage of wrecked vehicles too |
| Command post marks what raiders go for | done |
| Security app (33): hire guards for a site, limits by land, wages, replacement when killed (keeps the post and the round), dismiss | done |
| Barracks: 4 more guards, replacements in half the time | done |
| Command post, barracks and ammo dump that builders put up: whose they are, claimed by a click on own land, kept through an upgrade | done |
| Guard orders: post here, follow | done |
| Guards and raiders shoot at each other; guards shoot monsters, whoever goes for the owner or their guards, vehicles of raiders, and strangers who stay after a warning | done |
| Ammo dump, and ammo runners who carry from it to every sentry near, the emptiest first; belts and hoppers fill the dump | done; a robot arm cannot put into it yet |
| Patrol a route set with the Guard Radio, follow or stay by a click with it | done; 8 points as the original promises, where it kept only 2 |
| Guard gear in three steps of armor and of guns, goggles for the night, medkits; guards get better near their barracks | done; goggles are not drawn on them |
| Crew a mounted gun with a guard: from the Security app, or a sneaking click with the Guard Radio | done |
| Host country sends soldiers to help | done |
| Sentries count for the defence while loaded and switched on, and fire at raiders | done; so do mounted guns that somebody mans |
| Defenses app (46): walls, gates, towers, guns, bunkers, command post, dump and barracks planned on a map of the land, one by one or a whole level, built by a crew, changed, paid back by half | done, and guards, guns and ammunition are sold there once a command post stands |
| Gates of forts open for the owner, partners, guests on the list and their guards, for nobody with a raider within 16 | done |
| A closed wall and watchtowers count for the defence of the place inside; raiders who find no way blow holes, and shells of their vehicles break walls and nothing else | done |
| Broken walls: put back for nothing after a fight that was not lost, else a list in the War Room: repair by part or all, by itself up to a bill, own blocks first, forget | done |
| Mounted guns: .50, .30, recoilless, TOW, Spike: put up, load, man, fire until they overheat, guide the TOW by eye, lock the Spike or leave it on auto | done, only in the overworld; what a blast in a raid knocks out is back when the raid is over |
| Command console: overview, map, power, stock, machines, robots, orders, security, doors and log of a site | done |
| Network Key links doors, gates and sirens; lockdown from the console or a switch; guards go to their barracks | done, garage doors too; a renamed key names the link, and the log tells which door could not shut |
| Video wall: panels set to a console show its site, up to 8 by 4 as one picture | done, with the ground in colours; not yet seen in the game |
| Air bases and outposts of the nations | done in `regions` |
| Defense app (32): companies, their orders by day, grade and standing, what a sale does to the buyer's enemies | done |
| Gun runs for the underground (sneak and click the back-room table with paper in hand): two jobs at once, patrols, night, escort and ride decide the risk, stars and a fine | done |
| Selling at the counter of a company: a click on its clerk opens the orders by day | written, not yet seen in the game |
| Couriers who carry arms for the player | done |
| Missile range: three tiers, one more missile than targets, twelve minutes | done |
| Engine stand: static fire by grade, engines of grade C burst three times in four | done |
| Launch pad: countdown, abort, satellite perks, orbital orders delivered | done |
| Radar dish, anti-aircraft gun and SAM launcher at a base shoot at enemy and stolen aircraft | done (rules in `war\flak.blood`, the game in `mod\war_flak.blood`), those the map built and those a player puts up; not yet seen in the real game |
| Satellite Uplink: places within 3000 blocks, for owners of a recon satellite | the perk is given here, the Satellite Console is in `mod\maps_places.blood` |

Sites that are a headquarters, data hall, port, warehouse or launch site count as workshops until their areas report them
(`Thing.kind`); mines are known by their lot.

Proof: `tools\dump\WarOracle.java` writes `data\oracle\war_*.tsv`, compared row by row in `war\war_tests.blood`;
`tools\dump\ArmsOracle.java` writes `data\oracle\arms_*.tsv` for `war\arms_tests.blood`.
