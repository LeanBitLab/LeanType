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

sections = {}
for l in changelog.splitlines():
    l = l.strip().lstrip("-").strip()
    if l:
        head, sep, rest = l.partition(": ")
        head, rest = (head, rest) if sep and " " not in head else ("More", l)
        sections.setdefault(head, []).append(rest)
text = f"<b>{html.escape(a.app)} {html.escape(name)} is out</b>"
for head, items in sections.items():
    text += f"\n\n<b>{html.escape(head)}</b>\n" + "\n".join(f"• {html.escape(i)}" for i in items)
buttons = [[{"text": "Download", "url": url}],
           [{"text": "GitHub Sponsors", "url": "https://github.com/sponsors/LeanBitLab"},
            {"text": "Open Collective", "url": "https://opencollective.com/leanbitlab-org"}]]
assert len(text) < 4000, "post too long for one Telegram message"

if a.dry_run:
    print(text)
    print(json.dumps(buttons))
    sys.exit(0)

token, chat = os.environ.get("TELEGRAM_BOT_TOKEN"), os.environ.get("TELEGRAM_CHAT_ID")
if not token or not chat:
    print("TELEGRAM_BOT_TOKEN or TELEGRAM_CHAT_ID not set, skipping the Telegram post")
    sys.exit(0)
payload = json.dumps({"chat_id": chat, "text": text, "parse_mode": "HTML",
                      "link_preview_options": {"is_disabled": True},
                      "reply_markup": {"inline_keyboard": buttons}}).encode()
req = urllib.request.Request(f"https://api.telegram.org/bot{token}/sendMessage", payload, {"Content-Type": "application/json"})
print(urllib.request.urlopen(req, timeout=30).status, "posted to Telegram")
