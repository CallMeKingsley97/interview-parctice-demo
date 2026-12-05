from typing import Annotated

from fastapi import Depends, Header, Request

from app.llm.client import LlmClient


def choose_llm(profile: str | None, local: LlmClient, remote: LlmClient) -> LlmClient:
    if (profile or "").strip().lower() == "remote":
        return remote
    return local


def get_llm(
    request: Request,
    profile: Annotated[str | None, Header(alias="X-Model-Profile")] = None,
) -> LlmClient:
    return choose_llm(profile, request.app.state.llm, request.app.state.llm_remote)


LlmDep = Annotated[LlmClient, Depends(get_llm)]
