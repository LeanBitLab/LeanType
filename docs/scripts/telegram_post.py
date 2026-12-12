#!/usr/bin/env python3
"""Build the Telegram release post (HTML) from the fastlane changelog of the current version.

Usage: telegram_post.py [--dry-run]
Without --dry-run it sends the post using TELEGRAM_BOT_TOKEN and TELEGRAM_CHAT_ID; if either is unset it does nothing.
"""
import html, json, os, re, sys, urllib.request

root = os.path.join(os.path.dirname(__file__), "..", "..")
gradle = open(os.path.join(root, "app/build.gradle.kts")).read()
name = re.search(r'versionName = "([^"]+)"', gradle).group(1)
code = re.search(r"versionCode = (\d+)", gradle).group(1)
changelog = open(os.path.join(root, f"fastlane/metadata/android/en-US/changelogs/{code}.txt")).read().strip()

lines = [l.strip().lstrip("-").strip() for l in changelog.splitlines() if l.strip()]
text = f"<b>LeanType {html.escape(name)} is out</b>\n\n" + "\n".join(f"• {html.escape(l)}" for l in lines)
text += (f'\n\n<a href="https://github.com/LeanBitLab/LeanType/releases/tag/v{name}">Download</a>'
         ' | <a href="https://github.com/sponsors/LeanBitLab">Sponsor</a>'
         ' | <a href="https://opencollective.com/leanbitlab-org">Open Collective</a>')
assert len(text) < 4000, "post too long for one Telegram message"

if "--dry-run" in sys.argv:
    print(text)
    sys.exit(0)

token, chat = os.environ.get("TELEGRAM_BOT_TOKEN"), os.environ.get("TELEGRAM_CHAT_ID")
if not token or not chat:
    print("TELEGRAM_BOT_TOKEN or TELEGRAM_CHAT_ID not set, skipping the Telegram post")
    sys.exit(0)
payload = json.dumps({"chat_id": chat, "text": text, "parse_mode": "HTML",
                      "link_preview_options": {"url": f"https://github.com/LeanBitLab/LeanType/releases/tag/v{name}"}}).encode()
req = urllib.request.Request(f"https://api.telegram.org/bot{token}/sendMessage", payload, {"Content-Type": "application/json"})
print(urllib.request.urlopen(req, timeout=30).status, "posted to Telegram")
