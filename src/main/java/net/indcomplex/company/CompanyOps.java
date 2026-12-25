/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.company;

import net.indcomplex.business.BizData;
import net.indcomplex.business.BizData.Biz;
import net.indcomplex.business.BizOps;
import net.indcomplex.business.CertificateBE;
import net.indcomplex.economy.EconData;
import net.indcomplex.economy.Money;
import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.UUID;

/** What the Companies app does. Every method returns null when it worked, or a sentence saying why nothing happened. */
public final class CompanyOps {
    private CompanyOps() {}

    public static final long TYPE_CHANGE_FEE = 500, CERTIFICATE_FEE = 50;
    public static final List<String> ICONS = List.of("gear", "bracket", "shaft", "flywheel", "hull_plate", "propeller",
            "nose_cone", "fin_set", "painkillers", "power_cell", "camera_module", "desk_dragon");

    private static String owner(Biz b, UUID u) {
        if (b == null || b.role(u) < 0) return "You are not in that company.";
        if (b.role(u) < BizData.OWNER) return "Only an owner of " + b.name + " can do that.";
        return null;
    }

    public static String register(EconData ed, BizData bd, CompanyData cd, UUID u, String playerName, String name, int color, String type, long day) {
        if (!CompanyTypes.exists(type)) return "Pick a kind from the list.";
        String r = BizOps.create(ed, bd, u, playerName, name, color, day);
        if (r != null) return r;
        CompanyData.Info i = cd.edit(BizOps.lastOpenedId);
        i.type = type; i.typeSet = !type.isEmpty();
        return null;
    }

    public static String setType(EconData ed, BizData bd, CompanyData cd, UUID u, String bizId, String type, long day) {
        Biz b = bd.biz.get(bizId);
        String r = owner(b, u);
        if (r != null) return r;
        if (b.holding) return "A parent company keeps its kind.";
        if (!CompanyTypes.exists(type)) return "Pick a kind from the list.";
        if (cd.type(bizId).equals(type)) return b.name + " is already that kind.";
        boolean paid = cd.look(bizId).typeSet;
        if (paid) {
            if (ed.balance(u) < TYPE_CHANGE_FEE) return "Changing the kind costs " + Money.fmt(TYPE_CHANGE_FEE) + " from your own money.";
            ed.add(u, -TYPE_CHANGE_FEE, "New company kind for " + b.name, day);
            bd.sunk += TYPE_CHANGE_FEE; bd.setDirty();
        }
        CompanyData.Info i = cd.edit(bizId);
        i.type = type; i.typeSet = true;
        cd.orders.remove(bizId);   // the open orders belonged to the old kind; what each player already filled today still counts
        b.note("D" + day + "  " + b.nameOf(u) + " set the company kind to " + CompanyTypes.byId(type).label());
        bd.setDirty();
        return null;
    }

    public static String setLogo(BizData bd, CompanyData cd, UUID u, String bizId, int color, int color2, String icon) {
        Biz b = bd.biz.get(bizId);
        String r = owner(b, u);
        if (r != null) return r;
        if (!ICONS.contains(icon)) return "Pick a picture from the list.";
        b.color = color & 0xFFFFFF;
        CompanyData.Info i = cd.edit(bizId);
        i.color2 = color2 & 0xFFFFFF; i.icon = icon;
        bd.setDirty();
        return null;
    }

    /** Charges for a new certificate; the caller hands over the item when this returns null. */
    public static String buyCertificate(EconData ed, BizData bd, UUID u, String bizId, long day) {
        Biz b = bd.biz.get(bizId);
        String r = owner(b, u);
        if (r != null) return r;
        if (ed.balance(u) < CERTIFICATE_FEE) return "A new certificate costs " + Money.fmt(CERTIFICATE_FEE) + " from your own money.";
        ed.add(u, -CERTIFICATE_FEE, "Certificate for " + b.name, day);
        bd.sunk += CERTIFICATE_FEE; bd.setDirty();
        return null;
    }

    /** Money between two companies of one group (same parent). No company has a parent yet, so this refuses until that piece exists. */
    public static String moveInGroup(BizData bd, CompanyData cd, UUID u, String fromId, String toId, long amt, long day) {
        return net.indcomplex.group.GroupMoney.move(null, bd, cd, u, fromId, toId, amt, day);
    }

    /** A certificate hung on a wall takes over the company's logo and kind as they are now. */
    public static void stamp(MinecraftServer s, CertificateBE be) {
        for (Biz b : BizData.get(s).biz.values()) if (b.name.equals(be.bizName)) {
            CompanyData.Info i = CompanyData.get(s).look(b.id);
            be.color = b.color; be.color2 = i.color2; be.icon = i.icon;
            be.type = CompanyTypes.byId(i.type).label();
            return;
        }
    }
}
