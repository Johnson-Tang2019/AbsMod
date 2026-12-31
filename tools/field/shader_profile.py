"""Verified optional render profiles shared by isolated 1.21.1 client suites."""

import re
import shutil

import run


PROFILES = {
    "plain": ("plain", "none", ""),
    "makeup": ("lantern-verification", "MakeUp-UltraFast-9.6a.zip",
               "3ae0912d6a53be2d8e2913348d5851571046adec11011402466f78701347489c"),
    "prism": ("trail-prism", "ComplementaryReimagined_r5.9.3.zip",
              "fed6c879e732cf7fc7bc6570ebb1def43235aa7e96f62859fbdbdbfa0b484b38"),
    "unbound": ("trail-unbound", "ComplementaryUnbound_r5.9.3.zip",
                "98ac741dee294d2a3c82d153349148c3bb7fb688c30eb3b49c3b9ac37e968c5a"),
}
# Use exactly the same installation as the active Reimagined case. Only enableShaders differs.
PROFILES["iris-off"] = PROFILES["prism"]
ENGINE = {
    "iris-neoforge-1.8.12+mc1.21.1.jar": "3e3f94d2d5cdcb8145c4385d521974aa2d8669b2cc212351f70cf06488182e83",
    "sodium-neoforge-0.6.13+mc1.21.1.jar": "7acd7af2ef75ec883a6872c17494ead65e38025151eb08a1d60e36d34377f403",
}


def active_pack(mode):
    return "(off)" if mode == "iris-off" else PROFILES[mode][1]


def shaders_enabled(mode):
    return active_pack(mode) not in ("none", "(off)")


def checked_copy(source, dest, digest):
    if run.digest(source) != digest:
        raise ValueError(f"Unexpected file hash for {source}")
    dest.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(source, dest)
    if run.digest(dest) != digest:
        raise ValueError(f"Copy failed verification for {dest}")


def configure(folder, mode):
    """Install only into the fresh development client prepared by the caller."""
    current = folder.resolve()
    tests = run.ROOT / "build"
    tray = (current.parent in (tests / "season50/spring-tray", tests / "season51/sounding")
            and re.fullmatch(r"[0-9]{13}", current.name)
            and current == folder and (current / "profile.json").is_file()
            and not (current / "launch.args").exists() and not (current / "saves").exists())
    if (tests / "forge18").resolve() not in current.parents and not tray:
        raise ValueError("Refusing non-test game directory")
    source, pack, digest = PROFILES[mode]
    if pack != "none":
        src = run.MOD / "build" / source
        for filename, expected in ENGINE.items():
            checked_copy(src / "mods" / filename, folder / "mods" / filename, expected)
        checked_copy(src / "shaderpacks" / pack, folder / "shaderpacks" / pack, digest)
        enabled = "false" if mode == "iris-off" else "true"
        run.write(folder / "config/iris.properties", f"enableShaders={enabled}\nmaxShadowRenderDistance=32\n"
                  f"shaderPack={pack}\ncolorSpace=SRGB\ndisableUpdateMessage=true\n")


def verify(folder, mode, manifest, log):
    """Reject a fallback pipeline even if the nominal configuration says shaders are on."""
    expected = manifest if mode == "plain" else manifest | ENGINE
    files = {p.name: run.digest(p) for p in (folder / "mods").glob("*.jar")}
    if files != expected:
        raise ValueError(f"Wrong rendering dependencies in {folder}")
    if mode == "plain":
        return
    _, pack, digest = PROFILES[mode]
    if run.digest(folder / "shaderpacks" / pack) != digest:
        raise ValueError(f"Changed shader pack in {folder}")
    if mode == "iris-off":
        if "Shaders are disabled because enableShaders is set to false" not in log or "Using shaderpack:" in log:
            raise ValueError("Expected Iris with shaders turned off")
    elif "Using shaderpack: " + pack not in log:
        raise ValueError(f"Missing shader activation in {folder}")


def verify_tempering(folder, manifest, log):
    mode = run.read(folder / "renderer.txt").strip()
    verify(folder, mode, manifest, log)
    active = shaders_enabled(mode)
    records = re.findall(r"(?m)^FIELD_RENDER (\d+) pack=(\S+) manual=(\w+) soft=(\w+)", log)
    expected = [(str(tick), active_pack(mode), str(tick == 98).lower(), str(active or tick == 98).lower())
                for tick in (31, 98, 194, 241, 669)]
    if records != expected:
        raise ValueError(f"Unexpected client shader response {records}")
    captures = list((folder / "screenshots").glob("*.png"))
    if len(captures) != 17 or {p.name[:2] for p in captures} != {f"{i:02}" for i in range(1, 18)}:
        raise ValueError("Missing tempering captures")
    print(f"TEMPERING_RENDERER {folder.name} {mode} samples={len(records)} images={len(captures)}")
