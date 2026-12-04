import pytest

from app.errors import InvalidModelOutput
from app.prompts import PROMPT_NAMES, load_prompt
from app.schemas.contract import RollupRequest, ScoreRequest, SectionRequest
from app.services.rollup import write_rollup
from app.services.score import write_score
from app.services.section import write_section
from tests.conftest import FakeLlm
from tests.examples import ROLLUP_REQUEST, SCORE_REQUEST, SCORE_RESPONSE, SECTION_REQUEST


def test_exactly_eight_prompts() -> None:
    assert len(PROMPT_NAMES) == 8
    for name in PROMPT_NAMES:
        assert "JSON" in load_prompt(name)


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
    fake.payload = {"sectionRollup": "One paragraph.", "cameraSummary": "Should be dropped."}
    request = RollupRequest.model_validate({**ROLLUP_REQUEST, "snapshots": []})
    result = await write_rollup(request, fake)
    assert result.cameraSummary == ""


async def test_score_drops_fields_the_backend_owns() -> None:
    fake = FakeLlm()
    fake.payload = {**SCORE_RESPONSE, "overallScore": 7.5, "whatYouSaid": "quoted text"}
    result = await write_score(ScoreRequest.model_validate(SCORE_REQUEST), fake)
    dumped = result.model_dump()
    assert "overallScore" not in dumped
    assert "whatYouSaid" not in dumped
