from fastapi import APIRouter

from app.api.deps import LlmDep
from app.schemas.contract import (
    RollupRequest,
    RollupResponse,
    SectionRequest,
    SectionResponse,
    SnapshotRequest,
    SnapshotResponse,
)
from app.services.rollup import write_rollup
from app.services.section import write_section
from app.services.snapshot import analyze_snapshot

router = APIRouter(prefix="/internal/v1", tags=["summary"])


@router.post("/section-summary")
async def section(body: SectionRequest, llm: LlmDep) -> SectionResponse:
    return await write_section(body, llm)


@router.post("/snapshot-analysis")
async def snapshot(body: SnapshotRequest, llm: LlmDep) -> SnapshotResponse:
    return await analyze_snapshot(body, llm)


@router.post("/section-rollup")
async def rollup(body: RollupRequest, llm: LlmDep) -> RollupResponse:
    return await write_rollup(body, llm)
