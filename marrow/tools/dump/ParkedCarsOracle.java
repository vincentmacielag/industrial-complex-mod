package icdump;

import java.io.PrintWriter;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import net.indcomplex.cars.CarKind;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/**
 * Every place where a car is parked in the nations world, read from the server folder of SiteTour.java, with the car the original
 * puts there. The dealers' display cars are left out. Writes ./oracle/parked.tsv, which is data/move/parked.tsv.
 */
@Mod("icparked")
public class ParkedCarsOracle {
   public ParkedCarsOracle() { NeoForge.EVENT_BUS.addListener(this::started); }

   static Object of(Object o, String name) throws Exception { Field f = o.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(o); }

   void started(ServerStartedEvent e) {
      try {
         Class<?> cars = Class.forName("net.indcomplex.vehicles.ParkedCars"), data = Class.forName("net.indcomplex.vehicles.ParkedCars$Data"), spot = Class.forName("net.indcomplex.vehicles.ParkedCars$Spot");
         Method load = data.getDeclaredMethod("load", CompoundTag.class, HolderLookup.Provider.class), kind = cars.getDeclaredMethod("kindFor", spot), color = cars.getDeclaredMethod("colorFor", spot),
               hash = cars.getDeclaredMethod("hash", long.class, int.class);
         for (Method m : new Method[]{load, kind, color, hash}) m.setAccessible(true);
         CompoundTag tag = NbtIo.readCompressed(Path.of(System.getProperty("user.home"), "dev/indcomplex/orig38-sitetour/nations/data/indc_parked_cars.dat"), NbtAccounter.unlimitedHeap()).getCompound("data");
         Object d = load.invoke(null, tag, e.getServer().registryAccess());
         Files.createDirectories(Path.of("oracle"));
         int n = 0;
         try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(Path.of("oracle", "parked.tsv")))) {
            w.print("x\ty\tz\tyaw\tkind\tpaint\tfuel\n");
            for (Object s : ((Map<?, ?>) of(d, "byKey")).values()) {
               if (((String) of(s, "kind")).startsWith("display:")) continue;
               float fuel = 0.3f + 0.5f * ((Integer) hash.invoke(null, of(s, "key"), 3) % 100) / 100f;
               w.print(of(s, "x") + "\t" + of(s, "y") + "\t" + of(s, "z") + "\t" + of(s, "yaw") + "\tcar_" + ((CarKind) kind.invoke(null, s)).id + "\t" + color.invoke(null, s) + "\t" + fuel + "\n");
               n++;
            }
         }
         System.out.println("ICPARKED rows " + n);
         System.out.println("ICPARKED ok");
      } catch (Throwable t) {
         t.printStackTrace();
         System.out.println("ICPARKED failed " + t);
      }
      e.getServer().halt(false);
   }
}