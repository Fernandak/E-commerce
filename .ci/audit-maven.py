#!/usr/bin/env python3
"""Inventory resolved Maven dependency coordinates, including test scope.
Public package coordinates only; never transmit files, code, environment or credentials."""
import json
import re
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

MODULES = {"authserver", "cloudgateway", "eurekaserver", "userapi", "produtoapi", "pedidoapi"}

def parse(path):
    lines = Path(path).read_text().splitlines()
    coordinates = {}
    for line in lines[1:]:
        if not line.strip():
            continue
        # Maven dependency:tree plain text, nonverbose; exclude the root project.
        match = re.fullmatch(r"[ |+\\-]*([A-Za-z0-9_.+-]+:[A-Za-z0-9_.+-]+:[A-Za-z0-9_.+-]+(?::[A-Za-z0-9_.+-]+){2,3})", line)
        if not match:
            raise ValueError("Unrecognized dependency-tree line")
        fields = match.group(1).split(":")
        group, artifact, version, scope = fields[0], fields[1], fields[-2], fields[-1]
        if scope not in {"compile", "runtime", "test", "provided", "system", "import"}:
            raise ValueError("Unexpected Maven scope")
        coordinates[(group,artifact,version,scope)] = {"package": group+":"+artifact,"version":version,"scope":scope}
    if len(coordinates) < 20:
        raise ValueError("Incomplete dependency inventory")
    return sorted(coordinates.values(),key=lambda x:(x["package"],x["version"],x["scope"]))

def query(batch):
    request = urllib.request.Request("https://api.osv.dev/v1/querybatch",
        data=json.dumps({"queries":[{"package":{"name":c["package"],"ecosystem":"Maven"},"version":c["version"]} for c in batch]}).encode(),
        headers={"Content-Type":"application/json"})
    for attempt in range(4):
        try:
            with urllib.request.urlopen(request, timeout=45) as response:
                results = json.load(response)["results"]
            if len(results)!=len(batch):
                raise ValueError("Incomplete OSV response")
            return results
        except (urllib.error.URLError, TimeoutError):
            if attempt==3:
                raise
            time.sleep(2**attempt)

def main():
    module, path = sys.argv[1:]
    if module not in MODULES:
        raise ValueError("Unexpected module")
    coords = parse(path)
    findings = []
    for start in range(0,len(coords),50):
        batch=coords[start:start+50]
        for coordinate,result in zip(batch,query(batch)):
            if result.get("next_page_token"):
                raise ValueError("Incomplete paginated advisory response")
            ids=sorted({v["id"] for v in result.get("vulns",[])})
            if ids:
                findings.append({**coordinate,"advisories":ids})
    print(json.dumps({"module":module,"packages":len(coords),"matched_packages":len(findings),
        "advisory_ids":len({v for f in findings for v in f["advisories"]}),
        "findings":findings}, ensure_ascii=False),flush=True)
    print("Inventory complete. Matches require triage; zero matches is not a security certification.")

if __name__=="__main__":
    main()
