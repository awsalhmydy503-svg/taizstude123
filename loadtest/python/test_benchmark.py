import unittest
from unittest.mock import patch, MagicMock
from run_load_benchmark import ROUTES, MIN_SAMPLES, MAX_BODY, measure, percentile, summarize

class BenchmarkTests(unittest.TestCase):
    def good(self, n=MIN_SAMPLES):
        return [(r, True, 50) for r in ROUTES for _ in range(n)]

    def test_percentile(self):
        self.assertEqual(percentile([1,2,3,4,5], .95), 5)
        self.assertIsNone(percentile([], .95))

    def test_acceptance(self):
        self.assertTrue(summarize(self.good())['pilot_passed'])
        self.assertFalse(summarize(self.good() + [(ROUTES[0], False, 10)])['pilot_passed'])
        self.assertFalse(summarize([])['pilot_passed'])
        self.assertFalse(summarize([(r, True, 900) for r in ROUTES for _ in range(MIN_SAMPLES)])['pilot_passed'])

    def test_sample_floor_per_route(self):
        self.assertFalse(summarize(self.good(MIN_SAMPLES-1))['pilot_passed'])
        rows = [r for r in self.good() if r[0] != ROUTES[0]]
        self.assertFalse(summarize(rows)['pilot_passed'])

    def test_throughput(self):
        rows = self.good(25) + [(ROUTES[0], False, 100)]
        result = summarize(rows, 5)
        self.assertEqual(result['total_requests'], 76)
        self.assertEqual(result['successful_requests'], 75)
        self.assertEqual(result['requests_per_second'], 15.2)
        self.assertEqual(result['success_requests_per_second'], 15)
        self.assertEqual(result['endpoint_results'][ROUTES[0]]['success_requests_per_second'], 5)
        self.assertIsNone(summarize(rows)['requests_per_second'])

    def test_latency_distribution_includes_failures(self):
        rows = self.good(100) + [(ROUTES[0], False, 5000)]
        route = summarize(rows)['endpoint_results'][ROUTES[0]]
        self.assertEqual(route['max_all_ms'], 5000)
        self.assertEqual(route['p50_success_ms'], 50)
        self.assertEqual(route['p99_success_ms'], 50)
        self.assertEqual(route['failures'], 1)
        self.assertAlmostEqual(route['error_rate'], 1/101)

    def test_invalid_duration(self):
        for seconds in (0, -1, float('inf'), float('nan')):
            with self.subTest(seconds=seconds), self.assertRaises(ValueError):
                summarize(self.good(), seconds)

    def test_invalid_samples(self):
        for row in (('/unknown', True, 10), (ROUTES[0], 1, 10), (ROUTES[0], True, -1), (ROUTES[0], True, float('nan'))):
            with self.subTest(row=row), self.assertRaises(ValueError):
                summarize([row])

    @patch('run_load_benchmark.urllib.request.build_opener')
    def test_measure_validates_response(self, build):
        response = MagicMock()
        build.return_value.open.return_value.__enter__.return_value = response
        response.status = 200
        for route, body, expected in ((ROUTES[0], b'{"status":"UP"}', True), (ROUTES[0], b'{"status":"DOWN"}', False), (ROUTES[1], b'[]', True), (ROUTES[1], b'{}', False), (ROUTES[2], b'not json', False), (ROUTES[2], b' '*(MAX_BODY+1), False)):
            with self.subTest(route=route, expected=expected):
                response.read.return_value = body
                self.assertEqual(measure(route)[1], expected)
        with self.assertRaises(ValueError):
            measure('https://example.com')
        response.read.assert_called_with(MAX_BODY+1)
