package icdump;

import java.io.PrintWriter;
import java.nio.file.*;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.indcomplex.core.Companies;
import net.indcomplex.economy.Prices;
import net.indcomplex.machine.*;
import net.indcomplex.metals.*;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/** Helper for the port, never shipped: prints what the original mod really registered, as tables in ./dump. */
@Mod("icdump")
public class IcDump {
   public IcDump() {
      NeoForge.EVENT_BUS.addListener((ServerStartedEvent e) -> {
         try {
            run(e.getServer().registryAccess(), e.getServer().overworld().enabledFeatures());
            System.out.println("ICDUMP ok");
         } catch (Throwable t) {
            t.printStackTrace();
            System.out.println("ICDUMP failed " + t);
         }
      });
   }

   interface Row<T> { Object[] of(T t) throws Exception; }

   static <T> void table(String name, String head, Iterable<T> all, Function<T, String> id, Row<T> row) throws Exception {
      int n = 0, bad = 0;
      try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(Path.of("dump", name + ".tsv")))) {
         w.print(head.replace(' ', '\t') + "\n");
         for (T t : all) {
            String key = id.apply(t);
            if (key == null) continue;
            Object[] cells;
            try {
               cells = row.of(t);
            } catch (Throwable x) {
               System.out.println("ICDUMP bad row " + name + " " + key + " " + x);
               bad++;
               continue;
            }
            w.print(cell(key) + "\t" + Arrays.stream(cells).map(c -> cell(c)).collect(Collectors.joining("\t")) + "\n");
            n++;
         }
      }
      System.out.println("ICDUMP " + name + " rows " + n + " bad " + bad);
   }

   static String cell(Object o) {
      if (o == null) return "";
      if (o instanceof Double || o instanceof Float) {
         String s = String.format(Locale.ROOT, "%.4f", ((Number) o).doubleValue()).replaceAll("0+$", "").replaceAll("\\.$", "");
         return s.equals("-0") ? "0" : s;
      }
      return o.toString().replaceAll("[\\t\\r\\n]+", " ").replace("indcomplex:", "");
   }

   /** Path of an id from the mod, or null for anything else. */
   static String ours(net.minecraft.resources.ResourceLocation r) {
      return r != null && r.getNamespace().equals("indcomplex") ? r.getPath() : null;
   }

   static String item(Item i) {
      return BuiltInRegistries.ITEM.getKey(i).toString();
   }

   static String shape(VoxelShape s) {
      if (s.isEmpty()) return "none";
      String t = s.toAabbs().stream().map(b -> cell(b.minX * 16) + "," + cell(b.minY * 16) + "," + cell(b.minZ * 16) + "," + cell(b.maxX * 16) + "," + cell(b.maxY * 16) + "," + cell(b.maxZ * 16)).collect(Collectors.joining("|"));
      return t.equals("0,0,0,16,16,16") ? "full" : t;
   }

   static <V extends Comparable<V>> String prop(Property<V> p) {
      return p.getName() + "=" + p.getPossibleValues().stream().map(p::getName).collect(Collectors.joining(","));
   }

   static <V extends Comparable<V>> String now(BlockState s, Property<V> p) {
      return p.getName() + "=" + p.getName(s.getValue(p));
   }

   /** Like the game: what the stack says, or else what its item does by itself, as armor. */
   static net.minecraft.world.item.component.ItemAttributeModifiers worn(ItemStack s) {
      var own = s.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, net.minecraft.world.item.component.ItemAttributeModifiers.EMPTY);
      return own.modifiers().isEmpty() ? s.getItem().getDefaultAttributeModifiers() : own;
   }

   /** What a tool may harvest: 1 stone, 2 iron, 3 diamond, 4 netherite. */
   static int tier(Tier t) {
      return List.of(BlockTags.INCORRECT_FOR_WOODEN_TOOL, BlockTags.INCORRECT_FOR_STONE_TOOL, BlockTags.INCORRECT_FOR_IRON_TOOL,
         BlockTags.INCORRECT_FOR_DIAMOND_TOOL, BlockTags.INCORRECT_FOR_NETHERITE_TOOL).indexOf(t.getIncorrectBlocksForDrops());
   }

   static String any(Ingredient in) {
      return Arrays.stream(in.getItems()).map(s -> item(s.getItem())).collect(Collectors.joining("/"));
   }

   @SuppressWarnings("unchecked")
   static void run(RegistryAccess reg, net.minecraft.world.flag.FeatureFlagSet flags) throws Exception {
      Files.createDirectories(Path.of("dump"));
      BlockPos o = BlockPos.ZERO;
      table("blocks", "id name class hardness resistance light tool needs_tool sound friction occludes shape collision properties default block_entity",
         BuiltInRegistries.BLOCK, b -> ours(BuiltInRegistries.BLOCK.getKey(b)), b -> {
            BlockState s = b.defaultBlockState();
            String tool = s.is(BlockTags.MINEABLE_WITH_PICKAXE) ? "pickaxe" : s.is(BlockTags.MINEABLE_WITH_AXE) ? "axe" : s.is(BlockTags.MINEABLE_WITH_SHOVEL) ? "shovel" : s.is(BlockTags.MINEABLE_WITH_HOE) ? "hoe" : "";
            tool += s.is(BlockTags.NEEDS_DIAMOND_TOOL) ? ":diamond" : s.is(BlockTags.NEEDS_IRON_TOOL) ? ":iron" : s.is(BlockTags.NEEDS_STONE_TOOL) ? ":stone" : "";
            Collection<Property<?>> ps = b.getStateDefinition().getProperties();
            String snd = BuiltInRegistries.SOUND_EVENT.getKey(s.getSoundType().getBreakSound()).getPath();
            return new Object[]{b.getName().getString(), b.getClass().getName().replace("net.minecraft.world.level.block.", "").replace("net.indcomplex.", ""), s.getDestroySpeed(EmptyBlockGetter.INSTANCE, o),
               b.getExplosionResistance(), s.getLightEmission(), tool, s.requiresCorrectToolForDrops(), snd, b.getFriction(), s.canOcclude(), shape(s.getShape(EmptyBlockGetter.INSTANCE, o)),
               shape(s.getCollisionShape(EmptyBlockGetter.INSTANCE, o)), ps.stream().map(p -> prop(p)).collect(Collectors.joining("|")), ps.stream().map(p -> now(s, p)).collect(Collectors.joining(",")), s.hasBlockEntity()};
         });

      CreativeModeTabs.tryRebuildTabContents(flags, true, reg);
      Map<Item, String> tabs = new HashMap<>();
      Map<Item, Item> after = new HashMap<>();
      for (CreativeModeTab t : BuiltInRegistries.CREATIVE_MODE_TAB) {
         String k = ours(BuiltInRegistries.CREATIVE_MODE_TAB.getKey(t));
         Item last = null;
         if (k != null) for (ItemStack s : t.getDisplayItems()) if (tabs.putIfAbsent(s.getItem(), k) == null) {
            after.put(s.getItem(), last);
            last = s.getItem();
         }
      }
      table("items", "id name class stack durability rarity tab block price category food attributes tool_speed tool_tier enchant armor repair fireproof after",
         BuiltInRegistries.ITEM, i -> ours(BuiltInRegistries.ITEM.getKey(i)), i -> {
            ItemStack s = new ItemStack(i);
            var food = s.get(DataComponents.FOOD);
            String id = item(i);
            boolean priced = Prices.priced(id);
            return new Object[]{i.getDescription().getString(), i.getClass().getName().replace("net.minecraft.world.item.", "").replace("net.indcomplex.", ""), s.getMaxStackSize(), s.getMaxDamage(), s.getRarity(), tabs.get(i),
               i instanceof BlockItem b ? BuiltInRegistries.BLOCK.getKey(b.getBlock()) : null, priced ? Prices.base(id) : null, priced ? Prices.cat(id) : null,
               food == null ? null : food.nutrition() + "," + cell(food.saturation()),
               worn(s).modifiers().stream().map(m -> m.attribute().unwrapKey().get().location().getPath() + "=" + cell(m.modifier().amount()) + ":" + m.slot().getSerializedName()).collect(Collectors.joining("|")),
               i instanceof TieredItem t ? t.getTier().getSpeed() : null, i instanceof TieredItem t ? tier(t.getTier()) : null, i.getEnchantmentValue(),
               i instanceof ArmorItem a ? a.getEquipmentSlot().getName() + "|" + ours(a.getMaterial().unwrapKey().get().location()) + "|" + a.getMaterial().value().equipSound().value().getLocation().getPath() : null,
               i instanceof TieredItem t ? any(t.getTier().getRepairIngredient()) : i instanceof ArmorItem a ? any(a.getMaterial().value().repairIngredient().get()) : null,
               s.has(DataComponents.FIRE_RESISTANT), after.get(i) == null ? null : item(after.get(i))};
         });

      table("entities", "id name category width height eye tracking interval fire_immune attributes",
         BuiltInRegistries.ENTITY_TYPE, t -> ours(BuiltInRegistries.ENTITY_TYPE.getKey(t)), t -> {
            String at = "";
            if (DefaultAttributes.hasSupplier(t)) {
               AttributeSupplier a = DefaultAttributes.getSupplier((EntityType<? extends LivingEntity>) t);
               at = BuiltInRegistries.ATTRIBUTE.holders().filter(h -> a.hasAttribute(h) && a.getBaseValue(h) != h.value().getDefaultValue() || a.hasAttribute(h) && h.equals(Attributes.MAX_HEALTH))
                  .map(h -> h.key().location().getPath() + "=" + cell(a.getBaseValue(h))).collect(Collectors.joining("|"));
            }
            return new Object[]{t.getDescription().getString(), t.getCategory(), t.getWidth(), t.getHeight(), t.getDimensions().eyeHeight(), t.clientTrackingRange(), t.updateInterval(), t.fireImmune(), at};
         });

      List<Object[]> shapeRows = new ArrayList<>();
      for (Block b : BuiltInRegistries.BLOCK) {
         if (ours(BuiltInRegistries.BLOCK.getKey(b)) == null) continue;
         List<BlockState> states = b.getStateDefinition().getPossibleStates();
         Set<String> outlines = new HashSet<>(), collisions = new HashSet<>();
         for (BlockState st : states) {
            outlines.add(shape(st.getShape(EmptyBlockGetter.INSTANCE, o)));
            collisions.add(shape(st.getCollisionShape(EmptyBlockGetter.INSTANCE, o)));
         }
         if (outlines.size() <= 1 && collisions.size() <= 1) continue;
         Collection<Property<?>> ps = b.getStateDefinition().getProperties();
         int idx = 0;
         for (BlockState st : states) {
            shapeRows.add(new Object[]{b, idx++, ps.stream().map(p -> now(st, p)).collect(Collectors.joining(",")),
               shape(st.getShape(EmptyBlockGetter.INSTANCE, o)), shape(st.getCollisionShape(EmptyBlockGetter.INSTANCE, o))});
         }
      }
      table("shapes", "id index state outline collision", shapeRows, r -> ours(BuiltInRegistries.BLOCK.getKey((Block) r[0])),
         r -> new Object[]{r[1], r[2], r[3], r[4]});

      table("jobs", "id output count kind tier ticks metal graded insert inputs", Jobs.all(), Job::id, j -> new Object[]{item(j.output().get()), j.outCount(), j.kind(), j.minTier(), j.ticks(),
         j.metal() == null ? null : j.metal().id, j.graded(), j.insertLevel(), j.inputs().stream().map(i -> i.count() + "*" + any(i.ingredient())).collect(Collectors.joining("|"))});
      table("machines", "id name kind tier width depth height speed price batch jobs", List.of(MachineType.values()), m -> m.id, m -> new Object[]{m.display, m.kind, m.tier, m.w, m.d, m.h, m.speed, m.price, m.batch,
         Jobs.forMachine(m).stream().map(Job::id).collect(Collectors.joining("|"))});
      table("smelting", "id furnace output count ticks inputs", Smelters.ALL, SmeltRecipe::id, r -> new Object[]{r.furnace(), item(r.output().get()), r.outCount(), r.ticks(), r.inputs().stream().map(i -> i.count + "*" + i.items().stream().map(IcDump::item).collect(Collectors.joining("/"))).collect(Collectors.joining("|"))});
      table("companies", "id data", Companies.ALL.entrySet(), Map.Entry::getKey, c -> new Object[]{c.getValue()});
      table("prices", "id price category", new TreeSet<>(Prices.allIds()), x -> x, x -> new Object[]{Prices.base(x), Prices.cat(x)});
   }
}
