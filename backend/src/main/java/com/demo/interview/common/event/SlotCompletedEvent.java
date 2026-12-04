package com.demo.interview.common.event;

/** 一个主问题槽完成（且至少一条 ANSWER）后发布，用于异步生成回答小节。 */
public record SlotCompletedEvent(String sessionId, int slotNo, int totalSlots) {
}
