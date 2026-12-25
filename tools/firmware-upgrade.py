#!/usr/bin/env python3
# Purpose: Guide manual AYN Thor OTA upgrades using read-only ADB checks.
import argparse
import re
import subprocess
import sys
from dataclasses import dataclass

VERSION = r"[0-9]{1,9}(?:\.[0-9]{1,9}){3}"
BUILD = re.compile(rf"Thor_V({VERSION})(?:_[A-Za-z0-9._+-]+)?")
PROPERTY = re.compile(r"\[([^]]+)\]: \[(.*)\]")
OTHER_SLOT = {"_a": "_b", "_b": "_a"}


class GuideError(Exception):
    pass


class DeviceNotReady(GuideError):
    pass


def adb(*args: str) -> str:
    try:
        result = subprocess.run(
            ["adb", *args], capture_output=True, text=True, errors="replace", timeout=12
        )
    except FileNotFoundError as error:
        raise GuideError(
            "Install Android platform-tools and put adb on PATH."
        ) from error
    except subprocess.TimeoutExpired as error:
        raise DeviceNotReady(
            "ADB timed out. Check the USB connection and authorization."
        ) from error
    except OSError as error:
        raise GuideError("Could not run adb.") from error
    if result.returncode:
        raise DeviceNotReady(
            "ADB command failed. Check the USB connection and unlock the Thor, "
            "then run adb devices to check authorization."
        )
    return result.stdout


def select_serial(requested: str | None) -> str:
    rows = adb("devices").splitlines()
    if not rows or rows[0].strip() != "List of devices attached":
        raise GuideError("Could not read the ADB device list.")
    devices: dict[str, str] = {}
    for line in rows[1:]:
        if not line.strip():
            continue
        serial, sep, state = line.partition("\t")
        if (
            not sep
            or not re.fullmatch(r"[A-Za-z0-9_.:\[\]%-]+", serial)
            or serial.startswith("-")
        ):
            raise GuideError("Unexpected ADB device list. Check adb devices.")
        devices[serial] = state.strip()
    if requested is None:
        if not devices:
            raise GuideError(
                "No ADB device found. Connect the Thor and allow USB debugging."
            )
        if len(devices) != 1:
            raise GuideError(
                "Multiple ADB devices found. Select the Thor with --serial."
            )
        requested = next(iter(devices))
    if requested not in devices:
        raise GuideError("The requested serial is missing from adb devices.")
    if devices[requested] != "device":
        raise GuideError(
            "The selected device is not ready. Unlock it and allow USB debugging."
        )
    return requested


@dataclass(frozen=True)
class Firmware:
    build: str
    version: str
    slot: str
    lock: str


def read_firmware(serial: str) -> Firmware:
    props: dict[str, str] = {}
    for line in adb("-s", serial, "shell", "getprop").splitlines():
        if match := PROPERTY.fullmatch(line):
            props[match[1]] = match[2]
    if props.get("ro.product.model") != "AYN Thor":
        raise GuideError("Selected device did not report the AYN Thor model.")
    build = props.get("ro.build.display.id", "")
    match = BUILD.fullmatch(build)
    if not match:
        raise GuideError(
            "The Thor did not report a recognized Thor_V firmware display ID."
        )
    if props.get("sys.boot_completed") != "1":
        raise DeviceNotReady(
            "Android has not finished booting. Wait and unlock the Thor."
        )
    slot = props.get("ro.boot.slot_suffix", "")
    if props.get("ro.build.ab_update") != "true" or slot not in OTHER_SLOT:
        raise GuideError("Could not confirm A/B updates and a running slot (_a or _b).")
    flash_locked = {"0": "unlocked", "1": "locked"}.get(
        props.get("ro.boot.flash.locked", "")
    )
    vbmeta = props.get("ro.boot.vbmeta.device_state")
    states = {
        state for state in (flash_locked, vbmeta) if state in ("locked", "unlocked")
    }
    lock = next(iter(states)) if len(states) == 1 else "unknown or inconsistent"
    return Firmware(build, match[1], slot, lock)


def confirm(text: str) -> None:
    print(f"\n{text}")
    if input("Type yes to continue, or leave blank to stop: ").strip() != "yes":
        raise GuideError("Stopped. No device action was issued by this helper.")


def read_after_restart(serial: str) -> Firmware:
    for _ in range(2):
        try:
            return read_firmware(serial)
        except DeviceNotReady as error:
            confirm(f"{error}\nReconnect the same Thor and retry verification only.")
    return read_firmware(serial)


def guide(serial: str, before: Firmware, target: str, mode: str) -> None:
    if mode == "magisk" and before.lock != "unlocked":
        raise GuideError("Magisk mode requires an already unlocked bootloader.")
    if mode == "stock" and before.lock != "locked":
        raise GuideError(
            "Stock mode requires a confirmed locked bootloader. Do not relock here."
        )

    readiness = (
        "Back up user data. Disable Automatic system updates in Developer options. "
        f"Confirm the built-in AYN updater offers official firmware {target} for this Thor "
        "and allows you to defer restart. Do not start installation yet. "
        "Stop if the target or the ability to defer restart cannot be confirmed."
    )
    if mode == "magisk":
        print(
            "Magisk documents this workflow for Pixels. Root retention on Thor is unverified."
        )
        readiness += (
            "\nConfirm Magisk shows as installed, its stock-image backup matches this build, "
            "and you have a recovery plan if root is lost. Confirm read-only partitions "
            "such as /system and /vendor were not manually modified."
        )
    confirm(readiness)
    if mode == "magisk":
        confirm(
            "In the Magisk app, choose Uninstall → Restore Images, not Complete Uninstall. "
            "Continue only if Restore Images reports success. Do not restart."
        )
    confirm(
        "In the built-in AYN updater, install the official OTA. Wait for installation and "
        "optimization to finish and for the updater to offer Restart now. "
        "Do not press it yet. A finished download alone is not enough."
    )
    if mode == "magisk":
        if read_firmware(serial) != before:
            raise GuideError(
                "The original build, slot or bootloader state changed during the OTA. "
                "Stop and check the updater before using Magisk."
            )
        confirm(
            "In the Magisk app, choose Install → Install to Inactive Slot (After OTA). "
            "Continue only if it reports success. If the option is missing or fails, stop. "
            "Do not restart from Magisk."
        )
    confirm(
        "Press Restart now in the AYN updater. Wait for Android to finish booting, "
        "unlock the Thor and reconnect it to ADB on the same serial before continuing."
    )
    after = read_after_restart(serial)
    expected_slot = OTHER_SLOT[before.slot]
    if after.version != target or after.slot != expected_slot:
        raise GuideError(
            f"Expected {target} on {expected_slot}; observed {after.build} on {after.slot}. "
            "Check the AYN updater before taking further action."
        )
    print(f"Verified running build {after.build} on {after.slot}.")
    if mode == "magisk":
        confirm(
            "Open the Magisk app and confirm Magisk itself shows as installed after restart."
        )
        print("Magisk status confirmed by the operator, not by ADB.")
    print("Boot verification does not check Virtual A/B snapshot merge completion.")


def parse_version(value: str) -> str:
    if not re.fullmatch(VERSION, value):
        raise argparse.ArgumentTypeError("enter a firmware version such as 1.0.0.492")
    return value


def main() -> int:
    parser = argparse.ArgumentParser(description="Guide a manual AYN Thor OTA upgrade.")
    parser.add_argument(
        "--serial", help="ADB serial (required if more than one device is listed)"
    )
    parser.add_argument("--from", dest="source", required=True, type=parse_version)
    parser.add_argument("--to", dest="target", required=True, type=parse_version)
    action = parser.add_mutually_exclusive_group(required=True)
    action.add_argument(
        "--check", action="store_true", help="report preflight without prompts"
    )
    action.add_argument(
        "--mode", choices=("stock", "magisk"), help="guide manual OTA steps"
    )
    args = parser.parse_args()
    if tuple(map(int, args.target.split("."))) <= tuple(
        map(int, args.source.split("."))
    ):
        parser.error("--to must be newer than --from")
    try:
        serial = select_serial(args.serial)
        before = read_firmware(serial)
        print(
            f"AYN Thor ({serial}): {before.build}; running slot {before.slot}; bootloader {before.lock}."
        )
        if before.version != args.source:
            raise GuideError(
                f"Expected source {args.source}, observed {before.version}."
            )
        if args.mode:
            guide(serial, before, args.target, args.mode)
        else:
            print(
                f"Preflight passed. The stock AYN updater must confirm the {args.target} OTA offer."
            )
    except GuideError as error:
        print(f"Error: {error}", file=sys.stderr)
        return 1
    except (EOFError, KeyboardInterrupt):
        print("\nStopped. No device action was issued by this helper.", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
