"""Exercise a fresh, local-only CI instance with synthetic data before and after migration."""
from http.cookiejar import CookieJar
import json
import sys
import time
from urllib.request import build_opener, HTTPCookieProcessor, Request
from uuid import uuid4

client = build_opener(HTTPCookieProcessor(CookieJar()))
headers = {"Content-Type": "application/json"}
def call(path, data=None, method=None, version=None):
    options = {**headers, "Idempotency-Key":str(uuid4())}
    if version is not None:
        options["If-Match"] = str(version)
    req = Request("http://127.0.0.1:18080/api/v1/"+path,
                  None if data is None else json.dumps(data).encode(), options, method=method)
    with client.open(req, timeout=10) as response:
        return json.load(response)["data"]

for attempt in range(60):
    try:
        headers["X-CSRF-TOKEN"] = call("csrf")["token"]
        break
    except OSError:
        if attempt == 59:
            raise
        time.sleep(2)

seed = sys.argv[1] == "seed"
# Synthetic, short-lived test account, never used outside the runner.
login = dict(username="restorefixture", password="SampleJobOnly!7421")
if seed:
    call("accounts",dict(**login,passwordConfirmation=login["password"]))
call("sessions",login)
headers["X-CSRF-TOKEN"] = call("csrf")["token"]
if seed:
    call("spaces",dict(name="异机验收空间"))
    task = call("private-tasks",dict(title="恢复验收",progressMode="STEPS",dueAt="2032-02-29T08:00:00Z"))
    call("private-tasks/"+task["id"]+"/steps",dict(title="校对"))
    call("my-tasks/"+task["id"]+"/star",dict(enabled=True),"PUT")
assert [s["name"] for s in call("spaces")] == ["异机验收空间"]
assert call("ai/drafts") == []
assert call("ai/suggestions") == []
page = call("my-tasks/page",dict(view="all",page=1,size=20,sort="important",calendarMonth="2032-02-01"))
assert page["total"] == 1 and page["days"] == {"2032-02-29":1}
task = page["items"][0]
assert task["title"] == "恢复验收" and task["id"] in page["starred"]
path = "private-tasks/"+task["id"]
step = call(path+"/steps")[0]
assert step["title"] == "校对" and not step["done"]
assert task["progressMode"] == "STEPS" and task["progressPercent"] == 0
assert call(path+"/steps/history")[0]["newMode"] == "STEPS"
if not seed:
    result = call(path+"/steps/"+step["id"],dict(done=True),"PATCH",step["version"])
    assert result[0]["done"] and call(path+"/steps")[0]["done"]
    assert call(path)["progressPercent"] == 100
    assert call(path+"/steps/history")[0]["newPercent"] == 100
    call(path+"/steps/"+step["id"],dict(done=False),"PATCH",result[0]["version"])
    current=call(path)
    assert current["progressPercent"] == 0
    call(path,dict(title="恢复后修改"),"PATCH",current["version"])
    assert call(path)["title"] == "恢复后修改"
print("Passed:",sys.argv[1],"login, task, calendar, stars, checklist and write verification")
