from pathlib import Path

from app.config import ENV_FILE, Settings


def test_env_file_lives_beside_the_agent_project() -> None:
    assert ENV_FILE == Path(__file__).resolve().parents[2] / ".env"
    assert Settings.model_config["env_file"] == ENV_FILE


def test_model_timeouts_fit_backend_read_budgets() -> None:
    settings = Settings(_env_file=None)
    assert settings.llm_timeout_for("plan") == 2.5
    assert settings.llm_timeout_for("classify") == 2.5
    assert settings.llm_timeout_for("clarify") == 2.5
    assert settings.llm_timeout_for("follow_up") == 2.5
    assert settings.llm_timeout_for("section") == 7.5
    assert settings.llm_timeout_for("snapshot") == 7.5
    assert settings.llm_timeout_for("rollup") == 7.5
    assert settings.llm_timeout_for("score") == 14.5


def test_dotenv_supplies_model_settings(tmp_path: Path, monkeypatch) -> None:
    env_file = tmp_path / ".env"
    env_file.write_text(
        "AGENT_LLM_API_KEY=from-file\nAGENT_LLM_MODEL=from-model\n",
        encoding="utf-8",
    )
    monkeypatch.delenv("AGENT_LLM_API_KEY", raising=False)
    monkeypatch.delenv("AGENT_LLM_MODEL", raising=False)

    settings = Settings(_env_file=env_file)

    assert settings.llm_api_key.get_secret_value() == "from-file"
    assert settings.llm_model == "from-model"
    assert settings.llm_configured is True
