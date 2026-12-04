package com.demo.interview.plan.service;

import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * JdSanitizer 清洗 JD 并判断是否存在职责/技能，避免对无效职位调用模型。
 */
@Component
public class JdSanitizer {

    private static final int MIN_LENGTH = 20;
    private static final int MIN_WORDS_PER_LINE = 3;
    private static final Pattern METADATA_LINE = Pattern.compile(
            "^(company|employment|level|minimum experience|experience|categories?|category|location|salary|"
                    + "job title|title)\\s*:.*$",
            Pattern.CASE_INSENSITIVE);
    private static final Set<String> SECTION_MARKERS = Set.of(
            "skills", "key skills", "other skills", "responsibilities", "requirements", "qualifications");

    /**
     * 判定清洗后的 JD 是否具备职责或技能。
     *
     * @param jdText 原始 JD
     * @return 有效返回 true
     */
    public boolean hasRoleOrSkill(String jdText) {
        if (jdText == null) {
            return false;
        }
        String normalised = normalize(jdText);
        if (normalised.length() < MIN_LENGTH) {
            return false;
        }
        boolean inSection = false;
        int sectionItems = 0;
        int validLines = 0;
        for (String rawLine : normalised.split("\n")) {
            String line = rawLine.trim();
            if (line.isEmpty()) {
                inSection = false;
                continue;
            }
            if (METADATA_LINE.matcher(line).matches()) {
                inSection = false;
                continue;
            }
            String lower = line.toLowerCase(Locale.ROOT).replaceAll(":$", "");
            if (SECTION_MARKERS.contains(lower)) {
                inSection = true;
                continue;
            }
            if (inSection) {
                sectionItems++;
            }
            if (countWords(line) >= MIN_WORDS_PER_LINE) {
                validLines++;
            }
        }
        return sectionItems >= 1 || validLines >= 2;
    }

    /**
     * 归一化空白。
     *
     * @param jdText 原始文本
     * @return 归一化文本
     */
    public String normalize(String jdText) {
        return jdText.replace("\r\n", "\n").replace('\r', '\n').trim();
    }

    private static int countWords(String line) {
        int count = 0;
        for (String token : line.split("\\s+")) {
            if (!token.isBlank()) {
                count++;
            }
        }
        return count;
    }
}
