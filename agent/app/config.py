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
    llm_timeout_seconds: float = 60
    llm_max_concurrency: int = 4
    llm_provider: Literal["openai", "azure"] = "openai"
    llm_api_version: str = "2024-10-21"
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


@lru_cache
def get_settings() -> Settings:
    return Settings()
