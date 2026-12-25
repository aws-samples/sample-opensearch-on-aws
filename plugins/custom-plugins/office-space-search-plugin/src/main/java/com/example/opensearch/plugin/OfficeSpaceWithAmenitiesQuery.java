package com.example.opensearch.plugin;

import org.apache.lucene.search.BooleanClause;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.MatchNoDocsQuery;
import org.apache.lucene.search.Query;
import org.opensearch.core.common.ParsingException;
import org.opensearch.core.common.io.stream.StreamInput;
import org.opensearch.core.common.io.stream.StreamOutput;
import org.opensearch.core.xcontent.XContentBuilder;
import org.opensearch.core.xcontent.XContentParser;
import org.opensearch.index.mapper.MappedFieldType;
import org.opensearch.index.query.AbstractQueryBuilder;
import org.opensearch.index.query.QueryShardContext;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Like office_space_query, plus a list of amenities that must all match (or, with
 * all_amenities_required=false, at least one).
 */
public class OfficeSpaceWithAmenitiesQuery extends AbstractQueryBuilder<OfficeSpaceWithAmenitiesQuery> {
    public static final String NAME = "office_space_with_amenities_query";

    private final int requestedSqft;
    private final String minSqftField;
    private final String maxSqftField;
    private String amenitiesField;
    private List<String> requiredAmenities = new ArrayList<>();
    private boolean allAmenitiesRequired = true;

    public OfficeSpaceWithAmenitiesQuery(int requestedSqft, String minSqftField, String maxSqftField) {
        if (minSqftField == null || maxSqftField == null) {
            throw new IllegalArgumentException("[" + NAME + "] requires [min_sqft_field] and [max_sqft_field]");
        }
        this.requestedSqft = requestedSqft;
        this.minSqftField = minSqftField;
        this.maxSqftField = maxSqftField;
    }

    public OfficeSpaceWithAmenitiesQuery(StreamInput in) throws IOException {
        super(in); // boost and _name
        requestedSqft = in.readInt();
        minSqftField = in.readString();
        maxSqftField = in.readString();
        amenitiesField = in.readOptionalString();
        requiredAmenities = in.readStringList();
        allAmenitiesRequired = in.readBoolean();
    }

    @Override
    protected void doWriteTo(StreamOutput out) throws IOException {
        out.writeInt(requestedSqft);
        out.writeString(minSqftField);
        out.writeString(maxSqftField);
        out.writeOptionalString(amenitiesField);
        out.writeStringCollection(requiredAmenities);
        out.writeBoolean(allAmenitiesRequired);
    }

    // Fluent API methods
    public OfficeSpaceWithAmenitiesQuery amenities(String amenitiesField, List<String> amenities) {
        this.amenitiesField = amenitiesField;
        this.requiredAmenities = new ArrayList<>(amenities);
        return this;
    }

    public OfficeSpaceWithAmenitiesQuery requireAllAmenities(boolean required) {
        this.allAmenitiesRequired = required;
        return this;
    }

    @Override
    protected Query doToQuery(QueryShardContext context) throws IOException {
        MappedFieldType minType = context.fieldMapper(minSqftField);
        MappedFieldType maxType = context.fieldMapper(maxSqftField);
        if (minType == null || maxType == null) {
            return new MatchNoDocsQuery("square footage field is not mapped");
        }

        BooleanQuery.Builder boolQuery = new BooleanQuery.Builder();
        boolQuery.add(minType.rangeQuery(null, requestedSqft, true, true, null, null, null, context), BooleanClause.Occur.MUST);
        boolQuery.add(maxType.rangeQuery(requestedSqft, null, true, true, null, null, null, context), BooleanClause.Occur.MUST);

        if (amenitiesField != null && requiredAmenities.isEmpty() == false) {
            MappedFieldType amenitiesType = context.fieldMapper(amenitiesField);
            if (amenitiesType == null) {
                return new MatchNoDocsQuery("amenities field is not mapped");
            }
            BooleanQuery.Builder amenitiesQuery = new BooleanQuery.Builder();
            BooleanClause.Occur occur = allAmenitiesRequired ? BooleanClause.Occur.MUST : BooleanClause.Occur.SHOULD;
            for (String amenity : requiredAmenities) {
                // termQuery() on a keyword field type applies the field's normalizer, if any
                amenitiesQuery.add(amenitiesType.termQuery(amenity, context), occur);
            }
            if (allAmenitiesRequired == false) {
                amenitiesQuery.setMinimumNumberShouldMatch(1);
            }
            boolQuery.add(amenitiesQuery.build(), BooleanClause.Occur.MUST);
        }

        return boolQuery.build(); // boost and _name are applied by AbstractQueryBuilder
    }

    @Override
    protected void doXContent(XContentBuilder builder, Params params) throws IOException {
        builder.startObject(NAME);
        builder.field("requested_sqft", requestedSqft);
        builder.field("min_sqft_field", minSqftField);
        builder.field("max_sqft_field", maxSqftField);
        if (amenitiesField != null) {
            builder.field("amenities_field", amenitiesField);
        }
        if (requiredAmenities.isEmpty() == false) {
            builder.field("required_amenities", requiredAmenities);
        }
        builder.field("all_amenities_required", allAmenitiesRequired);
        printBoostAndQueryName(builder);
        builder.endObject();
    }

    public static OfficeSpaceWithAmenitiesQuery fromXContent(XContentParser parser) throws IOException {
        int requestedSqft = 0;
        String minSqftField = null;
        String maxSqftField = null;
        String amenitiesField = null;
        List<String> requiredAmenities = new ArrayList<>();
        boolean allAmenitiesRequired = true;
        float boost = AbstractQueryBuilder.DEFAULT_BOOST;
        String queryName = null;

        String currentFieldName = null;
        XContentParser.Token token;
        while ((token = parser.nextToken()) != XContentParser.Token.END_OBJECT) {
            if (token == XContentParser.Token.FIELD_NAME) {
                currentFieldName = parser.currentName();
            } else if (token == XContentParser.Token.START_ARRAY && "required_amenities".equals(currentFieldName)) {
                while ((token = parser.nextToken()) != XContentParser.Token.END_ARRAY) {
                    if (token != XContentParser.Token.VALUE_STRING) {
                        throw new ParsingException(parser.getTokenLocation(), "[" + NAME + "] [required_amenities] must contain strings");
                    }
                    requiredAmenities.add(parser.text());
                }
            } else if (token.isValue()) {
                switch (currentFieldName) {
                    case "requested_sqft" -> requestedSqft = parser.intValue();
                    case "min_sqft_field" -> minSqftField = parser.text();
                    case "max_sqft_field" -> maxSqftField = parser.text();
                    case "amenities_field" -> amenitiesField = parser.text();
                    case "all_amenities_required" -> allAmenitiesRequired = parser.booleanValue();
                    case "boost" -> boost = parser.floatValue();
                    case "_name" -> queryName = parser.text();
                    default -> throw new ParsingException(parser.getTokenLocation(), "[" + NAME + "] query does not support [" + currentFieldName + "]");
                }
            } else {
                throw new ParsingException(parser.getTokenLocation(), "[" + NAME + "] unexpected token [" + token + "]");
            }
        }

        OfficeSpaceWithAmenitiesQuery query = new OfficeSpaceWithAmenitiesQuery(requestedSqft, minSqftField, maxSqftField);
        if (amenitiesField != null) {
            query.amenities(amenitiesField, requiredAmenities);
        }
        return query.requireAllAmenities(allAmenitiesRequired).boost(boost).queryName(queryName);
    }

    @Override
    protected boolean doEquals(OfficeSpaceWithAmenitiesQuery other) {
        return requestedSqft == other.requestedSqft
            && Objects.equals(minSqftField, other.minSqftField)
            && Objects.equals(maxSqftField, other.maxSqftField)
            && Objects.equals(amenitiesField, other.amenitiesField)
            && Objects.equals(requiredAmenities, other.requiredAmenities)
            && allAmenitiesRequired == other.allAmenitiesRequired;
    }

    @Override
    protected int doHashCode() {
        return Objects.hash(requestedSqft, minSqftField, maxSqftField, amenitiesField, requiredAmenities, allAmenitiesRequired);
    }

    @Override
    public String getWriteableName() {
        return NAME;
    }
}
