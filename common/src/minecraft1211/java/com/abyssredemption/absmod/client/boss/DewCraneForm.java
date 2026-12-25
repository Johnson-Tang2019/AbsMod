package com.abyssredemption.absmod.client.boss;

import static com.abyssredemption.absmod.client.boss.HartMesh.Vec.*;
import static com.abyssredemption.absmod.client.boss.WildPaint.*;
import static java.lang.Math.*;

import com.abyssredemption.absmod.client.boss.HartMesh.Builder;

/** Long S-curve neck, two rotating wing spars and a separate fan of flight feathers. */
final class DewCraneForm extends WildForm {
    static final DewCraneForm INSTANCE = new DewCraneForm();
    private final HartMesh[] breast = breast(), neck = neck(), head = head(), beak = beak(), tail = tail();
    private final Wing[] wings = {new Wing(-1),new Wing(1)};

    private static final class Wing {
        final int s;
        final HartMesh[] shoulder, primaries, crest, pinions;
        final Limb leg;

        Wing(int side) {
            s = side;
            shoulder = shoulder(s);
            primaries = primaries(s);
            pinions = pinions(s);
            crest = crest(s);
            leg = leg(s);
        }
    }

    @Override
    void render(GuardianRig r, Motion a) {
        double wind = sin(a.time*.29);
        double sweep = a.loft + a.ascend;
        double spread = .171+.716*sweep+.14*a.impact+.23*a.dash+.073*a.bloom;
        double beat = a.dash*sin(a.progress*PI);
        double pitch = .117*sweep-.093*a.prep-.185*a.impact-.1*a.dash;
        double lift = -.016+.014*a.breath-.042*a.stride-.071*a.prep-.112*a.impact-.041*a.rest;
        r.stack.pushPose();
        r.stack.translate(0,lift+.284*beat+.31*a.ascend,0);
        r.joint(0,1.285,.092,pitch,0,0);
        r.draw(breast);
        r.joint(0,1.395,.472,.16*wind-.44*spread+.27*a.prep,.163*sin(a.time*.137),0);
        r.draw(tail);
        r.pop();
        double bow = -.418*a.prep-.915*a.dash-.329*a.rest-.235*a.impact+.096*sweep+.036*a.breath;
        r.joint(0,1.436,-.332,bow,.36*a.turn,0);
        r.draw(neck);
        r.joint(0,2.224,-.562,a.nod-.81*bow+.058*sweep-.12*a.rest,.64*a.turn,.062*sin(.125*a.time));
        r.draw(head);
        r.joint(0,2.194,-.807,-.204*sweep-.06*a.prep-.157*a.impact,0,0);
        r.draw(beak);
        r.pop();
        for (var wing : wings) {
            int s = wing.s;
            r.joint(s*.061,2.318,-.493,.17*wind-.23*sweep,.138*s*sin(a.time*.16),0);
            r.draw(wing.crest);
            r.pop();
        }
        r.pop();
        r.pop();
        for (var wing : wings) {
            int s = wing.s;
            double roll = -.158+.709*sweep-.44*a.impact+.181*beat+.046*sin(a.time*.19);
            r.joint(.294*s,1.489,-.255,.04*wind-.25*a.impact, s*(-1.041+1.01*spread-.158*a.prep),
                    s*roll);
            r.draw(wing.shoulder);
            r.joint(.906*s,1.576,-.225,.047*wind,s*(-.32+.374*spread),s*(-.168+.11*wind-.3*sweep));
            r.draw(wing.primaries);
            if (a.bloom>0) {
                r.grow(.91*s,1.525,-.26,a.bloom);
                r.draw(wing.pinions);
            }
            r.pop();
            r.pop();
            double phase = a.gait + (s == 1 ? PI : 0);
            double tuck = .381*beat + .157*a.ascend;
            double up = .136*max(0,cos(phase))*a.stride + tuck;
            double forward = .235*sin(phase)*a.stride - .767*beat;
            wing.leg.place(r,1.285,.092,pitch,lift,up,forward,-1.093*beat+.31*up);
        }
        r.pop();
        r.pop();
    }

    private static HartMesh[] breast() {
        Builder b = new Builder();
        b.sweep(FEATHER,10,X,20,0,1.391,-.538,.037,.043,0,1.351,-.436,.243,.225,
                0,1.344,-.233,.326,.318,0,1.362,.002,.365,.333,
                0,1.412,.237,.301,.267,0,1.425,.467,.206,.167,0,1.441,.686,.012,.014);
        for (int s : SIDES) {
            for (int i=0; i<3; i++) {
                double x = (.072+.081*i)*s, z = -.412+.081*i;
                b.sweep(PEARL,10,X,10,x,1.514,z,.058,.058,x,1.362,z-.061,.103,.106,
                        x,1.157+.034*i,z-.015,.087,.059,x,1.026+.03*i,z+.191,.003,.004);
            }
            b.tine(GOLD,11,Y,.039*s,1.327,-.553,.012, .195*s,1.386,-.454,.017,
                    .287*s,1.424,-.33,.023,.32*s,1.494,-.107,.011);
        }
        b.oval(GOLD,11,0,1.327,-.535,.086,.125,.043);
        gem(b,JADE,0,1.317,-.572,.066,.117,.039);
        gem(b,ROSE,0,1.134,-.553,.035,.069,.028);
        return b.bake();
    }

    private static HartMesh[] neck() {
        Builder b = new Builder();
        b.sweep(PEARL,10,X,16,0,1.313,-.294,.184,.178,0,1.483,-.387,.19,.193,
                0,1.682,-.459,.147,.159,0,1.871,-.377,.104,.121,
                0,2.021,-.338,.095,.112,0,2.153,-.423,.089,.103,0,2.225,-.598,.093,.11);
        for (int s : SIDES) {
            b.tine(GOLD,12,X,.107*s,1.542,-.488,.011,.112*s,1.679,-.557,.019,
                    .084*s,1.877,-.447,.012,.074*s,2.036,-.391,.005);
            b.sweep(FEATHER,11,X,8,.052*s,1.723,-.344,.061,.064,
                    .089*s,1.639,-.257,.087,.086,.093*s,1.608,-.111,.071,.047,
                    .136*s,1.61,.131,.002,.002);
        }
        band(b,SILK,0,1.579,-.433,.186,.191,.074);
        band(b,GOLD,0,1.61,-.431,.188,.195,.023);
        gem(b,JADE,0,1.552,-.641,.047,.092,.037);
        return b.bake();
    }

    private static HartMesh[] head() {
        Builder b = new Builder();
        face(b,CRANE_EYE,2.227,-.609,.173,.17,.235,.405,1.216,.087,.954);
        b.sweep(GOLD,12,X,10,0,2.202,-.769,.107,.051,0,2.23,-.887,.079,.045,
                0,2.238,-1.091,.043,.029,0,2.198,-1.359,.001,.003);
        b.sweep(INK,10,X,8,0,2.196,-.834,.088,.012,0,2.194,-1.022,.047,.009,
                0,2.194,-1.351,.001,.001);
        b.oval(SILK,11,0,2.346,-.649,.136,.065,.162);
        b.sweep(JADE,14,X,10,0,2.335,-.643,.065,.024, 0,2.422,-.533,.067,.039,
                0,2.481,-.344,.047,.026, 0,2.57,-.163,.001,.002);
        gem(b,JADE,0,2.342,-.793,.048,.069,.024);
        for (int s : SIDES) {
            b.tine(GOLD,11,Y,.013*s,2.318,-.815,.014,.108*s,2.329,-.708,.017,
                    .149*s,2.315,-.606,.009,.122*s,2.336,-.52,.005);
            b.sweep(ROSE,14,Y,8,.139*s,2.204,-.581,.022,.022,.166*s,2.208,-.453,.034,.024,
                    .182*s,2.179,-.323,.006,.008,.192*s,2.167,-.27,.001,.001);
        }
        return b.bake();
    }

    private static HartMesh[] beak() {
        Builder b = new Builder();
        b.sweep(GOLD,11,X,8, 0,2.179,-.781,.091,.031, 0,2.171,-.873,.071,.022,
                0,2.179,-1.054,.039,.014,0,2.19,-1.334,.001,.002);
        return b.bake();
    }

    private static HartMesh[] crest(int s) {
        Builder b = new Builder();
        for (int i=0; i<3; i++) {
            b.sweep(i==1 ? ROSE : JADE,14,X,8,.059*s,2.318,-.493,.047,.033,
                    (.101+.059*i)*s,2.414-.018*i,-.284,.051,.029,
                    (.137+.109*i)*s,2.448-.081*i,-.093-.067*i,.033,.02,
                    (.221+.147*i)*s,2.5-.166*i,.124-.087*i,.001,.001);
        }
        return b.bake();
    }

    private static HartMesh[] shoulder(int s) {
        Builder b = new Builder();
        b.sweep(FEATHER,10,Y,14, .203*s,1.461,-.174,.154,.153,.453*s,1.486,-.173,.257,.243,
                .718*s,1.558,-.201,.204,.218,.909*s,1.571,-.223,.154,.174,1.047*s,1.561,-.255,.007,.009);
        for (int i=0; i<5; i++) {
            double x = .34+.115*i;
            b.sweep(i%2==0 ? FEATHER : PEARL,10,X,8, x*s,1.536,-.269,.067,.055,
                    (x+.067)*s,1.38,-.089,.111,.081,(x+.088)*s,1.21,.077,.091,.067,
                    (x+.14)*s,1.031+.022*i,.244,.001,.001);
        }
        b.tine(GOLD,11,Y,.269*s,1.496,-.349,.022,.477*s,1.603,-.392,.027,
                .771*s,1.642,-.406,.022, .983*s,1.596,-.399,.011);
        for (int i=0; i<3; i++) {
            double x=.365+.126*i;
            b.sweep(i==1 ? ROSE : JADE,14,X,8,x*s,1.529,-.356,.024,.03,
                    (x+.062)*s,1.41,-.366,.073,.039,(x+.123)*s,1.273,-.278,.061,.044,
                    (x+.171)*s,1.18,-.139,.001,.002);
        }
        b.oval(GOLD,11,.473*s,1.553,-.389,.116,.127,.04);
        gem(b,ROSE,.473*s,1.553,-.421,.092,.116,.03);
        return b.bake();
    }

    private static HartMesh[] primaries(int s) {
        Builder b = new Builder();
        for (int i=0; i<9; i++) {
            double t = i/8.0;
            double x = .824+.28*t, y = 1.414+.261*t, z = -.14-.121*t;
            double dx = .281+.975*t, dy = -.512+.671*t, dz = .432-.317*t;
            var paint = i%3 == 0 ? JADE : (i%3 == 1 ? FEATHER : ROSE);
            b.sweep(paint,paint==FEATHER?11:14,Z,10,x*s,y,z,.039,.081,
                    (x+.33*dx)*s,y-.023+.29*dy,z+.26*dz,.12,.123,
                    (x+.73*dx)*s,y-.06+.68*dy,z+.69*dz,.071,.096,
                    (x+dx)*s,y+dy,z+dz,.003,.002);
            b.sweep(FEATHER,10,Z,8, (x-.084)*s,y,z-.041,.051,.042,
                    (x+.201)*s,y-.043+.16*dy,z-.057,.089,.078,
                    (x+.44+.065*t)*s,y-.109+.36*dy,z+.011,.002,.001);
        }
        b.tine(GOLD,12,Y,.832*s,1.612,-.406,.023,1.123*s,1.671,-.365,.021,
                1.428*s,1.693,-.334,.014,1.722*s,1.726,-.287,.001);
        return b.bake();
    }

    private static HartMesh[] pinions(int s) {
        Builder b = new Builder();
        for (int i=0; i<3; i++) {
            b.sweep(JADE,15,Z,8, .943*s,1.635,-.263,.052,.081, 1.329*s,1.721+.041*i,-.246,.062,.103,
                    (1.913-.216*i)*s,1.872+.126*i,-.233,.056,.062, (2.416-.274*i)*s,2.14+.142*i,-.176,.001,.002);
        }
        return b.bake();
    }

    private static HartMesh[] tail() {
        Builder b = new Builder();
        for (int i=-3; i<=3; i++) {
            b.sweep(i==0 ? ROSE : (abs(i)==2 ? JADE : FEATHER), abs(i)==2?14:10,X,8,
                    .047*i,1.421,.356,.102,.081, .091*i,1.419,.735,.097,.105,
                    .118*i,1.317+.019*abs(i),1.102-.059*abs(i),.067,.044,
                    .155*i,1.431-.086*abs(i),1.612-.152*abs(i),.001,.002);
        }
        return b.bake();
    }

    private static Limb leg(int s) {
        Builder thigh = new Builder(), shin = new Builder(), foot = new Builder();
        double x = .154*s;
        thigh.sweep(PEARL,10,X,10,x,1.335,.031,.128,.126,x,1.131,.094,.119,.125,
                x,1.01,.159,.078,.082,x,.967,.168,.039,.039);
        thigh.tine(INK,10,X,x,1.095,.129,.045,x,.615,.283,.036);
        thigh.oval(INK,11,x,.615,.283,.052,.045,.054);
        shin.tine(INK,10,X,x,.638,.289,.039,x,.331,.17,.031,x,.091,.057,.036);
        shin.tine(GOLD,11,X,x,.242,.134,.044,x,.177,.1,.043);
        foot.oval(INK,10,x,.078,.051,.059,.051,.073);
        for (int i=-1; i<=1; i++) {
            foot.tine(INK,10,Y,x,.077,.052,.039,x+.08*i,.031,-.095,.034,
                    x+.137*i,.035,-.274+.061*i*i,.024,x+.159*i,.017,-.33+.065*i*i,.003);
        }
        foot.tine(INK,10,Y,x,.071,.054,.031,x,.025,.159,.022,x,.018,.218,.004);
        return new Limb(s,x,1.285,.043,.615,.283,.091,.057,thigh,shin,foot);
    }
}
