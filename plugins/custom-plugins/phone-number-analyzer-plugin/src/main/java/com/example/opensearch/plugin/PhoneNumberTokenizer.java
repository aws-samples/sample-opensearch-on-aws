package com.example.opensearch.plugin;

import org.apache.lucene.analysis.Tokenizer;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.analysis.tokenattributes.OffsetAttribute;
import org.apache.lucene.analysis.tokenattributes.TypeAttribute;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tokenizer that extracts North American phone numbers from text and emits each one as a token
 * of type {@code <PHONE>}. Everything else in the text is dropped.
 *
 * Matches (555) 123-4567, 555-123-4567, 555.123.4567, 555 123 4567, +1-555-123-4567 and 1 (555) 123-4567.
 */
public final class PhoneNumberTokenizer extends Tokenizer {

    // (?<!\d) and (?!\d) stop matches inside longer digit runs.
    // [-.\s]? allows a dash, dot or space between groups, so "(555) 123-4567" matches.
    static final Pattern PHONE_PATTERN = Pattern.compile(
        "(?<!\\d)(?:\\+?1[-.\\s]?)?\\(?(\\d{3})\\)?[-.\\s]?(\\d{3})[-.\\s]?(\\d{4})(?!\\d)"
    );

    private final CharTermAttribute termAtt = addAttribute(CharTermAttribute.class);
    private final OffsetAttribute offsetAtt = addAttribute(OffsetAttribute.class);
    private final TypeAttribute typeAtt = addAttribute(TypeAttribute.class);

    private String inputText;
    private Matcher matcher;

    @Override
    public boolean incrementToken() throws IOException {
        clearAttributes();

        if (inputText == null) {
            inputText = readInput();
            matcher = PHONE_PATTERN.matcher(inputText);
        }

        if (matcher.find()) {
            termAtt.append(matcher.group());
            // correctOffset() maps offsets back to the original text when a char filter changed it
            offsetAtt.setOffset(correctOffset(matcher.start()), correctOffset(matcher.end()));
            typeAtt.setType("<PHONE>");
            return true;
        }
        return false;
    }

    @Override
    public void end() throws IOException {
        super.end();
        // Report the end of the input as the final offset (used for highlighting and multi-valued fields)
        int finalOffset = correctOffset(inputText == null ? 0 : inputText.length());
        offsetAtt.setOffset(finalOffset, finalOffset);
    }

    private String readInput() throws IOException {
        StringBuilder sb = new StringBuilder();
        char[] buffer = new char[1024];
        int numCharsRead;
        while ((numCharsRead = input.read(buffer)) != -1) {
            sb.append(buffer, 0, numCharsRead);
        }
        return sb.toString();
    }

    @Override
    public void reset() throws IOException {
        super.reset();
        inputText = null;
        matcher = null;
    }
}
