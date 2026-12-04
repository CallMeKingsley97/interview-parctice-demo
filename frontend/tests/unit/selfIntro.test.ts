import { describe, expect, it } from "vitest";
import { DEFAULT_ROLE } from "../../src/features/setup/defaultRole";
import { resumeTc01, resumeTc02, resumeTc03, resumeTc04, resumeTc05, resumeTc06 } from "../../src/features/setup/presetResumes";
import { selfIntro } from "../../src/features/interview/selfIntro";

const resumes = [resumeTc01, resumeTc02, resumeTc03, resumeTc04, resumeTc05, resumeTc06];

describe("selfIntro", () => {
  it("rewrites each sample resume into its own introduction", () => {
    const scripts = resumes.map((resume) => selfIntro(resume, "Role"));
    expect(scripts.every((item) => item && item.en && item.zh)).toBe(true);
    expect(new Set(scripts.map((item) => item?.en)).size).toBe(resumes.length);

    const frontend = selfIntro(resumeTc04, "Frontend Engineer");
    expect(frontend?.en).toContain("WordPress");
    expect(frontend?.en).toContain("Elementor");
    expect(frontend?.en).toContain("acceptance");
    expect(frontend?.zh).toContain("验收");
    expect(frontend?.zh).toContain("内容管理");
  });

  it("stays hidden when the page has no resume", () => {
    expect(selfIntro("", "Frontend Engineer")).toBeNull();
    expect(selfIntro("", "Senior UX Designer")).toBeNull();
    expect(selfIntro("   ", "Frontend Engineer")).toBeNull();
  });

  it("rewrites the default UX resume instead of a role title alone", () => {
    const spoken = selfIntro(DEFAULT_ROLE.resumeText, DEFAULT_ROLE.jobTitle);
    expect(spoken?.en).toContain("NSC China");
    expect(spoken?.en).toContain("Visitor Pod");
    expect(spoken?.zh).toContain("成都");
    expect(DEFAULT_ROLE.resumeText).toContain("Figma");
    expect(DEFAULT_ROLE.jobTitle).toBe("Senior UX Designer");
  });

  it("rewrites a resume that is not one of the samples", () => {
    const spoken = selfIntro("Summary\nI draw maps for city archives.\n\nWork\nCartographer, Atlas Co\n- Updated the harbour chart.\n", "Map Editor");
    expect(spoken?.en).toContain("Cartographer, Atlas Co");
    expect(spoken?.en).toContain("I draw maps for city archives.");
    expect(spoken?.en).toContain("Map Editor");
    expect(spoken?.en).not.toContain("WordPress");
  });
});