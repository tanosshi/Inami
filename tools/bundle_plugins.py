"""Copies the sources and themes of the play plugin repository into the app, so there are always some to pick from.

    python tools/bundle_plugins.py [path to the website's public/repo/play]

Run it after the website's tools/build_repos.py changed that repository. BundledPluginsTest checks the result.
"""
import hashlib
import json
import pathlib
import re
import shutil
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
TARGET = ROOT / "core/data/src/main/assets/plugins"
OPTIONS = ROOT / "core/model/src/main/kotlin/com/tanos/inami/model/AppSettings.kt"


def website() -> pathlib.Path:
    for folder in ROOT.parents:
        candidate = folder / "Inami-web/public/repo/play"
        if candidate.is_dir():
            return candidate
    sys.exit("The website's folder isn't next to this one. Pass the path to its public/repo/play.")


def read(path: pathlib.Path) -> bytes:
    # The published files have LF line ends; a Windows checkout may not.
    return path.read_bytes().replace(b"\r\n", b"\n")


def known_options() -> set[str]:
    body = re.search(r"enum class MetadataEnricherOption \{(.*?)\}", OPTIONS.read_text(encoding="utf-8"), re.S)
    return set(re.findall(r"\w+", body.group(1)))


def main() -> None:
    source = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else website()
    index = json.loads(read(source / "index.json"))
    known = known_options()
    files = {}
    kept = []
    for plugin in index["plugins"]:
        content = read(source / plugin["path"])
        if hashlib.sha256(content).hexdigest() != plugin["sha256"]:
            sys.exit(f"{plugin['path']} doesn't match its hash in index.json. Run the website's tools/build_repos.py first.")
        unknown = set(json.loads(content).get("options", [])) - known
        if unknown:
            print(f"left out {plugin['id']}: this version of Inami has no {', '.join(sorted(unknown))}")
            continue
        files[plugin["path"]] = content
        kept.append(plugin)
    listing = json.dumps({**index, "plugins": kept}, ensure_ascii=False, indent=2) + "\n"
    files["index.json"] = listing.encode()

    shutil.rmtree(TARGET, ignore_errors=True)
    for path, content in files.items():
        target = TARGET / path
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(content)
    print(f"{len(files) - 1} plugins, {sum(map(len, files.values()))} bytes in {TARGET.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
