#!/usr/bin/env python3
"""Probe autoeq.app + AutoEq data endpoints for the Inami "Browse AutoEq" flow.

Checks, in order:
  1. does autoeq.app answer, and which hosts/api bases does its bundle reference
  2. is there a JSON search index of measurements
  3. can we fetch a ParametricEQ.txt for a known headphone
  4. what is the cheapest way to build an offline-searchable index

Run: python tools/autoeq_probe.py
"""

from __future__ import annotations

import json
import re
import sys
import urllib.error
import urllib.parse
import urllib.request

UA = "InamiAutoEqProbe/1.0 (+https://github.com/tanos/inami)"
TIMEOUT = 25
KNOWN_DEVICE = "Sennheiser HD 600"
KNOWN_RIG = "oratory1990"
KNOWN_FORM = "over-ear"

RESULTS = []


def fetch(url: str, method: str = "GET", headers: dict | None = None) -> tuple[int, bytes, dict]:
    request = urllib.request.Request(url, method=method)
    request.add_header("User-Agent", UA)
    for key, value in (headers or {}).items():
        request.add_header(key, value)
    try:
        with urllib.request.urlopen(request, timeout=TIMEOUT) as response:
            return response.status, response.read(), dict(response.headers)
    except urllib.error.HTTPError as error:
        return error.code, error.read()[:4000], dict(error.headers)
    except Exception as error:  # noqa: BLE001 - probe reports everything
        return -1, str(error).encode(), {}


def report(name: str, ok: bool, detail: str) -> None:
    RESULTS.append((ok, name, detail))
    print(f"[{'PASS' if ok else 'FAIL'}] {name}: {detail}")


def probe_site() -> str | None:
    status, body, _ = fetch("https://autoeq.app/")
    if status != 200:
        report("autoeq.app HTML", False, f"status {status}")
        return None
    html = body.decode("utf-8", "replace")
    report("autoeq.app HTML", True, f"{len(html)} bytes")

    hosts = sorted(set(re.findall(r"https?://[a-zA-Z0-9.\-]+", html)))
    interesting = [h for h in hosts if any(k in h for k in ("autoeq", "github", "jsdelivr", "supabase", "vercel", "api"))]
    print("        hosts referenced:", ", ".join(interesting[:12]) or "(none)")

    scripts = re.findall(r'src="([^"]+\.js[^"]*)"', html)
    print(f"        script tags: {len(scripts)}")
    for script in scripts[:12]:
        url = urllib.parse.urljoin("https://autoeq.app/", script)
        code, bundle, _ = fetch(url)
        if code != 200:
            continue
        text = bundle.decode("utf-8", "replace")
        hits = sorted(set(re.findall(r"(?:https?://[a-zA-Z0-9.\-/]+|[\"'`]/[a-zA-Z0-9._\-/]*api[a-zA-Z0-9._\-/]*)[\"'`]", text)))
        if hits:
            print(f"        {script}: " + ", ".join(h.replace('"', "").replace("'", "").replace("`", "") for h in hits[:14]))
        for match in sorted(set(re.findall(r"[\"'`]([^\"'`]*\.(?:json|csv|txt))[\"'`]", text)))[:14]:
            if "results" in match or "measurement" in match or "headphone" in match:
                print(f"          asset ref: {match}")
        if "api" in text.lower() and any(k in text for k in ("measurements", "headphones")):
            for snippet in re.findall(r".{60}(?:measurements|headphones).{60}", text)[:6]:
                print(f"          snippet: …{snippet}…")
    return html


def probe_json_indexes() -> dict | None:
    candidates = [
        "https://autoeq.app/api/measurements",
        "https://autoeq.app/api/headphones",
        "https://autoeq.app/api/devices",
        "https://autoeq.app/data/measurements.json",
        "https://autoeq.app/measurements.json",
        "https://autoeq.app/api/measurements/index.json",
        "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/README.md",
    ]
    for url in candidates:
        status, body, headers = fetch(url)
        ctype = headers.get("Content-Type", "")
        if status == 200 and body:
            preview = body[:160].decode("utf-8", "replace").replace("\n", " ")
            report(f"index {url}", True, f"status 200, {ctype.split(';')[0]}, {len(body)}B, starts: {preview[:110]!r}")
            if "json" in ctype or body.lstrip().startswith((b"[", b"{")):
                try:
                    return {"url": url, "payload": json.loads(body)}
                except json.JSONDecodeError:
                    pass
        else:
            report(f"index {url}", False, f"status {status}")
    return None


def probe_github_tree() -> list[str] | None:
    url = "https://api.github.com/repos/jaakkopasanen/AutoEq/git/trees/master?recursive=1"
    status, body, _ = fetch(url, headers={"Accept": "application/vnd.github+json"})
    if status != 200:
        report("github tree", False, f"status {status}")
        return None
    tree = json.loads(body).get("tree", [])
    parametric = [item["path"] for item in tree if item["path"].endswith("ParametricEQ.txt")]
    report("github tree", True, f"{len(tree)} entries, {len(parametric)} ParametricEQ.txt files")
    return parametric


def probe_download(parametric: list[str] | None) -> None:
    slug = urllib.parse.quote(f"{KNOWN_RIG}/{KNOWN_FORM}/{KNOWN_DEVICE}")
    guesses = [
        f"https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/{slug}/{urllib.parse.quote(KNOWN_DEVICE)}%20ParametricEQ.txt",
        f"https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results/{slug}/ParametricEQ.txt",
        f"https://cdn.jsdelivr.net/gh/jaakkopasanen/AutoEq@master/results/{slug}/{urllib.parse.quote(KNOWN_DEVICE)}%20ParametricEQ.txt",
    ]
    if parametric:
        match = next((p for p in parametric if KNOWN_DEVICE in p and KNOWN_RIG in p), None)
        if match:
            guesses.insert(0, f"https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/{urllib.parse.quote(match)}")
    for url in guesses:
        status, body, _ = fetch(url)
        if status == 200:
            text = body.decode("utf-8", "replace")
            filters = text.count("Filter")
            report(f"ParametricEQ {url[:96]}", True, f"{len(body)}B, {filters} filters")
            print("        first lines:", " | ".join(text.splitlines()[:3]))
            return
        report(f"ParametricEQ {url[:96]}", False, f"status {status}")
    # Last resort: search a small slice of the tree for the device.
    if parametric:
        near = [p for p in parametric if "HD 600" in p][:5]
        print("        tree candidates for 'HD 600':", *near, sep="\n          ")


def probe_measurement_csv() -> None:
    url = ("https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/measurements/"
           f"{KNOWN_RIG}/data/{KNOWN_FORM}/{urllib.parse.quote(KNOWN_DEVICE)}.csv")
    status, body, _ = fetch(url)
    report("measurement CSV", status == 200, f"status {status}, {len(body)}B")


def main() -> int:
    print("AutoEq feasibility probe\n" + "=" * 60)
    probe_site()
    index = probe_json_indexes()
    if index:
        payload = index["payload"]
        shape = type(payload).__name__
        keys = list(payload)[:8] if isinstance(payload, dict) else f"len={len(payload)}"
        print(f"        index shape: {shape} {keys}")
        if isinstance(payload, dict):
            first = next(iter(payload.items()), None)
            if first:
                print(f"        sample entry: {first[0]!r} -> {str(first[1])[:200]}")
    tree = probe_github_tree()
    probe_download(tree)
    probe_measurement_csv()
    ok = sum(1 for passed, _, _ in RESULTS if passed)
    print("=" * 60)
    print(f"{ok}/{len(RESULTS)} checks passed")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
