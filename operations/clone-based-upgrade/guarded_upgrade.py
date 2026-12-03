#!/usr/bin/env python3
# Copyright Amazon.com, Inc. or its affiliates. All Rights Reserved.
# SPDX-License-Identifier: MIT-0
"""Guarded clone-based upgrade for an Amazon OpenSearch Service domain.

Starts a clone-based upgrade, waits for the cloned cluster, shifts search traffic
to it in steps, compares CloudWatch metrics for the primary and cloned clusters at
each step, and cuts over only when every step passes. On a regression it returns
all search traffic to the primary cluster and exits non-zero, leaving the upgrade
in the validation window for a person to investigate or cancel.

The script never rolls back or deletes the primary cluster. Those decisions are
left to a person who has watched the new version in production.

Usage:
    python3 guarded_upgrade.py --domain my-domain --target-version OpenSearch_3.1 \
        --region us-east-1 --retention-hours 48
"""
import argparse
import datetime as dt
import sys
import time

import boto3


def parse_args():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--domain", required=True, help="Domain name")
    p.add_argument("--target-version", required=True, help="Target version, for example OpenSearch_3.1")
    p.add_argument("--region", required=True, help="AWS Region of the domain")
    p.add_argument("--retention-hours", type=int, default=48,
                   help="Hours to keep the primary cluster after cutover (1 to 336). Default 48.")
    p.add_argument("--traffic-steps", default="1,10,25,50,100",
                   help="Comma-separated percentages of search traffic to send to the cloned cluster. "
                        "Default 1,10,25,50,100.")
    p.add_argument("--soak-minutes", type=int, default=15,
                   help="Minutes to hold each step before comparing metrics. Default 15.")
    p.add_argument("--max-latency-ratio", type=float, default=1.20,
                   help="Fail a step when Clone.SearchLatency exceeds the primary cluster's SearchLatency, "
                        "measured before the first shift, by this ratio. Default 1.20.")
    p.add_argument("--min-latency-ms", type=float, default=10.0,
                   help="Ignore the ratio check while Clone.SearchLatency is below this many milliseconds, so that "
                        "sub-millisecond noise on a lightly loaded cluster does not fail a step. Default 10.")
    p.add_argument("--poll-seconds", type=int, default=60, help="Polling interval. Default 60.")
    return p.parse_args()


class GuardedUpgrade:
    def __init__(self, args):
        self.args = args
        self.opensearch = boto3.client("opensearch", region_name=args.region)
        self.cloudwatch = boto3.client("cloudwatch", region_name=args.region)
        self.account_id = boto3.client("sts", region_name=args.region).get_caller_identity()["Account"]

    def log(self, msg):
        print(f"{dt.datetime.now(dt.timezone.utc):%Y-%m-%dT%H:%M:%SZ} {msg}", flush=True)

    # --- OpenSearch Service calls -------------------------------------------------

    def progress(self, change_id):
        resp = self.opensearch.describe_domain_change_progress(DomainName=self.args.domain, ChangeId=change_id)
        return resp["ChangeProgressStatus"]

    def wait_for_status(self, change_id, wanted, failed=("ValidationFailed", "Cancelled")):
        while True:
            status = self.progress(change_id)
            state = status.get("ConfigChangeStatus")
            self.log(f"ConfigChangeStatus={state}")
            if state in wanted:
                return status
            if state in failed:
                sys.exit(f"Upgrade ended with {state}")
            time.sleep(self.args.poll_seconds)

    def shift_traffic(self, change_id, percent):
        """Send `percent` of search traffic to the cloned cluster and wait for it to apply."""
        self.opensearch.update_clone(
            DomainName=self.args.domain,
            TrafficSplitOptions={"Strategy": "ShiftReadTrafficPercent", "CloneReadTrafficPercent": percent},
        )
        while True:
            details = self.progress(change_id).get("ClonedBlueGreenUpgradeDetails", {})
            if details.get("TrafficSplit", {}).get("CloneReadTrafficPercent") == percent:
                return
            time.sleep(self.args.poll_seconds)

    # --- CloudWatch ------------------------------------------------------------------

    def metric_average(self, name, minutes):
        end = dt.datetime.now(dt.timezone.utc)
        resp = self.cloudwatch.get_metric_statistics(
            Namespace="AWS/ES",
            MetricName=name,
            Dimensions=[
                {"Name": "DomainName", "Value": self.args.domain},
                {"Name": "ClientId", "Value": self.account_id},
            ],
            StartTime=end - dt.timedelta(minutes=minutes),
            EndTime=end,
            Period=60,
            Statistics=["Average", "Maximum"],
        )
        points = resp["Datapoints"]
        if not points:
            return None, None
        avg = sum(p["Average"] for p in points) / len(points)
        peak = max(p["Maximum"] for p in points)
        return avg, peak

    def step_is_healthy(self, percent, baseline_latency):
        """Return False if the cloned cluster is red or its latency exceeds the baseline by the threshold."""
        minutes = self.args.soak_minutes
        clone_latency, _ = self.metric_average("Clone.SearchLatency", minutes)
        _, clone_red = self.metric_average("Clone.ClusterStatus.red", minutes)
        self.log(f"step {percent}%: baseline={baseline_latency} ms cloned={clone_latency} ms red_max={clone_red}")
        if clone_red:
            return False
        if (baseline_latency and clone_latency and clone_latency >= self.args.min_latency_ms
                and clone_latency > baseline_latency * self.args.max_latency_ratio):
            return False
        return True

    # --- Orchestration --------------------------------------------------------------

    def run(self):
        a = self.args
        resp = self.opensearch.upgrade_domain(
            DomainName=a.domain,
            TargetVersion=a.target_version,
            DeploymentStrategyOptions={
                "DeploymentStrategy": "ClonedBlueGreen",
                "ClonedBlueGreenOptions": {"RetentionOptions": {"RetentionInHours": a.retention_hours}},
            },
        )
        change_id = resp["ChangeProgressDetails"]["ChangeId"]
        self.log(f"Started clone-based upgrade, change {change_id}")

        self.wait_for_status(change_id, wanted=("PendingUserInput",))
        baseline_latency, _ = self.metric_average("SearchLatency", a.soak_minutes)
        self.log(f"Cloned cluster ready. Primary cluster baseline SearchLatency={baseline_latency} ms.")

        for percent in [int(p) for p in a.traffic_steps.split(",")]:
            self.log(f"Shifting {percent}% of search traffic to the cloned cluster")
            self.shift_traffic(change_id, percent)
            time.sleep(a.soak_minutes * 60)
            if not self.step_is_healthy(percent, baseline_latency):
                self.shift_traffic(change_id, 0)
                sys.exit(f"Regression at {percent}%. Search traffic returned to the primary cluster; "
                         "the upgrade is still awaiting your decision.")

        self.log("All steps passed. Cutting over.")
        self.opensearch.update_clone(DomainName=a.domain, CutoverOptions={"Target": "ClonedCluster"})
        while True:
            status = self.progress(change_id)
            stages = {s["Name"]: s["Status"] for s in status.get("ChangeProgressStages", [])}
            if (stages.get("Cut-over to new environment") == "COMPLETED"
                    and status.get("ConfigChangeStatus") in ("PendingUserInput", "Completed")):
                break
            time.sleep(a.poll_seconds)

        details = self.progress(change_id).get("ClonedBlueGreenUpgradeDetails", {})
        self.log(f"Cut over to {a.target_version}. Retention: {details.get('RetentionInHours')} hours.")


if __name__ == "__main__":
    GuardedUpgrade(parse_args()).run()
