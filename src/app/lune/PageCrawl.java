package app.lune;

import org.json.JSONObject;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** The progress of reading several pages of a list, without moving the tab out of place. The one that requests and receives the pages is ImagePicker. */
final class PageCrawl {
    /** Only so the device's memory can handle it; almost no search gets this far. */
    static final int BATCH = 30000;
    /** Posts per request to Danbooru, the most it accepts. */
    static final int LOT = 200;

    final Tab tab;
    final String host;
    final JSONObject rule;
    /** What the tab showed before. */
    final List<PageImage> base;
    /** The chosen range, in site pages; to 0: as far as there is. */
    final int from;
    final int to;
    /** Posts per page on Danbooru, read in batches of 200; 0 on the others, read page by page. */
    final int per;
    final int first;
    final Map<Integer, List<PageImage>> pages = new java.util.TreeMap<>();
    final Set<PageImage> seen = new java.util.HashSet<>();
    int next;
    /** Last batch to read, or 0 if it is not known yet. */
    int last;
    int flying;
    /** Pages that the site did not deliver. */
    final Set<Integer> lost = new java.util.TreeSet<>();
    /** Pages in a row with nothing new. */
    int dry;
    int limit = BATCH;
    boolean stopped;
    boolean sealed;

    PageCrawl(Tab tab, JSONObject rule, List<PageImage> base, int from, int to) {
        this.tab = tab;
        this.rule = rule;
        this.base = base;
        this.from = from;
        this.to = to;
        host = Tab.host(tab.url);
        per = rule.optInt("per");
        first = per > 0 ? (from - 1) * per / LOT + 1 : from;
        next = first;
        if (per > 0) {
            last = to > 0 ? Math.min(1000, (to * per + LOT - 1) / LOT) : 0;
            sealed = to > 0;
        } else {
            last = Math.max(first, to > 0 ? Math.min(to, rule.optInt("last")) : rule.optInt("last"));
        }
    }

    boolean hasNext() {
        return next == first || next <= last;
    }

    float part() {
        return last < first ? 0f : Math.min(1f, pages.size() / (float) (last - first + 1));
    }

    boolean active() {
        return flying > 0 || (!stopped && seen.size() < limit && hasNext());
    }

    boolean done() {
        return flying == 0 && !hasNext();
    }

    /** Flattened list of the pages, built bit by bit: joining N pages does not redo everything on every batch. */
    private final List<PageImage> flat = new java.util.ArrayList<>();
    private final Set<PageImage> flatSeen = new java.util.HashSet<>();
    private int flatNext;
    private boolean flatActive;
    private boolean flatBroken;

    /** Announces that the page came in or was replaced; a replacement over what was already in the list forces a redo. */
    void pageSet(int page, List<PageImage> list) {
        List<PageImage> old = pages.put(page, list);
        if (old != null && page < flatNext) {
            flatBroken = true;
        }
        if (!flatActive) {
            flatBroken = true;
        }
    }

    void clearPages() {
        pages.clear();
        flatBroken = true;
    }

    List<PageImage> flatList() {
        boolean act = active();
        if (flatBroken || act != flatActive) {
            flat.clear();
            flatSeen.clear();
            flatNext = first;
            flatBroken = false;
            flatActive = act;
            if (!act) {
                int lastKey = first - 1;
                for (Map.Entry<Integer, List<PageImage>> e : pages.entrySet()) {
                    addFlat(e.getValue());
                    lastKey = e.getKey();
                }
                flatNext = pages.isEmpty() ? first : lastKey + 1;
            }
        }
        if (act) {
            while (pages.containsKey(flatNext)) {
                addFlat(pages.get(flatNext));
                flatNext++;
            }
        }
        return flat;
    }

    private void addFlat(List<PageImage> list) {
        for (PageImage p : list) {
            if (flatSeen.add(p)) {
                flat.add(p);
            }
        }
    }
}
