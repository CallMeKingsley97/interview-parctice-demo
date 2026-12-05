import json

import httpx
import pytest
from pydantic import SecretStr

from app.config import Settings
from app.errors import InvalidModelOutput, ModelTimeout, ModelUnavailable
from app.llm.client import ChatCompletionClient


def _settings(**overrides: object) -> Settings:
    values = {
        "llm_base_url": "https://api.openai.com/v1",
        "llm_api_key": SecretStr("test-key"),
        "llm_model": "gpt-test",
        "llm_provider": "openai",
        "llm_temperature": 0,
    }
    values.update(overrides)
    return Settings(**values)


def _client(settings: Settings, handler: object) -> ChatCompletionClient:
    http = httpx.AsyncClient(transport=httpx.MockTransport(handler))
    return ChatCompletionClient(settings, http, _Unlimited())


class _Unlimited:
    async def __aenter__(self) -> "_Unlimited":
        return self

    async def __aexit__(self, *args: object) -> None:
        return None


async def test_json_mode_is_one_call() -> None:
    seen: list[httpx.Request] = []

    def handler(request: httpx.Request) -> httpx.Response:
        seen.append(request)
        body = {"choices": [{"message": {"content": json.dumps({"ok": True})}}]}
        return httpx.Response(200, json=body)

    client = _client(_settings(), handler)
    parsed = await client.complete_json(task="plan", system="Return a JSON object.", user="{}")
    assert parsed == {"ok": True}
    assert len(seen) == 1
    payload = json.loads(seen[0].content)
    assert payload["response_format"] == {"type": "json_object"}
    assert payload["stream"] is False
    assert payload["temperature"] == 0
    assert "thinking" not in payload
    assert seen[0].headers["authorization"] == "Bearer test-key"
    assert seen[0].url.path == "/v1/chat/completions"


async def test_azure_uses_deployment_url_and_api_key() -> None:
    seen: list[httpx.Request] = []

    def handler(request: httpx.Request) -> httpx.Response:
        seen.append(request)
        body = {"choices": [{"message": {"content": '{"ok": true}'}}]}
        return httpx.Response(200, json=body)

    settings = _settings(
        llm_base_url="https://example.openai.azure.com",
        llm_provider="azure",
        llm_model="demo-deploy",
        llm_api_version="2024-10-21",
    )
    client = _client(settings, handler)
    await client.complete_json(task="plan", system="Return a JSON object.", user="{}")
    assert seen[0].headers["api-key"] == "test-key"
    assert "authorization" not in seen[0].headers
    assert seen[0].url.path == "/openai/deployments/demo-deploy/chat/completions"
    assert seen[0].url.params["api-version"] == "2024-10-21"


async def test_azure_v1_uses_chat_completions_and_api_key() -> None:
    seen: list[httpx.Request] = []

    def handler(request: httpx.Request) -> httpx.Response:
        seen.append(request)
        body = {"choices": [{"message": {"content": '{"ok": true}'}}]}
        return httpx.Response(200, json=body)

    settings = _settings(
        llm_base_url="https://example.openai.azure.com/openai/v1",
        llm_provider="azure",
        llm_model="gpt-4.1-mini",
    )
    client = _client(settings, handler)
    await client.complete_json(task="plan", system="Return a JSON object.", user="{}")
    assert seen[0].headers["api-key"] == "test-key"
    assert seen[0].url.path == "/openai/v1/chat/completions"
    assert "api-version" not in seen[0].url.params
    payload = json.loads(seen[0].content)
    assert payload["model"] == "gpt-4.1-mini"
    assert "thinking" not in payload


async def test_glm_disables_thinking() -> None:
    seen: list[httpx.Request] = []

    def handler(request: httpx.Request) -> httpx.Response:
        seen.append(request)
        body = {"choices": [{"message": {"content": '{"ok": true}'}}]}
        return httpx.Response(200, json=body)

    settings = _settings(
        llm_base_url="https://open.bigmodel.cn/api/paas/v4",
        llm_provider="openai",
        llm_model="glm-4.6v",
    )
    client = _client(settings, handler)
    await client.complete_json(task="plan", system="Return a JSON object.", user="{}")
    assert seen[0].headers["authorization"] == "Bearer test-key"
    assert seen[0].url.path == "/api/paas/v4/chat/completions"
    payload = json.loads(seen[0].content)
    assert payload["model"] == "glm-4.6v"
    assert payload["thinking"] == {"type": "disabled"}


async def test_timeout_does_not_retry() -> None:
    calls = {"n": 0}

    def handler(request: httpx.Request) -> httpx.Response:
        calls["n"] += 1
        raise httpx.TimeoutException("slow")

    client = _client(_settings(), handler)
    with pytest.raises(ModelTimeout):
        await client.complete_json(task="classify", system="Return a JSON object.", user="{}")
    assert calls["n"] == 1


async def test_fenced_json_is_parsed_once() -> None:
    def handler(request: httpx.Request) -> httpx.Response:
        content = '```json\n{"text": "hello"}\n```'
        return httpx.Response(200, json={"choices": [{"message": {"content": content}}]})

    client = _client(_settings(), handler)
    parsed = await client.complete_json(task="clarify", system="Return a JSON object.", user="{}")
    assert parsed == {"text": "hello"}


async def test_invalid_json_is_a_structured_error() -> None:
    def handler(request: httpx.Request) -> httpx.Response:
        return httpx.Response(200, json={"choices": [{"message": {"content": "not-json"}}]})

    client = _client(_settings(), handler)
    with pytest.raises(InvalidModelOutput):
        await client.complete_json(task="score", system="Return a JSON object.", user="{}")


async def test_missing_configuration_does_not_call_upstream() -> None:
    calls = {"n": 0}

    def handler(request: httpx.Request) -> httpx.Response:
        calls["n"] += 1
        return httpx.Response(500)

    client = _client(_settings(llm_api_key=SecretStr(""), llm_model=""), handler)
    with pytest.raises(ModelUnavailable):
        await client.complete_json(task="plan", system="Return a JSON object.", user="{}")
    assert calls["n"] == 0
