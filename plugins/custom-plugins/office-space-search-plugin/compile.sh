#!/bin/bash
# Builds the Office Space Search Plugin for OpenSearch 3.9.0 with Maven (JDK 21 required)

set -e

echo "Office Space Search Plugin - Build for OpenSearch 3.9.0"
echo "======================================================="

# Check the JDK the build will use: Gradle and Maven use JAVA_HOME when it's set, not the java on PATH
JAVA_BIN="${JAVA_HOME:+$JAVA_HOME/bin/}java"
JAVA_VERSION=$("$JAVA_BIN" -version 2>&1 | awk -F '"' '/version/ {print $2}' | awk -F. '{print $1}')
if [ -z "$JAVA_VERSION" ] || [ "$JAVA_VERSION" -lt 21 ]; then
    echo "x Java 21 or later is required for OpenSearch 3.x plugins (found: ${JAVA_VERSION:-none})"
    exit 1
fi

# Compiles, runs the unit and single-node tests, then packages the ZIP (assembly runs in the package phase)
mvn -q clean package

echo "+ Plugin ZIP created at target/office-space-search-plugin-1.0.0.zip"
echo ""
echo "Self-managed install:"
echo "  bin/opensearch-plugin install file://$(pwd)/target/office-space-search-plugin-1.0.0.zip"
echo ""
echo "Amazon OpenSearch Service: upload the ZIP to S3, then run"
echo "  aws opensearch create-package --package-type ZIP-PLUGIN --engine-version OpenSearch_3.9 ..."
