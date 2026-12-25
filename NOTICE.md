# SlatePort 0.3.0

Independent Android derivative based on [tiann/iDroid v0.12.0](https://github.com/tiann/iDroid/tree/84de598348e94b9dc246fa59b4b42888b4da8d51), GPL-3.0-or-later, with its trademark reservation. See LICENSE and docs/UPSTREAM-TRADEMARKS.md. Upstream copyrights and dependency terms remain with their respective authors.

Changes on 2026-12-25 include an independent Android identity, icon and boot artwork, a macOS-first launcher, display profiles, an installation flow, storage admission checks and an Apple catalog reader. Version 0.3.0 extends the local macOS desktop resolution choices from 1280 to 3840 pixels wide, including the Y900 13 native 3840x2560 mode, with a restart prompt when a running macOS session uses another size; the adaptive profile stays within 1920 pixels. Android Java and resource changes are specified in tools/build.py and app/. The APK uses the unmodified arm64 runtime libraries and relevant support assets from that release. The original notices are in assets/NOTICES.txt.

Corresponding sources and build scripts for the unchanged libraries and assets are in the [same upstream release source tree](https://github.com/tiann/iDroid/archive/refs/tags/v0.12.0.zip), including scripts/build-apk.sh, gpu/README.md, the dependency pins and .github/workflows/apk.yml. SlatePort source and build scripts are at https://github.com/jbp201/SlatePort . Anyone redistributing binaries must keep source available under the applicable license.

iDroid is credited solely to identify the upstream project. SlatePort is unaffiliated with its maintainers, Apple, Google or Lenovo. No Apple operating system, firmware, Apple credentials, private Y900 project code or device backups are included.
