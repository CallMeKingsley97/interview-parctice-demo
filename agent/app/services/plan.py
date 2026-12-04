import logging

from app.llm.client import LlmClient
from app.schemas.contract import PlanRequest, PlanResponse, PlanSlotOutput
from app.services.complete import complete

logger = logging.getLogger(__name__)


async def write_plan(request: PlanRequest, llm: LlmClient) -> PlanResponse:
    response = await complete(
        llm,
        task="plan",
        prompt_name="plan",
        user=request.model_dump_json(),
        response_model=PlanResponse,
    )
    return _sanitize_hooks(response, request.resumeText)


def _sanitize_hooks(response: PlanResponse, resume_text: str) -> PlanResponse:
    """Enforce the profileHook contract deterministically.

    The backend validator rejects the whole plan unless every non-null
    profileHook is a contiguous substring of the resume (contract: prompts
    say VERBATIM from resumeText or null). Models paraphrase or quote the
    JD instead. A null hook is always legal, so drop invalid hooks instead
    of failing the plan.
    """
    resume = resume_text or ""
    empty_resume = not resume.strip()
    changed = False
    slots: list[PlanSlotOutput] = []
    for slot in response.slots:
        hook = slot.profileHook
        if hook is not None and (empty_resume or hook not in resume):
            logger.warning("plan_hook_dropped slot=%s hook=%r", slot.slotNo, hook[:80])
            slot = slot.model_copy(update={"profileHook": None})
            changed = True
        slots.append(slot)
    if not changed:
        return response
    return response.model_copy(update={"slots": slots})
