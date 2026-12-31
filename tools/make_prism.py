"""Builds the Prism Launcher release: dist/Minecraft-Silver-Edition.zip (no version in the name: the
GitHub release it is attached to says which; Prism names the imported instance after the zip)

Usage (after build.bat): python tools/make_prism.py [version] [--test "<extra JVM args>"] [--out <folder>] [--name "<instance name>"]
(--name: a test build as its own Prism instance, e.g. "Minecraft Silver Edition 1.6 test"; the zip is named after it)

The zip holds no Mojang code, and no Mojang assets except the Modern Textures pack (resources/mcplus):
  * Our compiled game is renamed back to Mojang's (obfuscated) names (tools/reobf, MCP 8.11 mappings
    in tools/mcp), then compared with a build of the untouched decompiled source (commit BASE).
    Classes we never touched are left out: the game uses Mojang's own. Classes we changed ship as
    binary patches against Mojang's jar (bsdiff), our own classes and resources ship as they are.
  * mcplus.boot.Boot is the main class: it finds the 1.6.4 client jar Prism downloads from Mojang,
    applies the patches in memory and starts the game.
  * Prism downloads Minecraft, LWJGL (on Linux Legacy Fabric's build) and Netty (Maven Central) itself. The Minecraft component is
    customised to ask for Java 21, which Prism then downloads (Mojang's runtime) on first launch.
"""
import hashlib, io, json, os, shutil, struct, subprocess, sys, urllib.request, zipfile, zlib

import bsdiff4.core  # pip install bsdiff4

root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
build = os.path.join(root, "build")
BASE = "4859533"  # the decompiled 1.6.4 source before any of our changes
JDK8 = os.environ.get("JDK8", r"C:\Program Files\Eclipse Adoptium\jdk-8.0.514.1-hotspot")
JAVAC, JAVA = os.path.join(JDK8, "bin", "javac"), os.path.join(JDK8, "bin", "java")
VANILLA_SHA1 = "1703704407101cf72bd88e68579e3696ce733ecd"
VANILLA_URL = "https://launcher.mojang.com/v1/objects/%s/client.jar" % VANILLA_SHA1
PATCHES = "mcplus-patches/"

args = sys.argv[1:]

def opt(flag, default):
    """The value after `flag` (taken out of args), or default."""
    if flag not in args:
        return default
    i = args.index(flag)
    value = args[i + 1]
    del args[i:i + 2]
    return value

test_args = opt("--test", "")
name = opt("--name", "Minecraft Silver Edition")
out_dir = opt("--out", os.path.join(root, "dist"))

def source_version():
    import re
    with open(os.path.join(root, "src", "mcplus", "Tweaks.java"), encoding="utf-8") as f:
        return re.search(r'VERSION = "([^"]+)"', f.read()).group(1)

version = args[0] if args else source_version()

# Every zip entry gets the same date and plain permissions: no local file times, owner or system details.
FIXED_DATE = (2013, 9, 19, 0, 0, 0)  # Minecraft 1.6.4's release

def put(z, name, data):
    if not isinstance(data, bytes):
        data = data.encode("utf-8")
    info = zipfile.ZipInfo(name, FIXED_DATE)
    info.compress_type = zipfile.ZIP_DEFLATED
    info.create_system = 0
    info.external_attr = 0
    z.writestr(info, data)

def put_file(z, path, name):
    with open(path, "rb") as f:
        put(z, name, f.read())

def run(*cmd):
    subprocess.run(cmd, check=True, cwd=root)

def load_dir(d, ext=".class"):
    r = {}
    for dp, ds, fs in os.walk(d):
        for f in fs:
            if f.endswith(ext) and f not in ("build.ok", "base.ok"):
                p = os.path.join(dp, f)
                r[os.path.relpath(p, d).replace(os.sep, "/")] = open(p, "rb").read()
    return r

def vanilla_jar():
    p = os.path.join(build, "minecraft-1.6.4-client.jar")
    if not os.path.exists(p):
        print("downloading the 1.6.4 client jar from Mojang")
        urllib.request.urlretrieve(VANILLA_URL, p)
    if hashlib.sha1(open(p, "rb").read()).hexdigest() != VANILLA_SHA1:
        os.remove(p)
        sys.exit("1.6.4 client jar has the wrong checksum")
    return p

def base_classes():
    """The untouched decompiled source, compiled the same way as ours (javac output is repeatable).
    In the public repository setup.py makes it (build/base-src/base.ok = "setup"); here it is commit BASE."""
    out = os.path.join(build, "base-classes")
    mark = os.path.join(out, "base.ok")
    src = os.path.join(build, "base-src")
    from_setup = os.path.exists(os.path.join(src, "base.ok")) and open(os.path.join(src, "base.ok")).read() == "setup"
    key = "setup" if from_setup else BASE
    if os.path.exists(mark) and open(mark).read() == key:
        return out
    shutil.rmtree(out, ignore_errors=True)
    os.makedirs(out)
    if not from_setup:
        shutil.rmtree(src, ignore_errors=True)
        os.makedirs(src)
        data = subprocess.run(["git", "archive", BASE, "src"], check=True, cwd=root, capture_output=True).stdout
        import tarfile
        tarfile.open(fileobj=io.BytesIO(data)).extractall(src)
    with open(os.path.join(build, "base-sources.txt"), "w") as f:
        for dp, ds, fs in os.walk(src):
            for fn in fs:
                if fn.endswith(".java"):
                    f.write('"%s"\n' % os.path.join(dp, fn).replace(os.sep, "/"))
    run(JAVAC, "-nowarn", "-encoding", "UTF-8", "-source", "1.8", "-target", "1.8", "-J-Xmx2G",
        "-cp", os.path.join(root, "lib", "*"), "-d", out, "@" + os.path.join(build, "base-sources.txt"))
    open(mark, "w").write(key)
    return out

def patch(old, new):
    """bsdiff blocks in our container (see mcplus.boot.Boot.Patch)."""
    ctrl, diff, extra = bsdiff4.core.diff(old, new)
    head = b"MCPATCH1" + struct.pack(">iIiiii", len(old), zlib.crc32(old), len(new), len(ctrl), len(diff), len(extra))
    p = head + ctrl + diff + extra
    if bspatch(old, p) != new:
        sys.exit("patch self-check failed")
    return p

def bspatch(old, p):
    """Python twin of Boot.Patch.apply, so every patch is checked before it ships."""
    n, cl, dl, el = struct.unpack(">iiii", p[16:32])
    c, d, x = 32, 32 + cl, 32 + cl + dl
    def off(o):
        v = int.from_bytes(p[o:o + 8], "little")
        return -(v & ~(1 << 63)) if v >> 63 else v
    out = bytearray()
    op = 0
    while len(out) < n:
        a, b, s = off(c), off(c + 8), off(c + 16)
        c += 24
        out += bytes((p[d + i] + (old[op + i] if 0 <= op + i < len(old) else 0)) & 255 for i in range(a))
        d += a
        op += a
        out += p[x:x + b]
        x += b
        op += s
    return bytes(out)

def game_jar():
    """Our classes, patches for the Minecraft classes/resources we changed, and our own resources."""
    if not os.path.exists(os.path.join(build, "classes", "build.ok")):
        sys.exit("run build.bat first")
    cp = os.pathsep.join([os.path.join(build, "tools"), os.path.join(root, "tools", "lib", "*")])
    os.makedirs(os.path.join(build, "tools"), exist_ok=True)
    run(JAVAC, "-nowarn", "-cp", os.path.join(root, "tools", "lib", "*"), "-d", os.path.join(build, "tools"),
        os.path.join(root, "tools", "reobf", "Reobf.java"))
    mcp = os.path.join(root, "tools", "mcp")
    for src, dst in ((base_classes(), "reobf-base"), (os.path.join(build, "classes"), "reobf-cur")):
        shutil.rmtree(os.path.join(build, dst), ignore_errors=True)
        run(JAVA, "-cp", cp, "Reobf", "remap", mcp, src, os.path.join(build, dst))
    base = load_dir(os.path.join(build, "reobf-base"))
    cur = load_dir(os.path.join(build, "reobf-cur"))
    vz = zipfile.ZipFile(vanilla_jar())
    van = {n: vz.read(n) for n in vz.namelist() if not n.endswith("/") and not n.startswith("META-INF/")}

    # classes we never touched aren't shipped: Mojang's own are used
    ship = {n for n, b in cur.items() if n not in van or base.get(n) != b}
    shipped = os.path.join(build, "shipped")
    while True:
        shutil.rmtree(shipped, ignore_errors=True)
        for n in ship:
            p = os.path.join(shipped, n)
            os.makedirs(os.path.dirname(p), exist_ok=True)
            open(p, "wb").write(cur[n])
        r = subprocess.run([JAVA, "-cp", cp, "Reobf", "verify", vanilla_jar(), shipped], cwd=root, capture_output=True, text=True)
        print(r.stdout.strip().splitlines()[-1])
        if r.returncode == 0:
            break
        missing = [l for l in r.stdout.splitlines() if l.startswith("MISSING")]
        more = {l[5:] + ".class" for l in r.stdout.splitlines() if l.startswith("NEED ")} - ship
        if missing or not more or not more <= set(cur):
            sys.exit(r.stdout)
        # a changed class reaches into a neighbour (private in Mojang's build), or the other way round
        print("also shipping", ", ".join(sorted(more)))
        ship |= more
    sys.path.insert(0, os.path.join(root, "tools"))
    import field_clash
    bad = field_clash.clashes(vanilla_jar(), shipped)
    if bad:
        sys.exit("fields that hide Mojang's after renaming (rename ours):\n" + "\n".join(bad))
    entries = {}
    npatch = nnew = 0
    for n in sorted(ship):
        if n in van:
            entries[PATCHES + n + ".patch"] = patch(van[n], cur[n])
            npatch += 1
        else:
            entries[n] = cur[n]
            nnew += 1
    nres = 0
    for n, b in sorted(load_dir(os.path.join(root, "resources"), "").items()):
        if n in van:
            if van[n] != b:
                entries[PATCHES + n + ".patch"] = patch(van[n], b)
                npatch += 1
        else:
            entries[n] = b
            nres += 1
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w", zipfile.ZIP_DEFLATED) as z:
        put(z, "META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\nMain-Class: mcplus.boot.Boot\r\n\r\n")
        for n in sorted(entries):
            put(z, n, entries[n])
    print("game jar: %d patches, %d own classes, %d own resources" % (npatch, nnew, nres))
    return buf.getvalue()

# Netty + QUIC for online hosting (e4mc), from Maven Central (QUIC's native part per system)
M = "https://repo1.maven.org/maven2/"
NETTY = [
    ("net.java.dev.jna:jna:5.14.0", None),  # (Windows calls: files dropped on the window)
    ("io.netty:netty-buffer:4.1.122.Final", None),
    ("io.netty:netty-codec:4.1.122.Final", None),
    ("io.netty:netty-common:4.1.122.Final", None),
    ("io.netty:netty-handler:4.1.122.Final", None),
    ("io.netty:netty-resolver:4.1.122.Final", None),
    ("io.netty:netty-transport:4.1.122.Final", None),
    ("io.netty:netty-transport-native-unix-common:4.1.122.Final", None),
    ("io.netty.incubator:netty-incubator-codec-classes-quic:0.0.73.Final", None),
    ("io.netty.incubator:netty-incubator-codec-native-quic:0.0.73.Final:windows-x86_64", "windows"),
    ("io.netty.incubator:netty-incubator-codec-native-quic:0.0.73.Final:linux-x86_64", "linux"),
    ("io.netty.incubator:netty-incubator-codec-native-quic:0.0.73.Final:linux-aarch_64", "linux"),
    ("io.netty.incubator:netty-incubator-codec-native-quic:0.0.73.Final:osx-x86_64", "osx"),
    ("io.netty.incubator:netty-incubator-codec-native-quic:0.0.73.Final:osx-aarch_64", "osx"),
]

def maven_lib(coord, osname):
    g, a, v = coord.split(":")[:3]
    cls = coord.split(":")[3] if coord.count(":") == 3 else None
    fn = "%s-%s%s.jar" % (a, v, "-" + cls if cls else "")
    path = "%s/%s/%s/%s" % (g.replace(".", "/"), a, v, fn)
    local = os.path.join(root, "lib", fn)
    cache = os.path.join(build, "maven", fn)
    if not os.path.exists(local) and not os.path.exists(cache):
        os.makedirs(os.path.dirname(cache), exist_ok=True)
        urllib.request.urlretrieve(M + path, cache)
    data = open(local if os.path.exists(local) else cache, "rb").read()
    sha1 = hashlib.sha1(data).hexdigest()
    if urllib.request.urlopen(M + path + ".sha1").read().decode().split()[0] != sha1:
        sys.exit(fn + " does not match Maven Central")
    lib = {"name": coord, "downloads": {"artifact": {"path": path, "sha1": sha1, "size": len(data), "url": M + path}}}
    if osname:
        lib["rules"] = [{"action": "allow", "os": {"name": osname}}]
    return lib

jar = game_jar()
jar_name = "minecraft-se-%s.jar" % version
pack = {
    "formatVersion": 1,
    "components": [
        {"uid": "org.lwjgl", "version": "2.9.4-nightly-20150209"},
        {"uid": "net.minecraft", "version": "1.6.4", "important": True},
        {"uid": "mcplus", "version": version, "cachedName": name},
    ],
}
component = {
    "formatVersion": 1,
    "uid": "mcplus",
    "name": name,
    "version": version,
    "order": 10,
    "mainClass": "mcplus.boot.Boot",
    # Java 21 (Mojang's runtime name for it is java-runtime-delta); 8 still works
    "compatibleJavaMajors": [21, 17, 25, 8],
    "compatibleJavaName": "java-runtime-delta",
    "libraries": [{"MMC-hint": "local", "MMC-filename": jar_name, "name": "mcplus:minecraft-se:%s" % version}]
        + [maven_lib(c, o) for c, o in NETTY],
}
def minecraft_component():
    """Prism's own 1.6.4 component, customised to ask for Java 21: Prism's Install Java dialog recommends
    what this component lists (Java 8 for 1.6.4), and automatic Java downloads use its runtime name."""
    p = os.path.join(build, "prism-mc-1.6.4.json")
    if not os.path.exists(p):
        urllib.request.urlretrieve("https://meta.prismlauncher.org/v1/net.minecraft/1.6.4.json", p)
    mc = json.load(open(p))
    assert mc["uid"] == "net.minecraft" and mc["version"] == "1.6.4" and mc["mainJar"]["downloads"]["artifact"]["sha1"] == VANILLA_SHA1
    mc["compatibleJavaMajors"] = [21]
    mc["compatibleJavaName"] = "java-runtime-delta"
    return mc

LF = "https://repo.legacyfabric.net/legacyfabric/"
LF_VER = "2.9.4+legacyfabric.18"
LINUX = ["linux", "linux-arm64", "linux-arm32"]

def lf_file(path):
    """A Legacy Fabric LWJGL file (cached in build/lwjgl-lf), checked against the repository's SHA-1."""
    url = LF + path.replace("+", "%2B")
    cache = os.path.join(build, "lwjgl-lf", path.rsplit("/", 1)[1])
    if not os.path.exists(cache):
        os.makedirs(os.path.dirname(cache), exist_ok=True)
        urllib.request.urlretrieve(url, cache)
    data = open(cache, "rb").read()
    sha1 = hashlib.sha1(data).hexdigest()
    if urllib.request.urlopen(url + ".sha1").read().decode().split()[0] != sha1:
        sys.exit(path + " does not match the Legacy Fabric repository")
    return {"path": path, "sha1": sha1, "size": len(data), "url": url}

def lwjgl_component():
    """Prism's LWJGL 2 component, customised for Linux: the 2015 nightly's liblwjgl64.so needs a
    symbol version (SUNWprivate_1.1 in libjawt.so) that Java 16+ on Linux no longer has, so it can't
    start on Java 21 (Steam Deck). On Linux the instance uses Legacy Fabric's LWJGL 2.9.4 build
    instead (same API, rebuilt natives); Windows and macOS keep the nightly."""
    p = os.path.join(build, "prism-lwjgl-2.9.4.json")
    if not os.path.exists(p):
        urllib.request.urlretrieve("https://meta.prismlauncher.org/v1/org.lwjgl/2.9.4-nightly-20150209.json", p)
    c = json.load(open(p))
    assert c["uid"] == "org.lwjgl" and c["version"] == "2.9.4-nightly-20150209"
    c.pop("volatile", None)
    libs = []
    for lib in c["libraries"]:
        g, a = lib["name"].split(":")[:2]
        if g != "org.lwjgl.lwjgl":
            libs.append(lib)
            continue
        lib["rules"] = [{"action": "allow"}] + [{"action": "disallow", "os": {"name": n}} for n in LINUX]
        libs.append(lib)
        d = "org/lwjgl/lwjgl/%s/%s/" % (a, LF_VER)
        lf = {"name": "org.lwjgl.lwjgl:%s:%s" % (a, LF_VER),
              "rules": [{"action": "allow", "os": {"name": n}} for n in LINUX]}
        if a == "lwjgl-platform":
            lf["downloads"] = {"classifiers": {"natives-linux": lf_file(d + "%s-%s-natives-linux.jar" % (a, LF_VER))}}
            lf["extract"] = {"exclude": ["META-INF/"]}
            lf["natives"] = {n: "natives-linux" for n in LINUX}
        else:
            lf["downloads"] = {"artifact": lf_file(d + "%s-%s.jar" % (a, LF_VER))}
        libs.append(lf)
    c["libraries"] = libs
    return c

# a Java crash (driver, out of memory in native code) writes its report next to the game's crash reports
jvm = "-XX:+IgnoreUnrecognizedVMOptions -XX:+UseZGC -XX:+ZGenerational -XX:+DisableExplicitGC -XX:ErrorFile=crash-reports/java-crash-%p.log"
if test_args:
    jvm += " " + test_args
cfg = "\n".join([
    "[General]",
    "ConfigVersion=1.3",
    "InstanceType=OneSix",
    "name=" + name,
    "iconKey=mcplus_se",
    "AutomaticJava=true",
    "IgnoreJavaCompatibility=true",
    "OverrideJavaArgs=true",
    "JvmArgs=" + jvm,
    "OverrideMemory=true",
    "MinMemAlloc=1024",
    "MaxMemAlloc=4096",
    "",
])

os.makedirs(out_dir, exist_ok=True)
zpath = os.path.join(out_dir, name.replace(" ", "-") + ".zip")
with zipfile.ZipFile(zpath, "w", zipfile.ZIP_DEFLATED) as z:
    put(z, "instance.cfg", cfg)
    put(z, "mmc-pack.json", json.dumps(pack, indent=4))
    put(z, "patches/mcplus.json", json.dumps(component, indent=4))
    put(z, "patches/net.minecraft.json", json.dumps(minecraft_component(), indent=4))
    put(z, "patches/org.lwjgl.json", json.dumps(lwjgl_component(), indent=4))
    put(z, "libraries/" + jar_name, jar)
    put(z, "minecraft/.keep", "")
    # the instance icon: Prism imports <iconKey>.png from the zip's top folder
    put_file(z, os.path.join(root, "resources", "mcplus", "icon_256.png"), "mcplus_se.png")
    for p in (os.path.join(root, "tools", "THIRD-PARTY.txt"), os.path.join(root, "licenses", "moderner-beta.txt")):
        if os.path.exists(p):
            put_file(z, p, "licenses/" + os.path.basename(p))
print("%s (%.1f MB, game jar %.1f MB, sha1 %s)" % (zpath, os.path.getsize(zpath) / 1e6, len(jar) / 1e6, hashlib.sha1(jar).hexdigest()[:10]))
