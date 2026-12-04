from typing import Any

from pydantic import BaseModel, ValidationError

from app.errors import InvalidModelOutput, validation_locations
from app.llm.client import ImageInput, LlmClient
from app.prompts import load_prompt


async def complete(
    llm: LlmClient,
    *,
    task: str,
    prompt_name: str,
    user: str,
    response_model: type[BaseModel],
    image: ImageInput | None = None,
) -> Any:
    raw = await llm.complete_json(
        task=task,
        system=load_prompt(prompt_name),
        user=user,
        image=image,
    )
    try:
        return response_model.model_validate(raw)
    except ValidationError as exc:
        raise InvalidModelOutput(
            "Model JSON does not match the task schema",
            details={"errors": validation_locations(exc)},
        ) from exc
