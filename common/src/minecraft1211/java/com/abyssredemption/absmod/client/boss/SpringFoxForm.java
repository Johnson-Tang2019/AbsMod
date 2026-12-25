package com.abyssredemption.absmod.client.boss;

import static com.abyssredemption.absmod.client.boss.HartMesh.Vec.*;
import static com.abyssredemption.absmod.client.boss.WildPaint.*;
import static java.lang.Math.*;

import com.abyssredemption.absmod.client.boss.HartMesh.Builder;

/** A spring spirit with three independently articulated plumes. Two more open after the awakening. */
final class SpringFoxForm extends WildForm {
    static final SpringFoxForm INSTANCE = new SpringFoxForm();
    private final HartMesh[] torso = torso(), ruff = ruff(), head = head();
    private final Flank[] flanks = {new Flank(-1),new Flank(1)};
    private final Plume[] plumes = {new Plume(-2),new Plume(-1),new Plume(0),new Plume(1),new Plume(2)};

    private static final class Flank {
        final int s;
        final Limb front, back;
        final HartMesh[] ear, veil;

        Flank(int side) {
            s = side;
            front = leg(s,true);
            back = leg(s,false);
            ear = ear(s);
            veil = veil(s);
        }
    }

    private static final class Plume {
        final int index;
        final HartMesh[] trunk, brush, glow;

        Plume(int index) {
            this.index = index;
            int s = index < 0 ? -1 : 1;
            trunk = trunk();
            brush = brush(s);
            glow = glow(s);
        }
    }

    @Override
    void render(GuardianRig r, Motion a) {
        double cast = a.ascend+a.cast;
        double pitch = .265*a.loft-.171*a.prep-.112*a.dash-.184*a.impact-.069*a.rest;
        double lift = -.018+.013*a.breath-.079*a.prep-.054*a.impact-.053*a.stride-.031*a.rest;
        r.stack.pushPose();
        r.stack.translate(0,lift,0);
        r.joint(0,.786,.347,pitch,0,0);
        r.draw(torso);
        for (var plume : plumes) {
            int i = plume.index;
            if (abs(i)==2 && a.bloom<=0) continue;
            double wave = a.time*.144+.78*i;
            double fan = .751-.077*a.bloom+.117*a.loft+.037*cast-.263*a.dash-.066*a.rest;
            double curl = -.24+a.dash*.96+.351*a.prep+.189*a.rest+.092*sin(wave);
            r.joint(0,.832,.482,curl, .148*sin(wave*.84), -i*fan+.064*cos(wave));
            if (abs(i)==2) r.grow(0,.832,.482,a.bloom);
            r.draw(plume.trunk);
            r.joint(0,1.605,1.176,-.196*sin(wave-.89)-.13*cast,.078*cos(wave+.38),.194*sin(wave+.95));
            r.draw(plume.brush);
            r.joint(0,1.817,1.026,0,0,.089*cos(wave));
            r.draw(plume.glow);
            r.pop();
            r.pop();
            r.pop();
        }
        for (var side : flanks) {
            int s = side.s;
            place(r,a,side.front,pitch,lift,true);
            place(r,a,side.back,pitch,lift,false);
            r.joint(.254*s,.926,-.408,.151*sin(a.time*.235+s)+a.dash*.049,
                    s*.094*cos(a.time*.218),s*(.253*a.loft+.17*cast));
            r.draw(side.veil);
            r.pop();
        }
        r.joint(0,.893,-.365,-.196*a.prep+.173*cast-.211*a.rest+.044*a.breath,.27*a.turn,0);
        r.draw(ruff);
        r.joint(0,1.15,-.584, a.nod-.48*pitch+.176*cast-.093*a.prep,.73*a.turn,.074*cos(.12*a.time));
        r.draw(head);
        for (var side : flanks) {
            int s = side.s;
            r.joint(.169*s,1.318,-.539,.119*sin(.155*a.time+s)+.68*a.dash+.371*a.prep,
                    s*.084*cos(a.time*.23), s*(-.25*a.rest+.094*cos(.226*a.time+2*s)));
            r.draw(side.ear);
            r.pop();
        }
        r.pop();
        r.pop();
        r.pop();
        r.pop();
    }

    private static void place(GuardianRig r, Motion a, Limb leg, double pitch, double lift, boolean front) {
        double phase = a.gait + (front?0:PI+.33) + (leg.side<0 ? PI*(1-.76*a.dash) : 0);
        double step = max(0,cos(phase))*a.stride;
        double tuck = front ? a.loft : 0;
        double up = step*(.146+.096*a.dash)+tuck*(.497+.033*leg.side);
        double forward = .122*tuck+a.stride*(.22+.075*a.dash)*sin(phase);
        leg.place(r,.786,.347,pitch,lift,up,forward,.27*step-.71*tuck);
    }

    private static HartMesh[] torso() {
        Builder b = new Builder();
        b.sweep(WAVE,10,X,18, 0,.87,-.531,.008,.003, 0,.825,-.382,.231,.272,
                0,.797,-.197,.262,.29,0,.814,.046,.213,.241,0,.819,.292,.239,.261,
                0,.811,.455,.217,.203,0,.819,.575,.046,.037);
        b.sweep(PEARL,10,X,12,0,.698,-.392,.179,.179,0,.678,-.199,.206,.187,
                0,.701,.109,.169,.142,0,.735,.327,.098,.091);
        return b.bake();
    }

    private static HartMesh[] ruff() {
        Builder b = new Builder();
        b.sweep(PEARL,10,X,16,0,.693,-.316,.177,.193,0,.877,-.401,.296,.301,
                0,1.04,-.519,.227,.241,0,1.143,-.556,.161,.173);
        for (int s : SIDES) {
            for (int i=0; i<3; i++) {
                double x = .075+.083*i, z = -.6+.103*i;
                b.sweep(PEARL,10,X,10,x*s,1.027,z,.044,.061,x*s,.904,z-.028,.134,.147,
                        (x+.066)*s,.748+.033*i,z+.011,.102,.091,(x+.149)*s,.643+.046*i,z+.128,.002,.002);
            }
            b.tine(GOLD,12,Y,0,.815,-.751,.014, .177*s,.846,-.667,.017,
                    .284*s,.879,-.56,.021, .298*s,.943,-.373,.009);
        }
        b.sweep(PEARL,10,X,12,0,.949,-.615,.11,.113,0,.754,-.624,.165,.147,
                0,.614,-.588,.107,.107,0,.451,-.487,.002,.002);
        ring(b,GOLD,12,0,.817,-.751,.099,.117,.019);
        gem(b,SPRING,0,.795,-.774,.08,.145,.048);
        gem(b,JADE,0,.603,-.735,.033,.063,.022);
        return b.bake();
    }

    private static HartMesh[] head() {
        Builder b = new Builder();
        face(b,FOX_EYE,1.189,-.652,.307,.247,.291,.16,1.169,.052,.877);
        b.sweep(PEARL,11,X,16, 0,1.039,-1.067,.014,.015,0,1.054,-1.021,.08,.044,
                0,1.089,-.949,.114,.092,0,1.108,-.879,.159,.127,0,1.14,-.801,.193,.124);
        b.sweep(INK,11,X,12,0,1.043,-1.071,.009,.007,0,1.074,-1.054,.051,.034,
                0,1.093,-1.041,.057,.029,0,1.106,-1.028,.025,.012);
        b.oval(PEARL,12,-.018,1.087,-1.078,.011,.004,.005);
        b.oval(PEARL,10,0,1.013,-.948,.098,.042,.081);
        for (int s : SIDES) {
            b.tine(INK,9,Y,0,1.042,-1.071,.003, .063*s,1.034,-1.039,.005,
                    .103*s,1.036,-.977,.004, .137*s,1.057,-.925,.001);
            for (int i=0; i<3; i++) {
                b.sweep(i==1 ? WAVE : PEARL,10,Y,10,.166*s,1.066+.057*i,-.699,.087,.084,
                        .28*s,1.059+.065*i,-.668,.074,.101, (.341+.027*i)*s,1.031+.073*i,-.578,.049,.065,
                        (.394+.032*i)*s,.982+.113*i,-.49,.003,.003);
            }
            b.sweep(WAVE,10,X,10, .024*s,1.306,-.535,.111,.105,
                    .056*s,1.403,-.681,.119,.075,.069*s,1.375,-.813,.068,.039,
                    .047*s,1.297,-.916,.002,.001);
            b.tine(GOLD,11,Y,0,1.315,-.929,.01,.109*s,1.347,-.851,.012,
                    .194*s,1.335,-.766,.007,.248*s,1.322,-.699,.001);
        }
        gem(b,SPRING,0,1.322,-.928,.04,.075,.027);
        return b.bake();
    }

    private static HartMesh[] ear(int s) {
        Builder b = new Builder();
        b.sweep(WAVE,10,X,12,.172*s,1.274,-.561,.103,.096,.213*s,1.409,-.52,.157,.119,
                .267*s,1.565,-.465,.121,.081,.317*s,1.734,-.404,.052,.044,
                .358*s,1.856,-.361,.002,.002);
        b.sweep(SILK,11,X,10,.201*s,1.339,-.651,.023,.011,.229*s,1.456,-.625,.104,.033,
                .28*s,1.579,-.536,.077,.029,.332*s,1.763,-.43,.002,.001);
        b.tine(GOLD,12,X,.081*s,1.393,-.564,.01,.208*s,1.411,-.65,.017,
                .352*s,1.484,-.565,.015,.358*s,1.495,-.507,.003);
        gem(b,JADE,.352*s,1.44,-.568,.029,.067,.019);
        return b.bake();
    }

    private static HartMesh[] veil(int s) {
        Builder b = new Builder();
        b.sweep(SPRING,11,Y,10,.254*s,.926,-.408,.034,.03,.355*s,.902,-.184,.063,.034,
                .344*s,.733,.062,.052,.031,.358*s,.745,.317,.056,.026,.41*s,.931,.657,.003,.002);
        b.tine(GOLD,12,Y,.262*s,.962,-.416,.012,.355*s,.963,-.184,.009,
                .344*s,.785,.062,.007,.358*s,.8,.317,.006,.41*s,.931,.657,.001);
        return b.bake();
    }

    private static HartMesh[] trunk() {
        Builder b = new Builder();
        b.sweep(WAVE,11,X,16,0,.809,.422,.092,.105,0,.956,.767,.168,.194,
                0,1.102,1.047,.219,.243,0,1.344,1.202,.252,.286,
                0,1.567,1.191,.235,.242,0,1.698,1.123,.156,.161);
        // Filigree winding around the middle of each brush.
        b.sweep(SPRING,13,X,14,0,1.278,1.187,.253,.293,0,1.334,1.2,.257,.295,
                0,1.385,1.209,.259,.296);
        band(b,GOLD,0,1.368,1.206,.265,.3,.029);
        return b.bake();
    }

    private static HartMesh[] brush(int s) {
        Builder b = new Builder();
        b.sweep(WAVE,11,X,14,0,1.494,1.208,.198,.206,0,1.61,1.168,.235,.241,
                .034*s,1.799,1.071,.19,.194, .095*s,1.908,1.034,.134,.157,
                .131*s,2.054,1.048,.028,.031);
        b.sweep(PEARL,11,X,12,.013*s,1.683,1.137,.081,.091,.046*s,1.827,1.041,.189,.198,
                .13*s,2.022,1.052,.139,.143,.147*s,2.139,1.176,.075,.072,
                .064*s,2.254,1.293,.002,.002);
        for (int t : SIDES) {
            b.sweep(PEARL,11,X,8,.149*t,1.679,1.122,.061,.073,
                    .169*t,1.761,1.071,.09,.084, .143*t,1.894,1.032,.063,.074,
                    .097*t,1.986,1.01,.001,.001);
        }
        return b.bake();
    }

    private static HartMesh[] glow(int s) {
        Builder b = new Builder();
        b.tine(JADE,15,Z,.202*s,1.53,1.031,.008, .274*s,1.723,1.023,.023,
                .21*s,1.918,.901,.019,.041*s,1.902,.827,.016,-.042*s,1.811,.828,.003);
        gem(b,SPRING,.053*s,1.848,.812,.05,.106,.031);
        return b.bake();
    }

    private static Limb leg(int s, boolean front) {
        Builder thigh = new Builder(), shin = new Builder(), paw = new Builder();
        double x = .172*s, z = front ? -.321 : .347, knee = front ? -.211 : .502, ankle = front ? -.357 : .357;
        if (front) {
            thigh.sweep(PEARL,10,X,12,x,.96,z,.094,.077,x,.741,z,.117,.146,
                    x,.538,-.256,.079,.089,x,.39,knee,.062,.071);
        } else {
            thigh.sweep(WAVE,10,X,12,x,.982,z,.084,.083,x,.808,z,.137,.173,
                    x,.649,.272,.123,.143,x,.508,.393,.084,.098,x,.39,knee,.061,.067);
        }
        shin.sweep(PEARL,10,X,10,x,.472,knee,.037,.043,x,.415,knee,.071,.074,
                x,.241,(knee+ankle)/2,.054,.06,x,.11,ankle,.068,.072);
        shin.tine(SILK,11,X,x,.152,.86*ankle+.14*knee,.072,x,.254,.53*ankle+.47*knee,.064);
        shin.tine(GOLD,12,X,x,.15,.86*ankle+.14*knee,.074,x,.176,.78*ankle+.22*knee,.074);
        paw.oval(PEARL,10,x,.088,ankle-.029,.087,.079,.114);
        for (int i=-1; i<=1; i++) paw.oval(PEARL,11,x+.052*i,.052,ankle-.109+.023*i*i,.049,.051,.078);
        return new Limb(s,x,.786,z,.415,knee,.11,ankle,thigh,shin,paw);
    }
}
