from app.llm.client import LlmClient
from app.schemas.contract import FollowUpRequest, TextResponse
from app.services.complete import complete


async def write_follow_up(request: FollowUpRequest, llm: LlmClient) -> TextResponse:
    return await complete(
        llm,
        task="follow_up",
        prompt_name="follow_up",
        user=request.model_dump_json(exclude_none=True),
        response_model=TextResponse,
    )
