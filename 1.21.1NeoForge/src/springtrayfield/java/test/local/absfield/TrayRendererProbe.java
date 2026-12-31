package test.local.absfield;

import net.neoforged.fml.ModList;

/** Sample the active renderer at capture time, independent of the settings file. */
final class TrayRendererProbe {
    private TrayRendererProbe() {}

    static void capture(String frame) { capture("HEART_RENDER", frame); }

    static void capture(String label, String frame) {
        String expected = System.getProperty("absfield.pack", "none");
        boolean iris = ModList.get().isLoaded("iris");
        boolean sodium = ModList.get().isLoaded("sodium");
        boolean active = false;
        boolean fallback = false;
        String actual = "none";
        if (iris) {
            try {
                var api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                var engine = Class.forName("net.irisshaders.iris.Iris");
                active = (boolean) api.getMethod("isShaderPackInUse").invoke(api.getMethod("getInstance").invoke(null));
                fallback = (boolean) engine.getMethod("isFallback").invoke(null);
                actual = (String) engine.getMethod("getCurrentPackName").invoke(null);
            } catch (ReflectiveOperationException error) {
                throw new AssertionError("Cannot read Iris renderer", error);
            }
        }
        System.out.println(label + " name=" + frame + " pack=" + actual + " active=" + active
                + " fallback=" + fallback + " iris=" + iris + " sodium=" + sodium);
        if (iris != sodium || iris == expected.equals("none") || fallback
                || !expected.equals(actual) || active != (iris && !expected.equals("(off)"))) {
            throw new AssertionError("Unexpected renderer for " + frame + ", expected " + expected);
        }
    }
}
