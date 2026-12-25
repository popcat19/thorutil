# Purpose: Exercise firmware upgrade guidance with simulated ADB responses.
import json
import os
from pathlib import Path
import shlex
import subprocess
import sys
import tempfile
import unittest

CLI = Path(__file__).resolve().with_name("firmware-upgrade.py")
SERIAL = "thor-test"
OTHER_SERIAL = "other-test"
SOURCE = "1.0.0.377"
TARGET = "1.0.0.492"
SOURCE_BUILD = "Thor_V1.0.0.377_20260206_165408_user"
TARGET_BUILD = "Thor_V1.0.0.492_20260312_120000_user"

ADB_STUB = """\
import json
import os
from pathlib import Path
import sys

root = Path(os.environ["FIRMWARE_TEST_ROOT"])
scenario = json.loads((root / "scenario.json").read_text())
log = root / "adb.jsonl"
previous = [json.loads(line) for line in log.read_text().splitlines()] if log.exists() else []
args = sys.argv[1:]
with log.open("a") as stream:
    print(json.dumps(args), file=stream)

if args == ["devices"]:
    print("List of devices attached")
    for serial, state in scenario["devices"].items():
        print(f"{serial}\\t{state}")
elif len(args) == 4 and args[0] == "-s" and args[2:] == ["shell", "getprop"]:
    serial = args[1]
    snapshots = scenario["snapshots"].get(serial, [])
    index = previous.count(args)
    if index >= len(snapshots):
        sys.exit(f"Unexpected getprop call for {serial}: snapshot {index}")
    for key, value in snapshots[index].items():
        print(f"[{key}]: [{value}]")
else:
    sys.exit(f"Unexpected fake ADB command: {args!r}")
"""


def properties(*, model="AYN Thor", build=SOURCE_BUILD, slot="_a", locked=False):
    return {
        "ro.product.model": model,
        "ro.build.display.id": build,
        "ro.boot.slot_suffix": slot,
        "ro.boot.vbmeta.device_state": "locked" if locked else "unlocked",
        "ro.boot.flash.locked": "1" if locked else "0",
        "ro.build.ab_update": "true",
        "sys.boot_completed": "1",
    }


def lock_state_cases():
    unknown = properties()
    del unknown["ro.boot.flash.locked"]
    del unknown["ro.boot.vbmeta.device_state"]
    conflict = {**properties(), "ro.boot.flash.locked": "1"}
    return unknown, conflict


def getprop(serial=SERIAL):
    return ["-s", serial, "shell", "getprop"]


class FirmwareUpgradeTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        self.directory = Path(temporary.name)
        self.log = self.directory / "adb.jsonl"
        stub = self.directory / "adb-stub.py"
        stub.write_text(ADB_STUB, encoding="utf-8")
        launcher = self.directory / "adb"
        launcher.write_text(
            f'#!/bin/sh\nexec {shlex.quote(sys.executable)} {shlex.quote(str(stub))} "$@"\n',
            encoding="utf-8",
        )
        launcher.chmod(0o700)

    def run_cli(self, *options, devices=None, snapshots=None, answers=""):
        if devices is None:
            devices = {SERIAL: "device"}
        if snapshots is None:
            snapshots = {SERIAL: [properties()]}
        (self.directory / "scenario.json").write_text(
            json.dumps({"devices": devices, "snapshots": snapshots}), encoding="utf-8"
        )
        self.log.unlink(missing_ok=True)
        return subprocess.run(
            [sys.executable, str(CLI), "--from", SOURCE, "--to", TARGET, *options],
            input=answers,
            capture_output=True,
            text=True,
            timeout=10,
            env={
                **os.environ,
                "PATH": str(self.directory),
                "FIRMWARE_TEST_ROOT": str(self.directory),
            },
        )

    def assert_run(self, result, *, succeeds, calls):
        output = f"stdout:\n{result.stdout}\nstderr:\n{result.stderr}"
        if succeeds:
            self.assertEqual(result.returncode, 0, output)
        else:
            self.assertNotEqual(result.returncode, 0, output)
        self.assertNotIn("Traceback (most recent call last)", output)
        actual = (
            [json.loads(line) for line in self.log.read_text().splitlines()]
            if self.log.exists()
            else []
        )
        self.assertEqual(actual, [["devices"], *calls], output)

    def test_check_success_does_not_prompt(self):
        result = self.run_cli("--check")
        self.assert_run(result, succeeds=True, calls=[getprop()])

    def test_check_reports_unknown_or_conflicting_lock_state(self):
        unknown, conflict = lock_state_cases()
        for snapshot, state_pattern in (
            (unknown, "unknown"),
            (conflict, "conflict|inconsistent"),
        ):
            with self.subTest(state_pattern=state_pattern):
                result = self.run_cli("--check", snapshots={SERIAL: [snapshot]})
                self.assert_run(result, succeeds=True, calls=[getprop()])
                self.assertRegex((result.stdout + result.stderr).lower(), state_pattern)

    def test_check_refuses_non_thor_and_wrong_source_build(self):
        cases = {
            "non-Thor model": properties(model="Other handheld"),
            "wrong source build": properties(build=TARGET_BUILD),
        }
        for reason, snapshot in cases.items():
            with self.subTest(reason=reason):
                result = self.run_cli("--check", snapshots={SERIAL: [snapshot]})
                self.assert_run(result, succeeds=False, calls=[getprop()])

    def test_check_refuses_multiple_ready_devices_without_serial(self):
        result = self.run_cli(
            "--check", devices={SERIAL: "device", OTHER_SERIAL: "device"}
        )
        self.assert_run(result, succeeds=False, calls=[])

    def test_check_reads_only_the_selected_serial(self):
        result = self.run_cli(
            "--check",
            "--serial",
            OTHER_SERIAL,
            devices={SERIAL: "device", OTHER_SERIAL: "device"},
            snapshots={OTHER_SERIAL: [properties()]},
        )
        self.assert_run(result, succeeds=True, calls=[getprop(OTHER_SERIAL)])

    def test_check_refuses_selected_unauthorized_device(self):
        result = self.run_cli(
            "--check",
            "--serial",
            OTHER_SERIAL,
            devices={SERIAL: "device", OTHER_SERIAL: "unauthorized"},
        )
        self.assert_run(result, succeeds=False, calls=[])

    def test_guided_modes_refuse_disallowed_lock_states(self):
        unknown, conflict = lock_state_cases()
        cases = (
            ("stock", "unlocked", properties()),
            ("stock", "unknown", unknown),
            ("stock", "conflict", conflict),
            ("magisk", "locked", properties(locked=True)),
            ("magisk", "unknown", unknown),
            ("magisk", "conflict", conflict),
        )
        for mode, label, snapshot in cases:
            with self.subTest(mode=mode, lock_state=label):
                result = self.run_cli(
                    "--mode",
                    mode,
                    snapshots={SERIAL: [snapshot]},
                    answers="yes\n" * 6,
                )
                self.assert_run(result, succeeds=False, calls=[getprop()])

    def test_stock_refuses_nonexact_confirmation_and_eof(self):
        snapshots = {
            SERIAL: [
                properties(locked=True),
                properties(build=TARGET_BUILD, slot="_b", locked=True),
            ]
        }
        for answers in ("YES\nyes\nyes\n", "no\nyes\nyes\n", "", "yes\n", "yes\nyes\n"):
            with self.subTest(answers=answers):
                result = self.run_cli(
                    "--mode", "stock", snapshots=snapshots, answers=answers
                )
                self.assert_run(result, succeeds=False, calls=[getprop()])

    def test_stock_verifies_target_build_and_inactive_slot(self):
        original = properties(locked=True)
        updated = properties(build=TARGET_BUILD, slot="_b", locked=True)
        for absent in (None, "ro.boot.flash.locked", "ro.boot.vbmeta.device_state"):
            with self.subTest(absent=absent):
                snapshots = {
                    SERIAL: [
                        {key: val for key, val in snapshot.items() if key != absent}
                        for snapshot in (original, updated)
                    ]
                }
                result = self.run_cli(
                    "--mode", "stock", snapshots=snapshots, answers="yes\n" * 3
                )
                self.assert_run(result, succeeds=True, calls=[getprop(), getprop()])
                self.assertIn("Press Restart now in the AYN updater", result.stdout)
                self.assertNotIn("Install to Inactive Slot", result.stdout)

    def test_stock_refuses_target_build_or_slot_mismatch(self):
        cases = {
            "wrong target build": properties(slot="_b", locked=True),
            "original slot": properties(build=TARGET_BUILD, locked=True),
            "boot incomplete": {
                **properties(build=TARGET_BUILD, slot="_b", locked=True),
                "sys.boot_completed": "0",
            },
        }
        for reason, snapshot in cases.items():
            with self.subTest(reason=reason):
                result = self.run_cli(
                    "--mode",
                    "stock",
                    snapshots={SERIAL: [properties(locked=True), snapshot]},
                    answers="yes\n" * 3,
                )
                self.assert_run(result, succeeds=False, calls=[getprop(), getprop()])

    def test_post_reboot_retry_only_reads_the_same_device(self):
        original = properties(locked=True)
        updated = properties(build=TARGET_BUILD, slot="_b", locked=True)
        booting = {**updated, "sys.boot_completed": "0"}
        result = self.run_cli(
            "--mode",
            "stock",
            snapshots={SERIAL: [original, booting, updated]},
            answers="yes\n" * 4,
        )
        self.assert_run(result, succeeds=True, calls=[getprop()] * 3)
        self.assertEqual(result.stdout.count("Press Restart now in the AYN updater"), 1)
        self.assertIn("retry verification only", result.stdout)

        result = self.run_cli(
            "--mode",
            "stock",
            snapshots={SERIAL: [original, booting, booting, booting]},
            answers="yes\n" * 10,
        )
        self.assert_run(result, succeeds=False, calls=[getprop()] * 4)
        self.assertEqual(result.stdout.count("retry verification only"), 2)

    def test_magisk_stops_if_the_updater_restarted_early(self):
        result = self.run_cli(
            "--mode",
            "magisk",
            snapshots={
                SERIAL: [properties(), properties(build=TARGET_BUILD, slot="_b")]
            },
            answers="yes\n" * 6,
        )
        self.assert_run(result, succeeds=False, calls=[getprop()] * 2)
        self.assertNotIn("Install to Inactive Slot", result.stdout)
        self.assertNotIn("Press Restart now in the AYN updater", result.stdout)

    def test_magisk_verifies_target_and_requires_final_app_confirmation(self):
        original = properties()
        updated = properties(build=TARGET_BUILD, slot="_b")
        for confirmations in range(7):
            with self.subTest(confirmations=confirmations):
                result = self.run_cli(
                    "--mode",
                    "magisk",
                    snapshots={SERIAL: [original, original, updated]},
                    answers="yes\n" * confirmations,
                )
                reads = 1 + (confirmations >= 3) + (confirmations >= 5)
                self.assert_run(
                    result, succeeds=confirmations == 6, calls=[getprop()] * reads
                )
                if confirmations == 6:
                    checkpoints = (
                        "Back up user data",
                        "Uninstall → Restore Images",
                        "install the official OTA",
                        "Install to Inactive Slot (After OTA)",
                        "Press Restart now in the AYN updater",
                        "confirm Magisk itself shows as installed after restart",
                    )
                    positions = [result.stdout.index(step) for step in checkpoints]
                    self.assertEqual(positions, sorted(positions))


if __name__ == "__main__":
    unittest.main()
