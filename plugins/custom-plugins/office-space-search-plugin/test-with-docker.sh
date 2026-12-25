#!/bin/bash
# Builds both plugins, starts the shared OpenSearch 3.9.0 stack from the parent folder,
# and runs office_space_query against real data
set -e

cd "$(dirname "$0")"

# Builds both plugins, starts OpenSearch with them installed, and waits until it answers
../start-opensearch.sh

# Install the demo's dependencies into a virtual environment, not the system Python (PEP 668)
if [ ! -d .venv ]; then
    python3 -m venv .venv
fi
.venv/bin/python -m pip install --quiet -r requirements.txt
.venv/bin/python plugin-demo.py

echo ""
echo "To stop the environment, run: (cd .. && docker compose down -v)"
