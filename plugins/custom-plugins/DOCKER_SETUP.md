# Run OpenSearch locally with the custom plugins

This folder has one Docker Compose stack: OpenSearch 3.9.0 with both plugins installed, and OpenSearch Dashboards 3.9.0. It's for trying the plugins on your own machine.

## Prerequisites

- Docker with Docker Compose, and at least 2 GB of memory for Docker
- JDK 21 to 25 and Maven 3.9 or later, to build the plugins (see the [README](README.md#requirements))

## Start

```bash
./start-opensearch.sh
```

The script works from any folder. It:

1. Builds both plugins with their `compile.sh` scripts, which also run the tests
2. Stops the stack if it's running
3. Builds the `custom-plugins-opensearch` image from `Dockerfile.opensearch`. The build fails if either plugin fails to install.
4. Starts OpenSearch and OpenSearch Dashboards
5. Waits up to 300 seconds for OpenSearch to answer, then lists the installed plugins. Set `OPENSEARCH_START_TIMEOUT` to wait longer.

Then open:

- OpenSearch: http://localhost:9200
- OpenSearch Dashboards: http://localhost:5601

To run the office space query demo against this stack, run `office-space-search-plugin/test-with-docker.sh`.

### Manual steps

```bash
(cd office-space-search-plugin && ./compile.sh)
(cd phone-number-analyzer-plugin && ./compile.sh)
docker compose build
docker compose up -d
curl "http://localhost:9200/_cat/plugins?v"
```

The plugin list includes:

```
opensearch-node1 office-space-search-plugin     1.0.0
opensearch-node1 phone-number-analyzer-plugin   1.0.0
```

The cluster health is `yellow`, not `green`, because a single node can't hold replica shards. That's expected.

## Try the plugins

### Office space search plugin

```bash
curl -X PUT "http://localhost:9200/office_properties" -H 'Content-Type: application/json' -d'
{
  "mappings": {
    "properties": {
      "name":      { "type": "text" },
      "min_sqft":  { "type": "integer" },
      "max_sqft":  { "type": "integer" },
      "amenities": { "type": "keyword" }
    }
  }
}'

curl -X POST "http://localhost:9200/office_properties/_doc/1?refresh=true" -H 'Content-Type: application/json' -d'
{ "name": "Downtown Office Suite", "min_sqft": 1000, "max_sqft": 5000, "amenities": ["parking"] }'

curl -X POST "http://localhost:9200/office_properties/_doc/2?refresh=true" -H 'Content-Type: application/json' -d'
{ "name": "Suburban Office Complex", "min_sqft": 2000, "max_sqft": 10000, "amenities": ["gym"] }'

# Both listings fit 4000 sqft
curl -X POST "http://localhost:9200/office_properties/_search" -H 'Content-Type: application/json' -d'
{
  "query": {
    "office_space_query": { "requested_sqft": 4000, "min_sqft_field": "min_sqft", "max_sqft_field": "max_sqft" }
  }
}'

# Only the suburban listing fits 4000 sqft and has a gym
curl -X POST "http://localhost:9200/office_properties/_search" -H 'Content-Type: application/json' -d'
{
  "query": {
    "office_space_with_amenities_query": {
      "requested_sqft": 4000, "min_sqft_field": "min_sqft", "max_sqft_field": "max_sqft",
      "amenities_field": "amenities", "required_amenities": ["gym"]
    }
  }
}'
```

See the [office plugin README](office-space-search-plugin/README.md#query-parameters) for all query parameters.

### Phone number analyzer plugin

`phone_analyzer` is an analyzer type the plugin registers, so a mapping can use it by name:

```bash
curl -X PUT "http://localhost:9200/contacts" -H 'Content-Type: application/json' -d'
{
  "mappings": {
    "properties": {
      "name":  { "type": "text" },
      "phone": { "type": "text", "analyzer": "phone_analyzer" }
    }
  }
}'

curl -X POST "http://localhost:9200/contacts/_doc/1?refresh=true" -H 'Content-Type: application/json' -d'
{ "name": "John Doe", "phone": "(555) 123-4567" }'

# A different format finds the same number
curl -X POST "http://localhost:9200/contacts/_search" -H 'Content-Type: application/json' -d'
{ "query": { "match": { "phone": "555.123.4567" } } }'

# Show the tokens
curl -X POST "http://localhost:9200/contacts/_analyze" -H 'Content-Type: application/json' -d'
{ "field": "phone", "text": "Contact me at (555) 123-4567 or 555.987.6543" }'
```

The [phone plugin README](phone-number-analyzer-plugin/README.md#usage) shows how to find numbers in free text and how to build your own analyzer from `phone_tokenizer` and `phone_normalize`.

## Manage the stack

```bash
docker compose logs -f                 # all logs
docker compose logs -f opensearch      # OpenSearch only
docker compose restart
docker compose down                    # stop, keep the data volume
docker compose down -v                 # stop and delete the data volume
```

## Rebuild after changing plugin code

```bash
./start-opensearch.sh
```

The script rebuilds both plugins and builds the image with `--no-cache`. If a plugin's index settings changed, delete the old indexes or run `docker compose down -v` first.

For a clean rebuild that also removes the image:

```bash
docker compose down -v
docker rmi custom-plugins-opensearch
./start-opensearch.sh
```

## Troubleshooting

**Plugins missing from `_cat/plugins`.** Check that both ZIP files exist, then look for plugin errors in the logs:

```bash
ls office-space-search-plugin/target/*.zip phone-number-analyzer-plugin/build/distributions/*.zip
docker compose logs opensearch | grep -i plugin
```

**OpenSearch doesn't start.** Check that ports 9200, 9600 and 5601 are free (`lsof -i :9200`), give Docker at least 2 GB of memory, and read `docker compose logs opensearch`.

**Heap size.** The stack uses a 512 MB heap. To change it, edit `OPENSEARCH_JAVA_OPTS` in `docker-compose.yml`, for example `-Xms1g -Xmx1g`.

## Security

This stack turns off the OpenSearch Security plugin (`DISABLE_SECURITY_PLUGIN=true`) and publishes its ports on `127.0.0.1` only. Use it only on your own machine, and don't change the ports to listen on other interfaces.

The stack is meant only for local use with security off. The compose healthcheck, `start-opensearch.sh`, `test-with-docker.sh` and Dashboards' `OPENSEARCH_HOSTS` all call OpenSearch over plain HTTP without credentials, so they stop working if you turn the Security plugin on.

To test the plugins with security on, install them into a cluster set up as described in [Installing OpenSearch with Docker](https://docs.opensearch.org/latest/install-and-configure/install-opensearch/docker/), or use an Amazon OpenSearch Service domain with fine-grained access control.

## Files

- `docker-compose.yml`: the OpenSearch and Dashboards services
- `Dockerfile.opensearch`: installs both plugin ZIPs into the OpenSearch 3.9.0 image
- `.dockerignore`: keeps the build context to the plugin ZIPs
- `start-opensearch.sh`: builds the plugins and starts the stack
