#!/usr/bin/env python3
"""Verify localization parity, repository hygiene, and DevOps config integrity in karchiver-tools."""

from __future__ import annotations

import json
import py_compile
import re
import subprocess
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

REPO_ROOT = Path(__file__).resolve().parent.parent
REQUIRED_LOCALES = ("values", "values-ru", "values-zh")
FORMAT_SPEC_RE = re.compile(r"%(?:\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?[a-zA-Z%]")

FORBIDDEN_PATTERNS: list[tuple[str, re.Pattern[str]]] = [
    ("Linux home path", re.compile(r"/" + r"home/[A-Za-z0-9._-]+")),
    ("macOS home path", re.compile(r"/" + r"Users/[A-Za-z0-9._-]+")),
    ("Windows home path", re.compile(r"[A-Za-z]:\\" + r"Users\\[A-Za-z0-9._-]+")),
    ("Private LAN IP (10.x.x.x)", re.compile(r"\b10" + r"\.(?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)\.(?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)\.(?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)\b")),
    ("Private LAN IP (172.16-31.x.x)", re.compile(r"\b172" + r"\.(?:1[6-9]|2\d|3[01])\.(?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)\.(?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)\b")),
    ("Private LAN IP (192.168.x.x)", re.compile(r"\b192" + r"\.168\.(?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)\.(?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)\b")),
    ("CGNAT/overlay IP (100.64-127.x.x)", re.compile(r"\b100" + r"\.(?:6[4-9]|[7-9]\d|1[01]\d|12[0-7])\.(?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)\.(?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)\b")),
]

SKIP_DIRS = {".git", ".gradle", ".kotlin", "build", "__pycache__"}
BINARY_SUFFIXES = {".png", ".webp", ".jpg", ".jpeg", ".ico", ".ttf", ".otf", ".jar", ".apk", ".aar", ".so"}


def iter_tool_res_dirs() -> list[Path]:
    return sorted(p for p in REPO_ROOT.glob("*/src/main/res") if p.is_dir())


def parse_strings(xml_path: Path, skip_untranslatable: bool = False) -> dict[str, str]:
    root = ET.parse(xml_path).getroot()
    out: dict[str, str] = {}
    for elem in root.findall("string"):
        if skip_untranslatable and elem.attrib.get("translatable", "").lower() == "false":
            continue
        name = elem.attrib["name"]
        if name in out:
            raise AssertionError(f"Duplicate string key {name!r} in {xml_path}")
        out[name] = "".join(elem.itertext())
    return out


def iter_repo_text_files() -> list[Path]:
    files: set[Path] = set()
    try:
        out = subprocess.check_output(
            ["git", "-C", str(REPO_ROOT), "ls-files"],
            text=True,
            stderr=subprocess.DEVNULL,
        )
        for line in out.splitlines():
            p = REPO_ROOT / line
            if p.is_file():
                files.add(p)
    except (OSError, subprocess.SubprocessError):
        pass
    for p in REPO_ROOT.rglob("*"):
        if p.is_file() and not any(part in SKIP_DIRS for part in p.relative_to(REPO_ROOT).parts):
            files.add(p)
    return sorted(f for f in files if f.suffix.lower() not in BINARY_SUFFIXES)


class TestToolsHygiene(unittest.TestCase):
    def test_tool_modules_localization_parity(self) -> None:
        res_dirs = iter_tool_res_dirs()
        self.assertTrue(res_dirs, "Expected at least one Android tool module with src/main/res")
        for res_dir in res_dirs:
            default_xml = res_dir / "values" / "strings.xml"
            self.assertTrue(default_xml.is_file(), f"Missing {default_xml}")
            base = parse_strings(default_xml, skip_untranslatable=True)
            self.assertTrue(base, f"Empty strings.xml in {res_dir}")
            for locale in REQUIRED_LOCALES[1:]:
                loc_xml = res_dir / locale / "strings.xml"
                self.assertTrue(loc_xml.is_file(), f"Missing localized {loc_xml}")
                localized = parse_strings(loc_xml)
                self.assertEqual(
                    set(base.keys()),
                    set(localized.keys()),
                    f"Locale key mismatch in {loc_xml}",
                )
                for key, val in base.items():
                    base_specs = [m for m in FORMAT_SPEC_RE.findall(val) if m != "%%"]
                    loc_specs = [m for m in FORMAT_SPEC_RE.findall(localized[key]) if m != "%%"]
                    self.assertEqual(
                        sorted(base_specs),
                        sorted(loc_specs),
                        f"Format specifier mismatch for {key!r} in {loc_xml}",
                    )

    def test_no_internet_permission_in_tool_manifests(self) -> None:
        for manifest in REPO_ROOT.glob("*/src/main/AndroidManifest.xml"):
            text = manifest.read_text(encoding="utf-8")
            self.assertNotIn("android.permission.INTERNET", text, f"Tool manifest must stay offline: {manifest}")

    def test_no_personal_paths_or_lan_ips(self) -> None:
        hits: list[str] = []
        for path in iter_repo_text_files():
            if path.resolve() == Path(__file__).resolve():
                continue
            try:
                content = path.read_text(encoding="utf-8", errors="ignore")
            except OSError:
                continue
            for label, rx in FORBIDDEN_PATTERNS:
                for m in rx.finditer(content):
                    hits.append(f"{path.relative_to(REPO_ROOT)}: {label} -> {m.group(0)}")
        self.assertEqual(hits, [], f"Forbidden personal paths or IPs found:\n" + "\n".join(hits))

    def test_governance_and_scripts_valid(self) -> None:
        labels_path = REPO_ROOT / ".github" / "governance" / "labels.json"
        self.assertTrue(labels_path.is_file(), "Missing .github/governance/labels.json")
        data = json.loads(labels_path.read_text(encoding="utf-8"))
        self.assertEqual(data.get("repository"), "sysrv64/karchiver-tools")
        labels = data.get("labels", [])
        self.assertGreaterEqual(len(labels), 10)
        names = [item["name"] for item in labels]
        self.assertEqual(len(names), len(set(names)), "Duplicate labels in labels.json")
        for forbidden in ("bug", "enhancement", "documentation", "question"):
            self.assertNotIn(forbidden, names)
        for script in (REPO_ROOT / ".github" / "scripts").glob("*.py"):
            py_compile.compile(str(script), doraise=True)


if __name__ == "__main__":
    unittest.main()
