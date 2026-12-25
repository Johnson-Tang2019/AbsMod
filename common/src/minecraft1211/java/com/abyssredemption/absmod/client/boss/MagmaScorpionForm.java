package com.abyssredemption.absmod.client.boss;

import com.abyssredemption.absmod.client.boss.HartMesh.Builder;
import com.abyssredemption.absmod.client.boss.HartMesh.Vec;

import static com.abyssredemption.absmod.client.boss.AstralForm.Material.*;
import static com.abyssredemption.absmod.client.boss.HartMesh.Vec.*;
import static java.lang.Math.*;

/** Eight independent walking legs, two hinged chelae and a curled, segmented metasoma. */
final class MagmaScorpionForm extends AstralForm {
    static final MagmaScorpionForm INSTANCE = new MagmaScorpionForm();

    private final HartMesh[] thorax = mesh(MagmaScorpionForm::body);
    private final Pincer left = new Pincer(-1), right = new Pincer(1);
    private final Vec[] spine = {
            new Vec(0,.56,.62), new Vec(0,.65,.99), new Vec(0,.91,1.19),
            new Vec(0,1.28,1.16), new Vec(0,1.56,.93), new Vec(0,1.69,.57), new Vec(0,1.66,.19)
    };
    private final HartMesh[][] tail = new HartMesh[spine.length-1][];
    private final HartMesh[] venom = mesh(MagmaScorpionForm::sting);
    private final HartMesh[] flare = mesh(MagmaScorpionForm::flare);

    private MagmaScorpionForm() {
        for (int i = 0; i < tail.length; ++i) {
            var a = spine[i];
            var v = spine[i+1].minus(a);
            var middle = a.plus(v.times(.5));
            var end = spine[i+1];
            double d = .161-.009*i;
            tail[i] = mesh(b -> {
                b.oval(MAGMA,14, a.x(),a.y(),a.z(),d*.78,d*.8,d*.8);
                b.sweep(CARAPACE,10,X,12, 0,a.y(),a.z(),d*.66,d*.66,
                        0,middle.y(),middle.z(),d,d, 0,end.y(),end.z(),d*.62,d*.62);
                var lo = a.plus(v.times(.54));
                var hi = a.plus(v.times(.69));
                b.sweep(CINDER,12,X,12, 0,lo.y(),lo.z(),d*1.04,d*1.04, 0,hi.y(),hi.z(),d*1.01,d*1.01);
                for (int s : SIDES) {
                    b.tine(MAGMA,14,X, s*d*.71,a.y(),a.z(),.013, s*d*1.04,middle.y(),middle.z(),.016,
                            s*d*.76,end.y(),end.z(),.009);
                }
            });
        }
    }

    private static void body(Builder b) {
        b.sweep(CARAPACE,9,X,18, 0,.49,-.88,.059,.042, 0,.49,-.67,.367,.282,
                0,.54,-.36,.501,.325, 0,.52,.11,.485,.277, 0,.51,.46,.393,.258,
                0,.54,.73,.204,.145, 0,.55,.80,.021,.02);
        for (int i = 0; i < 5; ++i) {
            double z = -.15+.176*i, rx = .495-.014*i*i;
            b.sweep(CINDER,10,X,16, 0,.585,z-.13,rx*.86,.19, 0,.582,z,rx,.283-.018*i,
                    0,.582,z+.14,rx*.88,.21-.014*i);
            b.oval(MAGMA,14,0,.829-.018*i,z+.038, .081,.052,.069);
        }
        b.ellipsoid(CARAPACE,9,0,.651,-.47,.492,.291,.387,10,16);
        for (int s : SIDES) {
            // The paired chelicerae angle inward below two ranks of incandescent eyes.
            b.sweep(CINDER,11,X,10, .192*s,.49,-.704,.131,.109, .173*s,.486,-.852,.128,.105,
                    .107*s,.405,-.960,.074,.092, .063*s,.356,-.853,.004,.004);
            b.tine(GOLD,12,Y, .212*s,.529,-.839,.018, .134*s,.478,-.991,.015, .087*s,.421,-.985,.001);
            b.tine(CINDER,12,Y, .047*s,.796,-.794,.029, .229*s,.839,-.704,.061,
                    .407*s,.814,-.531,.063, .501*s,.84,-.346,.002);
            b.tine(MAGMA,15,Y, .081*s,.762,-.840,.024, .238*s,.786,-.773,.028,
                    .389*s,.777,-.639,.003);
            eye(b,FLAME,s,.153,.66,-.818,.078,.37);
            b.oval(MAGMA,15,.308*s,.625,-.751,.041,.047,.049);
            b.oval(FLAME,15,.378*s,.608,-.689,.032,.031,.036);
            b.sweep(CARAPACE,9,X,8, .345*s,.77,-.3,.084,.075,
                    .509*s,.908,-.202,.065,.057, .62*s,.986,-.027,.003,.003);
        }
        gem(b,MAGMA,0,.849,-.748,.084,.116,.068);
    }

    private static final class Pincer {
        final int side;
        final HartMesh[][] legs = new HartMesh[4][];
        final HartMesh[] arm, finger, spurs;

        Pincer(int s) {
            side = s;
            arm = mesh(b -> claw(b,s));
            finger = mesh(b -> {
                b.sweep(CINDER,12,X,10, .894*s,.61,-1.072,.159,.138,
                        .747*s,.622,-1.271,.090,.093, .690*s,.65,-1.462,.06,.057,
                        .785*s,.647,-1.586,.002,.003);
                b.tine(FLAME,14,Y, .737*s,.638,-1.247,.038, .687*s,.651,-1.454,.035,
                        .787*s,.649,-1.59,.002);
            });
            spurs = mesh(b -> {
                for (int i = 0; i < 3; ++i) {
                    double z = -.71-.141*i;
                    b.sweep(i == 1 ? FLAME : MAGMA,15,X,6, 1.082*s,.779,z,.098,.074,
                            1.199*s,.94-.038*i,z-.004,.083,.054,
                            (1.27+.045*i)*s,1.19-.073*i,z+.14,.002,.002);
                }
            });
            for (int i = 0; i < legs.length; ++i) {
                int leg = i;
                legs[i] = mesh(b -> leg(b,s,leg));
            }
        }

        private static void leg(Builder b, int s, int i) {
            double start = -.355+i*.241, knee = -.53+i*.423, end = -.722+i*.606;
            double outer = 1.223-.068*pow(i-1.33,2);
            b.sweep(CARAPACE,9,Y,9, .307*s,.511,start,.12,.098, .605*s,.452,start+.035,.087,.084,
                    .81*s,.65,knee,.084,.071, .934*s,.687,knee+.049,.066,.074);
            b.oval(GOLD,11,.908*s,.673,knee+.04,.082,.073,.084);
            b.sweep(CINDER,10,X,10, .881*s,.698,knee,.081,.084, 1.042*s,.521,knee+.028,.093,.079,
                    outer*s,.179,end-.051,.046,.054, (outer-.017)*s,.012,end,.006,.009);
            b.tine(MAGMA,15,X,.94*s,.698,knee+.007,.01, 1.102*s,.533,knee+.037,.015,
                    (outer+.044)*s,.19,end-.047,.008);
        }

        private static void claw(Builder b, int s) {
            b.sweep(CARAPACE,9,Y,12,.288*s,.509,-.389,.116,.139,.605*s,.53,-.475,.171,.156,
                    .884*s,.523,-.515,.135,.12, 1.016*s,.578,-.762,.118,.136);
            b.oval(GOLD,11,.945*s,.577,-.682,.168,.163,.141);
            b.sweep(CINDER,12,X,16, .935*s,.554,-.636,.122,.128, 1.036*s,.602,-.79,.282,.239,
                    1.049*s,.634,-1.038,.311,.271, 1.091*s,.64,-1.32,.187,.176,
                    1.048*s,.721,-1.53,.114,.116,.843*s,.744,-1.696,.003,.003);
            b.tine(MAGMA,15,Y,1.265*s,.643,-.795,.009, 1.367*s,.654,-1.037,.042,
                    1.28*s,.66,-1.303,.031,1.122*s,.747,-1.578,.018,.844*s,.744,-1.691,.001);
            b.tine(FLAME,14,Y,.948*s,.584,-1.259,.023,.935*s,.652,-1.521,.032,
                    .841*s,.745,-1.694,.003);
            b.tine(GOLD,12,Y,.833*s,.72,-.843,.016, 1.005*s,.918,-1.031,.026,
                    1.063*s,.836,-1.339,.021,.962*s,.807,-1.612,.003);
            gem(b,FLAME,.976*s,.843,-1.097,.094,.094,.123);
            for (int i = 0; i < 3; ++i) {
                double z = -1.261-i*.099;
                b.tine(GOLD,12,Y,.965*s,.648,z,.061,(.84+.022*i)*s,.652,z-.024,.004);
            }
        }

        void render(GuardianRig r, Motion m) {
            for (int i = 0; i < legs.length; ++i) {
                double step = m.time*1.6 + i*PI/2 + (side == 1 ? PI : 0);
                r.joint(.355*side,.51,-.355+i*.241,0,side*.305*m.rush*sin(step),
                        side*.217*m.rush*max(0,cos(step)));
                r.draw(legs[i]);
                r.pop();
            }
            double lift = .034*m.breath + .445*m.raise + .147*m.ascend - .189*m.slam;
            double reach = .08*m.brace + .319*m.rush - .477*m.raise + .341*m.slam;
            r.joint(.32*side,.511,-.402,lift,side*reach,side*.07*m.cast);
            r.draw(arm);
            ornament(r,spurs,1.086*side,.78,-.909,m.phase);
            // Tilt the movable finger below the fixed one so the opening reads from head-on.
            double gape = .376+.065*m.breath+.233*m.raise-.337*m.slam-.206*m.rush;
            r.joint(.9*side,.627,-1.11,-gape,side*(.134+.066*m.breath+.34*m.raise-.14*m.slam),0);
            r.draw(finger);
            r.pop();
            r.pop();
        }
    }

    private static void sting(Builder b) {
        b.sweep(CINDER,11,X,14,0,1.664,.268,.102,.089, 0,1.688,.066,.183,.161,
                0,1.681,-.131,.147,.142,0,1.595,-.253,.111,.106);
        b.sweep(MAGMA,15,X,7,0,1.634,-.201,.104,.101, 0,1.552,-.329,.092,.087,
                0,1.38,-.367,.059,.043,0,1.246,-.251,.002,.002);
        for (int s : SIDES) {
            b.tine(GOLD,12,Y, .081*s,1.715,.211,.022, .177*s,1.732,.046,.021,
                    .137*s,1.701,-.144,.013,.017*s,1.599,-.288,.003);
        }
    }

    private static void flare(Builder b) {
        for (int s : SIDES) {
            b.sweep(FLAME,15,X,7, .054*s,1.73,.104,.083,.066,
                    .159*s,1.89,.127,.059,.051,.317*s,2.016,.225,.003,.003);
        }
    }

    @Override
    void render(GuardianRig r, Motion m) {
        left.render(r,m);
        right.render(r,m);
        r.joint(0,.54,0,.019*m.breath+.113*m.ascend-.063*m.brace,0,0);
        r.draw(thorax);
        for (int i = 0; i < tail.length; ++i) {
            var p = spine[i];
            double curl = (i < 3 ? -.105 : .173)*m.cast - .03*m.ascend + .09*m.rush
                    - .149*m.release + .015*sin(m.time*.162-i*.7);
            r.joint(0,p.y(),p.z(),curl,.042*sin(m.time*.14-i*.25),.025*cos(m.time*.15-i*.36));
            r.draw(tail[i]);
        }
        r.joint(0,1.661,.187,-.343*m.release+.1*m.cast,0,0);
        r.draw(venom);
        ornament(r,flare,0,1.75,.135,m.phase);
        r.pop();
        for (int i = 0; i < tail.length; ++i) r.pop();
        r.pop();
    }
}
