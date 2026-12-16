import json
import os
import re
from pathlib import Path


def gradle_property(name):
    for line in Path("gradle.properties").read_text(encoding="utf-8").splitlines():
        key, separator, value = line.partition("=")
        if separator and key.strip() == name:
            return value.strip()
    raise ValueError(f"Missing {name} in gradle.properties")


def main():
    event = json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text(encoding="utf-8"))
    release = event.get("release", event)
    version = gradle_property("mod_version")
    minecraft_version = gradle_property("minecraft_version")
    java_version = gradle_property("java_version")
    tag = release["tag_name"]
    if not re.search(rf"(?:^|[-_/])v?{re.escape(version)}$", tag):
        raise ValueError(f"Release tag {tag!r} does not match mod_version {version!r}")

    loaders_by_version = {
        "1.20.1": ["Forge", "NeoForge"],
        "1.21.1": ["NeoForge"],
    }
    if minecraft_version not in loaders_by_version:
        raise ValueError(f"Unsupported Minecraft version for publishing: {minecraft_version}")
    loaders = loaders_by_version[minecraft_version]

    display_name = f"BetterFusionReactor-{minecraft_version}-{version}"
    game_version_names = [minecraft_version, *loaders, "Client", "Server", f"Java {java_version}"]
    temp = Path(os.environ["RUNNER_TEMP"])
    outputs = {}

    if os.environ.get("TARGET") == "curseforge-update":
        file_id = os.environ.get("CURSEFORGE_FILE_ID", "").strip()
        if not re.fullmatch(r"[1-9][0-9]*", file_id):
            raise ValueError("A positive curseforge_file_id is required for a metadata update")
        update = {
            "fileID": int(file_id),
            "displayName": display_name,
            "gameVersionNames": game_version_names,
        }
        update_path = temp / "curseforge-update.json"
        update_path.write_text(json.dumps(update), encoding="utf-8")
        outputs["curseforge_update_metadata"] = update_path
    else:
        changelog = release.get("body") or ""
        if not changelog.strip():
            raise ValueError("GitHub release body is empty; add release notes before publishing")

        release_type = "release"
        if "alpha" in version.lower():
            release_type = "alpha"
        elif release.get("prerelease") or any(part in version.lower() for part in ("beta", "rc")):
            release_type = "beta"

        modrinth = {
            "project_id": "ZUDRV4lN",
            "name": release.get("name") or f"Better Fusion Reactor {version}",
            "version_number": version,
            "changelog": changelog,
            "dependencies": [],
            "game_versions": [minecraft_version],
            "version_type": release_type,
            "loaders": [loader.lower() for loader in loaders],
            "featured": False,
            "file_parts": ["file"],
            "primary_file": "file",
        }
        curseforge = {
            "changelog": changelog,
            "changelogType": "markdown",
            "displayName": display_name,
            "gameVersionNames": game_version_names,
            "releaseType": release_type,
        }

        modrinth_path = temp / "modrinth-release.json"
        modrinth_path.write_text(json.dumps(modrinth), encoding="utf-8")
        curseforge_path = temp / "curseforge-release.json"
        curseforge_path.write_text(json.dumps(curseforge), encoding="utf-8")
        outputs = {
            "jar": Path("build/libs", f"{display_name}.jar").resolve(),
            "java_version": java_version,
            "modrinth_metadata": modrinth_path,
            "curseforge_metadata": curseforge_path,
        }

    with Path(os.environ["GITHUB_OUTPUT"]).open("a", encoding="utf-8") as output:
        for key, value in outputs.items():
            output.write(f"{key}={value}\n")


if __name__ == "__main__":
    main()
