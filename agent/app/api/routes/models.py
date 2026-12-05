from fastapi import APIRouter
from pydantic import BaseModel

from app.config import get_remote_settings, get_settings

router = APIRouter(prefix="/internal/v1", tags=["models"])


class ModelOptions(BaseModel):
    local: bool
    remote: bool


@router.get("/model-options")
def model_options() -> ModelOptions:
    return ModelOptions(
        local=get_settings().llm_configured,
        remote=get_remote_settings().llm_configured,
    )
