import json, os, subprocess, sys, urllib.parse, urllib.request

ROOT = r"E:\GitHub\My-codes\VS Code\HyperReplay"
APK = os.path.join(ROOT, "dist", "即时重放-1.0.apk")
REPO = "Agoying/HyperReplay"
TAG = "v1.0"

def credential():
    env = dict(os.environ, GIT_TERMINAL_PROMPT="0")
    p = subprocess.run(
        ["git", "credential", "fill"],
        input="protocol=https\nhost=github.com\npath=Agoying/HyperReplay.git\n\n",
        text=True, capture_output=True, env=env, cwd=ROOT)
    if p.returncode != 0:
        return None
    data = {}
    for line in p.stdout.splitlines():
        if "=" in line:
            k, v = line.split("=", 1)
            data[k] = v
    return data.get("password")

token = credential()
if not token:
    print("NO_TOKEN")
    sys.exit(2)

headers = {
    "Authorization": "token " + token,
    "Accept": "application/vnd.github+json",
    "User-Agent": "HyperReplay-release-bot",
}

def api(method, url, data=None, ctype="application/json"):
    body = None
    if data is not None:
        body = data if isinstance(data, bytes) else json.dumps(data).encode()
    req = urllib.request.Request(url, data=body, method=method, headers=dict(headers))
    if body is not None:
        req.add_header("Content-Type", ctype)
    with urllib.request.urlopen(req, timeout=120) as r:
        return r.status, json.loads(r.read().decode())

status, rel = api("GET", f"https://api.github.com/repos/{REPO}/releases/tags/{TAG}")
print("release", status, rel.get("id"), rel.get("name"))

assets = rel.get("assets", [])
name = "HyperReplay-1.0.apk"
for a in assets:
    if a.get("name") == name:
        print("ASSET_EXISTS", a.get("browser_download_url"))
        sys.exit(0)
    if a.get("name", "").endswith("1.0.apk"):
        status, fixed = api(
            "PATCH",
            f"https://api.github.com/repos/{REPO}/releases/assets/{a['id']}",
            {"name": name})
        print("renamed", status, fixed.get("name"), fixed.get("browser_download_url"))
        sys.exit(0)

with open(APK, "rb") as f:
    payload = f.read()

url = (f"https://uploads.github.com/repos/{REPO}/releases/{rel['id']}/assets?name="
       + urllib.parse.quote(name))
status, asset = api("POST", url, payload, "application/vnd.android.package-archive")
print("upload", status, asset.get("name"), asset.get("size"), asset.get("browser_download_url"))
