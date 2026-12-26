# AGENTS.md

A personal fork of [LibreBuds](https://github.com/librebuds/librebuds), an Android app for Huawei earbuds, adding fixes and features for
daily use with FreeBuds Pro 5. This repository is public.

## Branches and pull requests

- `homelab` is the branch that ships to the phone. `main` follows upstream.
- One branch per fix. Open pull requests only on this fork, base `homelab`. Never open a pull request on the upstream project.
- Filing upstream issues was approved on 2026-12-20. Show the text for approval before posting it.

## Run and check

- JDK 17 or newer and the Android SDK (compile SDK 37). From `android/`: `./gradlew :app:assembleDebug` and `./gradlew test`.
- Before a pull request, also run `python3 tools/check_ui_import.py`.
- Debug builds have a demo mode in settings that shows sample earbuds. Use it and an emulator for UI work.
- Real earbud behaviour (reconnecting, the case card, battery use) needs the phone and the earbuds. Say when something was only checked on
  an emulator.

## Design that was asked for

- Battery for both earbuds and the case, noise control and settings reachable from the phone's own notification drawer in one panel. No
  permanent battery notification and no collection of extra tiles or widgets.
- The animated case popup is on. It should follow the earbuds' colour and show the case battery, without flickering or competing with a
  notification.
- Keep official firmware updates available.

## Hazards

- The installed build updates in place only when signed with the same private key. It is kept outside this repository.
- Never commit vendor images, apps or anything extracted from them, device logs, Bluetooth addresses or serial numbers.
- While phone log recorders are running, do not stop the adb server.
- Install approval and phone use are set by the project's private notes. Without them, ask before installing or changing anything on a
  phone.
