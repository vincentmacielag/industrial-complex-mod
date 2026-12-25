/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.factions;

import java.util.Map;

public record Policy(String foreign, String domestic, String foreignText, String domesticText,
                     int aggression, int police, GunLaw guns, double tax, int smugglingRisk) {
    public enum GunLaw { OPEN, LICENSED, BANNED }

    private static final Policy NONE = new Policy("Neutral", "Open", "Keeps out of other people's wars.", "Ordinary laws.", 0, 50, GunLaw.LICENSED, 0.05, 30);
    private static final Map<String, Policy> ALL = Map.of(
        "ostrand", new Policy("Expansionist", "Police state", "Pushes its borders outward and answers insults with troops.", "Papers, checkpoints and long jail terms.", 80, 90, GunLaw.BANNED, 0.12, 55),
        "valemont", new Policy("Diplomatic", "Welfare state", "Prefers treaties and sanctions, fights only with allies.", "High taxes, polite police, safe streets.", 20, 60, GunLaw.LICENSED, 0.15, 35),
        "red_mesa", new Policy("Border hawk", "Frontier law", "At odds with the insurgents next door, suspicious of everyone else.", "Guns on every hip, sheriffs instead of courts.", 60, 45, GunLaw.OPEN, 0.04, 40),
        "verdant", new Policy("Isolationist", "Green rule", "Wants to be left alone and punishes trespassers.", "Strict on pollution and theft, easy on trade.", 25, 55, GunLaw.LICENSED, 0.08, 30),
        "ironhaven", new Policy("Arms exporter", "Industrial", "Sells weapons to both sides and stays out of the fight.", "Factories first, few questions asked.", 40, 65, GunLaw.LICENSED, 0.06, 45),
        "brinehold", new Policy("Naval power", "Merchant council", "Controls the sea lanes and blockades its rivals.", "Money talks, bribes too.", 55, 50, GunLaw.OPEN, 0.05, 25),
        "saltmarsh", new Policy("Opportunist", "Loose rule", "Changes sides when it pays.", "Weak police, busy smugglers.", 45, 25, GunLaw.OPEN, 0.03, 15));

    public static Policy of(String nation) { return nation == null ? NONE : ALL.getOrDefault(nation, NewNations.policy(nation, NONE)); }
}
