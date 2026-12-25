# Docker Setup for OpenSearch with Custom Plugins

This guide explains how to run OpenSearch 3.9 and OpenSearch Dashboards with the custom plugins from this repository.

## Prerequisites

- Docker and Docker Compose installed
- JDK 21 or later, Maven 3.9+ (office plugin) and the bundled Gradle wrapper (phone plugin)

## Quick Start

### Option 1: Use the Startup Script (Recommended)

```bash
./start-opensearch.sh
```

This script will:
1. Build both plugins (office-space-search-plugin and phone-number-analyzer-plugin)
2. Stop any existing containers
3. Build a custom OpenSearch Docker image with the plugins pre-installed
4. Start OpenSearch and OpenSearch Dashboards
5. Wait for services to be ready
6. Display plugin installation status

### Option 2: Manual Steps

```bash
# 1. Build the plugins
cd office-space-search-plugin
./compile.sh
cd ..

cd phone-number-analyzer-plugin
./compile.sh
cd ..

# 2. Build custom OpenSearch image with plugins
docker compose build

# 3. Start Docker services
docker compose up -d

# 4. Wait for services to be ready
sleep 15

# 5. Check plugin installation
curl "http://localhost:9200/_cat/plugins?v"
```

## Accessing Services

- **OpenSearch**: http://localhost:9200
- **OpenSearch Dashboards**: http://localhost:5601

## Verifying Plugin Installation

```bash
# Check installed plugins
curl http://localhost:9200/_cat/plugins?v

# Expected output should show:
# - office-space-search-plugin
# - phone-number-analyzer-plugin
```

## Testing the Plugins

### Test Office Space Search Plugin

```bash
# Create an index
curl -X PUT "http://localhost:9200/offices"

# Index some sample data
curl -X POST "http://localhost:9200/offices/_doc/1" -H 'Content-Type: application/json' -d'
{
  "name": "Downtown Office",
  "min_size": 1000,
  "max_size": 2500
}'

# Refresh, then run the custom query: offices whose min_size <= 1500 <= max_size
curl -X POST "http://localhost:9200/offices/_refresh"
curl -X POST "http://localhost:9200/offices/_search" -H 'Content-Type: application/json' -d'
{
  "query": {
    "office_space_query": {
      "requested_sqft": 1500,
      "min_sqft_field": "min_size",
      "max_sqft_field": "max_size"
    }
  }
}'
```

### Test Phone Number Analyzer Plugin

```bash
# Create an index with the custom analyzer
curl -X PUT "http://localhost:9200/contacts" -H 'Content-Type: application/json' -d'
{
  "settings": {
    "analysis": {
      "analyzer": {
        "phone_analyzer": {
          "type": "custom",
          "tokenizer": "phone_tokenizer",
          "filter": ["phone_normalize"]
        }
      }
    }
  },
  "mappings": {
    "properties": {
      "phone": {
        "type": "text",
        "analyzer": "phone_analyzer"
      }
    }
  }
}'

# Test the analyzer
curl -X POST "http://localhost:9200/contacts/_analyze" -H 'Content-Type: application/json' -d'
{
  "analyzer": "phone_analyzer",
  "text": "Contact me at (555) 123-4567 or 555.987.6543"
}'
```

## Managing Services

```bash
# View logs
docker compose logs -f opensearch
docker compose logs -f opensearch-dashboards

# Stop services
docker compose down

# Stop and remove volumes (clean slate)
docker compose down -v

# Restart services
docker compose restart
```

## Troubleshooting

### Plugins Not Loading

If plugins aren't showing up:

1. Ensure JAR files are built:
   ```bash
   ls -la office-space-search-plugin/target/*.zip
   ls -la phone-number-analyzer-plugin/build/distributions/*.zip
   ```

2. Check plugin descriptor files exist:
   ```bash
   cat office-space-search-plugin/src/main/resources/plugin-descriptor.properties
   cat phone-number-analyzer-plugin/src/main/resources/plugin-descriptor.properties
   ```

3. View OpenSearch logs for plugin loading errors:
   ```bash
   docker compose logs opensearch | grep -i plugin
   ```

### OpenSearch Won't Start

1. Check if port 9200 is already in use:
   ```bash
   lsof -i :9200
   ```

2. Increase Docker memory allocation (OpenSearch needs at least 2GB)

3. Check container logs:
   ```bash
   docker compose logs opensearch
   ```

### Rebuilding Plugins

If you make changes to the plugin code:

```bash
# Rebuild the plugin
cd office-space-search-plugin  # or phone-number-analyzer-plugin
./compile.sh
cd ..

# Rebuild the Docker image with the updated plugin
docker compose build --no-cache

# Restart OpenSearch with the new image
docker compose up -d
```

## Configuration

### Security Disabled

For simplicity, this setup runs with security disabled (`DISABLE_SECURITY_PLUGIN=true`).

To enable security, modify `docker-compose.yml`:
- Remove `DISABLE_SECURITY_PLUGIN` and `DISABLE_SECURITY_DASHBOARDS_PLUGIN`
- Remove `DISABLE_INSTALL_DEMO_CONFIG` so the demo security configuration is installed
- Set `OPENSEARCH_INITIAL_ADMIN_PASSWORD` to a strong password (required since OpenSearch 2.12; `admin`/`admin` no longer works)
- Use `https://localhost:9200` with user `admin` and that password

### Memory Settings

The default configuration uses 512MB heap. To increase:

```yaml
environment:
  - "OPENSEARCH_JAVA_OPTS=-Xms1g -Xmx1g"
```

## Architecture

The Docker setup:
- Builds a custom OpenSearch 3.9.0 image using `Dockerfile.opensearch`
- Installs plugins during image build using the official `opensearch-plugin install` command
- Plugin ZIP files are copied from the build directories into the image
- Runs OpenSearch 3.9.0 as a single-node cluster
- Runs OpenSearch Dashboards 3.9.0
- Uses a persistent volume for data
- Disables security for easier local development
- Includes health checks for proper startup sequencing

### Files

- `docker-compose.yml` - Defines the OpenSearch and Dashboards services
- `Dockerfile.opensearch` - Custom Dockerfile that installs the plugins
- `.dockerignore` - Excludes unnecessary files from the Docker build context
- `start-opensearch.sh` - Automated script to build and start everything
