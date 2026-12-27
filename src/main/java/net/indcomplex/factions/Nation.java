/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */
package net.indcomplex.factions;

import net.minecraft.ChatFormatting;

import java.util.LinkedHashMap;
import java.util.Map;

/** The four fictional nations. */
public record Nation(String id, String name, String adjective, String leader, ChatFormatting color, String[] rivals, int startStanding, String[] names, String blurb) {
    public static final Map<String, Nation> ALL = new LinkedHashMap<>();
    private static void add(Nation n) { ALL.put(n.id, n); }
    static {
        add(new Nation("ostrand", "Ostrand Union", "Ostrander", "Chairman Brandt", ChatFormatting.RED, new String[]{"valemont"}, 0,
                new String[]{"Voss", "Kernig", "Hollen", "Brandt", "Lenk", "Moritz", "Stahl", "Orlov", "Dressel", "Kessel", "Rauch", "Wirth", "Novak", "Kowalski", "Horvat", "Zelenka", "Petrovic", "Sokolov", "Baranek", "Dvorak", "Marek", "Jaros", "Stoll", "Vogel", "Kurek", "Lazar"},
                "A disciplined industrial state of concrete, brick and iron. Wants steel, guns and ammunition."));
        add(new Nation("valemont", "Valemont Republic", "Valemonter", "Doge Alessandri", ChatFormatting.AQUA, new String[]{"ostrand", "ironhaven"}, 0,
                new String[]{"Corvi", "Bellandi", "Moretti", "Sarto", "Vanzetti", "Lorenzo", "Falcone", "Dario", "Renzi", "Orsini", "Marchetti", "Rossi", "Ferrante", "Greco", "Lombardi", "Conti", "Bruno", "Galli", "Costa", "Moreau", "Giraud", "Fabre", "Ricci", "Serra", "Amato", "Bianchi"},
                "The rich free republic everybody wants to move to. Top-tier tech, highest pay for clean contracts, and strong naval and air power."));
        add(new Nation("red_mesa", "Red Mesa Syndicate", "Mesan", "President Mensah", ChatFormatting.GOLD, new String[]{"verdant"}, -50,
                new String[]{"Mensah", "Okonkwo", "Adeyemi", "Balogun", "Nkosi", "Kamau", "Tembo", "Diallo", "Osei", "Kante", "Traore", "Keita", "Mwangi", "Okafor", "Abara", "Sesay", "Konate", "Bamba", "Coulibaly", "Ndiaye", "Owusu", "Boateng", "Nwosu", "Kone", "Camara", "Addo", "Obi"},
                "A proud mining republic of copper, gold and gems, with a hard border and an open arms trade."));
        add(new Nation("verdant", "Verdant Free States", "Verdanti", "Speaker Valderrama", ChatFormatting.GREEN, new String[]{"red_mesa"}, 0,
                new String[]{"Valderrama", "Mendoza", "Castillo", "Rojas", "Quintero", "Ortega", "Navarro", "Salazar", "Montoya", "Duarte", "Ferreira", "Silva", "Santos", "Oliveira", "Costa", "Cardoso", "Paredes", "Quispe", "Mamani", "Villalobos", "Restrepo", "Arango", "Barros", "Medina", "Cordero", "Vega"},
                "A rebel coalition of fortified river towns. Short on weapons, rich in rare materials."));
        add(new Nation("ironhaven", "Ironhaven Admiralty", "Ironhaveni", "Grand Admiral Kroll", ChatFormatting.DARK_AQUA, new String[]{"valemont", "brinehold"}, 0,
                new String[]{"Kroll", "Haldane", "Brask", "Thorne", "Varga", "Sorensen", "Eklund", "Rask", "Tarn", "Lindqvist", "Dahl", "Strand", "MacLeod", "Fraser", "Campbell", "Gunn", "Bruce", "Ross", "Hansen", "Nilsen", "Olsen", "Berg", "Moen", "Sinclair", "Murray", "Lund"},
                "A cold militaristic naval power leading the Eastern alliance's fleet. Buys steel plate, shells and ship parts."));
        add(new Nation("brinehold", "Brinehold Isles", "Briner", "Captain-General Marrow", ChatFormatting.DARK_PURPLE, new String[]{"ironhaven", "saltmarsh"}, -20,
                new String[]{"Marrow", "Blackwell", "Teague", "Rackham", "Kidd", "Vane", "Bonny", "Flint", "Silver", "Hornigold", "Lowe", "Quill", "Baptiste", "Lacroix", "Pierre", "Morgan", "Fortune", "Alexis", "Joseph", "Sanchez", "Rivera", "Duval", "Ferrer", "Williams", "Charles", "Noel"},
                "A confederacy of corsairs that raids shipping. The best place to fence stolen cargo."));
        add(new Nation("saltmarsh", "Saltmarsh Compact", "Marshman", "Factor Suwan", ChatFormatting.DARK_GREEN, new String[]{"brinehold"}, 0,
                new String[]{"Nguyen", "Tran", "Pham", "Le", "Hoang", "Vo", "Dang", "Bui", "Santos", "Reyes", "Cruz", "Garcia", "Tan", "Lim", "Wong", "Chaiyo", "Suwan", "Somchai", "Sari", "Putra", "Wijaya", "Hartono", "Pangestu", "Mai", "Lao", "Khamphou", "Dara"},
                "A trading and smuggling league on stilts, friendly with Red Mesa. Gun-running by river and sea."));
        for (String nid : NewNations.IDS) add(NewNations.nation(nid));
    }
    /** For the player's eyes only: "red_mesa" -> "Red Mesa". A region that is no nation comes back as it is. */
    public static String shortName(String id) {
        Nation n = id == null || id.isEmpty() ? null : get(id);
        return n == null ? id : n.name.replaceFirst(" (Union|Republic|Syndicate|Free States|Admiralty|Isles|Compact|Cantons|Combine|Federation)$", "");
    }
    public String rival() { return rivals.length == 0 ? "" : rivals[0]; }
    public boolean coastal() { return id.equals("valemont") || id.equals("ironhaven") || id.equals("brinehold") || id.equals("saltmarsh") || id.equals("kaldera"); }
    public static Nation get(String id) { return ALL.get(net.indcomplex.world.OldNames.fix(id)); }
    public static java.util.List<Nation> list() { return new java.util.ArrayList<>(ALL.values()); }
    public net.minecraft.network.chat.MutableComponent label() { return net.minecraft.network.chat.Component.literal(name).withStyle(color); }
}
