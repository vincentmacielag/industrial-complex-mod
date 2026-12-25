package net.indcomplex.command;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Another module's own page on the Command Console (the data center will be the first). Register it at start-up; the page is shown
 * only when {@link #lines} returns something for the site. It must show only the site's own things.
 */
public interface SiteFeed {
    String title();
    List<String> lines(Site site);

    List<SiteFeed> ALL = new CopyOnWriteArrayList<>();
    static void register(SiteFeed feed) { ALL.add(feed); }
}
