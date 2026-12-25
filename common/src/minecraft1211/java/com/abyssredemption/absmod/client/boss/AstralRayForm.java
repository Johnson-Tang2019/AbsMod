package com.abyssredemption.absmod.client.boss;

import com.abyssredemption.absmod.client.boss.HartMesh.Builder;
import com.abyssredemption.absmod.client.boss.HartMesh.Sample;
import com.abyssredemption.absmod.client.boss.HartMesh.Vec;

import static com.abyssredemption.absmod.client.boss.AstralForm.Material.*;
import static com.abyssredemption.absmod.client.boss.HartMesh.Vec.*;
import static java.lang.Math.*;

/** A gliding manta. Two skins share the same swept leading edge and close at the trailing edge. */
final class AstralRayForm extends AstralForm {
    static final AstralRayForm INSTANCE = new AstralRayForm();
    private static final double JOINT = .54;

    private final HartMesh[] body = mesh(AstralRayForm::body);
    private final HartMesh[] orbit = mesh(AstralRayForm::orbit);
    private final Fin left = new Fin(-1), right = new Fin(1);
    private final HartMesh[][] tail = new HartMesh[4][];

    private AstralRayForm() {
        for (int i = 0; i < tail.length; i++) {
            double z = .899 + i*.749, radius = .124-.026*i;
            tail[i] = mesh(b -> {
                b.oval(NEBULA,11,0,1.044,z,radius,radius,radius);
                b.sweep(NIGHT,11,X,10,0,1.044,z,radius,radius,
                        0,1.063,z+.41,radius*.73,radius*.69,0,1.044,z+.749,radius-.023,radius-.023);
                b.tine(AURORA,14,X,0,1.044+radius,z,.016,0,1.064+radius*.69,z+.404,.012,
                        0,1.027+radius,z+.754,.01);
                b.oval(GOLD,13,0,1.059,z+.197,radius*.967,radius*.93,.056);
                if (radius < .055) {
                    for (int s : SIDES) {
                        b.sweep(AURORA,15,X,8, 0,1.065,z+.402,.028,.028,
                                .116*s,1.099,z+.64,.087,.024,.22*s,1.248,z+.936,.002,.001);
                    }
                    gem(b,OPAL,0,1.037,z+.759,.061,.141,.061);
                }
            });
        }
    }

    private static void body(Builder b) {
        b.sweep(NIGHT,10,X,24,0,.973,-1.194,.045,.042,0,1.003,-1.12,.387,.191,
                0,1.06,-.901,.608,.313,0,1.067,-.536,.773,.362,0,1.093,.003,.766,.327,
                0,1.058,.437,.537,.246,0,1.047,.968,.178,.138,0,1.042,1.189,.084,.078);
        b.sweep(PEARL,11,X,20,0,.952,-1.186,.149,.061,0,.928,-1.069,.408,.178,
                0,.852,-.74,.593,.216,0,.83,-.312,.571,.222,0,.896,.132,.474,.141,
                0,.977,.689,.221,.081,0,1.015,.989,.117,.003);
        b.sweep(INK,9,Y,12,-.446,.946,-1.049,.003,.007,-.26,.951,-1.136,.056,.055,
                0,.939,-1.186,.061,.032,.26,.951,-1.136,.056,.055,.446,.946,-1.049,.003,.007);
        b.sweep(AURORA,13,Y,10,-.377,.931,-1.054,.001,.002,0,.873,-1.187,.016,.031,
                .377,.931,-1.054,.001,.002);
        b.sweep(NEBULA,13,X,10, 0,1.361,-.035,.154,.091,0,1.491,.354,.097,.216,
                0,1.705,.746,.04,.109,0,1.714,.912,.002,.002);
        for (int s : SIDES) {
            b.tine(AURORA,14,Y, .062*s,1.179,-1.097,.022, .263*s,1.29,-.948,.049,
                    .547*s,1.332,-.6,.035,.671*s,1.259,-.227,.011);
            b.tine(GOLD,13,Y,.051*s,1.204,-1.061,.009,.247*s,1.303,-.94,.016,
                    .543*s,1.353,-.582,.019,.599*s,1.314,-.401,.002);
            b.oval(NEBULA,11,.468*s,1.063,-.924,.179,.16,.182);
            eye(b,PEARL,s,.536,1.092,-1.044,.084,.42);
            for (int i = 0; i < 4; i++) {
                double z = -.643+.136*i;
                b.tine(NIGHT,10,X,.165*s,.637,z,.003,.297*s,.653,z+.029,.021,
                        .448*s,.706,z+.101,.004);
            }
        }
        gem(b,GOLD,0,1.221,-1.065,.112,.149,.063);
        gem(b,AURORA,0,1.229,-1.103,.084,.112,.055);
    }

    private static final class Fin {
        final int side;
        final HartMesh[] proximal, distal, lobe, stream;

        Fin(int s) {
            side = s;
            proximal = mesh(b -> sheet(b,0,JOINT));
            distal = mesh(b -> sheet(b,JOINT,1));
            lobe = mesh(b -> {
                // The cephalic lobes curl up and out from the corners of the mouth.
                b.sweep(NEBULA,11,X,12,.445*s,.963,-.804,.174,.123,.562*s,.913,-1.097,.129,.101,
                        .65*s,.915,-1.37,.081,.079,.804*s,1.066,-1.559,.037,.051,
                        .957*s,1.208,-1.474,.002,.002);
                b.tine(AURORA,15,Y,.419*s,.958,-.976,.039,.513*s,.977,-1.229,.027,
                        .621*s,.977,-1.397,.024,.81*s,1.096,-1.588,.012,.941*s,1.209,-1.478,.002);
                b.tine(GOLD,12,Y,.637*s,.953,-1.117,.021,.718*s,.969,-1.353,.024,
                        .861*s,1.113,-1.504,.009);
            });
            stream = mesh(b -> {
                b.sweep(AURORA,14,Y,9,2.438*s,1.336,.753,.038,.033,2.756*s,1.326,1.29,.133,.073,
                        2.994*s,1.563,1.685,.085,.035,2.948*s,1.494,2.353,.002,.003);
                b.tine(PEARL,15,Y,2.679*s,1.35,1.09,.011,2.873*s,1.159,1.599,.023,
                        2.79*s,1.095,2.012,.006);
                gem(b,OPAL,2.793*s,1.092,2.011,.033,.087,.037);
            });
        }

        private Vec surface(double u, double v, double face) {
            double front = -.941+2.25*u-.452*sin(PI*u);
            double chord = .016+2.062*pow(1-u,.79)+.079*sin(3*PI*u)*(1-u);
            double arch = sin(PI*v);
            double y = 1.004+.319*sin(1.22*PI*u)+.624*u*u;
            y += .055*arch + face*(.004+.232*(1-u))*sqrt(max(0,arch));
            return new Vec(side*(.295+2.512*u),y,front+chord*v);
        }

        private void sheet(Builder b, double min, double max) {
            int span = 14;
            for (int face : SIDES) {
                b.patch(face == 1 ? NIGHT : NEBULA,11,span,16,side*face < 0,(t,f) -> {
                    double u = min+t*(max-min);
                    return new Sample(surface(u,f,face),u,f);
                });
                b.patch(AURORA,14,span,4,side*face < 0,(t,f) -> {
                    double u = min+t*(max-min);
                    var point = surface(u,.011+f*.132,face).plus(Y.times(.012*face));
                    return new Sample(point,u,f);
                });
                b.patch(AURORA,12,span,4,side*face < 0,(t,f) -> {
                    double u = min+t*(max-min);
                    double v = .754+.056*sin(3*PI*u)+f*.161;
                    return new Sample(surface(u,v,face).plus(Y.times(.014*face)),u,f);
                });
            }
            for (double v : new double[]{0,1}) {
                double[] stations = new double[24];
                for (int i = 0; i < 6; ++i) {
                    var p = surface(min+(max-min)*i/5,v,1);
                    stations[4*i] = p.x();
                    stations[4*i+1] = p.y();
                    stations[4*i+2] = p.z();
                    stations[4*i+3] = v == 0 ? .023 : .013;
                }
                b.tine(v == 0 ? GOLD : PEARL,14,Y,stations);
            }
            for (int i = 0; i < 5; ++i) {
                double u = min+(max-min)*(i+.5)/5;
                double v = .451+.137*sin(19*u);
                var p = surface(u,v,1);
                double radius = i%2 == 0 ? .051 : .026;
                b.oval(PEARL,15,p.x(),p.y(),p.z(),radius,radius*.68,radius);
                if (i%2 == 0) {
                    var q = surface(u,v,-1);
                    b.oval(PEARL,15,q.x(),q.y(),q.z(),radius,radius*.65,radius);
                }
            }
        }

        void render(GuardianRig r, Motion m) {
            // Reduce the idle ripple while the fin is actively striking or skimming the ground.
            double stroke = max(m.slam,m.rush);
            double beat = .178*sin(m.time*.208)*(1-.71*stroke);
            double roll = beat + .253*m.raise - .287*m.slam + .107*m.cast - .068*m.rush + .09*m.ascend;
            r.joint(.44*side,1.021,-.943,-.121*m.brace+.139*m.ascend,
                    .061*side*cos(m.time*.129),side*.151*m.cast);
            r.draw(lobe);
            r.pop();
            r.joint(.344*side,1.082,.037,0,-side*.188*m.rush,side*roll);
            r.draw(proximal);
            var pivot = surface(JOINT,.5,0);
            r.joint(pivot.x(),pivot.y(),pivot.z(),0,0,
                    side*(.251*sin(m.time*.208-1.19)*(1-.65*stroke)+.252*m.raise-.065*m.slam+.179*m.ascend));
            r.draw(distal);
            ornament(r,stream,2.445*side,1.348,.765,m.phase);
            r.pop();
            r.pop();
        }
    }

    private static void orbit(Builder b) {
        for (int i = 0; i < 8; i++) {
            double arc = i*PI/4;
            double radius = .968;
            double x = radius*cos(arc), z = radius*sin(arc);
            gem(b,i%2 == 0 ? OPAL : AURORA,x,1.731,z,.047,i%2 == 0 ? .131 : .062,.047);
            b.tine(GOLD,14,Y,x,1.731,z,.008,radius*cos(arc+.28),1.731,radius*sin(arc+.28),.011,
                    radius*cos(arc+.55),1.731,radius*sin(arc+.55),.005);
        }
    }

    @Override
    void render(GuardianRig r, Motion m) {
        double pitch = -.131*m.brace+.099*m.rush+.096*m.raise-.102*m.slam+.268*m.ascend;
        double lift = .176*m.cast+.213*m.ascend+.101*m.raise+.113*m.slam+.138*m.rush-.046*m.recovery;
        r.stack.translate(0,.079*sin(m.time*.208-.747)+lift,0);
        r.joint(0,1.022,0,pitch,0,.042*m.breath+.079*m.cast*sin(m.time*.237));
        r.draw(body);
        left.render(r,m);
        right.render(r,m);
        r.joint(0,1.731,0,.143*m.breath,m.time*.046+.786*m.cast,.158*cos(m.time*.131));
        ornament(r,orbit,0,1.731,0,max(.734*m.cast,m.phase));
        r.pop();
        for (int i = 0; i < tail.length; ++i) {
            r.joint(0,1.044,.899+.749*i,.096*cos(m.time*.196-i*.57)-.166*m.ascend,
                    .159*sin(m.time*.162-i*.727),0);
            r.draw(tail[i]);
        }
        for (int i = 0; i < tail.length; ++i) r.pop();
        r.pop();
    }
}
