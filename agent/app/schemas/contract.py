import logging
from typing import Annotated, Literal

from pydantic import Field, field_validator, model_validator

from app.schemas.base import ContractModel

logger = logging.getLogger(__name__)

QuestionType = Literal["INTRODUCTORY", "BEHAVIOURAL", "TECHNICAL"]
Seniority = Literal["entry", "mid", "senior"]
OpenGap = Literal["ACTION", "OUTCOME", "EXAMPLE", "OFF_TARGET"]
FollowGap = Literal["ACTION", "OUTCOME", "EXAMPLE", "OFF_TARGET", "NONE"]
MinuteMark = Literal[5, 10, 15]
DimensionKey = Literal["answer_relevance", "answer_structure", "specific_examples"]

_CLASSIFICATIONS = {"ANSWER", "CLARIFICATION"}
_FOLLOW_DECISIONS = {"FOLLOW", "NEXT"}
_FOLLOW_GAPS = {"ACTION", "OUTCOME", "EXAMPLE", "OFF_TARGET", "NONE"}


class PlanSlotInput(ContractModel):
    slotNo: int = Field(ge=1)
    type: QuestionType
    focus: str = Field(min_length=1)
    competency: str = Field(min_length=1)


class PlanSlotRewrite(ContractModel):
    slotNo: int = Field(ge=1)
    reason: str = Field(min_length=1)
    previousQuestion: str = ""


class PlanRequest(ContractModel):
    jdText: str = Field(min_length=1)
    resumeText: str = ""
    language: str = Field(min_length=1)
    slots: list[PlanSlotInput] = Field(min_length=1)
    rewrites: list[PlanSlotRewrite] = Field(default_factory=list)


NonEmptyText = Annotated[str, Field(min_length=1)]
SourceSeqs = Annotated[list[Annotated[int, Field(ge=1)]], Field(default_factory=list)]


class FitSummary(ContractModel):
    strengths: list[NonEmptyText] = Field(default_factory=list)
    gaps: list[NonEmptyText] = Field(default_factory=list)


def _blank_is_null(value: str | None) -> str | None:
    if value is None or value.strip() == "":
        return None
    return value.strip()


class PlanSlotOutput(ContractModel):
    slotNo: int = Field(ge=1)
    question: str = Field(min_length=1)
    profileHook: str | None = None
    textZh: str | None = None

    @field_validator("profileHook")
    @classmethod
    def blank_hook_is_null(cls, value: str | None) -> str | None:
        if value is None or value.strip() == "":
            return None
        return value

    @field_validator("textZh")
    @classmethod
    def blank_zh_is_null(cls, value: str | None) -> str | None:
        return _blank_is_null(value)


class PlanResponse(ContractModel):
    seniority: Seniority
    candidateBrief: str = Field(min_length=1)
    roleSummary: str = Field(min_length=1)
    fitSummary: FitSummary
    slots: list[PlanSlotOutput] = Field(min_length=1)


class RoundContext(ContractModel):
    """Slim context from the agent plan. Later rounds do not receive the full transcript."""

    candidateBrief: str = ""
    roleSummary: str = ""
    previousAnswerSummary: str = ""
    slotNo: int | None = Field(default=None, ge=1)
    focus: str = ""
    competency: str = ""


class ClassifyRequest(ContractModel):
    question: str = Field(min_length=1)
    finalText: str = Field(min_length=1)
    roundNo: int = Field(ge=1)
    followUpCount: int = Field(ge=0, le=2)
    openGap: OpenGap | None = None
    context: RoundContext | None = None

    @field_validator("openGap", mode="before")
    @classmethod
    def empty_open_gap(cls, value: object) -> object:
        if value in ("", "NONE"):
            return None
        return value


class ClassifyResponse(ContractModel):
    classification: Literal["ANSWER", "CLARIFICATION"]
    followDecision: Literal["FOLLOW", "NEXT"]
    gap: FollowGap
    quote: str = ""

    @model_validator(mode="before")
    @classmethod
    def coerce_enum_drift(cls, value: object) -> object:
        """Replace out-of-enum classifier output with the safe branch.

        Models occasionally invent a third classification (for example NOISE)
        for transcripts that neither answer nor ask to repeat the question.
        The backend treats that as a 502 and drops the turn with an error
        banner. CLARIFICATION is the safe bucket: it does not advance the
        slot, does not count as a follow-up, and never reaches the report.
        Missing fields are left for validation to reject.
        """
        if not isinstance(value, dict):
            return value
        data = dict(value)

        if "classification" in data:
            classification = data["classification"]
            if classification not in _CLASSIFICATIONS:
                logger.warning(
                    "classify_coerced field=classification value=%r", classification
                )
                data["classification"] = "CLARIFICATION"
                data["followDecision"] = "NEXT"
                data["gap"] = "NONE"
                data["quote"] = ""
                return data
            if classification == "CLARIFICATION":
                if data.get("followDecision") != "NEXT":
                    data["followDecision"] = "NEXT"
                if data.get("gap") != "NONE":
                    data["gap"] = "NONE"
                if data.get("quote") != "":
                    data["quote"] = ""
                return data

        if "followDecision" in data and data["followDecision"] not in _FOLLOW_DECISIONS:
            logger.warning(
                "classify_coerced field=followDecision value=%r", data["followDecision"]
            )
            data["followDecision"] = "NEXT"

        if "gap" in data and data["gap"] not in _FOLLOW_GAPS:
            logger.warning("classify_coerced field=gap value=%r", data["gap"])
            data["gap"] = "NONE"
            # Contract: no gap means NEXT.
            data["followDecision"] = "NEXT"

        return data


class ClarifyRequest(ContractModel):
    question: str = Field(min_length=1)
    answerText: str = Field(min_length=1)
    context: RoundContext | None = None


class TextResponse(ContractModel):
    text: str = Field(min_length=1)
    textZh: str | None = None

    @field_validator("textZh")
    @classmethod
    def blank_zh_is_null(cls, value: str | None) -> str | None:
        return _blank_is_null(value)


class FollowUpRequest(ContractModel):
    question: str = Field(min_length=1)
    answerText: str = Field(min_length=1)
    quote: str = Field(min_length=1)
    gap: OpenGap
    followUpCount: int = Field(ge=0, le=1)
    context: RoundContext | None = None


class AnswerTranscript(ContractModel):
    seq: int = Field(ge=1)
    text: str = Field(min_length=1)


class SectionRequest(ContractModel):
    slotNo: int = Field(ge=1)
    question: str = Field(min_length=1)
    answerText: str = Field(min_length=1)


class SectionResponse(ContractModel):
    slotNo: int = Field(ge=1)
    text: str = Field(min_length=1)


class SnapshotRequest(ContractModel):
    minuteMark: MinuteMark
    mimeType: Literal["image/jpeg", "image/png"]
    imageBase64: str = Field(min_length=1, max_length=8_000_000)

    @field_validator("imageBase64")
    @classmethod
    def valid_base64(cls, value: str) -> str:
        import base64

        try:
            base64.b64decode(value, validate=True)
        except Exception as exc:
            raise ValueError("imageBase64 must be valid base64") from exc
        return value


class SnapshotResponse(ContractModel):
    minuteMark: MinuteMark
    text: str = Field(min_length=1)


class SectionNote(ContractModel):
    slotNo: int = Field(ge=1)
    text: str = Field(min_length=1)


class CameraNote(ContractModel):
    minuteMark: MinuteMark
    text: str = Field(min_length=1)


class RollupRequest(ContractModel):
    sections: list[SectionNote] = Field(min_length=1)
    snapshots: list[CameraNote] = Field(default_factory=list)


class RollupResponse(ContractModel):
    sectionRollup: str = Field(min_length=1)
    cameraSummary: str = ""
    sectionRollupZh: str | None = None
    cameraSummaryZh: str | None = None

    @field_validator("sectionRollupZh", "cameraSummaryZh")
    @classmethod
    def blank_rollup_zh_is_null(cls, value: str | None) -> str | None:
        return _blank_is_null(value)


class PlanSnapshotSlot(ContractModel):
    slotNo: int = Field(ge=1)
    question: str = Field(min_length=1)
    profileHook: str | None = None


class PlanSnapshot(ContractModel):
    seniority: Seniority | None = None
    candidateBrief: str = ""
    roleSummary: str = ""
    fitSummary: FitSummary | None = None
    slots: list[PlanSnapshotSlot] = Field(min_length=1)


class ScoreRequest(ContractModel):
    plan: PlanSnapshot
    answers: list[AnswerTranscript] = Field(min_length=1)


class DimensionScore(ContractModel):
    key: DimensionKey
    score: int = Field(ge=0, le=10)
    reason: str = Field(min_length=1)
    sourceSeqs: SourceSeqs
    reasonZh: str | None = None

    @field_validator("reasonZh")
    @classmethod
    def blank_reason_zh_is_null(cls, value: str | None) -> str | None:
        return _blank_is_null(value)


class Move(ContractModel):
    text: str = Field(min_length=1)
    dimensionKey: DimensionKey
    sourceSeqs: SourceSeqs
    textZh: str | None = None

    @field_validator("textZh")
    @classmethod
    def blank_move_zh_is_null(cls, value: str | None) -> str | None:
        return _blank_is_null(value)


class Reframe(ContractModel):
    problem: str = Field(min_length=1)
    sayItLikeThis: str = Field(min_length=1)
    sourceSeqs: SourceSeqs
    problemZh: str | None = None
    sayItLikeThisZh: str | None = None

    @field_validator("problemZh", "sayItLikeThisZh")
    @classmethod
    def blank_reframe_zh_is_null(cls, value: str | None) -> str | None:
        return _blank_is_null(value)


class WorkedWell(ContractModel):
    summary: str = Field(min_length=1)
    sourceSeqs: SourceSeqs
    summaryZh: str | None = None

    @field_validator("summaryZh")
    @classmethod
    def blank_worked_zh_is_null(cls, value: str | None) -> str | None:
        return _blank_is_null(value)


class ScoreResponse(ContractModel):
    headline: str = Field(min_length=1)
    summary: str = Field(min_length=1)
    dimensions: list[DimensionScore] = Field(min_length=3, max_length=3)
    moves: list[Move] = Field(max_length=2)
    reframes: list[Reframe] = Field(max_length=1)
    workedWell: WorkedWell
    headlineZh: str | None = None
    summaryZh: str | None = None

    @field_validator("headlineZh", "summaryZh")
    @classmethod
    def blank_score_zh_is_null(cls, value: str | None) -> str | None:
        return _blank_is_null(value)

    @field_validator("dimensions")
    @classmethod
    def three_distinct_keys(cls, value: list[DimensionScore]) -> list[DimensionScore]:
        keys = {item.key for item in value}
        expected = {"answer_relevance", "answer_structure", "specific_examples"}
        if keys != expected:
            raise ValueError("dimensions must contain each contract key once")
        return value
