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
    # Stay inside the backend read budgets in application.yml, leaving 500ms
    # for this process to return before the Java client aborts the socket.
    # plan / dialogue: interview.plan.timeout-ms and dialogue-read-timeout-ms = 3000
    # summary: summary-read-timeout-ms = 8000
    # report: report-read-timeout-ms = 15000
    llm_timeout_plan_seconds: float = 2.5
    llm_timeout_dialogue_seconds: float = 2.5
    llm_timeout_summary_seconds: float = 7.5
    llm_timeout_report_seconds: float = 14.5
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
