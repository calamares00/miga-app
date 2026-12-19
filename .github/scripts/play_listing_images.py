#!/usr/bin/env python3
"""Uploads the store listing in fastlane/metadata/android/<locale> to Google Play.

"texts" sets the title, short and full description (title.txt, short_description.txt,
full_description.txt; a new locale folder adds that language). For graphics, for each locale folder it replaces the icon (icon.png), the feature graphic (featureGraphic.png)
and the phone screenshots (phoneScreenshots/*.png, in file name order) with the files in the repo,
then commits the edit (nothing changes on Play if any step fails). The app and the release notes
are not touched. Locales without images show those of the default language. Reads the service account JSON from PLAY_SERVICE_ACCOUNT_JSON.

  play_listing_images.py --package org.calamares.miga [--only texts,icon,phoneScreenshots] [--dry-run]
"""
import argparse
import json
import os
import sys
import time
from pathlib import Path

from google.auth.transport.requests import AuthorizedSession
from google.oauth2 import service_account

API = "https://androidpublisher.googleapis.com/androidpublisher/v3/applications"
UPLOAD = "https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications"
SCOPE = "https://www.googleapis.com/auth/androidpublisher"
METADATA = Path("fastlane/metadata/android")
IMAGE_TYPES = ("icon", "featureGraphic", "phoneScreenshots")
TYPES = ("texts",) + IMAGE_TYPES
TEXT_FILES = {"title": "title.txt", "shortDescription": "short_description.txt", "fullDescription": "full_description.txt"}
TEXT_LIMITS = {"title": 30, "shortDescription": 80, "fullDescription": 4000}


def fail(message):
    print(f"::error::{message}", file=sys.stderr)
    sys.exit(1)


def call(session, method, url, **kwargs):
    # Google Play answers 500/503 now and then: retry those a few times before giving up.
    for attempt in range(5):
        response = session.request(method, url, **kwargs)
        if response.status_code < 500:
            break
        time.sleep(5 * (attempt + 1))
    if response.status_code >= 400:
        try:
            detail = response.json()["error"]["message"]
        except (ValueError, KeyError, TypeError):
            detail = response.text[:800]
        # Only the message: the log masks lines that look like the JSON of the secret.
        fail(f"Google Play answered {response.status_code} to {method} {url.split('/applications/')[-1]}: {detail}")
    return response.json() if response.text else {}


def texts_for(locale_dir):
    """The listing texts of a locale folder, or None when it has none."""
    if not all((locale_dir / name).is_file() for name in TEXT_FILES.values()):
        return None
    texts = {key: (locale_dir / name).read_text(encoding="utf-8").strip() for key, name in TEXT_FILES.items()}
    for key, limit in TEXT_LIMITS.items():
        if not texts[key] or len(texts[key]) > limit:
            fail(f"{locale_dir.name}/{TEXT_FILES[key]} must have 1 to {limit} characters, it has {len(texts[key])}.")
    return texts


def files_for(locale_dir, image_type):
    images = locale_dir / "images"
    if image_type == "phoneScreenshots":
        return sorted((images / "phoneScreenshots").glob("*.png"))
    single = images / f"{image_type}.png"
    return [single] if single.is_file() else []


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--package", required=True)
    parser.add_argument("--only", default=",".join(TYPES), help="comma-separated image types")
    parser.add_argument("--dry-run", action="store_true", help="list what would be uploaded")
    args = parser.parse_args()
    wanted = [t.strip() for t in args.only.split(",") if t.strip()]
    unknown = [t for t in wanted if t not in TYPES]
    if unknown:
        fail(f"Unknown image types: {', '.join(unknown)} (valid: {', '.join(TYPES)}).")

    plan = []
    listings = []
    for locale_dir in sorted(p for p in METADATA.iterdir() if p.is_dir()):
        if "texts" in wanted:
            texts = texts_for(locale_dir)
            if texts:
                listings.append((locale_dir.name, texts))
        for image_type in (t for t in wanted if t in IMAGE_TYPES):
            files = files_for(locale_dir, image_type)
            if files:
                plan.append((locale_dir.name, image_type, files))
    if not plan and not listings:
        fail("Nothing to upload.")
    for locale, texts in listings:
        print(f"{locale} texts: {texts['title']} | {texts['shortDescription']} | {len(texts['fullDescription'])} chars", file=sys.stderr)
    for locale, image_type, files in plan:
        print(f"{locale} {image_type}: {', '.join(f.name for f in files)}", file=sys.stderr)
    if args.dry_run:
        return

    info = os.environ.get("PLAY_SERVICE_ACCOUNT_JSON")
    if not info:
        fail("PLAY_SERVICE_ACCOUNT_JSON is not set.")
    credentials = service_account.Credentials.from_service_account_info(json.loads(info), scopes=[SCOPE])
    session = AuthorizedSession(credentials)
    edit = call(session, "POST", f"{API}/{args.package}/edits")["id"]
    for locale, texts in listings:
        call(session, "PUT", f"{API}/{args.package}/edits/{edit}/listings/{locale}", json={"language": locale, **texts})
    for locale, image_type, files in plan:
        path = f"{args.package}/edits/{edit}/listings/{locale}/{image_type}"
        # The icon and the feature graphic hold one image: uploading replaces it. Deleting them
        # first fails for the default language, where they are required.
        if image_type == "phoneScreenshots":
            call(session, "DELETE", f"{API}/{path}")
        for file in files:
            call(session, "POST", f"{UPLOAD}/{path}", params={"uploadType": "media"},
                 data=file.read_bytes(), headers={"Content-Type": "image/png"})
    call(session, "POST", f"{API}/{args.package}/edits/{edit}:commit")
    print(f"texts={len(listings)} images={sum(len(files) for _, _, files in plan)}")


if __name__ == "__main__":
    main()
