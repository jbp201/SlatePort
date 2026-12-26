# SPDX-License-Identifier: GPL-3.0-or-later
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import zipfile

import build

VERSION = build.VERSION

root = Path(__file__).resolve().parents[1]
os.chdir(root)
subprocess.run([sys.executable, "-B", "-m", "unittest", "discover", "-s", "tests",
                "-p", "test_macos_*.py"], check=True)
with tempfile.TemporaryDirectory() as classes:
    subprocess.run(["javac", "--release", "8", "-encoding", "UTF-8", "-d", classes,
                    "app/Catalog.java", "app/Plan.java", "app/PenButtons.java", "app/MacDefaults.java",
                    "app/MacFirmwareRecovery.java", "app/PerformancePollCadence.java",
                    "app/MacDisplayProfile.java", "tests/PlanTest.java",
                    "app/MacFirmwareRecovery.java", "app/PerformancePollCadence.java",
                    "app/MacDisplayProfile.java", "app/PollGate.java", "tests/PlanTest.java",
                    "tests/PerformancePollCadenceTest.java", "tests/MacDisplayProfileTest.java"], check=True)
    subprocess.run(["java", "-cp", classes, "io.github.jbp201.slateport.PlanTest",
                    *sys.argv[1:]], check=True)
    subprocess.run(["java", "-cp", classes, "io.github.jbp201.slateport.PerformancePollCadenceTest"], check=True)
    subprocess.run(["java", "-cp", classes, "io.github.jbp201.slateport.MacDisplayProfileTest"], check=True)
apk = root / "dist" / ("SlatePort-v" + VERSION + ".apk")
if apk.is_file():
    beta = build.beta_inputs()
    engine = beta[1] if beta else root / ".cache/engine.apk"
    with zipfile.ZipFile(apk) as z, zipfile.ZipFile(engine) as orig:
        names = z.namelist()
        assert not z.testzip() and len(set(names)) == len(names)
        assert all(not name.endswith((".ipsw", ".img", ".jks", ".p12", ".pem")) for name in names)
        native = {} if beta else build.native_libraries()
        libraries = {p for p in orig.namelist() if p.startswith("lib/arm64-v8a/")}
        assert libraries == {p for p in names if p.startswith("lib/arm64-v8a/")}
        for path in libraries:
            name = Path(path).name
            expected = native[name].read_bytes() if name in native else orig.read(path)
            assert expected == z.read(path)
        if native:
            assert b"mac-12-slate" in z.read("lib/arm64-v8a/libfwprep.so")
            assert b"mac-26C91" in z.read("lib/arm64-v8a/libfwprep.so")
            assert b"/dev/disk1s2" in z.read("lib/arm64-v8a/libikernel.so")
        assert z.read("assets/SlatePort-NOTICE.md") == build.slate_notice(beta is not None)
        assert "assets/NOTICES.txt" in names
        dex = z.read("classes.dex")
        for x in (b"Lio/github/jbp201/slateport/SlateActivity;", b"Ldev/idroid/panel/DisplayLink;",
                  b"Lio/github/jbp201/slateport/SlateShortcuts;",
                  b"Lio/github/jbp201/slateport/MacDisplayProfile;",
                  b"Lio/github/jbp201/slateport/MacTarget;",
                  b"Lio/github/jbp201/slateport/SetupActivity;", b"MacBookAir10,1"):
            assert x in dex
        assert b"Ldev/idroid/panel/MainActivity;" not in dex
        if beta:
            assert z.read("assets/revision.txt").decode("ascii").strip() == build.BETA_REVISION
            assert z.read("assets/SlatePort-NOTICE.md").startswith(b"# SlatePort " + VERSION.encode() + b" (local beta)")
        print("APK structure, notices, runtime hashes and JNI bridge passed" + (" (beta engine)" if beta else ""))
