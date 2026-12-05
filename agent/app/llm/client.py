import json
import logging
from dataclasses import dataclass
from typing import Any, Protocol
from urllib.parse import quote

import httpx

from app.config import Settings
from app.context import request_id_var
from app.errors import InvalidModelOutput, ModelTimeout, ModelUnavailable

logger = logging.getLogger(__name__)


@dataclass(frozen=True)
class ImageInput:
    media_type: str
    data_base64: str


class LlmClient(Protocol):
    async def complete_json(
        self,
        *,
        task: str,
        system: str,
        user: str,
        image: ImageInput | None = None,
    ) -> dict[str, Any]:
        """One model call. No retry and no business decision."""


class ChatCompletionClient:
    def __init__(self, settings: Settings, http: httpx.AsyncClient, limit: Any) -> None:
        self._settings = settings
        self._http = http
        self._limit = limit

    async def complete_json(
        self,
        *,
        task: str,
        system: str,
        user: str,
        image: ImageInput | None = None,
    ) -> dict[str, Any]:
        if not self._settings.llm_configured:
            raise ModelUnavailable("LLM is not configured")

        async with self._limit:
            try:
                response = await self._http.post(
                    self._url(),
                    headers=self._headers(),
                    json=self._body(system, user, image),
                    timeout=self._settings.llm_timeout_for(task),
                )
                response.raise_for_status()
            except httpx.TimeoutException as exc:
                logger.warning("llm_timeout task=%s request_id=%s", task, request_id_var.get())
                raise ModelTimeout("Model call timed out") from exc
            except httpx.HTTPError as exc:
                logger.warning("llm_unavailable task=%s request_id=%s", task, request_id_var.get())
                raise ModelUnavailable("Upstream model request failed") from exc

        logger.info("llm_call task=%s request_id=%s", task, request_id_var.get())
        return _parse_content(_message_content(response))

    def _url(self) -> str:
        base = self._settings.llm_base_url.rstrip("/")
        if self._settings.llm_provider == "azure":
            # GA v1: model is the deployment name in the JSON body, no api-version.
            if base.endswith("/openai/v1"):
                return f"{base}/chat/completions"
            deployment = quote(self._settings.llm_model, safe="")
            version = quote(self._settings.llm_api_version, safe="")
            return f"{base}/openai/deployments/{deployment}/chat/completions?api-version={version}"
        return f"{base}/chat/completions"

    def _headers(self) -> dict[str, str]:
        key = self._settings.llm_api_key.get_secret_value()
        if self._settings.llm_provider == "azure":
            return {"api-key": key}
        return {"Authorization": f"Bearer {key}"}

    def _body(self, system: str, user: str, image: ImageInput | None) -> dict[str, Any]:
        if image is None:
            user_content: str | list[dict[str, Any]] = user
        else:
            user_content = [
                {"type": "text", "text": user},
                {
                    "type": "image_url",
                    "image_url": {
                        "url": f"data:{image.media_type};base64,{image.data_base64}",
                    },
                },
            ]
        body: dict[str, Any] = {
            "model": self._settings.llm_model,
            "messages": [
                {"role": "system", "content": system},
                {"role": "user", "content": user_content},
            ],
            "response_format": {"type": "json_object"},
            "stream": False,
        }
        if self._settings.llm_temperature is not None:
            body["temperature"] = self._settings.llm_temperature
        # 智谱默认把 JSON 写进推理字段，content 为空。只在 bigmodel 主机上关闭思考，
        # 切回 Azure / OpenAI 时不带这个字段。
        if self._uses_glm():
            body["thinking"] = {"type": "disabled"}
        return body

    def _uses_glm(self) -> bool:
        return "bigmodel.cn" in self._settings.llm_base_url.lower()


def _message_content(response: httpx.Response) -> str:
    try:
        payload = response.json()
    except json.JSONDecodeError as exc:
        raise InvalidModelOutput("Model response was not JSON") from exc
    try:
        content = payload["choices"][0]["message"]["content"]
    except (KeyError, IndexError, TypeError) as exc:
        raise InvalidModelOutput("Model response has no message content") from exc
    if not isinstance(content, str) or not content.strip():
        raise InvalidModelOutput("Model response content is empty")
    return content


def _parse_content(content: str) -> dict[str, Any]:
    text = content.strip()
    if text.startswith("```"):
        text = text.removeprefix("```json").removeprefix("```JSON").removeprefix("```")
        text = text.removesuffix("```").strip()
    try:
        value = json.loads(text)
    except json.JSONDecodeError as exc:
        raise InvalidModelOutput("Model content is not a JSON object") from exc
    if not isinstance(value, dict):
        raise InvalidModelOutput("Model JSON must be an object")
    return value
