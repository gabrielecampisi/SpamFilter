#!/usr/bin/env python3
"""Estrae gli URL dall'APK di CallFilter (o da un APK qualsiasi).

Uso:
    python3 tools/extract_callfilter_urls.py callfilter.apk
    python3 tools/extract_callfilter_urls.py            # scarica l'APK dal telefono via adb
    python3 tools/extract_callfilter_urls.py callfilter.apk --host callfilter
    python3 tools/extract_callfilter_urls.py callfilter.apk --json urls.json

Lo script legge lo zip dell'APK (dex, xml, risorse, asset) e cerca stringhe
http:// e https://. Non serve nessuna libreria esterna.
"""

import argparse
import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile
from collections import defaultdict
from urllib.parse import urlparse

PACKAGE = "callfilter.app"
MAX_ENTRY_BYTES = 128 * 1024 * 1024

# URL ASCII dentro dati binari o testo.
URL_RE = re.compile(rb"https?://[A-Za-z0-9._~:/?#\[\]@!$&'()*+,;=%-]+")
# Caratteri finali che di solito non fanno parte dell'URL.
TRAILING = ".,;:!?)'\"\\]}<>\u00bb"

# Schemi e host di sistema Android: di solito non utili.
NOISE_HOSTS = {
    "schemas.android.com",
    "www.w3.org",
    "xml.org",
    "ns.adobe.com",
    "apache.org",
    "example.com",
    "localhost",
}


def find_adb() -> str:
    env = os.environ.get("ADB")
    if env and os.path.isfile(env):
        return env
    which = shutil.which("adb")
    if which:
        return which
    home = os.path.expanduser("~")
    for rel in (
        "Library/Android/sdk/platform-tools/adb",
        "Android/Sdk/platform-tools/adb",
    ):
        p = os.path.join(home, rel)
        if os.path.isfile(p):
            return p
    sys.exit("adb non trovato. Passa il percorso dell'APK come argomento.")


def pull_apk() -> str:
    adb = find_adb()
    res = subprocess.run(
        [adb, "shell", "pm", "path", PACKAGE],
        capture_output=True, text=True,
    )
    if res.returncode != 0 or "package:" not in res.stdout:
        sys.exit("App non trovata sul telefono:\n" + (res.stderr or res.stdout))
    remote = res.stdout.strip().splitlines()[0].replace("package:", "").strip()
    tmp_dir = tempfile.mkdtemp(prefix="cf_apk_")
    local = os.path.join(tmp_dir, os.path.basename(remote))
    print(f"Scarico {remote} dal telefono...", file=sys.stderr)
    r = subprocess.run([adb, "pull", remote, local])
    if r.returncode != 0 or not os.path.isfile(local):
        sys.exit("Download dell'APK non riuscito.")
    return local


def clean_url(raw: bytes) -> str:
    s = raw.decode("utf-8", errors="ignore")
    while s and s[-1] in TRAILING:
        s = s[:-1]
    return s


def extract(apk_path: str):
    """Restituisce dict: url -> set di nomi file interni all'APK."""
    found = defaultdict(set)
    with zipfile.ZipFile(apk_path) as zf:
        for info in zf.infolist():
            if info.is_dir():
                continue
            if info.file_size > MAX_ENTRY_BYTES:
                continue
            try:
                data = zf.read(info)
            except (OSError, zipfile.BadZipFile):
                continue
            for m in URL_RE.finditer(data):
                url = clean_url(m.group(0))
                parsed = urlparse(url)
                if not parsed.netloc:
                    continue
                found[url].add(info.filename)
    return found


def is_noise(url: str) -> bool:
    host = urlparse(url).netloc.lower()
    if host in NOISE_HOSTS or host.endswith(".w3.org"):
        return True
    if "@" in host:  # email dentro un URL finto
        return True
    return False


def main() -> int:
    ap = argparse.ArgumentParser(
        description="Estrae gli URL dall'APK di CallFilter."
    )
    ap.add_argument(
        "apk", nargs="?",
        help="Percorso dell'APK. Se manca, lo scarica dal telefono con adb.",
    )
    ap.add_argument(
        "--host", action="append", default=[],
        help="Mostra solo gli URL il cui host contiene questo testo (ripetibile).",
    )
    ap.add_argument(
        "--all", action="store_true",
        help="Mostra anche gli URL di sistema (schemi Android, w3.org, ...).",
    )
    ap.add_argument(
        "--json", metavar="FILE",
        help="Salva il risultato in un file JSON.",
    )
    args = ap.parse_args()

    apk = args.apk or pull_apk()
    if not os.path.isfile(apk):
        sys.exit(f"File non trovato: {apk}")

    found = extract(apk)
    hosts_filter = [h.lower() for h in args.host]

    rows = []
    for url, files in found.items():
        if not args.all and is_noise(url):
            continue
        host = urlparse(url).netloc.lower()
        if hosts_filter and not any(h in host for h in hosts_filter):
            continue
        rows.append((host, url, sorted(files)))

    rows.sort()
    by_host = defaultdict(list)
    for host, url, files in rows:
        by_host[host].append((url, files))

    print(f"APK: {apk}")
    print(f"URL trovati: {len(rows)} in {len(by_host)} host\n")
    for host in sorted(by_host):
        print(f"[{host}]")
        for url, files in by_host[host]:
            where = ", ".join(files[:3])
            more = f" (+{len(files) - 3})" if len(files) > 3 else ""
            print(f"  {url}  <- {where}{more}")
        print()

    if args.json:
        out = [
            {"url": url, "host": host, "files": files}
            for host, url, files in rows
        ]
        with open(args.json, "w", encoding="utf-8") as fh:
            json.dump(out, fh, indent=2, ensure_ascii=False)
        print(f"Salvati {len(out)} URL in {args.json}")

    return 0


if __name__ == "__main__":
    sys.exit(main())
