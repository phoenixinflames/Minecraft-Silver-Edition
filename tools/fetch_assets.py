import json, os, sys, urllib.request, hashlib, concurrent.futures
out = sys.argv[1]
vj = json.loads(open(sys.argv[2]).read())
idx = json.loads(urllib.request.urlopen(vj["assetIndex"]["url"]).read())
objs = idx["objects"]
def get(item):
    path, o = item
    dst = os.path.join(out, path)
    if os.path.exists(dst):
        return
    h = o["hash"]
    data = urllib.request.urlopen("https://resources.download.minecraft.net/%s/%s" % (h[:2], h)).read()
    if hashlib.sha1(data).hexdigest() != h:
        print("bad", path); return
    os.makedirs(os.path.dirname(dst), exist_ok=True)
    open(dst, "wb").write(data)
with concurrent.futures.ThreadPoolExecutor(16) as ex:
    list(ex.map(get, objs.items()))
print("assets:", len(objs), vj["assetIndex"]["id"])
