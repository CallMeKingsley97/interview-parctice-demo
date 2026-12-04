from fastapi import APIRouter

from app.api.deps import LlmDep
from app.schemas.contract import ScoreRequest, ScoreResponse
from app.services.score import write_score

router = APIRouter(prefix="/internal/v1", tags=["report"])


@router.post("/report")
async def create_report(body: ScoreRequest, llm: LlmDep) -> ScoreResponse:
    return await write_score(body, llm)
