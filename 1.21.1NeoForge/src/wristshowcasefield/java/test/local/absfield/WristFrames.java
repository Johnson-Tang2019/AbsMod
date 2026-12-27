package test.local.absfield;

import com.abyssredemption.absmod.client.BladeCalibration;
import com.abyssredemption.absmod.client.animation.BladeFraming;
import com.abyssredemption.absmod.client.animation.BladeGrip;
import com.abyssredemption.absmod.client.animation.BladeMotionPlayer;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Read both ends of the real hand render. The comparison uses a private matrix and emits no vertices. */
public final class WristFrames {
    record Sample(float partial, float equip, float home, float roll, float weight, Vector3f tip, Vector3f grip,
                  Vector3f raw, Vector3f previous, float step, float rawStep, long nanos, double clock, double gap) {}

    private static Matrix4f entry;
    private static PoseStack pass;
    private static Vector3f prior;
    private static double priorClock;
    private static float partial, equip;
    static boolean live;
    static int draws, vanilla;
    static int events, inputs, outputs, matches;
    static Sample sample;
    static String inputTrace, outputTrace;
    static String problem;

    private WristFrames() {}

    static void reset(boolean on) {
        live = on;
        prior = null;
        before();
    }

    static void before() {
        entry = null;
        pass = null;
        sample = null;
        draws = vanilla = 0;
        events = inputs = outputs = matches = 0;
        inputTrace = outputTrace = "none";
    }

    static String diagnostic() {
        return "hand_events=" + events + " before=" + inputs + " after=" + outputs + " matches=" + matches
                + " draws=" + draws + " vanilla=" + vanilla + " input=" + inputTrace + " output=" + outputTrace;
    }

    // This event precedes the entire cancellable head chain of renderArmWithItem.
    static void event(ItemStack item, PoseStack matrix, float time, float lowering) {
        if (!live) return;
        ++events;
        capture(item, matrix, time, lowering);
    }

    public static void input(LivingEntity player, ItemStack item, PoseStack matrix, float time, float lowering) {
        if (!live || Minecraft.getInstance().player != player) return;
        ++inputs;
        capture(item, matrix, time, lowering);
    }

    private static void capture(ItemStack item, PoseStack matrix, float time, float lowering) {
        inputTrace = item.getItem().toString();
        pass = matrix;
        if (!(item.getItem() instanceof MeowBladeItem)) return;
        entry = new Matrix4f(matrix.last().pose());
        partial = time;
        equip = lowering;
    }

    public static void output(LivingEntity player, ItemStack item, ItemDisplayContext context, PoseStack matrix) {
        if (!live) return;
        var mc = Minecraft.getInstance();
        ++outputs;
        outputTrace = item.getItem() + "/" + context + "/" + (pass == matrix);
        // The same helper renders equipment in third-person shadow passes, including local player shadows.
        if (player != mc.player || pass != matrix || context == ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                || context == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND) return;
        ++matches;
        if (item.is(Items.DIAMOND_SWORD) && (context == ItemDisplayContext.FIRST_PERSON_LEFT_HAND
                || context == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND)) vanilla++;
        if (!(item.getItem() instanceof MeowBladeItem blade)) return;
        if (context != ItemDisplayContext.NONE || ++draws != 1 || entry == null) {
            problem = "Unexpected first-person render pass " + context + " draws=" + draws + " input=" + (entry != null);
            return;
        }
        var pose = BladeMotionPlayer.pose(mc.player, partial);
        var view = BladeCalibration.framing(mc, mc.player, item, pose);
        var raw = new PoseStack();
        raw.last().pose().set(entry);
        raw.translate(0, -.6F * (pose == null ? equip : equip * (1 - pose.weight())), 0);
        var stage = blade.stage();
        float aspect = (float) mc.getWindow().getWidth() / mc.getWindow().getHeight();
        BladeGrip.firstPerson(raw, pose, mc.player.getMainArm(), stage, aspect, view);
        var transform = matrix.last().pose();
        if (!transform.isFinite() || transform.determinant() <= 0) problem = "Invalid sprite winding";
        float offset = stage.route() == BladeRoute.DARK ? .036F : stage.number() <= 6 ? .026F : .002F;
        var tip = new Vector3f(.48F, .48F, 0).mulPosition(transform);
        var grip = new Vector3f(-.28F + offset, -.28F - offset, 0).mulPosition(transform);
        var rawTip = new Vector3f(.48F, .48F, 0).mulPosition(raw.last().pose());
        double clock = (double) mc.level.getGameTime() + Math.clamp(partial, 0F, 1F);
        sample = new Sample(partial, equip, BladeFraming.influence(pose), pose == null ? 0 : pose.effectRoll(),
                pose == null ? 0 : pose.weight(), tip, grip, rawTip, prior == null ? tip : prior,
                prior == null ? -1 : prior.distance(tip), prior == null ? -1 : prior.distance(rawTip), System.nanoTime(),
                clock, prior == null ? -1 : clock - priorClock);
        priorClock = clock;
        prior = tip;
    }
}
