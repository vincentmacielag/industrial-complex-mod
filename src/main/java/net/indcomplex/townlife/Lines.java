/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.townlife;

import java.util.List;

/** Flavor lines (100+): generic, per biome style, nation, weather, time, standing; role pitches. */
public final class Lines {
    private Lines() {}
    public static final List<String> GENERIC = List.of(
            "Morning. Keep to the sidewalk, the delivery carts don't brake.",
            "Rent went up again. Everything goes up except wages.",
            "My neighbour's rooster has opinions at five a.m.",
            "You new here? You've got the look of someone who reads signs.",
            "They say the industrial park out east will hire anyone who can hold a wrench.",
            "I used to turn a few parts myself. Hands aren't what they were.",
            "The bakery's out by noon, every day. Get there early.",
            "Don't drink the well water behind the laundromat. Long story.",
            "Kids built a go-cart out of a scrap bracket and two bearings. It does forty.",
            "Ever since the lathes started up, the whole street hums at night.",
            "If you need tools, ask at the hardware store. Not the pawn shop.",
            "I keep chickens in the back. Eggs are cheaper than the market.",
            "Heard a convoy went through at dawn. Sounded like trouble.",
            "Nice day for it. Whatever it is.",
            "I've lived on this street for thirty years and never locked my door. Don't make me start.",
            "The mayor says things are looking up. The mayor also says the potholes are decorative.",
            "A good coat and a better pair of boots, that's all a person needs.",
            "My brother-in-law swears he can machine titanium in his garage. He can't.",
            "You can set your watch by the church bell. It's always eleven minutes late.",
            "Don't wander off the road at night. Not everyone out there is friendly.",
            "If you're looking for work, look at the contract board. Honest pay, mostly.",
            "I'd move to the coast if I could afford it.",
            "Lamps on the street were a good idea. Whoever put them up gets my vote.",
            "The cafe does a stew that could fix a broken heart. Or at least a broken afternoon.",
            "They keep saying the war won't come this far.",
            "Nothing ever happens here. I like it that way.",
            "I only talk to people who wave first. You waved. Sort of.",
            "The market's cheaper if you buy from the farmers before noon.",
            "I saw a rocket test from my roof last week. Best night of my year.",
            "Careful with the cash. Pickpockets love a crowd, and a crowd loves a fountain.");
    public static final List<String> DESERT = List.of("The sun here takes no prisoners. Drink first, talk later.", "We build flat roofs for a reason: nights on the roof are the only cool ones.", "A sandstorm took the laundry line again. Third time this month.");
    public static final List<String> SNOW = List.of("Chimneys on every house. Winter doesn't ask twice.", "My boots have boots.", "The first snow is pretty. The fortieth is a negotiation.");
    public static final List<String> JUNGLE = List.of("Everything grows here, including the mold. Keep the shutters oiled.", "The stilts keep the floor dry and the snakes polite.", "You hear that? That's the forest being louder than the town.");
    public static final List<String> SWAMP = List.of("Mud on the porch, mud in the soup. You get used to it.", "We build on stilts. The frogs have stopped complaining.", "Mind the boards, the damp gets into everything.");
    public static final List<String> COAST = List.of("Salt gets into the paint. We repaint every spring.", "The boats come in at dusk. If there's a bell, somebody made a bad trade.", "Gulls steal more than the harbour gangs.");
    public static final List<String> MESA = List.of("Red dust in everything. Even my coffee has a regional accent.", "The canyon walls glow at sunset. Worth the climb.", "We bake our own bricks here. Ask for the glazed ones.");
    public static final List<String> BRINE = List.of("The brine works run day and night. You taste it in the bread.", "Everything here is salted: fish, roads, tempers.", "Port trade's good, port rent is better. For the landlords.");
    public static final List<String> INDUSTRIAL = List.of("Shift whistle at six. If you hear a second one, run.", "Our grandparents built the foundries. Our children will work in them.", "Smoke means money, they say. My laundry says otherwise.");
    public static final List<String> TEMPERATE = List.of("Fair country. Fair prices. Fair enough.", "The orchard behind the church is open to anyone who asks nicely.", "Rolling hills and not one straight road. Cartographers hate us.");
    public static final List<String> RAIN = List.of("Wet day. Good for the crops, bad for my knee.", "Rain on a tin roof. Best sound there is.", "Mind the puddles, they're deeper than they look.");
    public static final List<String> STORM = List.of("Lightning's close. Stay off the roofs.", "That thunder rattled the shop windows. Twice.");
    public static final List<String> NIGHT = List.of("Late for a stroll. Keep your lantern lit.", "Night shift or night out? Either way, mind the dark corners.", "Quiet streets after dark. Too quiet, if you ask me.");
    public static final List<String> DAWN = List.of("Early bird. The bakery opens soon.", "First light. My favourite hour and my worst coffee.");
    public static final List<String> WANTED = List.of("You're the one on the notices, aren't you? I didn't see anything.", "Keep your head down. There are patrols asking questions.", "I don't want any trouble. Move along.");
    public static final List<String> LIKED = List.of("Word is you've done right by us. Welcome back.", "Friend of the nation, they say. Good to see you.");
    public static final List<String> DISLIKED = List.of("People here haven't forgotten what you did.", "I'd rather not be seen talking to you.");
    public static final List<String> GOSSIP = List.of(
            "I heard a shipment went missing from the harbour last week. Nobody's saying who.",
            "The bank guard changes shifts at the same time every day. I'm just saying.",
            "Somebody's been buying up empty lots. Quietly. With a lot of cash.",
            "There's a camp out in the hills that doesn't pay taxes. Doesn't pay anything.",
            "They say the cash truck takes the old road when the new bridge is closed.",
            "A freighter left port half empty. Funny, that.",
            "Someone paid in old bills at the pawn shop. Marked ones. The clerk went pale.",
            "You didn't hear it from me, but the pawn shop has a back room.",
            "The military's moving more vehicles through town than usual.",
            "Two men in dark hoodies asked about the old garage. Never saw them again.");
    public static final List<String> BAR = List.of("Pull up a stool. First one's the friendliest.", "We don't do cocktails. We do 'drink' and 'not drink'.", "Heard everything worth hearing in this room. Mostly lies.", "Careful what you say here. Walls don't have ears, but the regulars do.");
    public static final List<String> TRADER_INTRO = List.of("Fresh stock today. Prices reset every morning.", "Take a look. Everything's priced fair, because I know where you live.", "Stock changes daily. Don't blame me if it's gone.");
    public static final List<String> BUYER_INTRO = List.of("I buy what other people throw away. Show me what you've got.", "Cash on the table, no questions about where it came from.", "Bring me the good stuff and I'll pay good money.");
    public static final List<String> INFORMANT_INTRO = List.of("Information isn't free. But it's cheaper than regret.", "I know things. You want to know things. That's called commerce.", "Keep your voice down. Which one are you interested in?");
    public static final List<String> THUG_WARN = List.of("Turn around.", "This isn't a place for you. Turn around.", "Last warning. Turn around.");
}
