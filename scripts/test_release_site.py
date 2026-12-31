import hashlib
import json
from pathlib import Path
import shutil
import tempfile
import unittest

from release_site import checked_info, render, REPO


class DownloadPageTests(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        (self.root / "js").mkdir()
        web = Path(__file__).resolve().parents[1] / "web"
        for path in ("apk.html", "js/state.js"):
            shutil.copyfile(web / path, self.root / path)
        tag = "v99.0.0-c999999-b1"
        name = "SocialIndia-v99.0.0-code999999.apk"
        self.release = dict(tag_name=tag, draft=False, prerelease=False, assets=[])
        data = dict(versionName="99.0.0", versionCode=999999, apkAssetName=name, githubRepo=REPO,
                    notes='• A <tag> & "quotes"\n• More', releaseDate="2026-01-01", fileSizeMb=1.0)
        for filename, payload in ((name, bytes(1024 * 1024)), ("update-manifest.json", json.dumps(data).encode())):
            (self.root / filename).write_bytes(payload)
            self.release["assets"].append(dict(
                name=filename, size=len(payload), state="uploaded",
                browser_download_url=f"https://github.com/{REPO}/releases/download/{tag}/{filename}",
                digest="sha256:" + hashlib.sha256(payload).hexdigest()))

    def test_stable_page_and_safe_notes(self):
        info = checked_info(self.release, self.root)
        files = render(self.root, info)
        for path, text in files.items():
            self.assertIn(info["downloadUrl"], text)
            path.write_text(text, encoding="utf-8")
        self.assertIn("A &lt;tag&gt; &amp;", files[self.root / "apk.html"])
        self.assertIn(json.dumps(info["notes"], ensure_ascii=False), files[self.root / "js/state.js"])
        self.assertEqual(files, render(self.root, info))

    def test_checksum_bound_to_static_apk(self):
        info = checked_info(self.release, self.root)
        digest = hashlib.sha256(bytes(1024 * 1024)).hexdigest()
        self.assertEqual(digest, info["apkSha256"])
        files = render(self.root, info)
        for contents in files.values():
            self.assertIn(digest, contents)
        page = files[self.root / "apk.html"]
        self.assertIn('document.getElementById("siApkHash").hidden = true', page)
        self.assertNotIn("Verified payouts", page)
        self.assertLess(page.index(" > publishedBuild"), page.index('siApkHash").hidden'))
        with self.assertRaises(ValueError):
            render(self.root, {**info, "apkSha256": "wrong"})

    def test_reject_digest_mismatch(self):
        for item in self.release["assets"]:
            original = item["digest"]
            item["digest"] = "invalid"
            with self.assertRaises(ValueError):
                checked_info(self.release, self.root)
            item["digest"] = original

    def test_reject_unpublished_and_mismatched(self):
        for fields in (dict(prerelease=True), dict(draft=True), dict(tag_name="v99.0.0-c999-b2"), dict(assets=[])):
            with self.assertRaises(ValueError):
                checked_info({**self.release, **fields}, self.root)

    def test_reject_rollback(self):
        info = checked_info(self.release, self.root)
        with self.assertRaises(ValueError):
            render(self.root, {**info, "versionCode": 1})
