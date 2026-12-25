/*
 * Industrial Complex, created by Vincent Macielag
 * Copyright (C) 2026 Vincent Macielag
 * https://github.com/vincentmacielag | https://x.com/JoyfulDynamics
 *
 * SPDX-License-Identifier: LGPL-3.0-only
 * Additional terms under GPLv3 section 7 (keep this credit): see NOTICE.
 */

package net.indcomplex.client.space.screen;

import net.indcomplex.client.space.SpaceClient;
import net.indcomplex.client.space.scene.BigShots;
import net.indcomplex.client.space.scene.Cameras;
import net.indcomplex.client.space.scene.SceneRenderer;
import net.indcomplex.core.ModSounds;
import net.indcomplex.space.*;
import net.indcomplex.space.console.Director;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** The full screen launch webcast, live or replayed, drawn from the flight record. Works from anywhere. */
public class FeedScreen extends Screen {
    private final Screen parent;
    private Flight flight;
    private String owner;
    private boolean live, paused, askedEnd, hud = true;
    private double replayT;
    private int speed = 1, choice = Director.AUTO;
    private double lastTickT = Double.NaN;

    private record Button(int x, int y, int w, String label, boolean on, Runnable press) {}
    private final List<Button> buttons = new ArrayList<>();

    FeedScreen(Flight f, String owner, Screen parent) {
        super(Component.literal("Launch webcast"));
        this.flight = f;
        this.owner = owner;
        this.parent = parent;
        this.live = f.active();
        this.replayT = -100;
    }

    /** A newer copy of a record: the running video keeps its camera and clock. */
    boolean update(Flight f) {
        if (!f.id.equals(flight.id)) return false;
        flight = f;
        return true;
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public void renderBackground(GuiGraphics g, int mx, int my, float pt) {}

    private MissionProfile plan() { return Profiles.get(flight.profile); }
    private int duration() { return plan() == null ? 0 : plan().durationTicks(flight); }

    private double time(float partial) {
        double t = live ? SpaceClient.time(flight, partial) : replayT + (paused ? 0 : partial * speed);
        return Math.min(t, duration() + 40);
    }

    @Override public void tick() {
        if (live) {
            Flight now = SpaceClient.FLIGHTS.get(flight.id);
            if (now != null) flight = now;
            else if (!askedEnd && flight.active()) {                // it ended: fetch the final record once
                askedEnd = true;
                PacketDistributor.sendToServer(new SpaceNet.ReplayReq(flight.id));
            }
        } else if (!paused) replayT = Math.min(replayT + speed, duration() + 40);
        sounds();
    }

    /** Countdown beeps and the roar, only for a viewer too far away to hear the real thing. */
    private void sounds() {
        double t = time(0), before = lastTickT;
        lastTickT = t;
        if (Double.isNaN(before) || t <= before || t - before > 8 || minecraft.player == null || stopped()) return;
        boolean near = minecraft.level.dimension() == net.minecraft.world.level.Level.OVERWORLD
                && minecraft.player.blockPosition().closerThan(flight.mountPos, 640);
        if (near) return;
        if (t < 0 && t >= -100 && Math.floor(t / 20) != Math.floor(before / 20))
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), 1.0f, 0.5f));
        if (before < 0 && t >= 0) minecraft.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.ROCKET_LAUNCH.get(), 1.0f, 0.8f));
    }

    /** Stopped before ignition. A pad abort also ends as ABORTED, but it has something to show. */
    private boolean stopped() { return flight.state == Flight.State.ABORTED && !"abort".equals(flight.reveal.getString("fail")); }

    private Director.Shot shot(MissionProfile p, double t) {
        if (choice != Director.AUTO) return new Director.Shot(choice, choice == Director.BOOSTER, false);
        if (Big.isProfile(flight.profile)) return BigShots.pick(flight.profile, p.events(flight), t, !flight.reveal.getBoolean("capsule"));
        return Director.pick(p.events(flight), t, p.bodies(flight));
    }

    @Override public void render(GuiGraphics g, int mx, int my, float partial) {
        g.fill(0, 0, width, height, 0xFF000000);
        buttons.clear();
        MissionProfile p = plan();
        if (p == null || stopped()) {
            g.drawCenteredString(font, p == null ? "This video needs a newer version of the mod."
                    : "The countdown was stopped before ignition. Nothing was lost.", width / 2, height / 2 - 4, 0xFFFFFFFF);
            g.drawCenteredString(font, "Press Esc to close.", width / 2, height / 2 + 10, 0xFF9FB0C0);
            return;
        }
        partial = minecraft.getTimer().getGameTimeDeltaPartialTick(false);  // a screen is handed the frame's length, not this
        double t = time(partial);
        Director.Shot s = shot(p, t);
        boolean split = s.split() && Cameras.body(p, flight, t, true) != Cameras.body(p, flight, t, false);
        List<FormattedCharSequence> report = hud && t >= duration() - 40 ? report() : List.of();
        float rs = report.size() * 10 > height * 0.28f ? 0.75f : 1f;
        int top = report.isEmpty() ? 0 : 36 + (int) Math.ceil(report.size() * 10 * rs);
        int tall = report.isEmpty() ? height : Math.max(40, height - 46 - (width < 420 ? 34 : 18) - top);
        if (split && !report.isEmpty()) split = false;
        if (split) {
            int half = width / 2;
            SceneRenderer.draw(g, 0, 0, half - 1, height, flight, t, partial, Cameras.of(p, flight, t, Director.BOOSTER, true));
            SceneRenderer.draw(g, half + 1, 0, width - half - 1, height, flight, t, partial, Cameras.of(p, flight, t, Director.CHASE, false));
        } else SceneRenderer.draw(g, 0, top, width, tall, flight, t, partial, Cameras.of(p, flight, t, s.camera(), s.booster()));

        Cameras.Cam cam = Cameras.of(p, flight, t, s.camera(), s.booster());
        if (hud) overlay(g, p, t, s, split, cam.body(), mx, my);
        float ry = 34;
        for (var line : report) {
            g.pose().pushPose();
            g.pose().translate((width - font.width(line) * rs) / 2, ry, 0);
            g.pose().scale(rs, rs, 1);
            g.drawString(font, line, 0, 0, 0xFFFFFFFF);
            g.pose().popPose();
            ry += 10 * rs;
        }
        if (!hud) small(g, "SIMULATED FEED", width - 4, 4, 0xC0FFFFFF, true);
    }

    private List<FormattedCharSequence> report() {
        List<FormattedCharSequence> lines = new ArrayList<>();
        for (var said : flight.reveal.getList("report", net.minecraft.nbt.Tag.TAG_STRING))
            lines.addAll(font.split(Component.literal(said.getAsString()), width - 40));
        return lines;
    }

    private void overlay(GuiGraphics g, MissionProfile p, double t, Director.Shot s, boolean split, int body, int mx, int my) {
        // top: who and what
        String title = switch (flight.profile) {
            case Profiles.HOP -> "CRICKET HOP";
            case Profiles.ORBIT -> "HERON LAUNCH";
            case Profiles.STATIC_FIRE -> "STATIC FIRE TEST";
            case Big.ASCENT -> "ANVIL + ARGOSY";
            case Big.RETURN -> "ARGOSY RETURN";
            default -> "FLIGHT";
        };
        g.fillGradient(0, 0, width, 34, 0xB0000000, 0x00000000);
        g.drawString(font, title, 6, 5, 0xFFFFFFFF);
        small(g, owner, 6, 16, 0xFFB8C8D8, false);
        String lost = !Cameras.outOfSight(p, flight, t, s.camera(), s.booster()) ? "" : s.camera() == Director.PAD ? "  (" + (s.booster() ? "booster" : "ship") + " out of sight: the launch pad)"
                : "  (out of range: view from the ship)";
        small(g, split ? "BOOSTER  |  CHASE" : cameraName(s.camera()) + " CAMERA" + lost, 6, 25, 0xFF8FA0B0, false);
        boolean running = live && t < duration();
        String tag = running ? "LIVE" : live ? "FINISHED" : "REPLAY" + (paused ? " PAUSED" : speed > 1 ? " x" + speed : "");
        int tw = font.width(tag);
        g.drawString(font, tag, width - 6 - tw, 5, 0xFFFFFFFF);
        if (running) g.fill(width - 14 - tw, 6, width - 9 - tw, 11, 0xFFFF3030);
        small(g, "SIMULATED FEED", width - 6, 16, 0xFFB8C8D8, true);

        // bottom: telemetry, clock, timeline, engines
        int bottom = height - 46;
        g.fillGradient(0, bottom - 14, width, height, 0x00000000, 0xE0000000);
        if (!split) {
            Pose q = p.poseAt(flight, body, t);
            String model = p.model(flight, body);
            readout(g, 6, bottom + 6, model.contains("booster") ? "BOOSTER" : model.equals(Big.MODEL_SHIP) ? "SHIP" : null, q);
            engines(g, width - 22, height - 24, model, q.lit());
        } else {                                                     // each half has its own numbers
            for (int half = 0; half < 2; half++) {
                int b = Cameras.body(p, flight, t, half == 0), left = half == 0 ? 0 : width / 2;
                Pose bq = p.poseAt(flight, b, t);
                readout(g, left + 6, bottom - 38, half == 0 ? "BOOSTER" : Big.isProfile(flight.profile) ? "SHIP" : "UPPER STAGE", bq);
                engines(g, left + width / 2 - 20, bottom - 30, p.model(flight, b), bq.lit());
            }
        }

        long secs = (long) Math.floor(t / 20.0), a = Math.abs(secs);
        String clock = (secs < 0 ? "T-" : "T+") + String.format(Locale.ROOT, "%02d:%02d", a / 60, a % 60);
        big(g, clock, width / 2, bottom + 2, 1.6f, 0xFFFFFFFF);

        List<MissionProfile.Event> events = p.events(flight);
        int dur = Math.max(1, duration()), x0 = 96, x1 = width - 76, y = bottom + 26;
        g.fill(x0, y, x1, y + 2, 0x60FFFFFF);
        g.fill(x0, y, x0 + (int) ((x1 - x0) * Math.max(0, Math.min(1, t / dur))), y + 2, 0xFFFFFFFF);
        MissionProfile.Event last = null, next = null;
        for (MissionProfile.Event e : events) {
            int x = x0 + (int) ((x1 - x0) * (e.tick() / (double) dur));
            boolean passed = e.tick() <= t;
            g.fill(x - 1, y - 2, x + 2, y + 4, passed ? 0xFFFFFFFF : 0xFF606870);
            if (passed) last = e; else if (next == null) next = e;
        }
        String now = last == null ? "Countdown" : last.label();
        // the next event goes on its own line under this one: side by side they run into each other on a narrow screen
        g.drawCenteredString(font, now, width / 2, y + 5, 0xFFFFD873);
        if (next != null) small(g, "Next: " + next.label(), width / 2 - font.width("Next: " + next.label()) * 3 / 8, y + 14, 0xFF8FA0B0, false);

        if (t < 0 && t >= -200) big(g, clock, width / 2, height / 3, 4f, 0xFFFFFFFF);
        else if (last != null && t - last.tick() < 50 && !(t >= dur - 40 && !report().isEmpty()))
            big(g, last.label().toUpperCase(Locale.ROOT), width / 2, split ? 58 : 44, 1.5f, 0xFFFFFFFF);

        // buttons
        int by = split ? 40 : bottom - 16, bx = 6;
        for (int i = 0; i <= cameras(); i++) {
            int c = i, w = font.width(cameraName(i)) + 8;
            buttons.add(new Button(bx, by, w, cameraName(i), choice == i, () -> choice = c));
            bx += w + 2;
        }
        if (!running) {
            String[] names = {"|<", "-5s", paused ? "PLAY" : "PAUSE", "+5s", speed + "x"};
            Runnable[] acts = {() -> seek(-100), () -> seek(replayT - 100), () -> { rewindFromLive(); paused = !paused; },
                    () -> seek(replayT + 100), () -> { rewindFromLive(); speed = speed >= 4 ? 1 : speed * 2; }};
            int total = -2;
            for (String n : names) total += font.width(n) + 10;
            int rx = width - 6 - total, ry = bx + total + 8 > width - 6 ? by - 16 : by;
            for (int i = 0; i < names.length; i++) {
                int w = font.width(names[i]) + 8;
                buttons.add(new Button(rx, ry, w, names[i], false, acts[i]));
                rx += w + 2;
            }
        }
        for (Button b : buttons) Ui.button(g, font, b.x, b.y, b.w, b.label, b.on, mx, my);
    }

    private void readout(GuiGraphics g, int x, int y, String who, Pose q) {
        String sp = q.speedMs() < 1000 ? String.format(Locale.ROOT, "%.0f m/s", q.speedMs()) : String.format(Locale.ROOT, "%.2f km/s", q.speedMs() / 1000);
        String al = q.altM() < 1000 ? String.format(Locale.ROOT, "%.0f m", q.altM()) : String.format(Locale.ROOT, "%.1f km", q.altM() / 1000);
        if (who != null) small(g, who, x, y - 7, 0xFFFFD873, false);
        small(g, "SPEED", x, y + 3, 0xFF8FA0B0, false);
        g.drawString(font, sp, x + 34, y + 1, 0xFFFFFFFF);
        small(g, "HEIGHT", x, y + 17, 0xFF8FA0B0, false);
        g.drawString(font, al, x + 34, y + 15, 0xFFFFFFFF);
    }

    private void engines(GuiGraphics g, int cx, int cy, String model, long lit) {
        int[] rings = model.equals("heron_booster") || model.equals("heron_stack") ? new int[] {1, 8}
                : model.startsWith("anvil") ? new int[] {3, 10, 20} : model.startsWith("fairing") ? new int[0] : new int[] {1};
        boolean ship = model.equals(Big.MODEL_SHIP);
        if (ship) rings = new int[] {3, 3};
        if (rings.length == 0) return;
        int bit = 0;
        for (int r = 0; r < rings.length; r++) {
            double rad = ship ? 4 + r * 7 : rings[r] == 1 ? 0 : rings.length == 2 ? 11 : 4 + r * 6.5;
            for (int i = 0; i < rings[r]; i++, bit++) {
                double a = i * 2 * Math.PI / rings[r] + (ship && r == 1 ? Math.PI / 3 : 0);
                int x = cx + (int) Math.round(Math.cos(a) * rad), y = cy + (int) Math.round(Math.sin(a) * rad);
                int half = rings.length == 3 ? 1 : 3;
                boolean on = (lit >> bit & 1) != 0;
                if (half == 1) g.fill(x - 1, y - 1, x + 1, y + 1, on ? 0xFFFFE9A8 : 0xFF46505A);
                g.fill(x - half, y - half + 1, x + half, y + half - 1, on ? 0xFFFFE9A8 : 0xFF46505A);
                g.fill(x - half + 1, y - half, x + half - 1, y + half, on ? 0xFFFFE9A8 : 0xFF46505A);
            }
        }
    }

    private int cameras() { return Big.isProfile(flight.profile) ? BigShots.TOWER : Director.TRACK; }
    private String cameraName(int i) {
        if (i == BigShots.TOWER) return BigShots.TOWER_NAME;
        if (i >= BigShots.SLOT) return BigShots.PAYLOAD_NAME;
        return Big.RETURN.equals(flight.profile) && i == Director.BOOSTER ? "ONBOARD" : Director.NAMES[i];
    }

    private void small(GuiGraphics g, String s, int x, int y, int colour, boolean rightAligned) {
        g.pose().pushPose();
        g.pose().translate(rightAligned ? x - font.width(s) * 0.75f : x, y, 0);
        g.pose().scale(0.75f, 0.75f, 1);
        g.drawString(font, s, 0, 0, colour);
        g.pose().popPose();
    }

    private void big(GuiGraphics g, String s, int cx, int y, float k, int colour) {
        g.pose().pushPose();
        g.pose().translate(cx, y, 0);
        g.pose().scale(k, k, 1);
        g.drawString(font, s, -font.width(s) / 2, 0, colour);
        g.pose().popPose();
    }

    /** A finished live video turns into a replay the moment a replay button is used. */
    private void rewindFromLive() {
        if (!live) return;
        replayT = time(0);
        live = false;
    }
    private void seek(double to) {
        rewindFromLive();
        replayT = Math.max(-100, Math.min(duration() + 40, to));
        lastTickT = Double.NaN;
    }

    @Override public boolean mouseClicked(double mx, double my, int button) {
        for (Button b : buttons) if (Ui.over(mx, my, b.x, b.y, b.w)) { b.press.run(); return true; }
        return false;
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key >= GLFW.GLFW_KEY_0 && key <= GLFW.GLFW_KEY_0 + cameras()) { choice = key - GLFW.GLFW_KEY_0; return true; }
        if (key == GLFW.GLFW_KEY_H) { hud = !hud; return true; }
        boolean running = live && time(0) < duration();
        if (!running) {
            if (key == GLFW.GLFW_KEY_SPACE) { rewindFromLive(); paused = !paused; return true; }
            if (key == GLFW.GLFW_KEY_LEFT) { seek(time(0) - 100); return true; }
            if (key == GLFW.GLFW_KEY_RIGHT) { seek(time(0) + 100); return true; }
            if (key == GLFW.GLFW_KEY_R) { seek(-100); paused = false; return true; }
        }
        return super.keyPressed(key, scan, mods);
    }
}
