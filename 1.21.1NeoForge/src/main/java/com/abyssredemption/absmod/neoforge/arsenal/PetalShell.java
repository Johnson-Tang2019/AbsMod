package com.abyssredemption.absmod.neoforge.arsenal;

import com.tacz.guns.client.model.bedrock.BedrockModel;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

/**
 * Loft the illustrated contours into independent, closed cross sections. The control points below
 * use pixels of daydream.png and moonlight.png. Front and back share the same illustration.
 * The return faces use the pearlescent trim sheet packed underneath it. No generated colour fills.
 */
public final class PetalShell {
    private static final double UNIT = 45;
    private static final double PI = Math.PI;
    private static final double OPTIC_Y = 3.45;
    private static final double EYE = 9.12;
    private static final int PAINT = 0, PEARL = 1, ROSE = 2, GOLD = 3, GLASS = 4, SHADOW = 5, GEM = 6;
    private final Map<String, List<PetalMesh>> surfaces = new LinkedHashMap<>();
    private final Map<String, List<PetalMesh>> aligned = new LinkedHashMap<>();
    private String bone;
    private double pivotX, pivotY, pivotZ;

    private PetalShell() {}

    private static final class Library {
        private static final PetalShell BODY = new PetalShell().body();
        private static final PetalShell OPTIC = new PetalShell().optic();
        private static final PetalShell[] TIERS = tiers();

        private static PetalShell[] tiers() {
            var layers = new PetalShell[9];
            for (int i = 0; i < layers.length; ++i) layers[i] = new PetalShell().decoration(i + 1);
            return layers;
        }
    }

    /** Installed once per freshly loaded skeleton, regardless of entity, hand or reload source. */
    public static void bind(BedrockModel rig) {
        if (rig.getNode("absmod_pearl_loft") != null) {
            Library.BODY.install(rig);
            for (int i = 1; i <= 9; i++) {
                if (rig.getNode("absmod_tier_" + i) != null) {
                    for (int tier = 0; tier < i; ++tier) Library.TIERS[tier].install(rig);
                    break;
                }
            }
        } else if (rig.getNode("absmod_opal_loft") != null) {
            Library.OPTIC.install(rig);
        }
    }

    private void install(BedrockModel rig) {
        surfaces.forEach((name, parts) -> {
            BedrockPart node;
            if (name.equals("reflection") || name.equals("reticle")) {
                node = new PetalLens(name, name.equals("reticle"));
                rig.getNode("absmod_opal_loft").addChild(node);
            } else {
                node = rig.getNode(name);
            }
            if (node == null) throw new IllegalArgumentException("Missing Petalweaver bone " + name);
            if (aligned.containsKey(name)) {
                PetalLens normal = new PetalLens("whole", false);
                normal.cubes.addAll(parts);
                PetalLens focused = new PetalLens("below_aperture", true);
                focused.cubes.addAll(aligned.get(name));
                node.addChild(normal);
                node.addChild(focused);
            } else {
                node.cubes.addAll(parts);
            }
        });
    }

    private void bone(String name, double x, double y, double z) {
        bone = name;
        pivotX = x;
        pivotY = y;
        pivotZ = z;
    }

    private void patch(int nx, int ny, boolean wrap, boolean reverse, PetalMesh.Surface sampler) {
        var surface = new PetalMesh(nx, ny, wrap, reverse, sampler);
        surfaces.computeIfAbsent(bone, key -> new ArrayList<>()).add(surface);
        if (!bone.equals("reflection") && !bone.equals("reticle") && !bone.equals("absmod_opal_loft")) {
            aligned.computeIfAbsent(bone, key -> new ArrayList<>()).add(surface.belowLens(pivotY, pivotZ));
        }
    }

    private PetalMesh.Point point(double x, double y, double z, double u, double v) {
        return new PetalMesh.Point(x - pivotX, pivotY - y, z - pivotZ, u, v);
    }

    private static double u(int tile, double s) {
        return switch (tile) {
            case GLASS -> 11 + 602*s;
            case GOLD -> 8 + 141*s;
            case ROSE -> 168 + 136*s;
            case SHADOW -> 318 + 38*s;
            case GEM -> 644 + 585*s;
            default -> 656 + 575*s;
        };
    }

    private static double v(int tile, double t) {
        return (tile == GLASS || tile == PEARL ? 736 : 1365) + 589*t;
    }

    private static double curve(double value, double exponent) {
        return Math.copySign(Math.pow(Math.abs(value) < 1e-10 ? 0 : Math.abs(value), exponent), value);
    }

    private static double mix(double a, double b, double t) {
        return a + (b - a) * t;
    }

    private static double spline(double[] points, int stride, int axis, double t) {
        int last = points.length / stride - 1;
        double step = t * last;
        int i = Math.min(last - 1, (int) step);
        double f = step - i;
        double a = points[Math.max(0, i-1) * stride + axis];
        double b = points[i * stride + axis];
        double c = points[(i+1) * stride + axis];
        double d = points[Math.min(last, i+2) * stride + axis];
        return b + .5*f*(c - a + f*(2*a - 5*b + 4*c - d + f*(3*(b - c) + d - a)));
    }

    // Each station is a pair of opposing rails followed by the local depth radius.
    private void sweep(double offset, double exponent, int face, int rim, double... rails) {
        if (rails.length < 10 || rails.length % 5 != 0) throw new IllegalArgumentException("Paired rail coordinates");
        int rows = (rails.length / 5 - 1) * 3;
        for (int side = 0; side < (offset == 0 ? 1 : 2); ++side) {
            double center = side == 0 ? offset : -offset;
            for (int q = 0; q < 4; ++q) {
                int section = q;
                boolean painted = q % 2 == 0;
                double half = painted ? 1.11 : PI/2 - 1.11;
                int tile = painted ? face : rim;
                patch(rows, painted ? 8 : 4, false, false, (t, f) -> {
                    double ax = spline(rails, 5, 0, t), ay = spline(rails, 5, 1, t);
                    double bx = spline(rails, 5, 2, t), by = spline(rails, 5, 3, t);
                    double radius = Math.max(.1, spline(rails, 5, 4, t));
                    double angle = section*PI/2 + half*(f*2 - 1);
                    double depth = center + radius * curve(Math.cos(angle), exponent);
                    double fraction = .5 + .5*curve(Math.sin(angle), exponent);
                    double x = mix(ax, bx, fraction), y = mix(ay, by, fraction);
                    double uvX = tile == PAINT ? x : u(tile, f);
                    double uvY = tile == PAINT ? y : v(tile, t);
                    return point(depth / UNIT, 7.5 - (y - 340) / UNIT, (x - 1422) / UNIT, uvX, uvY);
                });
            }
        }
    }

    // Simplified rail notation for horizontal sections: station, upper edge, lower edge, depth radius.
    private void shell(double depth, int trim, double... profile) {
        if (profile.length % 4 != 0) throw new IllegalArgumentException("Profile coordinates");
        double[] rails = new double[profile.length / 4 * 5];
        for (int i = 0, j = 0; i < profile.length; i += 4, j += 5) {
            rails[j] = rails[j+2] = profile[i];
            rails[j+1] = profile[i+1];
            rails[j+3] = profile[i+2];
            rails[j+4] = profile[i+3];
        }
        sweep(depth, .62, PAINT, trim, rails);
    }

    private PetalShell body() {
        bone("absmod_pearl_loft", 0, 0, 0);
        // Pearl spine from the crystal tip into the bridge over the grip.
        shell(0, PEARL,
                8,322,324,1, 18,308,340,15, 80,294,351,27, 144,285,357,35, 210,299,347,26,
                371,300,344,23, 518,300,344,24, 603,298,365,34, 658,282,371,41,
                734,275,382,46, 826,273,397,48, 980,272,413,51, 1100,272,418,54,
                1220,270,417,57, 1316,266,426,59, 1390,265,433,58, 1490,264,404,55,
                1580,268,389,51, 1642,278,375,43, 1680,301,356,32, 1708,317,343,3);
        shell(0, GOLD, 9,322,327,1, 39,303,344,24, 90,289,357,34, 117,284,362,39,
                151,281,361,44, 196,289,354,35, 234,304,343,25, 266,325,327,1);
        // The separate feather vanes curl under the fore-end and taper in all three axes.
        shell(22, GOLD, 528,387,389,1, 544,351,382,10, 589,346,390,17, 653,344,393,21,
                746,344,368,25, 860,352,354,1);
        shell(32, PEARL, 582,438,440,1, 615,406,427,10, 668,385,428,17, 779,342,422,23,
                853,351,398,22, 960,364,366,1);
        shell(33, PEARL, 673,429,431,1, 721,413,441,10, 797,370,435,21, 881,356,406,24, 995,351,355,1);
        shell(31, GOLD, 775,442,444,1, 818,411,438,12, 882,383,411,22, 984,341,390,26,
                1070,327,345,26, 1150,321,324,1);
        shell(36, PEARL, 898,406,409,1, 967,382,418,18, 1063,342,389,25,
                1098,333,363,22, 1191,332,334,1);
        shell(36, ROSE, 1069,376,380,1, 1111,349,375,16, 1168,339,361,25, 1243,357,360,2);
        // Carved shoulder bow. A continuous swept return encloses a true open cavity.
        shell(0, PEARL, 1583,307,311,2, 1627,282,372,40, 1680,304,391,44, 1744,308,422,38,
                1810,307,410,36, 1880,305,366,32, 1955,286,351,32, 2018,282,359,43,
                2090,271,400,51, 2154,293,355,29, 2165,320,323,2);
        sweep(0, .7, PAINT, PEARL,
                1656,351, 1646,360, 4,  1720,361, 1697,409, 29,  1770,429, 1724,455, 30,
                1802,469, 1782,491, 24,  1879,506, 1866,550, 27,  1978,509, 1962,551, 37,
                2060,493, 2031,587, 44,  2106,472, 2090,563, 23);
        sweep(0, .55, PAINT, GOLD,
                2146,290, 2032,310, 36,  2165,324, 1998,347, 51,  2131,411, 2044,397, 55,
                2117,475, 2036,465, 53,  2118,546, 1999,509, 56,  2119,573, 2006,553, 48,
                2099,594, 2037,593, 37,  2077,610, 2054,610, 15,  2063,613, 2062,613, 1);
        // Pink padded grip, recessed trigger, and two slender guards.
        sweep(0, .74, PAINT, PEARL,
                1564,345, 1457,358, 36,  1584,416, 1509,415, 44,  1638,489, 1541,486, 46,
                1673,548, 1567,548, 44,  1694,603, 1584,630, 48,  1697,615, 1586,661, 39,
                1641,635, 1628,640, 1);
        sweep(0, .8, PAINT, GOLD,
                1385,389, 1352,419, 18, 1416,428, 1383,456, 19, 1417,475, 1400,491, 15,
                1468,482, 1465,496, 13, 1524,470, 1520,492, 17, 1544,459, 1540,486, 7);
        sweep(0, .81, PAINT, GOLD, 1493,414, 1473,412, 8, 1497,441, 1482,442, 10,
                1489,463, 1476,459, 8, 1467,479, 1465,475, 2);
        // Relief, not a flat emblem: separate wing fans, settings and raised facets.
        shell(50, GOLD, 1168,226,228,1, 1182,243,293,10, 1226,276,340,18, 1286,288,376,22,
                1355,307,406,21, 1394,350,421,7);
        shell(50, GOLD, 1394,351,425,6, 1441,301,400,22, 1526,276,369,23,
                1583,248,334,16, 1614,220,288,12, 1617,220,222,1);
        shell(62, GOLD, 1307,340,343,1, 1341,301,398,17, 1376,280,435,25,
                1394,252,466,29, 1412,281,434,27, 1451,305,394,18, 1477,338,341,1);
        // Silk bow and independently swaying ribbon tips.
        shell(32, ROSE, 1851,294,297,3, 1860,278,323,18, 1884,275,351,26,
                1930,289,331,15, 1955,271,321,19, 1988,243,313,27, 2016,263,314,17, 2030,288,292,1);
        shell(51, GOLD, 1924,296,304,1, 1938,287,324,12, 1955,288,318,9, 1961,311,314,1);
        bone("charm", 0, 7.94, 11.94);
        shell(0, ROSE, 1805,425,427,1, 1850,393,433,6, 1873,386,472,9,
                1918,351,419,12, 1940,324,378,11, 1942,320,326,1);
        shell(0, GOLD, 1941,328,330,1, 1946,315,338,5, 1955,325,393,7, 1962,342,397,5, 1965,374,392,2);
        shell(0, GLASS, 1943,426,430,1, 1951,407,445,10, 1961,390,452,16,
                1974,411,445,12, 1979,426,430,1);
        bone("magazine", 0, 5.3, -5);
        // The flared crystal, curved feather wrap, socket and shoe form one detachable magazine.
        sweep(0, .49, PAINT, GOLD,
                1067,388, 1280,392, 38, 1055,435, 1282,427, 53, 1026,500, 1254,503, 50,
                982,559, 1222,568, 50, 941,614, 1191,636, 52, 921,657, 1174,676, 55,
                932,689, 1149,698, 46);
        sweep(0, .57, PAINT, PEARL, 1052,399, 1296,400, 48, 1058,411, 1290,410, 59,
                1057,428, 1280,439, 56, 1068,443, 1266,443, 34);
        shell(45, GOLD, 1081,397,402,2, 1143,386,427,12, 1184,370,481,22,
                1214,388,432,15, 1290,402,404,2);
        sweep(46, .68, PAINT, PEARL,
                986,670, 990,670, 2, 1030,597, 1038,643, 10, 1079,564, 1106,609, 14,
                1168,527, 1176,610, 19, 1230,497, 1231,548, 12, 1250,455, 1250,458, 1);
        sweep(0, .42, PAINT, GOLD,
                953,608, 1185,628, 26, 932,632, 1179,652, 48, 913,664, 1175,671, 58,
                914,690, 1159,695, 57, 937,706, 1137,703, 46, 957,704, 1115,701, 3);
        shell(57, GOLD, 1015,659,660,1, 1041,658,675,6, 1054,644,690,12,
                1069,660,676,4, 1096,660,661,1);
        bone("bolt", 0, 8.3, 2);
        shell(40, GOLD, 742,278,280,1, 791,270,327,16, 858,272,352,20,
                956,273,346,19, 1067,275,319,17, 1151,288,291,1);
        bone("pulse_illuminated", 0, 7.3, -5);
        shell(87, GOLD, 1340,334,343,2, 1351,315,359,10, 1370,312,377,15,
                1394,326,394,17, 1418,312,376,16, 1438,317,353,11, 1444,332,342,1);
        shell(32, GLASS, 14,323,325,1, 29,314,334,4, 53,316,333,5, 63,323,326,1);
        return this;
    }

    private PetalShell decoration(int tier) {
        bone("pulse_illuminated", 0, 7.3, -5);
        // Alternate between the two swept vanes, using actual scattered petal art for each inlay.
        int i = (tier - 1) / 2;
        double x = tier % 2 == 0 ? 1588 + i*68 : 1050 - i*82;
        double y = tier % 2 == 0 ? 302 + i*12 : 299 + i*6;
        double offset = tier % 2 == 0 ? 57 - i*3 : 65 - i*4;
        for (int side : new int[]{-1, 1}) {
            patch(8, 8, false, side < 0, (t, f) -> {
                double feather = Math.sin(PI*t);
                double along = 39*t - 19.5;
                double width = (f - .5) * 16 * feather;
                double depth = offset + 3*feather * Math.sin(f*PI);
                return point(side*depth/UNIT, 7.5 - (y + width - along*.4 - 340) / UNIT,
                        (x + along - 1422)/UNIT, 389 + t*39, 314 + width - along*.4);
            });
        }
        return this;
    }

    private PetalShell optic() {
        // Chart the two square lens housings, gemstone bridge and open saddles in gun coordinates.
        bone("reflection", 0, 8.96, -1.67);
        shell(0, PEARL, 958,103,159,62, 968,88,184,80, 993,70,206,89, 1050,58,215,90,
                1107,66,216,83, 1151,86,206,72, 1193,104,169,39, 1221,132,134,3);
        shell(0, GOLD, 1093,60,198,45, 1143,74,191,61, 1209,75,169,55, 1288,108,156,38,
                1333,109,169,39, 1352,97,178,46, 1380,111,161,42, 1430,97,165,46,
                1492,56,208,69, 1540,48,210,79, 1582,91,166,41, 1597,122,124,1);
        shell(0, PEARL, 1452,128,132,2, 1495,76,182,56, 1538,42,217,89, 1579,30,218,101,
                1668,21,217,109, 1713,16,208,111, 1741,35,182,109, 1756,62,157,95);
        shell(42, GOLD, 1321,126,128,6, 1335,107,156,14, 1353,91,177,23,
                1374,114,148,15, 1385,127,130,2);
        // Carve layered fins on both sides and leave the space under the bridge open.
        shell(72, GOLD, 925,143,146,2, 935,153,181,10, 972,175,210,21,
                1048,191,217,24, 1112,137,207,22, 1176,115,161,17, 1224,100,101,1);
        shell(78, PEARL, 934,99,102,1, 951,126,162,10, 982,161,190,20, 1028,184,198,22,
                1065,184,197,18, 1126,132,178,18, 1170,122,130,2);
        shell(69, GOLD, 1044,11,14,1, 1062,30,84,12, 1109,54,112,24,
                1157,75,123,21, 1257,111,145,12, 1317,140,142,1);
        shell(84, ROSE, 1460,117,119,1, 1539,183,214,15, 1625,192,218,26,
                1712,166,227,35, 1749,135,197,22, 1752,132,133,1);
        shell(99, PEARL, 1582,193,195,1, 1650,168,202,16, 1702,126,176,25,
                1722,114,157,21, 1738,102,121,7, 1747,92,94,1);
        shell(93, GOLD, 1606,205,208,1, 1690,192,216,13, 1724,163,202,20,
                1744,151,183,12, 1753,137,138,1);
        sweep(0, .52, PAINT, GOLD,
                1041,205, 1153,205, 58, 1057,224, 1156,222, 50, 1037,241, 1162,242, 46,
                1008,264, 1176,263, 54, 986,274, 1196,276, 49);
        sweep(0, .52, PAINT, GOLD,
                1481,205, 1633,207, 67, 1492,224, 1615,221, 55, 1478,238, 1630,244, 47,
                1458,262, 1651,265, 56, 1434,272, 1665,284, 51);
        bone("reflection", 0, 0, 0);
        // The real sight line is clear at full alignment. The reverse face also has a polished objective.
        tube(-8.21, -8.59, 1.91, 1.64, 1.82, 1.54, GOLD);
        tube(-8.59, -8.65, 1.82, 1.54, 1.63, 1.32, ROSE);
        tube(-8.65, -8.38, 1.63, 1.32, 1.56, 1.28, GOLD);
        glass(-8.55, 1.65, 1.36);
        tube(7.62, 8.26, 2.31, 2.03, 2.38, 1.92, PEARL);
        tube(8.26, 8.63, 2.38, 1.92, 2.43, 1.88, GOLD);
        tube(8.63, 9.03, 2.43, 1.88, 2.4, 1.74, ROSE);
        glass(EYE + .034, 2.18, 1.46);
        bone("absmod_opal_loft", 0, 0, 0);
        tube(8.88, 9.11, 2.36, 1.64, 2.24, 1.55, GOLD);
        tube(9.11, 9.09, 2.24, 1.55, 2.06, 1.35, PEARL);
        tube(9.09, 8.87, 2.06, 1.35, 2.04, 1.32, SHADOW);
        // Curved relief for the illustrated front bezel, including an independently raised heart.
        for (boolean reverse : new boolean[]{false, true}) {
            patch(44, 32, false, reverse, (t, f) -> {
                double x = (t - .5) * 5.4;
                double y = (492 - 1122*f) / 260.0;
                double heart = Math.exp(-4*x*x - 13*(y+1.75)*(y+1.75));
                double lip = .08 * Math.sin(PI*t) + .065 * Math.cos(2*PI*f);
                double wing = .145 * Math.exp(-2*Math.pow(Math.abs(x)-2.12, 2) - 2*(y+1.21)*(y+1.21));
                return point(x, OPTIC_Y+y, EYE + .105 + lip + wing + .23*heart - (reverse ? .034 : 0),
                        1262.5 + 899*t, 732.5 + 719*f);
            });
        }
        bone("reticle", 0, 0, 0);
        for (int sign : new int[]{-1, 1}) {
            line(sign*1.02, 0, 1.78, .013, SHADOW);
            line(0, sign*.692, .014, 1.18, SHADOW);
            for (int i = 1; i <= 5; ++i) {
                line(sign*i*.247, 0, .014, i%2 == 0 ? .084 : .049, SHADOW);
            }
        }
        for (int i = 1; i <= 5; ++i) line(0, -i*.19, i%2 == 0 ? .154 : .091, .016, SHADOW);
        for (int sign : new int[]{-1, 1}) {
            line(sign*.103, 0, .05, .013, GOLD);
            line(0, sign*.101, .013, .048, GOLD);
        }
        for (boolean reverse : new boolean[]{true, false}) {
            patch(1, 1, false, reverse, (t, f) -> point((f+t-1)*.033, OPTIC_Y+(t-f)*.033,
                    EYE+.038, u(GEM, t*.43), v(GEM, f*.38)));
        }
        return this;
    }

    private void tube(double start, double end, double w1, double h1, double w2, double h2, int tile) {
        patch(1, 48, true, false, (t, f) -> point(
                mix(w1, w2, t)*curve(Math.cos(2*PI*f), .38),
                OPTIC_Y - mix(h1, h2, t)*curve(Math.sin(2*PI*f), .4),
                mix(start, end, t), u(tile, t), v(tile, f)));
    }

    private void glass(double z, double width, double height) {
        for (boolean reverse : new boolean[]{false, true}) {
            patch(12, 10, false, reverse, (t, f) -> {
                double x = t*2-1, y = f*2-1;
                double u = x * (1-.076*Math.pow(y, 8)), v = y * (1-.076*Math.pow(x, 8));
                return point(width*u, OPTIC_Y-height*v, z+(1-u*u)*(1-v*v)*.10, u(GLASS, t), v(GLASS, f));
            });
        }
    }

    private void line(double x, double y, double w, double h, int tile) {
        for (boolean reverse : new boolean[]{true, false}) {
            patch(1, 1, false, reverse, (t, f) -> point(x+(t-.5)*w, OPTIC_Y+y-(f-.5)*h,
                    EYE+.03, u(tile, .16+.19*t), v(tile, f)));
        }
    }
}
