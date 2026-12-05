from functools import lru_cache
from pathlib import Path
from typing import Literal

from pydantic import SecretStr, field_validator
from pydantic_settings import BaseSettings, SettingsConfigDict

# Next to the agent project, independent of the process working directory.
ENV_FILE = Path(__file__).resolve().parents[1] / ".env"


class Settings(BaseSettings):
    """Model transport settings. Business limits stay in the Java backend."""

    model_config = SettingsConfigDict(
        env_prefix="AGENT_",
        env_file=ENV_FILE,
        env_file_encoding="utf-8",
        extra="ignore",
    )

    llm_base_url: str = "https://api.openai.com/v1"
    llm_api_key: SecretStr = SecretStr("")
    llm_model: str = ""
    llm_max_concurrency: int = 4
    llm_provider: Literal["openai", "azure"] = "openai"
    llm_api_version: str = "2024-10-21"
    # Stay inside the backend read budgets in application.yml, leaving at least
    # 1000-1500ms for this process to return a structured error before the Java
    # client aborts the socket. The model round trip is usually 2.6s or more,
    # so the old 2.5s budget fired before the model could answer.
    # plan: interview.plan.timeout-ms = 32000
    # 10 道题含 textZh，glm-4.6v 成功样本约 15~17s；18s 会在变慢时被掐断。
    # 单次 30s，后端多留 2000ms 返回结构化错误。
    # dialogue: dialogue-read-timeout-ms = 12000
    # summary: summary-read-timeout-ms = 15000
    # report: report-read-timeout-ms = 25000
    llm_timeout_plan_seconds: float = 30.0
    llm_timeout_dialogue_seconds: float = 10.5
    llm_timeout_summary_seconds: float = 13.5
    llm_timeout_report_seconds: float = 23.0
    llm_temperature: float | None = 0

    @field_validator("llm_temperature", mode="before")
    @classmethod
    def blank_temperature(cls, value: object) -> object:
        if value == "":
            return None
        return value

    @property
    def llm_configured(self) -> bool:
        return bool(self.llm_api_key.get_secret_value() and self.llm_model)

    def llm_timeout_for(self, task: str) -> float:
        if task == "plan":
            return self.llm_timeout_plan_seconds
        if task in {"classify", "clarify", "follow_up"}:
            return self.llm_timeout_dialogue_seconds
        if task in {"section", "snapshot", "rollup"}:
            return self.llm_timeout_summary_seconds
        if task == "score":
            return self.llm_timeout_report_seconds
        return min(
            self.llm_timeout_plan_seconds,
            self.llm_timeout_dialogue_seconds,
            self.llm_timeout_summary_seconds,
            self.llm_timeout_report_seconds,
        )


@lru_cache
def get_settings() -> Settings:
    return Settings()


class RemoteLlmSettings(BaseSettings):
    """远端文字模型。字段名对应 AGENT_LLM_REMOTE_*，不读取本地 AGENT_LLM_MODEL。"""

    model_config = SettingsConfigDict(
        env_prefix="AGENT_",
        env_file=ENV_FILE,
        env_file_encoding="utf-8",
        extra="ignore",
    )

    llm_remote_provider: Literal["openai", "azure"] = "azure"
    llm_remote_base_url: str = ""
    llm_remote_api_key: SecretStr = SecretStr("")
    llm_remote_model: str = ""
    llm_remote_api_version: str = "2024-10-21"


def settings_for_remote(remote: RemoteLlmSettings, local: Settings) -> Settings:
    """把远端四项套进现有客户端，超时和温度沿用本地。"""
    return Settings(
        _env_file=None,
        llm_provider=remote.llm_remote_provider,
        llm_base_url=remote.llm_remote_base_url,
        llm_api_key=remote.llm_remote_api_key,
        llm_model=remote.llm_remote_model,
        llm_api_version=remote.llm_remote_api_version,
        llm_max_concurrency=local.llm_max_concurrency,
        llm_timeout_plan_seconds=local.llm_timeout_plan_seconds,
        llm_timeout_dialogue_seconds=local.llm_timeout_dialogue_seconds,
        llm_timeout_summary_seconds=local.llm_timeout_summary_seconds,
        llm_timeout_report_seconds=local.llm_timeout_report_seconds,
        llm_temperature=local.llm_temperature,
    )


@lru_cache
def get_remote_settings() -> Settings:
    return settings_for_remote(RemoteLlmSettings(), get_settings())
