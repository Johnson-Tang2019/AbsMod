"""Project the packaged guard and recoil channels offline. Does not launch Minecraft or edit an instance."""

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
            raise ValueError("Build differs from the recorded release. Pass --jar for a specific candidate.")
    jar = jar.resolve(strict=True)
    digest = run.digest(jar)
    package = "com.abyssredemption.absmod.client.animation"
    with ZipFile(jar) as archive:
        for name in ("ListeningGuardMotion", "BladeGrip", "BladeThirdPerson", "BladeStance"):
            archive.getinfo(f"{package.replace('.', '/')}/{name}.class")
        if any("ListeningGuardCheck" in key for key in archive.namelist()):
            raise ValueError("Test classes included in the packaged mod")
    source = run.MOD / "src/bladefield/checks/ListeningGuardCheck.java"
    runtime = run.read(run.MD / "clientLegacyClasspath.txt").splitlines()
    if any("classes/java/main" in entry.replace("\\", "/") for entry in runtime):
        raise ValueError("Do not test against development classes")
    libraries = [str(jar), *runtime, str(run.MD / "artifacts/neoforge-21.1.265.jar")]
    run.TESTS.mkdir(parents=True, exist_ok=True)
    print("GUARD_GEOMETRY", jar, digest, flush=True)
    with tempfile.TemporaryDirectory(prefix="guard-check-", dir=run.TESTS) as path:
        scratch = Path(path)
        run.write(scratch / "compile.args", "\n".join([
            "-proc:none", "-encoding UTF-8", "--release 21", "-classpath", run.quote(os.pathsep.join(libraries)),
            "-d", run.quote(scratch), run.quote(source)]) + "\n")
        subprocess.run([str(run.JAVAC), "@compile.args"], cwd=scratch, check=True, timeout=60)
        run.write(scratch / "check.args", "\n".join([
            "-Xmx384m", "-XX:ActiveProcessorCount=2", "-classpath", run.quote(os.pathsep.join([path, *libraries])),
            package + ".ListeningGuardCheck"]) + "\n")
        subprocess.run([str(run.JAVA), "@check.args"], cwd=scratch, check=True, timeout=60)
    if digest != run.digest(jar):
        raise ValueError("Candidate changed during sampling")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    verify(parser.parse_args().jar)
