from app.llm.client import LlmClient
from app.schemas.contract import PlanRequest, PlanResponse
from app.services.complete import complete


async def write_plan(request: PlanRequest, llm: LlmClient) -> PlanResponse:
    return await complete(
        llm,
        task="plan",
        prompt_name="plan",
        user=request.model_dump_json(),
        response_model=PlanResponse,
    )
