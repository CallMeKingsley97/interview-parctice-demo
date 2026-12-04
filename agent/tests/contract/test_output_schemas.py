import json
from pathlib import Path

import jsonschema
import pytest
from pydantic import BaseModel

from app.schemas.contract import (
    ClarifyRequest,
    ClassifyRequest,
    ClassifyResponse,
    FollowUpRequest,
    PlanRequest,
    PlanResponse,
    PlanSlotOutput,
    RollupRequest,
    RollupResponse,
    ScoreRequest,
    ScoreResponse,
    SectionRequest,
    SectionResponse,
    SnapshotRequest,
    SnapshotResponse,
    TextResponse,
)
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

SCHEMA_DIR = Path(__file__).resolve().parents[3] / "contracts" / "agent" / "v1"

CASES = [
    ("plan.request.json", PLAN_REQUEST, PlanRequest),
    ("plan.response.json", PLAN_RESPONSE, PlanResponse),
    ("classify.request.json", CLASSIFY_REQUEST, ClassifyRequest),
    ("classify.response.json", CLASSIFY_RESPONSE, ClassifyResponse),
    ("clarify.request.json", CLARIFY_REQUEST, ClarifyRequest),
    ("clarify.response.json", CLARIFY_RESPONSE, TextResponse),
    ("follow-up.request.json", FOLLOW_UP_REQUEST, FollowUpRequest),
    ("follow-up.response.json", FOLLOW_UP_RESPONSE, TextResponse),
    ("section.request.json", SECTION_REQUEST, SectionRequest),
    ("section.response.json", SECTION_RESPONSE, SectionResponse),
    ("snapshot.request.json", SNAPSHOT_REQUEST, SnapshotRequest),
    ("snapshot.response.json", SNAPSHOT_RESPONSE, SnapshotResponse),
    ("rollup.request.json", ROLLUP_REQUEST, RollupRequest),
    ("rollup.response.json", ROLLUP_RESPONSE, RollupResponse),
    ("score.request.json", SCORE_REQUEST, ScoreRequest),
    ("score.response.json", SCORE_RESPONSE, ScoreResponse),
]


def _schema(name: str) -> dict:
    return json.loads((SCHEMA_DIR / name).read_text(encoding="utf-8"))


@pytest.mark.parametrize(("name", "example", "model"), CASES)
def test_example_matches_contract_schema(name: str, example: dict, model: type[BaseModel]) -> None:
    schema = _schema(name)
    jsonschema.Draft202012Validator.check_schema(schema)
    jsonschema.validate(example, schema)
    parsed = model.model_validate(example)
    jsonschema.validate(parsed.model_dump(mode="json"), schema)


def test_blank_report_chinese_is_null() -> None:
    score = {
        **SCORE_RESPONSE,
        "headlineZh": "  ",
        "summaryZh": "",
        "dimensions": [{**SCORE_RESPONSE["dimensions"][0], "reasonZh": " "}, *SCORE_RESPONSE["dimensions"][1:]],
    }
    parsed = ScoreResponse.model_validate(score)
    assert parsed.headlineZh is None
    assert parsed.summaryZh is None
    assert parsed.dimensions[0].reasonZh is None
    rollup = RollupResponse.model_validate({**ROLLUP_RESPONSE, "sectionRollupZh": "", "cameraSummaryZh": "  "})
    assert rollup.sectionRollupZh is None
    assert rollup.cameraSummaryZh is None


def test_blank_chinese_reference_is_null() -> None:
    assert TextResponse.model_validate({"text": "Hello?", "textZh": "  "}).textZh is None
    slot = PlanSlotOutput.model_validate(
        {"slotNo": 1, "question": "Hello?", "profileHook": None, "textZh": ""}
    )
    assert slot.textZh is None


def test_score_schema_rejects_backend_owned_fields() -> None:
    schema = _schema("score.response.json")
    illegal = {**SCORE_RESPONSE, "overallScore": 7.5}
    with pytest.raises(jsonschema.ValidationError):
        jsonschema.validate(illegal, schema)
