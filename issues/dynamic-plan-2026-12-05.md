# 按本场时长出题，并只重写没过的槽

日期：2026-12-05。依据 `ses_mxakzfzaOWuwwYS2TK_q`。这场 3 分钟，题型开场、行为、专业。四次都是 `Slot 6 question is not a question`，计划标成失败。

不改数据库。第 1 槽勾了自我介绍时，口播仍用固定邀请。题数和槽序仍由后端决定，模型不改槽数、不改顺序。

## 1. 题数跟时长走

`QuestionBudget.initialCount` 以前是 `max(min-questions, 时长 / 90 秒)`。`min-questions` 是 6。3 分钟只能放下 2 道，仍被抬成 6，所以短场也按 6 个槽去生成。

改为时长除以每题 90 秒，至少 1 道。3 分钟是 2 道，1 分钟是 1 道，15 分钟仍是 10 道。时长已经不少于 6 道时，结果与原来相同。续题上限仍按每题至少 40 秒。

## 2. 问句认定放开

`PlanValidator` 以前只认英文问号，或以 what、how、why、tell、could、can、would、describe、walk 开头。`Please explain how you would…` 没有问号，也不以这些词开头，整份计划作废。

现在这句算问句：含 `?` 或 `？`，或以上面那些词以及 please、explain、share、outline 开头。空句和纯标签仍然拒绝。`You will introduce yourself.` 这种陈述句仍然拒绝。

## 3. 考察点取自 JD，失败只重写那一槽

行为题和专业题的 focus 按该题型出现的次序，取 JD 里 `Responsibilities` / `职责` 下面的句子，用完再从头。开场槽仍是原来的自我介绍角度。JD 里没有职责时，退回原来按槽号准备的角度。

校验如果只是某些槽的问句不合格，下一轮把这些槽的原因和上一句带回模型，其余槽的问句、中文参考和 hook 留下。槽数不对、顺序不对、hook 对不上、摘要不合格，仍整份重试。四次都失败才把计划标成失败。
