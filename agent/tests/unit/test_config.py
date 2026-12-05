from pathlib import Path

from app.config import ENV_FILE, RemoteLlmSettings, Settings, settings_for_remote


def test_env_file_lives_beside_the_agent_project() -> None:
    assert ENV_FILE == Path(__file__).resolve().parents[2] / ".env"
    assert Settings.model_config["env_file"] == ENV_FILE


# application.yml 里后端读超时（毫秒），见 docs/demo-implementation-contract.md 第 7 节。
BACKEND_READ_BUDGET_MS = {
    "plan": 32000,
    "classify": 12000,
    "clarify": 12000,
    "follow_up": 12000,
    "section": 15000,
    "snapshot": 15000,
    "rollup": 15000,
    "score": 25000,
}


def test_model_timeouts_fit_backend_read_budgets() -> None:
    settings = Settings(_env_file=None)
    assert settings.llm_timeout_for("plan") == 30.0
    assert settings.llm_timeout_for("classify") == 10.5
    assert settings.llm_timeout_for("clarify") == 10.5
    assert settings.llm_timeout_for("follow_up") == 10.5
    assert settings.llm_timeout_for("section") == 13.5
    assert settings.llm_timeout_for("snapshot") == 13.5
    assert settings.llm_timeout_for("rollup") == 13.5
    assert settings.llm_timeout_for("score") == 23.0


def test_every_task_leaves_at_least_one_second_for_structured_error() -> None:
    """后端读超时必须大于 Agent 模型超时 ≥1000ms，否则 Agent 来不及返回结构化错误就被掐线。"""
    settings = Settings(_env_file=None)
    for task, backend_ms in BACKEND_READ_BUDGET_MS.items():
        gap_ms = backend_ms - settings.llm_timeout_for(task) * 1000
        assert gap_ms >= 1000, f"{task}: backend {backend_ms}ms vs agent timeout, gap {gap_ms}ms"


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


def test_remote_settings_do_not_reuse_the_local_model(tmp_path: Path, monkeypatch) -> None:
    env_file = tmp_path / ".env"
    env_file.write_text(
        "AGENT_LLM_API_KEY=local-key\n"
        "AGENT_LLM_MODEL=glm-4.6v\n"
        "AGENT_LLM_REMOTE_PROVIDER=azure\n"
        "AGENT_LLM_REMOTE_BASE_URL=https://example.openai.azure.com/openai/v1\n"
        "AGENT_LLM_REMOTE_API_KEY=remote-key\n"
        "AGENT_LLM_REMOTE_MODEL=gpt-4.1-mini\n",
        encoding="utf-8",
    )
    monkeypatch.delenv("AGENT_LLM_API_KEY", raising=False)
    monkeypatch.delenv("AGENT_LLM_MODEL", raising=False)
    monkeypatch.delenv("AGENT_LLM_REMOTE_API_KEY", raising=False)
    monkeypatch.delenv("AGENT_LLM_REMOTE_MODEL", raising=False)

    remote = RemoteLlmSettings(_env_file=env_file)
    settings = settings_for_remote(remote, Settings(_env_file=None))

    assert settings.llm_provider == "azure"
    assert settings.llm_model == "gpt-4.1-mini"
    assert settings.llm_api_key.get_secret_value() == "remote-key"
    assert settings.llm_configured is True
    assert settings.llm_timeout_for("plan") == 30.0
