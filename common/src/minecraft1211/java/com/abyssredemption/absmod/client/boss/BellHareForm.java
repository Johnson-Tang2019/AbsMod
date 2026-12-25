package com.abyssredemption.absmod.client.boss;

import static com.abyssredemption.absmod.client.boss.HartMesh.Vec.*;
import static com.abyssredemption.absmod.client.boss.WildPaint.*;
import static java.lang.Math.*;

import com.abyssredemption.absmod.client.boss.HartMesh.Builder;

/** A lop-eared hare rings a pair of small bells with its ears and a larger one with its chest. */
final class BellHareForm extends WildForm {
    static final BellHareForm INSTANCE = new BellHareForm();
    private final HartMesh[] body = body(), tail = tail(), head = head(), halo = halo();
    private final HartMesh[] chime = bell(0,.574,-.453,.115);
    private final Side[] sides = {new Side(-1),new Side(1)};

    private static final class Side {
        final int s;
        final HartMesh[] lap, paw, foot, ear, chime, sprout;

        Side(int side) {
            s = side;
            lap = lap(s);
            paw = paw(s);
            foot = foot(s);
            ear = ear(s);
            chime = bell(.708*s,.575,-.148,.077);
            sprout = sprout(s);
        }
    }

    @Override
    void render(GuardianRig r, Motion a) {
        // Match the server's ten-tick leap arc. The blast instead lifts the paws on the spot.
        double jump = a.dash*sin(PI*a.progress);
        double beat = a.stride*(1-a.dash)*max(0,sin(a.gait*1.6));
        double squash = a.prep*.18 + a.impact*.19 + a.rest*.07;
        double pitch = a.loft*.144 - a.prep*.19 + jump*(.22-.58*a.progress) - a.rest*.06;
        r.stack.translate(0,.94*jump + .26*beat + .14*a.ascend,0);
        r.joint(0,.37,.086,pitch,0,0);
        r.stack.translate(0,.013*a.breath+.043*a.loft,0);
        // Compress above the planted feet, preserving the floor during the landing impact.
        r.stack.scale((float)(1+.29*squash),(float)(1-.76*squash),(float)(1+.29*squash));
        r.draw(body);
        r.joint(0,.54,.358,.39*jump + .12*sin(.28*a.time), .28*cos(a.time*.16),0);
        r.draw(tail);
        r.pop();
        r.joint(0,.657,-.411,-pitch+.17*sin(a.time*.24)+.47*jump,0,.079*cos(a.time*.29));
        r.draw(chime);
        r.pop();
        for (var side : sides) {
            int s = side.s;
            r.joint(.26*s,.64,-.164,.95*a.loft+.78*jump-.35*a.prep+.11*a.breath,0,
                    s*(.48*a.loft+.17*a.ascend-.12));
            r.draw(side.paw);
            r.pop();
        }
        r.joint(0,.894,-.15, a.nod-.22*a.prep+.18*a.ascend-.18*a.rest+.036*a.breath,
                .82*a.turn,.054*sin(a.time*.129));
        r.draw(head);
        for (var side : sides) {
            int s = side.s;
            double spread = .58*a.loft+.24*jump+.19*a.bloom+.30*a.ascend-.08*a.rest;
            double angle = s*(spread+.078*cos(a.time*.19+s));
            r.joint(.198*s,1.263,-.154,-.49*jump+.13*sin(.16*a.time+s)-.34*a.prep,.08*s,angle);
            r.draw(side.ear);
            r.joint(.708*s,.669,-.148,.23*sin(.31*a.time+s)+.4*jump,0,-angle+.24*sin(.21*a.time+s));
            r.draw(side.chime);
            r.pop();
            r.pop();
            r.joint(0,1.35,-.195, .13*sin(.22*a.time+s),0,s*.18*a.ascend);
            r.draw(side.sprout);
            r.pop();
        }
        if (a.bloom > 0) {
            r.joint(0,1.57,-.15,.1*sin(a.time*.12),0,.08*cos(a.time*.17));
            r.stack.translate(0,.027*a.breath,0);
            r.grow(0,1.57,-.15,a.bloom);
            r.draw(halo);
            r.pop();
        }
        r.pop();
        r.pop();
        for (var side : sides) {
            int s = side.s;
            r.joint(.27*s,.27,.1,-.58*jump+.16*a.prep,s*.087,0);
            r.draw(side.lap);
            r.pop();
            r.joint(.27*s,.094,.026,.62*jump-.24*beat,.096*s,0);
            r.draw(side.foot);
            r.pop();
        }
    }

    private static HartMesh[] body() {
        Builder b = new Builder();
        b.ellipsoid(BUNNY,10, 0,.494,.036,.406,.435,.422,14,20);
        b.oval(PEARL,10, 0,.464,-.203,.305,.327,.217);
        band(b,SILK,0,.673,-.062,.368,.374,.086);
        band(b,GOLD,0,.632,-.062,.377,.379,.022);
        for (int s : SIDES) {
            b.sweep(SILK,11,Y,10, 0,.651,-.443,.022,.022, .132*s,.694,-.438,.08,.05,
                    .249*s,.681,-.402,.092,.047, .26*s,.604,-.394,.068,.051,
                    .14*s,.616,-.44,.052,.034, 0,.645,-.446,.017,.014);
            b.sweep(SILK,11,X,8, .025*s,.64,-.443,.056,.012, .123*s,.477,-.42,.062,.02,
                    .186*s,.36,-.383,.048,.015, .142*s,.275,-.352,.002,.002);
        }
        b.oval(ROSE,15,0,.663,-.46,.067,.066,.041);
        return b.bake();
    }

    private static HartMesh[] head() {
        Builder b = new Builder();
        face(b,HARE_EYE,1.036,-.195,.429,.36,.37, .147,1.139,.102,.904);
        for (int s : SIDES) {
            b.oval(PEARL,11,.069*s,.937,-.513,.105,.081,.059);
            b.tine(INK,9,Y, 0,.948,-.571,.004, .026*s,.927,-.573,.005, .059*s,.925,-.573,.004,
                    .091*s,.937,-.571,.001);
            b.oval(BLUSH,11,.281*s,.911,-.448,.063,.022,.021);
            b.sweep(BUNNY,10,Y,8, .278*s,.957,-.308,.097,.079, .374*s,.929,-.248,.092,.121,
                    .43*s,.972,-.196,.044,.073, .487*s,1.02,-.164,.002,.003);
            b.sweep(BUNNY,10,X,10, .011*s,1.346,-.233,.108,.049,.067*s,1.345,-.368,.093,.05,
                    .101*s,1.257,-.492,.061,.027,.094*s,1.19,-.533,.027,.016,
                    .062*s,1.16,-.541,.002,.002);
        }
        b.sweep(SILK,12,X,10,0,.94,-.588,.003,.004, 0,.98,-.58,.045,.021,
                0,.992,-.57,.036,.013, 0,.994,-.564,.003,.001);
        return b.bake();
    }

    private static HartMesh[] ear(int s) {
        Builder b = new Builder();
        b.sweep(PEARL,10,Z,16, .173*s,1.205,-.164,.096,.084,.326*s,1.383,-.121,.138,.117,
                .543*s,1.382,-.092,.148,.104,.669*s,1.235,-.091,.139,.112,
                .665*s,1.037,-.114,.126,.143,.693*s,.876,-.128,.125,.143,
                .724*s,.735,-.106,.091,.101,.718*s,.675,-.101,.006,.007);
        b.sweep(BUNNY,10,Z,12, .321*s,1.382,-.246,.003,.004, .53*s,1.366,-.207,.045,.063,
                .634*s,1.211,-.201,.049,.076,.648*s,1.039,-.228,.05,.102,
                .677*s,.878,-.242,.049,.107, .714*s,.751,-.184,.035,.059,.719*s,.709,-.157,.002,.002);
        b.tine(GOLD,12,X,.718*s,.717,-.109,.022,.708*s,.661,-.147,.014,.708*s,.646,-.148,.012);
        band(b,GOLD,.711*s,.747,-.107,.114,.108,.034);
        b.oval(ROSE,15,.713*s,.75,-.224,.048,.051,.022);
        return b.bake();
    }

    private static HartMesh[] sprout(int s) {
        Builder b = new Builder();
        b.sweep(JADE,14,Z,8,0,1.353,-.195,.015,.019, .042*s,1.471,-.173,.036,.055,
                .132*s,1.524,-.131,.036,.046, .202*s,1.555,-.077,.001,.001);
        b.tine(GOLD,11,Z,0,1.35,-.245,.009, .064*s,1.47,-.207,.008, .153*s,1.535,-.147,.001);
        return b.bake();
    }

    private static HartMesh[] halo() {
        Builder b = new Builder();
        ring(b,GOLD,14,0,1.565,-.091,.436,.107,.017);
        for (int s : SIDES) gem(b,ROSE,.431*s,1.565,-.098,.041,.089,.04);
        gem(b,ROSE,0,1.712,-.118,.055,.101,.042);
        return b.bake();
    }

    private static HartMesh[] bell(double x, double y, double z, double d) {
        Builder b = new Builder();
        ring(b,GOLD,11,x,y+1.03*d,z,.26*d,.32*d,.081*d);
        b.oval(GOLD,12,x,y,z,d,d,.98*d);
        band(b,GOLD,x,y,z,1.047*d,1.047*d,.143*d);
        b.oval(INK,8,x,y-.37*d,z-.907*d,.176*d,.165*d,.066*d);
        b.tine(INK,8,X,x,y-.35*d,z-.924*d,.054*d,x,y-.723*d,z-.697*d,.041*d,
                x,y-.981*d,z-.167*d,.034*d);
        return b.bake();
    }

    private static HartMesh[] lap(int s) {
        Builder b = new Builder();
        b.oval(BUNNY,10,.279*s,.314,.103,.224,.264,.313);
        return b.bake();
    }

    private static HartMesh[] paw(int s) {
        Builder b = new Builder();
        b.sweep(PEARL,10,X,12, .265*s,.731,-.149,.047,.052,.318*s,.607,-.245,.113,.126,
                .349*s,.442,-.286,.106,.128,.322*s,.369,-.357,.097,.108,
                .301*s,.33,-.391,.025,.015);
        b.oval(BLUSH,10,.322*s,.423,-.445,.055,.044,.024);
        return b.bake();
    }

    private static HartMesh[] foot(int s) {
        Builder b = new Builder();
        b.oval(PEARL,10,.27*s,.115,-.068,.154,.112,.282);
        for (int i=-1; i<=1; i++) {
            b.oval(PEARL,10,.27*s+.074*i,.083,-.245+.024*i*i,.07,.081,.112);
            b.oval(BLUSH,10,.27*s+.074*i,.097,-.341+.024*i*i,.029,.025,.017);
        }
        return b.bake();
    }

    private static HartMesh[] tail() {
        Builder b = new Builder();
        b.oval(PEARL,10,0,.556,.473,.209,.209,.216);
        for (int i=0; i<7; i++) {
            double a = i*2*PI/7;
            b.oval(PEARL,10,.142*sin(a),.556+.14*cos(a),.538,.099,.094,.127);
        }
        return b.bake();
    }
}
