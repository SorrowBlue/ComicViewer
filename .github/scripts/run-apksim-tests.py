#!/usr/bin/env python3
"""Run Android instrumentation tests on Android CLI apksim and emit JUnit XML."""

from __future__ import annotations

import argparse
from collections import defaultdict
from dataclasses import dataclass
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import time
import xml.etree.ElementTree as ET


STATUS_START = 1
STATUS_OK = 0
STATUS_FAILURE = -2
STATUS_SKIPPED = -3
STATUS_ASSUMPTION_FAILURE = -4

APKSIM_RUN_ROOT = Path.home() / ".apksim" / "run"


@dataclass
class TestResult:
    """Represents a single instrumentation test case result."""

    classname: str
    name: str
    status: str  # PASS, FAIL, ERROR, SKIP
    elapsed_sec: float
    message: str = ""
    details: str = ""


def resolve_android_bin() -> str:
    """Resolve the Android CLI executable path."""
    env_bin = os.environ.get("ANDROID_BIN")
    if env_bin:
        return env_bin
    which_bin = shutil.which("android")
    if which_bin:
        return which_bin
    return str(Path.home() / ".local" / "bin" / "android")


def build_env() -> dict[str, str]:
    """Create environment variables with ANDROID_CLI_APKSIM enabled."""
    env = os.environ.copy()
    env["ANDROID_CLI_APKSIM"] = "1"
    return env


def run_apksim(
    android_bin: str,
    args: list[str],
    env: dict[str, str],
) -> subprocess.CompletedProcess[str]:
    """Invoke `android apksim -- ...` with the given arguments."""
    cmd = [android_bin, "apksim", "--", *args]
    return subprocess.run(cmd, env=env, capture_output=True, text=True, check=False)


def write_log(log_dir: Path | None, filename: str, content: str) -> None:
    """Write a raw log file when --log-dir is configured."""
    if log_dir is None:
        return
    log_dir.mkdir(parents=True, exist_ok=True)
    (log_dir / filename).write_text(content, encoding="utf-8", errors="replace")


def clear_dir_contents(path: Path) -> None:
    """Remove directory contents without traversing or deleting symlink roots."""
    if not path.exists() or path.is_symlink():
        return
    for item in path.iterdir():
        if item.is_symlink() or item.is_file():
            item.unlink(missing_ok=True)
        elif item.is_dir():
            shutil.rmtree(item, ignore_errors=True)


def clear_app_data(instance: str, package: str) -> None:
    """Wipe package runtime data inside an apksim instance while keeping the APK installed."""
    run_dir = APKSIM_RUN_ROOT / instance
    targets = [
        run_dir / "data" / "data" / package,
        run_dir / "data" / "user" / "0" / package,
        run_dir / "data" / "user_de" / "0" / package,
        run_dir / "sdcard" / "Android" / "data" / package,
        run_dir / "sdcard" / "Android" / "media" / package,
        run_dir / "data" / "system" / "job",
        run_dir / "data" / "system" / "keystore",
        run_dir / "cache",
    ]
    for target in targets:
        clear_dir_contents(target)


def prepare_instance(
    android_bin: str,
    instance: str,
    apk_path: Path,
    env: dict[str, str],
    log_dir: Path | None,
) -> None:
    """Reset any existing instance state and install the target test APK."""
    if not apk_path.is_file():
        raise FileNotFoundError(f"APK not found: {apk_path}")

    instance_dir = APKSIM_RUN_ROOT / instance
    if instance_dir.exists():
        reset_proc = run_apksim(android_bin, ["reset", instance], env)
        write_log(log_dir, "reset.log", reset_proc.stdout + "\n" + reset_proc.stderr)
        if reset_proc.returncode != 0:
            raise RuntimeError(
                f"Failed to reset instance '{instance}' (rc={reset_proc.returncode}): "
                f"{reset_proc.stderr or reset_proc.stdout}",
            )

    install_proc = run_apksim(
        android_bin,
        ["install", "--instance", instance, str(apk_path)],
        env,
    )
    write_log(log_dir, "install.log", install_proc.stdout + "\n" + install_proc.stderr)
    if install_proc.returncode != 0:
        raise RuntimeError(
            f"Failed to install APK '{apk_path}' (rc={install_proc.returncode}): "
            f"{install_proc.stderr or install_proc.stdout}",
        )


def parse_status_blocks(output: str) -> tuple[list[dict[str, str | int]], int | None]:
    """Parse `am instrument -r` output into status blocks and the final INSTRUMENTATION_CODE."""
    blocks: list[dict[str, str | int]] = []
    current: dict[str, str | int] = {}
    active_multiline_key: str | None = None
    instrumentation_code: int | None = None

    for line in output.splitlines():
        if line.startswith("INSTRUMENTATION_STATUS: "):
            kv = line[len("INSTRUMENTATION_STATUS: ") :]
            if "=" in kv:
                key, value = kv.split("=", 1)
                key = key.strip()
                current[key] = value
                active_multiline_key = key
            continue

        if line.startswith("INSTRUMENTATION_STATUS_CODE:"):
            active_multiline_key = None
            raw_code = line.split(":", 1)[1].strip()
            try:
                current["_code"] = int(raw_code)
            except ValueError:
                current["_code"] = -999
            blocks.append(current)
            current = {}
            continue

        if line.startswith("INSTRUMENTATION_CODE:"):
            active_multiline_key = None
            raw_code = line.split(":", 1)[1].strip()
            try:
                instrumentation_code = int(raw_code)
            except ValueError:
                instrumentation_code = None
            continue

        if line.startswith("INSTRUMENTATION_"):
            active_multiline_key = None
            continue

        if active_multiline_key is not None and active_multiline_key in current:
            current[active_multiline_key] = f"{current[active_multiline_key]}\n{line}"

    return blocks, instrumentation_code


def status_from_code(code: int) -> str:
    """Map Android instrumentation status code to a normalized test state."""
    if code == STATUS_OK:
        return "PASS"
    if code in (STATUS_SKIPPED, STATUS_ASSUMPTION_FAILURE):
        return "SKIP"
    if code == STATUS_FAILURE:
        return "FAIL"
    return "ERROR"


def first_line(text: str, fallback: str) -> str:
    """Extract a concise single-line message for JUnit failure/error attributes."""
    for line in text.splitlines():
        stripped = line.strip()
        if stripped:
            return stripped[:300]
    return fallback


def discover_tests(
    android_bin: str,
    instance: str,
    component: str,
    env: dict[str, str],
    log_dir: Path | None,
) -> list[tuple[str, str]]:
    """Discover all (class, method) pairs using `-e log true`."""
    proc = run_apksim(
        android_bin,
        [
            "am",
            "--instance",
            instance,
            "instrument",
            "-w",
            "-r",
            "-e",
            "log",
            "true",
            "--timeout",
            "60",
            component,
        ],
        env,
    )
    combined = proc.stdout + "\n" + proc.stderr
    write_log(log_dir, "discover.log", combined)

    blocks, _ = parse_status_blocks(combined)
    tests: list[tuple[str, str]] = []
    seen: set[tuple[str, str]] = set()
    for block in blocks:
        cls = str(block.get("class", "")).strip()
        test = str(block.get("test", "")).strip()
        if cls and test:
            pair = (cls, test)
            if pair not in seen:
                seen.add(pair)
                tests.append(pair)

    if not tests:
        raise RuntimeError(
            f"No tests discovered from {component} (rc={proc.returncode}).\n{combined[-2000:]}",
        )
    return tests


def run_isolated_tests(
    android_bin: str,
    instance: str,
    package: str,
    component: str,
    timeout: int,
    env: dict[str, str],
    log_dir: Path | None,
) -> list[TestResult]:
    """Run each test method in its own instrumentation invocation with clean package data."""
    tests = discover_tests(android_bin, instance, component, env, log_dir)
    print(f"Discovered {len(tests)} tests in {component} (isolated mode):", flush=True)
    for idx, (cls, method) in enumerate(tests, 1):
        print(f"  {idx}. {cls}#{method}", flush=True)

    results: list[TestResult] = []
    for idx, (cls, method) in enumerate(tests, 1):
        clear_app_data(instance, package)
        target = f"{cls}#{method}"
        t0 = time.monotonic()
        proc = run_apksim(
            android_bin,
            [
                "am",
                "--instance",
                instance,
                "instrument",
                "-w",
                "-r",
                "-e",
                "class",
                target,
                "--timeout",
                str(timeout),
                component,
            ],
            env,
        )
        elapsed = time.monotonic() - t0
        combined = proc.stdout + "\n" + proc.stderr
        safe_name = re.sub(r"[^A-Za-z0-9_.-]+", "_", f"{idx:03d}_{cls}_{method}")
        write_log(log_dir, f"{safe_name}.log", combined)

        blocks, inst_code = parse_status_blocks(combined)
        final_blocks = [
            b
            for b in blocks
            if str(b.get("class", "")).strip() == cls
            and str(b.get("test", "")).strip() == method
            and int(b.get("_code", -999)) != STATUS_START
        ]

        if final_blocks:
            last_block = final_blocks[-1]
            code = int(last_block.get("_code", -999))
            status = status_from_code(code)
            stack = str(last_block.get("stack", "")).strip()
            msg = first_line(stack, f"Instrumentation status code {code}") if status != "PASS" else ""
            result = TestResult(
                classname=cls,
                name=method,
                status=status,
                elapsed_sec=elapsed,
                message=msg,
                details=stack,
            )
        else:
            tail = "\n".join(combined.splitlines()[-40:])
            result = TestResult(
                classname=cls,
                name=method,
                status="ERROR",
                elapsed_sec=elapsed,
                message=f"Instrumentation aborted (rc={proc.returncode}, code={inst_code})",
                details=tail,
            )

        if result.status == "PASS" and (proc.returncode != 0 or inst_code is None):
            result = TestResult(
                classname=cls,
                name=method,
                status="ERROR",
                elapsed_sec=elapsed,
                message=f"Unexpected exit (rc={proc.returncode}, code={inst_code})",
                details="\n".join(combined.splitlines()[-40:]),
            )

        results.append(result)
        print(
            f"[{idx}/{len(tests)}] {result.status} ({elapsed:.2f}s, rc={proc.returncode}) {target}",
            flush=True,
        )
        if result.status not in ("PASS", "SKIP"):
            print(result.details or result.message, flush=True)

    return results


def run_batch_tests(
    android_bin: str,
    instance: str,
    component: str,
    suite_name: str,
    timeout: int,
    env: dict[str, str],
    log_dir: Path | None,
) -> list[TestResult]:
    """Run all tests in a single instrumentation invocation."""
    t0 = time.monotonic()
    proc = run_apksim(
        android_bin,
        [
            "am",
            "--instance",
            instance,
            "instrument",
            "-w",
            "-r",
            "--timeout",
            str(timeout),
            component,
        ],
        env,
    )
    elapsed = time.monotonic() - t0
    combined = proc.stdout + "\n" + proc.stderr
    write_log(log_dir, "instrument.log", combined)

    blocks, inst_code = parse_status_blocks(combined)
    ordered_keys: list[tuple[str, str]] = []
    states: dict[tuple[str, str], tuple[str, str]] = {}

    for block in blocks:
        cls = str(block.get("class", "")).strip()
        test = str(block.get("test", "")).strip()
        code = int(block.get("_code", -999))
        if not cls or not test:
            continue
        key = (cls, test)
        if key not in states:
            ordered_keys.append(key)
        if code == STATUS_START:
            states.setdefault(key, ("STARTED", ""))
        else:
            status = status_from_code(code)
            stack = str(block.get("stack", "")).strip()
            states[key] = (status, stack)

    if not ordered_keys or inst_code is None:
        tail = "\n".join(combined.splitlines()[-40:])
        return [
            TestResult(
                classname=suite_name,
                name="testRunFailed",
                status="ERROR",
                elapsed_sec=elapsed,
                message=f"Instrumentation run failed (rc={proc.returncode}, code={inst_code})",
                details=tail,
            ),
        ]

    per_test_sec = elapsed / len(ordered_keys)
    results: list[TestResult] = []
    for cls, test in ordered_keys:
        raw_status, stack = states[(cls, test)]
        if raw_status == "STARTED":
            results.append(
                TestResult(
                    classname=cls,
                    name=test,
                    status="ERROR",
                    elapsed_sec=per_test_sec,
                    message="Test started but never reported completion",
                    details="\n".join(combined.splitlines()[-40:]),
                ),
            )
        else:
            msg = first_line(stack, f"Test failed ({raw_status})") if raw_status != "PASS" else ""
            results.append(
                TestResult(
                    classname=cls,
                    name=test,
                    status=raw_status,
                    elapsed_sec=per_test_sec,
                    message=msg,
                    details=stack,
                ),
            )
            print(f"[{raw_status}] {cls}#{test}", flush=True)
            if raw_status not in ("PASS", "SKIP") and stack:
                print(stack, flush=True)

    return results


def write_junit_xml(
    output_path: Path,
    suite_name: str,
    results: list[TestResult],
) -> None:
    """Serialize test results into JUnit XML compatible with dorny/test-reporter."""
    output_path.parent.mkdir(parents=True, exist_ok=True)
    grouped: dict[str, list[TestResult]] = defaultdict(list)
    for res in results:
        grouped[res.classname].append(res)

    root = ET.Element(
        "testsuites",
        {
            "name": suite_name,
            "tests": str(len(results)),
            "failures": str(sum(1 for r in results if r.status == "FAIL")),
            "errors": str(sum(1 for r in results if r.status == "ERROR")),
            "skipped": str(sum(1 for r in results if r.status == "SKIP")),
            "time": f"{sum(r.elapsed_sec for r in results):.3f}",
        },
    )

    for cls, items in grouped.items():
        suite_el = ET.SubElement(
            root,
            "testsuite",
            {
                "name": cls,
                "tests": str(len(items)),
                "failures": str(sum(1 for r in items if r.status == "FAIL")),
                "errors": str(sum(1 for r in items if r.status == "ERROR")),
                "skipped": str(sum(1 for r in items if r.status == "SKIP")),
                "time": f"{sum(r.elapsed_sec for r in items):.3f}",
            },
        )
        for item in items:
            case_el = ET.SubElement(
                suite_el,
                "testcase",
                {
                    "classname": item.classname,
                    "name": item.name,
                    "time": f"{item.elapsed_sec:.3f}",
                },
            )
            if item.status == "FAIL":
                fail_el = ET.SubElement(case_el, "failure", {"message": item.message})
                fail_el.text = item.details or item.message
            elif item.status == "ERROR":
                err_el = ET.SubElement(case_el, "error", {"message": item.message})
                err_el.text = item.details or item.message
            elif item.status == "SKIP":
                ET.SubElement(case_el, "skipped")

    tree = ET.ElementTree(root)
    ET.indent(tree, space="  ")
    tree.write(output_path, encoding="utf-8", xml_declaration=True)


def parse_args() -> argparse.Namespace:
    """Parse command-line arguments."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", required=True, type=Path, help="Path to androidTest APK")
    parser.add_argument("--package", required=True, help="Instrumentation test package name")
    parser.add_argument("--runner", required=True, help="Instrumentation runner class name")
    parser.add_argument("--instance", required=True, help="apksim instance name")
    parser.add_argument("--junit-xml", required=True, type=Path, help="Output JUnit XML path")
    parser.add_argument("--log-dir", type=Path, default=None, help="Directory for raw logs")
    parser.add_argument(
        "--isolate",
        action="store_true",
        help="Run each test method separately and clear app data before each run",
    )
    parser.add_argument(
        "--timeout",
        type=int,
        default=120,
        help="Per-invocation am instrument timeout in seconds",
    )
    parser.add_argument(
        "--suite-name",
        default=None,
        help="Display name for JUnit root testsuites element",
    )
    return parser.parse_args()


def main() -> int:
    """Entry point."""
    args = parse_args()
    android_bin = resolve_android_bin()
    env = build_env()
    suite_name = args.suite_name or args.package
    component = f"{args.package}/{args.runner}"

    t0 = time.monotonic()
    try:
        prepare_instance(android_bin, args.instance, args.apk, env, args.log_dir)
        if args.isolate:
            results = run_isolated_tests(
                android_bin=android_bin,
                instance=args.instance,
                package=args.package,
                component=component,
                timeout=args.timeout,
                env=env,
                log_dir=args.log_dir,
            )
        else:
            results = run_batch_tests(
                android_bin=android_bin,
                instance=args.instance,
                component=component,
                suite_name=suite_name,
                timeout=args.timeout,
                env=env,
                log_dir=args.log_dir,
            )
    except Exception as exc:
        elapsed = time.monotonic() - t0
        results = [
            TestResult(
                classname=suite_name,
                name="testRunSetupFailed",
                status="ERROR",
                elapsed_sec=elapsed,
                message=str(exc),
                details=str(exc),
            ),
        ]
        print(f"ERROR: {exc}", file=sys.stderr)

    write_junit_xml(args.junit_xml, suite_name, results)

    passed = sum(1 for r in results if r.status == "PASS")
    skipped = sum(1 for r in results if r.status == "SKIP")
    failed = sum(1 for r in results if r.status in ("FAIL", "ERROR"))
    total_sec = time.monotonic() - t0
    print(
        f"SUMMARY ({suite_name}): {passed} passed, {skipped} skipped, {failed} failed "
        f"(total {len(results)}) in {total_sec:.2f}s",
        flush=True,
    )
    return 0 if (failed == 0 and len(results) > 0) else 1


if __name__ == "__main__":
    sys.exit(main())
