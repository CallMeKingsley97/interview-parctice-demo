import pytest

from app.errors import InvalidModelOutput
from app.prompts import PROMPT_NAMES, load_prompt
from app.schemas.contract import (
    ClassifyRequest,
    ClassifyResponse,
    PlanRequest,
    RollupRequest,
    ScoreRequest,
    SectionRequest,
)
from app.services.classify import classify_turn
from app.services.plan import write_plan
from app.services.rollup import write_rollup
from app.services.score import write_score
from app.services.section import write_section
from tests.conftest import FakeLlm
from tests.examples import (
    CLASSIFY_REQUEST,
    CLASSIFY_RESPONSE,
    PLAN_REQUEST,
    PLAN_RESPONSE,
    ROLLUP_REQUEST,
    SCORE_REQUEST,
    SCORE_RESPONSE,
    SECTION_REQUEST,
)


def test_exactly_eight_prompts() -> None:
    assert len(PROMPT_NAMES) == 8
    for name in PROMPT_NAMES:
        assert "JSON" in load_prompt(name)


def test_classify_prompt_maps_noise_to_clarification() -> None:
    # 回归：模型曾对噪声转写输出枚举外的分类值，导致 502 与 "Classification failed"。
    prompt = load_prompt("classify")
    assert "background noise" in prompt
    assert "Never return any other value" in prompt


def test_classify_response_coerces_out_of_enum_values() -> None:
    coerced = ClassifyResponse.model_validate(
        {"classification": "NOISE", "followDecision": "NEXT", "gap": "NONE", "quote": ""}
    )
    assert coerced.classification == "CLARIFICATION"
    assert (coerced.followDecision, coerced.gap, coerced.quote) == ("NEXT", "NONE", "")


def test_classify_response_clears_follow_up_fields_on_clarification() -> None:
    coerced = ClassifyResponse.model_validate(
        {
            "classification": "CLARIFICATION",
            "followDecision": "FOLLOW",
            "gap": "ACTION",
            "quote": "x",
        }
    )
    assert (coerced.followDecision, coerced.gap, coerced.quote) == ("NEXT", "NONE", "")


def test_classify_response_coerces_unknown_gap_and_switches_to_next() -> None:
    coerced = ClassifyResponse.model_validate(
        {"classification": "ANSWER", "followDecision": "FOLLOW", "gap": "VIBES", "quote": "x"}
    )
    assert coerced.classification == "ANSWER"
    assert (coerced.followDecision, coerced.gap) == ("NEXT", "NONE")


async def test_classify_turn_passes_valid_answers_through() -> None:
    fake = FakeLlm()
    fake.payload = CLASSIFY_RESPONSE
    request = ClassifyRequest.model_validate(CLASSIFY_REQUEST)
    result = await classify_turn(request, fake)
    assert result.classification == "ANSWER"
    assert result.followDecision == "FOLLOW"
    assert result.gap == "OUTCOME"
    assert fake.calls == 1


async def test_classify_turn_no_longer_fails_on_noise_transcript() -> None:
    fake = FakeLlm()
    fake.payload = {"classification": "NOISE", "followDecision": "NEXT", "gap": "NONE", "quote": ""}
    request = ClassifyRequest.model_validate(CLASSIFY_REQUEST)
    result = await classify_turn(request, fake)
    assert result.classification == "CLARIFICATION"
    assert fake.calls == 1


def test_plan_prompt_pins_top_level_key_and_array_fields() -> None:
    # 回归：模型曾把槽位数组命名为 interviewPlan、把 fitSummary 子项写成字符串，导致 502。
    prompt = load_prompt("plan")
    assert "named exactly `slots`" in prompt
    assert "JSON arrays of short phrases" in prompt
    assert "VERBATIM" in prompt


def test_plan_prompt_requires_a_shape_for_each_question_type() -> None:
    # 回归：槽位 type 已送进模型，但提示未规定问法，专业槽也被写成行为题。
    prompt = load_prompt("plan")
    assert "INTRODUCTORY" in prompt
    assert "BEHAVIOURAL" in prompt
    assert "TECHNICAL" in prompt
    assert "already happened" in prompt
    assert "how the candidate would do" in prompt
    assert "backend constraints" in prompt


def test_clarify_prompt_keeps_the_question_time_frame() -> None:
    prompt = load_prompt("clarify")
    assert "already happened stays in the past" in prompt
    assert "stays forward-looking" in prompt


async def test_section_keeps_backend_slot_number() -> None:
    fake = FakeLlm()
    fake.payload = {"slotNo": 9, "text": "A short note about retries."}
    result = await write_section(SectionRequest.model_validate(SECTION_REQUEST), fake)
    assert result.slotNo == 1
    assert fake.calls == 1


async def test_invalid_model_output_is_not_retried() -> None:
    fake = FakeLlm()
    fake.payload = {"slotNo": 1}
    with pytest.raises(InvalidModelOutput):
        await write_section(SectionRequest.model_validate(SECTION_REQUEST), fake)
    assert fake.calls == 1


async def test_rollup_without_snapshots_clears_camera_summary() -> None:
    fake = FakeLlm()
    fake.payload = {
        "sectionRollup": "One paragraph.",
        "cameraSummary": "Should be dropped.",
        "cameraSummaryZh": "不该留下。",
    }
    request = RollupRequest.model_validate({**ROLLUP_REQUEST, "snapshots": []})
    result = await write_rollup(request, fake)
    assert result.cameraSummary == ""
    assert result.cameraSummaryZh is None


async def test_score_drops_fields_the_backend_owns() -> None:
    fake = FakeLlm()
    fake.payload = {**SCORE_RESPONSE, "overallScore": 7.5, "whatYouSaid": "quoted text"}
    result = await write_score(ScoreRequest.model_validate(SCORE_REQUEST), fake)
    dumped = result.model_dump()
    assert "overallScore" not in dumped
    assert "whatYouSaid" not in dumped


def _plan_payload_with_hook(hook: str | None) -> dict:
    payload = {**PLAN_RESPONSE}
    payload["slots"] = [{**PLAN_RESPONSE["slots"][0], "profileHook": hook}]
    return payload


async def test_plan_keeps_hook_copied_from_resume() -> None:
    fake = FakeLlm()
    fake.payload = _plan_payload_with_hook("Payment Platform Team")
    request = PlanRequest.model_validate(
        {**PLAN_REQUEST, "resumeText": "Built APIs on the Payment Platform Team for three years."}
    )
    result = await write_plan(request, fake)
    assert result.slots[0].profileHook == "Payment Platform Team"


async def test_plan_drops_hook_quoted_from_jd() -> None:
    # 模型把 JD 原句当 hook 返回时，后端 PlanValidator 会用 resume.contains 判死整份计划。
    # null 永远合法，所以 agent 侧直接丢弃无效 hook。
    fake = FakeLlm()
    fake.payload = _plan_payload_with_hook("Build HTTP APIs and own reliability")
    request = PlanRequest.model_validate(PLAN_REQUEST)  # resumeText 为空
    result = await write_plan(request, fake)
    assert result.slots[0].profileHook is None


async def test_plan_drops_paraphrased_hook() -> None:
    fake = FakeLlm()
    fake.payload = _plan_payload_with_hook("payment platform team")  # 大小写不一致，不是逐字子串
    request = PlanRequest.model_validate(
        {**PLAN_REQUEST, "resumeText": "Built APIs on the Payment Platform Team for three years."}
    )
    result = await write_plan(request, fake)
    assert result.slots[0].profileHook is None


async def test_plan_drops_hook_when_resume_is_blank() -> None:
    fake = FakeLlm()
    fake.payload = _plan_payload_with_hook("Some resume text")
    request = PlanRequest.model_validate({**PLAN_REQUEST, "resumeText": "   "})
    result = await write_plan(request, fake)
    assert result.slots[0].profileHook is None


async def test_plan_sanitizer_keeps_other_fields() -> None:
    fake = FakeLlm()
    fake.payload = _plan_payload_with_hook("Build HTTP APIs and own reliability")
    request = PlanRequest.model_validate(PLAN_REQUEST)
    result = await write_plan(request, fake)
    assert result.seniority == "mid"
    assert result.fitSummary.strengths == ["API design"]
    assert result.slots[0].question == PLAN_RESPONSE["slots"][0]["question"]
    assert fake.calls == 1
