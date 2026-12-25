#!/bin/bash

set -e

# Run from this script's folder, so it works from any working directory
cd "$(dirname "$0")"

# Seconds to wait for OpenSearch to answer before giving up
TIMEOUT=${OPENSEARCH_START_TIMEOUT:-300}

echo "========================================="
echo "Building OpenSearch Custom Plugins"
echo "========================================="

# Build Office Space Search Plugin
echo ""
echo "Building Office Space Search Plugin..."
(cd office-space-search-plugin && ./compile.sh)

# Build Phone Number Analyzer Plugin
echo ""
echo "Building Phone Number Analyzer Plugin..."
(cd phone-number-analyzer-plugin && ./compile.sh)

echo ""
echo "========================================="
echo "Starting OpenSearch & Dashboards v3.9"
echo "========================================="
echo ""

# Stop any existing containers
docker compose down

# Build the custom OpenSearch image with plugins
echo "Building custom OpenSearch image with plugins..."
docker compose build --no-cache

# Start the services
echo "Starting services..."
docker compose up -d

echo ""
echo "Waiting up to ${TIMEOUT}s for OpenSearch to start..."
SECONDS=0
until curl -s http://localhost:9200/_cluster/health > /dev/null 2>&1; do
    if [ "$SECONDS" -ge "$TIMEOUT" ]; then
        echo "x OpenSearch did not start within ${TIMEOUT}s. Check the logs with: docker compose logs opensearch"
        exit 1
    fi
    sleep 5
done

echo ""
echo "========================================="
echo "Services Started Successfully!"
echo "========================================="
echo ""
echo "OpenSearch:           http://localhost:9200"
echo "OpenSearch Dashboards: http://localhost:5601"
echo ""
echo "Installed Plugins:"
curl -s "http://localhost:9200/_cat/plugins?v"
echo ""
echo "To stop services: docker compose down"
echo "To view logs:     docker compose logs -f"
echo "========================================="
