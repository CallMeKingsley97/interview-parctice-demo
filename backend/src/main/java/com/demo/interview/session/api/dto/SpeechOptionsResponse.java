package com.demo.interview.session.api.dto;

/**
 * 设置页读取的语音选项和模型可用性。
 *
 * @param defaultMode  页面应预选的模式
 * @param b1Available  Azure Speech 凭据是否齐全
 * @param textModel    文字模型本地、远端是否已配置
 * @param b2Profile    B2 线路本地、远端是否已配置
 */
public record SpeechOptionsResponse(String defaultMode, boolean b1Available,
                                    ProfileAvailability textModel, ProfileAvailability b2Profile) {

    /**
     * 一项选择的两端是否可用。
     *
     * @param local  本地已配置
     * @param remote 远端已配置
     */
    public record ProfileAvailability(boolean local, boolean remote) {
    }
}
