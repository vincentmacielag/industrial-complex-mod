package net.indcomplex.naval;

import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Random;

/**
 * What the original's decks do to somebody's feet, written by calling DeckPhysics.resolve on ShipGeo's boxes. Needs no game:
 *   javac -cp MOD.jar;slf4j-api.jar -d OUT DeckOracle.java
 *   java -XX:+UnlockDiagnosticVMOptions -XX:-BytecodeVerificationRemote -cp OUT;MOD.jar;slf4j-api.jar net.indcomplex.naval.DeckOracle data/oracle/sea_decks.tsv
 * The deck height is asked for as DeckPhysics.tick does: no further out than the ends of the ship.
 * The container ship is left out: its stacks go by the number of the entity, ours by the one model there is.
 */
public class DeckOracle {
   public static void main(String[] a) throws Exception {
      Random r = new Random(5);
      try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(Path.of(a[0])))) {
         w.print("ship\tkind\tx\ty\tz\twas\trises\tstands\tout_x\tout_y\tout_z\thalf\ttop\tboxes\thigh\n");
         for (int k = 0; k < WarClass.values().length + 5; k++) {
            boolean war = k < WarClass.values().length;
            int stacks = k - WarClass.values().length;
            ShipGeo g = war ? ShipGeo.war(WarClass.values()[k]) : ShipGeo.freighter(stacks);
            float[][] boxes = g.solidsFor(0, 0, 0);
            for (int i = 0; i < 250; i++) {
               // half of them close to the top of something
               float[] b = boxes[r.nextInt(boxes.length)];
               double x = (r.nextDouble() * 2 - 1) * (g.halfAt(0) + 2), z = (r.nextDouble() * 2 - 1) * (g.halfLen + 2), y = r.nextDouble() * (g.maxY + 2) - 1;
               if (i % 2 == 0) { x = b[0] + r.nextDouble() * (b[3] - b[0]); z = b[2] + r.nextDouble() * (b[5] - b[2]); y = b[4] - r.nextDouble() * 0.9 + 0.2; }
               double rises = i % 3 == 0 ? 0 : r.nextDouble() - 0.5, was = y - rises;
               double[] p = {x, y, z};
               boolean stands = DeckPhysics.resolve(boxes, p, 0.3, 1.8, was, rises);
               w.print((war ? WarClass.values()[k].id : "freighter") + "\t" + (war ? 0 : stacks) + "\t" + x + "\t" + y + "\t" + z + "\t" + was + "\t" + rises + "\t" + (stands ? 1 : 0) + "\t"
                     + p[0] + "\t" + p[1] + "\t" + p[2] + "\t" + g.halfAt((float) z) + "\t" + g.top.at(Math.max(-g.halfLen, Math.min(g.halfLen, (float) z))) + "\t" + boxes.length + "\t" + g.maxY + "\n");
            }
         }
      }
   }
}
