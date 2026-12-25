# Phone Number Analyzer Plugin

An OpenSearch 3.9 analysis plugin that extracts North American phone numbers from text and normalizes them to 10 digits. A search in one format, such as `555.123.4567`, finds a number indexed in another, such as `(555) 123-4567`.

## Components

| Name | Kind | What it does |
|---|---|---|
| `phone_tokenizer` | Tokenizer | Emits each phone number in the text as a token of type `<PHONE>` and drops everything else |
| `phone_normalize` | Token filter | Rewrites `<PHONE>` tokens to 10 digits (`5551234567`) and passes other tokens through |
| `phone_analyzer` | Analyzer | `phone_tokenizer` followed by `phone_normalize` |

None of them take settings. Use the same analyzer on the index and the search side: both reduce any format to the same 10 digits, so they match.

Supported formats:

- `(555) 123-4567`
- `555-123-4567`
- `555.123.4567`
- `555 123 4567`
- `+1-555-123-4567`
- `+1 (555) 123-4567`
- `1-555-123-4567`

Digit runs longer than a phone number, such as order numbers, are ignored.

## Build

```bash
./compile.sh
```

This checks the JDK, then runs `./gradlew clean build`, which compiles, runs the tests and creates `build/distributions/phone-number-analyzer-plugin-1.0.0.zip`.

The build compiles for Java 21 (`options.release = 21`) on whichever JDK runs Gradle. The Gradle 9.2 wrapper runs on JDK 21 to 25, so install one of those and point `JAVA_HOME` at it.

**Note:** The build sets `tests.security.manager=false`. The OpenSearch 3.x test framework enforces its security policy through a Java agent that only OpenSearch's own build attaches.

## Test

`./gradlew test` runs:

- `PhoneNumberAnalyzerTest`: token-level tests for extraction, normalization, offsets, `+1` numbers, mixed text and long digit runs
- `PhoneNumberAnalysisPluginTest`: checks that `phone_tokenizer`, `phone_normalize` and `phone_analyzer` are registered under those names
- `PhoneNumberSingleNodeTests`: creates the `contacts` index from the [Usage](#usage) section on an in-process single-node cluster with the plugin loaded, indexes the sample contacts and checks the search results
- `ExampleAnalysisComponentsTest`: tests for the [example components](#example-components)

## Install

Self-managed OpenSearch 3.9.0:

```bash
bin/opensearch-plugin install file:///absolute/path/to/phone-number-analyzer-plugin-1.0.0.zip
# then restart OpenSearch
```

Amazon OpenSearch Service: upload the ZIP to S3 in the domain's Region, then create and associate a `ZIP-PLUGIN` package with `--engine-version OpenSearch_3.9`. See [Managing custom plugins in Amazon OpenSearch Service](https://docs.aws.amazon.com/opensearch-service/latest/developerguide/custom-plugins.html).

## Usage

Create an index. `phone` uses the plugin's analyzer directly. `notes` keeps the standard analyzer for word searches, and its `notes.phones` subfield indexes only the phone numbers in the text, using `phone_chain`, a custom analyzer built from the plugin's tokenizer and token filter.

```json
PUT /contacts
{
  "settings": {
    "analysis": {
      "analyzer": {
        "phone_chain": {
          "tokenizer": "phone_tokenizer",
          "filter": ["phone_normalize"]
        }
      }
    }
  },
  "mappings": {
    "properties": {
      "name":  { "type": "text" },
      "phone": { "type": "text", "analyzer": "phone_analyzer" },
      "notes": {
        "type": "text",
        "fields": {
          "phones": { "type": "text", "analyzer": "phone_chain" }
        }
      }
    }
  }
}
```

`phone_chain` produces the same tokens as `phone_analyzer`. Build your own chain like this when you want to add filters, or a char filter that cleans the text before the tokenizer runs.

Add two contacts:

```json
POST /contacts/_doc/1?refresh=true
{
  "name": "John Doe",
  "phone": "(555) 123-4567",
  "notes": "Call John at 555-123-4567 or his mobile +1-555-987-6543"
}

POST /contacts/_doc/2?refresh=true
{
  "name": "Jane Smith",
  "phone": "555.456.7890",
  "notes": "Office: (555) 456-7890"
}
```

Search for a number in any format. Each of these returns contact 1 only:

```json
POST /contacts/_search
{ "query": { "match": { "phone": "555.123.4567" } } }

POST /contacts/_search
{ "query": { "match": { "notes.phones": "(555) 987-6543" } } }
```

Search `notes.phones`, not `notes`, for numbers in free text. The standard analyzer on `notes` splits `(555) 123-4567` into `555`, `123` and `4567`, so a match query on `notes` also returns contact 2 through the shared `555`.

See the tokens for some text:

```json
POST /contacts/_analyze
{
  "field": "phone",
  "text": "Call me at (555) 123-4567 or 555.987.6543"
}
```

Response:

```json
{
  "tokens": [
    { "token": "5551234567", "start_offset": 11, "end_offset": 25, "type": "<PHONE>", "position": 0 },
    { "token": "5559876543", "start_offset": 29, "end_offset": 41, "type": "<PHONE>", "position": 1 }
  ]
}
```

The offsets point at the original text, so highlighting marks the number as it was written.

## Example components

`src/main/java/com/example/opensearch/plugin/examples/` has a minimal tokenizer, token filter and analyzer wrapper that show the Lucene analysis APIs. The plugin doesn't register them.

- `CustomTokenizer`: splits text on whitespace and sets offsets, type and position increment
- `CustomTokenFilter`: lowercases terms and emits synonyms for "quick" at the same position (position increment 0), the pattern synonym filters use
- `MultiLanguageAnalyzer`: a `DelegatingAnalyzerWrapper` that picks an analyzer from the field name suffix (`title.en`, `title.fr`)

## Project structure

```
src/
├── main/
│   ├── java/com/example/opensearch/plugin/
│   │   ├── PhoneNumberAnalysisPlugin.java              # Registers the three components
│   │   ├── PhoneNumberTokenizer.java                   # Tokenizer
│   │   ├── PhoneNumberTokenizerFactory.java
│   │   ├── PhoneNumberNormalizationFilter.java         # Token filter
│   │   ├── PhoneNumberNormalizationFilterFactory.java
│   │   ├── PhoneNumberAnalyzer.java                    # Analyzer
│   │   ├── PhoneNumberAnalyzerFactory.java
│   │   └── examples/                                   # Example components (not registered)
│   └── resources/
│       └── plugin-descriptor.properties                # Plugin metadata
└── test/
    └── java/com/example/opensearch/plugin/
        ├── PhoneNumberAnalyzerTest.java                # Token-level tests
        ├── PhoneNumberAnalysisPluginTest.java          # Registration tests
        ├── PhoneNumberSingleNodeTests.java             # Index and search on a single-node cluster
        └── examples/ExampleAnalysisComponentsTest.java
```

## Requirements

- OpenSearch 3.9.0 (descriptor `opensearch.version` must match the engine version exactly)
- JDK 21 to 25 to run the Gradle 9.2 wrapper
- Gradle 9.2 (wrapper included)

## License

This sample is licensed under the MIT-0 License. See the [LICENSE](../../../LICENSE) file.
