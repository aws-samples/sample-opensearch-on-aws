package com.example.opensearch.plugin;

import org.apache.lucene.analysis.TokenFilter;
import org.apache.lucene.analysis.TokenStream;
import org.apache.lucene.analysis.tokenattributes.CharTermAttribute;
import org.apache.lucene.analysis.tokenattributes.PositionIncrementAttribute;
import org.apache.lucene.analysis.tokenattributes.TypeAttribute;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Normalizes {@code <PHONE>} tokens to 10 digits (5551234567) and, when enabled, also emits
 * (555) 123-4567, 555-123-4567 and 555.123.4567 at the same position.
 */
public final class PhoneNumberNormalizationFilter extends TokenFilter {

    private final CharTermAttribute termAtt = addAttribute(CharTermAttribute.class);
    private final TypeAttribute typeAtt = addAttribute(TypeAttribute.class);
    private final PositionIncrementAttribute posIncrAtt = addAttribute(PositionIncrementAttribute.class);

    private final boolean generateMultipleFormats;

    // State for emitting the extra formats
    private State currentState;
    private List<String> formats;
    private int formatIndex;

    public PhoneNumberNormalizationFilter(TokenStream input, boolean generateMultipleFormats) {
        super(input);
        this.generateMultipleFormats = generateMultipleFormats;
    }

    @Override
    public boolean incrementToken() throws IOException {
        // Emit pending formats first, at the same position as the normalized token
        if (formats != null && formatIndex < formats.size()) {
            restoreState(currentState);
            termAtt.setEmpty().append(formats.get(formatIndex++));
            posIncrAtt.setPositionIncrement(0);
            return true;
        }
        formats = null;

        if (input.incrementToken() == false) {
            return false;
        }

        if ("<PHONE>".equals(typeAtt.type())) {
            String digits = normalize(termAtt.toString());
            if (digits != null) {
                termAtt.setEmpty().append(digits);
                if (generateMultipleFormats) {
                    currentState = captureState();
                    formats = formatsFor(digits);
                    formatIndex = 0;
                }
            }
        }
        return true;
    }

    /** Returns the 10-digit form, or null if the input is not a 10-digit (or 1 + 10-digit) number. */
    static String normalize(String phone) {
        String digits = phone.replaceAll("[^0-9]", "");
        if (digits.length() == 11 && digits.startsWith("1")) {
            digits = digits.substring(1);
        }
        return digits.length() == 10 ? digits : null;
    }

    static List<String> formatsFor(String d) {
        List<String> out = new ArrayList<>(3);
        out.add("(" + d.substring(0, 3) + ") " + d.substring(3, 6) + "-" + d.substring(6));
        out.add(d.substring(0, 3) + "-" + d.substring(3, 6) + "-" + d.substring(6));
        out.add(d.substring(0, 3) + "." + d.substring(3, 6) + "." + d.substring(6));
        return out;
    }

    @Override
    public void reset() throws IOException {
        super.reset();
        currentState = null;
        formats = null;
        formatIndex = 0;
    }
}
