# Office Space Search Plugin

An OpenSearch 3.9 search plugin that adds the `office_space_query` and `office_space_with_amenities_query` query types. It matches documents where a requested value falls inside the document's own min/max range:

```
min_sqft_field <= requested_sqft <= max_sqft_field
```

The field names are parameters, so the same query also works for price bands, age ranges or venue capacity.

## Components

- `OfficeSpaceSearchPlugin` - `Plugin` + `SearchPlugin`; registers the query with `QuerySpec`
- `OfficeSpaceQuery` - `AbstractQueryBuilder` that parses the JSON, serializes between nodes and builds the Lucene query through each field's `MappedFieldType.rangeQuery()`
- `OfficeSpaceWithAmenitiesQuery` - the same range match, plus amenities that must all match (`all_amenities_required: true`, the default) or at least one

Both fields must be numeric (`integer`, `long`, `short`, ...). If a field is not mapped in an index, the query matches nothing in that index, like the built-in `range` query.

## Build

Requires JDK 21 and Maven 3.9+.

```bash
./compile.sh          # mvn clean package: compiles, runs tests, creates the ZIP
```

Output: `target/office-space-search-plugin-1.0.0.zip` (plugin JAR and `plugin-descriptor.properties` at the ZIP root).

## Test

- `OfficeSpaceQueryTest` extends `AbstractQueryTestCase` and also runs the framework's built-in checks (JSON round trip, serialization, equals/hashCode, unknown fields, boost, `_name`)
- `OfficeSpaceWithAmenitiesQueryTest` does the same for the amenities query
- `OfficeSpaceQuerySingleNodeTests` indexes listings into an in-process node with the plugin loaded and checks the hits for both queries

## Run locally with Docker

```bash
./test-with-docker.sh   # builds the plugin, starts OpenSearch 3.9.0 with it installed, runs plugin-demo.py
```

## Usage

```json
PUT /office_properties
{
  "mappings": {
    "properties": {
      "name":     { "type": "text" },
      "min_sqft": { "type": "integer" },
      "max_sqft": { "type": "integer" }
    }
  }
}

POST /office_properties/_search
{
  "query": {
    "office_space_query": {
      "requested_sqft": 4000,
      "min_sqft_field": "min_sqft",
      "max_sqft_field": "max_sqft",
      "boost": 1.5,
      "_name": "fits_4000"
    }
  }
}
```

## Deploy to Amazon OpenSearch Service

Upload the ZIP to S3 in the domain's Region, then:

```bash
aws opensearch create-package \
    --package-name office-space-search-plugin \
    --package-type ZIP-PLUGIN \
    --package-source S3BucketName=amzn-s3-demo-bucket,S3Key=plugins/office-space-search-plugin-1.0.0.zip \
    --engine-version OpenSearch_3.9

aws opensearch associate-package --domain-name my-domain --package-id pkg-EXAMPLE
```

See Part 2 of the blog series for the full workflow and prerequisites.

## Requirements

- OpenSearch 3.9.0 (descriptor `opensearch.version` must match the engine version exactly)
- JDK 21+
- Maven 3.9+

## License

This project is provided as an example for educational purposes.
