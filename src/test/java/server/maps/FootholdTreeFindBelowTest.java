package server.maps;

import org.junit.jupiter.api.Test;
import provider.Data;
import provider.DataProvider;
import provider.DataProviderFactory;
import provider.DataTool;
import provider.wz.WZFiles;

import java.awt.Point;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The ground lookup answers exactly as the collect-and-sort one it replaced, on made-up and on real maps. */
class FootholdTreeFindBelowTest {
    private static final List<String> MAPS = List.of("Map/Map1/100000000.img", "Map/Map1/103000000.img",
            "Map/Map2/220000000.img", "Map/Map2/240010600.img", "Map/Map2/211040200.img", "Map/Map5/541000000.img");

    @Test
    void matchesTheOldLookupOnRandomFootholds() {
        Random random = new Random(20261222L);
        for (int map = 0; map < 60; map++) {
            List<Foothold> footholds = new ArrayList<>();
            int count = 1 + random.nextInt(120);
            for (int id = 1; id <= count; id++) {
                int x1 = random.nextInt(2_000) - 1_000;
                int y1 = random.nextInt(1_200) - 600;
                int x2 = random.nextInt(8) == 0 ? x1 : x1 + 1 + random.nextInt(300); // some walls
                int y2 = random.nextBoolean() ? y1 : y1 + random.nextInt(160) - 80;
                footholds.add(new Foothold(new Point(x1, y1), new Point(x2, y2), id));
            }
            compare(footholds, random, 1_000);
        }
    }

    @Test
    void matchesTheOldLookupOnRealMaps() {
        DataProvider maps = DataProviderFactory.getDataProvider(WZFiles.MAP);
        Random random = new Random(83L);
        for (String name : MAPS) {
            List<Foothold> footholds = new ArrayList<>();
            for (Data layer : maps.getData(name).getChildByPath("foothold")) {
                for (Data group : layer) {
                    for (Data foothold : group) {
                        footholds.add(new Foothold(
                                new Point(DataTool.getInt("x1", foothold), DataTool.getInt("y1", foothold)),
                                new Point(DataTool.getInt("x2", foothold), DataTool.getInt("y2", foothold)),
                                Integer.parseInt(foothold.getName())));
                    }
                }
            }
            assertTrue(footholds.size() > 20, name);
            compare(footholds, random, 20_000);
        }
    }

    private static void compare(List<Foothold> footholds, Random random, int lookups) {
        int left = footholds.stream().mapToInt(f -> Math.min(f.getX1(), f.getX2())).min().orElseThrow();
        int right = footholds.stream().mapToInt(f -> Math.max(f.getX1(), f.getX2())).max().orElseThrow();
        int top = footholds.stream().mapToInt(f -> Math.min(f.getY1(), f.getY2())).min().orElseThrow();
        int bottom = footholds.stream().mapToInt(f -> Math.max(f.getY1(), f.getY2())).max().orElseThrow();
        FootholdTree tree = new FootholdTree(new Point(left, top), new Point(right, bottom));
        OldTree old = new OldTree(new Point(left, top), new Point(right, bottom), 0);
        for (int i = 0; i < footholds.size(); i++) {
            tree.insert(footholds.get(i));
            old.insert(footholds.get(i));
            if (i == footholds.size() / 2) { // a lookup before the map is complete must not freeze what it saw
                tree.findBelow(new Point(left, top));
            }
        }
        for (int i = 0; i < lookups; i++) {
            Point p = random.nextInt(3) == 0
                    ? end(footholds.get(random.nextInt(footholds.size())), random)
                    : new Point(left - 20 + random.nextInt(right - left + 40), top - 50 + random.nextInt(bottom - top + 100));
            assertSame(old.findBelow(p), tree.findBelow(p), p::toString);
        }
    }

    /** On, just above or just below a foothold's end, where neighbours meet. */
    private static Point end(Foothold foothold, Random random) {
        int nudge = random.nextInt(3) - 1;
        return random.nextBoolean() ? new Point(foothold.getX1(), foothold.getY1() + nudge)
                : new Point(foothold.getX2(), foothold.getY2() + nudge);
    }

    /** The tree as it was up to ca4b57531: every match collected, sorted, and the first that lies below taken. */
    private static final class OldTree {
        private OldTree nw, ne, sw, se;
        private final List<Foothold> footholds = new ArrayList<>();
        private final Point p1;
        private final Point p2;
        private final Point center;
        private final int depth;

        OldTree(Point p1, Point p2, int depth) {
            this.p1 = p1;
            this.p2 = p2;
            this.depth = depth;
            center = new Point((p2.x - p1.x) / 2, (p2.y - p1.y) / 2);
        }

        void insert(Foothold f) {
            if (depth == 8 || (f.getX1() >= p1.x && f.getX2() <= p2.x && f.getY1() >= p1.y && f.getY2() <= p2.y)) {
                footholds.add(f);
                return;
            }
            if (nw == null) {
                nw = new OldTree(p1, center, depth + 1);
                ne = new OldTree(new Point(center.x, p1.y), new Point(p2.x, center.y), depth + 1);
                sw = new OldTree(new Point(p1.x, center.y), new Point(center.x, p2.y), depth + 1);
                se = new OldTree(center, p2, depth + 1);
            }
            if (f.getX2() <= center.x && f.getY2() <= center.y) {
                nw.insert(f);
            } else if (f.getX1() > center.x && f.getY2() <= center.y) {
                ne.insert(f);
            } else if (f.getX2() <= center.x && f.getY1() > center.y) {
                sw.insert(f);
            } else {
                se.insert(f);
            }
        }

        private void collect(Point p, List<Foothold> list) {
            for (Foothold foothold : footholds) {
                if (foothold.getX1() <= p.x && foothold.getX2() >= p.x) {
                    list.add(foothold);
                }
            }
            if (nw != null) {
                if (p.x <= center.x && p.y <= center.y) {
                    nw.collect(p, list);
                } else if (p.x > center.x && p.y <= center.y) {
                    ne.collect(p, list);
                } else if (p.x <= center.x && p.y > center.y) {
                    sw.collect(p, list);
                } else {
                    se.collect(p, list);
                }
            }
        }

        Foothold findBelow(Point p) {
            List<Foothold> matches = new ArrayList<>();
            collect(p, matches);
            matches.sort(Comparator.comparingDouble((Foothold foothold) -> footingY(foothold, p.x))
                    .thenComparingInt(Foothold::getId));
            for (Foothold fh : matches) {
                if (fh.isWall()) {
                    continue;
                }
                if (fh.getY1() == fh.getY2()) {
                    if (fh.getY1() >= p.y) {
                        return fh;
                    }
                    continue;
                }
                double s1 = Math.abs(fh.getY2() - fh.getY1());
                double s2 = Math.abs(fh.getX2() - fh.getX1());
                double s4 = Math.abs(p.x - fh.getX1());
                double alpha = Math.atan(s2 / s1);
                double beta = Math.atan(s1 / s2);
                double s5 = Math.cos(alpha) * (s4 / Math.cos(beta));
                int calcY = fh.getY2() < fh.getY1() ? fh.getY1() - (int) s5 : fh.getY1() + (int) s5;
                if (calcY >= p.y) {
                    return fh;
                }
            }
            return null;
        }

        private static double footingY(Foothold foothold, int x) {
            int dx = foothold.getX2() - foothold.getX1();
            return dx == 0 ? Double.POSITIVE_INFINITY
                    : foothold.getY1() + (double) (foothold.getY2() - foothold.getY1()) * (x - foothold.getX1()) / dx;
        }
    }
}
