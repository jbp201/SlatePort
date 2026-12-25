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
with tempfile.TemporaryDirectory() as classes:
    subprocess.run(["javac", "--release", "8", "-encoding", "UTF-8", "-d", classes,
                    "app/Catalog.java", "app/Plan.java", "app/PenButtons.java", "app/MacDefaults.java",
                    "tests/PlanTest.java"], check=True)
    subprocess.run(["java", "-cp", classes, "io.github.jbp201.slateport.PlanTest",
                    *sys.argv[1:]], check=True)
apk = root / "dist" / ("SlatePort-v" + VERSION + ".apk")
if apk.is_file():
    beta = build.beta_inputs()
    engine = beta[1] if beta else root / ".cache/engine.apk"
    with zipfile.ZipFile(apk) as z, zipfile.ZipFile(engine) as orig:
        names = z.namelist()
        assert not z.testzip() and len(set(names)) == len(names)
        assert all(not name.endswith((".ipsw", ".img", ".jks", ".p12", ".pem")) for name in names)
        # The stable kernel and firmware preparer come from the pinned account engine;
        # the other runtime libraries must remain byte-identical to official v0.12.0.
        auth = None if beta else zipfile.ZipFile(root / ".cache" / "orbit-account.apk")
        for name in ("libikernel.so", "libfwprep.so", "libidroidpanel.so", "libgpuhost.so"):
            path = "lib/arm64-v8a/" + name
            source = auth if auth is not None and name in ("libikernel.so", "libfwprep.so") else orig
            assert source.read(path) == z.read(path)
        if auth is not None:
            auth.close()
        assert "assets/SlatePort-NOTICE.md" in names
        assert "assets/NOTICES.txt" in names
        dex = z.read("classes.dex")
        for x in (b"Lio/github/jbp201/slateport/SlateActivity;", b"Ldev/idroid/panel/DisplayLink;",
                  b"Lio/github/jbp201/slateport/SetupActivity;", b"MacBookAir10,1"):
            assert x in dex
        assert b"Ldev/idroid/panel/MainActivity;" not in dex
        if beta:
            assert z.read("assets/revision.txt").decode("ascii").strip() == build.BETA_REVISION
            assert z.read("assets/SlatePort-NOTICE.md").startswith(b"# SlatePort " + VERSION.encode() + b" (local beta)")
        print("APK structure, notices, runtime hashes and JNI bridge passed" + (" (beta engine)" if beta else ""))
