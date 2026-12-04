import base64
from typing import Any

IMAGE_B64 = base64.b64encode(b"fake-image").decode()

PLAN_REQUEST: dict[str, Any] = {
    "jdText": "Build HTTP APIs and own reliability for the billing service.",
    "resumeText": "",
    "language": "en-US",
    "slots": [
        {
            "slotNo": 1,
            "type": "TECHNICAL",
            "focus": "reliability",
            "competency": "design a retry policy",
        }
    ],
}

PLAN_RESPONSE: dict[str, Any] = {
    "seniority": "mid",
    "candidateBrief": (
        "The candidate is practicing for a backend role. "
        "The resume was not provided, so the questions stay general. "
        "The plan focuses on how they would design a reliable API. "
        "No personal employment history is assumed."
    ),
    "roleSummary": "Backend engineer responsible for billing APIs and reliability.",
    "fitSummary": {"strengths": ["API design"], "gaps": ["Production incidents"]},
    "slots": [
        {
            "slotNo": 1,
            "question": "How would you design a retry policy for a billing API?",
            "profileHook": None,
            "textZh": "你会怎么为计费接口设计重试策略？",
        }
    ],
}

CLASSIFY_REQUEST: dict[str, Any] = {
    "question": "How would you design a retry policy for a billing API?",
    "finalText": "I would add retries, but I am not sure about the backoff.",
    "roundNo": 1,
    "followUpCount": 0,
    "context": {
        "candidateBrief": "General candidate.",
        "roleSummary": "Backend engineer.",
        "previousAnswerSummary": "",
        "slotNo": 1,
        "focus": "reliability",
        "competency": "design a retry policy",
    },
}

CLASSIFY_RESPONSE: dict[str, Any] = {
    "classification": "ANSWER",
    "followDecision": "FOLLOW",
    "gap": "OUTCOME",
    "quote": "I would add retries",
}

CLARIFY_REQUEST: dict[str, Any] = {
    "question": "How would you design a retry policy for a billing API?",
    "answerText": "Could you say that another way?",
}

CLARIFY_RESPONSE: dict[str, Any] = {
    "text": "If a billing request fails, how would you decide whether to try it again?",
    "textZh": "如果一次计费请求失败了，你会怎么决定要不要再试一次？",
}

FOLLOW_UP_REQUEST: dict[str, Any] = {
    "question": "How would you design a retry policy for a billing API?",
    "answerText": "I would add retries, but I am not sure about the backoff.",
    "quote": "I would add retries",
    "gap": "OUTCOME",
    "followUpCount": 0,
}

FOLLOW_UP_RESPONSE: dict[str, Any] = {
    "text": "You said you would add retries. What happened when a request still failed?",
    "textZh": "你说你会加重试。请求还是失败的时候，发生了什么？",
}

SECTION_REQUEST: dict[str, Any] = {
    "slotNo": 1,
    "question": "How would you design a retry policy for a billing API?",
    "answerText": "I would retry failed billing requests with backoff.",
}

SECTION_RESPONSE: dict[str, Any] = {
    "slotNo": 1,
    "text": "The candidate described retries with backoff, without a concrete incident.",
}

SNAPSHOT_REQUEST: dict[str, Any] = {
    "minuteMark": 5,
    "mimeType": "image/jpeg",
    "imageBase64": IMAGE_B64,
}

SNAPSHOT_RESPONSE: dict[str, Any] = {
    "minuteMark": 5,
    "text": "A person is seated and facing the camera.",
}

ROLLUP_REQUEST: dict[str, Any] = {
    "sections": [
        {
            "slotNo": 1,
            "text": "The candidate described retries with backoff, without a concrete incident.",
        }
    ],
    "snapshots": [{"minuteMark": 5, "text": "A person is seated and facing the camera."}],
}

ROLLUP_RESPONSE: dict[str, Any] = {
    "sectionRollup": "Across the answered question, the candidate described a retry approach.",
    "cameraSummary": "At five minutes the candidate was seated and facing the camera.",
    "sectionRollupZh": "就已回答的那一题，候选人讲了重试做法。",
    "cameraSummaryZh": "第五分钟时，候选人坐着，面向摄像头。",
}

SCORE_REQUEST: dict[str, Any] = {
    "plan": {
        "seniority": "mid",
        "candidateBrief": PLAN_RESPONSE["candidateBrief"],
        "roleSummary": PLAN_RESPONSE["roleSummary"],
        "fitSummary": PLAN_RESPONSE["fitSummary"],
        "slots": [
            {
                "slotNo": 1,
                "question": PLAN_RESPONSE["slots"][0]["question"],
                "profileHook": None,
            }
        ],
    },
    "answers": [{"seq": 12, "text": "I would retry failed billing requests with backoff."}],
}

SCORE_RESPONSE: dict[str, Any] = {
    "headline": "The answer stayed on the retry question and named a mechanism.",
    "summary": (
        "The candidate connected the answer to billing requests. "
        "A specific past incident is still missing."
    ),
    "headlineZh": "回答停在重试这道题上，并说出了一个做法。",
    "summaryZh": "候选人把回答连到了计费请求。一次具体的过往事件仍然没有。",
    "dimensions": [
        {
            "key": "answer_relevance",
            "score": 8,
            "reason": "The answer addresses retries for billing requests.",
            "reasonZh": "回答针对的是计费请求的重试。",
            "sourceSeqs": [12],
        },
        {
            "key": "answer_structure",
            "score": 6,
            "reason": "The answer names the mechanism without a sequence of events.",
            "reasonZh": "回答说出了做法，但没有事件顺序。",
            "sourceSeqs": [12],
        },
        {
            "key": "specific_examples",
            "score": 4,
            "reason": "The answer does not describe one past incident.",
            "reasonZh": "回答没有讲一次过去发生的事。",
            "sourceSeqs": [12],
        },
    ],
    "moves": [
        {
            "text": "Name one billing incident and the result of the retry policy.",
            "textZh": "说出一次计费事件，以及重试策略的结果。",
            "dimensionKey": "specific_examples",
            "sourceSeqs": [12],
        }
    ],
    "reframes": [
        {
            "problem": "The answer describes a design but not a result.",
            "problemZh": "回答讲了设计，没有讲结果。",
            "sayItLikeThis": (
                "On one failed charge, I used exponential backoff and the retry succeeded."
            ),
            "sayItLikeThisZh": "有一次扣款失败，我用了指数退避，重试成功了。",
            "sourceSeqs": [12],
        }
    ],
    "workedWell": {
        "summary": "The answer stayed on the question and named backoff.",
        "summaryZh": "回答停在这道题上，并说出了退避。",
        "sourceSeqs": [12],
    },
}
