package com.example.opensearch.plugin;

import org.apache.lucene.analysis.TokenStream;
import org.opensearch.test.OpenSearchTokenStreamTestCase;

import java.io.IOException;

/**
 * Token-level tests for the analyzer. Offsets refer to the original text.
 */
public class PhoneNumberAnalyzerTest extends OpenSearchTokenStreamTestCase {

    public void testPhoneNumberExtraction() throws IOException {
        // "Call me at " is 11 chars, "(555) 123-4567" ends at 25, " or " ends at 29, "555.987.6543" ends at 41
        String text = "Call me at (555) 123-4567 or 555.987.6543";
        try (PhoneNumberAnalyzer analyzer = new PhoneNumberAnalyzer(false)) {
            TokenStream stream = analyzer.tokenStream("field", text);
            assertTokenStreamContents(
                stream,
                new String[] { "5551234567", "5559876543" },
                new int[] { 11, 29 },
                new int[] { 25, 41 },
                new String[] { "<PHONE>", "<PHONE>" },
                new int[] { 1, 1 }
            );
        }
    }

    public void testMultipleFormats() throws IOException {
        try (PhoneNumberAnalyzer analyzer = new PhoneNumberAnalyzer(true)) {
            TokenStream stream = analyzer.tokenStream("field", "555-123-4567");
            assertTokenStreamContents(
                stream,
                new String[] { "5551234567", "(555) 123-4567", "555-123-4567", "555.123.4567" },
                new int[] { 0, 0, 0, 0 },
                new int[] { 12, 12, 12, 12 },
                new String[] { "<PHONE>", "<PHONE>", "<PHONE>", "<PHONE>" },
                new int[] { 1, 0, 0, 0 } // extra formats share the position of the normalized token
            );
        }
    }

    public void testInternationalFormat() throws IOException {
        try (PhoneNumberAnalyzer analyzer = new PhoneNumberAnalyzer(false)) {
            TokenStream stream = analyzer.tokenStream("field", "Call +1-555-123-4567 for support");
            assertTokenStreamContents(
                stream,
                new String[] { "5551234567" },
                new int[] { 5 },
                new int[] { 20 },
                new String[] { "<PHONE>" },
                new int[] { 1 }
            );
        }
    }

    public void testSpaceSeparatedFormat() throws IOException {
        try (PhoneNumberAnalyzer analyzer = new PhoneNumberAnalyzer(false)) {
            assertTokenStreamContents(analyzer.tokenStream("field", "Office: 555 456 7890"), new String[] { "5554567890" });
        }
    }

    public void testNoPhoneNumbers() throws IOException {
        try (PhoneNumberAnalyzer analyzer = new PhoneNumberAnalyzer(false)) {
            assertTokenStreamContents(analyzer.tokenStream("field", "This text has no phone numbers in it"), new String[] {});
        }
    }

    public void testLongerDigitRunsAreIgnored() throws IOException {
        try (PhoneNumberAnalyzer analyzer = new PhoneNumberAnalyzer(false)) {
            assertTokenStreamContents(analyzer.tokenStream("field", "Order 123456789012345 shipped"), new String[] {});
        }
    }

    public void testMixedContent() throws IOException {
        // "Contact John at " is 16 chars
        String text = "Contact John at (555) 123-4567 or email john@example.com";
        try (PhoneNumberAnalyzer analyzer = new PhoneNumberAnalyzer(false)) {
            assertTokenStreamContents(
                analyzer.tokenStream("field", text),
                new String[] { "5551234567" },
                new int[] { 16 },
                new int[] { 30 },
                new String[] { "<PHONE>" },
                new int[] { 1 }
            );
        }
    }
}
