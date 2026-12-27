#!/usr/bin/env python3
"""Curate, filter, adapt, and verify OpenMinis/MinisSkills + AwesomeMinis for MonoCodes.

Filters out iOS/macOS-only and non-South-Africa region-locked skills/cases,
adds plain-English titles/summaries and Android + South Africa (en-ZA) adaptation
notes, strips bulky/unneeded files, checks for leaked secrets, and generates:
  - app/src/main/assets/minis/catalog.json
  - app/src/main/assets/minis/skills/<slug>/SKILL.md (+ safe scripts/ & references/)
  - app/src/main/assets/minis/cases/<category>/<slug>.md
  - app/src/main/assets/minis/manifest_report.json

Usage:
  python3 scripts/curate_minis.py --minis-skills <dir> --awesome-minis <dir>
  python3 scripts/curate_minis.py --verify
"""

from __future__ import annotations

import argparse
import json
import re
import shutil
import subprocess
import sys
from pathlib import Path
from typing import Dict, List, Optional, Tuple

REPO_ROOT = Path(__file__).resolve().parent.parent
OUT_ROOT = REPO_ROOT / "app" / "src" / "main" / "assets" / "minis"
MAX_SINGLE_FILE_BYTES = 120_000
MAX_TOTAL_BYTES = 4_500_000

EXCLUDED_SKILLS: Dict[str, str] = {
    "apple-reminders": "iOS/macOS-only (Apple Reminders)",
    "asc-cli": "iOS/macOS-only (App Store Connect CLI)",
    "appstoreprice-hub": "iOS-only (Apple App Store pricing)",
    "coredevice-toolkit": "iOS-only (Apple CoreDevice tunnel)",
    "ios-dev": "iOS-only (builds iOS/Swift apps)",
    "shortcut-share-file": "iOS-only (iCloud + Apple Shortcuts)",
    "shortcuts-builder": "iOS-only (Apple Shortcuts XML builder)",
    "codex-on-ish": "iOS-only (iSH Alpine sandbox on iOS)",
    "health-sleep-analysis": "iOS-only (Apple HealthKit export required)",
    "bilibili-hub": "Region-locked service (China: Bilibili)",
    "doubao-tts": "Region-locked service (China: Volcengine Doubao TTS)",
    "douyin-downloader": "Region-locked service (China: Douyin)",
    "fucai3d-latest": "Region-locked service (China Welfare Lottery 3D)",
    "maimai-hub": "Region-locked service (China: Maimai)",
    "quark-hub": "Region-locked service (China: Quark Cloud Drive)",
    "weibo-hub": "Region-locked service (China: Weibo)",
    "xianyu-hub": "Region-locked service (China: Xianyu/Goofish)",
    "xiaohongshu-hub": "Region-locked service (China: Xiaohongshu/RED)",
    "korea-stock": "Region-locked market (South Korea KOSPI/KOSDAQ)",
    "us-stock": "Region-locked market (US-only equities, excluded by ZA filter)",
    "stock-fund-flow": "Region-locked market (China A-share East Money)",
    "stock-price": "Region-locked market (China A-shares & HK stocks)",
    "clash-controller": "Region-specific proxy tool (Clash/mihomo)",
    "todoocard": "China-specific e-ink hardware (TodooCard/NEWSTONE)",
    "openstreetmap-marker": "China-specific map coordinates (Amap/Gaode GCJ-02)",
}

EXCLUDED_CASES: Dict[str, str] = {
    "creative/mapkit-vacation-photo-map.md": "iOS-only (Apple MapKit + Apple Photos)",
    "developer/scriptable-widget-builder.md": "iOS-only (iOS Scriptable app)",
    "health/apple-watch-heart-health.md": "iOS-only (Apple Watch + HealthKit)",
    "health/photos-healthkit-vacation-detective.md": "iOS-only (Apple Photos + HealthKit)",
    "productivity/clash-config-edit.md": "Region-specific proxy tool (Clash YAML)",
    "productivity/daily-briefing-wechat-push.md": "Region-locked service (WeChat)",
    "productivity/shortcuts-scheduled-task.md": "iOS-only (Apple Shortcuts automation)",
    "productivity/webpage-to-apple-notes.md": "iOS-only (Apple Notes)",
    "productivity/wechat-push-via-openilink.md": "Region-locked service (WeChat/OpenILink)",
    "productivity/weread-skill-reading-companion.md": "Region-locked service (WeRead)",
    "productivity/taobao-store-management.md": "Region-locked service (Taobao)",
    "research/hk-news-html-digest.md": "Region-locked news (Hong Kong local)",
    "research/nlp-article-pos-tagging.md": "iOS-only (Apple NaturalLanguage framework)",
}

# Friendly English titles/summaries & category mapping for surviving skills
SKILL_META: Dict[str, Tuple[str, str, str, str]] = {
    # slug: (title, summary, category, compat_badge)
    "android-dev": (
        "Android Dev & APK Builder",
        "Check, build, sign, and verify Android apps right from Termux/Linux on your phone.",
        "Android",
        "TERMUX_SCRIPT",
    ),
    "android-ui-automation": (
        "Android UI Automation",
        "Automate Android apps using the Accessibility tree and deep links without needing root.",
        "Android",
        "ANDROID_READY",
    ),
    "android-vdisplay": (
        "Android Virtual Display",
        "Run a second virtual screen on Android via local wireless ADB for background tasks.",
        "Android",
        "TERMUX_SCRIPT",
    ),
    "cloudflare-dns": (
        "Cloudflare DNS Manager",
        "List, add, update, and remove Cloudflare DNS records from the command line.",
        "Dev",
        "NEEDS_KEY",
    ),
    "codex-image": (
        "AI Image Generator (Codex)",
        "Generate and edit images using your ChatGPT/Codex account session.",
        "Creative",
        "NEEDS_KEY",
    ),
    "contact-vcard-extractor": (
        "Contact Card Extractor",
        "Pull names, phone numbers, and emails from text/screenshots into a clean .vcf contact card.",
        "Productivity",
        "TERMUX_SCRIPT",
    ),
    "deepseek-usage": (
        "DeepSeek Usage Checker",
        "Check DeepSeek API balance, monthly spend, token breakdown, and cache hit rate.",
        "Dev",
        "NEEDS_KEY",
    ),
    "disk-scan": (
        "Storage Space Analyzer",
        "Find which folders and files are eating the most storage space, largest first.",
        "Productivity",
        "TERMUX_SCRIPT",
    ),
    "evidence-chain-builder": (
        "Claim & Evidence Checker",
        "Score any claim against supporting and contradicting evidence with clear reasoning.",
        "Research",
        "TERMUX_SCRIPT",
    ),
    "exa-search": (
        "Exa Web Search",
        "Search the web and read clean Markdown articles using Exa (needs Exa API/MCP).",
        "Research",
        "NEEDS_KEY",
    ),
    "free-tts": (
        "Free Text-to-Speech (MP3)",
        "Turn any article or note into a spoken MP3 audio file using edge-tts (no API key needed).",
        "Creative",
        "ANDROID_READY",
    ),
    "generative-ui-minis": (
        "Single-File HTML App Builder",
        "Turn a plain-English idea into a standalone interactive HTML page you can open offline.",
        "Creative",
        "ANDROID_READY",
    ),
    "github-sync-helper": (
        "GitHub Sync Helper",
        "Automate GitHub issues, releases, labels, and repo sync tasks from the shell.",
        "Dev",
        "NEEDS_KEY",
    ),
    "health-training-checkin": (
        "Gym Workout Planner",
        "Plan strength sessions from past logs, build a quick check-in form, and track progress.",
        "Productivity",
        "ANDROID_READY",
    ),
    "hyperframes": (
        "HTML Video Compositions",
        "Design animated title cards, overlays, captions, and web video layouts in HTML.",
        "Creative",
        "ANDROID_READY",
    ),
    "hyperframes-cli": (
        "HyperFrames CLI Helper",
        "Init, lint, preview, and render HyperFrames HTML videos from a Linux/Termux shell.",
        "Creative",
        "TERMUX_SCRIPT",
    ),
    "memos-api": (
        "Memos Quick-Notes API",
        "Read and write notes to a self-hosted Memos server using bearer token auth.",
        "Productivity",
        "NEEDS_KEY",
    ),
    "nano-banana": (
        "Gemini Image Studio",
        "Generate and edit images with Google's Nano Banana / Gemini image generation API.",
        "Creative",
        "NEEDS_KEY",
    ),
    "notion-hub": (
        "Notion Notes Connector",
        "Search, read, and create Notion pages from Markdown using your Notion integration key.",
        "Productivity",
        "NEEDS_KEY",
    ),
    "pdf-converter": (
        "Document to PDF Converter",
        "Convert Markdown, HTML, notes, or images into clean PDFs via Pandoc/Typst.",
        "Productivity",
        "TERMUX_SCRIPT",
    ),
    "production-agent-public": (
        "Production Agent Pattern",
        "Reference playbook for building reliable, deployable ReAct AI agent workflows.",
        "Dev",
        "ANDROID_READY",
    ),
    "qbt-hub": (
        "qBittorrent Remote Control",
        "Add magnet links, check download speeds, and manage your qBittorrent WebUI.",
        "Creative",
        "NEEDS_KEY",
    ),
    "reverse-dcf": (
        "Reverse DCF Stock Calculator",
        "Back-solve what growth rate a share price implies (works with JSE/ZAR or global firms).",
        "Finance (ZA)",
        "ZA_ADAPTED",
    ),
    "self-improving-agent": (
        "Self-Improving Error Logger",
        "Log mistakes, fixes, and lessons learned so future runs avoid repeating the same errors.",
        "Dev",
        "ANDROID_READY",
    ),
    "spotify-hub": (
        "Spotify Playback Control",
        "Search tracks, play/pause, skip, shuffle, and adjust Spotify volume via API.",
        "Creative",
        "NEEDS_KEY",
    ),
    "synology-nas": (
        "Synology NAS Manager",
        "Monitor disk health, backups, and settings on a Synology NAS (DSM 7) from CLI.",
        "Dev",
        "NEEDS_KEY",
    ),
    "tavily-search": (
        "Tavily Web Search",
        "Run fast AI-friendly web searches using your Tavily API key.",
        "Research",
        "NEEDS_KEY",
    ),
    "tg-hub": (
        "Telegram Local Sync",
        "Read and search Telegram messages locally using Telethon + SQLite.",
        "Productivity",
        "NEEDS_KEY",
    ),
    "twitter-downloader": (
        "X / Twitter Downloader",
        "Save post text, images, GIFs, and videos from X/Twitter links into clean Markdown.",
        "Creative",
        "TERMUX_SCRIPT",
    ),
    "twitter-x-hub": (
        "X / Twitter Timeline Reader",
        "Read bookmarks, posts, and replies from X/Twitter with zero third-party Python packages.",
        "Research",
        "NEEDS_KEY",
    ),
    "web-content-extractor": (
        "Web Article Reader",
        "Strip ads and clutter from any webpage URL to extract clean, readable article text.",
        "Research",
        "ANDROID_READY",
    ),
    "web-search": (
        "Multi-Engine Web Search",
        "Run general web searches with global search engines and pick the best source chain.",
        "Research",
        "TERMUX_SCRIPT",
    ),
    "whenpeak": (
        "Focus & Energy Schedule",
        "Predict peak focus hours from sleep patterns and build a practical daily plan.",
        "Productivity",
        "NEEDS_KEY",
    ),
    "youtube-downloader": (
        "YouTube Video & Audio Saver",
        "Download YouTube videos or extract audio offline with yt-dlp and ffmpeg in Termux.",
        "Creative",
        "TERMUX_SCRIPT",
    ),
    "ytmusic-hub": (
        "YouTube Music Playlists",
        "Browse likes, build smart playlists, and manage YouTube Music with Python.",
        "Creative",
        "NEEDS_KEY",
    ),
}

# Android + South Africa adaptation headers prepended cleanly where helpful
CASE_ADAPTATIONS: Dict[str, Tuple[str, str]] = {
    "finance/receipt-expense-logging.md": (
        "ZA_ADAPTED",
        "> **South Africa & Android Note:** Use **ZAR (`R`)** and **15% VAT** when categorizing receipts. Store your monthly log as a plain Markdown table inside MonoCodes' **Notes** tab or your workspace folder.",
    ),
    "finance/stock-technical-analysis.md": (
        "ZA_ADAPTED",
        "> **South Africa Adaptation:** Swap example tickers for **JSE equities** using Yahoo Finance `.JO` symbols (for example `NPN.JO`, `FSR.JO`, `SBK.JO`, `SOL.JO`) and display prices in **ZAR (`R`) / ZAc**.",
    ),
    "research/city-commercial-market-research.md": (
        "ZA_ADAPTED",
        "> **South Africa Adaptation:** Target South African cities (Cape Town, Johannesburg, Pretoria, Durban) and report rents, salaries, and budgets in **ZAR (`R`)**. Use public sources (Stats SA, municipal portals, OpenStreetMap).",
    ),
    "productivity/location-weather-forecast.md": (
        "ZA_ADAPTED",
        "> **Android & South Africa Note:** Use **Open-Meteo** (free, no key) with `timezone=Africa/Johannesburg`, Celsius (`°C`), or South African Weather Service advisories instead of iOS Shortcuts location hooks.",
    ),
    "creative/edge-tts-local-voice.md": (
        "ANDROID_READY",
        "> **Android / Termux Adaptation:** Ignore the iPhone wording—install `pip install edge-tts` in Termux on Android (`en-ZA-LeahNeural` and `en-ZA-LukeNeural` voices are available!). Note: `edge-tts` calls Microsoft's free online speech endpoint.",
    ),
    "productivity/obsidian-notes-mount.md": (
        "ANDROID_READY",
        "> **MonoCodes Tip:** You don't need Obsidian or iCloud! Open your notes folder directly in MonoCodes with **Open External Directory**, or write straight in the built-in **Notes** tab.",
    ),
    "productivity/auto-create-calendar-from-share.md": (
        "ANDROID_READY",
        "> **Android Adaptation:** Replace iOS Share Sheet / Apple Calendar steps with Google Calendar links (`calendar.google.com/calendar/render?action=TEMPLATE&...`) or `.ics` files you can tap to import on Android.",
    ),
    "productivity/batch-set-alarms.md": (
        "ANDROID_READY",
        "> **Android Adaptation:** On Android/Termux, use `termux-api` (`am start -a android.intent.action.SET_ALARM ...`) instead of Apple Clock Shortcuts.",
    ),
    "productivity/group-messages-to-reminders.md": (
        "ANDROID_READY",
        "> **Android Adaptation:** Save extracted action items as a checklist right inside MonoCodes' **Notes** tab instead of Apple Reminders.",
    ),
    "productivity/scheduled-article-notification.md": (
        "ANDROID_READY",
        "> **Android Adaptation:** Replace iOS notification steps with Termux `termux-notification` (plus `termux-job-scheduler` if you want daily runs).",
    ),
    "productivity/smart-daily-briefing.md": (
        "ZA_ADAPTED",
        "> **Android & South Africa Note:** Configure briefing timezone to **SAST (`Africa/Johannesburg`, UTC+2)**, weather in `°C`, and drop any WeChat/Apple-specific steps.",
    ),
    "productivity/x-timeline-voice-alarm.md": (
        "ANDROID_READY",
        "> **Android Adaptation:** Pair `twitter-x-hub` + `free-tts` (`en-ZA` voice) inside Termux and trigger via Android alarm or `termux-media-player`.",
    ),
    "health/photo-log-caffeine.md": (
        "ANDROID_READY",
        "> **Android Adaptation:** Log daily caffeine totals in a Markdown table inside MonoCodes **Notes** (or sync to **Android Health Connect** instead of Apple HealthKit).",
    ),
    "health/photo-log-meals.md": (
        "ANDROID_READY",
        "> **Android Adaptation:** Log meal calories/macros in a Markdown table inside MonoCodes **Notes** (or sync to **Android Health Connect** instead of Apple HealthKit).",
    ),
    "smarthome/bluetooth-nearby-scan.md": (
        "ANDROID_READY",
        "> **Android Adaptation:** Use Android Bluetooth settings or `nRF Connect` / `termux-api` BLE scanning rather than iOS CoreBluetooth helpers.",
    ),
    "productivity/todo-from-notes-dida.md": (
        "ANDROID_READY",
        "> **Adaptation Note:** **TickTick** works globally on Android (Dida365 is the China edition). You can also store tasks directly as `- [ ]` checkboxes in MonoCodes **Notes**.",
    ),
    "research/macbook-neo-purchase-decision.md": (
        "ZA_ADAPTED",
        "> **South Africa Note:** Compare prices in **ZAR (`R`)** across local retailers (Takealot, iStore, Incredible, Evetech) rather than CNY/US stores.",
    ),
}

SKILL_ADAPTATIONS: Dict[str, str] = {
    "android-dev": (
        "> **MonoCodes & Termux Note:** The original upstream instructions were written for Alpine PRoot in Minis, "
        "and parts are in Chinese. On Android, use **Termux** directly (`pkg install openjdk-17 gradle`) or MonoCodes' "
        "GitHub Actions APK workflow so builds work reliably without root.\n"
    ),
    "android-ui-automation": (
        "> **Android Readiness:** Native Android workflow using Accessibility Service nodes and deep links. "
        "Grant accessibility access only to tools you personally trust.\n"
    ),
    "reverse-dcf": (
        "> **South Africa Adaptation (`en-ZA`):** Enter share price, debt, cash, and free cash flow in **ZAR (`R`)** "
        "for JSE-listed stocks (check annual SENS/integrated reports or Yahoo Finance `.JO` tickers).\n"
    ),
    "free-tts": (
        "> **South Africa Voices Available:** Try `--voice en-ZA-LeahNeural` or `--voice en-ZA-LukeNeural` with `edge-tts` "
        "in Termux! Remember `edge-tts` requires internet access to Microsoft's speech endpoint.\n"
    ),
    "web-search": (
        "> **Global / South Africa Note:** Skip any China-specific search engine fallbacks and prefer DuckDuckGo, "
        "Brave, Google, or Tavily with `en-ZA` region settings.\n"
    ),
}

ENV_VAR_RE = re.compile(r"\b([A-Z][A-Z0-9]{2,}_(?:API_KEY|API_HASH|API_ID|TOKEN|SECRET|CLIENT_ID|CLIENT_SECRET|REDIRECT_URI|HOST|USER|PASS|PASSWORD|CT0|AUTH_TOKEN|COOKIE))\b")
SECRET_PATTERNS = [
    re.compile(r"\bsk-[A-Za-z0-9_-]{20,}\b"),
    re.compile(r"\bAIza[0-9A-Za-z_-]{30,}\b"),
    re.compile(r"\bghp_[A-Za-z0-9]{25,}\b"),
    re.compile(r"\bgho_[A-Za-z0-9]{25,}\b"),
    re.compile(r"\bxox[baprs]-[A-Za-z0-9-]{20,}\b"),
    re.compile(r"\bAKIA[0-9A-Z]{16}\b"),
    re.compile(r"-----BEGIN (?:RSA |EC |OPENSSH )?PRIVATE KEY-----"),
]
# Filter out obvious placeholders or doc examples
PLACEHOLDER_ENV_NOISE = {"YOUR_API_KEY", "MY_API_KEY", "EXAMPLE_API_KEY", "REPLACE_API_KEY"}

CATEGORY_MAP_CASE = {
    "android": "Android",
    "developer": "Dev",
    "productivity": "Productivity",
    "creative": "Creative",
    "finance": "Finance (ZA)",
    "health": "Productivity",
    "research": "Research",
    "smarthome": "Android",
}


def git_sha(repo_dir: Path) -> str:
    try:
        return subprocess.check_output(
            ["git", "-C", str(repo_dir), "rev-parse", "--short", "HEAD"],
            text=True,
        ).strip()
    except Exception:
        return "unknown"


def parse_frontmatter(text: str) -> Tuple[Dict[str, str], str]:
    m = re.match(r"^---\s*\n(.*?)\n---\s*\n?(.*)$", text, re.S)
    if not m:
        return {}, text
    meta: Dict[str, str] = {}
    fm = m.group(1)
    for key in ("name", "compatibility"):
        km = re.search(rf"^{key}:\s*(.+)$", fm, re.M)
        if km:
            meta[key] = km.group(1).strip().strip('"').strip("'")
    dm = re.search(r"^description:\s*(?:[>|]-?\s*\n)?(.*?)(?=\n[a-z_-]+:|\Z)", fm, re.S | re.M)
    if dm:
        meta["description"] = " ".join(line.strip() for line in dm.group(1).splitlines()).strip().strip('"')
    return meta, m.group(2)


def extract_env_vars(text: str) -> List[str]:
    found = sorted(set(ENV_VAR_RE.findall(text)))
    return [v for v in found if v not in PLACEHOLDER_ENV_NOISE][:8]


def extract_case_title_summary(text: str, fallback_slug: str) -> Tuple[str, str]:
    lines = text.splitlines()
    title = fallback_slug.replace("-", " ").title()
    summary = ""
    for line in lines:
        s = line.strip()
        if not s:
            continue
        if s.startswith("# "):
            title = s[2:].strip()
            break
    for line in lines:
        s = line.strip()
        if not s or s.startswith("#") or s.startswith(">") or s.startswith("![") or s.startswith("---") or s.startswith("|") or s.startswith("```"):
            continue
        clean = re.sub(r"\*\*|\*|`|\[([^\]]+)\]\([^)]+\)", lambda m: m.group(1) or "", s)
        if len(clean) >= 24:
            summary = clean[:160].rstrip(" ,;:") + ("…" if len(clean) > 160 else "")
            break
    if not summary:
        summary = f"Guided workflow: {title}"
    return title, summary


def scan_for_secrets(root: Path) -> List[str]:
    hits: List[str] = []
    for path in root.rglob("*"):
        if not path.is_file():
            continue
        if path.suffix.lower() in {".png", ".jpg", ".jpeg", ".gif", ".webp", ".ttf", ".otf"}:
            continue
        txt = path.read_text(encoding="utf-8", errors="ignore")
        for pat in SECRET_PATTERNS:
            if pat.search(txt):
                hits.append(f"{path.relative_to(root)} matched {pat.pattern}")
    return hits


def copy_safe_subdir(src_dir: Path, dst_dir: Path, allowed_ext: set[str]) -> List[str]:
    copied: List[str] = []
    if not src_dir.exists():
        return copied
    for f in sorted(src_dir.rglob("*")):
        if not f.is_file():
            continue
        if "__pycache__" in f.parts or f.name.startswith("."):
            continue
        if f.suffix.lower() not in allowed_ext and f.suffix != "":
            continue
        if f.stat().st_size > MAX_SINGLE_FILE_BYTES:
            continue
        rel = f.relative_to(src_dir)
        out_file = dst_dir / rel
        out_file.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(f, out_file)
        copied.append(str(rel).replace("\\", "/"))
    return copied


def curate(minis_skills_dir: Path, awesome_minis_dir: Path) -> None:
    if OUT_ROOT.exists():
        shutil.rmtree(OUT_ROOT)
    (OUT_ROOT / "skills").mkdir(parents=True, exist_ok=True)
    (OUT_ROOT / "cases").mkdir(parents=True, exist_ok=True)

    ms_sha = git_sha(minis_skills_dir)
    am_sha = git_sha(awesome_minis_dir)

    items: List[dict] = []
    excluded_log: List[dict] = []
    adapted_log: List[str] = []

    # 1. Process MinisSkills
    for d in sorted(p for p in minis_skills_dir.iterdir() if p.is_dir() and not p.name.startswith(".") and p.name != "scripts"):
        slug = d.name
        if slug in EXCLUDED_SKILLS:
            excluded_log.append({"type": "SKILL", "slug": slug, "reason": EXCLUDED_SKILLS[slug]})
            continue

        skill_md = d / "SKILL.md"
        if not skill_md.exists():
            excluded_log.append({"type": "SKILL", "slug": slug, "reason": "Missing SKILL.md"})
            continue

        raw_txt = skill_md.read_text(encoding="utf-8", errors="replace")
        fm, body = parse_frontmatter(raw_txt)
        note = SKILL_ADAPTATIONS.get(slug)
        if note:
            final_txt = raw_txt.replace("---\n", "", 0)
            m_fm = re.match(r"^(---\s*\n.*?\n---\s*\n?)(.*)$", raw_txt, re.S)
            if m_fm:
                final_txt = f"{m_fm.group(1)}\n{note}\n{m_fm.group(2)}"
            else:
                final_txt = f"{note}\n{raw_txt}"
            adapted_log.append(f"skill:{slug}")
        else:
            final_txt = raw_txt

        # Clean up obvious relative asset links that aren't copied? Keep markdown readable
        dst_skill_dir = OUT_ROOT / "skills" / slug
        dst_skill_dir.mkdir(parents=True, exist_ok=True)
        (dst_skill_dir / "SKILL.md").write_text(final_txt, encoding="utf-8")

        scripts = copy_safe_subdir(d / "scripts", dst_skill_dir / "scripts", {".sh", ".py", ".js", ".mjs", ".ts", ".json", ".txt"})
        refs = copy_safe_subdir(d / "references", dst_skill_dir / "references", {".md", ".txt", ".json", ".yaml", ".yml"})

        env_vars = extract_env_vars(raw_txt)
        if slug in SKILL_META:
            title, summary, category, compat = SKILL_META[slug]
        else:
            title = slug.replace("-", " ").title()
            summary = (fm.get("description") or title)[:160]
            category = "Dev"
            compat = "NEEDS_KEY" if env_vars else ("TERMUX_SCRIPT" if scripts else "ANDROID_READY")

        items.append({
            "id": f"skill:{slug}",
            "slug": slug,
            "itemType": "SKILL",
            "title": title,
            "summary": summary,
            "category": category,
            "compat": compat,
            "localAssetPath": f"minis/skills/{slug}/SKILL.md",
            "scripts": [f"minis/skills/{slug}/scripts/{s}" for s in scripts],
            "references": [f"minis/skills/{slug}/references/{r}" for r in refs],
            "requiredEnvVars": env_vars,
            "sourceRepo": "OpenMinis/MinisSkills",
            "sourceCommit": ms_sha,
            "isAdapted": bool(note),
        })

    # 2. Process AwesomeMinis cases-en
    cases_root = awesome_minis_dir / "cases-en"
    for md_file in sorted(cases_root.rglob("*.md")):
        if md_file.parent == cases_root:
            continue  # Skip README.md and SKILLS-COMPATIBILITY.md
        rel = str(md_file.relative_to(cases_root)).replace("\\", "/")
        if rel in EXCLUDED_CASES:
            excluded_log.append({"type": "CASE", "slug": rel, "reason": EXCLUDED_CASES[rel]})
            continue

        raw_txt = md_file.read_text(encoding="utf-8", errors="replace")
        # Remove broken ../../assets screenshot embeds since heavy images are excluded for APK size
        cleaned_txt = re.sub(r"!\[([^\]]*)\]\(\.\./\.\./assets/[^)]+\)\s*\n?", "", raw_txt)
        slug = md_file.stem
        cat_folder = md_file.parent.name
        category = CATEGORY_MAP_CASE.get(cat_folder, "Productivity")
        compat = "ANDROID_READY"
        is_adapted = False
        if rel in CASE_ADAPTATIONS:
            compat, adapt_note = CASE_ADAPTATIONS[rel]
            cleaned_txt = f"{adapt_note}\n\n{cleaned_txt}"
            is_adapted = True
            adapted_log.append(f"case:{rel}")

        title, summary = extract_case_title_summary(raw_txt, slug)
        env_vars = extract_env_vars(raw_txt)
        if env_vars and compat == "ANDROID_READY":
            compat = "NEEDS_KEY"

        out_case = OUT_ROOT / "cases" / cat_folder / f"{slug}.md"
        out_case.parent.mkdir(parents=True, exist_ok=True)
        out_case.write_text(cleaned_txt, encoding="utf-8")

        items.append({
            "id": f"case:{cat_folder}/{slug}",
            "slug": slug,
            "itemType": "CASE",
            "title": title,
            "summary": summary,
            "category": category,
            "compat": compat,
            "localAssetPath": f"minis/cases/{cat_folder}/{slug}.md",
            "scripts": [],
            "references": [],
            "requiredEnvVars": env_vars,
            "sourceRepo": "OpenMinis/AwesomeMinis",
            "sourceCommit": am_sha,
            "isAdapted": is_adapted,
        })

    catalog = {
        "schemaVersion": 1,
        "region": "en-ZA",
        "platform": "android",
        "sources": {
            "OpenMinis/MinisSkills": ms_sha,
            "OpenMinis/AwesomeMinis": am_sha,
        },
        "itemCount": len(items),
        "skillCount": sum(1 for i in items if i["itemType"] == "SKILL"),
        "caseCount": sum(1 for i in items if i["itemType"] == "CASE"),
        "items": items,
    }
    (OUT_ROOT / "catalog.json").write_text(json.dumps(catalog, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")

    report = {
        "includedSkills": catalog["skillCount"],
        "includedCases": catalog["caseCount"],
        "adaptedCount": len(adapted_log),
        "excludedCount": len(excluded_log),
        "adapted": adapted_log,
        "excluded": excluded_log,
    }
    (OUT_ROOT / "manifest_report.json").write_text(json.dumps(report, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"Curated {catalog['skillCount']} skills + {catalog['caseCount']} cases ({len(adapted_log)} adapted, {len(excluded_log)} excluded).")


def verify() -> int:
    catalog_path = OUT_ROOT / "catalog.json"
    if not catalog_path.exists():
        print("FAIL: catalog.json missing", file=sys.stderr)
        return 1
    catalog = json.loads(catalog_path.read_text(encoding="utf-8"))
    items = catalog.get("items", [])
    if not items:
        print("FAIL: catalog.json contains zero items", file=sys.stderr)
        return 1

    seen_ids = set()
    errors: List[str] = []
    for item in items:
        iid = item["id"]
        if iid in seen_ids:
            errors.append(f"Duplicate id: {iid}")
        seen_ids.add(iid)
        if item["slug"] in EXCLUDED_SKILLS:
            errors.append(f"Excluded skill leaked into catalog: {item['slug']}")
        rel = item["localAssetPath"]
        if not rel.startswith("minis/") or ".." in rel:
            errors.append(f"Unsafe asset path: {rel}")
        target = REPO_ROOT / "app" / "src" / "main" / "assets" / rel
        if not target.is_file():
            errors.append(f"Missing asset file: {rel}")
        for srel in item.get("scripts", []):
            if ".." in srel or not (REPO_ROOT / "app" / "src" / "main" / "assets" / srel).is_file():
                errors.append(f"Missing/unsafe script: {srel}")
        for rrel in item.get("references", []):
            if ".." in rrel or not (REPO_ROOT / "app" / "src" / "main" / "assets" / rrel).is_file():
                errors.append(f"Missing/unsafe reference: {rrel}")

    secret_hits = scan_for_secrets(OUT_ROOT)
    for hit in secret_hits:
        errors.append(f"Secret pattern detected: {hit}")

    total_bytes = sum(f.stat().st_size for f in OUT_ROOT.rglob("*") if f.is_file())
    if total_bytes > MAX_TOTAL_BYTES:
        errors.append(f"Assets bundle too large: {total_bytes} bytes > {MAX_TOTAL_BYTES}")

    if errors:
        print("VERIFY FAILED:", file=sys.stderr)
        for e in errors:
            print(f"  - {e}", file=sys.stderr)
        return 1

    print(
        f"VERIFY OK: {len(items)} items ({catalog['skillCount']} skills, {catalog['caseCount']} cases), "
        f"{total_bytes / 1024:.1f} KB total, 0 secret hits, 0 excluded items."
    )
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description="Curate and verify OpenMinis assets for MonoCodes.")
    parser.add_argument("--minis-skills", type=Path, help="Path to cloned OpenMinis/MinisSkills repo")
    parser.add_argument("--awesome-minis", type=Path, help="Path to cloned OpenMinis/AwesomeMinis repo")
    parser.add_argument("--verify", action="store_true", help="Verify generated assets/minis/ output")
    args = parser.parse_args()

    if args.minis_skills and args.awesome_minis:
        curate(args.minis_skills, args.awesome_minis)
    if args.verify or not (args.minis_skills and args.awesome_minis):
        return verify()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
