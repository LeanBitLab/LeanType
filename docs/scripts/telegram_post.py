#!/usr/bin/env python3
"""Build a release post and send it to Telegram, or to Discord with --discord. Used by the release workflows of the LeanBitLab apps.

LeanType defaults (no arguments): name, version and changelog come from this repo's build.gradle.kts and fastlane changelog.
Other apps: --app NAME --version X.Y.Z --repo OWNER/REPO and either --notes FILE (the release notes markdown: "### Added/Changed/Fixed" headings with "- **Title**: text" bullets)
or --changelog FILE (one "Added: ..." style line per line). Taglines and banners of the known apps are in APPS below.
--dry-run prints the post instead of sending it. Sending needs TELEGRAM_BOT_TOKEN and TELEGRAM_CHAT_ID; if either is unset it does nothing.
--discord needs DISCORD_WEBHOOK_URL (channel settings > Integrations > Webhooks) instead, and also does nothing without it.
"""
import argparse, html, json, os, re, sys, urllib.request

ap = argparse.ArgumentParser()
ap.add_argument("--app", default="LeanType")
ap.add_argument("--version")
ap.add_argument("--url")
ap.add_argument("--changelog")
ap.add_argument("--notes", help="release notes markdown to take the changes from")
ap.add_argument("--repo", help="OWNER/REPO, default LeanBitLab/<app>")
ap.add_argument("--tagline", help="one line under the title")
ap.add_argument("--image", help="URL of a banner sent as the photo above the post")
ap.add_argument("--discord", action="store_true", help="post to Discord instead of Telegram")
ap.add_argument("--dry-run", action="store_true")
a = ap.parse_args()

BANNERS = "https://raw.githubusercontent.com/LeanBitLab/LeanType/main/docs/images/"
APPS = {  # app: (tagline, banner file in LeanType docs/images)
    "LeanType": ("Fast, private, open-source keyboard", "telegram_banner.png"),
    "LeanFiles": ("Lightweight open-source Android file manager", "telegram_banner_leanfiles.png"),
    "LtvLauncher": ("Minimal open-source Android TV launcher", "telegram_banner_ltvlauncher.png"),
    "Lwidget": ("Modern, minimal Android dashboard", "telegram_banner_lwidget.png"),
    "RdTube": ("Reddit videos with a YouTube-like UI", "telegram_banner_rdtube.png"),
}
SECTIONS = ("Added", "Changed", "Fixed", "Removed", "Security")

def parse_notes(md):
    """Release notes markdown -> lines "Added: Title". Bullets keep their bold title (issue numbers dropped), with the first sentence after it when the title is one or two words, or their first sentence."""
    out, cur = [], None
    for l in md.splitlines():
        l = l.strip()
        if l.startswith("#"):
            cur = l.lstrip("#").strip() if l.lstrip("#").strip() in SECTIONS else None
        elif cur and l[:2] in ("- ", "* "):
            t = l[2:].strip()
            m = re.match(r"\*\*(.+?)\*\*:?\s*(.*)", t)
            first = lambda x: re.split(r"(?<=[.!?])\s", x)[0]
            if not m:
                t = first(t)[:90]
            elif len(m[1].split()) <= 2 and m[2]:  # "Paging" alone says nothing
                t = f"{m[1]} - {first(m[2]).rstrip('.')}"
            else:
                t = m[1]
            out.append(f"{cur}: " + re.sub(r"\s*\(#\d+(?:,\s*#\d+)*\)", "", t).strip())
    return "\n".join(dict.fromkeys(out))  # same title twice in a release adds nothing

root = os.path.join(os.path.dirname(__file__), "..", "..")
if a.notes:
    name, changelog = a.version, parse_notes(open(a.notes).read())
    assert changelog, "no Added/Changed/Fixed bullets found in the notes"
elif a.version is None or a.changelog is None:
    gradle = open(os.path.join(root, "app/build.gradle.kts")).read()
    name = a.version or re.search(r'versionName = "([^"]+)"', gradle).group(1)
    code = re.search(r"versionCode = (\d+)", gradle).group(1)
    changelog = open(a.changelog or os.path.join(root, f"fastlane/metadata/android/en-US/changelogs/{code}.txt")).read().strip()
else:
    name, changelog = a.version, open(a.changelog).read().strip()
known = APPS.get(a.app)
tagline = a.tagline if a.tagline is not None else (known[0] if known else "")
image = a.image or (BANNERS + known[1] if known else None)
repo = f"https://github.com/{a.repo or 'LeanBitLab/' + a.app}"
url = a.url or f"{repo}/releases/tag/v{name}"

sections = {}
for l in changelog.splitlines():
    l = l.strip().lstrip("-").strip()
    if l:
        head, sep, rest = l.partition(": ")
        head, rest = (head, rest) if sep and " " not in head else ("More", l)
        sections.setdefault(head, []).append(rest)

if a.discord:
    md = lambda t: re.sub(r"([\\*_~`|\[\]<>])", r"\\\1", t)
    lines = "\n".join(f"- **{md(h)}:** {md(i)}" for h, items in sections.items() for i in items)
    embed = {"title": f"{a.app} {name} is out", "url": url, "color": 0x5865F2,
             "description": f"{md(tagline)}\n\n**What's new**\n{lines}\n\n"
                            f"[Full changelog]({url}) \u00b7 [Download]({url}) \u00b7 [GitHub]({repo}) \u00b7 [Report an issue]({repo}/issues)\n"
                            "Support: [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) \u00b7 [Open Collective](https://opencollective.com/leanbitlab-org)"}
    if image:
        embed["image"] = {"url": image}
    assert len(embed["description"]) <= 4096, "post too long for one Discord embed"
    payload = {"username": "LeanBitLab", "embeds": [embed], "allowed_mentions": {"parse": []}}
    hook = os.environ.get("DISCORD_WEBHOOK_URL")
    if a.dry_run:
        print(json.dumps(payload, indent=1, ensure_ascii=False))
    elif not hook:
        print("DISCORD_WEBHOOK_URL not set, skipping the Discord post")
    else:
        # Discord refuses the default Python user agent; wait=true reports a rejected post as an error
        req = urllib.request.Request(hook + "?wait=true", json.dumps(payload).encode(),
                                     {"Content-Type": "application/json", "User-Agent": "release-post/1.0"})
        print(urllib.request.urlopen(req, timeout=30).status, "posted to Discord")
    sys.exit(0)

text = f"<b>{html.escape(a.app)} {html.escape(name)} is out</b>"
if tagline:
    text += f"\n{html.escape(tagline)}"
bullets = "\n".join(f"\u2022 <b>{html.escape(h)}:</b> {html.escape(i)}" for h, items in sections.items() for i in items)
text += f"\n\n<blockquote expandable>\U0001F195 <b>What's new</b>\n{bullets}</blockquote>"
text += (f'\n\U0001F517 <a href="{html.escape(url)}">Full changelog</a> \u00b7 <a href="{repo}">GitHub</a>'
         f' \u00b7 <a href="{repo}/issues">Report an issue</a>')
buttons = [[{"text": "Download", "url": url}],
           [{"text": "GitHub Sponsors", "url": "https://github.com/sponsors/LeanBitLab"},
            {"text": "Open Collective", "url": "https://opencollective.com/leanbitlab-org"}]]
CAPTION_LIMIT = 1024  # Telegram limit for a photo caption, counted without the HTML tags
visible = len(html.unescape(re.sub(r"<[^>]+>", "", text)).encode("utf-16-le")) // 2
assert len(text) < 4000, "post too long for one Telegram message"
# Too long for a caption: a text message with the banner as a large link preview above it
preview = {"url": image, "prefer_large_media": True, "show_above_text": True} if image else {"is_disabled": True}

if a.dry_run:
    print(text)
    print(f"[{visible} visible chars; photo caption: {image is not None and visible <= CAPTION_LIMIT}; image: {image}]")
    print("link preview if sent as text:", json.dumps(preview))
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
if image and visible <= CAPTION_LIMIT:
    try:
        print(call("sendPhoto", {"chat_id": chat, "photo": image, "caption": text, "parse_mode": "HTML", "reply_markup": markup}), "posted to Telegram with the banner")
        sys.exit(0)
    except urllib.error.HTTPError as e:
        print("photo post failed, sending text only:", e.code, e.read().decode()[:200])
print(call("sendMessage", {"chat_id": chat, "text": text, "parse_mode": "HTML", "link_preview_options": preview, "reply_markup": markup}), "posted to Telegram")
