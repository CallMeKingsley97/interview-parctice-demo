package com.demo.interview.session.api.dto;

import com.demo.interview.common.type.QuestionType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.util.List;

/**
 * CreateSessionRequest 合同 5.3 创建会话请求。
 *
 * @param jobTitle      职位标题，必填
 * @param company       公司，可空
 * @param jdText        职位正文，必填
 * @param resumeText    简历正文，可空
 * @param questionTypes 至少一个题型
 * @param language      语言，默认 en-US
 * @param speechMode    请求模式，可空
 * @param cameraEnabled 是否开启摄像头
 * @param textModel        文字模型 local 或 remote，可空
 * @param b2Profile        B2 线路 local 或 remote，可空
 * @param durationMinutes  本场分钟数，可空。空则用配置默认时长；只接受 1 到 60 的整数
 */
public record CreateSessionRequest(
        @NotBlank String jobTitle,
        String company,
        @NotBlank String jdText,
        String resumeText,
        @NotEmpty List<QuestionType> questionTypes,
        String language,
        String speechMode,
        Boolean cameraEnabled,
        String textModel,
        String b2Profile,
        Integer durationMinutes) {
}
