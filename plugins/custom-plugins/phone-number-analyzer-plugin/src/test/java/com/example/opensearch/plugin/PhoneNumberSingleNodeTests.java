package com.example.opensearch.plugin;

import org.opensearch.action.search.SearchResponse;
import org.opensearch.common.settings.Settings;
import org.opensearch.core.xcontent.XContentBuilder;
import org.opensearch.index.query.QueryBuilders;
import org.opensearch.plugins.Plugin;
import org.opensearch.search.SearchHit;
import org.opensearch.test.OpenSearchSingleNodeTestCase;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.opensearch.common.xcontent.XContentFactory.jsonBuilder;

/**
 * Indexes and searches contacts on an in-process single-node cluster that has the plugin loaded.
 * The index matches the "contacts" example in the README.
 */
public class PhoneNumberSingleNodeTests extends OpenSearchSingleNodeTestCase {

    private static final String INDEX = "contacts";

    @Override
    protected Collection<Class<? extends Plugin>> getPlugins() {
        return List.of(PhoneNumberAnalysisPlugin.class);
    }

    @Override
    public void setUp() throws Exception {
        super.setUp();
        // phone_chain is built from the plugin's tokenizer and token filter; phone_analyzer is the plugin's analyzer type
        Settings settings = Settings.builder()
            .put("index.analysis.analyzer.phone_chain.tokenizer", "phone_tokenizer")
            .putList("index.analysis.analyzer.phone_chain.filter", "phone_normalize")
            .build();
        client().admin().indices().prepareCreate(INDEX).setSettings(settings).setMapping(mapping()).get();

        index("1", "John Doe", "(555) 123-4567", "Call John at 555-123-4567 or his mobile +1-555-987-6543");
        index("2", "Jane Smith", "555.456.7890", "Office: (555) 456-7890");
        client().admin().indices().prepareRefresh(INDEX).get();
    }

    private static XContentBuilder mapping() throws IOException {
        return jsonBuilder().startObject()
            .startObject("properties")
            .startObject("name").field("type", "text").endObject()
            .startObject("phone").field("type", "text").field("analyzer", "phone_analyzer").endObject()
            .startObject("notes")
            .field("type", "text")
            .startObject("fields")
            .startObject("phones").field("type", "text").field("analyzer", "phone_chain").endObject()
            .endObject()
            .endObject()
            .endObject()
            .endObject();
    }

    private void index(String id, String name, String phone, String notes) {
        client().prepareIndex(INDEX).setId(id).setSource("name", name, "phone", phone, "notes", notes).get();
    }

    private Set<String> match(String field, String text) {
        SearchResponse response = client().prepareSearch(INDEX).setQuery(QueryBuilders.matchQuery(field, text)).get();
        return Arrays.stream(response.getHits().getHits()).map(SearchHit::getId).collect(Collectors.toSet());
    }

    public void testAnyFormatFindsTheNumber() {
        // Indexed as "(555) 123-4567"
        assertEquals(Set.of("1"), match("phone", "5551234567"));
        assertEquals(Set.of("1"), match("phone", "555.123.4567"));
        assertEquals(Set.of("1"), match("phone", "+1 555 123 4567"));
        // Indexed as "555.456.7890"
        assertEquals(Set.of("2"), match("phone", "(555) 456-7890"));
    }

    public void testUnknownNumberMatchesNothing() {
        assertEquals(Set.of(), match("phone", "(555) 000-0000"));
    }

    public void testNumbersInFreeText() {
        // The mobile number only appears in contact 1's notes
        assertEquals(Set.of("1"), match("notes.phones", "(555) 987-6543"));
        // Only phone numbers are indexed in notes.phones, so the shared "555" area code doesn't match contact 2
        assertEquals(Set.of("1"), match("notes.phones", "(555) 123-4567"));
    }

    public void testNotesKeepsTheWords() {
        // The notes field itself uses the standard analyzer, so word searches still work
        assertEquals(Set.of("2"), match("notes", "office"));
    }
}
