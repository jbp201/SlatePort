#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-3.0-or-later
"""Check whether the literal overlay anchors in tools/build.py match an upstream tree.

This is a read-only upgrade helper: it never modifies sources and never replaces the
authoritative exact-match check performed by tools/build.py during a build.

Usage:
    python tools/overlay_audit.py [--variant stable|beta] [path/to/iDroid.zip | path/to/iDroid-root]
"""
from pathlib import Path
import argparse
import ast
import re
import sys
import zipfile


ROOT = Path(__file__).resolve().parents[1]
BUILD = ROOT / "tools" / "build.py"
PANEL = "app/src/dev/idroid/panel"
BRIDGE = ("DisplayLink", "VideoFrames", "CameraYuv", "AvcProtocol")


def literal(node):
    try:
        return ast.literal_eval(node)
    except (ValueError, TypeError, SyntaxError):
        return None


def java_names(test):
    """File names compared in an ``if f.name == "X.java"`` style condition."""
    names = set()
    if isinstance(test, ast.Compare):
        for side in [test.left, *test.comparators]:
            value = literal(side)
            if isinstance(value, str) and value.endswith(".java"):
                names.add(value)
    elif isinstance(test, ast.BoolOp):
        for value in test.values:
            names.update(java_names(value))
    return names


def beta_variant(test):
    """Which build variant an ``if`` condition restricts its body to."""
    if isinstance(test, ast.Name) and test.id == "beta":
        return "beta"
    if (isinstance(test, ast.UnaryOp) and isinstance(test.op, ast.Not)
            and isinstance(test.operand, ast.Name) and test.operand.id == "beta"):
        return "stable"
    if isinstance(test, ast.BoolOp) and isinstance(test.op, ast.And):
        kinds = [beta_variant(value) for value in test.values]
        if "stable" in kinds:
            return "stable"
        if "beta" in kinds:
            return "beta"
    return "both"


def collect_anchors(node, names, variant, found):
    if isinstance(node, ast.If):
        scoped = frozenset(java_names(node.test)) or names
        limited = beta_variant(node.test)
        body_variant = variant if limited == "both" else limited
        for statement in node.body:
            collect_anchors(statement, scoped, body_variant, found)
        else_variant = variant if limited == "both" else ("stable" if limited == "beta" else "beta")
        for statement in node.orelse:
            collect_anchors(statement, names, else_variant, found)
        return
    if (isinstance(node, ast.Call) and isinstance(node.func, ast.Name)
            and node.func.id == "sub" and len(node.args) >= 2 and names):
        old = literal(node.args[1])
        if isinstance(old, str) and old:
            for name in sorted(names):
                found.append((getattr(node, "lineno", 0), name, old, variant))
        return
    for child in ast.iter_child_nodes(node):
        collect_anchors(child, names, variant, found)


def anchors_from_build(path=BUILD):
    """Return (line, upstream file name, old text, variant) for every literal sub() call."""
    tree = ast.parse(path.read_text("utf-8"), filename=str(path))
    found = []
    collect_anchors(tree, frozenset(), "both", found)
    unique, seen = [], set()
    for line, name, old, variant in sorted(found):
        key = (name, old, variant)
        if key not in seen:
            seen.add(key)
            unique.append((line, name, old, variant))
    return unique


class Source:
    """Read files from an extracted iDroid root or a GitHub-style source zip."""

    def __init__(self, path):
        self.path = path
        self.zip = None
        self.names = []
        if path.is_dir():
            if not (path / "app").is_dir():
                raise SystemExit("Not an iDroid source root (missing app/): " + str(path))
        else:
            self.zip = zipfile.ZipFile(path)
            self.names = self.zip.namelist()

    def read(self, relative):
        relative = relative.replace("\\", "/")
        if self.zip is None:
            target = self.path / relative
            return target.read_text("utf-8") if target.is_file() else None
        matches = [name for name in self.names
                   if name == relative or name.endswith("/" + relative)]
        if len(matches) != 1:
            return None
        return self.zip.read(matches[0]).decode("utf-8")


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("source", nargs="?", default=str(ROOT / ".cache" / "source.zip"),
                        help="extracted iDroid root or source zip (default: .cache/source.zip)")
    parser.add_argument("--build", default=str(BUILD), help="path to build.py")
    parser.add_argument("--variant", choices=("stable", "beta"), default="stable",
                        help="apply stable-only or beta-only conditional anchors (default: stable)")
    args = parser.parse_args(argv)

    source = Source(Path(args.source))
    anchors = [item for item in anchors_from_build(Path(args.build))
               if item[3] in ("both", args.variant)]
    if not anchors:
        print("No literal sub() anchors found in", args.build)
        return 2
    print("Source:", args.source)
    print("Build script:", args.build)
    print("Variant:", args.variant)
    passed, problems = 0, []
    for line, name, old, variant in anchors:
        text = source.read(PANEL + "/" + name)
        if text is None:
            problems.append((line, name, "missing file", old))
            continue
        count = text.count(old)
        if count == 1:
            passed += 1
        else:
            problems.append((line, name, "count=" + str(count), old))
    print("anchors: %d/%d unique" % (passed, len(anchors)))
    for line, name, why, old in problems:
        preview = old.splitlines()[0].strip()[:90]
        print("  FAIL build.py:%d %s %s | %s" % (line, name, why, preview))

    bridge_ok = True
    for name in BRIDGE:
        text = source.read(PANEL + "/" + name + ".java")
        if text is None:
            print("  FAIL bridge %s.java missing" % name)
            bridge_ok = False
            continue
        declarations = len(re.findall(r"static native \w+ \w+\([^;]*\);", text))
        detail = "%s: %d native" % (name, declarations)
        if declarations == 0:
            bridge_ok = False
            detail += " FAIL"
        if name == "DisplayLink":
            for callback in ("onLayerShown", "onFrameSize"):
                present = ("private static void " + callback) in text
                detail += " %s=%s" % (callback, "ok" if present else "MISSING")
                bridge_ok &= present
        print("  bridge", detail)

    if problems or not bridge_ok:
        print("RESULT: drift detected (%d anchor problem(s)%s)" %
              (len(problems), "" if bridge_ok else ", bridge mismatch"))
        return 1
    print("RESULT: all literal anchors and JNI bridge declarations match")
    return 0


if __name__ == "__main__":
    sys.exit(main())
