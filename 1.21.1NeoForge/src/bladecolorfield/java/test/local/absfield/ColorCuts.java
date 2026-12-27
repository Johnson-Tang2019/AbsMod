package test.local.absfield;

import static test.local.absfield.BladeColorField.check;
import static com.abyssredemption.absmod.growth.BladeColor.*;

import com.abyssredemption.absmod.client.BladeColorSelection;
import com.abyssredemption.absmod.client.BladeCombatClient;
import com.abyssredemption.absmod.client.BladeKeys;
import com.abyssredemption.absmod.client.CombatVisuals;
import com.abyssredemption.absmod.client.MeowSlashEffects;
import com.abyssredemption.absmod.client.MeowSlashGeometry;
import com.abyssredemption.absmod.client.animation.BladeMotionPlayer;
import com.abyssredemption.absmod.growth.BladeColor;
import com.abyssredemption.absmod.network.BladeSwingPayload;
import com.abyssredemption.absmod.network.BladeSwingStyle;
import com.abyssredemption.absmod.network.ClientPayloadBridge;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ViewportEvent;

/** Pass through the actual authorization once, then sample the renderer's own effects on a presented frame. */
final class ColorCuts {
    private static final BladeColor[] CYCLE = { DAWN, EMBER, TIDE, EMBER, DAWN };
    private static final List<List<Integer>> RGB = List.of(
            List.of(0xFF52A0, 0xFF70B5, 0xFFD1E8),
            List.of(0xFF8FA6, 0xFFBE92, 0xFFF3CB),
            List.of(0xF3447E, 0xFF806B, 0xFFE3B1),
            List.of(0x9867EF, 0x91B7FF, 0xDAFAFF),
            List.of(0x4830DC, 0x683DF7, 0xB8ACFF),
            List.of(0x7750EC, 0x9F68FF, 0xDBCCFF));
    private final Set<UUID> ids = new HashSet<>();
    private MeowSlashEffects effects;
    private BladeSwingPayload pending;
    private BladeSwingStyle style;
    private BladeColor palette;
    private long sequence;
    private boolean shaded;
    private String run, fault;
    private int count, captured;

    private static MeowSlashEffects liveEffects() throws ReflectiveOperationException {
        // The original release method is a bound reference to the actual world renderer's effect store.
        var callback = ClientPayloadBridge.release;
        for (var field : callback.getClass().getDeclaredFields()) if (field.getType() == MeowSlashEffects.class) {
            field.setAccessible(true);
            return (MeowSlashEffects)field.get(callback);
        }
        throw new IllegalStateException("Cannot observe the original slash renderer");
    }

    private void verifyPipeline() throws ReflectiveOperationException {
        check(!CombatVisuals.manualSoft() && CombatVisuals.conservative() == shaded && !CombatVisuals.reduced()
                && !BladeMotionPlayer.hideEffects, "Wrong quality profile");
        if (shaded) check(Boolean.FALSE.equals(Class.forName("net.irisshaders.iris.Iris")
                .getMethod("isFallback").invoke(null)), "Iris fallback");
    }

    void bind(Minecraft mc) {
        shaded = Boolean.getBoolean("absmod.bladeColorShaders");
        try {
            effects = liveEffects();
            verifyPipeline();
        } catch (ReflectiveOperationException ex) { throw new AssertionError(ex); }
        check(BladeMotionPlayer.isReady() && BladeCombatClient.isAvailable(), "Missing combat preset or channel");
        var original = ClientPayloadBridge.swing;
        ClientPayloadBridge.swing = packet -> {
            original.accept(packet);
            if (run == null || !packet.playerId().equals(mc.player.getUUID()) || !ids.add(packet.attackId())
                    || packet.sequence() != sequence + 1 || pending != null || packet.style() != style || captured >= count
                    || BladeColorSelection.current(mc) != palette) {
                fault = "Unexpected authorization " + packet + " after " + sequence + " at " + run;
                mc.options.keyAttack.setDown(false);
                return;
            }
            sequence = packet.sequence();
            if (captured + 1 == count) mc.options.keyAttack.setDown(false);
            pending = packet;
        };
        System.out.println("COLOR_PIPELINE shaded=" + shaded + " fallback=false");
    }

    void orbit(ViewportEvent.ComputeCameraAngles event) {
        if (run == null) return;
        event.setYaw(-135);
        event.setPitch(10);
    }

    private List<MeowSlashGeometry.Slash> visible(Minecraft mc) {
        var camera = mc.gameRenderer.getMainCamera();
        return effects.extract(camera.getPosition(), mc.getTimer().getGameTimeDeltaPartialTick(false));
    }

    void aim(Minecraft mc, String label, BladeColor selected, BladeSwingStyle expected, int hits) {
        ensure();
        check(run == null && pending == null && visible(mc).isEmpty() && mc.screen == null
                && BladeColorSelection.current(mc) == selected && !mc.options.keyAttack.isDown(), "Unexpected carryover");
        run = label;
        palette = selected;
        style = expected;
        count = hits;
        captured = 0;
        mc.options.fov().set(56);
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        mc.options.hideGui = true;
    }

    void strike(Minecraft mc) {
        check(mc.crosshairPickEntity instanceof net.minecraft.world.entity.monster.Husk
                && mc.player.onGround() && mc.screen == null && BladeCombatClient.isAvailable(), "Missed stationary target");
        if (style.isHeavy()) KeyMapping.click(BladeKeys.HEAVY.getKey());
        else mc.options.keyAttack.setDown(true);
    }

    private static int verifyRibbons(MeowSlashGeometry.Slash slash, int index, boolean soft) {
        var colors = new HashSet<Integer>();
        int[] count = {0};
        MeowSlashGeometry.emit(slash, new Vec3(1, 0, 0), new Vec3(0, 1, 0), soft, false, (x, y, z, argb) -> {
            if (argb >>> 24 != 0) colors.add(argb & 0xFFFFFF);
            count[0]++;
        });
        for (int i = 0; i < RGB.size(); i++)
            check(colors.containsAll(RGB.get(i)) == (i == index), "Wrong ribbon palette " + index + " saw " + colors);
        check(count[0] > 0 && count[0] % 4 == 0, "Incomplete quads");
        return count[0];
    }

    String frame(Minecraft mc) throws ReflectiveOperationException {
        if (run == null || pending == null) return null;
        var view = visible(mc);
        if (view.isEmpty()) return null;
        var slash = view.getLast();
        if (slash.age() < slash.strike() * .89F) return null;
        check(slash.age() < slash.strike() + 5 && slash.style() == style
                && BladeColorSelection.current(mc) == palette, "Missing live slash at strike time");
        verifyPipeline();
        int form = Math.floorMod(sequence - 1, 5);
        BladeColor expected = style != BladeSwingStyle.NORMAL ? ORIGINAL : palette == AURORA ? CYCLE[form] : palette;
        check(slash.color() == expected && BladeMotionPlayer.pose(mc.player,
                mc.getTimer().getGameTimeDeltaPartialTick(false)) != null, "Wrong trail or pose " + slash);
        int index = style == BladeSwingStyle.NORMAL ? expected.id() : style == BladeSwingStyle.DARK ? 4 : 5;
        int vertices = verifyRibbons(slash, index, shaded);
        String label = run + "-form-" + (form + 1);
        System.out.printf(Locale.ROOT,
                "COLOR_STRIKE %s id=%s sequence=%d style=%s selected=%s shown=%s rgb=%d vertices=%d age=%.2f strike=%.2f soft=%s%n",
                label, pending.attackId(), sequence, style, palette.key(), expected.key(), index, vertices,
                slash.age(), slash.strike(), shaded);
        captured++;
        pending = null;
        return label;
    }

    void ensure() {
        check(fault == null, fault);
    }

    boolean complete(Minecraft mc) {
        ensure();
        return run != null && captured == count && visible(mc).isEmpty();
    }

    void stop(Minecraft mc) {
        check(complete(mc) && !mc.options.keyAttack.isDown(), "Phantom attack after release " + run);
        run = null;
        mc.options.hideGui = false;
        mc.options.setCameraType(CameraType.FIRST_PERSON);
    }
}
