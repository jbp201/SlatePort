# SPDX-License-Identifier: GPL-3.0-or-later
"""Plan Mac IPSW byte ranges offline. Only --online contacts Apple's CDN, for metadata only."""
import argparse
import hashlib
import json
from pathlib import Path
import plistlib
import struct
from urllib.request import Request, urlopen
import zipfile
import zlib

if __package__:
    from .macos_profile import MODEL, PROFILES, catalog_restore, check
else:
    from macos_profile import MODEL, PROFILES, catalog_restore, check

PROFILE = Path(__file__).with_name("profiles") / "26C91.json"
ROLES = ("DeviceTree", "Cryptex1,AppOS", "Cryptex1,SystemOS", "OS")
PLISTS = ("BuildManifest.plist", "Restore.plist")
TAIL = 131072


def load_profile(path=PROFILE):
    p = json.loads(path.read_text(encoding="utf-8"))
    check("profile", p, model=MODEL, version=PROFILES[p["build"]][0])
    filename = f"/UniversalMac_{p['version']}_{p['build']}_Restore.ipsw"
    if not p["url"].startswith("https://updates.cdn-apple.com/") or not p["url"].endswith(filename):
        raise ValueError("unexpected Apple IPSW URL")
    if set(p["members"]) != set(ROLES):
        raise ValueError("expected DeviceTree, App and OS cryptexes and System")
    end = 0
    for m in sorted(p["members"].values(), key=lambda item: item["header"]):
        if not end <= m["header"] < m["offset"] or m["packed"] <= 0:
            raise ValueError(f"{m['path']}: invalid or overlapping range")
        end = m["offset"] + m["packed"]
    if end > p["directory"]["offset"]:
        raise ValueError("payload extends into central directory")
    for role in ROLES:
        m = p["members"][role]
        if role in ("Cryptex1,SystemOS", "OS"):
            check(role, m, method=zipfile.ZIP_STORED, size=m["packed"])
        else:
            check(role, m, method=zipfile.ZIP_DEFLATED)
    return p


def totals(p):
    members = p["members"].values()
    return sum(m["packed"] for m in members), sum(m["size"] for m in members)


def verify_catalog(p, path):
    check("Apple catalog", catalog_restore(path, p["build"]),
          FirmwareURL=p["url"], FirmwareSHA1=p["sha1"])


def verify_tail(p, tail):
    # UniversalMac has a ZIP64 EOCD and locator followed by an uncommented EOCD.
    check("tail", p, tail_sha256=hashlib.sha256(tail).hexdigest())
    sig, _, _, _, _, _, _, entries, size, offset = struct.unpack_from("<4sQ2H2I4Q", tail, -98)
    if sig != b"PK\x06\x06" or offset + size + 98 != p["size"]:
        raise ValueError("unexpected ZIP64 directory bounds")
    check("ZIP64", p["directory"], offset=offset, size=size, entries=entries)


def metadata_ranges(p):
    """Half-open ranges. Never request any of the four firmware payloads."""
    yield p["directory"]["offset"], p["size"]
    for name in PLISTS:
        entry = p["plists"][name]
        yield entry["header"], entry["offset"] + entry["packed"]
    for role in ROLES:
        m = p["members"][role]
        yield m["header"], m["offset"]


def download(p, start, end):
    if not 0 < end - start <= 4 << 20:
        raise ValueError("unexpected metadata range length")
    span = f"{start}-{end - 1}"
    req = Request(p["url"], headers={"Range": f"bytes={span}", "Accept-Encoding": "identity"})
    with urlopen(req, timeout=30) as r:
        if r.status != 206 or r.headers["Content-Range"] != f"bytes {span}/{p['size']}":
            raise ValueError(f"expected HTTP 206 and exact Content-Range for {span}")
        check("CDN", p, sha256=r.headers["x-amz-meta-digest-sha256"])
        return r.read(end - start)


class Metadata:
    """A seekable ZIP view over the seven ranges, using the original ZIP64 offsets."""

    def __init__(self, p, blocks):
        self.size, self.blocks, self.pos = p["size"], blocks, 0
        for start, end in metadata_ranges(p):
            if len(blocks[start]) != end - start:
                raise ValueError(f"wrong metadata length at {start}")

    def tell(self):
        return self.pos

    def seek(self, offset, whence=0):
        self.pos = (0, self.pos, self.size)[whence] + offset
        return self.pos

    def seekable(self):
        return True

    def read(self, n=-1):
        pos = self.pos
        end = self.size if n < 0 else min(pos + n, self.size)
        for start, block in self.blocks.items():
            if start <= pos and end <= start + len(block):
                self.pos = end
                return block[pos - start:end - start]
        raise ValueError(f"read outside metadata at {pos}")


def verify_manifests(p, build, restore):
    for name, doc in zip(PLISTS, (build, restore)):
        check(name, doc, ProductVersion=p["version"], ProductBuildVersion=p["build"])
        if MODEL not in doc["SupportedProductTypes"]:
            raise ValueError(f"{name}: missing {MODEL}")
    board, = (d for d in restore["DeviceMap"] if d["BoardConfig"] == p["board"])
    check("DeviceMap", board, BDID=int(p["board_id"], 16), CPID=int(p["chip_id"], 16))
    identities = [i for i in build["BuildIdentities"] if i["Info"]["DeviceClass"] == p["board"]]
    if not any(i["Info"]["Variant"] == "Customer Erase Install (IPSW)" for i in identities):
        raise ValueError("missing customer erase identity")
    for identity in identities:
        check("BuildIdentity", identity, ApBoardID=p["board_id"], ApChipID=p["chip_id"],
              **{"Ap,ProductType": MODEL, "Ap,Target": p["board"].upper()})
        check("BuildIdentity.Info", identity["Info"], BuildNumber=p["build"])
        for role in ROLES:
            item = identity["Manifest"][role]
            check(role, p["members"][role], path=item["Info"]["Path"],
                  digest=item["Digest"].hex(), hash_method=item["Info"].get("HashMethod"))
    print(f"Verified {len(identities)} {p['board']} identities and all four member mappings")


def verify_metadata(p, blocks):
    source = Metadata(p, blocks)
    directory = p["directory"]
    data = blocks[directory["offset"]]
    verify_tail(p, data[-TAIL:])
    check("directory", directory, sha256=hashlib.sha256(data[:directory["size"]]).hexdigest())
    with zipfile.ZipFile(source) as z:
        check("directory", directory, entries=len(z.infolist()), offset=z.start_dir)
        names = z.namelist()
        docs = []
        for role in PLISTS + ROLES:
            is_plist = role in PLISTS
            m = p["plists"][role] if is_plist else p["members"][role]
            name = role if is_plist else m["path"]
            if names.count(name) != 1:
                raise ValueError(f"expected one copy of {name}")
            info = z.getinfo(name)
            # zipfile reads method and CRC from the directory. Check the local copy too.
            if struct.unpack_from("<H4xI", blocks[m["header"]], 8) != (info.compress_type, info.CRC):
                raise ValueError(f"{name}: local ZIP method or CRC disagrees with directory")
            with z.open(info) as f:
                check(name, m, header=info.header_offset, offset=source.tell(),
                      packed=info.compress_size, size=info.file_size)
                if is_plist:
                    raw = f.read()  # zipfile also checks the plist CRC
                    check(name, m, sha256=hashlib.sha256(raw).hexdigest())
                    docs.append(plistlib.loads(raw))
                else:
                    check(name, m, method=info.compress_type, crc32=f"{info.CRC:08x}")
    verify_manifests(p, *docs)


def local_ipsw(p, path):
    check("IPSW", p, size=path.stat().st_size)
    sha1, sha256 = hashlib.sha1(), hashlib.sha256()
    with path.open("rb") as f:
        while block := f.read(4 << 20):
            sha1.update(block)
            sha256.update(block)
        check("IPSW", p, sha1=sha1.hexdigest(), sha256=sha256.hexdigest())
        blocks = {}
        for start, end in metadata_ranges(p):
            f.seek(start)
            blocks[start] = f.read(end - start)
    print("Verified full local IPSW SHA-1 and SHA-256")
    return blocks


def plan(p):
    print(f"{MODEL} macOS {p['version']} ({p['build']}) | IPSW {p['size']} bytes\n{p['url']}")
    for role in ROLES:
        m = p["members"][role]
        end = m["offset"] + m["packed"]
        print(f"{role}  {m['path']}  bytes={m['offset']}-{end - 1}  "
              f"packed={m['packed']} size={m['size']} CRC32={m['crc32']}")
    packed, unpacked = totals(p)
    print(f"Payload bytes: download={packed}, after ZIP={unpacked}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--profile", type=Path, default=PROFILE)
    parser.add_argument("--catalog", type=Path, help="compare the local Apple XML catalog")
    parser.add_argument("--tail", type=Path, help="check a saved last 128 KiB of the IPSW")
    source = parser.add_mutually_exclusive_group()
    source.add_argument("--online", action="store_true", help="verify live Apple metadata ranges")
    source.add_argument("--metadata", type=Path, help="replay a saved metadata ZIP offline")
    source.add_argument("--ipsw", type=Path, help="verify the whole local IPSW, including both hashes")
    parser.add_argument("--save", type=Path, help="with --online, save verified ranges to a new ZIP")
    args = parser.parse_args()
    if args.save and not args.online:
        parser.error("--save requires --online")
    try:
        p = load_profile(args.profile)
        plan(p)
        if args.catalog:
            verify_catalog(p, args.catalog)
            print("Verified catalog entry")
        if args.tail:
            verify_tail(p, args.tail.read_bytes())
            print("Verified ZIP64 tail only (partial directory)")
        if args.online:
            blocks = {a: download(p, a, b) for a, b in metadata_ranges(p)}
        elif args.metadata:
            with zipfile.ZipFile(args.metadata) as saved:
                blocks = {a: saved.read(str(a)) for a, _ in metadata_ranges(p)}
        elif args.ipsw:
            blocks = local_ipsw(p, args.ipsw)
        else:
            return
        verify_metadata(p, blocks)
        if args.save:
            with zipfile.ZipFile(args.save, "x") as saved:
                for a, data in blocks.items():
                    saved.writestr(str(a), data)
    except (OSError, KeyError, ValueError, struct.error, zipfile.BadZipFile, zlib.error,
            plistlib.InvalidFileException) as error:
        parser.exit(1, f"{error}\n")


if __name__ == "__main__":
    main()
