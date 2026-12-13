from pathlib import Path
import os, zipfile
lines = ["## APK sizes", "", "| APK | Download MiB | DEX compressed MiB | Native compressed MiB |", "|---|---:|---:|---:|"]
for path in sorted(Path("app/build/outputs/apk/release").glob("*.apk")):
    with zipfile.ZipFile(path) as archive:
        items = archive.infolist()
        dex = sum(i.compress_size for i in items if i.filename.endswith(".dex"))
        native = sum(i.compress_size for i in items if i.filename.startswith("lib/"))
    lines.append(f"| {path.name} | {path.stat().st_size / 1048576:.2f} | {dex / 1048576:.2f} | {native / 1048576:.2f} |")
report = "\n".join(lines) + "\n"
print(report)
if os.environ.get("GITHUB_STEP_SUMMARY"):
    with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as output:
        output.write(report)
