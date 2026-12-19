#!/usr/bin/env python3
"""Reads the Android vitals memory metrics of the Play "Product Requirements" (from 2027-02-15).

Google checks the daily P90 of anon RSS + swap and of bitmap memory, per app state and device RAM,
over a rolling 7 days. This prints, for the last --days days, the worst daily P90 of each metric
by app state and RAM bucket, next to Google's threshold for apps. Read-only; reads the service
account JSON from PLAY_SERVICE_ACCOUNT_JSON (it needs "View app information").

  play_vitals_memory.py --package org.calamares.miga [--days 28]
"""
import argparse
import datetime
import json
import os
import sys
import time

from google.auth.transport.requests import AuthorizedSession
from google.oauth2 import service_account

API = "https://playdeveloperreporting.googleapis.com/v1beta1"
SCOPE = "https://www.googleapis.com/auth/playdeveloperreporting"
GB = 1024

# Google's thresholds for apps (not games), in MB, by RAM bucket (GB) and app state.
# https://support.google.com/googleplay/android-developer/answer/18852573
ANON_LIMIT = {
    4: {"FOREGROUND": 2 * GB, "USER_PERCEIVED": 1 * GB, "BACKGROUND": 1 * GB},
    6: {"FOREGROUND": 2.25 * GB, "USER_PERCEIVED": 1.25 * GB, "BACKGROUND": 1.25 * GB},
    8: {"FOREGROUND": 2.25 * GB, "USER_PERCEIVED": 1.5 * GB, "BACKGROUND": 1.5 * GB},
    12: {"FOREGROUND": 3.25 * GB, "USER_PERCEIVED": 1.75 * GB, "BACKGROUND": 1.75 * GB},
    16: {"FOREGROUND": 4.25 * GB, "USER_PERCEIVED": 2 * GB, "BACKGROUND": 2 * GB},
}
BITMAP_LIMIT = {"USER_PERCEIVED": 200, "BACKGROUND": 200, "CACHED": 400}


def fail(message):
    print(f"::error::{message}", file=sys.stderr)
    sys.exit(1)


def call(session, method, url, body=None):
    for attempt in range(5):
        response = session.request(method, url, json=body)
        if response.status_code < 500:
            break
        time.sleep(5 * (attempt + 1))
    if response.status_code >= 400:
        try:
            detail = response.json()["error"]["message"]
        except (ValueError, KeyError, TypeError):
            detail = response.text[:800]
        fail(f"Play Developer Reporting answered {response.status_code} to {url.split('/v1beta1/')[-1]}: {detail}")
    return response.json() if response.text else {}


def state_key(state):
    state = (state or "").upper()
    if "PERCEIV" in state:
        return "USER_PERCEIVED"
    for key in ("FOREGROUND", "BACKGROUND", "CACHED"):
        if key in state:
            return key
    return state or "?"


def query(session, package, metric_set, metric, days):
    name = f"apps/{package}/{metric_set}"
    info = call(session, "GET", f"{API}/{name}")
    latest = info.get("freshnessInfo", {}).get("freshnesses", [{}])
    end = next((f.get("latestEndTime") for f in latest if f.get("aggregationPeriod") == "DAILY"), None)
    if not end:
        return None, []
    end_date = datetime.date(end["year"], end["month"], end["day"])
    start_date = end_date - datetime.timedelta(days=days)
    tz = {"id": "America/Los_Angeles"}
    spec = {
        "aggregationPeriod": "DAILY",
        "startTime": {"year": start_date.year, "month": start_date.month, "day": start_date.day, "timeZone": tz},
        "endTime": {"year": end_date.year, "month": end_date.month, "day": end_date.day, "timeZone": tz},
    }
    rows, token = [], None
    while True:
        body = {"timelineSpec": spec, "dimensions": ["appState", "deviceRamBucket"],
                "metrics": [metric, "distinctUsers"], "pageSize": 10000}
        if token:
            body["pageToken"] = token
        answer = call(session, "POST", f"{API}/{name}:query", body)
        rows += answer.get("rows", [])
        token = answer.get("nextPageToken")
        if not token:
            break
    return end_date, rows


def summarize(rows, metric):
    worst = {}
    for row in rows:
        dims = {d["dimension"]: d.get("stringValue") or d.get("int64Value") for d in row.get("dimensions", [])}
        values = {m["metric"]: float(m.get("decimalValue", {}).get("value", 0)) for m in row.get("metrics", [])}
        key = (state_key(dims.get("appState")), int(dims.get("deviceRamBucket") or 0))
        value = values.get(metric, 0.0)
        users = values.get("distinctUsers", 0.0)
        best = worst.get(key)
        if best is None or value > best[0]:
            worst[key] = (value, users)
    return worst


def ram_gb(bucket_mb):
    return round(bucket_mb / 1024) if bucket_mb > 64 else bucket_mb


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--package", required=True)
    parser.add_argument("--days", type=int, default=28)
    args = parser.parse_args()
    info = os.environ.get("PLAY_SERVICE_ACCOUNT_JSON")
    if not info:
        fail("PLAY_SERVICE_ACCOUNT_JSON is not set.")
    credentials = service_account.Credentials.from_service_account_info(json.loads(info), scopes=[SCOPE])
    session = AuthorizedSession(credentials)

    lines = ["| Metric | App state | RAM | Worst daily P90 | Users that day | Limit |", "|---|---|---|---|---|---|"]
    over = 0
    for metric_set, metric, limits in (
        ("anonRssAndSwapMemoryUsageMetricSet", "anonRssAndSwapMemoryUsageP90", "anon"),
        ("bitmapMemoryUsageMetricSet", "bitmapMemoryUsageP90", "bitmap"),
    ):
        end_date, rows = query(session, args.package, metric_set, metric, args.days)
        if end_date is None or not rows:
            lines.append(f"| {metric} | - | - | no data yet | - | - |")
            continue
        for (state, bucket), (value, users) in sorted(summarize(rows, metric).items()):
            gb = ram_gb(bucket)
            limit = ANON_LIMIT.get(gb, {}).get(state) if limits == "anon" else BITMAP_LIMIT.get(state)
            flag = ""
            if limit is not None and value > limit:
                flag, over = " ⚠️", over + 1
            limit_text = f"{limit:.0f} MB" if limit is not None else "n/a"
            lines.append(f"| {metric} | {state} | {gb} GB | {value:.0f} MB{flag} | {users:.0f} | {limit_text} |")
        lines.append(f"| {metric} | data up to {end_date} | | | | |")
    print("\n".join(lines))
    print(f"\nOver the limit: {over}")


if __name__ == "__main__":
    main()
