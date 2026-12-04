package com.demo.interview.realtime.event;

/**
 * ServerEvent 事件 WebSocket 下行帧。
 *
 * <p>{@code serverSeq} 由 {@link SessionEventHub} 在每条连接内从 1 开始单调分配；
 * 业务代码构造时传 0，由 Hub 覆盖。</p>
 *
 * @param type      事件类型
 * @param serverSeq 连接内单调序号
 * @param sessionId 会话 ID
 * @param turnId    轮次 ID，可为 null
 * @param roundNo   回合号，可为 null
 * @param payload   事件负载
 */
public record ServerEvent(
        String type,
        long serverSeq,
        String sessionId,
        String turnId,
        Integer roundNo,
        Object payload) {

    public static final String TYPE_SPEECH_MODE = "SPEECH_MODE";
    public static final String TYPE_PLAN_STATUS = "PLAN_STATUS";
    public static final String TYPE_AI_STATE = "AI_STATE";
    public static final String TYPE_AI_TEXT = "AI_TEXT";
    public static final String TYPE_QUESTION = "QUESTION";
    public static final String TYPE_USER_TRANSCRIPT = "USER_TRANSCRIPT";
    public static final String TYPE_TTS_BEGIN = "TTS_BEGIN";
    public static final String TYPE_TTS_END = "TTS_END";
    public static final String TYPE_TURN_END = "TURN_END";
    public static final String TYPE_REPORT_STATUS = "REPORT_STATUS";
    public static final String TYPE_ERROR = "ERROR";
    public static final String TYPE_PONG = "PONG";
    public static final String TYPE_TTS_CHUNK = "TTS_CHUNK";

    public static final String NEXT_ACTION_WAIT_USER = "WAIT_USER";
    public static final String NEXT_ACTION_PLAY_NEXT = "PLAY_NEXT";
    public static final String NEXT_ACTION_ENDING = "ENDING";

    /**
     * 构造业务事件，serverSeq 由 Hub 分配。
     *
     * @param type      事件类型
     * @param sessionId 会话 ID
     * @param turnId    轮次 ID
     * @param roundNo   回合号
     * @param payload   负载
     * @return 事件
     */
    public static ServerEvent of(String type, String sessionId, String turnId, Integer roundNo, Object payload) {
        return new ServerEvent(type, 0L, sessionId, turnId, roundNo, payload);
    }

    /**
     * 复制并写入连接内序号。
     *
     * @param seq 序号
     * @return 带序号的事件
     */
    public ServerEvent withServerSeq(long seq) {
        return new ServerEvent(type, seq, sessionId, turnId, roundNo, payload);
    }
}
