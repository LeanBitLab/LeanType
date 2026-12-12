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
ap.add_argument("--tagline", help="one line under the title")
ap.add_argument("--image", help="URL of a banner sent as the photo above the post")
ap.add_argument("--layout", choices=["a", "b"], default="a", help="a: changes visible, links folded; b: one fold per section")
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
lean = a.app == "LeanType"
tagline = a.tagline if a.tagline is not None else ("Fast, private, open-source keyboard" if lean else "")
image = a.image or ("https://raw.githubusercontent.com/LeanBitLab/LeanType/main/docs/images/telegram_banner.png" if lean else None)
repo = f"https://github.com/LeanBitLab/{a.app}"
url = a.url or f"https://github.com/LeanBitLab/{a.app}/releases/tag/v{name}"

sections = {}
for l in changelog.splitlines():
    l = l.strip().lstrip("-").strip()
    if l:
        head, sep, rest = l.partition(": ")
        head, rest = (head, rest) if sep and " " not in head else ("More", l)
        sections.setdefault(head, []).append(rest)
text = f"<b>{html.escape(a.app)} {html.escape(name)} is out</b>"
if tagline:
    text += f"\n{html.escape(tagline)}"
ICONS = {"Added": "\u2728", "Changed": "\U0001F527", "Fixed": "\U0001F41E"}
def block(h, items, fold):
    body = f"{ICONS.get(h, chr(0x2022))} <b>{html.escape(h)}</b>\n" + "\n".join(f"\u2022 {html.escape(i)}" for i in items)
    return f"<blockquote expandable>{body}</blockquote>" if fold else body
text += "\n\n" + "\n\n".join(block(h, items, a.layout == "b") for h, items in sections.items())
links = (f'<a href="{html.escape(url)}">Release page</a>\n<a href="{repo}">GitHub</a>\n<a href="{repo}/issues">Report an issue</a>')
if a.layout == "b":
    links += ('\n<a href="https://github.com/sponsors/LeanBitLab">GitHub Sponsors</a>\n'
              '<a href="https://opencollective.com/leanbitlab-org">Open Collective</a>')
text += f"\n\n<blockquote expandable>\U0001F517 <b>More links</b>\n{links}</blockquote>"
buttons = [[{"text": "Download", "url": url}],
           [{"text": "GitHub Sponsors", "url": "https://github.com/sponsors/LeanBitLab"},
            {"text": "Open Collective", "url": "https://opencollective.com/leanbitlab-org"}]]
CAPTION_LIMIT = 1024  # Telegram limit for a photo caption
assert len(text) < 4000, "post too long for one Telegram message"

if a.dry_run:
    print(text)
    print(f"[{len(text)} chars; photo caption: {image is not None and len(text) <= CAPTION_LIMIT}; image: {image}]")
    print(json.dumps(buttons))
    sys.exit(0)

token, chat = os.environ.get("TELEGRAM_BOT_TOKEN"), os.environ.get("TELEGRAM_CHAT_ID")
if not token or not chat:
    print("TELEGRAM_BOT_TOKEN or TELEGRAM_CHAT_ID not set, skipping the Telegram post")
    sys.exit(0)

def call(method, fields):
    req = urllib.request.Request(f"https://api.telegram.org/bot{token}/{method}", json.dumps(fields).encode(), {"Content-Type": "application/json"})
    return urllib.request.urlopen(req, timeout=30).status

markup = {"inline_keyboard": buttons}
if image and len(text) <= CAPTION_LIMIT:
    try:
        print(call("sendPhoto", {"chat_id": chat, "photo": image, "caption": text, "parse_mode": "HTML", "reply_markup": markup}), "posted to Telegram with the banner")
        sys.exit(0)
    except urllib.error.HTTPError as e:
        print("photo post failed, sending text only:", e.code, e.read().decode()[:200])
print(call("sendMessage", {"chat_id": chat, "text": text, "parse_mode": "HTML", "link_preview_options": {"is_disabled": True}, "reply_markup": markup}), "posted to Telegram")
