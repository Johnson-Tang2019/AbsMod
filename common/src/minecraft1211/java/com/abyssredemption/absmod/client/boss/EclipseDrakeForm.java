package com.abyssredemption.absmod.client.boss;

import com.abyssredemption.absmod.client.boss.HartMesh.Builder;
import com.abyssredemption.absmod.client.boss.HartMesh.Sample;
import com.abyssredemption.absmod.client.boss.HartMesh.Vec;

import static com.abyssredemption.absmod.client.boss.AstralForm.Material.*;
import static com.abyssredemption.absmod.client.boss.HartMesh.Vec.*;
import static java.lang.Math.*;

/** The eclipse drake carries folded mirrors between its wing fingers and a split moon above the brow. */
final class EclipseDrakeForm extends AstralForm {
    static final EclipseDrakeForm INSTANCE = new EclipseDrakeForm();
    private final HartMesh[] body = mesh(EclipseDrakeForm::body);
    private final HartMesh[] neck = mesh(EclipseDrakeForm::neck);
    private final HartMesh[] head = mesh(EclipseDrakeForm::head);
    private final HartMesh[] jaw = mesh(EclipseDrakeForm::jaw);
    private final HartMesh[] crown = mesh(EclipseDrakeForm::crown);
    private final HartMesh[] breath = mesh(b -> {
        b.oval(AURORA,15,0,2.107,-1.976,.126,.121,.132);
        gem(b,OPAL,0,2.106,-2.082,.064,.09,.071);
    });
    private final Flank left = new Flank(-1), right = new Flank(1);
    private final HartMesh[][] tail = new HartMesh[5][];

    private EclipseDrakeForm() {
        for (int i = 0; i < tail.length; ++i) {
            int link = i;
            tail[i] = mesh(b -> tail(b,link));
        }
    }

    private static void body(Builder b) {
        b.sweep(SCALE,10,X,22, 0,1.326,-1.082,.071,.081, 0,1.343,-.84,.399,.428,
                0,1.427,-.623,.566,.614, 0,1.426,-.172,.572,.566, 0,1.382,.216,.446,.414,
                0,1.345,.664,.517,.495,0,1.306,1.01,.382,.367,0,1.275,1.39,.187,.184);
        b.sweep(PEARL,10,X,16, 0,1.304,-1.057,.121,.127,0,1.076,-.883,.282,.216,
                0,.929,-.535,.332,.162,0,.989,-.128,.311,.097,0,1.032,.272,.246,.106,
                0,1.026,.623,.316,.184,0,1.194,.917,.167,.117);
        for (int i = 0; i < 7; ++i) {
            double z = -.589+i*.277;
            double y = 1.996-.069*i+.128*sin(i*1.393);
            b.sweep(MIRROR,12,X,7,0,y-.167,z,.102,.168,0,y+.038,z+.104,.078,.121,
                    0,y+.264-.016*i,z+.294,.001,.001);
        }
        for (int s : SIDES) {
            b.tine(GOLD,13,Y,.366*s,1.732,-.833,.033,.541*s,1.49,-.396,.036,
                    .469*s,1.282,.147,.022,.529*s,1.382,.612,.028,.301*s,1.516,1.021,.011);
            b.tine(OPAL,14,Y,.526*s,1.523,-.43,.027,.513*s,1.298,-.219,.047,
                    .452*s,1.115,.093,.027,.392*s,1.063,.292,.003);
        }
    }

    private static void neck(Builder b) {
        b.sweep(SCALE,10,X,20,0,1.312,-.586,.489,.443,0,1.612,-.812,.467,.422,
                0,1.934,-.898,.335,.337,0,2.151,-1.086,.264,.281,0,2.281,-1.323,.248,.211);
        b.sweep(PEARL,11,X,14, 0,1.203,-.941,.187,.119,0,1.467,-1.139,.257,.159,
                0,1.661,-1.158,.231,.127,0,1.872,-1.144,.228,.154,
                0,2.102,-1.262,.164,.142,0,2.182,-1.429,.13,.067);
        for (int s : SIDES) {
            for (int i = 0; i < 4; ++i) {
                double x = .307+.063*i, y = 2.119-.166*i, z = -.876+.056*i;
                b.sweep(i%2 == 0 ? MIRROR : AMETHYST,12,X,8,
                        (x-.157)*s,y-.069,z-.061,.131,.139, x*s,y,z+.126,.096,.169,
                        (x+.131)*s,y+.196,z+.356,.039,.064,(x+.151)*s,y+.289,z+.544,.002,.002);
                b.tine(OPAL,13,Y, .025*s,y-.189,z-.442+.013*i,.011,
                        (x*.379)*s,y-.114,z-.431+.005*i,.02,
                        (x*.668)*s,y-.056,z-.296,.007);
            }
            b.tine(GOLD,13,Y, 0,1.462,-1.278,.031,.234*s,1.547,-1.199,.042,
                    .413*s,1.762,-.933,.025,.345*s,1.866,-.727,.003);
        }
        gem(b,GOLD,0,1.487,-1.285,.165,.262,.079);
        gem(b,AMETHYST,0,1.492,-1.343,.123,.205,.058);
        gem(b,OPAL,0,1.483,-1.386,.049,.109,.029);
    }

    private static void head(Builder b) {
        b.ellipsoid(SCALE,11,0,2.407,-1.406,.398,.361,.431,14,22);
        b.sweep(SCALE,11,X,16,0,2.383,-1.539,.334,.281,0,2.302,-1.753,.295,.188,
                0,2.253,-1.932,.231,.122,0,2.243,-2.102,.212,.103,
                0,2.23,-2.178,.159,.068,0,2.211,-2.197,.018,.012);
        b.sweep(INK,9,X,12,0,2.167,-1.619,.237,.113,0,2.146,-1.903,.219,.059,
                0,2.162,-2.11,.148,.024,0,2.161,-2.17,.001,.002);
        for (int s : SIDES) {
            eye(b,AURORA,s,.273,2.412,-1.69,.103,.259);
            b.tine(INK,10,Y, .164*s,2.449,-1.786,.011,.295*s,2.49,-1.758,.027,
                    .399*s,2.539,-1.614,.021,.506*s,2.638,-1.49,.003);
            b.tine(OPAL,14,Y,.081*s,2.539,-1.786,.013,.248*s,2.535,-1.75,.035,
                    .408*s,2.596,-1.567,.046,.576*s,2.754,-1.255,.004);
            b.oval(INK,10,.126*s,2.302,-2.143,.041,.026,.039);
            b.tine(GOLD,12,Y,.069*s,2.312,-2.155,.012,.137*s,2.343,-2.09,.016,
                    .187*s,2.334,-2.021,.006);
            // Lateral crests flare behind the cheekbone instead of projecting across the eye.
            for (int i = 0; i < 3; ++i) {
                double y = 2.144+.139*i;
                b.sweep(i == 1 ? OPAL : MIRROR,12,Y,8,.243*s,y,-1.576,.072,.093,
                        .411*s,y+.059,-1.324,.105,.073,.624*s,y+.157,-1.072,.066,.053,
                        (.706+.046*i)*s,y+.193+.051*i,-.899,.003,.003);
            }
            b.sweep(SCALE,11,X,9,.281*s,2.559,-1.377,.096,.091,
                    .423*s,2.744,-1.143,.104,.117,.529*s,2.951,-.962,.061,.065,
                    .481*s,3.195,-.818,.003,.003);
            b.tine(GOLD,13,X,.337*s,2.689,-1.369,.029,.518*s,2.787,-1.169,.032,
                    .564*s,2.921,-.978,.021,.51*s,3.137,-.853,.003);
            b.sweep(OPAL,14,Z,10,.249*s,2.625,-1.518,.101,.104,
                    .517*s,2.808,-1.421,.109,.119,.698*s,3.073,-1.304,.064,.074,
                    .643*s,3.299,-1.203,.043,.043,.436*s,3.475,-1.121,.003,.003);
            b.tine(GOLD,13,Z,.204*s,2.625,-1.613,.029,.468*s,2.747,-1.56,.026,
                    .691*s,2.989,-1.407,.014,.694*s,3.184,-1.321,.005);
            for (int i = 0; i < 3; ++i) {
                double z = -1.791-i*.127;
                b.tine(DOWN,12,X,(.217-.022*i)*s,2.194,z,.034,
                        (.202-.021*i)*s,2.072+.023*i,z-.038,.002);
            }
        }
        gem(b,GOLD,0,2.608,-1.79,.123,.216,.052);
        gem(b,OPAL,0,2.608,-1.834,.085,.165,.046);
    }

    private static void jaw(Builder b) {
        b.sweep(PEARL,11,X,14, 0,2.129,-1.41,.192,.114,0,2.089,-1.648,.256,.125,
                0,2.076,-1.898,.178,.07,0,2.088,-2.059,.174,.061,0,2.134,-2.156,.004,.005);
        b.sweep(ROSE,10,X,10,0,2.137,-1.547,.171,.073,0,2.134,-1.784,.194,.047,
                0,2.135,-2.007,.103,.021,0,2.13,-2.097,.002,.001);
        for (int s : SIDES) {
            b.tine(DOWN,12,X,.161*s,2.093,-2.071,.033,.139*s,2.191,-2.107,.003);
        }
    }

    private static void crown(Builder b) {
        for (int s : SIDES) {
            b.sweep(OPAL,15,Z,10,0,2.759,-1.588,.037,.029,.223*s,2.881,-1.578,.041,.063,
                    .344*s,3.092,-1.562,.035,.046,.307*s,3.293,-1.535,.026,.021,
                    .207*s,3.431,-1.511,.001,.002);
            b.tine(GOLD,14,Z, .023*s,2.744,-1.569,.015,.343*s,2.889,-1.511,.036,
                    .513*s,3.037,-1.383,.016,.643*s,3.151,-1.343,.002);
            gem(b,MIRROR,.427*s,3.008,-1.485,.034,.075,.029);
        }
        gem(b,GOLD,0,3.192,-1.564,.104,.243,.058);
        gem(b,AMETHYST,0,3.193,-1.608,.072,.167,.049);
        gem(b,OPAL,0,3.541,-1.566,.052,.124,.041);
    }

    private static final class Leg {
        final int s;
        final boolean front;
        final double hip, knee, ankle;
        final HartMesh[] thigh, shin, paw;

        Leg(int side, boolean fore) {
            s = side;
            front = fore;
            hip = fore ? -.612 : .727;
            knee = fore ? -.536 : 1.018;
            ankle = fore ? -.784 : .806;
            thigh = mesh(b -> {
                b.sweep(SCALE,10,X,14,.443*s,1.693,hip,.149,.148,.462*s,1.341,hip,.238,fore?.218:.312,
                        .512*s,1.077,hip-.119,.182,fore?.204:.231,.538*s,.721,knee,.118,.127);
                b.sweep(MIRROR,12,X,9,.523*s,1.259,hip-.227,.124,.083,.594*s,1.461,hip-.063,.143,.139,
                        .736*s,1.618,hip+.139,.094,.083,.871*s,1.823,hip+.34,.002,.002);
                b.oval(GOLD,13,.54*s,.731,knee,.142,.089,.151);
            });
            shin = mesh(b -> {
                b.sweep(SCALE,10,X,10,.535*s,.779,knee,.121,.122,.531*s,.514,knee-.084,.114,.144,
                        .562*s,.311,ankle,.097,.112,.564*s,.179,ankle,.135,.114);
                b.tine(OPAL,14,X,.571*s,.71,knee+.128,.063,.595*s,.784,knee+.328,.043,
                        .641*s,.907,knee+.494,.003);
                b.sweep(GOLD,12,X,10,.563*s,.232,ankle,.131,.126,.56*s,.307,ankle,.115,.117);
                gem(b,MIRROR,.561*s,.346,ankle-.106,.055,.125,.035);
            });
            paw = mesh(b -> {
                b.oval(SCALE,10,.566*s,.157,ankle-.064,.174,.138,.237);
                for (int i = -1; i <= 1; ++i) {
                    double x = (.561+i*.103)*s, z = ankle-.28+.046*abs(i);
                    b.oval(SCALE,11,x,.102,z+.073,.075,.089,.142);
                    b.tine(OPAL,13,X,x,.121,z,.051,x,.105,z-.08,.036,x,.021,z-.157,.002);
                }
            });
        }

        void render(GuardianRig r, Motion m) {
            double step = sin(m.time*.918+(s == 1 ? PI : 0)+(front ? 0 : PI*.79))*m.rush;
            double fold = .41*step + (front ? .188*m.raise+.215*m.ascend : 0);
            double bend = .41*max(0,-step);
            r.joint(.464*s,1.337,hip,fold,0,0);
            r.draw(thigh);
            r.joint(.535*s,.731,knee,-fold*.48-bend,0,0);
            r.draw(shin);
            r.joint(.567*s,.181,ankle,-.52*fold+bend+.135*m.rush,0,0);
            r.draw(paw);
            r.pop();
            r.pop();
            r.pop();
        }
    }

    private static final class Flank {
        final int s;
        final Leg front, back;
        final HartMesh[] wing, shards, whisker;

        Flank(int side) {
            s = side;
            front = new Leg(s,true);
            back = new Leg(s,false);
            wing = mesh(this::wing);
            whisker = mesh(b -> {
                b.tine(GOLD,13,Y,.192*s,2.209,-1.928,.025,.39*s,2.128,-1.94,.022,
                        .613*s,2.058,-1.739,.017,.787*s,2.081,-1.484,.011,.846*s,2.177,-1.274,.004);
                gem(b,OPAL,.789*s,2.041,-1.481,.022,.061,.023);
            });
            shards = mesh(b -> {
                for (int i = 0; i < 4; ++i) {
                    double x = 1.321+.431*i, y = 2.373-.043*i, z = -.197+.204*i;
                    b.sweep(i%2 == 0 ? AMETHYST : MIRROR,14,Z,6,
                            x*s,y,z,.073,.069,(x+.24)*s,y+.202,z+.084,.059,.141,
                            (x+.392)*s,y+.439+.089*i,z+.295,.003,.003);
                }
            });
        }

        private Vec membrane(double u, double v) {
            double x = .415+2.529*u;
            double y = 1.736+.817*u+.447*sin(PI*u);
            double z = -.437+.95*u+.422*u*u;
            double scallop = sin(PI*(u*5-floor(u*5)));
            double depth = .029+pow(1-u,.74)*(1.041+.788*u);
            return new Vec(s*(x+.166*v*(1-u)),y-v*depth*(1-.209*scallop)+.062*sin(PI*v),
                    z+v*(depth+.093)+.054*scallop*sin(v*PI));
        }

        private void wing(Builder b) {
            for (int i = 0; i < 5; ++i) {
                int panel = i;
                b.patch(i%2 == 0 ? MIRROR : AMETHYST,12,8,10,s > 0,(t,f) -> {
                    double u = (panel+t)/5;
                    return new Sample(membrane(u,f),t,f);
                });
                b.patch(NIGHT,11,8,10,s < 0,(t,f) -> {
                    var p = membrane((panel+t)/5,f);
                    return new Sample(p.plus(Z.times(.021)),t,f);
                });
                // A crescent of reflected light follows the scalloped lower hem.
                b.patch(OPAL,14,8,3,s > 0,(t,f) -> {
                    var p = membrane((panel+t)/5,.864+.094*f);
                    return new Sample(p.minus(Z.times(.011)),t,f);
                });
            }
            for (int i = 0; i <= 5; ++i) {
                var start = membrane(i/5.,0);
                var middle = membrane(i/5.,.56);
                var end = membrane(i/5.,1);
                b.tine(SCALE,10,X,start.x(),start.y(),start.z(),.077,
                        middle.x(),middle.y(),middle.z(),.047,end.x(),end.y(),end.z(),.026);
                b.tine(OPAL,14,X,end.x(),end.y(),end.z(),.04,
                        end.x()+.052*s,end.y()-.122,end.z()+.134,.002);
                gem(b,GOLD,start.x(),start.y(),start.z()-.052,.058,.113,.049);
            }
            double[] ridge = new double[44];
            for (int i = 0; i < 11; ++i) {
                var p = membrane(i/10.,0);
                ridge[4*i] = p.x();
                ridge[4*i+1] = p.y();
                ridge[4*i+2] = p.z();
                ridge[4*i+3] = .14-.0127*i;
            }
            b.tine(SCALE,11,Y,ridge);
            b.sweep(OPAL,14,Z,8,2.665*s,2.605,.762,.042,.052,
                    2.912*s,2.557,.921,.059,.109,3.123*s,2.623,1.137,.002,.002);
        }

        void wings(GuardianRig r, Motion m) {
            double open = .097*sin(m.time*.166)+.184*m.raise-.141*m.slam+.118*m.ascend+.117*m.cast;
            double sweep = -.193-.447*max(m.brace,m.rush)+.13*m.raise+.112*m.cast;
            r.joint(.39*s,1.728,-.396,.097*m.breath,s*sweep,s*open);
            r.draw(wing);
            ornament(r,shards,1.651*s,2.416,.012,m.phase);
            r.pop();
        }
    }

    private static void tail(Builder b, int i) {
        double z = 1.073+.58*i;
        double d = .292-.051*i;
        b.oval(SCALE,10,0,1.293,z,d,d*.94,d);
        b.sweep(SCALE,11,X,12,0,1.292,z,d,d*.972,0,1.282,z+.274,d-.017,d-.022,
                0,1.293,z+.58,d-.053,d-.054);
        b.sweep(GOLD,12,X,10,0,1.282,z+.221,d+.006,d+.003,0,1.282,z+.268,d,d-.004);
        b.sweep(MIRROR,13,X,7,0,1.25+d,z+.175,d*.44,.121,0,1.401+d,z+.31,d*.28,.073,
                0,1.451+d,z+.437,.002,.002);
        if (i == 4) {
            for (int s : SIDES) {
                b.sweep(OPAL,14,Y,7,0,1.263,z+.412,.064,.057,.136*s,1.283,z+.624,.067,.091,
                        .188*s,1.361,z+.842,.003,.002);
            }
            b.sweep(AMETHYST,15,X,6,0,1.297,z+.456,.031,.025,
                    0,1.336,z+.676,.117,.086,0,1.436,z+.976,.002,.002);
        }
    }

    @Override
    void render(GuardianRig r, Motion m) {
        left.front.render(r,m);
        right.front.render(r,m);
        left.back.render(r,m);
        right.back.render(r,m);
        double dive = max(m.brace,m.rush);
        double pitch = .018*m.breath+.123*m.raise+.074*m.ascend-.083*dive-.055*m.recovery;
        r.joint(0,1.361,.133,pitch,0,0);
        r.draw(body);
        left.wings(r,m);
        right.wings(r,m);
        r.joint(0,1.48,-.644,.064*m.breath-.561*dive+.164*m.raise+.113*m.ascend-.152*m.slam,.213*m.look,0);
        r.draw(neck);
        double bite = .067*m.breath-.219*m.raise-.298*m.slam+.301*m.ascend+.101*m.cast;
        r.joint(0,2.331,-1.336,bite,.787*m.look+.074*m.slam*sin(m.time*.419),.048*m.breath);
        r.draw(head);
        double open = max(m.slam,m.raise);
        r.joint(0,2.192,-1.537,-.039-.412*open-.24*m.cast-.213*m.ascend,0,0);
        r.draw(jaw);
        r.pop();
        ornament(r,breath,0,2.106,-1.962,open);
        ornament(r,crown,0,2.738,-1.578,m.phase);
        r.joint(0,2.211,-1.922,.106*sin(m.time*.197),0,.093*m.breath);
        r.draw(left.whisker);
        r.draw(right.whisker);
        r.pop();
        r.pop();
        r.pop();
        for (int i = 0; i < tail.length; ++i) {
            r.joint(0,1.293,1.073+.58*i,.052*cos(m.time*.158-.521*i)-.052*m.cast,
                    .191*sin(m.time*.122-.571*i)+.113*m.slam,0);
            r.draw(tail[i]);
        }
        for (int i = 0; i < tail.length; ++i) r.pop();
        r.pop();
    }
}
