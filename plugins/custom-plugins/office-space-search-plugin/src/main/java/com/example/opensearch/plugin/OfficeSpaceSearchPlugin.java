package com.example.opensearch.plugin;

import org.opensearch.plugins.Plugin;
import org.opensearch.plugins.SearchPlugin;

import java.util.List;

/**
 * Registers office_space_query and office_space_with_amenities_query.
 */
public class OfficeSpaceSearchPlugin extends Plugin implements SearchPlugin {

    @Override
    public List<QuerySpec<?>> getQueries() {
        return List.of(
            new QuerySpec<>(OfficeSpaceQuery.NAME, OfficeSpaceQuery::new, OfficeSpaceQuery::fromXContent),
            new QuerySpec<>(
                OfficeSpaceWithAmenitiesQuery.NAME,
                OfficeSpaceWithAmenitiesQuery::new,
                OfficeSpaceWithAmenitiesQuery::fromXContent
            )
        );
    }
}
