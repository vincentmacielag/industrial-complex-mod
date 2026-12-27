package icdump;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeSet;
import java.util.LinkedHashMap;
import java.util.Set;
import net.indcomplex.core.Shops;
import net.indcomplex.core.Lanes;
import net.indcomplex.core.Companies;
import net.indcomplex.economy.CostFloor;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.indcomplex.economy.Catalog;
import net.indcomplex.economy.ContractBoard;
import net.indcomplex.economy.MarketEvents;
import net.indcomplex.economy.OrderPay;
import net.indcomplex.economy.Prices;
import net.indcomplex.economy.StockData;
import net.indcomplex.factions.Embassy;
import net.indcomplex.factions.Nation;
import net.indcomplex.licensing.Gate;
import net.indcomplex.material.Metal;
import net.indcomplex.ship.Reach;
import net.indcomplex.ship.Ship;
import net.indcomplex.shop.ShopServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import com.mojang.authlib.GameProfile;
import java.util.UUID;

/** Expected money-side values computed by the original mod on the VPS; tables in ./oracle/market_*.tsv. */
@Mod("icmarketoracle")
public class MarketOracle {
   static final Path OUT = Path.of("oracle");

   public MarketOracle() {
      NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
         try {
            run(e.getServer().overworld());
            stacks(e.getServer().overworld());
            tables(e.getServer().overworld());
            System.out.println("ICMARKETORACLE ok");
         } catch (Throwable t) {
            t.printStackTrace();
            System.out.println("ICMARKETORACLE failed " + t);
         }
      });
   }

   static String cell(Object o) {
      if (o == null) return "";
      if (o instanceof Double d) return Long.toString(Double.doubleToRawLongBits(d));

      return o.toString().replaceAll("[\\t\\r\\n]+", " ").replace("indcomplex:", "");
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

   static PrintWriter open(String name, String head) throws Exception {
      Files.createDirectories(OUT);
      PrintWriter w = new PrintWriter(Files.newBufferedWriter(OUT.resolve(name + ".tsv")));
      w.print(head.replace(' ', '\t') + "\n");
      return w;
   }

   @SuppressWarnings("unchecked")
   static void run(ServerLevel level) throws Exception {
      Files.createDirectories(OUT);
      long[] days = new long[]{0L, 1L, 7L};
      int[] qtys = new int[]{1, 16, 64};
      List<String> ids = new ArrayList<>(new TreeSet<>(Prices.allIds()));
      ids.removeIf(id -> !Prices.priced(id));
      List<String> sups = Catalog.suppliers();

      // Base price and category for every priced item.
      try (PrintWriter w = open("market_base", "id base category metal vanilla")) {
         for (String id : ids) {
            Metal m = Prices.metalOf(id);
            line(w, id, Prices.base(id), Prices.cat(id), m == null ? "" : m.id, Prices.vanillaValue(id));
         }
      }

      // Markup for every priced item and every supplier (day 0, including zero rows).
      try (PrintWriter w = open("market_markup", "id sup day markup")) {
         for (String id : ids) for (String sup : sups) line(w, id, sup, 0L, Catalog.markup(sup, id, 0L));
      }

      // Supplier quotes where markup > 0 on several days and quantities.
      try (PrintWriter w = open("market_quotes", "id sup day qty markup unit")) {
         for (long day : days) {
            for (String id : ids) {
               for (String sup : sups) {
                  double mk = Catalog.markup(sup, id, day);
                  if (mk > 0.0) {
                     for (int qty : qtys) line(w, id, sup, day, qty, mk, Catalog.unit(sup, id, day, qty));
                  }
               }
            }
         }
      }

      // Buyer bids and top bid for every priced item on several days.
      try (PrintWriter w = open("market_bids", "id day top_bid bids")) {
         for (long day : days) {
            for (String id : ids) {
               double top = Prices.topBid(id, day);
               List<Prices.Bid> bs = Prices.bids(id, day, ItemStack.EMPTY, "");
               StringBuilder sb = new StringBuilder();
               for (int i = 0; i < bs.size(); i++) {
                  Prices.Bid b = bs.get(i);
                  if (i > 0) sb.append('|');
                  sb.append(b.company()).append(':').append(b.unit()).append(':').append(cell(b.exact()));
               }
               line(w, id, day, top, sb.toString());
            }
         }
      }

      // Daily fluctuation for every priced item on several days.
      try (PrintWriter w = open("market_fluct", "id day sup rnd fluct")) {
         String sup = "skyline_metals";
         for (long day : new long[]{0L, 1L, 2L, 7L}) {
            for (String id : ids) line(w, id, day, sup, Prices.rnd(day, sup, id), Prices.fluct(day, sup, id));
         }
      }

      // Bulk discount.
      try (PrintWriter w = open("market_bulk", "qty value")) {
         for (int q = 0; q <= 130; q++) line(w, q, Prices.bulk(q));
      }

      // Wear for every damageable item and several damage values.
      try (PrintWriter w = open("market_wear", "item max_damage damage wear")) {
         for (Item it : BuiltInRegistries.ITEM) {
            if (!it.getDefaultInstance().isDamageableItem()) continue;
            ItemStack s = new ItemStack(it);
            int max = s.getMaxDamage();
            if (max <= 1) continue;
            String id = Prices.idOf(it);
            if (!Prices.priced(id)) continue;
            for (int d : new int[]{0, 1, max / 2, max - 1, max}) {
               s.setDamageValue(d);
               line(w, id, max, d, Prices.wear(s));
            }
         }
      }

      // Market events by day.
      try (PrintWriter w = open("market_events", "day type arg title")) {
         for (long day = 0L; day <= 60L; day++) {
            MarketEvents.Event ev = MarketEvents.startingOn(day);
            if (ev == null) line(w, day, -1, "", "");
            else line(w, day, ev.type().ordinal(), ev.arg(), ev.title());
         }
      }

      // Daily stock walk for the 16 listed companies.
      try (PrintWriter w = open("market_stocks", "day id price")) {
         StockData sd = new StockData();
         for (long day = 0L; day <= 10L; day++) {
            sd.newDay(level.getServer(), day, Map.of());
            for (String id : StockData.LISTED) line(w, day, id, sd.price(id));
         }
      }

      // Manufacturing licence prices computed by Embassy with citizen and non-citizen fake players.
      try (PrintWriter w = open("market_licences", "nation kind name price citizen_price")) {
         ServerPlayer plain = FakePlayerFactory.get(level,
            new GameProfile(UUID.nameUUIDFromBytes("market-oracle-plain".getBytes()), "OraclePlain"));
         ServerPlayer citizen = FakePlayerFactory.get(level,
            new GameProfile(UUID.nameUUIDFromBytes("market-oracle-citizen".getBytes()), "OracleCitizen"));
         Class<?> embC = Class.forName("net.indcomplex.factions.Embassy$Emb");
         Method embGet = embC.getDeclaredMethod("get", MinecraftServer.class);
         embGet.setAccessible(true);
         Object emb = embGet.invoke(null, level.getServer());
         Method embSec = embC.getDeclaredMethod("sec", String.class);
         embSec.setAccessible(true);
         net.minecraft.nbt.CompoundTag cit = (net.minecraft.nbt.CompoundTag)embSec.invoke(emb, "cit");
         List<String> nations = new ArrayList<>(Nation.ALL.keySet());
         nations.add("unknown_nation");
         for (String nation : nations) for (String kind : new String[]{"firearms", "ammo"}) {
            long base = Gate.price(kind, nation);
            cit.putString(citizen.getUUID().toString(), nation);
            ServerPlayer citizenPlayer = Nation.ALL.containsKey(nation) ? citizen : plain;
            line(w, nation, kind, Gate.licenseName(kind), Embassy.licencePrice(plain, nation, base),
                 Embassy.licencePrice(citizenPlayer, nation, base));
         }
      }

      // Staff role wages.
      try (PrintWriter w = open("market_wages", "role wage")) {
         for (String role : ShopServer.ROLES) line(w, role, ShopServer.wage(role));
      }

      // Freight quotes: fee, seconds, early bonus for several loads and distances.
      try (PrintWriter w = open("market_freight", "method items dist fee secs bonus ok")) {
         ServerPlayer fp = FakePlayerFactory.get(level, new GameProfile(UUID.nameUUIDFromBytes("market-oracle".getBytes()), "Oracle"));
         Class<?> routeC = Class.forName("net.indcomplex.ship.Ship$Route");
         Constructor<?> rc = routeC.getDeclaredConstructor(Reach.Place.class, Reach.Place.class, boolean.class, long.class);
         rc.setAccessible(true);
         Method optM = Ship.class.getDeclaredMethod("options", ServerPlayer.class, int.class, routeC, long.class, ServerLevel.class, BlockPos.class);
         optM.setAccessible(true);
         for (int n : new int[]{1, 64, 256}) for (int dist : new int[]{100, 1000, 2500}) {
            Object route = rc.newInstance(new Reach.Place(new BlockPos(0, 64, 0), "from"), new Reach.Place(new BlockPos(dist, 64, 0), "to"), true, 50_000L);
            try {
               List<Ship.Opt> os = (List<Ship.Opt>)optM.invoke(null, fp, n, route, 1_000_000_000L, level, new BlockPos(0, 64, 0));
               for (Ship.Opt o : os) line(w, o.key(), n, dist, o.fee(), o.secs(), o.bonus(), o.ok());
            } catch (Throwable t) {
               System.out.println("ICMARKETORACLE freight failed " + n + " " + dist + " " + t);
            }
         }
      }

      // Contract pay and deadlines from the private pool/make code.
      Class<?> contracts = Class.forName("net.indcomplex.economy.Contracts");
      Class<?> poolC = Class.forName("net.indcomplex.economy.Contracts$Pool");
      Field poolF = contracts.getDeclaredField("POOL"); poolF.setAccessible(true);
      Field quickF = contracts.getDeclaredField("QUICK"); quickF.setAccessible(true);
      Constructor<?> poolCtor = poolC.getDeclaredConstructor(String.class, int.class, int.class, String.class, int.class, int.class);
      poolCtor.setAccessible(true);
      Method makeM = contracts.getDeclaredMethod("make", Random.class, poolC, int.class, long.class, ContractBoard.class);
      makeM.setAccessible(true);
      List<Object> pools = (List<Object>)poolF.get(null);
      List<String> quicks = (List<String>)quickF.get(null);
      try (PrintWriter w = open("market_contracts", "source item lo hi issuer tier min_grade kind seed day kind_out tier_out min_grade_out qty budget close_in deliver_in rush launch_only")) {
         int pi = 0;
         for (Object pool : pools) {
            Method im = poolC.getDeclaredMethod("item"); im.setAccessible(true);
            Method lom = poolC.getDeclaredMethod("minQ"); lom.setAccessible(true);
            Method him = poolC.getDeclaredMethod("maxQ"); him.setAccessible(true);
            Method ism = poolC.getDeclaredMethod("issuer"); ism.setAccessible(true);
            Method tm = poolC.getDeclaredMethod("tier"); tm.setAccessible(true);
            Method gm = poolC.getDeclaredMethod("minGrade"); gm.setAccessible(true);
            String item = (String)im.invoke(pool);
            int lo = (Integer)lom.invoke(pool), hi = (Integer)him.invoke(pool), tier = (Integer)tm.invoke(pool), mg = (Integer)gm.invoke(pool);
            String issuer = (String)ism.invoke(pool);
            if (Prices.priced(item) && OrderPay.extra(item) <= 0.0 && OrderPay.shipFloor(item, lo) <= 0L) {
               for (long day : days) {
                  long now = day * 24000L;
                  long seed = 1000L + pi * 131L + day * 17L;
                  Random rnd = new Random(seed);
                  ContractBoard b = new ContractBoard();
                  b.nextId = 1;
                  ContractBoard.Contract c = (ContractBoard.Contract)makeM.invoke(null, rnd, pool, 0, now, b);
                  line(w, "bid", item, lo, hi, issuer, tier, mg, 0, seed, day, c.kind, c.tier, c.minGrade, c.qty, c.budget, c.closeAt - now, c.deliverBy - now, c.rush, c.launchOnly);
               }
            }
            pi++;
         }
         int qi = 0;
         for (String qp : quicks) {
            String item = Prices.ind(qp);
            if (!Prices.priced(item) || OrderPay.extra(item) > 0.0 || OrderPay.shipFloor(item, 1) > 0L) { qi++; continue; }
            long unit = Prices.base(item);
            int qMax = item.endsWith("cartridge_case") ? 48 : (unit <= 6L ? 20 : (unit <= 30L ? 10 : (unit <= 60L ? 6 : 4)));
            int lo = item.endsWith("cartridge_case") ? 16 : 2;
            String issuer = "meridian_motors";
            for (Object pool : pools) {
               Method im = poolC.getDeclaredMethod("item"); im.setAccessible(true);
               if (item.equals(im.invoke(pool))) {
                  Method ism = poolC.getDeclaredMethod("issuer"); ism.setAccessible(true);
                  issuer = (String)ism.invoke(pool);
                  break;
               }
            }
            Object pl = poolCtor.newInstance(item, lo, qMax, issuer, 0, -1);
            for (long day : days) {
               long now = day * 24000L;
               long seed = 90000L + qi * 173L + day * 19L;
               Random rnd = new Random(seed);
               ContractBoard b = new ContractBoard();
               b.nextId = 1;
               ContractBoard.Contract c = (ContractBoard.Contract)makeM.invoke(null, rnd, pl, 1, now, b);
               line(w, "quick", item, lo, qMax, issuer, 0, -1, 1, seed, day, c.kind, c.tier, c.minGrade, c.qty, c.budget, c.closeAt - now, c.deliverBy - now, c.rush, c.launchOnly);
            }
            qi++;
         }
      }
      // Export contracts are proven from Contracts.generate (the board refresh) in market_contracts_gen.
      // ---- Order rules data: pools, item rules, chains, ships, generated contracts ----
      Class<?> contractsC = Class.forName("net.indcomplex.economy.Contracts");
      Class<?> poolC2 = Class.forName("net.indcomplex.economy.Contracts$Pool");
      Field poolF2 = contractsC.getDeclaredField("POOL"); poolF2.setAccessible(true);
      Field quickF2 = contractsC.getDeclaredField("QUICK"); quickF2.setAccessible(true);
      Field exportsF2 = contractsC.getDeclaredField("EXPORTS"); exportsF2.setAccessible(true);
      List<Object> rawPools = (List<Object>)poolF2.get(null);
      List<String> rawQuicks = (List<String>)quickF2.get(null);
      List<Object[]> rawExports = (List<Object[]>)exportsF2.get(null);
      Method poolItem = poolC2.getDeclaredMethod("item"); poolItem.setAccessible(true);
      Method poolLo = poolC2.getDeclaredMethod("minQ"); poolLo.setAccessible(true);
      Method poolHi = poolC2.getDeclaredMethod("maxQ"); poolHi.setAccessible(true);
      Method poolIss = poolC2.getDeclaredMethod("issuer"); poolIss.setAccessible(true);
      Method poolTier = poolC2.getDeclaredMethod("tier"); poolTier.setAccessible(true);
      Method poolGrade = poolC2.getDeclaredMethod("minGrade"); poolGrade.setAccessible(true);
      Class<?> slotsC = Class.forName("net.indcomplex.economy.OrderSlots");
      Class<?> groupC = Class.forName("net.indcomplex.economy.OrderSlots$Group");
      Method groupM = slotsC.getDeclaredMethod("group", String.class); groupM.setAccessible(true);
      Method deliverM = slotsC.getDeclaredMethod("deliverable", String.class, groupC); deliverM.setAccessible(true);
      Method shipM = OrderPay.class.getDeclaredMethod("ship", String.class); shipM.setAccessible(true);
      Method chainM = OrderPay.class.getDeclaredMethod("chain", String.class); chainM.setAccessible(true);
      Method dockForM = OrderPay.class.getDeclaredMethod("dockFor", Class.forName("net.indcomplex.shipyard.ShipTypes$Type")); dockForM.setAccessible(true);
      Class<?> pharmaOrdersC = Class.forName("net.indcomplex.economy.PharmaOrders");
      Method medM = pharmaOrdersC.getDeclaredMethod("medicine", String.class); medM.setAccessible(true);
      Method cleanM = pharmaOrdersC.getDeclaredMethod("cleanRoom", String.class); cleanM.setAccessible(true);
      Method shipFloorM = OrderPay.class.getDeclaredMethod("shipFloor", String.class, int.class); shipFloorM.setAccessible(true);
      try (PrintWriter w = open("market_item_rules", "id group medicine cleanroom special ship payout floor1 dock_price bonus order_bonus extra sold_n deliverable")) {
         for (String id : ids) {
            Object g = groupM.invoke(null, id);
            String gs = g == null ? "" : ((Enum<?>)g).name();
            boolean deliver = g == null ? false : (Boolean)deliverM.invoke(null, id, g);
            Object ship = shipM.invoke(null, id);
            String sid = ""; long payout = 0; long floor1 = 0; long dockPrice = 0;
            if (ship != null) {
               sid = (String)ship.getClass().getMethod("id").invoke(ship);
               payout = (Long)ship.getClass().getMethod("payout").invoke(ship);
               floor1 = (Long)shipFloorM.invoke(null, id, 1);
               Object dock = dockForM.invoke(null, ship);
               if (dock != null) dockPrice = ((net.indcomplex.shipyard.DockDef)dock).price;
            }
            Set<?> ch = (Set<?>)chainM.invoke(null, id);
            long bonus = (Long)OrderPay.class.getDeclaredMethod("bonus", String.class).invoke(null, id);
            line(w, id, gs, medM.invoke(null, id), cleanM.invoke(null, id), OrderPay.special(id), sid, payout, floor1, dockPrice, bonus, OrderPay.orderBonus(id), OrderPay.extra(id), OrderPay.soldBy(id).size(), deliver);
         }
      }
      // Faction / nation shop factors sampled over days.
      try (PrintWriter w = open("market_faction_samples", "company item day seller buyer")) {
         for (Companies.Company co : Companies.ALL.values()) {
            if (co.kind() != Companies.Kind.FACTION) continue;
            Shops.Factor sf = Shops.SELLERS.get(co.id());
            Shops.Factor bf = Shops.BUYERS.get(co.id());
            if (sf == null && bf == null) continue;
            for (String id : ids) for (long day : new long[]{0L, 1L, 2L, 7L}) {
               double sv = sf == null ? 0.0 : sf.of(id, day);
               double bv = bf == null ? 0.0 : bf.of(id, day);
               if (sv != 0.0 || bv != 0.0) line(w, co.id(), id, day, sv, bv);
            }
         }
      }

      // Generated contracts: several days and board seed offsets.
      Method genM = contractsC.getDeclaredMethod("generate", net.minecraft.server.MinecraftServer.class, ContractBoard.class, long.class, int.class);
      genM.setAccessible(true);
      long worldSeed = level.getSeed();
      long nowGen = level.getGameTime();
      try (PrintWriter w = open("market_contracts_gen", "world_seed day start_id now id kind state qty min_grade tier issuer item budget close_in deliver_in rush launch_only bonus")) {
         for (long day : new long[]{0L, 1L, 7L, 13L, 29L}) {
            for (long start : new long[]{1L, 7919L, 50021L}) {
               ContractBoard b = new ContractBoard();
               b.nextId = (int)start;
               genM.invoke(null, level.getServer(), b, day, Integer.MAX_VALUE);
               for (ContractBoard.Contract c : b.contracts) {
                  line(w, worldSeed, day, start, nowGen, c.id, c.kind, c.state, c.qty, c.minGrade, c.tier, c.issuer, c.item, c.budget, c.closeAt - nowGen, c.deliverBy - nowGen, c.rush, c.launchOnly, OrderPay.orderBonus(c.item));
               }
            }
         }
      }
      System.out.println("ICMARKETORACLE pools=" + rawPools.size() + " quick=" + rawQuicks.size() + " exports=" + rawExports.size());

      // Supplier markup for days 1 and 7 (all positive rows; day 0 is in market_markup).
      try (PrintWriter w = open("market_markup_more", "id sup day markup")) {
         for (long day : new long[]{1L, 7L}) {
            for (String id : ids) for (String sup : sups) {
               double mk = Catalog.markup(sup, id, day);
               if (mk > 0.0) line(w, id, sup, day, mk);
            }
         }
      }

      // Price samples for package tests.
      String[][] samples = new String[][]{{"keystone_steel","steel_ingot"},{"keystone_steel","steel_plate"},{"keystone_steel","steel_block"},{"skyline_metals","aluminum_ingot"},{"skyline_metals","aluminum_plate"},{"skyline_metals","titanium_ingot"},{"skyline_metals","titanium_plate"},{"skyline_metals","inconel_ingot"},{"skyline_metals","inconel_plate"},{"skyline_metals","nickel_ingot"},{"skyline_metals","raw_bauxite"},{"bauxite_bay","raw_bauxite_block"},{"bauxite_bay","aluminum_block"},{"northfield_titanium","raw_titanium"},{"apex_superalloys","nickel_block"},{"sparrow_tooling","carbide_insert"},{"sparrow_tooling","ceramic_insert"},{"sparrow_tooling","cbn_insert"},{"sparrow_tooling","precision_kit"},{"sparrow_tooling","spring_kit"},{"sparrow_tooling","spindle_upgrade_1"},{"greenfield_farms","baguette"},{"greenfield_farms","bagel"},{"greenfield_farms","croissant"},{"greenfield_farms","donut"},{"greenfield_farms","coffee"},{"greenfield_farms","pretzel"},{"greenfield_farms","muffin"},{"stores_grocery","sandwich"},{"stores_grocery","pizza_slice"},{"stores_grocery","soda_can"},{"stores_grocery","canned_beans"}};
      try (PrintWriter w = open("market_samples", "sup item day qty unit")) {
         for (String[] sm : samples) { String iid = sm[1].contains(":") ? sm[1] : Prices.ind(sm[1]);
            for (long day : new long[]{0L, 3L, 9L, 17L, 25L, 77L}) for (int q : new int[]{1, 16, 64}) {
               line(w, sm[0], sm[1], day, q, Catalog.unit(sm[0], iid, day, q));
            }
         }
      }

      // Recipes and machined set for cost floor closure; cost floor values for verification.
      Method cfOf = CostFloor.class.getDeclaredMethod("of", String.class, long.class);
      cfOf.setAccessible(true);
      try (PrintWriter w = open("market_costfloor", "day id value")) {
         for (long day : days) {
            cfOf.invoke(null, "dirt", day);
            for (String id : ids) {
               double v = (Double)cfOf.invoke(null, id, day);
               if (v != 0.0) line(w, day, id, v);
            }
         }
      }
      Field machinedF = CostFloor.class.getDeclaredField("machined");
      machinedF.setAccessible(true);
      try (PrintWriter w = open("market_machined", "id")) {
         for (String id : (java.util.Set<String>)machinedF.get(null)) line(w, id);
      }

   }

   // ---- the package's input tables, written straight from the original's registries into ./market/*.tsv ----

   static Object hidden(String type, String name, Object... args) throws Exception {
      for (Method m : Class.forName(type).getDeclaredMethods()) {
         if (!m.getName().equals(name) || m.getParameterCount() != args.length) continue;
         boolean fits = true;
         for (int i = 0; i < args.length; i++) {
            Class<?> want = m.getParameterTypes()[i];
            fits &= want.isPrimitive() ? args[i] instanceof Number || args[i] instanceof Boolean : args[i] == null || want.isInstance(args[i]);
         }
         if (!fits) continue;
         m.setAccessible(true);
         return m.invoke(null, args);
      }
      throw new NoSuchMethodException(type + "." + name);
   }

   static Object field(String type, String name) throws Exception {
      Field f = Class.forName(type).getDeclaredField(name);
      f.setAccessible(true);
      return f.get(null);
   }

   static PrintWriter input(String name, String head) throws Exception {
      Files.createDirectories(Path.of("market"));
      PrintWriter w = new PrintWriter(Files.newBufferedWriter(Path.of("market", name + ".tsv")));
      w.print(head.replace(' ', '\t') + "\n");
      return w;
   }

   /** Numbers as plain text that reads back as the same double; false and 0 as an empty cell. */
   static void row(PrintWriter w, Object... cells) {
      for (int i = 0; i < cells.length; i++) if (cells[i] instanceof Double d) cells[i] = new java.math.BigDecimal(d).compareTo(java.math.BigDecimal.ZERO) == 0 ? "" : new java.math.BigDecimal(Double.toString(d)).toPlainString();
         else if (cells[i] instanceof Boolean b) cells[i] = b ? 1 : "";
         else if (cells[i] instanceof Number n && n.longValue() == 0) cells[i] = "";
      line(w, cells);
   }

   /** What shops ask at the cheapest, and what one real stack is worth: worn, graded, branded, bought at an old price, taken from an army. */
   static void stacks(ServerLevel level) throws Exception {
      List<String> ids = new ArrayList<>(new TreeSet<>(Prices.allIds()));
      ids.removeIf(id -> !Prices.priced(id));
      try (PrintWriter w = open("market_shop", "id day cheapest value sold counter")) {
         for (long day : new long[]{0L, 1L, 7L}) for (String id : ids)
            line(w, id, day, net.indcomplex.economy.PriceRules.cheapest(id, day), net.indcomplex.economy.PriceRules.value(id), net.indcomplex.economy.PriceRules.shopSells(id),
               day == 0 ? net.indcomplex.economy.PriceRules.counterPays(new ItemStack(Prices.item(id)), 2 * Prices.base(id)) : -1);
      }
      try (PrintWriter w = open("market_drop", "base drop")) {
         for (long base = 1; base < 20_000_000L; base = base * 3 / 2 + 1) line(w, base, net.indcomplex.economy.Saturation.drop(base));
      }
      try (PrintWriter w = open("market_stacks", "id damage grade inspected brand paid used army value counter bids")) {
         int n = 0;
         for (String id : ids) {
            ItemStack plain = new ItemStack(Prices.item(id));
            boolean machine = Prices.cat(id).equals(Prices.MACHINE);
            if (machine || Prices.path(id).startsWith("spindle_upgrade")) {
               stack(w, plain, 0, "", 0, false, false);
               stack(w, plain, 0, "", Long.MAX_VALUE, false, false);
               stack(w, plain, 0, "", Math.max(1, Prices.base(id) / 2), false, false);
            }
            if (machine) for (String brand : new String[]{"grindlow", "halvane", "quillon"}) stack(w, plain, 0, brand, Long.MAX_VALUE, false, false);
            if (Prices.path(id).matches("pickup_truck|forklift|apc")) for (boolean army : new boolean[]{false, true}) stack(w, plain, 0, "", 0, true, army);
            if (plain.getMaxDamage() > 1) stack(w, plain, plain.getMaxDamage() / 3, "", 0, false, false);
            if (net.indcomplex.economy.Contracts.graded(id) && n++ % 12 == 0) for (int grade = 0; grade < 3; grade++) for (boolean seen : new boolean[]{false, true}) {
               ItemStack s = plain.copy();
               s.set(net.indcomplex.machine.Machines.GRADE.get(), grade);
               s.set(net.indcomplex.machine.Machines.INSPECTED.get(), seen);
               stack(w, s, 0, "", 0, false, false);
            }
         }
      }
   }

   static void stack(PrintWriter w, ItemStack from, int damage, String brand, long paid, boolean used, boolean army) {
      ItemStack s = from.copy();
      String id = Prices.idOf(s.getItem());
      if (damage > 0) s.setDamageValue(damage);
      if (!brand.isEmpty()) s.set(net.indcomplex.machine.brand.Brands.BRAND.get(), brand);
      if (paid > 0) net.indcomplex.machine.ListPaid.stamp(s, paid);
      if (used) {
         net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
         tag.putInt("Hull", 1);
         if (army) tag.putBoolean("Army", true);
         s.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(tag));
      }
      Integer grade = s.get(net.indcomplex.machine.Machines.GRADE.get());
      Long stamped = s.get(net.indcomplex.machine.ListPaid.LIST_PAID.get());
      StringBuilder bids = new StringBuilder();
      for (Prices.Bid b : Prices.bids(id, 0L, s, "")) bids.append(bids.isEmpty() ? "" : "|").append(b.company()).append(':').append(b.unit()).append(':').append(cell(b.exact()));
      line(w, id, damage, grade == null ? -1 : grade, Boolean.TRUE.equals(s.get(net.indcomplex.machine.Machines.INSPECTED.get())), brand, stamped == null ? 0 : stamped, used, army,
         net.indcomplex.economy.PriceRules.value(s), net.indcomplex.economy.PriceRules.counterPays(s, 2 * Prices.base(id)), bids);
   }

   static final long[] SAMPLE = {0, 1, 2, 3, 7, 13, 29};

   @SuppressWarnings("unchecked")
   static void tables(ServerLevel level) throws Exception {
      String eco = "net.indcomplex.economy.";
      List<String> ids = new ArrayList<>(new TreeSet<>(Prices.allIds()));
      ids.removeIf(id -> !Prices.priced(id));
      Set<String> made = (Set<String>)field(eco + "CostFloor", "machined");
      Map<String, Long> asks = net.indcomplex.economy.PriceRules.ASKS;
      Map<String, Integer> daily = net.indcomplex.composites.CompShop.DAILY;
      try (PrintWriter w = input("items", "id name base category metal vanilla stack durability protect made ask fixed daily shop_sells sold group special ship launch_floor equipment_bonus order_bonus section satellite fab pay_factor basic graded machine_seconds rep_gate before")) {
         for (String id : ids) {
            Item it = Prices.item(id);
            Metal metal = Prices.metalOf(id);
            Object group = hidden(eco + "OrderSlots", "group", id);
            double factor = Math.max(net.indcomplex.aero.AeroPay.k(id), net.indcomplex.pharma.PharmaPay.k(id)) * net.indcomplex.pharmalab.PharmaLabPay.k(id);
            double value = id.startsWith("minecraft:") ? Prices.vanillaValue(id) : Prices.base(id);
            long before = net.indcomplex.machine.ListPaid.base(new ItemStack(it), Long.MAX_VALUE);
            boolean machine = net.indcomplex.clients.ClientMath.machineMade(id);
            row(w, id, it.getDescription().getString(), Prices.base(id), Prices.cat(id), metal == null ? "" : metal.id, Prices.vanillaValue(id),
               it.getDefaultMaxStackSize(), new ItemStack(it).getMaxDamage(), hidden(eco + "Prices", "protect", id, value), made.contains(id),
               asks.getOrDefault(id, 0L), Catalog.fixed(id), daily.getOrDefault(id, 0), net.indcomplex.economy.PriceRules.shopSells(id), !OrderPay.soldBy(id).isEmpty(),
               group, OrderPay.special(id), hidden(eco + "OrderPay", "ship", id) != null, OrderPay.shipFloor(id, 1), OrderPay.bonus(id), OrderPay.orderBonus(id),
               net.indcomplex.economy.ContractSections.of(id), hidden(eco + "Contracts", "satellite", id), net.indcomplex.economy.FabMade.item(id), factor == 1.0 ? 0.0 : factor,
               hidden(eco + "Contracts", "basic", id, 2), net.indcomplex.economy.Contracts.graded(id), machine ? net.indcomplex.clients.ClientMath.bottleneck(id) : 0.0,
               net.indcomplex.economy.JobGate.repFor(Prices.path(id)), before == Long.MAX_VALUE ? 0L : before);
         }
      }
      List<String> suppliers = Catalog.suppliers();
      Set<String> known = (Set<String>)field(eco + "EconData", "ONLINE_ONLY");
      List<String> listed = List.of(StockData.LISTED);
      int[] start = (int[])field(eco + "StockData", "START");
      Set<String> varying = new TreeSet<>();
      try (PrintWriter w = input("companies", "id name kind skin sells supplier online_known in_person seller ticker start");
           PrintWriter s = input("sells", "company item factor");
           PrintWriter b = input("buys", "company item factor")) {
         for (Companies.Company co : Companies.ALL.values()) {
            int stock = listed.indexOf(co.id());
            row(w, co.id(), co.name(), co.kind(), co.skin(), co.sells(), suppliers.contains(co.id()), known.contains(co.id()), Shops.IN_PERSON_ONLY.contains(co.id()),
               Shops.SELLERS.containsKey(co.id()), stock < 0 ? "" : StockData.TICKER[stock], stock < 0 ? 0 : start[stock]);
            if (co.kind() == Companies.Kind.FACTION) continue;
            for (String id : ids) {
               double sell = Catalog.markup(co.id(), id, 0), buy = (Double)hidden(eco + "Prices", "buyFactor", co, id, Prices.cat(id), id.startsWith("minecraft:"), 0L);
               boolean sellMoves = false, buyMoves = false;
               for (long day : SAMPLE) {
                  sellMoves |= Catalog.markup(co.id(), id, day) != sell;
                  buyMoves |= (Double)hidden(eco + "Prices", "buyFactor", co, id, Prices.cat(id), id.startsWith("minecraft:"), day) != buy;
               }
               if (sellMoves) varying.add("sells " + co.id());
               if (buyMoves) varying.add("buys " + co.id());
               if (sell > 0 && !sellMoves) row(s, co.id(), id, sell);
               if (buy > 0 && !buyMoves) row(b, co.id(), id, buy);
            }
         }
      }
      System.out.println("ICMARKETORACLE differ by day: " + varying);
      try (PrintWriter w = input("pools", "kind item lo hi issuer tier min_grade")) {
         for (Object pool : (List<Object>)field(eco + "Contracts", "POOL")) {
            Object[] cells = new Object[7];
            cells[0] = "bid";
            java.lang.reflect.RecordComponent[] parts = pool.getClass().getRecordComponents();
            for (int i = 0; i < parts.length; i++) {
               Method get = parts[i].getAccessor();
               get.setAccessible(true);
               cells[i + 1] = String.valueOf(get.invoke(pool));
            }
            line(w, cells);
         }
         for (String quick : (List<String>)field(eco + "Contracts", "QUICK")) line(w, "quick", quick, 0, 0, "", 0, -1);
         for (Object[] export : (List<Object[]>)field(eco + "Contracts", "EXPORTS")) line(w, "export", export[0], export[1], export[2], "bluewater_shipping", export[3], -1);
      }
      try (PrintWriter w = input("recipes", "out count ingredients")) {
         for (RecipeHolder<?> h : level.getServer().getRecipeManager().getRecipes()) {
            Recipe<?> r = h.value();
            if (r.isSpecial()) continue;
            ItemStack out;
            try { out = r.getResultItem(level.registryAccess()); } catch (Exception e) { continue; }
            if (out == null || out.isEmpty()) continue;
            List<String> parts = new ArrayList<>();
            for (Ingredient in : r.getIngredients()) if (!in.isEmpty())
               parts.add(String.join("|", java.util.Arrays.stream(in.getItems()).map(x -> Prices.idOf(x.getItem())).toList()));
            if (!parts.isEmpty()) line(w, Prices.idOf(out.getItem()), out.getCount(), String.join(";", parts));
         }
      }
      // The one job that makes each item, as the customer prices look it up.
      try (PrintWriter w = input("makes", "item count inputs")) {
         for (String id : ids) {
            net.indcomplex.machine.Job job = (net.indcomplex.machine.Job)hidden("net.indcomplex.clients.ClientMath", "jobFor", id);
            if (job == null) continue;
            List<String> parts = new ArrayList<>();
            for (net.indcomplex.machine.Job.Input in : job.inputs()) parts.add(in.count() + "*" + hidden("net.indcomplex.clients.ClientMath", "inputId", in));
            line(w, id, job.outCount(), String.join("|", parts));
         }
      }
   }
}