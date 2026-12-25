package net.indcomplex.news;

import net.neoforged.neoforge.common.ModConfigSpec;

/** config/indcomplex-news.toml */
public final class NewsConfig {
    private NewsConfig() {}
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue BREAKING;
    public static final ModConfigSpec.IntValue MAX_STORIES;
    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("news");
        BREAKING = b.comment("Show a short BREAKING banner to every player when a big story hits (robberies, wars, orbital launches, crashes).")
                .define("breakingToasts", true);
        MAX_STORIES = b.comment("How many stories the world keeps.")
                .defineInRange("maxStories", 300, 50, 2000);
        b.pop();
        SPEC = b.build();
    }
    public static boolean breaking() { return !SPEC.isLoaded() || BREAKING.get(); }
    public static int max() { return SPEC.isLoaded() ? MAX_STORIES.get() : 300; }
}
