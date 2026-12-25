package com.example.opensearch.plugin;

import org.opensearch.common.settings.Settings;
import org.opensearch.env.Environment;
import org.opensearch.index.analysis.AnalysisTestsHelper;
import org.opensearch.index.analysis.NamedAnalyzer;
import org.opensearch.test.OpenSearchTestCase;
import org.opensearch.test.OpenSearchTokenStreamTestCase;

import java.io.IOException;

/**
 * Checks that the plugin registers its components under the names used in index settings.
 */
public class PhoneNumberAnalysisPluginTest extends OpenSearchTokenStreamTestCase {

    public void testComponentsAreRegisteredByName() throws IOException {
        Settings settings = Settings.builder()
            .put(Environment.PATH_HOME_SETTING.getKey(), createTempDir().toString())
            // Built-in style: analyzer type provided by the plugin
            .put("index.analysis.analyzer.phone_index.type", "phone_analyzer")
            .put("index.analysis.analyzer.phone_index.generate_formats", true)
            .put("index.analysis.analyzer.phone_search.type", "phone_analyzer")
            // Custom chain built from the plugin's tokenizer and token filter
            .put("index.analysis.analyzer.custom_phone.tokenizer", "phone_tokenizer")
            .putList("index.analysis.analyzer.custom_phone.filter", "phone_normalize")
            .build();

        OpenSearchTestCase.TestAnalysis analysis = AnalysisTestsHelper.createTestAnalysisFromSettings(
            settings,
            new PhoneNumberAnalysisPlugin()
        );

        // Index side keeps the formatted variants
        NamedAnalyzer index = analysis.indexAnalyzers.get("phone_index");
        assertNotNull(index);
        assertTokenStreamContents(
            index.tokenStream("phone", "555.123.4567"),
            new String[] { "5551234567", "(555) 123-4567", "555-123-4567", "555.123.4567" }
        );

        // Search side reduces any format to the 10 digits
        NamedAnalyzer search = analysis.indexAnalyzers.get("phone_search");
        assertNotNull(search);
        assertTokenStreamContents(search.tokenStream("phone", "(555) 123-4567"), new String[] { "5551234567" });

        NamedAnalyzer custom = analysis.indexAnalyzers.get("custom_phone");
        assertTokenStreamContents(custom.tokenStream("notes", "Call +1 555 987 6543 today"), new String[] { "5559876543" });
    }
}
