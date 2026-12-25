package com.example.opensearch.plugin;

import org.apache.lucene.search.BooleanClause;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.MatchNoDocsQuery;
import org.apache.lucene.search.Query;
import org.opensearch.index.query.QueryShardContext;
import org.opensearch.index.query.QueryShardException;
import org.opensearch.plugins.Plugin;
import org.opensearch.test.AbstractQueryTestCase;
import org.opensearch.test.TestGeoShapeFieldMapperPlugin;

import java.io.IOException;
import java.util.Collection;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.instanceOf;

/**
 * Unit tests for the query builder. AbstractQueryTestCase also runs ~20 inherited checks
 * (JSON round trip, wire serialization, equals/hashCode, unknown fields, boost and _name handling).
 */
public class OfficeSpaceQueryTest extends AbstractQueryTestCase<OfficeSpaceQuery> {

    // Register the plugin so the test parser knows "office_space_query".
    // The base class also maps a geo_shape test field, and geo_shape is not in core OpenSearch,
    // so register the test framework's geo_shape mapper too.
    @Override
    protected Collection<Class<? extends Plugin>> getPlugins() {
        return List.of(OfficeSpaceSearchPlugin.class, TestGeoShapeFieldMapperPlugin.class);
    }

    @Override
    protected OfficeSpaceQuery doCreateTestQueryBuilder() {
        // INT_FIELD_NAME is an integer field the test framework maps for us
        return new OfficeSpaceQuery(randomIntBetween(0, 100_000), INT_FIELD_NAME, INT_FIELD_NAME);
    }

    @Override
    protected void doAssertLuceneQuery(OfficeSpaceQuery queryBuilder, Query query, QueryShardContext context) {
        // The framework has already unwrapped any BoostQuery before calling this method
        assertThat(query, instanceOf(BooleanQuery.class));
        BooleanQuery booleanQuery = (BooleanQuery) query;
        assertThat(booleanQuery.clauses(), hasSize(2));
        for (BooleanClause clause : booleanQuery.clauses()) {
            // Lucene 10: BooleanClause is a record, so use occur() instead of getOccur()
            assertThat(clause.occur(), equalTo(BooleanClause.Occur.MUST));
        }
    }

    public void testFromJson() throws IOException {
        String json = """
            {
              "office_space_query" : {
                "requested_sqft" : 5000,
                "min_sqft_field" : "min_sqft",
                "max_sqft_field" : "max_sqft",
                "boost" : 2.0
              }
            }""";

        OfficeSpaceQuery parsed = (OfficeSpaceQuery) parseQuery(json);
        assertEquals(5000, parsed.getRequestedSqft());
        assertEquals("min_sqft", parsed.getMinSqftField());
        assertEquals("max_sqft", parsed.getMaxSqftField());
        assertEquals(2.0f, parsed.boost(), 0.0001f);
    }

    public void testMissingRequestedSqftIsRejected() {
        String json = """
            { "office_space_query" : { "min_sqft_field" : "min_sqft", "max_sqft_field" : "max_sqft" } }""";
        Exception e = expectThrows(Exception.class, () -> parseQuery(json));
        assertThat(e.getMessage(), containsString("requested_sqft"));
    }

    public void testUnmappedFieldMatchesNothing() throws IOException {
        Query query = new OfficeSpaceQuery(4000, "no_such_field", INT_FIELD_NAME).toQuery(createShardContext());
        assertThat(query, instanceOf(MatchNoDocsQuery.class));
    }

    public void testNonNumericFieldIsRejected() {
        OfficeSpaceQuery query = new OfficeSpaceQuery(4000, TEXT_FIELD_NAME, INT_FIELD_NAME);
        QueryShardException e = expectThrows(QueryShardException.class, () -> query.toQuery(createShardContext()));
        assertThat(e.getMessage(), containsString("must be numeric"));
    }
}
