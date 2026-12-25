# Custom plugins for Amazon OpenSearch Service (OpenSearch 3.9)

Two sample OpenSearch plugins, built and tested against OpenSearch 3.9.0, with the steps to deploy them to an Amazon OpenSearch Service domain.

| Plugin | Type | What it adds |
|---|---|---|
| [office-space-search-plugin](office-space-search-plugin/) | `SearchPlugin` | `office_space_query` matches documents where a requested value falls inside the document's min/max range. `office_space_with_amenities_query` adds required amenities. |
| [phone-number-analyzer-plugin](phone-number-analyzer-plugin/) | `AnalysisPlugin` | `phone_tokenizer`, `phone_normalize` and `phone_analyzer` extract phone numbers from text and normalize them, so a search in one format finds numbers indexed in another. |

The phone plugin project also has an example tokenizer, token filter and multi-language analyzer under `src/main/java/com/example/opensearch/plugin/examples/`, with tests. The plugin doesn't register them.

## Requirements

- JDK 21 to 25. Both builds compile for Java 21. The Maven build also works on newer JDKs, but the phone plugin's Gradle 9.2 wrapper runs only on JDK 21 to 25.
- Maven 3.9 or later for the search plugin
- Docker, to run OpenSearch 3.9.0 locally (optional), and Python 3.10 or later for `plugin-demo.py`. The scripts install its pinned dependencies into a virtual environment.
- AWS CLI v2 and an Amazon OpenSearch Service domain on OpenSearch 3.9, to deploy (optional)

## Build and test

```bash
cd office-space-search-plugin && ./compile.sh      # target/office-space-search-plugin-1.0.0.zip
cd ../phone-number-analyzer-plugin && ./compile.sh # build/distributions/phone-number-analyzer-plugin-1.0.0.zip
```

Each build runs the unit tests and tests that index and search documents on an in-process single-node cluster before it creates the ZIP.

## Run locally with Docker

```bash
./start-opensearch.sh
```

This builds both plugins and starts OpenSearch 3.9.0 and OpenSearch Dashboards 3.9.0 with the plugins installed, with security turned off for local testing. See [DOCKER_SETUP.md](DOCKER_SETUP.md).

## Deploy to Amazon OpenSearch Service

Upload each ZIP to Amazon S3 in the domain's Region, create a `ZIP-PLUGIN` package with `--engine-version OpenSearch_3.9`, wait for validation, and associate it with the domain. The domain needs the `Policy-Min-TLS-1-2-PFS-2023-10` TLS security policy. See [Managing custom plugins in Amazon OpenSearch Service](https://docs.aws.amazon.com/opensearch-service/latest/developerguide/custom-plugins.html).

## Cost

Building and running the plugins locally costs nothing. Deploying them uses an Amazon OpenSearch Service domain you already run, and a few kilobytes in Amazon S3. Associating, updating or removing a plugin runs a blue/green deployment on the domain, which temporarily adds nodes while it runs. See [Amazon OpenSearch Service pricing](https://aws.amazon.com/opensearch-service/pricing/).

## Clean up

Local Docker setup:

```bash
docker compose down -v
```

Amazon OpenSearch Service, in this order:

1. Delete or reindex every index that uses `phone_analyzer`, `phone_tokenizer` or `phone_normalize`. If an index still uses the analysis plugin, dissociating it stays stuck in `Processing`.
2. Dissociate each package from the domain, and wait until it no longer appears in `aws opensearch list-packages-for-domain`:

   ```bash
   aws opensearch dissociate-package --domain-name <domain-name> --package-id <package-id>
   ```

3. Delete the packages and the ZIPs in S3:

   ```bash
   aws opensearch delete-package --package-id <package-id>
   aws s3 rm s3://<bucket>/<prefix>/office-space-search-plugin-1.0.0.zip
   aws s3 rm s3://<bucket>/<prefix>/phone-number-analyzer-plugin-1.0.0.zip
   ```

## Security

See [THREAT_MODEL.md](THREAT_MODEL.md) for the threat model.

- The Docker setup turns off the OpenSearch Security plugin and publishes its ports on `127.0.0.1` only. Use it only on your own machine, and don't change the ports to listen on other interfaces.
- Plugin code runs inside the OpenSearch JVM with the same permissions as OpenSearch. Review it before you install it.
- Amazon OpenSearch Service scans each package's dependencies for known vulnerabilities. Issues caused by custom plugin code aren't eligible for SLA credits, so test on a staging domain first.

## Third-party files

`phone-number-analyzer-plugin/gradlew`, `gradlew.bat` and `gradle/wrapper/gradle-wrapper.jar` are the Gradle wrapper, distributed by Gradle under the Apache License 2.0. See [phone-number-analyzer-plugin/NOTICE](phone-number-analyzer-plugin/NOTICE), and [THIRD-PARTY-LICENSES](THIRD-PARTY-LICENSES) for the license text and the software the builds and scripts download. The wrapper checks the Gradle distribution it downloads against `distributionSha256Sum` in `gradle-wrapper.properties`.

## Tested with

OpenSearch 3.9.0, JDK 21, Maven 3.10, Gradle 9.2, and a 10-node Amazon OpenSearch Service domain on OpenSearch 3.9 in us-east-1.
