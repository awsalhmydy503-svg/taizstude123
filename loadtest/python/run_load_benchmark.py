import argparse
import concurrent.futures
import json
import statistics
import time
import urllib.error
import urllib.request


def http_json(url: str, method: str = "GET", payload: dict | None = None, token: str | None = None, timeout: float = 10.0):
    headers = {"Content-Type": "application/json"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    data = json.dumps(payload).encode("utf-8") if payload is not None else None
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    t0 = time.perf_counter()
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            body = resp.read().decode("utf-8")
            latency_ms = (time.perf_counter() - t0) * 1000.0
            return resp.status, json.loads(body) if body else {}, latency_ms
    except urllib.error.HTTPError as e:
        latency_ms = (time.perf_counter() - t0) * 1000.0
        return e.code, {}, latency_ms
    except Exception:
        latency_ms = (time.perf_counter() - t0) * 1000.0
        return 599, {}, latency_ms


def virtual_user_task(base_url: str, username: str, password: str):
    latencies = []
    ok = True

    st, _, ms = http_json(f"{base_url}/schools")
    latencies.append(ms)
    if st != 200:
        ok = False

    st, auth_data, ms = http_json(
        f"{base_url}/auth/login",
        method="POST",
        payload={"username": username, "password": password},
    )
    latencies.append(ms)
    token = auth_data.get("access_token")
    if st != 200 or not token:
        return False, latencies

    st, sched_data, ms = http_json(f"{base_url}/classrooms/my-schedule", token=token)
    latencies.append(ms)
    if st != 200:
        ok = False

    if isinstance(sched_data, list) and len(sched_data) > 0:
        session_id = sched_data[0].get("session_id")
        if session_id:
            st, _, ms = http_json(
                f"{base_url}/live-sessions/{session_id}/join?low_bandwidth=true",
                method="POST",
                token=token,
            )
            latencies.append(ms)
            if st != 200:
                ok = False

    return ok, latencies


def percentile(values: list[float], p: float) -> float:
    if not values:
        return 0.0
    s = sorted(values)
    idx = min(len(s) - 1, int(len(s) * p))
    return s[idx]


def run_benchmark(base_url: str, total_requests: int, concurrency: int, username: str, password: str):
    start_all = time.perf_counter()
    successes = 0
    failures = 0
    all_latencies = []

    with concurrent.futures.ThreadPoolExecutor(max_workers=concurrency) as pool:
        futures = [
            pool.submit(virtual_user_task, base_url, username, password)
            for _ in range(total_requests)
        ]
        for fut in concurrent.futures.as_completed(futures):
            ok, lats = fut.result()
            all_latencies.extend(lats)
            if ok:
                successes += 1
            else:
                failures += 1

    elapsed_s = max(0.001, time.perf_counter() - start_all)
    err_pct = (failures / max(1, total_requests)) * 100.0
    rps = total_requests / elapsed_s

    print("=== تقرير اختبار الحمل لمنصة التعليم الإلكتروني (محافظة تعز) ===")
    print(f"الهدف: {base_url}")
    print(f"إجمالي الجلسات المختبرة: {total_requests} | التزامن الأقصى: {concurrency}")
    print(f"النجاح: {successes} | الفشل: {failures} | نسبة الخطأ: {err_pct:.2f}%")
    print(f"الإنتاجية (Throughput): {rps:.2f} جلسة/ثانية خلال {elapsed_s:.2f} ثانية")
    print(f"زمن الاستجابة المتوسط: {statistics.mean(all_latencies) if all_latencies else 0:.1f} ms")
    print(f"زمن الاستجابة P95: {percentile(all_latencies, 0.95):.1f} ms")
    print(f"زمن الاستجابة P99: {percentile(all_latencies, 0.99):.1f} ms")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="Taiz E-Learning Platform Load Runner")
    parser.add_argument("--base-url", default="http://localhost:8080/api/v1")
    parser.add_argument("--requests", type=int, default=200)
    parser.add_argument("--concurrency", type=int, default=25)
    parser.add_argument("--username", default="student.ahmed")
    parser.add_argument("--password", default="TaizEdu@2026")
    args = parser.parse_args()
    run_benchmark(args.base_url, args.requests, args.concurrency, args.username, args.password)
