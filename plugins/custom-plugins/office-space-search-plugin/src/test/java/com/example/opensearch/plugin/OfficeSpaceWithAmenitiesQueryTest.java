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

public class OfficeSpaceWithAmenitiesQueryTest extends AbstractQueryTestCase<OfficeSpaceWithAmenitiesQuery> {

    @Override
    protected Collection<Class<? extends Plugin>> getPlugins() {
        return List.of(OfficeSpaceSearchPlugin.class, TestGeoShapeFieldMapperPlugin.class);
    }

    @Override
    protected OfficeSpaceWithAmenitiesQuery doCreateTestQueryBuilder() {
        OfficeSpaceWithAmenitiesQuery query = new OfficeSpaceWithAmenitiesQuery(randomIntBetween(0, 100_000), INT_FIELD_NAME, INT_FIELD_NAME);
        if (randomBoolean()) {
            // KEYWORD_FIELD_NAME is a keyword field the test framework maps for us
            query.amenities(KEYWORD_FIELD_NAME, randomList(1, 4, () -> randomAlphaOfLengthBetween(3, 10)));
        }
        return query.requireAllAmenities(randomBoolean());
    }

    @Override
    protected void doAssertLuceneQuery(OfficeSpaceWithAmenitiesQuery queryBuilder, Query query, QueryShardContext context) {
        assertThat(query, instanceOf(BooleanQuery.class));
        List<BooleanClause> clauses = ((BooleanQuery) query).clauses();
        // two range clauses, plus one clause for the amenities when there are any
        assertThat(clauses.size(), equalTo(queryBuilder.toString().contains("required_amenities") ? 3 : 2));
        for (BooleanClause clause : clauses) {
            assertThat(clause.occur(), equalTo(BooleanClause.Occur.MUST));
        }
    }

    public void testFromJson() throws IOException {
        String json = """
            {
              "office_space_with_amenities_query" : {
                "requested_sqft" : 4000,
                "min_sqft_field" : "min_sqft",
                "max_sqft_field" : "max_sqft",
                "amenities_field" : "amenities",
                "required_amenities" : [ "parking", "gym" ],
                "all_amenities_required" : false
              }
            }""";
        OfficeSpaceWithAmenitiesQuery expected = new OfficeSpaceWithAmenitiesQuery(4000, "min_sqft", "max_sqft").amenities(
            "amenities",
            List.of("parking", "gym")
        ).requireAllAmenities(false);
        assertEquals(expected, parseQuery(json));
    }

    public void testMissingRequestedSqftIsRejected() {
        String json = """
            { "office_space_with_amenities_query" : { "min_sqft_field" : "min_sqft", "max_sqft_field" : "max_sqft" } }""";
        Exception e = expectThrows(Exception.class, () -> parseQuery(json));
        assertThat(e.getMessage(), containsString("requires [requested_sqft]"));
    }

    public void testNegativeRequestedSqftIsRejected() {
        IllegalArgumentException e = expectThrows(
            IllegalArgumentException.class,
            () -> new OfficeSpaceWithAmenitiesQuery(-1, "min_sqft", "max_sqft")
        );
        assertThat(e.getMessage(), containsString("non-negative [requested_sqft]"));
    }

    public void testEmptyFieldNamesAreRejected() {
        expectThrows(IllegalArgumentException.class, () -> new OfficeSpaceWithAmenitiesQuery(4000, "", "max_sqft"));
        expectThrows(IllegalArgumentException.class, () -> new OfficeSpaceWithAmenitiesQuery(4000, "min_sqft", ""));
        OfficeSpaceWithAmenitiesQuery query = new OfficeSpaceWithAmenitiesQuery(4000, "min_sqft", "max_sqft");
        expectThrows(IllegalArgumentException.class, () -> query.amenities("", List.of("parking")));
    }

    public void testAmenitiesWithoutFieldAreRejected() {
        // Dropping the amenities would make the query match listings without them
        String json = """
            {
              "office_space_with_amenities_query" : {
                "requested_sqft" : 4000,
                "min_sqft_field" : "min_sqft",
                "max_sqft_field" : "max_sqft",
                "required_amenities" : [ "parking" ]
              }
            }""";
        Exception e = expectThrows(Exception.class, () -> parseQuery(json));
        assertThat(e.getMessage(), containsString("[required_amenities] requires [amenities_field]"));
    }

    public void testNonNumericFieldIsRejected() {
        OfficeSpaceWithAmenitiesQuery query = new OfficeSpaceWithAmenitiesQuery(4000, KEYWORD_FIELD_NAME, INT_FIELD_NAME);
        QueryShardException e = expectThrows(QueryShardException.class, () -> query.toQuery(createShardContext()));
        assertThat(e.getMessage(), containsString("must be numeric"));
    }

    public void testUnmappedFieldMatchesNothing() throws IOException {
        Query query = new OfficeSpaceWithAmenitiesQuery(4000, "no_such_field", INT_FIELD_NAME).toQuery(createShardContext());
        assertThat(query, instanceOf(MatchNoDocsQuery.class));
    }

    public void testAnyAmenityNeedsOneMatch() throws IOException {
        Query query = new OfficeSpaceWithAmenitiesQuery(4000, INT_FIELD_NAME, INT_FIELD_NAME).amenities(
            KEYWORD_FIELD_NAME,
            List.of("parking", "gym")
        ).requireAllAmenities(false).toQuery(createShardContext());
        BooleanQuery amenities = (BooleanQuery) ((BooleanQuery) query).clauses().get(2).query();
        assertThat(amenities.clauses(), hasSize(2));
        assertThat(amenities.getMinimumNumberShouldMatch(), equalTo(1));
    }
}
