from typing import Any

import pytest
from fastapi.testclient import TestClient

from app.api.deps import get_llm
from app.main import create_app


class FakeLlm:
    def __init__(self) -> None:
        self.payload: dict[str, Any] | Exception | None = None
        self.calls = 0

    async def complete_json(self, **kwargs: Any) -> dict[str, Any]:
        self.calls += 1
        if isinstance(self.payload, Exception):
            raise self.payload
        if self.payload is None:
            raise AssertionError("fake payload was not set")
        return self.payload


@pytest.fixture
def fake_llm() -> FakeLlm:
    return FakeLlm()


@pytest.fixture
def client(fake_llm: FakeLlm) -> Any:
    app = create_app()
    app.dependency_overrides[get_llm] = lambda: fake_llm
    with TestClient(app) as test_client:
        yield test_client
