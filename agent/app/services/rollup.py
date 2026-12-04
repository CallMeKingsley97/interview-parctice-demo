from app.llm.client import LlmClient
from app.schemas.contract import RollupRequest, RollupResponse
from app.services.complete import complete


async def write_rollup(request: RollupRequest, llm: LlmClient) -> RollupResponse:
    parsed = await complete(
        llm,
        task="rollup",
        prompt_name="rollup",
        user=request.model_dump_json(),
        response_model=RollupResponse,
    )
    if not request.snapshots:
        return parsed.model_copy(update={"cameraSummary": "", "cameraSummaryZh": None})
    return parsed
