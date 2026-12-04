import { resumeTc01, resumeTc02, resumeTc03, resumeTc04, resumeTc05, resumeTc06 } from "./presetResumes";

export type SampleCase = {
  id: string;
  jobTitle: string;
  company: string;
  jdText: string;
  resumeText: string;
};

function resume(profile: string, body: string) {
  return `${profile.trim()}\n\n${body.trim()}`;
}

export const SAMPLE_CASES: SampleCase[] = [
  {
    id: "TC-01",
    jobTitle: "Senior R&D Test Engineer",
    company: "NEXBRIDGE RECRUITMENT PTE. LTD.",
    jdText: `Senior R&D Test Engineer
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
Electrical Engineering`,
    resumeText: resume(`Claimed experience: 30 years
Job seeking status: Employed
Target role: Project Manager, Full Time
First work year: 2005`, resumeTc01),
  },
  {
    id: "TC-02",
    jobTitle: "Freelance Solution Delivery Partner",
    company: "AI COLLAB SOLUTIONS PTE. LTD.",
    jdText: `Freelance Solution Delivery Partner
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
PowerApps`,
    resumeText: resume(`Claimed experience: 16 years
Job seeking status: Employed
Target role: AI Project Lead
First work year: 2010`, resumeTc02),
  },
  {
    id: "TC-03",
    jobTitle: "Data Engineer",
    company: "ONE NORTH CONSULTING PTE. LTD.",
    jdText: `Data Engineer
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
Coordinate across teams, escalate risks, and hold milestones and delivery quality.`,
    resumeText: resume(`Claimed experience: 12 years
Job seeking status: Self-employed
First work year: 2008
Latest role: Data Scientist/PS2, NCSI, India`, resumeTc03),
  },
  {
    id: "TC-04",
    jobTitle: "Frontend Engineer",
    company: "Weave Asia",
    jdText: `Frontend Engineer
Company: Weave Asia
Employment: Part Time
Level: Junior Executive
Minimum experience: 3 years
Category: Information Technology

Skills:
Frontend Development
WordPress
Elementor
Responsive Web Design
Web Banners
User Acceptance Testing

Responsibilities:
Build and maintain responsive and static websites with WordPress and Elementor.
Implement front-end pages, web banners, and social graphics that match the design.
Support web programming, EDM campaigns, and user acceptance testing with the design team.`,
    resumeText: resume(`Claimed experience: 3.75 years
Job seeking status: Fresh graduate
Target role: Frontend Engineer, Part Time
First work year: 2016
Latest role: Website Developer, Weave Asia`, resumeTc04),
  },
  {
    id: "TC-05",
    jobTitle: "Backend Engineer",
    company: "NCS Pte. Ltd.",
    jdText: `Backend Engineer
Company: NCS Pte. Ltd.
Employment: Full Time
Level: Senior Executive
Minimum experience: 5 years
Category: Information Technology

Skills:
Backend Development
FastAPI
PostgreSQL
API Design
Caching
Asynchronous Processing

Responsibilities:
Design and build backend services and HTTP APIs for production applications.
Own PostgreSQL data access, including query performance and caching.
Improve reliability of asynchronous processing and service integrations.`,
    resumeText: resume(`Claimed experience: 10 years
Job seeking status: Student
Target role: Software Engineer, Full Time
First work year: 2016
Latest role: Senior Software Engineer, NCS Pte. Ltd.`, resumeTc05),
  },
  {
    id: "TC-06",
    jobTitle: "AI Engineer",
    company: "NCS China",
    jdText: `AI Engineer
Company: NCS China
Employment: Full Time
Level: Executive
Minimum experience: 4 years
Category: Information Technology

Skills:
Large Language Models
Retrieval-Augmented Generation
LangChain
LangGraph
Python
Vector Search

Responsibilities:
Build LLM applications, including RAG pipelines and tool-calling agents.
Design hybrid retrieval over vector databases, and evaluate faithfulness and relevance.
Fine-tune and serve models for document question answering and internal assistants.`,
    resumeText: resume(`Claimed experience: 4 years
Job seeking status: Employed
Target role: AI Lead, Full Time
First work year: 2022
Latest role: Software Engineer, NCS China`, resumeTc06),
  },
];
