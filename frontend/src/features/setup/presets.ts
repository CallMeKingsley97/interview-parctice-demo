import { resumeTc01, resumeTc02, resumeTc03 } from "./presetResumes";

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
];
