package com.abyssredemption.absmod.client.boss;

import com.abyssredemption.absmod.client.boss.HartMesh.Builder;

import static com.abyssredemption.absmod.client.boss.AstralForm.Material.*;
import static com.abyssredemption.absmod.client.boss.HartMesh.Vec.*;
import static java.lang.Math.*;

/** Paired folding wings have separate flight feathers, mantle coverts and an awakened outer fan. */
final class EmberPhoenixForm extends AstralForm {
    static final EmberPhoenixForm INSTANCE = new EmberPhoenixForm();

    private final HartMesh[] breast = mesh(EmberPhoenixForm::body);
    private final HartMesh[] head = mesh(EmberPhoenixForm::head);
    private final HartMesh[] beak = mesh(b -> b.sweep(GOLD,12,X,10,
            0,1.907,-.921,.116,.064,0,1.908,-1.08,.076,.046,0,1.937,-1.207,.002,.002));
    private final HartMesh[] diadem = mesh(EmberPhoenixForm::diadem);
    private final Wing left = new Wing(-1), right = new Wing(1);
    private final HartMesh[][] plumes = new HartMesh[7][];

    private EmberPhoenixForm() {
        for (int i = -3; i <= 3; ++i) {
            int index = i;
            plumes[i+3] = mesh(b -> plume(b,index));
        }
    }

    private static void body(Builder b) {
        b.sweep(SCARLET,11,X,18,0,1.593,-.623,.095,.103,0,1.49,-.491,.302,.346,
                0,1.359,-.23,.423,.454,0,1.305,.143,.371,.398,
                0,1.365,.488,.256,.241,0,1.486,.738,.118,.114);
        b.sweep(ROSE,11,X,14,0,1.394,-.288,.297,.32,0,1.587,-.493,.285,.242,
                0,1.815,-.582,.182,.182,0,1.97,-.706,.165,.148);
        for (int s : SIDES) {
            // A pale throat and curled gold neck feathers frame the pendant.
            for (int i = 0; i < 4; ++i) {
                double x = .075 + .071*i;
                double y = 1.253+.087*i;
                double z = -.617+.055*i;
                b.sweep(i % 2 == 0 ? DOWN : FLAME,12,X,8, .083*s,1.85,-.696,.096,.055,
                        x*s,1.627+.039*i,z-.094,.101,.073,
                        (x+.036)*s,y+.025,z,.067,.061, (x+.131)*s,y-.024,z+.194,.002,.002);
            }
            b.tine(GOLD,13,Y,0,1.353,-.718,.016,.154*s,1.483,-.683,.028,
                    .256*s,1.663,-.58,.026,.207*s,1.831,-.519,.008);
            b.sweep(SCARLET,10,X,10,.183*s,1.223,.102,.135,.137, .205*s,.941,.161,.128,.11,
                    .217*s,.764,.194,.057,.061);
            b.tine(GOLD,12,X, .213*s,.814,.189,.045,.219*s,.707,.204,.046,.223*s,.552,.112,.032);
            for (int i = -1; i <= 1; ++i) {
                double x = .222+.074*i;
                b.tine(GOLD,12,X,.221*s,.593,.129,.031,x*s,.561,.041,.024,
                        (x+.015*i)*s,.487,.017,.016,x*s,.459,.064,.002);
            }
        }
        b.sweep(DOWN,12,X,12, 0,1.91,-.776,.128,.104,0,1.749,-.759,.162,.114,
                0,1.609,-.688,.134,.094, 0,1.424,-.649,.003,.003);
        gem(b,GOLD,0,1.406,-.696,.102,.21,.063);
        gem(b,ROSE,0,1.417,-.74,.074,.161,.047);
    }

    private static void head(Builder b) {
        b.ellipsoid(SCARLET,11,0,2.012,-.784,.263,.252,.28,12,18);
        b.sweep(GOLD,13,X,14, 0,1.983,-.916,.135,.105, 0,1.988,-1.052,.118,.082,
                0,1.975,-1.175,.063,.063, 0,1.932,-1.238,.034,.037,
                0,1.866,-1.241,.001,.001);
        for (int s : SIDES) {
            eye(b,AURORA,s,.172,2.036,-.96,.076,.4);
            b.tine(GOLD,13,X,.06*s,2.079,-1.043,.016,.215*s,2.125,-.966,.028,
                    .294*s,2.194,-.796,.017,.33*s,2.264,-.637,.001);
            b.sweep(DOWN,12,Y,9,.123*s,1.962,-.996,.028,.019,.231*s,1.933,-.875,.046,.034,
                    .288*s,1.968,-.701,.048,.026,.416*s,2.071,-.525,.002,.001);
            for (int i = 0; i < 3; ++i) {
                double y = 2.268+.148*i;
                double x = .549-.145*i;
                b.sweep(i == 1 ? ROSE : FLAME, 13+i%2, X,10,
                        .127*s,2.096,-.816,.083,.074, x*.571*s,y-.10,-.664,.088,.062,
                        x*.911*s,y,-.442,.066,.047, x*s,y+.089,-.214,.002,.002);
            }
        }
        b.sweep(FLAME,14,X,10,0,2.144,-.841,.083,.079,0,2.379,-.798,.08,.062,
                0,2.571,-.628,.044,.038,0,2.735,-.393,.002,.002);
        gem(b,OPAL,0,2.13,-1.037,.048,.091,.024);
    }

    private static void diadem(Builder b) {
        for (int s : SIDES) {
            b.tine(GOLD,15,Z, .33*s,1.911,-.3,.003,.602*s,2.143,-.3,.022,
                    .619*s,2.518,-.3,.024,.409*s,2.82,-.3,.015,0,2.945,-.3,.01);
            for (int i = 0; i < 4; ++i) {
                double a = .414 + i*.376;
                double x = sin(a), y = cos(a);
                b.tine(FLAME,15,Z,.636*x*s,2.292+.643*y,-.301,.005,
                        .716*x*s,2.292+.713*y,-.28,.034,.854*x*s,2.292+.86*y,-.237,.002);
            }
        }
        gem(b,OPAL,0,2.981,-.3,.066,.132,.057);
    }

    private static final class Wing {
        final int s;
        final HartMesh[] shoulder, flight, fire;

        Wing(int side) {
            s = side;
            shoulder = mesh(b -> {
                b.sweep(SCARLET,11,Y,12,.216*s,1.489,-.236,.16,.209,
                        .564*s,1.705,-.211,.224,.229,.916*s,1.827,-.17,.185,.174,
                        1.273*s,2.034,-.184,.143,.103);
                for (int i = 0; i < 6; ++i) {
                    double u = i/5., x = .405 + .761*u, y = 1.583+.403*u;
                    b.sweep(i%2 == 0 ? SCARLET : ROSE,11,X,9,
                            x*s,y,-.246,.111,.095, (x+.078)*s,y-.222,-.136,.163,.092,
                            (x+.137)*s,y-.478,.181,.116,.054,
                            (x+.298)*s,y-.688+.133*u,.482,.002,.002);
                    b.sweep(FLAME,13,X,8, x*s,y+.096,-.33,.055,.043,
                            (x+.1)*s,y-.126,-.318,.113,.056,(x+.256)*s,y-.303,-.284,.001,.001);
                }
                b.tine(GOLD,14,Z,.217*s,1.555,-.439,.03,.599*s,1.819,-.406,.041,
                        .921*s,1.921,-.302,.024,1.233*s,2.058,-.297,.011);
                gem(b,OPAL,.597*s,1.732,-.425,.065,.102,.051);
            });
            flight = mesh(b -> {
                b.sweep(FLAME,13,Y,10,1.076*s,1.958,-.196,.116,.122,1.481*s,2.122,-.164,.138,.129,
                        1.908*s,2.249,-.085,.064,.079,2.317*s,2.434,.001,.002,.002);
                for (int i = 0; i < 9; ++i) {
                    double u = i/8., x = 1.064 + .539*u, y = 1.771+.421*u;
                    double ex = 1.655+1.085*sin(1.698*u), ey = 1.192+1.433*pow(u,1.56);
                    double ez = .81-.564*u;
                    b.sweep(i%3 == 1 ? ROSE : SCARLET,12,Y,10,
                            x*s,y,-.121,.123,.067, (x*.621+ex*.379)*s,y-.159+.227*u,.022,.187,.082,
                            (x*.245+ex*.755)*s,ey*.724+y*.276-.097,ez*.635,.124,.049,
                            ex*s,ey,ez,.003,.002);
                    b.tine(FLAME,14,Y, x*s,y,-.171,.022,(x*.621+ex*.379)*s,y-.133+.227*u,-.05,.025,
                            (x*.245+ex*.755)*s,ey*.724+y*.276-.077,ez*.635-.043,.015,ex*s,ey,ez,.002);
                }
                for (int i = 0; i < 6; ++i) {
                    double u = i/5., x = 1.065+.578*u, y = 1.956+.218*u;
                    b.sweep(i%2 == 1 ? FLAME : DOWN,13,Y,8,x*s,y,-.214,.085,.051,
                            (x+.208)*s,y-.226+.167*u,-.154,.137,.058,
                            (x+.442)*s,y-.388+.37*u,-.077,.003,.004);
                }
            });
            fire = mesh(b -> {
                for (int i = 0; i < 5; ++i) {
                    double u = i/4.;
                    b.sweep(i%2 == 0 ? FLAME : DOWN,15,Y,8,1.495*s,2.061,.141,.063,.056,
                            2.041*s,1.951+.322*u,.202,.106,.045,
                            (2.46+.246*u)*s,1.509+1.031*u,.379,.084,.03,
                            (2.587+.386*u)*s,1.498+1.37*u,.624,.002,.002);
                }
            });
        }

        void render(GuardianRig r, Motion m) {
            double wingbeat = sin(m.time*.294);
            double dive = max(m.brace,m.rush);
            double beat = .119*wingbeat + .145*m.ascend + .207*m.raise - .374*m.slam - .246*dive + .112*m.cast;
            r.joint(.239*s,1.476,-.209,.059*m.breath,-s*dive*.622,s*beat);
            r.draw(shoulder);
            r.joint(1.154*s,1.966,-.169,0,-s*(.113+.107*m.breath+.633*dive),
                    s*(.137*sin(m.time*.294-.793)+.102*m.raise-.116*m.slam));
            r.draw(flight);
            ornament(r,fire,1.493*s,2.078,.147,m.phase);
            r.pop();
            r.pop();
        }
    }

    private static void plume(Builder b, int i) {
        int k = abs(i);
        double x = i*.384, length = 3.494-.343*k, y = .696+.175*k;
        b.sweep(k%2 == 0 ? SCARLET : ROSE,12,X,9, .054*i,1.394,.521,.112,.069,
                x*.38,1.487,1.073,.14,.074,x*.762,y+.204,length*.609,.116,.05,
                x*.944,y,length*.823,.173,.059,x,y+.227,length,.002,.002);
        b.tine(FLAME,14,X,.061*i,1.452,.542,.017,x*.389,1.561,1.087,.026,
                x*.749,y+.258,length*.61,.023,x*.943,y+.056,length*.828,.019,x,y+.23,length,.002);
        b.oval(GOLD,13,x*.944,y+.054,length*.825,.091,.033,.17);
        b.oval(OPAL,15,x*.944,y+.089,length*.825,.058,.022,.103);
    }

    @Override
    void render(GuardianRig r, Motion m) {
        double dive = max(m.brace,m.rush);
        r.stack.translate(0,.067*sin(m.time*.294-.69)+.172*m.ascend+.087*m.cast+.057*m.slam,0);
        r.joint(0,1.379,0,.09*m.raise-.279*dive+.13*m.ascend-.075*m.recovery,0,.032*m.breath);
        r.draw(breast);
        left.render(r,m);
        right.render(r,m);
        r.joint(0,1.821,-.622,.083*m.breath+.302*m.cast-.274*dive+.34*m.ascend,
                m.look+.049*cos(m.time*.118),.037*sin(m.time*.202));
        r.draw(head);
        r.joint(0,1.938,-.931,-.046-.333*m.cast-.251*m.slam-.216*m.ascend,0,0);
        r.draw(beak);
        r.pop();
        r.pop();
        ornament(r,diadem,0,2.264,-.301,m.phase);
        for (int i = -3; i <= 3; i++) {
            r.joint(i*.047,1.442,.58,.084*sin(m.time*.229-i*.417)-.064*m.cast,
                    .123*sin(m.time*.173+i*.23)+i*(.065*m.phase+.081*m.cast),.071*m.breath);
            r.draw(plumes[i+3]);
            r.pop();
        }
        r.pop();
    }
}
