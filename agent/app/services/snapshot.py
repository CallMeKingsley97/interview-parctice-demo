import json

from app.llm.client import ImageInput, LlmClient
from app.schemas.contract import SnapshotRequest, SnapshotResponse
from app.services.complete import complete


async def analyze_snapshot(request: SnapshotRequest, llm: LlmClient) -> SnapshotResponse:
    parsed = await complete(
        llm,
        task="snapshot",
        prompt_name="snapshot",
        user=json.dumps({"minuteMark": request.minuteMark}),
        response_model=SnapshotResponse,
        image=ImageInput(media_type=request.mediaType, data_base64=request.imageBase64),
    )
    return parsed.model_copy(update={"minuteMark": request.minuteMark})
