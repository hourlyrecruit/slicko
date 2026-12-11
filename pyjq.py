import json, sys
path = sys.argv[1] if len(sys.argv) > 1 else ""
try:
    d = json.load(sys.stdin)
except Exception:
    print("")
    sys.exit(0)
cur = d
for k in path.split("."):
    if k == "":
        continue
    if isinstance(cur, dict):
        cur = cur.get(k)
    elif isinstance(cur, list) and k.lstrip("-").isdigit():
        i = int(k)
        cur = cur[i] if -len(cur) <= i < len(cur) else None
    else:
        cur = None
    if cur is None:
        break
if cur is None:
    print("")
elif isinstance(cur, (dict, list)):
    print(json.dumps(cur))
elif isinstance(cur, bool):
    print("true" if cur else "false")
else:
    print(cur)
