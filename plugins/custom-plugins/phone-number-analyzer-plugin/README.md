# Phone Number Analyzer Plugin

A custom OpenSearch analysis plugin that provides specialized tokenization and normalization for phone numbers. This plugin extracts phone numbers from text and normalizes them to a standard format while optionally generating multiple searchable formats.

## Features

- **Phone Number Tokenizer**: Extracts North American phone numbers from text using regex patterns
- **Normalization Filter**: Converts phone numbers to a standard 10-digit format
- **Multiple Format Generation**: Optionally generates additional searchable formats
- **Flexible Configuration**: Configurable behavior through index settings

## Components

### Tokenizer: `phone_tokenizer`
Extracts phone numbers from text in various formats:
- `(555) 123-4567`
- `555-123-4567`  
- `555.123.4567`
- `+1-555-123-4567`
- `555 123 4567`

### Token Filter: `phone_normalize`
Normalizes extracted phone numbers and optionally generates multiple formats.

**Settings:**
- `generate_formats` (boolean): Whether to generate multiple searchable formats (default: false)

### Analyzer: `phone_analyzer`
Combines the tokenizer and filter into a complete analysis chain.

**Settings:**
- `generate_formats` (boolean): Whether to generate multiple searchable formats (default: false)

## Building the Plugin

### Using the Build Script (Recommended)

The easiest way to build the plugin:

```bash
chmod +x compile.sh
./compile.sh
```

This script will:
- Check Java version (requires JDK 21+)
- Clean previous builds
- Compile the code
- Run all tests
- Package the plugin

The plugin ZIP will be created at: `build/distributions/phone-number-analyzer-plugin-1.0.0.zip`

### Using Gradle Directly

Alternatively, you can use Gradle commands directly:

```bash
# Build and test
./gradlew clean build test

# Or just build
./gradlew build
```

**Note:** The build sets `tests.security.manager=false`. The OpenSearch 3.x test framework enforces its security policy through a Java agent that only OpenSearch's own build attaches. The wrapper uses Gradle 9.2, which runs on JDK 21 through 25.

## Installing the Plugin

Once built, install the plugin in OpenSearch:

```bash
# Copy the ZIP to your OpenSearch directory
cp build/distributions/phone-number-analyzer-plugin-1.0.0.zip /path/to/opensearch/

# Install the plugin
bin/opensearch-plugin install file:///absolute/path/to/phone-number-analyzer-plugin-1.0.0.zip

# Restart OpenSearch
```

### Amazon OpenSearch Service

Upload the ZIP to S3 in the domain's Region, then create and associate a `ZIP-PLUGIN` package with `--engine-version OpenSearch_3.9`. See Part 2 of the blog series for the full workflow.

## Testing

Run the test suite:

```bash
./gradlew test
```

The tests cover:
- Registration of `phone_tokenizer`, `phone_normalize` and `phone_analyzer` by name (`PhoneNumberAnalysisPluginTest`)
- Phone number extraction from text
- Format normalization
- Multiple format generation
- International number handling
- Mixed content processing

## Configuration

### Index Settings

```json
PUT /contacts
{
  "settings": {
    "analysis": {
      "analyzer": {
        "phone_search": {
          "type": "phone_analyzer",
          "generate_formats": true
        },
        "phone_index": {
          "type": "phone_analyzer", 
          "generate_formats": false
        }
      },
      "tokenizer": {
        "phone_extractor": {
          "type": "phone_tokenizer"
        }
      },
      "filter": {
        "phone_normalizer": {
          "type": "phone_normalize",
          "generate_formats": true
        }
      }
    }
  },
  "mappings": {
    "properties": {
      "phone": {
        "type": "text",
        "analyzer": "phone_index",
        "search_analyzer": "phone_search"
      },
      "contact_info": {
        "type": "text",
        "analyzer": "phone_search"
      }
    }
  }
}
```

### Analysis Chain Configuration

You can also configure the components individually:

```json
{
  "settings": {
    "analysis": {
      "analyzer": {
        "custom_phone_analyzer": {
          "tokenizer": "phone_tokenizer",
          "filter": ["phone_normalize"]
        }
      },
      "tokenizer": {
        "phone_tokenizer": {
          "type": "phone_tokenizer"
        }
      },
      "filter": {
        "phone_normalize": {
          "type": "phone_normalize",
          "generate_formats": false
        }
      }
    }
  }
}
```

## Usage Examples

### Sample Data

```bash
POST /contacts/_doc/1
{
  "name": "John Doe",
  "phone": "(555) 123-4567",
  "notes": "Call John at 555-123-4567 or his mobile +1-555-987-6543"
}

POST /contacts/_doc/2  
{
  "name": "Jane Smith",
  "phone": "555.456.7890",
  "notes": "Office: (555) 456-7890"
}
```

### Search Examples

```bash
# Search for phone number in any format
POST /contacts/_search
{
  "query": {
    "match": {
      "phone": "5551234567"
    }
  }
}

# Search in contact notes
POST /contacts/_search
{
  "query": {
    "match": {
      "notes": "(555) 123-4567"
    }
  }
}
```

### Testing the Analyzer

```bash
# Test phone number extraction and normalization
POST /contacts/_analyze
{
  "analyzer": "phone_search",
  "text": "Call me at (555) 123-4567 or 555.987.6543"
}
```

**Response:**
```json
{
  "tokens": [
    {
      "token": "5551234567",
      "start_offset": 11,
      "end_offset": 25,
      "type": "<PHONE>",
      "position": 0
    },
    {
      "token": "(555) 123-4567", 
      "start_offset": 11,
      "end_offset": 25,
      "type": "<PHONE>",
      "position": 0
    },
    {
      "token": "555-123-4567",
      "start_offset": 11, 
      "end_offset": 25,
      "type": "<PHONE>",
      "position": 0
    },
    {
      "token": "555.123.4567",
      "start_offset": 11,
      "end_offset": 25, 
      "type": "<PHONE>",
      "position": 0
    },
    {
      "token": "5559876543",
      "start_offset": 29,
      "end_offset": 41,
      "type": "<PHONE>",
      "position": 1
    }
  ]
}
```

## Development

### Project Structure

```
src/
├── main/
│   ├── java/com/example/opensearch/plugin/
│   │   ├── PhoneNumberAnalysisPlugin.java          # Main plugin class
│   │   ├── PhoneNumberTokenizer.java               # Tokenizer implementation
│   │   ├── PhoneNumberTokenizerFactory.java        # Tokenizer factory
│   │   ├── PhoneNumberNormalizationFilter.java     # Token filter implementation
│   │   ├── PhoneNumberNormalizationFilterFactory.java # Filter factory
│   │   ├── PhoneNumberAnalyzer.java                # Analyzer implementation
│   │   ├── PhoneNumberAnalyzerFactory.java         # Analyzer factory
│   │   └── examples/                               # Example tokenizer, filter and analyzer from the article (not registered)
│   └── resources/
│       └── plugin-descriptor.properties            # Plugin metadata
└── test/
    └── java/com/example/opensearch/plugin/
        ├── PhoneNumberAnalyzerTest.java             # Token-level tests
        ├── PhoneNumberAnalysisPluginTest.java       # Registration tests
        └── examples/ExampleAnalysisComponentsTest.java  # Tests for the article's example components
```

### Key Classes

- **PhoneNumberAnalysisPlugin**: Main plugin entry point, registers all analysis components
- **PhoneNumberTokenizer**: Extracts phone numbers using regex patterns
- **PhoneNumberNormalizationFilter**: Normalizes phone numbers and generates formats
- **PhoneNumberAnalyzer**: Complete analyzer combining tokenizer and filter
- **Factory Classes**: Handle component creation and configuration

## Requirements

- OpenSearch 3.9.0 (descriptor `opensearch.version` must match the engine version exactly)
- JDK 21+ (required by OpenSearch 3.x)
- Gradle 9.2 (wrapper included)

## Supported Phone Number Formats

- `(555) 123-4567`
- `555-123-4567`
- `555.123.4567`
- `555 123 4567`
- `+1-555-123-4567`
- `+1 (555) 123-4567`
- `1-555-123-4567`

## License

This project is provided as an example for educational purposes.