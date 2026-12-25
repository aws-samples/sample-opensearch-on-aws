package com.example.opensearch.plugin;

import org.apache.lucene.search.BooleanClause;
import org.apache.lucene.search.BooleanQuery;
import org.apache.lucene.search.MatchNoDocsQuery;
import org.apache.lucene.search.Query;
import org.opensearch.core.ParseField;
import org.opensearch.core.common.ParsingException;
import org.opensearch.core.common.io.stream.StreamInput;
import org.opensearch.core.common.io.stream.StreamOutput;
import org.opensearch.core.xcontent.XContentBuilder;
import org.opensearch.core.xcontent.XContentParser;
import org.opensearch.index.mapper.MappedFieldType;
import org.opensearch.index.mapper.NumberFieldMapper;
import org.opensearch.index.query.AbstractQueryBuilder;
import org.opensearch.index.query.QueryShardContext;
import org.opensearch.index.query.QueryShardException;

import java.io.IOException;
import java.util.Objects;

/**
 * Matches documents where {@code requested_sqft} falls inside the document's
 * [min_sqft_field, max_sqft_field] range, i.e. min_sqft_field <= requested_sqft <= max_sqft_field.
 *
 * Example:
 * <pre>
 * { "query": { "office_space_query": {
 *     "requested_sqft": 4000, "min_sqft_field": "min_sqft", "max_sqft_field": "max_sqft" } } }
 * </pre>
 *
 * Boost and _name are handled by {@link AbstractQueryBuilder}: do not redeclare a boost field.
 */
public class OfficeSpaceQuery extends AbstractQueryBuilder<OfficeSpaceQuery> {
    public static final String NAME = "office_space_query";

    static final ParseField REQUESTED_SQFT = new ParseField("requested_sqft");
    static final ParseField MIN_SQFT_FIELD = new ParseField("min_sqft_field");
    static final ParseField MAX_SQFT_FIELD = new ParseField("max_sqft_field");

    private final int requestedSqft;
    private final String minSqftField;
    private final String maxSqftField;

    // Constructor for creating the query programmatically
    public OfficeSpaceQuery(int requestedSqft, String minSqftField, String maxSqftField) {
        if (requestedSqft < 0) {
            throw new IllegalArgumentException("[" + NAME + "] requires a non-negative [requested_sqft]");
        }
        if (minSqftField == null || minSqftField.isEmpty()) {
            throw new IllegalArgumentException("[" + NAME + "] requires [min_sqft_field]");
        }
        if (maxSqftField == null || maxSqftField.isEmpty()) {
            throw new IllegalArgumentException("[" + NAME + "] requires [max_sqft_field]");
        }
        this.requestedSqft = requestedSqft;
        this.minSqftField = minSqftField;
        this.maxSqftField = maxSqftField;
    }

    // Constructor used when the query is sent between nodes.
    // super(in) reads boost and _name, so only read our own fields here.
    public OfficeSpaceQuery(StreamInput in) throws IOException {
        super(in);
        requestedSqft = in.readInt();
        minSqftField = in.readString();
        maxSqftField = in.readString();
    }

    @Override
    protected void doWriteTo(StreamOutput out) throws IOException {
        // writeTo() in the base class already wrote boost and _name
        out.writeInt(requestedSqft);
        out.writeString(minSqftField);
        out.writeString(maxSqftField);
    }

    @Override
    protected Query doToQuery(QueryShardContext context) throws IOException {
        MappedFieldType minType = context.fieldMapper(minSqftField);
        MappedFieldType maxType = context.fieldMapper(maxSqftField);

        // Same behavior as the built-in range query: an unmapped field matches nothing
        if (minType == null || maxType == null) {
            return new MatchNoDocsQuery("[" + NAME + "] field [" + (minType == null ? minSqftField : maxSqftField) + "] is not mapped");
        }
        requireNumeric(NAME, context, minType);
        requireNumeric(NAME, context, maxType);

        // Let the field type build the range query. This works for integer, long, short, etc.,
        // and uses points plus doc values when both are available.
        Query minClause = minType.rangeQuery(null, requestedSqft, true, true, null, null, null, context); // min <= requested
        Query maxClause = maxType.rangeQuery(requestedSqft, null, true, true, null, null, null, context); // max >= requested

        // Boost and _name are applied by AbstractQueryBuilder.toQuery()
        return new BooleanQuery.Builder()
            .add(minClause, BooleanClause.Occur.MUST)
            .add(maxClause, BooleanClause.Occur.MUST)
            .build();
    }

    // Shared with OfficeSpaceWithAmenitiesQuery. A keyword or text field would otherwise get a string range query.
    static void requireNumeric(String queryName, QueryShardContext context, MappedFieldType fieldType) {
        if (fieldType instanceof NumberFieldMapper.NumberFieldType == false) {
            throw new QueryShardException(
                context,
                "[" + queryName + "] field [" + fieldType.name() + "] must be numeric but is of type [" + fieldType.typeName() + "]"
            );
        }
    }

    @Override
    protected void doXContent(XContentBuilder builder, Params params) throws IOException {
        builder.startObject(NAME);
        builder.field(REQUESTED_SQFT.getPreferredName(), requestedSqft);
        builder.field(MIN_SQFT_FIELD.getPreferredName(), minSqftField);
        builder.field(MAX_SQFT_FIELD.getPreferredName(), maxSqftField);
        printBoostAndQueryName(builder);
        builder.endObject();
    }

    public static OfficeSpaceQuery fromXContent(XContentParser parser) throws IOException {
        Integer requestedSqft = null;
        String minSqftField = null;
        String maxSqftField = null;
        float boost = AbstractQueryBuilder.DEFAULT_BOOST;
        String queryName = null;

        String currentFieldName = null;
        XContentParser.Token token;
        while ((token = parser.nextToken()) != XContentParser.Token.END_OBJECT) {
            if (token == XContentParser.Token.FIELD_NAME) {
                currentFieldName = parser.currentName();
            } else if (token.isValue()) {
                if (REQUESTED_SQFT.match(currentFieldName, parser.getDeprecationHandler())) {
                    requestedSqft = parser.intValue();
                } else if (MIN_SQFT_FIELD.match(currentFieldName, parser.getDeprecationHandler())) {
                    minSqftField = parser.text();
                } else if (MAX_SQFT_FIELD.match(currentFieldName, parser.getDeprecationHandler())) {
                    maxSqftField = parser.text();
                } else if (AbstractQueryBuilder.BOOST_FIELD.match(currentFieldName, parser.getDeprecationHandler())) {
                    boost = parser.floatValue();
                } else if (AbstractQueryBuilder.NAME_FIELD.match(currentFieldName, parser.getDeprecationHandler())) {
                    queryName = parser.text();
                } else {
                    throw new ParsingException(parser.getTokenLocation(), "[" + NAME + "] query does not support [" + currentFieldName + "]");
                }
            } else {
                throw new ParsingException(
                    parser.getTokenLocation(),
                    "[" + NAME + "] unexpected token [" + token + "] after [" + currentFieldName + "]"
                );
            }
        }

        if (requestedSqft == null) {
            throw new ParsingException(parser.getTokenLocation(), "[" + NAME + "] requires [requested_sqft]");
        }
        return new OfficeSpaceQuery(requestedSqft, minSqftField, maxSqftField).boost(boost).queryName(queryName);
    }

    @Override
    protected boolean doEquals(OfficeSpaceQuery other) {
        return requestedSqft == other.requestedSqft
            && Objects.equals(minSqftField, other.minSqftField)
            && Objects.equals(maxSqftField, other.maxSqftField);
    }

    @Override
    protected int doHashCode() {
        return Objects.hash(requestedSqft, minSqftField, maxSqftField);
    }

    @Override
    public String getWriteableName() {
        return NAME;
    }

    public int getRequestedSqft() {
        return requestedSqft;
    }

    public String getMinSqftField() {
        return minSqftField;
    }

    public String getMaxSqftField() {
        return maxSqftField;
    }
}
