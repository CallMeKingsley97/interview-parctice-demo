from pathlib import Path

_DIR = Path(__file__).resolve().parent
_CACHE: dict[str, str] = {}

PROMPT_NAMES = (
    "plan",
    "classify",
    "clarify",
    "follow_up",
    "section",
    "snapshot",
    "rollup",
    "score",
)


def load_prompt(name: str) -> str:
    cached = _CACHE.get(name)
    if cached is not None:
        return cached
    path = _DIR / f"{name}.md"
    text = path.read_text(encoding="utf-8").strip()
    if not text:
        raise FileNotFoundError(path)
    _CACHE[name] = text
    return text
