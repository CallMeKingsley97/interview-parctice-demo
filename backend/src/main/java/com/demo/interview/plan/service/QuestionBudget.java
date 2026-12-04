package com.demo.interview.plan.service;

/**
 * 按本场时长计算主问题数。秒数配置乘 1000 再除时长，15 分钟、每题 90 秒得到 10 道，每题至少 40 秒得到上限 22 道。
 */
public final class QuestionBudget {

    private QuestionBudget() {
    }

    /**
     * 开场时排进计划的题数。
     *
     * @param durationMs       本场毫秒
     * @param minQuestions     最少题数
     * @param questionSeconds  每道主问题预算的秒数
     * @return 初始题数
     */
    public static int initialCount(long durationMs, int minQuestions, int questionSeconds) {
        int floor = Math.max(1, minQuestions);
        int fromDuration = countFor(durationMs, questionSeconds);
        return Math.max(floor, fromDuration);
    }

    /**
     * 含续题在内的上限。不少于初始题数。
     *
     * @param durationMs          本场毫秒
     * @param initialCount        开场题数
     * @param minQuestionSeconds  一道题所占的最少秒数
     * @return 上限
     */
    public static int maximumCount(long durationMs, int initialCount, int minQuestionSeconds) {
        int floor = Math.max(1, initialCount);
        return Math.max(floor, countFor(durationMs, minQuestionSeconds));
    }

    private static int countFor(long durationMs, int seconds) {
        if (durationMs <= 0 || seconds <= 0) {
            return 0;
        }
        return (int) (durationMs / (seconds * 1000L));
    }
}
