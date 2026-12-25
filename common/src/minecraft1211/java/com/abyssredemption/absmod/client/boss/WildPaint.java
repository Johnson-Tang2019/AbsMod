package com.abyssredemption.absmod.client.boss;

/** Pixel windows on the matching 1254-square daylight and awakened material atlases. */
enum WildPaint implements HartMesh.Paint {
    PEARL(7,8,307,306),
    BUNNY(321,7,620,306),
    BLUSH(340,158,599,301),
    FEATHER(633,8,933,306),
    WAVE(948,7,1247,306),

    GOLD(8,321,305,619),
    INK(325,375,618,574),
    SILK(635,321,931,620),
    BROCADE(949,321,1246,619),
    VELVET(955,325,1043,474),

    ROSE(9,633,305,930),
    JADE(320,634,617,930),
    SPRING(636,634,932,930),
    EMBER(948,932,1246,635),
    SUN(952,758,1246,636),
    RUBY(955,918,1237,831),

    HARE_EYE(7,953,307,1235),
    CRANE_EYE(320,966,620,1214),
    FOX_EYE(632,982,935,1214),
    LION_EYE(945,961,1246,1213);

    private final int u, v, width, height;

    WildPaint(int left, int top, int right, int bottom) {
        this.u = left;
        this.v = top;
        this.width = right - left;
        this.height = bottom - top;
    }

    @Override public float u(double f) { return (float)((u + width*f) / 1254); }
    @Override public float v(double f) { return (float)((v + height*f) / 1254); }
}
