#!/usr/bin/env python3
"""Build a Telegram release post (HTML) and send it. Used by the release workflows of the LeanBitLab apps.

LeanType defaults (no arguments): name, version and changelog come from this repo's build.gradle.kts and fastlane changelog.
Other apps: --app NAME --version X.Y.Z --url RELEASE_URL --changelog FILE (one "Added: ..." style line per line).
--dry-run prints the post instead of sending it. Sending needs TELEGRAM_BOT_TOKEN and TELEGRAM_CHAT_ID; if either is unset it does nothing.
"""
import argparse, html, json, os, re, sys, urllib.request

ap = argparse.ArgumentParser()
ap.add_argument("--app", default="LeanType")
ap.add_argument("--version")
ap.add_argument("--url")
ap.add_argument("--changelog")
ap.add_argument("--dry-run", action="store_true")
a = ap.parse_args()

root = os.path.join(os.path.dirname(__file__), "..", "..")
if a.version is None or a.changelog is None:
    gradle = open(os.path.join(root, "app/build.gradle.kts")).read()
    name = a.version or re.search(r'versionName = "([^"]+)"', gradle).group(1)
    code = re.search(r"versionCode = (\d+)", gradle).group(1)
    changelog = open(a.changelog or os.path.join(root, f"fastlane/metadata/android/en-US/changelogs/{code}.txt")).read().strip()
else:
    name, changelog = a.version, open(a.changelog).read().strip()
url = a.url or f"https://github.com/LeanBitLab/{a.app}/releases/tag/v{name}"

lines = [l.strip().lstrip("-").strip() for l in changelog.splitlines() if l.strip()]
text = f"<b>{html.escape(a.app)} {html.escape(name)} is out</b>\n\n" + "\n".join(f"• {html.escape(l)}" for l in lines)
text += (f'\n\n<a href="{html.escape(url)}">Download</a>'
         ' | <a href="https://github.com/sponsors/LeanBitLab">Sponsor</a>'
         ' | <a href="https://opencollective.com/leanbitlab-org">Open Collective</a>')
assert len(text) < 4000, "post too long for one Telegram message"

if a.dry_run:
    print(text)
    sys.exit(0)

token, chat = os.environ.get("TELEGRAM_BOT_TOKEN"), os.environ.get("TELEGRAM_CHAT_ID")
if not token or not chat:
    print("TELEGRAM_BOT_TOKEN or TELEGRAM_CHAT_ID not set, skipping the Telegram post")
    sys.exit(0)
payload = json.dumps({"chat_id": chat, "text": text, "parse_mode": "HTML",
                      "link_preview_options": {"url": url}}).encode()
req = urllib.request.Request(f"https://api.telegram.org/bot{token}/sendMessage", payload, {"Content-Type": "application/json"})
print(urllib.request.urlopen(req, timeout=30).status, "posted to Telegram")
