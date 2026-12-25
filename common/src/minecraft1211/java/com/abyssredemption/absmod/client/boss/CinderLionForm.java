package com.abyssredemption.absmod.client.boss;

import static com.abyssredemption.absmod.client.boss.HartMesh.Vec.*;
import static com.abyssredemption.absmod.client.boss.WildPaint.*;
import static java.lang.Math.*;

import com.abyssredemption.absmod.client.boss.HartMesh.Builder;

/** A fire lion framed by overlapping locks of red brocade, with an articulated roaring jaw. */
final class CinderLionForm extends WildForm {
    static final CinderLionForm INSTANCE = new CinderLionForm();
    private final HartMesh[] body = body(), head = head(), jaw = jaw(), mane = mane(), blaze = blaze();
    private final HartMesh[] tail = tail(), wick = wick(), bib = bib();
    private final Flank[] flanks = {new Flank(-1),new Flank(1)};

    private static final class Flank {
        final int s;
        final Limb front, back;
        final HartMesh[] ear, train;

        Flank(int side) {
            s = side;
            front = leg(s,true);
            back = leg(s,false);
            ear = ear(s);
            train = train(s);
        }
    }

    @Override
    void render(GuardianRig r, Motion a) {
        double wind = sin(a.time*.243);
        double roar = a.loft + .87*a.ascend;
        double pitch = .176*roar - .14*a.prep - .076*a.dash - .192*a.impact - .086*a.rest;
        double lift = -.022+.019*a.breath-.106*a.prep-.073*a.stride-.084*a.impact-.047*a.rest;
        r.stack.pushPose();
        r.stack.translate(0,lift,0);
        r.joint(0,1.021,.519,pitch,0,0);
        r.draw(body);
        for (var side : flanks) {
            int s = side.s;
            place(r,a,side.front,pitch,lift,true);
            place(r,a,side.back,pitch,lift,false);
            r.joint(.41*s,1.26,-.473, .106*sin(a.time*.163+s)-.099*a.dash, s*.072*cos(a.time*.15),0);
            r.draw(side.train);
            r.pop();
        }
        r.joint(0,1.123,.704,.23*wind+.278*a.dash,.44*sin(a.time*.178)+.18*roar,.08*a.breath);
        r.draw(tail);
        r.joint(0,1.446,1.689,-.211*sin(a.time*.239-.74), .487*sin(.16*a.time-.4), .16*a.breath);
        r.draw(wick);
        r.pop();
        r.pop();
        r.joint(0,1.117,-.628,.059*wind-.8*pitch-.21*a.dash,0,.052*sin(a.time*.18));
        r.draw(bib);
        r.pop();
        double drop = -.127*a.prep-.12*a.dash-.13*a.rest;
        r.joint(0,1.343,-.673,.187*roar+drop+.024*a.breath,.46*a.turn,0);
        r.joint(0,1.389,-.745,.065*wind,.038*cos(a.time*.157),.049*sin(.14*a.time));
        r.draw(mane);
        if (a.bloom>0) {
            r.grow(0,1.437,-.799,a.bloom*(1+.061*wind+.103*roar));
            r.draw(blaze);
        }
        r.pop();
        r.joint(0,1.449,-.918,a.nod+.25*roar-.15*a.impact-.116*a.rest,
                .54*a.turn,.035*cos(.107*a.time));
        r.draw(head);
        for (var side : flanks) {
            int s = side.s;
            r.joint(.343*s,1.655,-.934,.216*a.dash+.1*wind,0,s*(.13*sin(.211*a.time+s)-.24*a.prep));
            r.draw(side.ear);
            r.pop();
        }
        r.joint(0,1.275,-1.11,-.027-.031*a.breath-.61*roar-.382*a.impact-.122*a.dash,0,0);
        r.draw(jaw);
        r.pop();
        r.pop();
        r.pop();
        r.pop();
        r.pop();
    }

    private static void place(GuardianRig r, Motion a, Limb leg, double pitch, double lift, boolean front) {
        double phase = a.gait + (front ? 0 : PI+.12) + (leg.side<0 ? PI*(1-.71*a.dash) : 0);
        double step = max(0,cos(phase))*a.stride;
        double liftPaw = front ? a.loft*.301+a.ascend*.346 : 0;
        double up = step*(.212+.099*a.dash)+liftPaw;
        double forward = .29*liftPaw+a.stride*(.265+.097*a.dash)*sin(phase);
        leg.place(r,1.021,.519,pitch,lift,up,forward,.34*step-.87*liftPaw);
    }

    private static HartMesh[] body() {
        Builder b = new Builder();
        b.sweep(PEARL,10,X,20,0,1.045,-.856,.027,.031, 0,1.084,-.681,.339,.443,
                0,1.105,-.49,.481,.534, 0,1.066,-.188,.457,.496,0,1.044,.164,.369,.394,
                0,1.074,.419,.39,.407,0,1.046,.65,.364,.354,0,1.045,.815,.199,.205,
                0,1.086,.892,.016,.017);
        for (int s : SIDES) {
            b.tine(GOLD,12,Y,.459*s,1.204,-.36,.035,.448*s,1.113,-.113,.03,
                    .387*s,1.067,.085,.026,.377*s,1.151,.287,.018,.314*s,1.301,.495,.014);
            b.oval(GOLD,11,.426*s,1.087,.059,.051,.134,.113);
            b.oval(EMBER,14,.459*s,1.087,.059,.042,.105,.087);
            gem(b,SUN,.439*s,.904,.061,.045,.107,.044);
        }
        return b.bake();
    }

    private static HartMesh[] head() {
        Builder b = new Builder();
        face(b,LION_EYE,1.462,-.956,.406,.373,.381,.084,1.018,.208,.702);
        b.sweep(PEARL,11,X,14,0,1.318,-1.476,.022,.012,0,1.341,-1.401,.138,.116,
                0,1.371,-1.327,.143,.173,0,1.419,-1.175,.201,.217);
        b.oval(INK,9,0,1.248,-1.277,.228,.114,.169);
        b.oval(VELVET,9,0,1.233,-1.218,.153,.103,.137);
        for (int s : SIDES) {
            b.oval(PEARL,11,.119*s,1.308,-1.341,.146,.118,.157);
            b.tine(INK,9,Y,0,1.293,-1.493,.013,.051*s,1.244,-1.472,.012,
                    .118*s,1.197,-1.427,.011,.192*s,1.213,-1.395,.007);
            b.sweep(PEARL,11,X,10,.165*s,1.276,-1.388,.051,.049,.171*s,1.188,-1.405,.036,.029,
                    .15*s,1.089,-1.42,.002,.003);
            for (int i=0; i<3; i++) {
                double x = (.144+.039*i)*s;
                b.oval(INK,9,x,1.33-.017*i,-1.492+.012*i,.009,.009,.009);
                b.tine(PEARL,12,Y, x,1.33-.017*i,-1.49+.012*i,.007,
                        (.304+.021*i)*s,1.329-.024*i,-1.516+.031*i,.005,
                        (.446+.024*i)*s,1.269-.048*i,-1.463+.024*i,.001);
            }
            b.sweep(PEARL,10,Y,10,.214*s,1.385,-1.103,.111,.113,.335*s,1.362,-1.09,.114,.148,
                    .413*s,1.371,-1.003,.074,.094,.476*s,1.411,-.943,.003,.002);
            b.sweep(GOLD,11,Y,8,.052*s,1.613,-1.311,.009,.014,.154*s,1.685,-1.243,.029,.021,
                    .269*s,1.707,-1.168,.018,.018,.356*s,1.749,-1.011,.002,.001);
            b.sweep(BROCADE,11,X,10,.068*s,1.77,-.992,.103,.092,.087*s,1.783,-1.134,.086,.052,
                    .104*s,1.737,-1.214,.045,.035,.15*s,1.697,-1.246,.001,.002);
        }
        b.sweep(INK,10,X,12,0,1.293,-1.48,.008,.007,0,1.349,-1.483,.103,.042,
                0,1.39,-1.455,.122,.053,0,1.416,-1.418,.075,.019);
        b.tine(PEARL,11,Y,-.068,1.388,-1.503,.002,-.039,1.394,-1.505,.005,.009,1.395,-1.504,.001);
        gem(b,GOLD,0,1.686,-1.288,.084,.166,.029);
        gem(b,EMBER,0,1.678,-1.315,.056,.121,.027);
        return b.bake();
    }

    private static HartMesh[] jaw() {
        Builder b = new Builder();
        b.sweep(PEARL,10,X,14, 0,1.244,-1.079,.16,.101,0,1.167,-1.226,.203,.113,
                0,1.152,-1.371,.176,.099,0,1.181,-1.457,.073,.052,0,1.189,-1.466,.003,.002);
        b.oval(INK,9,0,1.238,-1.309,.177,.047,.142);
        b.oval(RUBY,11,0,1.257,-1.327,.109,.038,.096);
        for (int s : SIDES) {
            b.tine(PEARL,11,X,.096*s,1.219,-1.401,.029, .089*s,1.304,-1.428,.002);
        }
        return b.bake();
    }

    private static HartMesh[] ear(int s) {
        Builder b = new Builder();
        b.oval(PEARL,11,.383*s,1.729,-.937,.136,.154,.087);
        b.oval(VELVET,10,.388*s,1.737,-1.002,.091,.108,.039);
        ring(b,GOLD,12,.473*s,1.666,-.972,.059,.078,.014);
        return b.bake();
    }

    private static HartMesh[] mane() {
        Builder b = new Builder();
        b.ellipsoid(VELVET,10,0,1.389,-.725,.643,.661,.396,14,18);
        // Curl each silk lock in the outward direction before turning it over the shoulder.
        for (int i=0; i<16; i++) {
            double a = i*PI/8;
            double h = 1.415;
            double x = sin(a), y = cos(a), dx = cos(a), dy = -sin(a);
            double radius = .845+.069*cos(5*a)+.036*sin(a*3);
            b.sweep(BROCADE,11,Z,12,.26*x,h+.26*y,-.838,.153,.116,
                    .513*x+.045*dx,h+.513*y+.045*dy,-.744,.256,.181,
                    .637*x+.092*dx,h+.637*y+.092*dy,-.585,.187,.148,
                    .751*x+.071*dx,h+.751*y+.071*dy,-.448,.095,.093,
                    radius*x-.042*dx,h+radius*y-.042*dy,-.363,.002,.002);
            b.sweep(i%3==0 ? EMBER : GOLD,i%3==0?14:12,Z,8,.346*x,h+.346*y,-1.026,.035,.036,
                    .482*x+.052*dx,h+.482*y+.052*dy,-1.036,.041,.052,
                    .614*x+.087*dx,h+.614*y+.087*dy,-.837,.042,.029,
                    .716*x+.096*dx,h+.716*y+.096*dy,-.603,.002,.002);
            if ((i&1)==0) {
                b.sweep(BROCADE,12,Z,10,.35*x,h+.35*y,-.963,.092,.073,
                        .449*x-.032*dx,h+.449*y-.032*dy,-1.024,.109,.116,
                        .534*x-.098*dx,h+.534*y-.098*dy,-1.003,.072,.063,
                        .609*x-.141*dx,h+.609*y-.141*dy,-.912,.002,.002);
            }
        }
        return b.bake();
    }

    private static HartMesh[] blaze() {
        Builder b = new Builder();
        for (int i=-4; i<=4; i++) {
            double a = i*PI/7;
            double x = sin(a), y = cos(a);
            b.sweep(EMBER,15,Z,10,.478*x,1.416+.478*y,-.619,.11,.097,
                    .789*x,1.443+.789*y,-.604,.133,.116,
                    .986*x,1.561+.948*y,-.451,.066,.069,
                    .921*x,1.712+1.018*y,-.306,.004,.003);
            b.tine(SUN,15,Z,.67*x,1.461+.67*y,-.784,.039,
                    .819*x,1.479+.796*y,-.739,.052,.995*x,1.639+.988*y,-.513,.002);
        }
        return b.bake();
    }

    private static HartMesh[] bib() {
        Builder b = new Builder();
        for (int s : SIDES) {
            b.sweep(GOLD,12,Y,10, .517*s,1.111,-.784,.057,.043, .363*s,.934,-.942,.069,.046,
                    .183*s,.836,-.988,.064,.06,0,.853,-1.001,.047,.047);
        }
        ring(b,GOLD,12,0,.815,-1.003,.136,.145,.028);
        gem(b,EMBER,0,.812,-1.037,.096,.161,.051);
        gem(b,SUN,0,.576,-1.003,.047,.086,.034);
        return b.bake();
    }

    private static HartMesh[] train(int s) {
        Builder b = new Builder();
        b.sweep(BROCADE,11,Y,10, .41*s,1.26,-.473,.096,.038, .541*s,1.316,-.145,.115,.061,
                .473*s,1.235,.207,.114,.031, .496*s,1.297,.476,.081,.026,
                .583*s,1.519,.794,.006,.004);
        b.tine(GOLD,11,Y,.411*s,1.357,-.471,.018,.541*s,1.415,-.146,.014,
                .473*s,1.345,.207,.012,.496*s,1.375,.476,.01,.583*s,1.519,.794,.002);
        return b.bake();
    }

    private static HartMesh[] tail() {
        Builder b = new Builder();
        b.tine(PEARL,10,X,0,1.123,.706,.101,.009,1.151,.935,.083,
                .123,1.027,1.227,.066,.155,1.063,1.531,.056,
                .092,1.221,1.668,.051,0,1.446,1.689,.047);
        b.tine(GOLD,12,X,.042,1.346,1.679,.063,0,1.451,1.689,.057);
        return b.bake();
    }

    private static HartMesh[] wick() {
        Builder b = new Builder();
        for (int i=-1; i<=1; i++) {
            b.sweep(i==0?EMBER:BROCADE,i==0?15:12,X,10, 0,1.397,1.68,.025,.026,
                    (.078*i-.057),1.546,1.696,.086,.093,(.117*i-.127),1.7,1.774,.079,.119,
                    (.089*i-.089),1.844-.067*i*i,1.856,.054,.066,.113*i,1.997-.143*i*i,1.948,.002,.002);
        }
        return b.bake();
    }

    private static Limb leg(int s, boolean front) {
        Builder thigh = new Builder(), shin = new Builder(), paw = new Builder();
        double x = .273*s, z = front ? -.537 : .519, knee = front ? -.382 : .739, ankle = front ? -.594 : .531;
        if (front) {
            thigh.sweep(PEARL,10,X,14,x,1.291,z,.168,.177,x,1.071,z,.216,.247,
                    x,.833,-.463,.181,.205,x,.645,-.397,.146,.165,x,.512,knee,.098,.112);
        } else {
            thigh.sweep(PEARL,10,X,14,x,1.286,z,.133,.162,x,1.031,z,.189,.26,
                    x,.852,.406,.168,.217,x,.681,.588,.141,.153,x,.502,knee,.089,.096);
        }
        shin.sweep(PEARL,10,X,12,x,.634,knee,.113,.123,x,.526,knee,.141,.139,
                x,.332,(knee+ankle)*.5,.098,.112,x,.141,ankle,.121,.12);
        shin.tine(BROCADE,11,X,x,.194,.838*ankle+.162*knee,.147,x,.389,.43*ankle+.57*knee,.132);
        shin.tine(GOLD,12,X,x,.172,.922*ankle+.078*knee,.153,x,.217,.81*ankle+.19*knee,.153);
        shin.tine(GOLD,12,X,x,.349,.533*ankle+.467*knee,.14,x,.393,.43*ankle+.57*knee,.14);
        gem(shin,EMBER,x,.286,(ankle+knee)*.5-.172,.047,.079,.028);
        paw.oval(PEARL,10,x,.139,ankle-.051,.158,.127,.196);
        for (int i=-1; i<=1; i++) {
            paw.oval(PEARL,11,x+.105*i,.086,ankle-.218+.036*i*i,.089,.084,.131);
            paw.tine(GOLD,11,X,x+.106*i,.098,ankle-.319+.036*i*i,.032,x+.111*i,.028,ankle-.382+.035*i*i,.002);
        }
        return new Limb(s,x,1.021,z,.534,knee,.154,ankle,thigh,shin,paw);
    }
}
