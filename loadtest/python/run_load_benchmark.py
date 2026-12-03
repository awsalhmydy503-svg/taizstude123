"""Local read-only pilot; no login or educational record changes."""
import argparse
import concurrent.futures
import json
import math
import time
import urllib.request

BASE = 'http://127.0.0.1:8080/api/v1'
ROUTES = ('/actuator/health', '/schools', '/districts')
MIN_SAMPLES = 20
MAX_ERROR_RATE = .02
MAX_P95_MS = 800
MAX_BODY = 4 * 1024 * 1024

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None

def measure(route):
    if route not in ROUTES:
        raise ValueError("Route not allowed in local pilot")
    start = time.perf_counter()
    ok = False
    try:
        opener = urllib.request.build_opener(urllib.request.ProxyHandler({}), NoRedirect())
        with opener.open(BASE + route, timeout=5) as response:
            body = response.read(MAX_BODY + 1)
            if len(body) > MAX_BODY:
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

def summarize(rows, elapsed_seconds=None):
    if elapsed_seconds is not None and (not math.isfinite(elapsed_seconds) or elapsed_seconds <= 0):
        raise ValueError('elapsed_seconds must be finite and positive')
    rows = list(rows)
    for route, ok, ms in rows:
        if route not in ROUTES or type(ok) is not bool or not math.isfinite(ms) or ms < 0:
            raise ValueError("Invalid benchmark sample")
    report = {}
    for route in ROUTES:
        subset = [r for r in rows if r[0] == route]
        errors = sum(not r[1] for r in subset)
        successful = [r[2] for r in subset if r[1]]
        all_times = [r[2] for r in subset]
        report[route] = {
            'samples': len(subset), 'successes': len(successful), 'failures': errors,
            'error_rate': errors / len(subset) if subset else None,
            'p50_success_ms': percentile(successful, .50),
            'p95_success_ms': percentile(successful, .95),
            'p99_success_ms': percentile(successful, .99),
            'p95_all_ms': percentile(all_times, .95),
            'max_all_ms': max(all_times, default=None),
            'success_requests_per_second': len(successful) / elapsed_seconds if elapsed_seconds else None,
        }
    passed = all(r['samples'] >= MIN_SAMPLES and r['error_rate'] < MAX_ERROR_RATE
                 and r['p95_success_ms'] is not None and r['p95_success_ms'] < MAX_P95_MS
                 and r['p95_all_ms'] < MAX_P95_MS for r in report.values())
    total = sum(r['samples'] for r in report.values())
    successes = sum(r['successes'] for r in report.values())
    return {
        'endpoint_results': report, 'pilot_passed': passed,
        'acceptance': {'min_samples_per_endpoint': MIN_SAMPLES,
                       'error_rate_less_than': MAX_ERROR_RATE,
                       'p95_ms_less_than': MAX_P95_MS},
        'elapsed_seconds': elapsed_seconds, 'total_requests': total,
        'successful_requests': successes,
        'requests_per_second': total / elapsed_seconds if elapsed_seconds else None,
        'success_requests_per_second': successes / elapsed_seconds if elapsed_seconds else None,
        'limitations': 'Local read-only API pilot; not production capacity or streaming performance.',
    }

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--rounds', type=int, default=25, choices=range(1, 101))
    p.add_argument('--concurrency', type=int, default=5, choices=range(1, 26))
    args = p.parse_args()
    started = time.perf_counter()
    with concurrent.futures.ThreadPoolExecutor(max_workers=args.concurrency) as pool:
        rows = list(pool.map(measure, ROUTES * args.rounds))
    report = summarize(rows, time.perf_counter() - started)
    report['configured_concurrency'] = args.concurrency
    report['rounds'] = args.rounds
    print(json.dumps(report, ensure_ascii=False, indent=2, allow_nan=False))
    return 0 if report['pilot_passed'] else 1

if __name__ == '__main__':
    raise SystemExit(main())
