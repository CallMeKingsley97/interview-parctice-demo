import asyncio
import logging
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager
from uuid import uuid4

import httpx
from fastapi import FastAPI, Request
from fastapi.exception_handlers import http_exception_handler
from fastapi.exceptions import RequestValidationError
from starlette.exceptions import HTTPException as StarletteHTTPException
from starlette.types import ASGIApp, Message, Receive, Scope, Send

from app.api.routes import dialogue, health, models, plan, report, summary
from app.config import get_remote_settings, get_settings
from app.context import request_id_var
from app.errors import AgentFailure, error_response, validation_locations
from app.llm.client import ChatCompletionClient

logger = logging.getLogger(__name__)


class RequestIdMiddleware:
    def __init__(self, app: ASGIApp) -> None:
        self.app = app

    async def __call__(self, scope: Scope, receive: Receive, send: Send) -> None:
        if scope["type"] != "http":
            await self.app(scope, receive, send)
            return
        request = Request(scope)
        request_id = request.headers.get("x-request-id") or f"req_{uuid4().hex}"
        token = request_id_var.set(request_id)

        async def send_with_id(message: Message) -> None:
            if message["type"] == "http.response.start":
                headers = list(message.get("headers") or [])
                headers.append((b"x-request-id", request_id.encode()))
                message = {**message, "headers": headers}
            await send(message)

        try:
            await self.app(scope, receive, send_with_id)
        finally:
            request_id_var.reset(token)


@asynccontextmanager
async def lifespan(app: FastAPI) -> AsyncIterator[None]:
    settings = get_settings()
    remote = get_remote_settings()
    http = httpx.AsyncClient(timeout=httpx.Timeout(settings.llm_timeout_for("score")))
    limit = asyncio.Semaphore(settings.llm_max_concurrency)
    app.state.llm = ChatCompletionClient(settings, http, limit)
    app.state.llm_remote = ChatCompletionClient(remote, http, limit)
    try:
        yield
    finally:
        await http.aclose()


def create_app() -> FastAPI:
    app = FastAPI(title="Interview Agent", lifespan=lifespan)
    app.add_middleware(RequestIdMiddleware)
    app.include_router(health.router)
    app.include_router(models.router)
    app.include_router(plan.router)
    app.include_router(dialogue.router)
    app.include_router(summary.router)
    app.include_router(report.router)

    @app.exception_handler(AgentFailure)
    async def agent_failure(_request: Request, exc: AgentFailure) -> object:
        return error_response(exc.status_code, exc.code, exc.message, exc.retryable, exc.details)

    @app.exception_handler(RequestValidationError)
    async def invalid_argument(_request: Request, exc: RequestValidationError) -> object:
        return error_response(
            400,
            "INVALID_ARGUMENT",
            "Request does not match the task schema",
            False,
            {"errors": validation_locations(exc)},
        )

    @app.exception_handler(StarletteHTTPException)
    async def http_error(request: Request, exc: StarletteHTTPException) -> object:
        return await http_exception_handler(request, exc)

    @app.exception_handler(Exception)
    async def unhandled(_request: Request, exc: Exception) -> object:
        logger.exception("unhandled request_id=%s", request_id_var.get())
        return error_response(500, "INTERNAL_ERROR", "Unexpected agent error", True)

    return app


app = create_app()
