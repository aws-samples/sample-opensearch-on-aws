package com.example.opensearch.plugin;

import org.apache.lucene.search.BooleanClause;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.Query;
import org.opensearch.index.query.QueryShardContext;
import org.opensearch.plugins.Plugin;
import org.opensearch.test.AbstractQueryTestCase;
import org.opensearch.test.TestGeoShapeFieldMapperPlugin;

import java.io.IOException;
import java.util.Collection;
import java.util.List;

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
