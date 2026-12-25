# Local OpenSearch 3.9.0 image with the office space plugin installed
FROM opensearchproject/opensearch:3.9.0
COPY target/office-space-search-plugin-1.0.0.zip /tmp/office-space-search-plugin.zip
RUN /usr/share/opensearch/bin/opensearch-plugin install --batch file:///tmp/office-space-search-plugin.zip \
    && rm -f /tmp/office-space-search-plugin.zip \
    && /usr/share/opensearch/bin/opensearch-plugin list
