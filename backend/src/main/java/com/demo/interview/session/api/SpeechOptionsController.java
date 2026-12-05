package com.demo.interview.session.api;

import com.demo.interview.session.api.dto.SpeechOptionsResponse;
import com.demo.interview.session.service.ModelCatalog;
import com.demo.interview.session.service.SpeechModeResolver;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * SpeechOptionsController 把服务端默认语音模式和模型可用性交给设置页。
 */
@RestController
@RequestMapping("/api/v1/interview/speech-options")
public class SpeechOptionsController {

    private final SpeechModeResolver speechModeResolver;
    private final ModelCatalog modelCatalog;

    public SpeechOptionsController(SpeechModeResolver speechModeResolver, ModelCatalog modelCatalog) {
        this.speechModeResolver = speechModeResolver;
        this.modelCatalog = modelCatalog;
    }

    /**
     * 返回页面预选模式、B1 是否可用，以及文字模型和 B2 线路的两端是否已配置。
     *
     * @return 语音选项
     */
    @GetMapping
    public SpeechOptionsResponse get() {
        return new SpeechOptionsResponse(speechModeResolver.pageDefault().name(),
                speechModeResolver.b1Available(),
                modelCatalog.textModels(),
                modelCatalog.b2Profiles());
    }
}
