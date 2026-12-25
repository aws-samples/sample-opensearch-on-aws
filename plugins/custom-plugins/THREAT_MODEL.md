# Threat Model: Custom plugins on Amazon OpenSearch Service

## 1. System overview

This sample builds two OpenSearch plugins and shows how to run them locally and on Amazon OpenSearch Service. It doesn't create AWS resources with infrastructure code. The READMEs give AWS CLI commands that the operator runs.

Components:

- Operator workstation: JDK 21, Maven, the Gradle wrapper, Docker, Python 3.10 or later, the AWS CLI and `awscurl`
- Two plugin ZIP files: `office-space-search-plugin` (`SearchPlugin`) and `phone-number-analyzer-plugin` (`AnalysisPlugin`)
- Local Docker setup: the `opensearchproject/opensearch:3.9.0` and `opensearchproject/opensearch-dashboards:3.9.0` images from Docker Hub, pulled by tag, with the OpenSearch Security plugin turned off
- Demo script: `plugin-demo.py`, with `requests` and its dependencies from PyPI installed into `office-space-search-plugin/.venv`
- Amazon S3 bucket and prefix chosen by the operator, holding the ZIP files
- Amazon OpenSearch Service: `ZIP-PLUGIN` packages and an existing domain on OpenSearch 3.9 with fine-grained access control

## 2. Data flow

```
[Maven Central, services.gradle.org] --HTTPS--> [Operator workstation: build and test] --> [plugin ZIP]
[Docker Hub: opensearchproject images, by tag] --HTTPS--> [Local Docker: OpenSearch 3.9.0, 127.0.0.1 only]
[plugin ZIP] --> [Local Docker: OpenSearch 3.9.0, 127.0.0.1 only]
[PyPI] --HTTPS, pip--> [.venv: requests and dependencies] --> [plugin-demo.py] --HTTP--> [Local Docker]
[plugin ZIP] --AWS CLI, SigV4--> [S3 bucket] --> [create-package: validation and dependency scan] --> [associate-package: blue/green] --> [Domain]
[Operator] --SigV4 (awscurl) or FGAC user--> [Domain: indexes, _analyze, _search]
```

## 3. Trust boundaries

| Boundary | Components | Trust level |
|---|---|---|
| Public package repositories | Maven Central, services.gradle.org, Docker Hub, PyPI | Untrusted until verified |
| Operator workstation | Source, build tools, Docker, AWS credentials | Trusted (operator's identity) |
| Local Docker network | OpenSearch and Dashboards with security turned off | Trusted only for the local user |
| AWS services | S3, OpenSearch Service, IAM, CloudTrail | Trusted |
| Domain endpoint | HTTPS, SigV4 or FGAC credentials | Untrusted network, authenticated callers |

## 4. Threat analysis (STRIDE)

### 4.1 Spoofing

| ID | Threat | Component | Risk | Mitigation |
|---|---|---|---|---|
| S1 | Another user or host calls the local OpenSearch API, which has security turned off | Local Docker | MEDIUM | Ports are published on `127.0.0.1` only. The README says to use the setup on your own machine. |
| S2 | Unauthorized caller uses the plugins on the domain | Domain | MEDIUM | The domain's fine-grained access control and access policy apply to custom queries and analyzers the same way as built-in ones. To check which roles a caller is mapped to, call `GET _plugins/_security/api/account` as that caller. |

### 4.2 Tampering

| ID | Threat | Component | Risk | Mitigation |
|---|---|---|---|---|
| T1 | A modified ZIP is uploaded or swapped in S3 before `create-package` | S3 bucket | MEDIUM | The bucket is the operator's own. Keep it private, and limit `s3:PutObject` on the prefix to the operator. The service copies the ZIP when the package is created, so later S3 changes don't affect the domain until `update-package`. Upload the ZIP with server-side encryption. To control and audit access to the stored package with your own key, pass `--package-encryption-options EncryptionEnabled=true,KmsKeyIdentifier=<key-arn>` to `create-package` and `update-package`. If that key is disabled or deleted, the domain can stop working. |
| T2 | A tampered build tool or dependency is downloaded | Build | MEDIUM | Dependencies come from Maven Central over HTTPS with pinned versions. The Gradle wrapper verifies the distribution with `distributionSha256Sum`. The wrapper JAR matches Gradle's published checksum. |
| T3 | Malformed query input changes how a query runs | `office_space_query`, `office_space_with_amenities_query` | LOW | The parsers reject unknown fields and wrong token types, and the queries require numeric fields. Unmapped fields match no documents. |
| T4 | A modified OpenSearch or Dashboards image is pulled | Local Docker | LOW | The images are the OpenSearch project's official images on Docker Hub, pulled over HTTPS. They're pulled by tag, and a tag can be moved to a different image. The stack runs only on `127.0.0.1` and never talks to the domain. For repeatable builds, pin each image by digest (`opensearchproject/opensearch:3.9.0@sha256:...`), which `docker buildx imagetools inspect <image>` prints. |
| T5 | A tampered Python package is installed for the demo | Demo script | LOW | `requirements.txt` pins exact versions of `requests` and its four dependencies, and the scripts install them into a virtual environment, not the system Python. The demo only calls the local stack. The pins don't include hashes; for stronger checks, generate a hashed requirements file and install with `pip install --require-hashes`. |

### 4.3 Repudiation

| ID | Threat | Component | Risk | Mitigation |
|---|---|---|---|---|
| R1 | Plugin changes on the domain aren't traceable | OpenSearch Service packages | LOW | `CreatePackage`, `UpdatePackage`, `AssociatePackage` and `DissociatePackage` calls are recorded in AWS CloudTrail. |

### 4.4 Information disclosure

| ID | Threat | Component | Risk | Mitigation |
|---|---|---|---|---|
| I1 | Plugin code reads data it shouldn't | Plugin code in the OpenSearch JVM | MEDIUM | OpenSearch 3.x doesn't run plugins under the Java Security Manager, so plugin code has the same access as OpenSearch. The sample plugins only read the fields named in each query or analyzed text, make no network calls and write no files. Review any plugin before you install it. |
| I2 | Credentials or account details in the sample | Repository | LOW | The sample contains no credentials, account IDs or endpoints. Commands use placeholders and the AWS CLI's own credential chain. |

### 4.5 Denial of service

| ID | Threat | Component | Risk | Mitigation |
|---|---|---|---|---|
| D1 | A slow or memory-hungry plugin affects the whole node | Domain | MEDIUM | The queries build standard Lucene range and term queries. The caller controls the length of `required_amenities`, and each entry adds one term clause. `indices.query.bool.max_clause_count` (default 1024) caps the clauses in a query, so a longer list fails with a `query_shard_exception` (HTTP 400) instead of running. Don't raise that setting to allow longer lists. The tokenizer reads one field value at a time with a precompiled pattern. Test on a staging domain and watch `JVMMemoryPressure` and `CPUUtilization` after each change. |
| D2 | Removing the analysis plugin while an index uses it leaves the domain processing | Domain | LOW | The README's cleanup steps delete or reindex those indexes before `dissociate-package`. |

### 4.6 Elevation of privilege

| ID | Threat | Component | Risk | Mitigation |
|---|---|---|---|---|
| E1 | The operator's IAM identity can change packages on any domain | IAM | MEDIUM | Grant `es:CreatePackage`, `es:UpdatePackage`, `es:DeletePackage`, `es:AssociatePackage` and `es:DissociatePackage` only to a deployment role, scoped to the domains it manages. |
| E2 | Plugin code runs with OpenSearch's privileges | Plugin code | MEDIUM | See I1. Amazon OpenSearch Service validates each package for supported extension points and scans its dependencies with Amazon Inspector before you can associate it. |

## 5. Out of scope

- Production hardening of the operator's domain (VPC access, encryption settings, audit logging). See the Amazon OpenSearch Service security documentation.
- Plugins other than the two in this sample.
