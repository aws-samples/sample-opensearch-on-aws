"""Offline tests for the sample. Run from the sample folder: python -m pytest tests/
No AWS calls: they check the files in the repository and the behaviour of scripts/render.py."""
import json, os, re, shutil, subprocess, sys, tempfile
import yaml

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
def read(rel): return open(os.path.join(ROOT, rel), encoding="utf-8").read()
def tracked_files():
    out = []
    for dirpath, dirnames, files in os.walk(ROOT):
        dirnames[:] = [d for d in dirnames if d not in (".git", "rendered", "overlay", "__pycache__", ".pytest_cache", "test-notes")]
        for f in files:
            if f.endswith((".pyc", ".tgz")) or f in ("config.env", "TEST-REPORT.md"): continue
            out.append(os.path.relpath(os.path.join(dirpath, f), ROOT))
    return out
PLACEHOLDER = re.compile(r"\{\{([A-Z_]+)\}\}")

# ---- render.py ---------------------------------------------------------------------------------------------------------
def make_env(tmp, **overrides):
    cfg = {"REGION": "us-east-1", "ACCOUNT_ID": "111122223333", "DOMAIN_NAME": "d", "DOMAIN_ENDPOINT": "search-d.us-east-1.es.amazonaws.com",
           "PIPELINE_NAME": "p", "INGEST_ENDPOINT": "p.us-east-1.osis.amazonaws.com", "PIPELINE_ROLE": "pr", "HOST_ROLE": "hr",
           "DLQ_BUCKET": "dlq", "CONFIG_BUCKET": "cfg", "ADMIN_ARN": "arn:aws:iam::111122223333:role/Admin", "LLM_API_KEY": "sk-x",
           "GP_DOMAIN_ENDPOINT": "search-g.us-east-1.es.amazonaws.com", "PROJECT_TAG": "t", "MODEL_PREFIX": "us"}
    cfg.update(overrides)
    for src in ("templates", "pipeline", "iam", "collector", "demo", "scripts"):
        shutil.copytree(os.path.join(ROOT, src), os.path.join(tmp, src))
    with open(os.path.join(tmp, "config.env"), "w") as f:
        f.write("\n".join(f"{k}={v}" for k, v in cfg.items() if v is not None) + "\n")
    return cfg
def run_render(tmp):
    return subprocess.run([sys.executable, os.path.join(tmp, "scripts", "render.py")], capture_output=True, text=True)

def test_render_fills_every_placeholder():
    with tempfile.TemporaryDirectory() as tmp:
        make_env(tmp)
        r = run_render(tmp)
        assert r.returncode == 0, r.stdout + r.stderr
        for dirpath, _, files in os.walk(os.path.join(tmp, "rendered")):
            for f in files:
                text = open(os.path.join(dirpath, f), encoding="utf-8").read()
                assert not PLACEHOLDER.search(text), f"unfilled placeholder in {f}"
        pipe = open(os.path.join(tmp, "rendered", "pipeline", "pipeline.yaml"), encoding="utf-8").read()
        assert "search-d.us-east-1.es.amazonaws.com" in pipe and "arn:aws:iam::111122223333:role/pr" in pipe

def test_render_fails_on_missing_key():
    with tempfile.TemporaryDirectory() as tmp:
        make_env(tmp, PROJECT_TAG=None)   # key absent entirely
        # PROJECT_TAG is not used in rendered files; remove a key that is
        with open(os.path.join(tmp, "config.env"), encoding="utf-8") as f: lines = [l for l in f if not l.startswith("DLQ_BUCKET=")]
        with open(os.path.join(tmp, "config.env"), "w", encoding="utf-8") as f: f.writelines(lines)
        r = run_render(tmp)
        assert r.returncode == 1 and "UNFILLED" in r.stdout and "DLQ_BUCKET" in r.stdout

def test_render_accepts_blank_endpoint_before_it_is_known():
    with tempfile.TemporaryDirectory() as tmp:
        make_env(tmp, INGEST_ENDPOINT="")
        r = run_render(tmp)
        assert r.returncode == 0, r.stdout + r.stderr
def test_render_drops_trailing_comments_from_values():
    with tempfile.TemporaryDirectory() as tmp:
        make_env(tmp, INGEST_ENDPOINT="   # leave blank; filled after step 3", DLQ_BUCKET="dlq-x   # a note")
        r = run_render(tmp)
        assert r.returncode == 0, r.stdout + r.stderr
        col = open(os.path.join(tmp, "rendered", "collector", "otelcol-config-extras.yml"), encoding="utf-8").read()
        assert "leave blank" not in col and "https:///p/v1/traces" in col
        pipe = open(os.path.join(tmp, "rendered", "pipeline", "pipeline.yaml"), encoding="utf-8").read()
        assert '"dlq-x"' in pipe and "a note" not in pipe
def test_config_example_keeps_comments_on_their_own_lines():
    for line in read("config.env.example").splitlines():
        if "=" in line and not line.lstrip().startswith("#"):
            assert "#" not in line, f"trailing comment: {line}"
def test_model_prefix_sets_the_bedrock_profiles():
    assert "us.anthropic." not in read("demo/litellm/config.yaml") and "us.anthropic." not in read("iam/host-role-policy.json")
    with tempfile.TemporaryDirectory() as tmp:
        make_env(tmp, REGION="ap-southeast-2", MODEL_PREFIX="au")
        assert run_render(tmp).returncode == 0
        lit = open(os.path.join(tmp, "rendered", "demo", "litellm", "config.yaml"), encoding="utf-8").read()
        pol = open(os.path.join(tmp, "rendered", "iam", "host-role-policy.json"), encoding="utf-8").read()
        assert lit.count("bedrock/converse/au.anthropic.") == 4 and "us.anthropic." not in lit
        assert "inference-profile/au.anthropic.claude-haiku-5-5" in pol and "inference-profile/au.anthropic.claude-sonnet-5-5" in pol

# ---- templates ---------------------------------------------------------------------------------------------------------
def leaf(props, dotted):
    node = {"properties": props}
    for part in dotted.split("."):
        node = node.get("properties", {}).get(part)
        if node is None: return None
    return node
SPANS = json.loads(read("templates/otel-spans.json")); LOGS = json.loads(read("templates/otel-logs.json"))
SPANS_T = json.loads(read("templates/tuned/otel-spans-tuned.json")); LOGS_T = json.loads(read("templates/tuned/otel-logs-tuned.json"))

SPANS_GP = json.loads(read("templates/general-purpose/otel-spans.json")); LOGS_GP = json.loads(read("templates/general-purpose/otel-logs.json"))
def list_rule_paths(t):
    return {v["path_match"]: v["mapping"] for r in t["template"]["mappings"]["dynamic_templates"] for k, v in r.items() if k.startswith("list_")}
def strip_multi(o):
    if isinstance(o, dict): return {k: strip_multi(v) for k, v in o.items() if k != "multi_value"}
    if isinstance(o, list): return [strip_multi(x) for x in o]
    return o
def test_list_valued_fields_are_multi_value_on_the_optimized_templates():
    span_lists = {"attributes.gen_ai.response.finish_reasons", "attributes.gen_ai.workflow.nodes", "attributes.gen_ai.workflow.edges",
                  "resource.attributes.process.command_args", "attributes.http.request.header.*"}
    for t in (SPANS, SPANS_T):
        rules = list_rule_paths(t)
        assert span_lists <= set(rules) and all(m.get("multi_value") for m in rules.values())
        root = t["template"]["mappings"]["properties"]["gen_ai"]["properties"]["response"]["properties"]["finish_reasons"]
        assert root.get("multi_value") is True   # the pipeline copies the list-valued attribute here
        dyn = t["template"]["mappings"]["dynamic_templates"]
        first_generic = next(i for i, r in enumerate(dyn) if next(iter(r.values()))["path_match"] in ("attributes.*", "resource.attributes.*"))
        assert all(i < first_generic for i, r in enumerate(dyn) if next(iter(r)).startswith("list_")), "list rules must precede the generic ones"
    for t in (LOGS, LOGS_T):
        assert "resource.attributes.process.command_args" in list_rule_paths(t)
def test_general_purpose_templates_equal_the_default_without_multi_value():
    assert "multi_value" not in json.dumps(SPANS_GP) and "multi_value" not in json.dumps(LOGS_GP)
    assert SPANS_GP == strip_multi(SPANS) and LOGS_GP == strip_multi(LOGS)

def test_templates_cover_the_pipeline_index_names():
    assert SPANS["index_patterns"] == ["otel-v2-apm-span-*"] and LOGS["index_patterns"] == ["logs-otel-v1-*"]
    assert SPANS_T["index_patterns"] == ["otel-v2-apm-span-*"] and LOGS_T["index_patterns"] == ["logs-otel-v1-*"]

def test_every_attribute_bag_value_is_keyword():
    for t in (SPANS, LOGS, SPANS_T, LOGS_T):
        rules = [list(r.values())[0] for r in t["template"]["mappings"]["dynamic_templates"]]
        bags = {"attributes.*", "resource.attributes.*", "instrumentationScope.attributes.*"}
        if t is SPANS or t is SPANS_T: bags |= {"events.attributes.*", "links.attributes.*"}
        for bag in bags:
            types = {r["match_mapping_type"] for r in rules if r.get("path_match") == bag}
            assert types == {"string", "long", "double", "boolean"}, f"{bag}: {types}"
            assert all(r["mapping"]["type"] == "keyword" for r in rules if r.get("path_match") == bag)
        assert not any(r.get("match_mapping_type") == "*" for r in rules), "a '*' rule maps intermediate objects as keyword"

def test_fields_that_are_aggregated_or_read_by_agent_traces_are_typed():
    p = SPANS["template"]["mappings"]["properties"]
    assert leaf(p, "durationInNanos")["type"] == "long" and leaf(p, "startTime")["type"] == "date_nanos"
    assert leaf(p, "gen_ai.usage.input_tokens")["type"] == "long" and leaf(p, "gen_ai.usage.output_tokens")["type"] == "long"
    assert leaf(p, "attributes.derived.gen_ai.is_root")["type"] == "boolean"
    assert leaf(p, "attributes.gen_ai.usage.input_tokens")["type"] == "long"
    assert leaf(p, "attributes.gen_ai.input.messages")["ignore_above"] >= 32766

def test_only_searchable_fields_are_text():
    def texts(props, prefix=""):
        for k, v in props.items():
            if "properties" in v: yield from texts(v["properties"], prefix + k + ".")
            elif v.get("type") == "text": yield prefix + k
    assert set(texts(SPANS["template"]["mappings"]["properties"])) == {"gen_ai.input.messages", "gen_ai.output.messages", "gen_ai.tool.call.arguments", "gen_ai.tool.call.result"}
    assert set(texts(LOGS["template"]["mappings"]["properties"])) == {"body"}

def test_events_and_links_are_nested_and_tuned_adds_index_false():
    p = SPANS["template"]["mappings"]["properties"]
    assert p["events"]["type"] == "nested" and p["links"]["type"] == "nested"
    pt = SPANS_T["template"]["mappings"]["properties"]
    assert pt["serviceName"].get("index") is False and pt["serviceName"].get("low_cardinality") is True
    assert SPANS_T["template"]["settings"]["index.parquet.bloom_filter_enabled.field"] == ["traceId"]

# ---- pipeline ------------------------------------------------------------------------------------------------------------
def load_pipeline(name):
    text = PLACEHOLDER.sub("x", read(f"pipeline/{name}"))
    return yaml.safe_load(text)
def sinks(p):
    for sub, body in p.items():
        if sub == "version": continue
        for s in body.get("sink", []):
            if "opensearch" in s: yield sub, s["opensearch"]

def test_pipeline_parses_and_every_sink_has_a_dead_letter_queue():
    for name in ("pipeline.yaml", "pipeline-storage-comparison.yaml"):
        p = load_pipeline(name)
        found = list(sinks(p))
        assert found, name
        for sub, s in found:
            assert "dlq" in s and "s3" in s["dlq"], f"{name}/{sub}: sink without DLQ"
            assert s["aws"]["serverless"] is False

def test_pipeline_routes_logs_and_traces_to_the_template_index_names():
    p = load_pipeline("pipeline.yaml")
    idx = {s.get("index") or s.get("index_type") for _, s in sinks(p)}
    assert idx == {"logs-otel-v1-%{yyyy.MM.dd}", "otel-v2-apm-span-%{yyyy.MM.dd}", "otel-v2-apm-service-map"}
    assert p["otlp-pipeline"]["source"]["otlp"]["traces_path"] == "/x/v1/traces"

def test_pipeline_copies_genai_fields_to_the_root_and_marks_the_agent_root():
    p = load_pipeline("pipeline.yaml")
    procs = p["otel-traces-pipeline"]["processor"]
    copies = [e["to_key"] for pr in procs if "copy_values" in pr for e in pr["copy_values"]["entries"]]
    for f in ("gen_ai.usage.input_tokens", "gen_ai.usage.output_tokens", "gen_ai.input.messages", "gen_ai.output.messages", "gen_ai.tool.call.result", "gen_ai.operation.name"):
        assert f in copies, f
    adds = [e for pr in procs if "add_entries" in pr for e in pr["add_entries"]["entries"]]
    assert {e["key"] for e in adds} == {"parentSpanId", "gen_ai.operation.name", "attributes/gen_ai.operation.name"}
    assert all(e["add_when"].startswith('/genai_op == "invoke_workflow"') for e in adds)

def test_storage_comparison_pipeline_writes_each_signal_to_both_domains():
    p = load_pipeline("pipeline-storage-comparison.yaml")
    for sub in ("otel-logs-pipeline", "otel-traces-pipeline", "service-map-pipeline"):
        hosts = [s["hosts"][0] for s2, s in sinks(p) if s2 == sub]
        assert len(hosts) == 2, f"{sub}: {hosts}"

# ---- collector, user-data, IAM ---------------------------------------------------------------------------------------------
def test_collector_override_targets_the_pipeline_path_with_sigv4():
    c = yaml.safe_load(PLACEHOLDER.sub("x", read("collector/otelcol-config-extras.yml")))
    assert c["extensions"]["sigv4auth"]["service"] == "osis"
    for name in ("otlp_http/osis-logs", "otlp_http/osis-traces"):
        ex = c["exporters"][name]
        url = ex.get("logs_endpoint") or ex.get("traces_endpoint")
        assert url.startswith("https://x/x/v1/"), url
        assert ex["auth"]["authenticator"] == "sigv4auth"
    assert "otlp_http/osis-traces" in c["service"]["pipelines"]["traces"]["exporters"]
    assert "otlp_http/osis-logs" in c["service"]["pipelines"]["logs"]["exporters"]

def test_user_data_fails_fast_pins_the_demo_and_protects_secrets():
    u = read("demo/user-data.sh")
    assert "set -euxo pipefail" in u
    assert "git checkout 3.1.0" in u
    assert "chmod 600" in u and "litellm.env" in u
    assert "{{{{" not in u
    # the upstream 3.1.0 health checks work; an override with bash broke recommendation (no bash in the image)
    assert "compose.extras.yaml" not in u
    assert len(u.encode()) < 16 * 1024

def test_demo_pins_images():
    env = read("demo/.env.override")
    assert re.search(r"^DEMO_VERSION=3\.1\.0$", env, re.M), "DEMO_VERSION must pin the image tag, not latest"
    compose = yaml.safe_load(read("demo/compose.bedrock.yaml"))
    assert "@sha256:" in compose["services"]["litellm"]["image"]

def test_host_role_is_least_privilege():
    pol = json.loads(read("iam/host-role-policy.json"))
    actions = {a for s in pol["Statement"] for a in ([s["Action"]] if isinstance(s["Action"], str) else s["Action"])}
    assert actions == {"osis:Ingest", "osis:GetPipeline", "bedrock:InvokeModel", "bedrock:InvokeModelWithResponseStream", "s3:GetObject"}
    s3 = [s for s in pol["Statement"] if s["Action"] == "s3:GetObject"][0]
    assert s3["Resource"].endswith("/demo-overlay.tgz")

def test_domain_access_policy_allows_only_http_requests_in_this_account():
    pol = json.loads(read("iam/domain-access-policy.json"))
    assert len(pol["Statement"]) == 1
    s = pol["Statement"][0]
    assert s["Action"] == "es:ESHttp*" and s["Principal"] == {"AWS": "arn:aws:iam::{{ACCOUNT_ID}}:root"}
    assert s["Resource"] == "arn:aws:es:{{REGION}}:{{ACCOUNT_ID}}:domain/{{DOMAIN_NAME}}/*"

def test_readme_step_4_is_safe_to_rerun():
    r = read("README.md")
    step4 = r[r.index("4. **Demo application.**"):r.index("5. **OpenSearch UI.**")]
    assert "describe-security-groups" in step4 and "Name=tag:project,Values=$PROJECT_TAG" in step4
    assert "already running: $RUNNING; not launching another" in step4 and "not launching\"" in step4
    assert step4.index("if [ -n \"$RUNNING\" ]") < step4.index("aws ec2 run-instances") < step4.index("\n   fi")
    assert "exists: security group $PIPELINE_NAME-host" in r[:r.index("1. **Domain.**")]

def test_all_access_mapping_keeps_the_admin_in_both_lists():
    m = json.loads(read("iam/all-access-rolesmapping.json"))
    assert "{{ADMIN_ARN}}" in m["backend_roles"] and "{{ADMIN_ARN}}" in m["users"]

# ---- scrub -----------------------------------------------------------------------------------------------------------------
def test_no_account_ids_endpoints_or_keys_in_the_repository():
    bad = re.compile(r"\b\d{12}\b(?<!111122223333)|search-[a-z0-9-]+-[a-z0-9]{26}\.|[a-z0-9-]+-[a-z0-9]{26}\.us-[a-z]+-\d\.osis|sk-[0-9a-f]{32,}|\bi-0[0-9a-f]{16}\b|AKIA[0-9A-Z]{16}")
    for f in tracked_files():
        text = open(os.path.join(ROOT, f), encoding="utf-8", errors="ignore").read()
        m = bad.search(text)
        assert not m, f"{f}: {m.group(0)}"

def test_no_event_or_environment_framing():
    words = re.compile(r"re:Invent|kiosk|booth|demo video|our run|cost us|blog post", re.I)
    for f in tracked_files():
        if f.startswith("tests"): continue
        text = open(os.path.join(ROOT, f), encoding="utf-8", errors="ignore").read()
        m = words.search(text)
        assert not m, f"{f}: {m.group(0)}"

def test_shell_scripts_avoid_gnu_only_date_flags():
    # macOS ships BSD date: no -d / --date
    for f in tracked_files():
        if f.endswith(".sh") and not f.startswith("demo/"):   # demo/user-data.sh runs on Amazon Linux
            text = open(os.path.join(ROOT, f), encoding="utf-8").read()
            assert not re.search(r"\bdate\b[^\n|;]*\s(-d|--date)\b", text), f"{f}: GNU-only date flag"

def test_readme_runs_python_through_a_detected_interpreter():
    r = read("README.md")
    assert "$PY scripts/render.py" in r and "python scripts/render.py" not in r

def load_setup_ui():
    import importlib.util
    spec = importlib.util.spec_from_file_location("setup_ui", os.path.join(ROOT, "scripts", "setup_ui.py"))
    m = importlib.util.module_from_spec(spec); spec.loader.exec_module(m); return m

def test_console_identity_goes_to_the_right_all_access_list():
    m = load_setup_ui()
    assert m.mapping_entry("arn:aws:sts::111122223333:assumed-role/Admin/jane-session") == ("backend_roles", "arn:aws:iam::111122223333:role/Admin")
    assert m.mapping_entry("arn:aws:iam::111122223333:role/Admin") == ("backend_roles", "arn:aws:iam::111122223333:role/Admin")
    assert m.mapping_entry("arn:aws:iam::111122223333:user/jane") == ("users", "arn:aws:iam::111122223333:user/jane")

class FakeIAM:
    def __init__(self, arn=None, error=None): self.arn, self.error = arn, error
    def get_role(self, RoleName):
        if self.error:
            from botocore.exceptions import ClientError
            raise ClientError({"Error": {"Code": self.error}}, "GetRole")
        return {"Role": {"Arn": self.arn}}

def test_session_arn_maps_to_the_full_role_arn_including_its_path():
    m = load_setup_ui()
    sso = "arn:aws:iam::111122223333:role/aws-reserved/sso.amazonaws.com/us-east-1/AWSReservedSSO_Admin_0123456789abcdef"
    session = "arn:aws:sts::111122223333:assumed-role/AWSReservedSSO_Admin_0123456789abcdef/jane@example.com"
    assert m.mapping_entry(session, FakeIAM(arn=sso)) == ("backend_roles", sso)
    # without iam:GetRole it falls back to the path-less ARN (and prints a warning)
    assert m.mapping_entry(session, FakeIAM(error="AccessDenied")) == ("backend_roles", "arn:aws:iam::111122223333:role/AWSReservedSSO_Admin_0123456789abcdef")

def test_existing_ui_application_is_reused_only_if_this_sample_created_it_for_this_domain():
    m = load_setup_ui()
    dom = "arn:aws:es:us-east-1:111122223333:domain/d"
    ours = {"dataSources": [{"dataSourceArn": dom}]}
    assert m.app_is_ours(ours, {"project": "t"}, dom, "t")
    assert not m.app_is_ours(ours, {"project": "someone-else"}, dom, "t")
    assert not m.app_is_ours(ours, {}, dom, "t")
    assert not m.app_is_ours({"dataSources": [{"dataSourceArn": "arn:aws:es:us-east-1:111122223333:domain/other"}]}, {"project": "t"}, dom, "t")
    src = read("scripts/setup_ui.py")
    assert src.index("app_is_ours(cur") < src.index("map_all_access(s, region"), "ownership is checked before anything changes"
    assert "exists: OpenSearch UI application $DOMAIN_NAME-ui" in read("README.md")

def find_bash():
    """A real bash: Git Bash on Windows (the WSL stub in WindowsApps can hang), else bash on PATH."""
    if os.name == "nt":
        for p in (r"C:\Program Files\Git\bin\bash.exe", r"C:\Program Files (x86)\Git\bin\bash.exe"):
            if os.path.exists(p): return p
        return None
    return shutil.which("bash")

def test_install_templates_fails_unless_the_domain_acknowledges():
    import stat
    with tempfile.TemporaryDirectory() as tmp:
        bin_dir = os.path.join(tmp, "bin"); os.makedirs(bin_dir)
        tdir = os.path.join(tmp, "t"); os.makedirs(tdir)
        for n in ("otel-spans.json", "otel-logs.json"): open(os.path.join(tdir, n), "w").write("{}")
        def run(response):
            fake = os.path.join(bin_dir, "awscurl")
            with open(fake, "w", newline="\n") as f: f.write(f"#!/bin/bash\necho '{response}'\nexit 0\n")   # awscurl exits 0 on HTTP errors
            os.chmod(fake, os.stat(fake).st_mode | stat.S_IEXEC)
            env = dict(os.environ, PATH=bin_dir + os.pathsep + os.environ.get("PATH", ""))
            return subprocess.run([bash, os.path.join(ROOT, "scripts", "install-templates.sh"), tdir, "h", "r"],
                                  capture_output=True, text=True, env=env, timeout=60)
        bash = find_bash()
        if not bash: import pytest; pytest.skip("bash not available")
        ok = run('{"acknowledged":true}')
        if "jq" in ok.stderr and ok.returncode != 0: import pytest; pytest.skip("jq not available")
        assert ok.returncode == 0, ok.stdout + ok.stderr
        bad = run('{"error":{"type":"mapper_parsing_exception"},"status":400}')
        assert bad.returncode != 0 and "NOT installed" in bad.stderr

def test_helper_scripts_are_executable_in_git():
    r = subprocess.run(["git", "ls-files", "-s", "scripts"], cwd=ROOT, capture_output=True, text=True)
    if r.returncode != 0 or not r.stdout.strip():
        import pytest; pytest.skip("not a git checkout")
    modes = {l.split("\t")[1].rsplit("/", 1)[-1]: l.split()[0] for l in r.stdout.splitlines()}
    for s in ("install-templates.sh", "check-ingestion.sh", "cleanup.sh"):
        assert modes.get(s) == "100755", f"{s} is {modes.get(s)}"
    for s in ("install-templates.sh", "check-ingestion.sh", "cleanup.sh"):
        assert f"scripts/{s}" in read("README.md")

def test_performance_queries_file_lists_the_23_queries_with_placeholders():
    lines = read("queries/performance-queries.ppl").splitlines()
    ids = [l.split(".")[0][3:] for l in lines if re.match(r"-- [QLTA]\d\. ", l)]
    assert len(ids) == 23 and len(set(ids)) == 23
    body = [l for l in lines if not l.startswith("--")]
    assert sum(1 for l in body if l.startswith("source=")) == 23
    assert not any(re.search(r"\d{4}-\d{2}-\d{2}", l) for l in body), "query lines use <start>/<end>, not fixed dates"
    assert all(re.match(r"source=(otel-v2-apm-span|logs-otel-v1)-\*$", l) for l in body if l.startswith("source="))

def test_readme_and_scripts_make_no_claim_about_count_or_search_support():
    # _count/_search support differs between 3.7 and 3.9 and the docs and the service disagree on _count; say nothing
    for f in ("README.md", "scripts/check-ingestion.sh"):
        t = read(f)
        assert "not available" not in t or "_count" not in t, f
        assert "_search` accepts query DSL" not in t, f

def test_python_prerequisite_matches_boto3():
    r = read("README.md")
    assert "Python 3.10 or later" in r and "Python 3.9" not in r

def test_ui_admins_always_include_the_identity_running_the_script():
    m = load_setup_ui()
    console, cli = "arn:aws:sts::111122223333:assumed-role/Admin/jane", "arn:aws:iam::111122223333:user/ci"
    assert m.app_admins([console], cli) == [console, cli]
    assert m.app_admins([cli], cli) == [cli]
    src = read("scripts/setup_ui.py")
    assert "json.dumps(ui_admins)" in src and "have + ui_admins" in src and "a.workspace, ui_admins" in src
    assert "with data source {ds_name}" in src   # the success line names the attached data source

def test_readme_checks_names_before_creating_and_strips_carriage_returns():
    r = read("README.md")
    for s in ("exists: bucket $DLQ_BUCKET", "exists: role $PIPELINE_ROLE", "exists: domain $DOMAIN_NAME", "exists: pipeline $PIPELINE_NAME"):
        assert s in r
    assert r.index("exists: bucket") < r.index("1. **Domain.**")
    for line in r.splitlines():
        if re.search(r"=\$\(aws ", line) and "--output text" in line:
            assert "tr -d '\\r'" in line, f"captured CLI value without tr -d: {line.strip()[:80]}"
    assert "--messages file://msg.json" in r and "--messages '[" not in r

def test_readme_uses_setup_ui_and_picked_instance_types():
    r = read("README.md")
    assert "$PY scripts/setup_ui.py --admins" in r
    assert "InstanceType=$OS_TYPE" in r and "--instance-type $EC2_TYPE" in r
    assert "InstanceType=or2.large.search" not in r and "--instance-type m6i.2xlarge" not in r
    assert "boto3" in read("requirements.txt")
