package com.demo.interview.document.api;

import com.demo.interview.document.service.DocumentParseService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * DocumentController 合同 5.2 文件解析接口。
 */
@RestController
@RequestMapping("/api/v1/interview/documents")
public class DocumentController {

    private final DocumentParseService documentParseService;

    public DocumentController(DocumentParseService documentParseService) {
        this.documentParseService = documentParseService;
    }

    /**
     * 解析上传文件。可恢复解析失败仍返回 200 + parseStatus=FAILED。
     *
     * @param file 上传文件
     * @return 解析结果
     */
    @PostMapping("/parse")
    public DocumentParseService.ParseResult parse(@RequestParam("file") MultipartFile file) {
        return documentParseService.parse(file);
    }
}
