package com.abyssredemption.absmod.client.boss;

import static com.abyssredemption.absmod.client.boss.HartMesh.Vec.*;
import static com.abyssredemption.absmod.client.boss.WildPaint.*;
import static java.lang.Math.*;

import com.abyssredemption.absmod.client.boss.HartMesh.Builder;
import com.abyssredemption.absmod.client.boss.HartMesh.Sample;
import com.abyssredemption.absmod.client.boss.HartMesh.Vec;

/** World-space control points in the rest pose. Front is -Z, ground is Y = 0. */
abstract class WildForm {
    static final int[] SIDES = {-1, 1};

    static final class Motion {
        double time, breath, turn, nod, gait, stride, progress;
        double prep, dash, loft, impact, ascend, cast, rest, bloom;
    }

    abstract void render(GuardianRig rig, Motion pose);

    /** Project each eye onto the actual surface of the skull, just above the fur. */
    static void face(Builder b, WildPaint eyes, double y, double z, double rx, double ry, double rz,
                     double start, double span, double center, double height) {
        b.ellipsoid(PEARL, 10, 0,y,z,rx,ry,rz,18,28);
        // Sample upper and lower eyelids at the same UV stations on both phase atlases.
        // This keeps the emissive pass off rectangular patches of surrounding white fur.
        double[] outline = switch (eyes) {
            case HARE_EYE -> new double[]{
                    .139,.59,.743, .185,.363,.778, .25,.253,.783, .327,.171,.806, .427,.139,.842,
                    .54,.149,.851, .642,.22,.814, .738,.26,.758, .796,.371,.654, .919,.443,.504};
            case CRANE_EYE -> new double[]{
                    .021,.786,.866, .131,.448,.813, .244,.302,.788, .384,.148,.771, .556,.196,.746,
                    .699,.185,.669, .815,.212,.492, .957,.16,.252};
            case FOX_EYE -> new double[]{
                    .013,.756,.873, .124,.478,.779, .274,.318,.763, .378,.29,.765, .504,.25,.747,
                    .689,.21,.65, .803,.138,.573, .911,.117,.462, .998,.034,.235};
            case LION_EYE -> new double[]{
                    .034,.776,.9, .123,.472,.86, .231,.335,.818, .38,.228,.846, .497,.187,.819,
                    .653,.119,.724, .769,.127,.594, .886,.107,.357, .997,.073,.215};
            default -> throw new IllegalArgumentException("Missing eyelid contour for " + eyes);
        };
        for (int s : SIDES) {
            int segments = outline.length / 3 - 1;
            b.patch(eyes, 14, 12,3*segments,s<0, (t,f) -> {
                int i = min(segments-1, (int)(f*segments))*3;
                double k = f*segments-i/3;
                double u = outline[i]+k*(outline[i+3]-outline[i]);
                double top = outline[i+1]+k*(outline[i+4]-outline[i+1]);
                double bottom = outline[i+2]+k*(outline[i+5]-outline[i+2]);
                double row = top+t*(bottom-top);
                double a = start + span*u;
                double v = center + (.5-row)*height;
                return new Sample(new Vec(s*(rx+.004)*cos(v)*sin(a),y+(ry+.004)*sin(v),
                        z-(rz+.004)*cos(v)*cos(a)), u,row);
            });
        }
    }

    static void gem(Builder b, WildPaint stone, double x, double y, double z,
                    double width, double height, double depth) {
        b.sweep(stone,15,X,8, x,y-height,z,.001,.001,
                x,y,z,width,depth, x,y+height,z,.001,.001);
    }

    static void band(Builder b, WildPaint material, double x, double y, double z,
                     double rx, double rz, double height) {
        b.sweep(material,11,X,12, x,y-height*.5,z,rx,rz, x,y+height*.5,z,rx,rz);
    }

    /** A closed torus swept around the Z axis, usable for jewellery and halos. */
    static void ring(Builder b, WildPaint paint, int light, double x, double y, double z,
                     double rx, double ry, double tube) {
        b.patch(paint, light, 32,8,true, (t,f) -> {
            double a = t*2*PI, c = f*2*PI;
            return new Sample(new Vec(x+cos(a)*(rx+tube*cos(c)), y+sin(a)*(ry+tube*cos(c)),
                    z+tube*sin(c)), t,f);
        });
    }

    static final class Limb {
        final int side;
        final double x, y, z, kneeY, kneeZ, ankleY, ankleZ;
        final HartMesh[] upper, lower, foot;
        private final double a, b, upperAngle, lowerAngle, sign;

        Limb(int side, double x, double y, double z, double kneeY, double kneeZ,
             double ankleY, double ankleZ, Builder thigh, Builder shin, Builder paw) {
            this.side = side;
            this.x = x;
            this.y = y;
            this.z = z;
            this.kneeY = kneeY;
            this.kneeZ = kneeZ;
            this.ankleY = ankleY;
            this.ankleZ = ankleZ;
            this.upper = thigh.bake();
            this.lower = shin.bake();
            this.foot = paw.bake();
            this.a = hypot(y-kneeY,kneeZ-z);
            this.b = hypot(kneeY-ankleY,ankleZ-kneeZ);
            this.upperAngle = atan2(z-kneeZ,y-kneeY);
            this.lowerAngle = atan2(kneeZ-ankleZ,kneeY-ankleY);
            this.sign = lowerAngle > upperAngle ? 1 : -1;
        }

        /** Two-link inverse kinematics keeps the stance foot level during torso heave and pitching. */
        void place(GuardianRig rig, double pivotY, double pivotZ, double pitch, double lift,
                   double up, double forward, double tilt) {
            double py = ankleY + up - lift - pivotY;
            double pz = ankleZ - forward - pivotZ;
            double dy = cos(pitch)*py + sin(pitch)*pz + pivotY - y;
            double dz = cos(pitch)*pz - sin(pitch)*py + pivotZ - z;
            double length = max(abs(a-b)+1e-5,min(a+b,hypot(dy,dz)));
            double angle = atan2(-dz,-dy);
            double upperPitch = angle - sign*bend(a,b,length) - upperAngle;
            double lowerPitch = angle + sign*bend(b,a,length) - lowerAngle;
            rig.joint(x,y,z,upperPitch,0,0);
            rig.draw(upper);
            rig.joint(x,kneeY,kneeZ,lowerPitch-upperPitch,0,0);
            rig.draw(lower);
            rig.joint(x,ankleY,ankleZ,tilt-lowerPitch-pitch,0,0);
            rig.draw(foot);
            rig.pop();
            rig.pop();
            rig.pop();
        }

        private static double bend(double limb, double other, double length) {
            return acos(clamp((limb*limb+length*length-other*other)/(2*limb*length), -1, 1));
        }
    }
}
