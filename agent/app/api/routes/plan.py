from fastapi import APIRouter

from app.api.deps import LlmDep
from app.schemas.contract import PlanRequest, PlanResponse
from app.services.plan import write_plan

router = APIRouter(prefix="/internal/v1", tags=["plan"])


@router.post("/plan")
async def create_plan(body: PlanRequest, llm: LlmDep) -> PlanResponse:
    return await write_plan(body, llm)
