from typing import Any

from fastapi.responses import JSONResponse

from app.context import request_id_var


class AgentFailure(Exception):
    status_code = 500
    code = "INTERNAL_ERROR"
    retryable = True

    def __init__(self, message: str, *, details: dict[str, Any] | None = None) -> None:
        super().__init__(message)
        self.message = message
        self.details = details or {}


class ModelTimeout(AgentFailure):
    status_code = 504
    code = "MODEL_TIMEOUT"
    retryable = True


class ModelUnavailable(AgentFailure):
    status_code = 503
    code = "MODEL_UNAVAILABLE"
    retryable = True


class InvalidModelOutput(AgentFailure):
    status_code = 502
    code = "INVALID_MODEL_OUTPUT"
    retryable = True


def error_response(
    status_code: int,
    code: str,
    message: str,
    retryable: bool,
    details: dict[str, Any] | None = None,
) -> JSONResponse:
    body = {
        "requestId": request_id_var.get() or "req_unknown",
        "error": {
            "code": code,
            "message": message,
            "retryable": retryable,
            "details": details or {},
        },
    }
    return JSONResponse(status_code=status_code, content=body)


def validation_locations(exc: Any) -> list[dict[str, Any]]:
    locations = []
    for err in exc.errors():
        locations.append({"loc": [str(part) for part in err["loc"]], "type": err["type"]})
    return locations
