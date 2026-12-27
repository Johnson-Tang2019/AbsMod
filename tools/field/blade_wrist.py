"""Run the 1.21.1 first-person wrist checks offline, without Minecraft startup, mods or saves."""

import argparse
import hashlib
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[2]
MD = next(p / "1.21.1NeoForge/build/moddev" for p in [ROOT, *ROOT.parents]
          if (p / "1.21.1NeoForge/build/moddev/clientLegacyClasspath.txt").is_file())
CHECK = ROOT / "1.21.1NeoForge/src/bladefield/checks/BladeWristCheck.java"
PACKAGE = "com.abyssredemption.absmod."
TARGET = PACKAGE + "client.animation.BladeWristCheck"
MIXIN = PACKAGE + "mixin.client.BladeFirstPersonMixin"
WRIST = PACKAGE + "client.animation.FirstPersonWrist"
ORIGIN = PACKAGE + "network.BladeOrigin"


def tool(name):
    exe = name + (".exe" if os.name == "nt" else "")
    homes = [Path(os.environ["JAVA_HOME"])] if "JAVA_HOME" in os.environ else []
    if os.name == "nt":
        homes.append(Path("C:/Program Files/Java/jdk-21"))
    found = os.getenv("FIELD_" + name.upper()) or next(
        (home / "bin" / exe for home in homes if (home / "bin" / exe).is_file()), shutil.which(name))
    if not found:
        raise FileNotFoundError(f"{name} missing. Set JAVA_HOME to a JDK 21 installation.")
    return str(found)


def run(args, folder):
    result = subprocess.run(args, cwd=folder, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                            encoding="utf-8", errors="replace", timeout=90)
    if result.returncode:
        raise RuntimeError(result.stdout)
    return result.stdout


def check_order(text, *markers):
    for marker in markers:
        if marker not in text:
            raise ValueError("Missing hook or changed lifecycle order: " + marker)
        text = text.split(marker, 1)[1]


def wiring(paths, folder):
    """Read release bytecode for lifecycle gates. This does not simulate a player switching inventory slots."""
    raw = run([tool("javap"), "-p", "-c", "-classpath", os.pathsep.join(paths),
               MIXIN, WRIST, ORIGIN], folder)
    mixin, bridge = raw.split("class " + WRIST, 1)
    bridge, origin = bridge.split("class " + ORIGIN, 1)
    check_order(mixin, "InteractionHand.MAIN_HAND:", "isUsingItem:", "BladeCalibration.preview:",
                "isDestroying:", "FirstPersonWrist.clear:", "BladeMotionPlayer.pose:",
                "BladeCombatClient.isAvailable:", "FirstPersonWrist.clear:", "ListeningGuardView.pose:",
                "BladeFraming.showIdle:", "FirstPersonWrist.clear:", "FirstPersonWrist.position:",
                "Method renderItem:", "PoseStack.popPose:")
    if mixin.count("Method renderItem:") != 1 or bridge.count("WristTrack.sample:") != 1:
        raise ValueError("The blade should have one sampler and one draw call")
    check_order(bridge, "Method com/abyssredemption/absmod/client/animation/WristTrack.clear:",
                "void match(", "WeakReference.get:", "BladeMotionPlayer.generation:", "ItemStack.getItem:",
                "Player.getMainArm:", "BladeOrigin.matches:", "WeakReference.get:", "WristTrack.clear:",
                "BladeOrigin.capture:", "BladeOrigin.soul:", "BladeOrigin.weapon:", "void position(",
                "isFirstPerson:", "FinisherMotion.playing:", "BladeMotionPlayer.heavyPose:", "Method match:",
                "BladeMotionPlayer.lightCue:", "BladeView.aim:", "WristTrack.sample:", "BladeGrip.project:",
                "Method clear:", "BladeGrip.firstPerson:")
    if not re.search(r"iconst_1\s+\d+:\s+invokevirtual[^\r\n]*BladeOrigin\.matches:", bridge):
        raise ValueError("Local wrist did not request owner-specific slot validation")
    check_order(origin, "boolean matches(", "Field slot:", "Inventory.selected:", "Level.dimension:",
                "MeowBladeItem.stage:", "BladeSoulReference.soulId:", "WeaponMastery$Record.id:",
                "WeaponMastery$Progress.rank:")
    print("WRIST_WIRING_OK mode=static-classes slot=owner side=main generation=checked weakStack=checked draws=1")


def check(jar, overlay):
    jar = jar.resolve(strict=True)
    paths = [str(jar)]
    mode = "release"
    if overlay:
        mode = "staged"
        paths.insert(0, str(overlay.resolve(strict=True)))
    with ZipFile(jar) as data:
        data.getinfo("assets/absmod/animations/slashblade_baseline.json")
        if TARGET.replace(".", "/") + ".class" in data.namelist():
            raise ValueError("Wrist verification leaked into release")
        for name in (MIXIN, WRIST, PACKAGE + "client.animation.WristTrack", PACKAGE + "client.animation.BladeGrip",
                     PACKAGE + "client.animation.BladeMotionPlayer", PACKAGE + "client.animation.BladeView"):
            rel = name.replace(".", "/") + ".class"
            if overlay:
                if not (overlay / rel).is_file():
                    raise ValueError("Incomplete overlay " + rel)
            else:
                data.getinfo(rel)
    runtime = (MD / "clientLegacyClasspath.txt").read_text(encoding="utf-8-sig").splitlines()
    if any("classes/java/main" in p.replace("\\", "/") for p in runtime):
        raise ValueError("Unexpected development classes")
    libs = [*paths, *runtime, str(MD / "artifacts/neoforge-21.1.265.jar")]
    print(f"WRIST_INPUT mode={mode} jar={jar} sha256={hashlib.sha256(jar.read_bytes()).hexdigest()}", flush=True)
    work = ROOT / "build/wrist"
    work.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="wrist-", dir=work) as path:
        scratch = Path(path)
        wiring(paths, scratch)
        cp = os.pathsep.join(libs).replace("\\", "/")
        (scratch / "compile.args").write_text(
            f'-proc:none -encoding UTF-8 --release 21 -classpath "{cp}" -d . "{CHECK.as_posix()}"\n',
            encoding="utf-8")
        run([tool("javac"), "@compile.args"], scratch)
        (scratch / "run.args").write_text(
            f'-Xmx384m -XX:ActiveProcessorCount=2 -classpath ".{os.pathsep}{cp}" {TARGET}\n', encoding="utf-8")
        lines = run([tool("java"), "@run.args"], scratch).splitlines()
        summary = [line for line in lines if line.startswith(("WRIST_CASE ", "WRIST_OK "))]
        if len(summary) != 11 or not summary[-1].startswith("WRIST_OK "):
            raise RuntimeError("Incomplete wrist matrix\n" + "\n".join(lines))
        print("\n".join(summary))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, required=True)
    parser.add_argument("--overlay", type=Path, help="Use a compiled wrist staging directory first, never as release evidence.")
    arguments = parser.parse_args()
    check(arguments.jar, arguments.overlay)
