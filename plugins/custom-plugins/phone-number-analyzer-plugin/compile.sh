#!/bin/bash
# Builds the Phone Number Analyzer Plugin for OpenSearch 3.9.0 with Gradle (JDK 21 required)

set -e

echo "Phone Number Analyzer Plugin - Build for OpenSearch 3.9.0"
echo "========================================================="

# Check the JDK the build will use: Gradle and Maven use JAVA_HOME when it's set, not the java on PATH
JAVA_BIN="${JAVA_HOME:+$JAVA_HOME/bin/}java"
JAVA_VERSION=$("$JAVA_BIN" -version 2>&1 | awk -F '"' '/version/ {print $2}' | awk -F. '{print $1}')
if [ -z "$JAVA_VERSION" ] || [ "$JAVA_VERSION" -lt 21 ]; then
    echo "x Java 21 or later is required for OpenSearch 3.x plugins (found: ${JAVA_VERSION:-none})"
    exit 1
fi
if [ "$JAVA_VERSION" -gt 25 ]; then
    echo "x The Gradle 9.2 wrapper runs on JDK 21-25 (found: $JAVA_VERSION)."
    echo "  Set JAVA_HOME to JDK 21, for example: export JAVA_HOME=\$(/usr/libexec/java_home -v 21)"
    exit 1
fi

# Compiles, runs the tests and creates the plugin ZIP
./gradlew clean build

echo "+ Plugin ZIP created at build/distributions/phone-number-analyzer-plugin-1.0.0.zip"
echo ""
echo "Self-managed install:"
echo "  bin/opensearch-plugin install file://$(pwd)/build/distributions/phone-number-analyzer-plugin-1.0.0.zip"
echo ""
echo "Amazon OpenSearch Service: upload the ZIP to S3, then run"
echo "  aws opensearch create-package --package-type ZIP-PLUGIN --engine-version OpenSearch_3.9 ..."
