from app.llm.client import LlmClient
from app.schemas.contract import ClassifyRequest, ClassifyResponse
from app.services.complete import complete


async def classify_turn(request: ClassifyRequest, llm: LlmClient) -> ClassifyResponse:
    return await complete(
        llm,
        task="classify",
        prompt_name="classify",
        user=request.model_dump_json(exclude_none=True),
        response_model=ClassifyResponse,
    )
