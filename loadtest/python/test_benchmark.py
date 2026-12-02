import unittest
from run_load_benchmark import ROUTES, percentile, summarize
class BenchmarkTests(unittest.TestCase):
    def test_percentile(self):
        self.assertEqual(percentile([1,2,3,4,5], .95), 5)
        self.assertIsNone(percentile([], .95))
    def test_acceptance(self):
        good = [(r, True, 50) for r in ROUTES for _ in range(10)]
        self.assertTrue(summarize(good)['pilot_passed'])
        self.assertFalse(summarize(good + [(ROUTES[0], False, 10)])['pilot_passed'])
        self.assertFalse(summarize([])['pilot_passed'])
        self.assertFalse(summarize([(r, True, 900) for r in ROUTES])['pilot_passed'])
