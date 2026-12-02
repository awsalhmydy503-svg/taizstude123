"""Local read-only pilot; no login or educational record changes."""
import argparse
import concurrent.futures
import json
import math
import time
import urllib.request

BASE = 'http://127.0.0.1:8080/api/v1'
ROUTES = ('/actuator/health', '/schools', '/districts')

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None

def measure(route):
    start = time.perf_counter()
    ok = False
    try:
        opener = urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect())
        with opener.open(BASE + route, timeout=5) as response:
            body = response.read(4 * 1024 * 1024 + 1)
            if len(body) > 4 * 1024 * 1024:
                raise ValueError('response too large')
            data = json.loads(body)
            valid = isinstance(data, dict) and data.get('status') == 'UP' if route == ROUTES[0] else isinstance(data, list)
            ok = response.status == 200 and valid
    except Exception:
        pass
    return route, ok, round((time.perf_counter() - start) * 1000, 2)

def percentile(values, fraction):
    if not values:
        return None
    return sorted(values)[max(0, math.ceil(len(values) * fraction) - 1)]

def summarize(rows):
    report = {}
    for route in ROUTES:
        subset = [r for r in rows if r[0] == route]
        errors = sum(not r[1] for r in subset)
        report[route] = {'samples': len(subset), 'failures': errors, 'error_rate': errors / len(subset) if subset else None, 'p95_success_ms': percentile([r[2] for r in subset if r[1]], .95)}
    passed = all(r['samples'] and r['error_rate'] < .02 and r['p95_success_ms'] is not None and r['p95_success_ms'] < 800 for r in report.values())
    return {'endpoint_results': report, 'pilot_passed': passed, 'limitations': 'Local read-only API pilot; not production capacity or streaming performance.'}

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--rounds', type=int, default=10, choices=range(1, 101))
    p.add_argument('--concurrency', type=int, default=5, choices=range(1, 26))
    args = p.parse_args()
    with concurrent.futures.ThreadPoolExecutor(max_workers=args.concurrency) as pool:
        rows = list(pool.map(measure, ROUTES * args.rounds))
    report = summarize(rows)
    print(json.dumps(report, ensure_ascii=False, indent=2))
    return 0 if report['pilot_passed'] else 1

if __name__ == '__main__':
    raise SystemExit(main())
