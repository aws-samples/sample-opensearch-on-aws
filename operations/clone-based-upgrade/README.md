# Guarded clone-based upgrade for Amazon OpenSearch Service

Run a [clone-based upgrade](https://docs.aws.amazon.com/opensearch-service/latest/developerguide/version-migration.html#upgrade-methods-terms) of an Amazon OpenSearch Service domain with guardrails. The script starts the upgrade, waits for the cloned cluster, shifts search traffic to it in steps, compares Amazon CloudWatch metrics for the primary and cloned clusters at each step, and cuts over only when every step passes.

If a step regresses beyond your threshold, the script returns all search traffic to the primary cluster and exits non-zero. The upgrade stays in its validation window so that you can investigate or cancel.

The script never rolls back or deletes the primary cluster. Those decisions are left to a person who has watched the new version in production.

---

## Table of Contents

- [Prerequisites](#prerequisites)
- [Quick Start](#quick-start)
- [Parameters](#parameters)
- [What the script does](#what-the-script-does)
- [After cutover](#after-cutover)
- [Related Resources](#related-resources)

---

## Prerequisites

| Requirement | Details |
|-------------|---------|
| Python 3.9+ | With [Boto3](https://aws.amazon.com/sdk-for-python/) 1.43.127 or later, which adds the `UpdateClone` API (`pip install -r requirements.txt`) |
| AWS credentials | Configured via `aws configure`, environment variables, or SSO |
| An eligible domain | Elasticsearch 7.1 or later, or OpenSearch 1.1 or later, on a [supported upgrade path](https://docs.aws.amazon.com/opensearch-service/latest/developerguide/version-migration.html#supported-upgrade-paths) |

The principal that runs the script needs the following permissions on the domain. Replace the Region, account ID, and domain name with your own.

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Effect": "Allow",
      "Action": [
        "es:UpgradeDomain",
        "es:DescribeDomain",
        "es:DescribeDomainChangeProgress",
        "es:UpdateClone"
      ],
      "Resource": "arn:aws:es:us-east-1:111122223333:domain/my-domain"
    },
    {
      "Effect": "Allow",
      "Action": ["cloudwatch:GetMetricStatistics"],
      "Resource": "*"
    }
  ]
}
```

`es:UpdateClone` controls cutover, cancel, rollback, and deleting the primary cluster. Grant it only to principals that should make those decisions.

Before you start, [take a manual snapshot](https://docs.aws.amazon.com/opensearch-service/latest/developerguide/managedomains-snapshots.html) of your domain. Run the script against a test domain first.

## Quick Start

```bash
pip install -r requirements.txt

python3 guarded_upgrade.py \
  --domain my-domain \
  --target-version OpenSearch_3.1 \
  --region us-east-1 \
  --retention-hours 48
```

With the defaults, the script shifts 1, 10, 25, 50, and 100 percent of search traffic to the cloned cluster, holds each step for 15 minutes, and fails a step when `Clone.SearchLatency` exceeds the primary cluster's `SearchLatency`, measured before the first shift, by more than 20 percent, or when `Clone.ClusterStatus.red` is non-zero.

## Parameters

| Flag | Default | Description |
|------|---------|-------------|
| `--domain` | required | Domain name |
| `--target-version` | required | Target version, for example `OpenSearch_3.1` |
| `--region` | required | AWS Region of the domain |
| `--retention-hours` | `48` | Hours to keep the primary cluster after cutover (1 to 336) |
| `--traffic-steps` | `1,10,25,50,100` | Percentages of search traffic to send to the cloned cluster, in order |
| `--soak-minutes` | `15` | Minutes to hold each step before comparing metrics |
| `--max-latency-ratio` | `1.20` | Fail a step when the cloned cluster's average search latency exceeds the primary cluster's baseline by this ratio |
| `--min-latency-ms` | `10` | Skip the ratio check while the cloned cluster's average search latency is below this value, so that sub-millisecond noise doesn't fail a step |
| `--poll-seconds` | `60` | Polling interval for progress and traffic-shift checks |

## What the script does

1. Calls `UpgradeDomain` with `DeploymentStrategy=ClonedBlueGreen` and the retention period.
2. Polls `DescribeDomainChangeProgress` until `ConfigChangeStatus` is `PendingUserInput`. Exits if the upgrade ends with `ValidationFailed` or `Cancelled`. Then records the primary cluster's average `SearchLatency` over one soak period as the baseline, before any search traffic moves.
3. For each traffic step, calls `UpdateClone` with `TrafficSplitOptions`, waits until the split is in effect, soaks, then compares `Clone.SearchLatency` with the baseline and checks `Clone.ClusterStatus.red` over the soak period.
4. On a regression, sets the split back to 0 and exits with status 1. The upgrade remains in the validation window.
5. If every step passes, calls `UpdateClone` with `CutoverOptions.Target=ClonedCluster` and waits until the cutover stage completes.

The script compares average latency. If your service level objectives are at p99, change `metric_average` to use `GetMetricData` with the `p99` statistic.

## After cutover

During the retention period, watch your applications on the new version. To roll back, change the retention period, or finish early, use the AWS CLI:

```bash
# Roll back to the primary cluster
aws opensearch update-clone --domain-name my-domain \
  --retention-options '{"RetentionAction":"RollbackToPrimaryCluster"}'

# Delete the primary cluster now
aws opensearch update-clone --domain-name my-domain \
  --retention-options '{"RetentionAction":"DeletePrimaryCluster"}'
```

Rollback restores the primary cluster as it was at cutover. Data written after cutover isn't present after rollback unless you replay it.

## Related Resources

- [Upgrading Amazon OpenSearch Service domains](https://docs.aws.amazon.com/opensearch-service/latest/developerguide/version-migration.html)
- [Validating, cutting over, and rolling back during a clone-based upgrade](https://docs.aws.amazon.com/opensearch-service/latest/developerguide/clone-based-upgrade.html)
- [UpdateClone API Reference](https://docs.aws.amazon.com/opensearch-service/latest/APIReference/API_UpdateClone.html)
- [Clone-based upgrade metrics](https://docs.aws.amazon.com/opensearch-service/latest/developerguide/managedomains-cloudwatchmetrics.html#managedomains-cloudwatchmetrics-clone-upgrade)

## License

This sample is licensed under the MIT-0 License. See the repository [LICENSE](../../LICENSE) file.
