from app.llm.client import LlmClient
from app.schemas.contract import SectionRequest, SectionResponse
from app.services.complete import complete


async def write_section(request: SectionRequest, llm: LlmClient) -> SectionResponse:
    parsed = await complete(
        llm,
        task="section",
        prompt_name="section",
        user=request.model_dump_json(),
        response_model=SectionResponse,
    )
    return parsed.model_copy(update={"slotNo": request.slotNo})
