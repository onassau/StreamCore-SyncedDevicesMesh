#!/usr/bin/env python3
"""Keeps the version numbers, badges and pictures of the documentation right.

python3 tools/docs-check.py           fails when a README, a badge or a link is out of date (CI runs this)
python3 tools/docs-check.py --write   writes the badges and the version tables from docs/versions.json

docs/versions.json is the only place to change. StreamCore keeps the last signed release and the development version of
every app. An add-on keeps both for itself, and only the last signed release of the other apps. The development version
of this app must be the one in app/build.gradle.kts. An app that was never released has "release": null. This script is the same
in the four repositories.

What it keeps: at the top of the README the table of this app alone (between <!-- version --> marks), with the stable and the
development version, the download and the heading in CHANGELOG.md; the table of all apps (between <!-- versions --> marks) in
docs/guide/installation.md. Every page of docs/ must be reachable from the README, so nothing lies around loose.
docs/compatibility.md in StreamCore says up to which builds it was checked; the add-ons link to it.
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
GITHUB = "https://github.com/onassau"
OWN = {
    "en": ("Stable", "In development", "Branch", "Version", "Get it", "What’s new", "Download the app", "Test build", "Changes in v{}", "not published yet"),
    "nl": ("Stabiel", "In ontwikkeling", "Branch", "Versie", "Ophalen", "Wat is er nieuw", "Download de app", "Testversie", "Wijzigingen in v{}", "nog niet gepubliceerd"),
}
WORDS = {
    "en": ("App", "Signed release", "Development version", "Test build", "latest from develop", "Release", "Development", "not yet"),
    "nl": ("App", "Ondertekende release", "Ontwikkelversie", "Testbuild", "nieuwste van develop", "Release", "Development", "nog niet"),
}
CORE = "nl.streamcore"
MATRIX = "docs/compatibility.md"
ELSEWHERE = {"en": "see its develop branch", "nl": "zie de develop-branch"}
TABLE = re.compile(r"<!-- versions -->\n.*?<!-- /versions -->", re.S)
VERSION = re.compile(r"<!-- version -->\n.*?<!-- /version -->", re.S)
INSTALL = "docs/guide/installation.md"
problems = []


def readmes():
    return [(ROOT / "README.md", "en")] + [(p, "nl") for p in [ROOT / "docs/nl/README.md"] if p.exists()]


def badge(label, version, build, color):
    value = f"v{version} · build {build}"
    a, b = round(len(label) * 6.7 + 12), round(len(value) * 6.4 + 12)
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{a + b}" height="20" role="img" aria-label="{label}: {value}"><title>{label}: {value}</title>'
            f'<clipPath id="r"><rect width="{a + b}" height="20" rx="3"/></clipPath><g clip-path="url(#r)"><rect width="{a}" height="20" fill="#41464b"/><rect x="{a}" width="{b}" height="20" fill="{color}"/></g>'
            f'<g fill="#fff" font-family="Verdana,Arial,sans-serif" font-size="11" text-anchor="middle"><text x="{a / 2:g}" y="14">{label}</text><text x="{a + b / 2:g}" y="14">{value}</text></g></svg>\n')


def table(apps, language):
    w = WORDS[language]
    rows = [f"| {w[0]} | {w[1]} | {w[2]} | {w[3]} |", "| --- | --- | --- | --- |"]
    for a in apps:
        url = f"{GITHUB}/{a['repository']}"
        release = "[v{0} (build {1})]({2}/releases/tag/v{0})".format(*a["release"], url) if a["release"] else w[7]
        development = "**v{} (build {})**".format(*a["development"]) if "development" in a else f"[{ELSEWHERE[language]}]({url}/tree/develop#readme)"
        rows.append(f"| [{a['name']}]({url}/tree/develop) | {release} | {development} | [{w[4]}]({url}/actions/workflows/android.yml?query=branch%3Adevelop+is%3Asuccess) |")
    return "<!-- versions -->\n" + "\n".join(rows) + "\n<!-- /versions -->"


def anchor(title):
    words = re.sub(r"\[([^]]*)\]\([^)]*\)", r"\1", title).strip().lower()
    return re.sub(r"[^\w\- ]", "", words).replace(" ", "-")


def version(own, path, language):
    """This app alone: what is stable, what is being built, where to get it and what changed."""
    w, url = OWN[language], f"{GITHUB}/{own['repository']}"
    log = path.parent / "CHANGELOG.md"
    titles = re.findall(r"^## (v.*)", log.read_text(encoding="utf-8"), re.M) if log.exists() else []

    def news(number):
        title = next((t for t in titles if re.match(rf"v{re.escape(number)}(?![\w.])", t)), None)
        if title is None:
            problems.append(f"{log.relative_to(ROOT)}: no heading for v{number}")
        return f"[{w[8].format(number)}](CHANGELOG.md#{anchor(title or '')})"
    stable, coming = own["release"], own["development"]
    rows = [f"| | {w[0]} | {w[1]} |", "| --- | --- | --- |",
            f"| {w[2]} | [`main`]({url}/tree/main) | [`develop`]({url}/tree/develop) |",
            f"| {w[3]} | " + (f"**v{stable[0]}** (build {stable[1]})" if stable else w[9]) + f" | **v{coming[0]}** (build {coming[1]}) |",
            f"| {w[4]} | " + (f"[**{w[6]}**]({url}/releases/tag/v{stable[0]})" if stable else "–") + f" | [{w[7]}]({url}/actions/workflows/android.yml?query=branch%3Adevelop+is%3Asuccess) |",
            f"| {w[5]} | " + (news(stable[0]) if stable else "–") + f" | {news(coming[0])} |"]
    return "<!-- version -->\n" + "\n".join(rows) + "\n<!-- /version -->"


def reachable():
    """A handbook, not a pile of files: every page can be reached from the README by following links."""
    seen, todo = set(), [ROOT / "README.md"]
    while todo:
        page = todo.pop()
        if page in seen or not page.exists():
            continue
        seen.add(page)
        for target in re.findall(r"\]\(([^)\s#]+)[^)]*\)", page.read_text(encoding="utf-8")):
            if not re.match(r"[a-z]+:", target) and target.endswith(".md"):
                todo.append((page.parent / target).resolve())
    for page in sorted((ROOT / "docs").rglob("*.md")):
        if page not in seen:
            problems.append(f"{page.relative_to(ROOT)}: no page links to it")
        if "# TODO" in page.read_text(encoding="utf-8"):
            problems.append(f"{page.relative_to(ROOT)}: not finished")


def anchors(path):
    found = set()
    for line in re.sub(r"```.*?```", "", path.read_text(encoding="utf-8"), flags=re.S).splitlines():
        m = re.match(r"#{1,6}\s+(.*)", line)
        if m:
            found.add(anchor(m[1]))
        found.update(re.findall(r'<a (?:id|name)="([^"]+)"', line))
    return found


def links(path):
    if not path.exists():
        problems.append(f"{path.relative_to(ROOT)} is missing")
        return
    text = re.sub(r"```.*?```", "", path.read_text(encoding="utf-8"), flags=re.S)
    for target in re.findall(r'\]\(([^)\s]+)\)', text) + re.findall(r'(?:src|href)="([^"]+)"', text):
        if re.match(r"[a-z]+:", target):
            continue
        name, _, part = target.partition("#")
        file = (path.parent / name).resolve() if name else path
        if not file.exists():
            problems.append(f"{path.relative_to(ROOT)}: {target} does not exist")
        elif part and file.suffix == ".md" and part not in anchors(file):
            problems.append(f"{path.relative_to(ROOT)}: {target} has no such heading")


def pictures(path):
    """Every section of a README, and every page with a panel, shows the app, says it in a few words and explains itself with a drawing."""
    text, name = path.read_text(encoding="utf-8"), path.relative_to(ROOT)
    if path.name != "README.md":
        if "showcase/" in text and "diagrams/" not in text:
            problems.append(f"{name}: a panel without a drawing")
        return
    for part in re.split(r"(?=<img src=\"[^\"]*showcase/)", text)[1:]:
        panel = re.search(r'src="([^"]+)"', part)[1]
        if "hero" not in panel and "diagrams/tour/" not in part.split("\n## ")[0]:
            problems.append(f"{name}: the section with {panel} has no drawing from docs/diagrams/tour")
    for before, title in re.findall(r"([^\n]*)\n\n### ([^\n]+)", text):
        if "showcase/" not in before:
            problems.append(f"{name}: no panel above the section {title}")


def matrix(apps, own):
    """The overview in StreamCore was looked at for every newer build; the add-ons only link to it."""
    if own["package"] != CORE:
        for a in apps:
            if a is not own and "development" in a:
                problems.append(f"docs/versions.json: name only the signed release of {a['name']}; its development version is in its own repository")
        if f"{GITHUB}/StreamCore/blob/develop/{MATRIX}" not in (ROOT / "README.md").read_text(encoding="utf-8"):
            problems.append(f"README.md: no link to {MATRIX} of StreamCore")
        return
    line = next((x for x in (ROOT / MATRIX).read_text(encoding="utf-8").splitlines() if x.startswith("**Checked up to:**")), "")
    for a in apps:
        newest = max((a["release"] or [None, 0])[1], a["development"][1])
        if f"{a['name']} build {newest} " not in line.replace(".", " "):
            problems.append(f"{MATRIX}: not checked up to {a['name']} build {newest}; look at the contract, then update the page")
    for path, _ in readmes():
        if "compatibility.md" not in path.read_text(encoding="utf-8"):
            problems.append(f"{path.relative_to(ROOT)}: no link to {MATRIX}")


def main():
    write = "--write" in sys.argv
    apps = json.loads((ROOT / "docs/versions.json").read_text(encoding="utf-8"))["apps"]
    gradle = (ROOT / "app/build.gradle.kts").read_text(encoding="utf-8")
    package = re.search(r'applicationId\s*=\s*"([^"]+)"', gradle)[1]
    own = next(a for a in apps if a["package"] == package)
    built = [re.search(r'versionName\s*=\s*"([^"]+)"', gradle)[1], int(re.search(r"versionCode\s*=\s*(\d+)", gradle)[1])]
    if own["development"] != built:
        problems.append(f"docs/versions.json says {own['development']}, app/build.gradle.kts says {built}")
    matrix(apps, own)
    wanted = {ROOT / "docs/badges/development.svg": badge("Development", *own["development"], "#8a5a00")}
    if own["release"]:
        wanted[ROOT / "docs/badges/release.svg"] = badge("Release", *own["release"], "#28699c")
    for path, language in readmes():
        text = path.read_text(encoding="utf-8")
        if not VERSION.search(text):
            problems.append(f"{path.relative_to(ROOT)}: no version table")
            continue
        wanted[path] = VERSION.sub(lambda _: version(own, path, language), text)
        for kind in ("release", "development") if own["release"] else ("development",):
            if f"badges/{kind}.svg" not in text:
                problems.append(f"{path.relative_to(ROOT)}: no {kind} badge")
        if own["release"] and f"{GITHUB}/{own['repository']}/releases/tag/v{own['release'][0]}" not in VERSION.sub("", text):
            problems.append(f"{path.relative_to(ROOT)}: no link to the signed release v{own['release'][0]}")
    for path, language in [(ROOT / INSTALL, "en"), (ROOT / "docs/nl/handleiding.md", "nl")]:
        if path.exists() and TABLE.search(path.read_text(encoding="utf-8")):
            wanted[path] = TABLE.sub(lambda _: table(apps, language), path.read_text(encoding="utf-8"))
        elif language == "en":
            problems.append(f"{INSTALL}: no table with the versions of all apps")
    for path, text in wanted.items():
        if write:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, encoding="utf-8")
        elif not path.exists() or path.read_text(encoding="utf-8") != text:
            problems.append(f"{path.relative_to(ROOT)} is out of date; run python3 tools/docs-check.py --write")
    for path, _ in readmes():
        pictures(path)
    for path in [ROOT / "README.md", ROOT / "CHANGELOG.md", *sorted((ROOT / "docs").rglob("*.md"))]:
        links(path)
        if path.name != "README.md":
            pictures(path)
    reachable()
    print("\n".join(problems) or f"Documentation is right for {own['name']} v{built[0]} (build {built[1]})")
    return bool(problems)


if __name__ == "__main__":
    sys.exit(main())
