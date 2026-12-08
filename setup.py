"""Sets up a Minecraft Silver Edition workspace.

This repository holds no Minecraft code. setup.py downloads Minecraft 1.6.4 and the tools below from their
official sources, decompiles the game with MCP 8.11 names and applies our patches:

  1. Minecraft 1.6.4 client jar and its libraries (Mojang), Netty and ASM (Maven Central)
  2. MCP 8.11 mappings (archived copy of the official zip, checked by SHA-1)
  3. SpecialSource + Vineflower (Maven Central): rename the jar, decompile it to build/setup/decomp
  4. patches/decompile: makes the decompiled source compile -> build/base-src (used by tools/make_prism.py)
  5. patches/mcplus: our changes -> src/net/minecraft (next to our own files)

Usage:  python setup.py [--force]
Needs:  Python 3.8+, Java 17 or newer (for Vineflower; set MCSE_JAVA17 to its folder if not found)
        and JDK 8 for build.bat (set JDK8).
--force sets up again over an existing workspace (changes to Minecraft files in src are lost).
"""
import glob, hashlib, io, json, os, shutil, subprocess, sys, urllib.request, zipfile

ROOT = os.path.dirname(os.path.abspath(__file__))
BUILD = os.path.join(ROOT, "build")
WORK = os.path.join(BUILD, "setup")
MAVEN = "https://repo1.maven.org/maven2/"

CLIENT_SHA1 = "1703704407101cf72bd88e68579e3696ce733ecd"
MCP_URL = "https://web.archive.org/web/2015id_/http://www.modcoderpack.com/website/sites/default/files/releases/mcp811.zip"
MCP_SHA1 = "5f67487ac483c8ed92c1459e50204851e7de6440"
TOOLS = {  # maven path: sha1
    "net/md-5/SpecialSource/1.11.6/SpecialSource-1.11.6-shaded.jar": "00fc68255c887ea9232ad872d59a4504e5d94181",
    "org/vineflower/vineflower/1.12.0/vineflower-1.12.0.jar": "85570609a0a5941a7d2918b6260b209de810f66f",
}
ASM = {
    "org/ow2/asm/asm/9.6/asm-9.6.jar": "aa205cf0a06dbd8e04ece91c0b37c3f5d567546a",
    "org/ow2/asm/asm-commons/9.6/asm-commons-9.6.jar": "f1a9e5508eff490744144565c47326c8648be309",
    "org/ow2/asm/asm-tree/9.6/asm-tree-9.6.jar": "c0cdda9d211e965d2a4448aa3fd86110f2f8c2de",
}
NETTY = {
    "io/netty/netty-buffer/4.1.122.Final/netty-buffer-4.1.122.Final.jar": "d5798d560039426a5c8c69fbe187c0f8cb6ec0ae",
    "io/netty/netty-codec/4.1.122.Final/netty-codec-4.1.122.Final.jar": "f2e092b0d225ae2984270df3005cbae165400f20",
    "io/netty/netty-common/4.1.122.Final/netty-common-4.1.122.Final.jar": "69c279440faa94ad5f5b498a73a90d209f821536",
    "io/netty/netty-handler/4.1.122.Final/netty-handler-4.1.122.Final.jar": "6b5a56d02ec6c832c9bebcb7708768458323d0cc",
    "io/netty/netty-resolver/4.1.122.Final/netty-resolver-4.1.122.Final.jar": "ee7672587266524b2256c0fcd1758da7c8998119",
    "io/netty/netty-transport/4.1.122.Final/netty-transport-4.1.122.Final.jar": "523b19bb713f6b78bdbecda850676ab0c19b07f2",
    "io/netty/netty-transport-native-unix-common/4.1.122.Final/netty-transport-native-unix-common-4.1.122.Final.jar": "27ce9402817d5578c6b14c31a02d781e3b4fa5b5",
    "io/netty/incubator/netty-incubator-codec-classes-quic/0.0.73.Final/netty-incubator-codec-classes-quic-0.0.73.Final.jar": "3b1a378f7732c89a4bfbb712d54ee91eb4fbd290",
    "io/netty/incubator/netty-incubator-codec-native-quic/0.0.73.Final/netty-incubator-codec-native-quic-0.0.73.Final-windows-x86_64.jar": "c4877f4079f1cb5d44c96a7ac367cb181b022054",
}


def say(msg):
    print(msg, flush=True)


def fetch(url, sha1, dst):
    """Downloads url to dst once, checking its SHA-1."""
    if os.path.exists(dst) and hashlib.sha1(open(dst, "rb").read()).hexdigest() == sha1:
        return dst
    say("  downloading " + url)
    req = urllib.request.Request(url, headers={"User-Agent": "minecraft-se-setup"})
    data = urllib.request.urlopen(req, timeout=300).read()
    if hashlib.sha1(data).hexdigest() != sha1:
        sys.exit("wrong checksum: " + url)
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    with open(dst, "wb") as f:
        f.write(data)
    return dst


def java17():
    """A Java 17+ executable for Vineflower."""
    exe = "java.exe" if os.name == "nt" else "java"
    cands = []
    for env in ("MCSE_JAVA17", "JAVA_HOME"):
        if os.environ.get(env):
            cands.append(os.path.join(os.environ[env], "bin", exe))
    cands.append(shutil.which("java") or "")
    for pat in ("../java/jdk-*", "C:/Program Files/Java/jdk-*", "C:/Program Files/Eclipse Adoptium/jdk-*"):
        cands += glob.glob(os.path.join(ROOT, pat, "bin", exe)) if pat.startswith("..") else glob.glob(os.path.join(pat, "bin", exe))
    for c in cands:
        if not c or not os.path.exists(c):
            continue
        out = subprocess.run([c, "-version"], capture_output=True, text=True).stderr
        try:
            v = out.split('"')[1]
            major = int(v.split(".")[1] if v.startswith("1.") else v.split(".")[0].split("-")[0])
        except (IndexError, ValueError):
            continue
        if major >= 17:
            return c
    sys.exit("Java 17 or newer is needed to decompile; set MCSE_JAVA17 to its folder")


# ---- unified diff patches (one file each; applied exactly, line endings normalised to LF) ----

def read_lines(path):
    with open(path, "rb") as f:
        return f.read().decode("utf-8").replace("\r\n", "\n").splitlines(keepends=True)


def apply_patch(patch_path, base_dir):
    lines = read_lines(patch_path)
    target = lines[1][len("+++ b/"):].rstrip("\n")
    path = os.path.join(base_dir, target)
    crlf = b"\r\n" in open(path, "rb").read()  # written back with the file's own line endings
    src = read_lines(path)
    out, pos, i = [], 0, 2
    while i < len(lines):
        h = lines[i]
        if not h.startswith("@@"):
            sys.exit("bad patch " + patch_path)
        start = int(h.split()[1].split(",")[0][1:])
        start = start - 1 if start > 0 else 0
        if "," in h.split()[1] and h.split()[1].split(",")[1] == "0":
            start += 1  # pure insertion: the hunk goes after line `start`
        out += src[pos:start]
        pos = start
        i += 1
        while i < len(lines) and not lines[i].startswith("@@"):
            l = lines[i]
            if l.startswith("\\"):  # "\ No newline at end of file": the line before has none
                if out and l and out[-1].endswith("\n") and lines[i - 1][0] in "+ ":
                    out[-1] = out[-1][:-1]
                i += 1
                continue
            body = l[1:]
            nxt = lines[i + 1] if i + 1 < len(lines) else ""
            if l[0] in " -":
                have = src[pos] if pos < len(src) else ""
                want = body[:-1] if nxt.startswith("\\") else body
                if have != want:
                    sys.exit("patch %s does not fit %s near line %d" % (patch_path, target, pos + 1))
                pos += 1
                if l[0] == " ":
                    out.append(have)
            elif l[0] == "+":
                out.append(body)
            i += 1
    out += src[pos:]
    text = "".join(out)
    with open(path, "wb") as f:
        f.write((text.replace("\n", "\r\n") if crlf else text).encode("utf-8"))


def apply_dir(patch_dir, base_dir):
    n = 0
    for d, ds, fs in os.walk(patch_dir):
        ds.sort()
        for f in sorted(fs):
            if f.endswith(".patch"):
                apply_patch(os.path.join(d, f), base_dir)
                n += 1
    return n


def copy_tree(src, dst):
    for d, ds, fs in os.walk(src):
        for f in fs:
            p = os.path.join(d, f)
            q = os.path.join(dst, os.path.relpath(p, src))
            os.makedirs(os.path.dirname(q), exist_ok=True)
            shutil.copyfile(p, q)


def main():
    force = "--force" in sys.argv
    only_decompile = "--decompile-only" in sys.argv  # for tools that make the patches
    if os.path.exists(os.path.join(ROOT, "src", "net", "minecraft", "src", "Minecraft.java")) and not force and not only_decompile:
        sys.exit("Already set up. Run with --force to set up again (changes to Minecraft files in src are lost).")
    os.makedirs(WORK, exist_ok=True)
    version = json.load(open(os.path.join(ROOT, "tools", "1.6.4.json")))

    say("1/5 Minecraft 1.6.4 and libraries")
    client = fetch(version["downloads"]["client"]["url"], CLIENT_SHA1, os.path.join(BUILD, "minecraft-1.6.4-client.jar"))
    mojang_libs = []
    os.makedirs(os.path.join(ROOT, "natives"), exist_ok=True)
    for lib in version["libraries"]:
        if any(r.get("action") == "allow" and r.get("os", {}).get("name") == "osx" for r in lib.get("rules", [])):
            continue  # old-macOS-only builds of LWJGL
        dl = lib["downloads"]
        if "artifact" in dl:
            a = dl["artifact"]
            mojang_libs.append(fetch(a["url"], a["sha1"], os.path.join(ROOT, "lib", a["url"].rsplit("/", 1)[1])))
        nat = lib.get("natives", {}).get("windows")
        if nat:
            a = dl["classifiers"][nat]
            jar = fetch(a["url"], a["sha1"], os.path.join(WORK, "natives", a["url"].rsplit("/", 1)[1]))
            with zipfile.ZipFile(jar) as z:
                for n in z.namelist():
                    if not n.startswith("META-INF") and not n.endswith("/"):
                        open(os.path.join(ROOT, "natives", os.path.basename(n)), "wb").write(z.read(n))
    for p, sha in NETTY.items():
        fetch(MAVEN + p, sha, os.path.join(ROOT, "lib", p.rsplit("/", 1)[1]))
    for p, sha in ASM.items():
        fetch(MAVEN + p, sha, os.path.join(ROOT, "tools", "lib", p.rsplit("/", 1)[1]))

    say("2/5 MCP 8.11 mappings")
    mcp = fetch(MCP_URL, MCP_SHA1, os.path.join(WORK, "mcp811.zip"))
    conf = os.path.join(ROOT, "tools", "mcp")
    os.makedirs(conf, exist_ok=True)
    with zipfile.ZipFile(mcp) as z:
        for n in ("client.srg", "fields.csv", "methods.csv"):
            open(os.path.join(conf, n), "wb").write(z.read("conf/" + n))
    # MCP names (client side) for SpecialSource
    import csv
    names = {}
    for f in ("methods.csv", "fields.csv"):
        with open(os.path.join(conf, f), newline="") as fh:
            for row in csv.DictReader(fh):
                if row["side"] in ("0", "2"):
                    names[row["searge"]] = row["name"]
    def mcp_name(full):
        owner, _, n = full.rpartition("/")
        return owner + "/" + names.get(n, n)
    srg = os.path.join(WORK, "client_mcp.srg")
    with open(srg, "w", newline="\n") as o:
        for line in open(os.path.join(conf, "client.srg")):
            p = line.split()
            if not p:
                continue
            if p[0] == "FD:":
                p[2] = mcp_name(p[2])
            elif p[0] == "MD:":
                p[3] = mcp_name(p[3])
            o.write(" ".join(p) + "\n")

    say("3/5 Decompiling (a few minutes)")
    tools = {p.rsplit("/", 1)[1]: fetch(MAVEN + p, sha, os.path.join(WORK, p.rsplit("/", 1)[1])) for p, sha in TOOLS.items()}
    java = java17()
    deobf = os.path.join(WORK, "mc_deobf.jar")
    subprocess.run([java, "-jar", tools["SpecialSource-1.11.6-shaded.jar"], "-i", client, "-o", deobf, "-m", srg], check=True,
                   stdout=subprocess.DEVNULL)
    decomp = os.path.join(WORK, "decomp")
    shutil.rmtree(decomp, ignore_errors=True)
    os.makedirs(decomp)
    subprocess.run([java, "-Xmx3G", "-jar", tools["vineflower-1.12.0.jar"], "-dgs=1", "-asc=1", "-rsy=0", "-rbr=0", "-ind=    ", "-log=ERROR", "-thr=1"]  # one thread: same output every time
                   + ["-e=" + l for l in sorted(mojang_libs)] + [deobf, decomp], check=True)

    if only_decompile:
        return

    say("4/5 Base source (decompiled, compiling)")
    base = os.path.join(BUILD, "base-src")
    shutil.rmtree(base, ignore_errors=True)
    copy_tree(os.path.join(decomp, "net"), os.path.join(base, "src", "net"))
    n = apply_dir(os.path.join(ROOT, "patches", "decompile"), base)
    open(os.path.join(base, "base.ok"), "w").write("setup")
    say("  %d decompile fixes" % n)

    say("5/5 Our changes")
    copy_tree(os.path.join(base, "src", "net"), os.path.join(ROOT, "src", "net"))
    for line in open(os.path.join(ROOT, "patches", "deleted.txt")):
        p = os.path.join(ROOT, line.strip())
        if line.strip() and os.path.exists(p):
            os.remove(p)
    keep = {l.strip() for l in open(os.path.join(ROOT, "patches", "own-resources.txt")) if l.strip()}
    with zipfile.ZipFile(client) as z:
        for n in z.namelist():
            if n.endswith("/") or n.endswith(".class") or n.startswith("META-INF/") or "resources/" + n in keep:
                continue
            p = os.path.join(ROOT, "resources", n)
            os.makedirs(os.path.dirname(p), exist_ok=True)
            open(p, "wb").write(z.read(n))
    n = apply_dir(os.path.join(ROOT, "patches", "mcplus"), ROOT)
    say("  %d patched files" % n)
    say("Done. Build with build.bat, play with run.bat, make the Prism zip with python tools/make_prism.py")


if __name__ == "__main__":
    main()
