package icdump;

import com.mojang.authlib.GameProfile;
import java.io.PrintWriter;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.indcomplex.rides.CoasterCar;
import net.indcomplex.rides.CoasterLoopBlock;
import net.indcomplex.rides.CoasterPartBlock;
import net.indcomplex.rides.Rides;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Coaster cars of the original on real track, tick by tick; writes ./oracle/coaster_*.tsv. */
@Mod("iccoaster")
public class CoasterOracle {
   public CoasterOracle() { NeoForge.EVENT_BUS.addListener(this::started); }

   static final int Y = 200;
   static final List<Object[]> laid = new ArrayList<>(), ran = new ArrayList<>();

   void started(ServerStartedEvent e) {
      try {
         ServerLevel lv = e.getServer().overworld();
         System.out.println("ICCOASTER on " + Rides.on());
         curve();
         joints(lv);
         String circuit = "SSSSC" + "UUUUUUUU" + "F>FFFFF>" + "DDDDDDDD" + "FFO" + "FFFFFFFF" + "BB" + ">FFFFF>" + "FFFFFFF";
         run(lv, "ride", circuit, 2, 0, 1, true, 0, 700);
         run(lv, "train", circuit, 3, 0, 3, true, 2, 700);
         run(lv, "empty", circuit, 5, 0.1, 1, false, 0, 500);
         run(lv, "slow", "FFFFFFFFFFOFFFFFFFFFF", 6, 0.25, 1, false, 0, 90);
         run(lv, "back", "FFFFFFFFFFOFFFFFFFFFF", 15, -0.45, 1, false, 0, 110);
         run(lv, "valley", "FDDDDDFFFUUUUUF", 1, 0.05, 1, false, 0, 400);
         run(lv, "off", "FFFFFF", 3, 0.5, 1, false, 0, 60);
         run(lv, "left", "FFFFFFFF<FFFFFFFF", 2, 0.7, 2, false, 0, 60);
         RailOracleTable.write("coaster_track", "run x y z block shape facing", laid);
         RailOracleTable.write("coaster_run", "run tick car x y z vx vy vz yaw pitch bank looping", ran);
         System.out.println("ICCOASTER ok");
      } catch (Throwable t) {
         t.printStackTrace();
         System.out.println("ICCOASTER failed " + t);
      }
   }

   /** Pieces laid one after another at random; how each was laid, and how all lie at the end of their heap. */
   static void joints(ServerLevel lv) throws Exception {
      java.util.Random rnd = new java.util.Random(7);
      List<Object[]> put = new ArrayList<>(), lie = new ArrayList<>();
      for (int heap = 0; heap < 60; heap++) {
         List<BlockPos> all = new ArrayList<>();
         int n = 6 + rnd.nextInt(40), wide = 3 + rnd.nextInt(4), high = 1 + rnd.nextInt(3);
         for (int i = 0; i < n; i++) {
            BlockPos p = new BlockPos(rnd.nextInt(wide), Y + rnd.nextInt(high), rnd.nextInt(wide));
            if (all.contains(p)) continue;
            lv.getChunkAt(p);
            boolean part = rnd.nextInt(4) == 0, east = rnd.nextBoolean();
            RailShape first = east ? RailShape.EAST_WEST : RailShape.NORTH_SOUTH;
            BlockState s = part ? Rides.LIFT.get().defaultBlockState().setValue(CoasterPartBlock.SHAPE, first) : Rides.TRACK.get().defaultBlockState().setValue(RailBlock.SHAPE, first);
            lv.setBlock(p, s, 3);
            all.add(p);
            put.add(new Object[]{heap, p.getX(), p.getY(), p.getZ(), part, east});
         }
         for (BlockPos p : all) lie.add(new Object[]{heap, p.getX(), p.getY(), p.getZ(), shape(lv.getBlockState(p)).getSerializedName()});
         for (BlockPos p : all) lv.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
      }
      RailOracleTable.write("coaster_put", "heap x y z part east", put);
      RailOracleTable.write("coaster_lie", "heap x y z shape", lie);
   }

   static void curve() throws Exception {
      List<Object[]> out = new ArrayList<>();
      for (Direction d : List.of(Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST))
         for (int i = 0; i <= 40; i++) {
            double t = i / 40.0;
            Vec3 p = CoasterLoopBlock.point(d, t);
            out.add(new Object[]{d.get2DDataValue(), t, p.x, p.y, p.z, CoasterLoopBlock.pitch(t)});
         }
      RailOracleTable.write("coaster_loop", "facing t x y z pitch", out);
   }

   static RailShape shape(BlockState s) { return s.getValue(((BaseRailBlock)s.getBlock()).getShapeProperty()); }
   static RailShape along(Direction d) { return d.getAxis() == Direction.Axis.Z ? RailShape.NORTH_SOUTH : RailShape.EAST_WEST; }
   static RailShape up(Direction d) { return RailShape.valueOf("ASCENDING_" + d.name()); }
   static RailShape bend(Direction a, Direction b) {
      Direction ns = a.getAxis() == Direction.Axis.Z ? a : b, ew = ns == a ? b : a;
      return RailShape.valueOf(ns.name() + "_" + ew.name());
   }

   /** Lays pieces one after another, to the south first. F track, S station, C chain, B brake, O loop, U up on chain, D down, > < turns. */
   static List<BlockPos> lay(ServerLevel lv, String run, String pieces) {
      Map<BlockPos, BlockState> all = new LinkedHashMap<>();
      List<BlockPos> order = new ArrayList<>();
      BlockPos at = new BlockPos(0, Y, 0);
      Direction d = Direction.SOUTH;
      for (char c : pieces.toCharArray()) {
         Block b = switch (c) { case 'S' -> Rides.STATION.get(); case 'C', 'U' -> Rides.LIFT.get(); case 'B' -> Rides.BRAKE.get(); case 'O' -> Rides.LOOP.get(); default -> Rides.TRACK.get(); };
         if (c == 'D') at = at.below();
         RailShape s = along(d);
         Direction next = d;
         if (c == 'U') s = up(d);
         if (c == 'D') s = up(d.getOpposite());
         if (c == '>' || c == '<') { next = c == '>' ? d.getClockWise() : d.getCounterClockWise(); s = bend(d.getOpposite(), next); }
         BlockState st = b.defaultBlockState();
         st = b instanceof CoasterPartBlock ? st.setValue(CoasterPartBlock.SHAPE, s) : st.setValue(RailBlock.SHAPE, s);
         if (c == 'O') st = st.setValue(CoasterLoopBlock.FACING, Direction.SOUTH);
         all.put(at, st);
         order.add(at);
         if (c == 'U') at = at.above();
         d = next;
         at = at.relative(d);
      }
      for (int pass = 0; pass < 3; pass++) all.forEach((p, s) -> { lv.getChunkAt(p); lv.setBlock(p, s, 2); });
      all.forEach((p, s) -> {
         BlockState now = lv.getBlockState(p);
         if (now != s) System.out.println("ICCOASTER " + run + " " + p + " is " + now);
         laid.add(new Object[]{run, p.getX(), p.getY(), p.getZ(), BuiltInRegistries.BLOCK.getKey(now.getBlock()).getPath(),
            shape(now).getSerializedName(), now.getBlock() instanceof CoasterLoopBlock ? now.getValue(CoasterLoopBlock.FACING).getSerializedName() : ""});
      });
      return order;
   }

   static void run(ServerLevel lv, String name, String pieces, int start, double speed, int cars, boolean rider, int seat, int ticks) throws Exception {
      List<BlockPos> track = lay(lv, name, pieces);
      BlockPos on = track.get(start);
      CoasterCar front = Rides.CAR.get().create(lv);
      BlockState st = lv.getBlockState(on);
      double up = shape(st).isAscending() ? 0.5 : 0;
      front.setPos(on.getX() + 0.5, on.getY() + 0.0625 + up, on.getZ() + 0.5);
      lv.addFreshEntity(front);
      FakePlayer p = new FakePlayer(lv, new GameProfile(new UUID(9, name.hashCode()), "coaster_" + name));
      p.setPos(front.position());
      p.setYRot(0); p.setXRot(0); p.setYHeadRot(0);
      p.getAbilities().instabuild = true;
      Method couple = CoasterCar.class.getDeclaredMethod("couple", Player.class, ItemStack.class);
      couple.setAccessible(true);
      for (int i = 1; i < cars; i++) System.out.println("ICCOASTER " + name + " " + couple.invoke(front, p, new ItemStack(Rides.COASTER_CAR.get())));
      List<CoasterCar> all = new ArrayList<>(List.of(front));
      all.addAll(front.followers());
      if (rider) seat(all.get(seat), p);
      front.setDeltaMovement(0, 0, speed);
      for (int t = 0; t < ticks; t++) {
         p.zza = t >= 5 && t < 40 ? 1 : 0;
         for (CoasterCar c : all) { c.setOldPosAndRot(); c.tickCount++; c.tick(); }
         for (int i = 0; i < all.size(); i++) {
            CoasterCar c = all.get(i);
            Vec3 v = c.getDeltaMovement();
            ran.add(new Object[]{name, t, i, c.getX(), c.getY(), c.getZ(), v.x, v.y, v.z, c.rideYaw, c.ridePitch, c.bank, c.looping()});
         }
      }
      if (rider) { var f = Entity.class.getDeclaredField("passengers"); f.setAccessible(true); f.set(all.get(seat), com.google.common.collect.ImmutableList.of()); }
      for (CoasterCar c : all) c.discard();
      for (Entity x : lv.getEntitiesOfClass(CoasterCar.class, front.getBoundingBox().inflate(80))) x.discard();
      for (BlockPos q : track) lv.setBlock(q, Blocks.AIR.defaultBlockState(), 2);
   }

   /** The game does not let a stand-in player ride. */
   static void seat(CoasterCar c, FakePlayer p) throws Exception {
      var f = Entity.class.getDeclaredField("passengers");
      f.setAccessible(true);
      f.set(c, com.google.common.collect.ImmutableList.of(p));
      System.out.println("ICCOASTER rider " + (c.getFirstPassenger() == p) + " " + c.isVehicle());
   }

   /** Doubles and floats go out as their raw bits, as numbers. */
   static final class RailOracleTable {
      static String cell(Object o) {
         if (o instanceof Double d) return Long.toString(Double.doubleToRawLongBits(d));
         if (o instanceof Float f) return Long.toString(Float.floatToRawIntBits(f) & 0xffffffffL);
         if (o instanceof Boolean b) return b ? "1" : "0";
         return String.valueOf(o);
      }

      static void write(String name, String head, List<Object[]> rows) throws Exception {
         Files.createDirectories(Path.of("oracle"));
         try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(Path.of("oracle", name + ".tsv")))) {
            w.print(head.replace(' ', '\t') + "\n");
            for (Object[] r : rows) {
               StringBuilder b = new StringBuilder();
               for (int i = 0; i < r.length; i++) b.append(i > 0 ? "\t" : "").append(cell(r[i]));
               w.print(b + "\n");
            }
         }
         System.out.println("ICCOASTER " + name + " rows " + rows.size());
      }
   }
}
