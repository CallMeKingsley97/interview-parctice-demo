package com.demo.interview.plan.service;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * SensitiveWordChecker 命中年龄、宗教、婚姻、健康、国籍等敏感信息即判定计划无效。
 *
 * <p>匹配按词边界进行，避免 {@code age} 误命中 {@code manage}/{@code language}、
 * {@code race} 误命中 {@code trace}。多词短语整体按边界匹配。</p>
 */
@Component
public class SensitiveWordChecker {

    private static final List<String> SENSITIVE_TERMS = List.of(
            "age", "aged", "date of birth", "birth date", "born in", "religion", "religious",
            "marital status", "married", "single parent", "divorced", "pregnant", "pregnancy",
            "health condition", "disability", "disabled", "medical history", "nationality",
            "citizenship", "race", "ethnicity", "gender identity");

    private static final List<SensitiveTerm> TERMS = compile(SENSITIVE_TERMS);

    /**
     * 检查文本是否含敏感词。
     *
     * @param text 文本
     * @return 命中返回 true
     */
    public boolean containsSensitive(String text) {
        return firstMatch(text) != null;
    }

    /**
     * 命中时返回命中的词。
     *
     * @param text 文本
     * @return 命中词，未命中返回 null
     */
    public String firstMatch(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        for (SensitiveTerm term : TERMS) {
            Matcher matcher = term.pattern().matcher(text);
            if (matcher.find()) {
                return term.term();
            }
        }
        return null;
    }

    private static List<SensitiveTerm> compile(List<String> terms) {
        List<SensitiveTerm> compiled = new ArrayList<>(terms.size());
        for (String term : terms) {
            compiled.add(new SensitiveTerm(term, Pattern.compile(
                    "\\b" + Pattern.quote(term) + "\\b",
                    Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)));
        }
        return List.copyOf(compiled);
    }

    /**
     * 敏感词与其词边界匹配模式。
     *
     * @param term    原始词
     * @param pattern 编译后的模式
     */
    private record SensitiveTerm(String term, Pattern pattern) {
    }
}
