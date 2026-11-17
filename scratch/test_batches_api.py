import urllib.request
import json

req = urllib.request.Request("http://localhost:8000/api/batches")
with urllib.request.urlopen(req) as resp:
    data = json.loads(resp.read().decode())
    print(f"Total batches: {len(data)}")
    for b in data[:3]:
        print(f"Batch: {b['name']} ({b['id']}) - {b['head_count']} cab")
