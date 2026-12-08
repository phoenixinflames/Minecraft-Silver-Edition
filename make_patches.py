"""Turns your edits to Minecraft's files under src/net/minecraft into patches/mcplus (run after editing them).

Compares each file with build/base-src (made by setup.py). Files you add there are your own: add them to
.gitignore's list (with a leading !) so git tracks them. Text resources work the same way, against Mojang's jar.
"""
import difflib, os, shutil, zipfile

ROOT = os.path.dirname(os.path.abspath(__file__))
BASE = os.path.join(ROOT, "build", "base-src")
PATCHES = os.path.join(ROOT, "patches", "mcplus")


def lf(b):
    return b.replace(b"\r\n", b"\n")


def udiff(path, old, new):
    a = lf(old).decode("utf-8").splitlines(keepends=True)
    b = lf(new).decode("utf-8").splitlines(keepends=True)
    if a == b:
        return None
    return "".join(l if l.endswith("\n") else l + "\n\ No newline at end of file\n"
                   for l in difflib.unified_diff(a, b, "a/" + path, "b/" + path, n=3)).encode("utf-8")


def main():
    if not os.path.exists(os.path.join(BASE, "base.ok")):
        raise SystemExit("run setup.py first")
    deleted = {l.strip() for l in open(os.path.join(ROOT, "patches", "deleted.txt")) if l.strip()}
    shutil.rmtree(PATCHES, ignore_errors=True)
    n = 0
    for d, ds, fs in os.walk(os.path.join(BASE, "src")):
        for f in fs:
            rel = os.path.relpath(os.path.join(d, f), BASE).replace(os.sep, "/")
            mine = os.path.join(ROOT, rel)
            if rel in deleted or not os.path.exists(mine):
                continue
            p = udiff(rel, open(os.path.join(d, f), "rb").read(), open(mine, "rb").read())
            if p:
                out = os.path.join(PATCHES, rel + ".patch")
                os.makedirs(os.path.dirname(out), exist_ok=True)
                open(out, "wb").write(p)
                n += 1
    with zipfile.ZipFile(os.path.join(ROOT, "build", "minecraft-1.6.4-client.jar")) as z:
        for name in ("assets/minecraft/lang/en_US.lang",) + tuple(
                x for x in z.namelist() if x.endswith((".lang", ".txt", ".json", ".mcmeta")) and x != "assets/minecraft/lang/en_US.lang"):
            rel = "resources/" + name
            mine = os.path.join(ROOT, rel)
            if os.path.exists(mine):
                p = udiff(rel, z.read(name), open(mine, "rb").read())
                if p:
                    out = os.path.join(PATCHES, rel + ".patch")
                    os.makedirs(os.path.dirname(out), exist_ok=True)
                    open(out, "wb").write(p)
                    n += 1
    print("%d patches written to patches/mcplus" % n)


if __name__ == "__main__":
    main()
