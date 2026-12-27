"""Offline first-person calibration matrix and preferences checks for the packaged 1.21.1 build."""

import argparse
import json
import os
from pathlib import Path
import subprocess
import tempfile
from zipfile import ZipFile

import run


def verify(jar: Path | None):
    if jar is None:
        release = json.loads(run.read(run.ROOT / "docs/RELEASE_1211.json"))
        jar = run.MOD / "build/libs" / release["file"]
        if run.digest(jar) != release["sha256"]:
            raise ValueError("Unrecorded build. Pass --jar for a candidate.")
    jar = jar.resolve(strict=True)
    digest = run.digest(jar)
    root = "com.abyssredemption.absmod.client."
    probes = {"BladeFramingStoreCheck": "BLADE_VIEW_STORE ", "animation.BladeFramingCheck": "BLADE_VIEW_MATH "}
    with ZipFile(jar) as packaged:
        for cls in ("BladeFramingStore", "BladeCalibrationScreen", "animation.BladeFraming",
                    "animation.BladeView", "animation.BladeGrip", "animation.ListeningGuardMotion"):
            packaged.getinfo((root + cls).replace(".", "/") + ".class")
        if any((root + cls).replace(".", "/") + ".class" in packaged.namelist() for cls in probes):
            raise ValueError("A blade view test class leaked into the package")
    checks = run.MOD / "src/bladefield/checks"
    sources = [checks / (cls.split(".")[-1] + ".java") for cls in probes]
    runtime = run.read(run.MD / "clientLegacyClasspath.txt").splitlines()
    if any("classes/java/main" in entry.replace("\\", "/") for entry in runtime):
        raise ValueError("Do not sample development classes")
    lib = [str(jar), *runtime, str(run.MD / "artifacts/neoforge-21.1.265.jar")]
    run.TESTS.mkdir(parents=True, exist_ok=True)
    print("BLADE_VIEW_INPUT", jar, digest, flush=True)
    with tempfile.TemporaryDirectory(prefix="blade-view-", dir=run.TESTS) as path:
        scratch = Path(path)
        run.write(scratch / "compile.args", "\n".join([
            "-proc:none", "-encoding UTF-8", "--release 21", "-classpath", run.quote(os.pathsep.join(lib)),
            "-d", run.quote(scratch), *map(run.quote, sources)]) + "\n")
        subprocess.run([str(run.JAVAC), "@compile.args"], cwd=scratch, check=True, timeout=60)
        for cls, marker in probes.items():
            run.write(scratch / "check.args", "\n".join([
                "-Xmx384m", "-XX:ActiveProcessorCount=2", "-classpath", run.quote(os.pathsep.join([path, *lib])),
                root + cls]) + "\n")
            # Damaged-file controls deliberately provoke warnings. Keep all diagnostics on failure.
            result = subprocess.run([str(run.JAVA), "@check.args"], cwd=scratch, timeout=90,
                                    stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True,
                                    encoding="utf-8", errors="replace")
            summary = [line for line in result.stdout.splitlines() if line.startswith(marker)]
            if result.returncode or len(summary) != 1:
                raise RuntimeError(f"{cls} failed\n{result.stdout}")
            print(summary[0], flush=True)
    if run.digest(jar) != digest:
        raise ValueError("Candidate changed during calibration checks")
    print("BLADE_VIEW_OK", digest)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    verify(parser.parse_args().jar)
