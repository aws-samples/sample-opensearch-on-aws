# OpenSearch Docker Quick Start

## TL;DR

```bash
./start-opensearch.sh
```

Then access:
- **OpenSearch**: http://localhost:9200
- **OpenSearch Dashboards**: http://localhost:5601

---

## What You Get

This Docker setup provides:

✅ **OpenSearch 3.9** with your custom plugins pre-installed:
  - `office-space-search-plugin` (v1.0.0)
  - `phone-number-analyzer-plugin` (v1.0.0)

✅ **OpenSearch Dashboards 3.9** for visualization and management

✅ **Security disabled** for easy local development

✅ **Persistent data** storage across container restarts

---

## Verify Plugin Installation

```bash
# List all installed plugins
curl "http://localhost:9200/_cat/plugins?v"

# Check cluster health
curl "http://localhost:9200/_cluster/health?pretty"
```

Expected output should include:
```
opensearch-node1 office-space-search-plugin     1.0.0
opensearch-node1 phone-number-analyzer-plugin   1.0.0
```

---

## Common Commands

### Start Services
```bash
./start-opensearch.sh
```

### Stop Services
```bash
docker compose down
```

### View Logs
```bash
# All logs
docker compose logs -f

# OpenSearch only
docker compose logs -f opensearch

# Dashboards only
docker compose logs -f opensearch-dashboards
```

### Restart Services
```bash
docker compose restart
```

### Clean Everything (including data)
```bash
docker compose down -v
```

---

## Testing the Plugins

### Phone Number Analyzer Plugin

Create an index with the custom analyzer:

```bash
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
      "name": { "type": "text" },
      "phone": {
        "type": "text",
        "analyzer": "phone_analyzer"
      }
    }
  }
}'
```

Test the analyzer:

```bash
curl -X POST "http://localhost:9200/contacts/_analyze" -H 'Content-Type: application/json' -d'
{
  "analyzer": "phone_analyzer",
  "text": "Contact me at (555) 123-4567 or 555.987.6543"
}'
```

### Office Space Search Plugin

Create an index and add sample data:

```bash
# Create index
curl -X PUT "http://localhost:9200/office_properties"

# Add sample office space
curl -X POST "http://localhost:9200/office_properties/_doc/1" -H 'Content-Type: application/json' -d'
{
  "name": "Downtown Office Suite",
  "min_sqft": 1000,
  "max_sqft": 5000,
  "price_per_sqft": 35,
  "location": "Downtown"
}'

# Add another property
curl -X POST "http://localhost:9200/office_properties/_doc/2" -H 'Content-Type: application/json' -d'
{
  "name": "Suburban Office Complex",
  "min_sqft": 2000,
  "max_sqft": 10000,
  "price_per_sqft": 25,
  "location": "Suburb"
}'
```

Use the custom query:

```bash
curl -X POST "http://localhost:9200/office_properties/_search" -H "Content-Type: application/json" -d'
{
  "query": {
    "office_space_query": {
      "requested_sqft": 4000,
      "min_sqft_field": "min_sqft",
      "max_sqft_field": "max_sqft"
    }
  }
}'
```

---

## Troubleshooting

### Services Won't Start

```bash
# Check what's running
docker compose ps

# View logs for errors
docker compose logs

# Ensure ports aren't in use
lsof -i :9200
lsof -i :5601
```

### Clean Rebuild

```bash
# Stop everything
docker compose down -v

# Remove the custom image
docker rmi custom-plugin-opensearch

# Rebuild from scratch
./start-opensearch.sh
```

### Plugin Changes Not Appearing

After modifying plugin code:

```bash
# Rebuild the plugin
cd office-space-search-plugin  # or phone-number-analyzer-plugin
./compile.sh
cd ..

# Rebuild Docker image
docker compose down
docker compose build --no-cache
docker compose up -d
```

---

## What's Included

- `docker-compose.yml` - Service definitions
- `Dockerfile.opensearch` - Custom image with plugins
- `start-opensearch.sh` - Automated build and start script
- `DOCKER_SETUP.md` - Comprehensive documentation

---

## Next Steps

1. **Explore with Dashboards**: Visit http://localhost:5601
2. **Run Tests**: See `DOCKER_SETUP.md` for detailed plugin testing
3. **Modify Plugins**: Edit plugin code and rebuild
4. **Read Docs**: Check `DOCKER_SETUP.md` for advanced configuration

---

**Note**: The cluster status will be "yellow" (not "green") because this is a single-node cluster and replicas cannot be assigned. This is normal and expected for local development.
