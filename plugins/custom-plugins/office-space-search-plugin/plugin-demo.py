#!/usr/bin/env python3
"""Indexes sample office listings and runs the custom office_space_query against them.

Requires an OpenSearch 3.9 node with office-space-search-plugin installed (see test-with-docker.sh).
"""

import os
import sys

import requests

# Seconds to wait for each request, so the script stops instead of waiting forever
TIMEOUT = 30

OPENSEARCH_URL = os.environ.get("OPENSEARCH_URL", "http://localhost:9200")
INDEX = "office_spaces"

LISTINGS = [
    {"name": "Downtown Office", "min_sqft": 1000, "max_sqft": 5000, "min_price": 2000, "max_price": 8000},
    {"name": "Suburban Office", "min_sqft": 500, "max_sqft": 3000, "min_price": 1000, "max_price": 5000},
    {"name": "Executive Suite", "min_sqft": 2000, "max_sqft": 10000, "min_price": 5000, "max_price": 15000},
]

# The query is generic: any pair of numeric min/max fields works
CASES = [
    ("Offices for 2500 sqft", 2500, "min_sqft", "max_sqft", {"Downtown Office", "Suburban Office", "Executive Suite"}),
    ("Offices for 4000 sqft", 4000, "min_sqft", "max_sqft", {"Downtown Office", "Executive Suite"}),
    ("Offices for a $6000 budget", 6000, "min_price", "max_price", {"Downtown Office", "Executive Suite"}),
    ("Offices for 800 sqft", 800, "min_sqft", "max_sqft", {"Suburban Office"}),
]


def setup_index():
    requests.delete(f"{OPENSEARCH_URL}/{INDEX}", timeout=TIMEOUT)
    mapping = {
        "mappings": {
            "properties": {
                "name": {"type": "keyword"},
                "min_sqft": {"type": "integer"},
                "max_sqft": {"type": "integer"},
                "min_price": {"type": "integer"},
                "max_price": {"type": "integer"},
            }
        }
    }
    requests.put(f"{OPENSEARCH_URL}/{INDEX}", json=mapping, timeout=TIMEOUT).raise_for_status()
    for i, doc in enumerate(LISTINGS, 1):
        requests.put(f"{OPENSEARCH_URL}/{INDEX}/_doc/{i}", json=doc, timeout=TIMEOUT).raise_for_status()
    requests.post(f"{OPENSEARCH_URL}/{INDEX}/_refresh", timeout=TIMEOUT).raise_for_status()


def run_case(title, value, min_field, max_field, expected):
    body = {
        "query": {
            "office_space_query": {
                "requested_sqft": value,
                "min_sqft_field": min_field,
                "max_sqft_field": max_field,
            }
        }
    }
    response = requests.post(f"{OPENSEARCH_URL}/{INDEX}/_search", json=body, timeout=TIMEOUT)
    if response.status_code != 200:
        print(f"x {title}: HTTP {response.status_code} {response.text}")
        return False
    names = {hit["_source"]["name"] for hit in response.json()["hits"]["hits"]}
    ok = names == expected
    print(f"{'+' if ok else 'x'} {title}: {sorted(names)}" + ("" if ok else f" (expected {sorted(expected)})"))
    return ok


def main():
    try:
        setup_index()
    except (requests.exceptions.ConnectionError, requests.exceptions.Timeout):
        sys.exit(f"Could not connect to OpenSearch at {OPENSEARCH_URL}")
    results = [run_case(*case) for case in CASES]
    print(f"\n{sum(results)}/{len(results)} cases passed")
    sys.exit(0 if all(results) else 1)


if __name__ == "__main__":
    main()
