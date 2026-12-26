# SPDX-License-Identifier: GPL-3.0-or-later
from pathlib import Path
import sys
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "tools"))
import macos_target


def sub(source, old, new):
    if source.count(old) != 1:
        raise AssertionError(f"expected one anchor: {old!r}")
    return source.replace(old, new)


class MacTargetRecoveryWiringTest(unittest.TestCase):
    def test_download_verification_uses_targeted_member_recovery(self):
        source = """        return plan;
    private long crc(File f) throws IOException {
"""
        transformed = macos_target.downloads(source, sub)
        self.assertIn("MacFirmwareRecovery.removeCorrupt", transformed)
        self.assertIn("Device.MAC_SIZE, Device.MAC_CRC", transformed)
        self.assertIn("f -> crc(f)", transformed)

    def test_repair_runs_only_in_26c91_service_flow_before_original_downloader(self):
        source = """new Intent(c, DownloadService.class).setAction(START)
new Intent(c, DownloadService.class).setAction(CLEAN)
        final boolean cleanup = CLEAN.equals(action);
                FirmwareStaging.clear(device.home(this));
                    if (!FirmwareDownload.downloaded(this)) d.run();
"""
        transformed = macos_target.service(source, sub)
        self.assertIn("if (Device.MAC == Device.MAC_LATEST)", transformed)
        self.assertIn("d.verifyPrevious()", transformed)
        self.assertIn("d.run()", transformed)
        self.assertIn("已保留其它组件并单独续传", transformed)
        self.assertLess(transformed.index("d.verifyPrevious()"),
                        transformed.index("if (!FirmwareDownload.downloaded(this)) d.run();"))

    def test_unsafe_existing_file_error_is_visible_before_complete_download_ui(self):
        source = """        && FirmwareStaging.exists(Kernel.home(this));
        offerCleanup();
        if (DownloadService.localRunning()) {
        if (DownloadService.installing() || FirmwareDownload.downloaded(this) || DownloadService.localRunning()) {
"""
        transformed = macos_target.setup(source, sub)
        error = transformed.index("text(body, FirmwareDownload.status.error, 15, RED)")
        guard = transformed.index("status.error.startsWith(\"26C91 \")")
        complete = transformed.index("if (DownloadService.installing() || FirmwareDownload.downloaded(this)")
        self.assertLess(error, complete)
        self.assertLess(guard, complete)
        self.assertIn("未清理下载目录或系统暂存", transformed)


if __name__ == "__main__":
    unittest.main()
