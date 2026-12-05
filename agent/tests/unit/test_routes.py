from fastapi.testclient import TestClient

from app.api.deps import choose_llm

from app.errors import InvalidModelOutput
from tests.examples import (
    CLARIFY_REQUEST,
    CLARIFY_RESPONSE,
    CLASSIFY_REQUEST,
    CLASSIFY_RESPONSE,
    FOLLOW_UP_REQUEST,
    FOLLOW_UP_RESPONSE,
    PLAN_REQUEST,
    PLAN_RESPONSE,
    ROLLUP_REQUEST,
    ROLLUP_RESPONSE,
    SCORE_REQUEST,
    SCORE_RESPONSE,
    SECTION_REQUEST,
    SECTION_RESPONSE,
    SNAPSHOT_REQUEST,
    SNAPSHOT_RESPONSE,
)


def test_choose_llm_uses_remote_only_for_that_profile() -> None:
    local = object()
    remote = object()
    assert choose_llm(None, local, remote) is local
    assert choose_llm("local", local, remote) is local
    assert choose_llm(" remote ", local, remote) is remote


def test_model_options_reports_both_profiles(client: TestClient) -> None:
    response = client.get("/internal/v1/model-options")
    assert response.status_code == 200
    body = response.json()
    assert isinstance(body["local"], bool)
    assert isinstance(body["remote"], bool)


def test_health(client: TestClient) -> None:
    response = client.get("/healthz", headers={"X-Request-Id": "req_health"})
    assert response.status_code == 200
    assert response.json() == {"status": "ok"}
    assert response.headers["x-request-id"] == "req_health"


def test_plan_returns_contract_json(client: TestClient, fake_llm) -> None:
    fake_llm.payload = PLAN_RESPONSE
    response = client.post("/internal/v1/plan", json=PLAN_REQUEST, headers={"X-Request-Id": "req_plan"})
    assert response.status_code == 200
    assert response.json() == PLAN_RESPONSE
    assert "requestId" not in response.json()
    assert fake_llm.calls == 1


def test_invalid_plan_output_is_retryable_once(client: TestClient, fake_llm) -> None:
    fake_llm.payload = {"seniority": "nope"}
    response = client.post("/internal/v1/plan", json=PLAN_REQUEST)
    assert response.status_code == 502
    body = response.json()
    assert body["error"]["code"] == "INVALID_MODEL_OUTPUT"
    assert body["error"]["retryable"] is True
    assert body["requestId"]
    assert fake_llm.calls == 1


def test_invalid_argument_is_not_retryable(client: TestClient, fake_llm) -> None:
    response = client.post(
        "/internal/v1/plan",
        json={"resumeText": "secret resume"},
        headers={"X-Request-Id": "req_bad"},
    )
    assert response.status_code == 400
    body = response.json()
    assert body["error"]["code"] == "INVALID_ARGUMENT"
    assert body["error"]["retryable"] is False
    assert body["requestId"] == "req_bad"
    assert "secret resume" not in response.text
    assert fake_llm.calls == 0


def test_dialogue_summary_and_report(client: TestClient, fake_llm) -> None:
    cases = [
        ("/internal/v1/classify", CLASSIFY_REQUEST, CLASSIFY_RESPONSE),
        ("/internal/v1/clarify", CLARIFY_REQUEST, CLARIFY_RESPONSE),
        ("/internal/v1/follow-up", FOLLOW_UP_REQUEST, FOLLOW_UP_RESPONSE),
        ("/internal/v1/section-summary", SECTION_REQUEST, SECTION_RESPONSE),
        ("/internal/v1/snapshot-analysis", SNAPSHOT_REQUEST, SNAPSHOT_RESPONSE),
        ("/internal/v1/section-rollup", ROLLUP_REQUEST, ROLLUP_RESPONSE),
        ("/internal/v1/report", SCORE_REQUEST, SCORE_RESPONSE),
    ]
    for path, request, payload in cases:
        fake_llm.payload = payload
        response = client.post(path, json=request)
        assert response.status_code == 200, path
        assert response.json() == payload


def test_model_failure_uses_its_status(client: TestClient, fake_llm) -> None:
    fake_llm.payload = InvalidModelOutput("Model JSON does not match the task schema")
    response = client.post("/internal/v1/clarify", json=CLARIFY_REQUEST)
    assert response.status_code == 502
    assert response.json()["error"]["retryable"] is True
