from app.llm.client import LlmClient
from app.schemas.contract import ScoreRequest, ScoreResponse
from app.services.complete import complete


async def write_score(request: ScoreRequest, llm: LlmClient) -> ScoreResponse:
    return await complete(
        llm,
        task="score",
        prompt_name="score",
        user=request.model_dump_json(),
        response_model=ScoreResponse,
    )
