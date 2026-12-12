#!/usr/bin/env python3
"""Pobiera AAR/JAR zaleznosci Google Mobile Ads SDK + UMP (rekurencyjnie z POM).
Wynik: build-manual/ads-deps/*.aar|jar + deps.txt (lista artefaktow).
Uzywane przez build-manual/build.sh, bo Gradle nie dziala w srodowisku Muse;
w GitHub Actions/Android Studio te same zaleznosci pobiera Gradle."""
import os, re, sys, urllib.request, xml.etree.ElementTree as ET

ROOT = os.path.join(os.path.dirname(__file__), "..", "build-manual", "ads-deps")
os.makedirs(ROOT, exist_ok=True)
REPOS = ["https://dl.google.com/dl/android/maven2", "https://repo.maven.apache.org/maven2"]
NS = {"m": "http://maven.apache.org/POM/4.0.0"}

WANTED = [
    ("com.google.android.gms", "play-services-ads", "25.5.0"),
    ("com.google.android.ump", "user-messaging-platform", "4.0.0"),
    # Start.io (glowne zrodlo reklam w APK z GitHuba, AdMob jako fallback).
    ("com.startapp", "inapp-sdk", "5.5.2"),
]

def fetch(url):
    req = urllib.request.Request(url, headers={"User-Agent": "zyskflip-build"})
    with urllib.request.urlopen(req, timeout=60) as r:
        return r.read()

def path_of(g, a, v, ext):
    return f"{g.replace('.', '/')}/{a}/{v}/{a}-{v}.{ext}"

def ver_key(v):
    parts=[]
    for x in v.replace('-','.').split('.'):
        parts.append((0,int(x),'') if x.isdigit() else (1,0,x))
    return parts

seen = {}
queue = list(WANTED)
while queue:
    g, a, v = queue.pop(0)
    key = (g, a)
    if key in seen and ver_key(seen[key][0]) >= ver_key(v):
        continue
    # pobierz POM z pierwszego repo, ktore go ma
    pom_cache = os.path.join(ROOT, "poms", f"{a}-{v}.pom")
    os.makedirs(os.path.dirname(pom_cache), exist_ok=True)
    pom = None
    if os.path.exists(pom_cache):
        pom = open(pom_cache, "rb").read()
    else:
        for repo in REPOS:
            try:
                pom = fetch(f"{repo}/{path_of(g, a, v, 'pom')}")
                break
            except Exception:
                continue
        if pom is not None:
            open(pom_cache, "wb").write(pom)
    if pom is None:
        print(f"BRAK POM: {g}:{a}:{v}", file=sys.stderr)
        continue
    root = ET.fromstring(pom)
    packaging = root.findtext("m:packaging", "jar", NS) or "jar"
    ext = "aar" if packaging == "aar" else "jar"
    seen[key] = (v, ext)
    # zaleznosci compile/runtime
    props = {}
    props_el = root.find("m:properties", NS)
    if props_el is not None:
        for child in props_el:
            props[child.tag.split("}")[-1]] = child.text or ""
    for dep in root.findall(".//m:dependencies/m:dependency", NS):
        dg = dep.findtext("m:groupId", "", NS)
        da = dep.findtext("m:artifactId", "", NS)
        dv = dep.findtext("m:version", "", NS)
        scope = dep.findtext("m:scope", "compile", NS)
        optional = dep.findtext("m:optional", "false", NS)
        if scope in ("test", "provided") or optional == "true":
            continue
        dv = re.sub(r"\$\{([^}]+)\}", lambda m: props.get(m.group(1), ""), dv)
        dv = dv.strip("[]()").split(",")[0]
        if dg and da and dv:
            queue.append((dg, da, dv))

lines = []
for (g, a), (v, ext) in sorted(seen.items()):
    fname = f"{a}-{v}.{ext}"
    dest = os.path.join(ROOT, fname)
    if not os.path.exists(dest):
        data = None
        for repo in REPOS:
            try:
                data = fetch(f"{repo}/{path_of(g, a, v, ext)}")
                break
            except Exception:
                continue
        if data is None:
            print(f"POMIJAM (brak artefaktu, prawdopodobnie tylko POM): {g}:{a}:{v}.{ext}",
                  file=sys.stderr)
            continue
        with open(dest, "wb") as f:
            f.write(data)
    lines.append(f"{g}:{a}:{v}:{ext}")
    print(f"{fname} {os.path.getsize(dest)} B")

with open(os.path.join(ROOT, "deps.txt"), "w") as f:
    f.write("\n".join(lines) + "\n")
print(f"RAZEM {len(lines)} artefaktow")
