package icdump;

import com.mojang.authlib.GameProfile;
import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.ServerLevelData;
import net.indcomplex.core.Hooks;
import net.indcomplex.factions.Diplo;
import net.indcomplex.factions.Factions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.indcomplex.factions.FactionConfig;
import net.indcomplex.factions.FactionData;
import net.indcomplex.factions.Nation;
import net.indcomplex.factions.Policy;
import net.indcomplex.factions.Soldier;
import net.indcomplex.casino.Casino;
import net.indcomplex.casino.CasinoConfig;
import net.indcomplex.casino.CasinoData;
import net.indcomplex.casino.Chips;
import net.indcomplex.casino.GameBE;
import net.indcomplex.casino.GameKind;
import net.indcomplex.casino.Games;
import net.minecraft.core.Direction;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap.Types;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Expected realm values computed by the original mod on the VPS. */
@Mod("icrealmoracle")
public class RealmOracle {
   static final Path ORACLE = Path.of("oracle");
   static final Path REALM = Path.of("realm");
   static boolean started = false;

   public RealmOracle() {
      NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> {
         if (started) return;
         started = true;
         try {
            run(e.getServer().overworld());
            System.out.println("ICREALMORACLE ok");
         } catch (Throwable t) {
            t.printStackTrace();
            System.out.println("ICREALMORACLE failed " + t);
         }
      });
   }

   static String cell(Object o) {
      if (o == null) return "";
      if (o instanceof Double || o instanceof Float) {
         String s = String.format(java.util.Locale.ROOT, "%.6f", ((Number)o).doubleValue());
         s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
         return s.equals("-0") || s.isEmpty() ? "0" : s;
      }
      return o.toString().replaceAll("[\\t\\r\\n]+", " ");
   }

   static void line(PrintWriter w, Object... cells) {
      StringBuilder b = new StringBuilder();
      for (int i = 0; i < cells.length; i++) {
         if (i > 0) b.append('\t');
         b.append(cell(cells[i]));
      }
      w.print(b.toString());
      w.print('\n');
   }


   static String cellExact(Object o) {
      if (o == null) return "";
      if (o instanceof Double) return Double.toString((Double)o);
      if (o instanceof Float) return Float.toString((Float)o);
      return cell(o);
   }

   static void lineExact(PrintWriter w, Object... cells) {
      StringBuilder b = new StringBuilder();
      for (int i = 0; i < cells.length; i++) {
         if (i > 0) b.append('\t');
         b.append(cellExact(cells[i]));
      }
      w.print(b.toString());
      w.print('\n');
   }

   static PrintWriter open(Path dir, String name, String head) throws Exception {
      Files.createDirectories(dir);
      PrintWriter w = new PrintWriter(Files.newBufferedWriter(dir.resolve(name + ".tsv")));
      w.print(head.replace(' ', '\t') + "\n");
      return w;
   }

   static Field field(Class<?> c, String name) throws Exception {
      Field f = c.getDeclaredField(name);
      f.setAccessible(true);
      return f;
   }

   static Method method(Class<?> c, String name, Class<?>... types) throws Exception {
      Method m = c.getDeclaredMethod(name, types);
      m.setAccessible(true);
      return m;
   }

   @SuppressWarnings("unchecked")
   static void run(ServerLevel level) throws Exception {
      Files.createDirectories(ORACLE);
      Files.createDirectories(REALM);
      Class<?> relClass = Class.forName("net.indcomplex.factions.Diplo$Rel");
      Method keyM = method(Diplo.class, "key", String.class, String.class);
      Method baselineM = method(Diplo.class, "baseline", String.class, String.class);
      Method relationM = method(Diplo.class, "relation", relClass, String.class, String.class);
      Method setRelM = method(Diplo.class, "setRel", relClass, String.class, String.class, int.class);
      Method addRelM = method(Diplo.class, "addRel", relClass, String.class, String.class, int.class);
      Method truceM = method(Diplo.class, "truce", relClass, String.class, String.class, long.class);
      Method warLimitM = method(Diplo.class, "warLimit", String.class, String.class);
      Method polM = method(Diplo.class, "pol", String.class);
      Method taxMulM = method(Diplo.class, "taxMul", String.class);
      Method provokeM = method(Diplo.class, "provokeTicks", String.class);
      Method hostileM = method(Diplo.class, "hostileBelow", String.class);
      Method curfewM = method(Diplo.class, "hasCurfew", String.class);
      Method curfewFineM = method(Diplo.class, "curfewFine", String.class);
      Method sellsM = method(Diplo.class, "sellsToBoth", String.class);
      Method reasonM = method(Diplo.class, "reason", ServerPlayer.class, String.class, int.class, String.class);
      Field relField = field(relClass, "rel");
      Field truceField = field(relClass, "truce");
      Field finField = field(relClass, "fin");
      Field lastWarField = field(relClass, "lastWar");
      Field reasonsField = field(relClass, "reasons");
      Method relGetM = method(relClass, "get", ServerLevel.class);
      Object rel = relGetM.invoke(null, level);
      Map<String, Integer> relMap = (Map<String, Integer>)relField.get(rel);
      Map<String, Long> truceMap = (Map<String, Long>)truceField.get(rel);
      Map<String, Integer> finMap = (Map<String, Integer>)finField.get(rel);
      Map<UUID, Map<String, List<String>>> reasonsMap =
         (Map<UUID, Map<String, List<String>>>)field(relClass, "reasons").get(rel);

      LinkedHashSet<String> nationIds = new LinkedHashSet<>();
      for (Nation n : Nation.list()) nationIds.add(n.id());

      try (PrintWriter data = open(REALM, "nations",
         "id name adjective leader color start_standing rivals rival coastal short_name blurb");
           PrintWriter proof = open(ORACLE, "realm_nations",
         "id name adjective leader color start_standing rivals rival coastal short_name blurb")) {
         for (Nation n : Nation.list()) {
            Object[] row = new Object[]{
               n.id(), n.name(), n.adjective(), n.leader(), n.color().name(), n.startStanding(),
               String.join("|", n.rivals()), n.rival(), n.coastal(), Nation.shortName(n.id()), n.blurb()
            };
            line(data, row);
            line(proof, row);
         }
      }
      try (PrintWriter w = open(ORACLE, "realm_short_names", "id short_name")) {
         List<String> ids = new ArrayList<>(nationIds);
         ids.addAll(Arrays.asList("", "unknown", "OSTRAND", "dust_reckoning", "custom_name", "dust", "ostrand_union"));
         for (String id : ids) line(w, id, Nation.shortName(id));
      }

      LinkedHashSet<String> policyIds = new LinkedHashSet<>(nationIds);
      policyIds.addAll(Arrays.asList("dust_reckoning", "", "unknown_nation", "OSTRAND", "tarnfell", "kaldera", "sunreach"));
      String policyHead = "id foreign domestic foreign_text domestic_text aggression police gun_law tax "
         + "smuggling_risk tax_mul provoke_ticks hostile_below has_curfew curfew_fine sells_to_both";
      try (PrintWriter data = open(REALM, "policies", policyHead);
           PrintWriter proof = open(ORACLE, "realm_policies", policyHead)) {
         for (String id : policyIds) {
            Policy p = (Policy)polM.invoke(null, id);
            Object[] row = new Object[]{
               id, p.foreign(), p.domestic(), p.foreignText(), p.domesticText(), p.aggression(), p.police(),
               p.guns().name(), p.tax(), p.smugglingRisk(), taxMulM.invoke(null, id),
               provokeM.invoke(null, id), hostileM.invoke(null, id), curfewM.invoke(null, id),
               curfewFineM.invoke(null, id), sellsM.invoke(null, id)
            };
            line(data, row);
            line(proof, row);
         }
      }

      List<String> pool = new ArrayList<>(policyIds);
      Map<String, Integer> pairBaseline = new HashMap<>();
      Map<String, Integer> pairWarLimit = new HashMap<>();
      String pairHead = "key a b baseline war_limit";
      try (PrintWriter data = open(REALM, "pairs", pairHead);
           PrintWriter proof = open(ORACLE, "realm_pairs", pairHead)) {
         for (int i = 0; i < pool.size(); i++) {
            for (int j = i; j < pool.size(); j++) {
               String a = pool.get(i);
               String b = pool.get(j);
               String key = (String)keyM.invoke(null, a, b);
               int base = (Integer)baselineM.invoke(null, a, b);
               int limit = (Integer)warLimitM.invoke(null, a, b);
               pairBaseline.put(key, base);
               pairWarLimit.put(key, limit);
               Object[] row = new Object[]{key, a, b, base, limit};
               line(data, row);
               line(proof, row);
            }
         }
      }
      int baseDefault = (Integer)baselineM.invoke(null, "__unknown_a", "__unknown_b");
      int limitBase = (Integer)warLimitM.invoke(null, "__unknown_a", "__unknown_b");
      int limitOstrand = (Integer)warLimitM.invoke(null, "ostrand", "ostrand");
      int aggressionOstrand = ((Policy)polM.invoke(null, "ostrand")).aggression();
      int limitDiv = aggressionOstrand / (limitOstrand - limitBase);
      try (PrintWriter data = open(REALM, "rules", "key value")) {
         line(data, "default_baseline", baseDefault);
         line(data, "war_limit_base", limitBase);
         line(data, "war_limit_div", limitDiv);
         line(data, "safe_radius", FactionConfig.SAFE_RADIUS.get());
         line(data, "territory_capital", FactionConfig.TERRITORY_CAPITAL.get());
         line(data, "territory_outpost", FactionConfig.TERRITORY_OUTPOST.get());
         line(data, "hostile_below", FactionConfig.HOSTILE_BELOW.get());
         line(data, "war_min_days", FactionConfig.WAR_MIN_DAYS.get());
         line(data, "war_max_days", FactionConfig.WAR_MAX_DAYS.get());
         line(data, "dust_standing", -40);
         line(data, "provoke_base", 1200);
         line(data, "provoke_police_mul", 36);
         line(data, "dust_gift_cost", 400);
         line(data, "dust_gift_cooldown_ticks", 2400);
         line(data, "letter_deadline_ticks", 24000);
         line(data, "letter_pay", 800);
         line(data, "letter_standing_from", 3);
         line(data, "letter_standing_to", 4);
         line(data, "peace_bonus_pay", 400);
         line(data, "peace_bonus_standing", 4);
         Class<?> embassyClassRules = Class.forName("net.indcomplex.factions.Embassy");
         line(data, "citizenship_need", field(embassyClassRules, "NEED").getInt(null));
         line(data, "env_cap", field(embassyClassRules, "ENV_CAP").getInt(null));
         line(data, "part_cap", field(embassyClassRules, "PART_CAP").getInt(null));
         line(data, "gift_max", field(embassyClassRules, "GIFT_MAX").getInt(null));
         line(data, "agr_days", field(embassyClassRules, "AGR_DAYS").getInt(null));
         line(data, "favour_deadline_ticks", 30000);
         line(data, "agr_start_cutoff", 12000);
         line(data, "favour_pay_base", 500);
         line(data, "favour_pay_span", 500);
         line(data, "favour_standing", 6);
         line(data, "embassy_default_price", 75000);
         line(data, "soldier_health", 30);
         line(data, "officer_health", 50);
         line(data, "soldier_damage_x10", FactionConfig.SOLDIER_DAMAGE_X10.get());
         line(data, "soldier_shoot_range", 36);
         line(data, "soldier_route_max_step", 22);
         line(data, "squad_spread", 7);
         line(data, "squad_spread_shift", 3);
         line(data, "skirmish_max_near", 10);
         line(data, "skirmish_min_dist", 36);
         line(data, "skirmish_span", 14);
         line(data, "skirmish_sep", 26);
         line(data, "skirmish_life", 4800);
         line(data, "skirmish_cooldown", 1200);
         line(data, "contraband_near", 6);
         line(data, "contraband_chance_den", 5);
         line(data, "contraband_dist", 30);
         line(data, "contraband_life", 3600);
         line(data, "contraband_provoke", 2400);
         line(data, "ship_sunk_standing", -4);
         line(data, "ship_sunk_rival", 3);
         line(data, "steal_vehicle_standing", -60);
         line(data, "steal_heavy_standing", -80);
         line(data, "steal_vehicle_provoke", 12000);
         line(data, "battery_range", FactionConfig.BATTERY_RANGE.get());
         line(data, "battery_damage_player", 8);
         line(data, "battery_damage_other", 14);
         line(data, "battery_period", 40);
         line(data, "battery_hit_period", 70);
         line(data, "law_sentence_seconds", net.indcomplex.law.LawConfig.sentenceSecs(3));
         line(data, "law_bail_per_star", net.indcomplex.law.LawConfig.bail(1));
         line(data, "law_fine_per_star", net.indcomplex.law.LawConfig.fine(1));
         line(data, "law_max_police", net.indcomplex.law.LawConfig.maxPolice());
         line(data, "law_search_seconds", net.indcomplex.law.LawConfig.searchTicks() / 20);
         line(data, "arrest_min_stars", 2);
         line(data, "lockpick_min_ticks", 40);
         line(data, "lockpick_break_percent", 30);
         line(data, "lockpick_use_percent", 40);
         line(data, "drill_step", 5);
         line(data, "drill_total", 120);
         line(data, "drill_keep_range_sq", 25);
         line(data, "cell_open_auto_close", 400);
         line(data, "cell_door_recheck", 40);
         line(data, "cell_stray_sq", 484);
         line(data, "casino_edge", CasinoConfig.edge());
         line(data, "casino_jackpot_base", 500);
         line(data, "casino_slot_dur", GameBE.SLOT_DUR);
         line(data, "casino_roul_dur", GameBE.ROUL_DUR);
         line(data, "casino_craps_dur", GameBE.CRAPS_DUR);
         line(data, "casino_blackjack_dur", 40);
         line(data, "casino_poker_dur", 28);
         line(data, "casino_max_bet_roulette", 20000);
         line(data, "casino_max_bet_craps", 20000);
         line(data, "casino_max_bet_blackjack", 10000);
         line(data, "casino_max_bet_poker", 5000);
         line(data, "casino_vip_wager", 10000);
         line(data, "casino_daily_loss", 0);
         line(data, "casino_till_min", 150);
         line(data, "casino_till_span", 301);
         line(data, "casino_cashier_drop_min", 80);
         line(data, "casino_cashier_drop_span", 121);
         line(data, "casino_dealer_drop_min", 30);
         line(data, "casino_dealer_drop_span", 71);
         line(data, "police_min_stars", 3);
         line(data, "officer_hit_wanted", 2);
         line(data, "officer_kill_wanted", 4);
         line(data, "car_hit_wanted", 2);
         line(data, "car_kill_wanted", 4);
         line(data, "heli_hit_wanted", 3);
         line(data, "heli_kill_wanted", 5);
         line(data, "bribe_base", 2500);
         line(data, "bribe_per_star", 1000);
         line(data, "travel_countdown", 100);
         line(data, "travel_cooldown", 1200);
         line(data, "travel_move_limit", 1.0);
         line(data, "calm_teleport_deadline", 400);
         line(data, "freight_items_per_box", 64);
         line(data, "freight_max_boxes", 4);
         line(data, "freight_max_shows", 3);
         line(data, "freight_merge_sq", 144.0);
         line(data, "freight_retry_delay", 100);
         line(data, "freight_complain_ticks", 6000);
         line(data, "show_accel", 0.02);
         line(data, "show_top_speed", 0.42);
         line(data, "show_reverse_top", 0.252);
         line(data, "show_brake_factor", 0.036);
         line(data, "show_brake_base", 0.03);
         line(data, "show_walk_speed", 0.18);
         line(data, "show_walk_budget", 420.0);
         line(data, "show_trip_pause", 30.0);
         line(data, "dock_show_ticks", 100);
         line(data, "dock_lift_rise_ticks", 60);
         line(data, "dock_lift_height", 3.0);
         line(data, "dock_lift_out", 2.0);
         line(data, "dock_lift_sound_a", 20);
         line(data, "dock_lift_sound_b", 45);
         line(data, "dock_lift_close", 60);
         line(data, "rules_respawn_wait_ticks", 12000);
         line(data, "rules_rebuild_ticks", 12000);
         line(data, "rules_dealer_ticks", 12000);
         line(data, "rules_protect_ticks", 300);
         line(data, "rules_death_loss", 8);
         line(data, "rules_lethal_ticks", 6000);
         line(data, "rules_arrest_delay", 100);
         line(data, "site_side_capital", 208);
         line(data, "site_side_outpost", 52);
         line(data, "site_side_colony", 128);
         line(data, "site_side_hamlet", 56);
         line(data, "site_side_insurgent_city", 176);
         line(data, "site_side_insurgent_camp", 64);
         line(data, "site_side_insurgent_village", 64);
         line(data, "site_side_town", 104);
         line(data, "heist_restock_ticks", 36000);
         line(data, "heist_guard_respawn_ticks", 12000);
         line(data, "heist_safe_radius", 64);
         line(data, "heist_drill_ticks", 1800);
         line(data, "heist_job_margin", 48);
         line(data, "planning_safe_radius", 300);
         line(data, "underworld_restock_min", 36000);
         line(data, "underworld_restock_span", 36000);
         line(data, "desert_anger_ticks", 12000);
         line(data, "desert_trade_cooldown", 6000);
         line(data, "desert_peace_ticks", 36000);
         line(data, "desert_raider_bounty", 150);
         line(data, "region_gps_range", 2000);
         line(data, "region_gps_range_perk", 4000);
         line(data, "region_gps_cost", 10);
         line(data, "region_rumor_cost", 25);
      }

      Random rng = new Random(0x5EED1E);
      List<String> statePool = new ArrayList<>(pool);
      statePool.addAll(Arrays.asList("", "unknown", "OSTRAND"));
      try (PrintWriter w = open(ORACLE, "realm_relation_states",
         "a b op has_stored stored has_truce truce_until delta day key baseline war_limit rel_before rel_after "
         + "truce_before truce_after")) {
         for (int row = 0; row < 2500; row++) {
            String a = statePool.get(rng.nextInt(statePool.size()));
            String b = statePool.get(rng.nextInt(statePool.size()));
            boolean hasStored = rng.nextInt(2) == 0;
            int storedInput = rng.nextInt(241) - 120;
            boolean hasTruce = rng.nextInt(3) == 0;
            long day = rng.nextInt(500) - 50;
            long truceUntil = day + rng.nextInt(41) - 20;
            int opIndex = rng.nextInt(3);
            String op = opIndex == 0 ? "set" : opIndex == 1 ? "add" : "query";
            int delta = rng.nextInt(81) - 40;
            relMap.clear();
            truceMap.clear();
            ((Map<String, Long>)finField.get(rel)).clear();
            lastWarField.set(rel, "");
            String key = (String)keyM.invoke(null, a, b);
            if (hasStored) setRelM.invoke(null, rel, a, b, storedInput);
            if (hasTruce) truceMap.put(key, truceUntil);
            int baseline = (Integer)baselineM.invoke(null, a, b);
            int warLimit = (Integer)warLimitM.invoke(null, a, b);
            int before = (Integer)relationM.invoke(null, rel, a, b);
            boolean truceBefore = (Boolean)truceM.invoke(null, rel, a, b, day);
            if (op.equals("set")) setRelM.invoke(null, rel, a, b, delta);
            else if (op.equals("add")) addRelM.invoke(null, rel, a, b, delta);
            int after = (Integer)relationM.invoke(null, rel, a, b);
            boolean truceAfter = (Boolean)truceM.invoke(null, rel, a, b, day);
            line(w, a, b, op, hasStored, storedInput, hasTruce, truceUntil, delta, day, key, baseline,
               warLimit, before, after, truceBefore, truceAfter);
         }
      }

      try (PrintWriter w = open(ORACLE, "realm_war_states",
         "war_a war_b a b at_war war_between enemy_of_a")) {
         Field warAField = field(FactionData.class, "warA");
         Field warBField = field(FactionData.class, "warB");
         java.lang.reflect.Constructor<FactionData> ctor = FactionData.class.getDeclaredConstructor();
         ctor.setAccessible(true);
         FactionData fd = ctor.newInstance();
         Method atWarM = method(FactionData.class, "atWar");
         Method warBetweenM = method(FactionData.class, "warBetween", String.class, String.class);
         Method enemyOfM = method(FactionData.class, "enemyOf", String.class);
         for (int row = 0; row < 1000; row++) {
            String warA = rng.nextInt(4) == 0 ? "" : statePool.get(rng.nextInt(statePool.size()));
            String warB = rng.nextInt(4) == 0 ? "" : statePool.get(rng.nextInt(statePool.size()));
            String a = statePool.get(rng.nextInt(statePool.size()));
            String b = statePool.get(rng.nextInt(statePool.size()));
            warAField.set(fd, warA);
            warBField.set(fd, warB);
            boolean atWar = (Boolean)atWarM.invoke(fd);
            boolean between = (Boolean)warBetweenM.invoke(fd, a, b);
            String enemy = (String)enemyOfM.invoke(fd, a);
            line(w, warA, warB, a, b, atWar, between, enemy);
         }
      }

      long originalDayTime = level.getDayTime();
      try (PrintWriter w = open(ORACLE, "realm_reasons",
         "seq step player nation delta why day count joined")) {
         for (int seq = 0; seq < 12; seq++) {
            reasonsMap.clear();
            UUID uuid = new UUID(0L, 9000L + seq);
            ServerPlayer player = FakePlayerFactory.get(level,
               new GameProfile(uuid, "RealmReason" + seq));
            String nation = statePool.get(rng.nextInt(statePool.size()));
            for (int step = 0; step < 8; step++) {
               int delta = rng.nextInt(71) - 35;
               String why = rng.nextInt(4) == 0 ? "" : "reason " + (char)('a' + rng.nextInt(8));
               int day = rng.nextInt(60);
               setDayTime(level, (long)day * 24000L + 6000L);
               reasonM.invoke(null, player, nation, delta, why);
               List<String> list = reasonsMap.getOrDefault(uuid, Map.of()).getOrDefault(nation, List.of());
               line(w, seq, step, uuid.getLeastSignificantBits(), nation, delta, why, day,
                  list.size(), String.join("|", list));
            }
         }
      } finally {
         setDayTime(level, originalDayTime);
      }

      // Group 3-5, 7 rows.
      FactionData d = FactionData.get(level);
      @SuppressWarnings("unchecked")
      Map<UUID, Object> missionsMap = (Map<UUID, Object>)field(relClass, "missions").get(rel);
      Method addStandingM = method(Factions.class, "addStanding", ServerPlayer.class, String.class, int.class, String.class);
      Method extraStandingOfM = method(Diplo.class, "extraStandingOf", FactionData.class, ServerPlayer.class, String.class);
      Method sanctionedM = method(Diplo.class, "sanctioned", ServerPlayer.class, String.class);
      Method requestM = method(Diplo.class, "request", ServerPlayer.class, String.class, String.class, String.class);
      Method missionsM = method(Diplo.class, "missions", MinecraftServer.class);
      Method statementM = method(Diplo.class, "statement", Nation.class, Nation.class);
      Method worldStepM = method(Diplo.class, "worldStep", MinecraftServer.class);
      Class<?> diplomacyClass = Class.forName("net.indcomplex.factions.Diplomacy");
      Method unitM = method(diplomacyClass, "unit", String.class);
      Method contractsM = method(diplomacyClass, "contracts", ServerPlayer.class, String.class);
      Method smugglerM = method(diplomacyClass, "smuggler", String.class);
      Method smuggleDestM = method(diplomacyClass, "smuggleDest", ServerPlayer.class, String.class);
      Method contractM = method(diplomacyClass, "count", ServerPlayer.class, String.class);
      WorldStepHolder worldStepHelper = new WorldStepHolder();

      try (PrintWriter w = open(ORACLE, "realm_standing_defaults", "id start_standing get_default extra_default")) {
         List<String> checkIds = new ArrayList<>(nationIds);
         checkIds.addAll(Arrays.asList("dust_reckoning", "", "unknown", "OSTRAND"));
         for (int row = 0; row < checkIds.size(); row++) {
            String id = checkIds.get(row);
            ServerPlayer p = new FakePlayer(level, new GameProfile(new UUID(0L, 10000L + row), "RealmDefault" + row));
            d.standing.clear();
            int got = d.getStanding(p.getUUID(), id);
            int extra = (Integer)extraStandingOfM.invoke(null, d, p, id);
            int start = Nation.get(id) == null ? 0 : Nation.get(id).startStanding();
            line(w, id, start, got, extra);
         }
      }

      try (PrintWriter w = open(ORACLE, "realm_standing_states",
         "seed nation has_init init op arg before after extra_before extra_after stored has_stored stored_val")) {
         for (int row = 0; row < 2000; row++) {
            long seed = mixSeed(40000L + row);
            Random sr = new Random(seed);
            d.standing.clear();
            UUID uuid = new UUID(0L, 200000L + row);
            ServerPlayer p = new FakePlayer(level, new GameProfile(uuid, "RealmStandState" + row));
            String nation = statePool.get(sr.nextInt(statePool.size()));
            boolean hasInit = sr.nextInt(2) == 0;
            int init = sr.nextInt(321) - 160;
            if (hasInit) d.setStanding(uuid, nation, init);
            int before = d.getStanding(uuid, nation);
            int extraBefore = nation.equals("dust_reckoning") ? (Integer)extraStandingOfM.invoke(null, d, p, nation) : 0;
            int op = sr.nextInt(3);
            String opName = op == 0 ? "set" : op == 1 ? "add" : "query";
            int arg = sr.nextInt(241) - 120;
            if (op == 0) d.setStanding(uuid, nation, arg);
            else if (op == 1) d.addStanding(uuid, nation, arg);
            int after = d.getStanding(uuid, nation);
            int extraAfter = nation.equals("dust_reckoning") ? (Integer)extraStandingOfM.invoke(null, d, p, nation) : 0;
            Map<String, Integer> pm = d.standing.get(uuid);
            boolean hasStored = pm != null && pm.containsKey(nation);
            int storedVal = hasStored ? pm.get(nation) : 0;
            line(w, seed, nation, hasInit, init, opName, arg, before, after, extraBefore, extraAfter, hasStored, storedVal);
         }
      }

      try (PrintWriter w = open(ORACLE, "realm_standing_calls",
         "seed nation has_init init delta why day before after stored has_stored stored_val reason_count reasons")) {
         for (int row = 0; row < 800; row++) {
            long seed = mixSeed(41000L + row);
            Random sr = new Random(seed);
            d.standing.clear();
            reasonsMap.clear();
            UUID uuid = new UUID(0L, 210000L + row);
            ServerPlayer p = new FakePlayer(level, new GameProfile(uuid, "RealmStandCall" + row));
            String nation = statePool.get(sr.nextInt(statePool.size()));
            boolean hasInit = sr.nextInt(2) == 0;
            int init = sr.nextInt(241) - 120;
            if (hasInit) d.setStanding(uuid, nation, init);
            int delta = sr.nextInt(241) - 120;
            if (sr.nextInt(8) == 0) delta = 0;
            String why = sr.nextInt(4) == 0 ? "" : "why " + (char)('a' + sr.nextInt(8));
            int day = sr.nextInt(60);
            setDayTime(level, (long)day * 24000L + 6000L);
            int before = standingOf(d, uuid, nation);
            addStandingM.invoke(null, p, nation, delta, why);
            int after = standingOf(d, uuid, nation);
            Map<String, Integer> pm = d.standing.get(uuid);
            boolean hasStored = pm != null && pm.containsKey(nation);
            int storedVal = hasStored ? pm.get(nation) : 0;
            List<String> rs = reasonsMap.getOrDefault(uuid, Map.of()).getOrDefault(nation, List.of());
            line(w, seed, nation, hasInit, init, delta, why, day, before, after, hasStored, storedVal, rs.size(), String.join("|", rs));
         }
      }
      reasonsMap.clear();
      d.standing.clear();

      try (PrintWriter w = open(ORACLE, "realm_territory",
         "seed site_count has_town town_x town_z x z nation")) {
         for (int row = 0; row < 2200; row++) {
            long seed = mixSeed(50000L + row);
            Random sr = new Random(seed);
            d.sites.clear();
            int siteCount = 1 + sr.nextInt(8);
            for (int index = 0; index < siteCount; index++) {
               Nation n = Nation.list().get(sr.nextInt(Nation.list().size()));
               boolean cap = sr.nextBoolean();
               int sx = sr.nextInt(801) - 400;
               int sz = sr.nextInt(801) - 400;
               d.sites.add(new FactionData.Site(n.id(), cap, sx, 64, sz, n.name() + " site"));
            }
            boolean hasTown = sr.nextInt(2) == 0;
            int tx = sr.nextInt(801) - 400;
            int tz = sr.nextInt(801) - 400;
            int x = sr.nextInt(1001) - 500;
            int z = sr.nextInt(1001) - 500;
            BlockPos town = hasTown ? new BlockPos(tx, 64, tz) : null;
            String got = d.territoryAt(x, z, town);
            line(w, seed, siteCount, hasTown, tx, tz, x, z, got == null ? "" : got);
         }
      }
      d.sites.clear();

      try (PrintWriter w = open(ORACLE, "realm_sanctioned", "seed nation result")) {
         for (int row = 0; row < 2200; row++) {
            long seed = mixSeed(60000L + row);
            Random sr = new Random(seed);
            relMap.clear();
            d.standing.clear();
            UUID uuid = new UUID(0L, 300000L + row);
            ServerPlayer p = new FakePlayer(level, new GameProfile(uuid, "RealmSanction" + row));
            List<Nation> ns = Nation.list();
            for (int i = 0; i < ns.size(); i++) {
               for (int j = i + 1; j < ns.size(); j++) {
                  if (sr.nextInt(2) == 0) {
                     String key = (String)keyM.invoke(null, ns.get(i).id(), ns.get(j).id());
                     relMap.put(key, sr.nextInt(241) - 120);
                  }
               }
            }
            Map<String, Integer> pm = new HashMap<>();
            d.standing.put(uuid, pm);
            for (Nation n : ns) pm.put(n.id(), sr.nextInt(201) - 100);
            String nation = ns.get(sr.nextInt(ns.size())).id();
            Object got = sanctionedM.invoke(null, p, nation);
            line(w, seed, nation, got == null ? "" : got);
         }
      }
      relMap.clear();
      d.standing.clear();

      try (PrintWriter w = open(ORACLE, "realm_unit", "item unit")) {
         String[] ids = {
            "indcomplex:rpg_launcher", "indcomplex:missile_launcher", "indcomplex:frag_grenade",
            "indcomplex:sniper_rifle", "indcomplex:lmg", "indcomplex:assault_rifle", "indcomplex:rail_rifle",
            "indcomplex:battle_rifle", "indcomplex:carbine", "indcomplex:shotgun", "indcomplex:service_pistol",
            "indcomplex:smg", "indcomplex:heavy_revolver", "indcomplex:pistol_ammo", "indcomplex:rifle_ammo",
            "indcomplex:shotgun_shells", "indcomplex:steel_plate", "indcomplex:steel_ingot",
            "indcomplex:armor_plate", "indcomplex:titanium_plate", "indcomplex:guard_rifle", "indcomplex:gun",
            "indcomplex:rocket", "indcomplex:shell", "indcomplex:launcher", "indcomplex:grenade",
            "indcomplex:missile", "minecraft:iron_ingot", "minecraft:diamond", "minecraft:shears",
            "steel_ingot", "rpg"
         };
         for (String id : ids) line(w, id, unitM.invoke(null, id));
      }

      try (PrintWriter w = open(ORACLE, "realm_diplo_actions",
         "index id label cost min_standing cooldown_min caught how")) {
         Field actsField = field(Diplo.class, "ACTS");
         List<Object> acts = (List<Object>)actsField.get(null);
         int index = 0;
         for (Object act : acts) {
            line(w, index++, callNoArg(act, "id"), callNoArg(act, "label"), callNoArg(act, "cost"),
               callNoArg(act, "minStanding"), callNoArg(act, "cooldownMin"), callNoArg(act, "caught"),
               callNoArg(act, "how"));
         }
      }

      try (PrintWriter w = open(ORACLE, "realm_smuggle", "nation day smuggler dest")) {
         int row = 0;
         for (Nation n : Nation.list()) {
            for (int day = 0; day < 12; day++) {
               setDayTime(level, (long)day * 24000L + 6000L);
               boolean smuggler = (Boolean)smugglerM.invoke(null, n.id());
               String dest = "";
               if (smuggler) {
                  ServerPlayer p = new FakePlayer(level, new GameProfile(new UUID(0L, 310000L + row), "RealmSmug" + row));
                  dest = (String)smuggleDestM.invoke(null, p, n.id());
               }
               line(w, n.id(), day, smuggler, dest);
               row++;
            }
         }
      }

      try (PrintWriter w = open(ORACLE, "realm_contracts",
         "nation day war_tag citizen enemy idx kind item count reward war contract_enemy standing")) {
         Class<?> embClass = Class.forName("net.indcomplex.factions.Embassy$Emb");
         Method embGetM = method(embClass, "get", MinecraftServer.class);
         Method embSecM = method(embClass, "sec", String.class);
         Object emb = embGetM.invoke(null, level.getServer());
         CompoundTag cit = (CompoundTag)embSecM.invoke(emb, "cit");
         int counter = 0;
         for (Nation n : Nation.list()) {
            for (int day = 0; day < 6; day++) {
               for (int scen = 0; scen < 3; scen++) {
                  String enemy = "";
                  if (scen > 0) {
                     if (scen == 1) {
                        enemy = n.rivals().length > 0 ? n.rivals()[0] : (n.id().equals("ostrand") ? "valemont" : "ostrand");
                     } else {
                        enemy = n.id().equals("sunreach") ? "kaldera" : "sunreach";
                     }
                     if (enemy.equals(n.id())) enemy = n.id().equals("ostrand") ? "valemont" : "ostrand";
                  }
                  d.warA = scen == 0 ? "" : n.id();
                  d.warB = scen == 0 ? "" : enemy;
                  d.warEnd = 0;
                  d.nextWarCheck = 0;
                  setDayTime(level, (long)day * 24000L + 6000L);
                  for (int ci = 0; ci < 2; ci++) {
                     boolean citizen = ci == 1;
                     UUID uuid = new UUID(0L, 400000L + counter++);
                     ServerPlayer p = new FakePlayer(level, new GameProfile(uuid, "RealmContract"));
                     String key = uuid.toString();
                     if (citizen) cit.putString(key, n.id()); else cit.remove(key);
                     List<Object> cs = (List<Object>)contractsM.invoke(null, p, n.id());
                     String resolvedEnemy = d.enemyOf(n.id());
                     int idx = 0;
                     for (Object c : cs) {
                        line(w, n.id(), day, scen, citizen, resolvedEnemy, idx++, callNoArg(c, "kind"),
                           callNoArg(c, "item"), callNoArg(c, "count"), callNoArg(c, "reward"), callNoArg(c, "war"),
                           callNoArg(c, "enemy"), callNoArg(c, "standing"));
                     }
                     cit.remove(key);
                  }
               }
            }
         }
         d.warA = "";
         d.warB = "";
      }

      Hooks.Money oldCharge = Hooks.charge;
      Hooks.Deposit oldDeposit = Hooks.deposit;
      Hooks.NewsPoster oldPostNews = Hooks.postNews;
      Hooks.AtWar oldAtWar = Hooks.atWar;
      boolean[] chargeOk = {true};
      List<String> charges = new ArrayList<>();
      List<String> deposits = new ArrayList<>();
      Hooks.charge = (player, amount, reason) -> {
         charges.add(amount + "@" + reason);
         return chargeOk[0];
      };
      Hooks.deposit = (player, amount, reason) -> deposits.add(amount + "@" + reason);
      Hooks.postNews = (l2, kind, headline, pos) -> {};
      Hooks.atWar = (a, b) -> d.warBetween(a, b);

      try (PrintWriter w = open(ORACLE, "realm_requests",
         "row action a b day rng_seed charge_ok cap_b sa sb has_rel rel_val has_truce truce_until fin_a "
         + "war_present war_a war_b war_end war_next charges deposits rel_after truce_after fin_a_after sa_after sb_after "
         + "reason_count_a reason_latest_a mission_present mission_from mission_to mission_peace mission_dl_delta "
         + "war_a_after war_b_after war_end_after war_next_after cooldown_set cooldown_delta")) {
         String[] actions = {"gift", "letter_peace", "letter_threat", "trade", "truce", "finance", "rumour", "falseflag"};
         List<Nation> ns = Nation.list();
         for (int row = 0; row < 700; row++) {
            long seed = mixSeed(70000L + row);
            Random sr = new Random(seed);
            UUID uuid = new UUID(0L, 500000L + row);
            ServerPlayer p = new FakePlayer(level, new GameProfile(uuid, "RealmRequest" + row));
            String action;
            String a;
            String b;
            if (row < 40) {
               action = "gift";
               a = "dust_reckoning";
               b = "";
            } else {
               action = actions[row % actions.length];
               int ia = sr.nextInt(ns.size());
               int ib = sr.nextInt(ns.size() - 1);
               if (ib >= ia) ib++;
               a = ns.get(ia).id();
               b = ns.get(ib).id();
            }
            int day = sr.nextInt(8);
            setDayTime(level, (long)day * 24000L + 6000L);
            long rngSeed = mixSeed(700000L + row);
            ((Random)field(Diplo.class, "RNG").get(null)).setSeed(rngSeed);
            chargeOk[0] = sr.nextInt(5) != 0;
            relMap.clear();
            truceMap.clear();
            finMap.clear();
            reasonsMap.clear();
            missionsMap.clear();
            ((Map<String, Long>)field(Diplo.class, "COOLDOWN").get(null)).clear();
            d.warA = "";
            d.warB = "";
            d.warEnd = 0;
            d.nextWarCheck = 0;
            d.sites.clear();
            d.done.clear();
            d.standing.clear();
            charges.clear();
            deposits.clear();
            int sa = sr.nextInt(201) - 100;
            int sb = sr.nextInt(201) - 100;
            Map<String, Integer> pm = new HashMap<>();
            pm.put(a, sa);
            if (!b.isEmpty()) pm.put(b, sb);
            d.standing.put(uuid, pm);
            boolean capB = sr.nextInt(5) != 0;
            if (capB && !b.isEmpty()) {
               d.sites.add(new FactionData.Site(b, true, 100, 64, 200, b + " capital"));
            }
            boolean hasRel = !b.isEmpty() && sr.nextInt(2) == 0;
            int relVal = sr.nextInt(241) - 120;
            if (hasRel) relMap.put((String)keyM.invoke(null, a, b), relVal);
            boolean hasTruce = !b.isEmpty() && sr.nextInt(3) == 0;
            long truceUntil = day + sr.nextInt(11) - 3;
            if (hasTruce) truceMap.put((String)keyM.invoke(null, a, b), truceUntil);
            int finA = sr.nextInt(4) == 0 ? sr.nextInt(4) : 0;
            if (finA != 0) finMap.put(a, finA);
            boolean warPresent = !b.isEmpty() && sr.nextInt(2) == 0;
            if ((action.equals("truce") || action.equals("finance")) && !b.isEmpty()) warPresent = sr.nextInt(4) != 0;
            long warEnd = day + sr.nextInt(6) - 2;
            long warNext = day + sr.nextInt(5) - 1;
            if (warPresent) {
               d.warA = a;
               d.warB = b;
               d.warEnd = warEnd;
               d.nextWarCheck = warNext;
            }
            if (a.equals("dust_reckoning")) {
               sa = pm.containsKey(a) ? pm.get(a) : -40;
            }
            if (!b.isEmpty() && b.equals("dust_reckoning")) {
               sb = pm.containsKey(b) ? pm.get(b) : -40;
            }
            requestM.invoke(null, p, action, a, b);
            int relAfter = b.isEmpty() ? 0 : (Integer)relationM.invoke(null, rel, a, b);
            long truceAfter = b.isEmpty() ? 0 : truceMap.getOrDefault((String)keyM.invoke(null, a, b), 0L);
            int finAAfter = finMap.getOrDefault(a, 0);
            int saAfter = standingOf(d, uuid, a);
            int sbAfter = b.isEmpty() ? 0 : standingOf(d, uuid, b);
            List<String> rsA = reasonsMap.getOrDefault(uuid, Map.of()).getOrDefault(a, List.of());
            Object mission = missionsMap.get(uuid);
            boolean missionPresent = mission != null;
            String missionFrom = missionPresent ? (String)callNoArg(mission, "from") : "";
            String missionTo = missionPresent ? (String)callNoArg(mission, "to") : "";
            boolean missionPeace = missionPresent && (Boolean)callNoArg(mission, "peace");
            long missionDl = missionPresent ? (Long)callNoArg(mission, "deadline") - level.getGameTime() : 0;
            Long cd = ((Map<String, Long>)field(Diplo.class, "COOLDOWN").get(null)).get(uuid + ":" + action);
            line(w, row, action, a, b, day, rngSeed, chargeOk[0], capB, sa, sb, hasRel, relVal, hasTruce,
               truceUntil, finA, warPresent, warPresent ? a : "", warPresent ? b : "", warPresent ? warEnd : 0,
               warPresent ? warNext : 0, String.join("|", charges), String.join("|", deposits), relAfter,
               truceAfter, finAAfter, saAfter, sbAfter, rsA.size(), rsA.isEmpty() ? "" : rsA.get(0),
               missionPresent, missionFrom, missionTo, missionPeace, missionDl, d.warA, d.warB, d.warEnd,
               d.nextWarCheck, cd != null, cd == null ? 0 : cd - level.getServer().getTickCount());
         }
      }

      Class<?> missionClass = Class.forName("net.indcomplex.factions.Diplo$Mission");
      java.lang.reflect.Constructor<?> missionCtor = missionClass.getDeclaredConstructor(
         String.class, String.class, boolean.class, long.class);
      missionCtor.setAccessible(true);
      try (PrintWriter w = open(ORACLE, "realm_mission",
         "seed a b peace dx dz deadline_delta cap has_rel rel_val sa sb charge_ok deposits charges rel_after "
         + "sa_after sb_after reason_count_a reason_latest_a reason_count_b reason_latest_b mission_present")) {
         List<Nation> ns = Nation.list();
         for (int row = 0; row < 300; row++) {
            int seed = 80000 + row;
            Random sr = new Random(seed);
            int ia = sr.nextInt(ns.size());
            int ib = sr.nextInt(ns.size() - 1);
            if (ib >= ia) ib++;
            String a = ns.get(ia).id();
            String b = ns.get(ib).id();
            boolean peace = sr.nextBoolean();
            int capX = sr.nextInt(601) - 300;
            int capZ = sr.nextInt(601) - 300;
            int dx = sr.nextInt(111) - 55;
            int dz = sr.nextInt(111) - 55;
            boolean cap = sr.nextInt(6) != 0;
            long deadlineDelta = sr.nextInt(10) == 0 ? -(1 + sr.nextInt(500)) : sr.nextInt(2000);
            boolean hasRel = sr.nextInt(2) == 0;
            int relVal = sr.nextInt(241) - 120;
            int sa = sr.nextInt(201) - 100;
            int sb = sr.nextInt(201) - 100;
            boolean chargeOkay = sr.nextInt(5) != 0;
            UUID uuid = new UUID(0L, 600000L + row);
            ServerPlayer p = new FakePlayer(level, new GameProfile(uuid, "RealmMission" + row));
            relMap.clear();
            truceMap.clear();
            finMap.clear();
            reasonsMap.clear();
            missionsMap.clear();
            d.sites.clear();
            d.standing.clear();
            charges.clear();
            deposits.clear();
            chargeOk[0] = chargeOkay;
            if (cap) d.sites.add(new FactionData.Site(b, true, capX, 64, capZ, b + " capital"));
            if (hasRel) relMap.put((String)keyM.invoke(null, a, b), relVal);
            Map<String, Integer> pm = new HashMap<>();
            pm.put(a, sa);
            pm.put(b, sb);
            d.standing.put(uuid, pm);
            long gt = level.getGameTime();
            p.moveTo(capX + dx + 0.5, 64.0, capZ + dz + 0.5, 0.0F, 0.0F);
            missionsMap.put(uuid, missionCtor.newInstance(a, b, peace, gt + deadlineDelta));
            missionsM.invoke(null, level.getServer());
            List<String> rsA = reasonsMap.getOrDefault(uuid, Map.of()).getOrDefault(a, List.of());
            List<String> rsB = reasonsMap.getOrDefault(uuid, Map.of()).getOrDefault(b, List.of());
            line(w, seed, a, b, peace, dx, dz, deadlineDelta, cap, hasRel, relVal, sa, sb, chargeOkay,
               String.join("|", deposits), String.join("|", charges), (Integer)relationM.invoke(null, rel, a, b),
               standingOf(d, uuid, a), standingOf(d, uuid, b), rsA.size(), rsA.isEmpty() ? "" : rsA.get(0),
               rsB.size(), rsB.isEmpty() ? "" : rsB.get(0), missionsMap.containsKey(uuid));
         }
      }
      missionsMap.clear();
      reasonsMap.clear();
      relMap.clear();
      truceMap.clear();
      finMap.clear();
      d.sites.clear();
      d.standing.clear();

      try (PrintWriter w = open(ORACLE, "realm_statements", "a b foreign statement")) {
         for (Nation a : Nation.list()) {
            for (Nation b : Nation.list()) {
               if (a.id().equals(b.id())) continue;
               Policy po = (Policy)polM.invoke(null, a.id());
               line(w, a.id(), b.id(), po.foreign(), statementM.invoke(null, a, b));
            }
         }
      }

      List<String> wsIds = new ArrayList<>();
      for (Nation n : Nation.list()) wsIds.add(n.id());
      wsIds.add("dust_reckoning");
      Field lastWarFieldSet = field(relClass, "lastWar");
      Field lastDataField = field(Factions.class, "lastData");
      Field diagWarField = field(Diplo.class, "GUNSTRIKE");
      try (PrintWriter w = open(ORACLE, "realm_worldstep", "seed day hash");
           PrintWriter wf = open(ORACLE, "realm_worldstep_full",
              "seed day last_war war_a war_b war_end war_next rel truce fin")) {
         for (int run = 0; run < 50; run++) {
            long seed = mixSeed(900000L + run * 7919L);
            String seedHex = hex64(seed);
            d.standing.clear();
            d.sites.clear();
            d.done.clear();
            d.warA = "";
            d.warB = "";
            d.warEnd = 0;
            d.nextWarCheck = 0;
            relMap.clear();
            truceMap.clear();
            finMap.clear();
            reasonsMap.clear();
            missionsMap.clear();
            lastWarFieldSet.set(rel, "");
            lastDataField.set(null, d);
            ((Random)field(Diplo.class, "RNG").get(null)).setSeed(seed);
            ((Random)field(Factions.class, "RNG").get(null)).setSeed(seed);
            for (int day = 0; day < 400; day++) {
               setDayTime(level, (long)day * 24000L + 6000L);
               worldStepM.invoke(null, level.getServer());
               StringBuilder relStr = new StringBuilder();
               StringBuilder truceStr = new StringBuilder();
               StringBuilder finStr = new StringBuilder();
               StringBuilder relVals = new StringBuilder();
               StringBuilder truceVals = new StringBuilder();
               StringBuilder finVals = new StringBuilder();
               for (int i = 0; i < wsIds.size(); i++) {
                  if (i > 0) {
                     finStr.append(',');
                     finVals.append(',');
                  }
                  finStr.append(wsIds.get(i)).append('=').append(finMap.getOrDefault(wsIds.get(i), 0));
                  finVals.append(finMap.getOrDefault(wsIds.get(i), 0));
                  for (int j = i + 1; j < wsIds.size(); j++) {
                     String key = (String)keyM.invoke(null, wsIds.get(i), wsIds.get(j));
                     Object relValue = relationM.invoke(null, rel, wsIds.get(i), wsIds.get(j));
                     long truceValue = truceMap.getOrDefault(key, 0L);
                     if (relStr.length() > 0) {
                        relStr.append(',');
                        relVals.append(',');
                        truceStr.append(',');
                        truceVals.append(',');
                     }
                     relStr.append(key).append('=').append(relValue);
                     relVals.append(relValue);
                     truceStr.append(key).append('=').append(truceValue);
                     truceVals.append(truceValue);
                  }
               }
               String lastWar = (String)lastWarFieldSet.get(rel);
               String warA = d.warA == null ? "" : d.warA;
               String warB = d.warB == null ? "" : d.warB;
               String canonical = worldStateText(lastWar, warA, warB, d.warEnd, d.nextWarCheck,
                  relStr.toString(), truceStr.toString(), finStr.toString());
               line(w, seedHex, day, hex64(fnv1a64(canonical)));
               if (day % 50 == 0) {
                  line(wf, seedHex, day, lastWar, warA, warB, d.warEnd, d.nextWarCheck,
                     relVals.toString(), truceVals.toString(), finVals.toString());
               }
            }
         }
      }

      // Group 6: embassy, citizenship and supply agreements.
      Class<?> embassyClass = Class.forName("net.indcomplex.factions.Embassy");
      Method embassyActM = method(embassyClass, "act", ServerPlayer.class, String.class, String.class, int.class);
      Method embassyCitizenM = method(embassyClass, "citizenOf", ServerPlayer.class);
      Method embassyPriceM = method(embassyClass, "price", String.class);
      Method embassyPerksM = method(embassyClass, "perks", String.class);
      Method embassyUsedM = method(embassyClass, "used", ServerPlayer.class, String.class, String.class);
      Method embassySyncM = method(embassyClass, "sync", ServerPlayer.class);
      Class<?> embClass2 = Class.forName("net.indcomplex.factions.Embassy$Emb");
      Method embGet2 = method(embClass2, "get", MinecraftServer.class);
      Field embR2 = field(embClass2, "r");
      Method embSec2 = method(embClass2, "sec", String.class);
      Object emb2 = embGet2.invoke(null, level.getServer());
      Class<?> pricesClass = Class.forName("net.indcomplex.economy.Prices");
      Method pricesBaseM = method(pricesClass, "base", String.class);
      Class<?> crateClass = Class.forName("net.indcomplex.factions.CrateItem");
      Method crateTagM = method(crateClass, "tag", ItemStack.class);
      Map<String, Long> provokedMap = (Map<String, Long>)field(Factions.class, "PROVOKED").get(null);
      Hooks.Wanted oldWanted = Hooks.isWanted;
      boolean[] wantedFlag = {false};
      Hooks.isWanted = player -> wantedFlag[0];

      try (PrintWriter w = open(REALM, "citizenship_prices", "id price")) {
         try (PrintWriter proof = open(ORACLE, "realm_citizenship_prices", "id price")) {
            for (Nation n : Nation.list()) {
               Object price = embassyPriceM.invoke(null, n.id());
               line(w, n.id(), price);
               line(proof, n.id(), price);
            }
            line(w, "", embassyPriceM.invoke(null, ""));
            line(proof, "", embassyPriceM.invoke(null, ""));
         }
      }
      try (PrintWriter w = open(REALM, "embassy_perks", "nation line_index line")) {
         try (PrintWriter proof = open(ORACLE, "realm_embassy_perks", "nation line_index line")) {
            List<String> perkNations = new ArrayList<>();
            for (Nation n : Nation.list()) perkNations.add(n.id());
            perkNations.add("dust_reckoning");
            perkNations.add("");
            for (String id : perkNations) {
               List<String> perks = (List<String>)embassyPerksM.invoke(null, id);
               for (int index = 0; index < perks.size(); index++) {
                  line(w, id, index, perks.get(index));
                  line(proof, id, index, perks.get(index));
               }
            }
         }
      }

      try (PrintWriter w = open(ORACLE, "realm_embassy_cit",
         "row action nation day old_citizen wanted provoked charge_ok standing_nation price charges deposits "
         + "message citizen_after standings reason_count reason_latest")) {
         for (int row = 0; row < 140; row++) {
            long seed = mixSeed(120000L + row);
            Random sr = new Random(seed);
            boolean renounce = row % 4 == 3;
            String action = renounce ? "cit_renounce" : "cit_buy";
            List<Nation> ns = Nation.list();
            String nation = ns.get(sr.nextInt(ns.size())).id();
            int day = sr.nextInt(30);
            int dayTime = day * 24000 + sr.nextInt(24000);
            setDayTime(level, dayTime);
            embR2.set(emb2, new CompoundTag());
            UUID uuid = new UUID(0L, 700000L + row);
            ServerPlayer p = new FakePlayer(level, new GameProfile(uuid, "RealmEmbCit" + row));
            String oldCit = "";
            if (sr.nextInt(4) == 0) {
               String other = ns.get(sr.nextInt(ns.size())).id();
               if (!other.equals(nation)) oldCit = other;
            }
            if (renounce && sr.nextInt(3) == 0 && oldCit.isEmpty()) oldCit = nation;
            if (renounce && sr.nextInt(4) == 0) oldCit = "";
            if (!oldCit.isEmpty()) {
               CompoundTag cit = (CompoundTag)embSec2.invoke(emb2, "cit");
               cit.putString(uuid.toString(), oldCit);
            }
            d.standing.clear();
            int standing = sr.nextInt(111) - 10;
            d.setStanding(uuid, nation, standing);
            boolean wanted = sr.nextInt(5) == 0;
            boolean provoked = sr.nextInt(5) == 0;
            wantedFlag[0] = wanted;
            provokedMap.clear();
            long nowTick = level.getServer().getTickCount();
            if (provoked) provokedMap.put(uuid + ":" + nation, nowTick + 100000L);
            chargeOk[0] = sr.nextInt(5) != 0;
            charges.clear();
            deposits.clear();
            String msg = (String)embassyActM.invoke(null, p, nation, action, 0);
            String citizenAfter = (String)embassyCitizenM.invoke(null, p);
            List<String> reasons = reasonsMap.getOrDefault(uuid, Map.of()).getOrDefault(nation, List.of());
            line(w, row, action, nation, day, oldCit, wanted, provoked, chargeOk[0], standing,
               embassyPriceM.invoke(null, nation), String.join("|", charges), String.join("|", deposits),
               msg == null ? "" : msg, citizenAfter, standingsString(d, uuid), reasons.size(),
               reasons.isEmpty() ? "" : reasons.get(0));
         }
      }

      List<String> nameItems = new ArrayList<>();
      String[] nameSources = {
         "indcomplex:steel_ingot", "minecraft:coal", "minecraft:iron_ingot", "indcomplex:aluminum_ingot",
         "minecraft:copper_ingot", "minecraft:glass", "indcomplex:steel_plate", "minecraft:deepslate",
         "minecraft:gold_ingot", "minecraft:spruce_planks", "minecraft:mangrove_planks", "minecraft:kelp",
         "minecraft:terracotta", "indcomplex:titanium_ingot", "minecraft:blackstone", "minecraft:sandstone",
         "minecraft:honey_bottle", "indcomplex:steel_ingot", "indcomplex:steel_plate",
         "indcomplex:aluminum_ingot", "indcomplex:titanium_ingot", "indcomplex:nickel_ingot",
         "indcomplex:service_pistol", "indcomplex:carbine", "indcomplex:battle_rifle", "indcomplex:shotgun",
         "indcomplex:rail_rifle", "indcomplex:rpg_launcher", "indcomplex:frag_grenade", "indcomplex:smg",
         "indcomplex:assault_rifle", "indcomplex:sniper_rifle", "indcomplex:lmg", "indcomplex:pistol_ammo",
         "indcomplex:rifle_ammo", "indcomplex:shotgun_shells", "minecraft:oak_log", "minecraft:bamboo",
         "indcomplex:nickel_ingot"
      };
      for (String id : nameSources) {
         if (!nameItems.contains(id)) nameItems.add(id);
      }
      try (PrintWriter w = open(REALM, "item_names", "id name")) {
         try (PrintWriter proof = open(ORACLE, "realm_item_names", "id name")) {
            for (String id : nameItems) {
               String label = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id))).getHoverName().getString();
               line(w, id, label);
               line(proof, id, label);
            }
         }
      }

      try (PrintWriter w = open(ORACLE, "realm_embassy_env",
         "row action nation day day_time game_time standing provoked used_env used_deal used_part used_fav "
         + "have held item base_price charges deposits message standings reason_count reason_latest "
         + "used_env_after used_bucket_after have_after crate_dest crate_reward crate_deadline_delta price_cap")) {
         String[] partItems = {"indcomplex:steel_ingot", "indcomplex:steel_plate", "indcomplex:aluminum_ingot",
            "indcomplex:titanium_ingot", "indcomplex:nickel_ingot"};
         List<Nation> ns = Nation.list();
         for (int row = 0; row < 180; row++) {
            long seed = mixSeed(130000L + row);
            Random sr = new Random(seed);
            String action = row % 3 == 0 ? "env_deal" : row % 3 == 1 ? "env_part" : "env_favour";
            String nation = ns.get(sr.nextInt(ns.size())).id();
            int day = sr.nextInt(12);
            int tod = sr.nextInt(24000);
            setDayTime(level, (long)day * 24000L + tod);
            long gameTime = level.getGameTime();
            embR2.set(emb2, new CompoundTag());
            UUID uuid = new UUID(0L, 710000L + row);
            ServerPlayer p = new FakePlayer(level, new GameProfile(uuid, "RealmEmbEnv" + row));
            p.getInventory().clearContent();
            d.sites.clear();
            for (int siteIndex = 0; siteIndex < ns.size(); siteIndex++) {
               Nation siteNation = ns.get(siteIndex);
               d.sites.add(new FactionData.Site(siteNation.id(), true, 100 + siteIndex * 300, 64,
                  200 + siteIndex * 300, siteNation.name() + " capital"));
            }
            d.standing.clear();
            int standing = sr.nextInt(141) - 70;
            d.setStanding(uuid, nation, standing);
            boolean provoked = sr.nextInt(5) == 0;
            provokedMap.clear();
            if (provoked) provokedMap.put(uuid + ":" + nation, level.getServer().getTickCount() + 100000L);
            int usedEnv = sr.nextInt(11);
            int usedDeal = sr.nextInt(2);
            int usedPart = sr.nextInt(5);
            int usedFav = sr.nextInt(2);
            CompoundTag lim = (CompoundTag)embSec2.invoke(emb2, "lim");
            lim.putLongArray(uuid + "|" + nation + "|env", new long[]{day, usedEnv});
            lim.putLongArray(uuid + "|" + nation + "|deal", new long[]{day, usedDeal});
            lim.putLongArray(uuid + "|" + nation + "|part", new long[]{day, usedPart});
            lim.putLongArray(uuid + "|" + nation + "|fav", new long[]{day, usedFav});
            charges.clear();
            deposits.clear();
            String item = "";
            long basePrice = 0;
            double priceCap = 0;
            int have = 0;
            int held = 0;
            if (action.equals("env_deal")) {
               List<Object> cs = (List<Object>)contractsM.invoke(null, p, nation);
               Object supply = cs.get(0);
               item = (String)callNoArg(supply, "item");
               int need = (Integer)callNoArg(supply, "count");
               have = sr.nextInt(need + 5);
               if (have > 0) p.getInventory().add(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(item)), have));
            } else if (action.equals("env_part")) {
               item = partItems[sr.nextInt(partItems.length)];
               ItemStack one = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(item)));
               basePrice = net.indcomplex.economy.PriceRules.value(one);
               double limit = net.indcomplex.economy.PriceRules.cap(one, net.indcomplex.economy.Bank.day(level.getServer()));
               priceCap = limit == Double.MAX_VALUE ? -1 : limit;
               held = sr.nextInt(21);
               if (held > 0) {
                  p.setItemInHand(InteractionHand.MAIN_HAND,
                     new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(item)), held));
               }
            } else {
               held = sr.nextInt(2);
            }
            String msg = (String)embassyActM.invoke(null, p, nation, action, 0);
            List<String> reasons = reasonsMap.getOrDefault(uuid, Map.of()).getOrDefault(nation, List.of());
            int haveAfter = action.equals("env_part") ? p.getMainHandItem().getCount() : 0;
            if (action.equals("env_deal")) haveAfter = (Integer)contractM.invoke(null, p, item);
            String bucket = action.equals("env_deal") ? "deal" : action.equals("env_part") ? "part" : "fav";
            String crateDest = "";
            int crateReward = 0;
            long crateDeadline = 0;
            if (action.equals("env_favour")) {
               ItemStack crate = null;
               try { crate = (ItemStack)method(crateClass, "carrying", ServerPlayer.class).invoke(null, p); }
               catch (Throwable ignored) {}
               if (crate != null && !crate.isEmpty()) {
                  CompoundTag tag = (CompoundTag)crateTagM.invoke(null, crate);
                  crateDest = tag.getString("dest");
                  crateReward = tag.getInt("reward");
                  crateDeadline = tag.getLong("deadline") - gameTime;
               }
            }
            line(w, row, action, nation, day, tod, gameTime, standing, provoked, usedEnv, usedDeal, usedPart,
               usedFav, have, held, item, basePrice, String.join("|", charges), String.join("|", deposits),
               msg == null ? "" : msg, standingsString(d, uuid), reasons.size(),
               reasons.isEmpty() ? "" : reasons.get(0), embassyUsedM.invoke(null, p, nation, "env"),
               embassyUsedM.invoke(null, p, nation, bucket), haveAfter, crateDest, crateReward, crateDeadline,
               Double.toString(priceCap));
         }
      }

      try (PrintWriter w = open(ORACLE, "realm_embassy_agr",
         "row action nation day day_time game_time standing_in provoked used_env have in_item in_per in_days "
         + "in_start in_done in_cur in_miss in_cred charges deposits message standings reason_count reason_latest "
         + "agr_present out_item out_per out_days out_start out_done out_cur out_miss out_cred used_env_after have_after shop_price")) {
         List<Nation> ns = Nation.list();
         for (int row = 0; row < 180; row++) {
            long seed = mixSeed(140000L + row);
            Random sr = new Random(seed);
            String action = row % 3 == 0 ? "agr_start" : row % 6 == 1 ? "sync" : row % 6 == 2 ? "agr_cancel" : "agr_deliver";
            String nation = ns.get(sr.nextInt(ns.size())).id();
            int day = sr.nextInt(24);
            int tod = sr.nextInt(24000);
            setDayTime(level, (long)day * 24000L + tod);
            long gameTime = level.getGameTime();
            embR2.set(emb2, new CompoundTag());
            UUID uuid = new UUID(0L, 720000L + row);
            ServerPlayer p = new FakePlayer(level, new GameProfile(uuid, "RealmEmbAgr" + row));
            p.getInventory().clearContent();
            d.standing.clear();
            int standingIn = sr.nextInt(181) - 100;
            d.setStanding(uuid, nation, standingIn);
            boolean provoked = sr.nextInt(5) == 0;
            provokedMap.clear();
            if (provoked) provokedMap.put(uuid + ":" + nation, level.getServer().getTickCount() + 100000L);
            int usedEnv = sr.nextInt(11);
            CompoundTag lim = (CompoundTag)embSec2.invoke(emb2, "lim");
            lim.putLongArray(uuid + "|" + nation + "|env", new long[]{day, usedEnv});
            String inItem = "";
            int inPer = 0;
            int inDays = 0;
            long inStart = 0;
            int inDone = 0;
            int inCur = 0;
            int inMiss = 0;
            boolean inCred = false;
            int have = 0;
            if (!action.equals("agr_start")) {
               String created = (String)embassyActM.invoke(null, p, nation, "agr_start", 0);
               CompoundTag agrRoot = (CompoundTag)embSec2.invoke(emb2, "agr");
               String key = uuid + "|" + nation;
               if (agrRoot.contains(key)) {
                  CompoundTag a = agrRoot.getCompound(key);
                  inItem = a.getString("item");
                  inPer = a.getInt("per");
                  inDays = a.getInt("days");
                  inStart = (long)sr.nextInt(Math.max(1, day + 1)) - 1 + (sr.nextInt(3) == 0 ? day - 1 : 0);
                  inDone = sr.nextInt(5);
                  inCur = sr.nextInt(Math.max(1, inPer + 1));
                  inMiss = sr.nextInt(2);
                  if (sr.nextInt(4) == 0 && inMiss < 2) inMiss++;
                  inCred = sr.nextInt(3) == 0;
                  a.putInt("days", 5);
                  a.putLong("start", inStart);
                  a.putInt("done", inDone);
                  a.putInt("cur", inCur);
                  a.putInt("miss", inMiss);
                  a.putBoolean("cred", inCred);
                  if (action.equals("agr_deliver")) {
                     have = sr.nextInt(inPer + 5);
                     if (have > 0) p.getInventory().add(new ItemStack(
                        BuiltInRegistries.ITEM.get(ResourceLocation.parse(inItem)), have));
                  }
               }
            }
            charges.clear();
            deposits.clear();
            String msg = "";
            if (action.equals("sync")) embassySyncM.invoke(null, p);
            else msg = (String)embassyActM.invoke(null, p, nation, action, 0);
            CompoundTag agrRoot = (CompoundTag)embSec2.invoke(emb2, "agr");
            String key = uuid + "|" + nation;
            boolean present = agrRoot.contains(key);
            String outItem = "";
            int outPer = 0;
            int outDays = 0;
            long outStart = 0;
            int outDone = 0;
            int outCur = 0;
            int outMiss = 0;
            boolean outCred = false;
            if (present) {
               CompoundTag a = agrRoot.getCompound(key);
               outItem = a.getString("item");
               outPer = a.getInt("per");
               outDays = a.getInt("days");
               outStart = a.getLong("start");
               outDone = a.getInt("done");
               outCur = a.getInt("cur");
               outMiss = a.getInt("miss");
               outCred = a.getBoolean("cred");
            }
            List<String> reasons = reasonsMap.getOrDefault(uuid, Map.of()).getOrDefault(nation, List.of());
            int haveAfter = inItem.isEmpty() ? 0 : (Integer)contractM.invoke(null, p, inItem);
            line(w, row, action, nation, day, tod, gameTime, standingIn, provoked, usedEnv, have, inItem,
               inPer, inDays, inStart, inDone, inCur, inMiss, inCred, String.join("|", charges),
               String.join("|", deposits), msg == null ? "" : msg, standingsString(d, uuid), reasons.size(),
               reasons.isEmpty() ? "" : reasons.get(0), present, outItem, outPer, outDays, outStart,
               outDone, outCur, outMiss, outCred, embassyUsedM.invoke(null, p, nation, "env"), haveAfter,
               inItem.isEmpty() ? 0 : net.indcomplex.economy.PriceRules.cheapest(inItem,
                  net.indcomplex.economy.Bank.day(level.getServer())));
         }
      }
      Hooks.isWanted = oldWanted;
      provokedMap.clear();

      // Group 9: faction shop keywords, nation buys, desert market tables and factors.
      String[][] shopSell = (String[][])field(Factions.class, "SHOP_SELL").get(null);
      String[][] shopBuy = (String[][])field(Factions.class, "SHOP_BUY").get(null);
      try (PrintWriter w = open(REALM, "shop_keywords", "side shop keywords");
           PrintWriter proof = open(ORACLE, "realm_shop_keywords", "side shop keywords")) {
         for (int i = 0; i < shopSell.length; i++) {
            line(w, "sell", shopSell[i][0], shopSell[i][1]);
            line(proof, "sell", shopSell[i][0], shopSell[i][1]);
         }
         for (int i = 0; i < shopBuy.length; i++) {
            line(w, "buy", shopBuy[i][0], shopBuy[i][1]);
            line(proof, "buy", shopBuy[i][0], shopBuy[i][1]);
         }
      }
      try (PrintWriter w = open(REALM, "nation_buys", "item factor");
           PrintWriter proof = open(ORACLE, "realm_nation_buys", "item factor")) {
         List<String> nbKeys = new ArrayList<>(Hooks.nationBuys.keySet());
         java.util.Collections.sort(nbKeys);
         for (String key : nbKeys) {
            lineExact(w, key, Hooks.nationBuys.get(key));
            lineExact(proof, key, Hooks.nationBuys.get(key));
         }
      }
      Class<?> desertMarketClass = Class.forName("net.indcomplex.desert.Market");
      Field dmServerField = field(desertMarketClass, "server");
      dmServerField.set(null, level.getServer());
      Map<String, Map<String, Integer>> desertStock =
         (Map<String, Map<String, Integer>>)field(desertMarketClass, "STOCK").get(null);
      Set<String> desertStolenSet = (Set<String>)field(desertMarketClass, "STOLEN").get(null);
      List<String> desertStolen = new ArrayList<>(desertStolenSet);
      java.util.Collections.sort(desertStolen);
      String[] desertFolk = (String[])field(desertMarketClass, "FOLK").get(null);
      try (PrintWriter w = open(REALM, "desert_folk", "index line");
           PrintWriter proof = open(ORACLE, "realm_desert_folk", "index line")) {
         for (int i = 0; i < desertFolk.length; i++) {
            line(w, i, desertFolk[i]);
            line(proof, i, desertFolk[i]);
         }
      }
      Method sellFactorM = method(Factions.class, "sellFactor", String.class, String.class, long.class);
      Method buyFactorM = method(Factions.class, "buyFactor", String.class, String.class, long.class);
      Method shopFactorM = method(Factions.class, "shopFactor", String.class, String.class, String.class,
         long.class, boolean.class);
      List<String> factorItems = new ArrayList<>();
      factorItems.addAll(new ArrayList<>(Hooks.nationBuys.keySet()));
      String[] extraFactorItems = {
         "indcomplex:steel_ingot", "minecraft:iron_ingot", "minecraft:coal", "minecraft:brick",
         "minecraft:concrete", "indcomplex:carbine", "indcomplex:battle_rifle", "indcomplex:rifle_ammo",
         "indcomplex:aluminum_ingot", "minecraft:quartz", "minecraft:glass", "minecraft:prismarine_shard",
         "indcomplex:service_pistol", "minecraft:copper_ingot", "minecraft:oak_boat", "indcomplex:shotgun",
         "indcomplex:smg", "minecraft:gold_ingot", "minecraft:terracotta", "indcomplex:steel_plate",
         "minecraft:deepslate", "minecraft:dark_oak_log", "indcomplex:cannon", "minecraft:spruce_planks",
         "minecraft:jungle_planks", "minecraft:rope", "minecraft:mangrove_planks", "minecraft:mud",
         "minecraft:cod", "minecraft:kelp", "minecraft:oak_log", "minecraft:bamboo", "indcomplex:titanium_ingot",
         "indcomplex:nickel_ingot", "minecraft:emerald", "minecraft:vine", "minecraft:moss_block",
         "indcomplex:rocket", "indcomplex:satellite", "indcomplex:jet", "indcomplex:aircraft_wing",
         "indcomplex:engine", "minecraft:bread", "minecraft:wheat", "minecraft:honey_bottle",
         "minecraft:melon_slice", "minecraft:apple", "minecraft:carrot", "minecraft:cooked_beef",
         "minecraft:baked_potato", "minecraft:raw_iron", "minecraft:iron_ore", "minecraft:diamond",
         "minecraft:redstone", "minecraft:lapis_lazuli", "indcomplex:scrap", "indcomplex:steel_nugget",
         "indcomplex:motor", "indcomplex:bearing", "indcomplex:spindle", "indcomplex:tool_head",
         "minecraft:pickaxe", "minecraft:shovel", "minecraft:lantern", "minecraft:rail",
         "indcomplex:crate", "indcomplex:cargo", "minecraft:tnt", "minecraft:wheat_seeds", "minecraft:egg",
         "minecraft:milk_bucket", "minecraft:pumpkin", "indcomplex:raw_iron", "indcomplex:iron_ore",
         "indcomplex:steel", "indcomplex:aluminum", "indcomplex:titanium", "indcomplex:inconel",
         "minecraft:netherite_ingot", "minecraft:emerald_block"
      };
      for (String id : extraFactorItems) if (!factorItems.contains(id)) factorItems.add(id);
      List<String> shopNames = new ArrayList<>();
      for (int i = 0; i < shopSell.length; i++) shopNames.add(shopSell[i][0]);
      List<String> allNations = new ArrayList<>();
      for (Nation n : Nation.list()) allNations.add(n.id());
      allNations.add("dust_reckoning");
      Random fr = new Random(160000);
      d.sites.clear();
      try (PrintWriter w = open(ORACLE, "realm_factors",
         "kind nation shop sell day war_a war_b item value")) {
         for (int row = 0; row < 600; row++) {
            int kind = row % 3;
            String nation = allNations.get(fr.nextInt(allNations.size()));
            String item = factorItems.get(fr.nextInt(factorItems.size()));
            long day = fr.nextInt(40);
            int warPick = fr.nextInt(5) == 0 ? 1 + fr.nextInt(2) : 0;
            String warA = "";
            String warB = "";
            if (warPick > 0) {
               String first = allNations.get(fr.nextInt(Nation.list().size()));
               String second = Nation.list().get(fr.nextInt(Nation.list().size())).id();
               if (second.equals(first)) second = first.equals("ostrand") ? "valemont" : "ostrand";
               warA = first;
               warB = second;
            }
            d.warA = warA;
            d.warB = warB;
            if (kind == 0) {
               Object value = sellFactorM.invoke(null, nation, item, day);
               lineExact(w, "sell", nation, "", false, day, warA, warB, item, value);
            } else if (kind == 1) {
               Object value = buyFactorM.invoke(null, nation, item, day);
               lineExact(w, "buy", nation, "", false, day, warA, warB, item, value);
            } else {
               String shop = shopNames.get(fr.nextInt(shopNames.size()));
               boolean sell = fr.nextInt(2) == 0;
               Object value = shopFactorM.invoke(null, nation, shop, item, day, sell);
               lineExact(w, "shop", nation, shop, sell, day, warA, warB, item, value);
            }
         }
      }
      d.warA = "";
      d.warB = "";
      Method shopsFactorM = method(Class.forName("net.indcomplex.core.Shops$Factor"), "of", String.class, long.class);
      Map<String, Object> sellers = (Map<String, Object>)field(Class.forName("net.indcomplex.core.Shops"), "SELLERS").get(null);
      Map<String, Object> buyers = (Map<String, Object>)field(Class.forName("net.indcomplex.core.Shops"), "BUYERS").get(null);
      Class<?> desertDataClass = Class.forName("net.indcomplex.desert.DesertData");
      Method desertDataGetM = method(desertDataClass, "get", MinecraftServer.class);
      Object desertData = desertDataGetM.invoke(null, level.getServer());
      Field soldDayField = field(desertDataClass, "soldDay");
      Field soldField = field(desertDataClass, "sold");
      Map<String, Integer> soldMap = (Map<String, Integer>)soldField.get(desertData);
      try (PrintWriter w = open(ORACLE, "realm_desert_factors",
         "kind company item day sold_day sold_count value")) {
         List<String> companies = new ArrayList<>(desertStock.keySet());
         for (int row = 0; row < 400; row++) {
            int kind = row % 2;
            long day = fr.nextInt(30);
            if (kind == 0) {
               String company = companies.get(fr.nextInt(companies.size()));
               Map<String, Integer> items = desertStock.get(company);
               List<String> itemList = new ArrayList<>(items.keySet());
               String item = fr.nextInt(4) == 0
                  ? factorItems.get(fr.nextInt(factorItems.size()))
                  : itemList.get(fr.nextInt(itemList.size()));
               long soldDay = fr.nextInt(3) == 0 ? day - 1 - fr.nextInt(5) : day;
               int cap = items.getOrDefault(item, 1);
               int soldCount = fr.nextInt(cap + 3);
               soldDayField.setLong(desertData, soldDay);
               soldMap.clear();
               soldMap.put(company + "|" + item, soldCount);
               Object factor = sellers.get(company);
               if (factor == null) continue;
               Object value = shopsFactorM.invoke(factor, item, day);
               lineExact(w, "seller", company, item, day, soldDay, soldCount, value);
            } else {
               String company = fr.nextInt(2) == 0 ? "dust_fence" : "dust_arms";
               String item = factorItems.get(fr.nextInt(factorItems.size()));
               if (row % 5 == 0) item = desertStolen.get(fr.nextInt(desertStolen.size()));
               Object factor = buyers.get(company);
               Object value = shopsFactorM.invoke(factor, item, day);
               lineExact(w, "buyer", company, item, day, 0, 0, value);
            }
         }
      }
      soldMap.clear();
      soldDayField.setLong(desertData, Long.MIN_VALUE);

      // Group 8 soldiers, squads, shore batteries and faction events.
      try (PrintWriter w = open(ORACLE, "realm_soldier_roles",
         "nation role prefix armed max_health health")) {
         String[] roles = {"officer", "merchant", "guard", "patrol", "marine", "trooper", "unknown"};
         String[] soldierNations = {"ostrand", "valemont", "red_mesa", "ironhaven"};
         int spawnRow = 0;
         for (String nation : soldierNations) {
            for (String role : roles) {
               int x = 1000 + spawnRow * 8;
               int z = 1000;
               level.getChunk(x >> 4, z >> 4);
               int y = level.getHeight(Types.MOTION_BLOCKING_NO_LEAVES, x, z);
               BlockPos at = new BlockPos(x, y, z);
               Soldier s = Factions.spawn(level, nation, role, at, at, null, 1234);
               String custom = s.getCustomName() == null ? "" : s.getCustomName().getString();
               String prefix = custom.contains(" ") ? custom.substring(0, custom.indexOf(32)) : custom;
               line(w, nation, role, prefix, s.armed(), s.getMaxHealth(), s.getHealth());
               s.discard();
               spawnRow++;
            }
         }
      }

      Map<String, Long> factionProvoked = (Map<String, Long>)field(Factions.class, "PROVOKED").get(null);
      Map<UUID, Object> navalMap = (Map<UUID, Object>)field(Class.forName("net.indcomplex.factions.Diplomacy"), "NAVAL").get(null);
      try (PrintWriter w = open(ORACLE, "realm_faction_events",
         "kind faction detail war_a war_b standings reason_count reason_latest provoked provoke_delta")) {
         List<Nation> ns = Nation.list();
         Random er = new Random(0x5A11);
         for (int row = 0; row < 360; row++) {
            long seed = mixSeed(160000L + row);
            Random sr = new Random(seed);
            d.standing.clear();
            d.done.clear();
            reasonsMap.clear();
            factionProvoked.clear();
            navalMap.clear();
            UUID uuid = new UUID(0L, 900000L + row);
            ServerPlayer p = new FakePlayer(level, new GameProfile(uuid, "RealmFactionEvent" + row));
            String faction = ns.get(sr.nextInt(ns.size())).id();
            String[] rivals = Nation.get(faction).rivals();
            String warA = "";
            String warB = "";
            if (sr.nextInt(3) == 0) {
               String rival = rivals.length > 0 ? rivals[0] : (faction.equals("ostrand") ? "valemont" : "ostrand");
               warA = faction;
               warB = rival;
            }
            d.warA = warA;
            d.warB = warB;
            field(Factions.class, "lastData").set(null, d);
            if (row % 2 == 0) {
               String[] classes = {"patrol", "corvette", "frigate", "destroyer"};
               String ship = classes[sr.nextInt(classes.length)];
               for (Object handler : Hooks.shipSunk) {
                  try {
                     method(handler.getClass(), "on", ServerLevel.class, String.class, String.class,
                        ServerPlayer.class).invoke(handler, level, faction, ship, p);
                  } catch (Throwable ignored) {}
               }
               List<String> reasons = reasonsMap.getOrDefault(uuid, Map.of()).getOrDefault(faction, List.of());
               line(w, "ship", faction, ship, warA, warB, standingsString(d, uuid), reasons.size(),
                  reasons.isEmpty() ? "" : reasons.get(0), false, 0);
            } else {
               String[] types = {"stealth_jet", "tank", "apc", "pickup_truck", "helicopter", "fighter_jet"};
               String type = types[sr.nextInt(types.length)];
               for (Object handler : Hooks.vehicleStolen) {
                  try {
                     method(handler.getClass(), "on", ServerLevel.class, Class.forName("net.minecraft.world.entity.Entity"),
                        String.class, String.class, ServerPlayer.class).invoke(handler, level, null, faction, type, p);
                  } catch (Throwable ignored) {}
               }
               List<String> reasons = reasonsMap.getOrDefault(uuid, Map.of()).getOrDefault(faction, List.of());
               Long until = factionProvoked.get(uuid + ":" + faction);
               long delta = until == null ? 0L : until - level.getServer().getTickCount();
               line(w, "vehicle", faction, type, warA, warB, standingsString(d, uuid), reasons.size(),
                  reasons.isEmpty() ? "" : reasons.get(0), until != null, delta);
            }
         }
      }
      factionProvoked.clear();
      d.warA = "";
      d.warB = "";

      // Group 12 law config, frisk, road blocks and station/arrest helpers.
      Class<?> lawConfigClass = Class.forName("net.indcomplex.law.LawConfig");
      Method sentenceM = method(lawConfigClass, "sentenceSecs", int.class);
      Method bailM = method(lawConfigClass, "bail", int.class);
      Method fineM = method(lawConfigClass, "fine", int.class);
      try (PrintWriter w = open(ORACLE, "realm_law_config",
         "stars sentence_secs bail fine max_police search_ticks")) {
         int maxPolice = (Integer)method(lawConfigClass, "maxPolice").invoke(null);
         int searchTicks = (Integer)method(lawConfigClass, "searchTicks").invoke(null);
         for (int stars = 0; stars <= 6; stars++) {
            line(w, stars, sentenceM.invoke(null, stars), bailM.invoke(null, stars),
               fineM.invoke(null, stars), maxPolice, searchTicks);
         }
      }
      Class<?> friskClass = Class.forName("net.indcomplex.crime.Frisk");
      Method friskChanceM = method(friskClass, "chance", ServerPlayer.class, String.class);
      try (PrintWriter w = open(ORACLE, "realm_frisk", "nation night chance")) {
         long oldDay = level.getDayTime();
         int row = 0;
         for (int pass = 0; pass < 8; pass++) {
            for (Nation n : Nation.list()) {
               boolean night = (pass + row) % 2 == 0;
               setDayTime(level, night ? 18000L : 6000L);
               UUID uuid = new UUID(0L, 910000L + row);
               ServerPlayer p = new FakePlayer(level, new GameProfile(uuid, "RealmFrisk" + row));
               Object chance = friskChanceM.invoke(null, p, n.id());
               lineExact(w, n.id(), night, chance);
               row++;
            }
         }
         setDayTime(level, oldDay);
      }
      Class<?> lawClass = Class.forName("net.indcomplex.law.Law");
      Method isRoadM = method(lawClass, "isRoad", BlockState.class);
      try (PrintWriter w = open(ORACLE, "realm_road_blocks", "block is_road")) {
         String[] roadIds = {
            "minecraft:gravel", "minecraft:cobblestone", "minecraft:polished_andesite",
            "minecraft:stone_bricks", "minecraft:mossy_cobblestone", "minecraft:coarse_dirt",
            "minecraft:dirt_path", "minecraft:spruce_planks", "minecraft:cobblestone_slab",
            "minecraft:stone_brick_slab", "minecraft:spruce_slab", "minecraft:smooth_sandstone",
            "minecraft:cut_sandstone", "minecraft:black_concrete", "minecraft:gray_concrete",
            "minecraft:light_gray_concrete", "minecraft:stone", "minecraft:andesite",
            "minecraft:bedrock", "minecraft:dirt", "minecraft:grass_block", "minecraft:oak_planks"
         };
         for (String id : roadIds) {
            BlockState bs = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id)).defaultBlockState();
            line(w, id, isRoadM.invoke(null, bs));
         }
      }

      // Group 15 casino tables and 5,000 seeded rounds per game.
      String[] slotSym = Games.SYM;
      int[] slotWeights = (int[])field(Games.class, "REEL_W").get(null);
      int[] slotTriple = (int[])field(Games.class, "TRIPLE").get(null);
      int[] wheel = (int[])field(Games.class, "WHEEL").get(null);
      Set<Integer> redSet = (Set<Integer>)field(Games.class, "RED").get(null);
      int[] pokerPay = (int[])field(Games.class, "POKER_PAY").get(null);
      String[] pokerNames = Games.pokerNames();
      try (PrintWriter w = open(REALM, "casino_reels", "index symbol weight triple");
           PrintWriter proof = open(ORACLE, "realm_casino_reels", "index symbol weight triple")) {
         for (int i = 0; i < slotSym.length; i++) {
            line(w, i, slotSym[i], slotWeights[i], slotTriple[i]);
            line(proof, i, slotSym[i], slotWeights[i], slotTriple[i]);
         }
      }
      try (PrintWriter w = open(REALM, "casino_wheel", "index number red");
           PrintWriter proof = open(ORACLE, "realm_casino_wheel", "index number red")) {
         for (int i = 0; i < wheel.length; i++) {
            line(w, i, wheel[i], redSet.contains(wheel[i]));
            line(proof, i, wheel[i], redSet.contains(wheel[i]));
         }
      }
      try (PrintWriter w = open(REALM, "casino_poker", "rank name pay");
           PrintWriter proof = open(ORACLE, "realm_casino_poker", "rank name pay")) {
         for (int i = 0; i < pokerPay.length; i++) {
            line(w, i, pokerNames[i], pokerPay[i]);
            line(proof, i, pokerNames[i], pokerPay[i]);
         }
      }
      try (PrintWriter w = open(REALM, "casino_kinds", "kind w d h");
           PrintWriter proof = open(ORACLE, "realm_casino_kinds", "kind w d h")) {
         for (GameKind k : GameKind.values()) {
            line(w, k.name(), k.w, k.d, k.h);
            line(proof, k.name(), k.w, k.d, k.h);
         }
      }

      level.getChunk(320 >> 4, 320 >> 4);
      int casinoY = level.getHeight(Types.WORLD_SURFACE, 320, 320) + 4;
      BlockPos slotPos = new BlockPos(320, casinoY, 320);
      BlockPos roulPos = new BlockPos(328, casinoY, 320);
      BlockPos crapsPos = new BlockPos(336, casinoY, 320);
      BlockPos bjPos = new BlockPos(344, casinoY, 320);
      BlockPos pokerPos = new BlockPos(352, casinoY, 320);
      level.setBlock(slotPos, ((Block)Casino.SLOT.get()).defaultBlockState(), 3);
      level.setBlock(roulPos, ((Block)Casino.ROULETTE.get()).defaultBlockState(), 3);
      level.setBlock(crapsPos, ((Block)Casino.CRAPS.get()).defaultBlockState(), 3);
      level.setBlock(bjPos, ((Block)Casino.BLACKJACK.get()).defaultBlockState(), 3);
      level.setBlock(pokerPos, ((Block)Casino.POKER.get()).defaultBlockState(), 3);
      GameBE slotBe = (GameBE)level.getBlockEntity(slotPos);
      GameBE roulBe = (GameBE)level.getBlockEntity(roulPos);
      GameBE crapsBe = (GameBE)level.getBlockEntity(crapsPos);
      GameBE bjBe = (GameBE)level.getBlockEntity(bjPos);
      GameBE pokerBe = (GameBE)level.getBlockEntity(pokerPos);
      ServerPlayer casinoPlayer = new FakePlayer(level, new GameProfile(new UUID(0L, 777777L), "RealmCasino"));
      CasinoData casinoData = CasinoData.get(level.getServer());

      try (PrintWriter w = open(ORACLE, "realm_casino_slot",
         "seed bet jackpot_before a b c marker pay msg jackpot_after")) {
         int[] slotBets = {1, 5, 25, 100};
         for (int index = 0; index < 5005; index++) {
            long seed;
            if (index < 5000) {
               seed = mixSeed(500000L + index);
            } else {
               long search = 9000000L + (index - 5000) * 100000L;
               while (true) {
                  seed = mixSeed(search++);
                  Random probe = new Random(seed);
                  if (reelIndexJava(probe, slotWeights) == 5
                     && reelIndexJava(probe, slotWeights) == 5
                     && reelIndexJava(probe, slotWeights) == 5) break;
               }
            }
            int bet = slotBets[index % slotBets.length];
            resetGameBE(slotBe);
            slotBe.bet = bet;
            casinoPlayer.getInventory().clearContent();
            Chips.give(casinoPlayer, 200000L);
            casinoData.jackpot = 500L;
            level.getRandom().setSeed(seed);
            Games.slotSpin(slotBe, casinoPlayer);
            String rowLine = rowText(seed, bet, 500L, slotBe.v[0], slotBe.v[1], slotBe.v[2], slotBe.v[3],
               slotBe.payAmt, slotBe.payMsg, casinoData.jackpot);
            w.print(rowLine + "\n");
            slotBe.payUser = null;
         }
      }

      try (PrintWriter w = open(ORACLE, "realm_casino_roulette",
         "seed bets total number second gross msg hist_last")) {
         String[] betKeys = {"red", "black", "odd", "even", "low", "high", "d1", "d2", "d3",
            "c1", "c2", "c3", "n0", "n1", "n7", "n17", "n23", "n36"};
         for (int index = 0; index < 5000; index++) {
            long seed = mixSeed(510000L + index);
            Random strategy = new Random(seed ^ 0x12345L);
            java.util.LinkedHashMap<String, Integer> bets = new java.util.LinkedHashMap<>();
            int count = 1 + strategy.nextInt(4);
            int total = 0;
            for (int k = 0; k < count; k++) {
               String key = betKeys[strategy.nextInt(betKeys.length)];
               int amount = 1 + strategy.nextInt(500);
               if (!bets.containsKey(key)) {
                  bets.put(key, amount);
                  total += amount;
               }
            }
            resetGameBE(roulBe);
            casinoPlayer.getInventory().clearContent();
            Chips.give(casinoPlayer, 200000L);
            level.getRandom().setSeed(seed);
            Games.act(roulBe, casinoPlayer, "spin", betsArgs(bets));
            StringBuilder betText = new StringBuilder();
            for (Entry<String, Integer> e : bets.entrySet()) {
               if (betText.length() > 0) betText.append('|');
               betText.append(e.getKey()).append(':').append(e.getValue());
            }
            String rowLine = rowText(seed, betText.toString(), total, roulBe.v[0], roulBe.v[1], roulBe.payAmt,
               roulBe.payMsg, roulBe.hist.length == 0 ? -1 : roulBe.hist[roulBe.hist.length - 1]);
            w.print(rowLine + "\n");
            roulBe.payUser = null;
         }
      }

      try (PrintWriter w = open(ORACLE, "realm_casino_craps",
         "seed point_in pass_in bets d1 d2 point_out pass_out third pay msg")) {
         String[] crapsKeys = {"pass", "field", "seven"};
         int[] points = {0, 4, 5, 6, 8, 9, 10};
         for (int index = 0; index < 5000; index++) {
            long seed = mixSeed(520000L + index);
            Random strategy = new Random(seed ^ 0xC4A95L);
            int point = points[strategy.nextInt(points.length)];
            int passAmt = point == 0 ? 0 : 5 + strategy.nextInt(96);
            java.util.LinkedHashMap<String, Integer> bets = new java.util.LinkedHashMap<>();
            int count = 1 + strategy.nextInt(2);
            for (int k = 0; k < count; k++) {
               String key = crapsKeys[strategy.nextInt(crapsKeys.length)];
               if (!bets.containsKey(key)) bets.put(key, 1 + strategy.nextInt(500));
            }
            if (point != 0 && strategy.nextInt(4) == 0) bets.put("pass", 1 + strategy.nextInt(100));
            resetGameBE(crapsBe);
            casinoPlayer.getInventory().clearContent();
            Chips.give(casinoPlayer, 200000L);
            crapsBe.v[2] = point;
            crapsBe.passAmt = passAmt;
            level.getRandom().setSeed(seed);
            Games.act(crapsBe, casinoPlayer, "roll", betsArgs(bets));
            StringBuilder betText = new StringBuilder();
            for (Entry<String, Integer> e : bets.entrySet()) {
               if (betText.length() > 0) betText.append('|');
               betText.append(e.getKey()).append(':').append(e.getValue());
            }
            String rowLine = rowText(seed, point, passAmt, betText.toString(), crapsBe.v[0], crapsBe.v[1],
               crapsBe.v[2], crapsBe.passAmt, crapsBe.v[3], crapsBe.payAmt, crapsBe.payMsg);
            w.print(rowLine + "\n");
            crapsBe.payUser = null;
         }
      }

      try (PrintWriter w = open(ORACLE, "realm_casino_blackjack",
         "seed bet actions pc dc pay bet_after phase msg")) {
         for (int index = 0; index < 5000; index++) {
            long seed = mixSeed(530000L + index);
            Random strategy = new Random(seed ^ 0xB1A6CL);
            int bet = 1 + strategy.nextInt(100);
            resetGameBE(bjBe);
            casinoPlayer.getInventory().clearContent();
            Chips.give(casinoPlayer, 200000L);
            level.getRandom().setSeed(seed);
            List<String> actions = new ArrayList<>();
            Games.act(bjBe, casinoPlayer, "deal", intArg("bet", bet));
            actions.add("deal");
            int guard = 0;
            while (bjBe.phase == 1 && guard++ < 15) {
               String action;
               if (bjBe.pc.length == 2 && strategy.nextInt(5) == 0) {
                  action = "double";
               } else if (Games.bjTotal(bjBe.pc) < 17) {
                  action = "hit";
               } else {
                  action = "stand";
               }
               Games.act(bjBe, casinoPlayer, action, new CompoundTag());
               actions.add(action);
            }
            String rowLine = rowText(seed, bet, String.join("|", actions), cardsText(bjBe.pc), cardsText(bjBe.dc),
               bjBe.payAmt, bjBe.bet, bjBe.phase, bjBe.payMsg);
            w.print(rowLine + "\n");
            bjBe.payUser = null;
         }
      }

      try (PrintWriter w = open(ORACLE, "realm_casino_poker_rounds",
         "seed bet mask rank pc pay msg")) {
         for (int index = 0; index < 5000; index++) {
            long seed = mixSeed(540000L + index);
            Random strategy = new Random(seed ^ 0xF00CE5L);
            int bet = 1 + strategy.nextInt(100);
            int mask = strategy.nextInt(32);
            resetGameBE(pokerBe);
            casinoPlayer.getInventory().clearContent();
            Chips.give(casinoPlayer, 200000L);
            level.getRandom().setSeed(seed);
            Games.act(pokerBe, casinoPlayer, "deal", intArg("bet", bet));
            Games.act(pokerBe, casinoPlayer, "draw", intArg("mask", mask));
            String rowLine = rowText(seed, bet, mask, pokerBe.v[0], cardsText(pokerBe.pc), pokerBe.payAmt, pokerBe.payMsg);
            w.print(rowLine + "\n");
            pokerBe.payUser = null;
         }
      }
      // Group 13: gangs, fences, hot goods, stash sites and crime events.
      List<String> depCapture = new ArrayList<>();
      Hooks.Deposit savedDeposit13 = Hooks.deposit;
      Hooks.deposit = (player, amount, reason) -> depCapture.add(amount + "@" + reason);
      net.indcomplex.underworld.Fac[] facs = net.indcomplex.underworld.Fac.ALL.values().toArray(new net.indcomplex.underworld.Fac[0]);
      try (PrintWriter w = open(ORACLE, "realm_gangs",
         "id name color_argb color_hex glyph home rivals blurb goods accent_block")) {
         for (net.indcomplex.underworld.Fac fac : facs) {
            int argb = 0xFF000000 | fac.color();
            line(w, fac.id(), fac.name(), fac.color(), String.format("0x%08X", argb), fac.glyph(),
               String.join("|", fac.home()), String.join("|", fac.rivals()), fac.blurb(),
               String.join("|", fac.goods()), BuiltInRegistries.BLOCK.getKey(fac.accent()).toString());
         }
      }
      try (PrintWriter w = open(ORACLE, "realm_gang_wants", "faction good want")) {
         List<String> goods = new ArrayList<>(net.indcomplex.underworld.Hot.VALUE.keySet());
         goods.add("missing");
         for (net.indcomplex.underworld.Fac fac : facs) {
            for (String good : goods) lineExact(w, fac.id(), good, fac.want(good));
         }
      }
      try (PrintWriter w = open(ORACLE, "realm_gang_tiers", "standing tier mult")) {
         for (int standing = -100; standing <= 100; standing++) {
            lineExact(w, standing, net.indcomplex.underworld.Fac.tier(standing),
               net.indcomplex.underworld.Fac.standingMult(standing));
         }
      }
      try (PrintWriter w = open(ORACLE, "realm_gang_clamp", "input clamped")) {
         for (int value = -200; value <= 200; value++) {
            line(w, value, net.indcomplex.underworld.Fac.clamp(value));
         }
      }
      try (PrintWriter w = open(ORACLE, "realm_hot_goods", "type item label value")) {
         for (Entry<String, Long> e : net.indcomplex.underworld.Hot.VALUE.entrySet()) {
            String item = BuiltInRegistries.ITEM.getKey(net.indcomplex.underworld.Hot.ITEMS.get(e.getKey()).get()).toString();
            line(w, e.getKey(), item, net.indcomplex.underworld.Hot.LABEL.get(e.getKey()), e.getValue());
         }
      }
      Method fenceRedeemM = method(Class.forName("net.indcomplex.security.FenceDeskBlock"), "redeem",
         ServerPlayer.class, net.minecraft.world.level.Level.class, BlockPos.class);
      Object[][] jewelryItems = {
         {"jewel_ring", net.indcomplex.crime.Jewelry.RING.get()},
         {"jewel_necklace", net.indcomplex.crime.Jewelry.NECKLACE.get()},
         {"jewel_watch", net.indcomplex.crime.Jewelry.WATCH.get()},
         {"jewel_gem", net.indcomplex.crime.Jewelry.GEM.get()},
         {"gadget_phone", net.indcomplex.crime.Jewelry.PHONE.get()},
         {"gadget_laptop", net.indcomplex.crime.Jewelry.LAPTOP.get()}
      };
      try (PrintWriter w = open(ORACLE, "realm_jewelry_values",
         "item count value stolen_value fence_pay")) {
         int jrow = 0;
         for (Object[] pair : jewelryItems) {
            String id = (String)pair[0];
            net.minecraft.world.item.Item item = (net.minecraft.world.item.Item)pair[1];
            int[] counts = {1, 2, 5, 16};
            for (int count : counts) {
               net.minecraft.world.item.ItemStack st = new net.minecraft.world.item.ItemStack(item, count);
               net.minecraft.world.item.ItemStack stolen = net.indcomplex.crime.Jewelry.stolen(item, count);
               CapturePlayer jp = new CapturePlayer(level, new GameProfile(new UUID(0L, 919000L + jrow), "RealmJewel" + jrow));
               jp.getInventory().clearContent();
               jp.getInventory().add(stolen);
               depCapture.clear();
               jp.chat.clear(); jp.actionbar.clear();
               Throwable jerr = null;
               try { fenceRedeemM.invoke(null, jp, level, new BlockPos(420, 64, 420)); }
               catch (Throwable t) { jerr = t; }
               long fencePay = depCapture.isEmpty() ? 0L : Long.parseLong(depCapture.get(0).substring(0, depCapture.get(0).indexOf('@')));
               lineExact(w, id, count, net.indcomplex.crime.Jewelry.value(st),
                  net.indcomplex.crime.Jewelry.stolenValue(stolen), fencePay);
               jrow++;
            }
         }
      }
      try (PrintWriter w = open(ORACLE, "realm_fence_units",
         "faction good standing from unit_mult")) {
         List<String> goods = new ArrayList<>(net.indcomplex.underworld.Hot.VALUE.keySet());
         goods.add("missing");
         List<String> froms = new ArrayList<>();
         froms.add("");
         for (net.indcomplex.underworld.Fac fac : facs) froms.add(fac.id());
         int[] standings = {-100, -51, -50, -49, -16, -15, -14, 29, 30, 69, 70, 100};
         lineExact(w, "", "jewelry", 0, "", net.indcomplex.underworld.Fences.unitMult(null, 0, "jewelry", ""));
         for (net.indcomplex.underworld.Fac fac : facs) {
            for (String good : goods) {
               for (int standing : standings) {
                  for (String from : froms) {
                     lineExact(w, fac.id(), good, standing, from,
                        net.indcomplex.underworld.Fences.unitMult(fac, standing, good, from));
                  }
               }
            }
         }
      }
      List<FenceSpec> fenceSpecs = new ArrayList<>();
      fenceSpecs.add(fenceSpec("pawn_two", "", false, 0, "art:2:castellan", "cash:1:dust_reckoning"));
      fenceSpecs.add(fenceSpec("pawn_empty", "", false, 0));
      fenceSpecs.add(fenceSpec("pawn_same_origin", "", false, 0, "jewelry:3:castellan", "electronics:2:castellan"));
      for (String fid : new String[]{"black_ledger", "castellan"}) {
         net.indcomplex.underworld.Fac fc = net.indcomplex.underworld.Fac.get(fid);
         String good = fc.goods()[0];
         for (int standing : new int[]{-51, -50, -49, -16, -15, 0, 29, 30, 69, 70, 100}) {
            fenceSpecs.add(fenceSpec("sale_" + fid + "_" + standing, fid, true, standing,
               good + ":2:castellan", "cash:1:iron_street"));
         }
         fenceSpecs.add(fenceSpec("own_" + fid, fid, true, 0, good + ":4:" + fid));
         fenceSpecs.add(fenceSpec("mixed_" + fid, fid, true, 0,
            good + ":1:" + fid, "art:2:castellan", "electronics:1:iron_street"));
      }
      fenceSpecs.add(fenceSpec("unknown_faction", "unknown_faction", false, 0, "jewelry:2:castellan"));
      try (PrintWriter w = open(ORACLE, "realm_fence_plans",
         "id faction has_faction standing total sold own refused refusal message own_penalty gain penalty_reason error")) {
         int frow = 0;
         for (FenceSpec spec : fenceSpecs) {
            clearUw(level);
            net.indcomplex.underworld.UwData uw = net.indcomplex.underworld.UwData.get(level.getServer());
            UUID uuid = new UUID(0L, 920000L + frow);
            CapturePlayer p = new CapturePlayer(level, new GameProfile(uuid, "RealmFence" + frow));
            p.getInventory().clearContent();
            p.chat.clear(); p.actionbar.clear(); depCapture.clear();
            BlockPos desk = new BlockPos(400, 64, 400);
            net.indcomplex.underworld.UwData.Site site = new net.indcomplex.underworld.UwData.Site();
            site.id = 1;
            site.faction = spec.faction;
            site.centre = desk.asLong();
            site.radius = 9;
            uw.sites.add(site);
            if (spec.hasFaction) {
               net.indcomplex.townlife.NetworkData.get(level.getServer()).setRep(uuid, 0);
               uw.setStored(uuid, spec.faction, spec.standing);
               @SuppressWarnings("unchecked")
               Map<UUID, Set<Integer>> knownMap = (Map<UUID, Set<Integer>>)field(net.indcomplex.underworld.UwData.class, "known").get(uw);
               knownMap.computeIfAbsent(uuid, k -> new HashSet<>()).add(1);
            }
            for (String[] part : spec.items) {
               int count = Integer.parseInt(part[1]);
               String from = part.length > 2 ? part[2] : "";
               p.getInventory().add(net.indcomplex.underworld.Hot.make(part[0], count, from));
            }
            int own = 0;
            for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
               net.minecraft.world.item.ItemStack st = p.getInventory().getItem(i);
               if (net.indcomplex.underworld.Hot.is(st) && spec.hasFaction
                  && net.indcomplex.underworld.Hot.from(st).equals(spec.faction)) own += st.getCount();
            }
            int hotBefore = hotCount(p);
            int beforeStand = spec.hasFaction ? net.indcomplex.underworld.Underworld.standing(level.getServer(), uuid, spec.faction) : 0;
            Throwable err = null;
            try {
               net.indcomplex.underworld.Fences.sell(p, level, desk);
            } catch (Throwable t) {
               err = t;
            }
            int hotAfter = hotCount(p);
            int sold = hotBefore - hotAfter;
            int afterStand = spec.hasFaction ? net.indcomplex.underworld.Underworld.standing(level.getServer(), uuid, spec.faction) : 0;
            String refusal = "";
            for (String a : p.actionbar) {
               if (a.startsWith("\"You are not welcome here.\"")) refusal = a;
            }
            boolean refused = !refusal.isEmpty();
            String message = "";
            if (!refused) {
               for (String c : p.chat) {
                  if (c.contains(" paid $") || c.startsWith("The broker paid")) message = c;
               }
               if (message.isEmpty()) {
                  for (String a : p.actionbar) {
                     if (a.startsWith("Nothing hot") || a.startsWith("\"That is OUR")) message = a;
                  }
               }
            }
            String penalty = "";
            for (String c : p.chat) {
               if (c.contains("tried to sell their own goods back")) penalty = "tried to sell their own goods back";
            }
            long total = 0L;
            if (!depCapture.isEmpty()) total = Long.parseLong(depCapture.get(0).substring(0, depCapture.get(0).indexOf('@')));
            String error = err == null ? "" : err.getClass().getSimpleName();
            line(w, spec.id, spec.faction, spec.hasFaction, spec.standing, total, sold, own, refused,
               refusal, message, own > 0 && spec.hasFaction, spec.hasFaction ? afterStand - beforeStand : 0,
               penalty, error);
            frow++;
         }
      }
      try (PrintWriter w = open(ORACLE, "realm_hot_roll", "faction value seed result")) {
         int[] values = {0, 1000, 1500, 1501, 5000, 50000, 200000};
         for (net.indcomplex.underworld.Fac fac : facs) {
            for (int value : values) {
               for (int k = 0; k < 4; k++) {
                  long seed = mixSeed(930000L + fac.id().hashCode() + value * 31L + k);
                  List<net.minecraft.world.item.ItemStack> loot = net.indcomplex.underworld.Hot.roll(fac, value, new Random(seed));
                  StringBuilder b = new StringBuilder();
                  for (net.minecraft.world.item.ItemStack st : loot) {
                     if (b.length() > 0) b.append('|');
                     b.append(net.indcomplex.underworld.Hot.type(st)).append(':').append(st.getCount());
                  }
                  line(w, fac.id(), value, seed, b.toString());
               }
            }
         }
      }
      Method crimeStandingM = method(net.indcomplex.underworld.Underworld.class, "standing",
         MinecraftServer.class, UUID.class, String.class);
      Method addStandingCrimeM = method(net.indcomplex.underworld.Underworld.class, "addStanding",
         ServerPlayer.class, String.class, int.class, String.class);
      Method addHeatCrimeM = method(net.indcomplex.underworld.Underworld.class, "addHeat",
         ServerPlayer.class, String.class, int.class);
      Method heatCrimeM = method(net.indcomplex.underworld.Underworld.class, "heat", ServerPlayer.class, String.class);
      try (PrintWriter w = open(ORACLE, "realm_underworld_states",
         "row faction has_faction stored_in rep_in delta why before after stored_after message heat_in heat_delta heat_before heat_after")) {
         String[] ids = new String[facs.length + 1];
         for (int i = 0; i < facs.length; i++) ids[i] = facs[i].id();
         ids[facs.length] = "unknown_faction";
         Random r = new Random(0xC11E);
         for (int row = 0; row < 240; row++) {
            clearUw(level);
            net.indcomplex.underworld.UwData uw = net.indcomplex.underworld.UwData.get(level.getServer());
            UUID uuid = new UUID(0L, 940000L + row);
            CapturePlayer p = new CapturePlayer(level, new GameProfile(uuid, "RealmUw" + row));
            String faction = ids[r.nextInt(ids.length)];
            boolean facExists = net.indcomplex.underworld.Fac.get(faction) != null;
            int storedIn = r.nextInt(241) - 120;
            int repIn = r.nextInt(101);
            int delta = r.nextInt(241) - 120;
            if (r.nextInt(8) == 0) delta = 0;
            String why = r.nextInt(4) == 0 ? "" : "why " + (char)('a' + r.nextInt(8));
            net.indcomplex.townlife.NetworkData.get(level.getServer()).setRep(uuid, repIn);
            uw.setStored(uuid, faction, storedIn);
            @SuppressWarnings("unchecked")
            Map<UUID, Map<String, Integer>> sm = (Map<UUID, Map<String, Integer>>)field(net.indcomplex.underworld.UwData.class, "standing").get(uw);
            int storedEff = sm.getOrDefault(uuid, Map.of()).getOrDefault(faction, 0);
            int repEff = net.indcomplex.townlife.NetworkData.get(level.getServer()).rep(uuid);
            int before = (Integer)crimeStandingM.invoke(null, level.getServer(), uuid, faction);
            p.chat.clear(); p.actionbar.clear();
            Throwable err = null;
            try { addStandingCrimeM.invoke(null, p, faction, delta, why); } catch (Throwable t) { err = t; }
            int after = (Integer)crimeStandingM.invoke(null, level.getServer(), uuid, faction);
            int storedAfter = sm.getOrDefault(uuid, Map.of()).getOrDefault(faction, 0);
            String message = p.chat.isEmpty() ? "" : p.chat.get(0);
            int heatIn = r.nextInt(141) - 20;
            int heatDelta = r.nextInt(81) - 40;
            uw.setHeat(uuid, faction, heatIn);
            @SuppressWarnings("unchecked")
            Map<UUID, Map<String, Integer>> hm = (Map<UUID, Map<String, Integer>>)field(net.indcomplex.underworld.UwData.class, "heat").get(uw);
            int heatEff = hm.getOrDefault(uuid, Map.of()).getOrDefault(faction, 0);
            int heatBefore = (Integer)heatCrimeM.invoke(null, p, faction);
            Throwable herr = null;
            try { addHeatCrimeM.invoke(null, p, faction, heatDelta); } catch (Throwable t) { herr = t; }
            int heatAfter = (Integer)heatCrimeM.invoke(null, p, faction);
            line(w, row, faction, facExists, storedEff, repEff, delta, why, before, after, storedAfter,
               message, heatEff, heatDelta, heatBefore, heatAfter);
         }
      }
      Class<?> crimeConfigClass = Class.forName("net.indcomplex.crime.CrimeConfig");
      try (PrintWriter w = open(ORACLE, "realm_crime_config",
         "events camps min_min max_min cleanup_ticks restock_ticks guard_respawn_ticks")) {
         line(w, method(crimeConfigClass, "events").invoke(null),
            method(crimeConfigClass, "camps").invoke(null),
            method(crimeConfigClass, "minMin").invoke(null),
            method(crimeConfigClass, "maxMin").invoke(null),
            method(crimeConfigClass, "cleanupTicks").invoke(null),
            method(crimeConfigClass, "restockTicks").invoke(null),
            method(crimeConfigClass, "guardRespawnTicks").invoke(null));
      }
      Class<?> eventsClass = Class.forName("net.indcomplex.crime.Events");
      Method pickKindM = method(eventsClass, "pickKind", ServerLevel.class, ServerPlayer.class);
      try (PrintWriter w = open(ORACLE, "realm_crime_pick_kind", "seed desert kind")) {
         CapturePlayer ep = new CapturePlayer(level, new GameProfile(new UUID(0L, 950000L), "RealmPick"));
         ep.setPos(320.5, 70.0, 320.5);
         for (int row = 0; row < 160; row++) {
            long seed = mixSeed(950000L + row);
            level.getRandom().setSeed(seed);
            String kind = (String)pickKindM.invoke(null, level, ep);
            line(w, seed, false, kind);
         }
      }

      // Group 14: heist designs, titles, job plans, restocks and guard replacement.
      net.indcomplex.heists.HeistData heistData = net.indcomplex.heists.HeistData.get(level.getServer());
      List<String> heistNations = new ArrayList<>();
      for (Nation n : Nation.list()) heistNations.add(n.id());
      heistNations.add("unknown_nation");
      try (PrintWriter w = open(ORACLE, "realm_heist_designs",
         "nation site found design_id title sx sz design")) {
         for (String nation : heistNations) {
            net.indcomplex.heists.Design capital = net.indcomplex.heists.Sites2.bankFor(nation);
            line(w, nation, "capital", true, capital.id(), capital.title(), capital.sx(), capital.sz(), capital.kind());
            net.indcomplex.heists.Design branch = net.indcomplex.heists.Sites2.branchFor(nation, false);
            line(w, nation, "branch", true, branch.id(), branch.title(), branch.sx(), branch.sz(), branch.kind());
            if (nation.equals("valemont") || nation.equals("red_mesa")) {
               net.indcomplex.heists.Design casino = nation.equals("valemont")
                  ? net.indcomplex.heists.Casinos.valemont() : net.indcomplex.heists.Casinos.redMesa();
               line(w, nation, "casino", true, casino.id(), casino.title(), casino.sx(), casino.sz(), casino.kind());
            } else {
               line(w, nation, "casino", false, "", "", 0, 0, "");
            }
         }
      }
      try (PrintWriter w = open(ORACLE, "realm_heist_titles",
         "nation site port title")) {
         for (String nation : heistNations) {
            net.indcomplex.heists.Design capital = net.indcomplex.heists.Sites2.bankFor(nation);
            line(w, nation, "capital", false, capital.title());
            net.indcomplex.heists.Design branch = net.indcomplex.heists.Sites2.branchFor(nation, false);
            line(w, nation, "branch", false, branch.title());
            net.indcomplex.heists.Design branchPort = net.indcomplex.heists.Sites2.branchFor(nation, true);
            line(w, nation, "branch", true, branchPort.title());
            if (nation.equals("valemont") || nation.equals("red_mesa")) {
               net.indcomplex.heists.Design casino = nation.equals("valemont")
                  ? net.indcomplex.heists.Casinos.valemont() : net.indcomplex.heists.Casinos.redMesa();
               line(w, nation, "casino", false, casino.title());
            }
         }
      }
      Class<?> jobsClass = net.indcomplex.heists.Jobs.class;
      Class<?> jobClass = Class.forName("net.indcomplex.heists.Jobs$Job");
      Field qField = fieldDeep(jobsClass, "Q");
      Field claimedField = fieldDeep(jobsClass, "claimed");
      try (PrintWriter w = open(ORACLE, "realm_heist_jobs",
         "design_id nation lot_wx lot_wz base_y front sq sx sz rot switched width depth origin_x origin_y origin_z seed "
         + "min_x min_y min_z max_x max_y max_z slices")) {
         String[] fronts = {"south", "west", "north", "east"};
         int[] sqs = {20, 40, 66};
         int[] lotCoords = {100, 200, -33};
         int jrow = 0;
         for (String designKind : new String[]{"capital", "branch", "casino"}) {
            for (String nation : new String[]{"valemont", "red_mesa", "ostrand", "unknown_nation"}) {
               net.indcomplex.heists.Design heistDesign;
               if (designKind.equals("capital")) heistDesign = net.indcomplex.heists.Sites2.bankFor(nation);
               else if (designKind.equals("branch")) heistDesign = net.indcomplex.heists.Sites2.branchFor(nation, jrow % 2 == 0);
               else if (nation.equals("valemont")) heistDesign = net.indcomplex.heists.Casinos.valemont();
               else if (nation.equals("red_mesa")) heistDesign = net.indcomplex.heists.Casinos.redMesa();
               else continue;
               for (int k = 0; k < 4; k++) {
                  String front = fronts[(jrow + k) % fronts.length];
                  int sq = sqs[(jrow + k) % sqs.length];
                  int lotWx = lotCoords[(jrow + k) % lotCoords.length] + k * 17;
                  int lotWz = lotCoords[(jrow + k + 1) % lotCoords.length] - k * 11;
                  int baseY = 64 + (jrow % 5);
                  net.minecraft.core.Direction dir = net.minecraft.core.Direction.byName(front);
                  net.indcomplex.heists.Lots.Lot lot = new net.indcomplex.heists.Lots.Lot(lotWx, lotWz, baseY, dir,
                     new net.minecraft.world.level.levelgen.structure.BoundingBox(lotWx, baseY - 8, lotWz,
                        lotWx + sq, baseY + 40, lotWz + sq));
                  ((java.util.ArrayDeque<?>)qField.get(null)).clear();
                  ((List<?>)claimedField.get(null)).clear();
                  heistData.keys.clear(); heistData.sites.clear(); heistData.posts.clear(); heistData.restock.clear();
                  net.indcomplex.heists.Jobs.queue(level, heistDesign, lot, sq, nation, heistDesign.title(), "key" + jrow);
                  Object job = ((java.util.ArrayDeque<?>)qField.get(null)).peekLast();
                  if (job != null) {
                     int rot = ((net.minecraft.world.level.block.Rotation)fieldDeep(jobClass, "rot").get(job)).ordinal();
                     boolean sw = rot == 1 || rot == 3;
                     int width = sw ? heistDesign.sz() : heistDesign.sx();
                     int depth = sw ? heistDesign.sx() : heistDesign.sz();
                     int wx = fieldDeep(jobClass, "wx").getInt(job);
                     int wy = fieldDeep(jobClass, "wy").getInt(job);
                     int wz = fieldDeep(jobClass, "wz").getInt(job);
                     long seed = fieldDeep(jobClass, "seed").getLong(job);
                     net.minecraft.world.level.levelgen.structure.BoundingBox foot =
                        (net.minecraft.world.level.levelgen.structure.BoundingBox)fieldDeep(jobClass, "foot").get(job);
                     List<?> slices = (List<?>)fieldDeep(jobClass, "slices").get(job);
                     line(w, heistDesign.id(), nation, lotWx, lotWz, baseY, front, sq, heistDesign.sx(), heistDesign.sz(), rot, sw,
                        width, depth, wx, wy, wz, seed, foot.minX(), foot.minY(), foot.minZ(),
                        foot.maxX(), foot.maxY(), foot.maxZ(), slices.size());
                  } else {
                     line(w, heistDesign.id(), nation, lotWx, lotWz, baseY, front, sq, heistDesign.sx(), heistDesign.sz(), -1, false,
                        -1, -1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
                  }
                  jrow++;
               }
            }
         }
         ((java.util.ArrayDeque<?>)qField.get(null)).clear();
         ((List<?>)claimedField.get(null)).clear();
      }
      Class<?> restockClass = Class.forName("net.indcomplex.security.Restock");
      Method restockScheduleM = method(restockClass, "schedule", ServerLevel.class, BlockPos.class, boolean.class);
      try (PrintWriter w = open(ORACLE, "realm_heist_restocks",
         "x y z crate now due_delta due_at")) {
         heistData.restock.clear();
         int[] times = {0, 1000, 35999, 36000, 50000};
         for (int i = 0; i < times.length; i++) {
            boolean crate = i % 2 == 0;
            BlockPos pos = new BlockPos(100 + i * 15, 64, 200 + i * 9);
            setClock(level, 0, times[i]);
            heistData.restock.clear();
            restockScheduleM.invoke(null, level, pos, crate);
            Long due = heistData.restock.get(pos.asLong());
            long dueVal = due == null ? 0L : due;
            line(w, pos.getX(), pos.getY(), pos.getZ(), crate, times[i], dueVal - times[i], dueVal);
         }
         heistData.restock.clear();
         setClock(level, 0, 0);
      }
      Class<?> hconfigClass = Class.forName("net.indcomplex.heists.HConfig");
      Class<?> secconfigClass = Class.forName("net.indcomplex.security.SecConfig");
      try (PrintWriter w = open(ORACLE, "realm_heist_config",
         "sites respawn respawn_ticks safe_radius drill_ticks vault_minutes crate_minutes vault_delay crate_delay")) {
         int vaultMinutes = (Integer)method(secconfigClass, "vaultMinutes").invoke(null);
         int crateMinutes = (Integer)method(secconfigClass, "crateMinutes").invoke(null);
         line(w, method(hconfigClass, "sites").invoke(null),
            method(hconfigClass, "respawn").invoke(null),
            method(hconfigClass, "respawnTicks").invoke(null),
            method(hconfigClass, "safeRadius").invoke(null),
            method(secconfigClass, "drillTicks").invoke(null),
            vaultMinutes, crateMinutes, vaultMinutes * 1200, crateMinutes * 1200);
      }
      Hooks.deposit = savedDeposit13;

      casinoPlayer.getInventory().clearContent();
      Hooks.charge = oldCharge;
      Hooks.deposit = oldDeposit;
      Hooks.postNews = oldPostNews;
      Hooks.atWar = oldAtWar;

      Map<UUID, Map<String, List<String>>> reasonsMap2 =
         (Map<UUID, Map<String, List<String>>>)reasonsField.get(rel);
      reasonsMap2.clear();
      System.out.println("ICREALMORACLE tables realm=" + Files.list(REALM).count());
   }

   /** 0.3.8 counts days in a save of its own; a new one starts at the clock's day. */
   static void setDayTime(ServerLevel level, long time) {
      level.setDayTime(time);
      level.getDataStorage().set("indc_days", new net.indcomplex.core.Days());
   }

   static int standingOf(FactionData d, UUID player, String nation) throws Exception {
      if (nation.equals("dust_reckoning")) {
         Map<String, Integer> m = d.standing.get(player);
         return m != null && m.containsKey(nation) ? m.get(nation) : -40;
      }
      return d.getStanding(player, nation);
   }



   static void resetGameBE(GameBE be) {
      be.t0 = -1000000L;
      be.v = new int[8];
      be.pc = new int[0];
      be.dc = new int[0];
      be.pct = new long[0];
      be.dct = new long[0];
      be.hole = false;
      be.win = false;
      be.bet = 5;
      be.phase = 0;
      be.holdMask = 0;
      be.hist = new int[0];
      be.userName = "";
      be.user = null;
      be.userAt = 0L;
      be.payUser = null;
      be.payAmt = 0L;
      be.payAt = 0L;
      be.payMsg = "";
      be.payWin = false;
      be.shoe = new int[0];
      be.busyUntil = 0L;
      be.passAmt = 0;
   }

   static int reelIndexJava(Random r, int[] weights) {
      int n = r.nextInt(64);
      for (int i = 0; i < weights.length; i++) {
         if (n < weights[i]) return i;
         n -= weights[i];
      }
      return 0;
   }

   static String cardsText(int[] cards) {
      StringBuilder b = new StringBuilder();
      for (int i = 0; i < cards.length; i++) {
         if (i > 0) b.append(',');
         b.append(cards[i]);
      }
      return b.toString();
   }

   static CompoundTag intArg(String key, int value) {
      CompoundTag t = new CompoundTag();
      t.putInt(key, value);
      return t;
   }

   static CompoundTag betsArgs(java.util.LinkedHashMap<String, Integer> bets) {
      CompoundTag args = new CompoundTag();
      ListTag list = new ListTag();
      for (Entry<String, Integer> e : bets.entrySet()) {
         CompoundTag b = new CompoundTag();
         b.putString("k", e.getKey());
         b.putInt("a", e.getValue().intValue());
         list.add(b);
      }
      args.put("bets", list);
      return args;
   }

   static long mixSeed(long seed) {
      return seed * 6364136223846793005L + 1442695040888963407L;
   }

   static String standingsString(FactionData d, UUID player) {
      StringBuilder b = new StringBuilder();
      for (Nation n : Nation.list()) {
         if (b.length() > 0) b.append(',');
         b.append(n.id()).append('=').append(d.getStanding(player, n.id()));
      }
      return b.toString();
   }

   static Object callNoArg(Object target, String name) throws Exception {
      Method m = target.getClass().getDeclaredMethod(name);
      m.setAccessible(true);
      return m.invoke(target);
   }

   static final class WorldStepHolder {
   }

   static String worldStateText(String lastWar, String warA, String warB, long warEnd, long warNext,
      String rel, String truce, String fin) {
      return (lastWar == null ? "" : lastWar) + "\t" + (warA == null ? "" : warA) + "\t"
         + (warB == null ? "" : warB) + "\t" + warEnd + "\t" + warNext + "\t" + rel + "\t" + truce + "\t" + fin;
   }

   static long fnv1a64(String text) {
      long hash = 0xcbf29ce484222325L;
      for (byte b : text.getBytes(java.nio.charset.StandardCharsets.UTF_8)) {
         hash ^= (b & 0xff);
         hash *= 0x100000001b3L;
      }
      return hash;
   }

   static String hex64(long value) {
      return String.format("%016x", value);
   }

   static String rowText(Object... cells) {
      StringBuilder b = new StringBuilder();
      for (int i = 0; i < cells.length; i++) {
         if (i > 0) b.append('\t');
         b.append(cell(cells[i]));
      }
      return b.toString();
   }

   static Field fieldDeep(Class<?> c, String name) throws Exception {
      for (Class<?> k = c; k != null; k = k.getSuperclass()) {
         try {
            Field f = k.getDeclaredField(name);
            f.setAccessible(true);
            return f;
         } catch (NoSuchFieldException ignored) {
         }
      }
      throw new NoSuchFieldException(name);
   }

   static void setClock(ServerLevel level, int tickCount, long gameTime) throws Exception {
      field(MinecraftServer.class, "tickCount").setInt(level.getServer(), tickCount);
      ((ServerLevelData)level.getLevelData()).setGameTime(gameTime);
   }

   @SuppressWarnings("unchecked")
   static void addPlayer(ServerLevel level, ServerPlayer p) throws Exception {
      ((List<ServerPlayer>)field(ServerLevel.class, "players").get(level)).add(p);
      Object list = level.getServer().getPlayerList();
      Class<?> pl = Class.forName("net.minecraft.server.players.PlayerList");
      ((List<ServerPlayer>)field(pl, "players").get(list)).add(p);
      ((Map<UUID, ServerPlayer>)field(pl, "playersByUUID").get(list)).put(p.getUUID(), p);
   }

   @SuppressWarnings("unchecked")
   static void removePlayer(ServerLevel level, ServerPlayer p) throws Exception {
      ((List<ServerPlayer>)field(ServerLevel.class, "players").get(level)).remove(p);
      Object list = level.getServer().getPlayerList();
      Class<?> pl = Class.forName("net.minecraft.server.players.PlayerList");
      ((List<ServerPlayer>)field(pl, "players").get(list)).remove(p);
      ((Map<UUID, ServerPlayer>)field(pl, "playersByUUID").get(list)).remove(p.getUUID());
   }

   @SuppressWarnings("unchecked")
   static void clearUw(ServerLevel level) throws Exception {
      net.indcomplex.underworld.UwData uw = net.indcomplex.underworld.UwData.get(level.getServer());
      uw.sites.clear();
      uw.retro.clear();
      ((Map<UUID, Map<String, Integer>>)field(net.indcomplex.underworld.UwData.class, "standing").get(uw)).clear();
      ((Map<UUID, Map<String, Integer>>)field(net.indcomplex.underworld.UwData.class, "heat").get(uw)).clear();
      ((Map<UUID, Set<Integer>>)field(net.indcomplex.underworld.UwData.class, "known").get(uw)).clear();
      ((Map<UUID, CompoundTag>)field(net.indcomplex.underworld.UwData.class, "jobs").get(uw)).clear();
      field(net.indcomplex.underworld.UwData.class, "nextId").setInt(uw, 1);
   }

   static int hotCount(ServerPlayer p) {
      int n = 0;
      for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
         net.minecraft.world.item.ItemStack st = p.getInventory().getItem(i);
         if (net.indcomplex.underworld.Hot.is(st)) n += st.getCount();
      }
      return n;
   }

   static final class FenceSpec {
      String id;
      String faction;
      boolean hasFaction;
      int standing;
      final List<String[]> items = new ArrayList<>();
   }

   static FenceSpec fenceSpec(String id, String faction, boolean hasFaction, int standing, String... stacks) {
      FenceSpec spec = new FenceSpec();
      spec.id = id;
      spec.faction = faction;
      spec.hasFaction = hasFaction;
      spec.standing = standing;
      for (String stack : stacks) spec.items.add(stack.split(":", -1));
      return spec;
   }

   static class CapturePlayer extends FakePlayer {
      final List<String> chat = new ArrayList<>();
      final List<String> actionbar = new ArrayList<>();

      CapturePlayer(ServerLevel level, GameProfile profile) {
         super(level, profile);
      }

      @Override
      public void displayClientMessage(Component message, boolean actionBar) {
         (actionBar ? actionbar : chat).add(message.getString());
      }

      @Override
      public void sendSystemMessage(Component message) {
         chat.add(message.getString());
      }
   }

}
