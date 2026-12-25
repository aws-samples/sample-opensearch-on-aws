package com.example.opensearch.plugin;

import org.opensearch.action.search.SearchResponse;
import org.opensearch.index.query.QueryBuilder;
import org.opensearch.plugins.Plugin;
import org.opensearch.search.SearchHit;
import org.opensearch.test.OpenSearchSingleNodeTestCase;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.opensearch.test.hamcrest.OpenSearchAssertions.assertHitCount;

/**
 * Runs the custom queries against real indexed data on an in-process single-node cluster
 * that has the plugin loaded.
 */
public class OfficeSpaceQuerySingleNodeTests extends OpenSearchSingleNodeTestCase {

    private static final String INDEX = "office_properties";

    @Override
    protected Collection<Class<? extends Plugin>> getPlugins() {
        return List.of(OfficeSpaceSearchPlugin.class);
    }

    @Override
    public void setUp() throws Exception {
        super.setUp();
        client().admin()
            .indices()
            .prepareCreate(INDEX)
            .setMapping("name", "type=text", "min_sqft", "type=integer", "max_sqft", "type=integer", "amenities", "type=keyword")
            .get();

        index("property1", "Downtown Office Complex", 1000, 5000, List.of("parking", "conference_room"));
        index("property2", "Midtown Business Center", 3000, 8000, List.of("gym"));
        index("property3", "Small Office Suites", 500, 2000, List.of("parking"));
        index("exact_match", "Exact Size Office", 2500, 2500, List.of());

        client().admin().indices().prepareRefresh(INDEX).get();
    }

    private void index(String id, String name, int minSqft, int maxSqft, List<String> amenities) {
        client().prepareIndex(INDEX)
            .setId(id)
            .setSource("name", name, "min_sqft", minSqft, "max_sqft", maxSqft, "amenities", amenities)
            .get();
    }

    private Set<String> search(QueryBuilder query) {
        SearchResponse response = client().prepareSearch(INDEX).setQuery(query).get();
        return Arrays.stream(response.getHits().getHits()).map(SearchHit::getId).collect(Collectors.toSet());
    }

    private Set<String> search(int requestedSqft) {
        return search(new OfficeSpaceQuery(requestedSqft, "min_sqft", "max_sqft"));
    }

    public void testFindsPropertiesThatFitTheRequest() {
        // 1000-5000 and 3000-8000 fit 4000 sqft; 500-2000 and 2500-2500 do not
        assertEquals(Set.of("property1", "property2"), search(4000));
    }

    public void testRangeBoundsAreInclusive() {
        // 2500 hits the exact 2500-2500 listing and sits inside 1000-5000
        assertEquals(Set.of("property1", "exact_match"), search(2500));
        // 2000 is the upper bound of 500-2000, so that listing matches too
        assertEquals(Set.of("property1", "property3"), search(2000));
        assertEquals(Set.of(), search(9000));
    }

    public void testHitCount() {
        SearchResponse response = client().prepareSearch(INDEX).setQuery(new OfficeSpaceQuery(4000, "min_sqft", "max_sqft")).get();
        assertHitCount(response, 2);
    }

    public void testAllAmenitiesRequired() {
        // Both listings fit 4000 sqft, but only property1 has parking and a conference room
        OfficeSpaceWithAmenitiesQuery query = new OfficeSpaceWithAmenitiesQuery(4000, "min_sqft", "max_sqft").amenities(
            "amenities",
            List.of("parking", "conference_room")
        );
        assertEquals(Set.of("property1"), search(query));
    }

    public void testAnyAmenity() {
        // property2 has a gym; nothing that fits 4000 sqft has a cafeteria
        OfficeSpaceWithAmenitiesQuery query = new OfficeSpaceWithAmenitiesQuery(4000, "min_sqft", "max_sqft").amenities(
            "amenities",
            List.of("gym", "cafeteria")
        ).requireAllAmenities(false);
        assertEquals(Set.of("property2"), search(query));
    }
}
