/*
	This file is part of the OdinMS Maple Story Server
    Copyright (C) 2008 Patrick Huy <patrick.huy@frz.cc>
		       Matthias Butz <matze@odinms.de>
		       Jan Christian Meyer <vimes@odinms.de>

    This program is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as
    published by the Free Software Foundation version 3 as published by
    the Free Software Foundation. You may not use, modify or distribute
    this program under any other version of the GNU Affero General Public
    License.

    This program is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <http://www.gnu.org/licenses/>.
*/
package server.maps;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;

/**
 * @author Matze
 */
public class FootholdTree {
    private FootholdTree nw = null;
    private FootholdTree ne = null;
    private FootholdTree sw = null;
    private FootholdTree se = null;
    private final List<Foothold> footholds = new ArrayList<>();
    private final Point p1;
    private final Point p2;
    private final Point center;
    private int depth = 0;
    private static final int maxDepth = 8;
    private int maxDropX;
    private int minDropX;
    private boolean hasDropX; // the first foothold sets both bounds, so a map entirely on one side of x 0 isn't stretched to 0
    private int minimumZMass = -1;
    private volatile Columns columns; // of this node's footholds; made on the first lookup, dropped by an insert

    public FootholdTree(Point p1, Point p2) {
        this.p1 = p1;
        this.p2 = p2;
        center = new Point((p2.x - p1.x) / 2, (p2.y - p1.y) / 2);
    }

    public FootholdTree(Point p1, Point p2, int depth) {
        this.p1 = p1;
        this.p2 = p2;
        this.depth = depth;
        center = new Point((p2.x - p1.x) / 2, (p2.y - p1.y) / 2);
    }

    public void insert(Foothold f) {
        if (f.getZMass() >= 0 && (minimumZMass < 0 || f.getZMass() < minimumZMass)) {
            minimumZMass = f.getZMass();
        }
        if (depth == 0) {
            if (!hasDropX) {
                minDropX = maxDropX = f.getX1();
                hasDropX = true;
            }
            if (f.getX1() > maxDropX) {
                maxDropX = f.getX1();
            }
            if (f.getX1() < minDropX) {
                minDropX = f.getX1();
            }
            if (f.getX2() > maxDropX) {
                maxDropX = f.getX2();
            }
            if (f.getX2() < minDropX) {
                minDropX = f.getX2();
            }
        }
        if (depth == maxDepth ||
                (f.getX1() >= p1.x && f.getX2() <= p2.x &&
                        f.getY1() >= p1.y && f.getY2() <= p2.y)) {
            footholds.add(f);
            columns = null;
        } else {
            if (nw == null) {
                nw = new FootholdTree(p1, center, depth + 1);
                ne = new FootholdTree(new Point(center.x, p1.y), new Point(p2.x, center.y), depth + 1);
                sw = new FootholdTree(new Point(p1.x, center.y), new Point(center.x, p2.y), depth + 1);
                se = new FootholdTree(center, p2, depth + 1);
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
    }

    /**
     * This node's non-wall footholds by x: column {@code (x - left) >> COLUMN_SHIFT} holds every one that reaches into
     * it. Agents look for the ground hundreds of thousands of times a minute, and a town's top node alone holds
     * hundreds of footholds, of which a handful cross any one x.
     */
    private record Columns(int left, Foothold[][] columns) {
        private static final int COLUMN_SHIFT = 6;
        private static final Foothold[] NONE = {};

        static Columns of(List<Foothold> footholds) {
            List<Foothold> floors = footholds.stream()
                    .filter(foothold -> foothold.getX1() < foothold.getX2()).toList(); // no x lies on any other
            if (floors.isEmpty()) {
                return new Columns(0, new Foothold[0][]);
            }
            int left = floors.stream().mapToInt(Foothold::getX1).min().getAsInt();
            int right = floors.stream().mapToInt(Foothold::getX2).max().getAsInt();
            List<List<Foothold>> columns = new ArrayList<>();
            for (int column = 0; column <= (right - left) >> COLUMN_SHIFT; column++) {
                columns.add(new ArrayList<>());
            }
            for (Foothold floor : floors) {
                for (int column = (floor.getX1() - left) >> COLUMN_SHIFT; column <= (floor.getX2() - left) >> COLUMN_SHIFT; column++) {
                    columns.get(column).add(floor);
                }
            }
            return new Columns(left, columns.stream().map(column -> column.toArray(Foothold[]::new)).toArray(Foothold[][]::new));
        }

        Foothold[] at(int x) {
            int column = (x - left) >> COLUMN_SHIFT;
            return column < 0 || column >= columns.length ? NONE : columns[column];
        }
    }

    private Columns columns() {
        Columns current = columns;
        if (current == null) {
            current = Columns.of(footholds);
            columns = current;
        }
        return current;
    }

    private FootholdTree childAt(Point p) {
        if (nw == null) {
            return null;
        }
        if (p.x <= center.x) {
            return p.y <= center.y ? nw : sw;
        }
        return p.y <= center.y ? ne : se;
    }

    private Foothold findWallR(Point p1, Point p2) {
        Foothold ret;
        for (Foothold f : footholds) {
            if (f.isWall() && f.getX1() >= p1.x && f.getX1() <= p2.x &&
                    f.getY1() >= p1.y && f.getY2() <= p1.y) {
                return f;
            }
        }
        if (nw != null) {
            if (p1.x <= center.x && p1.y <= center.y) {
                ret = nw.findWallR(p1, p2);
                if (ret != null) {
                    return ret;
                }
            }
            if ((p1.x > center.x || p2.x > center.x) && p1.y <= center.y) {
                ret = ne.findWallR(p1, p2);
                if (ret != null) {
                    return ret;
                }
            }
            if (p1.x <= center.x && p1.y > center.y) {
                ret = sw.findWallR(p1, p2);
                if (ret != null) {
                    return ret;
                }
            }
            if ((p1.x > center.x || p2.x > center.x) && p1.y > center.y) {
                ret = se.findWallR(p1, p2);
                return ret;
            }
        }
        return null;
    }

    public Foothold findWall(Point p1, Point p2) {
        if (p1.y != p2.y) {
            throw new IllegalArgumentException();
        }
        return findWallR(p1, p2);
    }

    /** The highest floor at or below {@code p}, by its height at p.x; the lower id of two at one height. */
    public Foothold findBelow(Point p) {
        Foothold best = null;
        double bestY = 0;
        for (FootholdTree node = this; node != null; node = node.childAt(p)) {
            for (Foothold foothold : node.columns().at(p.x)) {
                if (foothold.getX1() > p.x || foothold.getX2() < p.x) {
                    continue;
                }
                double y = footingY(foothold, p.x);
                int order = best == null ? -1 : Double.compare(y, bestY);
                if ((order < 0 || order == 0 && foothold.getId() < best.getId()) && isAtOrBelow(foothold, y, p)) {
                    best = foothold;
                    bestY = y;
                }
            }
        }
        return best;
    }

    /** Whether a fall from {@code p} lands on it; {@code y} is its height at p.x, less than a pixel off the landing. */
    private static boolean isAtOrBelow(Foothold foothold, double y, Point p) {
        double drop = y - p.y;
        return drop > 2 || drop >= -2 && landingY(foothold, p.x) >= p.y;
    }

    /** The whole-pixel height a fall at {@code x} lands on, rounded as the client rounds it. */
    private static int landingY(Foothold fh, int x) {
        if (fh.getY1() == fh.getY2()) {
            return fh.getY1();
        }
        double s1 = Math.abs(fh.getY2() - fh.getY1());
        double s2 = Math.abs(fh.getX2() - fh.getX1());
        double s4 = Math.abs(x - fh.getX1());
        double alpha = Math.atan(s2 / s1);
        double beta = Math.atan(s1 / s2);
        double s5 = Math.cos(alpha) * (s4 / Math.cos(beta));
        return fh.getY2() < fh.getY1() ? fh.getY1() - (int) s5 : fh.getY1() + (int) s5;
    }

    private static double footingY(Foothold foothold, int x) {
        if (foothold.isWall()) return Double.POSITIVE_INFINITY;
        int dx = foothold.getX2() - foothold.getX1();
        if (dx == 0) return Double.POSITIVE_INFINITY;
        return foothold.getY1()
                + (double) (foothold.getY2() - foothold.getY1())
                * (x - foothold.getX1()) / dx;
    }

    public int getX1() {
        return p1.x;
    }

    public int getX2() {
        return p2.x;
    }

    public int getY1() {
        return p1.y;
    }

    public int getY2() {
        return p2.y;
    }

    public List<Foothold> getAllFootholds() {
        List<Foothold> result = new ArrayList<>();
        collectAll(result);
        return result;
    }

    private void collectAll(List<Foothold> result) {
        result.addAll(footholds);
        if (nw != null) {
            nw.collectAll(result);
            ne.collectAll(result);
            sw.collectAll(result);
            se.collectAll(result);
        }
    }

    public int getMaxDropX() {
        return maxDropX;
    }

    public int getMinDropX() {
        return minDropX;
    }

    public int getMinimumZMass() {
        return minimumZMass;
    }
}
