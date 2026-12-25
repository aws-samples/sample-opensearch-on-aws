#!/bin/bash
# Runs the office_space_query demo against an OpenSearch node that already has the plugin installed.
# To build and start that node, use ./test-with-docker.sh instead.

set -e

OPENSEARCH_URL=${OPENSEARCH_URL:-http://localhost:9200}

if ! curl -s "$OPENSEARCH_URL/_cat/plugins" | grep -q office-space-search-plugin; then
    echo "office-space-search-plugin is not installed on $OPENSEARCH_URL"
    echo "Run ./test-with-docker.sh to build the plugin and start a node with it."
    exit 1
fi

OPENSEARCH_URL=$OPENSEARCH_URL python3 plugin-demo.py
