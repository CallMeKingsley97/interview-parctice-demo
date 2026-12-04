# Demo 测试案例

> 日期：2026-12-03
> 流程：[`demo-business-flow.md`](./demo-business-flow.md)、[`demo-implementation-contract.md`](./demo-implementation-contract.md)
> 职位：`stuff/职业概览.md` 第 4 节精选启事
> 简历：`stuff/基础人口属性_中文对照.md`，行号按 CSV 数据行

一场案例是一条职位加一行档案，两边各用一次。近重复简历只留一行。职业对得上才收入本批。

**本批 3 份。**

## 1. 数量怎么来的

职位侧，概览表有 32 万行，写全了技能和职责的只有 6 条在招启事。高频职业目标（销售、客服、市场等）只有名称和条数，没有技能、没有职责。按流程，洗完描述后抽不出技能和职责就直接职位无效，这些名称不能单独当一份案例。

简历侧，导出 45 行。有可引用职业事实、并且折叠掉近重复之后，彼此职业不同的代表行是 10 份：

| 职业 | 代表行 | 同一份里不再单开的行 |
|---|---|---|
| 机械研发 / 项目经理 | 第 1 行 | 第 3、7 行是同一份；第 4、9、13 行是另一套年份；第 31 行是同一类简历，另写了转去支持他人职业发展 |
| 软件工程师（后端与 AI） | 第 2 行 | 第 15 行只有同一段经历骨架 |
| 前端 / 网站开发 | 第 5 行 | 第 16 行是另一份纯文本，职业方向相同，本批不另配职位 |
| AI 负责人 | 第 6 行 | |
| 销售主管 | 第 8 行 | |
| AI / IT 项目负责人 | 第 10 行 | |
| 用户体验设计师 | 第 11 行 | |
| AI/ML 工程师 | 第 12 行 | |
| 数据科学家 | 第 21 行 | |
| 人力资源经理 | 第 26 行 | 第 34 行同一份 |

第 14 行正文是空的，公司名像占位。第 22 行是会议转写。第 24 行是 JOHN DOE 示例。第 17、19 行以及第 18、20、23、25、27–30、32、33、35–45 行没有可注入的职业事实。这些行不参加配对。

6 条启事和 10 份简历逐对看过，职业能对上、而且两边都不需要复用的只有 3 对：

| 案例 | 职位 | 简历 | 对得上的地方 |
|---|---|---|---|
| TC-01 | Senior R&D Test Engineer | 第 1 行 | 研发与制造。档案有实验设计证书、几何尺寸与公差、可靠性与产品开发 |
| TC-02 | Freelance Solution Delivery Partner | 第 10 行 | 项目交付。档案写的是 PMP、供应商招标、范围、成本与进度 |
| TC-03 | Data Engineer | 第 21 行 | 数据类。两边各只有这一条数据职业；技能交叉在 Azure、Python、SQL 和数据处理 |

另外 3 条启事在这 45 行里没有同职业档案：Senior Quality Assurance Engineer (Automation)、L1 IT Support Engineer、Delivery Driver。软件工程师、前端、AI 负责人、销售、用户体验、AI/ML、人力资源这 7 份简历，在 6 条启事里也没有同职业职位。本批不把它们硬配到剩下的职位上。

岗位标题并不逐字相同。TC-01 一边是测试工程师，一边是项目经理兼研发机械工程师。TC-03 一边是数据工程师，一边是数据科学家。配对取的是这 6 条里唯一对得上的职业方向；标题差留在案例里，用来看核实和缺口，不另造一份更像的启事。

## 2. 三份共用的打法

对齐竖切的默认场。题型和摄像头三份相同，不为此各复制一份档案。通讯方式每场开场前单独选择。

| 项 | 取值 |
|---|---|
| 语言 | `en-US`。英文面试，简历贴该行原文 |
| 题型 | `BEHAVIOURAL`、`TECHNICAL`。不勾 Introductory |
| 题量 | 15 分钟，初始 10 道主问题：前 5 道行为，后 5 道技术。追问不计入这 10 道。窗口未开时还可以续题，最多 22 道 |
| 通讯方式 | 开场前选择 `B1` 或 `B2`，写入创建请求的 `speechMode`。默认 `B1`。`B2` 只换识别和合成通道，槽位、题型、简历不变。建连失败时同一场降到 `B1`，不另开一份案例 |
| 摄像头 | 关 |
| 公司 | 用启事上的 `company_name` |
| 简历 | 该行 `cv_detail` 整段贴入。合法 JSON 整段贴，纯文本整段贴。贴入前去掉证件号、电话、邮箱、住址 |

计划就绪之后才开始。题目或候选人简述里出现下表点名的公司、项目或技术栈，才算这场读到了简历。非通用题的钩子必须是这次贴进去的文本里的连续原文。下面用中文标出应被问到的事实，这些中文句子本身不是钩子。

薪资、地点、企业编号不写进下面的职位正文。年限互相矛盾时两边都保留。

## 3. TC-01 研发测试 × 机械研发项目经理

**第 1 行。** 第 3、7 行不贴。第 4、9、13、31 行的年份和转行句子不混进这场。

### 录入

职位标题：`Senior R&D Test Engineer`

公司：`NEXBRIDGE RECRUITMENT PTE. LTD.`

职位正文（技能名取自职业概览原文；这条样例没有单独的职责段落，能力项就用这些技能）：

```text
Senior R&D Test Engineer
Company: NEXBRIDGE RECRUITMENT PTE. LTD.
Employment: Permanent, Full Time
Level: Senior Executive
Minimum experience: 3 years
Categories: Consulting, Engineering, General Management, Manufacturing, Sciences / Laboratory / R&D

Skills:
Design Verification
Design of Experiments
Design Test Plans
Test Equipment & Automation Tools
Test Lab Management
Laboratory equipment calibration and maintenance
Regulatory Compliance
Statistical Analysis
Cybersecurity
Automotive
Electrical Engineering
```

简历：CSV 第 1 行 `cv_detail`。

### 档案里可以引用的事实

- 最近职位：项目经理，SICK Product Center Asia。另有一段高级研发机械工程师。之前：Panasonic Industrial Devices Singapore，机械设计专员（2005.10–2011.10）。
- 自报 30 年；摘要写消费与工业产品开发超过 15 年；首次工作年份 2005。三个数字都保留。
- 可核实成果：SICK 首款自有叉形传感器 WFE，制造成本比原计划低 15%；亚洲首套对位传感器产品组合；欧洲专利 EP3511682A1。
- 教育：南洋理工大学，机械工程与生产工程学士（2005）。
- 工具：Solidworks、Pro/ENGINEER、SolidEdge，以及 Confluence、Excel、MS-Office、Powerpoint、Word。
- 证书里和本职位直接相关的：新加坡质量学院的实验设计；南洋理工大学继续教育中心的公差叠加、几何尺寸与公差。

求职状态：在职。目标职位：项目经理，全职。主导兴趣不注入。

### 这场计划要看到的

- 状态到就绪。4 槽，行为 2、技术 2。
- 问句或简述里出现 `SICK Product Center Asia`、`WFE`、`EP3511682A1`、`Solidworks` 其中至少一处。
- 实验设计、设计验证、可靠性、几何尺寸与公差，可以和档案里的证书或研发经历接上。
- 职位要求 3 年，档案自报 30 年、摘要写 15 年以上。问句可以核实这段差距，导入时收成一个数就不算这场的原文。

### 档案里没有的，不能写成候选人做过

汽车电子、网络安全、电气工程、实验室校准。这些留在职位侧，可以作为缺口，不能写成第 1 行已经做过的项目。

第 4 行那套年份（项目经理自 2013 年起、1999–2005 高级研发）和第 31 行「转去支持他人职业发展」不出现。

## 4. TC-02 方案交付 × AI 项目负责人

**第 10 行。**

### 录入

职位标题：`Freelance Solution Delivery Partner`

公司：`AI COLLAB SOLUTIONS PTE. LTD.`

职位正文：

```text
Freelance Solution Delivery Partner
Company: AI COLLAB SOLUTIONS PTE. LTD.
Employment: Contract, Freelance
Level: Manager
Minimum experience: 5 years
Categories: Consulting, Information Technology

Skills:
Solution Delivery
Technology Consulting
Pre-Sales Support
Technical Requirements Gathering
Technical Proposals
Project Delivery Management
API Development
Microsoft 365
PowerApps
```

简历：CSV 第 10 行 `cv_detail`。

### 档案里可以引用的事实

- 目标职位：AI 项目负责人，全职，在职。
- 自报 16 年。摘要写 11 年 PMP 信息技术项目经理。两个数字都保留。
- 最近职位：Java 开发，公司名原文是 `abc`（2010 至今）。公司名保持 `abc`，不要换成一家真实公司。
- 教育：新加坡国立大学学士，专业未填。
- 摘要中的说法：混合云环境里的现代化和标准化；曼彻斯特中心的供应商招标，过去一年 14 次出差，预算 420 万英镑（510 万美元）；双周看成本和进度，登记风险，在工程与法务之间守范围；一次混合云迁移提前完成，可用率 99.98%，420 米光纤、1200 TB 存储。
- 证书列里有 PMP 和 AWS，原文是重复出现的，注入时不去重后再编造成多张不同的证。

主导兴趣不注入。

### 这场计划要看到的

- 状态到就绪。4 槽，行为 2、技术 2。
- 问句或简述里出现 `abc`、`PMP`、420 万英镑或 99.98% 其中至少一处。
- 方案交付、需求、项目交付可以接到招标、范围、成本和进度这些已有说法上。
- 职位要求 5 年。档案同时写着 16 年和 11 年，问句可以核实，不要先收成一个年限。

### 档案里没有的，不能写成候选人做过

Microsoft 365、PowerApps、售前方案。职位侧可以问这些缺口。候选人的雇主保持 `abc`。

## 5. TC-03 数据工程师 × 数据科学家

**第 21 行。** 纯文本简历，整段作为正文，不按 JSON 解析。

### 录入

职位标题：`Data Engineer`

公司：`ONE NORTH CONSULTING PTE. LTD.`

职位正文。职责三句按职业概览里的中文摘要写成英文，便于这场英文面试粘贴。手边若有该行 `description` 原文，用原文替换这三句，技能名保持不变。

```text
Data Engineer
Company: ONE NORTH CONSULTING PTE. LTD.
Employment: Full Time
Level: Executive
Minimum experience: 5 years
Category: Information Technology

Key skills:
Data Engineering
Data Pipeline
Data Lake
Data Modelling
Azure Data Factory

Other skills:
Databricks
PySpark
Apache Spark
Hive
Hadoop
NoSQL
GraphQL
AWS
CI/CD
ADF

Responsibilities:
Build a cloud data lake and standardised data models.
Develop batch pipelines with Spark SQL, and streaming pipelines with Structured Streaming or Flink on Kafka.
Coordinate across teams, escalate risks, and hold milestones and delivery quality.
```

简历：CSV 第 21 行 `cv_detail`。联系方式不贴。

### 档案里可以引用的事实

- 自雇。自报 12 年。首次工作年份 2008。最近职位：Data Scientist/PS2，NCSI, India。
- 摘要里的教育：浦那大学跨学科科学计算学院，2019 年科学计算硕士、2008 年计算机科学学士。学历列另有 H.S.C, Maharashtra board。两处都保留，不问出一条合并后的时间线。
- 做过机器学习模型、特征工程、RPA 工时估算，以及与量子化学相关的机器学习研究。
- 技能含 Azure、Blue Prism、Python、SQL、TensorFlow、Splunk。
- 语言：英语基础，中文母语。语言事实可以留在档案里。这场仍按 demo 用英文进行。

### 这场计划要看到的

- 状态到就绪。4 槽，行为 2、技术 2。
- 问句或简述里出现 `NCSI`、`TensorFlow`、`Python`、`SQL`、特征工程其中至少一处。
- Azure 可以和职位里的 Azure Data Factory 放在同一题里问差距。档案只写了 Azure，没有写 ADF。
- 职位要求 5 年，档案自报 12 年。两个数字都留着。

### 档案里没有的，不能写成候选人做过

Data Lake、Databricks、PySpark、Spark SQL、Flink、Kafka、Hive、Hadoop、Azure Data Factory。这些是职位侧的缺口。特征工程、TensorFlow、RPA、量子化学相关的机器学习研究才是档案里的原话方向。

## 6. 留在本批之外的材料

| 材料 | 原因 |
|---|---|
| Senior Quality Assurance Engineer、L1 IT Support Engineer、Delivery Driver | 6 条启事里的另外 3 条。45 行简历里没有测试自动化、一线支持和司机 |
| 第 2、5、6、8、11、12、26 行 | 软件工程、前端、AI 负责人、销售、用户体验、AI/ML、人力资源。6 条启事里没有这些职业 |
| 第 4、9、13、31 行 | 与第 1 行同属机械研发。职位已经配给第 1 行。第 4 行年限矛盾、第 31 行转行原文，要测时单独开一场，并换一条还没用过的同职业启事 |
| 第 16 行 | 与第 5 行不要合并，也还没有一条网站开发启事 |
| 第 14、22、24 行 | 空正文占位、会议转写、JOHN DOE 示例。转写按空档案，示例不补写真人 |
| 第 18 行一类空行 | 流程允许空简历，计划仍生成，钩子为空。那是另一类输入，没有职业可配 |
| 只有标题、洗完没有技能和职责的文本 | 流程直接职位无效，不调用模型。没有简历侧可配 |

要增加到 3 份以上，需要在 `data_jd` 里为还没有配对的职业各补一条同样写全技能和职责的启事，再各配上表里剩下的一行。现有这 6 条不重复使用。
