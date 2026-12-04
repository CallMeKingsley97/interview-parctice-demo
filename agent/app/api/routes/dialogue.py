from fastapi import APIRouter

from app.api.deps import LlmDep
from app.schemas.contract import (
    ClarifyRequest,
    ClassifyRequest,
    ClassifyResponse,
    FollowUpRequest,
    TextResponse,
)
from app.services.clarify import write_clarification
from app.services.classify import classify_turn
from app.services.follow_up import write_follow_up

router = APIRouter(prefix="/v1/dialogue", tags=["dialogue"])


@router.post("/classify")
async def classify(body: ClassifyRequest, llm: LlmDep) -> ClassifyResponse:
    return await classify_turn(body, llm)


@router.post("/clarify")
async def clarify(body: ClarifyRequest, llm: LlmDep) -> TextResponse:
    return await write_clarification(body, llm)


@router.post("/follow-up")
async def follow_up(body: FollowUpRequest, llm: LlmDep) -> TextResponse:
    return await write_follow_up(body, llm)
