#!/bin/bash
# Builds the plugin, starts OpenSearch 3.9.0 with the plugin installed, and runs office_space_query against real data

set -e

echo "Building the plugin..."
./compile.sh

echo "Starting OpenSearch 3.9.0 with the plugin installed..."
docker compose down -v
docker compose up -d --build opensearch

echo "Waiting for OpenSearch..."
until curl -s "http://localhost:9200/_cluster/health" > /dev/null; do
    sleep 5
done

echo "Installed plugins:"
curl -s "http://localhost:9200/_cat/plugins?v"

echo ""
python3 -m pip install --quiet -r requirements.txt
python3 plugin-demo.py

echo ""
echo "To stop the environment, run: docker compose down -v"
