package com.abyssredemption.absmod.client.boss;

import static com.abyssredemption.absmod.client.boss.HartMesh.Surface.*;
import static com.abyssredemption.absmod.client.boss.HartMesh.Vec.*;

import com.abyssredemption.absmod.client.boss.HartMesh.Builder;
import com.abyssredemption.absmod.client.boss.HartMesh.Sample;
import com.abyssredemption.absmod.client.boss.HartMesh.Vec;

/** Rest-shape control stations. The ground plane is y=0 and the animal faces -Z. */
final class HartForm {
    final HartMesh[] body = torso();
    final HartMesh[] neck = neck();
    final HartMesh[] head = head();
    final HartMesh[] tail = tail();
    final HartMesh[] jewel = jewel();
    final HartMesh[] crown = crown();
    final Flank left = new Flank(-1);
    final Flank right = new Flank(1);

    static final class Flank {
        final int side;
        final HartMesh[] ear, rack, pendants, plume, train, tassel;
        final Leg front, back;

        Flank(int side) {
            this.side = side;
            ear = ear(side);
            rack = rack(side);
            pendants = pendants(side);
            plume = plume(side);
            train = train(side);
            tassel = tassel(side);
            front = new Leg(side, true);
            back = new Leg(side, false);
        }
    }

    static final class Leg {
        final int side;
        final boolean front;
        final double x, z, knee, ankle;
        final HartMesh[] thigh, shin, hoof;

        Leg(int side, boolean front) {
            this.side = side;
            this.front = front;
            x = side * .202;
            z = front ? -.485 : .485;
            knee = front ? -.450 : .594;
            ankle = front ? -.503 : .513;
            thigh = thigh(x, front);
            shin = shin(x, front);
            hoof = hoof(x, ankle);
        }
    }

    private static HartMesh[] torso() {
        Builder b = new Builder();
        b.sweep(COAT, 10, X, 20,
                0,1.354,-.819,.009,.010,  0,1.337,-.773,.172,.211,
                0,1.345,-.594,.313,.361,  0,1.356,-.398,.357,.405,
                0,1.328,-.131,.359,.378,  0,1.333,.160,.300,.327,
                0,1.366,.387,.332,.325,   0,1.370,.591,.333,.338,
                0,1.352,.755,.207,.227,   0,1.354,.821,.008,.009);
        for (int s : new int[]{-1,1}) {
            // Saddle piping suspended above the flanks, with a large central cabochon.
            b.tine(GOLD, 10, Y, .284*s,1.537,-.470,.019, .363*s,1.39,-.224,.017,
                    .342*s,1.327,.005,.016, .312*s,1.362,.239,.017,
                    .321*s,1.509,.508,.015, .262*s,1.559,.667,.009);
            b.tine(GOLD, 11, Y, .359*s,1.395,-.201,.009, .346*s,1.248,-.075,.009,
                    .343*s,1.23,.006,.009, .307*s,1.264,.117,.009, .319*s,1.383,.255,.008);
            b.oval(GOLD, 11, .344*s,1.328,0,.040,.085,.075);
            b.oval(QUARTZ, 14, .37*s,1.328,0,.028,.065,.057);
            b.sweep(ICE, 14, X, 6, .344*s,1.246,0,.01,.012, .345*s,1.198,0,.029,.036,
                    .345*s,1.127,0,.001,.001);
        }
        return b.bake();
    }

    private static HartMesh[] neck() {
        Builder b = new Builder();
        b.sweep(IVORY, 10, X, 18, 0,1.310,-.534,.262,.288, 0,1.503,-.601,.296,.286,
                0,1.669,-.658,.256,.271, 0,1.868,-.777,.184,.205,
                0,2.032,-.878,.161,.172, 0,2.16,-.925,.137,.14);
        // A layered ruff parts at the pendant and fans out over the shoulders.
        for (int s : new int[]{-1,1}) {
            b.sweep(BLUSH, 10, X, 10, .101*s,1.976,-.742,.057,.070, .129*s,1.861,-.603,.091,.103,
                    .166*s,1.806,-.425,.050,.057, .185*s,1.788,-.296,.001,.001);
            for (int i=0; i<3; ++i) {
                double x = .102+.083*i, y = 1.636+.035*i, z = -.837+.099*i;
                b.sweep(i==1 ? BLUSH : IVORY, 8, X, 10,
                        (x-.069)*s,y+.043,z+.005,.064,.071, x*s,y-.120,z-.026,.099,.117,
                        (x+.068)*s,y-.240,z+.041,.056,.076, (x+.095)*s,y-.350,z+.148,.002,.004);
            }
        }
        b.sweep(IVORY, 10, X, 12, 0,1.636,-.809,.11,.091, 0,1.47,-.871,.158,.102,
                0,1.327,-.838,.103,.072, 0,1.156,-.797,.002,.003);
        b.sweep(RIBBON, 10, X, 20, 0,1.629,-.671,.299,.330, 0,1.690,-.709,.284,.303,
                0,1.756,-.745,.262,.289);
        b.sweep(GOLD, 11, X, 20, 0,1.613,-.665,.305,.336, 0,1.637,-.679,.304,.334);
        b.sweep(GOLD, 11, X, 20, 0,1.743,-.741,.268,.296, 0,1.77,-.758,.262,.294);
        return b.bake();
    }

    private static HartMesh[] jewel() {
        Builder b = new Builder();
        for (int s : new int[]{-1,1}) {
            for (int i=0; i<3; ++i) {
                double x = .246+.027*i, y = 1.579+.071*i;
                b.sweep(IVORY,10,Y,8, .091*s,1.586,-1.034,.032,.019,
                        .186*s,1.548+.035*i,-.999,.054,.033,
                        x*s,y,-.917,.033,.026, (x+.043)*s,y+.091,-.862,.001,.002);
            }
        }
        b.oval(GOLD,11,0,1.585,-1.001,.158,.096,.050);
        heart(b, GOLD, 12, .185, .154, -1.039);
        heart(b, QUARTZ, 15, .157, .127, -1.064);
        b.sweep(ICE,15,X,8, 0,1.461,-1.033,.005,.005, 0,1.384,-1.032,.048,.035,
                0,1.305,-1.032,.001,.001);
        return b.bake();
    }

    private static void heart(Builder b, HartMesh.Surface stone, int light, double width, double height, double z) {
        b.patch(stone, light, 6, 44, true, (t, f) -> {
            double a = f*Math.PI*2;
            double r = .001 + .999*t;
            double x = r*Math.pow(Math.sin(a), 3);
            double y = r*(13*Math.cos(a)-5*Math.cos(2*a)-2*Math.cos(3*a)-Math.cos(4*a))/16;
            return new Sample(new Vec(width*x,1.614+height*y,z-.062*(1-r*r)),.5+.48*x,.55+.46*y);
        });
    }

    private static HartMesh[] head() {
        Builder b = new Builder();
        // The dappled eye's surface conforms to the brow. The muzzle narrows below the tear ducts.
        b.ellipsoid(IVORY, 9, 0,2.129,-.985,.215,.236,.253,18,28);
        b.sweep(IVORY, 10, X, 16, 0,1.943,-1.379,.007,.011, 0,1.945,-1.346,.088,.065,
                0,1.960,-1.281,.101,.102, 0,2.005,-1.187,.12,.145, 0,2.05,-1.1,.145,.131);
        b.oval(OBSIDIAN, 10, 0,1.970,-1.361,.067,.038,.036);
        b.oval(IVORY, 11, 0,1.899,-1.287,.086,.046,.079);
        for (int s : new int[]{-1,1}) {
            b.patch(EYE, 14, 12, 16, s < 0, (t, f) -> {
                double angle = .221 + 1.330*f;
                double lat = (.532 - t)*.934;
                double z = Math.cos(lat)*Math.cos(angle);
                return new Sample(new Vec(s*.219*Math.cos(lat)*Math.sin(angle),
                        2.129+.240*Math.sin(lat), -.985-.257*z), f,t);
            });
            b.tine(OBSIDIAN, 8, Y, 0,1.922,-1.376,.002, .054*s,1.916,-1.356,.004,
                    .078*s,1.920,-1.334,.004, .096*s,1.937,-1.295,.001);
            // Sculpted temple fur and a diadem with rose quartz sides.
            b.sweep(BLUSH, 10, X, 10, .113*s,2.127,-.937,.057,.110,
                    .184*s,2.069,-.947,.066,.108, .243*s,2.046,-.889,.036,.047,
                    .273*s,2.070,-.844,.002,.004);
            b.tine(GOLD, 11, Y, 0,2.257,-1.203,.014, .091*s,2.268,-1.174,.012,
                    .169*s,2.277,-1.084,.018, .182*s,2.317,-.985,.010);
            b.sweep(IVORY, 10, X, 10, .028*s,2.307,-.925,.085,.046, .049*s,2.367,-1.046,.062,.065,
                    .083*s,2.340,-1.169,.052,.031, .119*s,2.286,-1.196,.001,.002);
        }
        b.sweep(GOLD, 11, X, 6, 0,2.139,-1.241,.002,.002, 0,2.267,-1.204,.068,.037,
                0,2.367,-1.142,.006,.007);
        b.sweep(OPAL, 15, X, 6, 0,2.173,-1.254,.002,.002, 0,2.264,-1.232,.049,.027,
                0,2.338,-1.185,.001,.001);
        return b.bake();
    }

    private static HartMesh[] ear(int s) {
        Builder b = new Builder();
        b.sweep(IVORY, 10, Y, 12, .124*s,2.184,-.891,.047,.045,
                .278*s,2.239,-.843,.112,.069, .424*s,2.315,-.784,.092,.047,
                .555*s,2.438,-.725,.002,.002);
        b.sweep(RIBBON, 9, Y, 10, .174*s,2.208,-.925,.009,.007,
                .277*s,2.24,-.896,.084,.033, .416*s,2.313,-.817,.059,.024,
                .529*s,2.405,-.747,.002,.002);
        return b.bake();
    }

    private static HartMesh[] rack(int s) {
        Builder b = new Builder();
        // The inward-curving main beams form an open crescent around the midnight star.
        b.tine(OPAL, 14, Z, .112*s,2.264,-.948,.090, .272*s,2.46,-.952,.095,
                .563*s,2.577,-.9,.093, .826*s,2.743,-.809,.083, .923*s,2.98,-.710,.064,
                .866*s,3.218,-.620,.043, .666*s,3.402,-.553,.029, .391*s,3.493,-.494,.001);
        b.tine(OPAL, 15, Z, .546*s,2.586,-.897,.061, .623*s,2.772,-.879,.050,
                .603*s,2.971,-.855,.034, .47*s,3.154,-.846,.001);
        b.tine(ICE, 14, Z, .817*s,2.722,-.803,.063, 1.087*s,2.835,-.761,.046,
                1.232*s,3.008,-.700,.029, 1.264*s,3.228,-.663,.001);
        b.tine(OPAL, 14, Z, .901*s,3.090,-.66,.044, 1.031*s,3.264,-.540,.032,
                1.001*s,3.509,-.449,.001);
        b.tine(QUARTZ, 14, Z, .35*s,2.489,-.929,.056, .306*s,2.708,-.906,.040,
                .36*s,2.88,-.927,.022, .41*s,2.972,-.965,.001);
        b.tine(GOLD, 12, Z, .151*s,2.351,-.956,.101, .206*s,2.416,-.952,.106);
        b.tine(GOLD, 12, Z, .738*s,2.663,-.848,.091, .764*s,2.682,-.835,.092);
        b.tine(GOLD, 13, Z, .146*s,2.331,-1.013,.021, .274*s,2.412,-1.034,.026,
                .571*s,2.522,-.967,.017, .771*s,2.664,-.904,.013,
                .924*s,2.891,-.796,.010, .921*s,3.063,-.737,.002);
        b.tine(GOLD, 12, Z, .219*s,2.394,-.971,.043, .347*s,2.390,-.966,.033,
                .492*s,2.454,-.921,.001);
        return b.bake();
    }

    private static HartMesh[] pendants(int s) {
        Builder b = new Builder();
        b.tine(GOLD, 13, X, 1.082*s,2.868,-.766,.009, 1.082*s,2.670,-.766,.009);
        b.oval(GOLD, 14, 1.082*s,2.665,-.766,.032,.032,.032);
        b.sweep(QUARTZ, 15, X, 6, 1.082*s,2.644,-.766,.006,.006, 1.082*s,2.527,-.766,.059,.048,
                1.082*s,2.399,-.766,.001,.002);
        return b.bake();
    }

    private static HartMesh[] crown() {
        Builder b = new Builder();
        for (int s : new int[]{-1,1}) {
            b.tine(GOLD, 15, Z, 0,2.680,-.851,.012, .192*s,2.760,-.84,.020,
                    .289*s,2.966,-.829,.014, .237*s,3.169,-.811,.013, .139*s,3.249,-.803,.001);
            b.tine(QUARTZ, 15, Z, .163*s,2.771,-.857,.012, .203*s,2.895,-.835,.017,
                    .190*s,3.008,-.832,.009, .158*s,3.078,-.822,.001);
            b.sweep(GOLD, 15, Y, 6, 0,3.026,-.815,.07,.034, .098*s,3.026,-.815,.023,.024,
                    .192*s,3.026,-.815,.001,.001);
        }
        b.sweep(GOLD, 15, X, 8, 0,2.763,-.814,.001,.001, 0,3.026,-.814,.102,.058, 0,3.392,-.814,.001,.001);
        b.sweep(ICE, 15, X, 8, 0,2.829,-.854,.001,.001, 0,3.026,-.855,.072,.044, 0,3.250,-.852,.001,.001);
        return b.bake();
    }

    private static HartMesh[] plume(int s) {
        Builder b = new Builder();
        // Secondary antler tines unfurl to make phase two readable at a distance.
        b.tine(OPAL, 15, Z, .824*s,2.724,-.780,.040, 1.074*s,2.615,-.698,.054,
                1.373*s,2.653,-.671,.052, 1.532*s,2.778,-.656,.034, 1.67*s,3.046,-.651,.001);
        b.tine(OPAL, 14, Z, 1.167*s,2.613,-.681,.041, 1.390*s,2.521,-.664,.025,
                1.571*s,2.547,-.612,.001);
        b.tine(ICE, 15, Z, .956*s,3.188,-.557,.043, 1.128*s,3.253,-.503,.032,
                1.234*s,3.459,-.439,.001);
        b.tine(GOLD, 14, Z, 1.224*s,2.624,-.707,.069, 1.285*s,2.636,-.696,.064);
        return b.bake();
    }

    private static HartMesh[] train(int s) {
        Builder b = new Builder();
        // Folded back loops, then two free silk tails. Each trail has its own articulated end.
        b.sweep(RIBBON, 10, Y, 10, .239*s,1.734,-.637,.038,.047,
                .373*s,1.837,-.465,.093,.056, .485*s,1.862,-.247,.133,.069,
                .521*s,1.833,-.133,.126,.052, .483*s,1.766,-.178,.076,.041,
                .365*s,1.701,-.396,.040,.039, .244*s,1.720,-.604,.035,.032);
        b.oval(GOLD, 12, .283*s,1.724,-.65,.050,.071,.063);
        b.oval(ICE, 14, .313*s,1.724,-.669,.041,.056,.050);
        b.sweep(RIBBON, 10, Y, 8, .248*s,1.702,-.660,.033,.018,
                .419*s,1.640,-.411,.062,.018, .499*s,1.497,-.114,.087,.015,
                .470*s,1.517,.205,.076,.016, .487*s,1.651,.456,.066,.017);
        b.tine(GOLD, 11, Y, .244*s,1.737,-.667,.010,
                .416*s,1.696,-.403,.010, .497*s,1.577,-.108,.011,
                .472*s,1.586,.197,.012, .490*s,1.715,.464,.010);
        b.sweep(SKY, 11, Y, 8, .258*s,1.699,-.653,.028,.020, .417*s,1.694,-.463,.045,.017,
                .468*s,1.601,-.223,.032,.014, .538*s,1.368,.157,.018,.012,
                .554*s,1.332,.337,.002,.002);
        return b.bake();
    }

    private static HartMesh[] tassel(int s) {
        Builder b = new Builder();
        b.sweep(RIBBON, 10, Y, 8, .486*s,1.637,.434,.064,.018,
                .509*s,1.717,.624,.061,.016, .586*s,1.663,.870,.083,.018,
                .607*s,1.504,1.114,.082,.015, .532*s,1.516,1.433,.002,.002);
        b.tine(GOLD, 11, Y, .490*s,1.715,.447,.010, .511*s,1.775,.627,.010,
                .587*s,1.741,.867,.011, .604*s,1.584,1.117,.010, .533*s,1.514,1.433,.001);
        b.sweep(RIBBON, 11, Y, 8, .589*s,1.560,.970,.061,.013,
                .635*s,1.403,1.185,.057,.014, .706*s,1.343,1.33,.001,.002);
        return b.bake();
    }

    private static HartMesh[] tail() {
        Builder b = new Builder();
        b.sweep(BLUSH, 10, X, 12, 0,1.474,.701,.078,.071, 0,1.564,.893,.149,.143,
                0,1.625,1.088,.122,.137, 0,1.805,1.301,.005,.006);
        b.sweep(IVORY, 10, X, 12, 0,1.46,.731,.050,.058, 0,1.464,.913,.133,.093,
                0,1.586,1.063,.075,.101, 0,1.697,1.177,.001,.002);
        return b.bake();
    }

    private static HartMesh[] thigh(double x, boolean front) {
        Builder b = new Builder();
        if (front) {
            b.sweep(IVORY, 10, X, 12, x,1.586,-.463,.05,.101, x,1.349,-.511,.158,.223,
                    x,1.094,-.467,.127,.158, x,.918,-.432,.092,.086,
                    x,.757,-.450,.072,.076, x,.716,-.454,.033,.035);
        } else {
            b.sweep(IVORY, 10, X, 12, x,1.619,.471,.055,.103, x,1.379,.484,.179,.238,
                    x,1.136,.363,.150,.207, x,.958,.405,.102,.127,
                    x,.789,.579,.076,.092, x,.730,.611,.043,.051);
        }
        return b.bake();
    }

    private static HartMesh[] shin(double x, boolean front) {
        Builder b = new Builder();
        if (front) {
            b.sweep(IVORY, 10, X, 12, x,.831,-.448,.038,.043, x,.758,-.450,.076,.081,
                    x,.643,-.460,.055,.061, x,.435,-.481,.050,.057,
                    x,.258,-.485,.058,.071, x,.16,-.503,.052,.055);
        } else {
            b.sweep(IVORY, 10, X, 12, x,.824,.571,.056,.062, x,.755,.594,.083,.094,
                    x,.644,.624,.060,.067, x,.477,.600,.055,.065,
                    x,.264,.535,.060,.067, x,.155,.513,.046,.049);
        }
        double z = front ? -.485 : .542;
        double shift = front ? .014 : .040;
        b.sweep(RIBBON, 10, X, 12, x,.231,z-.011,.066,.075,
                x,.279,z,.071,.082, x,.388,z+shift,.066,.071);
        b.sweep(GOLD, 11, X, 12, x,.356,z+shift*.8,.073,.079, x,.392,z+shift,.075,.081);
        b.sweep(GOLD, 11, X, 12, x,.216,z-.018,.071,.074, x,.243,z-.008,.077,.084);
        b.sweep(ICE, 14, X, 6, x,.323,z-.072,.001,.001, x,.379,z+shift-.078,.041,.022,
                x,.446,z+shift-.061,.002,.002);
        return b.bake();
    }

    private static HartMesh[] hoof(double x, double z) {
        Builder b = new Builder();
        b.oval(IVORY, 10, x,.175,z,.067,.075,.063);
        for (int i : new int[]{-1, 1}) {
            b.sweep(OBSIDIAN, 8, X, 10,
                    x+.047*i,.001,z-.076,.044,.114, x+.047*i,.042,z-.071,.047,.123,
                    x+.038*i,.102,z-.036,.043,.093, x+.024*i,.157,z,.029,.049);
        }
        b.sweep(GOLD, 11, X, 12, x,.107,z-.034,.083,.096,
                x,.134,z-.014,.076,.079, x,.152,z,.069,.068);
        return b.bake();
    }
}
