/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.space.science;

/** What the log pads say: three places of each kind, one to three pads each. Together they tell of the crew of Station Dawn and the seed under the plains. */
final class Logs {
    private Logs() {}

    static final long PAY = 1_500;
    private static final String[][][] TEXT = {
        // landing
        {{"Day 1. Vale jumped off the last rung and laughed for a minute. We left the hatch open for whoever comes. Tea is in the locker."},
         {"Day 2. Drove the buggy in a big circle to see if the horizon is really that close. It is."},
         {"Day 3. The quake box heard a knock from below at 04:10. Three knocks. Sato says it is the ground cooling. I wrote down 'three'."}},
        // probe
        {{"Flight recorder: height 900 m, engine off. Height 40 m, engine asks for a unit it does not know. Height 0 m."},
         {"Flight recorder: last picture sent. It shows a rover track on the dark plains where no rover was ever landed."},
         {"Flight recorder: touched down, flew on, touched down, slid. Wing gone, wing gone. Still sending. Nobody listening."}},
        // tube: camp, cave
        {{"Camp log: it is warm down here. We sleep without suits in the tent and hear the crystals tick when they cool.", "Written on the last page: 'The blue ones ring at the same pitch as the knocking.'"},
         {"Camp log: Marsh lost a glove down the hole in the roof. That is how we found the hole in the roof.", "The cave is older than the hall. Lava did not make it. Marsh will not say what he thinks did."},
         {"Camp log: moved the lights to the crystal cave. Slept badly, it is too beautiful.", "Counted 212 crystals. Took none. If you read this: take a few, leave the rest."}},
        // ice
        {{"Drill log: 6 m of clean ice, then a layer of black dust a finger thick, then ice again. Something hit hard, far away, and it snowed soot."},
         {"Drill log: Lind drank a cup of it, warmed on the battery. 'Tastes like a church,' she said."},
         {"Drill log: too cold for the grease. We run the motor ten minutes, wait an hour. The station below asks for water every day now."}},
        // meteor
        {{"Field note: iron, nickel, and in the middle a hollow as big as a fist. Empty. We looked twice."},
         {"Field note: the glass in the bottom is one second old and has been for a million years."},
         {"Field note: moved the tent back from the rim after the second small one came down. Left the measuring gear, it is braver than we are."}},
        // boulders
        {{"Note under a stone: the big one rolled again last night. Go round, not under."},
         {"Note under a stone: if you can see the light on the cairn you are 4 km from Dawn. Walk with the sun on your left."},
         {"Note under a stone: we crawled into the hollow one to get out of a dust storm that cannot exist here. No air, no wind. Dust all the same."}},
        // outpost: hab, second room, hut
        {{"Commander Vale: day 211. The relief ship is late again. Four people, one table, and Oduya cheats at cards. We are fine.",
          "Oduya: I can hear the knocking in my bunk now. Same three. Vale has asked the drill crew how deep they are. They did not answer.",
          "Stores list: water for 9 days. Bread for 30. Batteries good. Below, in another hand: 'We take the pod to the drill site. Lights stay on.'"},
         {"Ember log: Dawn is empty. The table is set, the lights are on, the pod is gone. We searched for two days.",
          "Laboratory: the core from 212 m is not basalt at the lower end. It is glass, bent, as if it had closed over something.",
          "Stores list: gave Dawn's bread to the search party. Kept one loaf on their table. It felt right."},
         {"Far Light log: from here Earth never rises. It took a week until nobody looked for it any more.",
          "Bunk note: a pod went over at 04:10, very low, engine sounding tired. It answered our lamp: three flashes.",
          "Stores list: water, batteries, all signed over to the crew in the pod, 'whenever they come to fetch it'."}},
        // drill
        {{"Drill log: 209 m basalt. 210 m basalt. 211 m basalt. 212 m: the rod fell a metre on its own. Hollow."},
         {"Drill log: lowered a microphone. Three knocks. Lowered a hammer, knocked four. Then it knocked four."},
         {"Drill log: orders are to stop and say the money ran out. We stopped. Motor has charge for one more run, if anybody is less sensible than us."}}};

    static String text(Places.Kind k, int n, int i) {
        String[] t = TEXT[k.ordinal()][n % Places.EACH];
        return t[Math.min(i, t.length - 1)];
    }
}
