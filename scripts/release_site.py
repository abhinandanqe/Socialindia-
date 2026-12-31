"""Update the two download page fallbacks only for a verified public release."""
import datetime
import hashlib
import html
import json
from pathlib import Path
import re
import sys

REPO = "abhinandanqe/Socialindia-"


def checked_info(release, artifacts):
    manifest_path = artifacts / "update-manifest.json"
    info = json.loads(manifest_path.read_text(encoding="utf-8"))
    version, code = info["versionName"], info["versionCode"]
    tag = release["tag_name"]
    if not re.fullmatch(r"\d+\.\d+\.\d+", version) or type(code) is not int or code < 1:
        raise ValueError("Invalid Android version")
    if (release["draft"] or release["prerelease"] or info["githubRepo"] != REPO
            or not re.fullmatch(rf"v{re.escape(version)}-c{code}-b\d+", tag)):
        raise ValueError("Not the expected stable release")
    name = f"SocialIndia-v{version}-code{code}.apk"
    if name != info["apkAssetName"]:
        raise ValueError("Wrong APK name")
    base = f"https://github.com/{REPO}/releases"
    for path in (manifest_path, artifacts / name):
        asset, = [a for a in release["assets"] if a["name"] == path.name]
        with path.open("rb") as stream:
            digest = "sha256:" + hashlib.file_digest(stream, "sha256").hexdigest()
        url = f"{base}/download/{tag}/{path.name}"
        if (asset["state"] != "uploaded" or asset["browser_download_url"] != url
                or not asset["size"] or asset["size"] != path.stat().st_size or asset["digest"] != digest):
            raise ValueError("Published asset does not match the local build")
    size = round(asset["size"] / (1024 * 1024), 2)
    if info["fileSizeMb"] != size:
        raise ValueError("Wrong APK size in update manifest")
    return dict(versionName=version, versionCode=code, fileSizeMb=size,
                releaseDate=datetime.date.fromisoformat(info["releaseDate"]).isoformat(),
                apkName=name, apkSha256=digest.removeprefix("sha256:"), downloadUrl=url, releasePageUrl=f"{base}/tag/{tag}", notes=info["notes"])


def replace_one(text, pattern, value):
    result, count = re.subn(pattern, lambda _: value, text, flags=re.M | re.S)
    if count != 1:
        raise ValueError("Download template changed or ambiguous")
    return result


def render(root, info):
    page = root / "apk.html"
    state = root / "js/state.js"
    if any(p.is_symlink() for p in (page, state, root / "js")):
        raise ValueError("Invalid website file")
    js = state.read_text(encoding="utf-8")
    section, = re.findall(r"^  apkInfo: \{\n.*?^  \}", js, re.M | re.S)
    if int(re.search(r"versionCode: (\d+)", section)[1]) > info["versionCode"]:
        raise ValueError("Refusing to roll back a newer download")
    if not re.fullmatch("[a-f0-9]{64}", info["apkSha256"]):
        raise ValueError("Missing verified digest")
    updated = section
    if "    apkSha256: " not in section:
        updated = updated.replace("    apkName: ", '    apkSha256: "",\n    apkName: ')
    for key, value in info.items():
        literal = json.dumps(value, ensure_ascii=False)
        updated = replace_one(updated, rf"^    {key}: [^\n]*$", f"    {key}: {literal},")
    version, size = info["versionName"], info["fileSizeMb"]
    doc = page.read_text(encoding="utf-8")
    notes = "\n".join("          <li>" + html.escape(line.strip().lstrip("•-* ")) + "</li>"
                      for line in info["notes"].splitlines() if line.strip())
    for element, tag, value in (
        ("siApkTitle", "h1", f"Social India v{version}"),
        ("siApkMeta", "p", f"Build {info['versionCode']} • {size} MB APK • Android 8.0+"),
        ("siApkNotes", "ul", "\n" + notes + "\n        "),
        ("siApkBtn", "a", f"\n        ⬇ Download Android APK v{version} ({size} MB)\n      "),
    ):
        doc = replace_one(doc, rf'(?<=id="{element}")([^>]*>).*?(?=</{tag}>)',
                          re.search(rf'id="{element}"([^>]*>)', doc)[1] + value)
    doc = replace_one(doc, r'id="siApkBtn" href="[^"]+" download="[^"]+"',
                      f'id="siApkBtn" href="{info["downloadUrl"]}" download="{info["apkName"]}"')
    # Both the standalone Pages site and the in-repo mirror use this template.
    doc = (doc.replace("chat live, and earn creator rewards.", "and chat with friends.")
           .replace("Reels &amp; HD</b><span>Smooth 60fps", "Reels</b><span>Video feed")
           .replace("Server Wallet</b><span>Verified payouts", "Chat</b><span>Camera tools")
           .replace("Multi-Drive</b><span>Fast uploads", "Video</b><span>Timeline editing"))
    checksum = (f'<p id="siApkHash" class="si-apk-install-tip" style="overflow-wrap:anywhere">'
                f'Build {info["versionCode"]} · SHA-256 <code>{info["apkSha256"]}</code></p>')
    if 'id="siApkHash"' in doc:
        doc = replace_one(doc, r'<p id="siApkHash".*?</p>', checksum)
    else:
        doc = replace_one(doc, r'(?=<div class="si-apk-secondary-row">)', checksum + "\n      ")
    if "if (!info) return;" in doc:
        doc = doc.replace("if (!info) return;", r"""const publishedBuild = Number(document.getElementById("siApkMeta").textContent.match(/Build\s+(\d+)/)?.[1]);
      if (!info?.downloadUrl || !(Number(info.versionCode) > publishedBuild)) return;""")
    hide = 'document.getElementById("siApkHash").hidden = true;'
    if hide not in doc:
        doc = replace_one(doc, r'(?=document.getElementById\("siApkTitle"\).textContent =)', hide + "\n      ")
    return {page: doc, state: js.replace(section, updated)}


if __name__ == "__main__":
    info = checked_info(json.loads(Path(sys.argv[1]).read_text()), Path(sys.argv[2]))
    changes = render(Path(sys.argv[3]), info)
    for path, contents in changes.items():
        path.write_text(contents, encoding="utf-8")
