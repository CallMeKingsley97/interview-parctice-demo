from app.llm.client import LlmClient
from app.schemas.contract import ClarifyRequest, TextResponse
from app.services.complete import complete


async def write_clarification(request: ClarifyRequest, llm: LlmClient) -> TextResponse:
    return await complete(
        llm,
        task="clarify",
        prompt_name="clarify",
        user=request.model_dump_json(exclude_none=True),
        response_model=TextResponse,
    )
