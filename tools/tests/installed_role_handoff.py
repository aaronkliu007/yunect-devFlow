"""Exercise a disposable project and two new accounts on an installed local DevFlow gateway."""
import argparse
import datetime
import getpass
import json
import secrets
import ssl
import uuid
from urllib.error import HTTPError
from urllib.parse import quote, urlsplit
from urllib.request import HTTPSHandler, HTTPRedirectHandler, ProxyHandler, Request, build_opener


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


class Gateway:
    def __init__(self, port, token=None, *, origin=None, cafile=None):
        self.origin = f"http://127.0.0.1:{port}" if origin is None else origin
        self.port = port
        self.cafile = cafile
        self.token = token
        self.http = build_opener(ProxyHandler({}), NoRedirect(), HTTPSHandler(context=ssl.create_default_context(cafile=cafile)))

    def call(self, method, path, data=None):
        headers = {"Content-Type": "application/json"}
        if method not in ("GET", "HEAD"):
            headers["Origin"] = self.origin
        if self.token:
            headers["Authorization"] = "Bearer " + self.token
        body = None if data is None else json.dumps(data).encode()
        request = Request(self.origin + path, body, headers, method=method)
        try:
            with self.http.open(request, timeout=30) as response:
                raw = response.read()
        except HTTPError as error:
            raise RuntimeError(f"{method} {path} returned HTTP {error.code}") from error
        return json.loads(raw) if raw else None

    def login(self, username, password):
        session = self.call("POST", "/api/local-auth/login", {"username": username, "password": password})
        return Gateway(self.port, session["token"], origin=self.origin, cafile=self.cafile)


def uid():
    return str(uuid.uuid4())


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def contains(value, identifier):
    if isinstance(value, dict):
        return any(contains(item, identifier) for item in value.values())
    if isinstance(value, list):
        return any(contains(item, identifier) for item in value)
    return value == identifier


def run(port, tenant, username, password, *, origin=None, cafile=None):
    gateway = Gateway(port, origin=origin, cafile=cafile)
    owner = gateway.login(username, password)
    tenant_path = "/api/v1/tenants/" + quote(tenant, safe="")
    project = "accept-" + uid()[:12]
    root = tenant_path + "/projects/" + project
    owner.call("POST", tenant_path + "/projects", {"projectId": project, "name": "多角色交付验收 " + project})

    def member(role, name, permissions):
        login = project + "-" + role
        secret = secrets.token_hex(24) + "a1"
        created = owner.call("POST", tenant_path + "/local-members", {
            "username": login, "displayName": name, "password": secret})
        client = gateway.login(login, secret)
        actor = client.call("GET", "/api/local-auth/me")
        require(actor["subject"] == created["id"], "成员身份不一致")
        owner.call("PUT", root + "/members/permissions", {**actor, "expectedRevision": 0, "permissions": permissions})
        return client, {"assigneeIssuer": actor["issuer"], "assigneeSubject": actor["subject"]}

    developer, dev_identity = member("dev", "验收开发", ["VIEW", "UPDATE_WORK_ITEM", "LOG_TIME"])
    tester, test_identity = member("qa", "验收测试", ["VIEW", "EXECUTE_TESTS", "CREATE_WORK_ITEM", "VERIFY_DEFECT"])
    req, task, case, plan, version, entry = (uid() for _ in range(6))
    vp = root + "/versions/" + version
    rp = root + "/requirements/" + req
    wp = root + "/work-items/" + task
    pp = root + "/test-cases/plans/" + plan

    owner.call("POST", root + "/versions", {"id": version, "name": "v1"})
    owner.call("POST", root + "/requirements", {"id": req, "title": "交付回执", "description": "提交后可查看回执"})
    owner.call("PUT", rp + "/target-version", {"requestId": uid(), "expectedRequirementRevision": 1,
               "expectedLinkRevision": 0, "targetId": version, "targetRevision": 1})
    owner.call("POST", rp + "/manual-tasks", {"requirementVersion": 1,
               "tasks": [{"id": task, "title": "实现回执", "planning": dev_identity}],
               "inheritTarget": {"linkRevision": 1, "targetId": version, "targetRevision": 1}})
    require(contains(developer.call("GET", "/api/v1/my/work-items"), task), "开发待办缺少任务")
    require(not contains(tester.call("GET", "/api/v1/my/work-items"), task), "测试待办混入开发任务")
    assignment_version = developer.call("GET", wp + "/acknowledgement")["result"]["assignmentVersion"]
    confirmation = {"assignmentVersion": assignment_version, "requestId": uid()}
    receipt = developer.call("POST", wp + "/acknowledgement", confirmation)["result"]
    require(developer.call("POST", wp + "/acknowledgement", confirmation)["result"] == receipt,
            "重试接手未返回原回执")
    due = developer.call("GET", wp + "/plan")["result"]["plan"]["dueDate"]
    accepted_at = datetime.datetime.fromisoformat(receipt["acknowledgedAt"].replace("Z", "+00:00"))
    project_zone = datetime.timezone(datetime.timedelta(hours=8))
    expected_due = accepted_at.astimezone(project_zone).date() + datetime.timedelta(days=1)
    while expected_due.weekday() >= 5:
        expected_due += datetime.timedelta(days=1)
    require(due == expected_due.isoformat(), "接手后计划完成日应顺延一个工作日")
    history = developer.call("GET", wp + "/plan/history")["result"]
    filled = [event for event in history if event["previous"]["dueDate"] is None and event["current"]["dueDate"] == due]
    require(len(filled) == 1 and filled[0]["occurredAt"] == receipt["acknowledgedAt"],
            "接手回执与自动排期记录不一致")
    for status in ("IN_PROGRESS", "DONE"):
        revision = developer.call("GET", wp)["result"]["version"]
        updated = developer.call("PATCH", wp + "/status", {"expectedVersion": revision, "status": status, "requestId": uid()})
        require(updated["result"]["status"] == status, "任务状态不一致")
    day = datetime.date.today().isoformat()
    developer.call("POST", root + "/time-entries", {"id": entry, "workItemId": task, "workDate": day,
                   "hours": 2, "activity": "开发", "description": "实现交付回执"})
    personal_time = f"/api/v1/my/time-entries?from={day}&to={day}&status=active"
    require(contains(developer.call("GET", personal_time), entry), "开发人员未查回本人工时")
    owner.call("POST", root + "/test-cases", {"id": case, "title": "回执验收", "steps": "打开回执",
               "expected": "显示回执", "requirementId": req, "requirementVersion": 1})
    owner.call("POST", root + "/test-cases/plans", {"id": plan, "title": "版本验收"})
    owner.call("PUT", vp + "/test-plans/" + plan)
    owner.call("POST", pp + "/cases", {"caseId": case, "caseVersion": 1, "expectedVersion": 1})
    owner.call("POST", pp + "/dispatch", {"requestId": uid(), "expectedVersion": 2, **test_identity})
    assignment = owner.call("GET", pp + "/assignments/page")["result"]["items"][0]["id"]

    def pending(client, target=assignment):
        cursor = None
        while True:
            path = "/api/v1/my/test-assignments/batches" + ("?cursor=" + quote(cursor, safe="") if cursor else "")
            batch = client.call("GET", path)["result"]
            require(not batch["incomplete"], "测试待办读取不完整")
            if contains(batch, target):
                return True
            cursor = batch.get("nextCursor")
            if not cursor:
                return False

    require(pending(tester) and not pending(developer), "测试任务交接不一致")
    evidence_path = vp + "/requirements/" + req + "/test-evidence"
    query = "?requirementVersion=1"
    executions = root + "/test-cases/" + case + "/executions"
    failed_run, defect, retest = uid(), uid(), uid()
    tester.call("POST", root + "/test-cases/assignments/" + assignment + "/execute",
                {"id": failed_run, "result": "FAIL", "notes": "回执为空"})
    initial = owner.call("GET", evidence_path + query)["result"]
    require(initial["failed"] == 1 and initial["passed"] == 0 and not pending(tester), "首轮验收失败记录不一致")
    defect_path = root + "/work-items/" + defect
    tester.call("POST", root + "/work-items/with-details", {"id": defect, "title": "回执内容为空",
                "reproduction": "提交后查看回执", "expected": "显示回执", "actual": "空白", "severity": "CRITICAL"})
    tester.call("POST", executions + "/" + failed_run + "/defects", {"requestId": uid(), "defectId": defect})
    owner.call("PUT", defect_path + "/assignee", {"expectedVersion": 1, "issuer": dev_identity["assigneeIssuer"],
               "subject": dev_identity["assigneeSubject"]})
    ack = developer.call("GET", defect_path + "/acknowledgement")["result"]
    developer.call("POST", defect_path + "/acknowledgement", {"assignmentVersion": ack["assignmentVersion"], "requestId": uid()})
    current = developer.call("GET", defect_path)["result"]["version"]
    fixed = developer.call("PATCH", defect_path + "/status", {"expectedVersion": current, "status": "IN_PROGRESS"})["result"]
    handoff = developer.call("POST", defect_path + "/submit-verification", {"expectedVersion": fixed["version"],
                             "reviewerIssuer": test_identity["assigneeIssuer"], "reviewerSubject": test_identity["assigneeSubject"]})["result"]
    require(contains(tester.call("GET", "/api/v1/my/work-items"), defect), "复测人未收到缺陷")
    retest_plan = uid()
    retest_path = root + "/test-cases/plans/" + retest_plan
    owner.call("POST", root + "/test-cases/plans", {"id": retest_plan, "title": "修复复测"})
    owner.call("PUT", vp + "/test-plans/" + retest_plan)
    owner.call("POST", retest_path + "/cases", {"caseId": case, "caseVersion": 1, "expectedVersion": 1})
    owner.call("POST", retest_path + "/dispatch", {"requestId": uid(), "expectedVersion": 2, **test_identity})
    retest_assignment = owner.call("GET", retest_path + "/assignments/page")["result"]["items"][0]["id"]
    require(pending(tester, retest_assignment), "复测任务未进入个人待办")
    tester.call("POST", root + "/test-cases/assignments/" + retest_assignment + "/execute",
                {"id": retest, "result": "PASS", "notes": "修复后回执可见"})
    tester.call("POST", executions + "/" + retest + "/defects", {"requestId": uid(), "defectId": defect})
    verified = tester.call("POST", defect_path + "/verification", {"expectedVersion": handoff["version"],
                           "result": "PASS", "notes": "已复测"})["result"]
    require(verified["status"] == "DONE", "缺陷复测后未关闭")
    history = tester.call("GET", defect_path + "/test-executions")
    require(contains(history, failed_run) and contains(history, retest), "缺陷缺少失败或复测证据")
    require(not pending(tester, retest_assignment), "已复测任务仍在待办中")
    evidence = owner.call("GET", evidence_path + query)["result"]
    require(evidence["plannedCases"] == evidence["passed"] == evidence["failed"] == 1 and evidence["pending"] == 0,
            "版本证据未保留首轮失败和复测通过")
    attempts = owner.call("GET", evidence_path + "/assignments" + query)["result"]["items"]
    require({(row["planId"], row["executionId"], row["result"], row["notes"]) for row in attempts} == {
        (plan, failed_run, "FAIL", "回执为空"), (retest_plan, retest, "PASS", "修复后回执可见")
    }, "评审明细与两轮测试的计划、执行和说明不一致")
    try:
        tester.call("POST", vp + "/reviews", {"requestId": uid(), "versionRevision": 1, "outcome": "APPROVED",
                    "rationale": "测试角色权限验收", "evidence": case})
    except RuntimeError as error:
        if not isinstance(error.__cause__, HTTPError) or error.__cause__.code != 403:
            raise
    else:
        raise AssertionError("仅有测试权限的成员成功提交了发布评审")
    owner.call("POST", vp + "/reviews", {"requestId": uid(), "versionRevision": 1, "outcome": "APPROVED",
               "rationale": "验收完成", "evidence": case})
    release = owner.call("POST", vp + "/transition", {"requestId": uid(), "expectedRevision": 1, "target": "RELEASED"})
    require(contains(release["result"], "RELEASED"), "版本未发布")
    print(f"{project} PASS: 开发接手、完成和工时，测试派发和执行，版本评审和发布")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="在专用联调租户新建并保留一个项目、两个账号和合成业务记录。")
    address = parser.add_mutually_exclusive_group()
    address.add_argument("--port", type=int, default=18080)
    address.add_argument("--https-origin", help="专用联调站点的 HTTPS 根地址")
    parser.add_argument("--ca-file", help="可选的联调证书颁发机构 PEM 文件")

    parser.add_argument("--tenant", required=True)
    parser.add_argument("--username", required=True)
    args = parser.parse_args()
    origin = args.https_origin
    if origin:
        target = urlsplit(origin)
        if target.scheme != "https" or not target.hostname or target.username is not None or target.password is not None or target.path not in ("", "/") or target.query or target.fragment:
            parser.error("--https-origin 需要不含凭据、查询或子路径的 HTTPS 站点地址")
        origin = origin.rstrip("/")
    elif args.ca_file:
        parser.error("--ca-file 仅适用于 HTTPS")
    run(args.port, args.tenant, args.username, getpass.getpass("本地租户管理员密码: "), origin=origin, cafile=args.ca_file)
