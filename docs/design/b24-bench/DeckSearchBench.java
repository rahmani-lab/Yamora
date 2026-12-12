import java.text.Normalizer;
import java.util.*;

/**
 * Reference measurement for the B2.4 search index and row model (desktop JVM; NOT the app). Compares:
 *  - NAIVE: every deck stores its full normalized path string (what "index the path" does naively);
 *  - PROPOSED: every deck stores only its own normalized name + a char->original index map; path matching is done by
 *    one iterative pre-order walk that carries, per query term, whether an ancestor already matched (a small stack of
 *    bitmasks), so no path is ever materialised. Display paths are built only for shown results, capped to
 *    first > ... > last two segments, plus the full path on demand for one result.
 * Also measures flattening visible rows (all expanded = worst case) and one collapse.
 */
public class DeckSearchBench {
    static int n; static int[] parent; static String[] name; static int[][] kids;

    static void chain(int depth) { n = depth; parent = new int[n]; name = new String[n];
        for (int i = 0; i < n; i++) { parent[i] = i - 1; name[i] = "Level " + i + (i % 97 == 0 ? " Vocabulary" : ""); } build(); }
    static void wide(int count) { n = count + 1; parent = new int[n]; name = new String[n]; parent[0] = -1; name[0] = "Root";
        for (int i = 1; i < n; i++) { parent[i] = 0; name[i] = "Deck " + i + (i % 97 == 0 ? " واژگان" : ""); } build(); }
    static void bushy(int count, int branch) { n = count; parent = new int[n]; name = new String[n]; parent[0] = -1; name[0] = "Root";
        for (int i = 1; i < n; i++) { parent[i] = (i - 1) / branch; name[i] = "Unit " + i + (i % 50 == 0 ? " Vocabulary" : ""); } build(); }
    static void build() { int[] c = new int[n]; for (int i = 0; i < n; i++) if (parent[i] >= 0) c[parent[i]]++;
        kids = new int[n][]; for (int i = 0; i < n; i++) kids[i] = new int[c[i]]; Arrays.fill(c, 0);
        for (int i = 0; i < n; i++) if (parent[i] >= 0) kids[parent[i]][c[parent[i]]++] = i; }

    // normalization: lower case, Arabic yeh/kaf -> Persian, ZWNJ and diacritics removed; keeps a map to original indices
    static final class Norm { final String text; final int[] orig; Norm(String t, int[] o) { text = t; orig = o; } }
    static Norm norm(String s) { StringBuilder b = new StringBuilder(s.length()); int[] o = new int[s.length()]; int k = 0;
        for (int i = 0; i < s.length(); i++) { char ch = s.charAt(i);
            if (ch == '‌' || (ch >= 'ً' && ch <= 'ٟ') || ch == 'ٰ') continue;
            if (ch == 'ي') ch = 'ی'; if (ch == 'ك') ch = 'ک';
            String d = Normalizer.normalize(String.valueOf(ch), Normalizer.Form.NFD);
            for (int j = 0; j < d.length(); j++) { char x = d.charAt(j); if (Character.getType(x) == Character.NON_SPACING_MARK) continue;
                b.append(Character.toLowerCase(x)); o[k++] = i; } }
        return new Norm(b.toString(), Arrays.copyOf(o, k)); }
    static String normQ(String s) { return norm(s).text; }

    static long used() { for (int i = 0; i < 3; i++) System.gc(); Runtime r = Runtime.getRuntime(); return r.totalMemory() - r.freeMemory(); }

    // ---------- PROPOSED
    static Norm[] idx;
    static long buildProposed() { long t = System.nanoTime(); idx = new Norm[n]; for (int i = 0; i < n; i++) idx[i] = norm(name[i]); return System.nanoTime() - t; }
    /** every term must match the deck's own name or an ancestor's; iterative pre-order with a bitmask stack */
    static List<Integer> searchProposed(String query) {
        String[] terms = Arrays.stream(query.trim().split("\\s+")).map(DeckSearchBench::normQ).toArray(String[]::new);
        int all = (1 << terms.length) - 1; List<Integer> out = new ArrayList<>();
        int[] stack = new int[n], mask = new int[n]; int sp = 0;
        for (int i = n - 1; i >= 0; i--) if (parent[i] < 0) { stack[sp] = i; mask[sp++] = 0; }
        while (sp > 0) { int d = stack[--sp]; int m = mask[sp]; int own = 0;
            for (int k = 0; k < terms.length; k++) if (idx[d].text.contains(terms[k])) own |= 1 << k;
            if (own != 0 && (m | own) == all) out.add(d);        // the deck itself matches at least one term; all terms covered by it + ancestors
            for (int c = kids[d].length - 1; c >= 0; c--) { stack[sp] = kids[d][c]; mask[sp++] = m | own; } }
        return out; }
    static int[] root, depthOf;
    static void prepRoots() { root = new int[n]; depthOf = new int[n]; for (int i = 0; i < n; i++) { int p = parent[i]; root[i] = p < 0 ? i : root[p]; depthOf[i] = p < 0 ? 0 : depthOf[p] + 1; } }
    static String displayPath(int d) { // first > ... > grandparent > parent : O(1) segments
        int p = parent[d]; if (p < 0) return ""; int gp = parent[p];
        if (gp < 0) return name[p]; if (root[d] == gp) return name[gp] + " › " + name[p];
        return name[root[d]] + (parent[gp] >= 0 ? " › … › " : " › ") + name[gp] + " › " + name[p]; }
    static String fullPath(int d) { ArrayDeque<String> s = new ArrayDeque<>(); for (int p = parent[d]; p >= 0; p = parent[p]) s.addFirst(name[p]); return String.join(" › ", s); }

    // ---------- NAIVE
    static String[] paths;
    static long buildNaive(long budgetChars) { long t = System.nanoTime(); paths = new String[n]; long chars = 0;
        for (int i = 0; i < n; i++) { String own = normQ(name[i]); paths[i] = parent[i] < 0 ? own : paths[parent[i]] + " › " + own; chars += paths[i].length();
            if (chars > budgetChars) { paths = null; return -1; } }
        return System.nanoTime() - t; }

    // ---------- rows
    static int flatten(BitSet expanded, int[] out) { int[] stack = new int[n]; int sp = 0, k = 0;
        for (int i = n - 1; i >= 0; i--) if (parent[i] < 0) stack[sp++] = i;
        while (sp > 0) { int d = stack[--sp]; out[k++] = d; if (expanded.get(d)) for (int c = kids[d].length - 1; c >= 0; c--) stack[sp++] = kids[d][c]; }
        return k; }

    static String ms(long ns) { return String.format("%.2f ms", ns / 1e6); }

    static void run(String label) {
        prepRoots();
        long m0 = used(); long tb = buildProposed(); long m1 = used();
        // warm-up then measure searches
        for (int w = 0; w < 5; w++) { searchProposed("vocab"); searchProposed("level 9 vocabulary"); }
        String[] qs = {"vocab", "vocabulary", "unit 1 vocab", "zzx", "واژگان", "level 9 vocab"};
        long worst = 0; int hits = 0; for (String q : qs) { long t = System.nanoTime(); List<Integer> r = searchProposed(q); long dt = System.nanoTime() - t; worst = Math.max(worst, dt); hits += r.size(); }
        long tp = System.nanoTime(); List<Integer> r = searchProposed("vocabulary"); int shown = Math.min(50, r.size()); long len = 0;
        for (int i = 0; i < shown; i++) len += displayPath(r.get(i)).length(); long tpd = System.nanoTime() - tp;
        int deepest = 0; for (int i = 0; i < n; i++) if (depthOf[i] > depthOf[deepest]) deepest = i;
        long tf = System.nanoTime(); String fp = fullPath(deepest); long tfd = System.nanoTime() - tf;
        BitSet all = new BitSet(n); all.set(0, n); int[] out = new int[n];
        for (int w = 0; w < 3; w++) flatten(all, out);
        long te = System.nanoTime(); int rows = flatten(all, out); long ted = System.nanoTime() - te;
        BitSet one = (BitSet) all.clone(); one.clear(root[deepest] == deepest ? 0 : kids[root[deepest]].length > 0 ? kids[root[deepest]][0] : 0);
        long tc = System.nanoTime(); int rows2 = flatten(one, out); long tcd = System.nanoTime() - tc;
        idx = null; long m2 = used();
        long tn = buildNaive(400_000_000L); long m3 = used(); String naive = tn < 0 ? "ABORTED (> 400 M path chars)" : ms(tn) + ", " + ((m3 - m2) >> 20) + " MB";
        paths = null;
        System.out.printf("%-34s decks=%-6d maxDepth=%-6d | index %s, ~%d MB | worst search %s (%d hits over %d queries) | 50 display paths %s | full path of deepest (%d chars) %s | flatten all-expanded %d rows %s | after one collapse %d rows %s | NAIVE full-path index %s%n",
            label, n, depthOf[deepest], ms(tb), Math.max(0, (m1 - m0) >> 20), ms(worst), hits, qs.length, ms(tpd), fp.length(), ms(tfd), rows, ms(ted), rows2, ms(tcd), naive);
    }

    public static void main(String[] a) {
        chain(1_000); run("chain, depth 1,000");
        chain(10_000); run("chain, depth 10,000");
        chain(50_000); run("chain, depth 50,000");
        wide(50_000); run("wide, 50,000 siblings");
        bushy(20_000, 5); run("bushy, 20,000 (branching 5)");
        bushy(100_000, 20); run("bushy, 100,000 (branching 20)");
    }
}
